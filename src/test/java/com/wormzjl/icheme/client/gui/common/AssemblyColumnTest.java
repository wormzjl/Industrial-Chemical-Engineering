package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.science.assembly.AssemblyReport;
import com.wormzjl.icheme.science.assembly.AssemblyReport.State;
import com.wormzjl.icheme.science.assembly.AssemblyView;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnComponents.Condenser;
import com.wormzjl.icheme.science.equipment.ColumnComponents.Pump;
import com.wormzjl.icheme.science.equipment.ColumnDesignSpecs.Part;
import com.wormzjl.icheme.science.equipment.ColumnDesignSpecs.Value;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.ColumnTrays.Pumparound;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The assembly screen's panel door (batch 2026-10-28-gui-toolkit, GUI_REVIEW.md order 4): every text it names has its
 * English line; the door column, the glass, the tabs and the footer fit at every width the screen takes (320 to 760 px)
 * and every height, with no text cut, plates in one line, widgets at least 40 px and boxes in line; each state shows its
 * keys; no widget moves while the engine's answers come; the parts list cuts no name and bands every second part; the
 * drawing answers its own parts and ports.
 */
class AssemblyColumnTest {
    private static final Measure M = Measure.fixed(6);
    private static final int[] HEIGHTS = {220, 254, 400, 600};

    /** The smallest column design and the largest (ejector, kettle, four draws, two steams, four pumparounds). */
    private static List<ColumnTrays> designs() {
        return List.of(new ColumnTrays(20, 10, List.of(), List.of(21), List.of(), new ColumnComponents(Condenser.AIR_COOLER, Pump.IN_LINE, List.of(), false, false)),
                new ColumnTrays(20, 10, List.of(3, 6, 9, 12), List.of(18, 21), List.of(new Pumparound(4, 2), new Pumparound(8, 6), new Pumparound(12, 10), new Pumparound(16, 14)),
                        new ColumnComponents(Condenser.EXCHANGER, Pump.STANDARD, List.of(Pump.STANDARD, Pump.IN_LINE, Pump.STANDARD, Pump.IN_LINE), true, true)));
    }

    /** A report on {@code trays}' slots: one slot in every state by turns, the units members at made-up places. */
    private static AssemblyReport report(ColumnTrays trays, boolean complete) {
        var states = State.values();
        var slots = new ArrayList<AssemblyReport.SlotReport>();
        var members = new ArrayList<Long>();
        var all = ColumnBlueprint.of(trays).slots();
        for (int i = 0; i < all.size(); i++) {
            long member = 1000L + i;
            members.add(member);
            slots.add(new AssemblyReport.SlotReport(all.get(i), complete ? State.OK : states[i % states.length], member, AssemblyReport.NONE, ""));
        }
        return new AssemblyReport(slots, List.of(), Set.of(), members);
    }

    /** The door's states: nothing selected before a report; selected with parts to fix; a check pending; all in place; the widest numbers. */
    private static List<AssemblyColumn.Input> inputs(@Nullable String selected) {
        return List.of(new AssemblyColumn.Input(12, -1, false, selected), new AssemblyColumn.Input(29, 13, false, selected),
                new AssemblyColumn.Input(29, 13, true, selected), new AssemblyColumn.Input(29, 0, false, selected),
                new AssemblyColumn.Input(29, 29, false, selected), new AssemblyColumn.Input(9, 1, true, selected));
    }

    private static final List<String> NAMES = Arrays.asList(null, "Reflux pump", "Sour water valve", "Pumparound 4 exchanger", "Flowmeter on the shell bypass valve");

