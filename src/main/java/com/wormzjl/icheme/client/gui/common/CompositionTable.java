package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** Banded component rows or a short message on composition glass. */
public final class CompositionTable {
    static final int PITCH = 12, GAP = 8, PAD = 5, CELL_MAX = 60;
    /** The room a folding heading's mark takes before its text, px. */
    static final int MARK = 9;

    private final List<String[]> rows;
    /** Each row's component id (null for the heading, a message or a row that names none) and its hover ("" for none). */
    private final List<String> ids, hints;
    /** A table that folds under its heading (a stream's Contents): its mark, and whether its rows show. */
    private final boolean folding, open;
    /** Each row's kind: a group's heading row (true) names its group alone, in the heading's colour, on no band. */
    private final boolean[] groups;

    private CompositionTable(List<String[]> rows) {
        this(rows, java.util.Collections.nCopies(rows.size(), null), java.util.Collections.nCopies(rows.size(), ""));
    }

    private CompositionTable(List<String[]> rows, List<String> ids, List<String> hints) {
        this(rows, ids, hints, false, true);
    }

    private CompositionTable(List<String[]> rows, List<String> ids, List<String> hints, boolean folding, boolean open) {
        this(rows, ids, hints, folding, open, null);
    }

    private CompositionTable(List<String[]> rows, List<String> ids, List<String> hints, boolean folding, boolean open, boolean @org.jetbrains.annotations.Nullable [] groups) {
        if (ids.size() != rows.size() || hints.size() != rows.size()) throw new IllegalArgumentException("A table's ids and hovers on its rows");
        if (groups != null && groups.length != rows.size()) throw new IllegalArgumentException("A table's group rows on its rows");
        if (groups != null && groups.length > 0 && groups[0]) throw new IllegalArgumentException("A table's heading is no group row");
        this.groups = groups == null ? new boolean[rows.size()] : groups.clone();
        this.rows = List.copyOf(rows);
        this.ids = java.util.Collections.unmodifiableList(new ArrayList<>(ids));
        this.hints = List.copyOf(hints);
        this.folding = folding;
        this.open = open;
    }

    /**
     * These rows folding under their heading (owner, 2026-12-01: "tags display should be collapsed as default"): a mark
     * before the heading, the rows shown only while {@code open}.
     */
    public CompositionTable folding(boolean open) {
        return new CompositionTable(rows, ids, hints, true, open, groups);
    }

    /** Whether the table folds under its heading. */
    boolean folds() {
        return folding;
    }

    /** Whether its rows show: a table that does not fold always stands open. */
    boolean open() {
        return open;
    }

    /** Rows of three cells, the first the heading, each with its hover ({@code hints} on the same rows, "" for none). */
    public static CompositionTable rows(List<String[]> rows, List<String> hints) {
        return new CompositionTable(rows, java.util.Collections.nCopies(rows.size(), null), hints);
    }

    /**
     * As {@link #rows(List, List)}, with group rows: {@code groups[i]} marks row {@code i} as a group's heading (its first cell
     * its name, the others empty), drawn in the heading's colour on no band; the bands count again after it.
     */
    public static CompositionTable rows(List<String[]> rows, List<String> hints, boolean[] groups) {
        return new CompositionTable(rows, java.util.Collections.nCopies(rows.size(), null), hints, false, true, groups);
    }

    /** These rows with each component row's hover from {@code hint} (null or "" for none), by its component id. */
    public CompositionTable withComponentHints(Function<String, String> hint) {
        var next = new ArrayList<String>(hints);
        for (int i = 0; i < rows.size(); i++) {
            var id = ids.get(i);
            if (id == null) continue;
            var text = hint.apply(id);
            next.set(i, text == null ? "" : text);
        }
        return new CompositionTable(rows, ids, next, folding, open, groups);
    }

    /** Each row's component id, in row order (null for the heading or a message). */
    List<String> ids() {
        return ids;
    }

    /** Amount is already on the display basis and in the table's unit. */
    public record Component(String id, double fraction, String amount) {
    }

    public static CompositionTable message(String text) {
        return new CompositionTable(List.<String[]>of(new String[]{text}));
    }

    public static CompositionTable components(String heading, String basis, String unit, List<Component> components,
                                               Function<String, String> name, Comparator<String> order) {
        var rows = new ArrayList<String[]>();
        var ids = new ArrayList<String>();
        rows.add(new String[]{heading, basis, unit});
        ids.add(null);
        components.stream().sorted(Comparator.comparing(Component::id, order)).forEach(part -> {
            rows.add(new String[]{name.apply(part.id()), fixed(part.fraction() * 100, 3), part.amount()});
            ids.add(part.id());
        });
        return new CompositionTable(rows, ids, java.util.Collections.nCopies(rows.size(), ""));
    }

