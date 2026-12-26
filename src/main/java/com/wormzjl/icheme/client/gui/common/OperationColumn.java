package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.RotarySwitch;
import com.wormzjl.icheme.science.plant.column.Condition;
import com.wormzjl.icheme.science.plant.column.DriftBands;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/** The placed column's operation door, shared with its DCS, and the assembly screen's panel positions. */
public final class OperationColumn {
    private OperationColumn() {
    }

    /** The page's keys under {@code gui.icheme.}. */
    public static final String KEY = "assembly.operation.";
    /** The Operation page's design height, GUI px (owner's choice B: 640 by 360 at 1920 by 1080 and 2560 by 1440). */
    public static final int HEIGHT = 360;
    /** A table line's pitch on the glass, and the gap between tables. */
    public static final int PITCH = CompositionTable.PITCH, TABLE_GAP = CompositionTable.GAP;

    /** The client's display units. */
    public record Units(TemperatureUnit temperature, PressureUnit pressure, FlowRateUnit time, boolean mass) {
        public Units(TemperatureUnit temperature, PressureUnit pressure, FlowRateUnit time) {
            this(temperature, pressure, time, false);
        }

        public String flow() {
            return time.unit(mass ? "kg" : "kmol");
        }
    }

    public record Layout(Rect control, Rect selector, Rect settings, Rect glass, Rect navigation, boolean compact) {
    }

    public static Layout layout(int width, int height) {
        boolean compact = width < 448;
        int top = AssemblyColumn.TOP - 2;
        int bottom = height - AssemblyColumn.FOOT;
        int settingsWidth = compact ? width - 20 : 204;
        int settingsX = width - 10 - settingsWidth;
        int controlWidth = compact ? RotarySwitch.WIDTH + 10 : settingsWidth;
        var control = new Rect(width - 10 - controlWidth, top, controlWidth, RotarySwitch.HEIGHT + 14);
        int switchX = control.x() + (controlWidth - RotarySwitch.WIDTH) / 2;
        var selector = new Rect(switchX, top + 12, RotarySwitch.WIDTH, RotarySwitch.HEIGHT);
        int navWidth = control.x() - 16;
        int navRows = compact || navWidth < 350 ? 2 : 1;
        var navigation = new Rect(8, compact ? top + 3 : top, navWidth, 18 + (navRows - 1) * 22);
        int settingsTop = compact ? Math.max(control.bottom() + 4, navigation.bottom() + 3) : control.bottom() + 4;
        var settings = new Rect(settingsX, settingsTop, settingsWidth, bottom - settingsTop);
        int glassTop = compact ? settingsTop : navigation.bottom() + 3;
        var glass = new Rect(5, glassTop, compact ? width - 10 : navWidth + 5, bottom - glassTop);
        return new Layout(control, selector, settings, glass, navigation, compact);
    }

    public static final Column.Gap DCS_SELECTOR = new Column.Gap(RotarySwitch.HEIGHT);

    public static Column.Group controlGroup(HeatControlColumn.Texts t) {
        return new Column.Group(t.get(KEY + "group.control"), t.get(KEY + "group.control.hint"), List.of(DCS_SELECTOR));
    }

    public static @Nullable Rect dcsSelectorSlot(List<Column> panels) {
        for (var panel : panels) {
            for (var row : panel.rows()) {
                if (row.row() != DCS_SELECTOR) continue;
                var at = row.rect();
                return new Rect(at.x() + (at.w() - RotarySwitch.WIDTH) / 2, at.y(), RotarySwitch.WIDTH, RotarySwitch.HEIGHT);
            }
        }
        return null;
    }

    // ---- The door ----

    /** The set point entries' keys, in {@code AssemblyNetwork.OperationPayload}'s order. */
    public static List<String> fields(Setpoints s) {
        if (s.absorber()) return List.of("solvent");
        var out = new ArrayList<>(List.of("feed", "condenser", "reflux", "reboiler"));
        for (int j = 0; j < s.steamPerFeed().length; j++) out.add("steam:" + j);
        for (int j = 0; j < s.drawsPerFeed().length; j++) out.add("draw:" + j);
        for (int j = 0; j < s.pumparoundsPerFeed().length; j++) out.add("pumparound:" + j);
        return out;
    }

