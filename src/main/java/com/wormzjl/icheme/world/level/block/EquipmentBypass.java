package com.wormzjl.icheme.world.level.block;

import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ExchangerBypassRoute;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer.Cell;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Builds and removes the exchanger's own real pipe, support, valve and instrument blocks. */
final class EquipmentBypass {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    record Installed(List<Long> pipes, UUID meter, List<Long> supports) {}

    private EquipmentBypass() {}

    static BlockPos at(BlockPos origin, Cell cell) {
        return origin.offset(cell.x(), cell.y(), cell.z());
    }

    private static Map<Item, Integer> parts(ExchangerBypassRoute route) {
        int valves = route.paired() ? 2 : 1;
        return Map.of(ModItems.FLUID_PIPE.get(), route.pipes().size(), ModItems.PRESSURE_CONTROL_VALVE.get(), valves,
                ModItems.FLOWMETER.get(), valves, Blocks.IRON_BARS.asItem(), route.supports().size());
    }

    static boolean hasParts(ServerPlayer player, ExchangerBypassRoute route) {
        if (player.isCreative()) return true;
        var inventory = player.getInventory();
        for (var part : parts(route).entrySet()) {
            int count = 0;
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                var stack = inventory.getItem(slot);
                if (stack.is(part.getKey())) count += stack.getCount();
            }
            if (count < part.getValue()) return false;
        }
        return true;
    }

    static void takeParts(ServerPlayer player, ExchangerBypassRoute route) {
        if (!player.isCreative())
            parts(route).forEach((part, count) -> LinePlacement.take(player, part, count));
    }

    static void check(ServerLevel level, FluidWorldAuthority world, BlockPos origin, EquipmentShape shape,
                      ExchangerBypassRoute route, @Nullable ServerPlayer player) {
        for (var cell : route.pipes()) checkPipeCell(level, world, at(origin, cell.cell()), player);
        for (var cell : route.supports()) EquipmentStructure.checkBuildCell(level, at(origin, cell), player);
        for (var cell : route.clearance()) EquipmentStructure.checkBuildCell(level, at(origin, cell), player);
        if (route.paired())
            for (var cell : route.externalPipeCells(shape)) checkPipeCell(level, world, at(origin, cell), player);
    }

    private static void checkPipeCell(ServerLevel level, FluidWorldAuthority world, BlockPos position,
                                      @Nullable ServerPlayer player) {
        EquipmentStructure.checkBuildCell(level, position, player);
        if (world.at(Positions.of(level, position)).isPresent())
            throw new IllegalStateException("Cell " + position.toShortString() + " already has registered piping");
    }

    static Installed place(ServerLevel level, FluidWorldAuthority world, BlockPos origin, ExchangerBypassRoute route, Paint paint) {
        var laid = new ArrayList<FluidWorldAuthority.Laid>();
        for (var pipe : route.pipes())
            laid.add(new FluidWorldAuthority.Laid(Positions.of(level, at(origin, pipe.cell())),
                    PhysicalFluidTopology.Direction.valueOf(pipe.facing().name()), pipe.joints(), 0, 0));
        var records = world.lay(laid, route.bore(), Map.of(), paint.body(), paint.structure());
        long valve = records.get(route.valveIndex()).device().id();
        for (int index = 0; index < records.size(); index++) {
            if (route.valveAt(index) && !world.installPipePressureValve(records.get(index).device().id(), laid.get(index).facing()))
                throw new IllegalStateException("The exchanger bypass valves need straight pipe spans");
        }
        var supports = route.supports().stream().map(cell -> new BlockPos(cell.x(), cell.y(), cell.z()).asLong()).toList();
        var supportCells = Set.copyOf(supports);
        for (long local : supports) {
            var offset = BlockPos.of(local);
            EquipmentStructure.setCell(level, origin.offset(offset), supportState(supportCells, offset), FLAGS);
        }
        FluidDeviceBlock.quietly(() -> {
            for (int i = 0; i < records.size(); i++) {
                var pipe = route.pipes().get(i);
                var position = at(origin, pipe.cell());
                var state = ModBlocks.FLUID_PIPE.get().defaultBlockState()
                        .setValue(FluidDeviceBlock.FACING, Direction.valueOf(pipe.facing().name()))
                        .setValue(FluidDeviceBlock.PRESSURE_CONTROL, route.valveAt(i));
                level.setBlock(position, state, FLAGS);
                var entity = (FluidDeviceBlockEntity) level.getBlockEntity(position);
                entity.bindIdentity(records.get(i).device().id());
            }
        });
        world.instruments().legacyInstalled(valve, Instrument.Type.PRESSURE_VALVE);
        var meter = world.instruments().installLocalFlowmeter(valve);
        if (route.paired()) {
            long exchangerValve = records.get(route.exchangerValveIndex()).device().id();
            world.instruments().legacyInstalled(exchangerValve, Instrument.Type.PRESSURE_VALVE);
            world.instruments().installOpenLocalFlowmeter(exchangerValve);
        }
        for (var pipe : route.pipes()) {
            var pos = at(origin, pipe.cell());
            if (level.getBlockEntity(pos) instanceof FluidDeviceBlockEntity entity) entity.refreshGeometry(route.bore(), true);
        }
        level.updateNeighborsAt(at(origin, route.feed()), ModBlocks.FLUID_PIPE.get());
        level.updateNeighborsAt(at(origin, route.product()), ModBlocks.FLUID_PIPE.get());
        return new Installed(records.stream().map(record -> record.device().id()).toList(), meter, supports);
    }

    private static BlockState supportState(Set<Long> supportCells, BlockPos offset) {
        return ModBlocks.EXCHANGER_PIPE_SUPPORT.get().defaultBlockState()
                .setValue(ExchangerPipeSupportBlock.BASE, !supportCells.contains(offset.below().asLong()));
    }

    /** Reproject only recorded iron-bar posts in the chunk that just loaded. The paid parts and ownership stay the same. */
    static void refreshSupports(ServerLevel level, FluidWorldAuthority world, LevelChunk chunk) {
        var at = chunk.getPos();
        String dimension = level.dimension().location().toString();
        // Fitted support cells can extend a few blocks outside the indexed shell bounds.
        for (var owner : world.structuresInChunks(dimension, at.x - 1, at.x + 1, at.z - 1, at.z + 1)) {
            var structure = world.structure(owner);
            if (structure == null || structure.bypassSupports().isEmpty()) continue;
            var origin = new BlockPos(owner.x(), owner.y(), owner.z());
            var supportCells = Set.copyOf(structure.bypassSupports());
            for (long local : structure.bypassSupports()) {
                var offset = BlockPos.of(local);
                var position = origin.offset(offset);
                if (ChunkPos.asLong(position) != at.toLong()) continue;
                var old = chunk.getBlockState(position);
                if (!old.is(Blocks.IRON_BARS)) continue;
                var support = supportState(supportCells, offset).setValue(ExchangerPipeSupportBlock.WATERLOGGED,
                        old.getValue(ExchangerPipeSupportBlock.WATERLOGGED));
                EquipmentStructure.setCell(level, position, support, FLAGS);
            }
        }
    }

    /** Only physical copies of the constructor's actual pipe identities may be removed with the equipment. */
    static Map<BlockPos, Long> ownedCells(ServerLevel level, FluidWorldAuthority world, EquipmentStructure.Vessel vessel) {
        var structure = world.structure(Positions.of(level, vessel.origin()));
        if (structure == null) return Map.of();
        Map<BlockPos, Long> owned = new LinkedHashMap<>();
        for (long id : structure.bypassPipes()) {
            var pipe = world.registrations().get(id);
            if (pipe == null) continue;
            var position = pipe.device().position();
            owned.put(new BlockPos(position.x(), position.y(), position.z()), id);
        }
        for (long cell : structure.bypassSupports()) owned.put(vessel.origin().offset(BlockPos.of(cell)), 0L);
        return owned;
    }

    static boolean standsAt(ServerLevel level, BlockPos position, long id) {
        if (id != 0) return level.getBlockEntity(position) instanceof FluidDeviceBlockEntity entity && entity.fluidIdentity() == id;
        var state = level.getBlockState(position);
        return state.is(ModBlocks.EXCHANGER_PIPE_SUPPORT.get()) || state.is(Blocks.IRON_BARS);
    }

    static boolean loadedForRemoval(ServerLevel level, BlockPos shellCell) {
        var vessel = EquipmentStructure.find(level, shellCell);
        if (vessel == null || !vessel.shape().exchangerBypass().fitted()) return true;
        var world = FluidWorldAuthority.find(level.getServer()).orElse(null);
        return world == null || ownedCells(level, world, vessel).keySet().stream().allMatch(level::hasChunkAt);
    }

    static void remove(ServerLevel level, EquipmentStructure.Vessel vessel, boolean refund) {
        if (!vessel.shape().exchangerBypass().fitted()) return;
        var world = FluidWorldAuthority.find(level.getServer()).orElse(null);
        if (world == null) return;
        for (var owned : ownedCells(level, world, vessel).entrySet()) {
            var position = owned.getKey();
            long id = owned.getValue();
            if (!level.hasChunkAt(position)) continue;
            if (!standsAt(level, position, id)) {
                if (id != 0) {
                    world.instruments().discardHost(id);
                    world.remove(id);
                }
                continue;
            }
            if (level.getBlockEntity(position) instanceof FluidDeviceBlockEntity pipe) pipe.instruments().recoverOnBreak(refund);
            if (EquipmentStructure.setCell(level, position, Blocks.AIR.defaultBlockState(), FLAGS) && refund)
                Block.popResource(level, position, new ItemStack(id == 0 ? Blocks.IRON_BARS.asItem() : ModItems.FLUID_PIPE.get()));
        }
    }

    static boolean ownedSupport(ServerLevel level, BlockPos position) {
        var world = FluidWorldAuthority.find(level.getServer()).orElse(null);
        if (world == null) return false;
        for (var origin : nearby(level, world, position)) {
            var structure = world.structure(origin);
            var local = position.offset(-origin.x(), -origin.y(), -origin.z());
            if (structure != null && structure.bypassSupports().contains(local.asLong())) return true;
        }
        return false;
    }

    static boolean ownedPipe(ServerLevel level, FluidWorldAuthority world, BlockPos position, long id) {
        for (var origin : nearby(level, world, position)) {
            var structure = world.structure(origin);
            if (structure != null && structure.bypassPipes().contains(id)) return true;
        }
        return false;
    }

    private static List<PhysicalFluidTopology.Position> nearby(ServerLevel level, FluidWorldAuthority world, BlockPos position) {
        int x = position.getX() >> 4, z = position.getZ() >> 4;
        return world.structuresInChunks(level.dimension().location().toString(), x - 1, x + 1, z - 1, z + 1);
    }
}
