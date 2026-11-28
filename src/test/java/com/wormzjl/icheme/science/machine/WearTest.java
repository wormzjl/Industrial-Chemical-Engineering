package com.wormzjl.icheme.science.machine;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** W10b (build plan revision 2, section 1): a pump's wear from cavitation and from running dry. */
class WearTest {
    private static double hours(double sigma) {
        return Wear.life(sigma, false, Wear.Settings.DEFAULT) / 3600;
    }

    @Test
    void cavitationLivesMatchThePlan() {
        assertEquals(1, Wear.intensity(Wear.PEAK), 1e-12, "the erosion peak is one");
        // Process time (batch 2026-11-11-minecraft-time-delta, owner T3): four times the old online lives, the same play time at factor 4.
        assertEquals(8.0, hours(2.06), .2, "8.0 h at the peak");
        assertEquals(20.4, hours(1), .2, "20.4 h at NPSH3");
        assertEquals(75.6, hours(3.5), .2, "75.6 h at sigma 3.5");
        // The peak is the shortest life.
        for (double s = .1; s < 4; s += .01) assertTrue(hours(s) >= 8.0 - 1e-9, "sigma " + s);
    }

    @Test
    void nothingErodesFromInceptionUpOrWithoutARead() {
        for (double s : new double[]{4, 4.5, 10, Double.POSITIVE_INFINITY, Double.NaN, 0, -1}) {
            assertEquals(0, Wear.intensity(s), "sigma " + s);
            assertEquals(0, Wear.rate(s, false), "sigma " + s);
        }
        assertTrue(Wear.intensity(3.99) > 0);
    }

    /**
     * M-12: every fault has a class; one rule: the largest intensity of a class counts, the classes add. A pump's two
     * terms (cavitation, dry) are today's two terms in today's order, bit for bit.
     */
    @Test
    void oneRateRuleOverTheFaultTable() {
        assertEquals(Wear.FaultClass.EROSION, Wear.Fault.CAVITATION.type);
        assertEquals(Wear.FaultClass.SEIZURE, Wear.Fault.DRY.type);
        assertEquals(Wear.FaultClass.EROSION, Wear.Fault.LOW_FLOW.type);
        assertEquals(Wear.FaultClass.EROSION, Wear.Fault.WET_GAS.type);
        assertEquals(Wear.FaultClass.SEIZURE, Wear.Fault.LIQUID.type);
        assertEquals(Wear.FaultClass.EROSION, Wear.Fault.WET_EXHAUST.type);
        var s = Wear.Settings.DEFAULT;
        for (double sigma : new double[]{Double.NaN, 0, .5, 1, 2.06, 3.5, 3.99, 4, 9})
            for (boolean dry : new boolean[]{false, true}) {
                double before = Wear.intensity(sigma) / (s.cavitationHours() * 3600) + (dry ? 1 / (s.dryMinutes() * 60) : 0);
                assertEquals(Double.doubleToRawLongBits(before), Double.doubleToRawLongBits(Wear.rate(sigma, dry, s)), "sigma " + sigma + " dry " + dry);
                assertEquals(Wear.intensity(sigma), Wear.Fault.CAVITATION.intensity(sigma));
            }
        assertEquals(1, Wear.Fault.DRY.intensity(1));
        assertEquals(0, Wear.Fault.DRY.intensity(0));
        // A dry screw: no erosion, its liquid's seizure term as running dry.
        assertEquals(1 / (s.dryMinutes() * 60), Wear.rate(0, Wear.Fault.LIQUID.intensity(.5), s));
        assertEquals(0, Wear.rate(0, Wear.Fault.LIQUID.intensity(VacuumPump.LIQUID_TRACE), s));
        assertEquals(0, Wear.rate(1, 1, new Wear.Settings(false, 8, 40)), "switched off");
    }

