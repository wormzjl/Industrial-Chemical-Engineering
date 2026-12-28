package com.wormzjl.icheme.science.machine;

import com.wormzjl.icheme.science.machine.ShaftTrain.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A shaft train's driver step (batch 2026-11-03-rotating-machinery W3, build plan section 2): the build plan's two cases
 * to 1e-3, a gearbox train, the creative motor's limit and a generator's load.
 */
class ShaftTrainTest {
    /** The pump of case 1: 100 m³/h at 80 m, 70 %, on liquid of 800 kg/m³. */
    private static final CentrifugalPump PUMP = new CentrifugalPump(100 / 3600.0, 80, .7, 2950);
    private static final double RHO = 800, RATED = PUMP.shaftPower(100 / 3600.0, 1, RHO);

    private static Driver motor(Drive drive, double rated) {
        return new Driver(drive, rated, 2950, 2, true, Mode.SPEED, 0, 0, Trip.NONE);
    }

    private static Driver turbine() {
        return new Driver(Drive.TURBINE, 55e3, 6000, 0, true, Mode.SPEED, 0, 0, Trip.NONE);
    }

    /**
     * Case 1: the pump's 24.9 kW on a 30 kW 2-pole motor on its variable-speed drive (every motor, M-03): 26.7 kW over the
     * IE3 93.3 %, over the drive's 97 %, 27.5 kW drawn (550 FE/t at 2.5 J/FE, shown, not booked).
     */
    @Test
    void case1APumpOnAVariableSpeedMotorRunsAndDrawsItsElectricPower() {
        assertEquals(24.906e3, RATED, .001 * 24.906e3, "ρ g Q H / η");
        var step = ShaftTrain.step(motor(Drive.VARIABLE_MOTOR, 30e3), 2950, Measure.of(RATED));
        assertEquals(2950, step.speed(), 0);
        assertEquals(Trip.NONE, step.trip());
        assertEquals("RUNNING", step.status());
        assertEquals(26.694e3 / Motor.DRIVE_EFFICIENCY, step.electricPower(), .001 * 27.519e3, "24.9 kW over the IE3 93.3 % and the drive's 97 %");
        assertEquals(550, step.electricPower() / 2.5 / 20, 1, "FE per tick");
    }

    /**
     * M-03: no step trips any more, but a unit saved tripped (OVERLOAD or OVERSPEED, by name) still shows its trip, stands
     * whatever its load, and waits for the player's reset; reset, it runs again.
     */
    @Test
    void aSavedLatchedTripStillShowsAndStandsUntilItsReset() {
        var overload = new Driver(Drive.VARIABLE_MOTOR, 30e3, 2950, 2, true, Mode.SPEED, 0, 0, Trip.OVERLOAD);
        var overspeed = new Driver(Drive.TURBINE, 55e3, 6000, 0, true, Mode.SPEED, 0, 0, Trip.OVERSPEED);
        assertTrue(Trip.OVERLOAD.latched() && Trip.OVERSPEED.latched() && !Trip.NO_POWER.latched());
        for (double load : List.of(0.0, RATED)) {
            var stood = ShaftTrain.step(overload, 2950, Measure.of(load));
            assertEquals(0, stood.speed(), 0);
            assertEquals(Trip.OVERLOAD, stood.trip());
            assertEquals("TRIPPED: OVERLOAD", stood.status());
        }
        var turbineStood = ShaftTrain.step(overspeed, 6000, new Measure(RATED, RATED, false, Double.NaN, Double.NaN, Double.NaN, Double.NaN));
        assertEquals(0, turbineStood.speed(), 0);
        assertEquals("TRIPPED: OVERSPEED", turbineStood.status());
        assertEquals(0, turbineStood.governorPower(), 0, "a tripped turbine asks no steam");
        // The reset clears the trip (ShaftTrains.Reset; ShaftCouplingTest): the driver runs again.
        assertEquals("RUNNING", ShaftTrain.step(motor(Drive.VARIABLE_MOTOR, 30e3), 2950, Measure.of(RATED)).status());
        // At 150 % flow (33.0 kW) the 30 kW motor's drive limits its current instead of tripping.
        double demand = PUMP.shaftPower(1.5 * 100 / 3600.0, 1, RHO);
        assertEquals(33.000e3, demand, .001 * 33e3);
        var limited = ShaftTrain.step(motor(Drive.VARIABLE_MOTOR, 30e3), 2950, Measure.of(demand));
        assertEquals(Trip.NONE, limited.trip());
        assertEquals("CURRENT LIMITED", limited.status());
    }

