package com.wormzjl.icheme.network;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.MachinePresentation;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.SubstationView;
import com.wormzjl.icheme.world.inventory.SubstationMenu;
import io.netty.handler.codec.DecoderException;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.jetbrains.annotations.Nullable;

/**
 * The electrical substation's page (batch 2026-12-01-control-system, brief 18, step 6), on the machine pages' registrar
 * ({@link MachineNetwork#register}): display only, so no protocol number of its own (owner rule, 2026-11-18). An open page
 * is a session of the machine pages' presentation ({@link MachinePresentation}) over {@link SubstationView}: opening it
 * replays the unit's last published view; the 100-tick buckets, which fall on the electric stores' cadence in the same
 * engine tick, publish the next. A view crosses the wire in SI. The page's Datasheet push button opens the structure's
 * datasheet; nothing it sends changes the plant.
 */
public final class SubstationNetwork {
    private static final Map<MinecraftServer, MachinePresentation<SubstationMenu, SubstationView>> SERVERS = new IdentityHashMap<>();

    private SubstationNetwork() {
    }

    /** A view on the wire: unit, rated power W, capacity J, content J, net power to the circuit W, then the three alarms. */
    public static final StreamCodec<RegistryFriendlyByteBuf, SubstationView> VIEW = StreamCodec.of((b, v) -> {
        b.writeLong(v.unit());
        for (double d : new double[]{v.ratedPower(), v.capacity(), v.stored(), v.power()}) b.writeDouble(d);
        b.writeBoolean(v.noPower());
        b.writeBoolean(v.levelLow());
        b.writeBoolean(v.overCapacity());
    }, b -> {
        try {
            return new SubstationView(b.readLong(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readBoolean(), b.readBoolean(), b.readBoolean());
        } catch (IllegalArgumentException invalid) {
            throw new DecoderException(invalid.getMessage());
        }
    });

    /** Server to client: the page in container {@code container} gets {@code view}. */
    public record StatePayload(int container, SubstationView view) implements CustomPacketPayload {
        public static final Type<StatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "substation_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StatePayload> STREAM_CODEC = StreamCodec.of((b, p) -> {
            b.writeVarInt(p.container);
            VIEW.encode(b, p.view);
        }, b -> new StatePayload(b.readVarInt(), VIEW.decode(b)));

        public StatePayload {
            Objects.requireNonNull(view);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: the page in container {@code container} opens its structure's datasheet. */
    public record DatasheetPayload(int container) implements CustomPacketPayload {
        public static final Type<DatasheetPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "substation_datasheet"));
        public static final StreamCodec<RegistryFriendlyByteBuf, DatasheetPayload> STREAM_CODEC = StreamCodec.of((b, p) -> b.writeVarInt(p.container),
                b -> new DatasheetPayload(b.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Joins the machine pages' registrar. */
    static void register(PayloadRegistrar registrar) {
        registrar.playToServer(DatasheetPayload.TYPE, DatasheetPayload.STREAM_CODEC, SubstationNetwork::datasheet);
        registrar.playToClient(StatePayload.TYPE, StatePayload.STREAM_CODEC, (payload, context) -> {
            if (context.player().containerMenu instanceof SubstationMenu menu && menu.containerId == payload.container()) menu.accept(payload.view());
        });
    }

    // ---------------- the server's side ----------------

    private static final MachinePresentation.Host<SubstationMenu, SubstationView> HOST = new MachinePresentation.Host<>() {
        @Override
        public boolean valid(SubstationMenu menu) {
            var player = menu.serverPlayer();
            return player != null && !player.hasDisconnected() && player.containerMenu == menu && menu.stillValid(player);
        }

        @Override
        public long unit(SubstationMenu menu) {
            return menu.unit();
        }

        /** A read of the store as its last cadence left it. */
        @Override
        public @Nullable SubstationView view(SubstationMenu menu) {
            var player = Objects.requireNonNull(menu.serverPlayer());
            return FluidWorldAuthority.find(player.server).map(world -> {
                var unit = world.powerTopology().buffer(menu.unit());
                return unit == null ? null : SubstationView.of(world.electric(), unit);
            }).orElse(null);
        }

        @Override
        public void send(SubstationMenu menu, SubstationView view, List<MachinePresentation.Reply> replies) {
            PacketDistributor.sendToPlayer(Objects.requireNonNull(menu.serverPlayer()), new StatePayload(menu.containerId, view));
        }
    };

    private static MachinePresentation<SubstationMenu, SubstationView> presentation(MinecraftServer server) {
        return SERVERS.computeIfAbsent(server, s -> new MachinePresentation<>(HOST));
    }

    /**
     * Opens the page of the substation whose structure stands at {@code origin}, reachable from {@code near} blocks or from where
     * the player stands; false where no buffer unit stands there. A deployer's fake player opens nothing.
     */
    public static boolean open(ServerPlayer player, BlockPos origin, double near) {
        var world = FluidWorldAuthority.find(player.server).orElse(null);
        if (world == null) return false;
        var unit = world.powerTopology().bufferAt(new PhysicalFluidTopology.Position(player.serverLevel().dimension().location().toString(), origin.getX(), origin.getY(), origin.getZ()));
        if (unit == null) return false;
        if (player instanceof FakePlayer) return true;
        double reach = com.wormzjl.icheme.world.inventory.FluidDeviceMenu.reach(near, player, origin);
        long id = unit.id();
        player.openMenu(new SimpleMenuProvider((container, inventory, p) -> new SubstationMenu(container, inventory, origin, reach, id),
                Component.translatable("gui.icheme.vessel.title.substation")), buffer -> SubstationMenu.write(buffer, origin, reach, id));
        // Subscribe after the opening packet, so the replay follows it.
        if (player.containerMenu instanceof SubstationMenu menu && menu.unit() == id) presentation(player.server).open(menu, world.onlineTick());
        return true;
    }

    /** A page closed: its session ends. */
    public static void closed(SubstationMenu menu) {
        var player = menu.serverPlayer();
        var presentation = player == null ? null : SERVERS.get(player.server);
        if (presentation != null) presentation.close(menu);
    }

    /** The page's Datasheet push button: the structure's datasheet replaces the page. */
    private static void datasheet(DatasheetPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player && player.containerMenu instanceof SubstationMenu menu && menu.containerId == payload.container() && menu.stillValid(player))
            AssemblyNetwork.datasheet(player, menu.origin());
    }

    /** The engine's tick, after the electric stores' cadence: the pages' buckets, when one is due. Reads only. */
    public static void presentationTick(MinecraftServer server, long onlineTick) {
        var presentation = SERVERS.get(server);
        if (presentation != null) presentation.tick(onlineTick);
    }

    /** The open sessions of {@code server}'s substation pages. */
    public static int sessions(MinecraftServer server) {
        var presentation = SERVERS.get(server);
        return presentation == null ? 0 : presentation.sessions();
    }

    public static void forget(MinecraftServer server) {
        SERVERS.remove(server);
    }

    // ---------------- the client's side ----------------

    /** Client: the page in container {@code container} opens its datasheet. */
    public static void datasheet(int container) {
        PacketDistributor.sendToServer(new DatasheetPayload(container));
    }
}
