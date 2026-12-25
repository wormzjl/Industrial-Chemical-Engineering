package com.wormzjl.icheme.client.gui.common.kit;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The GUI kit's column and scroll view (batch 2026-10-28-gui-toolkit, GUI_TOOLKIT_PLAN.md sections 4, 10, 11): rows
 * placed in order, inside the width and apart; no text cut (texts wrap, buttons stack); hover and click by the same
 * placement; a scroll clamped to its content; a hidden view or a point outside it takes nothing; a widget shown only
 * wholly inside.
 */
class KitLayoutTest {
    private static final Measure M = Measure.fixed(6);

    private static List<Column.Row> every() {
        return List.of(
                new Column.Buttons(List.of(new Column.Button("a", "Tube side", false, null), new Column.Button("b", "Shell side", true, "Opens it"))),
                new Column.Line("What this side holds", Palette.MUTED),
                new Column.Choice("Hold the outlet temperature", "Sets the bypass to hold it", true, "mode:outlet"),
                new Column.Choice("Off", "The unit runs as built", false, "mode:off"),
                new Column.Field("heatTemperature", "Outlet temperature", "C", null),
                new Column.Field("lowLimit", "Never cool below", "C", "Blank for no limit"),
                new Column.Gap(6),
                new Column.Line("Acting now: the internal bypass", Palette.MUTED),
                new Column.Bar(0.25),
                new Column.Paragraph("The bypass lines are complete: the real valve acts and its flowmeter reads its flow.", Palette.ACCENT));
    }

    @Test
    void rowsArePlacedInOrderInsideTheWidthAndApart() {
        for (int width = 150; width <= 240; width++) {
            var column = Column.place(every(), 20, 74, width, M);
            int at = 74;
            var slots = new ArrayList<Rect>();
            for (var p : column.rows()) {
                assertEquals(at, p.rect().y(), "rows touch, in order, at " + width);
                assertEquals(20, p.rect().x());
                assertEquals(width, p.rect().w());
                at = p.rect().bottom();
                for (var s : p.slots().values()) {
                    assertTrue(s.inside(p.rect()), "a widget inside its row at " + width);
                    for (var other : slots) assertFalse(s.overlaps(other), "widgets apart at " + width);
                    slots.add(s);
                }
                for (var t : p.texts()) assertTrue(M.width(t) <= width, "a text inside the width at " + width + ": " + t);
            }
            assertEquals(new Rect(20, 74, width, at - 74), column.bounds());
            assertEquals(List.of("a", "b", "heatTemperature", "lowLimit"), List.copyOf(column.slots().keySet()));
        }
    }

    @Test
    void aWideRowIsOneEntryAcrossTheWholeWidth() {
        var column = Column.place(List.of(new Column.Wide("add", "Add a component")), 20, 74, 300, M);
        var slot = column.rows().getFirst().slots().get("add");
        assertEquals(20, slot.x());
        assertEquals(300, slot.w());
        assertTrue(slot.inside(column.rows().getFirst().rect()));
        assertEquals(java.util.List.of("add"), java.util.List.copyOf(column.slots().keySet()));
    }

    @Test
    void textsAreCutAndWrappedByTheMeasure() {
        assertEquals("Hold the", M.cut("Hold the outlet", 50));
        assertEquals(List.of("one two", "three"), M.wrap("one two three", 42));
        assertEquals(List.of("abcdefg", "hij"), M.wrap("abcdefghij", 42), "a word too long is cut");
        assertEquals(List.of(""), M.wrap("", 42));
        var p = Column.place(List.of(new Column.Paragraph("one two three four five six", Palette.TEXT)), 0, 0, 100, M).rows().getFirst();
        assertEquals(M.wrap("one two three four five six", 100).size() * Measure.LINE + 4, p.rect().h());
    }

    @Test
    void aRowHoversItsHintOutsideItsWidgets() {
        var column = Column.place(List.of(new Column.Line("A line much longer than the column is wide, wrapped", Palette.TEXT),
                new Column.Choice("Off", "The unit runs as built", false, "mode:off"), new Column.Field("lowLimit", "Never cool below", "C", "Blank for no limit")), 0, 0, 120, M);
        assertNull(column.hover(5, 5), "a wrapped line shows whole: no hover");
        var choice = column.rows().get(1);
        assertEquals("The unit runs as built", column.hover(choice.rect().x() + 20, choice.rect().y() + 3), "a choice's hint on hover");
        var field = column.rows().get(2);
        assertEquals("Never cool below\nBlank for no limit", column.hover(field.rect().x() + 2, field.rect().y() + 5));
        var box = field.slots().get("lowLimit");
        assertNull(column.hover(box.x() + 2, box.y() + 2), "the box has its own tooltip");
    }

    /** Owner, 2026-10-28: "make sure characters are rendered correctly". No row cuts a text: every word is drawn. */
    @Test
    void noRowCutsItsTextTheyWrapAndButtonsStack() {
        String long_ = "A plate wider than the group it names";
        var rows = List.<Column.Row>of(new Column.Group(long_, null, List.of(new Column.Line(long_, Palette.TEXT))),
                new Column.Choice("Outlet temperature held at the set point", "Sets the bypass", true, "mode:t"),
                new Column.Field("r", "Ratio to the other feed of the pair", "", null),
                new Column.Buttons(List.of(new Column.Button("a", "Convection", false, null), new Column.Button("b", "Radiant", true, null))));
        var column = Column.place(rows, 0, 0, 105, M, Column.Metrics.COMPACT);
        for (var p : column.rows()) {
            for (var t : p.texts()) assertTrue(M.width(t) <= p.rect().w(), "a text inside its row: " + t);
            var words = String.join(" ", p.texts()).replace("  ", " ").strip();
            switch (p.row()) {
                case Column.Group g -> assertEquals(g.title(), words);
                case Column.Line l -> assertEquals(l.text(), words);
                case Column.Choice c -> assertEquals(c.title(), words);
                case Column.Field f -> assertEquals(f.label(), String.join(" ", p.texts().subList(0, p.lead())));
                default -> {
                }
            }
        }
        var line = column.rows().get(1);
        assertEquals(11 + (line.texts().size() - 1) * Measure.LINE, line.rect().h(), "a wrapped line: a line's height and 10 px each further line");
        assertTrue(line.texts().size() > 1);
        var buttons = column.rows().get(4);
        var a = buttons.slots().get("a");
        var b = buttons.slots().get("b");
        assertEquals(new Rect(0, buttons.rect().y(), 105, Column.WIDGET), a, "\"Convection\" does not fit half the row: one button a row, the whole width");
        assertEquals(new Rect(0, buttons.rect().y() + 20, 105, Column.WIDGET), b);
        assertEquals(40, buttons.rect().h());
        var wide = Column.place(List.of(rows.get(3)), 0, 0, 160, M, Column.Metrics.COMPACT).rows().getFirst();
        assertEquals(20, wide.rect().h(), "side by side where both fit");
    }

