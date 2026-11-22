package com.wormzjl.icheme.world.level.block;

import com.wormzjl.icheme.science.equipment.LineGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A constructor-owned box-section pipe support. Its state draws the same base plate as the station preview. */
public final class ExchangerPipeSupportBlock extends Block implements SimpleWaterloggedBlock {
    public static final BooleanProperty BASE = BooleanProperty.create("base");
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    private static final VoxelShape POST = plate(LineGeometry.EXCHANGER_POST_HALF_WIDTH, 1);
    private static final VoxelShape BASE_AND_POST = Shapes.or(POST,
            plate(LineGeometry.EXCHANGER_BASE_HALF_WIDTH, LineGeometry.EXCHANGER_BASE_HEIGHT));

    public ExchangerPipeSupportBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BASE, false).setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BASE, WATERLOGGED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(BASE) ? BASE_AND_POST : POST;
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
                                     BlockPos pos, BlockPos neighbourPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return super.updateShape(state, direction, neighbour, level, pos, neighbourPos);
    }

    private static VoxelShape plate(double halfWidth, double height) {
        return Shapes.box(.5 - halfWidth, 0, .5 - halfWidth, .5 + halfWidth, height, .5 + halfWidth);
    }
}
