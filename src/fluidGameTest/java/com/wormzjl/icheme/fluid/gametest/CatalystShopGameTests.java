package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.network.CatalystShopNetwork;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.catalyst.Regeneration;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.inventory.CatalystShopMenu;
import com.wormzjl.icheme.world.item.AdsorbentItem;
import com.wormzjl.icheme.world.item.CatalystItem;
import com.wormzjl.icheme.world.level.block.entity.CatalystShopBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.CatalystShopTags;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The catalyst shop on a world (batch 2026-12-12-catalyst-item-shop, C1; the form of
 * {@code ProcessSimulatorGameTests.aSheetSurvivesAReloadAndRidesInNoUpdateTag}): a real block entity, its menu and a player
 * run the shop's handlers for Save design, Make, Make adsorbent and Regenerate. The made stack carries the design and a fresh state; items of
 * equal design and wear stack, and still do after a save, and one bit apart do not; the burn's output is what {@link Regeneration#burn} gives; the shop
 * keeps its designs and slots through a save and rides in no update tag. Registers nothing; it empties the slots it filled, so
 * the structure's clearing drops no item.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class CatalystShopGameTests {
    private static final BlockPos AT = new BlockPos(1, 1, 1);
    private static final int CONTAINER = 1;

    private CatalystShopGameTests() {
    }

    private static CatalystShopBlockEntity place(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, ModBlocks.CATALYST_SHOP.get());
        return (CatalystShopBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(at));
    }

    /** A player at the shop with its menu open, as the block's own open leaves the server's side. */
    private static ServerPlayer opened(GameTestHelper helper, CatalystShopBlockEntity shop, String name) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
        var at = shop.getBlockPos();
        player.moveTo(at.getX() + .5, at.getY() + 1, at.getZ() + 1.5);
        player.containerMenu = new CatalystShopMenu(CONTAINER, player.getInventory(), ContainerLevelAccess.create(helper.getLevel(), at), at, shop.slots());
        return player;
    }

    private static void empty(CatalystShopBlockEntity shop) {
        for (int k = 0; k < CatalystShopBlockEntity.SLOTS; k++) shop.slots().setStackInSlot(k, ItemStack.EMPTY);
    }

    private static CatalystDesign reference() {
        return MaterialRuntime.active().catalysts().designs().get(CatalystItem.REFERENCE).design();
    }

    private static CatalystDesign delivered(CatalystDesign d, CatalystDesign.Delivery delivery) {
        return new CatalystDesign(d.name(), d.form(), d.sizeMetres(), d.lengthRatio(), d.support(), d.poreVolume(), d.poreDiameterMetres(), d.macroporeShare(),
                d.loadings(), d.additives(), d.preparation(), d.zeolite(), delivery, d.texture());
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "catalyst")
    public static void theShopMakesAndRegeneratesAndKeepsItsDesigns(GameTestHelper helper) {
        var shop = place(helper, AT);
        var player = opened(helper, shop, "catalyst-maker");
        var registries = helper.getLevel().registryAccess();
        try {
            helper.assertTrue(player.containerMenu.stillValid(player), "The menu is not valid at the shop");
            var design = reference();

            // Save design: two kept, one deleted.
            // What the server sends, recorded: a fake player drops its packets. A Save, and a Delete, is followed by the shop's
            // list to the player on its own container; a refused Delete sends the refusal alone (C2's design list).
            var sent = new java.util.ArrayList<net.minecraft.network.protocol.common.custom.CustomPacketPayload>();
            var before = CatalystShopNetwork.sendThrough((to, payload) -> { if (to == player) sent.add(payload); });
            List<CatalystShopTags.Entry> one = List.of(new CatalystShopTags.Entry("Reference", design));
            try {
                CatalystShopNetwork.receive(player, new CatalystShopNetwork.SaveDesign(CONTAINER, "Reference", design));
                helper.assertTrue(sent.equals(List.of(new CatalystShopNetwork.Answer(CONTAINER, true, CatalystShopNetwork.SAVED, ""),
                        new CatalystShopNetwork.Designs(CONTAINER, one))), "A Save sent " + sent);
                sent.clear();
                CatalystShopNetwork.receive(player, new CatalystShopNetwork.SaveDesign(CONTAINER, "Spare", design));
                sent.clear();
                CatalystShopNetwork.receive(player, new CatalystShopNetwork.DeleteDesign(CONTAINER, "Spare"));
                helper.assertTrue(sent.equals(List.of(new CatalystShopNetwork.Answer(CONTAINER, true, CatalystShopNetwork.DELETED, ""),
                        new CatalystShopNetwork.Designs(CONTAINER, one))), "A Delete sent " + sent);
                sent.clear();
                CatalystShopNetwork.receive(player, new CatalystShopNetwork.DeleteDesign(CONTAINER, "Missing"));
                helper.assertTrue(sent.size() == 1 && sent.getFirst() instanceof CatalystShopNetwork.Answer a && !a.ok(), "A refused Delete sent " + sent);
            } finally {
                CatalystShopNetwork.sendThrough(before);
            }
            helper.assertTrue(shop.designs().equals(List.of(new CatalystShopTags.Entry("Reference", design))), "The shop keeps " + shop.designs());

            // Make: ten presulfided items in the output.
            CatalystShopNetwork.receive(player, new CatalystShopNetwork.Make(CONTAINER, delivered(design, CatalystDesign.Delivery.PRESULFIDED), 10));
            var made = shop.slots().getStackInSlot(CatalystShopBlockEntity.OUTPUT);
            var presulfided = delivered(design, CatalystDesign.Delivery.PRESULFIDED);
            helper.assertTrue(made.getCount() == 10, "Made " + made.getCount() + " items");
            helper.assertTrue(presulfided.equals(made.get(ModItems.CATALYST_DESIGN.get())), "The made design");
            helper.assertTrue(CatalystState.fresh(1).equals(made.get(ModItems.CATALYST_STATE.get())), "The made state");
            // A second Make is refused while the output holds items.
            CatalystShopNetwork.receive(player, new CatalystShopNetwork.Make(CONTAINER, design, 3));
            helper.assertTrue(shop.slots().getStackInSlot(CatalystShopBlockEntity.OUTPUT).getCount() == 10, "A Make overwrote the output");
            // By value: items of the same design and state stack, also after a save of each.
            helper.assertTrue(ItemStack.isSameItemSameComponents(made, CatalystItem.fresh(presulfided, 1)), "Equal catalysts do not stack");
            var saved = ItemStack.parse(registries, made.save(registries)).orElseThrow();
            helper.assertTrue(ItemStack.isSameItemSameComponents(made, saved) && saved.getCount() == 10, "A saved catalyst does not stack with its own");

            // Equal wear stacks, also after a save; wear one bit apart in the mouth's share does not; a burn's output is what the burn gives.
            var worn = new CatalystState(.151, .011, .021, .004, .0234, 0, 1, 2000.25);
            var wornStack = CatalystItem.stack(presulfided, worn, 1);
            var savedWorn = ItemStack.parse(registries, wornStack.save(registries)).orElseThrow();
            helper.assertTrue(ItemStack.isSameItemSameComponents(wornStack, CatalystItem.stack(presulfided, worn, 1))
                    && ItemStack.isSameItemSameComponents(wornStack, savedWorn), "Equal wear does not stack");
            var bit = new CatalystState(.151, .011, .021, .004, Math.nextUp(.0234), 0, 1, 2000.25);
            helper.assertTrue(!ItemStack.isSameItemSameComponents(wornStack, CatalystItem.stack(presulfided, bit, 1)), "Wear one bit apart stacks");
            shop.slots().setStackInSlot(CatalystShopBlockEntity.OUTPUT, ItemStack.EMPTY);
            shop.slots().setStackInSlot(CatalystShopBlockEntity.INPUT, CatalystItem.stack(presulfided, worn, 6));
            CatalystShopNetwork.receive(player, new CatalystShopNetwork.Regenerate(CONTAINER));
            var pellet = Pellet.of(presulfided, MaterialRuntime.active().catalysts());
            var burnt = Regeneration.burn(pellet, CatalystItem.stack(presulfided, worn, 1).get(ModItems.CATALYST_STATE.get()),
                    CatalystShopNetwork.BURN_KELVIN, CatalystShopNetwork.BURN_HOURS);
            var out = shop.slots().getStackInSlot(CatalystShopBlockEntity.OUTPUT);
            helper.assertTrue(shop.slots().getStackInSlot(CatalystShopBlockEntity.INPUT).isEmpty(), "The input was not taken");
            helper.assertTrue(out.getCount() == 6 && ItemStack.isSameItemSameComponents(out, CatalystItem.stack(burnt.design(), burnt.state(), 1)),
                    "The burnt stack: " + out.get(ModItems.CATALYST_STATE.get()));
            var state = out.get(ModItems.CATALYST_STATE.get());
            helper.assertTrue(state.coke() == 0 && state.sulfided() == 0 && state.metal() > 0 && state.processHours() == 2000.25, "The burn's state: " + state);
            // A Regenerate with an empty input changes nothing.
            CatalystShopNetwork.receive(player, new CatalystShopNetwork.Regenerate(CONTAINER));
            helper.assertTrue(shop.slots().getStackInSlot(CatalystShopBlockEntity.OUTPUT).getCount() == 6, "An empty Regenerate moved the output");

            // The designs and slots survive a save and ride in no update tag.
            var tag = shop.saveWithFullMetadata(registries);
            helper.assertTrue(shop.getUpdateTag(registries).isEmpty() && shop.getUpdatePacket() == null, "The shop rides in an update");
            var fresh = place(helper, AT.above());
            try {
                fresh.loadWithComponents(tag, registries);
                helper.assertTrue(shop.designs().equals(fresh.designs()), "The designs did not survive: " + fresh.designs());
                helper.assertTrue(ItemStack.matches(out, fresh.slots().getStackInSlot(CatalystShopBlockEntity.OUTPUT)), "The output slot did not survive");
            } finally {
                empty(fresh);
            }
        } finally {
            empty(shop);
            player.containerMenu = player.inventoryMenu;
        }
        helper.succeed();
    }

    /** A burn returns a chelated catalyst standard (no rejuvenation), so a regenerated chelated item does not stack with a fresh chelated one. */
    @GameTest(template = "empty", timeoutTicks = 20, batch = "catalyst")
    public static void aRegeneratedChelatedCatalystIsStandard(GameTestHelper helper) {
        var shop = place(helper, AT);
        var player = opened(helper, shop, "catalyst-burner");
        try {
            var d = reference();
            var chelated = new CatalystDesign(d.name(), d.form(), d.sizeMetres(), d.lengthRatio(), d.support(), d.poreVolume(), d.poreDiameterMetres(), d.macroporeShare(),
                    d.loadings(), d.additives(), CatalystDesign.Preparation.CHELATED, d.zeolite(), d.delivery(), d.texture());
            shop.slots().setStackInSlot(CatalystShopBlockEntity.INPUT, CatalystItem.stack(chelated, new CatalystState(.1, .005, .01, .002, .1, 0, 1, 500), 4));
            CatalystShopNetwork.receive(player, new CatalystShopNetwork.Regenerate(CONTAINER));
            var out = shop.slots().getStackInSlot(CatalystShopBlockEntity.OUTPUT);
            helper.assertTrue(out.getCount() == 4, "Regenerated " + out.getCount() + " items");
            var design = out.get(ModItems.CATALYST_DESIGN.get());
            helper.assertTrue(design != null && design.preparation() == CatalystDesign.Preparation.STANDARD, "The burnt design is " + design);
            helper.assertTrue(!ItemStack.isSameItemSameComponents(out, CatalystItem.fresh(chelated, 1)), "A regenerated chelated item stacks with a fresh chelated one");
        } finally {
            empty(shop);
            player.containerMenu = player.inventoryMenu;
        }
        helper.succeed();
    }

    /** A handler on another container, or a player away from the shop, changes nothing. */
    @GameTest(template = "empty", timeoutTicks = 20, batch = "catalyst")
    public static void aPlayerWithoutTheShopOpenChangesNothing(GameTestHelper helper) {
        var shop = place(helper, AT);
        var player = opened(helper, shop, "catalyst-stranger");
        try {
            CatalystShopNetwork.receive(player, new CatalystShopNetwork.Make(CONTAINER + 1, reference(), 1));
            CatalystShopNetwork.receive(player, new CatalystShopNetwork.SaveDesign(CONTAINER + 1, "Other", reference()));
            helper.assertTrue(shop.slots().getStackInSlot(CatalystShopBlockEntity.OUTPUT).isEmpty() && shop.designs().isEmpty(), "Another container reached the shop");
            var at = shop.getBlockPos();
            player.moveTo(at.getX() + 40.5, at.getY() + 1, at.getZ() + .5);
            CatalystShopNetwork.receive(player, new CatalystShopNetwork.Make(CONTAINER, reference(), 1));
            helper.assertTrue(shop.slots().getStackInSlot(CatalystShopBlockEntity.OUTPUT).isEmpty(), "A player away from the shop made items");
        } finally {
            empty(shop);
            player.containerMenu = player.inventoryMenu;
        }
        helper.succeed();
    }

    /** Make adsorbent (batch 2026-12-25-pressure-swing-adsorption, C): each record's item in the count asked for; a refused one, or one from a player without the shop open, changes nothing. */
    @GameTest(template = "empty", timeoutTicks = 20, batch = "catalyst")
    public static void theShopMakesEachAdsorbent(GameTestHelper helper) {
        var shop = place(helper, AT);
        var player = opened(helper, shop, "adsorbent-maker");
        var sent = new java.util.ArrayList<net.minecraft.network.protocol.common.custom.CustomPacketPayload>();
        var before = CatalystShopNetwork.sendThrough((to, payload) -> { if (to == player) sent.add(payload); });
        try {
            var ids = MaterialRuntime.active().adsorbents().adsorbents().keySet();
            helper.assertTrue(ids.size() == 3, "The adsorbents: " + ids);
            for (var id : ids) {
                int count = id.equals("zeolite_13x") ? 1 : CatalystShopNetwork.MOST_MADE;
                CatalystShopNetwork.receive(player, new CatalystShopNetwork.MakeAdsorbent(CONTAINER, id, count));
                var made = shop.slots().getStackInSlot(CatalystShopBlockEntity.OUTPUT);
                helper.assertTrue(made.getCount() == count && id.equals(AdsorbentItem.id(made)) && ItemStack.isSameItemSameComponents(made, AdsorbentItem.stack(id, 1)), "Made " + made + " of " + id);
                helper.assertTrue(sent.equals(List.of(new CatalystShopNetwork.Answer(CONTAINER, true, CatalystShopNetwork.ADSORBENT_MADE, ""))), "The answer to " + id + ": " + sent);
                sent.clear();
                // The output is taken: a second Make is refused and leaves the items.
                CatalystShopNetwork.receive(player, new CatalystShopNetwork.MakeAdsorbent(CONTAINER, id, 2));
                helper.assertTrue(shop.slots().getStackInSlot(CatalystShopBlockEntity.OUTPUT).getCount() == count, "A Make overwrote the output");
                refused(helper, sent, CatalystShopNetwork.OUTPUT_TAKEN);
                empty(shop);
            }
            CatalystShopNetwork.receive(player, new CatalystShopNetwork.MakeAdsorbent(CONTAINER, "no_such_adsorbent", 1));
            refused(helper, sent, CatalystShopNetwork.NO_ADSORBENT);
            for (int count : new int[]{0, CatalystShopNetwork.MOST_MADE + 1}) {
                CatalystShopNetwork.receive(player, new CatalystShopNetwork.MakeAdsorbent(CONTAINER, "activated_carbon", count));
                refused(helper, sent, CatalystShopNetwork.COUNT);
            }
            CatalystShopNetwork.receive(player, new CatalystShopNetwork.MakeAdsorbent(CONTAINER + 1, "activated_carbon", 1));
            refused(helper, sent, CatalystShopNetwork.NOT_OPEN);
            player.containerMenu = player.inventoryMenu;
            CatalystShopNetwork.receive(player, new CatalystShopNetwork.MakeAdsorbent(CONTAINER, "activated_carbon", 1));
            refused(helper, sent, CatalystShopNetwork.NOT_OPEN);
            helper.assertTrue(shop.slots().getStackInSlot(CatalystShopBlockEntity.OUTPUT).isEmpty(), "A refused Make filled the output");
            helper.succeed();
        } finally {
            CatalystShopNetwork.sendThrough(before);
            player.containerMenu = player.inventoryMenu;
            empty(shop);
        }
    }

    /** One refusal of {@code key} was sent; the record is cleared. */
    private static void refused(GameTestHelper helper, List<net.minecraft.network.protocol.common.custom.CustomPacketPayload> sent, String key) {
        helper.assertTrue(sent.size() == 1 && sent.getFirst() instanceof CatalystShopNetwork.Answer a && !a.ok() && a.key().equals(key), "Not refused as " + key + ": " + sent);
        sent.clear();
    }
}