    /** Whether entry {@code key} shows: the reboiler only where the design has one. */
    static boolean shown(String key, Setpoints s) {
        return !key.equals("reboiler") || s.reboilerPerFeed() != 0;
    }

    /** The same for {@code v}'s column: a service that returns all of its condensate has no reflux ratio. */
    static boolean shown(String key, OperationView v) {
        return shown(key, v.setpoints()) && !(key.equals("reflux") && !com.wormzjl.icheme.science.equipment.Overhead.of(com.wormzjl.icheme.science.equipment.ColumnComponents.Condenser.EXCHANGER, v.service()).parts());
    }

    /** The set points as the entries show them, by key, in the client's units. */
    public static Map<String, String> values(Setpoints s, Units u) {
        var out = new LinkedHashMap<String, String>();
        exact(s).forEach((key, value) -> out.put(key, entryText(key, value, u)));
        return out;
    }

    private static String entryText(String key, double si, Units units) {
        return switch (kind(key)) {
            case "feed" -> fixed(units.time().display(si) / 1000, 2);
            case "solvent" -> fixed(units.time().display(si), 2);
            case "condenser" -> fixed(units.temperature().display(si), 1);
            case "reboiler", "pumparound" -> fixed(si / 1000, 2);
            case "reflux" -> fixed(si, 3);
            default -> fixed(si, 4);
        };
    }

    private static double entryValue(String key, String text, Units units) {
        double value;
        try {
            value = Double.parseDouble(text.trim().replace(',', '.'));
        } catch (NumberFormatException ignored) {
            return Double.NaN;
        }
        return switch (kind(key)) {
            case "feed" -> units.time().perSecond(value * 1000);
            case "solvent" -> units.time().perSecond(value);
            case "condenser" -> units.temperature().kelvin(value);
            case "reboiler", "pumparound" -> value * 1000;
            default -> value;
        };
    }

    /** An edited text and its exact SI value. Keeping the original text also preserves an incomplete entry. */
    public record Draft(String text, Units units, double value) {
        public static Draft edit(String key, String text, Units units) {
            return new Draft(text, units, entryValue(key, text, units));
        }

        public Units displayUnits(Units shown) {
            return valid() ? shown : units;
        }

        public boolean valid() {
            return Double.isFinite(value);
        }

        public String show(String key, Units shown) {
            return !valid() || unit(key, units).equals(unit(key, shown)) ? text : entryText(key, value, shown);
        }
    }

    /**
     * The values Apply sends, in SI and the payload's order, from the entries' texts {@code drafts}; null where one does not
     * read as a number. An entry not shown, or whose text is still the one it showed, sends the set point it holds exactly:
     * a rounded text sent back would move the set point and solve the column again for nothing.
     */
    public static @Nullable List<Double> parse(Setpoints s, Map<String, String> drafts, Units u) {
        var out = new ArrayList<Double>();
        var shown = values(s, u);
        var exact = exact(s);
        for (var key : fields(s)) {
            String text = drafts.get(key);
            if (!shown(key, s) || text == null || text.equals(shown.get(key))) {
                out.add(exact.get(key));
                continue;
            }
            double value = entryValue(key, text, u);
            if (!Double.isFinite(value)) return null;
            out.add(value);
        }
        return out;
    }

    public static @Nullable List<Double> payload(Setpoints setpoints, Map<String, Draft> drafts) {
        var values = exact(setpoints);
        for (var key : fields(setpoints)) {
            var draft = drafts.get(key);
            if (draft == null || !shown(key, setpoints)) continue;
            if (!draft.valid()) return null;
            values.put(key, draft.value());
        }
        return List.copyOf(values.values());
    }

    /** The set points in SI by entry key, as {@link #parse} sends them. */
    private static Map<String, Double> exact(Setpoints s) {
        var out = new LinkedHashMap<String, Double>();
        if (s.absorber()) {
            out.put("solvent", s.solventFlow());
            return out;
        }
        out.put("feed", s.feedRate());
        out.put("condenser", s.condenserTemperature());
        out.put("reflux", s.refluxRatio());
        out.put("reboiler", s.reboilerPerFeed());
        double[] steam = s.steamPerFeed(), draws = s.drawsPerFeed(), pa = s.pumparoundsPerFeed();
        for (int j = 0; j < steam.length; j++) out.put("steam:" + j, steam[j]);
        for (int j = 0; j < draws.length; j++) out.put("draw:" + j, draws[j]);
        for (int j = 0; j < pa.length; j++) out.put("pumparound:" + j, pa[j]);
        return out;
    }