    /**
     * N5 (M-06): a dry screw's wear follows its noise, a ramp from the trace (1 %) to full at 10 % liquid by volume: 40 min
     * of process time from 10 % up, 80 min at 5 %, 400 min just above 1 %, none at and below it.
     */
    @Test
    void aDryScrewsLiquidWearFollowsItsNoise() {
        var s = Wear.Settings.DEFAULT;
        java.util.function.DoubleUnaryOperator minutes = liquid -> {
            double r = Wear.rate(0, Wear.Fault.LIQUID.intensity(liquid), s);
            return r > 0 ? 1 / r / 60 : Double.POSITIVE_INFINITY;
        };
        assertEquals(Double.POSITIVE_INFINITY, minutes.applyAsDouble(VacuumPump.LIQUID_TRACE), "none at the trace");
        assertEquals(400, minutes.applyAsDouble(.01 + 1e-12), 1e-6, "400 min just above 1 %");
        assertEquals(80, minutes.applyAsDouble(.05), 1e-9, "80 min at 5 %");
        assertEquals(40, minutes.applyAsDouble(.1), 1e-9, "40 min at 10 %");
        assertEquals(40, minutes.applyAsDouble(.6), 1e-9, "40 min above 10 %");
        for (double liquid = 0; liquid <= 1; liquid += .001)
            assertEquals((int) Math.round(255 * Wear.Fault.LIQUID.intensity(liquid)), VacuumPump.liquidNoise(liquid), "the noise byte is 255 times the wear's intensity at " + liquid);
    }

    /**
     * N1: below 30 % of its rated flow at its speed a centrifugal pump erodes, ((0.3 − q)/0.3)², in the erosion class: 8 h of
     * process time against a closed discharge, 32 h at 15 %, none from 30 % up. Two erosion faults: the larger counts.
     */
    @Test
    void lowFlowErodesBelowThirtyPercentOfRatedFlow() {
        assertEquals(Wear.FaultClass.EROSION, Wear.Fault.LOW_FLOW.type);
        assertEquals(1, Wear.Fault.LOW_FLOW.intensity(0), 1e-15);
        assertEquals(.25, Wear.Fault.LOW_FLOW.intensity(.15), 1e-15);
        assertEquals(0, Wear.Fault.LOW_FLOW.intensity(.3));
        assertEquals(0, Wear.Fault.LOW_FLOW.intensity(1));
        assertEquals(0, Wear.Fault.LOW_FLOW.intensity(Double.NaN));
        var s = Wear.Settings.DEFAULT;
        assertEquals(8, 1 / Wear.rate(Wear.Fault.LOW_FLOW.intensity(0), 0, s) / 3600, 1e-9, "8 h dead-headed");
        assertEquals(32, 1 / Wear.rate(Wear.Fault.LOW_FLOW.intensity(.15), 0, s) / 3600, 1e-9, "32 h at 15 %");
        // The class rule: cavitation at its peak (1) and low flow at 15 % (0.25) are both erosion; the larger counts, alone.
        double erosion = Math.max(Wear.Fault.CAVITATION.intensity(Wear.PEAK), Wear.Fault.LOW_FLOW.intensity(.15));
        assertEquals(1, erosion, 1e-12);
        assertEquals(Wear.rate(Wear.PEAK, false, s), Wear.rate(erosion, 0, s), 0, "the larger erosion term, not their sum");
        // A dry pump adds the seizure term.
        assertEquals(.25 / (8 * 3600.) + 1 / 2400., Wear.rate(Wear.Fault.LOW_FLOW.intensity(.15), Wear.Fault.DRY.intensity(1), s), 1e-18);
    }

