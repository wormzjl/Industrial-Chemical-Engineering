package com.wormzjl.icheme.science.machine;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.machine.ShaftTrain.Drive;
import com.wormzjl.icheme.science.machine.ShaftTrain.Driver;
import com.wormzjl.icheme.science.machine.ShaftTrain.Measure;
import com.wormzjl.icheme.science.machine.ShaftTrain.Mode;
import com.wormzjl.icheme.science.machine.ShaftTrain.Trip;
import org.junit.jupiter.api.Test;

/**
 * A fuelled prime mover's governor (batch 2026-11-10-prime-movers, owner P11): it holds its set speed on the power its fuel
 * gives, never runs above its set speed or its rated speed, never trips, and short of fuel slows and says LOW FUEL.
 */
class ShaftTrainFuelTest {
    private static final double RATED = 30e6, RPM = 3000;

    private static Driver set(double setPoint) {
        return new Driver(Drive.FUEL, RATED, RPM, 0, true, Mode.SPEED, setPoint, 0, Trip.NONE);
    }

    private static Measure fuel(double demand, double available) {
        return new Measure(demand, available, false, Double.NaN, Double.NaN, Double.NaN, Double.NaN, true);
    }

    @Test void itHoldsItsSetSpeedOnEnoughFuel() {
        var step = ShaftTrain.step(set(1), RPM, fuel(20e6, 30e6));
        assertEquals(RPM, step.speed(), 1e-9);
        assertEquals(Trip.NONE, step.trip());
        assertEquals(.9 * RPM, ShaftTrain.step(set(.9), .9 * RPM, fuel(10e6, 30e6)).speed(), 1e-9, "a lower set speed");
    }

    /** No overspeed: a set point over its rating reads as its rating; a lost load leaves the speed at its set, with no trip. */
    @Test void itNeverRunsAboveItsSetOrRatedSpeed() {
        assertEquals(RPM, ShaftTrain.step(set(1.2), RPM, fuel(10e6, 30e6)).speed(), 1e-9, "set over 100 % holds the rating");
        for (double speed : new double[]{.5 * RPM, RPM, 1.1 * RPM}) {
            var lost = ShaftTrain.step(set(1), speed, fuel(0, 30e6));
            assertTrue(lost.speed() <= RPM + 1e-9, "a lost load at " + speed + " rpm: " + lost.speed());
            assertEquals(Trip.NONE, lost.trip());
            assertFalse(lost.status().contains("TRIP"), lost.status());
        }
    }

    @Test void shortOfFuelItSlowsAndSaysLowFuel() {
        var step = ShaftTrain.step(set(1), RPM, fuel(30e6, 15e6));
        assertTrue(step.speed() < RPM, "slows: " + step.speed());
        assertEquals("LOW FUEL", step.status());
        assertEquals(Trip.NONE, step.trip());
    }

    @Test void stoppedItStands() {
        var stopped = new Driver(Drive.FUEL, RATED, RPM, 0, false, Mode.SPEED, 1, 0, Trip.NONE);
        assertEquals(0, ShaftTrain.step(stopped, RPM, fuel(10e6, 30e6)).speed(), 0);
    }

    // ---- Duty (owner 2026-12-12): a load set point as a share of the rated net shaft power, at the rated speed ----

    /** The IND-5 gas turbine: rated 5.7 MW net (a GT has no radiator fans), 3,000 rpm; a duty of 60 % is 3.42 MW. */
    private static final PrimeMover IND_5 = new PrimeMover(PrimeMover.models(PrimeMover.Family.GAS_TURBINE).get(1));
    private static final double IND_5_NET = 5.7e6, DUTY = .6 * IND_5_NET;

    private static Driver duty(double setPoint, double powerLimit) {
        return new Driver(Drive.FUEL, IND_5_NET, RPM, 0, true, Mode.DUTY, setPoint, powerLimit, Trip.NONE);
    }

    /** The worked case's numbers from the laws: η_r = (44.5 − 21.5·5.7^−0.34)/100 ≈ 32.6 %, Q_r ≈ 17.5 MW, 60 % duty on ≈ 12.5 MW of fuel. */
    @Test void theWorkedCasesNumbers() {
        assertEquals("IND-5", IND_5.model().name());
        assertEquals(IND_5_NET, IND_5.ratedNet(), 1, "a gas turbine's rated net shaft power is its gross");
        assertEquals(.326, IND_5.model().efficiency(), 5e-4);
        assertEquals(17.48e6, IND_5.model().ratedFuel(), .01e6);
        assertEquals(IND_5.model().ratedFuel() * (.28 + .72 * .6), IND_5.fuel(IND_5.grossFor(DUTY)), 1, "the Willans line at 60 %: idle 28 % and the rest in proportion");
        assertEquals(12.45e6, IND_5.fuel(IND_5.grossFor(DUTY)), .01e6);
        assertEquals(DUTY, duty(0, DUTY).limit(), 0, "its duty is its limit");
        assertEquals(IND_5_NET, duty(0, 0).limit(), 0, "no duty set: its rating");
        assertEquals(IND_5_NET, duty(0, 2 * IND_5_NET).limit(), 0, "never above its rating");
    }

    /** On a duty the set holds its rated speed, whatever speed share it keeps for Speed mode, while its load stays under the duty. */
    @Test void onADutyItHoldsItsRatedSpeedUnderTheDuty() {
        double demand = 3.0e6;
        var step = ShaftTrain.step(duty(.8, DUTY), RPM, fuel(demand, DUTY));
        assertEquals(RPM, step.speed(), 1e-9, "the rated speed, not the kept 80 %");
        assertEquals("RUNNING", step.status());
        assertEquals(demand, step.governorPower(), 1e-6, "the governor asks the load it carries");
        assertTrue(step.governorPower() <= DUTY);
        // A load cut to the duty exactly (ShaftTrains.dutyShare) still holds the rated speed.
        var cut = ShaftTrain.step(duty(.8, DUTY), RPM, fuel(DUTY, DUTY));
        assertEquals(RPM, cut.speed(), 1e-6);
        assertEquals("RUNNING", cut.status());
    }

    /** A load over the duty (a pump or a compressor, which dutyShare does not cut) slows the train; the governor never asks more than the duty. */
    @Test void aLoadOverTheDutySlowsTheTrainAndSaysDutyLimited() {
        double demand = 5e6;
        var step = ShaftTrain.step(duty(1, DUTY), RPM, fuel(demand, IND_5_NET));
        assertTrue(step.speed() < RPM, "slows: " + step.speed());
        assertEquals(RPM * Math.pow(DUTY / demand, 1 / 6.), step.speed(), 1e-6, "the damped power-limited step to the duty");
        assertEquals("DUTY LIMITED", step.status());
        assertTrue(step.governorPower() <= DUTY * (1 + 1e-12), "the fuel target follows at most the duty: " + step.governorPower());
        assertEquals(Trip.NONE, step.trip());
    }

    /** Speed mode ignores the duty it keeps for switching back: the limit is the rating, the governor asks the whole load. */
    @Test void speedModeIgnoresAKeptDuty() {
        var kept = new Driver(Drive.FUEL, IND_5_NET, RPM, 0, true, Mode.SPEED, .9, DUTY, Trip.NONE);
        assertEquals(IND_5_NET, kept.limit(), 0);
        var step = ShaftTrain.step(kept, .9 * RPM, fuel(5e6, IND_5_NET));
        assertEquals(.9 * RPM, step.speed(), 1e-9, "its set speed");
        assertEquals("RUNNING", step.status());
        assertEquals(5e6, step.governorPower(), 1e-6, "above the kept duty");
    }
}