    /** The door's input: the snapshot, whether a command awaits its bucket, the client's units. */
    public record Input(OperationView view, boolean queued, Units units) {
    }

    public static List<Column.Row> rows(Input in, HeatControlColumn.Texts t) {
        return rows(in, t, Map.of());
    }

    /** One setpoint panel, with each unit behind its number. The selector is mounted above the scrolling panel. */
    public static List<Column.Row> rows(Input in, HeatControlColumn.Texts t, Map<String, Draft> drafts) {
        return rows(in, t, drafts, Map.of());
    }

    public static List<Column.Row> rows(Input in, HeatControlColumn.Texts t, Map<String, Draft> drafts, Map<String, Units> editorUnits) {
        var v = in.view();
        var s = v.setpoints();
        var values = values(s, in.units());
        // Where the table in force was solved at other set points (W7): the accepted value on the entry, and why the
        // requested one was refused.
        var accepted = v.accepted() == null ? null : values(v.accepted(), in.units());
        var refusal = Condition.find(v.conditions(), Condition.SETPOINT_REFUSED);
        var entries = new ArrayList<Column.Row>();
        for (var key : fields(s)) {
            if (!shown(key, v)) continue;
            var draft = drafts.get(key);
            Units shown = editorUnits.getOrDefault(key, draft == null ? in.units() : draft.displayUnits(in.units()));
            String label = label(key, s, t), unit = unit(key, shown), hint = t.get(KEY + "hint." + kind(key));
            if (accepted != null && !accepted.get(key).equals(values.get(key))) {
                hint = hint + "\n" + t.get(KEY + "hint.accepted", (accepted.get(key) + " " + unit(key, in.units())).trim());
                if (refusal != null && !refusal.text().isEmpty()) hint = hint + "\n" + t.get(KEY + "hint.refused", refusal.text());
            }
            if (draft != null && !draft.valid()) hint += "\n" + t.get(KEY + "hint.invalid");
            entries.add(v.editable() ? new Column.Field(key, label, unit, hint) : new Column.Reading(key, label, values.get(key), unit, hint));
            // A data-network controller's plan in force for this set point, whatever its value (brief 17): the entry keeps
            // the saved value, the line under it the one the column runs on, in the client's units.
            var held = v.held().get(key);
            if (held != null) entries.add(ControllerHeld.row(entryText(key, held, in.units()) + " " + unit(key, in.units()), t, "fluid."));
        }
        return List.of(new Column.Group(t.get(KEY + "group.setpoints"), t.get(KEY + (!v.editable() ? "group.setpoints.reader" : v.setpoints().absorber() ? "group.setpoints.absorber.hint" : "group.setpoints.hint")), entries, 50));
    }

    /** Whether Apply acts: the column takes set points and every entry reads as a number. */
    public static boolean applies(Input in, Map<String, String> drafts) {
        return in.view().editable() && parse(in.view().setpoints(), drafts, in.units()) != null;
    }

    public static List<Column.Button> footerButtons(boolean applies, HeatControlColumn.Texts t) {
        return List.of(new Column.Button("close", t.get("fluid.close"), true, null),
                new Column.Button("apply", t.get(KEY + "apply"), applies, t.get(KEY + "apply.hint")));
    }

    private static String kind(String key) {
        return key.contains(":") ? key.substring(0, key.indexOf(':')) : key;
    }

    /** An entry's label; a steam, draw or pumparound numbered where the design has more than one. */
    static String label(String key, Setpoints s, HeatControlColumn.Texts t) {
        String kind = kind(key);
        if (!key.contains(":")) return t.get(KEY + "label." + kind);
        int j = Integer.parseInt(key.substring(key.indexOf(':') + 1));
        int n = switch (kind) {
            case "steam" -> s.steamPerFeed().length;
            case "draw" -> s.drawsPerFeed().length;
            default -> s.pumparoundsPerFeed().length;
        };
        return n == 1 ? t.get(KEY + "label." + kind) : t.get(KEY + "label." + kind + ".n", j + 1);
    }

