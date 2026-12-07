package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.control.ControlService;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.testworld.ControlExamples;
import com.wormzjl.icheme.testworld.ControlYard;
import com.wormzjl.icheme.world.level.block.AlarmBeaconBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;


/**
 * The control yard's examples, one a test (batch 2026-12-01-control-system, brief 21, step 5): each example built alone as the
 * yard builds it, its job stepped once a tick until its facts are written, then its behaviour in the engine's published views:
 * the steady state within 2 % (1 level hold, 2 pressure hold, 4 ratio, 5 cascade), the events (3 the cutoff and its beacon at
 * the high level; 6 the guard taking the hot valve at 20 %; 7 the changeover to filter B once the hand valve shuts branch A)
 * and one swing of 8. Every socket the example cables is bound and joined. Each test removes what it placed and lets its
 * chunks go on every exit: a pass, a setup fault, or {@link #TEARDOWN} ticks before its timeout. Each runs minutes of game time, so the examples are review tests, run
 * only when named: {@code ./gradlew runReviewWorldServer -PreviewBatch=control-example-4,control-example-5} ({@link ReviewBatch}).
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class ControlExamplesGameTests {
    private ControlExamplesGameTests() {}

    static final int TIMEOUT = 36000;
    /**
     * Null where the data cables {@code YardKit} laid inside {@code plant} hold together: each meets the cable across every
     * joined face, each socket it holds binds it, and where {@code wantCarried} at least one face between two cables has an
     * off-centre point (a socket's offset carried along its chain); else what fails.
     */
    static String cabling(FluidWorldAuthority world, com.wormzjl.icheme.testworld.PlantBuilder plant, boolean wantCarried) {
        var facts = world.controls().facts();
        var cables = new java.util.HashMap<BlockPos, com.wormzjl.icheme.runtime.control.DataBus.Cable>();
        for (var c : facts.cables())
            if (c.site().lane() == 0 && c.geometry().medium() == com.wormzjl.icheme.science.equipment.CableMedium.DATA
                    && plant.inside(c.site().cell())) cables.put(c.site().cell(), c);
        int carried = 0;
        for (var c : cables.values()) {
            var cell = c.site().cell();
            for (var face : net.minecraft.core.Direction.values()) {
                if ((c.geometry().joints() & 1 << face.ordinal()) == 0) continue;
                var id = c.endpoints().get(face);
                if (id != null) {
                    if (!com.wormzjl.icheme.runtime.control.CableConnections.binds(c, facts.ports().get(id)))
                        return "the cable at " + cell.toShortString() + " does not bind its " + face + " socket";
                    // A two-joint socket cell that turns, with an offset across the turn's plane, carries it unless the next
                    // cell ends the chain (a junction, a kept cable, a second socket): logged, so a run shows where it stayed.
                    var p = facts.ports().get(id);
                    int others = c.geometry().joints() & ~(1 << face.ordinal());
                    if (Integer.bitCount(others) == 1 && others != 1 << (face.ordinal() ^ 1)) {
                        var leave = net.minecraft.core.Direction.from3DDataValue(Integer.numberOfTrailingZeros(others));
                        int across = 3 - face.getAxis().ordinal() - leave.getAxis().ordinal();
                        int a = (face.getAxis().ordinal() + 1) % 3 == across ? p.u() : p.v();
                        var next = cables.get(cell.relative(leave));
                        if (a != 0 && (c.geometry().offsets() >> 10 * leave.ordinal() & 1023) == 0)
                            IChemE.LOGGER.info("control_example socket at {} ({} u {} v {}) turns {} centred: the next cell has {} joints, {} sockets",
                                    cell.toShortString(), face, p.u(), p.v(), leave,
                                    next == null ? "no cable," : Integer.bitCount(next.geometry().joints()), next == null ? 0 : next.endpoints().size());
                    }
                    continue;
                }
                var other = cables.get(cell.relative(face));
                if (other == null) continue;
                if (!com.wormzjl.icheme.runtime.control.CableConnections.meets(c, face, other))
                    return "the cables at " + cell.toShortString() + " and " + other.site().cell().toShortString() + " do not meet";
                if ((c.geometry().offsets() >> 10 * face.ordinal() & 1023) != 0) carried++;
            }
        }
        IChemE.LOGGER.info("control_example cabling cables={} off-centre faces={}", cables.size(), carried);
        return cables.isEmpty() ? "none laid" : wantCarried && carried == 0 ? "no face between two cables is off-centre" : null;
    }

    /** Ticks before the timeout at which a test still running removes its rig, so a timed-out test leaves nothing placed or forced. */
    static final int TEARDOWN = 40;
    static final long CADENCE = ControlService.CADENCE;
    /** A hold's cells before its first scan. */
    static final double[] NONE = {Double.NaN, Double.NaN, Double.NaN};

    /** A run: the example's job, the test's phase and the online tick its condition has held since. */
    private static final class Run {
        final GameTestHelper helper;
        final ControlExamples.Rig rig;
        final FluidWorldAuthority world;
        int phase;
        long since = -1;
        private boolean finished;
        /** The last condition a wait checked, for the timeout's message. */
        private String last = "nothing checked yet";

        final ControlYard.Example example;

        Run(GameTestHelper helper, ControlYard.Example example) {
            this.helper = helper;
            this.example = example;
            rig = ControlExamples.start(helper.getLevel(), example, helper.absolutePos(new BlockPos(2, 2, 2)));
            world = rig.plant.world;
            rig.plant.hold();
            // Near the timeout: the rig removed, then the test failed with the last condition (no wait reads a removed rig).
            helper.onEachTick(() -> {
                if (finished || helper.getTick() < TIMEOUT - TEARDOWN) return;
                finish();
                throw new GameTestAssertException("timed out at tick " + helper.getTick() + ", the rig removed; last: " + last);
            });
        }

        /**
         * The job stepped until its facts are written, then every socket it cables bound and joined; a fault ends the test with
         * the rig removed.
         */
        void ready() {
            if (rig.ready()) return;
            try {
                rig.step();
            } catch (RuntimeException e) {
                IChemE.LOGGER.error("control_example setup failed", e);
                throw fault("example setup: " + e.getMessage());
            }
            check(rig.ready(), "Waiting for the example's facts");
            if (rig.socketsJoined != rig.socketsWanted)
                throw fault("sockets: " + rig.socketsWanted + " to cable, " + rig.socketsBound + " bound, " + rig.socketsJoined + " joined");
            // Example 6's valve socket (12 steps up on an east face) turns north into a plain cell: its offset is carried there.
            var cabling = cabling(world, rig.plant, example == ControlYard.Example.OVERRIDE);
            if (cabling != null) throw fault("data cables: " + cabling);
        }

        /**
         * A setup fault: the rig removed and the test failed with {@code message} on the next tick. A wait swallows its own
         * assertion and retries (vanilla {@code GameTestSequence.tickAndContinue}), so the fault goes through a timed task,
         * whose exception fails the test ({@code GameTestInfo.tickInternal}).
         */
        private GameTestAssertException fault(String message) {
            finish();
            var error = new GameTestAssertException(message);
            helper.runAtTickTime(helper.getTick() + 1, () -> {
                throw error;
            });
            return error;
        }

        /** Passes once {@code holds} has held for two cadences. */
        void hold(boolean holds, String what) {
            if (!holds) {
                since = -1;
                check(false, what);
            }
            if (since < 0) since = world.onlineTick();
            check(world.onlineTick() - since >= 2 * CADENCE, "Holding: " + what);
        }

        /** {@code holds} asserted, its message kept, with the box's status, as the last condition checked. */
        void check(boolean holds, String what) {
            last = what + " · box " + status();
            helper.assertTrue(holds, what);
        }

        /** No read after the teardown removed the rig (a wait still ticks in the teardown's tick). */
        void alive() {
            if (finished) throw new GameTestAssertException("the rig was removed; last: " + last);
        }

        /**
         * The box's last status line, for a message: read from the service's own map, as the column soak's harness reads it
         * (a diagnostic only; nothing in the engine is changed).
         */
        String status() {
            var box = rig.boxId();
            if (box == null) return "none";
            try {
                var f = world.controls().getClass().getDeclaredField("statuses");
                f.setAccessible(true);
                return String.valueOf(((java.util.Map<?, ?>) f.get(world.controls())).get(box));
            } catch (ReflectiveOperationException e) {
                return "unread (" + e.getClass().getSimpleName() + ")";
            }
        }

        double level(String vessel) {
            alive();
            var view = world.view(rig.vessel(vessel));
            return view.tank() == null || view.state() == null ? Double.NaN : 100 * view.tank().level(view.state()) / view.tank().levelHeight();
        }

        double pressure(String vessel) {
            alive();
            var view = world.view(rig.vessel(vessel));
            return view.state() == null ? Double.NaN : view.state().pressure();
        }

        double flow(String valve) {
            alive();
            var r = world.instrumentPipeReading(rig.valve(valve));
            return r == null ? Double.NaN : r.massFlow();
        }

        double valveTemperature(String valve) {
            alive();
            var r = world.instrumentPipeReading(rig.valve(valve));
            return r == null ? Double.NaN : r.temperature();
        }

        double temperature(String probe) {
            alive();
            var r = world.instrumentPipeReading(rig.pipe(probe));
            return r == null ? Double.NaN : r.temperature();
        }

        /** The online tick of the last trace row; -1 before the first. */
        private long traced = -1;

        /**
         * One row a cadence of {@code columns} logged as {@code control_trace ex=<example> tick=<online tick>,<values>} (its
         * header once, first), for the owner's reading of a hold that does not settle. A diagnostic only.
         */
        void trace(String example, String columns, java.util.function.Supplier<double[]> values) {
            if (finished || !rig.ready()) return;
            long now = world.onlineTick();
            if (traced >= 0 && now - traced < CADENCE) return;
            if (traced < 0) IChemE.LOGGER.info("control_trace ex={} header=tick,{},status", example, columns);
            traced = now;
            var row = new StringBuilder();
            for (double v : values.get()) row.append(',').append(v);
            IChemE.LOGGER.info("control_trace ex={} row={}{},{}", example, now, row, String.valueOf(status()).replace(',', ';'));
        }

        /** The box's saved program cells by block id (a hold's: last output, the output before, the reading before). */
        java.util.Map<String, double[]> cells() {
            var box = rig.boxId();
            return box == null ? java.util.Map.of() : world.controls().facts().cells(box);
        }

        /**
         * The mass flow, kg/s, the box's plan in force sets for the valve {@code name} ({@code ControlPlans}' valve plans, read
         * by reflection as {@link #status} reads the statuses); NaN where none is in force.
         */
        double plan(String name) {
            try {
                var f = world.controls().getClass().getDeclaredField("plans");
                f.setAccessible(true);
                var plans = f.get(world.controls());
                var g = plans.getClass().getDeclaredField("valvePlans");
                g.setAccessible(true);
                var law = ((java.util.Map<?, ?>) g.get(plans)).get(rig.valve(name));
                return law instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve v ? v.massTarget() : Double.NaN;
            } catch (ReflectiveOperationException e) {
                return Double.NaN;
            }
        }

        /** Example 7's state for a message: the supply flow, P1 - P2 and each shutoff open (1) or shut (0). */
        String changeover() {
            var p1 = world.instrumentPipeReading(rig.pipe("P1"));
            var p2 = world.instrumentPipeReading(rig.pipe("P2"));
            double dp = p1 == null || p2 == null ? Double.NaN : p1.pressure() - p2.pressure();
            return "supply " + flow("supply") + " kg/s, P1 - P2 " + dp + " Pa, A in/out " + (open("A in") ? 1 : 0) + (open("A out") ? 1 : 0)
                    + ", B in/out " + (open("B in") ? 1 : 0) + (open("B out") ? 1 : 0);
        }

        /**
         * Whether the valve {@code name} passes flow (over 0.02 kg/s in the engine's last solve): a box's switch is a plan the
         * engine applies to its solve ({@code ControlPlans}), not an edit of the valve's registration, so the flow is what shows it.
         */
        boolean open(String name) {
            return Math.abs(flow(name)) > .02;
        }

        /** The rig removed and its chunks let go, once. */
        void finish() {
            if (finished) return;
            finished = true;
            try {
                rig.plant.remove();
            } finally {
                rig.plant.release();
            }
        }
    }

    /** Whether example {@code number}'s batch is left out of this run (not named): the test then succeeds at once and places nothing. */
    static boolean skipped(GameTestHelper helper, int number) {
        if (ReviewBatch.named("control-example-" + number)) return false;
        helper.succeed();
        return true;
    }

    static boolean near(double value, double target) {
        return Math.abs(value - target) <= .02 * Math.abs(target);
    }

    private static void steady(GameTestHelper helper, ControlYard.Example example, java.util.function.Function<Run, String> fault) {
        var run = new Run(helper, example);
        helper.startSequence()
                .thenWaitUntil(run::ready)
                .thenWaitUntil(() -> {
                    var why = fault.apply(run);
                    run.hold(why == null, why == null ? "steady" : why);
                })
                .thenExecute(run::finish)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "control-example-1")
    public static void theLevelHoldHoldsHalfTheDrum(GameTestHelper helper) {
        if (skipped(helper, 1)) return;
        steady(helper, ControlYard.Example.LEVEL_HOLD, r -> near(r.level("drum"), 50) && near(r.flow("feed"), .5) ? null
                : "level " + r.level("drum") + " %, feed " + r.flow("feed") + " kg/s");
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "control-example-2")
    public static void thePressureHoldHoldsTwoBar(GameTestHelper helper) {
        if (skipped(helper, 2)) return;
        steady(helper, ControlYard.Example.PRESSURE_HOLD, r -> near(r.pressure("drum"), 200_000) && near(r.flow("feed"), .0125) ? null
                : "pressure " + r.pressure("drum") + " Pa, feed " + r.flow("feed") + " kg/s");
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "control-example-3")
    public static void theCutoffShutsTheFeedAtTheHighLevelAndLightsTheBeacon(GameTestHelper helper) {
        if (skipped(helper, 3)) return;
        var run = new Run(helper, ControlYard.Example.HIGH_LEVEL_CUTOFF);
        helper.startSequence()
                .thenWaitUntil(run::ready)
                // Filling: the feed open while the level is under 90 %.
                .thenWaitUntil(() -> {
                    double l = run.level("tank");
                    run.check(l < 88 ? run.open("cutoff") : true, "The feed shut early at " + l + " %");
                    run.check(l >= 90, "Filling: " + l + " %, feed " + run.flow("feed") + " kg/s, drain " + run.flow("drain") + " kg/s");
                })
                .thenWaitUntil(() -> {
                    var at = run.rig.beacon();
                    // Read as optional: the teardown may have removed the rig earlier in this tick.
                    boolean lit = at != null && helper.getLevel().getBlockState(at).getOptionalValue(AlarmBeaconBlock.STATE).map(v -> v.lit()).orElse(false);
                    run.hold(!run.open("cutoff") && lit, "the feed shut and the beacon lit: shut " + !run.open("cutoff") + ", lit " + lit + ", level "
                            + run.level("tank") + " %, feed " + run.flow("feed") + " kg/s, drain " + run.flow("drain") + " kg/s");
                })
                // Then the tank drains at its 0.5 kg/s with the feed still shut (the latch holds until Reset).
                .thenExecute(() -> run.since = -1)
                .thenWaitUntil(() -> run.hold(near(run.flow("drain"), .5) && !run.open("cutoff") && run.level("tank") < 90,
                        "draining at 0.5 kg/s: level " + run.level("tank") + " %, feed " + run.flow("feed") + " kg/s, drain " + run.flow("drain") + " kg/s"))
                .thenExecute(run::finish)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "control-example-4")
    public static void theRatioHoldsLineBAtAQuarterOfLineA(GameTestHelper helper) {
        if (skipped(helper, 4)) return;
        steady(helper, ControlYard.Example.RATIO, r -> near(r.flow("A"), 1) && near(r.flow("B"), .25 * r.flow("A")) ? null
                : "A " + r.flow("A") + " kg/s, B " + r.flow("B") + " kg/s");
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "control-example-5")
    public static void theCascadeHoldsTheMixAt52AndAHalfDegrees(GameTestHelper helper) {
        if (skipped(helper, 5)) return;
        // 52.5 °C within 2 % in °C (±1.05 K); the cold flow that makes it, 0.5 kg/s. A row a cadence traced (control_trace).
        steady(helper, ControlYard.Example.CASCADE, r -> {
            r.trace("5", "mix_sp_K,mix_K,outer_out,outer_prev_out,outer_prev_pv,cold_sp_inner_pv,inner_out,cold_plan,cold_flow,hot_flow", () -> {
                var c = r.cells();
                double[] outer = c.getOrDefault("outer", NONE), inner = c.getOrDefault("inner", NONE);
                return new double[] {ControlExamples.MIX, r.temperature("mix"), outer[0], outer[1], outer[2], outer[0], inner[0], r.plan("cold"), r.flow("cold"), r.flow("hot")};
            });
            return Math.abs(r.temperature("mix") - ControlExamples.MIX) <= .02 * 52.5 && near(r.flow("cold"), .5) ? null
                : "mix " + r.temperature("mix") + " K, cold " + r.flow("cold") + " kg/s, hot " + r.flow("hot") + " kg/s at " + r.valveTemperature("hot") + " K";
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "control-example-6")
    public static void theOverrideGuardHoldsTheTankAtItsLowLevel(GameTestHelper helper) {
        if (skipped(helper, 6)) return;
        var run = new Run(helper, ControlYard.Example.OVERRIDE);
        // The program on at 35 % (337 kg at 0.625 kg/s, 135 s of play). The mix needs 1 kg/s of hot water against a 0.625 kg/s
        // refill: the tank falls to 20 % (172 kg at a net 0.375 kg/s, 115 s of play), where the guard holds the hot flow at the
        // refill's and the mix runs cold of its target ((0.625 x 80 + 1 x 25) / 1.625 = 46.2 °C). A row a cadence traced.
        helper.startSequence()
                .thenWaitUntil(run::ready)
                .thenWaitUntil(() -> {
                    double l = run.level("tank"), t = run.temperature("mix");
                    run.trace("6", "level_sp,level,mix_sp_K,mix_K,guard_out,guard_prev_out,guard_prev_pv,main_out,main_prev_out,main_prev_pv,min_of_holds,hot_plan,hot_flow,refill_flow,cold_flow", () -> {
                        var c = run.cells();
                        double[] g = c.getOrDefault("guard", NONE), m = c.getOrDefault("main", NONE);
                        return new double[] {20, l, ControlExamples.MIX, t, g[0], g[1], g[2], m[0], m[1], m[2], Math.min(g[0], m[0]), run.plan("hot"), run.flow("hot"),
                                run.flow("refill"), run.flow("cold")};
                    });
                    run.hold(Math.abs(l - 20) <= 2 && t < ControlExamples.MIX - 3 && near(run.flow("hot"), ControlExamples.REFILL),
                            "level " + l + " %, mix " + t + " K, hot " + run.flow("hot") + " kg/s at " + run.valveTemperature("hot") + " K, cold " + run.flow("cold")
                                    + " kg/s, refill " + run.flow("refill") + " kg/s");
                })
                .thenExecute(run::finish)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "control-example-7")
    public static void aShutDutyBranchChangesOverToFilterB(GameTestHelper helper) {
        if (skipped(helper, 7)) return;
        var run = new Run(helper, ControlYard.Example.FILTER_CHANGEOVER);
        helper.startSequence()
                .thenWaitUntil(run::ready)
                .thenWaitUntil(() -> run.hold(near(run.flow("supply"), .75) && run.open("A in") && run.open("A out") && !run.open("B in") && !run.open("B out"),
                        "duty on A at 0.75 kg/s: " + run.changeover()))
                // The operator shuts the hand valve in branch A: P1 - P2 climbs past 50 kPa and the latch changes over.
                .thenExecute(() -> {
                    run.world.togglePipeCutoff(run.rig.valve("hand valve"));
                    run.since = -1;
                })
                .thenWaitUntil(() -> run.hold(run.open("B in") && run.open("B out") && !run.open("A in") && !run.open("A out") && near(run.flow("supply"), .75),
                        "changed over to B at 0.75 kg/s: " + run.changeover()))
                .thenExecute(run::finish)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "control-example-8")
    public static void theFillAndDrainCycleSwingsOnce(GameTestHelper helper) {
        if (skipped(helper, 8)) return;
        var run = new Run(helper, ControlYard.Example.FILL_AND_DRAIN);
        // One swing, seen in the engine's published views (which move in steps, so no single tick need show a switch-over): the
        // drain on and the feed shut at the top (75 % or more), then the feed on and the drain shut at the bottom (25 % or less).
        boolean[] seen = {false, false};
        helper.startSequence()
                .thenWaitUntil(run::ready)
                .thenWaitUntil(() -> {
                    double l = run.level("tank");
                    boolean feed = run.open("feed shutoff"), drain = run.open("drain shutoff");
                    if (!seen[0]) seen[0] = drain && !feed && l >= 75;
                    else if (!seen[1]) seen[1] = feed && !drain && l <= 25;
                    run.check(seen[0] && seen[1], "swing: drained from the top " + seen[0] + ", refilled from the bottom " + seen[1] + "; level " + l + " %, feed "
                            + run.flow("feed") + " kg/s, drain " + run.flow("drain") + " kg/s");
                })
                .thenExecute(run::finish)
                .thenSucceed();
    }
}
