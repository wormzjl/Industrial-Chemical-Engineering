package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.item.CatalystItem;
import com.wormzjl.icheme.world.item.CatalystStateCodec;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A trickle-bed reactor's catalyst in a world (batch 2026-12-11-catalyst-trickle-bed, W3.1 to W3.3): the 0.6 m pilot placed
 * with no lines (stopped, cold, no outlet set), its top zone loaded through the engine's handler
 * ({@code FluidWorldAuthority#reactorCatalyst}) with fresh items to its capacity, the rest refused; an item of another
 * design refused; items unloaded at the zone's state; and the reactor's removal drops the zones' items, whole.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class ReactorCatalystGameTests {
    private ReactorCatalystGameTests() {}

    /**
     * Every click type on the Unload slot of the menu (final review FR-01): the items in the player's hands and the zone's are
     * {@code held} after each, but a creative clone's. Null where that holds.
     */
    private static String clicks(GameTestHelper helper, com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority world, long unit, BlockPos origin, int held) {
        var level = helper.getLevel();
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "catalyst_clicks"));
        player.getInventory().clearContent();
        var menu = com.wormzjl.icheme.world.inventory.ReactorCatalystMenu.of(1, player.getInventory(), origin, 64, unit, world);
        int out = com.wormzjl.icheme.world.inventory.ReactorCatalystMenu.OUTPUT, in = com.wormzjl.icheme.world.inventory.ReactorCatalystMenu.INPUT;
        java.util.function.Supplier<int[]> count = () -> {
            int n = menu.getCarried().getCount();
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) if (CatalystItem.whole(player.getInventory().getItem(i))) n += player.getInventory().getItem(i).getCount();
            return new int[]{n, menu.getSlot(in).getItem().getCount(), world.reactorCatalystItems(unit, 0)};
        };
        record Click(String name, int slot, int button, net.minecraft.world.inventory.ClickType type, int zone) {}
        var swap = net.minecraft.world.inventory.ClickType.SWAP;
        var pickup = net.minecraft.world.inventory.ClickType.PICKUP;
        int hotbar = com.wormzjl.icheme.world.inventory.ReactorCatalystMenu.UNIT_SLOTS + 27;
        for (var c : new Click[]{
                new Click("a swap to hotbar 1", out, 0, swap, 0), new Click("the same swap again", out, 0, swap, 0),
                new Click("a swap of hotbar 1 into Load", in, 0, swap, held),
                new Click("a swap to the offhand", out, 40, swap, 0), new Click("a swap of the offhand into Load", in, 40, swap, held),
                new Click("a pickup of all", out, 0, pickup, 0), new Click("a pickup of all put in Load", in, 0, pickup, held),
                new Click("a pickup of half", out, 1, pickup, held / 2), new Click("half put in Load", in, 0, pickup, held),
                new Click("a shift-click", out, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, 0),
                new Click("a double-click on Unload", out, 0, net.minecraft.world.inventory.ClickType.PICKUP_ALL, 0)}) {
            menu.clicked(c.slot, c.button, c.type, player);
            var n = count.get();
            if (n[0] + n[1] + n[2] != held || n[2] != c.zone || n[1] != 0)
                return c.name + ": " + n[0] + " in hand, " + n[1] + " in Load, " + n[2] + " in the zone (" + c.zone + " expected), of " + held;
        }
        // The shift-click filled the hotbar from its end: swap onto a slot that holds items moves nothing, with the zone full again.
        int full = -1;
        for (int i = 0; i < 9; i++) if (CatalystItem.whole(player.getInventory().getItem(i))) full = i;
        if (full < 0) return "the shift-click put nothing in the hotbar";
        menu.clicked(hotbar + full, 1, pickup, player);
        menu.clicked(in, 0, pickup, player);
        menu.clicked(out, full, swap, player);
        var n = count.get();
        if (n[0] + n[2] != held || n[0] != held - (held + 1) / 2) return "a swap onto a held slot moved items: " + java.util.Arrays.toString(n) + " of " + held;
        // A throw drops one from the zone.
        int before = n[2];
        menu.clicked(out, 0, net.minecraft.world.inventory.ClickType.THROW, player);
        var box = new AABB(player.blockPosition()).inflate(8);
        int thrown = 0;
        for (var e : level.getEntitiesOfClass(ItemEntity.class, box)) if (CatalystItem.whole(e.getItem())) {thrown += e.getItem().getCount();e.discard();}
        n = count.get();
        if (n[2] != before - 1) return "a throw left " + n[2] + " of " + before + " in the zone";
        if (thrown > 1) return "a throw dropped " + thrown;
        // Put everything back: what the hand holds, and the thrown item.
        menu.clicked(hotbar + full, 0, pickup, player);
        menu.clicked(in, 0, pickup, player);
        var top = world.reactorCatalyst(unit, 0);
        top.insertItem(0, top.getStackInSlot(1).copyWithCount(1), false);
        menu.removed(player);
        player.getInventory().clearContent();
        return world.reactorCatalystItems(unit, 0) == held ? null : "the zone holds " + world.reactorCatalystItems(unit, 0) + " at the end, not " + held;
    }

    @GameTest(template = "empty", timeoutTicks = 4000, batch = "reactor")
    public static void aZoneLoadsAndUnloadsWholeItemsAndARemovedReactorDropsThem(GameTestHelper helper) {
        var plant = AssemblyGameTests.plant(helper);
        var world = plant.world;
        int beds = UnitDesign.of(Kind.TRICKLE_BED_REACTOR).defaultLength(.6);
        var shape = EquipmentShape.unit(Kind.TRICKLE_BED_REACTOR, .6, beds, EquipmentShape.Heading.NORTH,
                com.wormzjl.icheme.science.equipment.ProcessUnit.defaultSupport(Kind.TRICKLE_BED_REACTOR, .6, beds));
        String[] failure = {null};
        Vessel[] reactor = {null};
        long[] id = {0};
        BlockPos[] node = {null};
        int[] left = {0};
        var catalysts = MaterialRuntime.active().catalysts();
        var design = catalysts.designs().get(CatalystItem.REFERENCE).design();
        var other = catalysts.designs().get("cobalt_molybdenum_1994").design();
        try {
            plant.hold();
            reactor[0] = plant.place(shape, 0, 3, 0);
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("reactor build failed", e);
        }
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    var cell = ShapeRasterizer.fluidCell(reactor[0].shape());
                    node[0] = reactor[0].origin().offset(cell.x(), cell.y(), cell.z());
                    var held = world.at(plant.position(node[0])).orElse(null);
                    helper.assertTrue(held != null && held.spec().reactor() != null && world.reactorZones(held.device().id()) > 0, "Waiting for the reactor's unit");
                    id[0] = held.device().id();
                })
                .thenExecute(() -> {
                    if (failure[0] != null) return;
                    if (world.reactorCatalystRefusal(id[0]) != null) {failure[0] = "a stopped, cold reactor refuses: " + world.reactorCatalystRefusal(id[0]);return;}
                    var top = world.reactorCatalyst(id[0], 0);
                    var fresh = CatalystItem.fresh(design, 64);
                    var rest = top.insertItem(0, fresh.copy(), false);
                    int taken = 64 - rest.getCount();
                    IChemE.LOGGER.info("reactor catalyst: the top zone took {} items", taken);
                    if (taken <= 0 || taken >= 64) {failure[0] = "the pilot's top zone took " + taken + " of 64 items";return;}
                    if (world.reactorCatalystItems(id[0], 0) != taken) {failure[0] = "the zone holds " + world.reactorCatalystItems(id[0], 0) + " items, not " + taken;return;}
                    if (top.insertItem(0, CatalystItem.fresh(design, 1), false).getCount() != 1) {failure[0] = "a full zone took one more";return;}
                    if (top.isItemValid(0, CatalystItem.fresh(other, 1))) {failure[0] = "a zone holding one design takes another";return;}
                    var out = top.extractItem(1, 2, false);
                    var state = out.get(ModItems.CATALYST_STATE.get());
                    if (out.getCount() != 2 || !design.equals(out.get(ModItems.CATALYST_DESIGN.get())) || !CatalystStateCodec.normal(CatalystState.fresh(design.delivery() == com.wormzjl.icheme.science.catalyst.CatalystDesign.Delivery.PRESULFIDED ? 1 : 0)).equals(state)) {
                        failure[0] = "unloaded " + out + " at " + state;
                        return;
                    }
                    if (!top.insertItem(0, out, false).isEmpty()) {failure[0] = "the zone did not take its own 2 items back";return;}
                    if ((failure[0] = clicks(helper, world, id[0], node[0], taken)) != null) return;
                    top.extractItem(1, 2, false);
                    left[0] = taken - 2;
                    if (world.reactorCatalystItems(id[0], 0) != left[0]) failure[0] = "the zone holds " + world.reactorCatalystItems(id[0], 0) + " after the unload, not " + left[0];
                })
                .thenExecute(() -> {
                    if (failure[0] != null) {plant.remove();return;}
                    plant.remove();
                    // FR-05: the reactor's removal is queued; nothing enters it now, so nothing is lost with it.
                    var gone = world.reactorCatalyst(id[0], 0);
                    if (gone != null && gone.insertItem(0, CatalystItem.fresh(design, 1), false).getCount() != 1) failure[0] = "a reactor being removed took an item";
                })
                .thenWaitUntil(() -> helper.assertTrue(failure[0] != null || plant.removed(), "Waiting for the reactor to leave"))
                .thenExecute(() -> {
                    plant.release();
                    if (failure[0] != null) {helper.fail(failure[0]);return;}
                    int dropped = 0;
                    var box = new AABB(node[0]).inflate(16); // a drop thrown clear of the cells being removed
                    for (var e : helper.getLevel().getEntitiesOfClass(ItemEntity.class, box)) {
                        ItemStack s = e.getItem();
                        if (CatalystItem.whole(s) && design.equals(s.get(ModItems.CATALYST_DESIGN.get()))) dropped += s.getCount();
                        e.discard();
                    }
                    if (dropped != left[0]) helper.fail("the removed reactor dropped " + dropped + " items, not " + left[0]);
                })
                .thenSucceed();
    }
}
