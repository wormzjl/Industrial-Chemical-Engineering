package com.wormzjl.icheme.science.machine;

/**
 * A powered unit's electric store (batch 2026-11-03-rotating-machinery W5, build plan sections 1 to 3, owner decision
 * D30): a buffer of energy in joules behind the unit's FE port. Pure and Minecraft-free: the capacity and rates a
 * rated draw gives, a booked draw that runs the store short, the restart threshold, a generator's load from the room
 * left, and a generator's speed window. FE rounding happens only at the port ({@link #fe}); the store keeps joules
 * (reading A55).
 */
public final class ElectricStore {
    /** The longest cadence, ticks (20 s of play): the slice the store windows are counted in. */
    public static final int SLICE_TICKS = 400;
    /** The engine's presentation period, ticks (5 s of play): the motor windows are counted in it. */
    public static final int PERIOD_TICKS = 100;
    /**
     * The windows as counts of the engine's cycles (batch 2026-11-11-minecraft-time-delta, W3), so they hold the same play
     * time at any time factor: the buffer, two slices at the longest cadence of rated draw (plan 7; 40 s of process at factor
     * 1); the restart threshold, one slice (reading A62); a motor's buffer, two presentation periods (it only bridges them: not
     * a stand-alone power supply), and its restart, one.
     */
    public static final int BUFFER_SLICES = 2, RESTART_SLICES = 1, MOTOR_BUFFER_PERIODS = 2, MOTOR_RESTART_PERIODS = 1;
    /**
     * A substation's buffer, ticks (batch 2026-12-01-control-system, brief 18; owner, 2026-12-02: "5 min of play"): it holds
     * its rated power for this many online ticks, so the same play time at any time factor.
     */
    public static final int BUFFER_TICKS = 6000;
    /** The most a port takes or gives per tick, as a multiple of the rated draw (plan 7). */
    public static final double RATE = 2;
    /** A generator delivers within this share of its rated speed either way (reading A64). */
    public static final double SPEED_WINDOW = .05;
    /** Fan motors are 4-pole, one per fan (reading A70). */
    public static final int FAN_POLES = 4;

    private ElectricStore() {
    }

    /**
     * What the store saves (fluid facts schema 11): its content, J, and whether it is metered. An unmetered store (a fan
     * unit from a save before W5, owner decision A73 option A) runs its unit free until its port first receives FE.
     */
    public record Facts(double joules, boolean metered) {
        /** A store built from W5 on: metered and empty. */
        public static final Facts EMPTY = new Facts(0, true);
        /** A unit from an older save: unmetered, empty. */
        public static final Facts UNMETERED = new Facts(0, false);

        public Facts {
            if (!(joules >= 0) || !Double.isFinite(joules)) throw new IllegalArgumentException("Invalid electric store content " + joules);
        }
    }

    /**
     * The store of a unit drawing {@code ratedDraw} W at rating: two slices of it, J, where {@code sliceSeconds} is the process
     * seconds of one slice ({@link #SLICE_TICKS} under the time factor: {@code SimulationTime.seconds(SLICE_TICKS)}; 20 s at
     * factor 1, so 40 s of rated draw).
     */
    public static double capacity(double ratedDraw, double sliceSeconds) {
        return BUFFER_SLICES * sliceSeconds * Math.max(0, ratedDraw);
    }

    /**
     * A motor's store: two presentation periods of its rated draw, J, where {@code periodSeconds} is the process seconds of one
     * period ({@link #PERIOD_TICKS} under the time factor; 10 s of rated draw at factor 1).
     */
    public static double motorCapacity(double ratedDraw, double periodSeconds) {
        return MOTOR_BUFFER_PERIODS * periodSeconds * ratedDraw;
    }

    /**
     * A substation's store (brief 18): {@link #BUFFER_TICKS} of its rated power, J, where {@code bufferSeconds} is the process
     * seconds of those ticks ({@code SimulationTime.seconds(BUFFER_TICKS)}; 1,200 MJ for 1 MW at factor 4).
     */
    public static double bufferCapacity(double ratedPower, double bufferSeconds) {
        return Math.max(0, ratedPower) * bufferSeconds;
    }

    /** The play minutes a substation's buffer carries its rated power: {@link #BUFFER_TICKS} in play seconds. */
    public static double bufferMinutes() {
        return com.wormzjl.icheme.science.fluid.SimulationTime.playSeconds(BUFFER_TICKS) / 60;
    }

