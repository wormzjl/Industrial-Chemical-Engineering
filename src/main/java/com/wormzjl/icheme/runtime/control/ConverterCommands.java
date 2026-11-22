package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.fluid.ConverterUnit;
import com.wormzjl.icheme.runtime.fluid.Converters;
import java.util.List;
import java.util.Objects;

/** An ordered DCS converter edit: one mode press or a complete Apply form. */
public final class ConverterCommands {
    private ConverterCommands() {}

    public enum Action {
        SET_MODE, APPLY, APPLY_BALANCE
    }

    /**
     * Apply carries the rate in L per process second, a deadband fraction when shown, then four threshold
     * fractions in {@link ConverterUnit#ICHEME_HIGH} order. A negative threshold clears it.
     */
    public record Command(long host, Action action, ConverterUnit.Mode mode, List<Double> values) {
        public Command {
            Objects.requireNonNull(action, "action");
            values = List.copyOf(values);
            if (action == Action.SET_MODE) Objects.requireNonNull(mode, "mode");
            if (values.size() != count(action) || values.stream().anyMatch(v -> !Double.isFinite(v)))
                throw new IllegalArgumentException("Invalid converter settings");
        }

        public static int count(Action action) {
            return switch (action) {
                case SET_MODE -> 0;
                case APPLY -> 1 + ConverterUnit.THRESHOLDS;
                case APPLY_BALANCE -> 2 + ConverterUnit.THRESHOLDS;
            };
        }

        /** Changes only the controls this request carried, based on the preceding command's result. */
        public Converters.Settings settings(Converters.Settings before) {
            if (action == Action.SET_MODE)
                return new Converters.Settings(mode, before.rate(), before.deadband(), before.thresholds());
            int offset = action == Action.APPLY_BALANCE ? 2 : 1;
            var thresholds = new double[ConverterUnit.THRESHOLDS];
            for (int i = 0; i < thresholds.length; i++) thresholds[i] = values.get(offset + i);
            return new Converters.Settings(before.mode(), values.getFirst(),
                    action == Action.APPLY_BALANCE ? values.get(1) : before.deadband(), thresholds);
        }
    }
}
