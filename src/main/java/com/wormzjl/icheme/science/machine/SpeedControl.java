package com.wormzjl.icheme.science.machine;

import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.function.DoubleUnaryOperator;

/**
 * The drivers' speed laws (batch 2026-11-03-rotating-machinery, plan section 4.1). A driver sets its speed once per slice
 * from what the last slices measured, never inside a Newton: the heat units' controller pattern. Speeds are shares of the
 * rated speed.
 */
public final class SpeedControl {
    /** The largest change of speed in one slice. */
    public static final double LARGEST_STEP = .2;
    /** The share of a flow-regulating pump's rise a drive leaves on the flow valve in its pump's series while the valve holds
     * the flow (owner decision D4 of the pump-valve work, 2026-11-17: "Drive trims the valve"): enough for the valve to keep
     * regulating, the rest of the throttling taken off by the speed. */
    public static final double VALVE_TRIM_MARGIN = .05;

    private SpeedControl() {
    }

    /**
     * A centrifugal machine's next speed, regulating a measure that rises with speed (its flow, or its pressure rise) to
     * {@code target}. With a previous slice whose measure moved the right way, the secant through the two; otherwise the
     * affinity guess {@code s (target/measured)^(1/exponent)} (exponent 1 for a flow, 2 for a rise). Each step is at most
     * {@link #LARGEST_STEP}, within the drive's range. It settles in two to four slices.
     *
     * @param previousSpeed    the speed of the slice before, NaN for none
     * @param previousMeasured the measure of the slice before, NaN for none
     */
    public static double regulate(double target, double speed, double measured, double previousSpeed, double previousMeasured,
                                  double exponent, double lowest, double highest) {
        double ds = speed - previousSpeed, dm = measured - previousMeasured, next;
        if (ds != 0 && dm / ds > 0) next = speed + (target - measured) * ds / dm;
        else if (measured > 0 && target > 0) next = speed * DeterministicMath.pow(target / measured, 1 / exponent);
        else next = target > measured ? speed + LARGEST_STEP : speed - LARGEST_STEP;
        return clamp(clamp(next, speed - LARGEST_STEP, speed + LARGEST_STEP), lowest, highest);
    }

    /**
     * A driver short of power (a turbine short of steam, a drive at its current limit, a Create network at its capacity):
     * the next speed {@code s (available/demand)^(1/6)}, at most {@code setSpeed}. For a load whose power goes as {@code s^m},
     * each slice multiplies the speed error by {@code 1 − m/6}: it halves it for the cube law and converges for any m below
     * 12. The plain cube-root step diverges from m = 6, which a static head can give.
     */
    public static double powerLimited(double speed, double available, double demand, double setSpeed) {
        if (!(demand > 0)) return setSpeed;
        return Math.min(setSpeed, speed * DeterministicMath.cbrt(Math.sqrt(Math.max(0, available) / demand)));
    }

    /**
     * The speed where a governed turbine's steam power {@code available} would meet its load {@code demand} (above 0), by the
     * same damped step {@code s (available/demand)^(1/6)} as {@link #powerLimited}, without the cap at the set speed: the
     * governor caps it itself. A load of nothing is the governor's own case, which never asks; without a load the speed
     * holds (code base review M-03: the unbounded answer for no load served the ungoverned turbine, which is gone).
     */
    public static double balance(double speed, double available, double demand) {
        if (!(demand > 0)) return speed;
        return speed * DeterministicMath.cbrt(Math.sqrt(Math.max(0, available) / demand));
    }

    /** Invert one finite speed line at the requested duty, rather than ramping through multiple controller slices. */
    public static double requiredSpeed(MachineLaw law,double flow,double head,double density,double pressure,double k,double lowest,double highest) {
        if(!(flow>=0)||!(density>0)||!(pressure>0)||!Double.isFinite(flow+head+density+pressure))return Double.NaN;
        return speedFor(head, lowest, highest, speed -> law.rise(flow, speed, density, pressure, k));
    }
    /** A frame's speed for a duty ({@link PositiveDisplacement#speed}), at most its rated speed, as a pump's. */
    public static double requiredSpeed(PositiveDisplacement law,double flow,double head) {
        if(!(flow>=0)||!Double.isFinite(flow+head))return Double.NaN;
        return clamp(law.speed(flow, head), Motor.LOWEST_SPEED, REGULATED_TOP);
    }

    /** Speed share that gives the requested head in metres at this suction volume flow. */
    public static double requiredHeadSpeed(CentrifugalPump pump, double flow, double head) {
        if (!(flow >= 0) || !(head > 0) || !Double.isFinite(flow + head)) return Double.NaN;
        return speedFor(head, Motor.LOWEST_SPEED, REGULATED_TOP, speed -> pump.head(flow, speed));
    }

    private static double speedFor(double target, double low, double high, DoubleUnaryOperator atSpeed) {
        if (atSpeed.applyAsDouble(low) >= target) return low;
        if (atSpeed.applyAsDouble(high) <= target) return high;
        for (int i = 0; i < 40; i++) {
            double middle = (low + high) / 2;
            if (atSpeed.applyAsDouble(middle) < target) low = middle;
            else high = middle;
        }
        return (low + high) / 2;
    }
    /** The highest speed share a regulating drive asks of its machine's curve: its design speed (owner, 2026-11-18, option A of
     * PUMP_SPEED_SHUT_VALVE_REVIEW.md; a 2950 rpm pump was held at 1.017 by the motor's 3000 rpm). At the bound the drive stands
     * at that speed and says RUNNING (PUMP_DRIVE_FLOW_PLAN.md D3: no hold). */
    public static final double REGULATED_TOP=1;
    private static double clamp(double value, double lowest, double highest) {
        return Math.min(highest, Math.max(lowest, value));
    }
}
