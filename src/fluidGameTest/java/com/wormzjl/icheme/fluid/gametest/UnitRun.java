package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.testworld.HydroUnitRig;
import com.wormzjl.icheme.testworld.LoopAbsorber;
import net.minecraft.gametest.framework.GameTestHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * One run of a unit of the reaction test world (batch 2026-12-23-test-world-hydroprocessing): it is built, set once ({@link HydroUnitRig#set}) and then watched. It
 * comes up by its own controls: nothing here touches the plant but the outages, each a supply shut or a pump switched off and on again. Logged: the tick each mark
 * of the unit is first reached at, the hottest bed, the compressors' least suction pressures and most power, the oil pumps' stops, the solves over 5 s.
 */
abstract class UnitRun<R extends HydroUnitRig> {
    /** Online ticks between two reports; the reports in a row a phase takes; the ticks a phase may take to give them; the ticks a unit has from its settings to reach its marks, 5 minutes of play. */
    static final int REPORT = 600, REPORTS = 3, SETTLING = 24000, UP = 6000;
    /** Ticks the engine may take to bind what was built, and those a network may stand held. */
    static final int BUILD_PATIENCE = 6000;
    private static final int HELD_LIMIT = 600;
    /** No bed may pass 500 °C, what the catalyst's support stands; the time over 420 °C is recorded, K. */
    private static final double BED_LIMIT = 773.15, WARM = 693.15;

    /** The one mark no product waits for: it may come as late as a phase's reports. */
    private static final String LEVELS = "levels at their sets";

    /** What is taken from the unit for {@code ticks} and given back, and the oil pump whose box must stop it meanwhile (null: none need); {@code through}: no oil pump may stop for it; {@code unheld}: no network may stand held in it. */
    record Outage(String what, int ticks, @Nullable String stops, boolean through, boolean unheld, Runnable off, Runnable on) {
        Outage(String what, int ticks, @Nullable String stops, Runnable off, Runnable on) {
            this(what, ticks, stops, false, false, off, on);
        }

        /**
         * The make-up hydrogen {@code supply} of {@code rig} off for 600 ticks. The loop keeps its gas, and the top gas falls by the make-up's flow and no more, so a unit rides through: whether its
         * controls stop the oil is theirs. What must hold is the limits, of the beds and of the unit's vessels ({@link UnitRun#limits}), and that nothing stands held.
         */
        static Outage hydrogen(HydroUnitRig rig, String supply) {
            return new Outage(supply, REPORT, null, false, true, () -> RigWatch.supply(rig, supply, false), () -> RigWatch.supply(rig, supply, true));
        }

        /** The solvent of {@code rig}'s absorber off for 600 ticks: the purifier behind it takes the hydrogen sulfide, and the oil goes on. */
        static Outage solvent(HydroUnitRig rig) {
            return new Outage(LoopAbsorber.LEAN, REPORT, null, true, false, () -> RigWatch.supply(rig, LoopAbsorber.LEAN, false), () -> RigWatch.supply(rig, LoopAbsorber.LEAN, true));
        }
    }

    final R rig;
    final RigWatch watch;
    final String unit;
    private final List<Outage> outages;
    private Map<String, BooleanSupplier> marks;
    private final Map<String, Long> reached = new LinkedHashMap<>();
    String failure;
    /** 0 on the way up and the first reports; then for each outage one phase off and one back. */
    int phase;
    private int built, good, reports;
    private long begun, next, logged, free, seen, warm;
    private boolean up;
    /** Since the phase began: the hottest thermowell, K, and where and when. */
    private double hottest;
    private String hottestAt = "";
    /** By compressor since the phase began: the least suction pressure, Pa, the most shaft power, W, the ticks its drive was limited. By oil pump: whether it ran, and its stops. */
    private final Map<String, double[]> machines = new LinkedHashMap<>();
    private final Map<String, Boolean> ran = new HashMap<>();
    private final List<String> stops = new ArrayList<>();
    /** The tick a report began. */
    long opened;

    UnitRun(String unit, R rig, List<Outage> outages) {
        this.unit = unit;
        this.rig = rig;
        this.watch = new RigWatch(rig);
        this.outages = outages;
    }

    /** The unit's readings in one line; what a report finds away from its sets; what it keeps of the plant as one begins; its own limits, each breach a {@link #failure}. */
    abstract String status();

    abstract List<String> misses(int report);

    abstract void open();

    abstract void limits();

    abstract List<String> reactors();

    /** One tick; whether the run is over. */
    boolean tick() {
        long now = rig.plant.world.onlineTick();
        watch.book();
        if (rig.setAt() < 0) {
            if (!rig.set() && ++built > BUILD_PATIENCE) failure = "still waiting for " + rig.missing();
            if (rig.setAt() < 0) return false;
            marks = rig.marks();
            begun = free = seen = now;
            begin(now);
            IChemE.LOGGER.info("unit_run {} set t={}", unit, now);
        }
        rig.tools.paced();
        watch(now);
        networks(now);
        boxes(now);
        limits();
        if (failure != null) return false;
        if (phase % 2 == 1 && now - begun >= outages.get(phase / 2).ticks()) {
            var outage = outages.get(phase / 2);
            log(now);
            if (outage.stops() != null && stops.stream().noneMatch(s -> s.startsWith(outage.stops() + " "))) failure = outage.what() + " off for " + outage.ticks() + " ticks did not stop " + outage.stops();
            if (outage.through() && !stops.isEmpty()) failure = outage.what() + " off for " + outage.ticks() + " ticks stopped the oil: " + stops;
            outage.on().run();
            IChemE.LOGGER.info("unit_run {} t={} {} back", unit, now, outage.what());
            close(now);
        }
        if (now < next) {
            if (now >= logged) {
                logged = now + 100;
                log(now);
            }
            return false;
        }
        var misses = new ArrayList<>(rig.tools.heldIslands());
        misses.addAll(misses(reports));
        IChemE.LOGGER.info("unit_run {} t={} since_set={} phase={} report={} misses={} {}", unit, now, now - rig.setAt(), phase, reports++, misses, status());
        for (var s : rig.plant.world.diagnosticSnapshots()) {
            var n = watch.work.getOrDefault(s.id(), new long[4]);
            IChemE.LOGGER.info("unit_run {} island={} nodes={} pipes={} solves={} substeps={} rejected={} advanced_without_solve={} certificate={} status={}", unit, s.id(), s.graph().reservoirs().size(), s.graph().pipes().size(), n[0], n[1], n[2], n[3],
                    s.certificate().isPresent(), s.status());
        }
        begin(now);
        if (phase % 2 == 1) return false;
        good = misses.isEmpty() ? good + 1 : 0;
        if (good == REPORTS) {
            IChemE.LOGGER.info("unit_run {} phase={} stands {} ticks after it began", unit, phase, now - begun);
            close(now);
            if (phase / 2 == outages.size()) return true;
            var outage = outages.get(phase / 2);
            phase++;
            begun = now;
            IChemE.LOGGER.info("unit_run {} t={} {} off for {} ticks", unit, now, outage.what(), outage.ticks());
            outage.off().run();
        } else if (now - begun > SETTLING) failure = "phase " + phase + " did not come to its sets: " + misses;
        return false;
    }

    /** The phase's extremes logged and begun again; an outage's return is a phase of its own. */
    private void close(long now) {
        summary(now);
        hottest = 0;
        warm = 0;
        machines.clear();
        stops.clear();
        good = 0;
        if (phase % 2 == 1) {
            phase++;
            begun = now;
            begin(now);
        }
    }

    private void begin(long now) {
        opened = now;
        next = now + REPORT;
        watch.work.clear();
        open();
    }

    void summary(long now) {
        var out = new StringBuilder(String.format(java.util.Locale.ROOT, "hottest bed %.1f C at %s, over 420 C for %d ticks", hottest - 273.15, hottestAt, warm));
        machines.forEach((tag, m) -> out.append(String.format(java.util.Locale.ROOT, "; %s suction least %.1f bar, power most %.0f kW, limited for %.0f ticks", tag, m[0] / 1e5, m[1] / 1e3, m[2])));
        IChemE.LOGGER.info("unit_run {} extremes phase={} over {} ticks: {}; oil pumps' stops {}; solves over 5 s {}", unit, phase, now - begun, out, stops, watch.slow);
        watch.slow.clear();
    }

    private void log(long now) {
        IChemE.LOGGER.info("unit_run {} t={} since_set={} phase={} {} held={}", unit, now, now - rig.setAt(), phase, status(), rig.tools.heldIslands());
    }

    private void watch(long now) {
        long passed = now - seen;
        seen = now;
        marks.forEach((what, there) -> {
            if (!reached.containsKey(what) && there.getAsBoolean()) {
                reached.put(what, now);
                IChemE.LOGGER.info("unit_run {} reached \"{}\" t={} since_set={} relieved_kg={}", unit, what, now, now - rig.setAt(), rig.relieved());
            }
        });
        var late = marks.keySet().stream().filter(what -> !reached.containsKey(what) && now - rig.setAt() > (what.equals(LEVELS) ? SETTLING : UP)).toList();
        if (!late.isEmpty()) failure = "not reached in time from the settings: " + late;
        if (!up && reached.size() == marks.size()) {
            up = true;
            IChemE.LOGGER.info("unit_run {} up since_set={} relieved_kg={}", unit, now - rig.setAt(), rig.relieved());
        }
        if (rig.relieved() > RELIEVED_MOST) failure = "a safety valve opened, on the way up or in an outage: " + rig.relieved() + " kg";
        double bed = 0;
        for (var tag : reactors()) {
            double kelvin = or(rig.hottest(tag));
            bed = Math.max(bed, kelvin);
            if (kelvin > hottest) {
                hottest = kelvin;
                hottestAt = tag + " t=" + now;
            }
            if (kelvin > BED_LIMIT) failure = tag + " reached " + (kelvin - 273.15) + " C";
        }
        if (bed > WARM) warm += passed;
        for (var tag : watch.compressors()) {
            var drive = watch.drive(tag);
            if (drive == null) continue;
            var m = machines.computeIfAbsent(tag, t -> new double[]{Double.POSITIVE_INFINITY, 0, 0});
            double p = watch.suctionPressure(tag);
            if (p < m[0]) m[0] = p;
            m[1] = Math.max(m[1], or(drive.shaftPower()));
            if (drive.status().contains("LIMITED")) m[2] += passed;
        }
        for (var tag : watch.pumps()) {
            boolean runs = rig.driven(tag) > 0;
            if (Boolean.TRUE.equals(ran.put(tag, runs)) && !runs) {
                stops.add(tag + " t=" + now);
                IChemE.LOGGER.info("unit_run {} {} stopped t={} since_set={} {}", unit, tag, now, now - rig.setAt(), status());
            }
        }
        var stuck = rig.tools.heldIslands();
        watch.keep(unit, now, stuck);
        // The first solves of an outage and of the supply's return are the hardest: the save ahead of each, for a replay of the one that takes too long.
        if (phase > 0 && now - begun <= (phase % 2 == 1 ? FIRST : RETURN) && now >= saveAt) {
            saveAt = now + 100;
            watch.save(unit, now, phase % 2 == 1 ? "the outage's start" : "the supply's return");
        }
        if (phase % 2 == 1 && !stuck.isEmpty() && outages.get(phase / 2).unheld()) failure = "a network stands held with " + outages.get(phase / 2).what() + " off: " + stuck;
        if (stuck.isEmpty()) free = now;
        else if (now - free > HELD_LIMIT) failure = "a network stands held: " + stuck;
    }

    /** The gas a unit's shut safety valves may show over the whole run, its outages too, kg: its purge takes what the heat-up gives. */
    private static final double RELIEVED_MOST = .1;
    /** The ticks of an outage, and of its supply's return, whose world is saved every 100, and when next. */
    private static final int FIRST = 500, RETURN = 1000;
    private long saveAt;

    /** Each control's status where it changed since the last look, a level loop's regulating words aside: a program the engine refuses or a reading that is lost shows here. */
    private void boxes(long now) {
        if (now < looked) return;
        looked = now + 100;
        boolean lost = false;
        for (var panel : rig.plant.world.controls().facts().panels()) {
            var word = status(panel.id());
            if (!word.equals(boxes.put(panel.id(), word))) {
                IChemE.LOGGER.info("unit_run {} box \"{}\" {} t={} since_set={}", unit, panel.settings().name(), word, now, now - rig.setAt());
                lost |= word.contains("NO SIGNAL");
            }
        }
        if (!lost) return;
        var none = new ArrayList<String>();
        for (var sensor : rig.plant.world.instruments().allSensors())
            rig.readings.forEach((name, id) -> {
                if (id.equals(sensor.instance()) && watch.lost(sensor.key().host())) none.add(name);
            });
        IChemE.LOGGER.info("unit_run {} lost readings {} t={}; networks {}", unit, none, now, networks);

    }

    private long looked;
    /** The networks that went and came lately, each with its nodes: a rebuilt network has no reading until it has solved. */
    private final List<String> networks = new ArrayList<>();
    private final Map<Long, Integer> known = new HashMap<>();

    private void networks(long now) {
        var live = new HashMap<Long, Integer>();
        for (var s : rig.plant.world.diagnosticSnapshots()) live.put(s.id(), s.graph().reservoirs().size());
        var went = new ArrayList<String>();
        known.forEach((id, n) -> {
            if (!live.containsKey(id)) went.add(id + ":" + n);
        });
        var came = new ArrayList<String>();
        live.forEach((id, n) -> {
            if (!known.containsKey(id)) came.add(id + ":" + n);
        });
        known.clear();
        known.putAll(live);
        if (went.isEmpty() && came.isEmpty()) return;
        networks.add("t=" + now + " went " + went + " came " + came);
        if (networks.size() > 4) networks.removeFirst();
    }

    private final Map<java.util.UUID, String> boxes = new HashMap<>();

    /** What a box's page shows as its status; the engine publishes it to open pages alone. */
    @SuppressWarnings("unchecked")
    private String status(java.util.UUID panel) {
        try {
            var controls = rig.plant.world.controls();
            var publication = controls.getClass().getDeclaredField("publication");
            publication.setAccessible(true);
            var shown = publication.get(controls);
            var status = shown.getClass().getDeclaredField("status");
            status.setAccessible(true);
            return ((Map<java.util.UUID, String>) status.get(shown)).getOrDefault(panel, "WAITING");
        } catch (ReflectiveOperationException e) {
            return "unknown";
        }
    }

    static double or(double value) {
        return Double.isFinite(value) ? value : 0;
    }

    /** Runs what {@code made} gives to its end as {@code helper}'s test, and leaves it standing: a review world. */
    static void run(GameTestHelper helper, Supplier<UnitRun<?>> made) {
        run(helper, made, false);
    }

    /** {@link #run}, the plant removed at the end, before the test's result: a gate's, whose world the next test uses. */
    static void runAndRemove(GameTestHelper helper, Supplier<UnitRun<?>> made) {
        run(helper, made, true);
    }

    private static void run(GameTestHelper helper, Supplier<UnitRun<?>> made, boolean removes) {
        String[] failure = {null};
        boolean[] done = {false};
        UnitRun<?>[] run = {null};
        try {
            run[0] = made.get();
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("unit_run build failed", e);
        }
        helper.startSequence().thenWaitUntil(() -> {
            if (failure[0] == null && !done[0]) try {
                done[0] = run[0].tick();
                failure[0] = run[0].failure;
            } catch (RuntimeException e) {
                failure[0] = e.toString();
                IChemE.LOGGER.error("unit_run step failed", e);
            }
            helper.assertTrue(failure[0] != null || done[0], "Waiting for the plant");
        }).thenExecute(() -> {
            var r = run[0];
            if (r != null) {
                if (failure[0] != null && r.rig.setAt() >= 0) {
                    r.log(r.rig.plant.world.onlineTick());
                    r.summary(r.rig.plant.world.onlineTick());
                    r.watch.save(r.unit, r.rig.plant.world.onlineTick(), failure[0]);
                }
                IChemE.LOGGER.info("unit_run {} over phase={} reports={} reached={} failure={}", r.unit, r.phase, r.reports, r.reached, failure[0]);
                r.watch.costs().forEach(line -> IChemE.LOGGER.info("unit_run {} cost {}", r.unit, line));
                r.rig.plant.world.observe(null);
                if (removes) r.rig.plant.remove();
                else r.rig.plant.release();
            }
        }).thenWaitUntil(() -> helper.assertTrue(!removes || run[0] == null || run[0].rig.plant.removed(), "Waiting for the plant to leave")).thenExecute(() -> {
            if (removes && run[0] != null) run[0].rig.plant.release();
            helper.assertTrue(failure[0] == null, failure[0]);
        }).thenSucceed();
    }

    /** The unit's heaters, reactors, columns and compressors by tag in the log, each with the middle of its box: {@code tools/world-from-above} writes them on its picture. */
    static void pieces(HydroUnitRig rig) {
        var units = new java.util.LinkedHashMap<>(rig.units);
        if (rig.plant.column != null) units.put("COLUMN", rig.plant.column);
        units.forEach((tag, vessel) -> {
            if (!switch (vessel.shape().kind()) { case COLUMN, VERTICAL_HEATER, CABIN_HEATER, TRICKLE_BED_REACTOR, COMPRESSOR, ADSORBER -> true; default -> false; }) return;
            var cells = new java.util.ArrayList<>(com.wormzjl.icheme.science.equipment.ShapeRasterizer.layout(vessel.shape()).shell());
            var x = cells.stream().mapToInt(c -> c.x()).summaryStatistics();
            var z = cells.stream().mapToInt(c -> c.z()).summaryStatistics();
            IChemE.LOGGER.info("world_piece {} {} {}", tag, vessel.origin().getX() + (x.getMin() + x.getMax() + 1) / 2, vessel.origin().getZ() + (z.getMin() + z.getMax() + 1) / 2);
        });
    }

    /** The unit {@code made} built and joined, its controls cabled, nothing set. */
    static void joins(GameTestHelper helper, Supplier<HydroUnitRig> made) {
        String[] failure = {null};
        HydroUnitRig[] rig = {null};
        int[] ticks = {0};
        try {
            rig[0] = made.get();
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("unit_run build failed", e);
        }
        helper.startSequence().thenWaitUntil(() -> {
            if (failure[0] == null) try {
                if (rig[0].ready()) return;
                if (++ticks[0] > BUILD_PATIENCE) failure[0] = "still waiting for " + rig[0].missing();
            } catch (RuntimeException e) {
                failure[0] = e.toString();
                IChemE.LOGGER.error("unit_run step failed", e);
            }
            helper.assertTrue(failure[0] != null, "Waiting for the plant");
        }).thenExecute(() -> {
            if (failure[0] == null) failure[0] = rig[0].unjoined();
            if (rig[0] != null) {
                pieces(rig[0]);
                IChemE.LOGGER.info("unit_run joined ticks={} units={} lines={} valves={} pipes={} box={} failure={}", ticks[0], rig[0].units.size(), rig[0].lines.size(), rig[0].valves.size(), rig[0].plant.devices.size(), RigWatch.footprint(rig[0]), failure[0]);
                rig[0].plant.release();
            }
            helper.assertTrue(failure[0] == null, failure[0]);
        }).thenSucceed();
    }
}