    /** Below base speed the VFD is torque-limited: P_available ∝ s and a friction load P ∝ s³. */
    @Test
    void case1AVariableSpeedMotorAtItsLimitStepsDownToItsBalance() {
        var driver = motor(Drive.VARIABLE_MOTOR, 30e3);
        double full = 1.325 * RATED, speed = 2950;
        double balance = Math.sqrt(30e3 / full), error = Math.log(1 / balance);
        for (int i = 0; i < 6; i++) {
            var step = ShaftTrain.step(driver, speed, Measure.of(full * cube(speed / 2950)));
            assertEquals("CURRENT LIMITED", step.status());
            assertTrue(step.speed() < speed && step.speed() / 2950 > balance);
            speed = step.speed();
            double nextError = Math.log(speed / 2950 / balance);
            assertEquals(error * 2 / 3, nextError, 1e-12, "log error contracts under the torque envelope");
            error = nextError;
        }
    }

    @Test
    void case2AGovernedTurbineFeedsItsDemandForward() {
        var design = SteamTurbine.rated(55e3);
        assertEquals(.45, design.efficiency(), 1e-12);
        var step = ShaftTrain.step(turbine(), 6000, new Measure(RATED, RATED, false, Double.NaN, Double.NaN, Double.NaN, Double.NaN));
        assertEquals(6000, step.speed(), 0);
        assertEquals("RUNNING", step.status());
        assertEquals(RATED, step.governorPower(), 1e-9 * RATED, "at the set speed, the demand there");
        double steam = SteamTurbineTest.steamFor(design, step.governorPower(), 524e3);
        assertEquals(.10562, steam, 1e-3 * .10562);
        assertEquals(15.27, steam * 3600 / (RATED / 1000), .01, "kg/kWh");
        // Below its set speed, the governor feeds the demand at the set speed forward: the cube law.
        assertEquals(RATED, ShaftTrain.step(turbine(), 5400, new Measure(RATED * cube(.9), RATED, false, Double.NaN, Double.NaN, Double.NaN, Double.NaN)).governorPower(), 1e-9 * RATED);
    }

    /**
     * A governor bringing a pump below its static head up to its set speed (2026-12-22): at 0.9 of its speed the pump stands
     * at shut-off, 20 % of rated, and the 80 % of steam the turbine has brings it to its set speed. The cube law from the
     * shut-off power asks only 27 %, yet at the set speed the pump clears its head and takes 75 %. The governor keeps the
     * steam it has, so the next step holds the set speed; asking 27 % it would fall back steam-limited, and up again.
     */
    @Test
    void aGovernorBringingItsSpeedUpKeepsTheSteamItHas() {
        double shutOff = .2 * RATED, available = .8 * RATED;
        var up = ShaftTrain.step(turbine(), 5400, new Measure(shutOff, available, false, Double.NaN, Double.NaN, Double.NaN, Double.NaN));
        assertEquals(6000, up.speed());
        assertEquals("RUNNING", up.status());
        assertEquals(.27435, shutOff * cube(6000 / 5400.) / RATED, 1e-4, "the cube law's ask");
        assertEquals(available, up.governorPower(), 1e-9 * RATED, "the steam it has, not the cube law's ask");
        var held = ShaftTrain.step(turbine(), up.speed(), new Measure(.75 * RATED, up.governorPower(), false, Double.NaN, Double.NaN, Double.NaN, Double.NaN));
        assertEquals(6000, held.speed());
        assertEquals("RUNNING", held.status());
        assertEquals(.75 * RATED, held.governorPower(), 1e-9 * RATED, "at its set speed it asks its demand");
    }

