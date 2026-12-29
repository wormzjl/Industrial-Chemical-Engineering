package com.wormzjl.icheme.science.machine;

import java.util.Objects;

/**
 * A shaft train's driver, stepped once per slice (batch 2026-11-03-rotating-machinery, W3; plan sections 4.1 and 5.2,
 * owner decision D27; build plan section 2). Quasi-steady, no inertia: from the train's demand at its present speed (the
 * driven machines' last booked shaft power over their gears, W) and, for a turbine, the power its steam gave, the next
 * speed, trip and status. Pure and Minecraft-free; the engine reads the inputs at commit and sends the speed at dispatch.
 */
public final class ShaftTrain {
    /** The creative motor's set speed and power limit when the player set none, rpm and W (reading A19). */
    public static final double CREATIVE_SPEED = 2950, CREATIVE_LIMIT = 1e6;
    /** A speed change smaller than this share of the design speed wakes nothing (build plan section 2). */
    public static final double SPEED_DEADBAND = 1e-3;

    private ShaftTrain() {
    }

    /**
     * What drives the train: an electric motor on its variable-speed drive (every motor, whatever its duty's drive), a
     * steam turbine on its governor (D27), the creative motor. Never saved: compiled from the unit at each step.
     */
    public enum Drive {
        VARIABLE_MOTOR, TURBINE, CREATIVE,
        /** A Create coupling (W6b, D40): {@code setPoint} is Create's |rpm|, {@code powerLimit} the power its network spares, W. */
        CREATE,
        /** A fuelled prime mover (batch 2026-11-10-prime-movers): the turbine's internal governor on the power its fuel gave, always governed; its set speed at most its rated speed, no overspeed trip (owner P11). */
        FUEL
    }

    /**
     * A driver can hold its speed, the connected machine's flow or discharge pressure, or a centrifugal pump's head; a fuelled
     * prime mover can hold a duty instead (owner 2026-12-12): its rated speed, and at most its power limit (the duty, W) as its
     * net shaft power, as a grid-tied set on a load set point. Saved by name.
     */
    public enum Mode {
        SPEED, REGULATE_FLOW, REGULATE_PRESSURE, REGULATE_HEAD, DUTY
    }

    /**
     * A trip. {@code NO_POWER} (W5) is a motor's stop on an empty store: not latched, it clears itself when the store holds
     * one slice again (D6), and is never saved as the unit's trip. {@code OVERLOAD} and {@code OVERSPEED} are latched
     * protection trips (owner decision A2) that no step sets any more (code base review M-03: every motor runs on its
     * variable-speed drive, which limits its current, and every steam turbine on its governor); they stay so a unit saved
     * tripped still shows its trip and waits for the player's reset. Saved by name.
     */
    public enum Trip {
        NONE, OVERLOAD, OVERSPEED, NO_POWER;

        /** Whether it waits for the player's reset. */
        public boolean latched() {
            return this == OVERLOAD || this == OVERSPEED;
        }
    }

