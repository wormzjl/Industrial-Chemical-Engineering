package com.wormzjl.icheme.runtime.fluid;

/**
 * A vessel's contents and geometry as its device view shows them, for a level loop. {@code boot}: the loop's sensor stands on the
 * vessel's boot, so it counts the water from the boot's floor ({@code Sensor.read}); else all the liquid from the body's. No
 * state: a vessel that holds nothing, whose sensor reads 0.
 */
public record LevelRead(@org.jetbrains.annotations.Nullable FluidView.State state, com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry) {
    /** The volume the sensor counts, m³; {@code dense}: {@link DenseReadings#weight}. */
    public double volume(boolean boot, double dense) {
        return state == null ? 0 : boot ? DenseReadings.waterVolume(state) : DenseReadings.levelVolume(state, dense);
    }

    /** The mass that fills {@link #volume}, kg. */
    public double mass(boolean boot, double dense, double[] weights) {
        return state == null ? 0 : boot ? DenseReadings.waterMass(state, weights) : DenseReadings.levelMass(state, dense, weights);
    }

    /** The volume at which the sensor reads {@code height}, m. */
    public double volumeAt(boolean boot, double height) {
        return geometry.volumeAt(boot ? height - geometry.bootDepth() : height);
    }
}
