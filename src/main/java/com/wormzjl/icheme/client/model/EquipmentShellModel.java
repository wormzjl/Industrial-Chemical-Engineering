package com.wormzjl.icheme.client.model;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.client.MachineAnimation;
import com.wormzjl.icheme.science.equipment.Mesh;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.PortMarkings;
import com.wormzjl.icheme.science.equipment.RenderDetail;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.IDynamicBakedModel;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.geometry.IUnbakedGeometry;
import net.neoforged.neoforge.client.model.lighting.QuadLighter;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.LongToIntFunction;
import java.util.function.ToIntFunction;

/**
 * Chunk-meshed model of a vessel shell cell (batch 2026-10-15-custom-equipment-rendering, route A1). The cell's key
 * arrives as model data from its block entity; the quads of a key are built once from {@link ShapeRasterizer#surface}
 * and cached, and body cells share one key per column. Quads stay inside the cell, carry smooth vertex normals and have
 * no ambient occlusion; their directional shade is baked into the vertex colour from the smooth normal (owner report
 * 2026-10-16: the per-quad six-step shade banded a round shell), so vanilla and Sodium shade them alike.
 * Without model data (Distant Horizons asks that way) the model is empty and the particle sprite gives the colour.
 * Units' moving parts are left out ({@link ShapeRasterizer#fixedSurface}): {@link MachineAnimation} draws them, moving or
 * at rest, so its switch meshes no chunk again. A cell caches solid and glass layers separately; only cells containing
 * glass request the translucent chunk pass.
 *
 * <p>Two variants (decision X5 A, {@link ShellVariant}; RELIEF_SPRITES_PLAN.md 4.2): without a shader pack the relief
 * sprites' baked albedo and today's baked shade; with one (and {@code pbr_textures} on) their flat albedo
 * ({@code <material>_flat} in the model JSON, the baked sprite where a material has none) and an unshaded vertex colour,
 * so the pack lights the cell from the sprites' normal maps. The variant is read once per cell bake; the cache keys on it.
 */