    /**
     * A driver as the player set it: {@code ratedPower} W, {@code designSpeed} rpm, a motor's {@code poles}; {@code setPoint}
     * a share of the design speed (0: 1, reading A19), a creative motor's rpm (0: {@link #CREATIVE_SPEED}; the engine gives a
     * creative motor with none its train's design speed, {@code ShaftTrains.creativeSpeed});
     * {@code powerLimit} a creative motor's W (0: {@link #CREATIVE_LIMIT}); {@code powered} whether a motor's store holds
     * energy (W5: false stops it, {@code NO POWER}).
     */
    public record Driver(Drive drive, double ratedPower, double designSpeed, int poles, boolean running, Mode mode, double setPoint, double powerLimit, Trip trip,
                         boolean powered) {
        /** A driver whose store holds energy (or that needs none). */
        public Driver(Drive drive, double ratedPower, double designSpeed, int poles, boolean running, Mode mode, double setPoint, double powerLimit, Trip trip) {
            this(drive, ratedPower, designSpeed, poles, running, mode, setPoint, powerLimit, trip, true);
        }

        public Driver {
            Objects.requireNonNull(drive);
            Objects.requireNonNull(mode);
            Objects.requireNonNull(trip);
            if (!(ratedPower >= 0) || !(designSpeed > 0) || !(setPoint >= 0) || !(powerLimit >= 0) || !Double.isFinite(ratedPower + designSpeed + setPoint + powerLimit))
                throw new IllegalArgumentException("Invalid driver");
        }

        /** The driver at speed {@code rpm} before any limit: its set point that speed's share of its design, a creative motor's or a
         * Create coupling's the rpm itself (as {@link #setSpeed} reads it). */
        public Driver atSpeed(double rpm){return new Driver(drive,ratedPower,designSpeed,poles,running,Mode.SPEED,drive==Drive.CREATIVE||drive==Drive.CREATE?rpm:rpm/designSpeed,powerLimit,trip,powered);}
        public double setSpeed() {
            if (drive == Drive.CREATE) return setPoint;
            // A prime mover on a duty holds its rated speed; its speed share stays for Speed mode.
            if (drive == Drive.FUEL) return mode == Mode.DUTY ? designSpeed : Math.min(1, setPoint > 0 ? setPoint : 1) * designSpeed;
            double target=drive == Drive.CREATIVE ? setPoint > 0 ? setPoint : CREATIVE_SPEED : (setPoint > 0 ? setPoint : 1) * designSpeed;
            return drive==Drive.VARIABLE_MOTOR?Math.min(Motor.MAXIMUM_RPM,target):target;
        }

        /** The power the driver can give, W: its rating, or a creative motor's limit; a prime mover's duty in Duty mode (0: its rating). */
        public double limit() {
            if (drive == Drive.CREATE) return powerLimit;
            if (drive == Drive.FUEL) return mode == Mode.DUTY && powerLimit > 0 ? Math.min(ratedPower, powerLimit) : ratedPower;
            return drive == Drive.CREATIVE ? powerLimit > 0 ? powerLimit : CREATIVE_LIMIT : powerLimit>0?Math.min(ratedPower,powerLimit):ratedPower;
        }
    }

    /**
     * What the last slices measured: {@code demand} the train's shaft power at its present speed, W; {@code available} the
     * power a turbine's steam gave, W; {@code steamShort} whether its governor valve passed less than its target (the valve
     * wide open); {@code measured} and {@code target} the regulated quantity (flow m³/s or discharge pressure Pa, NaN for
     * none), with the slice before's speed and measure ({@code previousSpeed} rpm, NaN for none).
     * {@code admissionAvailable} also covers a pressurized but closed internal inlet at an established zero-load speed.
     * {@code gearLimit} the most power the driver may give through its train's gearboxes, W ({@link ShaftNetwork#gearLimit},
     * code base review N7; +∞ for none).
     * {@code constantTorque} whether every machine that takes the power asks the same torque at any speed ({@link MachineLaw#constantTorque}).
     */
    public record Measure(double demand, double available, boolean steamShort, double measured, double target, double previousSpeed, double previousMeasured,
                          boolean admissionAvailable, double gearLimit, boolean constantTorque) {
        public Measure(double demand, double available, boolean steamShort, double measured, double target, double previousSpeed, double previousMeasured,
                       boolean admissionAvailable) {
            this(demand, available, steamShort, measured, target, previousSpeed, previousMeasured, admissionAvailable, Double.POSITIVE_INFINITY, false);
        }
        public Measure(double demand, double available, boolean steamShort, double measured, double target, double previousSpeed, double previousMeasured) {
            this(demand, available, steamShort, measured, target, previousSpeed, previousMeasured, available > 0);
        }
        /** This measure with the train's gear limit {@code watts}. */
        public Measure withGearLimit(double watts) {
            return new Measure(demand, available, steamShort, measured, target, previousSpeed, previousMeasured, admissionAvailable, watts, constantTorque);
        }
        /** This measure of a load whose torque does not change with its speed ({@code value}). */
        public Measure withConstantTorque(boolean value) {
            return new Measure(demand, available, steamShort, measured, target, previousSpeed, previousMeasured, admissionAvailable, gearLimit, value);
        }
        public static Measure of(double demand) {
            return new Measure(demand, 0, false, Double.NaN, Double.NaN, Double.NaN, Double.NaN);
        }
    }

