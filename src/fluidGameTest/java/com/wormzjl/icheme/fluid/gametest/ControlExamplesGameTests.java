package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.control.ControlService;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.testworld.ControlExamples;
import com.wormzjl.icheme.testworld.ControlYard;
import com.wormzjl.icheme.world.level.block.AlarmBeaconBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.function.DoublePredicate;

/**
 * The control yard's examples, one a test (batch 2026-12-01-control-system, brief 21, step 5): each example built alone as the
 * yard builds it, its job stepped once a tick until its facts are written, then its behaviour in the engine's published views:
 * the steady state within 2 % (1 level hold, 2 pressure hold, 4 ratio, 5 cascade), the events (3 the cutoff and its beacon at
 * the high level; 6 the guard taking the hot valve at 20 %; 7 the changeover to filter B once the hand valve shuts branch A)
 * and one swing of 8. Each test removes what it placed.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class ControlExamplesGameTests {
    private ControlExamplesGameTests() {}

    static final int TIMEOUT = 36000;
    static final long CADENCE = ControlService.CADENCE;

    /** A run: the example's job, the test's phase and the online tick its condition has held since. */
    private static final class Run {
        final GameTestHelper helper;
        final ControlExamples.Rig rig;
        final FluidWorldAuthority world;
        int phase;
        long since = -1;

        Run(GameTestHelper helper, ControlYard.Example example) {
            this.helper = helper;
            rig = ControlExamples.start(helper.getLevel(), example, helper.absolutePos(new BlockPos(2, 2, 2)));
            world = rig.plant.world;
            rig.plant.hold();
        }

        /** The job stepped until its facts are written; a fault ends the test with the rig removed. */
        void ready() {
            if (rig.ready()) return;
            try {
                rig.step();
            } catch (RuntimeException e) {
                IChemE.LOGGER.error("control_example setup failed", e);
                finish();
                throw new GameTestAssertException("example setup: " + e.getMessage());
            }
            helper.assertTrue(rig.ready(), "Waiting for the example's facts");
        }

        /** Passes once {@code holds} has held for two cadences. */
        void hold(boolean holds, String what) {
            if (!holds) {
                since = -1;
                helper.assertTrue(false, what);
            }
            if (since < 0) since = world.onlineTick();
            helper.assertTrue(world.onlineTick() - since >= 2 * CADENCE, "Holding: " + what);
        }

        double level(String vessel) {
            var view = world.view(rig.vessel(vessel));
            return view.tank() == null || view.state() == null ? Double.NaN : 100 * view.tank().level(view.state()) / view.tank().levelHeight();
        }

        double pressure(String vessel) {
            var view = world.view(rig.vessel(vessel));
            return view.state() == null ? Double.NaN : view.state().pressure();
        }

        double flow(String valve) {
            var r = world.instrumentPipeReading(rig.valve(valve));
            return r == null ? Double.NaN : r.massFlow();
        }

        double temperature(String probe) {
            var r = world.instrumentPipeReading(rig.pipe(probe));
            return r == null ? Double.NaN : r.temperature();
        }

        /** Whether the committed valve {@code name} is open: an automated shutoff's mass target 1. */
        boolean open(String name) {
            return world.committedDevice(rig.valve(name)).map(d -> d.control() instanceof FlowControl.ControlValve v && v.massTarget() > .5).orElse(false);
        }

        void finish() {
            rig.plant.remove();
            rig.plant.release();
        }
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
        steady(helper, ControlYard.Example.LEVEL_HOLD, r -> near(r.level("drum"), 50) && near(r.flow("feed"), 2) ? null
                : "level " + r.level("drum") + " %, feed " + r.flow("feed") + " kg/s");
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "control-example-2")
    public static void thePressureHoldHoldsTwoBar(GameTestHelper helper) {
        steady(helper, ControlYard.Example.PRESSURE_HOLD, r -> near(r.pressure("drum"), 200_000) && near(r.flow("feed"), .05) ? null
                : "pressure " + r.pressure("drum") + " Pa, feed " + r.flow("feed") + " kg/s");
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "control-example-3")
    public static void theCutoffShutsTheFeedAtTheHighLevelAndLightsTheBeacon(GameTestHelper helper) {
        var run = new Run(helper, ControlYard.Example.HIGH_LEVEL_CUTOFF);
        helper.startSequence()
                .thenWaitUntil(run::ready)
                // Filling: the feed open while the level is under 90 %.
                .thenWaitUntil(() -> {
                    double l = run.level("tank");
                    helper.assertTrue(l < 88 ? run.open("cutoff") : true, "The feed shut early at " + l + " %");
                    helper.assertTrue(l >= 90, "Filling: " + l + " %");
                })
                .thenWaitUntil(() -> {
                    var at = run.rig.beacon();
                    boolean lit = at != null && helper.getLevel().getBlockState(at).getValue(AlarmBeaconBlock.STATE).lit();
                    run.hold(!run.open("cutoff") && lit, "the feed shut and the beacon lit: shut " + !run.open("cutoff") + ", lit " + lit);
                })
                .thenExecute(run::finish)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "control-example-4")
    public static void theRatioHoldsLineBAtAQuarterOfLineA(GameTestHelper helper) {
        steady(helper, ControlYard.Example.RATIO, r -> near(r.flow("A"), 4) && near(r.flow("B"), .25 * r.flow("A")) ? null
                : "A " + r.flow("A") + " kg/s, B " + r.flow("B") + " kg/s");
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "control-example-5")
    public static void theCascadeHoldsTheMixAt52AndAHalfDegrees(GameTestHelper helper) {
        // 52.5 °C within 2 % in °C (±1.05 K); the cold flow that makes it, 2 kg/s.
        steady(helper, ControlYard.Example.CASCADE, r -> Math.abs(r.temperature("mix") - ControlExamples.MIX) <= .02 * 52.5 && near(r.flow("cold"), 2) ? null
                : "mix " + r.temperature("mix") + " K, cold " + r.flow("cold") + " kg/s");
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "control-example-6")
    public static void theOverrideGuardHoldsTheTankAtItsLowLevel(GameTestHelper helper) {
        var run = new Run(helper, ControlYard.Example.OVERRIDE);
        // The mix needs 4 kg/s of hot water against a 2.5 kg/s refill: the tank falls to 20 %, where the guard holds the hot flow at
        // the refill's and the mix runs cold of its target ((2.5 x 80 + 4 x 25) / 6.5 = 46.2 °C).
        helper.startSequence()
                .thenWaitUntil(run::ready)
                .thenWaitUntil(() -> {
                    double l = run.level("tank"), t = run.temperature("mix");
                    run.hold(Math.abs(l - 20) <= 2 && t < ControlExamples.MIX - 3 && near(run.flow("hot"), ControlExamples.REFILL),
                            "level " + l + " %, mix " + t + " K, hot " + run.flow("hot") + " kg/s");
                })
                .thenExecute(run::finish)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "control-example-7")
    public static void aShutDutyBranchChangesOverToFilterB(GameTestHelper helper) {
        var run = new Run(helper, ControlYard.Example.FILTER_CHANGEOVER);
        helper.startSequence()
                .thenWaitUntil(run::ready)
                .thenWaitUntil(() -> run.hold(near(run.flow("supply"), 3) && run.open("A in") && run.open("A out") && !run.open("B in") && !run.open("B out"),
                        "duty on A at 3 kg/s: " + run.flow("supply") + " kg/s"))
                // The operator shuts the hand valve in branch A: P1 - P2 climbs past 50 kPa and the latch changes over.
                .thenExecute(() -> {
                    run.world.togglePipeCutoff(run.rig.valve("hand valve"));
                    run.since = -1;
                })
                .thenWaitUntil(() -> run.hold(run.open("B in") && run.open("B out") && !run.open("A in") && !run.open("A out") && near(run.flow("supply"), 3),
                        "changed over to B at 3 kg/s: " + run.flow("supply") + " kg/s"))
                .thenExecute(run::finish)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "control-example-8")
    public static void theFillAndDrainCycleSwingsOnce(GameTestHelper helper) {
        var run = new Run(helper, ControlYard.Example.FILL_AND_DRAIN);
        DoublePredicate filling = l -> run.open("feed shutoff") && !run.open("drain shutoff");
        helper.startSequence()
                .thenWaitUntil(run::ready)
                .thenWaitUntil(() -> {
                    double l = run.level("tank");
                    helper.assertTrue(l > 80 || filling.test(l), "Not filling at " + l + " %");
                    helper.assertTrue(l > 80 && !filling.test(l), "Filling: " + l + " %");
                })
                .thenWaitUntil(() -> {
                    double l = run.level("tank");
                    helper.assertTrue(run.open("drain shutoff") && !run.open("feed shutoff") || l < 20, "Draining at " + l + " %");
                    helper.assertTrue(l < 20 && filling.test(l), "Draining: " + l + " %");
                })
                .thenExecute(run::finish)
                .thenSucceed();
    }
}
