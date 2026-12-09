package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.BoilerColumn;
import com.wormzjl.icheme.client.gui.common.BoilerFigure;
import com.wormzjl.icheme.client.gui.common.BoilerFigure.Fitting;
import com.wormzjl.icheme.client.gui.common.BoilerFigure.Flow;
import com.wormzjl.icheme.client.gui.common.BoilerFigure.Way;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn.Texts;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.equipment.BoilerElevation;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * A shell boiler's or a steam kettle's Overview (batch 2026-12-09-boiler-revision, D5), on {@code FurnaceOverviewData}'s
 * pattern: its figure ({@link BoilerFigure}) from the shape's elevation and nozzles, the view's {@link FluidView.Boiler} and
 * its supply; its composition sources (the drum's inventory, then each shell nozzle's accepted sample by its cell and face).
 * No Minecraft classes: the screen and the render tool build the same overview.
 */
public final class BoilerOverviewData {
    private static final String KEY = "boiler_figure.";
    /** The hopper's fill: the items in the three fuel slots over three stacks. */
    private static final int STACK = 3 * 64;

    private final BoilerFigure.Kind kind;
    private final @Nullable String heater;
    private final BoilerElevation elevation;
    private final List<Tap> taps;

    /** A placed nozzle: its sample key, role, absolute cell and face name, and its line in the elevation. */
    private record Tap(String key, Role role, int x, int y, int z, String face, double rootZ, double rootY, Way way, double end) {
        boolean matches(FluidView.VesselNozzle sample) {
            var at = sample.cell();
            return x == at.x() && y == at.y() && z == at.z() && face.equals(sample.face().name());
        }
    }

    /** The figure's input and the composition sources, in the ‹ › order. */
    public record Overview(BoilerFigure.Input figure, List<OverviewSample> sources) {}

    /** Whether this shape draws the boiler figure: a shell boiler, or a kettle in steam service. */
    public static boolean supports(@Nullable EquipmentShape shape) {
        return shape != null && (shape.kind() == Kind.SHELL_BOILER || shape.kind() == Kind.KETTLE && shape.steamService());
    }

