package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.StillUnit;
import com.wormzjl.icheme.science.equipment.BatchStillOptions;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.testworld.PlantBuilder;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.Positions;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class StillFuelGameTests {
    private StillFuelGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 3000, batch = "still-unloaded-fuel")
    public static void aSolidStillBurnsOneFuelItemWhileItsPotChunkIsUnloaded(GameTestHelper helper) {
        var plant = remotePlant(helper, 96);
        var level = plant.level;
        var world = plant.world;
        plant.hold();
        var vessel = placeSolidStill(plant);
        var shape = vessel.shape();
        var pot = pot(vessel);
        var potPosition = Positions.of(level, pot);

        var charge = PlantBuilder.front(vessel, EquipmentShape.Role.CHARGE);
        var outward = PlantBuilder.out(vessel, EquipmentShape.Role.CHARGE);
        var source = charge.relative(outward);
        level.setBlock(source, ModBlocks.FLUID_GENERATOR.get().defaultBlockState()
                .setValue(FluidDeviceBlock.FACING, outward.getOpposite()), Block.UPDATE_ALL);
        level.setBlock(charge, ModBlocks.FLUID_PIPE.get().defaultBlockState()
                .setValue(FluidDeviceBlock.FACING, outward), Block.UPDATE_ALL);
        plant.devices.add(source);
        plant.devices.add(charge);
        var generator = (FluidDeviceBlockEntity) level.getBlockEntity(source);
        TankCharge.run(world, generator.fluidIdentity(), new FluidDeviceSpec(1, 298.15, 300_000, LevelLoopGameTests.water()));

        var coal = new ItemStack(Items.COAL, 2);
        double oneItem = EquipmentShellBlockEntity.fuelEnergy(coal);
        long[] device = {0};
        IItemHandler[] capability = {null};
        StillUnit[] before = {null};
        helper.startSequence().thenWaitUntil(() -> {
            var record = world.at(potPosition).orElse(null);
            helper.assertTrue(record != null, "Waiting for the still's pot registration");
            device[0] = record.device().id();
            var view = world.view(device[0]);
            helper.assertTrue(view != null && view.state() != null && view.state().phaseVolumes()[1] > .05 * shape.volume(),
                    "Waiting for the still to fill through its charge nozzle");
            // The feeder inlet's open face (D7): the only face that takes fuel.
            capability[0] = level.getCapability(Capabilities.ItemHandler.BLOCK, inletCell(vessel), inletFace(vessel));
            helper.assertTrue(capability[0] != null, "Waiting for the still's hopper capability");
        }).thenExecute(() -> {
            level.removeBlock(source, false);
            level.removeBlock(charge, false);
            var slot = capability[0];
            helper.assertTrue(slot.insertItem(0, coal, true).isEmpty() && slot.getStackInSlot(0).isEmpty(),
                    "A simulated hopper insert changed the fuel slot");
            helper.assertTrue(slot.insertItem(0, coal, false).isEmpty() && slot.getStackInSlot(0).getCount() == 2,
                    "The still did not accept both pieces of coal");
            plant.release();
        }).thenWaitUntil(() -> helper.assertTrue(!level.hasChunkAt(pot), "Waiting for the pot chunk to unload"))
                .thenExecute(() -> {
                    before[0] = world.powerTopology().still(device[0]);
                    helper.assertTrue(before[0].burning() == 0 && capability[0].getStackInSlot(0).getCount() == 2,
                            "The still burned fuel before firing");
                    helper.assertTrue(world.stillSettings(device[0], .1, before[0].reflux()) == null,
                            "The unloaded still refused a firing change");
                }).thenWaitUntil(() -> {
                    var after = world.powerTopology().still(device[0]);
                    helper.assertTrue(!level.hasChunkAt(pot), "Firing the still loaded its pot chunk");
                    helper.assertTrue(after.heated() > before[0].heated(), "Waiting for heat into the unloaded pot");
                    helper.assertTrue(capability[0].getStackInSlot(0).getCount() == 1, "The still must burn one piece of coal");
                    double accounted = after.burning() + after.heater().drawn(after.heated() - before[0].heated());
                    helper.assertTrue(Math.abs(accounted - oneItem) <= oneItem * 1e-12,
                            "The pot's heat and fire reserve did not account for one fuel item");
                }).thenExecute(() -> {
                    helper.assertTrue(world.stillSettings(device[0], 0, before[0].reflux()) == null,
                            "The unloaded still refused to stop firing");
                    plant.hold();
                }).thenWaitUntil(() -> {
                    var slot = level.getCapability(Capabilities.ItemHandler.BLOCK, inletCell(vessel), inletFace(vessel));
                    helper.assertTrue(slot != null, "Waiting for the returning hopper capability");
                    var remaining = slot.getStackInSlot(0);
                    helper.assertTrue(remaining.is(Items.COAL) && remaining.getCount() == 1,
                            "The reloaded pot did not expose the remaining coal");
                    helper.assertTrue(slot.extractItem(0, 1, false).isEmpty(), "The feeder inlet gave an item back");
                    helper.assertTrue(world.stillFuel(device[0]).extractItem(0, 1, false).getCount() == 1, "The first fuel slot did not give its coal back");
                }).thenExecute(plant::remove)
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the test still to be removed"))
                .thenExecute(plant::release)
                .thenSucceed();
    }


    /**
     * A solid still's item ports (batch 2026-12-09-boiler-revision D7). The feeder inlet's open face takes fuel items only,
     * into the fuel slots, and gives nothing back; the ash outlet's open face gives the ash slots and takes nothing; every
     * other face of those cells and the pot cell has no item handler. With its ash slots full and its pit 75 kg on, the fire
     * takes no coal item (its 8.3 kg of ash would make an item the slots cannot hold): ASH_FULL, not NO_FUEL. A chest placed
     * in front of the ash outlet takes the ash items at the next cycle; the fire then takes coal again, the alarm clears at the next slice and
     * each take's ash is booked: 90 % to the pit, 10 % up the flue.
     */
    @GameTest(template = "empty", timeoutTicks = 6000, batch = "still-feeder")
    public static void aSolidStillsItemPortsFeedFuelAndGiveAsh(GameTestHelper helper) {
        var plant = remotePlant(helper, 104);
        var level = plant.level;
        var world = plant.world;
        plant.hold();
        var vessel = placeSolidStill(plant);
        var pot = pot(vessel);
        var potPosition = Positions.of(level, pot);
        var ash = ShapeRasterizer.ashOutlet(vessel.shape());
        var ashCell = vessel.origin().offset(ash.cell().x(), ash.cell().y(), ash.cell().z());
        var ashFace = Direction.fromDelta(ash.dx(), ash.dy(), ash.dz());
        var chest = ashCell.relative(ashFace);
        // Water through the charge nozzle, so the pot is not dry while it fires.
        var charge = PlantBuilder.front(vessel, EquipmentShape.Role.CHARGE);
        var outward = PlantBuilder.out(vessel, EquipmentShape.Role.CHARGE);
        var source = charge.relative(outward);
        level.setBlock(source, ModBlocks.FLUID_GENERATOR.get().defaultBlockState().setValue(FluidDeviceBlock.FACING, outward.getOpposite()), Block.UPDATE_ALL);
        level.setBlock(charge, ModBlocks.FLUID_PIPE.get().defaultBlockState().setValue(FluidDeviceBlock.FACING, outward), Block.UPDATE_ALL);
        plant.devices.add(source);
        plant.devices.add(charge);
        TankCharge.run(world, ((FluidDeviceBlockEntity) level.getBlockEntity(source)).fluidIdentity(), new FluidDeviceSpec(1, 298.15, 300_000, LevelLoopGameTests.water()));
        long[] device = {0};
        StillUnit[] full = {null};
        helper.startSequence().thenWaitUntil(() -> {
            var record = world.at(potPosition).orElse(null);
            helper.assertTrue(record != null, "Waiting for the still's pot registration");
            device[0] = record.device().id();
            var view = world.view(device[0]);
            helper.assertTrue(view != null && view.state() != null && view.state().phaseVolumes()[1] > .05 * vessel.shape().volume(), "Waiting for the still to fill through its charge nozzle");
            helper.assertTrue(level.getCapability(Capabilities.ItemHandler.BLOCK, inletCell(vessel), inletFace(vessel)) != null, "Waiting for the feeder inlet");
        }).thenExecute(() -> {
            level.removeBlock(source, false);
            level.removeBlock(charge, false);
            var inlet = level.getCapability(Capabilities.ItemHandler.BLOCK, inletCell(vessel), inletFace(vessel));
            var out = level.getCapability(Capabilities.ItemHandler.BLOCK, ashCell, ashFace);
            helper.assertTrue(out != null && out.getSlots() == 2 && inlet.getSlots() == 3, "The ports' slots: three fuel at the inlet, two ash at the outlet");
            for (var face : Direction.values()) {
                helper.assertTrue(level.getCapability(Capabilities.ItemHandler.BLOCK, pot, face) == null, "The pot cell's " + face + " face has an item handler");
                if (face != inletFace(vessel)) helper.assertTrue(level.getCapability(Capabilities.ItemHandler.BLOCK, inletCell(vessel), face) == null, "The inlet cell's " + face + " face has an item handler");
                if (face != ashFace) helper.assertTrue(level.getCapability(Capabilities.ItemHandler.BLOCK, ashCell, face) == null, "The ash cell's " + face + " face has an item handler");
            }
            helper.assertTrue(level.getCapability(Capabilities.ItemHandler.BLOCK, inletCell(vessel), null) == null, "A sideless query found an item handler");
            // The fly ash rises at the flue's top (its flue_top mark), not over the box.
            var flue = ShapeRasterizer.marks(vessel.shape()).get("flue_top");
            var top = ((EquipmentShellBlockEntity) level.getBlockEntity(pot)).fireTop();
            helper.assertTrue(flue != null && BlockPos.containing(vessel.origin().getX() + (flue[0] + flue[3]) / 2, vessel.origin().getY() + flue[4], vessel.origin().getZ() + (flue[2] + flue[5]) / 2).equals(top),
                    "The fly ash does not rise at the flue's top: " + top);
            var stone = new ItemStack(Items.STONE, 4);
            helper.assertTrue(inlet.insertItem(0, stone, false).getCount() == 4, "The feeder inlet took stone");
            helper.assertTrue(inlet.insertItem(0, new ItemStack(Items.COAL, 3), false).isEmpty(), "The feeder inlet refused coal");
            helper.assertTrue(inlet.extractItem(0, 1, true).isEmpty(), "The feeder inlet gives items back");
            var ashItem = new ItemStack(com.wormzjl.icheme.registry.ModItems.ASH.get(), 1);
            helper.assertTrue(out.insertItem(0, ashItem, false).getCount() == 1, "The ash outlet took an item in");
            helper.assertTrue(out.insertItem(0, new ItemStack(Items.COAL, 1), false).getCount() == 1, "The ash outlet took coal in");
            // A full pit: both ash slots full and 75 kg on.
            var u = world.powerTopology().still(device[0]);
            String fullStack = new ItemStack(com.wormzjl.icheme.registry.ModItems.ASH.get(), 64).save(level.registryAccess()).toString();
            world.powerTopology().still(u.withSlots(u.slots().withAsh(0, fullStack).withAsh(1, fullStack).withAshKg(75)));
            helper.assertTrue(out.extractItem(1, 1, false).getCount() == 1, "The ash outlet did not give an ash item");
            world.powerTopology().still(world.powerTopology().still(device[0]).withSlots(world.powerTopology().still(device[0]).slots().withAsh(1, fullStack)));
            full[0] = world.powerTopology().still(device[0]);
            helper.assertTrue(world.stillSettings(device[0], 1, full[0].reflux()) == null, "The still refused its firing");
        }).thenWaitUntil(() -> {
            var alarms = world.stills().alarms(device[0]);
            helper.assertTrue(alarms.contains(com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.ASH_FULL), "Waiting for ASH FULL: " + alarms);
        }).thenExecute(() -> {
            var u = world.powerTopology().still(device[0]);
            helper.assertTrue(!world.stills().alarms(device[0]).contains(com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.NO_FUEL), "A full pit raised NO FUEL");
            helper.assertTrue(u.burning() == 0 && world.stillFuel(device[0]).getStackInSlot(0).getCount() == 3, "The fire took coal its pit could not hold");
            helper.assertTrue(u.slots().ashKg() == 75, "A refused take moved the pit's ash");
            level.setBlock(chest, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
        }).thenWaitUntil(() -> {
            var u = world.powerTopology().still(device[0]);
            helper.assertTrue(u.burning() > 0 && world.stillFuel(device[0]).getStackInSlot(0).getCount() < 3, "Waiting for the fire to take coal once the chest took the ash");
        }).thenExecute(() -> {
            var u = world.powerTopology().still(device[0]);
            var box = level.getCapability(Capabilities.ItemHandler.BLOCK, chest, ashFace.getOpposite());
            int inChest = 0;
            for (int i = 0; i < box.getSlots(); i++) if (box.getStackInSlot(i).is(com.wormzjl.icheme.registry.ModItems.ASH.get())) inChest += box.getStackInSlot(i).getCount();
            int inSlots = world.stillFuel(device[0]).getStackInSlot(3).getCount() + world.stillFuel(device[0]).getStackInSlot(4).getCount();
            int taken = 3 - world.stillFuel(device[0]).getStackInSlot(0).getCount();
            double coal = EquipmentShellBlockEntity.fuelAsh(new ItemStack(Items.COAL), 0);
            // Every kilogram of the taken coal's ash is in the chest, the slots or the remainder, or rose with the flue: the pit started at 128 items and 75 kg.
            double pit = 80 * (inChest + inSlots - 128) + u.slots().ashKg() - 75;
            helper.assertTrue(Math.abs(pit - .9 * coal * taken) < 1e-6, "The pit's ash is not 90 % of " + taken + " coal items' " + coal + " kg: " + pit);
        }).thenWaitUntil(() -> {
            // The take is booked at its slice's end; the alarm is set at a slice's dispatch, so it clears at the next one.
            var alarms = world.stills().alarms(device[0]);
            helper.assertTrue(!alarms.contains(com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.ASH_FULL), "Waiting for ASH FULL to clear: " + alarms);
        }).thenExecute(() -> {
            world.stillSettings(device[0], 0, world.powerTopology().still(device[0]).reflux());
            level.removeBlock(chest, false);
        }).thenExecute(plant::remove)
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the test still to be removed"))
                .thenExecute(plant::release)
                .thenSucceed();
    }

    /**
     * A solid still's feeder screen (batch 2026-12-09-boiler-revision D8), through its menu's slots as the game's clicks move
     * items: coal placed on an empty fuel slot and on the same coal lands in the unit's slot at once; stone is refused there;
     * nothing goes into an ash slot, not even coal; the player takes ash out; a shift-click sends the inventory's coal into the
     * fuel slots and a fuel slot's coal back. The feeder's readings show the pit's fill and the coal's ash share.
     */
    @GameTest(template = "empty", timeoutTicks = 3000, batch = "still-feeder-menu")
    public static void aSolidStillsFeederMovesItemsAtOnce(GameTestHelper helper) {
        var plant = remotePlant(helper, 112);
        var level = plant.level;
        var world = plant.world;
        plant.hold();
        var vessel = placeSolidStill(plant);
        var potPosition = Positions.of(level, pot(vessel));
        long[] device = {0};
        helper.startSequence().thenWaitUntil(() -> {
            var record = world.at(potPosition).orElse(null);
            helper.assertTrue(record != null && world.stillFuel(record.device().id()) != null, "Waiting for the still's slots");
            device[0] = record.device().id();
        }).thenExecute(() -> {
            // A fake player: it joins no player list, so no login sync is sent to it.
            var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "FeederTest"));
            var slots = world.stillFuel(device[0]);
            var menu = new com.wormzjl.icheme.world.inventory.FeederMenu(1, player.getInventory(), vessel.origin(), 64, device[0], slots);
            helper.assertTrue(com.wormzjl.icheme.network.FeederNetwork.feederCell(vessel, inletCell(vessel)) && !com.wormzjl.icheme.network.FeederNetwork.feederCell(vessel, pot(vessel)),
                    "The feeder's cell is not the inlet's alone");
            var click = (java.util.function.BiConsumer<Integer, ItemStack>) (slot, carried) -> {
                menu.setCarried(carried);
                menu.clicked(slot, 0, net.minecraft.world.inventory.ClickType.PICKUP, player);
            };
            click.accept(2, new ItemStack(Items.COAL, 10));
            helper.assertTrue(menu.getCarried().isEmpty() && slots.getStackInSlot(2).getCount() == 10, "Coal did not land in the empty fuel slot");
            click.accept(2, new ItemStack(Items.COAL, 5));
            helper.assertTrue(menu.getCarried().isEmpty() && slots.getStackInSlot(2).getCount() == 15, "Coal did not join the coal in the fuel slot: " + slots.getStackInSlot(2));
            click.accept(1, new ItemStack(Items.STONE, 4));
            helper.assertTrue(menu.getCarried().getCount() == 4 && slots.getStackInSlot(1).isEmpty(), "A fuel slot took stone");
            click.accept(3, new ItemStack(Items.COAL, 3));
            helper.assertTrue(menu.getCarried().getCount() == 3 && slots.getStackInSlot(3).isEmpty(), "An ash slot took coal");
            var u = world.powerTopology().still(device[0]);
            String ash = new ItemStack(com.wormzjl.icheme.registry.ModItems.ASH.get(), 9).save(level.registryAccess()).toString();
            world.powerTopology().still(u.withSlots(u.slots().withAsh(0, ash).withAshKg(37.5)));
            var view = world.feederView(device[0]);
            helper.assertTrue(view != null && Math.abs(view.pitFill() - (9 * 80 + 37.5) / (128 * 80.)) < 1e-12 && view.burningSlot() == 2 && view.burning().equals("minecraft:coal")
                    && view.ashShare() != null && Math.abs(view.ashShare() - .10) < 1e-9, "The feeder's readings: " + view);
            click.accept(3, ItemStack.EMPTY);
            helper.assertTrue(menu.getCarried().is(com.wormzjl.icheme.registry.ModItems.ASH.get()) && menu.getCarried().getCount() == 9 && slots.getStackInSlot(3).isEmpty(),
                    "The player did not take the ash out");
            menu.setCarried(ItemStack.EMPTY);
            player.getInventory().setItem(9, new ItemStack(Items.COAL, 7));
            menu.quickMoveStack(player, com.wormzjl.icheme.world.inventory.FeederMenu.UNIT_SLOTS);
            helper.assertTrue(player.getInventory().getItem(9).isEmpty() && slots.getStackInSlot(2).getCount() == 22, "A shift-click did not feed the coal: " + slots.getStackInSlot(2));
            menu.quickMoveStack(player, 2);
            helper.assertTrue(slots.getStackInSlot(2).isEmpty() && player.getInventory().countItem(Items.COAL) == 22, "A shift-click did not take the coal back");
        }).thenExecute(plant::remove)
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the test still to be removed"))
                .thenExecute(plant::release)
                .thenSucceed();
    }

    /** The cell behind the still's feeder inlet (D7). */
    private static BlockPos inletCell(Vessel vessel) {
        var port = ShapeRasterizer.itemInlet(vessel.shape());
        return vessel.origin().offset(port.cell().x(), port.cell().y(), port.cell().z());
    }

    /** The feeder inlet's open face. */
    private static Direction inletFace(Vessel vessel) {
        var port = ShapeRasterizer.itemInlet(vessel.shape());
        return Direction.fromDelta(port.dx(), port.dy(), port.dz());
    }

    private static PlantBuilder remotePlant(GameTestHelper helper, int chunkOffset) {
        var test = helper.absolutePos(BlockPos.ZERO);
        var remote = new BlockPos(((test.getX() >> 4) + chunkOffset) * 16 + 8, 80, (test.getZ() >> 4) * 16 + 8);
        return AssemblyGameTests.plant(helper, remote, new BlockPos(-8, -2, -8), new BlockPos(10, 14, 10));
    }

    private static Vessel placeSolidStill(PlantBuilder plant) {
        var shape = PlantBuilder.unit(EquipmentShape.Kind.BATCH_STILL)
                .withStill(BatchStillOptions.DEFAULT.withCondenser(BatchStillOptions.Condenser.NONE));
        return plant.place(shape, 0, 0, 0);
    }

    private static BlockPos pot(Vessel vessel) {
        var cell = ShapeRasterizer.fluidCell(vessel.shape());
        return vessel.origin().offset(cell.x(), cell.y(), cell.z());
    }

    private static void assertStack(GameTestHelper helper, ItemStack expected, ItemStack actual) {
        helper.assertTrue(ItemStack.isSameItemSameComponents(expected, actual) && expected.getCount() == actual.getCount(),
                "The imported legacy stack lost its item, count or components");
    }
}
