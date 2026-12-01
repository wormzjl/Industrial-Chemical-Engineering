package com.wormzjl.icheme.world.inventory;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.ShaftUnit;
import com.wormzjl.icheme.science.equipment.MachineDuty;
import com.wormzjl.icheme.science.machine.ShaftNetwork;
import com.wormzjl.icheme.science.machine.ShaftTrain;
import java.util.List;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/** A drive's own controller's menu (control system brief 8, step 5) holds while its unit stands at the panel's cell. */
class HostedUnitMenuTest {
    private static final String WORLD = "minecraft:overworld";

    private static ShaftUnit motor(PhysicalFluidTopology.Position at) {
        return new ShaftUnit(5, ShaftNetwork.Kind.MOTOR, at, 0, List.of(new ShaftUnit.End(at, 1, 0, 0, true)), 0,
                11e3, 2950, 2, MachineDuty.Drive.VARIABLE, ShaftUnit.Settings.DEFAULT, ShaftTrain.Trip.NONE, null);
    }

    @Test
    void theMenuHoldsWhileItsUnitStandsAtItsCell() {
        var pos = new BlockPos(3, 64, -2);
        var unit = motor(new PhysicalFluidTopology.Position(WORLD, 3, 64, -2));
        assertTrue(ControlPanelMenu.unitStands(unit, WORLD, pos));
        assertFalse(ControlPanelMenu.unitStands(null, WORLD, pos), "removed: the panel went with it");
        assertFalse(ControlPanelMenu.unitStands(unit, "minecraft:the_nether", pos), "another dimension");
        assertFalse(ControlPanelMenu.unitStands(motor(new PhysicalFluidTopology.Position(WORLD, 4, 64, -2)), WORLD, pos), "another cell");
    }
}
