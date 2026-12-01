package com.wormzjl.icheme.client.gui.tutorial.cards;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.science.integrity.CorrosionLaw;
import com.wormzjl.icheme.science.solute.TagUnits;
import com.wormzjl.icheme.science.tutorial.cards.CrudeContentsData;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

/**
 * The card "contents" (guide step {@code crude/contents}, batch 2026-11-16-solute-reaction-system, WP9 P6; the owner's
 * pick B; its caption names the crude): the medium crude's Contents rows as a vessel's Contents table names them (the page's labels and units), each
 * with its colour group; pressing a row shows under the table where that content bites in a plant. The step is done when
 * every row was pressed. Its numbers: the rows and the sample column's readings from the recording
 * ({@link CrudeContentsData}); sulfur's onset from the corrosion law ({@link CorrosionLaw#sulfidationOnset}); the cracking
 * record's lower temperature and the sulfur dioxide per kg of sulfur from the recording. Temperatures in the client's unit.
 */
public final class Contents implements Card {
    public static final String NAME = "contents";
    public static final String KEY = "tutorial.icheme.card." + NAME;
    /** A row's height, px. */
    public static final int ROW_H = 10;
    /** The groups' colours: chloride, sulfur, coke, metals. */
    static final int CHLORIDE = 0xFF79B4DE, SULFUR = 0xFFF2D46B, COKE = 0xFFB8653A, METALS = 0xFFB3C0CA;

    /** A row: its page key's word ({@code gui.icheme.fluid.contents_<id>}), its value and unit as the page shows them, its colour and its line. */
    public record Row(String id, double value, int digits, String unit, int colour, String textKey) {
        public String labelKey() {
            return "gui.icheme.fluid.contents_" + id;
        }

        public String shown() {
            return String.format(Locale.ROOT, "%." + digits + "f %s", value, unit);
        }
    }

    /** A row in its tag's page unit ({@link TagUnits}). */
    private static Row row(TagUnits.Unit unit, double value, int colour, String textKey) {
        return new Row(unit.key(), value, unit.decimals(), unit.unit(), colour, textKey);
    }

    private final CrudeContentsData.Recording data;
    private final List<Row> rows;

    public Contents() {
        this(CrudeContentsData.load());
    }

    Contents(CrudeContentsData.Recording data) {
        this.data = data;
        var c = data.contents();
        rows = List.of(
                row(TagUnits.SALT, c.salt(), CHLORIDE, KEY + ".salt"),
                row(TagUnits.HYDROLYSABLE, c.hydrolysableChloride(), CHLORIDE, KEY + ".hydrolysable"),
                row(TagUnits.SULFUR, c.sulfur(), SULFUR, KEY + ".sulfur"),
                row(TagUnits.ASPHALTENES, c.asphaltenes(), COKE, KEY + ".asphaltenes"),
                row(TagUnits.RESINS, c.resins(), COKE, KEY + ".resins"),
                row(TagUnits.NICKEL, c.nickel(), METALS, KEY + ".metals"),
                row(TagUnits.VANADIUM, c.vanadium(), METALS, KEY + ".metals"));
    }

    public List<Row> rows() {
        return rows;
    }

    @Override
    public String captionKey() {
        return KEY;
    }

    @Override
    public Control control() {
        return Control.NONE;
    }

    @Override
    public String controlKey() {
        return null;
    }

    @Override
    public List<String> textKeys() {
        var out = new ArrayList<>(List.of(KEY + ".press"));
        for (var r : rows) {
            if (!out.contains(r.textKey())) out.add(r.textKey());
            out.add(r.labelKey());
        }
        return out;
    }

    @Override
    public List<Hit> hits(Rect area, int option) {
        var out = new ArrayList<Hit>();
        for (int i = 0; i < rows.size(); i++) out.add(new Hit(i, new Rect(area.x() + 2, area.y() + 3 + i * ROW_H, area.w() - 4, ROW_H)));
        return out;
    }

    @Override
    public boolean done(double control, Set<Integer> visited) {
        return visited.size() >= rows.size();
    }

