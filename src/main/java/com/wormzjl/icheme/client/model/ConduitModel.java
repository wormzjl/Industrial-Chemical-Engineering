package com.wormzjl.icheme.client.model;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.equipment.*;
import com.wormzjl.icheme.world.level.block.entity.ConduitBlockEntity;

import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.*;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.*;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.client.model.geometry.*;

import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

public final class ConduitModel implements IDynamicBakedModel {
    public static final ResourceLocation LOADER_ID =
            ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "data_cable");
    public static final IGeometryLoader<Geometry> LOADER =
            (json, context) ->
                    new Geometry(
                            json.has("medium")
                                    ? CableMedium.valueOf(json.get("medium").getAsString())
                                    : CableMedium.DATA);
    /**
     * The jacket's directional shade is already baked. Leads, rack cables and cable blocks share the chunk's solid pass; a
     * holder, so loading this class (its finishes, in unit tests) needs no render system.
     */
    private static final class Layers {
        static final ChunkRenderTypeSet SOLID = ChunkRenderTypeSet.of(RenderType.solid());
    }
    private static final Map<CableMedium, Finish> FINISHES = new ConcurrentHashMap<>();

    /**
     * Chunk blocks, rack sections and socket leads bake the same materials, tint and smooth-normal
     * shade.
     */
    public static final class Finish {
        private final TextureAtlasSprite[] sprites;
        private final CableMedium medium;

        private Finish(
                CableMedium medium,
                TextureAtlasSprite body,
                TextureAtlasSprite fitting,
                TextureAtlasSprite opening,
                TextureAtlasSprite marker) {
            this.medium = medium;
            sprites = new TextureAtlasSprite[Mesh.Material.values().length];
            Arrays.fill(sprites, body);
            sprites[Mesh.Material.FLANGE.ordinal()] = fitting;
            sprites[Mesh.Material.BOLT.ordinal()] = fitting;
            sprites[Mesh.Material.OPENING.ordinal()] = opening;
            sprites[Mesh.Material.GUARD.ordinal()] = marker;
        }

        public List<BakedQuad> bake(List<Mesh.Polygon> polygons) {
            return EquipmentShellModel.bake(
                    polygons,
                    sprites,
                    m -> -1,
                    m -> m == Mesh.Material.GUARD ? medium.colour() : 0xffffff);
        }
    }

    public static Finish finish(CableMedium medium) {
        return FINISHES.get(medium);
    }

    private final CableMedium medium;
    private final TextureAtlasSprite sprite;
    private final Finish finish;
    private final ItemTransforms transforms;

    /**
     * The drawn bends of a cable cell ({@link SubBlockRoute.Bends#code}), worked out at chunk build from the cable keys of
     * the cells up to two away; absent where the cell draws no chain.
     */
    public static final ModelProperty<Long> BENDS = new ModelProperty<>();

    private record Look(ConduitGeometry.Key geometry, boolean marked, long bends) {}

    private static final long ALONE = Long.MIN_VALUE;

    private final Map<Look, List<BakedQuad>> cache = new ConcurrentHashMap<>();

    private ConduitModel(
            CableMedium medium,
            TextureAtlasSprite sprite,
            TextureAtlasSprite fitting,
            TextureAtlasSprite opening,
            TextureAtlasSprite marker,
            ItemTransforms transforms) {
        this.medium = medium;
        this.sprite = sprite;
        this.finish = new Finish(medium, sprite, fitting, opening, marker);
        FINISHES.put(medium, finish);
        this.transforms = transforms;
    }

    /** The socket leads this cell hosts, lit for its place at chunk build ({@link CableBake}). */
    @Override
    public ModelData getModelData(
            net.minecraft.world.level.BlockAndTintGetter level,
            net.minecraft.core.BlockPos pos,
            BlockState state,
            ModelData data) {
        return CableBake.light(level, pos, withBends(level, pos, data));
    }

    /**
     * Adds the cell's drawn bends. The neighbour keys come from {@code level.getModelData}: at chunk build {@code level} is
     * the section's RenderChunkRegion, whose model data is a snapshot the main thread took for the sections around it
     * before the build ({@code ModelDataManager.snapshotSectionRegion}), so the read is safe off the main thread; a cell
     * outside the snapshot, unloaded or removed reads as no cable.
     */
    private static ModelData withBends(
            net.minecraft.world.level.BlockAndTintGetter level,
            net.minecraft.core.BlockPos pos,
            ModelData data) {
        var key = data.get(ConduitBlockEntity.GEOMETRY);
        if (key == null || level == null) return data;
        var cursor = new net.minecraft.core.BlockPos.MutableBlockPos();
        var bends =
                SubBlockRoute.bends(
                        key,
                        (dx, dy, dz) ->
                                level.getModelData(cursor.setWithOffset(pos, dx, dy, dz))
                                        .get(ConduitBlockEntity.GEOMETRY));
        return bends == null ? data : data.derive().with(BENDS, bends.code()).build();
    }

    @Override
    public List<BakedQuad> getQuads(
            @Nullable BlockState state,
            @Nullable Direction side,
            RandomSource random,
            ModelData data,
            @Nullable RenderType type) {
        if (side != null) return List.of();
        var key = data.get(ConduitBlockEntity.GEOMETRY);
        if (key == null) key = new ConduitGeometry.Key(0, 0, medium);
        if (cache.size() > 2048) cache.clear();
        var code = data.get(BENDS);
        var look =
                new Look(
                        key,
                        !Boolean.FALSE.equals(data.get(ConduitBlockEntity.MARKED)),
                        code == null ? ALONE : code);
        var body =
                cache.computeIfAbsent(
                        look,
                        l ->
                                finish.bake(
                                        ConduitGeometry.polygons(
                                                l.geometry(),
                                                l.marked(),
                                                l.bends() == ALONE
                                                        ? SubBlockRoute.bends(
                                                                l.geometry(),
                                                                SubBlockRoute.Around.NONE)
                                                        : SubBlockRoute.decode(
                                                                l.geometry(), l.bends()))));
        var leads = data.get(CableBake.LIT);
        if (leads == null || leads.isEmpty()) return body;
        var out = new ArrayList<BakedQuad>(body.size() + leads.size());
        out.addAll(body);
        out.addAll(leads);
        return Collections.unmodifiableList(out);
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(
            BlockState state, RandomSource random, ModelData data) {
        return Layers.SOLID;
    }

    @Override
    public boolean useAmbientOcclusion() {
        return false;
    }

    @Override
    public boolean isGui3d() {
        return true;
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
        return sprite;
    }

    @Override
    public ItemTransforms getTransforms() {
        return transforms;
    }

    @Override
    public ItemOverrides getOverrides() {
        return ItemOverrides.EMPTY;
    }

    public record Geometry(CableMedium medium) implements IUnbakedGeometry<Geometry> {
        @Override
        public BakedModel bake(
                IGeometryBakingContext context,
                ModelBaker baker,
                Function<Material, TextureAtlasSprite> sprites,
                ModelState state,
                ItemOverrides overrides) {
            return new ConduitModel(
                    medium,
                    sprites.apply(context.getMaterial("cable")),
                    sprites.apply(context.getMaterial("fitting")),
                    sprites.apply(context.getMaterial("opening")),
                    sprites.apply(context.getMaterial("marker")),
                    context.getTransforms());
        }
    }
}
