package com.wormzjl.icheme.world.level.block;

import com.mojang.serialization.MapCodec;
import com.wormzjl.icheme.world.level.block.entity.CatalystShopBlockEntity;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * The catalyst shop's block (batch 2026-12-12-catalyst-item-shop, C1.3; CATALYST_REACTOR_PLAN.md 3.5): it keeps its designs
 * and its two slots and opens the shop's menu. It solves nothing and touches no process state. Its look is a bench with a screw
 * extruder and a muffle furnace, authored by {@code tools/pump-sprites/CatalystShopAssets.java}.
 */
public final class CatalystShopBlock extends BaseEntityBlock {
    public static final MapCodec<CatalystShopBlock> CODEC = simpleCodec(CatalystShopBlock::new);
    /** The front's outward direction; a new shop faces the player placing it. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /**
     * The bench's boxes, facing north: the plinth, the cabinet, the worktop, the furnace, the extruder, the tray and the
     * crucibles. They repeat {@code CatalystShopAssets.COLLISION}, whose check holds every drawn box inside them.
     */
    private static final Map<Direction, VoxelShape> SHAPES = HorizontalShapes.byFacing(List.of(new double[][]{
            {.75, 0, .75, 15.25, 2, 15.25}, {1, 2, 2.5, 15.1, 7, 15.1}, {1, 7, 0, 15, 8.015, 15},
            {7.5, 8, 4.6, 14.6, 16, 14.5}, {1.5, 8, 3.5, 6.5, 15, 14.5}, {1.6, 8, .8, 6.4, 8.9, 3.3}, {9, 8, 1.3, 14.2, 8.9, 2.9}
    }));

    public CatalystShopBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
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
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos position, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos position) {
        return Shapes.empty();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos position) {
        return true;
    }

    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos position) {
        return 0;
    }

    @Override
    public MapCodec<CatalystShopBlock> codec() {
        return CODEC;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CatalystShopBlockEntity(pos, state);
    }

    @Override
    public @Nullable MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof CatalystShopBlockEntity shop ? shop : null;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof CatalystShopBlockEntity shop)
            serverPlayer.openMenu(shop, buffer -> com.wormzjl.icheme.world.inventory.CatalystShopMenu.open(buffer, pos, shop.designs()));
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    /** The slots' items drop where the shop stood when it is broken; its designs go with it. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof CatalystShopBlockEntity shop) shop.dropSlots(level, pos);
        super.onRemove(state, level, pos, next, moved);
    }
}