    /** The step's answer: the next speed (rpm), its trip, its status word, the shaft power a governor feeds forward (W, at
     * the set speed) and a motor's electric draw (W; booked from its terminal's store by {@code ShaftTrains}, W5). */
    public record Step(double speed, Trip trip, String status, double governorPower, double electricPower) {
    }

    /** The next speed of {@code driver} turning at {@code speed} rpm after {@code measure}. */
    public static Step step(Driver driver, double speed, Measure measure) {
        if (driver.trip() != Trip.NONE) return new Step(0, driver.trip(), tripped(driver.trip()), 0, 0);
        if (!driver.running()) return new Step(0, Trip.NONE, "STOPPED", 0, 0);
        // A motor on an empty store stands (W5, D6): not latched, it restarts once its store holds a slice again.
        if (!driver.powered() && driver.drive() == Drive.VARIABLE_MOTOR)
            return new Step(0, Trip.NO_POWER, tripped(Trip.NO_POWER), 0, 0);
        double demand = Math.max(0, measure.demand());
        double set = regulated(driver, speed, measure);
        return geared(drive(driver, speed, measure, demand, set), speed, measure, demand, set);
    }

    /**
     * A train's gearboxes limit its power (code base review N7: protective, no wear): where the drive's next speed would ask
     * more than the gear limit (its demand there by {@link #load}), the speed takes the damped power-limited step to the
     * limit instead ({@link SpeedControl#powerLimited}), and the train says {@code GEAR LIMITED} while that holds it below its
     * set speed; a governor's feed-forward asks the power at that speed. A train below its gear limit keeps the drive's step.
     */
    private static Step geared(Step step, double speed, Measure measure, double demand, double set) {
        double gear = measure.gearLimit();
        boolean constantTorque = measure.constantTorque();
        if (step.trip() != Trip.NONE || !(step.speed() > 0) || !(speed > 0) || !(demand > 0) || !(gear > 0) || gear == Double.POSITIVE_INFINITY) return step;
        if (demand * load(step.speed() / speed, constantTorque) < gear * (1 - 1e-9)) return step;
        double capped = constantTorque && demand <= gear ? Math.min(step.speed(), speed * gear / demand) : SpeedControl.powerLimited(speed, gear, demand, step.speed());
        if (!(capped < set * (1 - 1e-9))) return step;
        return new Step(capped, Trip.NONE, "GEAR LIMITED", Math.min(step.governorPower(), demand * load(capped / speed, constantTorque)), step.electricPower());
    }

    /** The drive's own step, before its train's gearboxes. */
    private static Step drive(Driver driver, double speed, Measure measure, double demand, double set) {
        return switch (driver.drive()) {
            case VARIABLE_MOTOR, CREATIVE -> {
                double limit=driver.drive()==Drive.VARIABLE_MOTOR?Motor.availablePower(driver.limit(),driver.designSpeed(),speed>0?speed:set):driver.limit();
                double next = limited(speed, limit, driver.limit(), demand, set, measure.constantTorque());
                String status = next < set * (1 - 1e-9) ? driver.drive() == Drive.CREATIVE ? "POWER LIMITED" : "CURRENT LIMITED" : "RUNNING";
                yield new Step(next, Trip.NONE, status, 0, driver.drive() == Drive.CREATIVE ? 0 : electric(driver, demand));
            }
            case TURBINE -> turbine(driver, speed, measure, demand, set);
            case CREATE -> create(driver, speed, demand, measure.constantTorque());
            case FUEL -> fuel(driver, speed, measure, demand, set);
        };
    }

    /**
     * A Create coupling (W6b, D40): the creative motor's limited step at Create's speed, its limit the power the network
     * spares. Create at rest stands the train ({@code NO ROTATION}); no spare at all stands it too ({@code POWER LIMITED}),
     * where the creative motor's step would restart it at full speed from rest each slice (reading A146).
     */
    private static Step create(Driver driver, double speed, double demand, boolean constantTorque) {
        double set = driver.setSpeed();
        if (!(set > 0)) return new Step(0, Trip.NONE, "NO ROTATION", 0, 0);
        double next = driver.limit() > 0 ? limited(speed, driver.limit(), driver.limit(), demand, set, constantTorque) : 0;
        return new Step(next, Trip.NONE, next < set * (1 - 1e-9) ? "POWER LIMITED" : "RUNNING", 0, 0);
    }

