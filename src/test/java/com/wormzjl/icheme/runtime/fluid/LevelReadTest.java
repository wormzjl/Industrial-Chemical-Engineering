package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * What a level loop counts is what its sensor reads (batch 2026-12-23-test-world-hydroprocessing): all the liquid in a drum's body, or
 * the water in its boot. At a sensor's own reading the volume it counts and the volume at that height are one.
 */
class LevelReadTest {
    private static final VesselGeometry DRUM = VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM, 2, 4, 1, 1);
    private static final double[] WEIGHTS = {.2, .018};

    /** A drum with {@code oil} and {@code water}, m³, at 800 and 1000 kg/m³, the rest gas of 2 kg. */
    private static FluidView.State state(double oil, double water) {
        return new FluidView.State(40e5, 318, DRUM.capacity(), oil * 800 + water * 1000 + 2, new double[] {oil, water, DRUM.capacity() - oil - water},
                new double[][] {{oil * 800 / .2, 0}, {0, water * 1000 / .018}, {10, 0}}, SolidInventory.EMPTY, DRUM.capacity());
    }

    private static double reading(FluidView.State state, String mount) {
        var view = new FluidView(1, 0, 100, 100, "READY", state, 0, List.of(), null, 5, List.of(), null)
                .withTank(new FluidView.Tank(DRUM.height(), false, 0, 0, DRUM.capacity(), 40e5, 40e5, DRUM, null, List.of()));
        var reading = Sensor.read(new Sensor.Installed(new Instrument.Key(1, mount), new UUID(1, 1), 1, Sensor.Kind.LEVEL), view, null);
        assertEquals(Instrument.Availability.AVAILABLE, reading.availability());
        return reading.value();
    }

    @Test
    void theVolumeAtASensorsReadingIsTheVolumeItCounts() {
        for (double water : new double[] {.02, .1, .3, 1.5}) {
            var state = state(2, water);
            var level = new LevelRead(state, DRUM);
            assertEquals(water, level.volume(true, Double.NaN), 1e-12);
            assertEquals(water, level.volumeAt(true, reading(state, "level_boot")), 1e-9, "the boot's " + water);
            assertEquals(2 + water, level.volume(false, Double.NaN), 1e-12);
            assertEquals(2 + water, level.volumeAt(false, reading(state, "level_body")), 1e-9, "the body's " + water);
            assertEquals(water * 1000, level.mass(true, Double.NaN, WEIGHTS), 1e-9);
            assertEquals(1600 + water * 1000, level.mass(false, Double.NaN, WEIGHTS), 1e-9);
        }
        assertEquals(0, new LevelRead(state(2, 0), DRUM).volume(true, Double.NaN));
        assertEquals(0, reading(state(2, 0), "level_boot"));
    }

    /** A drum that has never held anything reads 0 and counts 0: its loop fills it, or takes nothing from it, instead of having no answer (batch 2026-12-23-test-world-hydroprocessing, fault 93). */
    @Test
    void anEmptyDrumCountsWhatItsSensorReads() {
        var level = new LevelRead(null, DRUM);
        for (var mount : List.of("level_body", "level_boot")) {
            boolean boot = mount.equals("level_boot");
            assertEquals(0, reading(null, mount), 0, mount);
            assertEquals(0, level.volume(boot, Double.NaN), 0, mount);
            assertEquals(0, level.mass(boot, Double.NaN, WEIGHTS), 0, mount);
            assertEquals(new LevelRead(state(2, .1), DRUM).volumeAt(boot, .4), level.volumeAt(boot, .4), 0, mount);
        }
    }
}
