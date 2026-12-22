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

    /** The heaviest petroleum cut of the network's list below 600 g/mol, pure: the feed's carrier ({@code index} its place). */
    private static double[] oil(int[] index) {
        var catalog = MaterialRuntime.current();
        var list = catalog.requirePackage(com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(catalog));
        var ids = list.components();
        double weight = 0;
        for (int i = 0; i < ids.size(); i++) {
            double m = list.properties().get(i).molecularWeight();
            if ("petroleum_fraction".equals(catalog.name(ids.get(i)).kind()) && m < .6 && m > weight) {
                weight = m;
                index[0] = i;
            }
        }
        var n = new double[ReactorGameTests.pure("Hydrogen").length];
        n[index[0]] = 1;
        return n;
    }

    /**
     * Load, run, unload (W3.3's step, owed since the wear of W3.4 to W3.6): the pilot's zones loaded with presulfided catalyst
     * through the handler, the reactor set to 50 bar on a sour cut and hydrogen at 350 °C until its cycles have laid coke, then
     * its outlet set taken off; every item comes out, and each carries its zone's coke, sulfided share and hours.
     */
    @GameTest(template = "empty", timeoutTicks = 40000, batch = "reactor")
    public static void aBedThatRanUnloadsItemsThatCarryItsWear(GameTestHelper helper) {
        // Clear of the batch's other plants: they stand side by side, 6 blocks apart, and this one's lines are as long as theirs.
        var plant = AssemblyGameTests.plant(helper, helper.absolutePos(new BlockPos(8, 4, 90)), new BlockPos(-8, -3, -18), new BlockPos(32, 22, 14));
        var world = plant.world;
        int beds = UnitDesign.of(Kind.TRICKLE_BED_REACTOR).defaultLength(.6);
        var shape = EquipmentShape.unit(Kind.TRICKLE_BED_REACTOR, .6, beds, EquipmentShape.Heading.NORTH,
                com.wormzjl.icheme.science.equipment.ProcessUnit.defaultSupport(Kind.TRICKLE_BED_REACTOR, .6, beds));
        String[] failure = {null};
        Vessel[] reactor = {null};
        long[] id = {0};
        int[] loaded = {0};
        var design = MaterialRuntime.active().catalysts().designs().get("cobalt_molybdenum_1994").design();
        java.util.function.IntFunction<CatalystState> state = z -> {
            var shown = world.reactorCatalyst(id[0], z).getStackInSlot(1);
            return shown.isEmpty() ? null : shown.get(ModItems.CATALYST_STATE.get());
        };
        try {
            plant.hold();
            reactor[0] = plant.place(shape, 0, 3, 0);
            var v = reactor[0];
            var generator = com.wormzjl.icheme.registry.ModBlocks.FLUID_GENERATOR.get().defaultBlockState();
            var feed = KettleSteamGameTests.line(plant, v, EquipmentShape.Role.FEED, generator);
            var gas = KettleSteamGameTests.line(plant, v, EquipmentShape.Role.HYDROGEN, generator);
            var quench = KettleSteamGameTests.line(plant, v, EquipmentShape.Role.QUENCH, generator);
            var effluent = KettleSteamGameTests.line(plant, v, EquipmentShape.Role.EFFLUENT, com.wormzjl.icheme.registry.ModBlocks.FLUID_VOID.get().defaultBlockState());
            var hydrogen = ReactorGameTests.pure("Hydrogen");
            int[] cut = {0};
            var oil = oil(cut);
            var catalog = MaterialRuntime.current();
            String carrier = catalog.requirePackage(com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(catalog)).components().get(cut[0]);
            TankCharge.run(world, KettleSteamGameTests.id(plant, feed), new com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec(1, 623.15, 51e5, oil)
                    .withContents(java.util.Map.of("sulfur", java.util.Map.of(carrier, .01), "nitrogen", java.util.Map.of(carrier, .002))));
            KettleSteamGameTests.generator(plant, gas, 623.15, 51e5, hydrogen);
            KettleSteamGameTests.generator(plant, quench, 323.15, 52e5, hydrogen);
            KettleSteamGameTests.sink(plant, effluent, 49e5, hydrogen);
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("reactor build failed", e);
        }
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    var cell = ShapeRasterizer.fluidCell(reactor[0].shape());
                    var held = world.at(plant.position(reactor[0].origin().offset(cell.x(), cell.y(), cell.z()))).orElse(null);
                    helper.assertTrue(held != null && held.spec().reactor() != null && world.reactorZones(held.device().id()) > 0, "Waiting for the reactor's unit");
                    id[0] = held.device().id();
                })
                .thenExecute(() -> {
                    if (failure[0] != null) return;
                    for (int z = 0; z < world.reactorZones(id[0]); z++)
                        loaded[0] += 64 - world.reactorCatalyst(id[0], z).insertItem(0, CatalystItem.stack(design, CatalystState.fresh(1), 64), false).getCount();
                    if (loaded[0] <= 0) {failure[0] = "the zones took nothing";return;}
                    // The set and the design, as a sent design and the page's set give them.
                    var r = world.registrations().get(id[0]);
                    var x = r.spec().reactor();
                    var kilograms = new double[x.zones()];
                    for (int z = 0; z < kilograms.length; z++) kilograms[z] = world.reactorCatalystItems(id[0], z) * CatalystItem.KILOGRAMS;
                    world.edit(id[0], r.revision(), r.device(), r.spec().withReactor(new com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Reactor(x.diameter(), x.zoneHeights(), kilograms,
                            x.quenchMask(), x.valveCapacities(), x.wellZones(), x.wellDepths(), true, 50e5, x.quenchSets(), x.inletStep(), x.quenchStep())));
                })
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    var shown = world.reactors().operation().shown(id[0]);
                    var s = state.apply(0);
                    helper.assertTrue(shown != null && shown.converting() && s != null && s.coke() > 0 && s.processHours() > 2, "Waiting for the bed's wear: " + shown + ", zone 1 " + s);
                })
                .thenExecute(() -> {
                    if (failure[0] != null) return;
                    if (!"running".equals(world.reactorCatalystRefusal(id[0]))) {failure[0] = "a running reactor's refusal: " + world.reactorCatalystRefusal(id[0]);return;}
                    if (!world.reactorCatalyst(id[0], 0).extractItem(1, 64, false).isEmpty()) {failure[0] = "a running reactor gave an item";return;}
                    var r = world.registrations().get(id[0]);
                    world.edit(id[0], r.revision(), r.device(), r.spec().withReactor(r.spec().reactor().withSets(0, r.spec().reactor().quenchSets())));
                })
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    helper.assertTrue(world.reactorCatalystRefusal(id[0]) == null, "Waiting for the reactor to stop: " + world.reactorCatalystRefusal(id[0]));
                })
                .thenExecute(() -> {
                    if (failure[0] != null) return;
                    int out = 0;
                    for (int z = 0; z < world.reactorZones(id[0]); z++) {
                        var worn = state.apply(z);
                        IChemE.LOGGER.info("reactor wear: zone {} {} items at {}", z + 1, world.reactorCatalystItems(id[0], z), worn);
                        for (var stack = world.reactorCatalyst(id[0], z).extractItem(1, 64, false); !stack.isEmpty(); stack = world.reactorCatalyst(id[0], z).extractItem(1, 64, false)) {
                            out += stack.getCount();
                            var carried = stack.get(ModItems.CATALYST_STATE.get());
                            if (worn == null || !worn.equals(carried)) failure[0] = "zone " + (z + 1) + " wore to " + worn + ", its item carries " + carried;
                            else if (!(carried.coke() > 0) || !(carried.sulfided() > .99) || !(carried.processHours() > 0)) failure[0] = "zone " + (z + 1) + "'s item carries no wear: " + carried;
                        }
                    }
                    if (failure[0] == null && out != loaded[0]) failure[0] = out + " items out of " + loaded[0] + " in";
                })
                .thenExecute(plant::remove)
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the reactor and its lines to leave"))
                .thenExecute(() -> {
                    plant.release();
                    if (failure[0] != null) helper.fail(failure[0]);
                })
                .thenSucceed();
    }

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
