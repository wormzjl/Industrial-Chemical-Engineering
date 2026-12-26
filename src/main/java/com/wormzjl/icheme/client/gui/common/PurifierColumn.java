package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Format;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Purifier.StepMode;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.adsorption.CycleChart;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * An adsorber set's door columns (batch 2026-12-23-test-world-hydroprocessing, PG; two pages since batch
 * 2026-12-25-pressure-swing-adsorption, W3): the Overview's readings by function, its adsorbent first; the Controls page's settings,
 * beside the step chart on the glass ({@link AdsorberChart}). No Minecraft classes: the gates and the render tool place the rows the
 * screen draws.
 *
 * <p>The set only simulates: every value here is a setting the player made or what the last cycle read.
 */
public final class PurifierColumn {
    /** The Controls page's entries, each a form's field: the product's and the tail gas's pressure, a bed's time on feed, the feed of a step, the purge ratio. */
    public static final String SET = "purifier_set", TAIL_SET = "purifier_tail_set", SECONDS = "purifier_seconds", VOLUMES = "purifier_volumes", PURGE = "purifier_purge";
    /** The Controls page's choices: the sequencer's switch; what ends a step, by its mode's name; the equalizations, by their number ({@link FluidDeviceSpec.Purifier#MOST_EQUALIZATIONS} the most). */
    public static final String RUN = "purifier_run:on", STOP = "purifier_run:off", STEP_MODE = "purifier_mode:", EQUALIZATIONS = "purifier_equalizations:";
    /** The key that opens the set's adsorbent menu. */
    public static final String OPEN_CHARGE = "adsorber_charge_open";
    /** The purity the impurities are shown from, ppm: under it the purity says enough. */
    private static final double SHOWN_IMPURITY = .99;

    private PurifierColumn() {
    }

    /**
     * What the Overview reads: the published page (null before the first); the adsorbent's shown name (null: not charged) and the
     * processes it serves; whether the world's list has hydrogen and hydrogen sulfide, which have groups of their own.
     */
    public record Input(FluidView.@Nullable Purifier page, @Nullable String adsorbent, List<String> processes, boolean hydrogen, boolean sulfide) {
        public Input {
            processes = List.copyOf(processes);
        }
    }

    /**
     * The Overview's rows: the adsorbent with the key to its menu, what the product is worth, the flows, the bed cycle, the
     * temperatures, the beds, then hydrogen and its sulfide where the world has them. Their number and the key's place depend on the
     * facts alone.
     */
    public static List<Column.Row> overview(Input in, boolean canEdit, BoilerColumn.Units u, HeatControlColumn.Texts t) {
        var page = in.page();
        var bed = page == null ? null : page.bed();
        String flow = u.flowSymbol(), temperature = u.temperatureSymbol();
        var rows = new ArrayList<Column.Row>();
        var charge = page == null ? null : page.charge();
        var adsorbent = new ArrayList<Column.Row>();
        adsorbent.add(new Column.Buttons(List.of(new Column.Button(OPEN_CHARGE, t.get("purifier.adsorbent"), canEdit, t.get("purifier.adsorbent.hint")))));
        adsorbent.add(new Column.Words(t.get("purifier.charged"), in.adsorbent() == null ? page == null ? "—" : t.get("purifier.uncharged") : in.adsorbent(), t.get("purifier.charged.hint")));
        adsorbent.add(new Column.Words(t.get("purifier.items"), charge == null ? "—" : t.get("purifier.items.of", charge.items(), charge.full()), t.get("purifier.items.hint")));
        adsorbent.add(new Column.Words(t.get("purifier.processes"), in.processes().isEmpty() ? "—" : String.join(", ", in.processes()), t.get("purifier.processes.hint")));
        rows.add(new Column.Group(t.get("device_group.purifier_adsorbent"), null, adsorbent));
        Double purity = bed == null ? null : bed.purity();
        rows.add(new Column.Group(t.get("device_group.purifier_quality"), null, List.of(meter("purity", purity == null ? null : percent(purity), "%", t),
                meter("impurities", purity == null || purity < SHOWN_IMPURITY ? null : u.number(1e6 * (1 - purity)), "ppm", t),
                meter("recovery", bed == null ? null : number(bed.recovery(), 100, u), "%", t))));
        rows.add(new Column.Group(t.get("device_group.boiler_flows"), null, List.of(meter("feed", page == null ? null : flow(page.feed(), u), flow, t),
                meter("product", page == null ? null : flow(page.product(), u), flow, t), meter("off_gas", page == null ? null : flow(page.offGas(), u), flow, t))));
        rows.add(new Column.Group(t.get("device_group.purifier_cycle"), null, List.of(meter("cycle", bed == null ? null : u.number(bed.seconds()), "s", t),
                new Column.Gauge("purifier:phase", t.get("purifier.phase"), bed == null ? 0 : Math.clamp(bed.phase(), 0, 1), Palette.ACCENT, bed == null ? "—" : u.number(100 * bed.phase()), "%", t.get("purifier.phase.hint")))));
        rows.add(new Column.Group(t.get("device_group.purifier_temperatures"), null, List.of(meter("temperature", page == null ? null : temperature(page.temperature(), u), temperature, t),
                meter("tail_temperature", bed == null ? null : temperature(bed.tailTemperature(), u), temperature, t), meter("hottest", bed == null ? null : temperature(bed.hottest(), u), temperature, t))));
        rows.add(new Column.Group(t.get("device_group.purifier_beds"), null, List.of(meter("speed", bed == null ? null : number(bed.speed(), 1, u), "m/s", t),
                meter("lift", bed == null ? null : number(bed.lift(), 1, u), "m/s", t), meter("drop", bed == null || bed.drop() == null ? null : u.pressure(bed.drop()), u.pressureSymbol(), t),
                meter("holdup", bed == null ? null : number(bed.holdup(), 1e-3, u), "kmol", t))));
        if (in.hydrogen()) rows.add(new Column.Group(t.get("device_group.purifier_hydrogen"), null, List.of(meter("hydrogen", page == null ? null : number(page.hydrogen(), 1, u), "mol/s", t),
                meter("hydrogen_lost", page == null ? null : number(page.hydrogenLost(), 1, u), "mol/s", t))));
        if (in.sulfide()) rows.add(new Column.Group(t.get("device_group.purifier_sulfide"), null, List.of(meter("sulfide_in", page == null ? null : number(page.sulfideIn(), 1e6, u), "ppm", t),
                meter("sulfide_out", page == null ? null : number(page.sulfideOut(), 1e6, u), "ppm", t))));
        return List.copyOf(rows);
    }