    /** The overview of {@code shape}, its structure's origin at ({@code ox}, {@code oy}, {@code oz}). */
    public BoilerOverviewData(EquipmentShape shape, int ox, int oy, int oz) {
        if (!supports(shape)) throw new IllegalArgumentException("Expected a shell boiler or a steam kettle");
        boolean boiler = shape.kind() == Kind.SHELL_BOILER;
        kind = boiler ? BoilerFigure.Kind.SHELL_BOILER : BoilerFigure.Kind.KETTLE;
        heater = boiler ? shape.boilerHeater().name() : null;
        elevation = BoilerElevation.of(shape);
        var nozzles = shape.nozzles();
        var taps = new ArrayList<Tap>();
        for (var port : ShapeRasterizer.ports(shape)) {
            var nozzle = nozzles.get(port.nozzle());
            String face = face(port.dx(), port.dy(), port.dz());
            if (face == null) continue;
            var base = nozzle.base();
            Way way = switch (nozzle.axis()) {
                case 1 -> nozzle.sign() > 0 ? Way.UP : Way.DOWN;
                case 2 -> nozzle.sign() > 0 ? Way.REAR : Way.FRONT;
                default -> Way.ACROSS;
            };
            double end = switch (way) {
                case UP, DOWN -> base[1] + nozzle.sign() * nozzle.length();
                case FRONT, REAR -> base[2] + nozzle.sign() * nozzle.length();
                case ACROSS -> Double.NaN;
            };
            var cell = port.cell();
            taps.add(new Tap(port.nozzle() + "/" + face, nozzle.role(), ox + cell.x(), oy + cell.y(), oz + cell.z(), face,
                    base[2], base[1], way, end));
        }
        this.taps = List.copyOf(taps);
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

    public BoilerElevation elevation() { return elevation; }

    /**
     * The overview of {@code view} ({@code null} before the first delivery); {@code reliefSet} the fitted safety valve's set, Pa
     * (0 for none: the controls' relief); {@code u} the player's units; {@code texts} under {@code gui.icheme.fluid.},
     * {@code names} under {@code gui.icheme.}.
     */
    public Overview view(@Nullable FluidView view, double reliefSet, BoilerColumn.Units u, Texts texts, Texts names) {
        var page = view == null ? null : view.boiler();
        var tank = view == null ? null : view.tank();
        var readings = tank == null ? List.<FluidView.VesselNozzle>of() : tank.nozzles();
        var heat = view == null ? null : view.heat();
        var sources = new ArrayList<OverviewSample>();
        sources.add(new OverviewSample(VesselOverviewData.INVENTORY, VesselOverviewData.INVENTORY, texts.get("overview.inventory"),
                true, tank != null, null));
        var ports = new ArrayList<BoilerFigure.Port>();
        for (var tap : taps) {
            boolean tube = tap.role() == Role.TUBE_INLET || tap.role() == Role.TUBE_OUTLET;
            String caption = caption(tap.role(), texts);
            String label = caption.isEmpty() ? names.get("vessel.role." + tap.role().name().toLowerCase(java.util.Locale.ROOT)) : caption;
            Flow flow;
            var tooltip = new ArrayList<String>();
            tooltip.add(label);
            if (tube) {
                // The tubes' streams come from their own side's island: the pool's heat record carries them.
                var port = heat == null ? null : heat.port(tap.role().name());
                flow = port == null ? Flow.UNAVAILABLE : port.massFlow() == 0 ? Flow.IDLE : tap.role() == Role.TUBE_INLET ? Flow.IN : Flow.OUT;
                tooltip.add(status(flow, port == null ? 0 : Math.abs(port.massFlow()), u, texts));
            } else {
                var reading = readings.stream().filter(tap::matches).findFirst().orElse(null);
                double rate = 0;
                if (reading == null) flow = Flow.UNAVAILABLE;
                else if (reading.entering() != null) { flow = Flow.IN; rate = reading.entering().massFlow(); }
                else if (reading.leaving() != null) { flow = Flow.OUT; rate = reading.leaving().massFlow(); }
                else flow = Flow.IDLE;
                tooltip.add(status(flow, Math.abs(rate), u, texts));
                var sample = reading == null ? null : reading.entering() != null ? reading.entering() : reading.leaving();
                if (sample != null) {
                    if (sample.temperature() != null) tooltip.add(u.temperature(sample.temperature()) + " " + u.temperatureSymbol());
                    if (sample.pressure() != null) tooltip.add(trim(u.pressure(sample.pressure())) + " " + u.pressureSymbol());
                }
                VesselOverviewData.addSources(sources, tap.key(), label, reading, texts);
            }
            ports.add(new BoilerFigure.Port(tap.key(), caption, tap.rootZ(), tap.rootY(), tap.way(), tap.end(), fitting(tap.role()), flow, tooltip));
        }
        var spout = elevation.piece(BoilerElevation.Kind.ASH_SPOUT);
        if (spout != null)
            ports.add(new BoilerFigure.Port("ash", texts.get(KEY + "caption.ash"), (spout.z0() + spout.z1()) / 2, spout.y0(), Way.DOWN,
                    Double.NaN, Fitting.NONE, Flow.IDLE, List.of(texts.get(KEY + "caption.ash"), texts.get(KEY + "ash.hint"))));

        String p = u.pressureSymbol(), t = u.temperatureSymbol();
        String pressure = page == null || page.pressure() == null ? "—" : trim(u.pressure(page.pressure())) + " " + p;
        String temperature = page == null || page.temperature() == null ? "—" : u.temperature(page.temperature()) + " " + t;
        String level = page == null || page.level() == null ? "—" : u.number(page.level()) + " m";
        String set = page == null ? "—" : u.number(page.levelSet()) + " m";
        double station = elevation.station(), bottom = elevation.bottom(), d = elevation.diameter();
        var instruments = new ArrayList<BoilerFigure.Instrument>();
        // Each hover leads with its tag: at page scale the tag may not fit beside its bubble.
        instruments.add(new BoilerFigure.Instrument("pt", texts.get(KEY + "pt"), station, bottom + d, Way.UP,
                List.of(texts.get(KEY + "pt"), texts.get(KEY + "pt.hint"), pressure)));
        double levelAt = page == null ? .8 * d : page.levelSet();
        instruments.add(new BoilerFigure.Instrument("lt", texts.get(KEY + "lt"), station, bottom + levelAt, Way.FRONT,
                List.of(texts.get(KEY + "lt"), texts.get(KEY + "lt.hint"), texts.get(KEY + "level", level, set))));
        // No temperature probe: the drum's water is at saturation at its pressure, and the composition pane gives it.

        Double relieving = page == null ? null : page.relieving();
        boolean lifting = relieving != null && relieving > 0;
        BoilerFigure.Relief relief = null;
        String reliefSetText = trim(u.pressure(reliefSet)) + " " + p;
        if (reliefSet > 0 && Double.isFinite(elevation.relief())) {
            var tip = new ArrayList<>(List.of(texts.get(KEY + "psv"), texts.get(KEY + "psv.hint", reliefSetText)));
            if (lifting) tip.add(texts.get(KEY + "relieving", u.flow(relieving) + " " + u.flowSymbol()));
            relief = new BoilerFigure.Relief(texts.get(KEY + "psv"), elevation.relief(), lifting, tip);
        }

        var readouts = new ArrayList<BoilerFigure.Readout>();
        if (page == null) readouts.add(new BoilerFigure.Readout(texts.get(KEY + "waiting"), Palette.MUTED));
        else {
            // Two readouts at most; the safety valve's set and its lift are its tag's colour and its hover.
            readouts.add(new BoilerFigure.Readout(texts.get(KEY + "readout.pt", pressure), Palette.TEXT));
            readouts.add(new BoilerFigure.Readout(texts.get(KEY + "readout.lt", level, set), Palette.TEXT));
        }

        var supply = page == null ? null : page.supply();
        var tips = new EnumMap<BoilerElevation.Kind, List<String>>(BoilerElevation.Kind.class);
        Double hopper = null, buffer = null, ashPit = null;
        // The damper's, burners' or heater's switch (C): its state leads the heater's hover.
        String switched = page == null || heater == null ? null
                : texts.get(KEY + "switch", texts.get("boiler_switch." + heater.toLowerCase(java.util.Locale.ROOT)),
                texts.get(page.on() ? "heat_switch.on" : "heat_switch.off"));
        if ("SOLID".equals(heater)) {
            // Full at three stacks of 64; a datapack item stacking to 99 (three slots, 297) stays full.
            hopper = supply == null ? null : Math.min(1.0, supply.fuelCount() / (double) STACK);
            var hint = new ArrayList<String>();
            hint.add(texts.get(KEY + "hopper.hint"));
            if (switched != null) hint.add(switched);
            if (supply != null) {
                hint.add(supply.fuel().isEmpty() ? texts.get("still_fuel.empty") : texts.get(KEY + "hopper.items", supply.fuelCount(), u.itemName(supply.fuel())));
                double left = supply.fuelStock() + supply.burning();
                double draw = page.firing() == null ? 0 : FluidDeviceSpec.Heater.SOLID.drawn(page.firing());
                if (draw > 0) hint.add(texts.get(KEY + "fuel_left", u.number(left / draw / 60)));
            }
            tips.put(BoilerElevation.Kind.HOPPER, hint);
            ashPit = supply == null ? null : supply.ash();
            var pit = new ArrayList<>(List.of(texts.get(KEY + "ash_pit.hint")));
            if (ashPit != null) pit.add(texts.get(KEY + "ash_fill", u.number(100 * ashPit)));
            tips.put(BoilerElevation.Kind.ASH_DOOR, pit);
        }
        if ("FUEL".equals(heater)) {
            buffer = supply == null ? null : supply.buffer();
            var hint = new ArrayList<>(List.of(texts.get(KEY + "burner.hint")));
            if (switched != null) hint.add(switched);
            if (buffer != null) hint.add(texts.get(KEY + "buffer", u.number(100 * buffer)));
            if (supply != null && supply.fuelFlow() != null) hint.add(texts.get(KEY + "fuel_flow", u.flow(supply.fuelFlow()) + " " + u.flowSymbol()));
            tips.put(BoilerElevation.Kind.BURNER, hint);
        }
        if ("ELECTRIC".equals(heater)) {
            var hint = new ArrayList<>(List.of(texts.get(KEY + "elements.hint")));
            if (switched != null) hint.add(switched);
            if (supply != null && supply.stored() != null) hint.add(texts.get(KEY + "stored", u.number(supply.stored() / 1e6)));
            tips.put(BoilerElevation.Kind.ELEMENTS, hint);
        }
        if (kind == BoilerFigure.Kind.KETTLE) {
            tips.put(BoilerElevation.Kind.WEIR, List.of(texts.get(KEY + "weir.hint")));
            tips.put(BoilerElevation.Kind.CHANNEL, List.of(texts.get(KEY + "channel.hint")));
        }
        // The furnace glows while it fires: switched on, and firing at the last cycle.
        Boolean firing = page == null || heater == null || page.firing() == null ? null : page.on() && page.firing() > 0;
        var words = new BoilerFigure.Texts(texts.get(KEY + "steam"), texts.get(KEY + "water"),
                List.of(texts.get(KEY + "water"), texts.get(KEY + "level", level, set), texts.get("overview.bottom_datum")),
                List.of(texts.get(KEY + "steam"), pressure, temperature));
        var figure = new BoilerFigure.Input(kind, elevation, ports, instruments, relief, page == null ? null : page.level(),
                page == null ? null : page.levelSet(), firing, hopper, ashPit, buffer, tips, readouts, words);
        return new Overview(figure, List.copyOf(sources));
    }

    /** A number as the pane writes it, its trailing zeros dropped (10.170000 reads 10.17). */
    static String trim(String number) {
        if (number.indexOf('.') < 0 || number.indexOf('e') >= 0 || number.indexOf('E') >= 0) return number;
        int end = number.length();
        while (end > 0 && number.charAt(end - 1) == '0') end--;
        if (end > 0 && number.charAt(end - 1) == '.') end--;
        return number.substring(0, end);
    }

    private static String caption(Role role, Texts texts) {
        return switch (role) {
            case FEEDWATER, FEED -> texts.get(KEY + "caption.feed_water");
            case VAPOUR_OUTLET -> texts.get(KEY + "caption.steam");
            case DRAIN, LIQUID_OUTLET -> texts.get(KEY + "caption.blowdown");
            case FUEL -> texts.get(KEY + "caption.fuel");
            default -> "";
        };
    }

    private static Fitting fitting(Role role) {
        return switch (role) {
            case FEEDWATER, FEED, DRAIN, LIQUID_OUTLET -> Fitting.CONTROL_VALVE;
            case VAPOUR_OUTLET -> Fitting.STOP_VALVE;
            case FUEL -> Fitting.FUEL_TRAIN;
            default -> Fitting.NONE;
        };
    }

    private static String status(Flow flow, double rate, BoilerColumn.Units u, Texts texts) {
        return switch (flow) {
            case UNAVAILABLE -> texts.get("overview.waiting");
            case IDLE -> texts.get("overview.no_flow");
            case IN, OUT -> texts.get(flow == Flow.IN ? "overview.direction_in" : "overview.direction_out",
                    u.flow(rate) + " " + u.flowSymbol());
        };
    }
}