    @Test
    void everyTextTheScreenNamesHasItsEnglishLine() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var name : NAMES) for (var in : inputs(name)) AssemblyColumn.rows(in, t);
        var values = new EnumMap<Value, Double>(Value.class);
        for (var value : Value.values()) values.put(value, 1.);
        var spec = new Part(EquipmentShape.Kind.PUMP, null, Metallurgy.STAINLESS_STEEL, values);
        AssemblyColumn.rows(new AssemblyColumn.Input(15, 3, false, "Reflux pump", spec), t);
        for (boolean operation : new boolean[]{false, true}) for (boolean complete : new boolean[]{false, true}) AssemblyColumn.tabs(operation, complete, t);
        AssemblyColumn.footerButtons(t);
        AssemblyColumn.words(t);
        for (var trays : designs()) {
            var diagram = AssemblyDiagram.of(trays);
            var slots = ColumnBlueprint.of(trays).slots();
            var report = report(trays, false);
            AssemblyColumn.parts(slots, diagram, null, t);
            AssemblyColumn.parts(slots, diagram, report, t);
            AssemblyColumn.status(new AssemblyView(AssemblyView.Status.CHECKED, report, AssemblyReport.NONE), at -> "1, 2, 3", t);
            AssemblyColumn.status(new AssemblyView(AssemblyView.Status.COMPLETE, report(trays, true), AssemblyReport.NONE), at -> "1, 2, 3", t);
        }
        AssemblyColumn.status(AssemblyView.NO_DESIGN, at -> "1, 2, 3", t);
        AssemblyColumn.status(AssemblyView.NOT_VALIDATED, at -> "1, 2, 3", t);
        AssemblyColumn.status(new AssemblyView(AssemblyView.Status.NOT_VALIDATED, null, 42L), at -> "1, 2, 3", t);
        for (var key : List.of("assembly.title", "assembly.no_design", "assembly.operation", "fluid.theme.light", "fluid.theme.dark", "fluid.theme.hint")) t.get(key);
        assertEquals(Set.of(), t.missing);
        assertTrue(t.asked.size() > 40, "the cases ask for the screen's texts: " + t.asked.size());
    }

    /** A plate in one line, no text cut, widgets at least 40 px inside their rows, one per key, boxes in line; the summary in one line. */
    private static void assertFits(Column column, String at) {
        var bounds = column.bounds();
        for (var p : column.rows()) {
            assertTrue(p.rect().x() >= bounds.x() && p.rect().right() <= bounds.right(), at);
            for (var text : p.texts()) assertTrue(M.width(text) <= p.rect().w(), at + ": a text cut: " + text);
            for (var s : p.slots().values()) assertTrue(s.inside(p.rect()) && s.w() >= 40, at + ": a widget " + s);
            if (p.row() instanceof Column.Group g) assertEquals(1, p.texts().size(), at + ": a plate in one line: " + g.title());
        }
        column.slots();
        DeviceColumnTest.assertInLine(column, at);
        // The summary (the Check group's line) stands in one line, so the Selected group's widgets never move with it.
        var summary = column.rows().stream().filter(p -> p.row() instanceof Column.Line).findFirst().orElseThrow();
        assertEquals(1, summary.texts().size(), at + ": the summary in one line: " + summary.texts());
    }

    @Test
    void theDoorFitsAtEveryWidthTheScreenTakes() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var statuses = List.of(t.get("assembly.status.checked", 29, 29, 29), t.get("assembly.status.changed"), t.get("assembly.status.not_validated"),
                t.get("assembly.status.no_design"), t.get("assembly.status.complete"));
        for (int width = 320; width <= 760; width += 7)
            for (int height : HEIGHTS) {
                String at = width + " by " + height;
                var area = AssemblyColumn.area(width, height);
                var glass = AssemblyColumn.glass(width, height, true);
                assertEquals(width - 10, area.right(), at + ": the column 10 px in from the door's edge");
                assertTrue(glass.x() == 5 && glass.right() + 6 == area.x() && glass.y() == area.y() - 3 && glass.bottom() == area.bottom(), at + ": the glass beside the column");
                assertEquals(width - 5, AssemblyColumn.glass(width, height, false).right(), at + ": the glass across the door without a column");
                assertTrue(area.bottom() <= height - AssemblyColumn.DIVIDER - 2, at + ": the column above the footer's divider");
                for (var name : NAMES)
                    for (var in : inputs(name))
                        for (boolean bar : new boolean[]{false, true}) {
                            int w = bar ? area.w() - ScrollView.BAR - 4 : area.w();
                            var column = Column.place(AssemblyColumn.rows(in, t), area.x(), area.y(), w, M, Column.Metrics.COMPACT);
                            assertFits(column, at + (bar ? " narrowed" : "") + " " + in);
                            // A one-line name keeps the column in its area at the lowest door: no bar.
                            if (!bar && (name == null || M.width(name) <= w - 8)) assertTrue(column.bounds().h() <= area.h(), at + ": the column fits its area " + in);
                        }
                var display = AssemblyColumn.display(width);
                for (var s : statuses) assertTrue(M.width(s) <= display.w(), at + ": the status cut: " + s);
                assertEquals(t.get("assembly.title"), TitleStrip.placeKeys(width, 2, t.get("assembly.title"), M).kind(), at + ": the title whole");
                assertEquals(width - 10, AssemblyColumn.theme(width).right(), at + ": the theme key");
                assertEquals(TitleStrip.keys(width, 2).get(0), AssemblyColumn.theme(width), at + ": the theme key where it stood, the help key left of it");
                var tabs = AssemblyColumn.tabs(false, false, t);
                var tabSlots = AssemblyColumn.tabSlots(width);
                for (int i = 0; i < tabs.size(); i++) {
                    var r = tabSlots.get(i);
                    assertTrue(r.x() >= 10 && r.right() <= width - 10 && M.width(tabs.get(i).text()) <= r.w() - 6, at + ": a tab " + r);
                }
                assertFalse(tabSlots.get(0).overlaps(tabSlots.get(1)), at + ": the tabs apart");
                var footer = AssemblyColumn.footer(width, height);
                var buttons = AssemblyColumn.footerButtons(t);
                for (int i = 0; i < buttons.size(); i++) {
                    var r = footer.get(i);
                    assertTrue(r.x() >= 10 && r.right() <= width - 10 && r.y() > height - AssemblyColumn.DIVIDER && M.width(buttons.get(i).text()) <= r.w() - 6, at + ": a footer key " + r);
                }
            }
    }

    /**
     * N1: where a player may build, the column's name stands in the title strip (TitleStripTest), and the Structure page's
     * footer holds Close, Datasheet and Apply (on while the typed name differs), each whole in its slot at every width.
     */
    @Test
    void aNamingFooterAddsApply() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        assertEquals(List.of("close", "datasheet", "apply"), AssemblyColumn.footerButtons(true, t).stream().map(Column.Button::key).toList());
        assertTrue(AssemblyColumn.footerButtons(true, t).getLast().active() && !AssemblyColumn.footerButtons(false, t).getLast().active(), "Apply on while the name differs");
        for (int width = 320; width <= 760; width += 7)
            for (int height : HEIGHTS) {
                String at = width + " by " + height;
                var footer = AssemblyColumn.footer(width, height, 3);
                var keys = AssemblyColumn.footerButtons(true, t);
                for (int i = 0; i < keys.size(); i++) {
                    var r = footer.get(i);
                    assertTrue(r.x() >= 10 && r.right() <= width - 10 && r.y() > height - AssemblyColumn.DIVIDER && M.width(keys.get(i).text()) <= r.w() - 6, at + ": a footer key " + r);
                }
            }
        assertEquals(Set.of(), t.missing);
    }

    private static Map<String, Column.Button> buttons(List<Column.Row> rows) {
        var out = new LinkedHashMap<String, Column.Button>();
        for (var b : ConstructorColumn.buttons(rows)) out.put(b.key(), b);
        return out;
    }

    /** The Check group's summary line and the Selected group's name line. */
    private static List<String> lines(List<Column.Row> rows) {
        var out = new ArrayList<String>();
        for (var row : rows) if (row instanceof Column.Group g) for (var r : g.rows()) if (r instanceof Column.Line l) out.add(l.text());
        return out;
    }

    @Test
    void eachStateShowsItsKeys() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        // With no report or selection, Check parts is available and Selected reads None.
        var fresh = AssemblyColumn.rows(new AssemblyColumn.Input(12, -1, false, null), t);
        assertEquals(List.of("Check", "Selected"), fresh.stream().map(r -> ((Column.Group) r).title()).toList());
        assertEquals(List.of("check"), List.copyOf(buttons(fresh).keySet()));
        assertTrue(buttons(fresh).get("check").active());
        assertEquals(List.of("12 parts to check", "None"), lines(fresh));
        // The selected part's name appears after a check without adding another button.
        var answered = AssemblyColumn.rows(new AssemblyColumn.Input(12, 3, false, "Reflux pump"), t);
        assertEquals(List.of("check"), List.copyOf(buttons(answered).keySet()));
        assertTrue(buttons(answered).get("check").active());
        assertEquals(List.of("12 parts, 3 to fix", "Reflux pump"), lines(answered));
        // A check pending: Check parts can queue another press, and the summary marks the pending one.
        var pending = AssemblyColumn.rows(new AssemblyColumn.Input(12, 3, true, "Reflux pump"), t);
        assertTrue(buttons(pending).get("check").active());
        assertEquals("Check queued", lines(pending).getFirst());
        // Every part in place: nothing to check again.
        var done = AssemblyColumn.rows(new AssemblyColumn.Input(12, 0, false, null), t);
        assertFalse(buttons(done).get("check").active());
        assertEquals("12 parts in place", lines(done).getFirst());
        // The parts to fix: the report's misplaced and missing ones; none known before a report.
        var some = report(designs().getFirst(), false);
        assertEquals(some.misplaced() + some.missing(), AssemblyColumn.input(12, some, false, null, null).fix());
        assertEquals(-1, AssemblyColumn.input(12, null, false, null, null).fix());
        assertEquals(0, AssemblyColumn.input(12, report(designs().getFirst(), true), false, null, null).fix());

        // The tabs: the page shown latched; Operation off until the structure is complete.
        var building = AssemblyColumn.tabs(false, false, t);
        assertTrue(building.get(0).latched() && !building.get(0).active() && !building.get(1).latched() && !building.get(1).active());
        var complete = AssemblyColumn.tabs(false, true, t);
        assertTrue(complete.get(0).latched() && complete.get(1).active());
        var operation = AssemblyColumn.tabs(true, true, t);
        assertTrue(operation.get(0).active() && !operation.get(0).latched() && operation.get(1).latched() && !operation.get(1).active());
        assertEquals(List.of("close", "datasheet"), AssemblyColumn.footerButtons(t).stream().map(Column.Button::key).toList());

        // The status, once: no coordinates on the door; where the structure changed on its hover.
        var changed = AssemblyColumn.status(new AssemblyView(AssemblyView.Status.NOT_VALIDATED, null, 42L), at -> "10, 64, -3", t);
        assertFalse(changed.text().contains("10, 64"), changed.text());
        assertTrue(changed.hint() != null && changed.hint().contains("10, 64, -3"), String.valueOf(changed.hint()));
        assertNull(AssemblyColumn.status(AssemblyView.NOT_VALIDATED, at -> "?", t).hint());
        var report = report(designs().getLast(), false);
        var checked = AssemblyColumn.status(new AssemblyView(AssemblyView.Status.CHECKED, report, AssemblyReport.NONE), at -> "?", t);
        assertEquals(Palette.WARN, checked.palette());
        assertTrue(checked.text().contains(report.connected() + " connected"), checked.text());
        assertEquals(Palette.ACCENT, AssemblyColumn.status(new AssemblyView(AssemblyView.Status.COMPLETE, report(designs().getLast(), true), AssemblyReport.NONE), at -> "?", t).palette());
    }

    @Test
    void selectedPumpShowsSavedDutyWithoutACheckReport() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var pump = new Part(EquipmentShape.Kind.PUMP, null, Metallurgy.STAINLESS_STEEL, Map.of(
                Value.DESIGN_FLOW, 152.4, Value.DISCHARGE_BORE, .15, Value.HEAD, 42.1, Value.SHAFT_POWER, 21_800.,
                Value.MOTOR_RATING, 30_000., Value.NPSH, 2.8, Value.SPEED, 2950.));
        var rows = AssemblyColumn.rows(AssemblyColumn.input(15, null, false, "Reflux pump", pump), t);
        var group = (Column.Group) rows.getLast();
        assertEquals("Design specs", group.title());
        assertEquals(List.of("check"), List.copyOf(buttons(rows).keySet()));
        var meters = new LinkedHashMap<String, Column.Reading>();
        for (var row : group.rows())
            if (row instanceof Column.Reading reading) meters.put(reading.key(), reading);
        assertTrue(group.rows().stream().anyMatch(row -> row instanceof Column.Words words && words.label().equals("Material") && words.value().equals("Stainless steel")), "the material in a window under its label");
        assertEquals("mm", meters.get("assembly.spec.allowance").unit());
        assertEquals("0.15", meters.get("assembly.spec.discharge_bore").value());
        assertEquals("152.4", meters.get("assembly.spec.design_flow").value());
        assertEquals("21.8", meters.get("assembly.spec.shaft_power").value());
        var motor = meters.get("assembly.spec.motor_rating");
        assertEquals("30.0", motor.value());
        assertEquals("kW", motor.unit());

        var unavailable = AssemblyColumn.rows(AssemblyColumn.input(15, null, false, "Water pump", null), t);
        assertEquals("No saved sizing", ((Column.Paragraph) ((Column.Group) unavailable.getLast()).rows().getLast()).text());
        var area = AssemblyColumn.area(320, 240);
        int width = area.w() - ScrollView.BAR - 4;
        var column = Column.place(rows, area.x(), area.y(), width, M, Column.Metrics.COMPACT);
        assertFits(column, "narrow selected pump");
        assertTrue(column.bounds().h() > area.h(), "the specifications use the shared door scroll");
        var design = Column.place(rows, 0, 0, AssemblyColumn.width(464) - ScrollView.BAR - 4, M, Column.Metrics.COMPACT);
        for (var p : design.rows())
            if (p.row() instanceof Column.Reading r && (r.label().equals("Discharge bore") || r.label().equals("Outlet bore") || r.label().equals("Design flow")))
                assertEquals(p.rect().y(), p.slots().values().iterator().next().y(), "beside its box at the design size: " + r.label());
    }

    private static Map<String, Rect> widgets(Column column) {
        var out = new LinkedHashMap<String, Rect>();
        for (var p : column.rows()) if (p.row() instanceof Column.Buttons) out.putAll(p.slots());
        return out;
    }

    /** The screen places its widgets at a rebuild and its texts each frame: the engine's answers (the counts, the check queued, all in place) move no widget. */
    @Test
    void aWidgetKeepsItsSlotWhileTheEngineAnswers() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        for (int width : new int[]{320, 464, 600, 760})
            for (var name : NAMES) {
                var area = AssemblyColumn.area(width, 254);
                Map<String, Rect> first = null;
                for (var in : inputs(name)) {
                    var slots = widgets(Column.place(AssemblyColumn.rows(in, t), area.x(), area.y(), area.w(), M, Column.Metrics.COMPACT));
                    if (first == null) first = slots;
                    else assertEquals(first, slots, width + " " + name + " " + in);
                }
            }
    }

    private static List<AssemblyColumn.Part> parts(AssemblyReport report) {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var trays = designs().getLast();
        var out = new ArrayList<>(AssemblyColumn.parts(ColumnBlueprint.of(trays).slots(), AssemblyDiagram.of(trays), report, t));
        // A heat exchanger's line part's long name, as a part list may hold one.
        out.add(new AssemblyColumn.Part("Flowmeter on the shell bypass valve", "Missing", Palette.RED));
        return out;
    }

    /** No name is cut: a name wraps in its column with its word on its first line, or the list stacks; every line inside the list; a click finds its part. */
    @Test
    void thePartsListCutsNoName() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var words = AssemblyColumn.words(t);
        var parts = parts(report(designs().getLast(), false));
        for (int width = 90; width <= AssemblyColumn.LIST_MAX; width += 5) {
            var list = AssemblyColumn.parts(parts, words, width, M);
            int column = list.stacked() ? width - 3 - AssemblyColumn.MARK - 3 : width - 3 - AssemblyColumn.MARK - 6 - list.words() - 3;
            int entry = -1;
            for (int i = 0; i < list.lines().size(); i++) {
                var line = list.lines().get(i);
                assertTrue(M.width(line.name()) <= column, width + ": a name cut: " + line.name());
                assertTrue(3 + AssemblyColumn.MARK + M.width(line.name()) + (line.word().isEmpty() ? 0 : 6 + M.width(line.word())) + 3 <= width, width + ": a line wider than the list");
                if (line.first()) {
                    assertEquals(entry + 1, line.entry(), width + ": the parts in order, their lines together");
                    entry = line.entry();
                    assertEquals(!list.stacked(), !line.word().isEmpty(), width + ": the word on the name's first line unless stacked");
                } else assertEquals(entry, line.entry(), width + ": a wrapped line follows its part");
                for (var word : line.name().split(" ")) assertTrue(word.isEmpty() || Arrays.asList(parts.get(line.entry()).name().split(" ")).contains(word), width + ": a split word " + word);
                var box = new Rect(0, 100, width, 10_000);
                assertEquals(line.entry(), AssemblyColumn.entry(list, box, 0, 100 + 2 + i * DialogColumns.PITCH + 4), width + ": a click on line " + i);
            }
            assertEquals(parts.size() - 1, entry, width + ": every part listed");
            assertEquals(list.lines().size() * DialogColumns.PITCH + 4, list.height());
        }
        // The list stacks only where a word of a name is wider than the name's column.
        assertFalse(AssemblyColumn.parts(parts.subList(0, 3), words, 200, M).stacked());
        assertTrue(AssemblyColumn.parts(parts, words, 100, M).stacked());
    }

    /** A canvas that records its fills. */
    private static final class Recording implements Canvas {
        final List<int[]> fills = new ArrayList<>();
        final List<String> texts = new ArrayList<>();

        @Override
        public Measure measure() {
            return M;
        }

        @Override
        public void fill(int x0, int y0, int x1, int y1, int argb) {
            fills.add(new int[]{x0, y0, x1, y1, argb});
        }

        @Override
        public void text(String text, int x, int y, int argb) {
            texts.add(text);
        }

        @Override
        public void text(String text, float x, float y, float scale, int argb) {
            texts.add(text);
        }

        @Override
        public void clip(Rect area) {
        }

        @Override
        public void unclip() {
        }
    }

    /** Owner ("B: bands"): every second part's lines lie on a band, the selected part's on the line colour; one mark a part, in its colour. */
    @Test
    void everySecondPartLiesOnABand() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var parts = parts(report(designs().getLast(), false));
        for (int width : new int[]{100, 150, 250}) {
            var list = AssemblyColumn.parts(parts, AssemblyColumn.words(t), width, M);
            var canvas = new Recording();
            AssemblyColumn.draw(canvas, list, new Rect(0, 0, width, 10_000), 0, 2);
            long bands = canvas.fills.stream().filter(f -> f[4] == DialogColumns.BAND).count(), selected = canvas.fills.stream().filter(f -> f[4] == Palette.LINE).count();
            assertEquals(list.lines().stream().filter(l -> l.entry() % 2 == 1 && l.entry() != 2).count(), bands, width + ": the bands");
            assertEquals(list.lines().stream().filter(l -> l.entry() == 2).count(), selected, width + ": the selected part");
            assertEquals(parts.size(), canvas.fills.stream().filter(f -> f[2] - f[0] == 6 && f[3] - f[1] == 6).count(), width + ": one mark a part");
            assertTrue(canvas.texts.containsAll(AssemblyColumn.parts(parts, AssemblyColumn.words(t), width, M).lines().stream().map(AssemblyColumn.PartLine::name).filter(n -> !n.isEmpty()).toList()));
        }
        for (var p : parts(null)) assertEquals(Palette.RED, p.colour(), "every part red before the first report");
    }

    /** The glass: the drawing and the list inside it, apart; the list at least its narrowest where the glass allows, at most its widest (the block's fit: AssemblyBlockTest). */
    @Test
    void theGlassSplitsBetweenTheDrawingAndTheList() {
        var canvas = new Recording();
        for (int width = 320; width <= 760; width += 7)
            for (int height : HEIGHTS) {
                var box = PanelSkin.LIGHT.well(canvas, AssemblyColumn.glass(width, height, true));
                var split = AssemblyColumn.split(box);
                String at = width + " by " + height;
                assertTrue(split.drawing().inside(box) && split.list().inside(box) && !split.drawing().overlaps(split.list()), at);
                assertTrue(split.list().w() >= AssemblyColumn.LIST_MIN && split.list().w() <= AssemblyColumn.LIST_MAX, at + ": the list " + split.list());
                assertEquals(box.right(), split.list().right(), at);
            }
        var design = AssemblyColumn.split(PanelSkin.LIGHT.well(canvas, AssemblyColumn.glass(464, 254, true)));
        assertTrue(design.list().w() >= 145, "at the design size \"Receiver drum\" stands in one line beside its state: " + design.list());
    }
}
