package com.wormzjl.icheme.world.level.block;

import com.mojang.serialization.MapCodec;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.Map;

/**
 * A display panel (control system brief 20, section 4.1): one cell of a display wall, a cabinet 4 px deep at the back of its
 * cell whose screen faces the player who placed it. Panels of one facing joined edge to edge in one plane form a wall
 * ({@code science/control/WallShapes}); the server's wall rules run at once at a placement and a removal
 * ({@code ControlService.wallPlaced}, {@code wallRemoved}). {@link #LEFT}, {@link #RIGHT}, {@link #UP} and {@link #DOWN}
 * (seen from the front) say where a panel of the same facing joins it; the stand-in model draws a bezel on every other edge.
 */
public final class DisplayPanelBlock extends BaseEntityBlock {
    public static final MapCodec<DisplayPanelBlock> CODEC = simpleCodec(DisplayPanelBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty LEFT = BooleanProperty.create("left");
    public static final BooleanProperty RIGHT = BooleanProperty.create("right");
    public static final BooleanProperty UP = BooleanProperty.create("up");
    public static final BooleanProperty DOWN = BooleanProperty.create("down");
    /** The cabinet's depth, px: the slab at the back of the cell. */
    public static final double DEPTH = 4;
    private static final Map<Direction, VoxelShape> SHAPES =
            HorizontalShapes.byFacing(List.of(new double[] {0, 0, 16 - DEPTH, 16, 16, 16}));

    public DisplayPanelBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(LEFT, false)
                .setValue(RIGHT, false)
                .setValue(UP, false)
                .setValue(DOWN, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LEFT, RIGHT, UP, DOWN);
    }

    /** The viewer's left of a screen facing {@code facing}: its clockwise turn (WallShapes' columns run the other way). */
    public static Direction left(Direction facing) {
        return facing.getClockWise();
    }

    /** {@code state} with its four joins as the panels around {@code pos} of {@code level} stand. */
    static BlockState joined(BlockState state, BlockGetter level, BlockPos pos) {
        var facing = state.getValue(FACING);
        return state.setValue(LEFT, joins(level, pos.relative(left(facing)), facing))
                .setValue(RIGHT, joins(level, pos.relative(left(facing).getOpposite()), facing))
                .setValue(UP, joins(level, pos.above(), facing))
                .setValue(DOWN, joins(level, pos.below(), facing));
    }

    private static boolean joins(BlockGetter level, BlockPos at, Direction facing) {
        var s = level.getBlockState(at);
        return s.getBlock() instanceof DisplayPanelBlock && s.getValue(FACING) == facing;
    }

    /**
     * The screen faces the player. On the server a placement that would join two walls that each hold a record is refused
     * (rule 3) with a chat line; no record is dropped by a join.
     */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var facing = context.getHorizontalDirection().getOpposite();
        var level = context.getLevel();
        var pos = context.getClickedPos();
        if (level instanceof ServerLevel server) {
            var world = FluidWorldAuthority.find(server.getServer());
            if (world.isPresent() && world.get().controls().wallJoinsTwo(server, pos, facing)) {
                if (context.getPlayer() != null)
                    context.getPlayer().displayClientMessage(Component.translatableWithFallback(
                            "message.icheme.display_wall.join_refused", "This panel would join two display walls."), true);
                return null;
            }
        }
        return joined(defaultBlockState().setValue(FACING, facing), level, pos);
    }

    @Override
    protected BlockState updateShape(
            BlockState state, Direction direction, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        if (direction.getAxis().isVertical() || direction.getAxis() == left(state.getValue(FACING)).getAxis())
            return joined(state, level, pos);
        return state;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (!FluidDeviceBlock.quiet() && !old.is(this) && level instanceof ServerLevel server)
            FluidWorldAuthority.find(server.getServer()).ifPresent(w -> w.controls().wallPlaced(server, pos));
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        boolean gone = !state.is(next.getBlock());
        super.onRemove(state, level, pos, next, moved);
        if (!FluidDeviceBlock.quiet() && gone && level instanceof ServerLevel server)
            FluidWorldAuthority.find(server.getServer())
                    .ifPresent(w -> w.controls().wallRemoved(server, pos, state.getValue(FACING)));
    }

    /**
     * A right-click with a display panel (to build on) or a cable tool (to lay to the socket) does what the item does; with
     * any other item it is the empty hand's ({@link #useWithoutItem}).
     */
    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(
            net.minecraft.world.item.ItemStack stack, BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.player.Player player,
            net.minecraft.world.InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit) {
        if (stack.is(com.wormzjl.icheme.registry.ModItems.DISPLAY_PANEL.get())
                || stack.getItem() instanceof com.wormzjl.icheme.world.item.PipeLayingToolItem && com.wormzjl.icheme.world.item.PipeLayingToolItem.conduit(stack))
            return net.minecraft.world.ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    /**
     * A right-click on a formed wall (control system brief 20, section 4.3): the client finds the item under the click on the
     * wall's picture and asks the server to open the wall's station menu ({@code ControlNetwork.WallOpen}). A panel of no
     * formed wall passes.
     */
    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.player.Player player, net.minecraft.world.phys.BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof DisplayPanelBlockEntity panel) || panel.wall() == null
                || panel.state() != com.wormzjl.icheme.science.control.WallShapes.State.WALL) return net.minecraft.world.InteractionResult.PASS;
        if (level.isClientSide() && !com.wormzjl.icheme.client.DisplayWallClient.use(pos, hit.getLocation()))
            return net.minecraft.world.InteractionResult.PASS;
        return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DisplayPanelBlockEntity(pos, state);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }
}
