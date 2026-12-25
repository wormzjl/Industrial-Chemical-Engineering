package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.math.DeterministicMath;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/**
 * Murphree vapour efficiencies of some components on every tray of a column (plan D6 of batch 2026-12-25-amine-absorption):
 * the share of the way from the vapour that enters a tray to its equilibrium with the tray's liquid that the vapour goes.
 * {@code trays} holds one list a tray from the top, with one value of 0 to 1 a component of {@code componentIds}. Every other
 * component leaves a tray at equilibrium.
 *
 * <p>They are inputs of a solve: who asks for them takes them from a state worked out before.</p>
 */
public record V3TrayEfficiencies(List<String> componentIds, List<List<Double>> trays) {
    public V3TrayEfficiencies {
        componentIds = List.copyOf(Objects.requireNonNull(componentIds, "componentIds"));
        trays = Objects.requireNonNull(trays, "trays").stream().map(List::copyOf).toList();
        if (componentIds.isEmpty() || new HashSet<>(componentIds).size() != componentIds.size()) {
            throw new IllegalArgumentException("V3 tray efficiencies name each component once, and at least one");
        }
        for (List<Double> tray : trays) {
            if (tray.size() != componentIds.size()) throw new IllegalArgumentException("V3 tray efficiencies need one value a component on every tray");
            for (double value : tray) if (!(value >= 0.0 && value <= 1.0)) throw new IllegalArgumentException("V3 tray efficiencies must be within 0 and 1");
        }
    }

    /** From one row a tray, one value a component. */
    public static V3TrayEfficiencies of(List<String> componentIds, double[][] trays) {
        return new V3TrayEfficiencies(componentIds, Arrays.stream(trays).map(tray -> Arrays.stream(tray).boxed().toList()).toList());
    }

    /** One value for each component on all of {@code count} trays. */
    public static V3TrayEfficiencies uniform(List<String> componentIds, int count, double... values) {
        double[][] trays = new double[count][];
        Arrays.fill(trays, values);
        return of(componentIds, trays);
    }

    /** The efficiency on a tray, 1 the top one, of the component at {@code index} of {@link #componentIds}. */
    public double at(int tray, int index) {
        return trays.get(tray - 1).get(index);
    }

    /** These on a column of {@code count} trays: each takes the tray at its own height. */
    V3TrayEfficiencies onTrays(int count) {
        if (count == trays.size() || trays.isEmpty()) return this;
        List<List<Double>> scaled = new ArrayList<>(count);
        for (int tray = 1; tray <= count; tray++) {
            scaled.add(trays.get(Math.clamp((int) Math.round(trays.size() * tray / (double) count), 1, trays.size()) - 1));
        }
        return new V3TrayEfficiencies(componentIds, scaled);
    }

    /** These at {@code share} of their way down from equilibrium trays, by the logarithm: 0 is an efficiency of 1 everywhere, 1 is these. */
    V3TrayEfficiencies fromEquilibrium(double share) {
        if (share == 1.0) return this;
        return new V3TrayEfficiencies(componentIds, trays.stream().map(tray -> tray.stream()
                .map(value -> DeterministicMath.exp(share * DeterministicMath.log(Math.max(value, 1.0e-3)))).toList()).toList());
    }

    /** The mean over the trays of the component at {@code index}. */
    double mean(int index) {
        return trays.stream().mapToDouble(tray -> tray.get(index)).average().orElse(1.0);
    }
}
