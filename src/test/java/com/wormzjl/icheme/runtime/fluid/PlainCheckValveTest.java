package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A check valve that is no unit boundary (batch 2026-12-25-amine-absorption, {@code CHECK_VALVE_CUT_PLAN.md} section 16) runs as every check valve did before one could part its
 * line, to the bit. The reference is what this class wrote at commit c14eeb0b6, the last before the cut: it names nothing that commit lacks, so it runs there as it stands.
 */
class PlainCheckValveTest {
    private static final Path STORED = Path.of("src/test/resources/check-valve/plain-c14eeb0b6.txt"), WRITTEN = Path.of("build/check-valve/plain.txt");
    private static final int Y = 64;
    private static final double BORE = .1;
    private static final PhysicalFluidTopology.Direction EAST = PhysicalFluidTopology.Direction.EAST, WEST = PhysicalFluidTopology.Direction.WEST;

    private static PhysicalFluidTopology.Position at(int x, int z) {
        return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, Y, z);
    }

    private static void check(EventPathWorld w, int x, int z) {
        long pipe = w.place(x, Y, z, Kind.PIPE, EAST, BORE);
        assertTrue(w.registry.installPipeValve(pipe, EAST, PhysicalFluidTopology.Cutoff.CHECK));
    }

    private static void gas(EventPathWorld w, int x, int z, PhysicalFluidTopology.Direction face, double pascal) {
        w.placeCharged(at(x, z), List.of(new PhysicalFluidTopology.Port(at(x, z), face, PassiveNetwork.PhasePort.BULK)), 1, 1, false,
                new StartingCharge(Map.of("Nitrogen", pascal / (8.314462618 * 298.15)), 298.15));
    }

    /**
     * Gas forward through a valve; gas held back by one; and water from a drum half full through a pump, its check valve and a flow valve into a second drum, with a
     * second pump that pushes against a valve: every vessel's contents after 40 cycles.
     */
    @Test void aPlainValveRunsAsItDidBeforeTheCut() throws IOException {
        var w = new EventPathWorld();
        w.runTo(100);
        for (int z = 0; z <= 10; z += 10) {
            gas(w, 0, z, EAST, z == 0 ? 3e5 : 1e5);
            w.place(1, Y, z, Kind.PIPE, EAST, BORE);
            check(w, 2, z);
            w.place(3, Y, z, Kind.PIPE, EAST, BORE);
            gas(w, 4, z, WEST, z == 0 ? 1e5 : 3e5);
        }
        for (int z = 20; z <= 30; z += 10) {
            var facing = z == 20 ? EAST : WEST;
            for (int x = 0; x <= 8; x += 8) w.placeCharged(at(x, z), List.of(new PhysicalFluidTopology.Port(at(x, z), x == 0 ? EAST : WEST, PassiveNetwork.PhasePort.LIQUID)), 10, 2, false,
                    new StartingCharge(Map.of("Water", 5 * 997 / .018015, "Nitrogen", 5e5 / (8.314462618 * 298.15)), 298.15));
            w.place(1, Y, z, Kind.PIPE, EAST, BORE);
            w.place(2, Y, z, Kind.PUMP, facing, new FlowControl.Pump(.006, 500_000), null, BORE);
            w.place(3, Y, z, Kind.PIPE, EAST, BORE);
            check(w, 4, z);
            w.place(5, Y, z, Kind.PIPE, EAST, BORE);
            w.place(6, Y, z, Kind.VALVE, EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 2, new UUID(16, z), 1), null, BORE);
            w.place(7, Y, z, Kind.PIPE, EAST, BORE);
        }
        w.runTo(4100);
        w.assertKeptUp("plain check valves");
        var lines = new TreeMap<Long, String>();
        for (var island : w.coordinator.snapshots())
            for (var node : w.onWorld(island).graph().reservoirs()) {
                if (node.kind() != PassiveNetwork.NodeKind.RESERVOIR) continue;
                var held = node.inventory();
                var text = new StringBuilder().append(node.id());
                for (int i = 0; i < held.moles().length; i++) if (held.moles()[i] != 0) text.append(' ').append(w.model.components().get(i)).append('=').append(Double.toHexString(held.moles()[i]));
                lines.put(node.id(), text.append(" J=").append(Double.toHexString(held.internalEnergy())).toString());
            }
        assertEquals(8, lines.size());
        String ran = String.join("\n", lines.values()) + "\n";
        if (!Files.exists(STORED)) {
            Files.createDirectories(WRITTEN.getParent());
            Files.writeString(WRITTEN, ran, StandardCharsets.UTF_8);
            fail("No stored result: run this class at c14eeb0b6 and copy its " + WRITTEN.toAbsolutePath() + " to " + STORED);
        }
        assertEquals(Files.readString(STORED, StandardCharsets.UTF_8).replace("\r\n", "\n"), ran);
    }
}
