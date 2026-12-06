package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.testworld.ColumnTestWorld;
import com.wormzjl.icheme.testworld.ControlYard;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Probe (test world desalter check, 2026-12-04): builds and starts the column test world's plant as {@code tools/column-soak/ColumnTestWorldReviewWorld} does
 * does, then logs every 200 online ticks the charge and wash pumps (operating point, drive, what their pages read), the islands
 * of the key devices, and every island that enters or leaves a hold (its size and substeps). The control yard stands beside
 * it, as the preset builds it, so the pumps' drives regulate with the yard's data cable on their sockets. Runs only when named:
 * {@code ./gradlew runReviewWorldServer -PreviewBatch=review-desalter-probe}. Leaves {@code src} before a merge.
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class DesalterProbeGameTests {
    private DesalterProbeGameTests() {}

    static final String BATCH = "review-desalter-probe";

    @GameTest(template = "empty", timeoutTicks = 20000, batch = BATCH)
    public static void probeTheTestWorldsDesalter(GameTestHelper helper) {
        AssemblyGameTests.clearStartControls(helper);
        if (!ReviewBatch.named(BATCH)) {
            helper.succeed();
            return;
        }
        var options = CrudeUnitPlant.review(MaterialRuntime.active());
        var base = ColumnOperationReviewWorld.rig(helper, options).plant.base;
        var rig = ColumnTestWorld.build(helper.getLevel(), base);
        boolean[] ended = {false, false};
        var start = new ColumnTestWorld.Start(rig, ok -> {
            ended[0] = true;
            ended[1] = ok;
        }, true);
        ColumnTestWorld.begin(start);
        // The control yard as the preset builds it: its station's cable joins every plant data socket, the pumps' and motors' too.
        var spawn = ColumnTestWorld.spawnPosition(rig.plant);
        helper.assertTrue(ControlYard.build(helper.getLevel(), rig, spawn, spawn.offset(2, 0, 2)) != null, "The yard was not built (see the log)");
        long[] next = {0}, deadline = {Long.MAX_VALUE};
        int[] reports = {0};
        var held = new HashMap<Long, String>();
        helper.onEachTick(() -> {
            long now = rig.plant.world.onlineTick();
            holds(rig, held, now);
            if (now >= next[0] && rig.washPump != null) {
                next[0] = now + 200;
                pump(rig, "charge_pump", rig.chargePump, now);
                pump(rig, "wash_pump", rig.washPump, now);
                islands(rig, now);
                if (ended[0]) rig.report(++reports[0]);
            }
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(ended[0], "Waiting for the column test world's start: " + start.state()))
                .thenExecute(() -> deadline[0] = rig.plant.world.onlineTick() + 2000)
                .thenWaitUntil(() -> {
                    rig.paced();
                    helper.assertTrue(rig.plant.world.onlineTick() >= deadline[0], "Waiting for the probe's end");
                })
                .thenExecute(() -> {
                    ControlYard.stop();
                    rig.plant.release();
                })
                .thenSucceed();
    }

    static final String FEED_STOP_BATCH = "review-feed-stop-probe";

    /**
     * Probe (feed-stop batch 2026-12-04): the test world's start as a game runs it, unpaced and held to 20 ticks a second of
     * wall time, with the control yard beside it; then {@code ticks} more ticks (default 4 000). Every 20 ticks: the column's
     * phase, conditions, cycle and solve state ({@code FluidWorldAuthority#columnProbe}) and its feed valve; every change of an
     * island's status word; every held publication with its slice and its worker's timings. Settings in
     * {@code feed-stop-probe.properties} in the game directory: {@code ticks}, {@code paced} (default false). The wall budget is
     * the config's {@code fluid.wallBudgetMilliseconds}. Runs only when named. Leaves {@code src} before a merge.
     */
    @GameTest(template = "empty", timeoutTicks = 40000, batch = FEED_STOP_BATCH)
    public static void probeTheFeedStopAtAGamesPace(GameTestHelper helper) {
        AssemblyGameTests.clearStartControls(helper);
        if (!ReviewBatch.named(FEED_STOP_BATCH)) {
            helper.succeed();
            return;
        }
        var settings = new java.util.Properties();
        try (var in = java.nio.file.Files.newBufferedReader(java.nio.file.Path.of("feed-stop-probe.properties"))) {
            settings.load(in);
        } catch (java.io.IOException none) {
            // defaults
        }
        long after = Long.parseLong(settings.getProperty("ticks", "4000"));
        boolean paced = Boolean.parseBoolean(settings.getProperty("paced", "false"));
        var options = CrudeUnitPlant.review(MaterialRuntime.active());
        var base = ColumnOperationReviewWorld.rig(helper, options).plant.base;
        var rig = ColumnTestWorld.build(helper.getLevel(), base);
        var world = rig.plant.world;
        boolean[] ended = {false, false};
        var start = new ColumnTestWorld.Start(rig, ok -> {
            ended[0] = true;
            ended[1] = ok;
        }, paced);
        ColumnTestWorld.begin(start);
        var spawn = ColumnTestWorld.spawnPosition(rig.plant);
        helper.assertTrue(ControlYard.build(helper.getLevel(), rig, spawn, spawn.offset(2, 0, 2)) != null, "The yard was not built (see the log)");
        IChemE.LOGGER.info("feed_stop_probe begin paced={} after={}", paced, after);
        world.observe((changed, timings) -> {
            for (var island : changed) {
                var m = timings.get(island.id());
                if (!island.status().startsWith("HELD")) {
                    // A costly or short accepted slice: its timings and substeps.
                    if (m == null || m.workerNanos() < 1_000_000_000L && m.endTick() - m.startTick() > 2) continue;
                    var res = island.lastResult().orElse(null);
                    IChemE.LOGGER.info("feed_stop_probe t={} solved island={} slice={}..{} worker_ms={} cpu_ms={} accepted={} rejected={} status=\"{}\"", world.onlineTick(), island.id(),
                            m.startTick(), m.endTick(), m.workerNanos() / 1_000_000L, m.workerCpuNanos() / 1_000_000L, res == null ? "-" : res.acceptedSubsteps(),
                            res == null ? "-" : res.rejectedSubsteps(), island.status().length() > 80 ? island.status().substring(0, 80) : island.status());
                    continue;
                }
                var kinds = new TreeMap<String, Integer>();
                for (var r : island.graph().reservoirs()) {
                    var reg = world.registrations().get(r.id());
                    kinds.merge(reg == null ? r.kind().name() : reg.device().kind().name(), 1, Integer::sum);
                }
                IChemE.LOGGER.info("feed_stop_probe t={} held island={} status=\"{}\" slice={}..{} worker_ms={} cpu_ms={} dispatch_to_publication_ms={} reservoirs={} kinds={} clock={}",
                        world.onlineTick(), island.id(), island.status(), m == null ? -1 : m.startTick(), m == null ? -1 : m.endTick(),
                        m == null ? -1 : m.workerNanos() / 1_000_000L, m == null ? -1 : m.workerCpuNanos() / 1_000_000L, m == null ? -1 : m.dispatchToPublicationNanos() / 1_000_000L,
                        island.graph().reservoirs().size(), kinds, island.clock());
            }
        });
        long[] wall = {0}, ticks = {0}, deadline = {Long.MAX_VALUE}, next = {0};
        var words = new HashMap<Long, String>();
        helper.onEachTick(() -> {
            if (!paced) {
                // 50 ms a tick of wall time, as a game runs: sleep to the tick's due time.
                if (wall[0] == 0) wall[0] = System.nanoTime();
                long due = wall[0] + ++ticks[0] * 50_000_000L, now = System.nanoTime();
                if (due > now) try {
                    Thread.sleep((due - now) / 1_000_000L, (int) ((due - now) % 1_000_000L));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            long now = world.onlineTick();
            for (var island : world.diagnosticSnapshots()) {
                String status = island.status(), word = status.split("[:;/]", 2)[0].trim();
                if (word.equals(words.put(island.id(), word))) continue;
                IChemE.LOGGER.info("feed_stop_probe t={} island={} word={} status=\"{}\" committed={} reservoirs={} pipes={} carried={}", now, island.id(), word,
                        status.length() > 160 ? status.substring(0, 160) : status, island.clock().committedTick(), island.graph().reservoirs().size(),
                        island.graph().pipes().size(), island.lastResult().isPresent());
            }
            if (now < next[0]) return;
            next[0] = now + 20;
            var unit = world.column(rig.plant.position(rig.plant.column.origin()));
            if (unit == null) return;
            var view = world.columnView(rig.plant.position(rig.plant.column.origin()));
            long valve = world.columnFeedValve(unit.id());
            var feed = unit.station(com.wormzjl.icheme.science.plant.column.Port.FEED, 0);
            IChemE.LOGGER.info("feed_stop_probe t={} step={} phase={} conditions={} feed_valve=\"{}\" feed_kg_s={} feed_account_mol={} {}", now, start.state(),
                    view == null ? "-" : view.phase(), view == null ? "-" : view.conditions().stream().map(c -> c.condition().name()).toList(),
                    valve == 0 ? "-" : world.view(valve).status(), valve == 0 ? "-" : f(world.view(valve).massFlow()),
                    feed == null ? "-" : f(feed.account().total()), world.columnProbe(unit.id()));
            if (view != null && !view.conditions().isEmpty() && now % 200 == 0)
                IChemE.LOGGER.info("feed_stop_probe t={} engine=\"{}\"", now, view.engine());
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(ended[0], "Waiting for the column test world's start: " + start.state()))
                .thenExecute(() -> {
                    deadline[0] = world.onlineTick() + after;
                    IChemE.LOGGER.info("feed_stop_probe start_ended t={} ok={}", world.onlineTick(), ended[1]);
                })
                .thenWaitUntil(() -> helper.assertTrue(world.onlineTick() >= deadline[0], "Waiting for the probe's end"))
                .thenExecute(() -> {
                    world.observe(null);
                    ControlYard.stop();
                    rig.plant.release();
                })
                .thenSucceed();
    }

    /** {@code vessel}'s operating point, its drive, and what its page's set point group reads. */
    private static void pump(CrudeUnitPlant.Rig rig, String what, com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel vessel, long now) {
        var world = rig.plant.world;
        long id = rig.fluidId(vessel);
        var view = world.view(id);
        var state = view.state();
        double density = state != null && state.volume() > 0 ? state.mass() / state.volume() : Double.NaN;
        var driver = world.shafts().driverOf(id);
        var train = driver == null ? null : world.shafts().view(driver.id());
        var unit = world.shafts().unitOfDevice(id);
        var controls = com.wormzjl.icheme.network.FluidNetwork.Controls.from(world.registrations().get(id));
        var control = world.registrations().get(id).device().control();
        IChemE.LOGGER.info("desalter_probe t={} {} status=\"{}\" kg_s={} m3_h={} suction_kPa={} rise_kPa={} driver_rpm={} design_rpm={} mode={} set_point={} train=\"{}\" power_kW={}"
                        + " page_suction_flow_m3_h={} page_discharge_target_kPa={} control={}",
                now, what, view.status(), f(view.massFlow()), f(3600 * view.massFlow() / density), state == null ? "-" : f(state.pressure() / 1000),
                view.devicePressureChange() == null ? "-" : f(view.devicePressureChange() / 1000), train == null ? "-" : f(train.driverSpeed()),
                unit == null ? "-" : f(unit.designSpeed()), driver == null ? "-" : driver.settings().mode(), driver == null ? "-" : f(driver.settings().setPoint()),
                train == null ? "-" : train.status(), train == null ? "-" : f(train.shaftPower() / 1000), f(3600 * controls.volumeFlow()), f(controls.pressure() / 1000),
                control.getClass().getSimpleName());
    }

    /** The island of each key device: its id, status and size. */
    private static void islands(CrudeUnitPlant.Rig rig, long now) {
        var world = rig.plant.world;
        var keys = new java.util.LinkedHashMap<String, Long>();
        keys.put("charge_pump", rig.fluidId(rig.chargePump));
        keys.put("wash_pump", rig.fluidId(rig.washPump));
        keys.put("startup_heater", rig.fluidId(rig.startupHeater));
        keys.put("heater", rig.fluidId(rig.heater));
        for (var key : keys.entrySet()) {
            var island = world.islandShape(key.getValue());
            if (island == null) {
                IChemE.LOGGER.info("desalter_probe t={} island of={} none", now, key.getKey());
                continue;
            }
            IChemE.LOGGER.info("desalter_probe t={} island of={} id={} status=\"{}\" reservoirs={} pipes={}", now, key.getKey(), island.id(), island.status(),
                    island.graph().reservoirs().size(), island.graph().pipes().size());
        }
    }

    /** Every island that enters or leaves a hold: its size, its kinds of device and its last result's substeps. */
    private static void holds(CrudeUnitPlant.Rig rig, Map<Long, String> held, long now) {
        var world = rig.plant.world;
        for (var island : world.diagnosticSnapshots()) {
            boolean holding = island.status().startsWith("HELD");
            String before = held.get(island.id());
            if (holding == (before != null) && (!holding || before.equals(island.status()))) continue;
            if (holding) held.put(island.id(), island.status());
            else held.remove(island.id());
            var kinds = new TreeMap<String, Integer>();
            for (var r : island.graph().reservoirs()) {
                var reg = world.registrations().get(r.id());
                kinds.merge(reg == null ? r.kind().name() : reg.device().kind().name(), 1, Integer::sum);
            }
            var result = island.lastResult().orElse(null);
            IChemE.LOGGER.info("desalter_probe t={} hold island={} {} status=\"{}\" reservoirs={} pipes={} kinds={} accepted={} rejected={} committed={}", now, island.id(),
                    holding ? "enters" : "leaves", island.status(), island.graph().reservoirs().size(), island.graph().pipes().size(), kinds,
                    result == null ? "-" : result.acceptedSubsteps(), result == null ? "-" : result.rejectedSubsteps(), island.clock());
        }
    }

    private static String f(double v) {
        return Double.isFinite(v) ? String.format(Locale.ROOT, "%.2f", v) : "-";
    }
}
