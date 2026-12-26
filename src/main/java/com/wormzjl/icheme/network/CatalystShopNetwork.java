package com.wormzjl.icheme.network;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.catalyst.CatalystCatalog;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.catalyst.Regeneration;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.inventory.CatalystShopMenu;
import com.wormzjl.icheme.world.item.CatalystDesignCodec;
import com.wormzjl.icheme.world.item.CatalystItem;
import com.wormzjl.icheme.world.level.block.entity.CatalystShopBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.CatalystShopTags;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.HandlerThread;
import org.jetbrains.annotations.Nullable;

/**
 * Between a catalyst shop and the player at it (batch 2026-12-12-catalyst-item-shop, C1.5, and C2's design list; the design
 * route of the {@code gui-creation} skill's server actions): Save design, Delete design, Make and Regenerate, each handled at once on the
 * main thread, since the shop touches no process state, and answered on every path with one {@link Answer}. Each handler
 * finds the player's open shop menu on that container, still valid, and a player who may build; it builds the result on the
 * server from what the client sent ({@link CatalystDesign#checked}, the catalog's records, {@link Pellet#of}) and answers a
 * refusal with its reason. An accepted Save or Delete is followed by {@link Designs}, the shop's list, to every player who
 * has the shop open; the menu's opening data carries the list too. Wire format: no compatibility work.
 */
public final class CatalystShopNetwork {
    /** The longest answer detail and the longest key on the wire. */
    private static final int MAX_KEY = 64, MAX_DETAIL = 256;
    /** The most items one Make makes: one stack. */
    public static final int MOST_MADE = 64;
    /** The shop's burn, K and h: {@link Regeneration#SHOP_KELVIN} and {@link Regeneration#SHOP_HOURS}. */
    public static final double BURN_KELVIN = Regeneration.SHOP_KELVIN, BURN_HOURS = Regeneration.SHOP_HOURS;
    /** Answer keys, under {@code message.icheme.catalyst_shop.}. */
    public static final String SAVED = "saved", DELETED = "deleted", MADE = "made", REGENERATED = "regenerated", NOT_OPEN = "not_open", REFUSED = "refused",
            FULL = "full", NO_DESIGN = "no_design", COUNT = "count", OUTPUT_TAKEN = "output_taken", INPUT_EMPTY = "input_empty", SPENT = "spent",
            ADSORBENT_MADE = "adsorbent_made", NO_ADSORBENT = "no_adsorbent";
    /** The longest adsorbent id on the wire. */
    public static final int LONGEST_ADSORBENT = 64;

