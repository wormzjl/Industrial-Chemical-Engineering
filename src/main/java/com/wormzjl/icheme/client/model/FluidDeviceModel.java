package com.wormzjl.icheme.client.model;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.science.equipment.BlanketValveGeometry;
import com.wormzjl.icheme.science.equipment.HopperGeometry;
import com.wormzjl.icheme.science.equipment.InlineMoverGeometry;
import com.wormzjl.icheme.science.equipment.IntakeGeometry;
import com.wormzjl.icheme.science.equipment.LineGeometry;
import com.wormzjl.icheme.science.equipment.Mesh;
import com.wormzjl.icheme.science.equipment.OrificeGeometry;
import com.wormzjl.icheme.science.equipment.OutfallGeometry;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.PortMarkings;
import com.wormzjl.icheme.science.equipment.ReliefValveGeometry;
import com.wormzjl.icheme.science.equipment.RenderDetail;
import com.wormzjl.icheme.science.equipment.SightGlassGeometry;
import com.wormzjl.icheme.science.equipment.ValveGeometry;
import com.wormzjl.icheme.science.equipment.WaterIntakeGeometry;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.world.level.block.ExchangerPipeConnection;
import com.wormzjl.icheme.world.level.block.ExchangerPipeSupportBlock;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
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
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.IDynamicBakedModel;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.geometry.IUnbakedGeometry;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Chunk-meshed model of a pipe or pipeline device (batch 2026-10-15-custom-equipment-rendering, owner request
 * 2026-10-16). Its key is the block state (kind, facing, connections) and the drawn geometry its block entity hands over
 * as model data (bore, the line met at each face, flanged joints, spool end); {@link LineGeometry} builds the polygons
 * and each key is baked once. Placed pipe quads take their mill tone when the chunk requests them. Without the block
 * entity's data the block draws at the default bore with nothing met; as an item, at {@link LineGeometry.Key#item}.
 */
