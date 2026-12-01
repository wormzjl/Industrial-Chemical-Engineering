package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.science.fluid.network.FlowControl;

import java.util.Objects;

/**
 * What a controller writes to a handle at a cadence (batch 2026-12-01-control-system): a valve's law, a value (a heat
 * outlet's temperature, a still's firing or reflux ratio), a diverter's outlet, or a column's feed rate.
 */
sealed interface HandleWrite {
    /** A control valve's law, the slice's input in place of the valve's own. */
    record Valve(FlowControl.ControlValve law) implements HandleWrite {
        public Valve {
            Objects.requireNonNull(law);
        }
    }

    /** A value: a heat outlet's temperature (K), a still's firing (0 to 1) or reflux ratio (+Infinity closed). */
    record Value(double value) implements HandleWrite {}

    /** A diverter valve's outlet: 0 straight, 1 the first side. */
    record Outlet(int outlet) implements HandleWrite {}

    /** Column unit {@code unit}'s feed rate, mol/s. */
    record Feed(long unit, double molPerSecond) implements HandleWrite {}
}
