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
                    left[0] = taken - 2;
                    if (world.reactorCatalystItems(id[0], 0) != left[0]) failure[0] = "the zone holds " + world.reactorCatalystItems(id[0], 0) + " after the unload, not " + left[0];
                })
                .thenExecute(() -> {
                    if (failure[0] != null) return;
                    plant.remove();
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
