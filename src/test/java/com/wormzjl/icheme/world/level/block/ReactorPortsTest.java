package com.wormzjl.icheme.world.level.block;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.ReactorCut;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ReactorLayout;
import com.wormzjl.icheme.science.reactor.ReactorDesign;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A trickle bed's four ports by role (W2.2, review W2R-13): every layout registers FEED, HYDROGEN and QUENCH as its first,
 * second and third BULK port and EFFLUENT as its LIQUID port, the order the engine reads them in.
 */
class ReactorPortsTest {
    @Test
    void everyLayoutRegistersItsFourRolesInTheEnginesOrder() {
        int checked = 0;
        for (double diameter : new double[]{.6, 1.5, 3}) {
            for (int zones = 1; zones <= 4; zones++) {
                var zone = new ReactorDesign.Zone(2, Optional.empty(), 0);
                var list = new ArrayList<ReactorDesign.Zone>();
                var distributors = new ArrayList<ReactorDesign.Distributor>();
                for (int z = 0; z < zones; z++) list.add(zone);
                for (int k = 0; k < zones - 1; k++) distributors.add(new ReactorDesign.Distributor(false, 0));
                var design = new ReactorDesign(diameter, list, distributors, List.of(), new ReactorDesign.Sets(3e6, new double[zones - 1]));
                EquipmentShape shape;
                try {
                    shape = ReactorLayout.shape(design, EquipmentShape.Heading.NORTH, ReactorLayout.leastSupport(design), 0);
                } catch (IllegalArgumentException outside) {
                    continue; // a size the layout does not build
                }
                var ports = StructureRegistration.ports(shape, BlockPos.ZERO, p -> new PhysicalFluidTopology.Position("minecraft:overworld", p.getX(), p.getY(), p.getZ(), 0));
                assertEquals(4, ports.size(), diameter + " m, " + zones + " zones: " + ports);
                var seen = new java.util.EnumMap<com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort, Integer>(com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort.class);
                var nozzles = new ArrayList<ReactorCut.Nozzle>();
                for (var port : ports) nozzles.add(ReactorCut.Nozzle.of(port.port(), seen.merge(port.port(), 1, Integer::sum) - 1));
                assertEquals(List.of(ReactorCut.Nozzle.values()), nozzles, diameter + " m, " + zones + " zones");
                checked++;
            }
        }
        assertTrue(checked >= 6, "layouts checked: " + checked);
    }
}