    @Test
    void aChoiceRunsItsActionOnlyInsideItsRow() {
        var column = Column.place(every(), 20, 74, 180, M);
        var choice = column.rows().get(2);
        assertEquals("mode:outlet", column.action(choice.rect().x() + 3, choice.rect().y() + 3));
        assertEquals("mode:outlet", column.action(choice.rect().right() - 1, choice.rect().bottom() - 1));
        assertEquals("mode:off", column.action(choice.rect().x() + 3, choice.rect().bottom()));
        var line = column.rows().get(1);
        assertNull(column.action(line.rect().x() + 3, line.rect().y() + 3));
        assertNull(column.action(19, choice.rect().y() + 3), "left of the column");
    }

    @Test
    void aScrollClampsToItsContentAndAHiddenViewTakesNothing() {
        var view = new ScrollView();
        view.layout(new Rect(100, 74, 150, 100), 254, 250);
        assertEquals(150, view.max());
        assertFalse(view.wheel(99, 80, -1), "left of the viewport");
        assertTrue(view.wheel(120, 80, -1));
        assertEquals(ScrollView.STEP, view.offset());
        for (int i = 0; i < 10; i++) view.wheel(256, 80, -1);
        assertEquals(150, view.offset(), "the bar takes the wheel too; clamped");
        view.layout(new Rect(100, 74, 150, 100), 254, 120);
        assertEquals(20, view.offset(), "a shorter content clamps the offset");
        assertEquals(94.0, view.contentY(74));
        view.shown(false);
        assertFalse(view.wheel(120, 80, 1));
        assertFalse(view.press(256, 80, 0));
        assertFalse(view.inside(120, 80));
        view.shown(true);
        assertTrue(view.press(256, 74, 0));
        assertEquals(0, view.offset(), "a press at the bar's top scrolls to the top");
        assertTrue(view.drag(174));
        assertEquals(20, view.offset(), "a drag to the bar's foot scrolls to the end");
        view.release();
        assertFalse(view.drag(80));
        view.layout(new Rect(100, 74, 150, 100), 254, 60);
        assertFalse(view.wheel(120, 80, -1), "content that fits does not scroll");
        assertFalse(view.press(256, 80, 0));
    }

    @Test
    void aWidgetShowsOnlyWhollyInsideTheViewport() {
        var view = new ScrollView();
        view.layout(new Rect(0, 100, 200, 100), 204, 400);
        assertTrue(view.visible(new Rect(10, 100, 58, 18)));
        assertFalse(view.visible(new Rect(10, 190, 58, 18)), "across the foot");
        view.wheel(10, 120, -1);
        assertEquals(new Rect(10, 160, 58, 18), view.onScreen(new Rect(10, 190, 58, 18)));
        assertTrue(view.visible(new Rect(10, 190, 58, 18)));
        assertFalse(view.visible(new Rect(10, 110, 58, 18)), "across the top once scrolled");
        view.shown(false);
        assertFalse(view.visible(new Rect(10, 190, 58, 18)));
    }

    /** Owner, 2026-10-28: "Text plate and function group should be better designed so new users are not overwhelmed". */
    @Test
    void aGroupFramesItsRowsUnderItsPlateAndHoversItsHintOnItsOwnSpace() {
        var rows = List.<Column.Row>of(new Column.Group("Set point", "What to hold", List.of(new Column.Field("t", "Outlet", "C", null),
                new Column.Buttons(List.of(new Column.Button("a", "Run", false, null, true), new Column.Button("b", "Stop", true, null))))), new Column.Line("After", Palette.TEXT));
        var column = Column.place(rows, 10, 0, 150, M, Column.Metrics.COMPACT);
        var group = column.rows().get(0);
        var field = column.rows().get(1);
        var buttons = column.rows().get(2);
        int top = Column.plate(1) + 2;
        assertEquals(new Rect(10 + Column.INSET, top, 150 - 2 * Column.INSET, 20), field.rect(), "the rows inset, under the plate");
        assertEquals(top + 20, buttons.rect().y());
        int frame = buttons.rect().bottom() + Column.INSET;
        assertEquals(new Rect(10, 0, 150, frame + Column.GROUP_GAP), group.rect(), "the group round its rows, and the gap under its frame");
        assertEquals(List.of("Set point"), group.texts());
        assertEquals(frame + Column.GROUP_GAP, column.rows().get(3).rect().y(), "the next row under the gap");
        assertEquals("What to hold", column.hover(12, 2), "the plate's space hovers the group's hint");
        assertEquals("What to hold", column.hover(12, frame - 2), "and the frame's");
        assertNull(column.hover(field.rect().x() + 2, field.rect().y() + 5), "a row inside answers for itself");
        assertEquals(List.of("t", "a", "b"), List.copyOf(column.slots().keySet()));
        assertTrue(((Column.Buttons) buttons.row()).buttons().getFirst().latched());
        assertFalse(new Column.Button("x", "X", true, null).latched(), "a button is not latched unless it says so");
    }

