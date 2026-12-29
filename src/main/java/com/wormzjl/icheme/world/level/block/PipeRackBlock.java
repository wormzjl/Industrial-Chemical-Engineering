package com.wormzjl.icheme.world.level.block;

import com.mojang.serialization.MapCodec;
import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.world.level.block.entity.PipeRackBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * A pipe rack support. Every new support is a grid bay, the same whatever the player's look; neighbours join the steel
 * at the open seams while the laid lanes stay at their recorded positions. Racks of the directional shapes (straight,
 * corner, tee, vertical) come only from saved worlds and the registry's realignment ({@link #stateFor}); they keep their
 * saved facing and shape, which locate their lanes, and still draw and collide. A rack supporting lines has to be
 * cleared before it can be mined.
 */
public final class PipeRackBlock extends BaseEntityBlock {
    public static final MapCodec<PipeRackBlock> CODEC = simpleCodec(PipeRackBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Shape> SHAPE = EnumProperty.create("shape", Shape.class);

    /** A rack cell's shape, in {@link RackGeometry}'s order. Saved by name: new shapes go last. */
    public enum Shape implements StringRepresentable {
        STRAIGHT, BACK_LEFT, BACK_RIGHT, FRONT_LEFT, FRONT_RIGHT, TEE, VERTICAL, GRID;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public PipeRackBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SHAPE, Shape.GRID));
    }

    @Override
    protected MapCodec<PipeRackBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SHAPE);
    }

    /** The lane geometry of a rack cell in this state: its facing and corner. */
    public static RackGeometry.Rack rack(BlockState state) {
        var shape = state.getValue(SHAPE);
        int facing = shape == Shape.GRID ? RackGeometry.GRID_FACING : state.getValue(FACING).ordinal();
        return new RackGeometry.Rack(facing, shape.ordinal());
    }

    /** A rack cell's frame as the registry keeps it for its lanes (batch 2026-11-03-save-corruption, schema 9). */
    public static WorldTopologyLedger.RackFrame frame(BlockState state) {
        return frame(rack(state));
    }

    /** The rack cell of {@code frame}. */
    public BlockState stateFor(WorldTopologyLedger.RackFrame frame) {
        return defaultBlockState().setValue(FACING, Direction.valueOf(frame.facing().name())).setValue(SHAPE, Shape.valueOf(frame.shape().name()));
    }

    /** The frame of {@code rack}'s geometry. */
    public static WorldTopologyLedger.RackFrame frame(RackGeometry.Rack rack) {
        return new WorldTopologyLedger.RackFrame(PhysicalFluidTopology.Direction.values()[rack.facing()], WorldTopologyLedger.RackShape.values()[rack.corner()]);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState();
    }

    /** The hand used by the rack placement preview and the placement outline. */
    public @Nullable InteractionHand placementHand(Player player) {
        var item = asItem();
        if (player.getMainHandItem().is(item)) return InteractionHand.MAIN_HAND;
        return player.getMainHandItem().isEmpty() && player.getOffhandItem().is(item) ? InteractionHand.OFF_HAND : null;
    }

    /** The frame of a new support beside the racks visible here. Also used by collision during placement. */
    public static RackGeometry.Rack gridFrame(BlockGetter level, BlockPos position) {
        var grid = new RackGeometry.Rack(RackGeometry.GRID_FACING, RackGeometry.GRID);
        var anchor = PipeRackAnchors.prospective(level, position);
        return RackGeometry.framed(grid, RackGeometry.gridSteel(neighbours(level, position), neighbours(level, position.above()),
                position.getX() - anchor.x(), position.getZ() - anchor.z(), 0, 0), RackGeometry.BEAM_TOP);
    }

    /** The racks next to {@code position}, as {@link RackGeometry} sees them. */
    public static RackGeometry.Neighbours neighbours(BlockGetter level, BlockPos position) {
        return new RackGeometry.Neighbours() {
            @Override
            public RackGeometry.Rack rack(int face) {
                return at(position.relative(Direction.values()[face]));
            }

            @Override
            public RackGeometry.Rack diagonal(int first, int second) {
                return at(position.relative(Direction.values()[first]).relative(Direction.values()[second]));
            }

            @Override
            public boolean known(int face) {
                return loaded(position.relative(Direction.values()[face]));
            }

            @Override
            public boolean diagonalKnown(int first, int second) {
                return loaded(position.relative(Direction.values()[first]).relative(Direction.values()[second]));
            }

            @Override
            public boolean footing() {
                var below = position.below();
                return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
            }

            private @Nullable RackGeometry.Rack at(BlockPos at) {
                if (!loaded(at)) return null;
                var state = level.getBlockState(at);
                return state.getBlock() instanceof PipeRackBlock ? PipeRackBlock.rack(state) : null;
            }

            private boolean loaded(BlockPos at) {
                return !(level instanceof Level world) || world.isLoaded(at);
            }
        };
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos position, BlockState state) {
        return new PipeRackBlockEntity(position, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos position, CollisionContext context) {
        // A rack item can click any face of the bay, including above its open centre.
        if (state.getValue(SHAPE) == Shape.GRID && context instanceof EntityCollisionContext entity
                && entity.getEntity() instanceof Player player && placementHand(player) != null) {
            return Shapes.block();
        }
        return physicalShape(state, level, position);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos position, CollisionContext context) {
        return physicalShape(state, level, position);
    }

    private static VoxelShape physicalShape(BlockState state, BlockGetter level, BlockPos position) {
        var shape = level.getBlockEntity(position) instanceof PipeRackBlockEntity rack ? rack.shape()
                : PipeRackBlockEntity.frame(state.getValue(SHAPE) == Shape.GRID ? gridFrame(level, position) : rack(state));
        return LinePieces.shape(level, position, shape);
    }

    /** The player climbs an exposed face of the bay its feet are in while it pushes into it ({@link RackGeometry#climbs}). */
    @Override
    public boolean isLadder(BlockState state, LevelReader level, BlockPos position, LivingEntity entity) {
        if (!(entity instanceof Player player) || state.getValue(SHAPE) != Shape.GRID
                || position.getY() != player.blockPosition().getY()) return false;
        for (var face : Direction.Plane.HORIZONTAL)
            if (climbs(player, position, face) && exposed(level, position.relative(face))) return true;
        return false;
    }

    /**
     * Vanilla checks the cell containing the feet. A flush post can stop the player in the cell next to it: the bay whose
     * exposed face the player pushes into from beside it, or null.
     */
    public static @Nullable BlockPos ladderBeside(Player player) {
        var level = player.level();
        var feet = player.blockPosition();
        for (var toward : Direction.Plane.HORIZONTAL) {
            var rack = feet.relative(toward);
            if (climbs(player, rack, toward.getOpposite()) && level.hasChunkAt(rack)
                    && grid(level.getBlockState(rack)) && exposed(level, feet)) return rack;
        }
        return null;
    }

    private static boolean exposed(LevelReader level, BlockPos beyond) {
        return level.hasChunkAt(beyond) && !grid(level.getBlockState(beyond));
    }

    private static boolean grid(BlockState state) {
        return state.getBlock() instanceof PipeRackBlock && state.getValue(SHAPE) == Shape.GRID;
    }

    /** Whether {@code player} climbs face {@code face} of the bay at {@code rack}: in reach and pushing into it. */
    private static boolean climbs(Player player, BlockPos rack, Direction face) {
        boolean eastWest = face.getAxis() == Direction.Axis.X;
        int outward = face.getStepX() + face.getStepZ();
        double across = eastWest ? player.getZ() - rack.getZ() : player.getX() - rack.getX();
        double from = eastWest ? player.getX() - rack.getX() : player.getZ() - rack.getZ();
        double distance = outward > 0 ? from - 1 : -from;
        return RackGeometry.climbs(across, distance, player.getBbWidth(), player.horizontalCollision);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos position, BlockState previous, boolean moved) {
        super.onPlace(state, level, position, previous, moved);
        if (level instanceof ServerLevel server && grid(state) && !grid(previous)) PipeRackAnchors.changed(server, position);
    }

    /** When a neighbour changes, redraw the steel and the joins without relocating any lanes. */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level, BlockPos position, BlockPos neighbourPosition) {
        if (level instanceof ServerLevel server) server.getServer().execute(() -> {
            if (server.getBlockEntity(position) instanceof PipeRackBlockEntity rack) rack.redraw();
            if (direction.getAxis().isHorizontal()) {
                if (server.getBlockEntity(position.below()) instanceof PipeRackBlockEntity support) support.redraw();
                // A new or removed diagonal bay completes or opens up the interior column.
                for (var side : Direction.Plane.HORIZONTAL) {
                    if (side.getAxis() == direction.getAxis()) continue;
                    var at = position.relative(side);
                    if (server.isLoaded(at) && server.getBlockEntity(at) instanceof PipeRackBlockEntity diagonal)
                        diagonal.redraw();
                }
            }
        });
        return super.updateShape(state, direction, neighbour, level, position, neighbourPosition);
    }

    private static boolean carries(BlockGetter level, BlockPos position) {
        return level.getBlockEntity(position) instanceof PipeRackBlockEntity rack
                && (!rack.lanes().isEmpty() || !rack.cables().isEmpty() || rack.hasSpanningLane());
    }

    /** A rack with lanes cannot be mined (D9): its pipes come out first. */
    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos position) {
        return carries(level, position) ? 0 : super.getDestroyProgress(state, player, level, position);
    }

    /** A path that removes the block for a player without the break event below keeps it too. */
    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos position, Player player, boolean willHarvest, FluidState fluid) {
        return !carries(level, position) && super.onDestroyedByPlayer(state, level, position, player, willHarvest, fluid);
    }

    /**
     * A player's break of a rack with lanes is cancelled (a creative player's instant break too). A cancelled break sends
     * the player the block and its lanes again, which the client had already removed.
     */
    @EventBusSubscriber(modid = IChemE.MOD_ID)
    public static final class Breaking {
        private Breaking() {
        }

        @SubscribeEvent
        public static void refuse(BlockEvent.BreakEvent event) {
            if (!(event.getState().getBlock() instanceof PipeRackBlock) || !carries(event.getLevel(), event.getPos())) return;
            event.setCanceled(true);
            event.getPlayer().displayClientMessage(LineLaying.message("rack_carries"), true);
        }
    }

    /** An explosion leaves a rack with lanes standing, as it cannot be mined. */
    @Override
    public void onBlockExploded(BlockState state, Level level, BlockPos position, Explosion explosion) {
        if (!carries(level, position)) super.onBlockExploded(state, level, position, explosion);
    }

    /** Removed any other way (a command), its lanes leave the ledger with it; not while {@link FluidDeviceBlock#quietly} edits the world. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos position, BlockState replacement, boolean moved) {
        if (!FluidDeviceBlock.registered && state.getBlock() != replacement.getBlock() && level instanceof ServerLevel server
                && level.getBlockEntity(position) instanceof PipeRackBlockEntity rack) {
            FluidWorldAuthority.find(server.getServer()).ifPresent(world -> {
                for (var lane : rack.lanes()) world.remove(lane.identity());
                for (var cable : rack.cables()) world.controls().removeCable(cable.site());
            });
            rack.removeSpanningLanes();
        }
        super.onRemove(state, level, position, replacement, moved);
        if (level instanceof ServerLevel server && grid(state) && !grid(replacement)) PipeRackAnchors.changed(server, position);
    }
}
