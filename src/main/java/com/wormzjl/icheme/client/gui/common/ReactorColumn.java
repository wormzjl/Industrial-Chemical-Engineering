package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.fluid.EquipmentAlarm;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/**
 * A built trickle-bed reactor's door columns (batch 2026-12-11-catalyst-trickle-bed, W4.6; CATALYST_SCREENS_PLAN.md 4, the owner's
 * option B): the Overview's readings by function, its zones and its Quench valves; the Controls page's sets; the Catalyst page's zones with their state
 * as one bar set a zone (one state a zone, plan T16) and the key that opens the loading menu. Every row count comes from the
 * reactor's facts (its zones and which distributors inject), never from a reading's array, so no widget moves while the readings
 * arrive or change. No Minecraft classes: the gates and the render tool place the rows the screen draws.
 *
 * <p>The reactor only simulates (the owner, 2026-12-12): every value here is a set the player made or what the last cycle read.
 * No row holds a target or a temperature the page finds for the player.
 */
public final class ReactorColumn {
    private ReactorColumn() {}

    /** The Catalyst page's key that opens the zones' loading menu (W3.2's, the K1 thread's screen). */
    public static final String OPEN_LOADING = "reactor_catalyst_open";
    /** The Controls page's sets' keys: the outlet's, and a valve's by its tag's number (from 1). */
    public static final String OUTLET_SET = "reactor_set_outlet", VALVE_SET = "reactor_set_valve_";
    /** The Overview's wider schematic glass (option B: the vessel's strip with the live profile beside it), px. */
    public static final int FIGURE_WIDTH = 150;

    /** How the pages write their values: the boiler's units, and a temperature as a number in the player's unit for the profile. */
    public interface Units extends BoilerColumn.Units {
        /** {@code kelvin} in the player's temperature unit. */
        double temperatureValue(double kelvin);
    }

    /**
     * A zone's catalyst state as the bars show it, each a share from 0 to 1: the share of its fresh sites that still work
     * ({@code Activity.sites}), the sulfided share, the share of its pore mouths the metals fill ({@code Activity.mouthFill}) and the
     * sintered share; its coke, kg per kg of catalyst. The activity and the mouths' fill are the last cycle's (null: none has
     * read them yet); the others are the catalyst's own facts.
     */
    public record State(@Nullable Double activity, double sulfided, @Nullable Double mouthFill, double sintered, double coke) {
        public State {
            activity = activity == null ? null : Double.valueOf(clamp(activity));
            sulfided = clamp(sulfided);
            mouthFill = mouthFill == null ? null : Double.valueOf(clamp(mouthFill));
            sintered = clamp(sintered);
        }
    }

    /**
     * A zone as the pages show it: its catalyst, kg (a fact, published), and what it holds full of that design, kg (0: not known);
     * its design's name and its state (null where the view does not carry them); its colour on the strip, an index into
     * {@link ReactorElevation#stroke} (-1: no catalyst).
     */
    public record Zone(double kilograms, double capacity, @Nullable String design, @Nullable State state, int colour) {}

    /**
     * What the pages read: the published page (null before the first view); which distributor injects quench, one under each zone
     * but the last (the shape's, so it holds before the first view); each zone, top first; the feed's oil as a standard liquid
     * volume, m³ per kg of the feed (null: no feed sampled, or no oil in it).
     */
    public record Input(FluidView.@Nullable Reactor page, boolean[] injects, List<Zone> zones, @Nullable Double oilVolume) {
        public Input {
            injects = injects.clone();
            zones = List.copyOf(zones);
            if (injects.length != Math.max(0, zones.size() - 1)) throw new IllegalArgumentException("one distributor under each zone but the last");
        }

        @Override public boolean[] injects() { return injects.clone(); }

        /**
         * The valves' tags' numbers, by distributor: the distributor's place from the top (the one under zone k is k), the
         * number its REACTOR_QUENCH handle and its sets' index carry; 0 for one that does not inject (it has no valve, and its
         * number is skipped).
         */
        public int[] valves() {
            int[] out = new int[injects.length];
            for (int k = 0; k < injects.length; k++) out[k] = injects[k] ? k + 1 : 0;
            return out;
        }

