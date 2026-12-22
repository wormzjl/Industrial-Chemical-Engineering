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

        /** {@link #valves}, 0 too for one a controller holds: the valves whose flow set the player steps now. */
        public int[] steppable() {
            int[] out = valves();
            for (int k = 0; k < out.length; k++) if (held(k) != null) out[k] = 0;
            return out;
        }

        /** The flow set a controller holds distributor {@code k}'s valve at, kg/s; null for none. */
        public @Nullable Double held(int k) {
            return page == null ? null : page.held(k);
        }
    }

    /** A published temperature, K, or null where the page gives none: null, not finite, or its mark of 0 K (a value that was not finite). */
    public static @Nullable Double kelvin(@Nullable Double published) {
        return published != null && Double.isFinite(published) && published > 0 ? published : null;
    }

    /** A valve's tag: FV- and its number, its distributor's place from the top (W4.1's handle index). */
    public static String tag(int valve) {
        return "FV-" + valve;
    }

    /**
     * The Overview's door rows: Readings (the bed's inlet, outlet and mean temperature, its pressure drop and the most its
     * catalysts allow, the feed and the hydrogen, the hydrogen consumed per volume of oil, the sulfur and nitrogen removed), Zones
     * (each zone's rise and average temperature) and Quench valves (each valve's set, or what a controller holds it at; its flow,
     * its opening and the temperature under its distributor). The screen adds the fitted valves and the wall's Corrosion after
     * them. A quench valve has no pressure drop to show: its port takes at the set and its line fixes the pressure.
     */
    public static List<Column.Row> overview(Input in, Units u, HeatControlColumn.Texts t) {
        var page = in.page();
        String temperature = u.temperatureSymbol();
        var readings = new ArrayList<Column.Row>();
        readings.add(meter("inlet_temperature", page == null ? null : temperature(page.inletKelvin(), u), temperature, t));
        readings.add(meter("outlet_temperature", page == null ? null : temperature(page.outletKelvin(), u), temperature, t));
        readings.add(meter("average", page == null ? null : temperature(page.averageKelvin(), u), temperature, t));
        readings.add(meter("pressure_drop", page == null || page.pressureDrop() == null ? null : u.pressure(page.pressureDrop()), u.pressureSymbol(), t));
        // No bound where no zone holds a catalyst whose strength is known.
        readings.add(meter("allowed_drop", page == null ? null : page.allowedPressureDrop() == null ? t.get("reactor.no_bound") : u.pressure(page.allowedPressureDrop()), u.pressureSymbol(), t));
        readings.add(meter("feed", page == null || page.feed() == null ? null : u.flow(page.feed()), u.flowSymbol(), t));
        readings.add(meter("hydrogen", page == null || page.hydrogen() == null ? null : u.flow(page.hydrogen()), u.flowSymbol(), t));
        readings.add(meter("hydrogen_use", page == null || page.hydrogenPerFeed() == null || in.oilVolume() == null ? null
                : u.number(page.hydrogenPerFeed() * com.wormzjl.icheme.science.reactor.CatalystTrial.NORMAL_CUBIC_METRE / in.oilVolume()), "Nm³/m³", t));
        readings.add(meter("sulfur_removed", page == null || page.sulfurRemoved() == null ? null : u.number(100 * page.sulfurRemoved()), "%", t));
        readings.add(meter("nitrogen_removed", page == null || page.nitrogenRemoved() == null ? null : u.number(100 * page.nitrogenRemoved()), "%", t));
        var zones = new ArrayList<Column.Row>();
        for (int z = 0; z < in.zones().size(); z++) {
            int n = z + 1;
            Double rise = page == null ? null : at(page.zoneRise(), z), mean = page == null ? null : at(page.zoneMean(), z);
            zones.add(new Column.Reading("reactor:zone_rise_" + n, t.get("reactor.zone_rise", n), rise == null ? "—" : u.number(rise), "K",
                    t.get("reactor.zone_rise.hint")));
            zones.add(new Column.Reading("reactor:zone_mean_" + n, t.get("reactor.zone_mean", n), kelvin(mean) == null ? "—" : u.temperature(mean), temperature,
                    t.get("reactor.zone_mean.hint")));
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
        return List.of(new Column.Group(t.get("device_group.readings"), null, readings),
                new Column.Group(t.get("device_group.reactor_zones"), t.get("device_group.reactor_zones.hint"), zones),
                new Column.Group(t.get("device_group.reactor_quench"), t.get("device_group.reactor_quench.hint"), valves));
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
        return kelvin(published) == null ? null : u.temperature(published);
    }

    /** A step of a quench valve's flow set, kg/s (Shift: five). */
    public static final double FLOW_STEP = .1;

    /**
     * The sets a queued edit asks (W4.4), shown on the Quench page's LCDs until the engine's reply: the outlet set, Pa absolute;
     * each distributor's quench flow set, kg/s, top first (0 for one that does not inject).
     */
    public record Sets(double outlet, double[] quench) {
        public Sets {
            quench = quench.clone();
        }

        @Override public double[] quench() { return quench.clone(); }
    }

    /**
     * The sets after a press of stepper {@code action} (a Quench page setting's key with its {@code -} or {@code +}) on
     * {@code from}, {@code valves} the numbers of the valves the player steps ({@link Input#steppable}); five steps with {@code shift}. A flow
     * set stays at 0 or more (the engine cuts it to its valve's capacity). The outlet set is typed, not stepped ({@link #quench}).
     * Null where {@code action} is no stepper of this page.
     */
    public static @Nullable Sets step(String action, Sets from, int[] valves, boolean shift) {
        if (action.length() < 2) return null;
        char sign = action.charAt(action.length() - 1);
        if (sign != '-' && sign != '+') return null;
        String key = action.substring(0, action.length() - 1);
        int steps = (sign == '+' ? 1 : -1) * (shift ? 5 : 1);
        double[] quench = from.quench();
        if (!key.startsWith(VALVE_SET)) return null;
        int tag;
        try {
            tag = Integer.parseInt(key.substring(VALVE_SET.length()));
        } catch (NumberFormatException notAValve) {
            return null;
        }
        for (int k = 0; k < valves.length && k < quench.length; k++)
            if (valves[k] == tag && tag > 0) {
                quench[k] = Math.max(0, Math.round((quench[k] + steps * FLOW_STEP) * 1e3) / 1e3);
                return new Sets(from.outlet(), quench);
            }
        return null;
    }

    /** The Quench page's rows with no edit queued. */
    public static List<Column.Row> quench(Input in, boolean canEdit, Units u, HeatControlColumn.Texts t) {
        return quench(in, canEdit, null, u, t);
    }

    /**
     * The Quench page's rows: the outlet pressure set, typed (a {@link Column.Field} keyed {@link #OUTLET_SET}, its draft the
     * screen's, sent on Apply or Enter) where the player may edit and a meter where not; then each valve's flow set, a
     * {@link Column.Setting} on the door's LCD, with its flow, its opening and the temperature under its distributor at the last
     * cycle. Where the player may edit each flow set steps: its − and + keys ({@code key + "-"}, {@code key + "+"}) send a queued
     * engine event (W4.4), and {@code pending} (null: none) the sets the latest queued edit asks, shown on the LCDs, the hover
     * saying it waits, until the engine's reply. A valve a controller holds ({@link Input#held}) shows the controller's set, its
     * hover saying who holds it, and steps for nobody. A reader sees the same rows, in line, with no steppers. The rows and their
     * slots depend only on the facts, {@code canEdit} and which valves a controller holds.
     */
    public static List<Column.Row> quench(Input in, boolean canEdit, @Nullable Sets pending, Units u, HeatControlColumn.Texts t) {
        var page = in.page();
        var rows = new ArrayList<Column.Row>();
        String waits = pending == null ? null : t.get("reactor.set_pending");
        Double outlet = pending != null ? Double.valueOf(pending.outlet()) : page == null ? null : page.outletSet();
        String outletHint = hint(t.get("reactor.outlet_set.hint"), waits);
        rows.add(new Column.Group(t.get("device_group.reactor_outlet"), null, List.of(canEdit
                ? new Column.Field(OUTLET_SET, t.get("reactor.outlet_set"), u.pressureSymbol(), outletHint)
                : new Column.Reading("meter:" + OUTLET_SET, t.get("reactor.outlet_set"), outlet == null ? "—" : u.pressure(outlet), u.pressureSymbol(), outletHint))));
        int[] tags = in.valves();
        boolean any = false;
        for (int k = 0; k < tags.length; k++) {
            if (tags[k] == 0) continue;
            any = true;
            Double held = in.held(k), set = held != null ? held : pending != null ? at(pending.quench(), k) : page == null ? null : at(page.quenchSets(), k);
            Double flow = page == null ? null : at(page.quenchTakes(), k);
            rows.add(new Column.Group(t.get("device_group.reactor_valve", tag(tags[k]), k + 1), t.get("device_group.reactor_valve.hint"), List.of(
                    new Column.Setting(VALVE_SET + tags[k], t.get("reactor.flow_set"), set == null ? "—" : u.flow(set), u.flowSymbol(),
                            hint(t.get("reactor.flow_set.hint"), held != null ? t.get("reactor.held") : waits), canEdit && held == null),
                    new Column.Reading("reactor:flow_" + tags[k], t.get("reactor.flow"), flow == null ? "—" : u.flow(flow), u.flowSymbol(), t.get("reactor.flow.hint")),
                    new Column.Reading("reactor:opening_" + tags[k], t.get("reactor.opening"), opening(page, k, u), "%", t.get("reactor.opening.hint")),
                    new Column.Reading("reactor:under_" + tags[k], t.get("reactor.under"), under(page, k, u), u.temperatureSymbol(), t.get("reactor.under.hint", k + 1)))));
        }
        if (!any) rows.add(new Column.Group(t.get("device_group.reactor_quench"), t.get("device_group.reactor_quench.hint"),
                List.of(new Column.Line(t.get("reactor.no_quench"), Palette.MUTED))));
        // The standard unit width in every group: a stepping group and the typed outlet's clamp it alike at every width, so
        // their boxes stand in one line.
        return rows;
    }

    private static String hint(String hint, @Nullable String more) {
        return more == null ? hint : hint + " " + more;
    }

    /**
     * The Catalyst page's rows: the key that opens the loading menu (an editor's), then each zone's catalyst mass and capacity,
     * its design's name, its state as one bar set (Activity, Sulfided, Pore mouths filled by metals, Sintered) and its coke; last,
     * why the loading menu would refuse now, as the engine published it (none: nothing, or nothing published).
     */
    public static List<Column.Row> catalyst(Input in, boolean canEdit, Units u, HeatControlColumn.Texts t) {
        String refusal = in.page() == null || in.page().catalystRefusal() == null ? null : t.get("reactor_refusal." + in.page().catalystRefusal());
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
     * catalyst or the bed, then what stops or lowers its conversion, then what a line or a valve holds back, then the notes.
     */
    static final List<String> GRAVEST = List.of("EXCURSION", "PRESSURE_DROP_HIGH", "OXYGEN_WITH_FUEL", "BURNING", "CATALYST_PLUGGED", "NOT_SULFIDED", "DRY_ZONE",
            "HYDROGEN_SHORT", "EFFLUENT_FULL", "QUENCH_SHORT", "SHIFT_BOUNDED", "LOW_WETTING", "SOLUBILITY_EXTRAPOLATED");

    /**
     * The status line's words for the reactor's table and its last cycle ({@link #GRAVEST}, each a line of its own: an alarm's
     * under {@code status.}, any other's under {@code reactor_condition.}), joined; null where the engine's own words stand
     * (nothing to say, a hold, an error, the first cycle not yet run).
     */
    public static @Nullable String status(FluidView.@Nullable Reactor page, String engineStatus, HeatControlColumn.Texts t) {
        if (page == null || page.conditions().isEmpty() && page.tableNotices().isEmpty()) return null;
        if (engineStatus.contains("HELD") || engineStatus.contains("ERROR") || engineStatus.contains("UNBOUND") || engineStatus.contains("WAITING"))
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
