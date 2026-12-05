package com.wormzjl.icheme.client.gui.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DcsRouteHistoryTest {
    private static List<Flowsheet.Point> route(int x) {
        return List.of(new Flowsheet.Point(x, 20));
    }

    @Test
    void undoAndRedoCoverMovesAndResetWhileRequestsArePending() {
        var history = new DcsRouteHistory();
        var move = new DcsRouteHistory.Edit("diesel", List.of(), route(10));
        var reset = new DcsRouteHistory.Edit("diesel", route(10), List.of());
        history.move(1, move);
        history.move(2, reset);
        assertEquals(move, history.undo(3));
        assertEquals(reset, history.redo(4));
        history.answer(1, true);
        history.answer(2, true);
        history.answer(3, true);
        history.answer(4, true);
        history.reconcile(key -> List.of());
        assertEquals(move, history.undo(5));
        assertEquals(reset, history.undo(6));
        assertFalse(history.canUndo());
    }

    @Test
    void aRemoteMoveDoesNotLeaveAnEarlierStepForThatStreamAvailable() {
        var history = new DcsRouteHistory();
        history.move(1, new DcsRouteHistory.Edit("diesel", List.of(), route(10)));
        history.move(2, new DcsRouteHistory.Edit("naphtha", List.of(), route(12)));
        history.move(3, new DcsRouteHistory.Edit("diesel", route(10), route(14)));
        history.answer(1, true);
        history.answer(2, true);
        history.answer(3, true);
        history.reconcile(Map.of("diesel", route(10), "naphtha", route(12))::get);
        assertEquals("naphtha", history.undo(4).stream());
        assertFalse(history.canUndo());
    }

    @Test
    void refusalInvalidatesEditsBasedOnThatRouteAndKeepsOtherStreams() {
        var history = new DcsRouteHistory();
        history.move(1, new DcsRouteHistory.Edit("diesel", List.of(), route(10)));
        history.move(2, new DcsRouteHistory.Edit("naphtha", List.of(), route(12)));
        history.move(3, new DcsRouteHistory.Edit("diesel", route(10), route(14)));
        history.answer(1, false);
        assertEquals("naphtha", history.undo(4).stream());
        assertFalse(history.canUndo());
        assertTrue(history.canRedo());
    }
}