    /**
     * The Controls page's rows for {@code asked}, the settings the set holds stored with the choices as the form has them (null before
     * the first view): the sequencer's switch, the pressures, what ends a step with its two figures, then the purge and the
     * equalizations. An editor types an entry where the mode reads it; a reader, the figure the mode does not read, and a setting a
     * controller holds are meters. Where the set runs on another value until its next bed cycle, a line under the setting gives the
     * one that waits.
     */
    public static List<Column.Row> controls(FluidView.@Nullable Purifier page, FluidDeviceSpec.@Nullable Purifier asked, boolean canEdit, BoilerColumn.Units u, HeatControlColumn.Texts t) {
        boolean edit = canEdit && asked != null;
        String p = u.pressureSymbol(), volumes = t.get("purifier.volumes.unit");
        var held = page == null ? null : page.held();
        var now = page == null ? null : page.program();
        var next = page == null ? null : page.pending();
        var rows = new ArrayList<Column.Row>();

        boolean run = asked != null && asked.run();
        Boolean heldRun = held == null ? null : held.run();
        rows.add(new Column.Group(t.get("device_group.purifier_sequencer"), null, List.of(heldRun != null
                ? new Column.Words(t.get("purifier.run"), t.get(heldRun ? "purifier.run.on" : "purifier.run.off"), held(t.get("purifier.run.hint"), true, t))
                : new Column.Selector(t.get("purifier.run"), new Column.Button(STOP, t.get("purifier.run.off"), edit && run, t.get("purifier.run.off.hint"), asked != null && !run),
                        new Column.Button(RUN, t.get("purifier.run.on"), edit && !run, t.get("purifier.run.on.hint"), run)))));

        var pressures = new ArrayList<Column.Row>();
        setting(pressures, SET, "product_pressure", edit, null, asked == null ? null : asked.productSet(), v -> v > 0 ? u.pressure(v) : "—", p, waits(now, next, FluidView.PurifierProgram::productSet), t);
        setting(pressures, TAIL_SET, "tail_pressure", edit, null, asked == null ? null : asked.tailSet(), u::pressure, p, waits(now, next, FluidView.PurifierProgram::tailSet), t);
        rows.add(new Column.Group(t.get("device_group.purifier_pressures"), null, pressures));

        var mode = asked == null ? null : asked.stepMode();
        var step = new ArrayList<Column.Row>();
        step.add(new Column.Buttons(List.of(position(STEP_MODE + StepMode.TIME.name(), "mode.time", mode == StepMode.TIME, edit, t),
                position(STEP_MODE + StepMode.FEED_VOLUME.name(), "mode.feed_volume", mode == StepMode.FEED_VOLUME, edit, t))));
        var waiting = waits(now, next, FluidView.PurifierProgram::stepMode);
        if (waiting != null) step.add(pending(t.get(waiting == StepMode.TIME ? "purifier.mode.time" : "purifier.mode.feed_volume"), t));
        setting(step, SECONDS, "seconds", edit && mode == StepMode.TIME, held == null ? null : held.adsorptionSeconds(), asked == null ? null : asked.adsorptionSeconds(), u::number, "s", waits(now, next, FluidView.PurifierProgram::adsorptionSeconds), t);
        setting(step, VOLUMES, "volumes", edit && mode == StepMode.FEED_VOLUME, held == null ? null : held.feedVolumes(), asked == null ? null : asked.feedVolumes(), PurifierColumn::ratio, volumes, waits(now, next, FluidView.PurifierProgram::feedVolumes), t);
        rows.add(new Column.Group(t.get("device_group.purifier_step"), t.get("device_group.purifier_step.hint"), step));

        var purge = new ArrayList<Column.Row>();
        setting(purge, PURGE, "purge", edit, held == null ? null : held.purge(), asked == null ? null : asked.purge(), PurifierColumn::ratio, "", waits(now, next, FluidView.PurifierProgram::purge), t);
        rows.add(new Column.Group(t.get("device_group.purifier_purge"), null, purge));

        var equalizations = new ArrayList<Column.Row>();
        int stored = asked == null ? Integer.MIN_VALUE : asked.equalizations(), most = CycleChart.mostEqualizations(page == null || page.beds() < 2 ? 2 : page.beds());
        equalizations.add(new Column.Buttons(List.of(position(EQUALIZATIONS + FluidDeviceSpec.Purifier.MOST_EQUALIZATIONS, "equalizations.most", stored == FluidDeviceSpec.Purifier.MOST_EQUALIZATIONS, edit, t))));
        var counts = new ArrayList<Column.Button>();
        for (int n = 0; n <= most; n++) counts.add(new Column.Button(EQUALIZATIONS + n, Integer.toString(n), edit && stored != n, t.get("purifier.equalizations.hint"), stored == n));
        equalizations.add(new Column.Buttons(counts));
        var more = waits(now, next, FluidView.PurifierProgram::equalizations);
        if (more != null) equalizations.add(pending(Integer.toString(more), t));
        rows.add(new Column.Group(t.get("device_group.purifier_equalizations"), t.get("purifier.equalizations.hint"), equalizations));
        return List.copyOf(rows);
    }

