package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.world.inventory.ReactorCatalystMenu;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The reactor catalyst screen's door (batch 2026-12-11-catalyst-trickle-bed, W3.2's screen): its fixed size fits the
 * smallest window; every slot and group has its own place; the zone selector and the Catalyst column fit their places above
 * the message display for one to four zones, boxes in line and keys 40 px or more; the message says
 * ready or each refusal in one line of the display; every text it names has its English line.
 */
class ReactorCatalystLayoutTest {
    private static final Measure M = Measure.fixed(6);

    @Test
    void theDoorFitsTheSmallestWindow() {
        assertTrue(ReactorCatalystLayout.WIDTH <= 320 - 8 && ReactorCatalystLayout.HEIGHT <= 240 - 8);
    }

    /** Every well on the door, none on another, in the menu's order; the unit's two in their groups; the display between the groups and the inventory. */
    @Test
    void theSlotsHaveTheirOwnPlaces() {
        var slots = ReactorCatalystLayout.slots();
        assertEquals(ReactorCatalystMenu.UNIT_SLOTS + ReactorCatalystMenu.PLAYER_SLOTS, slots.size());
        for (int i = 0; i < slots.size(); i++) {
            var r = slots.get(i);
            assertTrue(r.x() >= 8 && r.right() <= ReactorCatalystLayout.WIDTH - 8 && r.y() >= ReactorCatalystLayout.TOP && r.bottom() <= ReactorCatalystLayout.HEIGHT - 6, "slot " + i + ": " + r);
            for (int j = 0; j < i; j++) assertFalse(overlap(r, slots.get(j)), "slots " + j + " and " + i);
        }
        assertTrue(inside(ReactorCatalystLayout.well(ReactorCatalystMenu.INPUT), ReactorCatalystLayout.LOAD_GROUP));
        assertTrue(inside(ReactorCatalystLayout.well(ReactorCatalystMenu.OUTPUT), ReactorCatalystLayout.UNLOAD_GROUP));
        var window = ReactorCatalystLayout.WINDOW;
        assertTrue(window.y() >= ReactorCatalystLayout.COLUMN.bottom() && window.y() >= ReactorCatalystLayout.ZONES.bottom(), "the display under the column and the zones: " + window);
        assertTrue(window.bottom() <= ReactorCatalystLayout.well(ReactorCatalystMenu.UNIT_SLOTS).y(), "the display above the inventory's grid");
        assertTrue(ReactorCatalystLayout.ZONES.y() >= ReactorCatalystLayout.LOAD_GROUP.bottom() && ReactorCatalystLayout.ZONES.right() <= ReactorCatalystLayout.COLUMN.x());
    }

