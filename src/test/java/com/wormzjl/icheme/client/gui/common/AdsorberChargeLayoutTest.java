package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The adsorber set's adsorbent screen (batch 2026-12-25-pressure-swing-adsorption, W1), on the reactor catalyst screen's door
 * ({@link ReactorCatalystLayoutTest} holds the door's own places): the processes and the Adsorbent column fit their places for an
 * uncharged set and for every bundled adsorbent; the message says ready or each refusal in one line; every text has its
 * English line.
 */
class AdsorberChargeLayoutTest {
    private static final Measure M = Measure.fixed(6);

    @Test
    void theProcessesAndTheColumnFitTheirPlaces() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        var catalog = MaterialCatalog.bundled().adsorbents();
        var cases = new ArrayList<AdsorberChargeLayout.Input>();
        cases.add(new AdsorberChargeLayout.Input(null, List.of(), 0, 0, AdsorberChargeLayout.Message.READY));
        for (var id : catalog.adsorbents().keySet())
            cases.add(new AdsorberChargeLayout.Input(texts.get("adsorbent." + id), catalog.processes().values().stream().filter(p -> p.adsorbent().equals(id)).map(p -> texts.get("adsorption_process." + p.id())).toList(),
                    9999, 9999, AdsorberChargeLayout.Message.RUNNING));
        for (var in : cases)
            for (boolean processes : new boolean[]{true, false}) {
                var c = processes ? AdsorberChargeLayout.placeProcesses(in, texts, 0, 0, M) : AdsorberChargeLayout.place(in, texts, 0, 0, M);
                var area = processes ? AdsorberChargeLayout.PROCESSES : ReactorCatalystLayout.COLUMN;
                var b = c.bounds();
                assertTrue(b.x() >= area.x() && b.right() <= area.right() && b.y() >= area.y() && b.bottom() <= area.bottom(), in + ": " + b + " inside " + area);
                for (var p : c.rows()) {
                    for (var t : p.texts()) assertTrue(M.width(t) <= p.rect().w(), "a text cut: " + t);
                    if (p.row() instanceof Column.Group g) assertEquals(1, p.texts().size(), "the plate in one line: " + g.title());
                    if (p.row() instanceof Column.Reading r) assertTrue(p.texts().contains(r.unit()), "a unit whole: " + r.unit());
                }
                DeviceColumnTest.assertInLine(c, "adsorber charge");
            }
        var empty = ((Column.Group) AdsorberChargeLayout.rows(cases.getFirst(), texts).getFirst()).rows();
        assertEquals("No adsorbent: the set is not charged.", ((Column.Paragraph) empty.getFirst()).text());
        assertEquals(Set.of(), texts.missing);
    }

    @Test
    void theMessageSaysReadyOrTheReasonInOneLine() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var message : AdsorberChargeLayout.Message.values()) {
            var in = new AdsorberChargeLayout.Input(null, List.of(), 0, 0, message);
            String line = AdsorberChargeLayout.message(in, texts);
            assertTrue(M.width(line) <= ReactorCatalystLayout.DISPLAY.w(), "the message in one line: " + line);
            AdsorberChargeLayout.messageHint(in, texts);
            assertEquals(message == AdsorberChargeLayout.Message.READY, AdsorberChargeLayout.messageTone(in) == Palette.MUTED);
        }
        for (var key : List.of("title", "load", "unload", "at_equipment")) texts.get(AdsorberChargeLayout.KEY + key);
        assertEquals(Set.of(), texts.missing);
    }

    /** The set's own state first, then the items in Load: no record, another adsorbent, a full set; nothing waiting is ready. */
    @Test
    void theMessageNamesWhyTheItemsInLoadStay() {
        String carbon = "activated_carbon", zeolite = "zeolite_13x";
        assertEquals(AdsorberChargeLayout.Message.RUNNING, AdsorberChargeLayout.message(true, carbon, true, carbon, 5, 1190));
        assertEquals(AdsorberChargeLayout.Message.READY, AdsorberChargeLayout.message(false, "", false, carbon, 1190, 1190));
        assertEquals(AdsorberChargeLayout.Message.UNKNOWN, AdsorberChargeLayout.message(false, "gone", false, "", 0, 0));
        assertEquals(AdsorberChargeLayout.Message.READY, AdsorberChargeLayout.message(false, carbon, true, "", 0, 0));
        assertEquals(AdsorberChargeLayout.Message.OTHER_ADSORBENT, AdsorberChargeLayout.message(false, zeolite, true, carbon, 5, 1190));
        assertEquals(AdsorberChargeLayout.Message.FULL, AdsorberChargeLayout.message(false, carbon, true, carbon, 1190, 1190));
        assertEquals(AdsorberChargeLayout.Message.READY, AdsorberChargeLayout.message(false, carbon, true, carbon, 1189, 1190));
    }
}
