package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.testworld.ColumnTestWorld;
import com.wormzjl.icheme.testworld.ControlYard;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.world.inventory.ControlPanelMenu;
import com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Probe (posted-case follow-up, monitor review): builds the test world's control yard as {@link ControlYardGameTests} does and
 * writes the stations' Flowsheets and the terminal menus opened at their linked walls to {@code dumps/} in the run folder.
 * Runs only when named: {@code ./gradlew runReviewWorldServer -PreviewBatch=review-yard-dump}. Leaves {@code src} before a merge.
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class YardDumpGameTests {
    private YardDumpGameTests() {}

    static final String BATCH = "review-yard-dump";

    private record Watch(String name, ControlLoopGameTests.ViewCapture capture, String key) {}

    @GameTest(template = "empty", timeoutTicks = ControlYardGameTests.TIMEOUT, batch = BATCH)
    public static void dumpTheYardsScreens(GameTestHelper helper) {
        AssemblyGameTests.clearStartControls(helper);
        if (!ReviewBatch.named(BATCH)) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var options = CrudeUnitPlant.review(MaterialRuntime.active());
        var base = ColumnOperationReviewWorld.rig(helper, options).plant.base;
        var rig = ColumnTestWorld.build(level, base);
        boolean[] ended = {false, false};
        var start = new ColumnTestWorld.Start(rig, ok -> {
            ended[0] = true;
            ended[1] = ok;
        }, true);
        ColumnTestWorld.begin(start);
        var spawn = ColumnTestWorld.spawnPosition(rig.plant);
        var layout = ControlYard.build(level, rig, spawn, spawn.offset(2, 0, 2));
        helper.assertTrue(layout != null, "The yard was not built (see the log)");
        helper.onEachTick(() -> {
            if (helper.getTick() < ControlYardGameTests.TIMEOUT - ControlExamplesGameTests.TEARDOWN) return;
            ControlYard.stop();
            rig.plant.release();
        });
        var watches = new ArrayList<Watch>();
        long[] opened = {0};
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(ended[0], "Waiting for the column test world's start: " + start.state()))
                .thenWaitUntil(() -> helper.assertFalse(ControlYard.busy(), "Waiting for the yard's jobs"))
                .thenExecute(() -> {
                    var main = station(level, watches, "main-station", layout.station());
                    wall(level, watches, "main-wall", layout.wall(), main);
                    for (int i = 0; i < layout.pads().size(); i++) {
                        var pad = layout.pads().get(i);
                        var operator = station(level, watches, "pad" + i + "-station", pad.station());
                        wall(level, watches, "pad" + i + "-wall", pad.wall(), operator);
                    }
                    opened[0] = helper.getTick();
                })
                // Three cadences after the last view arrived, or at most 1 200 ticks.
                .thenWaitUntil(() -> helper.assertTrue(helper.getTick() - opened[0] > 1200
                        || watches.stream().allMatch(w -> latest(w) != null) && helper.getTick() - opened[0] > 400, "Waiting for the views"))
                .thenExecute(() -> {
                    try {
                        var out = Path.of("dumps");
                        Files.createDirectories(out);
                        var missing = new ArrayList<String>();
                        for (var w : watches) {
                            var data = latest(w);
                            if (data == null) {
                                missing.add(w.name());
                                continue;
                            }
                            Files.writeString(out.resolve(w.name() + ".snbt"), NbtUtils.structureToSnbt(data));
                        }
                        Files.writeString(out.resolve("missing.txt"), String.join("\n", missing));
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    } finally {
                        ControlYard.stop();
                        rig.plant.release();
                    }
                })
                .thenSucceed();
    }

    private static ControlLoopGameTests.ViewCapture station(net.minecraft.server.level.ServerLevel level, List<Watch> watches,
                                                           String name, BlockPos pos) {
        var capture = ControlLoopGameTests.operator(level, pos);
        ControlPanelMenu.open(capture.player, pos);
        watches.add(new Watch(name, capture, "plant"));
        return capture;
    }

    private static void wall(net.minecraft.server.level.ServerLevel level, List<Watch> watches, String name, BlockPos origin,
                             ControlLoopGameTests.ViewCapture operator) {
        if (level.getBlockEntity(origin) instanceof DisplayPanelBlockEntity panel && panel.origin()
                && operator.player.containerMenu instanceof ControlPanelMenu terminal) {
            var controls = FluidWorldAuthority.find(level.getServer()).orElseThrow().controls();
            var record = controls.facts().panel(panel.wall());
            if (record != null) controls.linkWall(terminal, 1, record.id(), record.revision(), true);
        }
        var capture = ControlLoopGameTests.operator(level, origin);
        capture.player.moveTo(origin.getX() + .5, origin.getY(), origin.getZ() + 2.5);
        ControlPanelMenu.openWall(capture.player, origin, "", "");
        watches.add(new Watch(name, capture, "plant"));
    }

    /** The data of the latest view that carries {@code key}, else null. */
    private static CompoundTag latest(Watch w) {
        for (int i = w.capture().views.size() - 1; i >= 0; i--) {
            CompoundTag data = w.capture().views.get(i).data();
            if (data.contains(w.key(), Tag.TAG_COMPOUND)) return data;
        }
        return null;
    }
}
