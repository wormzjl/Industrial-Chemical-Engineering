package com.wormzjl.icheme.client.gui.common.kit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * A column of rows placed top to bottom in one pass from its width (GUI_TOOLKIT_PLAN.md section 1): function groups,
 * lines, paragraphs, choices, field, meter and setting rows, button rows, bars and gaps. A placed row keeps its rect, the texts it draws, the
 * slots its fields and buttons take, and its hover text. The same placement draws the rows, places the widgets and answers
 * clicks and hovers, so they cannot drift apart. No text is cut (owner, 2026-10-28: "make sure characters are rendered
 * correctly"): a text wider than its row wraps, and a button row whose texts do not fit side by side stacks its buttons.
 */
public final class Column {
    public sealed interface Row permits Group, Line, Paragraph, Choice, Field, Wide, Reading, Words, Setting, Buttons, Selector, Bar, Split, Gauge, Gap {
    }

    /**
     * A function group (owner, 2026-10-28: "Text plate and function group should be better designed so new users are not
     * overwhelmed"; GUI_TOOLKIT_PLAN.md section 11): its rows in a frame, {@link #INSET} px in, under a plate that names the
     * function in a word or two. The plate's hover (or null) says more. The skin draws the frame and the plate.
     * A group may reserve a wider area for unit suffixes; with {@code wrapUnits} false a ratio unit stays whole, and where
     * it is wider than the place it is the label's last line.
     */
    public record Group(String title, @Nullable String hint, List<Row> rows, int suffixWidth, boolean wrapUnits) implements Row {
        public Group(String title, @Nullable String hint, List<Row> rows) {
            this(title, hint, rows, UNIT);
        }

        public Group(String title, @Nullable String hint, List<Row> rows, int suffixWidth) {
            this(title, hint, rows, suffixWidth, true);
        }

        public Group {
            rows = List.copyOf(rows);
            if (suffixWidth < UNIT) throw new IllegalArgumentException("Unit suffix narrower than the standard width");
        }
    }

    /** A line of text, wrapped to the width where it is wider. */
    public record Line(String text, int colour) implements Row {
    }

    /** Text wrapped to the width. */
    public record Paragraph(String text, int colour, @Nullable String hint) implements Row {
        public Paragraph(String text,int colour){this(text,colour,null);}
    }

    /**
     * One choice of a list: its title (wrapped beside the mark), its hover (or null), whether it is chosen, and the action
     * a click on it runs (null: none); its title's {@code colour} (0: the plain text's, the accent where chosen; a colour set wins
     * over the accent, as the alarm beacon's chosen sound waiting for Apply, amber).
     */
    public record Choice(String title, @Nullable String hint, boolean selected, @Nullable String action, int colour) implements Row {
        public Choice(String title, @Nullable String hint, boolean selected, @Nullable String action) {
            this(title, hint, selected, action, 0);
        }
    }

    /**
     * A labelled entry, a value the player types: its key, label, unit and hint; its box ({@link #BOX} px) at the row's
     * right, the unit after the box in its {@link #UNIT} px, a wider ratio unit broken at its slash there. A label wider
     * than its share of the row wraps beside the box in two lines, its words whole; a label that needs more lines, or holds
     * a word wider than its share, goes above its box alone, wrapped to the row, and the other rows of its group stay
     * beside (the box where it always is; owner, 2026-12-09: "Put text in 2 lines when you can, this applies to all
     * gui").
     */
    public record Field(String key, String label, String unit, @Nullable String hint) implements Row {
    }

    /** An entry across the whole row, with no label or unit: a name. Its slot, keyed {@code key}, takes the same widget as a {@link Field}'s. */
    public record Wide(String key, @Nullable String hint) implements Row {
    }

    /**
     * An indicating meter, a value the plant reads and the player cannot type (owner: "need to differentiate editable value
     * fields with non-editable"): laid out as a {@link Field}, beside or above its box by the same rule, its box drawn by the skin ({@link Skin#meter}). Its slot,
     * keyed {@code key}, takes no widget. The box shows the value to the digits it holds ({@link Format#meter}); the hover gives
     * it in full where that rounds it.
     */
    public record Reading(String key, String label, String value, String unit, @Nullable String hint) implements Row {
    }

    /**
     * A reading in words, a name the plant gives (what damages a wall, its material): its label on the lines above, then a
     * meter's window across the row, one meter high and a line higher for each further line, its words lit in the meters'
     * colour ({@link Skin#words}) and wrapped whole. It starts {@link #ABOVE_GAP} lower, so its label does not read as part of
     * the row above. It takes no slot.
     */
    public record Words(String label, String value, @Nullable String hint) implements Row {
    }

    /**
     * A set point the player steps rather than types (the equipment constructor's sizes and places, GUI_REVIEW.md order
     * 3): laid out as a {@link Field}, beside or above its box by the same rule, its box an LCD showing {@code value} ({@link Skin#field}), its slot keyed
     * {@code key} taking no widget. With {@code steps}, a [−] and a [+] button ({@link #STEP} px each, {@link #minus} and
     * {@link #plus}) stand before the box, and the label wraps in the share they leave; without, the value is set
     * elsewhere (an imported design's) and shows on the same LCD, in line.
     */
    public record Setting(String key, String label, String value, String unit, @Nullable String hint, boolean steps) implements Row {
        /** The [−] button: key {@code key + "-"}, the setting's hint on hover. */
        public Button minus() {
            return new Button(key + "-", "-", true, hint);
        }

        /** The [+] button: key {@code key + "+"}. */
        public Button plus() {
            return new Button(key + "+", "+", true, hint);
        }
    }

    /** Buttons side by side, sharing the width; one a row, each the whole width, where a text does not fit its share. */
    public record Buttons(List<Button> buttons) implements Row {
        public Buttons {
            buttons = List.copyOf(buttons);
            if (buttons.isEmpty()) throw new IllegalArgumentException("A button row without buttons");
        }
    }

    /**
     * A button: its key, text, whether a click acts, its hover (or null), whether it is latched (the position a selector
     * or a switch stands in: the side shown, Off or On; lit from behind), and whether it is a display key ({@link
     * Skin#softKey}: a basis or a unit, which changes what the screen shows, not the plant).
     */
    public record Button(String key, String text, boolean active, @Nullable String hint, boolean latched, boolean soft) {
        public Button(String key, String text, boolean active, @Nullable String hint) {
            this(key, text, active, hint, false, false);
        }

        public Button(String key, String text, boolean active, @Nullable String hint, boolean latched) {
            this(key, text, active, hint, latched, false);
        }
    }

    /** One rotary control with two named positions and the action and hint for each position. */
    public record Selector(String title, Button off, Button on) implements Row {
        public String key() {
            return on.key();
        }

        public Button target() {
            return on.latched() ? off : on;
        }

        public RotarySwitch.State state(boolean waiting) {
            return new RotarySwitch.State(on.latched(), waiting);
        }
    }

    /**
     * Shares of a whole in one bar, each in its colour, over a legend of one share a line: its label at the left, its
     * value at the right (a phase split). The legend's height is the shares' count, whatever their values, so rows
     * under it keep their places; its hover (or null) says more.
     */
    public record Split(List<Share> shares, @Nullable String hint) implements Row {
        public Split {
            shares = List.copyOf(shares);
        }
    }

    /** A share of a {@link Split}: its label, its value as shown, its amount, its colour. */
    public record Share(String label, String value, double amount, int colour) {
    }

    /** A bar filled to {@code share} of its width. */
    public record Bar(double share) implements Row {
        public Bar {
            if (!(share >= 0 && share <= 1)) throw new IllegalArgumentException("A bar's share outside 0 to 1");
        }
    }

    /**
     * A labelled bar of one share (batch 2026-11-17-dynamic-settling, the drum's Separation group; owner: "C: bars and
     * section"): its label, a bar filled to {@code share} (0 to 1) in {@code colour}, then {@code value} right-aligned in a
     * meter's box place ({@link #BOX}) and {@code unit} in the unit place ({@link #UNIT}), so values and units stand in
     * line with the {@link Reading} rows above and below. The bars of a group's gauges start at one x, after the group's
     * widest gauge label, and end at one x; where a label leaves the bar too short, the group's gauge labels go above
     * their bars. Its slot, keyed {@code key}, is its box place and takes no widget; its hover is {@code hint}.
     */
    public record Gauge(String key, String label, double share, int colour, String value, String unit, @Nullable String hint) implements Row {
        public Gauge {
            if (!(share >= 0 && share <= 1)) throw new IllegalArgumentException("A gauge's share outside 0 to 1");
        }
    }

    public record Gap(int height) implements Row {
        public Gap {
            if (height < 0) throw new IllegalArgumentException("A negative gap");
        }
    }

    /** A field's or a meter's box, the same in every row (five 7-segment digits); a widget's height; the gap between buttons side by side. */
    public static final int BOX = 46, WIDGET = 18, BUTTON_GAP = 4;
    /** A group: its rows' inset from the frame, its plate's height over the plate's lines, the gap under the frame. */
    public static final int INSET = 4, PLATE_PAD = 4, GROUP_GAP = 4;
    /**
     * The gap over a label that stands above its box when the row just before it has its label beside its box, so the
     * label above does not read as that label's next line.
     */
    public static final int ABOVE_GAP = 4;

    /** A group's plate height for {@code lines} lines of title. */
    public static int plate(int lines) {
        return lines * Measure.LINE + PLATE_PAD;
    }

    /**
     * Row heights: a line, a field row, a button row, a bar; each further line of a wrapped text adds 10 px.
     * {@link #DEFAULT} is the process screens' spacing; {@link #COMPACT} fits more rows in a short screen.
     */
    public record Metrics(int line, int field, int buttons, int bar) {
        public static final Metrics DEFAULT = new Metrics(12, 24, 24, 12), COMPACT = new Metrics(11, 20, 20, 10);

        public Metrics {
            if (line < Measure.LINE || field < WIDGET || buttons < WIDGET || bar < 8) throw new IllegalArgumentException("Rows lower than what they draw");
        }
    }
    /** A field row's label width: the row less the box, the unit and their gaps (4 + {@link #BOX} + 3 + {@link #UNIT}). */
    public static final int FIELD_TAIL = 76;
    /**
     * A unit's place after the box, the same in every row (°C, bar, kPa, m/s, kg/s, m³/h): boxes and units stand in line
     * down a column (owner: "Try to align them somehow", "make alignment a rule"). A wider ratio unit breaks at its slash
     * onto two lines in this place; a wider unit that cannot break so is the label's last line.
     */
    public static final int UNIT = 23;
    private static final int WRAPPED_UNIT_HEIGHT = 2 * Measure.LINE;
    private static final UnitSuffix STANDARD_UNITS = new UnitSuffix(UNIT, true);

    private record UnitSuffix(int width, boolean wrap) {
        /** A slash that starts the second line, 0 for a single line, or -1 if the unit does not fit. */
        int lineBreak(String unit, Measure measure) {
            if (measure.width(unit) <= width) return 0;
            if (wrap) {
                for (int slash = unit.indexOf('/', 1); slash > 0 && slash < unit.length() - 1; slash = unit.indexOf('/', slash + 1)) {
                    if (measure.width(unit.substring(0, slash)) <= width && measure.width(unit.substring(slash)) <= width) return slash;
                }
            }
            return -1;
        }
    }

    /** A stepper's width, and the room a {@link Setting}'s two take before its box: [−], 2 px, [+], 2 px. */
    public static final int STEP = 14, STEPPERS = 2 * STEP + 4;

    /**
     * A row as placed: its rect, its widget slots by key, the lines it draws, how many of them lead (a field's label;
     * after them its unit), and its hover text (or null). A group is placed before its rows, its rect around them.
     * A positive unit break splits the full suffix in {@code texts} at the slash that starts its second line.
     */
    public record Placed(Row row, Rect rect, Map<String, Rect> slots, List<String> texts, int lead, @Nullable String hover,
                         @Nullable Rect mark, int unitBreak) {
        public Placed {
            slots = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(slots));
            texts = List.copyOf(texts);
        }

        /** A row that draws no mark of its own placement ({@code mark}: a {@link Gauge}'s bar). */
        public Placed(Row row, Rect rect, Map<String, Rect> slots, List<String> texts, int lead, @Nullable String hover) {
            this(row, rect, slots, texts, lead, hover, null, 0);
        }

        /** The available suffix space after the value box, or null when no unit is drawn there. */
        public @Nullable Rect unitSlot() {
            if (unitText().isEmpty()) return null;
            var box = slots.values().iterator().next();
            int x = box.right() + 3;
            int singleY = mark == null ? box.y() + 5 : mark.y();
            int height = unitBreak > 0 ? WRAPPED_UNIT_HEIGHT : Measure.LINE;
            return new Rect(x, unitTop(box, singleY), rect.right() - x, height);
        }

        /** The suffix's displayed lines after the value box, empty if there is no suffix there. */
        public List<String> unitLines() {
            String unit = unitText();
            if (unit.isEmpty()) return List.of();
            if (unitBreak > 0) return List.of(unit.substring(0, unitBreak), unit.substring(unitBreak));
            return List.of(unit);
        }

        /** The width of the widest suffix line, or zero when the suffix is absent. */
        public int unitWidth(Measure measure) {
            int width = 0;
            for (var line : unitLines()) width = Math.max(width, measure.width(line));
            return width;
        }

        private int unitTop(Rect box, int singleY) {
            return unitBreak > 0 ? box.y() + Math.max(0, (box.h() - WRAPPED_UNIT_HEIGHT) / 2) : singleY;
        }

        private String unitText() {
            return texts.size() > lead && !(row instanceof Words) ? texts.getLast() : "";
        }
    }

    /** The widest value a {@link Gauge} shows, right-aligned in its box place: the bar ends before it. */
    public static final String GAUGE_VALUE = "100.0";
    /** A gauge bar's height, and the shortest bar its label leaves beside it before the group's labels go above. */
    public static final int GAUGE_BAR = 8, GAUGE_MIN = 20;

    private final List<Placed> rows;
    private final Rect bounds;

    private Column(List<Placed> rows, Rect bounds) {
        this.rows = List.copyOf(rows);
        this.bounds = bounds;
    }

    /** {@code rows} placed from ({@code x}, {@code y}) down, {@code width} wide. */
    public static Column place(List<? extends Row> rows, int x, int y, int width, Measure m) {
        return place(rows, x, y, width, m, Metrics.DEFAULT);
    }

    /**
     * {@code rows} placed from ({@code x}, {@code y}) down, {@code width} wide, at row heights {@code metrics}. The column
     * ends at its last group's frame: the gap under it separates nothing.
     */
    public static Column place(List<? extends Row> rows, int x, int y, int width, Measure m, Metrics metrics) {
        if (width < FIELD_TAIL + 20) throw new IllegalArgumentException("A column narrower than a field row");
        var placed = new ArrayList<Placed>();
        int bottom = place(rows, x, y, width, m, metrics, STANDARD_UNITS, placed);
        if (!rows.isEmpty() && rows.getLast() instanceof Group) bottom -= GROUP_GAP;
        return new Column(placed, new Rect(x, y, width, bottom - y));
    }

    /**
     * Places {@code rows} into {@code out}, a group before its own rows; returns the bottom. Each entry, meter and setting
     * stands beside its box where its label fits there in two lines, words whole ({@link #beside}), else above its box,
     * whatever the other rows of its group do (owner, 2026-12-09: "Put text in 2 lines when you can, this applies to all
     * gui"). A label above its box right after a row whose label stands beside its box starts {@link #ABOVE_GAP} lower.
     * Every box has one width and one place in its row, so boxes and units stand in line down the column whatever the
     * rows hold.
     */
    private static int place(List<? extends Row> rows, int x, int y, int w, Measure m, Metrics h, UnitSuffix units, List<Placed> out) {
        // A group's gauges: their bars start after the widest gauge label (-1: every gauge label above its bar).
        int widest = rows.stream().filter(Gauge.class::isInstance).mapToInt(row -> m.width(((Gauge) row).label())).max().orElse(0);
        int gauge = widest + 6 + GAUGE_MIN <= gaugeEnd(w, m, units.width()) ? widest + 6 : -1;
        int at = y;
        for (var row : rows) {
            if (row instanceof Group g) {
                // The plate over the frame's top edge, its rows under it; the group's rect takes the gap under its frame.
                var title = m.wrap(g.title(), w - 2 * INSET - 8);
                int index = out.size();
                out.add(null);
                int inner = w - 2 * INSET;
                int bottom = place(g.rows(), x + INSET, at + plate(title.size()) + 2, inner, m, h, unitSuffix(g, inner, m), out) + INSET;
                out.set(index, new Placed(g, new Rect(x, at, w, bottom + GROUP_GAP - at), Map.of(), title, title.size(), g.hint()));
                at = bottom + GROUP_GAP;
            } else {
                if (labelled(row) && !beside(label(row), unit(row), share(row, w, units.width()), m, units) && !out.isEmpty()
                        && out.getLast() != null && labelled(out.getLast().row()) && besideItsBox(out.getLast())) at += ABOVE_GAP;
                var p = row instanceof Gauge g ? gauge(g, x, at, w, m, h, gauge, units) : place(row, x, at, w, m, h, units);
                out.add(p);
                at = p.rect().bottom();
            }
        }
        return at;
    }

    /** Clamp a wider suffix at narrow widths so the value, any steppers and any gauge bar still have room. */
    private static UnitSuffix unitSuffix(Group group, int w, Measure m) {
        if (group.wrapUnits() && group.suffixWidth() == UNIT) return STANDARD_UNITS;
        int reserve = group.rows().stream().anyMatch(row -> row instanceof Setting s && s.steps()) ? STEPPERS : 0;
        if (group.rows().stream().anyMatch(Gauge.class::isInstance)) {
            reserve = Math.max(reserve, m.width(GAUGE_VALUE) + 8 + GAUGE_MIN - BOX);
        }
        int width = Math.max(UNIT, Math.min(group.suffixWidth(), boxX(w, 0) - reserve));
        return new UnitSuffix(width, group.wrapUnits());
    }

    /** Whether a placed entry's, meter's or setting's label stands beside its box (its box on the row's first line). */
    private static boolean besideItsBox(Placed p) {
        return p.slots().values().iterator().next().y() == p.rect().y();
    }

    /** Whether {@code row} is a labelled box: an entry, a meter or a setting. */
    private static boolean labelled(Row row) {
        return row instanceof Field || row instanceof Reading || row instanceof Setting;
    }

    private static String label(Row row) {
        return switch (row) {
            case Field f -> f.label();
            case Setting s -> s.label();
            default -> ((Reading) row).label();
        };
    }

    private static String unit(Row row) {
        return switch (row) {
            case Field f -> f.unit();
            case Setting s -> s.unit();
            default -> ((Reading) row).unit();
        };
    }

    /** A labelled row's share for its label beside the box, in a row {@code w} wide: less a setting's steppers. */
    private static int share(Row row, int w, int suffixWidth) {
        return boxX(w, suffixWidth) - 4 - (row instanceof Setting s && s.steps() ? STEPPERS : 0);
    }

    /** Where a value's box starts, measured from the row's left. */
    private static int boxX(int w, int suffixWidth) {
        return w - BOX - 3 - suffixWidth;
    }

    /** Whether a label (and a unit under it) fits beside its box in {@code share}: two lines at most, every word whole. */
    private static boolean beside(String label, String unit, int share, Measure m, UnitSuffix units) {
        var words = new ArrayList<>(List.of(label.split(" ")));
        int lines = m.wrap(label, share).size();
        if (units.lineBreak(unit, m) < 0) {
            words.add(unit);
            lines++;
        }
        return lines <= 2 && words.stream().allMatch(word -> m.width(word) <= share);
    }

    private static Placed place(Row row, int x, int y, int w, Measure m, Metrics h, UnitSuffix units) {
        boolean beside = labelled(row) && beside(label(row), unit(row), share(row, w, units.width()), m, units);
        var slots = new LinkedHashMap<String, Rect>();
        return switch (row) {
            case Line l -> {
                var lines = m.wrap(l.text(), w);
                yield new Placed(row, new Rect(x, y, w, h.line() + (lines.size() - 1) * Measure.LINE), slots, lines, lines.size(), null);
            }
            case Paragraph p -> {
                var lines = m.wrap(p.text(), w);
                yield new Placed(row, new Rect(x, y, w, lines.size() * Measure.LINE + 4), slots, lines, lines.size(), p.hint());
            }
            case Choice c -> {
                // The title wrapped beside the mark; what it does on hover.
                var lines = m.wrap(c.title(), w - 12);
                yield new Placed(row, new Rect(x, y, w, h.line() + (lines.size() - 1) * Measure.LINE), slots, lines, lines.size(), c.hint());
            }
            case Field f -> labelled(row, f.key(), f.label(), f.unit(), f.hint(), x, y, w, m, h, beside, units);
            case Wide wide -> {
                slots.put(wide.key(), new Rect(x, y, w, WIDGET));
                yield new Placed(row, new Rect(x, y, w, h.field()), slots, List.of(), 0, wide.hint());
            }
            case Reading r -> labelled(row, r.key(), r.label(), r.unit(), r.hint(), x, y, w, m, h, beside, units);
            case Words words -> {
                var lines = new ArrayList<>(m.wrap(words.label(), w));
                int lead = lines.size();
                lines.addAll(m.wrap(words.value(), w - 8));
                int above = ABOVE_GAP + h.line() + (lead - 1) * Measure.LINE;
                var window = new Rect(x, y + above, w, WIDGET + (lines.size() - lead - 1) * Measure.LINE);
                yield new Placed(row, new Rect(x, y, w, above + window.h() + h.field() - WIDGET), slots, lines, lead,
                        words.hint() != null ? words.label() + "\n" + words.hint() : null, window, 0);
            }
            case Setting s -> labelled(row, s.key(), s.label(), s.unit(), s.hint(), x, y, w, m, h, beside, units);
            case Buttons b -> {
                // Side by side while every button keeps 40 px and its text fits; else one button a row, each the whole width.
                int n = b.buttons().size(), bw = (w - BUTTON_GAP * (n - 1)) / n;
                boolean stacked = bw < 40 || b.buttons().stream().anyMatch(button -> m.width(button.text()) > bw - 6);
                for (int i = 0; i < n; i++)
                    slots.put(b.buttons().get(i).key(), stacked ? new Rect(x, y + i * h.buttons(), w, WIDGET) : new Rect(x + i * (bw + BUTTON_GAP), y, bw, WIDGET));
                yield new Placed(row, new Rect(x, y, w, stacked ? n * h.buttons() : h.buttons()), slots, List.of(), 0, null);
            }
            case Selector s -> {
                int width = Math.min(w, RotarySwitch.WIDTH);
                slots.put(s.key(), new Rect(x + (w - width) / 2, y, width, RotarySwitch.COMPACT_HEIGHT));
                yield new Placed(row, new Rect(x, y, w, RotarySwitch.COMPACT_HEIGHT), slots, List.of(), 0, null);
            }
            case Bar ignored -> new Placed(row, new Rect(x, y, w, h.bar()), slots, List.of(), 0, null);
            case Split s -> {
                // The bar, 8 px, then one legend line a share; a label cut only where a row is narrower than a share's
                // label and value side by side.
                var texts = new ArrayList<String>();
                for (var share : s.shares()) texts.add(m.cut(share.label(), Math.max(0, w - 12 - m.width(share.value()) - 6)));
                yield new Placed(row, new Rect(x, y, w, 12 + s.shares().size() * Measure.LINE + 2), slots, texts, texts.size(), s.hint());
            }
            case Gap g -> new Placed(row, new Rect(x, y, w, g.height()), slots, List.of(), 0, null);
            case Gauge g -> gauge(g, x, y, w, m, h, -1, units);
            case Group g -> throw new IllegalStateException("A group is placed with its rows");
        };
    }

    /** Where a gauge's bar ends in a row {@code w} wide, from the row's left: before the widest value, right-aligned in the box place. */
    private static int gaugeEnd(int w, Measure m, int suffixWidth) {
        return boxX(w, suffixWidth) + BOX - m.width(GAUGE_VALUE) - 8;
    }

    /**
     * A gauge's row: beside ({@code start} ≥ 0, the bar's start from the row's left, the same for its group) its label on
     * the bar's line; else its label wrapped to the row on the lines above a bar across the row's left. The box place
     * after the bar holds the value; the unit after it in the unit place, or a wider unit as the label's last line.
     */
    private static Placed gauge(Gauge g, int x, int y, int w, Measure m, Metrics h, int start, UnitSuffix units) {
        int unitBreak = units.lineBreak(g.unit(), m);
        var lines = new ArrayList<>(start >= 0 ? List.of(g.label()) : m.wrap(g.label(), w));
        if (unitBreak < 0) lines.add(g.unit());
        int above = start >= 0 ? 0 : lines.size() * Measure.LINE;
        int line = unitBreak > 0 ? Math.max(h.line() + 1, WRAPPED_UNIT_HEIGHT) : h.line() + 1;
        var texts = new ArrayList<>(lines);
        texts.add(unitBreak < 0 ? "" : g.unit());
        var box = new Rect(x + boxX(w, units.width()), y + above, BOX, line);
        int barY = box.y() + (unitBreak > 0 ? (line - GAUGE_BAR) / 2 : 2);
        var bar = new Rect(x + Math.max(0, start), barY, gaugeEnd(w, m, units.width()) - Math.max(0, start), GAUGE_BAR);
        var slots = new LinkedHashMap<String, Rect>();
        slots.put(g.key(), box);
        int height = above + (start >= 0 ? Math.max(line, lines.size() * Measure.LINE + 2) : line);
        return new Placed(g, new Rect(x, y, w, height), slots, texts, lines.size(), g.hint(), bar, unitBreak);
    }

    /**
     * An entry's, a meter's or a setting's row ({@code beside}: its label fits beside its box). Its label beside the box,
     * wrapped to two lines; or above the box, wrapped to the row. Its box is {@link #BOX} px at the same place in every
     * row, its unit after it in the group's suffix width, so boxes and units stand in line; a ratio unit wider than that
     * place breaks at its slash there, and a unit that cannot break so is the label's last line. A setting's
     * steppers stand before its box, on the box's line: its slot first, then {@code key + "-"} and {@code key + "+"}.
     */
    private static Placed labelled(Row row, String key, String label, String unit, @Nullable String hint, int x, int y, int w, Measure m, Metrics h,
                                   boolean beside, UnitSuffix units) {
        int unitBreak = units.lineBreak(unit, m);
        var lines = new ArrayList<>(m.wrap(label, beside ? share(row, w, units.width()) : w));
        if (unitBreak < 0) lines.add(unit);
        int above = beside ? 0 : h.line() + (lines.size() - 1) * Measure.LINE;
        var texts = new ArrayList<>(lines);
        texts.add(unitBreak < 0 ? "" : unit);
        var box = new Rect(x + boxX(w, units.width()), y + above, BOX, WIDGET);
        var slots = new LinkedHashMap<String, Rect>();
        slots.put(key, box);
        if (row instanceof Setting s && s.steps()) {
            slots.put(s.minus().key(), new Rect(Math.max(x, box.x() - STEPPERS), box.y(), STEP, WIDGET));
            slots.put(s.plus().key(), new Rect(box.x() - STEP - 2, box.y(), STEP, WIDGET));
        }
        int height = unitBreak > 0 ? Math.max(h.field(), WRAPPED_UNIT_HEIGHT) : h.field();
        String hover = hint != null ? label + "\n" + hint : null;
        if (row instanceof Reading r && !Format.meter(r.value()).equals(r.value())) hover = (hover == null ? label : hover) + "\n" + (r.value() + " " + unit).strip();
        return new Placed(row, new Rect(x, y, w, above + height), slots, texts, lines.size(), hover, null, unitBreak);
    }

    public List<Placed> rows() {
        return rows;
    }

    public Rect bounds() {
        return bounds;
    }

    /** Every slot, top to bottom, by key: the widgets' and the boxes of the meters ({@link Reading}) and settings ({@link Setting}). */
    public Map<String, Rect> slots() {
        var all = new LinkedHashMap<String, Rect>();
        for (var p : rows)
            for (var e : p.slots().entrySet())
                if (all.put(e.getKey(), e.getValue()) != null) throw new IllegalStateException("Two widgets with key " + e.getKey());
        return all;
    }

    /** The row at content point ({@code px}, {@code py}), or null: a group's own row before the group. */
    public @Nullable Placed at(double px, double py) {
        Placed group = null;
        for (var p : rows)
            if (p.rect().contains(px, py)) {
                if (!(p.row() instanceof Group)) return p;
                group = p;
            }
        return group;
    }

    /** The action of the choice at content point ({@code px}, {@code py}), or null. */
    public @Nullable String action(double px, double py) {
        var p = at(px, py);
        return p != null && p.row() instanceof Choice c ? c.action() : null;
    }

    /**
     * The hover text at content point ({@code px}, {@code py}): a row's, outside its widgets (they have their own); a
     * meter's and a setting's over its box too.
     */
    public @Nullable String hover(double px, double py) {
        var p = at(px, py);
        if (p == null) return null;
        if (p.row() instanceof Field || p.row() instanceof Wide || p.row() instanceof Buttons) for (var slot : p.slots().values()) if (slot.contains(px, py)) return null;
        if (p.row() instanceof Setting s)
            for (var e : p.slots().entrySet()) if (!e.getKey().equals(s.key()) && e.getValue().contains(px, py)) return null;
        return p.hover();
    }

    /** Draws the rows' texts and marks, moved down by {@code dy}, in today's look; the widgets draw themselves. */
    public void draw(Canvas c, int dy) {
        draw(c, dy, Skin.PLAIN);
    }

    /** Draws the rows' texts and marks, moved down by {@code dy}, in {@code skin}; the widgets draw themselves. */
    public void draw(Canvas c, int dy, Skin skin) {
        for (var p : rows) {
            var r = p.rect().moved(0, dy);
            var texts = p.texts();
            switch (p.row()) {
                case Group ignored -> skin.group(c, new Rect(r.x(), r.y(), r.w(), r.h() - GROUP_GAP), texts);
                case Line l -> {
                    for (int i = 0; i < texts.size(); i++) skin.text(c, texts.get(i), r.x(), r.y() + i * Measure.LINE, l.colour());
                }
                case Paragraph para -> {
                    for (int i = 0; i < texts.size(); i++) skin.text(c, texts.get(i), r.x(), r.y() + i * Measure.LINE, para.colour());
                }
                case Choice ch -> {
                    skin.mark(c, r.x(), r.y(), ch.selected());
                    for (int i = 0; i < texts.size(); i++) skin.text(c, texts.get(i), r.x() + 12, r.y() + i * Measure.LINE,
                            ch.colour() != 0 ? ch.colour() : ch.selected() ? Palette.ACCENT : Palette.TEXT);
                }
                case Field ignored -> labels(c, skin, p, r, dy);
                case Wide ignored -> {
                }
                case Reading reading -> skin.meter(c, labels(c, skin, p, r, dy), Format.meter(reading.value()));
                case Words ignored -> {
                    for (int i = 0; i < p.lead(); i++) skin.text(c, texts.get(i), r.x(), r.y() + ABOVE_GAP + i * Measure.LINE, Palette.MUTED);
                    skin.words(c, p.mark().moved(0, dy), texts.subList(p.lead(), texts.size()));
                }
                case Setting setting -> skin.field(c, labels(c, skin, p, r, dy), setting.value(), "", false);
                case Bar b -> skin.bar(c, new Rect(r.x(), r.y(), r.w(), 8), b.share());
                case Split s -> {
                    var shares = s.shares();
                    double[] amounts = new double[shares.size()];
                    int[] colours = new int[shares.size()];
                    for (int i = 0; i < shares.size(); i++) {
                        amounts[i] = shares.get(i).amount();
                        colours[i] = shares.get(i).colour();
                    }
                    skin.split(c, new Rect(r.x(), r.y(), r.w(), 8), amounts, colours);
                    for (int i = 0; i < shares.size(); i++) {
                        int y = r.y() + 12 + i * Measure.LINE;
                        c.fill(r.x(), y + 1, r.x() + 7, y + 8, colours[i]);
                        skin.text(c, texts.get(i), r.x() + 11, y, Palette.MUTED);
                        String value = shares.get(i).value();
                        skin.text(c, value, r.right() - c.measure().width(value), y, Palette.TEXT);
                    }
                }
                case Gauge g -> {
                    var bar = p.mark().moved(0, dy);
                    var box = p.slots().get(g.key()).moved(0, dy);
                    int top = box.y() > r.y() ? r.y() : bar.y();
                    for (int i = 0; i < p.lead(); i++) skin.text(c, texts.get(i), r.x(), top + i * Measure.LINE, Palette.MUTED);
                    skin.gauge(c, bar, g.share(), g.colour());
                    skin.text(c, g.value(), box.right() - 4 - c.measure().width(g.value()), bar.y(), Palette.TEXT);
                    drawUnit(c, skin, p, box, bar.y());
                }
                case Buttons ignored -> {
                }
                case Selector ignored -> {
                }
                case Gap ignored -> {
                }
            }
        }
    }

    /**
     * The line pitch inside a label of several lines beside its box, px: vanilla chat's 9, one under the row's
     * {@link Measure#LINE}, so a label's own lines stand 1 px apart and two such labels in neighbouring compact rows
     * about 3 px apart, with no row taller.
     */
    public static final int BESIDE_PITCH = 9;
    /** A text line's glyph height, px. */
    public static final int GLYPH = 8;

    /** The top of the first line of a label of {@code lead} lines beside {@code box}: the block centred on the box. */
    public static int besideTop(Rect box, int lead) {
        int block = GLYPH + (lead - 1) * BESIDE_PITCH;
        return box.y() + (box.h() - block + 1) / 2;
    }

    /**
     * An entry's or a meter's label and unit; returns its box, moved by {@code dy}. A label above its box on the lines
     * above it; beside it, one line centred on the box, two lines centred on it at {@link #BESIDE_PITCH}; the unit after
     * the box.
     */
    private static Rect labels(Canvas c, Skin skin, Placed p, Rect r, int dy) {
        var texts = p.texts();
        var box = p.slots().values().iterator().next().moved(0, dy);
        boolean above = box.y() > r.y();
        int top = above ? r.y() : p.lead() > 1 ? besideTop(box, p.lead()) : r.y() + 5;
        int pitch = above ? Measure.LINE : BESIDE_PITCH;
        for (int i = 0; i < p.lead(); i++) skin.text(c, texts.get(i), r.x(), top + i * pitch, Palette.MUTED);
        drawUnit(c, skin, p, box, box.y() + 5);
        return box;
    }

    private static void drawUnit(Canvas c, Skin skin, Placed p, Rect box, int singleY) {
        int x = box.right() + 3;
        if (p.unitBreak() > 0) {
            var lines = p.unitLines();
            int y = p.unitTop(box, singleY);
            skin.text(c, lines.getFirst(), x, y, Palette.MUTED);
            skin.text(c, lines.getLast(), x, y + Measure.LINE, Palette.MUTED);
        } else {
            skin.text(c, p.unitText(), x, singleY, Palette.MUTED);
        }
    }
}