    /**
     * No steam work cannot turn an unloaded turbine; booked steam work starts it at its set speed, and its governor holds it
     * there on any surplus, unloaded too (M-03: every turbine is governed, the ungoverned overspeed is gone).
     */
    @Test
    void noSteamWorkCannotTurnAnUnloadedTurbineAndASurplusCannotOverspeedIt() {
        for (double speed : List.of(0.0, 6000.0, 12000.0)) {
            var step = ShaftTrain.step(turbine(), speed, Measure.of(0));
            assertEquals(0, step.speed());
            assertEquals(Trip.NONE, step.trip());
            assertEquals("STEAM LIMITED", step.status());
        }
        var startup = ShaftTrain.step(turbine(), 0, Measure.of(0));
        assertEquals(55e3, startup.governorPower(), "the stopped governor can request steam without claiming rotation");
        var supplied = ShaftTrain.step(turbine(), 0, new Measure(0, RATED, false, Double.NaN, Double.NaN, Double.NaN, Double.NaN));
        assertEquals(6000, supplied.speed(), "booked fluid work permits startup");
        var surplus = ShaftTrain.step(turbine(), supplied.speed(), new Measure(0, RATED, false, Double.NaN, Double.NaN, Double.NaN, Double.NaN));
        assertEquals(6000, surplus.speed(), "an unloaded surplus holds the set speed");
        assertEquals(Trip.NONE, surplus.trip());
        assertEquals(0, surplus.governorPower(), "no load asks no steam");
        assertEquals(5400, SpeedControl.balance(5400, RATED, 0), "without a load the balance holds the speed");
    }

    @Test
    void internalGoverningHoldsSpeedOnSurplusAndClosesAdmissionAtNoLoad() {
        for (double available : List.of(RATED, 2 * RATED, 10 * RATED)) {
            var step = ShaftTrain.step(turbine(), 6000, new Measure(RATED, available, false, Double.NaN, Double.NaN, Double.NaN, Double.NaN));
            assertEquals(6000, step.speed());
            assertEquals(Trip.NONE, step.trip());
            assertEquals(RATED, step.governorPower(), 1e-9);
        }
        var unloaded = ShaftTrain.step(turbine(), 6000, new Measure(0, 0, false, Double.NaN, Double.NaN, Double.NaN, Double.NaN, true));
        assertEquals(6000, unloaded.speed(), "closed admission holds an established unloaded speed while steam pressure remains available");
        assertEquals(0, unloaded.governorPower(), "no shaft load requests no steam work");
        assertEquals(0, ShaftTrain.step(turbine(), 0, new Measure(0, 0, false, Double.NaN, Double.NaN, Double.NaN, Double.NaN, true)).speed(), "supply pressure alone cannot start it before work is booked");
        assertEquals(0, ShaftTrain.step(turbine(), 6000, Measure.of(0)).speed(), "loss of admission supply stops it");
        var limited = ShaftTrain.step(turbine(), 6000, new Measure(RATED, RATED / 4, false, Double.NaN, Double.NaN, Double.NaN, Double.NaN));
        assertTrue(limited.speed() > 0 && limited.speed() < 6000, "meeting a mass target cannot create missing shaft power");
        assertEquals("STEAM LIMITED", limited.status());
    }

