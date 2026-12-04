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
 * Probe (test world desalter check, 2026-12-04): builds and starts the column test world's plant as {@link ColumnTestWorldReviewWorld}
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
