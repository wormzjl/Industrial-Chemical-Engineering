package com.wormzjl.icheme.client.gui.tutorial.cards;

import com.wormzjl.icheme.science.catalyst.Regeneration;
import com.wormzjl.icheme.science.tutorial.cards.PoreLifeData;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The card pore (batch 2026-12-11-catalyst-trickle-bed): each slider step is a recorded row; the mouth is plugged by the
 * rule's width and at no other; the burn opens it wider than in service at every hour, never back to the fresh pore; the
 * verdict names each case; done at the slider's end, with its words.
 */
class PoreCardTest {
    @Test
    void theSliderWalksTheRecordingToThePlugAndPast() {
        var card = (PoreCard) Cards.build(PoreCard.NAME);
        assertNotNull(card);
        var life = PoreLifeData.load();
        assertEquals(life.rows().size(), card.steps());
        double limit = life.carrier() / Regeneration.PLUG_RATIO;
        for (int i = 0; i < card.steps(); i++) {
            var row = card.at(i / (card.steps() - 1.0));
            assertSame(life.rows().get(i), row);
            assertEquals(row.mouth() <= limit, row.plugged(), row.hours() + " h");
            assertEquals(row.burntMouth() <= limit, row.spent(), row.hours() + " h");
            assertTrue(row.mouth() <= row.core() && row.core() <= life.pore(), "metals narrow the mouth past the coke");
            if (i > 0) assertTrue(row.burntMouth() > row.mouth() && row.burntMouth() < life.pore(), "a burn takes the coke, never the metals");
        }
        assertFalse(card.at(0).plugged());
        assertTrue(card.at(1).plugged(), "the slider passes the plug");
        assertTrue(life.pluggedHours() < life.rows().getLast().hours());
    }

    @Test
    void theVerdictNamesEachCase() {
        assertEquals(PoreCard.KEY + ".enters", PoreCard.verdict(new PoreLifeData.Row(0, 6, 5, 6, false, false), false));
        assertEquals(PoreCard.KEY + ".plugged", PoreCard.verdict(new PoreLifeData.Row(0, 6, 1, 4, true, false), false));
        assertEquals(PoreCard.KEY + ".cleaned", PoreCard.verdict(new PoreLifeData.Row(0, 6, 5, 6, false, false), true));
        assertEquals(PoreCard.KEY + ".opens", PoreCard.verdict(new PoreLifeData.Row(0, 6, 1, 4, true, false), true));
        assertEquals(PoreCard.KEY + ".spent", PoreCard.verdict(new PoreLifeData.Row(0, 6, 1, 1, true, true), true));
    }

    @Test
    void itIsASliderDoneAtTheEndWithItsWords() throws Exception {
        var card = new PoreCard();
        assertFalse(card.done(.99, Set.of()));
        assertTrue(card.done(1, Set.of()));
        var english = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/icheme/lang/en_us.json")))
                .getAsJsonObject();
        for (var key : card.textKeys()) assertTrue(english.has(key), key);
        for (var key : card.options()) assertTrue(english.has(key), key);
        assertTrue(english.has(card.captionKey()) && english.has(card.controlKey()));
    }
}