    static String unit(String key, Units u) {
        return switch (kind(key)) {
            case "feed" -> u.time().unit("kmol");
            case "solvent" -> u.time().unit("kg");
            case "condenser" -> u.temperature().symbol();
            case "reboiler", "pumparound" -> "kJ/mol";
            default -> "mol/mol";
        };
    }

    // ---- The status ----

    /** The operating phase and binding limit. Solver activity and failures are detailed on the Solver tab. */
    public static AssemblyColumn.Status status(OperationView v, HeatControlColumn.Texts t) {
        return status(v, t, InformationDetail.NORMAL);
    }

    /** The line of a limit that names its member: an absorber's says which of its two streams the share is of. */
    private static String limited(Condition.Active binding, boolean absorber) {
        if (!absorber) return "status.limited_member";
        return binding.outlet() != null && binding.outlet().port() == Port.BOTTOMS ? "status.limited_solvent" : "status.limited_gas";
    }

    public static AssemblyColumn.Status status(OperationView v, HeatControlColumn.Texts t, InformationDetail detail) {
        var binding = v.binding();
        String name = v.phase() == OperationView.Phase.LIMITED && binding != null ? member(binding, v.setpoints().absorber(), t) : null;
        // The binding member where the condition names one (the outlet that is full, the tray that floods), as the conditions table names it.
        String text = v.phase() == OperationView.Phase.LIMITED && binding != null
                ? name != null
                        ? t.get(KEY + limited(binding, v.setpoints().absorber()), t.get(KEY + "limit." + limit(binding.condition())), name, Math.round(100 * v.alpha()))
                        : t.get(KEY + "status.limited", t.get(KEY + "limit." + limit(binding.condition())), Math.round(100 * v.alpha()))
                : t.get(KEY + "status." + v.phase().name().toLowerCase(Locale.ROOT));
        if (v.ruleA()) text = t.get(KEY + "status.rule_a", text);
        int palette = switch (v.phase()) {
            case RUNNING -> Palette.ACCENT;
            case STOPPED, STARTING -> Palette.MUTED;
            case LIMITED, NOT_READY -> Palette.WARN;
            case UPSET -> Palette.RED;
        };
        String hint = v.engine();
        if (!detail.detailed()) {
            for (var condition : v.conditions()) {
                if (!showsCondition(condition, detail) && !condition.text().isEmpty()) {
                    hint = withoutAdvisory(hint, condition.text());
                }
            }
        }
        return new AssemblyColumn.Status(text, palette, hint);
    }

    static boolean showsCondition(Condition.Active condition, InformationDetail detail) {
        return condition.condition() != Condition.ADVISORY || detail.showsColumnAdvisory(condition.text());
    }

    private static String withoutAdvisory(String hint, String text) {
        String clause = "; " + text;
        for (int start = hint.indexOf("; "); start >= 0; start = hint.indexOf("; ", start + 2)) {
            // The wire can truncate the engine line in the middle of an advisory.
            int end = Math.min(hint.length(), start + clause.length());
            if (hint.regionMatches(start, clause, 0, end - start) && (end == hint.length() || hint.startsWith("; ", end))) {
                return hint.substring(0, start) + hint.substring(end);
            }
        }
        return hint;
    }

    /** A LIMIT's word as its key: {@code limit.<word>}. */
    static String limit(Condition c) {
        return c.word.replace(' ', '_');
    }

    static String trigger(@Nullable DriftBands.Trigger trigger, HeatControlColumn.Texts t) {
        return trigger == null ? "—" : t.get(KEY + "trigger." + trigger.name().toLowerCase(Locale.ROOT));
    }

    // ---- The glass ----

