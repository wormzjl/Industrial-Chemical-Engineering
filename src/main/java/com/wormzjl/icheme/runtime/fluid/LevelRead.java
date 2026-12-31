package com.wormzjl.icheme.runtime.fluid;

/**
 * A vessel's contents and geometry as its device view shows them, for a level loop. {@code boot}: the loop's sensor stands on the
 * vessel's boot, so it counts the water from the boot's floor ({@code Sensor.read}); else all the liquid from the body's. No
 * state: a vessel that holds nothing, whose sensor reads 0.
 *
 * <p>{@code overWater}: the loop's actuator stands on the vessel's oil outlet, which takes water only over its weir. Water that came out of a full
 * boot and lies under the weir is then no liquid the loop can move, and it is not counted: the loop would hold the outlet open for it, and with
 * the oil gone the gas would leave there (batch 2026-12-31-hold-17039, WORK_LIMIT_17036_REVIEW.md: 1.4 m3 of water in a separator's body emptied
 * its hydrogen loop from 130 to 64 bar). While the boot holds its water nothing changes.</p>
 */
public record LevelRead(@org.jetbrains.annotations.Nullable FluidView.State state, com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry, boolean overWater) {
    public LevelRead(@org.jetbrains.annotations.Nullable FluidView.State state, com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry) {
        this(state, geometry, false);
    }

    /** The water in the body that the oil outlet cannot take, m³. */
    private double stranded() {
        if (!overWater || state == null || !geometry.boot()) return 0;
        return Math.max(0, Math.min(DenseReadings.waterVolume(state), geometry.weirVolume()) - geometry.bootCapacity());
    }

    /** The volume the loop counts, m³: the sensor's, less what its outlet cannot take ({@code overWater}); {@code dense}: {@link DenseReadings#weight}. */
    public double volume(boolean boot, double dense) {
        return state == null ? 0 : boot ? DenseReadings.waterVolume(state) : DenseReadings.levelVolume(state, dense) - stranded();
    }

    /** The mass that fills {@link #volume}, kg. */
    public double mass(boolean boot, double dense, double[] weights) {
        if (state == null) return 0;
        if (boot) return DenseReadings.waterMass(state, weights);
        double stranded = stranded(), all = DenseReadings.levelMass(state, dense, weights);
        return stranded > 0 ? Math.max(0, all - stranded * DenseReadings.waterMass(state, weights) / DenseReadings.waterVolume(state)) : all;
    }

    /** The volume at which the sensor reads {@code height}, m. */
    public double volumeAt(boolean boot, double height) {
        return geometry.volumeAt(boot ? height - geometry.bootDepth() : height);
    }

    /** Whether vessel {@code vessel} of {@code graph} feeds a node of {@code ends} through its oil outlet: on from there by its lines, never back through a valve or a pump, and through no other vessel. */
    static boolean overWater(com.wormzjl.icheme.science.fluid.network.PassiveNetwork graph, long vessel, java.util.Set<Long> ends) {
        var nodes = graph.reservoirs();
        var seen = new java.util.BitSet();
        var next = new java.util.ArrayDeque<Integer>();
        for (var pipe : graph.pipes()) {
            if (nodes.get(pipe.first()).id() == vessel && pipe.firstPort() == com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort.BOOT_HC) next.add(pipe.second());
            if (nodes.get(pipe.second()).id() == vessel && pipe.secondPort() == com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort.BOOT_HC) next.add(pipe.first());
        }
        while (!next.isEmpty()) {
            int at = next.remove();
            if (seen.get(at)) continue;
            seen.set(at);
            if (ends.contains(nodes.get(at).id())) return true;
            if (!nodes.get(at).junction()) continue;
            for (var pipe : graph.pipes()) {
                if (pipe.first() == at) next.add(pipe.second());
                if (pipe.second() == at && pipe.control() instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.Passive) next.add(pipe.first());
            }
        }
        return false;
    }
}