    /** Case 2 short of steam: 0.080 kg/s at most gives 18.9 kW; the shaft goes 0.955, 0.933 toward 0.912. */
    @Test
    void case2AGovernedTurbineShortOfSteamSlowsToItsBalance() {
        double available = .080 * .45 * 524e3, speed = 6000;
        assertEquals(18.864e3, available, 1);
        for (double share : List.of(.95475, .93290)) {
            var step = ShaftTrain.step(turbine(), speed, new Measure(RATED * cube(speed / 6000), available, true, Double.NaN, Double.NaN, Double.NaN, Double.NaN));
            assertEquals("STEAM LIMITED", step.status());
            speed = step.speed();
            assertEquals(share, speed / 6000, 1e-3 * share);
        }
        assertEquals(.91154, DeterministicCube.root(available / RATED), 1e-5, "the balance");
    }

    /**
     * A turbine whose pump's discharge closes: demand 8.7 kW (35 %) against the 24.9 kW its steam gave. The balance would
     * be s' = (24.9/8.7)^(1/6) = 1.19 of its speed; the governor shuts its admission to the demand and holds its set speed.
     */
    @Test
    void case2AGovernedTurbineHoldsItsSetSpeedWhenItsPumpsDischargeCloses() {
        double shutoff = PUMP.shaftPower(0, 1, RHO);
        assertEquals(.35 * RATED, shutoff, 1e-9 * RATED);
        assertEquals(1.19121, SpeedControl.balance(1, RATED, shutoff), 1e-3 * 1.19121);
        var governed = ShaftTrain.step(turbine(), 6000, new Measure(shutoff, RATED, false, Double.NaN, Double.NaN, Double.NaN, Double.NaN));
        assertEquals(6000, governed.speed(), 0);
        assertEquals(Trip.NONE, governed.trip());
        assertEquals(shutoff, governed.governorPower(), 1e-9 * shutoff);
    }

    /**
     * A 796 kW compressor through a 4.27 gearbox at 0.98 demands 812 kW of a 1 MW 2-pole motor, 848 kW over its 95.8 %, and
     * through its drive's 97 % it draws 874 kW.
     */
    @Test
    void aGearboxTrainDemandsItsMachinesPowerOverTheGearEfficiency() {
        var trains = ShaftNetwork.compile(List.of(
                new ShaftNetwork.Part(1, ShaftNetwork.Kind.MOTOR, null, -1, List.of(new ShaftNetwork.End(new ShaftNetwork.Cell("d", 0, 0, 0), 1, 0, 0, true)), 0, 2950),
                ShaftNetwork.Part.shaft(2, new ShaftNetwork.Cell("d", 1, 0, 0), 0),
                new ShaftNetwork.Part(3, ShaftNetwork.Kind.GEARBOX, null, -1, List.of(new ShaftNetwork.End(new ShaftNetwork.Cell("d", 2, 0, 0), -1, 0, 0, false),
                        new ShaftNetwork.End(new ShaftNetwork.Cell("d", 2, 0, 0), 1, 0, 0, true)), 4.27, 0),
                ShaftNetwork.Part.shaft(4, new ShaftNetwork.Cell("d", 3, 0, 0), 0),
                new ShaftNetwork.Part(5, ShaftNetwork.Kind.CASING, null, -1, List.of(new ShaftNetwork.End(new ShaftNetwork.Cell("d", 4, 0, 0), -1, 0, 0, false)), 0, 12597)));
        var driven = trains.getFirst().driven().getFirst();
        assertEquals(4.27, driven.ratio(), 0);
        double demand = 796e3 / driven.efficiency();
        assertEquals(812.24e3, demand, .001 * 812.24e3);
        var step = ShaftTrain.step(new Driver(Drive.VARIABLE_MOTOR, 1e6, 2950, 2, true, Mode.SPEED, 0, 0, Trip.NONE), 2950, Measure.of(demand));
        assertEquals("RUNNING", step.status());
        assertEquals(847.85e3 / Motor.DRIVE_EFFICIENCY, step.electricPower(), .001 * 874.07e3, "over the IE3 95.8 % of a 1 MW motor and its drive's 97 %");
    }