public final class FluidDeviceModel implements IDynamicBakedModel {
    public static final ResourceLocation LOADER_ID = ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "fluid_device");
    /** {@code "loader": "icheme:fluid_device", "kind": "pipe"} (a {@link TopologyCompiler.Kind}), textures per material. */
    public static final IGeometryLoader<Geometry> LOADER = (json, context) ->
            new Geometry(TopologyCompiler.Kind.valueOf(GsonHelper.getAsString(json, "kind").toUpperCase(Locale.ROOT)),GsonHelper.getAsBoolean(json,"sight_glass_accessory",false),GsonHelper.getAsBoolean(json,"shutoff_valve_accessory",false),GsonHelper.getAsBoolean(json,"check_valve_accessory",false),GsonHelper.getAsBoolean(json,"pressure_valve_accessory",false),GsonHelper.getAsBoolean(json,"inline_mover_accessory",false),GsonHelper.getAsBoolean(json,"orifice_accessory",false),GsonHelper.getAsBoolean(json,"actuated_valve_accessory",false),GsonHelper.getAsString(json,"body",""));
    private static final int CACHE = 4096;
    private static final ModelProperty<Boolean> IRON_POST = new ModelProperty<>();
    private static final ModelProperty<Boolean> EXCHANGER_POST = new ModelProperty<>();
    private final RenderDetail detail;
    private final TopologyCompiler.Kind kind;
    private final Accessories accessories;
    private record Accessories(boolean sightGlass, boolean shutoff, boolean check, boolean pressure, boolean mover,
                               boolean orifice, boolean actuated) {}
    private static final Accessories PLACED = new Accessories(false, false, false, false, false, false, false);
    /** A generator's own body (batch 2026-11-15-fluid-interfaces): {@code "body": "intake"} a gas intake's filter house, {@code "hopper"} a liquid hopper's funnel, {@code "water_intake"} a water intake's strainer, {@code "outfall"} a waste outfall's open end (batch 2026-11-18-water-intake-outfall); "" none. */
    private final String body;
    private final TextureAtlasSprite[] sprites;
    /** {@link #sprites} with the neutral pipe and flange sprites a painted line's tint colours, per painted mask. */
    private final TextureAtlasSprite[][] paintedSprites;
    private final PipeMillSprites millSprites;
    private final TextureAtlasSprite particle;
    private final ItemTransforms transforms;
    /**
     * The fixed geometry of a placed line. {@code painted} is a bit per painted channel ({@link Paint#BODY} for its
     * pipe and {@link Paint#STRUCTURE} for its flanges). Detached valve parts are drawn separately during a turn.
     */
    public record LineLook(SightGlassGeometry.Key geometry, boolean sightGlass, FluidDeviceBlock.Shutoff shutoff,
                           boolean pressureValve, boolean filter, TopologyCompiler.Kind mover, int painted,
                           String body) implements PipeSurface {
        @Override
        public ReflectionMesh mesh(RenderDetail detail) {
            if (!pipeline() && body.isEmpty()) return ReflectionMesh.of(LineGeometry.connectionPolygons(geometry.pipe(), detail));
            return PipeSurface.lineMesh(polygons(this, PLACED, detail, true).solid(), painted, pipeline());
        }

        private boolean pipeline() {
            return geometry.pipe().kind() == TopologyCompiler.Kind.PIPE;
        }

        private boolean plainPipe() {
            return pipeline() && body.isEmpty() && !sightGlass && !pressureValve && !filter
                    && shutoff == FluidDeviceBlock.Shutoff.NONE && mover == TopologyCompiler.Kind.PIPE;
        }
    }

    private record Look(LineLook line, boolean apart, ShellVariant variant, boolean millFinish, boolean ironPost,
                        boolean stationFoot, boolean exchangerPost, int exchangerTerminal) {}
    private record Polygons(List<Mesh.Polygon> solid, List<Mesh.Polygon> glass) {
        Polygons(List<Mesh.Polygon> solid) {
            this(solid, List.of());
        }
    }
    private record Baked(List<BakedQuad> solid,List<BakedQuad> glass){}
    private final Map<Look,Baked> quads = new ConcurrentHashMap<>();
    private static volatile @Nullable ShellVariant lastLineVariant;

    private FluidDeviceModel(Geometry geometry, RenderDetail detail, TextureAtlasSprite[] sprites,
                             TextureAtlasSprite[][] paintedSprites, PipeMillSprites millSprites,
                             TextureAtlasSprite particle, ItemTransforms transforms) {
        this.detail = detail;
        this.paintedSprites = paintedSprites;
        this.millSprites = millSprites;
        this.kind = geometry.kind();
        this.accessories = new Accessories(geometry.accessory(), geometry.shutoffAccessory(), geometry.checkAccessory(),
                geometry.pressureAccessory(), geometry.moverAccessory(), geometry.orificeAccessory(), geometry.actuatedAccessory());
        this.body = geometry.body();
        this.sprites = sprites;
        this.particle = particle;
        this.transforms = transforms;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        if (!(state.getBlock() instanceof FluidDeviceBlock block) || block.kind() != TopologyCompiler.Kind.PIPE) return data;
        var placed = millSprites.available() ? PipeMillFinish.at(data, pos) : data;
        var below = level.getBlockState(pos.below());
        if (below.getBlock() instanceof ExchangerPipeSupportBlock)
            return placed.derive().with(EXCHANGER_POST, true).build();
        return below.is(Blocks.IRON_BARS) ? placed.derive().with(IRON_POST, true).build() : placed;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType renderType) {
        if (side != null) return List.of();
        var line = look(state, data, kind, body, accessories);
        var variant = ShellVariant.BAKED;
        if (state != null && line.pipeline() && FluidDeviceBlock.hasFitting(state)) {
            variant = lineVariant();
            if (lastLineVariant != variant) lastLineVariant = variant;
        }
        return getQuads(line, state == null ? ModelData.EMPTY : data, variant, renderType);
    }

    List<BakedQuad> getQuads(LineLook line, ModelData data, ShellVariant variant, @Nullable RenderType renderType) {
        var position = line.pipeline() ? data.get(PipeMillFinish.POSITION) : null;
        var drawn = data.get(FluidDeviceBlockEntity.DRAWN);
        var key = new Look(line, Boolean.TRUE.equals(data.get(FluidDeviceBlockEntity.APART)), variant, position != null,
                Boolean.TRUE.equals(data.get(IRON_POST)), drawn != null && drawn.stationFoot(),
                Boolean.TRUE.equals(data.get(EXCHANGER_POST)), drawn == null ? 0 : drawn.exchangerTerminal());
        var cached = quads.get(key);
        if(cached==null){if(quads.size()>=CACHE)quads.clear();cached=quads.computeIfAbsent(key,this::bake);}
        if (renderType != null && renderType == RenderType.translucent()) return cached.glass;
        if (renderType != null) return PipeMillFinish.shade(cached.solid, position, millSprites.bare(), millSprites.painted());
        // Without a render type: one list of the toned solid quads, then the glass.
        var all = new ArrayList<BakedQuad>(cached.solid.size() + cached.glass.size());
        PipeMillFinish.shadeInto(cached.solid, position, millSprites.bare(), millSprites.painted(), all);
        all.addAll(cached.glass);
        return java.util.Collections.unmodifiableList(all);
    }

    /** Chunk config changes and recovery from a reflection pass failure must also refresh inline fitting quads. */
    public static boolean variantChanged() {
        var previous = lastLineVariant;
        return previous != null && previous != lineVariant();
    }

    private static ShellVariant lineVariant() {
        return EquipmentShellModel.variant() == ShellVariant.REFLECTED ? ShellVariant.REFLECTED : ShellVariant.BAKED;
    }

    /** The same fixed geometry inputs the chunk model takes from a placed block. */
    public static @Nullable LineLook lineLook(BlockState state, ModelData data) {
        if (!(state.getBlock() instanceof FluidDeviceBlock block)) return null;
        String body = block.ambient() ? "intake" : block.hopper() ? "hopper"
                : block.waterIntake() ? "water_intake" : block.outfall() ? "outfall" : "";
        return look(state, data, block.kind(), body, PLACED);
    }

    private static LineLook look(@Nullable BlockState state, ModelData data, TopologyCompiler.Kind kind, String body,
                                 Accessories accessories) {
        var geometry = state != null && state.getBlock() instanceof FluidDeviceBlock ? sightGlassKey(state, data)
                : new SightGlassGeometry.Key(LineGeometry.Key.item(kind));
        var shutoff = FluidDeviceBlock.Shutoff.NONE;
        if (accessories.actuated() || state != null && FluidDeviceBlock.hasActuatedValve(state)) shutoff = FluidDeviceBlock.Shutoff.ACTUATED;
        else if (accessories.orifice() || state != null && FluidDeviceBlock.hasOrifice(state)) shutoff = FluidDeviceBlock.Shutoff.ORIFICE;
        else if (accessories.check()) shutoff = FluidDeviceBlock.Shutoff.CHECK;
        else if (accessories.shutoff()) shutoff = FluidDeviceBlock.Shutoff.OPEN;
        else if (state != null && FluidDeviceBlock.hasPipeValve(state)) shutoff = state.getValue(FluidDeviceBlock.SHUTOFF);
        var drawn = state == null ? null : data.get(FluidDeviceBlockEntity.DRAWN);
        int painted = drawn == null ? 0 : EquipmentShellModel.painted(drawn.paint(), drawn.secondary());
        var mover = state != null && FluidDeviceBlock.hasMover(state) ? state.getValue(FluidDeviceBlock.INLINE_MOVER).kind()
                : accessories.mover() ? kind : TopologyCompiler.Kind.PIPE;
        return new LineLook(geometry, accessories.sightGlass() || state != null && FluidDeviceBlock.hasSightGlass(state),
                shutoff, accessories.pressure() || state != null && FluidDeviceBlock.hasPressureValve(state),
                state != null && FluidDeviceBlock.hasFilter(state), mover, painted, body);
    }

    private Baked bake(Look look) {
        var polygons = polygons(look.line, accessories, detail, look.apart);
        int painted = look.line.painted();
        var millPipe = look.millFinish ? millSprites.forPaint(painted) : null;
        var mesh = polygons.solid();
        var terminal = ExchangerPipeConnection.id(look.exchangerTerminal);
        if (look.ironPost || look.stationFoot || look.exchangerPost || terminal != null) {
            var pipe = look.line.geometry().pipe();
            mesh = new ArrayList<>(mesh);
            if (terminal != null) {
                var face = ExchangerPipeConnection.face(look.exchangerTerminal);
                mesh.addAll(PortMarkings.terminal(polygons.solid(), pipe, face.ordinal(), terminal.inlet()));
            }
            if (look.stationFoot) mesh.addAll(LineGeometry.exchangerStationFoot(pipe, detail));
            if (look.exchangerPost) mesh.addAll(LineGeometry.exchangerStationShoe(pipe, detail));
            else if (look.ironPost && !look.stationFoot) mesh.addAll(LineGeometry.supportShoe(pipe, detail));
        }
        var solid = EquipmentShellModel.bake(mesh, paintedSprites[painted],
                EquipmentShellModel.lineTints(painted, 0), look.variant, millPipe, look.line.plainPipe());
        return new Baked(solid, EquipmentShellModel.bake(polygons.glass(), sprites, false));
    }

    private static Polygons polygons(LineLook look, Accessories accessories, RenderDetail detail, boolean apart) {
        var key = look.geometry().pipe();
        if (look.body().equals("intake")) return new Polygons(IntakeGeometry.polygons(key, detail));
        if (look.body().equals("hopper")) return new Polygons(HopperGeometry.polygons(key, detail));
        if (look.body().equals("water_intake")) return new Polygons(WaterIntakeGeometry.polygons(key, detail));
        if (look.body().equals("outfall")) return new Polygons(OutfallGeometry.polygons(key, detail));
        // A vessel fitting's own item (batch 2026-11-28-engine-equipment-tweaks): the valve alone, as it stands fitted.
        if (look.body().equals("blanket_valve")) return new Polygons(BlanketValveGeometry.item(detail));
        if (look.body().equals("safety_valve")) return new Polygons(ReliefValveGeometry.item(detail));
        if (look.mover() != TopologyCompiler.Kind.PIPE)
            return new Polygons(InlineMoverGeometry.polygons(key, look.mover() == TopologyCompiler.Kind.COMPRESSOR, accessories.mover(), detail));
        if (look.filter()) return new Polygons(LineGeometry.filterPolygons(key, detail));
        if (look.pressureValve()) return new Polygons(ValveGeometry.pressure(key, accessories.pressure(), detail));
        if (look.shutoff() != FluidDeviceBlock.Shutoff.NONE) {
            return new Polygons(switch (look.shutoff()) {
                case ORIFICE -> OrificeGeometry.polygons(key, accessories.orifice(), detail);
                case ACTUATED -> ValveGeometry.actuated(key, accessories.actuated(), detail);
                case CHECK -> ValveGeometry.check(key, accessories.check(), detail);
                default -> ValveGeometry.shutoff(key, look.shutoff() == FluidDeviceBlock.Shutoff.OPEN, accessories.shutoff(), detail, !apart);
            });
        }
        if (apart && key.kind() == TopologyCompiler.Kind.DIVERTER_VALVE) return new Polygons(LineGeometry.diverterBody(key, detail));
        if (!look.sightGlass()) return new Polygons(LineGeometry.polygons(key, detail));
        var geometry = SightGlassGeometry.build(look.geometry(), accessories.sightGlass(), detail);
        return new Polygons(geometry.metal(), geometry.glass());
    }

    /** Installation orientation is part of both the chunk-model and liquid-surface cache key. */
    public static SightGlassGeometry.Key sightGlassKey(BlockState state,ModelData data) {
        return new SightGlassGeometry.Key(blockKey(state,data),SightGlassGeometry.Axis.valueOf(state.getValue(FluidDeviceBlock.SIGHT_GLASS_AXIS).name()));
    }

    /** The same diameter/connection key for chunk geometry and the transient liquid overlay. */
    public static LineGeometry.Key blockKey(BlockState state,ModelData data) {
        var block=(FluidDeviceBlock)state.getBlock();
        int connections = FluidDeviceBlock.connectionMask(state);
        int facing = state.getValue(FluidDeviceBlock.FACING).ordinal();
        var drawn = data.get(FluidDeviceBlockEntity.DRAWN);
        if (drawn == null) return new LineGeometry.Key(block.kind(), facing, connections, PipeSizes.code(PipeSizes.outside(.05)), 0, 0, false);
        return new LineGeometry.Key(block.kind(), facing, connections | drawn.stationFaces(), PipeSizes.code(PipeSizes.outside(drawn.bore())), drawn.faces(), drawn.flanged(), drawn.spool(), drawn.offsets());
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        return FluidDeviceBlock.hasSightGlass(state) ? EquipmentShellModel.RenderLayers.GLASS : EquipmentShellModel.RenderLayers.SOLID;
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

    public record Geometry(TopologyCompiler.Kind kind,boolean accessory,boolean shutoffAccessory,boolean checkAccessory,boolean pressureAccessory,boolean moverAccessory,boolean orificeAccessory,boolean actuatedAccessory,String body) implements IUnbakedGeometry<Geometry> {
        @Override
        public BakedModel bake(IGeometryBakingContext context, ModelBaker baker, Function<Material, TextureAtlasSprite> sprites, ModelState state, ItemOverrides overrides) {
            return bake(context, sprites, ClientConfig.renderDetail());
        }

        FluidDeviceModel bake(IGeometryBakingContext context, Function<Material, TextureAtlasSprite> sprites, RenderDetail detail) {
            var bare = EquipmentShellModel.sprites(context, sprites);
            return new FluidDeviceModel(this, detail, bare, EquipmentShellModel.paintedLines(context, sprites, bare),
                    PipeMillSprites.load(context, sprites), sprites.apply(context.getMaterial("particle")), context.getTransforms());
        }
    }
}