    @Test
    void aSkinDrawsTheMarksTheBarsAndTheTonesItsRowsName() {
        var texts = new ArrayList<String>();
        var calls = new ArrayList<String>();
        var canvas = new Canvas() {
            @Override
            public Measure measure() {
                return M;
            }

            @Override
            public void fill(int x0, int y0, int x1, int y1, int argb) {
            }

            @Override
            public void text(String text, int x, int y, int argb) {
                texts.add(text + "@" + Integer.toHexString(argb));
            }

            @Override
            public void text(String text, float x, float y, float scale, int argb) {
            }

            @Override
            public void clip(Rect area) {
            }

            @Override
            public void unclip() {
            }
        };
        var skin = new Skin() {
            @Override
            public int tone(int palette) {
                return palette == Palette.MUTED ? 0xFF123456 : palette;
            }

            @Override
            public void mark(Canvas c, int x, int y, boolean selected) {
                calls.add("mark " + x + "," + y + " " + selected);
            }

            @Override
            public void bar(Canvas c, Rect r, double share) {
                calls.add("bar " + r + " " + share);
            }

            @Override
            public void scrollbar(Canvas c, Rect track, Rect thumb, boolean dragging) {
                calls.add("scrollbar " + track + " " + thumb);
            }
        };
        var column = Column.place(every(), 20, 74, 180, M);
        column.draw(canvas, -10, skin);
        var choice = column.rows().get(2).rect();
        var bar = column.rows().get(8).rect();
        assertEquals(List.of("mark 20," + (choice.y() - 10) + " true", "mark 20," + (choice.bottom() - 10) + " false", "bar " + new Rect(20, bar.y() - 10, 180, 8) + " 0.25"), calls);
        assertTrue(texts.contains("What this side holds@ff123456"), "a muted line in the skin's tone: " + texts);
        var view = new ScrollView();
        view.layout(new Rect(20, 74, 180, 100), 204, 400);
        view.drawBar(canvas, skin);
        assertEquals("scrollbar " + new Rect(204, 74, ScrollView.BAR, 100) + " " + new Rect(204, 74, ScrollView.BAR, 25), calls.getLast(), "the thumb a quarter of the track");
        Column.place(List.of(new Column.Group("Mode", null, List.of(new Column.Line("x", Palette.TEXT)))), 0, 0, 150, M).draw(canvas, 0, new Skin() {
            @Override
            public void group(Canvas c, Rect r, List<String> title) {
                calls.add("group " + r + " " + String.join("|", title));
            }

            @Override
            public void mark(Canvas c, int x, int y, boolean selected) {
            }

            @Override
            public void bar(Canvas c, Rect r, double share) {
            }

            @Override
            public void scrollbar(Canvas c, Rect track, Rect thumb, boolean dragging) {
            }
        });
        assertEquals("group " + new Rect(0, 0, 150, Column.plate(1) + 2 + 12 + Column.INSET) + " Mode", calls.getLast(), "the skin draws a group's frame and plate");
    }

    /**
     * Owner, 2026-12-09: "Put text in 2 lines when you can, this applies to all gui". A label stands beside its box, in two
     * lines where it must, words whole; a label that cannot goes above its box alone, and its neighbours stay beside. The
     * boxes stand in line either way.
     */
    @Test
    void aLabelStandsBesideItsBoxInTwoLinesElseAboveItAlone() {
        int boxX = 150 - Column.FIELD_TAIL + 4;
        var two = Column.place(List.of(new Column.Field("t", "Set point", "C", null), new Column.Field("r", "Ratio to the other feed", "", null)), 0, 0, 150, M);
        var inline = two.rows().get(0);
        assertEquals(24, inline.rect().h(), "54 px of label beside the box: one row");
        assertEquals(new Rect(boxX, 0, Column.BOX, Column.WIDGET), inline.slots().get("t"));
        var beside = two.rows().get(1);
        assertEquals(24, beside.rect().h(), "138 px of label in 74 px: two lines beside the box, the row no taller");
        assertEquals(new Rect(boxX, 24, Column.BOX, Column.WIDGET), beside.slots().get("r"), "the box in line with the others");
        assertEquals(List.of("Ratio to the", "other feed"), beside.texts().subList(0, beside.lead()), "words whole");
        assertNull(beside.hover(), "nothing cut, no hint: no hover");
        // Compact rows (20 px) keep their height; a two-line label beside its box is drawn 9 px a line, centred on the box,
        // so its own lines stand 1 px apart and two such labels in neighbouring rows 3 px or more apart.
        var compact = Column.place(List.of(new Column.Field("r", "Ratio to the other feed", "", null), new Column.Field("s", "Share of the third feed", "", null)),
                0, 0, 150, M, Column.Metrics.COMPACT);
        assertEquals(List.of(20, 20), compact.rows().stream().map(p -> p.rect().h()).toList(), "no row taller");
        var drawn = new java.util.LinkedHashMap<String, Integer>();
        compact.draw(new Canvas() {
            @Override
            public Measure measure() {
                return M;
            }

            @Override
            public void fill(int x0, int y0, int x1, int y1, int argb) {
            }

            @Override
            public void text(String text, int x, int y, int argb) {
                drawn.put(text, y);
            }

            @Override
            public void text(String text, float x, float y, float scale, int argb) {
            }

            @Override
            public void clip(Rect area) {
            }

            @Override
            public void unclip() {
            }
        }, 0, Skin.PLAIN);
        for (var p : compact.rows()) {
            assertEquals(2, p.lead(), p.texts() + " in two lines");
            int first = drawn.get(p.texts().get(0)), second = drawn.get(p.texts().get(1));
            var box = p.slots().values().iterator().next();
            assertEquals(Column.BESIDE_PITCH, second - first, "9 px a line");
            assertEquals(1, Column.BESIDE_PITCH - Column.GLYPH, "1 px between a label's own lines");
            assertTrue(Math.abs((first + second + Column.GLYPH) - (2 * box.y() + box.h())) <= 1, "the label centred on its box");
        }
        int lastBottom = drawn.get("other feed") + Column.GLYPH, nextTop = drawn.get(compact.rows().get(1).texts().get(0));
        assertTrue(nextTop - lastBottom >= 3, "two two-line labels apart: " + (nextTop - lastBottom) + " px");

        for (var other : List.of("Ratio to the other feed of the pair", "Interconnection limit")) {
            // Three lines, or a 90 px word in a 74 px share: that label goes above its box; its neighbour stays beside.
            var above = Column.place(List.of(new Column.Field("t", "Set point", "C", null), new Column.Field("p", other, "", null)), 0, 0, 150, M);
            var first = above.rows().get(0);
            assertEquals(24, first.rect().h(), other + ": the short label stays beside its box");
            assertEquals(new Rect(boxX, 0, Column.BOX, Column.WIDGET), first.slots().get("t"));
            var second = above.rows().get(1);
            assertEquals(boxX, second.slots().get("p").x(), "the boxes in line");
            assertTrue(second.slots().get("p").y() > second.rect().y(), other + ": above its box");
            assertEquals(24 + Column.ABOVE_GAP, second.rect().y(), other + ": a gap after the label beside its box, so it reads as a label of its own");
            for (var t : second.texts()) assertTrue(M.width(t) <= 150, "wrapped to the row: " + t);
        }

        // The gap stands only between a label beside its box and a label above the next box: none over the first row, none
        // between two labels above.
        var two_above = Column.place(List.of(new Column.Field("a", "Interconnection limit", "", null), new Column.Field("b", "Interconnection limit", "", null),
                new Column.Field("t", "Set point", "C", null)), 0, 0, 150, M);
        assertEquals(0, two_above.rows().get(0).rect().y(), "no gap over the first row");
        assertEquals(two_above.rows().get(0).rect().bottom(), two_above.rows().get(1).rect().y(), "no gap between two labels above");
        assertEquals(two_above.rows().get(1).rect().bottom(), two_above.rows().get(2).rect().y(), "no gap over a label beside");
        var after = Column.place(List.of(new Column.Group("G", null, List.of(new Column.Field("w", "Interconnection limit", "", null)))), 0, 0, 150, M);
        assertEquals(after.rows().get(0).rect().y() + Column.plate(1) + 2, after.rows().get(1).rect().y(), "no gap under a plate");

        // Each group decides alone: a group of labels above leaves its neighbour's beside.
        var groups = Column.place(List.of(new Column.Group("A", null, List.of(new Column.Field("w", "Interconnection limit", "", null))),
                new Column.Group("B", null, List.of(new Column.Field("t", "Set point", "C", null)))), 0, 0, 150, M);
        assertEquals(12 + 24, groups.rows().get(1).rect().h(), "A's label above its box");
        assertEquals(24, groups.rows().get(3).rect().h(), "B's label beside its box");
    }