    /**
     * A fuelled prime mover (batch 2026-11-10-prime-movers): the governed turbine's step on the net shaft power its fuel
     * gave ({@code available}), so its speed never passes its set speed and a load lost lowers the fuel in the same step
     * (owner P11). Short of fuel it slows and says {@code LOW FUEL}; the engine names the cause (low fuel pressure, wrong fuel).
     * {@code admissionAvailable}: fuel arrives, so a set at no load holds its speed on its idle fuel.
     *
     * <p>On a duty ({@link Mode#DUTY}, owner 2026-12-12) the set holds its rated speed ({@code set}) and gives at most the duty
     * ({@link Driver#limit}): its fuel is judged against the demand the duty lets through, a load over the duty slows the train
     * by the power-limited step to where it takes the duty ({@code DUTY LIMITED}, never above the rated speed), and the
     * governor's feed-forward, so the fuel target, is never more than the duty. Its generators take at most the duty at the
     * load ({@code ShaftTrains.dutyShare}), so a generator train holds its rated speed.</p>
     */
    private static Step fuel(Driver driver, double speed, Measure measure, double demand, double set) {
        var governed = new Driver(driver.drive(), driver.ratedPower(), driver.designSpeed(), driver.poles(), driver.running(), Mode.SPEED, driver.setPoint(), driver.powerLimit(),
                Trip.NONE, driver.powered());
        boolean duty = driver.mode() == Mode.DUTY;
        double cap = duty ? driver.limit() : Double.POSITIVE_INFINITY;
        var step = turbine(governed, speed, measure, Math.min(demand, cap), set);
        double next = Math.min(set, step.speed()), governor = step.governorPower();
        String status = step.status().equals("STEAM LIMITED") ? "LOW FUEL" : step.status();
        if (duty) {
            double held = limited(speed, cap, cap, demand, set, measure.constantTorque());
            if (held < next) {
                next = held;
                if (held < set * (1 - 1e-9)) status = "DUTY LIMITED";
            }
            governor = Math.min(governor, cap);
        }
        return new Step(next, Trip.NONE, status, governor, 0);
    }

    /**
     * A steam turbine on its governor (D27, readings A23, A26): its speed sensor works its admission, so its speed never
     * passes its set speed (code base review M-03: every turbine is governed; the ungoverned shaft and its overspeed trip
     * are gone).
     */
    private static Step turbine(Driver driver, double speed, Measure measure, double demand, double set) {
        double available = Math.max(0, measure.available());
        // At rest the speed governor opens for startup; this is a steam request, never delivered shaft power.
        double governor = speed > 0 ? demand * cube(set / speed) : Math.max(demand, driver.limit());
        // An unloaded shaft needs no steady work. A closed governor may retain its established speed while admission
        // pressure remains available; it cannot start an unpowered shaft or keep turning after that supply disappears.
        if (!(available > 0)) {
            boolean idle = speed > 0 && demand == 0 && measure.admissionAvailable();
            return new Step(idle ? set : 0, Trip.NONE, idle ? "RUNNING" : "STEAM LIMITED", governor, 0);
        }
        // Feed-forward: the demand at the set speed, by the cube law from the demand here.
        if (speed <= 0 || demand <= 0) return new Step(set, Trip.NONE, "RUNNING", governor, 0);
        double balance = SpeedControl.balance(speed, available, demand);
        if (measure.steamShort() || available < demand * (1 - 1e-9)) {
            double next = Math.min(set, balance);
            return new Step(next, Trip.NONE, next < set * (1 - 1e-9) ? "STEAM LIMITED" : "RUNNING", governor, 0);
        }
        // Steam suffices: the governor holds the set speed, or brings the speed back up to it. While it brings the speed up
        // its valve stays at least as open as the steam it has: the cube law from the demand at a lower speed misjudges a
        // pump below its static head (shut-off power there, its full rise on top above it), and a governor that shut in
        // while it sped up would fall back steam-limited at its next step, and up again, one step on, one step off.
        double next = speed >= set * (1 - 1e-9) ? set : Math.min(set, Math.max(speed, balance));
        if (next > speed) governor = Math.max(governor, available);
        return new Step(next, Trip.NONE, next < set * (1 - 1e-9) ? "STEAM LIMITED" : "RUNNING", governor, 0);
    }

