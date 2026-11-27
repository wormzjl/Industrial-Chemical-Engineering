package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.world.level.block.VesselPorts;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.*;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A built desalter is a vessel of the fluid network (batch 2026-11-16-solute-reaction-system, WP6 P1): it registers its
 * node and the ports its nozzles declare, the top oil outlet drawing the oil layer, the head's low brine outlet the
 * water layer, and (batch 2026-11-24-test-world-desalter, D7) the crude and the wash water inlets the bulk, and a pipe joins
 * it only on each nozzle's own face.
 */
class DesalterReservoirTest {
    private static final EquipmentShape DESALTER = EquipmentShape.unit(EquipmentShape.Kind.DESALTER, 3.5, 16, EquipmentShape.Heading.NORTH, 0);

    private static PhysicalFluidTopology.Position at(int x, int y, int z) {
        return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, y, z);
    }

    @Test
    void aBuiltDesalterRegistersItsFourPortsAndEachPipeJoinsOnlyAtItsNozzle() {
        var ports = VesselPorts.of(DESALTER, BlockPos.ZERO, p -> at(p.getX(), p.getY(), p.getZ()));
        var byPhase = new EnumMap<PassiveNetwork.PhasePort, PhysicalFluidTopology.Port>(PassiveNetwork.PhasePort.class);
        var inlets = new java.util.ArrayList<PhysicalFluidTopology.Port>();
        for (var port : ports)
            if (port.port() == PassiveNetwork.PhasePort.BULK) inlets.add(port);
            else assertNull(byPhase.put(port.port(), port), "one outlet of each class: " + ports);
        assertEquals(Set.of(PassiveNetwork.PhasePort.BOOT_HC, PassiveNetwork.PhasePort.BOOT_WATER), byPhase.keySet(), "the oil and brine ports");
        assertEquals(2, inlets.size(), "the crude and the wash water inlets (D7): " + ports);
        var oil = byPhase.get(PassiveNetwork.PhasePort.BOOT_HC);
        var brine = byPhase.get(PassiveNetwork.PhasePort.BOOT_WATER);
        var feed = inlets.get(0);
        // D7 (owner: the wash water from the east): the wash inlet faces +x for a desalter heading north.
        assertEquals(EAST, inlets.get(1).face(), "the wash water inlet faces east");
        // Batch 2026-11-24-test-world-desalter, D5 (owner: H2): the oil outlet rises over the crown and runs across it, so its
        // run leaves along the shell, +x for a desalter heading north.
        assertEquals(EAST, oil.face(), "the oil outlet's run across the crown");
        assertEquals(brine.face().z, -feed.face().z, "the brine and the feed on opposite heads");
        assertNotEquals(0, brine.face().z);
        assertTrue(brine.cell().y() < oil.cell().y() && feed.cell().y() < oil.cell().y(), "brine and feed low, oil on top");

        var w = new EventPathWorld();
        w.runTo(100);
        var cell = ShapeRasterizer.fluidCell(DESALTER);
        long desalter = w.placeVessel(at(cell.x(), cell.y(), cell.z()), ports, DESALTER.volume(), DESALTER.levelHeight());
        var lines = new HashSet<Long>();
        // The wash water inlet and the oil outlet share the east face (D7): each face holds the classes of its nozzles.
        var byFace = new EnumMap<PhysicalFluidTopology.Direction, java.util.List<PassiveNetwork.PhasePort>>(PhysicalFluidTopology.Direction.class);
        for (var port : ports) {
            var c = port.cell();
            var f = port.face();
            lines.add(w.place(c.x() + f.x, c.y() + f.y, c.z() + f.z, Kind.PIPE, NORTH, .05));
            w.place(c.x() + 2 * f.x, c.y() + 2 * f.y, c.z() + 2 * f.z, Kind.VOID, NORTH, .05);
            byFace.computeIfAbsent(f, k -> new java.util.ArrayList<>()).add(port.port());
        }
        // Beside the oil outlet's cell, on a face that is not the nozzle's: no join.
        long beside = w.place(oil.cell().x(), oil.cell().y() + 1, oil.cell().z(), Kind.PIPE, NORTH, .05);
        w.place(oil.cell().x(), oil.cell().y() + 2, oil.cell().z(), Kind.VOID, NORTH, .05);
        w.runTo(102);
        for (var port : ports) assertEquals(desalter, w.registry.at(port.cell()).orElseThrow().device().id(), "the nozzle cell " + port.cell() + " is the desalter's");
        var island = w.registry.owner(desalter);
        assertNotNull(island);
        var members = w.registry.members(island);
        assertTrue(members.containsAll(lines), "each nozzle's line joins the desalter: " + members);
        assertFalse(members.contains(beside), "no line joins away from a nozzle: " + members);
        var faces = w.registry.tankFaces(desalter);
        assertEquals(byFace.keySet(), Set.copyOf(faces.values()), "a line meets each nozzle on its own face");
        var graph = w.coordinator.observe(island).graph();
        int node = -1;
        for (int i = 0; i < graph.reservoirs().size(); i++) if (graph.reservoirs().get(i).id() == desalter) node = i;
        assertTrue(node >= 0);
        assertEquals(DESALTER.volume(), graph.reservoirs().get(node).inventory().volume(), 1e-9);
        var drawn = new java.util.ArrayList<PassiveNetwork.PhasePort>();
        for (var pipe : graph.pipes()) {
            var face = faces.get(pipe.id());
            if (face == null) continue;
            assertTrue(byFace.get(face).contains(pipe.portAt(node)), "the " + face + " line draws a layer its nozzles declare: " + pipe.portAt(node));
            drawn.add(pipe.portAt(node));
        }
        var declared = new java.util.ArrayList<PassiveNetwork.PhasePort>();
        for (var port : ports) declared.add(port.port());
        java.util.Collections.sort(drawn);
        java.util.Collections.sort(declared);
        assertEquals(declared, drawn, "four lines meet the desalter, each drawing its own nozzle's layer");
    }
}