    /**
     * Owner: "Try to align them somehow", "make alignment a rule for GUI creating" (GUI_TOOLKIT_PLAN.md section 14): every
     * box of a column has one width and one place, its unit after it in one place, whatever unit a row holds; a unit wider
     * than its place is the label's last line. No unit is cut.
     */
    @Test
    void everyBoxAndUnitStandsInLineAndAWideUnitGoesUnderItsLabel() {
        var column = Column.place(List.of(
                new Column.Group("Set point", null, List.of(new Column.Field("q", "Flow", "m3/h", null), new Column.Field("t", "Outlet", "C", null))),
                new Column.Group("Readings", null, List.of(new Column.Reading("v", "Speed", "1.6", "m/s", null), new Column.Reading("f", "Flow", "120.0", "kmol/min", null)))),
                0, 0, 150, M);
        int boxX = 150 - Column.INSET - Column.FIELD_TAIL + 4;
        var boxes = column.rows().stream().filter(p -> p.row() instanceof Column.Field || p.row() instanceof Column.Reading).map(p -> p.slots().values().iterator().next()).toList();
        assertEquals(4, boxes.size());
        for (var box : boxes) assertEquals(List.of(boxX, Column.BOX), List.of(box.x(), box.w()), "one width and one place down the column: " + box);
        var flow = column.rows().get(5);
        assertEquals(List.of("Flow", "kmol/min"), flow.texts().subList(0, flow.lead()), "48 px of unit, 24 px before its slash, in a 23 px place: under the label");
        assertEquals("", flow.texts().getLast(), "nothing after the box");
        assertEquals("m/s", column.rows().get(4).texts().getLast(), "18 px of unit: after the box");
        var flows = Column.place(List.of(new Column.Reading("f", "Mass flow", "2.5", "kg/min", null)), 0, 0, 150, M).rows().getFirst();
        assertEquals(List.of("Mass flow", "kg/min"), flows.texts().subList(0, flows.lead()), "the label's words and the unit, each whole");
    }

    @Test
    void aWiderSuffixKeepsLongUnitsAfterAlignedValuesWhenLabelsStack() {
        var settings = new Column.Group("Set points", null, List.of(
                new Column.Field("feed", "Feed flow", "kmol/min", null),
                new Column.Field("reflux", "Reflux ratio", "mol/mol", null),
                new Column.Reading("duty", "Reboiler energy", "31.2", "kJ/mol", null)), 50);
        for (int width : new int[]{140, 188, 300}) {
            var placed = Column.place(List.of(settings), 0, 0, width, M, Column.Metrics.COMPACT);
            var slots = placed.slots();
            int boxX = slots.get("feed").x();
            assertEquals(boxX, slots.get("reflux").x());
            assertEquals(boxX, slots.get("duty").x());
            // Each label decides alone: at 140 px only the one with a word wider than its 37 px share stands above.
            assertEquals(width == 140, slots.get("duty").y() > placed.rows().get(3).rect().y());
            assertEquals(slots.get("feed").y(), placed.rows().get(1).rect().y(), "two lines beside the box");
            for (var row : placed.rows().subList(1, 4)) {
                var box = row.slots().values().iterator().next();
                assertEquals(Column.BOX, box.w());
                assertEquals(50, row.rect().right() - box.right() - 3);
                assertTrue(M.width(row.texts().getLast()) <= 50);
            }
            assertEquals("kmol/min", placed.rows().get(1).texts().getLast());
            assertEquals("mol/mol", placed.rows().get(2).texts().getLast());
            assertEquals("kJ/mol", placed.rows().get(3).texts().getLast());
        }
    }

