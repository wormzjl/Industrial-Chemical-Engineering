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
 * node and the three ports its nozzles declare, the top oil outlet drawing the oil layer, the head's low brine outlet the
 * water layer and the feed the bulk, and a pipe joins it only on each nozzle's own face.
 */
class DesalterReservoirTest {
    private static final EquipmentShape DESALTER = EquipmentShape.unit(EquipmentShape.Kind.DESALTER, 3.5, 16, EquipmentShape.Heading.NORTH, 0);

    private static PhysicalFluidTopology.Position at(int x, int y, int z) {
        return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, y, z);
    }

    @Test
    void aBuiltDesalterRegistersItsThreePortsAndEachPipeJoinsOnlyAtItsNozzle() {
        var ports = VesselPorts.of(DESALTER, BlockPos.ZERO, p -> at(p.getX(), p.getY(), p.getZ()));
        var byPhase = new EnumMap<PassiveNetwork.PhasePort, PhysicalFluidTopology.Port>(PassiveNetwork.PhasePort.class);
        for (var port : ports) assertNull(byPhase.put(port.port(), port), "one port of each class: " + ports);
        assertEquals(Set.of(PassiveNetwork.PhasePort.BOOT_HC, PassiveNetwork.PhasePort.BOOT_WATER, PassiveNetwork.PhasePort.BULK), byPhase.keySet(), "the oil, brine and feed ports");
        var oil = byPhase.get(PassiveNetwork.PhasePort.BOOT_HC);
        var brine = byPhase.get(PassiveNetwork.PhasePort.BOOT_WATER);
        var feed = byPhase.get(PassiveNetwork.PhasePort.BULK);
        assertEquals(UP, oil.face(), "the oil outlet on the crown");
        assertEquals(brine.face().z, -feed.face().z, "the brine and the feed on opposite heads");
        assertNotEquals(0, brine.face().z);
        assertTrue(brine.cell().y() < oil.cell().y() && feed.cell().y() < oil.cell().y(), "brine and feed low, oil on top");

        var w = new EventPathWorld();
        w.runTo(100);
        var cell = ShapeRasterizer.fluidCell(DESALTER);
        long desalter = w.placeVessel(at(cell.x(), cell.y(), cell.z()), ports, DESALTER.volume(), DESALTER.levelHeight());
        var lines = new HashSet<Long>();
        var byFace = new EnumMap<PhysicalFluidTopology.Direction, PhysicalFluidTopology.Port>(PhysicalFluidTopology.Direction.class);
        for (var port : ports) {
            var c = port.cell();
            var f = port.face();
            lines.add(w.place(c.x() + f.x, c.y() + f.y, c.z() + f.z, Kind.PIPE, NORTH, .05));
            w.place(c.x() + 2 * f.x, c.y() + 2 * f.y, c.z() + 2 * f.z, Kind.VOID, NORTH, .05);
            assertNull(byFace.put(f, port), "one nozzle a face");
        }
        // Beside the oil outlet's cell, on a face that is not the nozzle's: no join.
        long beside = w.place(oil.cell().x() + 1, oil.cell().y(), oil.cell().z(), Kind.PIPE, NORTH, .05);
        w.place(oil.cell().x() + 2, oil.cell().y(), oil.cell().z(), Kind.VOID, NORTH, .05);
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
        int joined = 0;
        for (var pipe : graph.pipes()) {
            var face = faces.get(pipe.id());
            if (face == null) continue;
            var port = byFace.get(face);
            assertEquals(port.port(), pipe.portAt(node), "the " + port.face() + " nozzle draws its declared layer");
            joined++;
        }
        assertEquals(3, joined, "three lines meet the desalter");
    }
}
