package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;
import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Two compressors in a row, 0.04 and 0.0226 m3/s, each to three times its suction, on nitrogen from 21.8 bar into 112.2 bar, with a line round the second (batch
 * 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md sections 30, 33 and 35). It runs unless its gas can come back to its suction through lines and valves alone.
 */
class LineRoundAMachineTest {
    private enum Round { CHECK_VALVE, MACHINE, SPILLBACK, COOLER_BEHIND, COOLED_SPILLBACK, SHUT_VALVE, PIPE }

    /** A start-up line with a check valve towards the discharge: the row gives what it gives without the line, running from the start or switched on on standing lines. */
    @Test void aCheckValveTowardsTheDischargeLetsTheMachineRun() {
        assertEquals(.916, new Row(Round.CHECK_VALVE, 0).header(), .001);
        assertEquals(.916, new Row(Round.CHECK_VALVE, 400).header(), .001);
    }

    @Test void aMachineInParallelRunsToo() {
        assertEquals(.917, new Row(Round.MACHINE, 0).header(), .001);
        assertEquals(.917, new Row(Round.MACHINE, 400).header(), .001);
    }

    /**
     * The spillback holds the discharge at 100 bar, so nothing reaches the header. The second machine turns its gas round through a cooler, in the return line or behind the
     * machine ahead of the tee: 1.57 kg/s from the 65.4 bar the first
     * one gives where the lines stood first, 2.34 on a loop that its running machines filled to 100 bar. It stays at one temperature.
     */
    @Test void aSpillbackWithACoolerInItsLoopRunsAtASteadyTemperature() {
        for (var round : List.of(Round.COOLED_SPILLBACK, Round.COOLER_BEHIND)) for (int on : new int[] {0, 400}) {
            var row = new Row(round, on);
            assertEquals(0, row.header(), 1e-6);
            double flow = Math.abs(row.flow(row.back)), warm = row.hottest();
            assertTrue(flow > 1, "round the machine: " + flow);
            row.w.runTo(row.w.ledger.onlineTick() + 1200);
            row.stands();
            assertEquals(warm, row.hottest(), 1, "the hottest fitting");
            assertTrue(warm < 450, "the hottest fitting at " + warm);
        }
    }

    @Test void aLineTheGasCanComeBackByWithNothingToCoolItSwitchesTheMachineOff() {
        for (var round : List.of(Round.SPILLBACK, Round.SHUT_VALVE, Round.PIPE)) {
            var row = new Row(round, 0);
            assertEquals(0, row.header(), 1e-6, round.toString());
            String said = row.w.registry.diagnostic(row.second);
            assertTrue(said != null && said.contains("come back to its own suction") && said.contains("put a cooler in that loop"), round + ": " + said);
        }
    }

    private static final class Row {
        final EventPathWorld w = new EventPathWorld();
        final long second;
        private final long header;
        long back;