    @Test
    void longRatioUnitsWrapBesideAlignedValuesInTheRegularFont() {
        var rows = List.<Column.Row>of(new Column.Reading("fouling", "Fouling", "0.2", "m²K/kW", null),
                new Column.Gauge("gas", "Gas", .5, 0, "50.0", "kg/min", null),
                new Column.Field("target", "Target", "kg/s", null),
                new Column.Reading("flow", "Flow", "1.1", "kmol/hour", null));
        var standard = Column.place(List.of(new Column.Group("Standard", null, rows, 36)), 7, 8, 140, M);
        var layout = new Column.Metrics(Measure.LINE, Column.WIDGET, Column.WIDGET, 8);
        var wrapped = Column.place(List.of(new Column.Group("Wrapped", null, rows, 24, true)), 7, 8, 140, M, layout);
        var fouling = wrapped.rows().get(1);
        var gas = wrapped.rows().get(2);
        var target = wrapped.rows().get(3);
        var flow = wrapped.rows().get(4);

        int boxX = wrapped.slots().get("fouling").x();
        int suffixX = boxX + Column.BOX + 3;
        assertEquals(12, boxX - standard.slots().get("fouling").x());
        assertTrue(wrapped.slots().values().stream().allMatch(box -> box.x() == boxX && box.w() == Column.BOX));
        assertEquals(List.of("m²K/kW"), standard.rows().get(1).unitLines());
        assertEquals(List.of("m²K", "/kW"), fouling.unitLines());
        assertEquals("m²K/kW", fouling.texts().getLast());
        assertEquals(18, fouling.unitWidth(M));
        assertEquals(List.of("kg", "/min"), gas.unitLines());
        assertEquals("kg/min", gas.texts().getLast());
        assertEquals(24, gas.unitWidth(M));
        assertEquals(List.of("kg/s"), target.unitLines(), "a short ratio already fits intact");
        for (var placed : List.of(fouling, gas, target)) {
            assertEquals(suffixX, placed.unitSlot().x());
            assertEquals(24, placed.unitSlot().w());
            assertTrue(placed.unitSlot().inside(placed.rect()));
        }
        assertEquals(wrapped.slots().get("fouling").y(), fouling.unitSlot().y());
        assertEquals(wrapped.slots().get("gas").y(), gas.unitSlot().y());
        assertEquals(2 * Measure.LINE, fouling.rect().h(), "the unit needs two lines in this row");
        assertEquals(2 * Measure.LINE, gas.rect().h(), "the shorter gauge row grows to fit");
        assertEquals(Column.WIDGET, target.rect().h(), "a one-line suffix keeps the requested row height");
        assertNull(flow.unitSlot(), "the denominator is too wide to split beside the box");
        assertEquals(List.of("Flow", "kmol/hour"), flow.texts().subList(0, flow.lead()));

        record DrawnText(String value, int x, int y, int colour) {}
        var calls = new ArrayList<DrawnText>();
        var canvas = new Canvas() {
            @Override
            public Measure measure() {
                return M;
            }

            @Override
            public void fill(int x0, int y0, int x1, int y1, int argb) {
            }

            @Override
            public void text(String text, int x, int y, int argb) {
                calls.add(new DrawnText(text, x, y, argb));
            }

            @Override
            public void text(String text, float x, float y, float scale, int argb) {
                fail("Column text uses the regular font: " + text);
            }

            @Override
            public void clip(Rect area) {
            }

            @Override
            public void unclip() {
            }
        };
        int scroll = -7;
        var skin = PanelSkin.LIGHT;
        wrapped.draw(canvas, scroll, skin);
        int colour = skin.tone(Palette.MUTED);
        int foulingY = fouling.unitSlot().y() + scroll;
        int gasY = gas.unitSlot().y() + scroll;
        assertEquals(List.of(
                new DrawnText("m²K", suffixX, foulingY, colour),
                new DrawnText("/kW", suffixX, foulingY + Measure.LINE, colour),
                new DrawnText("kg", suffixX, gasY, colour),
                new DrawnText("/min", suffixX, gasY + Measure.LINE, colour),
                new DrawnText("kg/s", suffixX, target.unitSlot().y() + scroll, colour)),
                calls.stream().filter(call -> call.x() == suffixX && !call.value().isEmpty()).toList());
    }

    /** A reading in words: its label above, clear of the row before it, then a window across the row that holds every line of its value whole. */
    @Test
    void wordsStandInAWindowUnderTheirLabel() {
        var rows = List.<Column.Row>of(new Column.Reading("life", "Time to failure", "620.0", "min", null), new Column.Words("Material", "Chrome steel", "What it is made of."),
                new Column.Words("Wall damage mechanism", "High-temperature hydrogen attack under salt", null));
        for (int width = 96; width <= 240; width++) {
            var column = Column.place(rows, 0, 0, width, M, Column.Metrics.COMPACT);
            for (int i = 1; i <= 2; i++) {
                var p = column.rows().get(i);
                var window = p.mark();
                assertEquals(List.of(p.rect().x(), p.rect().w()), List.of(window.x(), window.w()), "across the row at " + width);
                assertTrue(window.y() >= p.rect().y() + Column.ABOVE_GAP + p.lead() * Measure.LINE && window.inside(p.rect()), "under its label at " + width);
                int lines = p.texts().size() - p.lead();
                assertEquals(Column.WIDGET + (lines - 1) * Measure.LINE, window.h(), "a line higher for each further line at " + width);
                for (var line : p.texts().subList(p.lead(), p.texts().size())) assertTrue(M.width(line) <= window.w() - 8, "cut at " + width + ": " + line);
                assertTrue(p.slots().isEmpty() && p.unitLines().isEmpty() && p.unitSlot() == null, "no widget, no unit");
            }
            assertEquals("Material\nWhat it is made of.", column.rows().get(1).hover());
        }
    }