    /** One of a choice's keys: latched where the choice stands. */
    private static Column.Button position(String key, String text, boolean stands, boolean edit, HeatControlColumn.Texts t) {
        return new Column.Button(key, t.get("purifier." + text), edit && !stands, t.get("purifier." + text + ".hint"), stands);
    }

    /** What {@code read} gives of the settings that wait for the next bed cycle, where it differs from what is in force; null for none. */
    private static <T> @Nullable T waits(FluidView.@Nullable PurifierProgram now, FluidView.@Nullable PurifierProgram next, Function<FluidView.PurifierProgram, T> read) {
        return now == null || next == null || read.apply(next).equals(read.apply(now)) ? null : read.apply(next);
    }

    /** A setting in {@code to}: typed where the player may and no controller holds it, else a meter; then what waits for the next bed cycle. */
    private static void setting(List<Column.Row> to, String key, String text, boolean typed, @Nullable Double held, @Nullable Double stored, Function<Double, String> shown, String unit, @Nullable Double waits, HeatControlColumn.Texts t) {
        String label = t.get("purifier." + text), hint = held(t.get("purifier." + text + ".hint"), held != null, t);
        Double value = held != null ? held : stored;
        to.add(typed && held == null ? new Column.Field(key, label, unit, hint) : new Column.Reading("meter:" + key, label, value == null ? "—" : shown.apply(value), unit, hint));
        if (waits != null) to.add(pending(Format.entry(shown.apply(waits)) + (unit.isEmpty() ? "" : " " + unit), t));
    }

    private static String held(String hint, boolean held, HeatControlColumn.Texts t) {
        return held ? hint + " " + t.get("purifier.held") : hint;
    }

    private static Column.Paragraph pending(String value, HeatControlColumn.Texts t) {
        return new Column.Paragraph(t.get("purifier.pending", value), Palette.WARN, t.get("purifier.pending.hint"));
    }

    /** The status line's words for the first thing the set has to say; null where the engine's own stand. */
    public static @Nullable String status(FluidView.@Nullable Purifier page, HeatControlColumn.Texts t) {
        if (page == null) return null;
        if (!(page.productSet() > 0)) return t.get("purifier.no_set");
        return page.alarms().isEmpty() ? null : t.get("status." + page.alarms().getFirst().toLowerCase(Locale.ROOT));
    }

    private static @Nullable String flow(@Nullable Double value, BoilerColumn.Units u) {
        return value == null ? null : u.flow(value);
    }

    private static @Nullable String temperature(@Nullable Double kelvin, BoilerColumn.Units u) {
        return kelvin == null ? null : u.temperature(kelvin);
    }

    private static @Nullable String number(@Nullable Double value, double scale, BoilerColumn.Units u) {
        return value == null ? null : u.number(scale * value);
    }

    /** A share in %, to a thousandth and never rounded up: an impurity does not read as none. */
    static String percent(double share) {
        return String.format(Locale.ROOT, "%.3f", Math.floor(1e5 * share + 1e-9) / 1e3);
    }

    /** A ratio to a hundredth. */
    static String ratio(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static Column.Reading meter(String key, @Nullable String value, String unit, HeatControlColumn.Texts t) {
        return new Column.Reading("purifier:" + key, t.get("purifier." + key), value == null ? "—" : value, unit, t.get("purifier." + key + ".hint"));
    }
}