    /** Row {@code i}'s line, its numbers filled: temperatures by {@code state}'s format. */
    public String line(int i, State state, Function<String, String> tr) {
        var r = rows.get(i);
        var col = data.column();
        String crack = state.temperature().apply(data.crackingKelvin());
        return switch (r.id()) {
            case "salt" -> Chain.fill(tr.apply(r.textKey()), String.format(Locale.ROOT, "%.2f", col.topPh()), String.format(Locale.ROOT, "%.1f", col.topRate()));
            case "sulfur" -> Chain.fill(tr.apply(r.textKey()), state.temperature().apply(CorrosionLaw.sulfidationOnset()), String.format(Locale.ROOT, "%.2f", col.bottomRate()),
                    String.format(Locale.ROOT, "%.1f", data.so2PerKgSulfur()));
            case "asphaltenes", "resins" -> Chain.fill(tr.apply(r.textKey()), crack);
            default -> tr.apply(r.textKey());
        };
    }

    /**
     * Whether every row's name and value stand side by side in a drawing {@code width} px wide. Where they do not (a long
     * name, written out in full, in the smallest window), the rows hold the names alone and the pressed row's line leads
     * with its value ({@link #text}).
     */
    public boolean beside(int width, Measure m, Function<String, String> tr) {
        int nameW = 0, valueW = 0;
        for (var r : rows) {
            nameW = Math.max(nameW, m.width(tr.apply(r.labelKey())) + 12);
            valueW = Math.max(valueW, m.width(r.shown()));
        }
        return 4 + nameW + 4 + valueW <= width - 8;
    }

    /** The text under the table: the pressed row's line, led by its value where the rows hold no values; else the prompt. */
    public String text(State state, boolean beside, Function<String, String> tr) {
        if (state.hit() < 0 || state.hit() >= rows.size()) return tr.apply(KEY + ".press");
        String line = line(state.hit(), state, tr);
        return beside ? line : rows.get(state.hit()).shown() + ": " + line;
    }

    @Override
    public void draw(Canvas c, Rect area, State state, Skin skin, Function<String, String> tr) {
        var m = c.measure();
        int x = area.x() + 4, w = area.w() - 8, nameW = 0, valueW = 0;
        for (var r : rows) {
            nameW = Math.max(nameW, m.width(tr.apply(r.labelKey())) + 12);
            valueW = Math.max(valueW, m.width(r.shown()));
        }
        boolean beside = beside(area.w(), m, tr);
        int valueX = x + nameW + 4;
        var hits = hits(area, state.option());
        c.batch(() -> {
            for (int i = 0; i < rows.size(); i++) {
                var r = hits.get(i).rect();
                if (i == state.hit()) c.fill(r.x(), r.y(), r.right(), r.bottom(), 0xFF33475A);
                else if (i % 2 == 1) c.fill(r.x(), r.y(), r.right(), r.bottom(), 0x14FFFFFF);
                c.fill(x, r.y() + 2, x + 6, r.y() + 8, rows.get(i).colour());
                // A row pressed once keeps a mark at its end.
                if (state.visited().contains(i)) c.fill(r.right() - 5, r.y() + 3, r.right() - 2, r.y() + 6, Palette.TEAL);
            }
        });
        for (int i = 0; i < rows.size(); i++) {
            var r = rows.get(i);
            int y = hits.get(i).rect().y() + 1;
            c.text(tr.apply(r.labelKey()), x + 9, y, Palette.TEXT);
            if (beside) c.text(r.shown(), valueX + valueW - m.width(r.shown()), y, Palette.ACCENT);
        }
        int y = hits.getLast().rect().bottom() + 4;
        boolean chosen = state.hit() >= 0 && state.hit() < rows.size();
        String text = text(state, beside, tr);
        for (var line : m.wrap(text, w)) {
            if (y + 8 > area.bottom()) break;
            c.text(line, x, y, chosen ? Palette.TEXT : Palette.MUTED);
            y += 10;
        }
    }
}