    /** A meter shows a number to the digits its window holds, so every meter of a door reads in the same digits; the hover gives it in full. */
    @Test
    void aMeterShowsTheDigitsItsWindowHolds() {
        for (var c : List.of(List.of("1.58594", "1.5859"), List.of("7.47196", "7.4720"), List.of("101.3250", "101.33"), List.of("176760.0", "176760"),
                List.of("9.99996", "10.000"), List.of("99999.6", "100000"), List.of("-1.58594", "-1.586"), List.of("328.7", "328.7"), List.of("4680.0", "4680.0"),
                List.of("—", "—"), List.of("None", "None"), List.of("1.23e-05", "1.23e-05")))
            assertEquals(c.get(1), Format.meter(c.get(0)), c.get(0));
        for (var c : List.of(List.of("10.200000", "10.2"), List.of("220.0000", "220.0"), List.of("101.3250", "101.325"), List.of("-0.500000", "-0.5"), List.of("4200", "4200"), List.of("", ""), List.of("P-101.0", "P-101.0")))
            assertEquals(c.get(1), Format.entry(c.get(0)), "an entry loses only the zeros that end it: " + c.get(0));
        for (var value : List.of("1.58594", "101.3250", "9.99996", "-1.58594"))
            assertTrue(PanelSkin.segmentsWidth(Format.meter(value)) <= Column.BOX - 6, value + " in 7-segment digits");
        var rows = List.<Column.Row>of(new Column.Reading("long", "Actual", "1.58594", "bar", "The bed's."), new Column.Reading("bare", "Allowed", "7.47196", "bar", null),
                new Column.Reading("short", "Inlet", "328.7", "°C", "At the top."));
        var column = Column.place(rows, 0, 0, 152, M);
        assertEquals("Actual\nThe bed's.\n1.58594 bar", column.rows().get(0).hover());
        assertEquals("Allowed\n7.47196 bar", column.rows().get(1).hover());
        assertEquals("Inlet\nAt the top.", column.rows().get(2).hover(), "nothing rounded, nothing added");
    }

    /**
     * Batch 2026-11-17-dynamic-settling (owner: "C: bars and section"): a gauge is a label, a bar in its colour and a value
     * in a meter's box place with its unit after it. A group's bars start after its widest gauge label and end at one x;
     * where that leaves too short a bar, every gauge label goes above its bar. Its slot takes no widget; its hover is its
     * hint. The skin draws the bar as a split bar, the value right-aligned in the box place.
     */
    @Test
    void aGaugeIsALabelledBarInLineWithTheMeters() {
        var rows = List.<Column.Row>of(new Column.Group("Separation", null, List.of(new Column.Reading("m", "Pressure", "2.50", "bar", null),
                new Column.Gauge("g", "Gas", 1, 0xFFB3C0CA, "100.0", "%", "The gas's share"), new Column.Gauge("w", "Water", .4, 0xFF549BD2, "40.0", "%", null))));
        for (int width = 150; width <= 300; width++) {
            var column = Column.place(rows, 0, 0, width, M);
            var meter = column.rows().get(1);
            var gas = column.rows().get(2);
            var water = column.rows().get(3);
            assertEquals(meter.slots().get("m").x(), gas.slots().get("g").x(), "the value in a meter's box place at " + width);
            assertEquals(Column.BOX, gas.slots().get("g").w());
            assertEquals(List.of(gas.mark().x(), gas.mark().right()), List.of(water.mark().x(), water.mark().right()), "bars from one x to one x at " + width);
            assertEquals(M.width("Water") + 6, gas.mark().x() - gas.rect().x(), "after the widest label at " + width);
            assertTrue(gas.mark().right() <= gas.slots().get("g").right() - 4 - M.width(Column.GAUGE_VALUE), "the bar ends before the value at " + width);
            assertEquals(List.of("Gas", "%"), gas.texts());
            assertEquals("The gas's share", column.hover(gas.slots().get("g").x() + 2, gas.slots().get("g").y() + 2));
            assertNull(column.hover(water.rect().x() + 1, water.rect().y() + 1), "no hint, no hover");
            assertEquals(gas.rect().bottom(), water.rect().y());
        }
        assertThrows(IllegalArgumentException.class, () -> new Column.Gauge("g", "Gas", 1.01, 0, "", "%", null));
        // A label that leaves less than the shortest bar: the group's gauge labels go above their bars, from the row's left.
        var narrow = Column.place(List.<Column.Row>of(new Column.Gauge("g", "Settled oil layer", .5, 0, "50.0", "%", null), new Column.Gauge("h", "Gas", .5, 0, "50.0", "%", null)), 0, 0, 120, M);
        for (var p : narrow.rows()) {
            assertEquals(0, p.mark().x(), "the bar from the row's left");
            assertTrue(p.slots().values().iterator().next().y() > p.rect().y(), "the label above");
            for (var t : p.texts()) assertTrue(M.width(t) <= 120, "nothing cut: " + t);
        }
        // Drawn: the label muted, the bar as a split bar, the value right-aligned in its box place, the unit after the box.
        var texts = new ArrayList<String>();
        var splits = new ArrayList<String>();
        var canvas = new Canvas() {
            @Override
            public Measure measure() {
                return M;
            }

            @Override
            public void fill(int x0, int y0, int x1, int y1, int argb) {
            }

            @Override
            public void text(String text, int x, int y, int argb) {
                texts.add(text + "@" + x);
            }

            @Override
            public void text(String text, float x, float y, float scale, int argb) {
            }

            @Override
            public void clip(Rect area) {
            }

            @Override
            public void unclip() {
            }
        };
        var skin = new Skin() {
            @Override
            public void mark(Canvas c, int x, int y, boolean selected) {
            }

            @Override
            public void bar(Canvas c, Rect r, double share) {
            }

            @Override
            public void scrollbar(Canvas c, Rect track, Rect thumb, boolean dragging) {
            }

            @Override
            public void split(Canvas c, Rect r, double[] amounts, int[] colours) {
                splits.add(r.x() + "," + r.right() + " " + amounts[0] + " " + Integer.toHexString(colours[0]));
            }
        };
        var column = Column.place(rows, 0, 0, 200, M);
        column.draw(canvas, 0, skin);
        var water = column.rows().get(3);
        var box = water.slots().get("w");
        assertTrue(splits.contains(water.mark().x() + "," + water.mark().right() + " 0.4 ff549bd2"), "the bar as a split bar: " + splits);
        assertTrue(texts.contains("Water@" + water.rect().x()), "its label: " + texts);
        assertTrue(texts.contains("40.0@" + (box.right() - 4 - M.width("40.0"))), "its value right-aligned in the box place: " + texts);
        assertTrue(texts.contains("%@" + (box.right() + 3)), "its unit after the box: " + texts);
    }