    /**
     * N2: a centrifugal compressor's impeller erodes on a wet suction, {@code (w − 0.005) / 0.05} of the condensed mass share
     * w, in the erosion class: none at and below 0.5 %, 16 h of process time at 3 %, 8 h from 5.5 % up. One erosion fault,
     * alone in its class.
     */
    @Test
    void wetGasErodesACentrifugalCompressorAboveHalfAPercent() {
        assertEquals(Wear.FaultClass.EROSION, Wear.Fault.WET_GAS.type);
        for (double w : new double[]{Double.NaN, -1, 0, .005}) assertEquals(0, Wear.Fault.WET_GAS.intensity(w), "w " + w);
        assertTrue(Wear.Fault.WET_GAS.intensity(.0051) > 0);
        assertEquals(.5, Wear.Fault.WET_GAS.intensity(.03), 1e-12);
        assertEquals(1, Wear.Fault.WET_GAS.intensity(.055), 1e-12);
        assertEquals(1, Wear.Fault.WET_GAS.intensity(.5), 0);
        var s = Wear.Settings.DEFAULT;
        assertEquals(16, 1 / Wear.rate(Wear.Fault.WET_GAS.intensity(.03), 0, s) / 3600, 1e-9, "16 h at 3 %");
        assertEquals(8, 1 / Wear.rate(Wear.Fault.WET_GAS.intensity(.055), 0, s) / 3600, 1e-9, "8 h at 5.5 %");
        assertEquals(0, Wear.rate(Wear.Fault.WET_GAS.intensity(.005), 0, s), "none at 0.5 %");
    }

    /**
     * N4: a steam turbine's last blades erode on a wet exhaust, {@code (w − 0.01) / 0.05} of the condensed mass share w of
     * its own exhaust on the solve's work law, in the erosion class: none at and below 1 %, 16 h of process time at 3.5 %,
     * 8 h from 6 % up.
     */
    @Test
    void aWetExhaustErodesASteamTurbineAboveOnePercent() {
        assertEquals(Wear.FaultClass.EROSION, Wear.Fault.WET_EXHAUST.type);
        for (double w : new double[]{Double.NaN, 0, .005, .01}) assertEquals(0, Wear.Fault.WET_EXHAUST.intensity(w), "w " + w);
        assertTrue(Wear.Fault.WET_EXHAUST.intensity(.0101) > 0);
        assertEquals(.5, Wear.Fault.WET_EXHAUST.intensity(.035), 1e-12);
        assertEquals(1, Wear.Fault.WET_EXHAUST.intensity(.06), 1e-12);
        assertEquals(1, Wear.Fault.WET_EXHAUST.intensity(.6), 0);
        var s = Wear.Settings.DEFAULT;
        assertEquals(16, 1 / Wear.rate(Wear.Fault.WET_EXHAUST.intensity(.035), 0, s) / 3600, 1e-9, "16 h at 3.5 %");
        assertEquals(8, 1 / Wear.rate(Wear.Fault.WET_EXHAUST.intensity(.06), 0, s) / 3600, 1e-9, "8 h at 6 %");
        assertEquals(0, Wear.rate(Wear.Fault.WET_EXHAUST.intensity(.01), 0, s), "none at 1 %");
    }

    /**
     * W5 (batch 2026-11-15-equipment-visual-design; owner: "you need to change the wear rules instead"): the onset rises as
     * the exhaust pressure falls, from 1 % at 150 kPa to 4.8 % at 20 kPa and 5.6 % at 10 kPa (the classes' design moisture
     * on the game's scale, plus 0.1 %), linear in ln P, flat below 10 kPa, the span still 5 %. From 150 kPa up every number
     * is today's, bit for bit; NaN wears none.
     */
    @Test
    void theWetExhaustOnsetRisesTowardsVacuum() {
        assertEquals(.01, Wear.wetOnset(150e3), 0);
        assertEquals(.048, Wear.wetOnset(20e3), 1e-15);
        assertEquals(.056, Wear.wetOnset(10e3), 1e-15);
        assertEquals(.056, Wear.wetOnset(5e3), 0, "flat below 10 kPa");
        assertEquals(.01, Wear.wetOnset(Double.NaN), 0);
        double mid = Math.sqrt(150e3 * 20e3);
        assertEquals((.01 + .048) / 2, Wear.wetOnset(mid), 1e-12, "linear in ln P");
        // Continuous at its points: no step at the vacuum limit.
        for (double p : new double[]{150e3, 20e3, 10e3})
            assertEquals(Wear.wetOnset(p * (1 - 1e-9)), Wear.wetOnset(p * (1 + 1e-9)), 1e-9, "at " + p);
        for (double p = 5e3; p < 3e5; p *= 1.1) assertTrue(Wear.wetOnset(p) >= Wear.wetOnset(p * 1.1), "falls with the pressure at " + p);
        // From 150 kPa up: today's rule exactly.
        for (double p : new double[]{150e3, 250e3, 350e3, 1e6, 4.2e6})
            for (double w : new double[]{Double.NaN, 0, .005, .01, .0101, .035, .06, .6}) {
                assertEquals(Wear.wetExhaust(w), Wear.wetExhaust(w, p), 0, "w " + w + " at " + p);
                assertEquals(Double.doubleToLongBits(w), Double.doubleToLongBits(Wear.wetExcess(w, p)), "the share itself at " + p);
            }
        // Below it: the same span from the risen onset.
        assertEquals(0, Wear.wetExhaust(.056, 10e3), 0);
        assertEquals(.5, Wear.wetExhaust(.081, 10e3), 1e-12);
        assertEquals(1, Wear.wetExhaust(.106, 10e3), 1e-12);
        assertEquals(0, Wear.wetExhaust(.048, 20e3), 0);
        assertEquals(0, Wear.wetExhaust(Double.NaN, 10e3), 0);
        assertEquals(Wear.wetExhaust(.07, 10e3), Wear.Fault.WET_EXHAUST.intensity(Wear.wetExcess(.07, 10e3)), 1e-12, "the fault reads the reduced share");
    }

