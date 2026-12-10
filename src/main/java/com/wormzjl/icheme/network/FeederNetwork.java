package com.wormzjl.icheme.network;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.fluid.FeederView;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.MachinePresentation;
import com.wormzjl.icheme.world.inventory.FeederMenu;
import com.wormzjl.icheme.world.inventory.FluidDeviceMenu;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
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
 * A solid fire's feeder screen (batch 2026-12-09-boiler-revision D8, protocol {@code icheme-42}), on the machine pages'
 * registrar ({@link MachineNetwork#register}). The menu's item slots act through the game's container sync; its readings are a
 * session of the feeder pages' presentation ({@link MachinePresentation}) over {@link FeederView}: opening replays the unit's
 * last published view, and the engine's presentation cadence publishes the next. A device page's Open feeder key asks the
 * server to open the feeder ({@link OpenPayload}); nothing here changes the plant.
 */
public final class FeederNetwork {
    private static final Map<MinecraftServer, MachinePresentation<FeederMenu, FeederView>> SERVERS = new IdentityHashMap<>();

    private FeederNetwork() {
    }

    /** A view on the wire: unit, the three optional readings (a flag, then the value), the pit's fill, the burning item and its slot. */
    public static final StreamCodec<RegistryFriendlyByteBuf, FeederView> VIEW = StreamCodec.of((b, v) -> {
        b.writeLong(v.unit());
        for (Double d : new Double[]{v.firing(), v.secondsLeft(), v.ashShare()}) {
            b.writeBoolean(d != null);
            if (d != null) b.writeDouble(d);
        }
        b.writeDouble(v.pitFill());
        b.writeUtf(v.burning(), 256);
        b.writeVarInt(v.burningSlot() + 1);
    }, b -> {
        try {
            long unit = b.readLong();
            var values = new Double[3];
            for (int i = 0; i < 3; i++) values[i] = b.readBoolean() ? b.readDouble() : null;
            return new FeederView(unit, values[0], values[1], values[2], b.readDouble(), b.readUtf(256), b.readVarInt() - 1);
        } catch (IllegalArgumentException invalid) {
            throw new DecoderException(invalid.getMessage());
        }
    });

    /** Server to client: the feeder in container {@code container} gets {@code view}. */
    public record StatePayload(int container, FeederView view) implements CustomPacketPayload {
        public static final Type<StatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "feeder_state"));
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

    /** Client to server: the device page in container {@code container} opens its unit's feeder (the Fuel group's Open feeder key). */
    public record OpenPayload(int container) implements CustomPacketPayload {
        public static final Type<OpenPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "feeder_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenPayload> STREAM_CODEC = StreamCodec.of((b, p) -> b.writeVarInt(p.container),
                b -> new OpenPayload(b.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Joins the machine pages' registrar. */
    static void register(PayloadRegistrar registrar) {
        registrar.playToServer(OpenPayload.TYPE, OpenPayload.STREAM_CODEC, FeederNetwork::openFromPage);
        registrar.playToClient(StatePayload.TYPE, StatePayload.STREAM_CODEC, (payload, context) -> {
            if (context.player().containerMenu instanceof FeederMenu menu && menu.containerId == payload.container()) menu.accept(payload.view());
        });
    }

    // ---------------- the server's side ----------------

    private static final MachinePresentation.Host<FeederMenu, FeederView> HOST = new MachinePresentation.Host<>() {
        @Override
        public boolean valid(FeederMenu menu) {
            var player = menu.serverPlayer();
            return player != null && !player.hasDisconnected() && player.containerMenu == menu && menu.stillValid(player);
        }

        @Override
        public long unit(FeederMenu menu) {
            return menu.unit();
        }

        /** A read of the fire as its last slice or cycle left it. */
        @Override
        public @Nullable FeederView view(FeederMenu menu) {
            var player = Objects.requireNonNull(menu.serverPlayer());
            return FluidWorldAuthority.find(player.server).map(world -> world.feederView(menu.unit())).orElse(null);
        }

        @Override
        public void send(FeederMenu menu, FeederView view, List<MachinePresentation.Reply> replies) {
            PacketDistributor.sendToPlayer(Objects.requireNonNull(menu.serverPlayer()), new StatePayload(menu.containerId, view));
        }
    };

    private static MachinePresentation<FeederMenu, FeederView> presentation(MinecraftServer server) {
        return SERVERS.computeIfAbsent(server, s -> new MachinePresentation<>(HOST));
    }

    /**
     * Whether {@code cell}, a cell of {@code vessel}, is its solid fire's feeder (the item inlet's cell,
     * {@code ShapeRasterizer.itemInlet}).
     */
    public static boolean feederCell(EquipmentStructure.Vessel vessel, BlockPos cell) {
        var shape = vessel.shape();
        if (!EquipmentShellBlockEntity.solidFire(shape)) return false;
        var port = com.wormzjl.icheme.science.equipment.ShapeRasterizer.itemInlet(shape);
        var at = cell.subtract(vessel.origin());
        return port != null && port.cell().x() == at.getX() && port.cell().y() == at.getY() && port.cell().z() == at.getZ();
    }

    /**
     * Opens the feeder of {@code vessel}'s solid fire, reachable from {@code near} blocks of its origin or from where the player
     * stands; false where it has none or no registered unit. A deployer's fake player opens nothing.
     */
    public static boolean open(ServerPlayer player, EquipmentStructure.Vessel vessel, double near) {
        var world = FluidWorldAuthority.find(player.server).orElse(null);
        if (world == null || !EquipmentShellBlockEntity.solidFire(vessel.shape())) return false;
        var fluid = com.wormzjl.icheme.science.equipment.ShapeRasterizer.fluidCell(vessel.shape());
        if (fluid == null) return false;
        var node = vessel.origin().offset(fluid.x(), fluid.y(), fluid.z());
        var level = player.serverLevel();
        if (!level.isLoaded(node) || !(level.getBlockEntity(node) instanceof EquipmentShellBlockEntity entity) || entity.fluidIdentity() == 0) return false;
        long unit = entity.fluidIdentity();
        var slots = world.stillFuel(unit);
        if (slots == null) return false;
        if (player instanceof FakePlayer) return true;
        var origin = vessel.origin();
        // Items move by the player's hand: only a player who may build there, standing at the equipment (brief 14, 6.1).
        if (!player.mayBuild() || player.isSpectator() || !player.level().mayInteract(player, origin)) return false;
        if (!FluidDeviceMenu.atEquipment(near, Math.sqrt(player.distanceToSqr(origin.getCenter())))) {
            player.displayClientMessage(Component.translatable("gui.icheme.feeder.at_equipment"), true);
            return true;
        }
        double reach = near;
        player.openMenu(new SimpleMenuProvider((container, inventory, p) -> new FeederMenu(container, inventory, origin, reach, unit, slots),
                Component.translatable("gui.icheme.feeder.title")), buffer -> FeederMenu.write(buffer, origin, reach, unit));
        // Subscribe after the opening packet, so the replay follows it.
        if (player.containerMenu instanceof FeederMenu menu && menu.unit() == unit) presentation(player.server).open(menu, world.onlineTick());
        return true;
    }

    /** A feeder closed: its session ends. */
    public static void closed(FeederMenu menu) {
        var player = menu.serverPlayer();
        var presentation = player == null ? null : SERVERS.get(player.server);
        if (presentation != null) presentation.close(menu);
    }

    /** The Fuel group's Open feeder key: the open device page's unit opens its feeder in place of the page. */
    private static void openFromPage(OpenPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !(player.containerMenu instanceof FluidDeviceMenu menu) || menu.containerId != payload.container()
                || !menu.stillValid(player)) return;
        var vessel = EquipmentStructure.find(player.serverLevel(), menu.position());
        if (vessel == null) return;
        open(player, vessel, reach(vessel));
    }

    /** The feeder's own reach: as a device page's, the reach of a block plus the structure's largest size. */
    public static double reach(EquipmentStructure.Vessel vessel) {
        var shape = vessel.shape();
        return FluidDeviceMenu.REACH + Math.max(shape.sizeX(), Math.max(shape.sizeY(), shape.sizeZ()));
    }

    /** The engine's presentation tick: the feeders' buckets, when one is due. Reads only. */
    public static void presentationTick(MinecraftServer server, long onlineTick) {
        var presentation = SERVERS.get(server);
        if (presentation != null) presentation.tick(onlineTick);
    }

    /** The open sessions of {@code server}'s feeders. */
    public static int sessions(MinecraftServer server) {
        var presentation = SERVERS.get(server);
        return presentation == null ? 0 : presentation.sessions();
    }

    public static void forget(MinecraftServer server) {
        SERVERS.remove(server);
    }

    // ---------------- the client's side ----------------

    /** Client: the device page in container {@code container} opens its unit's feeder. */
    public static void open(int container) {
        PacketDistributor.sendToServer(new OpenPayload(container));
    }
}
