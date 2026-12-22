package com.wormzjl.icheme.science.reactor;

import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.science.reactor.BedCycleConservationTest.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link BedCycle}'s shortages (K3.9): hydrogen short, the effluent full and a quench short each scale what they bound, name
 * their condition, and still close every component, tag and the energy.
 */
class BedCycleShortageTest {
    private static final double SECONDS = 5;

    private static BedCycle.CycleResult run(double hydrogen, double quenchHeld, double room, double quenchSet) {
        var axis = axis();
        var random = new Random(7);
        var table = table(axis, records(), random, 2.5, -3e5);
        var taken = new BedCycle.Taken(feed(axis, random, 1, SECONDS), gas(axis, hydrogen, 0, 1e3), gas(axis, quenchHeld, 0, 5e2), SECONDS);
        var result = BedCycle.step(table, taken, room, design(quenchSet));
        closes(axis, result, "the shortage case");
        return result;
    }

    @Test void hydrogenShortScalesEveryConversionToTheHydrogenHeld() {
        var plenty = run(1e4, 0, 1e9, 0);
        assertFalse(plenty.conditions().contains(BedCycle.Condition.HYDROGEN_SHORT));
        var r = run(.5, 0, 1e9, 0);
        assertTrue(r.conditions().contains(BedCycle.Condition.HYDROGEN_SHORT));
        // Zone 1 takes all but 1e-12 of the hydrogen held; zone 2 takes what is left: all of it, to rounding.
        assertTrue(r.hydrogen().consumed() <= .5 * (1 + 1e-12) && r.hydrogen().consumed() > .49, "the hydrogen held is consumed: " + r.hydrogen().consumed());
        assertTrue(r.effluent().moles()[axis().hydrogen()] >= 0, "no hydrogen below 0");
        assertTrue(r.readings().sulfurRemoved() < plenty.readings().sulfurRemoved(), "less sulfur removed short of hydrogen");
    }

    @Test void aFullEffluentScalesTheIntakeToItsRoom() {
        var axis = axis();
        var whole = run(1e4, 0, 1e9, 0);
        double intake = whole.intake().mass(axis.molarMass());
        var r = run(1e4, 0, intake / 4, 0);
        assertTrue(r.conditions().contains(BedCycle.Condition.EFFLUENT_FULL));
        assertEquals(.25, r.scale(), 1e-12);
        assertEquals(intake / 4, r.intake().mass(axis.molarMass()) + r.quench().mass(axis.molarMass()), 1e-12 * intake, "the intake fills the room");
    }

    @Test void aQuenchShortOfItsSetTakesWhatTheValveAndTheAccountAllow() {
        var axis = axis();
        double hydrogenMass = axis.molarMass()[axis.hydrogen()];
        var byValve = run(1e4, 1e4, 1e9, 5);
        assertTrue(byValve.conditions().contains(BedCycle.Condition.QUENCH_SHORT), "a set of 5 kg/s above a 2 kg/s valve");
        assertEquals(2, byValve.readings().quenchKilogramsPerSecond()[0], 1e-12, "the valve's capacity");
        var byAccount = run(1e4, .5 / hydrogenMass, 1e9, 1);
        assertTrue(byAccount.conditions().contains(BedCycle.Condition.QUENCH_SHORT), "the account holds 0.5 kg against 5 kg asked");
        assertEquals(.5, byAccount.quench().mass(axis.molarMass()), 1e-12, "what the account held");
        // within the tolerance of its set: what a settled line's valve gives
        double held = 5 * (1 - BedCycle.QUENCH_TOLERANCE / 2) / hydrogenMass;
        assertFalse(run(1e4, held, 1e9, 1).conditions().contains(BedCycle.Condition.QUENCH_SHORT), "the set to half its tolerance is no shortage");
        assertTrue(run(1e4, 5 * (1 - 2 * BedCycle.QUENCH_TOLERANCE) / hydrogenMass, 1e9, 1).conditions().contains(BedCycle.Condition.QUENCH_SHORT), "twice the tolerance is");
        var met = run(1e4, 1e4, 1e9, 1);
        assertFalse(met.conditions().contains(BedCycle.Condition.QUENCH_SHORT));
        assertEquals(1, met.readings().quenchKilogramsPerSecond()[0], 1e-12, "the flow set, never a flow found for a temperature");
    }

    @Test void aClosedQuenchTakesNothing() {
        var axis = axis();
        var design = new ReactorDesign(2, List.of(new ReactorDesign.Zone(4, Optional.empty(), 0), new ReactorDesign.Zone(5, Optional.empty(), 0)),
                List.of(new ReactorDesign.Distributor(false, 0)), List.of(), new ReactorDesign.Sets(6e6, new double[]{0.0}));
        var random = new Random(7);
        var table = table(axis, records(), random, 2.5, -3e5);
        var r = BedCycle.step(table, new BedCycle.Taken(feed(axis, random, 1, SECONDS), gas(axis, 1e4, 0, 1e3), gas(axis, 1e4, 0, 5e2), SECONDS), 1e9, design);
        assertEquals(0, r.quench().mass(axis.molarMass()));
        closes(axis, r, "a closed quench");
    }
}