public final class EquipmentShellModel implements IDynamicBakedModel {
    public static final ResourceLocation LOADER_ID = ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "equipment_shell");
    public static final IGeometryLoader<Geometry> LOADER = (json, context) -> new Geometry();
    private static final int CACHE = 4096;
    private static final ModelProperty<LitCell> SURFACE_LIGHT = new ModelProperty<>();
    /** Resolve chunk passes once the renderer requests them; geometry baking only needs the atlas. */
    static final class RenderLayers {
        static final ChunkRenderTypeSet SOLID = ChunkRenderTypeSet.of(RenderType.solid());
        static final ChunkRenderTypeSet GLASS = ChunkRenderTypeSet.of(RenderType.solid(), RenderType.translucent());
    }
    private final TextureAtlasSprite[] sprites;
    /** The flat variant's sprites ({@link ShellVariant#FLAT}). */
    private final TextureAtlasSprite[] flat;
    private final TextureAtlasSprite paintedPipe, paintedFlange;
    private final MillSprites mill, satin;
    private final TextureAtlasSprite particle;
    private final com.wormzjl.icheme.science.equipment.RenderDetail detail;
    /** Rebuilt with the model on every resource reload, since quads embed atlas coordinates. Meshing threads share them. */
    private final Map<DrawnCell, Layers> quads = new ConcurrentHashMap<>();
    private record DrawnCell(ShellVariant variant, ShapeRasterizer.CellKey cell, int nozzlePaint) {}
    /** The sprites of the model last baked, for parts drawn outside the chunk mesh ({@link #sprite}). */
    private record Active(TextureAtlasSprite[] sprites, TextureAtlasSprite[] flat, MillSprites mill, com.wormzjl.icheme.science.equipment.RenderDetail detail) {
        TextureAtlasSprite[] of(ShellVariant variant) {return variant == ShellVariant.FLAT ? flat : sprites;}
    }
    private record MillSprites(@Nullable TextureAtlasSprite baked, @Nullable TextureAtlasSprite flat) {
        @Nullable TextureAtlasSprite of(ShellVariant variant) {return variant == ShellVariant.FLAT ? flat : baked;}
    }
    private static volatile @Nullable Active current;

    private EquipmentShellModel(TextureAtlasSprite[] sprites, TextureAtlasSprite[] flat, TextureAtlasSprite paintedPipe,
            TextureAtlasSprite paintedFlange, MillSprites mill, MillSprites satin, TextureAtlasSprite particle) {
        this.sprites = sprites;
        this.flat = flat;
        this.paintedPipe = paintedPipe;
        this.paintedFlange = paintedFlange;
        this.mill = mill;
        this.satin = satin;
        detail = com.wormzjl.icheme.client.ClientConfig.renderDetail();
        this.particle = particle;
        current = new Active(sprites, flat, mill, detail);
    }

    /**
     * The variant a cell bakes on now: FLAT while a shader pack is in use and {@code pbr_textures} is on; REFLECTED while
     * the reflection pass draws ({@code EquipmentReflectionRenderer.active}); BAKED otherwise.
     */
    public static ShellVariant variant() {
        return ShellVariant.of(com.wormzjl.icheme.client.ClientConfig.pbrTextures(), com.wormzjl.icheme.client.fx.FxCompat.iris().packInUse(),
                com.wormzjl.icheme.client.EquipmentReflectionRenderer.active());
    }

    /** The sprite of {@code material} in the model last baked, of the current {@link #variant}, or null before the first bake. */
    public static @Nullable TextureAtlasSprite sprite(Mesh.Material material) {
        var active = current;
        return active == null ? null : active.of(variant())[material.ordinal()];
    }

    /** The model's ordinary sprites for {@link PolygonBake}. */
    public static final PolygonBake.Atlas<TextureAtlasSprite> ATLAS = atlas(EquipmentShellModel::sprite);

    /** The ordinary steel pipe finish for a placed coarse body, or null if the atlas does not provide it. */
    public static @Nullable TextureAtlasSprite millSprite() {
        var active = current;
        return active == null ? null : active.mill().of(variant());
    }

    public static PolygonBake.Atlas<TextureAtlasSprite> atlas(Function<Mesh.Material, TextureAtlasSprite> sprites) {
        return new PolygonBake.Atlas<>() {
            @Override public @Nullable TextureAtlasSprite sprite(Mesh.Material material) {return sprites.apply(material);}
            @Override public float u(TextureAtlasSprite sprite, float u) {return sprite.getU(u);}
            @Override public float v(TextureAtlasSprite sprite, float v) {return sprite.getV(v);}
        };
    }

    public static boolean millPipe(Mesh.Polygon polygon) {
        return polygon.material() == Mesh.Material.PIPE && polygon.pipework();
    }

    /** The profile of the atlas/model actually baked, so a config edit cannot mix old chunk meshes with new bodies. */
    public static com.wormzjl.icheme.science.equipment.RenderDetail detail() {
        var active = current;
        return active == null ? com.wormzjl.icheme.science.equipment.RenderDetail.NORMAL : active.detail();
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        var key = data.get(EquipmentShellBlockEntity.CELL);
        if (key == null) return data;
        var located = PipeMillFinish.at(data, pos);
        if (detail != com.wormzjl.icheme.science.equipment.RenderDetail.NORMAL) return located;
        var variant = variant();
        var layers = baked(variant, key, data);

        var cursor = new BlockPos.MutableBlockPos();
        LongToIntFunction light = DrumSurfaceLight.cached(pos, packed -> LevelRenderer.getLightColor(level, cursor.set(packed)));
        // Every cell's facets take the light of the cells they face where one is brighter (DrumSurfaceLight.facing); a lying
        // drum's skin is lit continuously at every cell.
        var solid = DrumSurfaceLight.brighterNeighbour(pos.getX(), pos.getY(), pos.getZ(), light) ? lightFacing(layers.solid(), pos, light) : null;
        var skin = key.shape().saddles() && !layers.skin().isEmpty() ? lightSkin(layers.skin(), pos, light) : null;
        if (solid == null && skin == null) return located;
        return located.derive().with(SURFACE_LIGHT, new LitCell(variant, solid, skin)).build();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType renderType) {
        var key = data.get(EquipmentShellBlockEntity.CELL);
        if (side != null || key == null) return List.of();
        var variant = variant();
        var layers = baked(variant, key, data);
        if (renderType != null && renderType == RenderType.translucent()) return layers.glass();
        var lit = data.get(SURFACE_LIGHT);
        boolean current = lit != null && lit.variant() == variant;
        var base = renderType == null ? layers.all() : current && lit.solid() != null ? lit.solid() : layers.solid();
        var skin = current && lit.skin() != null ? lit.skin() : layers.skin();
        var millSprite = mill.of(variant);
        boolean milled = !layers.mill().isEmpty();
        if (skin.isEmpty() && !milled) return base;
        // One list per request: the cell's quads, then its drum skin, then its mill pipework toned by world position.
        var out = new ArrayList<BakedQuad>(base.size() + skin.size() + (milled ? layers.mill().size() : 0));
        out.addAll(base);
        out.addAll(skin);
        if (milled) PipeMillFinish.shadeInto(layers.mill(), data.get(PipeMillFinish.POSITION), millSprite, satin.of(variant), out);
        return Collections.unmodifiableList(out);
    }

    /** A cell's quads with their light baked for its place: its solid layer (null where flat light is right) and a lying drum's skin (null for none). */
    private record LitCell(ShellVariant variant, @Nullable List<BakedQuad> solid, @Nullable List<BakedQuad> skin) {}

    /** Copy only the drum skin's lightmap. The geometry cache remains independent of world position and light. */
    static List<BakedQuad> lightSkin(List<BakedQuad> skin, BlockPos pos, LongToIntFunction light) {
        return relit(skin, (vertices, vertex) -> {
            int p = vertex + IQuadTransformer.POSITION, n = vertices[vertex + IQuadTransformer.NORMAL];
            return DrumSurfaceLight.skin(pos, Float.intBitsToFloat(vertices[p]), Float.intBitsToFloat(vertices[p + 1]),
                    Float.intBitsToFloat(vertices[p + 2]), (byte) n, (byte) (n >> 8), (byte) (n >> 16), light);
        });
    }

    /** Copy a cell's quads with each vertex lit from the cells its normal faces ({@link DrumSurfaceLight#facing}). */
    static List<BakedQuad> lightFacing(List<BakedQuad> quads, BlockPos pos, LongToIntFunction light) {
        return relit(quads, (vertices, vertex) -> {
            int n = vertices[vertex + IQuadTransformer.NORMAL];
            return DrumSurfaceLight.facing(pos.getX(), pos.getY(), pos.getZ(), (byte) n, (byte) (n >> 8), (byte) (n >> 16), light);
        });
    }

    private interface VertexLight {int at(int[] vertices, int vertex);}

    /** The quads with each vertex's lightmap from {@code light}; the cached quads stay unlit. */
    private static List<BakedQuad> relit(List<BakedQuad> quads, VertexLight light) {
        var lit = new ArrayList<BakedQuad>(quads.size());
        for (var quad : quads) {
            var vertices = quad.getVertices().clone();
            for (int vertex = 0; vertex < vertices.length; vertex += IQuadTransformer.STRIDE)
                vertices[vertex + IQuadTransformer.UV2] = light.at(vertices, vertex);
            lit.add(new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), quad.getSprite(),
                    quad.isShade(), quad.hasAmbientOcclusion()));
        }
        return List.copyOf(lit);
    }

    private Layers baked(ShellVariant variant, ShapeRasterizer.CellKey key, ModelData data) {
        var paint = data.get(EquipmentShellBlockEntity.NOZZLE_PAINT);
        var cached = new DrawnCell(variant, key, paint == null ? 0 : paint);
        var baked = quads.get(cached);
        if (baked == null) {
            if (quads.size() >= CACHE) quads.clear();
            baked = quads.computeIfAbsent(cached, this::bake);
        }
        return baked;
    }

    /** A cell's quads without its moving parts. */
    private record Layers(List<BakedQuad> solid, List<BakedQuad> glass, List<BakedQuad> all, List<BakedQuad> mill, List<BakedQuad> skin) {
    }

    /**
     * Each convex polygon becomes a fan of quads; a last single triangle repeats its final vertex. A painted material's
     * quads carry its paint channel as their tint index, so the cell's paint colours them as the chunk is meshed.
     */
    /** The variant of the cell baked last, null before the first: a config change re-meshes chunks only when it moves. */
    private static volatile @Nullable ShellVariant lastBaked;

    /** Whether cells baked so far are of another variant than {@link #variant} gives now ({@code EquipmentClient}). */
    public static boolean variantChanged() {
        var last = lastBaked;
        return last != null && last != variant();
    }

    private Layers bake(DrawnCell cached) {
        lastBaked = cached.variant();
        var variant = cached.variant();
        var sprites = variant == ShellVariant.FLAT ? this.flat : this.sprites;
        var key = cached.cell();
        // Under a shader pack the shells draw finer (RenderDetail.FINE): the pack lights each quad flat.
        var drawn = variant == ShellVariant.FLAT && detail == com.wormzjl.icheme.science.equipment.RenderDetail.NORMAL
                ? com.wormzjl.icheme.science.equipment.RenderDetail.FINE : detail;
        return layers(cached, drawn, bake(PortMarkings.surface(key), sprites, Mesh.Material::channel, WHITE, variant),
                sprites, mill.of(variant));
    }

    private Layers layers(DrawnCell drawn, RenderDetail detail, List<BakedQuad> markings, TextureAtlasSprite[] sprites,
            @Nullable TextureAtlasSprite millSprite) {
        var solids = new ArrayList<BakedQuad>();
        var glasses = new ArrayList<BakedQuad>();
        var pipework = new ArrayList<BakedQuad>();
        var skin = new ArrayList<BakedQuad>();
        var variant = drawn.variant();
        var satinSprite = satin.of(variant);
        boolean horizontalDrum = drawn.cell().shape().saddles();
        for (var polygon : ShapeRasterizer.chunkBodySurface(drawn.cell(), detail)) {
            var material = polygon.material();
            if (millSprite != null && millPipe(polygon)) {
                bakePolygon(pipework, polygon, millSprite, material.channel(), 0xffffff, variant);
            } else {
                var layer = material == Mesh.Material.GLASS ? glasses : horizontalDrum && ReflectionMesh.isDrumSkinMaterial(material) ? skin : solids;
                bakePolygon(layer, polygon, sprites[material.ordinal()], material.channel(), 0xffffff, variant);
            }
        }
        ShapeRasterizer.visitNozzleSurface(drawn.cell(), detail, (slot, polygons) -> {
            int channelBase = 2 * slot;
            for (var polygon : polygons) {
                var material = polygon.material();
                int channel = PipeSurface.paintChannel(material);
                if (channel >= 0 && (drawn.nozzlePaint() >> (channelBase + channel) & 1) != 0) {
                    int tint = EquipmentShellBlockEntity.FIRST_NOZZLE_TINT + channelBase + channel;
                    if (channel == Paint.BODY && satinSprite != null) {
                        bakePolygon(pipework, polygon, satinSprite, tint, 0xffffff, variant);
                    } else {
                        var sprite = channel == Paint.BODY ? paintedPipe : paintedFlange;
                        bakePolygon(solids, polygon, sprite, tint, 0xffffff, variant);
                    }
                } else if (millSprite != null && millPipe(polygon)) {
                    bakePolygon(pipework, polygon, millSprite, material.channel(), 0xffffff, variant);
                } else {
                    bakePolygon(solids, polygon, sprites[material.ordinal()], material.channel(), 0xffffff, variant);
                }
            }
        });
        var solid = marked(List.copyOf(solids), markings);
        var glass = List.copyOf(glasses);
        return new Layers(solid, glass, marked(solid, glass), List.copyOf(pipework), List.copyOf(skin));
    }

    private static final java.util.function.ToIntFunction<Mesh.Material> WHITE = material -> 0xffffff;

    private static List<BakedQuad> marked(List<BakedQuad> surface,List<BakedQuad> markings) {
        if(markings.isEmpty())return surface;
        var out=new ArrayList<BakedQuad>(surface.size()+markings.size());out.addAll(surface);out.addAll(markings);
        return List.copyOf(out);
    }

    /**
     * Each convex polygon as a fan of quads, a last single triangle repeating its final vertex; sprites by material, and
     * {@code painted}: tinted by the material's paint channel (a vessel's), or never (a pipeline device's).
     */
    public static List<BakedQuad> bake(List<Mesh.Polygon> polygons, TextureAtlasSprite[] sprites, boolean painted) {
        java.util.function.ToIntFunction<Mesh.Material> tints = painted ? Mesh.Material::channel : material -> -1;
        return bake(polygons, sprites, tints);
    }

    /** As {@link #bake(List, TextureAtlasSprite[], boolean)}, each material's quads with the tint index {@code tint} gives it (-1: none). */
    public static List<BakedQuad> bake(List<Mesh.Polygon> polygons, TextureAtlasSprite[] sprites, java.util.function.ToIntFunction<Mesh.Material> tints) {
        return bake(polygons,sprites,tints,WHITE);
    }

    static List<BakedQuad> bake(List<Mesh.Polygon> polygons, TextureAtlasSprite[] sprites,
            java.util.function.ToIntFunction<Mesh.Material> tints, ShellVariant variant) {
        return bake(polygons, sprites, tints, WHITE, variant);
    }

    /** Fixed material colours multiplied by the same lighting as uncoloured surfaces, without a block tint lookup. */
    public static List<BakedQuad> bake(List<Mesh.Polygon> polygons, TextureAtlasSprite[] sprites, java.util.function.ToIntFunction<Mesh.Material> tints, java.util.function.ToIntFunction<Mesh.Material> colours) {
        return bake(polygons, sprites, tints, colours, ShellVariant.BAKED);
    }

    /**
     * As above, on {@code variant}: {@link ShellVariant#FLAT} an unshaded vertex colour the shader pack shades;
     * {@link ShellVariant#REFLECTED} the shade without the sheen, the reflection pass drawing the highlight.
     */
    private static List<BakedQuad> bake(List<Mesh.Polygon> polygons, TextureAtlasSprite[] sprites, java.util.function.ToIntFunction<Mesh.Material> tints, java.util.function.ToIntFunction<Mesh.Material> colours, ShellVariant variant) {
        var out = new ArrayList<BakedQuad>();
        for (var polygon : polygons) {
            var material = polygon.material();
            bakePolygon(out, polygon, sprites[material.ordinal()], tints.applyAsInt(material), colours.applyAsInt(material), variant);
        }
        return List.copyOf(out);
    }

    /** Bake a placed line with its ordinary pipe finish where the geometry identifies pipework. */
    static List<BakedQuad> bake(List<Mesh.Polygon> polygons, TextureAtlasSprite[] sprites, ToIntFunction<Mesh.Material> tints,
            ShellVariant variant, @Nullable TextureAtlasSprite millPipe, boolean plainPipe) {
        var out = new ArrayList<BakedQuad>();
        for (var polygon : polygons) {
            var material = polygon.material();
            var sprite = millPipe != null && material == Mesh.Material.PIPE && (plainPipe || polygon.pipework())
                    ? millPipe : sprites[material.ordinal()];
            bakePolygon(out, polygon, sprite, tints.applyAsInt(material), 0xffffff, variant);
        }
        return List.copyOf(out);
    }

    private static void bakePolygon(List<BakedQuad> out, Mesh.Polygon polygon, TextureAtlasSprite sprite, int tint, int colour, ShellVariant variant) {
        for (int first = 1; first + 1 < polygon.size(); first += 2)
            out.add(quad(polygon, sprite, tint, colour, variant, 0, first, first + 1, Math.min(first + 2, polygon.size() - 1)));
    }

    /**
     * A painted line's sprites for every {@link #painted} mask, indexed by it (index 0 is {@code bare}): {@code bare} with
     * its painted parts swapped for the neutral sprites the line's tint colours, {@code painted_pipe} for the primary
     * ({@link Paint#BODY}, the pipe) and {@code painted_flange} for the secondary ({@link Paint#STRUCTURE}, the flanges).
     */
    public static TextureAtlasSprite[][] paintedLines(IGeometryBakingContext context, Function<Material, TextureAtlasSprite> sprites, TextureAtlasSprite[] bare) {
        var out = new TextureAtlasSprite[4][];
        for (int painted = 0; painted < 4; painted++) {
            out[painted] = bare.clone();
            if ((painted >> Paint.BODY & 1) != 0 && context.hasMaterial("painted_pipe")) out[painted][Mesh.Material.PIPE.ordinal()] = sprites.apply(context.getMaterial("painted_pipe"));
            if ((painted >> Paint.STRUCTURE & 1) != 0 && context.hasMaterial("painted_flange")) out[painted][Mesh.Material.FLANGE.ordinal()] = sprites.apply(context.getMaterial("painted_flange"));
        }
        return out;
    }

    /** A line's painted mask: a bit per channel with a paint, {@link Paint#BODY} for {@code paint} and {@link Paint#STRUCTURE} for {@code secondary}. */
    public static int painted(int paint, int secondary) {
        return (paint != Paint.BARE ? 1 << Paint.BODY : 0) | (secondary != Paint.BARE ? 1 << Paint.STRUCTURE : 0);
    }

    /**
     * The tint indices a line's quads take: its pipe {@code tint} + {@link Paint#BODY} and its flanges {@code tint} +
     * {@link Paint#STRUCTURE}, each where {@code painted} has that channel; bolts, valves and the rest keep their colours.
     */
    public static java.util.function.ToIntFunction<Mesh.Material> lineTints(int painted, int tint) {
        return material -> {
            int channel = PipeSurface.paintChannel(material);
            return channel >= 0 && (painted >> channel & 1) != 0 ? tint + channel : -1;
        };
    }

    /** One sprite per material from the model's textures (named {@link Mesh.Material#texture()}), the particle where one is missing. */
    public static TextureAtlasSprite[] sprites(IGeometryBakingContext context, Function<Material, TextureAtlasSprite> sprites) {
        var particle = sprites.apply(context.getMaterial("particle"));
        var out = new TextureAtlasSprite[Mesh.Material.values().length];
        for (var material : Mesh.Material.values())
            out[material.ordinal()] = context.hasMaterial(material.texture()) ? sprites.apply(context.getMaterial(material.texture())) : particle;
        return out;
    }

    /** The flat variant's sprites ({@link ShellVariant#flatSprites}): {@code <material>_flat} where the model names one, else {@code baked}'s. */
    static TextureAtlasSprite[] flatSprites(IGeometryBakingContext context, Function<Material, TextureAtlasSprite> sprites, TextureAtlasSprite[] baked) {
        var textures = new String[baked.length];
        for (var material : Mesh.Material.values()) textures[material.ordinal()] = material.texture();
        return ShellVariant.flatSprites(baked, textures, name -> context.hasMaterial(name) ? sprites.apply(context.getMaterial(name)) : null);
    }

    /**
     * The round bodies that take the metallic sheen ({@code IChemE.equipmentSheen}; owner request 2026-10-17,
     * {@code METALLIC_LOOK_RESEARCH.md}): shells, heads, cladding, skirts, heater casings, machine and motor bodies, a pump's castings, housing and joints, a motor's frame and cast parts. Pipes and
     * bare flanges have too few facets: their highlight would jump from facet to facet.
     */
    private static final Set<Mesh.Material> SHEEN = EnumSet.of(Mesh.Material.SHELL, Mesh.Material.HEAD, Mesh.Material.BODY_FLANGE,
            Mesh.Material.CLADDING, Mesh.Material.SUPPORT,
            Mesh.Material.HEATER, Mesh.Material.MACHINE, Mesh.Material.MOTOR, Mesh.Material.AC_HEADER, Mesh.Material.PUMP_CASTING, Mesh.Material.PUMP_VOLUTE,
            Mesh.Material.PUMP_FINS, Mesh.Material.PUMP_JOINT, Mesh.Material.MOTOR_FRAME, Mesh.Material.MOTOR_PLAIN,
            // The terminal lid, painted like the motor box it sits on.
            Mesh.Material.MOTOR_TERMINAL_COVER,
            Mesh.Material.TURBINE_CASING, Mesh.Material.TURBINE_CASTING,
            // The families split from the machine and cladding sprites keep their sheen (TEXTURE_FAMILIES_REVIEW.md).
            Mesh.Material.DUCT, Mesh.Material.CONVEYOR, Mesh.Material.FAN_HOUSING, Mesh.Material.BURNER, Mesh.Material.CABINET,
            Mesh.Material.TRANSFORMER, Mesh.Material.GEARBOX_CASING, Mesh.Material.COMPRESSOR_FRAME, Mesh.Material.VALVE_BODY,
            Mesh.Material.INTAKE_SCREEN,
            // Features placed once on their part, and the generator frame (ROTATING_TEXTURES_REVIEW.md).
            Mesh.Material.GEARBOX_FINS, Mesh.Material.GEARBOX_FLANGE, Mesh.Material.GEARBOX_COVER, Mesh.Material.COMPRESSOR_DOOR,
            Mesh.Material.CABINET_DOOR, Mesh.Material.VALVE_ARROW, Mesh.Material.GENERATOR_PANEL, Mesh.Material.GENERATOR_BOX,
            Mesh.Material.GENERATOR_GRILLE,
            // The substation's doors (SUBSTATION_LOOK_REVIEW.md).
            Mesh.Material.BATTERY_DOOR, Mesh.Material.SWITCHGEAR_PANEL,
            // A burner's enamelled fan housing (batch 2026-12-12-boiler-finish).
            Mesh.Material.BURNER_CASING,
            // An LP hood's smooth plate and its relief diaphragm (batch 2026-12-22-model-texture-review).
            Mesh.Material.TURBINE_HOOD, Mesh.Material.RELIEF_DISC);

    /**
     * A fixed highlight over the shade of a round body's vertex with normal (nx, nz): {@code k |nz|^8} and half as much
     * {@code |nx|^8}, so a round body seen from the north or south shows a bright band about 40° wide over its middle, from
     * the east or west a weaker one, and bright rims where its side turns away. It does not follow the view (no
     * reflection) and costs nothing per frame; the power is one for every material, so the pieces of one facet cut by cells
     * agree at their seams.
     */
    static float sheen(float k, float nx, float nz) {
        float x2 = nx * nx, z2 = nz * nz, x8 = x2 * x2 * x2 * x2, z8 = z2 * z2 * z2 * z2;
        return k * (z8 + .5F * x8);
    }

    /**
     * A vertex's shade, 0 to 255, as the chunk mesh bakes it into the vertex colour: the directional shade of its smooth
     * normal, by the formula NeoForge uses for its own normal-based lighting, and on a curved polygon (its vertex normals
     * differ) of a round body the sheen; flat faces keep their shade. Moving parts are baked the same way.
     */
    public static int shade(Mesh.Polygon polygon, int corner) {
        return shade(polygon, corner, true);
    }

    /**
     * As {@link #shade(Mesh.Polygon, int)}, with the sheen only where {@code sheen} (a {@link ShellVariant#sheen} variant:
     * the reflection pass draws a view-dependent highlight in the fixed sheen's place, which would otherwise double it).
     */
    public static int shade(Mesh.Polygon polygon, int corner, boolean sheen) {
        double[] n = polygon.normals();
        boolean curved = false;
        for (int i = 1; i < polygon.size() && !curved && sheen; i++)
            curved = Math.abs(n[3 * i] - n[0]) + Math.abs(n[3 * i + 1] - n[1]) + Math.abs(n[3 * i + 2] - n[2]) > 1e-4;
        float k = curved && SHEEN.contains(polygon.material()) ? IChemE.equipmentSheen() : 0;
        float nx = (float) n[3 * corner], ny = (float) n[3 * corner + 1], nz = (float) n[3 * corner + 2];
        float light = Math.min(1, QuadLighter.calculateShade(nx, ny, nz, false) + (k > 0 ? sheen(k, nx, nz) : 0));
        return Math.round(255 * light * (float) polygon.contactLight(corner));
    }

    private static BakedQuad quad(Mesh.Polygon polygon, TextureAtlasSprite sprite, int tint, int colour, ShellVariant variant, int... corners) {
        boolean flat = variant == ShellVariant.FLAT;
        double[] p = polygon.positions(), uv = polygon.uvs(), n = polygon.normals();
        // Face direction from the corners' winding (Newell), for vanilla's directional shade.
        double fx = 0, fy = 0, fz = 0;
        for (int i = 0; i < 4; i++) {
            int a = 3 * corners[i], b = 3 * corners[(i + 1) % 4];
            fx += (p[a + 1] - p[b + 1]) * (p[a + 2] + p[b + 2]);
            fy += (p[a + 2] - p[b + 2]) * (p[a] + p[b]);
            fz += (p[a] - p[b]) * (p[a + 1] + p[b + 1]);
        }
        var baker = new QuadBakingVertexConsumer();
        baker.setSprite(sprite);
        baker.setTintIndex(tint);
        baker.setDirection(Direction.getNearest(fx, fy, fz));
        // The directional shade is baked into each vertex from its smooth normal, by the formula NeoForge uses for its own
        // normal-based lighting (an axis-facing face shades exactly as a block face does). Vanilla's per-quad shade would
        // band a round shell in six steps, so the quad asks for none; vanilla and Sodium both multiply the vertex colour.
        // The flat variant keeps the local contact shading and leaves directional light and sheen to the shader pack.
        baker.setShade(flat);
        baker.setHasAmbientOcclusion(false);
        for (int c : corners) {
            int shade = flat ? (int) Math.round(255 * polygon.contactLight(c)) : shade(polygon, c, variant.sheen());
            baker.addVertex((float) p[3 * c], (float) p[3 * c + 1], (float) p[3 * c + 2])
                      .setColor(shade*(colour>>16&255)/255, shade*(colour>>8&255)/255, shade*(colour&255)/255, 255)
                    .setUv(sprite.getU((float) uv[2 * c]), sprite.getV((float) uv[2 * c + 1]))
                    .setNormal((float) n[3 * c], (float) n[3 * c + 1], (float) n[3 * c + 2]);
        }
        return baker.bakeQuad();
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        var key = data.get(EquipmentShellBlockEntity.CELL);
        return key != null && !baked(variant(), key, data).glass().isEmpty() ? RenderLayers.GLASS : RenderLayers.SOLID;
    }

    @Override
    public boolean useAmbientOcclusion() {
        return false;
    }

    @Override
    public boolean isGui3d() {
        return false;
    }

    @Override
    public boolean usesBlockLight() {
        return true;
    }

    @Override
    public boolean isCustomRenderer() {
        return false;
    }

    @Override
    public TextureAtlasSprite getParticleIcon() {
        return particle;
    }

    @Override
    public ItemOverrides getOverrides() {
        return ItemOverrides.EMPTY;
    }

    /** {@code "loader": "icheme:equipment_shell"} with a texture per material ({@link #sprites}), flat ones ({@link #flatSprites}) and {@code particle}. */
    public record Geometry() implements IUnbakedGeometry<Geometry> {
        @Override
        public BakedModel bake(IGeometryBakingContext context, ModelBaker baker, Function<Material, TextureAtlasSprite> sprites, ModelState state, ItemOverrides overrides) {
            var baked = sprites(context, sprites);
            var line = PipeMillSprites.load(context, sprites);
            var mill = line.bare();
            var millFlat = context.hasMaterial("pipe_mill_steel_flat") ? sprites.apply(context.getMaterial("pipe_mill_steel_flat")) : mill;
            var satin = line.painted();
            var satinFlat = context.hasMaterial("pipe_satin_paint_flat") ? sprites.apply(context.getMaterial("pipe_satin_paint_flat")) : satin;
            var paintedPipe = sprites.apply(context.getMaterial("painted_pipe"));
            var paintedFlange = sprites.apply(context.getMaterial("painted_flange"));
            return new EquipmentShellModel(baked, flatSprites(context, sprites, baked), paintedPipe, paintedFlange,
                    new MillSprites(mill, millFlat), new MillSprites(satin, satinFlat), sprites.apply(context.getMaterial("particle")));
        }
    }
}