    /** The ports' scheduled flow comparison and buffer readings. */
    public static List<String[]> ports(OperationView v, Units u, HeatControlColumn.Texts t) {
        var out = new ArrayList<String[]>();
        out.add(new String[]{t.get(KEY + "column.port"), t.get(KEY + "column.target"), t.get(KEY + "column.actual"),
                u.temperature().symbol(), u.pressure().symbol(), t.get(KEY + "column.held")});
        var count = new LinkedHashMap<Port, Integer>();
        for (var s : v.streams()) count.merge(s.port(), 1, Integer::sum);
        for (var s : v.streams()) {
            // An absorber's feed is the gas it treats.
            String name = s.port() == Port.FEED && v.setpoints().absorber() ? t.get(KEY + "port.gas") : portName(s.port(), s.index(), count.get(s.port()) > 1, t);
            double target = u.mass() ? s.targetMassRate() : s.targetRate() / 1000;
            double actual = u.mass() ? s.massRate() : s.rate() / 1000;
            String expected = fixed(u.time().display(target), 1);
            if (s.targetExpected() && Double.isFinite(target)) expected = "~" + expected;
            out.add(new String[]{name, expected, fixed(u.time().display(actual), 1),
                    fixed(u.temperature().display(s.temperature()), 1), pressure(s.pressure(), u.pressure()), fixed(100 * s.held(), 0)});
        }
        return out;
    }

    private static String portName(Port port, int index, boolean repeated, HeatControlColumn.Texts t) {
        String key = KEY + "port." + port.name().toLowerCase(Locale.ROOT);
        return repeated || port == Port.DRAW ? t.get(key + ".n", index + 1) : t.get(key);
    }

    /**
     * The duties' table: what the last cycle booked against what is asked at the set feed (a pumparound's set point, what its
     * cooler took beside it), MW; an air condenser's fans in kW.
     */
    public static List<String[]> duties(OperationView v, HeatControlColumn.Texts t) {
        var out = new ArrayList<String[]>();
        out.add(new String[]{t.get(KEY + "column.duty"), t.get(KEY + "column.asked"), t.get(KEY + "column.booked")});
        int pumparounds = 0;
        for (var d : v.duties()) if (d.kind() == OperationView.DutyKind.PUMPAROUND) pumparounds++;
        for (var d : v.duties()) {
            String kind = d.kind().name().toLowerCase(Locale.ROOT);
            String name = d.kind() == OperationView.DutyKind.PUMPAROUND && pumparounds > 1 ? t.get(KEY + "duty." + kind + ".n", d.index() + 1) : t.get(KEY + "duty." + kind);
            // The fans draw power, not heat: kW, which their row's name says, where the heads read MW (U2).
            boolean fans = d.kind() == OperationView.DutyKind.FANS;
            out.add(new String[]{name, fans ? fixed(d.solved() / 1e3, 1) : fixed(d.solved() / 1e6, 2), fans ? fixed(d.booked() / 1e3, 1) : fixed(d.booked() / 1e6, 2)});
        }
        if (v.airCondenser() != null)
            out.add(new String[]{t.get(KEY + "duty.air_condenser"), "—", fixed(v.airCondenser().dutyWatts() / 1e6, 2)});
        return out;
    }

    static List<String[]> ejector(OperationView.Ejector e, Units u, HeatControlColumn.Texts t) {
        double rate = u.mass() ? e.motiveMassRate() : e.motiveMolarRate() / 1000;
        String p = u.pressure().symbol();
        return List.of(new String[]{t.get(KEY + "ejector.title"), t.get(KEY + "column.actual")},
                new String[]{t.get(KEY + "ejector.suction"), quantity(pressure(e.suctionPressure(), u.pressure()), p)},
                new String[]{t.get(KEY + "ejector.discharge"), quantity(pressure(e.dischargePressure(), u.pressure()), p)},
                new String[]{t.get(KEY + "ejector.motive_pressure"), quantity(pressure(e.motivePressure(), u.pressure()), p)},
                new String[]{t.get(KEY + "ejector.motive_flow"), quantity(fixed(u.time().display(rate), 1), u.flow())});
    }

