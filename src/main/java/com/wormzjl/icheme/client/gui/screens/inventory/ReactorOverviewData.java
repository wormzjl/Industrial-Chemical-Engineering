package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn.Texts;
import com.wormzjl.icheme.client.gui.common.ReactorColumn;
import com.wormzjl.icheme.client.gui.common.ReactorElevation;
import com.wormzjl.icheme.client.gui.common.ReactorFigure;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.TrickleBedReactorDesign;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/**
 * A built trickle-bed reactor's Overview (batch 2026-12-11-catalyst-trickle-bed, W4.6; CATALYST_SCREENS_PLAN.md 4, the owner's
 * option B), on {@link BoilerOverviewData}'s pattern: the vessel as its shape lays it out ({@link TrickleBedReactorDesign#layout}:
 * zones, the distributors that inject, the thermowells), the view's {@link FluidView.Reactor}, and the right glass's sources: the
 * Bed page first, then each nozzle's accepted sample (feed, hydrogen, quench, effluent) by its cell and face. Every count comes
 * from the shape, so the pages' rows stand before the first publication. No Minecraft classes: the screen and the render tool
 * build the same overview.
 */
public final class ReactorOverviewData {
    /** The right glass's first page: the bed's zones, before the Composition cards. */
    public static final String BED = "bed";
    private static final String KEY = "reactor_figure.";

    private final ReactorElevation.Spec spec;
    private final boolean[] injects;
    /** Each thermowell's place in the view's readings ({@code wellKelvin}), by its place in the shape's list. */
    private final int[] reading;
    /** Each thermowell's tag number (TI-n), by its place in the shape's list: from 1 at the bed's top, down. */
    private final int[] number;
    private final List<Tap> taps;

    /** A placed nozzle: its sample key, its role, its absolute cell and face name. */
    private record Tap(String key, Role role, int x, int y, int z, String face) {
        boolean matches(FluidView.VesselNozzle sample) {
            var at = sample.cell();
            return x == at.x() && y == at.y() && z == at.z() && face.equals(sample.face().name());
        }
    }

    /** The figure's input, the Bed page, the door columns' input and the right glass's sources, in the ‹ › order. */
    public record Overview(ReactorFigure.Input figure, ReactorFigure.Bed bed, ReactorColumn.Input column, List<OverviewSample> sources) {}

    /** Whether this shape draws the reactor's Overview: a trickle-bed reactor. */
    public static boolean supports(@Nullable EquipmentShape shape) {
        return shape != null && shape.kind() == Kind.TRICKLE_BED_REACTOR;
    }

    /** The overview of {@code shape}, its structure's origin at ({@code ox}, {@code oy}, {@code oz}). */
    public ReactorOverviewData(EquipmentShape shape, int ox, int oy, int oz) {
        if (!supports(shape)) throw new IllegalArgumentException("Expected a trickle-bed reactor");
        var layout = TrickleBedReactorDesign.layout(shape);
        double[] heights = layout.zoneHeights();
        injects = layout.injects().clone();
        int[] zoneOf = layout.wellZones();
        double[] below = layout.wellDepths();
        var probe = new ReactorElevation.Spec(shape.diameter(), heights, injects, new double[0]);
        // A thermowell's depth from the bed's top: its zone's top and its depth in the zone; one in a distributor's gap reads the
        // zone's outlet and is drawn at the zone's bottom.
        double[] depth = new double[zoneOf.length];
        for (int j = 0; j < depth.length; j++) depth[j] = probe.top(zoneOf[j]) + Math.min(below[j], heights[zoneOf[j]]);
        spec = new ReactorElevation.Spec(shape.diameter(), heights, injects, depth);
        // The bed's solve lists its thermowells zone by zone, each zone's in the shape's order (BedSolve.wells); the tags count
        // from the bed's top down (TI-1 the highest point). One numbering with the control channels' (WellNumbers).
        reading = com.wormzjl.icheme.science.reactor.WellNumbers.readings(zoneOf);
        number = com.wormzjl.icheme.science.reactor.WellNumbers.numbers(heights, zoneOf, below);
        var nozzles = shape.nozzles();
        var taps = new ArrayList<Tap>();
        for (var port : ShapeRasterizer.ports(shape)) {
            String face = face(port.dx(), port.dy(), port.dz());
            if (face == null) continue;
            var cell = port.cell();
            taps.add(new Tap(port.nozzle() + "/" + face, nozzles.get(port.nozzle()).role(), ox + cell.x(), oy + cell.y(), oz + cell.z(), face));
        }
        // The right glass in the stream's order: feed, hydrogen, quench, effluent.
        taps.sort((a, b) -> Integer.compare(rank(a.role()), rank(b.role())));
        this.taps = List.copyOf(taps);
    }

