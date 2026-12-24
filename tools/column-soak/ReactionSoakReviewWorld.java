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
 * set as the world does, left to come up by themselves until each has reached its marks, then run for {@code ticks}. Every 100 ticks {@code soak-islands.csv} and {@code soak-devices.csv}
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
    /** Online ticks a unit may take to its marks before the soak goes on without them. */
    private static final int COMES_UP = 12000;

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
        // Settings that stop are logged by the world, a mark not reached here; the soak goes on with what runs.
        int[] ticks = {0};
        var set = new java.util.HashMap<Built<?>, Boolean>();
        var left = new java.util.HashMap<Built<?>, java.util.Map<String, java.util.function.BooleanSupplier>>();
        ReactionTestWorld.set(built, true, set::put);
        var world = built.getFirst().rig.plant.world;
        var out = new PrintWriter[3];
        long[] wall = {0};
        boolean[] held = {false}, stopped = {false};
        var cost = new Cost();
        var beats = new Beats();
        helper.startSequence().thenWaitUntil(() -> {
            // A hold in a start is captured as it happens.
            if (!stopped[0]) stopped[0] = ColumnSoakReviewWorld.firstHold(world, (int) world.onlineTick());
            long at = world.onlineTick();
            built.getFirst().rig.tools.paced();
            boolean up = set.size() == built.size();
            for (var unit : built) if (Boolean.TRUE.equals(set.get(unit))) {
                var marks = left.computeIfAbsent(unit, u -> new java.util.LinkedHashMap<>(u.rig.marks()));
                marks.entrySet().removeIf(mark -> {
                    if (!mark.getValue().getAsBoolean()) return false;
                    IChemE.LOGGER.info("reaction_soak start unit={} reached \"{}\" since_set={}", unit.unit.name(), mark.getKey(), at - unit.rig.setAt());
                    return true;
                });
                if (at - unit.rig.setAt() > COMES_UP && !marks.isEmpty()) {
                    IChemE.LOGGER.warn("reaction_soak start unit={} has not reached {}", unit.unit.name(), marks.keySet());
                    marks.clear();
                }
                up &= marks.isEmpty();
            }
            helper.assertTrue(up, "Waiting for the units to come up");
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
            // The chunks the settings let go are held again: every unit runs through the soak.
            for (var r : world.registrations().values()) helper.getLevel().setChunkForced(r.device().position().x() >> 4, r.device().position().z() >> 4, true);
            world.observe(cost::count);
            beats.listen(world);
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
            cost.write(world);
            beats.write();
            IChemE.LOGGER.info("reaction_soak done ticks={} held={} wall_s={}", ticks[0], held[0], (System.nanoTime() - wall[0]) / 1_000_000_000L);
        }).thenSucceed();
    }

    /**
     * How long the server thread is in the tick's listeners, the mod's engine among them, by the tick's place in the units' cycle of
     * 100: {@code soak-beat.csv}. The soak's own readings and its waits run elsewhere in the tick.
     */
    private static final class Beats {
        private final List<List<Long>> places = new ArrayList<>();
        private final java.util.function.Consumer<net.neoforged.neoforge.event.tick.ServerTickEvent.Post> first, last;
        private long began;

        Beats() {
            for (int i = 0; i < 100; i++) places.add(new ArrayList<>());
            first = e -> began = System.nanoTime();
            last = e -> places.get((int) (world.onlineTick() % 100)).add(System.nanoTime() - began);
        }

        private com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority world;

        void listen(com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority world) {
            this.world = world;
            var type = net.neoforged.neoforge.event.tick.ServerTickEvent.Post.class;
            var bus = net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
            bus.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, false, type, first);
            bus.addListener(net.neoforged.bus.api.EventPriority.LOWEST, false, type, last);
        }

        void write() {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(first);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(last);
            try (var out = new PrintWriter(Files.newBufferedWriter(Path.of("soak-beat.csv")))) {
                out.println("place,ticks,median_ms,most_ms");
                for (int i = 0; i < 100; i++) {
                    var n = places.get(i).stream().sorted().toList();
                    if (!n.isEmpty()) out.printf(java.util.Locale.ROOT, "%d,%d,%.3f,%.3f%n", i, n.size(), n.get(n.size() / 2) / 1e6, n.getLast() / 1e6);
                }
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /** What each network's solves cost over the soak: {@code soak-cost.csv}, the dearest first. */
    private static final class Cost {
        /** Per network: solves, replays, steps, refused steps, the workers' processor time, ns. */
        final java.util.Map<Long, long[]> sums = new java.util.HashMap<>();
        final java.util.Map<Long, Long> counted = new java.util.HashMap<>();

        void count(List<com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Snapshot> snapshots, java.util.Map<Long, com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Metrics> metrics) {
            for (var s : snapshots) {
                var m = metrics.get(s.id());
                if (m == null || java.util.Objects.equals(counted.put(s.id(), m.sequence()), m.sequence())) continue;
                var n = sums.computeIfAbsent(s.id(), id -> new long[5]);
                if (m.advance() != com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Advance.SOLVED) {
                    n[1]++;
                    continue;
                }
                n[0]++;
                n[4] += m.workerCpuNanos();
                if (m.accepted()) s.lastResult().ifPresent(r -> {
                    n[2] += r.acceptedSubsteps();
                    n[3] += r.rejectedSubsteps();
                });
            }
        }

        void write(com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority world) {
            var graphs = new java.util.HashMap<Long, com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Snapshot>();
            for (var s : world.diagnosticSnapshots()) graphs.put(s.id(), s);
            try (var out = new PrintWriter(Files.newBufferedWriter(Path.of("soak-cost.csv")))) {
                out.println("island,nodes,pipes,solves,replays,steps,refused,cpu_ms,units");
                sums.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue()[4], a.getValue()[4])).forEach(e -> {
                    var s = graphs.get(e.getKey());
                    var n = e.getValue();
                    var units = new java.util.TreeSet<String>();
                    if (s != null) for (var node : s.graph().reservoirs()) {
                        long owner = com.wormzjl.icheme.runtime.fluid.UnitPorts.owner(node.id());
                        var record = world.registrations().get(owner != 0 ? owner : node.id());
                        if (record != null && (owner != 0 || !node.junction())) units.add(record.device().kind() + " " + (owner != 0 ? owner : node.id()));
                    }
                    out.printf(java.util.Locale.ROOT, "%d,%d,%d,%d,%d,%d,%d,%d,\"%s\"%n", e.getKey(), s == null ? 0 : s.graph().reservoirs().size(), s == null ? 0 : s.graph().pipes().size(), n[0], n[1], n[2], n[3],
                            n[4] / 1_000_000, String.join(" ", units));
                });
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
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
