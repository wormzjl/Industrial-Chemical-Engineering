package com.wormzjl.icheme.client.gui.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The Program page's per-box state without a screen (batch 2026-12-01-control-system, brief 5 review): following a new view,
 * a draft with changes kept and marked moved, nothing followed while an Apply waits, the answers, a box's draft kept while
 * another box is shown, Revert as one undo step, an undo back to the running program holding no change, the typed text.
 */
class ProgramSessionTest {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2);

    private static ProgramDraft program(double value) {
        return new ProgramDraft(true, List.of(new ProgramDraft.Node(new Block.Constant("c", Dimension.NUMBER, value), 0, 0, null)), List.of());
    }

    /** The page's key is the saved program; here the running draft itself, equal drafts the same program. */
    private static ProgramSession session() {
        return new ProgramSession((draft, key) -> draft.equals(key));
    }

    private static ProgramSession.View view(ProgramDraft running, long revision) {
        return new ProgramSession.View(running, running, revision);
    }

    private static void edit(ProgramSession s, double value) {
        assertTrue(s.box().editor().set("c", new Block.Constant("c", Dimension.NUMBER, value), null));
        s.edited();
    }

    @Test
    void aDraftWithoutChangesFollowsTheViewAndOneWithChangesStaysMarkedMoved() {
        var s = session();
        assertTrue(s.receive(A, view(program(1), 1), () -> ProgramDraft.EMPTY), "the first view shows a box");
        assertEquals(program(1), s.box().draft());
        assertFalse(s.receive(A, view(program(2), 2), () -> ProgramDraft.EMPTY));
        assertEquals(program(2), s.box().draft(), "no change: the draft follows");
        edit(s, 5);
        s.receive(A, view(program(3), 3), () -> ProgramDraft.EMPTY);
        assertEquals(program(5), s.box().draft(), "a draft with changes stays");
        assertTrue(s.box().moved() && s.box().dirty());
        assertEquals(program(3), s.box().running());
    }

    @Test
    void nothingFollowsWhileAnApplyWaitsAndItsAnswerEndsTheChanges() {
        var s = session();
        s.receive(A, view(program(1), 1), () -> ProgramDraft.EMPTY);
        edit(s, 5);
        s.sent(10, false);
        assertTrue(s.applying());
        s.receive(A, view(program(9), 2), () -> ProgramDraft.EMPTY);
        assertEquals(program(5), s.box().draft(), "a view while the Apply waits replaces nothing");
        assertTrue(s.answer(10, 3, ProgramSession.APPLIED));
        assertFalse(s.box().dirty() || s.applying());
        assertEquals(3, s.box().revision());
        // Edited after sending: the answer leaves the newer changes held.
        edit(s, 6);
        s.sent(11, false);
        edit(s, 7);
        s.answer(11, 4, ProgramSession.APPLIED);
        assertTrue(s.box().dirty(), "an edit after the Apply is still a change");
        assertFalse(s.answer(99, 0, ProgramSession.APPLIED), "not this page's");
    }

    @Test
    void aRefusalNamesItsBlockAndAChangedMarksTheProgramMoved() {
        var s = session();
        s.receive(A, view(program(1), 1), () -> ProgramDraft.EMPTY);
        edit(s, 5);
        s.sent(10, false);
        s.answer(10, 4, "UNWIRED INPUT c");
        assertEquals("c", s.box().refused());
        s.sent(11, false);
        s.answer(11, 6, ProgramSession.CHANGED);
        assertTrue(s.box().moved());
        assertEquals(6, s.box().revision(), "a CHANGED carries the box's revision");
        s.pressed(12, "rst");
        assertEquals("rst", s.pressing());
        s.answer(12, 6, "NOT RUNNING rst");
        assertNull(s.pressing());
        assertEquals("rst", s.box().refused(), "a refused press names its block");
        s.sent(13, true);
        assertTrue(s.dropping());
        s.answer(13, 6, "BUSY");
        assertFalse(s.dropping());
        assertEquals("BUSY", s.box().dropReply(), "a refused drop keeps its words for the simple form");
    }

    @Test
    void aBoxChosenAgainComesBackWithItsDraft() {
        var s = session();
        s.receive(A, view(program(1), 1), () -> ProgramDraft.EMPTY);
        edit(s, 5);
        assertTrue(s.receive(B, view(program(2), 1), () -> ProgramDraft.EMPTY));
        assertEquals(program(2), s.box().draft());
        assertTrue(s.receive(A, view(program(1), 1), () -> ProgramDraft.EMPTY));
        assertEquals(program(5), s.box().draft(), "box A's unsent draft is kept");
        assertTrue(s.box().dirty() && s.box().editor().canUndo());
    }

    @Test
    void revertIsOneUndoStepAndAnUndoToTheRunningProgramHoldsNoChange() {
        var s = session();
        s.receive(A, view(program(1), 1), () -> ProgramDraft.EMPTY);
        edit(s, 5);
        s.revert(() -> ProgramDraft.EMPTY, 1);
        assertEquals(program(1), s.box().draft());
        assertFalse(s.box().dirty());
        assertTrue(s.box().editor().undo());
        s.stepped();
        assertEquals(program(5), s.box().draft(), "Undo brings the reverted draft back");
        assertTrue(s.box().dirty());
        assertTrue(s.box().editor().undo());
        s.stepped();
        assertEquals(program(1), s.box().draft());
        assertFalse(s.box().dirty(), "back at the running program: no change held");
    }

    @Test
    void typedTextIsKeptUntilItsDraftIsShownAgain() {
        var s = session();
        s.receive(A, view(program(1), 1), () -> ProgramDraft.EMPTY);
        s.box().type("c:value", "12");
        assertEquals("12", s.box().typed("c:value", "1"));
        s.box().clearTyped("c");
        assertEquals("1", s.box().typed("c:value", "1"));
        s.box().type("c:value", "12");
        s.box().clearTyped();
        assertEquals("1", s.box().typed("c:value", "1"));
    }

    @Test
    void aDraftSurvivesSelectingAnotherBoxAndComingBack() {
        // A DCS: a row carries its program only once the selection reached the server; before that the box is only chosen.
        var s = session();
        s.receive(A, view(program(1), 1), () -> ProgramDraft.EMPTY);
        edit(s, 5);
        assertTrue(s.chosen(B), "another box");
        assertFalse(s.box().seen(), "B waits for its program and edits nothing");
        assertTrue(s.box().draft().nodes().isEmpty());
        s.receive(B, view(program(2), 7), () -> ProgramDraft.EMPTY);
        assertTrue(s.box().seen());
        assertEquals(program(2), s.box().draft());
        assertTrue(s.chosen(A), "back to A, its program not carried yet");
        assertTrue(s.box().seen() && s.box().dirty(), "A shows its kept draft at once");
        assertEquals(program(5), s.box().draft());
        s.receive(A, view(program(1), 1), () -> ProgramDraft.EMPTY);
        assertEquals(program(5), s.box().draft(), "and keeps it when its program arrives");
        assertFalse(s.box().moved(), "the program did not move");
    }
}