    private CatalystShopNetwork() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(NetworkProtocol.VERSION).executesOn(HandlerThread.MAIN);
        registrar.playToServer(SaveDesign.TYPE, SaveDesign.STREAM_CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer s) receive(s, p); });
        registrar.playToServer(DeleteDesign.TYPE, DeleteDesign.STREAM_CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer s) receive(s, p); });
        registrar.playToServer(Make.TYPE, Make.STREAM_CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer s) receive(s, p); });
        registrar.playToServer(MakeAdsorbent.TYPE, MakeAdsorbent.STREAM_CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer s) receive(s, p); });
        registrar.playToServer(Regenerate.TYPE, Regenerate.STREAM_CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer s) receive(s, p); });
        registrar.playToClient(Answer.TYPE, Answer.STREAM_CODEC, CatalystShopNetwork::answer);
        registrar.playToClient(Designs.TYPE, Designs.STREAM_CODEC, CatalystShopNetwork::designs);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, path);
    }

    private static String readName(FriendlyByteBuf b) {
        return b.readUtf(CatalystDesign.LONGEST_NAME);
    }

    private static CatalystDesign readDesign(FriendlyByteBuf b) {
        try {
            return CatalystDesignCodec.STREAM_CODEC.decode(b);
        } catch (RuntimeException invalid) {
            throw new DecoderException(invalid.getMessage(), invalid);
        }
    }

    /**
     * The shop's designs on the wire, in the menu's opening data and in {@link Designs}: at most {@link CatalystShopTags#MOST}
     * entries, each a name and a design {@link CatalystDesign#checked} takes. A longer list or a refused entry fails the
     * write and the read alike.
     */
    public static void writeEntries(FriendlyByteBuf b, java.util.List<CatalystShopTags.Entry> entries) {
        if (entries.size() > CatalystShopTags.MOST) throw new io.netty.handler.codec.EncoderException("designs: at most " + CatalystShopTags.MOST + ", got " + entries.size());
        b.writeVarInt(entries.size());
        for (var e : entries) {
            try {
                CatalystDesign.checked(e.design());
            } catch (IllegalArgumentException refused) {
                throw new io.netty.handler.codec.EncoderException("designs: " + e.name() + ": " + refused.getMessage(), refused);
            }
            b.writeUtf(e.name(), CatalystDesign.LONGEST_NAME);
            CatalystDesignCodec.STREAM_CODEC.encode(b, e.design());
        }
    }

    /** The designs {@link #writeEntries} wrote; a list over the most or a refused entry is a decode error. */
    public static java.util.List<CatalystShopTags.Entry> readEntries(FriendlyByteBuf b) {
        int n = b.readVarInt();
        if (n < 0 || n > CatalystShopTags.MOST) throw new DecoderException("designs: at most " + CatalystShopTags.MOST + ", got " + n);
        var out = new java.util.ArrayList<CatalystShopTags.Entry>(n);
        for (int i = 0; i < n; i++) {
            String name = readName(b);
            var design = readDesign(b);
            try {
                out.add(new CatalystShopTags.Entry(name, CatalystDesign.checked(design)));
            } catch (IllegalArgumentException refused) {
                throw new DecoderException("designs: " + name + ": " + refused.getMessage(), refused);
            }
        }
        return java.util.List.copyOf(out);
    }

    /** The designs of the shop open on {@code container}: after every accepted Save and Delete, to each player who has it open. */
    public record Designs(int container, java.util.List<CatalystShopTags.Entry> entries) implements CustomPacketPayload {
        public static final Type<Designs> TYPE = new Type<>(id("catalyst_shop_designs"));
        public static final StreamCodec<FriendlyByteBuf, Designs> STREAM_CODEC = StreamCodec.of(
                (b, p) -> { b.writeVarInt(p.container); writeEntries(b, p.entries); },
                b -> new Designs(b.readVarInt(), readEntries(b)));

        public Designs {
            entries = java.util.List.copyOf(entries);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Keep {@code design} on the shop under {@code name}, in place of a design of that name. */
    public record SaveDesign(int container, String name, CatalystDesign design) implements CustomPacketPayload {
        public static final Type<SaveDesign> TYPE = new Type<>(id("catalyst_shop_save"));
        public static final StreamCodec<FriendlyByteBuf, SaveDesign> STREAM_CODEC = StreamCodec.of(
                (b, p) -> { b.writeVarInt(p.container); b.writeUtf(p.name, CatalystDesign.LONGEST_NAME); CatalystDesignCodec.STREAM_CODEC.encode(b, p.design); },
                b -> new SaveDesign(b.readVarInt(), readName(b), readDesign(b)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Remove the design named {@code name} from the shop. */
    public record DeleteDesign(int container, String name) implements CustomPacketPayload {
        public static final Type<DeleteDesign> TYPE = new Type<>(id("catalyst_shop_delete"));
        public static final StreamCodec<FriendlyByteBuf, DeleteDesign> STREAM_CODEC = StreamCodec.of(
                (b, p) -> { b.writeVarInt(p.container); b.writeUtf(p.name, CatalystDesign.LONGEST_NAME); },
                b -> new DeleteDesign(b.readVarInt(), readName(b)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Make {@code count} fresh items of {@code design}, delivered as it says, into the empty output slot; no cost. */
    public record Make(int container, CatalystDesign design, int count) implements CustomPacketPayload {
        public static final Type<Make> TYPE = new Type<>(id("catalyst_shop_make"));
        public static final StreamCodec<FriendlyByteBuf, Make> STREAM_CODEC = StreamCodec.of(
                (b, p) -> { b.writeVarInt(p.container); CatalystDesignCodec.STREAM_CODEC.encode(b, p.design); b.writeVarInt(p.count); },
                b -> new Make(b.readVarInt(), readDesign(b), b.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Make {@code count} items of the adsorbent {@code adsorbent}, a record's id, into the empty output slot; no cost (batch 2026-12-25-pressure-swing-adsorption, C). */
    public record MakeAdsorbent(int container, String adsorbent, int count) implements CustomPacketPayload {
        public static final Type<MakeAdsorbent> TYPE = new Type<>(id("catalyst_shop_make_adsorbent"));
        public static final StreamCodec<FriendlyByteBuf, MakeAdsorbent> STREAM_CODEC = StreamCodec.of(
                (b, p) -> { b.writeVarInt(p.container); b.writeUtf(p.adsorbent, LONGEST_ADSORBENT); b.writeVarInt(p.count); },
                b -> new MakeAdsorbent(b.readVarInt(), b.readUtf(LONGEST_ADSORBENT), b.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Burn the input stack at the shop's conditions into the empty output slot. */
    public record Regenerate(int container) implements CustomPacketPayload {
        public static final Type<Regenerate> TYPE = new Type<>(id("catalyst_shop_regenerate"));
        public static final StreamCodec<FriendlyByteBuf, Regenerate> STREAM_CODEC = StreamCodec.of((b, p) -> b.writeVarInt(p.container), b -> new Regenerate(b.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** What became of an action: done or refused, a key under {@code message.icheme.catalyst_shop.}, and the refusal's own words where it has them. */
    public record Answer(int container, boolean ok, String key, String detail) implements CustomPacketPayload {
        public static final Type<Answer> TYPE = new Type<>(id("catalyst_shop_answer"));
        public static final StreamCodec<FriendlyByteBuf, Answer> STREAM_CODEC = StreamCodec.of(
                (b, a) -> { b.writeVarInt(a.container); b.writeBoolean(a.ok); b.writeUtf(a.key, MAX_KEY); b.writeUtf(a.detail, MAX_DETAIL); },
                b -> new Answer(b.readVarInt(), b.readBoolean(), b.readUtf(MAX_KEY), b.readUtf(MAX_DETAIL)));

        static Answer done(int container, String key) {
            return new Answer(container, true, key, "");
        }

        static Answer refused(int container, String key, String why) {
            String detail = why == null ? "" : why;
            return new Answer(container, false, key, detail.substring(0, Math.min(detail.length(), MAX_DETAIL)));
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---- Server ----

    /** The shop of {@code player}'s menu on {@code container}, still valid, the player one who may build; else null, the refusal answered. */
    private static @Nullable CatalystShopBlockEntity shop(ServerPlayer player, int container) {
        CatalystShopBlockEntity shop = null;
        if (player.containerMenu instanceof CatalystShopMenu menu && menu.containerId == container && menu.stillValid(player) && player.mayBuild() && !player.isSpectator())
            shop = menu.shop(player);
        if (shop == null) reply(player, Answer.refused(container, NOT_OPEN, ""));
        return shop;
    }

    private static void reply(ServerPlayer player, Answer answer) {
        sender.accept(player, answer);
    }

    /** Where the server's answers and lists go: the player's connection; a GameTest records them instead. */
    private static java.util.function.BiConsumer<ServerPlayer, CustomPacketPayload> sender = PacketDistributor::sendToPlayer;

    /**
     * Sends the server's packets through {@code to} and returns the sender before it. The catalyst GameTests use it: NeoForge's
     * {@code FakePlayer} drops every packet sent to it, so the sends are seen only here.
     */
    public static java.util.function.BiConsumer<ServerPlayer, CustomPacketPayload> sendThrough(java.util.function.BiConsumer<ServerPlayer, CustomPacketPayload> to) {
        var before = sender;
        sender = java.util.Objects.requireNonNull(to);
        return before;
    }

    /** {@code design} checked again on the server: its ranges, the records it names and the pellet it makes; a refusal throws with its reason. */
    static CatalystDesign checked(CatalystDesign design, CatalystCatalog catalog) {
        CatalystDesign.checked(design);
        CatalystCatalog.check(design, catalog.supports(), catalog.phases());
        Pellet.of(design, catalog);
        return design;
    }

    /** Save design from {@code player}. */
    public static void receive(ServerPlayer player, SaveDesign save) {
        var shop = shop(player, save.container);
        if (shop == null) return;
        try {
            var entry = new CatalystShopTags.Entry(save.name, checked(save.design, MaterialRuntime.active().catalysts()));
            boolean saved = shop.saveDesign(entry);
            reply(player, saved ? Answer.done(save.container, SAVED) : Answer.refused(save.container, FULL, Integer.toString(CatalystShopTags.MOST)));
            if (saved) designs(player, shop);
        } catch (IllegalArgumentException refused) {
            reply(player, Answer.refused(save.container, REFUSED, refused.getMessage()));
        }
    }

    /** Delete design from {@code player}. */
    public static void receive(ServerPlayer player, DeleteDesign delete) {
        var shop = shop(player, delete.container);
        if (shop == null) return;
        boolean deleted = shop.deleteDesign(delete.name);
        reply(player, deleted ? Answer.done(delete.container, DELETED) : Answer.refused(delete.container, NO_DESIGN, delete.name));
        if (deleted) designs(player, shop);
    }

    /** The shop's designs to every player whose open menu is this shop's ({@link #followers}). */
    private static void designs(ServerPlayer from, CatalystShopBlockEntity shop) {
        for (var follower : followers(from, shop)) sender.accept(follower.getKey(), follower.getValue());
    }

    /**
     * What an accepted Save or Delete sends: to {@code from} and every other player whose open menu is this shop's, the shop's
     * list on that player's own container.
     */
    public static java.util.List<java.util.Map.Entry<ServerPlayer, Designs>> followers(ServerPlayer from, CatalystShopBlockEntity shop) {
        var players = new java.util.LinkedHashSet<ServerPlayer>();
        players.add(from);
        var server = from.getServer();
        if (server != null) players.addAll(server.getPlayerList().getPlayers());
        var out = new java.util.ArrayList<java.util.Map.Entry<ServerPlayer, Designs>>();
        for (var player : players)
            if (player.level() == shop.getLevel() && player.containerMenu instanceof CatalystShopMenu menu && menu.position().equals(shop.getBlockPos()))
                out.add(java.util.Map.entry(player, new Designs(menu.containerId, shop.designs())));
        return out;
    }

    /** {@link #shop} where it can make {@code count} items now: 1 to {@link #MOST_MADE}, its output slot empty; else null, the refusal answered. */
    private static @Nullable CatalystShopBlockEntity making(ServerPlayer player, int container, int count) {
        var shop = shop(player, container);
        if (shop == null) return null;
        if (count < 1 || count > MOST_MADE) {
            reply(player, Answer.refused(container, COUNT, Integer.toString(count)));
            return null;
        }
        if (!shop.slots().getStackInSlot(CatalystShopBlockEntity.OUTPUT).isEmpty()) {
            reply(player, Answer.refused(container, OUTPUT_TAKEN, ""));
            return null;
        }
        return shop;
    }

    /** Make adsorbent from {@code player}: an adsorbent of the server's own records, into the empty output slot. */
    public static void receive(ServerPlayer player, MakeAdsorbent make) {
        var shop = making(player, make.container, make.count);
        if (shop == null) return;
        if (!MaterialRuntime.active().adsorbents().adsorbents().containsKey(make.adsorbent)) {
            reply(player, Answer.refused(make.container, NO_ADSORBENT, make.adsorbent));
            return;
        }
        shop.slots().setStackInSlot(CatalystShopBlockEntity.OUTPUT, com.wormzjl.icheme.world.item.AdsorbentItem.stack(make.adsorbent, make.count));
        reply(player, Answer.done(make.container, ADSORBENT_MADE));
    }

    /** Make from {@code player}: the server checks the design and makes the items; the output slot must be empty. */
    public static void receive(ServerPlayer player, Make make) {
        var shop = making(player, make.container, make.count);
        if (shop == null) return;
        try {
            var made = CatalystItem.fresh(checked(make.design, MaterialRuntime.active().catalysts()), make.count);
            shop.slots().setStackInSlot(CatalystShopBlockEntity.OUTPUT, made);
            reply(player, Answer.done(make.container, MADE));
        } catch (IllegalArgumentException refused) {
            reply(player, Answer.refused(make.container, REFUSED, refused.getMessage()));
        }
    }

    /**
     * Regenerate from {@code player}: the whole input stack burnt by {@link Regeneration#burn} at {@link #BURN_KELVIN} for
     * {@link #BURN_HOURS} into the empty output slot, its design as the burn leaves it (a chelated preparation comes back
     * standard). A spent catalyst (its pore mouth closed) is refused and stays in the input.
     */
    public static void receive(ServerPlayer player, Regenerate regenerate) {
        var shop = shop(player, regenerate.container);
        if (shop == null) return;
        var slots = shop.slots();
        ItemStack input = slots.getStackInSlot(CatalystShopBlockEntity.INPUT);
        if (!CatalystItem.whole(input)) {
            reply(player, Answer.refused(regenerate.container, INPUT_EMPTY, ""));
            return;
        }
        if (!slots.getStackInSlot(CatalystShopBlockEntity.OUTPUT).isEmpty()) {
            reply(player, Answer.refused(regenerate.container, OUTPUT_TAKEN, ""));
            return;
        }
        try {
            var catalog = MaterialRuntime.active().catalysts();
            var design = checked(input.get(com.wormzjl.icheme.registry.ModItems.CATALYST_DESIGN.get()), catalog);
            var state = input.get(com.wormzjl.icheme.registry.ModItems.CATALYST_STATE.get());
            var pellet = Pellet.of(design, catalog);
            if (Regeneration.spent(pellet, state, Regeneration.freeCarrier(MaterialRuntime.active().reactions()))) {
                reply(player, Answer.refused(regenerate.container, SPENT, ""));
                return;
            }
            var burnt = Regeneration.burn(pellet, state, BURN_KELVIN, BURN_HOURS);
            var out = CatalystItem.stack(burnt.design(), burnt.state(), input.getCount());
            slots.setStackInSlot(CatalystShopBlockEntity.INPUT, ItemStack.EMPTY);
            slots.setStackInSlot(CatalystShopBlockEntity.OUTPUT, out);
            reply(player, Answer.done(regenerate.container, REGENERATED));
        } catch (IllegalArgumentException refused) {
            reply(player, Answer.refused(regenerate.container, REFUSED, refused.getMessage()));
        }
    }

    // ---- Client: none of this names a client class, so a dedicated server loads it ----

    /** An answer to the open shop goes to its menu; a refusal to a screen that closed meanwhile goes to the chat. */
    private static void answer(Answer answer, IPayloadContext context) {
        if (context.player().containerMenu instanceof CatalystShopMenu menu && menu.containerId == answer.container) menu.answered(answer);
        else if (!answer.ok) context.player().displayClientMessage(Component.translatable("message.icheme.catalyst_shop." + answer.key, answer.detail), false);
    }

    /** The shop's designs to its open menu; a list for a menu that closed meanwhile is dropped. */
    private static void designs(Designs designs, IPayloadContext context) {
        if (context.player().containerMenu instanceof CatalystShopMenu menu && menu.containerId == designs.container) menu.designs(designs.entries);
    }

    public static void sendSave(int container, String name, CatalystDesign design) {
        PacketDistributor.sendToServer(new SaveDesign(container, name.substring(0, Math.min(name.length(), CatalystDesign.LONGEST_NAME)), design));
    }

    public static void sendDelete(int container, String name) {
        PacketDistributor.sendToServer(new DeleteDesign(container, name));
    }

    public static void sendMake(int container, CatalystDesign design, int count) {
        PacketDistributor.sendToServer(new Make(container, design, count));
    }

    public static void sendMakeAdsorbent(int container, String adsorbent, int count) {
        PacketDistributor.sendToServer(new MakeAdsorbent(container, adsorbent, count));
    }

    public static void sendRegenerate(int container) {
        PacketDistributor.sendToServer(new Regenerate(container));
    }
}