    /** Owner: "need to differentiate editable value fields with non-editable"; GUI_TOOLKIT_PLAN.md section 13. */
    @Test
    void aReadingIsPlacedAsAFieldAndDrawnAsAMeter() {
        var rows = List.<Column.Row>of(new Column.Field("t", "Set point", "C", null), new Column.Reading("now", "Outlet now", "72.6", "C", "What the outlet reads"));
        var column = Column.place(rows, 0, 0, 150, M);
        var reading = column.rows().get(1);
        assertEquals(column.rows().get(0).slots().get("t").moved(0, 24), reading.slots().get("now"), "its box in line with the entry's");
        assertEquals("Outlet now\nWhat the outlet reads", column.hover(100, 30), "no widget on a meter: its hover over its box too");
        assertNull(column.hover(100, 6), "an entry's box hovers through its widget");
        var calls = new ArrayList<String>();
        var canvas = new Canvas() {
            @Override
            public Measure measure() {
                return M;
            }

            @Override
            public void fill(int x0, int y0, int x1, int y1, int argb) {
            }

            @Override
            public void text(String text, int x, int y, int argb) {
            }

            @Override
            public void text(String text, float x, float y, float scale, int argb) {
            }

            @Override
            public void clip(Rect area) {
            }

            @Override
            public void unclip() {
            }
        };
        column.draw(canvas, 0, new Skin() {
            @Override
            public void meter(Canvas c, Rect r, String value) {
                calls.add(r + " " + value);
            }

            @Override
            public void mark(Canvas c, int x, int y, boolean selected) {
            }

            @Override
            public void bar(Canvas c, Rect r, double share) {
            }

            @Override
            public void scrollbar(Canvas c, Rect track, Rect thumb, boolean dragging) {
            }
        });
        assertEquals(List.of(reading.slots().get("now") + " 72.6"), calls, "the skin draws the meter; an entry's box is its widget's");
    }

    /**
     * GUI_REVIEW.md order 3, the equipment constructor's steppers: a setting's box stands where an entry's does, its [−]
     * and [+] before it on the box's line, 14 px each; its label wraps in the share they leave, and where it cannot stand
     * beside, the group's labels go above; its hover over its label and box, the steppers their own; the skin draws its
     * value on an entry's LCD. A setting without steps shows its value in line, its label in an entry's share.
     */
    @Test
    void aSettingStepsBeforeItsBoxInLineWithTheEntries() {
        var rows = List.<Column.Row>of(new Column.Field("t", "Set point", "C", null), new Column.Setting("d", "Diameter", "2.0", "m", "Inside diameter", true),
                new Column.Setting("n", "Trays", "22", "", null, false));
        var column = Column.place(rows, 0, 0, 180, M);
        int boxX = 180 - Column.FIELD_TAIL + 4;
        var setting = column.rows().get(1);
        var box = setting.slots().get("d");
        assertEquals(new Rect(boxX, 24, Column.BOX, Column.WIDGET), box, "the box in line with the entry's");
        assertEquals(List.of("d", "d-", "d+"), List.copyOf(setting.slots().keySet()), "the box first, then the steppers");
        assertEquals(new Rect(boxX - Column.STEPPERS, 24, Column.STEP, Column.WIDGET), setting.slots().get("d-"));
        assertEquals(new Rect(boxX - Column.STEP - 2, 24, Column.STEP, Column.WIDGET), setting.slots().get("d+"));
        assertEquals(new Rect(boxX, 48, Column.BOX, Column.WIDGET), column.rows().get(2).slots().get("n"));
        assertEquals(List.of("n"), List.copyOf(column.rows().get(2).slots().keySet()), "no steps, no steppers");
        assertEquals(List.of("Diameter"), setting.texts().subList(0, setting.lead()), "48 px of label in a 72 px share");
        assertEquals("m", setting.texts().getLast());
        assertEquals("Diameter\nInside diameter", column.hover(2, 30));
        assertEquals("Diameter\nInside diameter", column.hover(box.x() + 2, box.y() + 2), "no widget on the box: its hover there too");
        assertNull(column.hover(boxX - Column.STEPPERS + 2, 30), "a stepper has its own tooltip");
        var setting2 = new Column.Setting("d", "Diameter", "2.0", "m", null, true);
        assertEquals(new Column.Button("d-", "-", true, null), setting2.minus());
        assertEquals(new Column.Button("d+", "+", true, null), setting2.plus());

        // A 66 px word in the 42 px a stepped setting leaves at 150 px: that label stands above its box, its neighbour beside.
        var above = Column.place(List.of(new Column.Setting("r", "Regenerator", "8.0", "m", null, true), new Column.Field("t", "Set", "C", null)), 0, 0, 150, M);
        assertEquals(12 + 24, above.rows().get(0).rect().h(), "above its box");
        assertEquals(24, above.rows().get(1).rect().h(), "its neighbour beside");
        assertEquals(above.rows().get(0).slots().get("r").x(), above.rows().get(1).slots().get("t").x(), "the boxes in line");
        assertTrue(above.rows().get(0).slots().get("r-").x() >= 0);

        var calls = new ArrayList<String>();
        column.draw(new Canvas() {
            @Override
            public Measure measure() {
                return M;
            }

            @Override
            public void fill(int x0, int y0, int x1, int y1, int argb) {
            }

            @Override
            public void text(String text, int x, int y, int argb) {
            }

            @Override
            public void text(String text, float x, float y, float scale, int argb) {
            }

            @Override
            public void clip(Rect area) {
            }

            @Override
            public void unclip() {
            }
        }, 0, new Skin() {
            @Override
            public void field(Canvas c, Rect r, String value, String hint, boolean editing) {
                calls.add(r + " " + value);
            }

            @Override
            public void mark(Canvas c, int x, int y, boolean selected) {
            }

            @Override
            public void bar(Canvas c, Rect r, double share) {
            }

            @Override
            public void scrollbar(Canvas c, Rect track, Rect thumb, boolean dragging) {
            }
        });
        assertEquals(List.of(box + " 2.0", column.rows().get(2).slots().get("n") + " 22"), calls, "the skin draws the settings' LCDs; an entry's box is its widget's");
    }

    @Test
    void aColumnRefusesWhatItCannotPlace() {
        assertThrows(IllegalArgumentException.class, () -> Column.place(every(), 0, 0, Column.FIELD_TAIL + 19, M), "narrower than a field row");
        assertThrows(IllegalArgumentException.class, () -> new Column.Bar(1.5));
        assertThrows(IllegalArgumentException.class, () -> new Column.Buttons(List.of()));
        var twice = List.<Column.Row>of(new Column.Field("x", "A", "", null), new Column.Field("x", "B", "", null));
        assertThrows(IllegalStateException.class, () -> Column.place(twice, 0, 0, 150, M).slots());
    }