    /** Normal boiling point on the network material basis. Unrecognized IDs follow the known components. */
    public static Comparator<String> componentOrder(MaterialCatalog catalog) {
        var network = catalog.requirePackage(FluidMaterialCatalog.networkPackage(catalog));
        var boilingPoints = new HashMap<String, Double>();
        for (var property : network.properties())
            boilingPoints.put(property.component(), property.normalBoilingPoint());
        boilingPoints.putIfAbsent("Water", network.water().boilingTemperature());
        return Comparator.<String>comparingDouble(id -> boilingPoints.getOrDefault(network.canonicalId(id), Double.POSITIVE_INFINITY))
                .thenComparing(Comparator.naturalOrder());
    }

    /** A small positive value remains visibly nonzero at the usual three-decimal resolution. */
    public static String amount(double displayValue) {
        return displayValue > 0 && displayValue < .0005 ? "<0.001" : fixed(displayValue, 3);
    }

    static String fixed(double value, int decimals) {
        return Double.isFinite(value) ? String.format(Locale.ROOT, "%." + decimals + "f", value == 0 ? 0 : value) : "—";
    }

    Placed place(int width, Measure m) {
        // A folded table shows its heading's name alone; an open one its rows under its heading.
        if (folding && !open)
            return place(List.<String[]>of(new String[]{rows.getFirst()[0]}), width, m, true, new int[0], List.of())
                    .withHints(List.of(hints.getFirst())).withMark(Mark.CLOSED);
        var placed = place(rows, width, m, true, new int[0], List.of(), groups).withHints(hints);
        return folding ? placed.withMark(Mark.OPEN) : placed;
    }

    /** A folding heading's mark: none, closed (pointing right) or open (pointing down). */
    enum Mark { NONE, CLOSED, OPEN }

    private record Line(List<List<String>> cells, int height, int colour, List<String> note, boolean stacked, boolean group) {
    }

    static final class Placed {
        private final int[] widths;
        private final List<Line> lines;
        private final int height;
        private final List<String> hints;
        private final Mark mark;
        private Placed(int[] widths, List<Line> lines, int height) {
            this(widths, lines, height, java.util.Collections.nCopies(lines.size(), ""), Mark.NONE);
        }
        private Placed(int[] widths, List<Line> lines, int height, List<String> hints, Mark mark) {
            this.widths = widths;
            this.lines = List.copyOf(lines);
            this.height = height;
            this.hints = List.copyOf(hints);
            this.mark = mark;
        }

        Placed withMark(Mark value) {
            return new Placed(widths, lines, height, hints, value);
        }

        /** The heading's mark: a folding table opens and closes on its heading line. */
        Mark mark() {
            return mark;
        }

        int headingHeight() {
            return lines.getFirst().height();
        }

        /** Row {@code row}'s height, px. */
        int rowHeight(int row) {
            return lines.get(row).height();
        }

        /** Whether row {@code row} is a group's heading row. */
        boolean group(int row) {
            return lines.get(row).group();
        }

        /**
         * Whether row {@code row} lies on a band: every second entry after the heading, counted again from each group row; the
         * heading and a group row never.
         */
        boolean banded(int row) {
            if (row <= 0 || lines.get(row).group()) return false;
            int entry = 0;
            for (int k = row; k > 0 && !lines.get(k).group(); k--) entry++;
            return entry % 2 == 0;
        }

        /** Whether a cell's line is wider than its column on {@code m} (a cut): the gates' check. */
        boolean cut(Measure m) {
            int all = Arrays.stream(widths).sum();
            for (var line : lines)
                for (int i = 0; i < line.cells().size(); i++) {
                    int room = line.stacked() && i == 0 ? all : widths[i];
                    for (var cell : line.cells().get(i)) if (m.width(cell) > room - PAD) return true;
                }
            return false;
        }

        Placed withHints(List<String> value) {
            return new Placed(widths, lines, height, value, mark);
        }

        /** The hover of the row at {@code y} from the table's top (a row's band reaches 2 px above its text), or null. */
        @org.jetbrains.annotations.Nullable String hintAt(int y) {
            int top = -2;
            for (int row = 0; row < lines.size(); row++) {
                int bottom = top + lines.get(row).height();
                if (y >= top && y < bottom) return hints.get(row).isEmpty() ? null : hints.get(row);
                top = bottom;
            }
            return null;
        }

        int height() {
            return height;
        }

        int firstEntryVisibleHeight(int viewportHeight) {
            int heading = lines.getFirst().height();
            if (lines.size() == 1) return heading;
            int first = lines.get(1).height();
            return heading + first <= viewportHeight ? heading + first : heading + PITCH;
        }

