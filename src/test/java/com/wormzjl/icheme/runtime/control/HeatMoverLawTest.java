package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Signal;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The laws of a heat side's and an in-line mover's handles (batch 2026-12-01-control-system, brief 9 step 4): which handle a
 * loop's sensor means, the mover's flow law on its own pipe, the targets a heat side's own law takes, and the refusals.
 */
class HeatMoverLawTest {
    private static final long HOST = ControlOutputsTest.HOST;
    private static final UUID BOX = new UUID(0, 9);

    private static ControlOutput.Kind resolve(Sensor.Unit unit, ControlInput sensor, com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Device device) {
        var output = ControlOutputs.resolve(ControlOutputsTest.settings(unit, ControlSettings.Action.OUTLET), sensor, device, 0);
        return output == null ? null : output.kind();
    }

    private static ControlInput duty(long source) {
        return ControlInput.builtIn(40, source, "tube_duty", Sensor.Kind.POWER, BuiltInInputs.HEAT_DUTY);
    }

    @Test
    void aHeatSidesOwnOutletAndDutyGiveItsHandlesWhereItHasAnActuator() {
        var outlet = ControlOutputsTest.input(Sensor.Kind.TEMPERATURE, HOST, "HEAT:TUBE_OUTLET");
        assertEquals(ControlOutput.Kind.HEAT_OUTLET, resolve(Sensor.Unit.KELVIN, outlet, ControlOutputsTest.FITTED), "the fitted side's outlet");
        assertEquals(ControlOutput.Kind.HEAT_OUTLET, resolve(Sensor.Unit.KELVIN, outlet, ControlOutputsTest.KETTLE_TUBES));
        assertEquals(ControlOutput.Kind.HEAT_DUTY, resolve(Sensor.Unit.WATT, duty(HOST), ControlOutputsTest.FITTED), "its own duty");
        assertEquals(ControlOutput.Kind.HEAT_DUTY, resolve(Sensor.Unit.WATT, duty(HOST), ControlOutputsTest.AIR_COOLER));
        assertNull(resolve(Sensor.Unit.WATT, duty(HOST + 1), ControlOutputsTest.FITTED), "another side's duty");
        assertNull(resolve(Sensor.Unit.WATT, ControlInput.builtIn(40, HOST, "shaft_power", Sensor.Kind.POWER, "POWER:SHAFT"), ControlOutputsTest.FITTED),
                "a power that is not its duty");
        assertNull(resolve(Sensor.Unit.KELVIN, outlet, ControlOutputsTest.EXCHANGER), "an exchanger side with no bypass");
        assertNull(resolve(Sensor.Unit.WATT, duty(HOST), ControlOutputsTest.FITTED_SHELL), "the side the bypass is not on");
        assertTrue(ControlOutputs.noBypass(ControlOutputsTest.EXCHANGER));
        assertTrue(ControlOutputs.noBypass(ControlOutputsTest.FITTED_SHELL));
        assertFalse(ControlOutputs.noBypass(ControlOutputsTest.FITTED));
        assertFalse(ControlOutputs.noBypass(ControlOutputsTest.AIR_COOLER), "an air cooler has its fans");
        assertTrue(ControlOutputs.ownDuty(duty(HOST), HOST));
        assertFalse(ControlOutputs.ownDuty(duty(HOST), HOST + 1));
    }

    @Test
    void anInLineMoverHoldsAFlowOrALevelByItsSetFlow() {
        var flow = ControlOutputsTest.input(Sensor.Kind.FLOW, 40, "MOVER:OUTLET");
        var level = ControlOutputsTest.input(Sensor.Kind.LEVEL, 40, "LEVEL");
        assertEquals(ControlOutput.Kind.MOVER_FLOW, resolve(Sensor.Unit.KILOGRAM_PER_SECOND, flow, ControlOutputsTest.PUMP));
        assertEquals(ControlOutput.Kind.MOVER_FLOW, resolve(Sensor.Unit.METRE, level, ControlOutputsTest.PUMP), "a level pump holds a flow");
        assertEquals(ControlOutput.Kind.MOVER_FLOW, resolve(Sensor.Unit.CUBIC_METRE_PER_SECOND, flow, ControlOutputsTest.COMPRESSOR));
        assertNull(resolve(Sensor.Unit.ABSOLUTE_PASCAL, ControlOutputsTest.input(Sensor.Kind.PRESSURE, 40, "MOVER:INLET"), ControlOutputsTest.PUMP),
                "a pressure: the search law in a program, SELECT A MEASUREMENT in the simple form");
    }

    /** Expected (brief 9, 5.3): goal 4.0 kg/s, reading 5.0 kg/s, the pump at 0.0060 m3/s: its set flow 0.0048 m3/s. */
    @Test
    void theMoversFlowLawCorrectsItsOwnFlowForTheSeriesLine() {
        var held = HoldLaws.driveFlow(5, 5, 4, Sensor.Unit.KILOGRAM_PER_SECOND, .0060, 1000);
        assertEquals(.0048, held.out().value(), 1e-15);
        assertEquals(Dimension.VOLUME_FLOW, held.out().dimension());
        assertEquals(.004, HoldLaws.driveFlow(0, 0, 4, Sensor.Unit.KILOGRAM_PER_SECOND, 0, 1000).out().value(), 1e-15,
                "nothing flowing: a mass goal over the pipe's density");
        assertEquals("REVERSE FLOW", HoldLaws.driveFlow(-1, -1, 4, Sensor.Unit.KILOGRAM_PER_SECOND, .006, 1000).status());
        assertEquals(ProgramRun.NO_SIGNAL, HoldLaws.driveFlow(0, 0, 4, Sensor.Unit.KILOGRAM_PER_SECOND, 0, Double.NaN).status(),
                "nothing flowing and no density");
    }

