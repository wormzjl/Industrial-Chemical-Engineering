package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.runtime.fluid.FluidView;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** One composition card and the physical connection it follows when it represents a stream. */
record OverviewSample(String key, String nozzle, String label, boolean inventory, boolean sampled, @Nullable FluidView.Port port) {
    static @Nullable OverviewSample find(List<OverviewSample> samples, @Nullable String key) {
        for (var sample : samples) if (sample.key().equals(key)) return sample;
        return null;
    }
}