    @Test
    void runningDryLastsFortyProcessMinutesAndTheSwitchStopsAllWear() {
        assertEquals(2400, Wear.life(Double.NaN, true, Wear.Settings.DEFAULT), 1e-9);
        var off = new Wear.Settings(false, 2, 10);
        assertEquals(0, Wear.rate(2.06, true, off));
        // The config scales each life.
        var fast = new Wear.Settings(true, 1, 5);
        assertEquals(3600, Wear.life(2.06, false, fast), 3600 * .01);
        assertEquals(300, Wear.life(Double.NaN, true, fast), 1e-9);
        assertThrows(IllegalArgumentException.class, () -> new Wear.Settings(true, 0, 10));
    }

    /**
     * Batch 2026-11-16-fouling-corrosion, plan section 8: the solids fault is of the erosion class, its intensity the
     * erosion law's, 0.18 at 1 wt% (44 process hours at the default erosion life), one from 5.1 %; no other fault moves.
     */
    @Test
    void theSolidsFaultErodesBySolidShare() {
        assertEquals(Wear.FaultClass.EROSION, Wear.Fault.SOLIDS.type);
        assertEquals(.18, Wear.Fault.SOLIDS.intensity(.01), 1e-12);
        assertEquals(44.4, Wear.CAVITATION_PROCESS_HOURS / Wear.Fault.SOLIDS.intensity(.01), .1, "44 process hours at 1 wt%");
        assertEquals(1, Wear.Fault.SOLIDS.intensity(.051), 1e-12);
        assertEquals(1, Wear.Fault.SOLIDS.intensity(.5));
        for (double q : new double[]{Double.NaN, -1, 0, .001}) assertEquals(0, Wear.Fault.SOLIDS.intensity(q), "share " + q);
        for (double q = 0; q < .06; q += .001)
            assertEquals(com.wormzjl.icheme.science.integrity.ErosionLaw.solidsIntensity(q), Wear.Fault.SOLIDS.intensity(q));
        assertEquals(Wear.Fault.SOLIDS, Wear.Fault.values()[6], "SOLIDS appended after the first six");
    }

    /** A valve trim's flashing (batch 2026-11-28-engine-equipment-tweaks): erosion, booked by its own law, 1 for any read. */
    @Test
    void theFlashingFaultIsATrimsErosion() {
        assertEquals(Wear.FaultClass.EROSION, Wear.Fault.FLASHING.type);
        assertEquals(1, Wear.Fault.FLASHING.intensity(.2));
        for (double q : new double[]{Double.NaN, -1, 0}) assertEquals(0, Wear.Fault.FLASHING.intensity(q), "q " + q);
        assertEquals(Wear.Fault.FLASHING, Wear.Fault.values()[Wear.Fault.values().length - 1], "appended last");
    }
}