    /**
     * The most a substation takes in, or gives out, in one tick, J (brief 18, D4: its rated power is its only transfer limit):
     * its rated power over {@code tickSeconds}, the process seconds of one tick; in and out are counted apart.
     */
    public static double bufferPerTick(double ratedPower, double tickSeconds) {
        return Math.max(0, ratedPower) * tickSeconds;
    }

    /** The most its port takes or gives per tick, J: twice its rated draw over {@code tickSeconds}, the process seconds of one tick. */
    public static double perTick(double ratedDraw, double tickSeconds) {
        return RATE * Math.max(0, ratedDraw) * tickSeconds;
    }

    /** What its store must hold for a stopped unit to restart, J: one slice of its rated draw, of {@code sliceSeconds} (reading A62). */
    public static double restart(double ratedDraw, double sliceSeconds) {
        return RESTART_SLICES * sliceSeconds * Math.max(0, ratedDraw);
    }

    /** What a stopped motor's store must hold to restart, J: one presentation period of its rated draw, of {@code periodSeconds}. */
    public static double motorRestart(double ratedDraw, double periodSeconds) {
        return MOTOR_RESTART_PERIODS * periodSeconds * ratedDraw;
    }

    /** {@code joules} in FE at {@code joulesPerFE}. */
    public static double fe(double joules, double joulesPerFE) {
        return joules / joulesPerFE;
    }

    /**
     * A draw booked against a store: the content left, J, the energy booked, J, and whether the store ran short (it then
     * books what it held and goes to 0).
     */
    public record Draw(double content, double booked, boolean shortfall) {
    }

    /** A draw of {@code power} W over {@code seconds} s from a store holding {@code content} J. */
    public static Draw draw(double content, double power, double seconds) {
        double wanted = Math.max(0, power) * Math.max(0, seconds);
        if (wanted <= content) return new Draw(content - wanted, wanted, false);
        return new Draw(0, content, wanted > 0);
    }

    /** The energy, J, a store holding {@code content} of {@code capacity} accepts of {@code offered} J. */
    public static double accepted(double content, double capacity, double offered) {
        return Math.max(0, Math.min(Math.max(0, offered), capacity - content));
    }

    /**
     * A generator's electric load, W (reading A63): its rating {@code ratedOutput}, but no more than fills the room its
     * store has left over the next {@code seconds}. A full store takes nothing.
     */
    public static double generatorLoad(double content, double capacity, double ratedOutput, double seconds) {
        double room = Math.max(0, capacity - content);
        if (!(seconds > 0)) return 0;
        return Math.min(Math.max(0, ratedOutput), room / seconds);
    }

    /** Whether a generator at {@code speed} of rated {@code ratedSpeed} (rpm) delivers (reading A64). */
    public static boolean onSpeed(double speed, double ratedSpeed) {
        return ratedSpeed > 0 && speed >= (1 - SPEED_WINDOW) * ratedSpeed && speed <= (1 + SPEED_WINDOW) * ratedSpeed;
    }

    /** A motor's rated electric draw, W: its rating over its IE3 efficiency, through a variable-speed drive when {@code variable}. */
    public static double motorDraw(double ratedPower, int poles, boolean variable) {
        return poles == 0 || !(ratedPower > 0) ? 0 : Motor.electricPower(ratedPower, ratedPower, poles, variable);
    }

    /** A generator's efficiency, from the motor's IE3 table (build plan section 1). */
    public static double generatorEfficiency(double ratedPower, int poles) {
        return poles == 0 || !(ratedPower > 0) ? 1 : Motor.generatorEfficiency(ratedPower, poles);
    }

    /**
     * The efficiency of fan motors driving {@code fanPower} W of fans at full speed, {@code fans} of them (reading A70): the
     * IE3 4-pole efficiency of the standard rating at one fan's power. {@code fans} 0 (not known) takes the whole power as
     * one fan.
     */
    public static double fanEfficiency(double fanPower, int fans) {
        if (!(fanPower > 0)) return 1;
        double each = fanPower / Math.max(1, fans), rating = Motor.standardRating(each);
        if (!Double.isFinite(rating)) rating = each;
        return Motor.efficiency(rating, FAN_POLES);
    }
}