        /** The flow set a controller holds distributor {@code k}'s valve at, kg/s; null for none. */
        public @Nullable Double held(int k) {
            return page == null ? null : page.held(k);
        }
    }

    /** A valve's tag: FV- and its number, its distributor's place from the top (W4.1's handle index). */
    public static String tag(int valve) {
        return "FV-" + valve;
    }

    /**
     * The Overview's door rows: Bed temperature (its inlet, its outlet and its weighted average), Pressure drop (the bed's and the
     * most its catalysts allow), Flows (the feed and the hydrogen), Conversion (the hydrogen consumed per volume of oil, the sulfur
     * and nitrogen removed), a group a zone (its temperature rise and its average temperature) and Quench valves (each valve's set, or what a controller holds it at; its flow,
     * its opening and the temperature under its distributor). The screen adds the fitted valves and the wall's Corrosion after
     * them. A quench valve has no pressure drop to show: its port takes at the set and its line fixes the pressure.
     */
    public static List<Column.Row> overview(Input in, Units u, HeatControlColumn.Texts t) {
        var page = in.page();
        String temperature = u.temperatureSymbol();
        var bed = new ArrayList<Column.Row>();
        bed.add(meter("inlet_temperature", page == null ? null : temperature(page.inletKelvin(), u), temperature, t));
        bed.add(meter("outlet_temperature", page == null ? null : temperature(page.outletKelvin(), u), temperature, t));
        bed.add(meter("average", page == null ? null : temperature(page.averageKelvin(), u), temperature, t));
        var drop = new ArrayList<Column.Row>();
        drop.add(meter("pressure_drop", page == null || page.pressureDrop() == null ? null : u.pressure(page.pressureDrop()), u.pressureSymbol(), t));
        // No bound where no zone holds a catalyst whose strength is known.
        drop.add(meter("allowed_drop", page == null ? null : page.allowedPressureDrop() == null ? t.get("reactor.no_bound") : u.pressure(page.allowedPressureDrop()), u.pressureSymbol(), t));
        var flows = new ArrayList<Column.Row>();
        flows.add(meter("feed", page == null || page.feed() == null ? null : u.flow(page.feed()), u.flowSymbol(), t));
        flows.add(meter("hydrogen", page == null || page.hydrogen() == null ? null : u.flow(page.hydrogen()), u.flowSymbol(), t));
        var conversion = new ArrayList<Column.Row>();
        conversion.add(meter("hydrogen_use", page == null || page.hydrogenPerFeed() == null || in.oilVolume() == null ? null
                : u.number(page.hydrogenPerFeed() * com.wormzjl.icheme.science.reactor.CatalystTrial.NORMAL_CUBIC_METRE / in.oilVolume()), "Nm³/m³", t));
        conversion.add(meter("sulfur_removed", page == null || page.sulfurRemoved() == null ? null : u.number(100 * page.sulfurRemoved()), "%", t));
        conversion.add(meter("nitrogen_removed", page == null || page.nitrogenRemoved() == null ? null : u.number(100 * page.nitrogenRemoved()), "%", t));
        var rows = new ArrayList<Column.Row>(List.of(new Column.Group(t.get("device_group.reactor_bed"), null, bed),
                new Column.Group(t.get("device_group.reactor_drop"), null, drop), new Column.Group(t.get("device_group.reactor_flows"), null, flows),
                new Column.Group(t.get("device_group.reactor_conversion"), null, conversion)));
        for (int z = 0; z < in.zones().size(); z++) {
            int n = z + 1;
            Double rise = page == null ? null : at(page.zoneRise(), z), mean = page == null ? null : at(page.zoneMean(), z);
            rows.add(new Column.Group(t.get("device_group.reactor_zone", n), null, List.of(
                    new Column.Reading("reactor:zone_rise_" + n, t.get("reactor.zone_rise"), rise == null ? "—" : u.number(rise), "K", t.get("reactor.zone_rise.hint")),
                    new Column.Reading("reactor:zone_mean_" + n, t.get("reactor.zone_mean"), FluidView.Reactor.kelvin(mean) == null ? "—" : u.temperature(mean), temperature,
                            t.get("reactor.zone_mean.hint")))));
        }
        var valves = new ArrayList<Column.Row>();
        int[] tags = in.valves();
        for (int k = 0; k < tags.length; k++) {
            if (tags[k] == 0) continue;
            String tag = tag(tags[k]);
            Double held = in.held(k), set = held != null ? held : page == null ? null : at(page.quenchSets(), k), flow = page == null ? null : at(page.quenchTakes(), k);
            valves.add(new Column.Reading("reactor:valve_set_" + tags[k], t.get("reactor.valve_set", tag), set == null ? "—" : u.flow(set), u.flowSymbol(),
                    hint(t.get("reactor.valve_set.hint", k + 1), held == null ? null : t.get("reactor.held"))));
            valves.add(new Column.Reading("reactor:valve_flow_" + tags[k], t.get("reactor.valve_flow", tag), flow == null ? "—" : u.flow(flow), u.flowSymbol(),
                    t.get("reactor.valve_flow.hint")));
            valves.add(new Column.Reading("reactor:valve_opening_" + tags[k], t.get("reactor.valve_opening", tag), opening(page, k, u), "%", t.get("reactor.opening.hint")));
            valves.add(new Column.Reading("reactor:valve_under_" + tags[k], t.get("reactor.valve_under", tag), under(page, k, u), temperature, t.get("reactor.under.hint", k + 1)));
        }
        if (valves.isEmpty()) valves.add(new Column.Line(t.get("reactor.no_quench"), Palette.MUTED));
        rows.add(new Column.Group(t.get("device_group.reactor_quench"), t.get("device_group.reactor_quench.hint"), valves));
        return List.copyOf(rows);
    }