        /** The row 1,500 ticks after its machines run; {@code on}: how long the lines stand before they are switched on, 0 for never. */
        Row(Round round, int on) {
            w.runTo(100);
            var gas = new FluidDeviceSpec(1, 320, 21.8e5, FluidDeviceSpec.nitrogen(w.catalog).composition());
            w.place(0, 64, 0, Kind.GENERATOR, EAST, gas, .2);
            w.place(1, 64, 0, Kind.PIPE, EAST, .2);
            w.place(2, 64, 0, Kind.COMPRESSOR, EAST, compressor(on > 0 ? 0 : .04), null, .2);
            w.place(3, 64, 0, Kind.PIPE, EAST, .15);
            second = w.place(4, 64, 0, Kind.COMPRESSOR, EAST, compressor(on > 0 ? 0 : .0226), null, .2);
            w.place(5, 64, 0, Kind.PIPE, EAST, .15);
            if (round == Round.COOLER_BEHIND) cooler(at(6, 0), EAST);
            else for (int x = 6; x < 8; x++) w.place(x, 64, 0, Kind.PIPE, EAST, .15);
            w.place(8, 64, 0, Kind.PIPE, EAST, .15);
            header = w.place(9, 64, 0, Kind.PIPE, EAST, .1);
            w.place(10, 64, 0, Kind.VOID, EAST, new FluidDeviceSpec(1, 298.15, 112.2e5, gas.composition()), .1);
            w.place(3, 64, 1, Kind.PIPE, EAST, .15);
            if (round != Round.COOLER_BEHIND) w.place(5, 64, 1, Kind.PIPE, EAST, .15);
            switch (round) {
                case CHECK_VALVE -> assertTrue(w.registry.installPipeValve(w.place(4, 64, 1, Kind.PIPE, EAST, .15), EAST, PhysicalFluidTopology.Cutoff.CHECK));
                case MACHINE -> w.place(4, 64, 1, Kind.COMPRESSOR, EAST, compressor(.0113), null, .15);
                case SPILLBACK -> w.place(4, 64, 1, Kind.VALVE, WEST, new FlowControl.PressureValve(100e5), null, .15);
                case SHUT_VALVE -> w.place(4, 64, 1, Kind.VALVE, EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 0, new UUID(1, 1), 1), null, .15);
                case PIPE -> w.place(4, 64, 1, Kind.PIPE, EAST, .15);
                case COOLED_SPILLBACK -> {
                    w.place(5, 64, 2, Kind.PIPE, EAST, .15);
                    w.place(5, 64, 3, Kind.PIPE, EAST, .15);
                    cooler(at(4, 3), WEST);
                    w.place(2, 64, 3, Kind.PIPE, EAST, .15);
                    w.place(2, 64, 2, Kind.VALVE, NORTH, new FlowControl.PressureValve(100e5), null, .15);
                    back = w.place(2, 64, 1, Kind.PIPE, EAST, .15);
                }
                case COOLER_BEHIND -> {
                    w.place(8, 64, 1, Kind.PIPE, EAST, .15);
                    for (int x = 8; x > 5; x--) w.place(x, 64, 2, Kind.PIPE, EAST, .15);
                    w.place(5, 64, 2, Kind.VALVE, WEST, new FlowControl.PressureValve(100e5), null, .15);
                    back = w.place(4, 64, 2, Kind.PIPE, EAST, .15);
                    w.place(3, 64, 2, Kind.PIPE, EAST, .15);
                }
            }
            if (on > 0) {
                w.runTo(100 + on);
                switchOn(2, .04);
                switchOn(4, .0226);
            }
            w.runTo(100 + on + 1500);
            stands();
        }

        /** An air cooler of two cells that holds 320 K, its inlet at {@code in}, its outlet one cell on towards {@code way}. */
        private void cooler(PhysicalFluidTopology.Position in, PhysicalFluidTopology.Direction way) {
            var definition = HeatSides.of(EquipmentShape.unit(EquipmentShape.Kind.AIR_COOLER, 3, 6, EquipmentShape.Heading.SOUTH, 4)).getFirst();
            var heat = new HeatUnit(HeatSides.Unit.AIR_COOLER, HeatSides.Side.PROCESS, definition.area(), 0).withFans(2).withControl(new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 320, 0, 1));
            boolean east = way == EAST;
            long id = w.ledger.nextIdentity();
            var side = PhysicalFluidTopology.Device.builder(id, in, Kind.HEAT_SIDE, NORTH, definition.passage(), new FlowControl.Passive()).ports(List.of(
                    port(in, east ? WEST : EAST, PhysicalFluidTopology.ConnectionRole.INLET),
                    port(at(in.x() + (east ? 1 : -1), in.z()), way, PhysicalFluidTopology.ConnectionRole.OUTLET))).heat(heat).build();
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(side, FluidDeviceSpec.nitrogen(w.catalog), 0))), id + 1, null);
        }

        private static PhysicalFluidTopology.Position at(int x, int z) {
            return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, 64, z);
        }

        private static PhysicalFluidTopology.Port port(PhysicalFluidTopology.Position cell, PhysicalFluidTopology.Direction face, PhysicalFluidTopology.ConnectionRole role) {
            return new PhysicalFluidTopology.Port(cell, face, PassiveNetwork.PhasePort.BULK, role);
        }

        private static FlowControl.Compressor compressor(double displacement) {
            return new FlowControl.Compressor(displacement, 3, true, 0, 0, 0);
        }

        private void switchOn(int x, double displacement) {
            var was = w.registry.at(new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, 64, 0)).orElseThrow();
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(was.device().id(), new WorldTopologyLedger.Registration(was.device().withControl(compressor(displacement)), was.spec(),
                    was.revision() + 1))), w.ledger.nextIdentity(), null);
        }

        void stands() {
            assertTrue(w.held.isEmpty(), () -> "no held network: " + w.held.getFirst());
        }

        double header() {
            return flow(header);
        }

        double flow(long pipe) {
            return w.registry.pipeReading(pipe).massFlow();
        }

        /** The temperature of the hottest fitting, K. */
        double hottest() {
            return w.coordinator.snapshots().stream().flatMap(s -> s.graph().reservoirs().stream()).filter(n -> n.junction() && !n.inventory().placeholder()).mapToDouble(n -> n.state().temperature()).max().orElseThrow();
        }
    }
}
