package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.HeatControl;

import java.util.Objects;

/**
 * A controller's order to a heat side (control system brief 9): a slice input, as a valve's planned law is, never saved. It
 * goes when its controller stops, and the side's own control acts again. {@code target} what it holds: the outlet's
 * temperature ({@code value} K, above 0), the duty ({@code value} W, the heat moved whichever way, 0 or more) or nothing, the
 * effort held as a manual setting ({@link HeatControl.Target#MANUAL}: {@code value} 0 to 1, 1 the most heat).
 */
public record HeatOrder(HeatControl.Target target, double value) {
    public HeatOrder {
        Objects.requireNonNull(target);
        if (!Double.isFinite(value) || switch (target) {
            case OUTLET_TEMPERATURE -> !(value > 0);
            case DUTY -> value < 0;
            case MANUAL -> value < 0 || value > 1;
        }) throw new IllegalArgumentException("Invalid heat order " + value + " for " + target);
    }

    /**
     * The controller a kettle's tubes or an air cooler take under this order, on their own path (their heat law's control):
     * the target and value, the side's own low limit, and its own manual effort (an air cooler's fans, a kettle's tubes' share
     * through the bundle); an effort order holds the effort as the manual one. An outlet order gives the record the side's
     * outlet plan gave before brief 9.
     */
    public HeatControl over(HeatUnit side) {
        double manual = side.fans() ? side.control().share() : 1 - side.control().share();
        return control(side.control().lowLimit(), manual);
    }

    /**
     * The controller an exchanger side's fitted bypass takes under this order (owner decision of 2026-12-02): the target and
     * value, the trim's own low limit, and its own manual effort (the share through the exchanger, 1 − the bypass share).
     */
    public HeatControl trim(HeatUnit side) {
        return control(side.trim().lowLimit(), 1 - side.trim().share());
    }

    private HeatControl control(double lowLimit, double manual) {
        return target == HeatControl.Target.MANUAL
                ? new HeatControl(HeatControl.Target.MANUAL, 0, lowLimit, value)
                : new HeatControl(target, value, lowLimit, manual);
    }
}
