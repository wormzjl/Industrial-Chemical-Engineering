package com.wormzjl.icheme.science.adsorption;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.adsorption.SwingSequencer.Program;
import com.wormzjl.icheme.science.adsorption.SwingSequencer.Request;
import com.wormzjl.icheme.science.adsorption.SwingSequencer.StepMode;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import org.junit.jupiter.api.Test;

import static com.wormzjl.icheme.science.adsorption.SwingLaw.array;
import static com.wormzjl.icheme.science.adsorption.SwingLaw.d;
import static org.junit.jupiter.api.Assertions.*;

/** The world's bed cycle, a worker's job: the law check's cycle on an adsorbent record, and a bed that goes on from its saved profile. */
class SwingJobTest {
    private static final Runnable FREE = () -> {
    };
    private static final Adsorbent CARBON = MaterialCatalog.bundled().adsorbents().adsorbents().get("activated_carbon");
    private static final FluidThermodynamics WORLD = FluidTestSupport.networkModel();
    /** The carbon's gases in the world's order, and the package on them with propane, which it does not hold. */
    private static final List<String> HELD = WORLD.components().stream().filter(CARBON.gases()::containsKey).toList();
    private static final FluidThermodynamics MODEL = model();
    private static final double HIGH = 2.2e6, LOW = 1.5e5, DIAMETER = 2.6, HEIGHT = 5.2, KELVIN = 310, SECONDS = 20;

    private static FluidThermodynamics model() {
        var list = new ArrayList<>(HELD);
        list.add("Propane");
        return WORLD.on(list);
    }

    private static Program program(StepMode mode, double high) {
        return new Program(4, 2, mode, 150, 1.4, 1.2, high, LOW);
    }

    /** The held gas of an engine cycle at 226 mol/s: the reformer gas of the law check. */
    private static double[] held() {
        double[] f = new double[HELD.size()];
        f[HELD.indexOf("Hydrogen")] = .755;
        f[HELD.indexOf("CarbonDioxide")] = .175;
        f[HELD.indexOf("Methane")] = .04;
        f[HELD.indexOf("CarbonMonoxide")] = .025;
        f[HELD.indexOf("Nitrogen")] = .005;
        for (int i = 0; i < f.length; i++) f[i] *= 226 * SECONDS;
        return f;
    }

    /** {@link #held} with 1 % propane on the package's list. */
    private static double[] feed() {
        double[] f = held(), all = new double[MODEL.components().size()];
        for (int i = 0; i < f.length; i++) all[MODEL.components().indexOf(HELD.get(i))] = f[i];
        all[MODEL.components().indexOf("Propane")] = .01 * 226 * SECONDS;
        return all;
    }

    private static SwingJob.Job job(Request request, SwingJob.Profile profile) {
        double high = request.settings().high();
        double[] feed = feed();
        return new SwingJob.Job(CARBON, HELD, DIAMETER, HEIGHT, request, profile, feed, MODEL.flashTP(KELVIN, high, feed, FREE).enthalpy(), SolidInventory.EMPTY, high - AdsorbentBed.PRESSURE_DROP);
    }

    private static SwingJob.Solved solved(SwingJob.Job job) {
        return assertInstanceOf(SwingJob.Solved.class, SwingJob.solve(MODEL, job, FREE));
    }

    @Test void theLawChecksCycleComesOutOfTheRecord() {
        JsonObject c = SwingLaw.aCase("h2_carbon");
        var compounds = c.getAsJsonArray("compounds").asList().stream().map(e -> e.getAsString()).toList();
        var bed = new AdsorbentBed(CARBON, compounds, d(c, "diameter"), d(c, "height"), AdsorbentBed.CELLS, new AdsorbentBed.Gases(array(c, "heatCapacity"), array(c, "molarMass"), array(c, "viscosity")));
        var request = new Request(SwingLaw.feed(c), SwingLaw.settings(c), Double.NaN, null, false);
        var result = SwingJob.run(new SwingCycle(compounds.size()), bed.bed(), request, SwingJob.Profile.of(SwingLaw.newBed(c)), FREE);
        SwingCycleTest.same(c.getAsJsonObject("first").getAsJsonObject("result"), result, "h2_carbon");
        assertEquals(c.getAsJsonObject("first").get("steps").getAsLong(), bed.bed().steps());
    }

