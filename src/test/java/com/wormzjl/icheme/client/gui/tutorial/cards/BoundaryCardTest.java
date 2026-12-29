package com.wormzjl.icheme.client.gui.tutorial.cards;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The card "boundary": without the boundary the left unit's fault stops both, with it the right one runs on; the drawing stays in its area. */
class BoundaryCardTest {
    /** Keeps what is drawn, and fails on a fill or a text outside {@code area}. */
    private record Kept(Rect area, List<Rect> fills, List<String> texts) implements Canvas {
        @Override public Measure measure() { return Measure.fixed(6); }
        @Override public void fill(int x0, int y0, int x1, int y1, int argb) {
            var r = new Rect(x0, y0, x1 - x0, y1 - y0);
            assertTrue(r.w() > 0 && r.h() > 0 && r.inside(area), r + " in " + area);
            fills.add(r);
        }
        @Override public void text(String text, int x, int y, int argb) {
            assertTrue(new Rect(x, y, Math.max(1, measure().width(text)), 8).inside(area), text + " in " + area);
            texts.add(text);
        }
        @Override public void text(String text, float x, float y, float scale, int argb) {}
        @Override public void clip(Rect area) {}
        @Override public void unclip() {}
    }

    private static Kept drawn(Rect area, double phase, double control) {
        var kept = new Kept(area, new ArrayList<>(), new ArrayList<>());
        new BoundaryCard().draw(kept, area, Card.State.of(phase, control), PanelSkin.LIGHT, k -> k.substring(k.lastIndexOf('.') + 1));
        return kept;
    }

    @Test void onlyTheBoundaryKeepsTheRightUnitRunning() {
        for (var area : new Rect[] {new Rect(100, 30, 330, 140), new Rect(70, 30, 176, 120)}) {
            assertEquals(List.of("left", "stands", "!", "right", "stands"), drawn(area, 0, 0).texts());
            assertEquals(List.of("left", "stands", "!", "right", "runs"), drawn(area, 0, 1).texts());
            assertEquals(drawn(area, 0, 0).fills(), drawn(area, 3.7, 0).fills(), "nothing moves while both stand");
            for (double phase = .5; phase < 30; phase += 1.3) assertNotEquals(drawn(area, 0, 1).fills(), drawn(area, phase, 1).fills(), "the right unit's flow moves at " + phase);
        }
    }

    @Test void itIsDoneWhenItIsSwitchedOn() {
        var card = Cards.build(BoundaryCard.NAME);
        assertNotNull(card);
        assertEquals(Card.Control.SWITCH, card.control());
        assertFalse(card.done(0, Set.of()));
        assertTrue(card.done(1, Set.of()));
    }
}
