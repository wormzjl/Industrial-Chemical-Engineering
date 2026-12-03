package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.machine.ShaftTrain;

/**
 * A controller's order to a shaft unit (control system brief 8): a slice input, as a valve's planned law is, never saved.
 * It goes when its controller stops, and the unit's own settings act again. {@code running} null keeps the unit's own;
 * {@code mode} null keeps its own mode. {@code target}, NaN for none: with mode SPEED the speed, rpm at the driver's own
 * shaft; with REGULATE_FLOW the regulated casing's flow, m3/s; with REGULATE_PRESSURE its discharge pressure, Pa; on a
 * generator (mode null) the most electric power it gives, W.
 */
public record DriveOrder(Boolean running, ShaftTrain.Mode mode, double target) {
    public DriveOrder {
        if (Double.isInfinite(target) || mode != null && Double.isNaN(target))
            throw new IllegalArgumentException("Invalid drive order target " + target + " for " + mode);
    }

    /**
     * Settings {@code own} with this order over them: its run and mode where it gives them, and on a {@code generator} its
     * power as the power limit. A power order of 0 W or less takes no load: the generator does not run (a power limit of 0
     * means none). The set point and ratio stay the unit's own: a speed or duty target acts in {@code ShaftTrains.step}.
     */
    public ShaftUnit.Settings over(ShaftUnit.Settings own, boolean generator) {
        boolean run = running != null ? running : own.running();
        double limit = own.powerLimit();
        if (generator && !Double.isNaN(target)) {
            if (target > 0) limit = target;
            else run = false;
        }
        return new ShaftUnit.Settings(run, mode != null ? mode : own.mode(), own.setPoint(), limit, own.ratio());
    }
}