    /**
     * A variable-speed driver's set speed, rpm: its set point, or the secant on the measure of the machine it regulates. The
     * engine asks for the speed itself where the data-linked casing's curve gives one ({@code ShaftTrains.step}, a driver
     * stepped in {@link Mode#SPEED}); the secant serves where that curve gives none (a dry suction, a held column casing
     * under a controller's order).
     */
    private static double regulated(Driver driver, double speed, Measure measure) {
        double base = driver.setSpeed();
        if (driver.mode() == Mode.SPEED || !Double.isFinite(measure.measured()) || !(measure.target() > 0)) return base;
        double design = driver.drive() == Drive.CREATIVE ? base : driver.designSpeed();
        double share = speed > 0 ? speed / design : 1;
        double previous = Double.isFinite(measure.previousSpeed()) ? measure.previousSpeed() / design : Double.NaN;
        double next = SpeedControl.regulate(measure.target(), share, measure.measured(), previous, measure.previousMeasured(),
                driver.mode() == Mode.REGULATE_FLOW ? 1 : 2, Motor.LOWEST_SPEED, driver.drive()==Drive.VARIABLE_MOTOR?Motor.maximumShare(design):1);
        return next * design;
    }

    /**
     * The next speed of a drive that gives {@code limit} W at {@code speed} and {@code most} at its base speed and over it. At its current or power limit it lowers its speed by the damped
     * step, and brings it back up when the load fits. A load of constant torque ({@code constantTorque}) that fits goes at once to the highest speed, at most {@code set}, at which the
     * driver gives the power it asks: its power goes with the speed, as a motor's does up to the base speed, so the share to spare is the same at every speed there, and the damped step,
     * made for loads that go with the speed's cube, climbed by that share's sixth root for ever (batch 2026-12-25-amine-absorption: a wash pump with 27 % to spare took 2,500 ticks).
     */
    private static double limited(double speed, double limit, double most, double demand, double set, boolean constantTorque) {
        if (speed <= 0 || demand <= 0) return set;
        if (constantTorque && demand <= limit) return Math.min(set, speed * most / demand);
        if (demand > limit || speed < set) return SpeedControl.powerLimited(speed, limit, demand, set);
        return set;
    }

    /** A motor's electric draw at {@code demand} W of shaft power, through its variable-speed drive. */
    private static double electric(Driver driver, double demand) {
        return driver.poles() == 0 || driver.ratedPower() <= 0 ? 0 : Motor.electricPower(demand, driver.ratedPower(), driver.poles(), true);
    }

    /** A trip's status word: {@code TRIPPED: NO POWER}, or a saved latched trip's {@code TRIPPED: OVERLOAD}. */
    public static String tripped(Trip trip) {
        return "TRIPPED: " + trip.name().replace('_', ' ');
    }

    /**
     * Whether a drive goes on by the damped step after {@code step} from {@code speed}, though its load's torque does not change with its speed ({@code before}: whether it did so far). The
     * torque to spare at one speed is not the torque at the set speed {@code set}: the flow a machine gives builds pressure in its line, and that is torque. So a drive that had to step
     * down under its set closes in on the speed it can hold, instead of trying the set again and again, until it stands on its set; its caller forgets it with the line.
     */
    public static boolean closesIn(boolean before, double speed, Step step, double set) {
        return step.speed() < set * (1 - 1e-9) && (before || step.speed() < speed);
    }

    /** A load's power at {@code share} of its present speed, as a share of its present power: with the speed at constant torque, else by the cube law. */
    private static double load(double share, boolean constantTorque) {
        return constantTorque ? share : cube(share);
    }

    private static double cube(double x) {
        return x * x * x;
    }
}
