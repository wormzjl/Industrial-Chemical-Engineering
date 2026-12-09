package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.fluid.FeederView;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The feeder screen's door (batch 2026-12-09-boiler-revision D8): its fixed size fits the smallest window; every slot, group
 * and reading has its own place on it; the readings fit their column with their boxes in line, each label beside its box in
 * two lines at most and a gap between two readings; every text it names has its English line.
 */
class FeederLayoutTest {
    private static final Measure M = Measure.fixed(6);

    /** The door fits the smallest GUI window (320 by 240) with the 4 px the screens leave round them. */
    @Test
    void theDoorFitsTheSmallestWindow() {
        assertTrue(FeederLayout.WIDTH <= 320 - 8 && FeederLayout.HEIGHT <= 240 - 8, FeederLayout.WIDTH + " by " + FeederLayout.HEIGHT);
    }

    /** Every slot's well lies on the door, none on another, the game's 18 px; the hotbar 6 px or more above the door's bottom. */
    @Test
    void theSlotsHaveTheirOwnPlaces() {
        var slots = FeederLayout.slots();
        assertEquals(5 + 36, slots.size());
        for (int i = 0; i < slots.size(); i++) {
            var r = slots.get(i);
            assertEquals(FeederLayout.SLOT, r.w());
            assertEquals(FeederLayout.SLOT, r.h());
            assertTrue(r.x() >= 8 && r.right() <= FeederLayout.WIDTH - 8 && r.y() >= FeederLayout.TOP && r.bottom() <= FeederLayout.HEIGHT - 6, "slot " + i + " on the door: " + r);
            for (int j = 0; j < i; j++) assertFalse(overlap(r, slots.get(j)), "slots " + j + " and " + i);
        }
        for (int i = 0; i < 3; i++) assertTrue(inside(FeederLayout.fuel(i), FeederLayout.FUEL_GROUP), "fuel slot " + i + " in its group");
        for (int i = 0; i < 2; i++) assertTrue(inside(FeederLayout.ash(i), FeederLayout.ASH_GROUP), "ash slot " + i + " in its group");
        for (int i = 0; i < 3; i++) assertTrue(inside(FeederLayout.lamp(i), FeederLayout.FUEL_GROUP) && FeederLayout.lamp(i).y() >= FeederLayout.fuel(i).bottom(), "lamp " + i);
        assertTrue(FeederLayout.FUEL_GROUP.right() < FeederLayout.ASH_GROUP.x() && FeederLayout.ASH_GROUP.right() < FeederLayout.READINGS_X, "groups side by side");
        assertTrue(FeederLayout.BURNING_Y >= FeederLayout.FUEL_GROUP.bottom() && FeederLayout.BURNING_Y + 11 + 20 <= FeederLayout.INVENTORY, "the burning item's lines under the groups");
    }

    /**
     * The readings, before the first view and at their widest values: inside their column, above the inventory's label, no
     * text wider than its row, every box 40 px or more and in line, every label beside its box in two lines at most (none
     * above), and 3 px or more between two readings' labels as drawn (the kit's 9 px pitch inside a two-line label).
     */
    /** A label's first line's top beside its box, as {@link Column} draws it. */
    private static int labelTop(Column.Placed p) {
        var box = p.slots().values().iterator().next();
        return p.lead() > 1 ? Column.besideTop(box, p.lead()) : p.rect().y() + 5;
    }

    private static int labelBottom(Column.Placed p) {
        return labelTop(p) + Column.GLYPH + (p.lead() - 1) * Column.BESIDE_PITCH;
    }

    @Test
    void theReadingsFitTheirColumnWithTheirBoxesInLine() {
        var texts = new HeatControlColumnTest.Recording();
        for (var in : List.of(FeederLayout.Input.WAITING, new FeederLayout.Input("100", "99999", "99.9", "100.0"))) {
            var column = FeederLayout.place(in, texts, 0, 0, M);
            var bounds = column.bounds();
            assertTrue(bounds.x() >= FeederLayout.READINGS_X && bounds.right() <= FeederLayout.WIDTH - 10, "the column's width " + bounds);
            assertTrue(bounds.bottom() <= FeederLayout.INVENTORY, "the column ends above the inventory: " + bounds.bottom());
            Column.Placed last = null;
            for (var p : column.rows()) {
                assertTrue(p.rect().x() >= bounds.x() && p.rect().right() <= bounds.right(), "a row inside: " + p.rect());
                for (var t : p.texts()) assertTrue(M.width(t) <= p.rect().w(), "a text cut: " + t);
                for (var s : p.slots().values()) assertTrue(s.inside(p.rect()) && s.w() >= 40, "a box: " + s);
                if (p.row() instanceof Column.Group g) assertEquals(1, p.texts().size(), "the plate in one line: " + g.title());
                if (p.row() instanceof Column.Reading r) {
                    assertTrue(p.texts().contains(r.unit()), "a unit whole: " + r.unit());
                    var box = p.slots().get(r.key());
                    assertEquals(p.rect().y(), box.y(), r.label() + " beside its box");
                    assertTrue(p.lead() <= 2, r.label() + " in two lines at most");
                    if (last != null) assertTrue(labelTop(p) - labelBottom(last) >= 3, r.label() + ": 3 px over its label, " + (labelTop(p) - labelBottom(last)));
                    last = p;
                }
            }
            column.slots();
            DeviceColumnTest.assertInLine(column, "feeder");
        }
        for (var key : List.of("feeder.fire", "feeder.firing", "feeder.left", "feeder.ash", "feeder.pit")) texts.get(key + ".hint");
        assertEquals(Set.of(), texts.missing);
        var gui = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var key : List.of("feeder.title", "feeder.fuel", "feeder.ash", "feeder.burning", "feeder.burning.none", "feeder.inventory", "feeder.at_equipment",
                "fluid.still_fuel.open_feeder", "fluid.still_fuel.open_feeder.hint", "fluid.theme.dark", "fluid.theme.light", "fluid.theme.hint")) gui.get(key);
        assertEquals(Set.of(), gui.missing);
    }

    /**
     * A view's readings: firing and pit fill as %, the fuel left in h, the ash share as %; a dash where the engine has none.
     * Coal on the largest boiler: 13.3 MW at 62 % of its rating, 105 items of 2.31 GJ at 75 %: 242.6 GJ over 11.0 MW, 6.1 h.
     */
    @Test
    void theReadingsShowTheViewInTheirUnits() {
        double heat = .62 * 13.3e6, draw = heat / .75, stock = 105 * 2.31e9;
        var in = FeederLayout.input(new FeederView(7, .62, stock / draw, .10, (9 * 80 + 37.5) / (128 * 80.), "minecraft:coal", 0));
        assertEquals(new FeederLayout.Input("62.0", "6.1", "10.0", "7.4"), in);
        assertEquals(FeederLayout.Input.WAITING, FeederLayout.input(null));
        var unknown = FeederLayout.input(new FeederView(7, null, null, null, 0, "", -1));
        assertEquals(new FeederLayout.Input("—", "—", "—", "0.0"), unknown);
    }

    private static boolean overlap(Rect a, Rect b) {
        return a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom();
    }

    private static boolean inside(Rect a, Rect b) {
        return a.x() >= b.x() && a.right() <= b.right() && a.y() >= b.y() && a.bottom() <= b.bottom();
    }
}
