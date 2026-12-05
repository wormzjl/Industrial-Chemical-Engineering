package com.wormzjl.icheme.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.control.*;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.science.equipment.*;
import com.wormzjl.icheme.world.level.block.entity.*;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.*;
import java.util.function.LongToIntFunction;

/**
 * Draws structural socket/cable metadata only. No process readings or background network
 * subscriptions.
 */
@EventBusSubscriber(modid = IChemE.MOD_ID, value = Dist.CLIENT)
public final class DataControlRenderer {
    private static final Set<net.minecraft.world.level.block.entity.BlockEntity> PANELS =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final ResourceLocation WHITE =
            ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "textures/misc/instrument.png");
    private static final RenderType SOLID = RenderType.entitySolid(WHITE),
            GHOST = RenderType.entityTranslucent(WHITE);
    private static final RenderType JACKET =
            RenderType.entityCutoutNoCull(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS);
    private static final float[] BAKED_CABLE_SHADE = {1, 1, 1, 1};

    private record PortMesh(List<Mesh.Polygon> polygons, net.minecraft.core.Direction outward) {}

    private static final com.wormzjl.icheme.science.equipment.BoundedCache<DataPort, PortMesh> PORTS = new com.wormzjl.icheme.science.equipment.BoundedCache<>(2048);
    private static RenderDetail detail = RenderDetail.NORMAL;

    /**
     * The ports drawn, gathered every {@link #HOST_TICKS} ticks, on a new level, or after socket-host changes.
     * Each keeps its frustum box, so a frame tests the boxes and draws.
     */
    private static final int HOST_TICKS = 5;

    private record Shown(DataPort port, AABB box) {}

    private static List<Shown> shown = List.of();
    private static long shownAt = Long.MIN_VALUE;
    private static Level shownIn;

    private record RackCable(
            RackGeometry.Rack rack,
            RackGeometry.Lane lane,
            ConduitGeometry.Key geometry,
            boolean marked) {}

    private static final com.wormzjl.icheme.science.equipment.BoundedCache<RackCable, List<Mesh.Polygon>> CABLES = new com.wormzjl.icheme.science.equipment.BoundedCache<>(2048);

    private record LeadMesh(Direction outward, Vec3 end, CableMedium medium) {}

    private static final com.wormzjl.icheme.science.equipment.BoundedCache<LeadMesh, List<Mesh.Polygon>> LEADS = new com.wormzjl.icheme.science.equipment.BoundedCache<>(2048);

    private record CableMesh(
            com.wormzjl.icheme.client.model.ConduitModel.Finish finish,
            List<Mesh.Polygon> polygons) {}

    private static final com.wormzjl.icheme.science.equipment.BoundedCache<CableMesh, List<net.minecraft.client.renderer.block.model.BakedQuad>>
            BAKED = new com.wormzjl.icheme.science.equipment.BoundedCache<>(2048);

    /**
     * Level of detail (batch 2026-11-09-lod-rendering, A3): a gland while its 0.15 m covers 2 px (58 m at 1080 lines),
     * a lead or a rack's cables while a conduit's outside covers a pixel (96 m), each also in view.
     */
    private static final double GLAND = .15;

    private static final RenderLod.Tiers<UUID> GLANDS = new RenderLod.Tiers<>(2),
            LEADS_SEEN = new RenderLod.Tiers<>(1);
    private static final RenderLod.Tiers<BlockPos> RACKS = new RenderLod.Tiers<>(1);

    private DataControlRenderer() {}

    public static <T extends net.minecraft.world.level.block.entity.BlockEntity & DataPort.Owner> void loaded(T box) {
        if (PANELS.add(box)) socketsChanged(box.getLevel());
    }

    public static void unloaded(net.minecraft.world.level.block.entity.BlockEntity box) {
        if (PANELS.remove(box)) socketsChanged(box.getLevel());
    }

    /** Gather live sockets on the next draw after the active level's socket hosts change. */
    public static void socketsChanged(Level level) {
        if (shownIn == level) shownIn = null;
    }

    /** The loaded pollution monitors (WP10): their sockets are drawn and aimed at as the controllers' are. */
    private static final Set<PollutionMonitorBlockEntity> MONITORS =
            Collections.newSetFromMap(new WeakHashMap<>());

    public static void loaded(PollutionMonitorBlockEntity monitor) {
        if (MONITORS.add(monitor)) socketsChanged(monitor.getLevel());
    }

    public static void unloaded(PollutionMonitorBlockEntity monitor) {
        if (MONITORS.remove(monitor)) socketsChanged(monitor.getLevel());
    }

    public static Map<UUID, DataPort> ports(Level level, Vec3 centre, double radius) {
        var ports = new HashMap<UUID, DataPort>();
        for (var p : InstrumentHosts.dataPorts(level, centre, radius)) ports.put(p.id(), p);
        for (var p : InstrumentHosts.powerPorts(level, centre, radius)) ports.put(p.id(), p);
        for (var panel : List.copyOf(PANELS))
            if (panel.getLevel() == level
                    && !panel.isRemoved()
                    && panel instanceof DataPort.Owner owner
                    && owner.dataPort() != null
                    && owner.dataPort().centre().distanceToSqr(centre) < radius * radius)
                ports.put(owner.dataPort().id(), owner.dataPort());
        for (var monitor : List.copyOf(MONITORS))
            if (monitor.getLevel() == level
                    && !monitor.isRemoved()
                    && monitor.dataPort() != null
                    && monitor.dataPort().centre().distanceToSqr(centre) < radius * radius)
                ports.put(monitor.dataPort().id(), monitor.dataPort());
        return Map.copyOf(ports);
    }

    public static Map<UUID, DataPort> ports(
            Level level, Vec3 centre, double radius, CableMedium medium) {
        var result = new HashMap<UUID, DataPort>();
        ports(level, centre, radius)
                .forEach(
                        (id, p) -> {
                            if (p.kind().medium() == medium) result.put(id, p);
                        });
        return Map.copyOf(result);
    }

    /** The ports within 96 blocks of {@code centre}, with their boxes, gathered again every {@link #HOST_TICKS} ticks or on a new level. */
    private static List<Shown> shown(Level level, Vec3 centre) {
        long now = level.getGameTime();
        if (shownIn != level || now < shownAt || now - shownAt >= HOST_TICKS) {
            var gathered = new ArrayList<Shown>();
            for (var port : ports(level, centre, 96).values())
                gathered.add(new Shown(port, new AABB(port.centre(), port.centre()).inflate(.3)));
            shown = List.copyOf(gathered);
            shownAt = now;
            shownIn = level;
        }
        return shown;
    }

    static boolean connected(Level level, DataPort port) {
        if (!level.hasChunkAt(port.cell())) return false;
        var be = level.getBlockEntity(port.cell());
        var wires =
                be instanceof ConduitBlockEntity c
                        ? List.of(c.cable())
                        : be instanceof PipeRackBlockEntity r
                                ? r.cables()
                                : List.<DataBus.Cable>of();
        for (var c : wires) if (CableConnections.binds(c, port)) return true;
        return false;
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null
                || mc.level == null
                || mc.screen != null
                || !CableLayingClient.holding(mc.player)) return;
        var port =
                LayingToolAim.port(
                        mc,
                        ports(
                                        mc.level,
                                        mc.player.getEyePosition(),
                                        mc.player.blockInteractionRange() + 1,
                                        CableLayingClient.medium())
                                .values());
        if (port == null) return;
        String id =
                mc.level.getBlockEntity(port.owner()) instanceof PollutionMonitorBlockEntity monitor
                        ? monitor.tag()
                        : port.host() > 0
                        ? String.format(Locale.ROOT, "#%04d", port.host())
                        : "LC-" + port.id().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        String text =
                port.kind().power()
                        ? net.minecraft.network.chat.Component.translatable(
                                        "gui.icheme.power."
                                                + switch (port.kind()) {
                                                    case POWER_INPUT -> "input";
                                                    case POWER_OUTPUT -> "output";
                                                    default -> "both";
                                                })
                                .getString()
                        : net.minecraft.network.chat.Component.translatable(
                                        "gui.icheme.data.port", id)
                                .getString();
        if (!port.kind().power()
                && mc.level.getBlockEntity(port.owner())
                        instanceof com.wormzjl.icheme.runtime.instrument.Instrument.Holder holder
                && !holder.instruments().sensorIds().isEmpty())
            text +=
                    " / "
                            + String.join(
                                    ", ",
                                    holder.instruments().sensorIds().values().stream()
                                            .sorted()
                                            .toList());
        var g = event.getGuiGraphics();
        var lines =
                mc.font.split(
                        net.minecraft.network.chat.Component.literal(text),
                        Math.max(32, Math.min(260, g.guiWidth() - 16)));
        int width = lines.stream().mapToInt(mc.font::width).max().orElse(0),
                x = Math.max(4, Math.min(g.guiWidth() / 2 + 14, g.guiWidth() - width - 4)),
                y = g.guiHeight() / 2 + 27;
        g.fill(x - 3, y - 2, x + width + 3, y + lines.size() * 10, 0xe0202a31);
        for (int i = 0; i < lines.size(); i++)
            g.drawString(mc.font, lines.get(i), x, y + i * 10, 0xffe9d598, false);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        var selected = com.wormzjl.icheme.client.model.EquipmentShellModel.detail();
        if (selected != detail) {
            PORTS.clear();
            detail = selected;
        }
        var pose = event.getPoseStack();
        var camera = event.getCamera().getPosition();
        var buffers = mc.renderBuffers().bufferSource();
        var view =
                ClientConfig.lodView(
                        event.getProjectionMatrix().m11(), mc.getWindow().getHeight());
        var frustum = event.getFrustum();
        var sampled = new Long2IntOpenHashMap();
        var cursor = new BlockPos.MutableBlockPos();
        var level = mc.level;
        LongToIntFunction readLight = pos -> LevelRenderer.getLightColor(level, cursor.set(pos));
        LongToIntFunction light = pos -> sampled.computeIfAbsent(pos, readLight);
        var lightmap = new int[4];
        for (var seen : shown(mc.level, mc.player.position())) {
            var port = seen.port();
            var at = port.centre();
            if (GLANDS.of(port.id(), view.pixels(GLAND, at.distanceToSqr(camera))) != 0
                    || !frustum.isVisible(seen.box())) continue;
            var mesh = PORTS.computeIfAbsent(port, p -> portMesh(mc.level, p));
            draw(pose, buffers, camera, port.centre(), mesh.polygons(), 0, 255);
        }
        for (var piece : com.wormzjl.icheme.world.level.block.LinePieces.visible(mc.level)) {
            var port = piece.port();
            double d2 = port.centre().distanceToSqr(camera);
            if (d2 < 96 * 96
                    && LEADS_SEEN.of(port.id(), view.pixels(ConduitGeometry.OUTSIDE, d2)) == 0
                    && frustum.isVisible(new AABB(port.centre(), port.cablePoint()).inflate(.2)))
                drawCable(pose, buffers, camera, port.centre(), lead(port), port.kind().medium(), light, lightmap);
        }
        for (var rack : PipeRackBlockEntity.clientRacks())
            if (rack.getLevel() == mc.level
                    && rack.getBlockPos().getCenter().distanceToSqr(camera) < 96 * 96
                    && RACKS.of(
                                    rack.getBlockPos(),
                                    view.pixels(
                                            ConduitGeometry.OUTSIDE,
                                            rack.getBlockPos().getCenter().distanceToSqr(camera)))
                            == 0
                    && frustum.isVisible(new AABB(rack.getBlockPos()).inflate(.5)))
                for (var cable : rack.cables()) {
                    var at = rack.getBlockPos();
                    var key =
                            new RackCable(
                                    rack.rack(),
                                    rack.cableLane(cable),
                                    cable.geometry(),
                                    ConduitGeometry.markedAt(at.getX(), at.getY(), at.getZ()));
                    drawCable(
                            pose,
                            buffers,
                            camera,
                            Vec3.atLowerCornerOf(at),
                            CABLES.computeIfAbsent(
                                    key,
                                    k ->
                                            ConduitGeometry.lane(
                                                    k.rack(), k.lane(), k.geometry(), k.marked())),
                            cable.geometry().medium(), light, lightmap);
                }
        CableLayingClient.draw(pose, buffers, camera);
        buffers.endBatch(SOLID);
        buffers.endBatch(JACKET);
        buffers.endBatch(GHOST);
        buffers.endBatch(RenderType.lines());
    }

    /**
     * A socket's gland, drawn around the origin. It sits on a junction box unless it is the
     * equipment's own service-case socket, which the plan draws without one.
     */
    private static PortMesh portMesh(Level level, DataPort port) {
        var out = port.outward();
        var medium = port.kind().medium();
        boolean box = false;
        // A one-block device's socket is on a small case (a valve's positioner or solenoid box): the compact gland.
        boolean compact = !(level.getBlockEntity(port.owner()) instanceof EquipmentShellBlockEntity);
        if (level.getBlockEntity(port.owner()) instanceof EquipmentShellBlockEntity shell) {
            box = true;
            if (shell.shape() != null)
                for (var socket : SocketGeometry.all(shell.shape(), medium))
                    if (DataPorts.at(socket, shell.origin()).distanceToSqr(port.centre()) < 1e-12)
                        box = socket.junctionBox();
        }
        var outward = new double[] {out.getStepX(), out.getStepY(), out.getStepZ()};
        return new PortMesh(
                SocketGeometry.polygons(new double[] {0, 0, 0}, outward, box, medium, detail, compact), out);
    }

    /**
     * The ghost and the placed line include the same short connection from the socket to its route
     * entry.
     */
    public static void drawLeadGhost(
            PoseStack pose, MultiBufferSource buffers, Vec3 camera, DataPort port) {
        if (port == null) return;
        draw(pose, buffers, camera, port.centre(), lead(port), port.kind().medium().colour(), 135);
    }

    private static List<Mesh.Polygon> lead(DataPort port) {
        var outward = port.face().getOpposite();
        var end = port.cablePoint().subtract(port.centre());
        return LEADS.computeIfAbsent(
                        new LeadMesh(outward, end, port.kind().medium()),
                        k ->
                                ConduitGeometry.lead(
                                        new double[] {
                                            outward.getStepX(),
                                            outward.getStepY(),
                                            outward.getStepZ()
                                        },
                                        new double[] {end.x, end.y, end.z},
                                        new double[] {
                                            outward.getStepX(),
                                            outward.getStepY(),
                                            outward.getStepZ()
                                        },
                                        k.medium()));
    }

    /**
     * Rack lanes, connector leads and chunk-baked conduit blocks use the same painted-metal finish.
     */
    private static void drawCable(
            PoseStack pose,
            MultiBufferSource buffers,
            Vec3 camera,
            Vec3 origin,
            List<Mesh.Polygon> polygons,
            CableMedium medium,
            LongToIntFunction light,
            int[] lightmap) {
        var finish = com.wormzjl.icheme.client.model.ConduitModel.finish(medium);
        if (finish == null) return;
        var quads =
                BAKED.computeIfAbsent(
                        new CableMesh(finish, polygons), k -> k.finish().bake(k.polygons()));
        var shift = origin.subtract(camera);
        pose.pushPose();
        pose.translate(shift.x, shift.y, shift.z);
        var cell = BlockPos.containing(origin);
        var offset = origin.subtract(cell.getX(), cell.getY(), cell.getZ());
        var consumer = buffers.getBuffer(JACKET);
        for (var quad : quads) {
            CableRenderLight.sampleQuad(cell, offset, quad.getVertices(), light, lightmap);
            consumer.putBulkData(pose.last(), quad, BAKED_CABLE_SHADE, 1, 1, 1, 1, lightmap,
                    OverlayTexture.NO_OVERLAY, true);
        }
        pose.popPose();
    }

    public static void draw(
            PoseStack pose,
            MultiBufferSource buffers,
            Vec3 camera,
            Vec3 origin,
            List<Mesh.Polygon> polygons,
            int tint,
            int alpha) {
        var consumer = buffers.getBuffer(alpha == 255 ? SOLID : GHOST);
        var shift = origin.subtract(camera);
        pose.pushPose();
        pose.translate(shift.x, shift.y, shift.z);
        int light =
                alpha == 255
                        ? LevelRenderer.getLightColor(
                                Minecraft.getInstance().level, BlockPos.containing(origin))
                        : LightTexture.FULL_BRIGHT;
        for (var q : polygons) {
            int colour =
                    tint != 0
                            ? tint
                            : switch (q.material()) {
                                case OPENING -> 0x17282d;
                                case GUARD -> CableMedium.DATA.colour();
                                case ACTUATOR -> CableMedium.POWER.colour();
                                case FLANGE -> 0x747a7d;
                                case BOLT, BOLT_FACE -> 0x555b60;
                                default -> 0xa0a6a8;
                            };
            var p = q.positions();
            var n = q.normals();
            for (int first = 1; first + 1 < q.size(); first += 2)
                for (int corner :
                        new int[] {0, first, first + 1, Math.min(first + 2, q.size() - 1)})
                    consumer.addVertex(
                                    pose.last(),
                                    (float) p[corner * 3],
                                    (float) p[corner * 3 + 1],
                                    (float) p[corner * 3 + 2])
                            .setColor(colour >> 16 & 255, colour >> 8 & 255, colour & 255, alpha)
                            .setUv(0, 0)
                            .setOverlay(OverlayTexture.NO_OVERLAY)
                            .setLight(light)
                            .setNormal(
                                    pose.last(),
                                    (float) n[corner * 3],
                                    (float) n[corner * 3 + 1],
                                    (float) n[corner * 3 + 2]);
        }
        pose.popPose();
    }
}