    private static int rank(Role role) {
        return switch (role) {
            case FEED -> 0;
            case HYDROGEN -> 1;
            case QUENCH -> 2;
            case EFFLUENT -> 3;
            default -> 4;
        };
    }

    private static @Nullable String face(int dx, int dy, int dz) {
        if (dy < 0) return "DOWN";
        if (dy > 0) return "UP";
        if (dz < 0) return "NORTH";
        if (dz > 0) return "SOUTH";
        if (dx < 0) return "WEST";
        if (dx > 0) return "EAST";
        return null;
    }

    /** The vessel as the strip draws it. */
    public ReactorElevation.Spec spec() {
        return spec;
    }

    /** The thermowell {@code j}'s (the shape's order) index in the view's {@code wellKelvin}. */
    public int reading(int j) {
        return reading[j];
    }

    /** The thermowell {@code j}'s (the shape's order) tag: TI- and its number from the bed's top. */
    public String tag(int j) {
        return "TI-" + number[j];
    }

    /**
     * The overview of {@code view} ({@code null} before the first delivery): {@code u} the player's units; {@code texts} under
     * {@code gui.icheme.fluid.}, {@code names} under {@code gui.icheme.}; {@code oil} gives a feed sample's oil as a standard
     * liquid volume, m³ per kg of the sample (null: none in it; {@link #oilVolume}).
     */
    public Overview view(@Nullable FluidView view, ReactorColumn.Units u, Texts texts, Texts names, Function<FluidView.Port, @Nullable Double> oil) {
        var page = view == null ? null : view.reactor();
        int zones = spec.zones().length;
        // Each zone's catalyst: its mass, its capacity, its design and its state as published.
        var column = new ArrayList<ReactorColumn.Zone>();
        for (int z = 0; z < zones; z++) {
            double kg = page == null || z >= page.catalystKilograms().length ? 0 : page.catalystKilograms()[z];
            double capacity = page == null || z >= page.zoneCapacityKilograms().length ? 0 : page.zoneCapacityKilograms()[z];
            String design = page == null || z >= page.zoneDesigns().size() || page.zoneDesigns().get(z).isBlank() ? null : page.zoneDesigns().get(z);
            column.add(new ReactorColumn.Zone(kg, capacity, design, state(page, z), colour(design, kg, column)));
        }
        var tank = view == null ? null : view.tank();
        var readings = tank == null ? List.<FluidView.VesselNozzle>of() : tank.nozzles();
        Double oilVolume = null;
        for (var tap : taps) {
            if (tap.role() != Role.FEED) continue;
            var sample = readings.stream().filter(tap::matches).findFirst().orElse(null);
            if (sample != null && sample.entering() != null) oilVolume = oil.apply(sample.entering());
        }
        var input = new ReactorColumn.Input(page, injects, column, oilVolume);

        int wells = spec.wells().length;
        double[] values = new double[wells];
        var tags = new ArrayList<String>();
        var wellTips = new ArrayList<List<String>>();
        String unit = u.temperatureSymbol();
        for (int j = 0; j < wells; j++) {
            int at = reading[j];
            // A cycle with no intake reads no thermowell: the page then gives none, or its mark of 0 K, never a temperature.
            Double kelvin = page == null || at >= page.wellKelvin().length ? null : ReactorColumn.kelvin(page.wellKelvin()[at]);
            values[j] = kelvin == null ? Double.NaN : u.temperatureValue(kelvin);
            String tag = tag(j);
            tags.add(tag);
            wellTips.add(List.of(tag, texts.get(KEY + "depth", u.number(spec.wells()[j])),
                    kelvin == null ? texts.get(KEY + "no_reading") : u.temperature(kelvin) + " " + unit));
        }
        var zoneTips = new ArrayList<List<String>>();
        var bedZones = new ArrayList<ReactorFigure.BedZone>();
        int[] colours = new int[zones];
        for (int z = 0; z < zones; z++) {
            var zone = column.get(z);
            colours[z] = zone.colour();
            String name = texts.get("device_group.reactor_zone", z + 1);
            String catalyst = zone.kilograms() <= 0 ? texts.get("reactor.empty") : zone.design() == null ? "—" : zone.design();
            Double rise = page == null || z >= page.zoneRise().length ? null : page.zoneRise()[z];
            String riseText = rise == null ? "—" : u.number(rise) + " K";
            zoneTips.add(List.of(name, catalyst, texts.get(KEY + "height", u.number(spec.zones()[z])), texts.get(KEY + "rise", riseText)));
            var state = zone.kilograms() <= 0 ? null : zone.state();
            Double activity = state == null ? null : state.activity();
            bedZones.add(new ReactorFigure.BedZone(name, catalyst, zone.colour(), riseText, activity, activity == null ? "—" : u.number(100 * activity) + " %"));
        }
        var figure = new ReactorFigure.Input(spec, colours, tags, values, unit, wellTips, zoneTips, texts.get(KEY + "waiting"));
        var bed = new ReactorFigure.Bed(texts.get(KEY + "rise_head"), texts.get(KEY + "activity_head"), bedZones);

        var sources = new ArrayList<OverviewSample>();
        sources.add(new OverviewSample(BED, BED, texts.get(KEY + "bed"), false, false, null));
        for (var tap : taps) {
            var sample = readings.stream().filter(tap::matches).findFirst().orElse(null);
            String label = names.get("vessel.role." + tap.role().name().toLowerCase(Locale.ROOT));
            VesselOverviewData.addSources(sources, tap.key(), label, sample, texts, tap.role() != Role.EFFLUENT);
        }
        return new Overview(figure, bed, input, List.copyOf(sources));
    }

