package com.wormzjl.icheme.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.client.fx.FxGuard;
import com.wormzjl.icheme.client.fx.FxPath;
import com.wormzjl.icheme.client.fx.FxShaderProgram;
import com.wormzjl.icheme.client.fx.FxShaders;
import com.wormzjl.icheme.client.model.EquipmentShellModel;
import com.wormzjl.icheme.client.model.FluidDeviceModel;
import com.wormzjl.icheme.client.model.ReflectionDepth;
import com.wormzjl.icheme.client.model.ReflectionLaw;
import com.wormzjl.icheme.client.model.ReflectionMesh;
import com.wormzjl.icheme.science.equipment.RenderDetail;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.LoadedEquipment;
import it.unimi.dsi.fastutil.HashCommon;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongToIntFunction;

/**
 * Render thread only: the equipment reflection pass (owner, 2026-11-18: "Build B"; batch 2026-11-18-equipment-reflections,
 * REFLECTION_PASS_REVIEW.md). After the solid blocks, the shiny facets of every structure within
 * {@code reflection_range} ({@link ReflectionMesh}) are drawn again through {@code icheme:equipment_reflection}, which
 * keeps {@code 1 - F} of what the chunk mesh drew there and adds a grey sheen and the sun's highlight ({@link ReflectionLaw}): depth
 * test LEQUAL with no depth write, each vertex's clip-space depth biased by {@link ReflectionDepth#pull}, back faces culled
 * as the shells are. As {@link EquipmentBodyRenderer}, the structures whose origins share a {@link #REGION}-block square
 * are merged into one indexed static mesh, packed again by a worker ({@link ReflectionMerge}) when a member or its light changes, and drawn in one call
 * per square in view; squares beyond the range are released. While the pass draws, the chunk mesh bakes no sheen
 * ({@code ShellVariant.REFLECTED}).
 *
 * <p>Only without a shader pack (the pack lights the flat variant from the sprites' {@code _s} maps), with its switch on,
 * a strength above 0 and its shader loaded ({@link #active}). A failure inside the draw opens {@link #GUARD} for the
 * session (one warning), and the chunks are meshed once more with the sheen.
 */
@EventBusSubscriber(modid = IChemE.MOD_ID, value = Dist.CLIENT)
public final class EquipmentReflectionRenderer {
    /** The side of a region, blocks (as {@link EquipmentBodyRenderer}'s, so a low-detail body and its reflection share corners). */
    static final int REGION = ReflectionMesh.REGION;
    /** A region is drawn only while its largest structure covers this many pixels (RenderLod). */
    static final double LEAST_PIXELS = 8;
    /** The pass's breaker: a failure turns it off for the session. */
    public static final FxGuard GUARD = FxGuard.effect("equipment_reflection");

    /** Squares packed at a time on the background workers, beside the chunk meshes. */
    private static final int JOBS = 2;

    private static final class Region {
        final BlockPos corner;
        long signature;
        boolean dirty;
        List<ReflectionMerge.Member> members = List.of();
        @Nullable PipeReflectionIndex.Region pipes;
        /** The mesh a worker is packing; the square draws its last buffer until this one is uploaded. */
        @Nullable CompletableFuture<ReflectionMerge> pending;
        @Nullable VertexBuffer buffer;
        @Nullable RegionLightSamples sky;
        @Nullable AABB box;
        double size;
        int triangles, vertices, bufferBytes;

        Region(BlockPos corner) {
            this.corner = corner;
        }

        void close() {
            if (buffer != null) buffer.close();
            buffer = null;
            sky = null;
            // Whether it is done or still packing, its memory goes back.
            if (pending != null) pending.thenAccept(ReflectionMerge::close);
            pending = null;
        }
    }

    private static final Map<Long, Region> REGIONS = new HashMap<>();
    private static final BlockPos.MutableBlockPos SKY_CURSOR = new BlockPos.MutableBlockPos();
    private static @Nullable RenderDetail builtDetail;
    private static @Nullable ClientLevel builtLevel;
    private static long seenPipeRevision, seenCameraRegion;
    private static long seenHash;
    private static long skyTick = Long.MIN_VALUE;
    private static int seenCount = -1;
    private static boolean remeshedAfterFailure;
    /** Submitted draws and triangles, with unique vertex records and vertex/index storage in the drawn regions. */
    private static int draws, triangles, vertices, bufferBytes;
    private static @Nullable RenderLevelStageEvent drawing;
    private static final Runnable DRAW = () -> draw(drawing);

