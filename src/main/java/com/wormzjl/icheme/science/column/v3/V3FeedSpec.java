package com.wormzjl.icheme.science.column.v3;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * One process feed: its flows on the public axis, its temperature and the stage it enters, {@code stageCount + 1} for the
 * sump. It enters at that stage's pressure, so its state is the flash there. A request's first feed is a set of fields of
 * {@link V3ColumnInput}; a column with more feeds lists the others as these.
 *
 * <p>Live steam into a column whose liquid is water is such a feed, of water vapour at the sump. {@link V3SteamFeedSpec}
 * is water beside a hydrocarbon axis.</p>
 */
public record V3FeedSpec(int stageNumber, double temperatureKelvin, List<Double> componentMolarFlowsMolPerSecond) {
    public V3FeedSpec {
        componentMolarFlowsMolPerSecond = List.copyOf(Objects.requireNonNull(componentMolarFlowsMolPerSecond, "componentMolarFlowsMolPerSecond"));
        double total = 0.0;
        for (double flow : componentMolarFlowsMolPerSecond) {
            if (!Double.isFinite(flow) || flow < 0.0) throw new IllegalArgumentException("V3 component feed flows must be finite and nonnegative");
            total += flow;
        }
        if (stageNumber < 1 || !Double.isFinite(temperatureKelvin) || temperatureKelvin <= 0.0 || !Double.isFinite(total) || total <= 0.0) {
            throw new IllegalArgumentException("V3 process feeds require a positive stage, temperature and total flow");
        }
    }

    public V3FeedSpec(int stageNumber, double temperatureKelvin, double[] componentMolarFlowsMolPerSecond) {
        this(stageNumber, temperatureKelvin, Arrays.stream(componentMolarFlowsMolPerSecond).boxed().toList());
    }

    double[] flows() {
        return componentMolarFlowsMolPerSecond.stream().mapToDouble(Double::doubleValue).toArray();
    }

    double totalMolPerSecond() {
        double total = 0.0;
        for (double flow : componentMolarFlowsMolPerSecond) total += flow;
        return total;
    }

    V3FeedSpec atStage(int stage) {
        return stage == stageNumber ? this : new V3FeedSpec(stage, temperatureKelvin, componentMolarFlowsMolPerSecond);
    }
}
