package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * A prime mover on a duty cuts its generators' load at the load (owner 2026-12-12, {@code ShaftTrains.dutyShare}): one share for
 * all of them, so their shaft power with the train's other machines' is at most the duty, and their output and shaft power scale
 * together. The arithmetic only: a train whose set fires real fuel needs a fluid rig, so the train's speed on a cut load is
 * {@code ShaftTrainFuelTest}'s (a load cut to the duty exactly holds the rated speed).
 */
class ShaftTrainsDutyShareTest {
    /** An IND-5 gas turbine (5.7 MW net) on a 60 % duty: 3.42 MW. */
    private static final double DUTY = .6 * 5.7e6;
    /** A generator's efficiency at its coupling: output = shaft × this. */
    private static final double GENERATOR = .97;

    @Test
    void aGeneratorWithAmpleRoomTakesTheDutyAndNoMore() {
        // Its store has room for 5 MW of output: 5.155 MW at the shaft, over the duty.
        double output = 5e6, shaft = output / GENERATOR;
        double share = ShaftTrains.dutyShare(DUTY, shaft, 0);
        assertEquals(DUTY / shaft, share, 1e-15);
        assertEquals(DUTY, share * shaft, 1e-6, "its shaft power is the duty");
        assertEquals(DUTY * GENERATOR, share * output, 1e-6, "its output is the duty over the generator's efficiency: 3.32 MW");
        assertEquals(GENERATOR, share * output / (share * shaft), 1e-15, "output and shaft power scale together: no energy is made");
    }

    @Test
    void theOtherMachinesComeFirst() {
        // A 1 MW pump on the same shaft leaves the generators 2.42 MW.
        double shaft = 5e6;
        assertEquals((DUTY - 1e6) / shaft, ShaftTrains.dutyShare(DUTY, shaft, 1e6), 1e-15);
        assertEquals(0, ShaftTrains.dutyShare(DUTY, shaft, DUTY), 0, "the others take the duty: the generators none");
        assertEquals(0, ShaftTrains.dutyShare(DUTY, shaft, 2 * DUTY), 0, "the others over the duty: none, and the train slows (DUTY LIMITED)");
    }

    @Test
    void aLoadUnderTheDutyIsNotCut() {
        assertEquals(1, ShaftTrains.dutyShare(DUTY, 2e6, 1e6), 0);
        assertEquals(1, ShaftTrains.dutyShare(DUTY, DUTY, 0), 0, "a load at the duty stays");
        assertEquals(1, ShaftTrains.dutyShare(DUTY, 0, 0), 0, "no generator load");
    }
}