    /**
     * The conditions' table (W7): a header, then each condition the last cycle and the solves found, in the list's order:
     * its word, its value (a LIMIT's share of the set feed, a high load's fraction of flood) and its member (a tray as the
     * player counts, a steam inlet, a pumparound, a product). Empty where none holds. A free text stays in the engine's
     * hover, where the status says it, so no cell outgrows the glass.
     */
    static List<String[]> conditions(List<Condition.Active> conditions, boolean absorber, HeatControlColumn.Texts t) {
        if (conditions.isEmpty()) return List.of();
        var out = new ArrayList<String[]>();
        out.add(new String[]{t.get(KEY + "column.condition"), t.get(KEY + "column.value"), t.get(KEY + "column.member")});
        for (var a : conditions) {
            var c = a.condition();
            // A share: a LIMIT's of the set feed, a high load's of flood, the trays' capacity left, the allowance a thin or weeping wall
            // used, the duty a short pumparound cooler takes, the set solvent that is there, the capacity a foaming solvent leaves.
            boolean share = c.rank == Condition.Rank.LIMIT || c == Condition.HIGH_LOAD || c == Condition.TRAYS_FOULED || c == Condition.THIN_WALL || c == Condition.WEEPING
                    || c == Condition.PUMPAROUND_SHORT || c == Condition.SOLVENT_SHORT || c == Condition.FOAMING;
            out.add(new String[]{t.get(KEY + "condition." + c.name().toLowerCase(Locale.ROOT)),
                    share ? fixed(100 * a.value(), 0) + " %" : "—", Objects.requireNonNullElse(member(a, absorber, t), "—")});
        }
        return out;
    }

    /** A named product outlet or a numbered tray (the condenser is tray 1; an absorber counts from its top tray), steam inlet, pumparound or member. */
    private static @Nullable String member(Condition.Active a, boolean absorber, HeatControlColumn.Texts t) {
        if (a.condition() == Condition.PRODUCT_FULL) {
            var outlet = a.outlet();
            return outlet == null ? null : portName(outlet.port(), outlet.index(), false, t);
        }
        if (a.index() < 0) return null;
        String kind = switch (a.condition()) {
            case FLOODING, HIGH_LOAD -> "tray";
            case STEAM_SHORT, UNMETERED -> "steam";
            case PUMPAROUND_SHORT -> "pumparound";
            default -> "member";
        };
        return t.get(KEY + "member." + kind, absorber && kind.equals("tray") ? a.index() : a.index() + 1);
    }

    /** A condition's colour by its rank: a notice muted, a limit or a stale table a warning, a trip red. */
    static int colour(Condition.Rank rank) {
        return switch (rank) {
            case NOTICE -> Palette.MUTED;
            case NOT_READY, LIMIT, OFF_TABLE -> Palette.WARN;
            case TRIP -> Palette.RED;
        };
    }

    /**
     * What the solvent of a column in amine service leaves with, an absorber's loaded and a regenerator's stripped, by the sheet's own words, from
     * the composition its bottoms carry; empty for every other column.
     */
    public static List<String[]> solvent(OperationView v, HeatControlColumn.Texts t) {
        if (v.service() != com.wormzjl.icheme.science.equipment.ColumnService.AMINE) return List.of();
        double loading = Double.NaN;
        for (var c : v.compositions()) if (c.kind() == OperationView.CompositionKind.BOTTOMS)
            loading = com.wormzjl.icheme.science.plant.column.SolventService.loading(c.fractions().stream().map(OperationView.Fraction::component).toList(),
                    c.fractions().stream().mapToDouble(OperationView.Fraction::moleFraction).toArray());
        return List.<String[]>of(new String[]{t.get(KEY + "label.solvent"), ""}, new String[]{t.get("flowsheet.results.loading"), fixed(loading, 3)});
    }

    public static List<String[]> hydraulics(OperationView v, Units u, HeatControlColumn.Texts t) {
        var trays = v.trays();
        return List.of(new String[]{t.get(KEY + "readout.hydraulics"), t.get(KEY + "column.design"), t.get(KEY + "column.actual")},
                new String[]{t.get(KEY + "trays.total_drop"), quantity(pressure(trays.designDrop(), u.pressure()), u.pressure().symbol()),
                        quantity(pressure(trays.drop(), u.pressure()), u.pressure().symbol())},
                new String[]{t.get(KEY + "trays.peak_flood"), quantity(fixed(100 * trays.designFlood(), 0), "%"), quantity(fixed(100 * trays.flood(), 0), "%")},
                new String[]{t.get(KEY + "trays.limiting"), trays.designTray() == 0 ? "—" : Integer.toString(trays.designTray()),
                        trays.tray() == 0 ? "—" : Integer.toString(trays.tray())});
    }

    static String quantity(String text, String unit) {
        return text.equals("—") || unit.isEmpty() ? text : text + " " + unit;
    }