    @Test void aBedGoesOnFromItsProfileToTheBit() {
        var sequencer = new SwingSequencer(program(StepMode.TIME, HIGH), Math.PI / 4 * DIAMETER * DIAMETER * HEIGHT, HELD.size());
        SwingJob.Profile profile = null;
        SwingBed whole = null;
        var cycle = new SwingCycle(HELD.size());
        double[] product = new double[HELD.size()], tail = new double[HELD.size()];
        for (int k = 0; k < 4; k++) {
            var request = sequencer.request(held(), SECONDS, 300);
            assertEquals(k == 0, request.fill());
            var solved = solved(job(request, profile));
            var read = solved.readings();
            assertEquals(KELVIN, read.feedKelvin(), 1e-3, "the feed's temperature is its energy's");
            var gas = MODEL.flashTP(KELVIN, HIGH, feed(), FREE);
            assertTrue(read.tailSlope() > 10 && read.tailSlope() < 100, "the tail's heat capacity " + read.tailSlope());
            // the same bed, never saved: its gas's numbers are the first job's
            if (whole == null) whole = new AdsorbentBed(CARBON, HELD, DIAMETER, HEIGHT, AdsorbentBed.CELLS, AdsorbentBed.Gases.of(MODEL, HELD, read.feedKelvin(), AdsorbentBed.viscosity(MODEL, gas))).bed();
            var at = request.at(read.feedKelvin());
            if (request.fill()) whole.fill(at.feed().shares(), SwingSequencer.START_PASCAL, read.feedKelvin());
            var direct = cycle.run(whole, at.settings(), at.feed(), at.carriedEq());
            assertArrayEquals(direct.product(), solved.result().product(), "product of bed cycle " + k);
            assertArrayEquals(direct.tail(), solved.result().tail(), "tail of bed cycle " + k);
            assertArrayEquals(direct.held(), solved.result().held(), "held in bed cycle " + k);
            var state = SwingJob.Profile.of(whole);
            assertEquals(state.pressure(), solved.profile().pressure());
            assertArrayEquals(state.gas(), solved.profile().gas());
            assertArrayEquals(state.loading(), solved.profile().loading());
            assertArrayEquals(state.kelvin(), solved.profile().kelvin());
            assertTrue(read.hottest() >= direct.bedKelvin());
            System.out.printf("SWING_JOB bed cycle %d: steps=%d purity=%.6f recovery=%.4f speed=%.4f lift=%.4f m/s drop=%.0f Pa hottest=%.1f K product=%.1f K tail=%.1f K%n", k, read.steps(), read.purity(), read.recovery(),
                    read.speed(), read.lift(), read.drop(), read.hottest(), read.productKelvin(), read.tailKelvin());
            profile = solved.profile();
            sequencer.start(solved.result());
            do sequencer.book(held(), SECONDS, read.feedKelvin(), product, tail); while (!sequencer.due(held(), SECONDS));
        }
    }

    /** The step of the feed volume mode is as long as the volume takes at the feed's own temperature, whatever the request guessed. */
    @Test void aStepOfFeedVolumeTakesTheFeedsOwnTemperature() {
        double volume = Math.PI / 4 * DIAMETER * DIAMETER * HEIGHT;
        var guessed = new SwingSequencer(program(StepMode.FEED_VOLUME, HIGH), volume, HELD.size()).request(held(), SECONDS, 280);
        var known = new SwingSequencer(program(StepMode.FEED_VOLUME, HIGH), volume, HELD.size()).request(held(), SECONDS, KELVIN);
        assertEquals(known.settings().adsorptionSeconds(), guessed.at(KELVIN).settings().adsorptionSeconds(), 1e-9);
        assertEquals(1.4, solved(job(guessed, null)).readings().volumes(), 1e-5);
    }

    /** A product pressure the player lowers: the bed stands over the new high pressure, is let down to it, and the cycle runs. */
    @Test void aBedOverTheHighPressureIsLetDown() {
        var sequencer = new SwingSequencer(program(StepMode.TIME, HIGH), Math.PI / 4 * DIAMETER * DIAMETER * HEIGHT, HELD.size());
        var first = solved(job(sequencer.request(held(), SECONDS, KELVIN), null));
        sequencer.start(first.result());
        sequencer.program(program(StepMode.TIME, .6 * HIGH));
        assertTrue(first.profile().pressure() > .6 * HIGH, "the bed stands at " + first.profile().pressure());
        var next = solved(job(sequencer.request(held(), SECONDS, KELVIN), first.profile()));
        assertTrue(next.profile().pressure() <= .6 * HIGH * (1 + 1e-9));
    }

    @Test void whatCannotRunIsRefusedAndACancelIsNot() {
        assertThrows(IllegalArgumentException.class, () -> new Program(4, 2, StepMode.TIME, 150, 0, 1.2, HIGH, HIGH), "a tail pressure at the beds' high pressure is no program");
        var sequencer = new SwingSequencer(program(StepMode.TIME, HIGH), 1, HELD.size());
        var flood = held();
        for (int i = 0; i < flood.length; i++) flood[i] *= 1e9;
        var refused = assertInstanceOf(SwingJob.Refused.class, SwingJob.solve(MODEL, job(sequencer.request(flood, SECONDS, KELVIN), null), FREE));
        assertTrue(refused.reason().contains("step"), refused.reason());
        var job = job(sequencer.request(held(), SECONDS, KELVIN), null);
        int[] calls = {0};
        SwingJob.solve(MODEL, job, () -> calls[0]++);
        for (int stop : new int[]{1, calls[0] / 2, calls[0]}) {
            int[] at = {0};
            assertThrows(CancellationException.class, () -> SwingJob.solve(MODEL, job, () -> {
                if (++at[0] == stop) throw new CancellationException("the test's");
            }), "a cancel at checkpoint " + stop + " of " + calls[0]);
        }
    }
}
