package com.wormzjl.icheme.science.control;

import java.util.Objects;

/**
 * A value on a wire: the number, its dimension and its quality (CONTROL_SYSTEM_PLAN.md section 4). A bad signal (no cable,
 * no reading, a division by zero, a value that is not finite) carries 0 and passes through the blocks as bad; a handle
 * written bad takes its fail action.
 */
public record Signal(double value, Dimension dimension, boolean good) {
    public Signal {
        Objects.requireNonNull(dimension);
        if (!good || !Double.isFinite(value)) {
            value = 0;
            good = false;
        }
    }

    /** A good signal of {@code value}; bad where the value is not finite. */
    public static Signal of(double value, Dimension dimension) {
        return new Signal(value, dimension, true);
    }

    /** A bad signal of {@code dimension}, value 0. */
    public static Signal bad(Dimension dimension) {
        return new Signal(0, dimension, false);
    }

    /** A good state: 1 on, 0 off. */
    public static Signal state(boolean on) {
        return new Signal(on ? 1 : 0, Dimension.STATE, true);
    }

    /** Whether it is good and not 0: a state that is on. */
    public boolean on() {
        return good && value != 0;
    }
}
