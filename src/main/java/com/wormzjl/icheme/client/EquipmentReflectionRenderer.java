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
import com.wormzjl.icheme.client.model.PipeSurface;
import com.wormzjl.icheme.client.model.ReflectionDepth;
import com.wormzjl.icheme.client.model.ReflectionLaw;
import com.wormzjl.icheme.client.model.ReflectionMesh;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.BoundedCache;
import com.wormzjl.icheme.science.equipment.RenderDetail;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.LoadedEquipment;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongToIntFunction;

/**
 * Render thread only: the equipment reflection pass (owner, 2026-11-18: "Build B"; batch 2026-11-18-equipment-reflections,
 * REFLECTION_PASS_REVIEW.md). After the solid blocks, the shiny facets of every structure within
 * {@code reflection_range} ({@link ReflectionMesh}) are drawn again through {@code icheme:equipment_reflection}, which
 * keeps {@code 1 - F} of what the chunk mesh drew there and adds a grey sheen and the sun's highlight ({@link ReflectionLaw}): depth
 * test LEQUAL with no depth write, each vertex pulled towards the eye by {@link ReflectionDepth#pull}, back faces culled
 * as the shells are. As {@link EquipmentBodyRenderer}, the structures whose origins share a {@link #REGION}-block square
 * are merged into one indexed static mesh, merged again (one a frame) when a member or its light changes, and drawn in one call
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

    private record Key(EquipmentShape shape, RenderDetail detail) {}

    private record Member(BlockPos origin, EquipmentShape shape) {}

    private static final class Region {
        final BlockPos corner;
        long signature;
        boolean dirty;
        List<Member> members = List.of();
        @Nullable PipeReflectionIndex.Region pipes;
        @Nullable VertexBuffer buffer;
        @Nullable ReflectionSkySamples sky;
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
        }
    }

    /** Meshes by shape and detail; equal structures share one. Bounded: a region merge rebuilds what it misses. */
    private static final Map<Key, ReflectionMesh> MESHES = new LinkedHashMap<>(16, .75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, ReflectionMesh> eldest) {
            return size() > 64;
        }
    };
    private static final Map<Long, Region> REGIONS = new HashMap<>();
    // Detail and level changes clear both caches. Common straight runs share a single local mesh.
    private static final BoundedCache<PipeSurface, ReflectionMesh> PIPE_MESHES =
            new BoundedCache<>(512, 512_000, ReflectionMesh::vertices);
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

        // Members within the range (and half a region more); a hash of what the regions are built from.
        var structures = EquipmentShellBlockEntity.clientStructures(level);
        long hash = System.identityHashCode(level) * 31L + range;
        int count = 0;
        for (var structure : structures) {
            var shape = structure.shape();
            var origin = structure.origin();
            if (shape == null || !near(origin, shape, camera.x, camera.y, camera.z, keep)) continue;
            hash = (hash * 31 + origin.asLong()) * 31 + System.identityHashCode(shape);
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
                if (!region.dirty && region.sky != null && region.sky.changed(tick, readSky)) region.dirty = true;
            }
        }

        // Merge at most one changed region this frame, the nearest in view first.
        var frustum = event.getFrustum();
        Region next = null;
        double best = Double.MAX_VALUE;
        for (var region : REGIONS.values()) {
            if (!region.dirty) continue;
            double d = distanceSqr(region.corner, camera.x, camera.z) - (region.box != null && frustum.isVisible(region.box) ? 1e9 : 0);
            if (d < best) {
                best = d;
                next = region;
            }
        }
        if (next != null) merge(next, level, detail, tick);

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

    private static boolean near(BlockPos origin, EquipmentShape shape, double x, double y, double z, double reach) {
        double dx = Math.max(Math.max(origin.getX() - x, 0), x - origin.getX() - shape.sizeX());
        double dy = Math.max(Math.max(origin.getY() - y, 0), y - origin.getY() - shape.sizeY());
        double dz = Math.max(Math.max(origin.getZ() - z, 0), z - origin.getZ() - shape.sizeZ());
        return dx * dx + dy * dy + dz * dz <= reach * reach;
    }

    private static double distanceSqr(BlockPos corner, double x, double z) {
        double dx = corner.getX() + REGION / 2.0 - x, dz = corner.getZ() + REGION / 2.0 - z;
        return dx * dx + dz * dz;
    }

    /** This frame's members of each region; a region whose signature changed is marked to merge, one with none left is released. */
    private static void regions(ClientLevel level, java.util.Collection<LoadedEquipment.Structure> structures,
            double x, double y, double z, double keep, long cameraRegion, int range) {
        var now = new HashMap<Long, List<Member>>();
        for (var structure : structures) {
            var shape = structure.shape();
            var origin = structure.origin();
            if (shape == null || !near(origin, shape, x, y, z, keep)) continue;
            long id = ReflectionMesh.region(origin.getX(), origin.getZ());
            now.computeIfAbsent(id, k -> new ArrayList<>()).add(new Member(origin, shape));
        }
        // Only consult occupied pipe cells on rebuild. A one-region margin covers protruding fitting geometry.
        int rx = (int) (cameraRegion >> 32), rz = (int) cameraRegion;
        int radius = Math.ceilDiv(range, REGION) + 1;
        for (int i = rx - radius; i <= rx + radius; i++) {
            for (int j = rz - radius; j <= rz + radius; j++) {
                long id = ReflectionMesh.region(i * REGION, j * REGION);
                if (PipeReflectionIndex.region(level, id) != null) now.putIfAbsent(id, List.of());
            }
        }
        var gone = REGIONS.entrySet().iterator();
        while (gone.hasNext()) {
            var e = gone.next();
            if (!now.containsKey(e.getKey())) {
                e.getValue().close();
                gone.remove();
            }
        }
        for (var e : now.entrySet()) {
            long id = e.getKey();
            var region = REGIONS.get(id);
            if (region == null) {
                region = new Region(new BlockPos((int) (id >> 32) * REGION, 0, (int) id * REGION));
                region.dirty = true;
                REGIONS.put(id, region);
            }
            long signature = signature(e.getValue());
            var pipes = PipeReflectionIndex.region(level, id);
            if (region.dirty || signature != region.signature || region.pipes != pipes) {
                region.signature = signature;
                region.members = e.getValue();
                region.pipes = pipes;
                region.dirty = true;
            }
        }
    }

    private static long signature(List<Member> members) {
        long h = members.size();
        for (var m : members)
            h = (h * 31 + m.origin().asLong()) * 31 + System.identityHashCode(m.shape());
        return h;
    }

    /**
     * One region's mesh from its members' meshes, offset from the region's corner: each vertex's sky light (read at the
     * block just outside the surface, 0 to 15) in Color's alpha, head-on sheen and grazing gain in UV0, the highlight's power and strength x 100 in
     * UV2, the smooth normal in Normal.
     */
    private static void merge(Region region, ClientLevel level, RenderDetail detail, long tick) {
        region.dirty = false;
        region.close();
        region.triangles = region.vertices = region.bufferBytes = 0;
        var c = region.corner;
        var skyLights = new Long2IntOpenHashMap();
        var cursor = new BlockPos.MutableBlockPos();
        LongToIntFunction read = pos -> level.getBrightness(LightLayer.SKY, cursor.set(pos));
        LongToIntFunction sky = pos -> skyLights.computeIfAbsent(pos, read);
        try (var packed = new ReflectionVertexBuffer()) {
            double size = 0;
            for (var member : region.members) {
                var shape = member.shape();
                var mesh = MESHES.computeIfAbsent(new Key(shape, detail), k -> ReflectionMesh.of(k.shape(), k.detail()));
                append(packed, member.origin(), c, mesh, sky);
                size = Math.max(size, Math.max(shape.sizeX(), Math.max(shape.sizeY(), shape.sizeZ())));
            }
            if (region.pipes != null) {
                for (var cell : region.pipes.cells()) {
                    for (var surface : cell.sources()) {
                        var mesh = PIPE_MESHES.computeIfAbsent(surface, key -> key.mesh(detail));
                        append(packed, cell.pos(), c, mesh, sky);
                    }
                }
            }
            if (packed.indexCount() == 0) return;
            try (var built = packed.build()) {
                var state = built.drawState();
                var buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                try {
                    buffer.bind();
                    buffer.upload(built);
                    region.buffer = buffer;
                } finally {
                    VertexBuffer.unbind();
                    if (region.buffer == null) buffer.close();
                }
                region.triangles = state.indexCount() / 3;
                region.vertices = state.vertexCount();
                region.bufferBytes = state.vertexCount() * state.format().getVertexSize() + state.indexCount() * state.indexType().bytes;
                // Pre-merge interior samples are needed too: a new shadow can restore the tiled triangles.
                region.sky = new ReflectionSkySamples(skyLights, tick, c.hashCode());
                region.box = packed.bounds().move(c);
                region.size = region.pipes == null ? size : Math.max(size,
                        Math.max(region.box.getXsize(), Math.max(region.box.getYsize(), region.box.getZsize())));
            }
        }
    }

    private static void append(ReflectionVertexBuffer packed, BlockPos origin, BlockPos corner, ReflectionMesh mesh, LongToIntFunction sky) {
        float dx = origin.getX() - corner.getX(), dy = origin.getY() - corner.getY(), dz = origin.getZ() - corner.getZ();
        float[] positions = mesh.positions(), normals = mesh.normals();
        byte[] finishes = mesh.classes();
        mesh.emit(vertex -> {
            int j = 3 * vertex;
            int x = origin.getX() + (int) Math.floor(positions[j] + .5 * normals[j]);
            int y = origin.getY() + (int) Math.floor(positions[j + 1] + .5 * normals[j + 1]);
            int z = origin.getZ() + (int) Math.floor(positions[j + 2] + .5 * normals[j + 2]);
            return sky.applyAsInt(BlockPos.asLong(x, y, z));
        }, (vertex, light) -> {
            int j = 3 * vertex;
            packed.add(positions[j] + dx, positions[j + 1] + dy, positions[j + 2] + dz,
                    normals[j], normals[j + 1], normals[j + 2], finishes[vertex], light);
        });
    }

    /** Gives every buffer back (logout, a resource reload's new detail, the pass turned off). */
    public static void release() {
        REGIONS.values().forEach(Region::close);
        REGIONS.clear();
        MESHES.clear();
        PIPE_MESHES.clear();
        builtLevel = null;
        seenCount = -1;
        skyTick = Long.MIN_VALUE;
        draws = triangles = vertices = bufferBytes = 0;
    }
}
