package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/**
 * A built trickle-bed reactor's door columns (batch 2026-12-11-catalyst-trickle-bed, W4.6; CATALYST_SCREENS_PLAN.md 4, the owner's
 * option B): the Overview's Readings, Zones and Quench valves; the Quench page's sets; the Catalyst page's zones with their state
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
    /** The Quench page's sets' keys: the outlet's, and a valve's by its tag's number (from 1). */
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
     * ({@code Activity.sites}), the sulfided share, the share of its open pores the metals fill ({@code Activity.covered}) and the
     * sintered share.
     */
    public record State(double activity, double sulfided, double metals, double sintered) {
        public State {
            activity = clamp(activity);
            sulfided = clamp(sulfided);
            metals = clamp(metals);
            sintered = clamp(sintered);
        }
    }

    /**
     * A zone as the pages show it: its catalyst, kg (a fact, published); its design's name and its state (null where the view does
     * not carry them); its colour on the strip, an index into {@link ReactorElevation#stroke} (-1: no catalyst).
     */
    public record Zone(double kilograms, @Nullable String design, @Nullable State state, int colour) {}

    /**
     * What the pages read: the published page (null before the first view); which distributor injects quench, one under each zone
     * but the last (the shape's, so it holds before the first view); each zone, top first.
     */
    public record Input(FluidView.@Nullable Reactor page, boolean[] injects, List<Zone> zones) {
        public Input {
            injects = injects.clone();
            zones = List.copyOf(zones);
            if (injects.length != Math.max(0, zones.size() - 1)) throw new IllegalArgumentException("one distributor under each zone but the last");
        }

        @Override public boolean[] injects() { return injects.clone(); }

        /** The valves' tags' numbers, by distributor: FV-1 the first that injects; 0 for one that does not. */
        public int[] valves() {
            int[] out = new int[injects.length];
            int n = 0;
            for (int k = 0; k < injects.length; k++) out[k] = injects[k] ? ++n : 0;
            return out;
        }
    }

    /** A valve's tag: FV- and its number (W4.1's handle index). */
    public static String tag(int valve) {
        return "FV-" + valve;
    }

    /**
     * The Overview's door rows: Readings (the bed's mean, its pressure drop, the feed and the hydrogen, the sulfur and nitrogen
     * removed), Zones (each zone's rise and average temperature) and Quench valves (each valve's set and flow). The screen adds the
     * fitted valves and the wall's Corrosion after them.
     */
    public static List<Column.Row> overview(Input in, Units u, HeatControlColumn.Texts t) {
        var page = in.page();
        String temperature = u.temperatureSymbol();
        var readings = new ArrayList<Column.Row>();
        readings.add(meter("average", page == null || page.averageKelvin() == null ? null : u.temperature(page.averageKelvin()), temperature, t));
        readings.add(meter("pressure_drop", page == null || page.pressureDrop() == null ? null : u.pressure(page.pressureDrop()), u.pressureSymbol(), t));
        readings.add(meter("feed", page == null || page.feed() == null ? null : u.flow(page.feed()), u.flowSymbol(), t));
        readings.add(meter("hydrogen", page == null || page.hydrogen() == null ? null : u.flow(page.hydrogen()), u.flowSymbol(), t));
        readings.add(meter("sulfur_removed", page == null || page.sulfurRemoved() == null ? null : u.number(100 * page.sulfurRemoved()), "%", t));
        readings.add(meter("nitrogen_removed", page == null || page.nitrogenRemoved() == null ? null : u.number(100 * page.nitrogenRemoved()), "%", t));
        var zones = new ArrayList<Column.Row>();
        for (int z = 0; z < in.zones().size(); z++) {
            int n = z + 1;
            Double rise = page == null ? null : at(page.zoneRise(), z), mean = page == null ? null : at(page.zoneMean(), z);
            zones.add(new Column.Reading("reactor:zone_rise_" + n, t.get("reactor.zone_rise", n), rise == null ? "—" : u.number(rise), "K",
                    t.get("reactor.zone_rise.hint")));
            zones.add(new Column.Reading("reactor:zone_mean_" + n, t.get("reactor.zone_mean", n), mean == null ? "—" : u.temperature(mean), temperature,
                    t.get("reactor.zone_mean.hint")));
        }
        var valves = new ArrayList<Column.Row>();
        int[] tags = in.valves();
        for (int k = 0; k < tags.length; k++) {
            if (tags[k] == 0) continue;
            String tag = tag(tags[k]);
            Double set = page == null ? null : at(page.quenchSets(), k), flow = page == null ? null : at(page.quenchTakes(), k);
            valves.add(new Column.Reading("reactor:valve_set_" + tags[k], t.get("reactor.valve_set", tag), set == null ? "—" : u.flow(set), u.flowSymbol(),
                    t.get("reactor.valve_set.hint", k + 1)));
            valves.add(new Column.Reading("reactor:valve_flow_" + tags[k], t.get("reactor.valve_flow", tag), flow == null ? "—" : u.flow(flow), u.flowSymbol(),
                    t.get("reactor.valve_flow.hint")));
        }
        if (valves.isEmpty()) valves.add(new Column.Line(t.get("reactor.no_quench"), Palette.MUTED));
        return List.of(new Column.Group(t.get("device_group.readings"), null, readings),
                new Column.Group(t.get("device_group.reactor_zones"), t.get("device_group.reactor_zones.hint"), zones),
                new Column.Group(t.get("device_group.reactor_quench"), t.get("device_group.reactor_quench.hint"), valves));
    }

    /**
     * The Quench page's rows: the outlet pressure set, then each valve's flow set with its flow over the last cycle, as
     * {@link Column.Setting} rows on the door's LCDs.
     *
     * <p>Read-only for now ({@code canEdit} is not read yet). TODO W4.4: the sets' edit. Then a setting steps where the player may
     * edit ({@code steps} = {@code canEdit}), its − and + keys ({@code key + "-"}, {@code key + "+"}) send a queued engine event
     * through {@code FluidDeviceScreen.submit}, the setting shows the drafted value as pending until the engine's reply, and a
     * refusal is the column's last row (the panel sized with it).
     */
    public static List<Column.Row> quench(Input in, boolean canEdit, Units u, HeatControlColumn.Texts t) {
        var page = in.page();
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Group(t.get("device_group.reactor_outlet"), null, List.of(new Column.Setting(OUTLET_SET, t.get("reactor.outlet_set"),
                page == null ? "—" : u.pressure(page.outletSet()), u.pressureSymbol(), t.get("reactor.outlet_set.hint"), false))));
        int[] tags = in.valves();
        boolean any = false;
        for (int k = 0; k < tags.length; k++) {
            if (tags[k] == 0) continue;
            any = true;
            Double set = page == null ? null : at(page.quenchSets(), k), flow = page == null ? null : at(page.quenchTakes(), k);
            rows.add(new Column.Group(t.get("device_group.reactor_valve", tag(tags[k]), k + 1), t.get("device_group.reactor_valve.hint"), List.of(
                    new Column.Setting(VALVE_SET + tags[k], t.get("reactor.flow_set"), set == null ? "—" : u.flow(set), u.flowSymbol(), t.get("reactor.flow_set.hint"), false),
                    new Column.Reading("reactor:flow_" + tags[k], t.get("reactor.flow"), flow == null ? "—" : u.flow(flow), u.flowSymbol(), t.get("reactor.flow.hint")))));
        }
        if (!any) rows.add(new Column.Group(t.get("device_group.reactor_quench"), t.get("device_group.reactor_quench.hint"),
                List.of(new Column.Line(t.get("reactor.no_quench"), Palette.MUTED))));
        return VesselOverview.alignedUnits(rows);
    }

    /**
     * The Catalyst page's rows: the key that opens the loading menu (an editor's), then each zone's catalyst mass, its design's
     * name and its state as one bar set (Activity, Sulfided, Pores filled by metals, Sintered); {@code refusal} (null: none) the
     * loading menu's last refusal, the column's last row.
     */
    public static List<Column.Row> catalyst(Input in, boolean canEdit, @Nullable String refusal, Units u, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Buttons(List.of(new Column.Button(OPEN_LOADING, t.get("reactor.load"), canEdit, t.get("reactor.load.hint")))));
        for (int z = 0; z < in.zones().size(); z++) {
            var zone = in.zones().get(z);
            int n = z + 1, colour = zone.colour() < 0 ? Palette.MUTED : ReactorElevation.stroke(zone.colour());
            var items = new ArrayList<Column.Row>();
            items.add(new Column.Reading("reactor:catalyst_" + n, t.get("reactor.catalyst_mass"), u.number(zone.kilograms()), "kg", t.get("reactor.catalyst_mass.hint")));
            String design = zone.kilograms() <= 0 ? t.get("reactor.empty") : zone.design() == null ? "—" : zone.design();
            items.add(new Column.Paragraph(design, zone.kilograms() <= 0 || zone.design() == null ? Palette.MUTED : colour, t.get("reactor.design.hint")));
            var s = zone.kilograms() <= 0 ? null : zone.state();
            items.add(gauge(n, "activity", s == null ? null : s.activity(), Palette.ACCENT, u, t));
            items.add(gauge(n, "sulfided", s == null ? null : s.sulfided(), Palette.TEAL, u, t));
            items.add(gauge(n, "metals", s == null ? null : s.metals(), Palette.YELLOW, u, t));
            items.add(gauge(n, "sintered", s == null ? null : s.sintered(), Palette.RED, u, t));
            rows.add(new Column.Group(t.get("device_group.reactor_zone", n), null, items));
        }
        if (refusal != null) rows.add(new Column.Paragraph(refusal, Palette.WARN, null));
        return VesselOverview.alignedUnits(rows);
    }

    private static Column.Gauge gauge(int zone, String what, @Nullable Double share, int colour, Units u, HeatControlColumn.Texts t) {
        return new Column.Gauge("reactor:zone_" + zone + "_" + what, t.get("reactor." + what), share == null ? 0 : share, colour,
                share == null ? "—" : u.number(100 * share), "%", t.get("reactor." + what + ".hint"));
    }

    /**
     * The status line's words where the last cycle met a condition (hydrogen short, the effluent line full, a quench short), joined;
     * null where the engine's own words stand (no condition, a hold, an error, the first cycle not yet run).
     */
    public static @Nullable String status(FluidView.@Nullable Reactor page, String engineStatus, HeatControlColumn.Texts t) {
        if (page == null || page.conditions().isEmpty()) return null;
        if (engineStatus.contains("HELD") || engineStatus.contains("ERROR") || engineStatus.contains("UNBOUND") || engineStatus.contains("WAITING"))
            return null;
        var words = new ArrayList<String>();
        for (var condition : page.conditions()) words.add(t.get("reactor_condition." + condition.toLowerCase(Locale.ROOT)));
        return String.join(" · ", words);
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

    /** The Overview's panes: {@link VesselOverview#boiler}'s, the schematic glass widened to {@link #FIGURE_WIDTH} from the right glass. */
    public static VesselOverview.Layout layout(int width, int height) {
        var places = VesselOverview.boiler(width, height);
        if (places.compact() || places.figure().w() >= FIGURE_WIDTH) return places;
        int grow = Math.min(FIGURE_WIDTH - places.figure().w(), Math.max(0, places.composition().w() - 120));
        var figure = places.figure();
        var composition = places.composition();
        return new VesselOverview.Layout(places.readings(), new Rect(figure.x(), figure.y(), figure.w() + grow, figure.h()),
                new Rect(composition.x() + grow, composition.y(), composition.w() - grow, composition.h()), null, null);
    }

    /** The Quench and Catalyst pages' places: the door at the left as the Overview's readings, the glass with the vessel beside it. */
    public static AnalyserColumns.Layout pages(int width, int height) {
        return AnalyserColumns.layout(width, height);
    }
}