    /** The table in force and any new solve in progress. */
    public static List<String[]> solve(OperationView v, HeatControlColumn.Texts t) {
        var s = v.solve();
        var rows = new ArrayList<String[]>();
        rows.add(new String[]{t.get(KEY + "solve"), ""});
        rows.add(new String[]{t.get(KEY + "solve.route"), t.get(KEY + "solve." + (s == null ? "none" : s.route().name().toLowerCase(Locale.ROOT)))});
        if (s != null) {
            long age = Math.round(s.age());
            rows.add(new String[]{t.get(KEY + "solve.trigger"), trigger(s.trigger(), t)});
            rows.add(new String[]{t.get(KEY + "solve.age"), age < 120 ? t.get(KEY + "seconds", age) : t.get(KEY + "minutes", age / 60)});
        }
        rows.add(new String[]{t.get(KEY + "solve.pending"), trigger(v.resolving(), t)});
        return rows;
    }

    /** A time span, s: whole seconds below 2 minutes, else whole minutes. */
    static String duration(double seconds, HeatControlColumn.Texts t) {
        long r = Math.round(seconds);
        return r < 120 ? t.get(KEY + "seconds", r) : t.get(KEY + "minutes", r / 60);
    }

    /**
     * The column's reactions (WP9 P3 of batch 2026-11-16-solute-reaction-system, option A, the owner's pick of 2026-11-18):
     * the sour water's pH where the last cycle solved one; the bottoms' residence time in the sump, then each bottom record
     * by its English line with its share converted, %, where the bottom's site ran; "none active" where neither. The heading's
     * value cell is empty: the pH and the time are no conversions. Two cells a row. Empty where the column has no unit.
     */
    public static List<String[]> reactions(OperationView v, HeatControlColumn.Texts t) {
        if (v.wear() == null) return List.of();
        var rows = new ArrayList<String[]>();
        rows.add(new String[]{t.get(KEY + "group.reactions"), ""});
        if (Double.isFinite(v.sourPh())) rows.add(new String[]{t.get(KEY + "reactions.sour_ph"), fixed(v.sourPh(), 1)});
        var b = v.bottom();
        if (b != null) {
            rows.add(new String[]{t.get(KEY + "reactions.residence"), duration(b.residence(), t)});
            for (var c : b.conversions()) rows.add(new String[]{t.get(KEY + "reaction." + c.id()), fixed(100 * c.share(), 1) + " %"});
        }
        if (rows.size() == 1) rows.add(new String[]{t.get(KEY + "reactions.none"), ""});
        return rows;
    }

    public static List<String[]> fouling(OperationView v, HeatControlColumn.Texts t) {
        var w = v.wear();
        return List.of(new String[]{t.get(KEY + "group.fouling"), ""},
                new String[]{t.get(KEY + "trays.capacity"), w == null ? "—" : quantity(fixed(100 * w.capacity(), 0), "%")});
    }

    public static List<String[]> corrosion(OperationView v, HeatControlColumn.Texts t) {
        var w = v.wear();
        return List.of(new String[]{t.get(KEY + "group.integrity"), ""},
                new String[]{t.get(KEY + "shell.material"), w == null ? "—" : t.get("metallurgy." + w.material().name().toLowerCase(Locale.ROOT))},
                new String[]{t.get(KEY + "shell.allowance"), w == null ? "—" : quantity(fixed(100 * w.wallLeft(), 0), "%")},
                new String[]{t.get(KEY + "shell.loss_rate"), w == null ? "—" : quantity(fixed(w.rate(), 2), "mm/y")},
                // The wall's attack (WP7g of batch 2026-11-16-solute-reaction-system, one wall): its mechanism, with its pH where wet.
                new String[]{t.get(KEY + "shell.attack"), w == null ? "—" : w.mechanism() == null ? t.get(KEY + "shell.attack.none") : cause(w, t)});
    }