    /** Distributor {@code k}'s valve's opening at the last cycle, %, or a dash. */
    private static String opening(FluidView.@Nullable Reactor page, int k, Units u) {
        Double opening = page == null ? null : at(page.quenchOpenings(), k);
        return opening == null ? "—" : u.number(100 * opening);
    }

    /** The stream's temperature under distributor {@code k} (the inlet of the zone below it), or a dash. */
    private static String under(FluidView.@Nullable Reactor page, int k, Units u) {
        String text = page == null ? null : temperature(at(page.zoneInletKelvin(), k + 1), u);
        return text == null ? "—" : text;
    }

    private static @Nullable String temperature(@Nullable Double published, Units u) {
        return FluidView.Reactor.kelvin(published) == null ? null : u.temperature(published);
    }

    /**
     * The Controls page's rows: the outlet pressure set, then each valve's flow set with its flow, its opening and the
     * temperature under its distributor at the last cycle. Where the player may edit, each set is typed (a {@link Column.Field}
     * keyed {@link #OUTLET_SET} or {@link #VALVE_SET} and the valve's number, its draft the screen's; Apply sends them all as one
     * queued edit, W4.4); a reader sees a meter in its place. A valve a controller holds ({@link Input#held}) is a meter for
     * everybody: the controller's set, its hover saying who holds it. The rows and their slots depend only on the facts,
     * {@code canEdit} and which valves a controller holds.
     */
    public static List<Column.Row> controls(Input in, boolean canEdit, Units u, HeatControlColumn.Texts t) {
        var page = in.page();
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Group(t.get("device_group.reactor_outlet"), null, List.of(set(OUTLET_SET, t.get("reactor.outlet_set"), canEdit,
                page == null ? null : u.pressure(page.outletSet()), u.pressureSymbol(), t.get("reactor.outlet_set.hint")))));
        int[] tags = in.valves();
        boolean any = false;
        for (int k = 0; k < tags.length; k++) {
            if (tags[k] == 0) continue;
            any = true;
            Double held = in.held(k), set = held != null ? held : page == null ? null : at(page.quenchSets(), k);
            Double flow = page == null ? null : at(page.quenchTakes(), k);
            rows.add(new Column.Group(t.get("device_group.reactor_valve", tag(tags[k]), k + 1), t.get("device_group.reactor_valve.hint"), List.of(
                    set(VALVE_SET + tags[k], t.get("reactor.flow_set"), canEdit && held == null, set == null ? null : u.flow(set), u.flowSymbol(),
                            hint(t.get("reactor.flow_set.hint"), held == null ? null : t.get("reactor.held"))),
                    new Column.Reading("reactor:flow_" + tags[k], t.get("reactor.flow"), flow == null ? "—" : u.flow(flow), u.flowSymbol(), t.get("reactor.flow.hint")),
                    new Column.Reading("reactor:opening_" + tags[k], t.get("reactor.opening"), opening(page, k, u), "%", t.get("reactor.opening.hint")),
                    new Column.Reading("reactor:under_" + tags[k], t.get("reactor.under"), under(page, k, u), u.temperatureSymbol(), t.get("reactor.under.hint", k + 1)))));
        }
        if (!any) rows.add(new Column.Group(t.get("device_group.reactor_quench"), t.get("device_group.reactor_quench.hint"),
                List.of(new Column.Line(t.get("reactor.no_quench"), Palette.MUTED))));
        // The standard unit width in every group clamps each group's boxes alike at every width, so they stand in one line.
        return rows;
    }

    /** A set: typed where the player may, else a meter with {@code value} (null: a dash). */
    private static Column.Row set(String key, String label, boolean typed, @Nullable String value, String unit, String hint) {
        return typed ? new Column.Field(key, label, unit, hint) : new Column.Reading("meter:" + key, label, value == null ? "—" : value, unit, hint);
    }

    private static String hint(String hint, @Nullable String more) {
        return more == null ? hint : hint + " " + more;
    }

    /**
     * The Catalyst page's rows: the key that opens the loading menu (an editor's), then each zone's catalyst mass and capacity,
     * its design's name, its state as one bar set (Activity, Sulfided, Pore mouths filled by metals, Sintered) and its coke; last,
     * a line while the reactor runs, since the loading menu moves nothing then.
     */
    public static List<Column.Row> catalyst(Input in, boolean canEdit, Units u, HeatControlColumn.Texts t) {
        String refusal = in.page() == null || !in.page().running() ? null : t.get("reactor.running");
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Buttons(List.of(new Column.Button(OPEN_LOADING, t.get("reactor.load"), canEdit, t.get("reactor.load.hint")))));
        for (int z = 0; z < in.zones().size(); z++) {
            var zone = in.zones().get(z);
            int n = z + 1, colour = zone.colour() < 0 ? Palette.MUTED : ReactorElevation.stroke(zone.colour());
            var items = new ArrayList<Column.Row>();
            items.add(new Column.Reading("reactor:catalyst_" + n, t.get("reactor.catalyst_mass"), u.number(zone.kilograms()), "kg", t.get("reactor.catalyst_mass.hint")));
            items.add(new Column.Reading("reactor:capacity_" + n, t.get("reactor.capacity"), zone.capacity() > 0 ? u.number(zone.capacity()) : "—", "kg", t.get("reactor.capacity.hint")));
            String design = zone.kilograms() <= 0 ? t.get("reactor.empty") : zone.design() == null ? "—" : zone.design();
            items.add(new Column.Paragraph(design, zone.kilograms() <= 0 || zone.design() == null ? Palette.MUTED : colour, t.get("reactor.design.hint")));
            var s = zone.kilograms() <= 0 ? null : zone.state();
            items.add(gauge(n, "activity", s == null ? null : s.activity(), Palette.ACCENT, u, t));
            items.add(gauge(n, "sulfided", s == null ? null : s.sulfided(), Palette.TEAL, u, t));
            items.add(gauge(n, "metals", s == null ? null : s.mouthFill(), Palette.YELLOW, u, t));
            items.add(gauge(n, "sintered", s == null ? null : s.sintered(), Palette.RED, u, t));
            items.add(new Column.Reading("reactor:coke_" + n, t.get("reactor.coke"), s == null ? "—" : u.number(100 * s.coke()), "wt%", t.get("reactor.coke.hint")));
            rows.add(new Column.Group(t.get("device_group.reactor_zone", n), null, items));
        }
        // Its room is kept while there is none, so no row moves as it comes and goes.
        rows.add(refusal == null ? new Column.Gap(Column.Metrics.COMPACT.line()) : new Column.Paragraph(refusal, Palette.MUTED, t.get("reactor.load.hint")));
        return VesselOverview.alignedUnits(rows);
    }

    private static Column.Gauge gauge(int zone, String what, @Nullable Double share, int colour, Units u, HeatControlColumn.Texts t) {
        return new Column.Gauge("reactor:zone_" + zone + "_" + what, t.get("reactor." + what), share == null ? 0 : share, colour,
                share == null ? "—" : u.number(100 * share), "%", t.get("reactor." + what + ".hint"));
    }

    /**
     * What the status line says of a reactor, the gravest first, as the line shows its start where it is cut: what its table
     * notes ({@code BedTable.Notice}) and what its last cycle met ({@code BedCycle.Condition}), by name. First what harms the
     * catalyst or the bed, then what keeps the whole bed from converting, then what lowers its conversion, then what a line or a
     * valve holds back, then the notes.
     */
    static final List<String> GRAVEST = List.of("EXCURSION", "PRESSURE_DROP_HIGH", "BURNING", "OXYGEN_BURNS", "NO_SET_PRESSURE", "NO_CATALYST", "CYCLE_FAILED",
            "TABLE_REFUSED", "TABLE_WAITING", "CATALYST_PLUGGED", "NOT_SULFIDED", "DRY_ZONE",
            "HYDROGEN_SHORT", "EFFLUENT_FULL", "QUENCH_SHORT", "SHIFT_BOUNDED", "LOW_WETTING", "SOLUBILITY_EXTRAPOLATED");

    /**
     * The status line's words for the reactor's table and its last cycle ({@link #GRAVEST}, each a line of its own: an alarm's
     * under {@code status.}, any other's under {@code reactor_condition.}), joined; null where the engine's own words stand
     * (nothing to say, a hold, an error, the first cycle not yet run: {@code WAITING:}, not the reactor's own waits).
     */
    public static @Nullable String status(FluidView.@Nullable Reactor page, String engineStatus, HeatControlColumn.Texts t) {
        if (page == null || page.conditions().isEmpty() && page.tableNotices().isEmpty()) return null;
        if (engineStatus.contains("HELD") || engineStatus.contains("ERROR") || engineStatus.contains("UNBOUND") || engineStatus.startsWith("WAITING:"))
            return null;
        var words = new ArrayList<String>();
        for (var name : GRAVEST)
            if (page.tableNotices().contains(name) || page.conditions().contains(name))
                words.add(t.get((EquipmentAlarm.REACTOR.stream().anyMatch(alarm -> alarm.name().equals(name)) ? "status." : "reactor_condition.") + name.toLowerCase(Locale.ROOT)));
        return words.isEmpty() ? null : String.join(" · ", words);
    }

    /** {@code values[i]}, or null where the array holds no such entry (before the first cycle, or a table not yet in force). */
    static @Nullable Double at(double[] values, int i) {
        return i < values.length ? values[i] : null;
    }

    private static double clamp(double share) {
        return Double.isFinite(share) ? Math.max(0, Math.min(1, share)) : 0;
    }

    private static Column.Reading meter(String key, @Nullable String value, String unit, HeatControlColumn.Texts t) {
        return new Column.Reading("reactor:" + key, t.get("reactor." + key), value == null ? "—" : value, unit, t.get("reactor." + key + ".hint"));
    }

    /** The Overview's panes: {@link VesselOverview#boiler}'s, the schematic glass widened up to {@link #FIGURE_WIDTH} by what the right glass can spare. */
    public static VesselOverview.Layout layout(int width, int height) {
        var places = VesselOverview.boiler(width, height);
        if (places.compact() || places.figure().w() >= FIGURE_WIDTH) return places;
        int grow = Math.min(FIGURE_WIDTH - places.figure().w(), Math.max(0, places.composition().w() - VesselOverview.COMPOSITION_LEAST));
        var figure = places.figure();
        var composition = places.composition();
        return new VesselOverview.Layout(places.readings(), new Rect(figure.x(), figure.y(), figure.w() + grow, figure.h()),
                new Rect(composition.x() + grow, composition.y(), composition.w() - grow, composition.h()), null, null);
    }

    /** The Controls and Catalyst pages' places: the door at the left as the Overview's readings, the glass with the vessel beside it. */
    public static AnalyserColumns.Layout pages(int width, int height) {
        return AnalyserColumns.layout(width, height);
    }
}