    /** The motor, gearbox (4.27) and compressor train above, the gearbox rated {@code rating} W at its input. */
    private static double gearLimit(double rating, double compressor) {
        var train = ShaftNetwork.compile(List.of(
                new ShaftNetwork.Part(1, ShaftNetwork.Kind.MOTOR, null, -1, List.of(new ShaftNetwork.End(new ShaftNetwork.Cell("d", 0, 0, 0), 1, 0, 0, true)), 0, 2950),
                ShaftNetwork.Part.shaft(2, new ShaftNetwork.Cell("d", 1, 0, 0), 0),
                new ShaftNetwork.Part(3, ShaftNetwork.Kind.GEARBOX, null, -1, List.of(new ShaftNetwork.End(new ShaftNetwork.Cell("d", 2, 0, 0), -1, 0, 0, false),
                        new ShaftNetwork.End(new ShaftNetwork.Cell("d", 2, 0, 0), 1, 0, 0, true)), 4.27, 0),
                ShaftNetwork.Part.shaft(4, new ShaftNetwork.Cell("d", 3, 0, 0), 0),
                new ShaftNetwork.Part(5, ShaftNetwork.Kind.CASING, null, -1, List.of(new ShaftNetwork.End(new ShaftNetwork.Cell("d", 4, 0, 0), -1, 0, 0, false)), 0, 12597))).getFirst();
        return ShaftNetwork.gearLimit(train, id -> id == 3 ? rating : 0, id -> id == 5 ? compressor : 0);
    }

    /**
     * N7: the 796 kW compressor through a 750 kW gearbox. The gearbox passes all of the motor's 812 kW, so it caps the motor
     * at 750 kW: the train steps down by the damped power-limited step, halving its error each slice under the cube law,
     * to 2950 (750/812.2)^(1/3) = 2872.7 rpm, and says GEAR LIMITED. The motor alone (1 MW) would hold 2950 rpm.
     */
    @Test
    void anUnderRatedGearboxHoldsItsTrainGearLimited() {
        double demand = 796e3 / ShaftNetwork.GEAR_EFFICIENCY;
        double limit = gearLimit(750e3, 796e3);
        assertEquals(750e3, limit, 1e-6, "all the motor's power passes the gearbox");
        var driver = motor(Drive.VARIABLE_MOTOR, 1e6);
        assertEquals("RUNNING", ShaftTrain.step(driver, 2950, Measure.of(demand)).status(), "the motor alone holds it");
        double speed = 2950, balance = 2950 * DeterministicCube.root(750e3 / demand);
        assertEquals(2872.7, balance, .1);
        double error = Math.log(speed / balance);
        for (int i = 0; i < 24; i++) {
            var step = ShaftTrain.step(driver, speed, Measure.of(demand * cube(speed / 2950)).withGearLimit(limit));
            assertEquals("GEAR LIMITED", step.status(), "slice " + i);
            assertEquals(Trip.NONE, step.trip(), "protective, no trip");
            assertTrue(step.speed() < speed && step.speed() > balance * (1 - 1e-12), "slice " + i);
            double next = Math.log(step.speed() / balance);
            assertEquals(error / 2, next, 1e-9, "the error halves");
            error = next;
            speed = step.speed();
        }
        assertEquals(balance, speed, 1e-3, "at the gear limit");
        // A gearbox rated above the demand changes nothing, bit for bit.
        assertEquals(ShaftTrain.step(driver, 2950, Measure.of(demand)), ShaftTrain.step(driver, 2950, Measure.of(demand).withGearLimit(gearLimit(1e6, 796e3))));
    }

