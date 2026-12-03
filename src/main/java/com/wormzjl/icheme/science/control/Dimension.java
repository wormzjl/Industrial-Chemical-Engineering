package com.wormzjl.icheme.science.control;

/**
 * What a control signal measures, each in one unit (batch 2026-12-01-control-system, CONTROL_SYSTEM_PLAN.md sections 4 and
 * 6): pressure Pa, temperature K, mass flow kg/s, volume flow m3/s, level m, a level's share of its span 0 to 100 (the
 * controller's HEIGHT_PERCENT), speed rpm, power W, a fraction 0 to 1, a state 0 or 1 (on/off, an alarm), and a plain number.
 * A pin refuses a wire of another dimension; a plain number fits any numeric pin; a state fits only a state.
 */
public enum Dimension {
    PRESSURE,
    TEMPERATURE,
    MASS_FLOW,
    VOLUME_FLOW,
    LEVEL,
    LEVEL_SHARE,
    SPEED,
    POWER,
    FRACTION,
    STATE,
    NUMBER;

    /** Whether a signal of this dimension fits pin {@code pin}: the same dimension, or either a plain number; a state only a state. */
    public boolean fits(Dimension pin) {
        if (this == STATE || pin == STATE) return this == pin;
        return this == pin || this == NUMBER || pin == NUMBER;
    }

    /** Whether this is a number (anything but a state). */
    public boolean numeric() {
        return this != STATE;
    }
}