    /**
     * The mover's level law is the valve's balance with the mover's pipe as the actuator (HoldLaws.level, one function: its booked
     * volume is any non-passive pipe of the device, IslandCoordinator.transported): the same balance gives the same answer.
     */
    @Test
    void theMoversLevelLawIsTheValvesBalance() {
        // A vessel 0.5 m3 below its target, filled by the pump at 0.004 m3/s and drawn at 0.006: the valve's answer on that balance.
        double filling = InventoryControl.target(4.5, 5, .004, 4.52, 5, 5, false);
        assertTrue(filling > .004, "below its target and falling, a filling pump runs faster: " + filling);
        double emptying = InventoryControl.target(4.5, 5, .004, 4.52, 5, 5, true);
        assertTrue(emptying < .004, "below its target, an emptying pump runs slower: " + emptying);
    }

    @Test
    void aDutyAndAnOutletHoldTheirTargetAndNoHoldActsOnAnEffortOrARun() {
        var block = new Block.Hold("hold", Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Block.Hold.Action.AUTO, Dimension.POWER);
        var dutyLaw = new HoldLaws(null, null, BOX, ControlOutputsTest.settings(Sensor.Unit.WATT, ControlSettings.Action.OUTLET), duty(HOST), null,
                ControlOutput.of(HOST, ControlOutput.Kind.HEAT_DUTY), 0);
        var held = dutyLaw.hold(block, Signal.of(3e5, Dimension.POWER), Signal.of(2e5, Dimension.POWER), new double[0]);
        assertEquals(2e5, held.out().value(), "the side's own law solves its effort for the duty");
        assertEquals(Dimension.POWER, held.out().dimension());
        for (var kind : new ControlOutput.Kind[] {ControlOutput.Kind.HEAT_EFFORT, ControlOutput.Kind.MOVER_RUN}) {
            var laws = new HoldLaws(null, null, BOX, ControlOutputsTest.settings(Sensor.Unit.WATT, ControlSettings.Action.OUTLET), duty(HOST), null,
                    ControlOutput.of(HOST, kind), 0);
            assertThrows(IllegalStateException.class, () -> laws.hold(block, Signal.of(1, Dimension.POWER), Signal.of(1, Dimension.POWER), new double[0]), kind.name());
        }
    }

    /**
     * A mover's record at a dispatch is its registration with the order over it, nothing kept between dispatches (the parent's
     * review of brief 9): the kept graph's record is no input, so with the order gone every dispatch of the same kept graph gives
     * the own record, and a dispatch the coordinator does not keep (a refused submit, a refused candidate) loses nothing.
     */
    @Test
    void anOrderThatWentGivesTheOwnRecordAtEveryDispatchOfTheSameKeptGraph() {
        var own = new com.wormzjl.icheme.science.fluid.network.FlowControl.Pump(.006, 5e5);
        var order = new com.wormzjl.icheme.runtime.fluid.MoverOrder(null, .004);
        assertEquals(new com.wormzjl.icheme.science.fluid.network.FlowControl.Pump(.004, 5e5, true), ControlPlans.moverStands(own, order), "in force");
        assertEquals(own, ControlPlans.moverStands(own, null), "the order gone: the first dispatch, its result dropped");
        assertEquals(own, ControlPlans.moverStands(own, null), "the second dispatch on the same kept graph");
    }

    @Test
    void aSetFlowIsClampedToThePagesRangeAndAFlowThatIsNotANumberIsRefused() {
        var write = ControlLaw.write(ControlOutput.of(HOST, ControlOutput.Kind.MOVER_FLOW), 40, Dimension.VOLUME_FLOW, null, BOX, 0, 0);
        assertEquals(com.wormzjl.icheme.science.fluid.network.FlowControl.Mover.MAXIMUM_VOLUME_FLOW, ((HandleWrite.Value) write.write()).value());
        assertEquals(0, ((HandleWrite.Value) ControlLaw.write(ControlOutput.of(HOST, ControlOutput.Kind.MOVER_FLOW), -2, Dimension.VOLUME_FLOW, null, BOX, 0, 0)
                .write()).value());
        assertThrows(IllegalArgumentException.class,
                () -> ControlLaw.write(ControlOutput.of(HOST, ControlOutput.Kind.MOVER_FLOW), Double.NaN, Dimension.VOLUME_FLOW, null, BOX, 0, 0));
        assertEquals(1, ((HandleWrite.Value) ControlLaw.write(ControlOutput.of(HOST, ControlOutput.Kind.MOVER_RUN), 3, Dimension.STATE, null, BOX, 0, 0)
                .write()).value(), "a run is on (1) or off (0)");
    }
}