    /** N7: a gearbox rated 0 (an older save, a hand-built unit) or one with no load behind it limits nothing. */
    @Test
    void anUnratedGearboxLimitsNothing() {
        assertEquals(Double.POSITIVE_INFINITY, gearLimit(0, 796e3));
        assertEquals(Double.POSITIVE_INFINITY, gearLimit(750e3, 0), "nothing passes it");
        var driver = motor(Drive.VARIABLE_MOTOR, 1e6);
        double demand = 796e3 / ShaftNetwork.GEAR_EFFICIENCY;
        assertEquals(ShaftTrain.step(driver, 2950, Measure.of(demand)), ShaftTrain.step(driver, 2950, Measure.of(demand).withGearLimit(gearLimit(0, 796e3))));
    }

    /**
     * N7: a governed turbine behind a 20 kW gearbox, its pump asking 24.9 kW: GEAR LIMITED, and its governor asks only the
     * power the gearbox passes at the next speed, not the demand at its set speed.
     */
    @Test
    void aGearLimitedTurbineFeedsForwardOnlyWhatItsGearboxPasses() {
        var step = ShaftTrain.step(turbine(), 6000, new Measure(RATED, RATED, false, Double.NaN, Double.NaN, Double.NaN, Double.NaN).withGearLimit(20e3));
        assertEquals("GEAR LIMITED", step.status());
        assertEquals(6000 * Math.pow(20e3 / RATED, 1 / 6.), step.speed(), 1e-6);
        assertEquals(RATED * cube(step.speed() / 6000), step.governorPower(), 1e-6);
        assertTrue(step.governorPower() < RATED);
    }

    /** The creative motor holds its set speed up to its limit (default 1 MW), then steps down as a drive at its limit does. */
    @Test
    void theCreativeMotorHoldsItsSpeedUpToItsLimit() {
        var creative = new Driver(Drive.CREATIVE, 0, ShaftTrain.CREATIVE_SPEED, 0, true, Mode.SPEED, 0, 0, Trip.NONE);
        assertEquals(2950, creative.setSpeed(), 0);
        assertEquals(1e6, creative.limit(), 0);
        var easy = ShaftTrain.step(creative, 2950, Measure.of(5e5));
        assertEquals(2950, easy.speed(), 0);
        assertEquals("RUNNING", easy.status());
        assertEquals(0, easy.electricPower(), 0, "no electricity");
        var hard = ShaftTrain.step(creative, 2950, Measure.of(2e6));
        assertEquals("POWER LIMITED", hard.status());
        assertEquals(2628.15, hard.speed(), .001 * 2628.15, "2950 (1/2)^(1/6)");
        var set = new Driver(Drive.CREATIVE, 0, ShaftTrain.CREATIVE_SPEED, 0, true, Mode.SPEED, 1500, 5e4, Trip.NONE);
        assertEquals(1500, ShaftTrain.step(set, 1500, Measure.of(1e4)).speed(), 0);
    }

    /** A generator takes no power until W5: its train's demand is 0, the motor runs drawing nothing. */
    @Test
    void aGeneratorIsALoadOfNothing() {
        var trains = ShaftNetwork.compile(List.of(
                new ShaftNetwork.Part(1, ShaftNetwork.Kind.MOTOR, null, -1, List.of(new ShaftNetwork.End(new ShaftNetwork.Cell("d", 0, 0, 0), 1, 0, 0, true)), 0, 2950),
                ShaftNetwork.Part.shaft(2, new ShaftNetwork.Cell("d", 1, 0, 0), 0),
                new ShaftNetwork.Part(3, ShaftNetwork.Kind.GENERATOR, null, -1, List.of(new ShaftNetwork.End(new ShaftNetwork.Cell("d", 2, 0, 0), -1, 0, 0, false)), 0, 3000)));
        assertEquals(List.of(new ShaftNetwork.Driven(3, 1, 1)), trains.getFirst().driven());
        var step = ShaftTrain.step(motor(Drive.VARIABLE_MOTOR, 30e3), 2950, Measure.of(0));
        assertEquals("RUNNING", step.status());
        assertEquals(0, step.electricPower(), 0);
    }