    /**
     * Zone {@code z}'s state as {@code page} carries it, or null where it carries none. The activity and the mouths' fill are the
     * last cycle's: none before it, and none where the page marks a value it does not know with 0 (a sulfided catalyst whose
     * mouths are open has sites, so its 0 is that mark: a catalyst loaded since the table in force was solved).
     */
    private static ReactorColumn.@Nullable State state(FluidView.@Nullable Reactor page, int z) {
        if (page == null || z >= page.zoneSulfided().length || z >= page.zoneSintered().length || z >= page.zoneCoke().length) return null;
        double sulfided = page.zoneSulfided()[z], sintered = page.zoneSintered()[z];
        boolean read = z < page.zoneActivity().length && z < page.zoneMouthFill().length;
        double sites = read ? page.zoneActivity()[z] : 0, fill = read ? page.zoneMouthFill()[z] : 0;
        if (sites == 0 && fill == 0 && sulfided > 0 && sintered < 1) read = false;
        return new ReactorColumn.State(read ? sites : null, sulfided, read ? fill : null, sintered, page.zoneCoke()[z]);
    }

    /**
     * The oil in a stream of {@code moles} (by phase, then by component) as a standard liquid volume, m³ per kg of the whole
     * stream: each petroleum cut at its standard density in {@code catalog}'s network package, as the bed's thermo counts it
     * ({@code EngineBedThermo.standardDensity}); {@code weights} kg/mol. Null where the stream holds no cut.
     */
    public static @Nullable Double oilVolume(double[][] moles, List<String> components, List<Double> weights, MaterialCatalog catalog) {
        var pack = catalog.requirePackage(FluidMaterialCatalog.networkPackage(catalog));
        double mass = 0, volume = 0;
        for (int i = 0; i < components.size(); i++) {
            double m = 0;
            for (var phase : moles) if (i < phase.length) m += phase[i] * weights.get(i);
            mass += m;
            int k = pack.components().indexOf(components.get(i));
            if (m > 0 && k >= 0 && catalog.name(components.get(i)).kind().equals("petroleum_fraction")) volume += m / pack.properties().get(k).density();
        }
        return volume > 0 && mass > 0 ? volume / mass : null;
    }

    /**
     * A zone's colour on the strip: its design's place among the zones' designs above it (one colour a design), or the first
     * colour for a zone that holds catalyst whose design the view does not name; -1 for an empty zone.
     */
    private static int colour(@Nullable String design, double kilograms, List<ReactorColumn.Zone> above) {
        if (kilograms <= 0) return -1;
        if (design == null) return 0;
        var seen = new ArrayList<String>();
        for (var zone : above) if (zone.design() != null && !seen.contains(zone.design())) seen.add(zone.design());
        int at = seen.indexOf(design);
        return at >= 0 ? at : seen.size();
    }
}
