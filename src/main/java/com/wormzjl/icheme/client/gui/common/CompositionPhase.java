package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.science.plant.column.OperationView.FluidPhase;
import java.util.Locale;

/** The phase identity shown by composition cards and exports. */
public enum CompositionPhase {
    VAPOR, ORGANIC, AQUEOUS, DENSE;

    public static CompositionPhase from(FluidPhase phase) {
        return switch (phase) {
            case VAPOR -> VAPOR;
            case ORGANIC -> ORGANIC;
            case AQUEOUS -> AQUEOUS;
        };
    }

    public String nameKey() {
        return "assembly.operation.composition.phase." + suffix();
    }

    String suffix() {
        return name().toLowerCase(Locale.ROOT);
    }
}
