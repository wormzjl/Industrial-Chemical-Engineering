package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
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

    /**
     * A loop on the oil outlet does not count the water that came out of a full boot and lies under the outlet's weir (batch 2026-12-31-hold-17039); while the
     * boot holds its water, and over the weir, it counts what the sensor reads.
     */
    @Test
    void aLoopOnTheOilOutletLeavesOutTheWaterUnderTheWeir() {
        double boot = DRUM.bootCapacity(), weir = DRUM.weirVolume();
        for (double[] c : new double[][] {{.5 * boot, 0}, {boot, 0}, {boot + .4, .4}, {weir, weir - boot}, {weir + 1, weir - boot}}) {
            var state = state(.7, c[0]);
            var oil = new LevelRead(state, DRUM, true);
            assertEquals(.7 + c[0] - c[1], oil.volume(false, Double.NaN), 1e-12, "water " + c[0]);
            assertEquals(560 + 1000 * (c[0] - c[1]), oil.mass(false, Double.NaN, WEIGHTS), 1e-9, "water " + c[0]);
            assertEquals(c[0], oil.volume(true, Double.NaN), 1e-12, "the boot's own loop");
            assertEquals(.7 + c[0], new LevelRead(state, DRUM).volume(false, Double.NaN), 1e-12, "a loop elsewhere");
        }
        assertEquals(0, new LevelRead(null, DRUM, true).volume(false, Double.NaN));
    }

    /** Which loops those are: the oil outlet's line leads to the actuator; the water drain's does not, though both lines meet behind their valves. */
    @Test
    void theOilOutletIsTracedToTheActuator() {
        var model = com.wormzjl.icheme.fluid.support.FluidTestSupport.networkModel();
        var n = new double[model.componentCount()];
        n[model.components().indexOf("Nitrogen")] = 100;
        var gas = model.flashTP(300, 2e5, n, () -> {});
        var nodes = new java.util.ArrayList<PassiveNetwork.Reservoir>();
        nodes.add(new PassiveNetwork.Reservoir(1, 0, gas));
        for (int id = 2; id <= 6; id++) nodes.add(new PassiveNetwork.Reservoir(id, 0, gas, PassiveNetwork.NodeKind.JUNCTION));
        nodes.add(new PassiveNetwork.Reservoir(7, 0, gas, PassiveNetwork.NodeKind.VOID));
        var run = new PipeResistance.Geometry(5, .05, .000045, 0);
        var valve = new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 1, new UUID(5, 1), 1);
        var graph = new PassiveNetwork(nodes, List.of(
                new PassiveNetwork.Pipe(10, 0, 1, run).withPorts(PassiveNetwork.PhasePort.BOOT_HC, PassiveNetwork.PhasePort.BULK), new PassiveNetwork.Pipe(11, 1, 2, run),
                new PassiveNetwork.Pipe(12, 2, 5, run, valve),
                new PassiveNetwork.Pipe(13, 0, 3, run).withPorts(PassiveNetwork.PhasePort.BOOT_WATER, PassiveNetwork.PhasePort.BULK), new PassiveNetwork.Pipe(14, 3, 4, run),
                new PassiveNetwork.Pipe(15, 4, 5, run, valve), new PassiveNetwork.Pipe(16, 5, 6, run)));
        assertEquals(true, LevelRead.overWater(graph, 1, java.util.Set.of(3L)), "the oil valve");
        assertEquals(false, LevelRead.overWater(graph, 1, java.util.Set.of(5L)), "the water valve");
        assertEquals(false, LevelRead.overWater(graph, 9, java.util.Set.of(3L)), "another vessel");
    }
}
