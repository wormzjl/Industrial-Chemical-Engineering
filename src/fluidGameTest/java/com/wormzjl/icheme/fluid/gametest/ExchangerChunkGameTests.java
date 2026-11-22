package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ExchangerBypassRoute;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.network.ExchangerRelay;
import com.wormzjl.icheme.science.fluid.network.HeatControl;
import com.wormzjl.icheme.testworld.PlantBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static com.wormzjl.icheme.fluid.gametest.FixtureChunks.at;
import static com.wormzjl.icheme.fluid.gametest.FixtureChunks.full;
import static com.wormzjl.icheme.fluid.gametest.FixtureChunks.remote;
import static com.wormzjl.icheme.fluid.gametest.FixtureChunks.ticket;

@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class ExchangerChunkGameTests {
    private ExchangerChunkGameTests() {}

    static final double TARGET = 318.15;

    @GameTest(template = "empty", timeoutTicks = 3000, batch = "exchanger-unloaded-edit")
    public static void aRemotePipeEditReleasesTheUnloadedExchangersValve(GameTestHelper helper) {
        var level = helper.getLevel();
        var plant = new PlantBuilder(level, remote(helper), new BlockPos(-16, -2, -16), new BlockPos(32, 16, 32));
        var station = buildBypass(plant, true);
        var dependency = station.feedPipe();
        var remote = new ChunkPos(dependency);
        var origin = plant.column.origin();
        var nodes = ShapeRasterizer.fluidCells(plant.column.shape()).stream().map(c -> at(origin, c)).toList();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(armed(station), "Waiting for the paired station and both flowmeters"))
                .thenExecute(() -> setBypass(station))
                .thenWaitUntil(() -> helper.assertTrue(automatic(station), "Waiting for the queued temperature target"))
                .thenExecute(plant::release)
                .thenWaitUntil(() -> helper.assertTrue(nodes.stream().noneMatch(n -> full(level, n)), "Waiting for both heat nodes to unload"))
                .thenExecute(() -> ticket(level, remote, true))
                .thenWaitUntil(() -> helper.assertTrue(full(level, dependency), "Waiting for the feed pipe's chunk"))
                .thenExecute(() -> {
                    helper.assertTrue(nodes.stream().noneMatch(n -> full(level, n)), "Loading the feed pipe loaded a heat node");
                    helper.assertTrue(automatic(station), "Unloading the exchanger dropped the paired trim");
                    level.removeBlock(dependency, false);
                    plant.devices.remove(dependency);
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(!armed(station), "The paired station still controls its valves without an external feed");
                    helper.assertTrue(nodes.stream().noneMatch(n -> full(level, n)), "The edit loaded a heat node");
                })
                .thenExecute(() -> {
                    ticket(level, remote, false);
                    plant.hold();
                    plant.remove();
                    plant.release();
                })
                .thenSucceed();
    }

    record PairedFixture(PlantBuilder plant, long shell, BlockPos feedPipe, BlockPos bypassValve, BlockPos passageValve) {
        long identity(BlockPos at) {
            return plant.world.at(plant.position(at)).map(r -> r.device().id()).orElse(0L);
        }

        ExchangerRelay.PhysicalBypass operation() {
            var operation = plant.world.exchangerOperation(shell);
            return operation == null ? null : operation.physicalBypass();
        }
    }

    static PairedFixture buildBypass(PlantBuilder plant, boolean separateFeedChunk) {
        var shape = PlantBuilder.unit(EquipmentShape.Kind.EXCHANGER)
                .withExchangerBypass(EquipmentShape.ExchangerBypass.SHELL_PAIRED);
        var route = ExchangerBypassRoute.of(shape);
        var defaultOrigin = plant.base.above(4);
        var origin = separateFeedChunk ? separateOrigin(defaultOrigin, shape, route) : defaultOrigin;
        plant.hold();
        var offset = origin.subtract(plant.base);
        plant.column = plant.place(shape, offset.getX(), offset.getY(), offset.getZ());
        var feed = attach(plant, origin, route.feed(), route.feedFace());
        attach(plant, origin, route.product(), route.productFace());
        return new PairedFixture(plant, plant.side(HeatSides.Side.SHELL), feed, at(origin, route.valve()), at(origin, route.exchangerValve()));
    }

    /** Keep the editable feed pipe and its neighbours in one FULL chunk, separate from both heat nodes. */
    private static BlockPos separateOrigin(BlockPos origin, EquipmentShape shape, ExchangerBypassRoute route) {
        List<ShapeRasterizer.Cell> nodes = ShapeRasterizer.fluidCells(shape);
        var connection = route.feedFace().from(route.feed());
        for (int dx = -8; dx < 8; dx++)
            for (int dz = -8; dz < 8; dz++) {
                var candidate = origin.offset(dx, 0, dz);
                var feed = at(candidate, connection);
                var chunk = new ChunkPos(feed);
                if (Direction.stream().anyMatch(d -> !new ChunkPos(feed.relative(d)).equals(chunk))) continue;
                if (nodes.stream().noneMatch(n -> new ChunkPos(at(candidate, n)).equals(chunk))) return candidate;
            }
        throw new IllegalStateException("No chunk boundary separates the paired feed and the exchanger heat nodes");
    }

    /** Connect an external line to the station's marked face, with a reservoir at its far end. */
    private static BlockPos attach(PlantBuilder plant, BlockPos origin, ShapeRasterizer.Cell terminal,
                                   ExchangerBypassRoute.Face face) {
        var direction = Direction.valueOf(face.name());
        var first = at(origin, face.from(terminal));
        plant.pipe(first);
        plant.pipe(first.relative(direction));
        var reservoir = first.relative(direction, 2);
        plant.level.setBlockAndUpdate(reservoir, ModBlocks.FLUID_RESERVOIR.get().defaultBlockState());
        plant.devices.add(reservoir);
        return first;
    }

    static void setBypass(PairedFixture station) {
        var world = station.plant().world;
        long id = station.shell();
        var side = world.registrations().get(id);
        var trim = new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, TARGET, 0, 0);
        world.edit(id, side.revision(), side.device().withHeat(side.device().heat().withTrim(trim)), side.spec());
    }

    static boolean armed(PairedFixture station) {
        var operation = station.operation();
        return operation != null && operation.controller() != null
                && operation.feed() != null && operation.product() != null
                && operation.valve() == station.identity(station.bypassValve())
                && operation.exchangerValve() == station.identity(station.passageValve());
    }

    static boolean automatic(PairedFixture station) {
        if (!armed(station)) return false;
        var control = station.operation().controller();
        return control.target() == HeatControl.Target.OUTLET_TEMPERATURE && control.value() == TARGET;
    }
}