    /** A door of two columns (the column calculator's): each column in its area, one view over both as tall as the taller, one bar; every widget of both kept. */
    @Test
    void aDoorOfTwoColumnsScrollsThemInOneView() {
        var tall = new ArrayList<Column.Row>();
        for (int i = 0; i < 8; i++) tall.add(new Column.Field("f" + i, "Entry " + i, "m", null));
        var shortRows = List.<Column.Row>of(new Column.Field("g", "Other", "", null), new Column.Buttons(List.of(new Column.Button("a", "Add", true, null), new Column.Button("b", "Drop", true, null))));
        var areas = List.of(new Rect(168, 74, 132, 100), new Rect(312, 74, 132, 100));
        var door = new KitDoor();
        door.layout(areas, 448, List.of(tall, shortRows), M);
        var columns = door.columns();
        assertEquals(2, columns.size());
        for (int i = 0; i < 2; i++) assertTrue(columns.get(i).bounds().x() == areas.get(i).x() && columns.get(i).bounds().w() == areas.get(i).w(), "a column in its area");
        int taller = columns.getFirst().bounds().h();
        assertTrue(taller > columns.getLast().bounds().h() && taller > 100);
        assertEquals(new Rect(166, 74, 280, 100), door.view().viewport(), "one view over both columns");
        assertEquals(taller - 100, door.view().max(), "the view as tall as the taller column");
        var kept = new ArrayList<String>();
        door.keep((f, slot) -> {
            kept.add(f.key());
            return null;
        }, (b, slot) -> {
            kept.add(b.key());
            return null;
        });
        assertEquals(List.of("f0", "f1", "f2", "f3", "f4", "f5", "f6", "f7", "g", "a", "b"), kept);
        assertEquals(columns.getFirst(), door.column());
        assertThrows(IllegalArgumentException.class, () -> door.layout(areas, 448, List.of(tall), M), "one row list an area");
    }

    /**
     * A press on a door's choice (finding C6, batch 2026-11-13-codebase-review): {@code KitDoor.action} gives the choice under
     * the point in any of its columns, read at the view's offset, and nothing for a point outside the view.
     */
    @Test
    void theDoorsActionIsTheChoiceUnderThePoint() {
        var tall = new ArrayList<Column.Row>();
        for (int i = 0; i < 8; i++) tall.add(new Column.Field("f" + i, "Entry " + i, "m", null));
        tall.add(new Column.Choice("Off", "The unit runs as built", false, "mode:off"));
        var beside = List.<Column.Row>of(new Column.Choice("Hold the outlet temperature", null, true, "mode:outlet"));
        var areas = List.of(new Rect(168, 74, 132, 100), new Rect(312, 74, 132, 100));
        var door = new KitDoor();
        door.layout(areas, 448, List.of(tall, beside), M);
        var hold = door.columns().getLast().rows().getFirst().rect();
        assertEquals("mode:outlet", door.action(hold.x() + 3, hold.y() + 3), "a choice in the second column");
        assertNull(door.action(hold.x() + 3, 74 + 100 + 2), "below the view: nothing");
        assertNull(door.action(160, hold.y() + 3), "left of the view: nothing");
        var off = door.columns().getFirst().rows().getLast().rect();
        assertTrue(off.y() + 3 >= 74 + 100, "the first column's last choice lies below the view at the top");
        assertNull(door.action(off.x() + 3, off.y() + 3));
        for (int i = 0; i < 20; i++) door.wheel(200, 100, -1);
        int offset = door.view().offset();
        assertTrue(offset > 0 && offset == door.view().max(), "scrolled to the end");
        assertEquals("mode:off", door.action(off.x() + 3, off.y() + 3 - offset), "read at the view's offset");
    }

    /**
     * A screen places its door's rows again each frame (finding C5, batch 2026-11-13-codebase-review): rows equal to the last
     * give the same column object, placed once; a changed row, another measure or a new layout places them again.
     */
    @Test
    void equalRowsGiveTheSameColumn() {
        var door = new KitDoor();
        var area = new Rect(10, 30, 200, 120);
        java.util.function.Function<String, List<Column.Row>> rows = value -> List.of(new Column.Group("Flow", null, List.of(
                new Column.Field("f", "Target", "kg/s", null), new Column.Reading("r", "Reading", value, "kg/s", null))),
                new Column.Buttons(List.of(new Column.Button("a", "Apply", true, null))));
        door.layout(area, rows.apply("1.0"), M);
        var first = door.place(rows.apply("1.0"), M);
        assertSame(first, door.place(rows.apply("1.0"), M), "equal rows: the same column");
        var mutable = new ArrayList<>(rows.apply("1.0"));
        assertSame(first, door.place(mutable, M));
        mutable.set(1, new Column.Buttons(List.of(new Column.Button("a", "Apply", false, null))));
        var changed = door.place(mutable, M);
        assertNotSame(first, changed, "a list changed in place after the call is not taken as equal");
        var moved = door.place(rows.apply("2.5"), M);
        assertNotSame(changed, moved, "a changed reading: placed again");
        assertEquals(moved.rows().size(), first.rows().size());
        assertNotSame(moved, door.place(rows.apply("2.5"), Measure.fixed(7)), "another measure: placed again");
        var again = door.place(rows.apply("2.5"), M);
        door.layout(area, rows.apply("2.5"), M);
        assertNotSame(again, door.place(rows.apply("2.5"), M), "a new layout: placed again");
    }

    @Test void productionScreensNeverOverrideThePlayerGuiScale() throws Exception {
        var root=java.nio.file.Path.of("src/main/java/com/wormzjl/icheme/client");
        var forbidden=java.util.regex.Pattern.compile("setGuiScale\\s*\\(|WindowScale\\.(apply|restore|lower)\\s*\\(|guiScale\\(\\)\\.set\\s*\\(");
        try(var files=java.nio.file.Files.walk(root)){
            for(var file:files.filter(p->p.toString().endsWith(".java")).toList())
                assertFalse(forbidden.matcher(java.nio.file.Files.readString(file)).find(),"Global GUI-scale mutation: "+file);
        }
    }
}
