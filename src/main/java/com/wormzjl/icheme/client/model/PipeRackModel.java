package com.wormzjl.icheme.client.model;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.science.equipment.Mesh;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.science.equipment.RenderDetail;
import com.wormzjl.icheme.world.level.block.PipeRackBlock;
import com.wormzjl.icheme.world.level.block.entity.PipeRackBlockEntity;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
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
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.geometry.IUnbakedGeometry;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Chunk-meshed model of a pipe rack cell (batch 2026-10-26-pipe-laying-system, RACK_LAYERS_PLAN option A): the frame and
 * the lanes its block entity hands over as model data; {@link RackGeometry} builds the polygons and each key is baked
 * once. Placed lanes take their mill tone when the chunk requests them. Without model data, draws the block state's
 * freestanding frame. The item shows a freestanding grid support.
 */
public final class PipeRackModel implements IDynamicBakedModel {
    public static final ResourceLocation LOADER_ID = ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "pipe_rack");
    /** {@code "loader": "icheme:pipe_rack"}, textures per material (the frame takes "steelwork" and its pedestals "concrete", the lanes "pipe"). */
    public static final IGeometryLoader<Geometry> LOADER = (json, context) -> new Geometry();
    private static final int CACHE = 4096;

    /**
     * An individual lane's chunk and reflection geometry. The block tint colours the painted channels
     * ({@link Paint#BODY} its pipe, {@link Paint#STRUCTURE} its flanges).
     */
    public record LineLook(RackGeometry.Rack rack, RackGeometry.Lane lane, boolean spool, int painted, int slice,
                           RackGeometry.GridFlanges gridFlanges) implements PipeSurface {
        public LineLook(RackGeometry.Rack rack, RackGeometry.Lane lane, boolean spool, int painted) {
            this(rack, lane, spool, painted, -1, RackGeometry.GridFlanges.NONE);
        }

        List<Mesh.Polygon> polygons(RenderDetail detail) {
            List<Mesh.Polygon> body;
            if (RackGeometry.seamSide(lane.option()) < 0) body = RackGeometry.lane(rack, lane, spool, detail);
            else {
                var at = slice < 0 ? BlockPos.ZERO : BlockPos.ZERO.relative(Direction.values()[slice]);
                body = RackGeometry.laneSlice(rack, lane, spool, detail, at.getX(), at.getZ());
            }
            if (gridFlanges.equals(RackGeometry.GridFlanges.NONE)) return body;
            var polygons = new ArrayList<>(body);
            polygons.addAll(RackGeometry.gridFlangePolygons(rack, lane, gridFlanges, detail));
            return List.copyOf(polygons);
        }

        @Override
        public ReflectionMesh mesh(RenderDetail detail) {
            return PipeSurface.lineMesh(polygons(detail), painted, true);
        }
    }

    private record Look(RackGeometry.Rack rack, List<LineLook> lanes, List<RackGeometry.Lane> occupied,
                        List<RackGeometry.Lane> spanning, int headroom, boolean millFinish) {}

    /** The item shows a bay as it stands in a rack: its frame and four posts. */
    private static final Look ITEM_LOOK = new Look(RackGeometry.framed(new RackGeometry.Rack(RackGeometry.GRID_FACING, RackGeometry.GRID),
            RackGeometry.itemSteel(), RackGeometry.BEAM_TOP), List.of(), List.of(), List.of(), 0, false);

    private final TextureAtlasSprite[][] paintedSprites;
    private final PipeMillSprites millSprites;
    private final TextureAtlasSprite particle;
    private final RenderDetail detail;
    private final ItemTransforms transforms;
    private final Map<Look, List<BakedQuad>> quads = new ConcurrentHashMap<>();

    private PipeRackModel(RenderDetail detail, TextureAtlasSprite[][] paintedSprites, PipeMillSprites millSprites,
                          TextureAtlasSprite particle, ItemTransforms transforms) {
        this.detail = detail;
        this.paintedSprites = paintedSprites;
        this.millSprites = millSprites;
        this.particle = particle;
        this.transforms = transforms;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        var drawn = data.get(PipeRackBlockEntity.DRAWN);
        var located = millSprites.available() && drawn != null && (!drawn.lanes().isEmpty() || !drawn.spanning().isEmpty())
                ? PipeMillFinish.at(data, pos) : data;
        // The rack's cables and the socket leads it hosts, lit for its place (CableBake).
        return CableBake.light(level, pos, located);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType renderType) {
        if (side != null) return List.of();
        var bare = state != null && state.getBlock() instanceof PipeRackBlock ? PipeRackBlock.rack(state)
                : ITEM_LOOK.rack();
        return getQuads(bare, data, state != null);
    }

    List<BakedQuad> getQuads(RackGeometry.Rack bare, ModelData data, boolean placed) {
        var position = placed ? data.get(PipeMillFinish.POSITION) : null;
        var key = ITEM_LOOK;
        if (placed) {
            var drawn = data.get(PipeRackBlockEntity.DRAWN);
            key = drawn == null
                    ? new Look(RackGeometry.framed(bare, RackGeometry.bareSteel(bare), RackGeometry.BEAM_TOP), List.of(), List.of(), List.of(), 0, false)
                    : new Look(drawn.rack(), lineLooks(drawn), drawn.occupied(),
                            drawn.spanning().stream().map(PipeRackBlockEntity.DrawnSpan::lane).toList(), drawn.headroom(), position != null);
        }
        var cached = quads.get(key);
        if (cached == null) {
            if (quads.size() >= CACHE) quads.clear();
            cached = quads.computeIfAbsent(key, this::bake);
        }
        var shaded = PipeMillFinish.shade(cached, position, millSprites.bare(), millSprites.painted());
        var cables = placed ? data.get(CableBake.LIT) : null;
        if (cables == null || cables.isEmpty()) return shaded;
        // The cables and leads are appended after the mill tone, never through it.
        var out = new ArrayList<BakedQuad>(shaded.size() + cables.size());
        out.addAll(shaded);
        out.addAll(cables);
        return java.util.Collections.unmodifiableList(out);
    }

    public static List<LineLook> lineLooks(ModelData data) {
        return lineLooks(data.get(PipeRackBlockEntity.DRAWN));
    }

    public static List<LineLook> lineLooks(@Nullable PipeRackBlockEntity.Drawn drawn) {
        if (drawn == null || drawn.lanes().isEmpty() && drawn.spanning().isEmpty()) return List.of();
        var lines = new ArrayList<LineLook>(drawn.lanes().size());
        for (int i = 0; i < drawn.lanes().size(); i++) {
            int painted = EquipmentShellModel.painted(drawn.paints().get(i), drawn.secondaries().get(i));
            var flanges = drawn.gridFlanges().isEmpty() ? RackGeometry.GridFlanges.NONE : drawn.gridFlanges().get(i);
            lines.add(new LineLook(drawn.rack(), drawn.lanes().get(i), (drawn.spools() >> i & 1) != 0, painted, -1, flanges));
        }
        for (var span : drawn.spanning()) {
            var lane = span.lane();
            int painted = EquipmentShellModel.painted(span.paint(), span.secondary());
            lines.add(new LineLook(drawn.rack(), lane, false, painted, RackGeometry.seamSide(lane.option()), RackGeometry.GridFlanges.NONE));
        }
        return List.copyOf(lines);
    }

    /**
     * The frame (its braces left out where a lane passes), then each lane with its flanges, as a laid pipe draws them:
     * its painted channels with the neutral sprites, tinted by twice its option plus the channel.
     */
    private List<BakedQuad> bake(Look look) {
        var out = new ArrayList<>(EquipmentShellModel.bake(RackGeometry.polygons(look.rack, look.occupied, look.spanning, look.headroom), paintedSprites[0], false));
        for (var line : look.lanes) {
            int painted = line.painted();
            var millPipe = look.millFinish ? millSprites.forPaint(painted) : null;
            out.addAll(EquipmentShellModel.bake(line.polygons(detail), paintedSprites[painted],
                    EquipmentShellModel.lineTints(painted, 2 * line.lane().option()), ShellVariant.BAKED, millPipe, true));
        }
        return List.copyOf(out);
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        return EquipmentShellModel.RenderLayers.SOLID;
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
        return particle;
    }

    @Override
    public ItemTransforms getTransforms() {
        return transforms;
    }

    @Override
    public ItemOverrides getOverrides() {
        return ItemOverrides.EMPTY;
    }

    public record Geometry() implements IUnbakedGeometry<Geometry> {
        @Override
        public BakedModel bake(IGeometryBakingContext context, ModelBaker baker, Function<Material, TextureAtlasSprite> sprites, ModelState state, ItemOverrides overrides) {
            return bake(context, sprites, ClientConfig.renderDetail());
        }

        PipeRackModel bake(IGeometryBakingContext context, Function<Material, TextureAtlasSprite> sprites, RenderDetail detail) {
            var bare = EquipmentShellModel.sprites(context, sprites);
            return new PipeRackModel(detail, EquipmentShellModel.paintedLines(context, sprites, bare),
                    PipeMillSprites.load(context, sprites), sprites.apply(context.getMaterial("particle")), context.getTransforms());
        }
    }
}