    private EquipmentReflectionRenderer() {
    }

    /**
     * Whether the pass draws: its program on the SHADER path (no shader pack, the effects mode AUTO, its switch on, its
     * shader loaded), a strength above 0 and its breaker closed. Any thread: the chunk meshers read it for the shell look.
     */
    public static boolean active() {
        return !GUARD.disabled() && ClientConfig.reflectionStrength() > 0 && FxShaders.path(FxShaderProgram.REFLECTION) == FxPath.SHADER;
    }

    /** Draw calls, submitted triangles, unique vertices and total vertex/index bytes of the last frame. */
    public static int[] lastFrame() {
        return new int[]{draws, triangles, vertices, bufferBytes};
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) return;
        if (GUARD.disabled()) {
            // The pass broke this session: mesh the chunks once more, with the sheen, and give its buffers back.
            if (!remeshedAfterFailure) {
                remeshedAfterFailure = true;
                release();
                var renderer = Minecraft.getInstance().levelRenderer;
                if (renderer != null && (EquipmentShellModel.variantChanged() || FluidDeviceModel.variantChanged())) renderer.allChanged();
            }
            return;
        }
        if (!active()) {
            if (!REGIONS.isEmpty()) release();
            return;
        }
        drawing = event;
        try {
            GUARD.run(DRAW);
        } finally {
            drawing = null;
        }
    }

    private static void draw(@Nullable RenderLevelStageEvent event) {
        draws = triangles = vertices = bufferBytes = 0;
        var mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (event == null || level == null) return;
        var shader = FxShaders.reflection();
        if (shader == null) return;
        var detail = EquipmentShellModel.detail();
        if (detail != builtDetail || level != builtLevel) {
            release();
            builtDetail = detail;
            builtLevel = level;
        }
        var camera = event.getCamera().getPosition();
        int range = ClientConfig.reflectionRange();
        double keep = range + 1.5 * REGION;
        long tick = level.getGameTime();

        // The structures, and which stand within the range (and half a region more): a hash of what the regions are built from.
        var structures = EquipmentShellBlockEntity.clientStructures(level);
        long hash = System.identityHashCode(level) * 31L + range;
        int count = 0;
        for (var structure : structures) {
            var shape = structure.shape();
            var origin = structure.origin();
            if (shape == null) continue;
            boolean near = structure.distanceSqr(camera.x, camera.y, camera.z) <= keep * keep;
            hash = ((hash * 31 + origin.asLong()) * 31 + System.identityHashCode(shape)) * 31 + (near ? 1 : 0);
            count++;
        }
        long pipeRevision = PipeReflectionIndex.revision(level);
        long cameraRegion = ReflectionMesh.region((int) Math.floor(camera.x), (int) Math.floor(camera.z));
        if (hash != seenHash || count != seenCount || pipeRevision != seenPipeRevision || cameraRegion != seenCameraRegion) {
            seenHash = hash;
            seenCount = count;
            seenPipeRevision = pipeRevision;
            seenCameraRegion = cameraRegion;
            regions(level, structures, camera.x, camera.y, camera.z, keep, cameraRegion, range);
        }

        if (tick != skyTick) {
            skyTick = tick;
            LongToIntFunction readSky = pos -> level.getBrightness(LightLayer.SKY, SKY_CURSOR.set(pos));
            for (var region : REGIONS.values()) {
                if (!region.dirty && region.pending == null && region.sky != null && region.sky.changed(tick, readSky)) region.dirty = true;
            }
        }

        // Upload at most one packed region this frame, then have the changed ones packed, the nearest in view first.
        int running = 0;
        boolean uploaded = false;
        for (var region : REGIONS.values()) {
            if (region.pending == null) continue;
            if (!uploaded && region.pending.isDone()) {
                upload(region);
                uploaded = true;
            } else {
                running++;
            }
        }
        var frustum = event.getFrustum();
        for (; running < JOBS; running++) {
            Region next = null;
            double best = Double.MAX_VALUE;
            for (var region : REGIONS.values()) {
                if (!region.dirty || region.pending != null) continue;
                double d = distanceSqr(region.corner, camera.x, camera.z) - (region.box != null && frustum.isVisible(region.box) ? 1e9 : 0);
                if (d < best) {
                    best = d;
                    next = region;
                }
            }
            if (next == null) break;
            pack(next, level, detail, tick);
        }

        var view = ClientConfig.lodView(event.getProjectionMatrix().m11(), mc.getWindow().getHeight());
        boolean set = false;
        try {
            for (var region : REGIONS.values()) {
                var box = region.box;
                if (region.buffer == null || box == null || !frustum.isVisible(box)) continue;
                double dx = Math.max(Math.max(box.minX - camera.x, 0), camera.x - box.maxX), dy = Math.max(Math.max(box.minY - camera.y, 0), camera.y - box.maxY),
                        dz = Math.max(Math.max(box.minZ - camera.z, 0), camera.z - box.maxZ);
                double d2 = dx * dx + dy * dy + dz * dz;
                if (d2 > (double) range * range || view.pixels(region.size, d2) < LEAST_PIXELS) continue;
                if (!set) {
                    set = true;
                    setUp(shader, event, level, range);
                }
                var origin = shader.getUniform("Origin");
                var c = region.corner;
                if (origin != null) {
                    origin.set((float) (c.getX() - camera.x), (float) (c.getY() - camera.y), (float) (c.getZ() - camera.z));
                    origin.upload();
                }
                region.buffer.bind();
                region.buffer.draw();
                draws++;
                triangles += region.triangles;
                vertices += region.vertices;
                bufferBytes += region.bufferBytes;
            }
        } finally {
            if (set) {
                shader.clear();
                VertexBuffer.unbind();
                RenderSystem.depthMask(true);
                RenderSystem.disableBlend();
                RenderSystem.defaultBlendFunc();
            }
        }
    }

    /**
     * The render state and the frame's uniforms: the base kept by 1 - alpha (the mirrored share) plus the reflection, the
     * framebuffer's alpha untouched; LEQUAL without depth write, culled; the sky, the light, the pull, the fade.
     */
    private static void setUp(ShaderInstance shader, RenderLevelStageEvent event, ClientLevel level, int range) {
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(515);
        RenderSystem.depthMask(false);
        RenderSystem.enableCull();
        var mc = Minecraft.getInstance();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        FxShaders.defaultUniforms(shader, event.getModelViewMatrix(), event.getProjectionMatrix(), mc.getWindow());
        float[] fog = RenderSystem.getShaderFogColor();
        double[] light = ReflectionLaw.celestial(level.getSunAngle(partial), level.getRainLevel(partial));
        set(shader, "Horizon", fog[0], fog[1], fog[2]);
        set(shader, "Light", (float) light[0], (float) light[1], (float) light[2], (float) light[3]);
        set(shader, "HighlightSky", (float) ReflectionLaw.HIGHLIGHT_SKY_FROM, (float) ReflectionLaw.HIGHLIGHT_SKY_TO);
        set(shader, "Strength", (float) ClientConfig.reflectionStrength());
        set(shader, "Fade", (float) (range * (1 - ReflectionLaw.FADE)), (float) range);
        set(shader, "Pull", (float) ReflectionDepth.POSITION, (float) ReflectionDepth.SNAP, (float) ReflectionDepth.QUANTUM, (float) ReflectionDepth.TAN_CAP);
        shader.apply();
    }

    private static void set(ShaderInstance shader, String name, float... values) {
        var uniform = shader.getUniform(name);
        if (uniform == null) return;
        switch (values.length) {
            case 1 -> uniform.set(values[0]);
            case 2 -> uniform.set(values[0], values[1]);
            case 3 -> uniform.set(values[0], values[1], values[2]);
            default -> uniform.set(values[0], values[1], values[2], values[3]);
        }
    }

    private static double distanceSqr(BlockPos corner, double x, double z) {
        double dx = corner.getX() + REGION / 2.0 - x, dz = corner.getZ() + REGION / 2.0 - z;
        return dx * dx + dz * dz;
    }

    /**
     * The regions to draw and their members. A region is taken in when a structure of it comes within {@code keep} or its
     * pipes within the range, and let go a region farther out, so that walking to and fro packs nothing again. It holds every
     * loaded structure whose origin lies in it: taken one by one as they came into range, each packed the region again. A
     * region whose signature changed is marked to pack; one let go is released.
     */
    private static void regions(ClientLevel level, java.util.Collection<LoadedEquipment.Structure> structures,
            double x, double y, double z, double keep, long cameraRegion, int range) {
        var members = new HashMap<Long, List<ReflectionMerge.Member>>();
        var now = new HashSet<Long>();
        double stay = keep + REGION;
        for (var structure : structures) {
            var shape = structure.shape();
            var origin = structure.origin();
            if (shape == null) continue;
            long id = ReflectionMesh.region(origin.getX(), origin.getZ());
            members.computeIfAbsent(id, k -> new ArrayList<>()).add(new ReflectionMerge.Member(origin, shape));
            double d = structure.distanceSqr(x, y, z);
            if (d <= keep * keep || d <= stay * stay && REGIONS.containsKey(id)) now.add(id);
        }
        // Only consult occupied pipe cells on rebuild. A one-region margin covers protruding fitting geometry.
        int rx = (int) (cameraRegion >> 32), rz = (int) cameraRegion;
        int radius = Math.ceilDiv(range, REGION) + 1;
        for (int i = rx - radius - 1; i <= rx + radius + 1; i++) {
            for (int j = rz - radius - 1; j <= rz + radius + 1; j++) {
                long id = ReflectionMesh.region(i * REGION, j * REGION);
                boolean near = Math.max(Math.abs(i - rx), Math.abs(j - rz)) <= radius;
                if ((near || REGIONS.containsKey(id)) && PipeReflectionIndex.region(level, id) != null) now.add(id);
            }
        }
        var gone = REGIONS.entrySet().iterator();
        while (gone.hasNext()) {
            var e = gone.next();
            if (!now.contains(e.getKey())) {
                e.getValue().close();
                gone.remove();
            }
        }
        for (long id : now) {
            var region = REGIONS.get(id);
            if (region == null) {
                region = new Region(new BlockPos((int) (id >> 32) * REGION, 0, (int) id * REGION));
                region.dirty = true;
                REGIONS.put(id, region);
            }
            var held = members.getOrDefault(id, List.of());
            long signature = signature(held);
            var pipes = PipeReflectionIndex.region(level, id);
            if (region.dirty || signature != region.signature || region.pipes != pipes) {
                region.signature = signature;
                region.members = held;
                region.pipes = pipes;
                region.dirty = true;
            }
        }
    }

    /** Changes with a member's origin or shape object, not with the order the members come in. */
    private static long signature(List<ReflectionMerge.Member> members) {
        long h = members.size();
        for (var m : members) h += HashCommon.mix(m.origin().asLong() * 31 + System.identityHashCode(m.shape()));
        return h;
    }

    /** Has a worker pack {@code region} as it is now; a change from here on marks it again. */
    private static void pack(Region region, ClientLevel level, RenderDetail detail, long tick) {
        region.dirty = false;
        var corner = region.corner;
        var members = List.copyOf(region.members);
        var pipes = region.pipes == null ? List.<PipeReflectionIndex.Cell>of() : region.pipes.cells();
        region.pending = CompletableFuture.supplyAsync(() -> {
            var cursor = new BlockPos.MutableBlockPos();
            return ReflectionMerge.of(corner, members, pipes, detail, pos -> level.getBrightness(LightLayer.SKY, cursor.set(pos)), tick);
        }, Util.backgroundExecutor());
    }

    /** {@code region}'s packed mesh in place of the buffer it drew. A failure of the worker comes out here, to {@link #GUARD}. */
    private static void upload(Region region) {
        var pending = region.pending;
        region.pending = null;
        try (var merge = pending.join()) {
            region.close();
            region.triangles = region.vertices = region.bufferBytes = 0;
            region.box = merge.box;
            region.size = merge.size;
            if (merge.mesh == null) return;
            var state = merge.mesh.drawState();
            var buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            try {
                buffer.bind();
                buffer.upload(merge.mesh);
                region.buffer = buffer;
            } finally {
                VertexBuffer.unbind();
                if (region.buffer == null) buffer.close();
            }
            region.triangles = state.indexCount() / 3;
            region.vertices = state.vertexCount();
            region.bufferBytes = state.vertexCount() * state.format().getVertexSize() + state.indexCount() * state.indexType().bytes;
            region.sky = merge.sky;
        }
    }

    /** Gives every buffer back (logout, a resource reload's new detail, the pass turned off). */
    public static void release() {
        REGIONS.values().forEach(Region::close);
        REGIONS.clear();
        ReflectionMerge.clear();
        builtLevel = null;
        seenCount = -1;
        skyTick = Long.MIN_VALUE;
        draws = triangles = vertices = bufferBytes = 0;
    }
}