        void draw(Canvas c, Rect box, int y, Measure m, boolean selectedPhase) {
            for (int row = 0; row < lines.size(); row++) {
                var line = lines.get(row);
                if (y + line.height() < box.y()) {
                    y += line.height();
                    continue;
                }
                if (y >= box.bottom()) break;
                boolean header = row == 0;
                if (banded(row)) c.fill(box.x(), y - 2, box.right(), y + line.height() - 2, DialogColumns.BAND);
                int x = box.x() + 3;
                // A folding heading's mark before its name: pointing right while closed, down while open.
                int indent = header && mark != Mark.NONE ? MARK : 0;
                if (indent > 0) {
                    int markX = x, markY = y + 1;
                    boolean closed = mark == Mark.CLOSED;
                    c.batch(() -> {
                        for (int k = 0; k < 3; k++) {
                            if (closed) c.fill(markX + k, markY + k, markX + k + 1, markY + 6 - k, Palette.MUTED);
                            else c.fill(markX + k, markY + 1 + k, markX + 6 - k, markY + 2 + k, Palette.MUTED);
                        }
                    });
                }
                for (int i = 0; i < line.cells().size(); i++) {
                    int dy = line.stacked() && i > 0 ? line.cells().getFirst().size() * PITCH : 0;
                    int colour = header ? (i == 0 && selectedPhase ? Palette.ACCENT : Palette.MUTED)
                            : line.group() ? Palette.MUTED : i == 0 ? line.colour() : Palette.ACCENT;
                    int right = x + widths[i];
                    for (var cell : line.cells().get(i)) {
                        c.text(cell, i == 0 ? x + indent : right - PAD - m.width(cell), y + dy, colour);
                        dy += PITCH;
                    }
                    x += widths[i];
                }
                int noteY = y + line.height() - PITCH * line.note().size();
                for (var part : line.note()) {
                    c.text(part, box.x() + 6, noteY, Palette.MUTED);
                    noteY += PITCH;
                }
                if (header && mark != Mark.CLOSED) c.hLine(box.x() + 2, box.right() - 2, y + line.height() - 2, Palette.LINE);
                y += line.height();
            }
        }
    }

    /** The same rows can also lay out a basic readout with coloured entries and supplemental notes. */
    static Placed place(List<String[]> rows, int width, Measure m, boolean allowStack, int[] colours, List<String> notes) {
        return place(rows, width, m, allowStack, colours, notes, null);
    }

    /** As the overload before, with {@code groups} marking the group rows (null: none). */
    static Placed place(List<String[]> rows, int width, Measure m, boolean allowStack, int[] colours, List<String> notes, boolean @org.jetbrains.annotations.Nullable [] groups) {
        int[] widths = widths(rows, width, m);
        int tailWidth = Arrays.stream(widths).skip(1).sum();
        if (allowStack && widths.length > 1 && widths[0] + tailWidth > width && tailWidth + PAD < width)
            widths[0] = width - tailWidth;
        else
            fit(widths, width);
        boolean canStack = allowStack && widths.length > 1;
        int nameWidth = widths[0] - PAD;
        boolean stackedHeading = canStack && hasLongWord(rows.getFirst()[0], nameWidth, m);
        boolean stackedEntries = canStack && rows.stream().skip(1).anyMatch(row -> hasLongWord(row[0], nameWidth, m));
        var lines = new ArrayList<Line>();
        int height = 0;
        for (int row = 0; row < rows.size(); row++) {
            var cells = new ArrayList<List<String>>();
            boolean stackedRow = row == 0 ? stackedHeading : stackedEntries;
            for (int col = 0; col < widths.length; col++) {
                int room = stackedRow && col == 0 ? width : widths[col];
                cells.add(m.wrap(rows.get(row)[col], room - PAD));
            }
            boolean group = groups != null && row < groups.length && groups[row];
            // A group row is its name alone: its empty cells take no line of their own, stacked or not.
            int lineCount = group ? cells.getFirst().size()
                    : stackedRow ? cells.getFirst().size() + cells.stream().skip(1).mapToInt(List::size).max().orElse(0)
                    : cells.stream().mapToInt(List::size).max().orElse(1);
            List<String> note = notes.isEmpty() || row == 0 ? List.of() : m.wrap(notes.get(row - 1), width - 10);
            int pitch = (lineCount + note.size()) * PITCH;
            lines.add(new Line(cells, pitch, row < colours.length ? colours[row] : Palette.TEXT, note, stackedRow, group));
            height += pitch;
        }
        return new Placed(widths, lines, height);
    }

    private static boolean hasLongWord(String text, int width, Measure measure) {
        return Arrays.stream(text.split(" ")).anyMatch(word -> measure.width(word) > width);
    }

    /** Size to the widest cells first, then give spare room to the numbers up to the shared cap. */
    static int[] widths(List<String[]> rows, int width, Measure m) {
        int count = rows.getFirst().length;
        int[] widths = new int[count];
        for (var row : rows) for (int i = 0; i < count; i++) widths[i] = Math.max(widths[i], m.width(row[i]) + PAD);
        int spare = width - Arrays.stream(widths).sum();
        for (int i = 1; i < count && spare > 0; i++) {
            int grow = Math.min(spare / (count - i), Math.max(0, CELL_MAX - widths[i]));
            widths[i] += grow;
            spare -= grow;
        }
        if (spare > 0) widths[0] += spare;
        return widths;
    }

    static void fit(int[] widths, int available) {
        for (int excess = Arrays.stream(widths).sum() - available; excess > 0; excess--) {
            int largest = 0;
            for (int i = 1; i < widths.length; i++) if (widths[i] > widths[largest]) largest = i;
            widths[largest]--;
        }
    }
}
