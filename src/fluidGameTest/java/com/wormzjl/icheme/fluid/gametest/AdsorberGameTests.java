package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.equipment.AdsorberBeds;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.inventory.AdsorberChargeMenu;
import com.wormzjl.icheme.world.item.AdsorbentItem;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * An adsorber set's adsorbent in a world (batch 2026-12-25-pressure-swing-adsorption, W1): a set of two 1 m beds placed with no
 * lines is charged to what its structure's beds hold through its menu; another adsorbent is refused and goes back to the player;
 * an unload gives items back; the set's removal drops the rest. The menu's click types are {@link ReactorCatalystGameTests}':
 * the two menus share them.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class AdsorberGameTests {
    private static final String CARBON = "activated_carbon", ZEOLITE = "zeolite_13x";
    private static final double DIAMETER = 1;
    private static final int BEDS = 2;

    private AdsorberGameTests() {}

    private static void check(boolean holds, String otherwise) {
        if (!holds) throw new IllegalStateException(otherwise);
    }

    /** The items of {@code id} in {@code player}'s inventory. */
    private static int held(ServerPlayer player, String id) {
        int n = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) if (AdsorbentItem.id(player.getInventory().getItem(i)).equals(id)) n += player.getInventory().getItem(i).getCount();
        return n;
    }

    @GameTest(template = "empty", timeoutTicks = 4000, batch = "adsorber")
    public static void aSetIsChargedThroughItsMenuAndARemovedSetDropsItsAdsorbent(GameTestHelper helper) {
        var plant = AssemblyGameTests.plant(helper);
        var world = plant.world;
        String[] failure = {null};
        Vessel[] set = {null};
        long[] id = {0};
        BlockPos[] node = {null};
        int[] left = {0};
        java.util.function.Consumer<Runnable> step = run -> {
            if (failure[0] != null) return;
            try {
                run.run();
            } catch (RuntimeException e) {
                failure[0] = String.valueOf(e.getMessage());
                IChemE.LOGGER.error("adsorber test failed", e);
            }
        };
        step.accept(() -> {
            plant.hold();
            set[0] = plant.place(EquipmentShape.unit(Kind.ADSORBER, DIAMETER, BEDS, EquipmentShape.Heading.NORTH, ProcessUnit.defaultSupport(Kind.ADSORBER, DIAMETER, BEDS)), 0, 3, 0);
        });
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    var cell = ShapeRasterizer.fluidCell(set[0].shape());
                    node[0] = set[0].origin().offset(cell.x(), cell.y(), cell.z());
                    var held = world.at(plant.position(node[0])).orElse(null);
                    helper.assertTrue(held != null && held.spec().purifier() != null && world.adsorberCharge(held.device().id()) != null, "Waiting for the set's unit");
                    id[0] = held.device().id();
                })
                .thenExecute(() -> step.accept(() -> {
                    double bulk = MaterialRuntime.active().adsorbents().adsorbents().get(CARBON).bulkDensity();
                    int full = (int) Math.floor(BEDS * Math.PI / 4 * DIAMETER * DIAMETER * AdsorberBeds.depth(DIAMETER) * bulk / AdsorbentItem.KILOGRAMS);
                    check(!ItemStack.isSameItemSameComponents(AdsorbentItem.stack(CARBON, 1), AdsorbentItem.stack(ZEOLITE, 1)), "two adsorbents stack");
                    check(ItemStack.isSameItemSameComponents(AdsorbentItem.stack(CARBON, 1), AdsorbentItem.stack(CARBON, 1)), "one adsorbent does not stack");
                    check(world.adsorberChargeItems(id[0]) == 0 && !world.adsorberRunning(id[0]), "a new set is charged or runs");
                    var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(helper.getLevel(), new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "adsorber_charge"));
                    var inventory = player.getInventory();
                    inventory.clearContent();
                    inventory.setItem(0, AdsorbentItem.stack(CARBON, 64));
                    inventory.setItem(1, AdsorbentItem.stack(ZEOLITE, 3));
                    inventory.setItem(2, new ItemStack(com.wormzjl.icheme.registry.ModItems.ADSORBENT.get()));
                    var menu = AdsorberChargeMenu.of(1, inventory, node[0], 64, id[0], world);
                    int hotbar = AdsorberChargeMenu.UNIT_SLOTS + 27, in = AdsorberChargeMenu.INPUT, out = AdsorberChargeMenu.OUTPUT;
                    // A stack in Load: the set takes what it has room for, the rest stays there.
                    menu.clicked(hotbar, 0, ClickType.QUICK_MOVE, player);
                    IChemE.LOGGER.info("adsorber charge: {} items of {}", world.adsorberChargeItems(id[0]), full);
                    check(world.adsorberChargeItems(id[0]) == full && menu.items() == full && menu.capacity() == full, "the set holds " + world.adsorberChargeItems(id[0]) + ", the menu says " + menu.items() + " of " + menu.capacity() + ", not " + full);
                    check(menu.getSlot(in).getItem().getCount() == 64 - full, "Load keeps " + menu.getSlot(in).getItem() + " of 64 less " + full);
                    // The rest out of Load, and a blank item: it is not placed.
                    menu.clicked(in, 0, ClickType.QUICK_MOVE, player);
                    menu.clicked(hotbar + 2, 0, ClickType.QUICK_MOVE, player);
                    check(menu.getSlot(in).getItem().isEmpty(), "Load took a blank item");
                    // Another adsorbent: refused while the set holds this one; it goes back to the player.
                    menu.clicked(hotbar + 1, 0, ClickType.QUICK_MOVE, player);
                    menu.broadcastChanges();
                    check(menu.getSlot(in).getItem().getCount() == 3 && world.adsorberChargeItems(id[0]) == full, "another adsorbent went in: " + menu.getSlot(in).getItem());
                    menu.clicked(in, 0, ClickType.QUICK_MOVE, player);
                    check(held(player, ZEOLITE) == 3 && held(player, CARBON) == 64 - full, "the player holds " + held(player, ZEOLITE) + " and " + held(player, CARBON));
                    // All out by a shift-click on Unload; then the other adsorbent goes in, and out again.
                    menu.clicked(out, 0, ClickType.QUICK_MOVE, player);
                    check(world.adsorberChargeItems(id[0]) == 0 && held(player, CARBON) == 64 && menu.capacity() == 0, "after the unload the set holds " + world.adsorberChargeItems(id[0]) + " and the player " + held(player, CARBON));
                    var slots = world.adsorberCharge(id[0]);
                    check(slots.insertItem(0, AdsorbentItem.stack(ZEOLITE, 3), false).isEmpty() && slots.extractItem(1, 64, false).getCount() == 3, "the emptied set did not take another adsorbent");
                    check(slots.insertItem(0, AdsorbentItem.stack("no_such_adsorbent", 1), false).getCount() == 1, "an adsorbent with no record went in");
                    check(slots.insertItem(0, AdsorbentItem.stack(CARBON, 7), false).isEmpty() && slots.extractItem(1, 2, false).getCount() == 2, "a part charge");
                    left[0] = 5;
                    menu.removed(player);
                    inventory.clearContent();
                }))
                .thenExecute(() -> {
                    plant.remove();
                    step.accept(() -> {
                        // The set's removal is queued; nothing enters it now, so nothing is lost with it.
                        var gone = world.adsorberCharge(id[0]);
                        check(gone == null || gone.insertItem(0, AdsorbentItem.stack(CARBON, 1), false).getCount() == 1, "a set being removed took an item");
                    });
                })
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the set to leave"))
                .thenExecute(() -> {
                    plant.release();
                    int dropped = 0;
                    if (node[0] != null) for (var e : helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(node[0]).inflate(16))) {
                        if (AdsorbentItem.id(e.getItem()).equals(CARBON)) dropped += e.getItem().getCount();
                        if (e.getItem().is(com.wormzjl.icheme.registry.ModItems.ADSORBENT.get())) e.discard();
                    }
                    if (failure[0] != null) helper.fail(failure[0]);
                    else if (dropped != left[0]) helper.fail("the removed set dropped " + dropped + " items, not " + left[0]);
                })
                .thenSucceed();
    }
}
