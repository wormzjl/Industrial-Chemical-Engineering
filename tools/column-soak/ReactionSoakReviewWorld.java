package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.testworld.ReactionTestWorld;
import com.wormzjl.icheme.testworld.ReactionTestWorld.Built;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Soak of the reaction test world (tools/column-soak; batch 2026-12-23-test-world-hydroprocessing, P8): its units built and
 * started as the world does, then run for {@code ticks}. Every 100 ticks {@code soak-islands.csv} and {@code soak-devices.csv}
 * as {@link ColumnSoakReviewWorld} writes them, every 20 {@code soak-feed.csv}. Reads only. Not a gate.
 *
 * <p>Settings of {@code column-soak.properties} ({@code profile.gradle} writes them): {@code units} ({@code U-300,U-400}; empty:
 * all), {@code ticks}, {@code clock} ({@code false}: a tick waits for the solves instead of the clock).
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class ReactionSoakReviewWorld {
    private ReactionSoakReviewWorld() {}

    static final String BATCH = "review-reaction-soak";

    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = BATCH)
    public static void theReactionTestWorldRunsSteady(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, BATCH)) return;
        var named = ColumnSoakReviewWorld.setting("units", "");
        var units = new ArrayList<ReactionTestWorld.Unit<?>>(ReactionTestWorld.UNITS);
        if (!named.isEmpty()) units.removeIf(u -> !Set.of(named.split(",")).contains(u.name()));
        int length = Integer.parseInt(ColumnSoakReviewWorld.setting("ticks", "12000"));
        boolean clock = Boolean.parseBoolean(ColumnSoakReviewWorld.setting("clock", "true"));
        var built = ReactionTestWorld.build(helper.getLevel(), spawn(helper, units), units);
        if (built.size() < units.size()) {
            helper.fail("Not every unit was built");
            return;
        }
        // A fault met in a start is logged by the world; the soak goes on with what runs.
        boolean[] ended = {false};
        int[] left = {built.size()}, ticks = {0};
        ReactionTestWorld.start(built, true, (unit, reached) -> {
            IChemE.LOGGER.info("reaction_soak start unit={} reached={}", unit.unit.name(), reached);
            if (--left[0] == 0) ended[0] = true;
        });
        var world = built.getFirst().rig.plant.world;
        var out = new PrintWriter[3];
        long[] wall = {0};
        boolean[] held = {false}, stopped = {false};
        helper.startSequence().thenWaitUntil(() -> {
            // A hold in a start is captured as it happens.
            if (!stopped[0]) stopped[0] = ColumnSoakReviewWorld.firstHold(world, (int) world.onlineTick());
            helper.assertTrue(ended[0], "Waiting for the starts");
        }).thenExecute(() -> {
            try {
                String[] names = {"soak-islands.csv", "soak-devices.csv", "soak-feed.csv"};
                for (int i = 0; i < names.length; i++) out[i] = new PrintWriter(Files.newBufferedWriter(Path.of(names[i])));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            out[0].println("tick,island,status,online,committed,retry_at,cadence,accepted,rejected,advanced_s,rejections,awake_for");
            out[1].println("tick,device,kind,pos,island,status,p_pa,t_k,mass_kg,flow_kg_s,level_m,heat_out_k,heat_w");
            out[2].println("tick,island,committed,pipe,id,control,mode,avg_kg_s,end_kg_s,head_pa,valve_drop_pa,drive");
            // The chunks a start lets go are held again: every unit runs through the soak.
            for (var r : world.registrations().values()) helper.getLevel().setChunkForced(r.device().position().x() >> 4, r.device().position().z() >> 4, true);
            IChemE.LOGGER.info("reaction_soak started ticks={} units={}", length, built.stream().map(u -> u.unit.name()).toList());
            wall[0] = System.nanoTime();
        }).thenWaitUntil(() -> {
            int t = ++ticks[0];
            long due = wall[0] + t * 50_000_000L, now = System.nanoTime();
            if (!clock) built.getFirst().rig.tools.paced();
            else if (due > now) try {
                Thread.sleep((due - now) / 1_000_000L, (int) ((due - now) % 1_000_000L));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (t % 100 == 0) {
                ColumnSoakReviewWorld.sample(world, t, out);
                if (!held[0]) held[0] = ColumnSoakReviewWorld.firstHold(world, t);
            }
            if (t % 20 == 0) ColumnSoakReviewWorld.feed(world, t, out[2]);
            if (t % 2400 == 0) for (var unit : built) IChemE.LOGGER.info("reaction_soak tick={} unit={} {}", t, unit.unit.name(), unit.status());
            helper.assertTrue(t >= length, "Soaking: tick " + t + " of " + length);
        }).thenExecute(() -> {
            for (var w : out) w.close();
            IChemE.LOGGER.info("reaction_soak done ticks={} held={} wall_s={}", ticks[0], held[0], (System.nanoTime() - wall[0]) / 1_000_000_000L);
        }).thenSucceed();
    }

    /** The spawn of a row of {@code units} on clear ground north of the test's own structure block. */
    private static BlockPos spawn(GameTestHelper helper, List<ReactionTestWorld.Unit<?>> units) {
        var level = helper.getLevel();
        var row = ReactionTestWorld.ground(units, BlockPos.ZERO);
        var corner = helper.absolutePos(new BlockPos(-row.x0() + 48, 0, -row.z1() - 22));
        for (int k = 0; k <= 16; k++) {
            var at = corner.north(k * (row.z1() - row.z0() + 9));
            level.getChunk(at.getX() >> 4, at.getZ() >> 4);
            int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
            if (CrudeUnitPlant.clear(level, at.offset(row.low()), at.offset(row.high()), ground)) return new BlockPos(at.getX(), ground, at.getZ());
        }
        throw new IllegalStateException("No clear ground north of " + corner.toShortString());
    }
}