    /**
     * The zone selector for one to four zones (a trickle bed's 1 to 4 beds) and the Catalyst column, empty and full: inside
     * their places with no scroll, no text cut, keys and boxes 40 px or more, boxes in line, plates in one line, one key a
     * zone with the selected one latched.
     */
    @Test
    void theZonesAndTheColumnFitTheirPlaces() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (int zones = 1; zones <= ReactorCatalystLayout.MOST_ZONES; zones++)
            for (var in : List.of(new ReactorCatalystLayout.Input(0, zones, null, 0, 0, ReactorCatalystLayout.Message.READY),
                    new ReactorCatalystLayout.Input(zones - 1, zones, "Nickel molybdenum on alumina, trilobe 1.3 mm, sulfided in place (1994)", 9999, 9999, ReactorCatalystLayout.Message.RUNNING))) {
                var keys = new ArrayList<String>();
                for (var c : List.of(ReactorCatalystLayout.place(in, texts, 0, 0, M), ReactorCatalystLayout.placeZones(in, texts, 0, 0, M))) {
                    var b = c.bounds();
                    var area = c.rows().stream().anyMatch(p -> p.row() instanceof Column.Buttons) ? ReactorCatalystLayout.ZONES : ReactorCatalystLayout.COLUMN;
                    assertTrue(b.x() >= area.x() && b.right() <= area.right() && b.y() >= area.y() && b.bottom() <= area.bottom(), zones + " zones: " + b + " inside " + area);
                    for (var p : c.rows()) {
                        assertTrue(p.rect().x() >= b.x() && p.rect().right() <= b.right(), "a row inside: " + p.rect());
                        for (var t : p.texts()) assertTrue(M.width(t) <= p.rect().w(), "a text cut: " + t);
                        for (var s : p.slots().values()) assertTrue(s.inside(p.rect()) && s.w() >= 40, zones + " zones: a widget: " + s);
                        if (p.row() instanceof Column.Group g) assertEquals(1, p.texts().size(), "the plate in one line: " + g.title());
                        if (p.row() instanceof Column.Buttons bs) for (var k : bs.buttons()) {
                            keys.add(k.key());
                            assertEquals(k.key().equals("zone:" + in.zone()), k.latched(), "the selected zone's key latched: " + k.key());
                            assertEquals(Integer.parseInt(k.key().substring(5)), ReactorCatalystLayout.zone(k.key()));
                        }
                        if (p.row() instanceof Column.Reading r) {
                            assertTrue(p.texts().contains(r.unit()), "a unit whole: " + r.unit());
                            assertTrue(p.lead() <= 2, r.label() + " in two lines at most");
                        }
                    }
                    DeviceColumnTest.assertInLine(c, "reactor catalyst");
                }
                assertEquals(zones, keys.size(), "one key a zone");
            }
        assertEquals(Set.of(), texts.missing);
    }

    /** Ready, then each reason items stay in Load, in one line of the display; each has its hint; a reason is amber. */
    @Test
    void theMessageSaysReadyOrTheReasonInOneLine() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var message : ReactorCatalystLayout.Message.values()) {
            var in = new ReactorCatalystLayout.Input(0, 2, null, 0, 0, message);
            String line = ReactorCatalystLayout.message(in, texts);
            assertTrue(M.width(line) <= ReactorCatalystLayout.DISPLAY.w(), "the message in one line: " + line);
            ReactorCatalystLayout.messageHint(in, texts);
            assertEquals(message == ReactorCatalystLayout.Message.READY, ReactorCatalystLayout.messageTone(in) == com.wormzjl.icheme.client.gui.common.kit.Palette.MUTED);
        }
        for (var key : List.of("title", "load", "unload", "empty", "at_equipment")) texts.get(ReactorCatalystLayout.KEY + key);
        texts.get("fluid.theme.dark");
        texts.get("fluid.theme.light");
        texts.get("fluid.theme.hint");
        assertEquals(Set.of(), texts.missing);
    }

    /** The reactor's own state first, then the items in Load against the zone: another design, a full zone; nothing waiting is ready. */
    @Test
    void theMessageNamesWhyTheItemsInLoadStay() {
        var designs = List.copyOf(com.wormzjl.icheme.science.material.MaterialCatalog.bundled().catalysts().designs().values());
        var held = designs.get(0).design();
        var other = designs.get(1).design();
        assertEquals(ReactorCatalystLayout.Message.RUNNING, ReactorCatalystLayout.message(true, held, held, 42, 42));
        assertEquals(ReactorCatalystLayout.Message.READY, ReactorCatalystLayout.message(false, null, held, 42, 42));
        assertEquals(ReactorCatalystLayout.Message.READY, ReactorCatalystLayout.message(false, held, null, 0, 0));
        assertEquals(ReactorCatalystLayout.Message.READY, ReactorCatalystLayout.message(false, held, held, 41, 42));
        assertEquals(ReactorCatalystLayout.Message.FULL, ReactorCatalystLayout.message(false, held, held, 42, 42));
        assertEquals(ReactorCatalystLayout.Message.OTHER_DESIGN, ReactorCatalystLayout.message(false, other, held, 1, 42));
    }

    private static boolean overlap(Rect a, Rect b) {
        return a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom();
    }

    private static boolean inside(Rect a, Rect b) {
        return a.x() >= b.x() && a.right() <= b.right() && a.y() >= b.y() && a.bottom() <= b.bottom();
    }
}