    /** A stopped driver stands. */
    @Test
    void aStoppedDriverStands() {
        var stopped = new Driver(Drive.VARIABLE_MOTOR, 30e3, 2950, 2, false, Mode.SPEED, 0, 0, Trip.NONE);
        var step = ShaftTrain.step(stopped, 2950, Measure.of(RATED));
        assertEquals(0, step.speed(), 0);
        assertEquals("STOPPED", step.status());
    }

    /**
     * A plunger pump asks the same torque at every speed. P-504's: 27 % of torque to spare at the lowest speed is 27 % at any, so the drive is at its set speed at the next step, where the
     * damped step gave 4 % a slice. Short of torque it steps down as before; past the base speed it goes to where the motor's rating is spent.
     */
    @Test
    void aLoadOfConstantTorqueIsAtItsSetSpeedInOneStep() {
        var driver = motor(Drive.VARIABLE_MOTOR, 30e3);
        double low = 590, fits = 30e3 / 1.27 * low / 2950;
        var up = ShaftTrain.step(driver, low, Measure.of(fits).withConstantTorque(true));
        assertEquals(2950, up.speed(), 1e-9);
        assertEquals("RUNNING", up.status());
        var climbs = ShaftTrain.step(driver, low, Measure.of(fits));
        assertEquals(low * Math.pow(1.27, 1 / 6.), climbs.speed(), 1e-9 * low, "a pump's cube law keeps the damped step");
        var over = 30e3 * 1.1 * low / 2950;
        assertEquals(ShaftTrain.step(driver, low, Measure.of(over)), ShaftTrain.step(driver, low, Measure.of(over).withConstantTorque(true)), "too much torque: the same step down");
        var geared = ShaftTrain.step(driver, low, Measure.of(fits).withConstantTorque(true).withGearLimit(15e3));
        assertEquals("GEAR LIMITED", geared.status());
        assertEquals(low * 15e3 / fits, geared.speed(), 1e-9 * low, "the speed at which the load takes what the gearbox passes");
        assertTrue(new PlungerPump(.001, 25e6, 300).constantTorque());
        assertFalse(PUMP.constantTorque());
    }

    /**
     * A plunger pump on a motor too small for its line: the line's drop goes with the square of the flow, so the torque is .5 + .8 s² of the motor's, to spare at a fifth of the speed and too
     * much at the set speed. The drive tries the set once, steps down and closes in on s = .79 from above, with no second step up. On its set, or on another line, it is free again.
     */
    @Test
    void aMotorTooSmallForItsLineSettlesAtOneSpeed() {
        var driver = motor(Drive.VARIABLE_MOTOR, 30e3);
        double speed = .2 * 2950, balance = Math.sqrt(.5 / .8) * 2950;
        boolean closesIn = false;
        int ups = 0;
        for (int i = 0; i < 80; i++) {
            double s = speed / 2950;
            var step = ShaftTrain.step(driver, speed, Measure.of(30e3 * s * (.5 + .8 * s * s)).withConstantTorque(!closesIn));
            if (step.speed() > speed * (1 + 1e-9)) ups++;
            closesIn = ShaftTrain.closesIn(closesIn, speed, step, 2950);
            speed = step.speed();
            if (i == 0) assertEquals(2950, speed, 1e-9, "torque to spare: the set at once");
        }
        assertEquals(1, ups, "one try");
        assertTrue(closesIn);
        assertEquals(balance, speed, 1e-3, "the speed it can hold");
        assertFalse(ShaftTrain.closesIn(true, speed, ShaftTrain.step(driver, speed, Measure.of(0)), 2950), "on its set it is free again");
    }

    private static double cube(double x) {
        return x * x * x;
    }

    /** The cube root, for the balances the tests state. */
    private static final class DeterministicCube {
        static double root(double x) {
            return com.wormzjl.icheme.science.math.DeterministicMath.cbrt(x);
        }
    }
}