    static List<String[]> differences(OperationView v, Units u, HeatControlColumn.Texts t) {
        if (v.accepted() == null) return List.of();
        var rows = new ArrayList<String[]>();
        var requested = exact(v.setpoints());
        var accepted = exact(v.accepted());
        for (String key : fields(v.setpoints())) {
            if (!shown(key, v.setpoints()) || requested.get(key).equals(accepted.get(key))) continue;
            String unit = unit(key, u);
            rows.add(new String[]{label(key, v.setpoints(), t), quantity(entryText(key, requested.get(key), u), unit),
                    quantity(entryText(key, accepted.get(key), u), unit)});
        }
        if (!rows.isEmpty()) rows.addFirst(new String[]{t.get(KEY + "column.setpoint"), t.get(KEY + "column.requested"), t.get(KEY + "column.accepted")});
        return rows;
    }

    /** What thins the wall: its mechanism's name, with its pH (one decimal) where its worst spot is wet and has one; empty for none. */
    static String cause(OperationView.Wear w, HeatControlColumn.Texts t) {
        if (w.mechanism() == null) return "";
        String name = t.get("mechanism." + w.mechanism().name().toLowerCase(Locale.ROOT));
        return w.wet() && Double.isFinite(w.ph()) ? t.get(KEY + "cause_ph", name, fixed(w.ph(), 1)) : name;
    }

    /** A table's cell pad (the text's room in its cell is its width less this), and the widest a number cell grows. */
    public static final int PAD = CompositionTable.PAD, CELL_MAX = CompositionTable.CELL_MAX;

    /**
     * A table's columns on a glass {@code w} wide: each as wide as its widest text and its pad; the room left widens the
     * number cells up to {@link #CELL_MAX} each, then the name. No cell is narrower than its widest text, so no text is cut
     * where the needs fit (the gates hold that at every width the Operation page takes).
     */
    public static int[] widths(List<String[]> rows, int w, Measure m) {
        return CompositionTable.widths(rows, w, m);
    }

    /** {@link #table(Canvas, Rect, int[], List, Measure, int[])} with every name in the text colour. */
    public static int table(Canvas c, Rect box, int[] widths, List<String[]> rows, Measure m) {
        return table(c, box, widths, rows, m, null);
    }

    /**
     * A table on the glass: its header muted under a rule, every second entry on a band ({@link DialogColumns#BAND}), the
     * name left (in {@code names[r]}'s colour where given) and the numbers right-aligned in their cells; returns the top of
     * the line after its last.
     */
    public static int table(Canvas c, Rect box, int[] widths, List<String[]> rows, Measure m, int @Nullable [] names) {
        return table(c, box, widths, rows, m, names, false);
    }

    /** {@link #table(Canvas, Rect, int[], List, Measure, int[])} with its last cell a text, left in its cell, where {@code text}. */
    public static int table(Canvas c, Rect box, int[] widths, List<String[]> rows, Measure m, int @Nullable [] names, boolean textCell) {
        int y = box.y() + 2;
        for (int r = 0; r < rows.size() && y + 10 <= box.bottom(); r++, y += PITCH) {
            if (r > 0 && r % 2 == 0) c.fill(box.x(), y - 2, box.right(), y + PITCH - 2, DialogColumns.BAND);
            int x = box.x() + 3;
            for (int i = 0; i < widths.length; i++) {
                String text = rows.get(r)[i];
                boolean left = i == 0 || textCell && i == widths.length - 1 && r > 0;
                int colour = r == 0 ? Palette.MUTED : i == 0 ? names != null && r < names.length ? names[r] : Palette.TEXT : left ? Palette.TEXT : Palette.ACCENT;
                c.text(text, left ? x : x + widths[i] - PAD - m.width(text), y, colour);
                x += widths[i];
            }
            if (r == 0) c.hLine(box.x() + 2, box.right() - 2, y + 10, Palette.LINE);
        }
        return y;
    }

    // ---- Numbers ----

    static String fixed(double v, int decimals) {
        return Double.isFinite(v) ? String.format(Locale.ROOT, "%." + decimals + "f", v == 0 ? 0 : v) : "—";
    }

    /** A pressure in {@code unit}, to a resolution a reader needs: Pa whole, kPa to 0.1, bar to 0.01, MPa to 0.001. */
    static String pressure(double pascal, PressureUnit unit) {
        int decimals = switch (unit) {
            case PASCAL -> 0;
            case KILOPASCAL -> 1;
            case BAR -> 2;
            case MEGAPASCAL -> 3;
        };
        return fixed(Double.isFinite(pascal) ? unit.display(pascal) : Double.NaN, decimals);
    }
}
