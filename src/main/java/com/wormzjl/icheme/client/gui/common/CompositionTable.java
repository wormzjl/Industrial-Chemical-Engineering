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

    private final List<String[]> rows;

    private CompositionTable(List<String[]> rows) {
        this.rows = List.copyOf(rows);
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
        rows.add(new String[]{heading, basis, unit});
        components.stream().sorted(Comparator.comparing(Component::id, order)).forEach(part ->
                rows.add(new String[]{name.apply(part.id()), fixed(part.fraction() * 100, 3), part.amount()}));
        return new CompositionTable(rows);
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
        return place(rows, width, m, true, new int[0], List.of());
    }

    private record Line(List<List<String>> cells, int height, int colour, List<String> note, boolean stacked) {
    }

    static final class Placed {
        private final int[] widths;
        private final List<Line> lines;
        private final int height;
        private Placed(int[] widths, List<Line> lines, int height) {
            this.widths = widths;
            this.lines = List.copyOf(lines);
            this.height = height;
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
                if (row > 0 && row % 2 == 0) c.fill(box.x(), y - 2, box.right(), y + line.height() - 2, DialogColumns.BAND);
                int x = box.x() + 3;
                for (int i = 0; i < line.cells().size(); i++) {
                    int dy = line.stacked() && i > 0 ? line.cells().getFirst().size() * PITCH : 0;
                    int colour = header ? (i == 0 && selectedPhase ? Palette.ACCENT : Palette.MUTED)
                            : i == 0 ? line.colour() : Palette.ACCENT;
                    int right = x + widths[i];
                    for (var cell : line.cells().get(i)) {
                        c.text(cell, i == 0 ? x : right - PAD - m.width(cell), y + dy, colour);
                        dy += PITCH;
                    }
                    x += widths[i];
                }
                int noteY = y + line.height() - PITCH * line.note().size();
                for (var part : line.note()) {
                    c.text(part, box.x() + 6, noteY, Palette.MUTED);
                    noteY += PITCH;
                }
                if (header) c.hLine(box.x() + 2, box.right() - 2, y + line.height() - 2, Palette.LINE);
                y += line.height();
            }
        }
    }

    /** The same rows can also lay out a basic readout with coloured entries and supplemental notes. */
    static Placed place(List<String[]> rows, int width, Measure m, boolean allowStack, int[] colours, List<String> notes) {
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
            int lineCount = stackedRow ? cells.getFirst().size() + cells.stream().skip(1).mapToInt(List::size).max().orElse(0)
                    : cells.stream().mapToInt(List::size).max().orElse(1);
            List<String> note = notes.isEmpty() || row == 0 ? List.of() : m.wrap(notes.get(row - 1), width - 10);
            int pitch = (lineCount + note.size()) * PITCH;
            lines.add(new Line(cells, pitch, row < colours.length ? colours[row] : Palette.TEXT, note, stackedRow));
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
