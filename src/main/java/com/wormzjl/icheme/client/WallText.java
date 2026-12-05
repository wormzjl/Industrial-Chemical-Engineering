package com.wormzjl.icheme.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.client.fx.FxCompat;
import com.wormzjl.icheme.client.gui.control.WallDetails;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Native font glyphs laid out once for a wall picture, drawn at the game's frame resolution. */
@EventBusSubscriber(modid = IChemE.MOD_ID, value = Dist.CLIENT)
public final class WallText {
    /** The foreground's distance out from the background, in logical wall pixels. */
    static final float DEPTH = .5f;
    private static final int ATLAS_SIZE = 256;
    // Append the glyph bounds after the vanilla attributes so their indices also work with the vanilla text shader.
    private static final VertexFormat FILTERED_FORMAT = VertexFormat.builder()
            .add("Position", VertexFormatElement.POSITION)
            .add("Color", VertexFormatElement.COLOR)
            .add("UV0", VertexFormatElement.UV0)
            .add("UV2", VertexFormatElement.UV2)
            .add("UV1", VertexFormatElement.UV1)
            .build();
    private static final Map<RenderType, RenderType> FILTERED = new IdentityHashMap<>();
    private static final WallText EMPTY = new WallText(List.of());
    private static @Nullable ShaderInstance shader;

    private record GlyphVertex(float x, float y, float z, int colour, float u, float v, int light) {}
    private record Batch(RenderType vanilla, RenderType filtered, List<GlyphVertex> vertices, int[] bounds) {}

    private final List<Batch> batches;

    private WallText(List<Batch> batches) {
        this.batches = batches;
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent event) {
        shader = null;
        FILTERED.clear();
        var id = ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "wall_text");
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), id, FILTERED_FORMAT),
                    loaded -> shader = loaded);
        } catch (Exception | LinkageError failure) {
            IChemE.LOGGER.warn("Display wall text shader did not load; display walls use Minecraft's text shader", failure);
        }
    }

    static WallText capture(List<WallDetails.Label> labels) {
        if (labels.isEmpty()) return EMPTY;
        var atlases = new LinkedHashMap<RenderType, Capture>();
        MultiBufferSource sink = type -> atlases.computeIfAbsent(type, unused -> new Capture());
        var font = Minecraft.getInstance().font;
        var language = Language.getInstance();
        var pose = new Matrix4f();
        for (var label : labels) {
            var glyphs = language.getVisualOrder(FormattedText.of(label.text()));
            pose.translation(label.x(), label.y(), DEPTH).scale(label.scale(), label.scale(), 1);
            font.drawInBatch(glyphs, 0, 0, label.colour(), false, pose, sink, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        }
        var batches = new ArrayList<Batch>(atlases.size());
        for (var atlas : atlases.entrySet()) {
            var type = atlas.getKey();
            var vertices = atlas.getValue().finish();
            batches.add(new Batch(type, FILTERED.computeIfAbsent(type, WallText::filtered), vertices, glyphBounds(vertices)));
        }
        return new WallText(List.copyOf(batches));
    }

    void draw(Matrix4f pose, MultiBufferSource buffers) {
        if (batches.isEmpty()) return;
        var iris = FxCompat.iris();
        boolean filter = shader != null && !iris.packInUse() && iris.known();
        var position = new Vector3f();
        for (var batch : batches) {
            var sink = buffers.getBuffer(filter ? batch.filtered() : batch.vanilla());
            var vertices = batch.vertices();
            for (int i = 0; i < vertices.size(); i++) {
                var vertex = vertices.get(i);
                pose.transformPosition(vertex.x(), vertex.y(), vertex.z(), position);
                sink.addVertex(position.x, position.y, position.z)
                        .setColor(vertex.colour()).setUv(vertex.u(), vertex.v()).setLight(vertex.light());
                if (filter) {
                    int bounds = batch.bounds()[i / 4];
                    sink.setUv1(bounds & 0xffff, bounds >>> 16);
                }
            }
        }
    }

    private static int[] glyphBounds(List<GlyphVertex> vertices) {
        var packed = new int[vertices.size() / 4];
        for (int glyph = 0; glyph < packed.length; glyph++) {
            int first = glyph * 4;
            var corner = vertices.get(first);
            float minU = corner.u(), maxU = minU, minV = corner.v(), maxV = minV;
            for (int i = first + 1; i < first + 4; i++) {
                var vertex = vertices.get(i);
                minU = Math.min(minU, vertex.u());
                maxU = Math.max(maxU, vertex.u());
                minV = Math.min(minV, vertex.v());
                maxV = Math.max(maxV, vertex.v());
            }
            packed[glyph] = packGlyphBounds(minU, minV, maxU, maxV);
        }
        return packed;
    }

    /** FontTexture uses 256 texels per side and insets its UV endpoints by 0.01 texel. Round before converting the far bounds to inclusive indices. */
    static int packGlyphBounds(float minU, float minV, float maxU, float maxV) {
        int left = Math.round(minU * ATLAS_SIZE), right = Math.round(maxU * ATLAS_SIZE) - 1;
        int top = Math.round(minV * ATLAS_SIZE), bottom = Math.round(maxV * ATLAS_SIZE) - 1;
        return left | right << 8 | top << 16 | bottom << 24;
    }

    private static RenderType filtered(RenderType vanilla) {
        // Keep the glyph atlas, blending, depth and fog state of the native text pass.
        return new RenderType("icheme_wall_text", FILTERED_FORMAT, vanilla.mode(), vanilla.bufferSize(),
                vanilla.affectsCrumbling(), vanilla.sortOnUpload(), () -> {
                    vanilla.setupRenderState();
                    var wallShader = shader;
                    if (wallShader == null) return;
                    var active = RenderSystem.getShader();
                    boolean intensity = active == GameRenderer.getRendertypeTextIntensityShader();
                    if (intensity || active == GameRenderer.getRendertypeTextShader()) {
                        wallShader.safeGetUniform("GlyphIntensity").set(intensity ? 1 : 0);
                        RenderSystem.setShader(() -> wallShader);
                    }
                }, vanilla::clearRenderState) {};
    }

    /** Captures the standard position, colour, UV and light attributes submitted by baked glyphs. */
    private static final class Capture implements VertexConsumer {
        private final List<GlyphVertex> vertices = new ArrayList<>();
        private final Vector3f position = new Vector3f();
        private float x, y, z, u, v;
        private int colour;

        @Override
        public VertexConsumer addVertex(Matrix4f matrix, float x, float y, float z) {
            matrix.transformPosition(x, y, z, position);
            return addVertex(position.x, position.y, position.z);
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            colour = alpha << 24 | red << 16 | green << 8 | blue;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            this.u = u;
            this.v = v;
            return this;
        }

        @Override
        public VertexConsumer setLight(int light) {
            vertices.add(new GlyphVertex(x, y, z, colour, u, v, light));
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return setLight(v << 16 | u);
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }

        List<GlyphVertex> finish() {
            return List.copyOf(vertices);
        }
    }
}
