package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.SavedEquipment;
import com.wormzjl.icheme.science.equipment.ExchangerBypassRoute;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.network.HeatControl;
import com.wormzjl.icheme.testworld.PlantBuilder;
import com.wormzjl.icheme.world.level.block.Positions;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Two launches of the same disposable review world. Prepare saves the plant and Verify opens it without its chunks. */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class ExchangerRestartReviewWorld {
    private static final String PREPARE = "exchanger-restart-prepare", VERIFY = "exchanger-restart-verify";
    private static final BlockPos BASE = new BlockPos(1084008, 81, 1048008);
    private static final BlockPos ORIGIN = BASE.above(4);

    private ExchangerRestartReviewWorld() {}

    @GameTest(template = "empty", timeoutTicks = 3000, batch = PREPARE)
    public static void prepareAnUnloadedExchangerWithAValidatedValve(GameTestHelper helper) {
        if (!selected(helper, PREPARE)) return;
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        helper.assertTrue(SavedEquipment.at(world, Positions.of(level, ORIGIN)) == null, "Use a fresh disposable review world for Prepare");
        var plant = new PlantBuilder(level, BASE, new BlockPos(-10, -2, -10), new BlockPos(24, 16, 16));
        var station = ExchangerChunkGameTests.buildBypass(plant, false);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(ExchangerChunkGameTests.armed(station), "Waiting for the paired station"))
                .thenExecute(() -> ExchangerChunkGameTests.setBypass(station))
                .thenWaitUntil(() -> helper.assertTrue(ExchangerChunkGameTests.automatic(station), "Waiting for the paired target"))
                .thenExecute(plant::release)
                .thenWaitUntil(() -> helper.assertTrue(ShapeRasterizer.fluidCells(plant.column.shape()).stream().noneMatch(c ->
                        FixtureChunks.full(level, FixtureChunks.at(ORIGIN, c))), "Waiting for the exchanger to unload"))
                .thenExecute(() -> level.save(null, true, false))
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = VERIFY)
    public static void aColdExchangerKeepsItsValveWithoutLoadingEitherSide(GameTestHelper helper) {
        if (!selected(helper, VERIFY)) return;
        requireRestored(helper.getLevel());
        helper.succeed();
    }

    /** The authority is live when this listener runs, before Minecraft advances the engine's first tick. */
    static void beforeFirstDecision(ServerStartingEvent event) {
        if (VERIFY.equals(System.getProperty(ReviewBatch.PROPERTY))) requireRestored(event.getServer().overworld());
    }

    private static void requireRestored(ServerLevel level) {
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var shape = SavedEquipment.at(world, Positions.of(level, ORIGIN));
        var route = shape == null ? null : ExchangerBypassRoute.of(shape);
        if (route == null) throw new IllegalStateException("The cold fixture lost its paired bypass");
        var nodes = ShapeRasterizer.fluidCells(shape).stream().map(c -> FixtureChunks.at(ORIGIN, c)).toList();
        long shell = world.at(Positions.of(level, nodes.get(1))).orElseThrow().device().id();
        var bypass = FixtureChunks.at(ORIGIN, route.valve());
        var passage = FixtureChunks.at(ORIGIN, route.exchangerValve());
        long bypassId = world.at(Positions.of(level, bypass)).orElseThrow().device().id();
        long passageId = world.at(Positions.of(level, passage)).orElseThrow().device().id();
        if (nodes.stream().anyMatch(n -> FixtureChunks.full(level, n))
                || FixtureChunks.full(level, bypass) || FixtureChunks.full(level, passage))
            throw new IllegalStateException("The cold exchanger or a valve chunk was loaded");
        var operation = world.exchangerOperation(shell);
        var trim = operation == null ? null : operation.physicalBypass();
        if (trim == null || trim.valve() != bypassId || trim.exchangerValve() != passageId
                || trim.feed() == null || trim.product() == null || trim.controller() == null
                || trim.controller().target() != HeatControl.Target.OUTLET_TEMPERATURE
                || trim.controller().value() != ExchangerChunkGameTests.TARGET)
            throw new IllegalStateException("The paired valves and temperature target were not restored before the first engine decision");
    }

    private static boolean selected(GameTestHelper helper, String batch) {
        if (!ReviewBatch.skipped(helper, batch)) {
            if (batch.equals(System.getProperty(ReviewBatch.PROPERTY))) return true;
            helper.succeed();
        }
        return false;
    }
}
