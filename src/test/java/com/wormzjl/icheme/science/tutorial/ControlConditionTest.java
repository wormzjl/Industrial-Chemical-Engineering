package com.wormzjl.icheme.science.tutorial;

import com.wormzjl.icheme.science.tutorial.guide.ControlCondition;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The criterion {@code icheme:control_state}'s condition (batch 2026-12-01-control-system, brief 19), read on a controller row
 * of the control view the server sends: a status among those named, and whether the controller holds a program.
 */
class ControlConditionTest {
    @Test
    void theValveStepWaitsForASettledLoop() {
        var settled = new ControlCondition(Optional.of(List.of("CONTROLLING", "OPEN", "CLOSED")), Optional.empty());
        assertTrue(settled.matches("CONTROLLING", false));
        assertTrue(settled.matches("OPEN", true), "a valve held fully open is settled too");
        assertTrue(settled.matches("CLOSED", false));
        assertFalse(settled.matches("WAITING", false), "a controller that has not decided yet");
        assertFalse(settled.matches("HAND", false), "Hand is no loop holding its reading");
        assertFalse(settled.matches("NO SENSOR", false), "a refusal");
        assertFalse(settled.matches("", false), "a row without a status");
    }

    @Test
    void theProgramStepWaitsForAProgramInAnyStatus() {
        var program = new ControlCondition(Optional.empty(), Optional.of(true));
        assertTrue(program.matches("CONTROLLING", true));
        assertTrue(program.matches("UNKNOWN TAG pv", true), "a held program counts whatever it says");
        assertFalse(program.matches("CONTROLLING", false), "a simple form's loop");
        assertTrue(new ControlCondition(Optional.empty(), Optional.of(false)).matches("WAITING", false));
        assertTrue(new ControlCondition(Optional.empty(), Optional.empty()).matches("WAITING", true), "nothing named: any row");
    }
}
