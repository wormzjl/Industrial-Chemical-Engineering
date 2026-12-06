package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.LinePaint;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.testworld.ColumnTestWorld;
import com.wormzjl.icheme.testworld.PlantBuilder;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class RefineryPipePaintGameTests {
    @GameTest(template = "empty", timeoutTicks = 40, batch = "refinery-pipe-paint")
    public static void paintsTheGeneratedPipeAndItsConnectedNozzle(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(3, 1, 3));
        var shape = EquipmentShape.drum(3, 3, EquipmentShape.Orientation.VERTICAL, EquipmentShape.Heading.NORTH, 0);
        var builder = ColumnTestWorld.refineryBuilder(level, origin, new BlockPos(-4, -1, -4), new BlockPos(8, 8, 8));
        var finish = new LinePaint(0xCED1CF, Paint.BARE);
        var vessel = builder.place(shape, 0, 0, 0);
        var port = ShapeRasterizer.ports(shape).getFirst();
        var at = PlantBuilder.front(vessel, port);
        var shellAt = origin.offset(port.cell().x(), port.cell().y(), port.cell().z());
        try {
            builder.pipe(at);
            var pipe = (FluidDeviceBlockEntity) level.getBlockEntity(at);
            helper.assertTrue(pipe != null && finish.equals(builder.world.linePaint(pipe.fluidIdentity())),
                    "The generated pipe must record the refinery's finish");
            var update = pipe.getUpdateTag(level.registryAccess());
            helper.assertTrue(update.getInt("Paint") == finish.primary() && update.getInt("Secondary") == finish.secondary(),
                    "The pipe's client update must carry the silver body and bare flange");
            var shell = (EquipmentShellBlockEntity) level.getBlockEntity(shellAt);
            int[] nozzles = ShapeRasterizer.nozzleIndices(shell.key());
            int slot = 0;
            while (slot < nozzles.length && nozzles[slot] != port.nozzle()) slot++;
            int[] nozzleFinishes = shell.getUpdateTag(level.registryAccess()).getIntArray("NozzleFinishes");
            helper.assertTrue(slot < nozzles.length && 2 * slot + 1 < nozzleFinishes.length
                            && nozzleFinishes[2 * slot] == finish.primary() && nozzleFinishes[2 * slot + 1] == Paint.BARE,
                    "The connected nozzle must receive the pipe's finish");
        } finally {
            level.removeBlock(at, false);
            PlantBuilder.removeStructure(level, shellAt);
        }
        helper.succeed();
    }
}
