package com.wormzjl.icheme.science.adsorption;

import com.wormzjl.icheme.science.adsorption.SwingBed.End;
import com.wormzjl.icheme.science.adsorption.SwingBed.Mode;
import com.wormzjl.icheme.science.adsorption.SwingBed.Only;
import com.wormzjl.icheme.science.adsorption.SwingBed.Sink;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import org.jetbrains.annotations.Nullable;

/**
 * One bed cycle of the world's adsorber set, solved on a worker (batch 2026-12-25-pressure-swing-adsorption, W2): the model bed
 * goes on from where its last cycle left it, runs one cycle on the {@link SwingSequencer}'s request, and gives the sequencer
 * its table, with the enthalpy the product leaves at and the cycle's readings. A pure function of its job and the package. The
 * bed and its working arrays live in here only: what stays is its {@link Profile}.
 */
public final class SwingJob {
    /** Where the model bed's last cycle left it, as {@link SwingBed#state} gives it: pressure, Pa; gas, mol, and loading, mol/kg, by cell then compound; temperature by cell, K; the temperature its adsorbent's heat is counted from, K. The arrays are the caller's to leave alone. */
    public record Profile(double pressure, double[] gas, double[] loading, double[] kelvin, double reference) {
        public Profile {
            if (!(pressure > 0) || !(reference > 0) || kelvin.length == 0 || gas.length != loading.length || gas.length % kelvin.length != 0) throw new IllegalArgumentException("Invalid model bed profile");
        }

        static Profile of(SwingBed bed) {
            double[] g = new double[bed.cells * bed.compounds], q = new double[g.length], t = new double[bed.cells];
            bed.state(g, q, t);
            return new Profile(bed.pressure(), g, q, t, bed.reference);
        }
    }

    /**
     * A bed cycle to solve.
     *
     * @param held     the model's compounds: the adsorbent has an entry for each, and {@code request}'s arrays are by them
     * @param diameter one bed's, m
     * @param height   the adsorbent's in it, m
     * @param request  the cycle; its feed's temperature is a guess, the job finds it from {@code energy}
     * @param profile  where the last cycle left the model bed; null for a new one
     * @param feed     the gas in hand as the cycle starts, on the package's list, mol: its compounds not held leave with the tail
     * @param energy   what it carries with its {@code solids}, J, at the beds' high pressure
     * @param product  the product's pressure, Pa
     */
    public record Job(Adsorbent adsorbent, List<String> held, double diameter, double height, SwingSequencer.Request request, @Nullable Profile profile, double[] feed, double energy,
                      SolidInventory solids, double product) {
        public Job {
            Objects.requireNonNull(adsorbent);
            held = List.copyOf(held);
            Objects.requireNonNull(request);
            feed = feed.clone();
            Objects.requireNonNull(solids);
        }
    }

    /**
     * What the unit shows and books of a cycle besides the table. A reading without its gas is NaN.
     *
     * @param feedKelvin      the feed's temperature, K
     * @param flow            the held gases' flow the cycle was solved on, mol/s
     * @param productEnthalpy the product's, J/mol, at the cycle's product temperature and the product's pressure; 0 without product
     * @param tailKelvin      the tail gas's temperature in the cycle, K, with its enthalpy there at the tail pressure ({@code tailEnthalpy}, J/mol) and how that rises ({@code tailSlope}, J/(mol K))
     * @param purity          the light gas's share of the product
     * @param recovery        the light gas in the product per light gas fed
     * @param speed           the gas's speed over a bed on feed, m/s
     * @param lift            the speed that lifts the pellets, m/s
     * @param drop            the pressure drop over a bed on feed, Pa
     * @param hottest         the highest bed temperature in the cycle, K
     * @param volumes         the feed a bed took in its step, bed volumes
     * @param steps           the bed steps the solve took
     */
    public record Readings(double feedKelvin, double flow, double productEnthalpy, double productKelvin, double tailKelvin, double tailEnthalpy, double tailSlope, double purity, double recovery,
                           double speed, double lift, double drop, double hottest, double volumes, long steps) {
        /** The temperature at which the tail gas carries {@code energy} J/mol, K: on the line at the cycle's own. */
        public double tailKelvin(double energy) {
            return tailSlope > 0 ? tailKelvin + (energy - tailEnthalpy) / tailSlope : tailKelvin;
        }
    }

    /** The solved cycle, or why there is none. */
    public sealed interface Outcome permits Solved, Refused {
    }

    public record Solved(SwingCycle.Result result, Profile profile, Readings readings) implements Outcome {
    }

    public record Refused(String reason) implements Outcome {
    }

    /** A product under this share of the feed is the rounding of none. */
    private static final double NO_PRODUCT_SHARE = 1e-12;
    /** The step a slope is read over, K. */
    private static final double STEP = 1;

    private SwingJob() {
    }

    /** The cycle of {@code job} on {@code model}, which carries its feed's compounds and the held ones; {@code checkpoint} as for a flash. */
    public static Outcome solve(FluidThermodynamics model, Job job, Runnable checkpoint) {
        try {
            return solved(model, job, checkpoint);
        } catch (CancellationException stopped) {
            throw stopped;
        } catch (RuntimeException refused) {
            return new Refused(String.valueOf(refused.getMessage()));
        }
    }

    private static Solved solved(FluidThermodynamics model, Job job, Runnable checkpoint) {
        var thermo = new FlowThermo(model, model.catalog(), model.domain().packageId(), checkpoint);
        var asked = job.request;
        double high = asked.settings().high(), low = asked.settings().low();
        var gas = thermo.atEnthalpy(high, job.energy, job.feed, asked.feed().kelvin(), job.solids);
        var request = asked.at(gas.temperature());
        var gases = AdsorbentBed.Gases.of(model, job.held, gas.temperature(), AdsorbentBed.viscosity(model, gas.state()));
        var bed = new AdsorbentBed(job.adsorbent, job.held, job.diameter, job.height, AdsorbentBed.CELLS, gases);
        var cycle = new SwingCycle(job.held.size());
        var result = run(cycle, bed.bed(), request, job.profile, checkpoint);

        int n = job.held.size();
        double[] product = new double[job.feed.length], tail = job.feed.clone();
        double made = 0, fed = 0;
        for (int i = 0; i < n; i++) fed += job.feed[model.components().indexOf(job.held.get(i))];
        double scale = fed / SwingBed.sum(result.fed());
        for (int i = 0; i < n; i++) {
            int c = model.components().indexOf(job.held.get(i));
            made += product[c] = Math.max(0, result.product()[i]);
            tail[c] = Math.max(0, result.tail()[i]) * scale;
        }
        if (!(made > NO_PRODUCT_SHARE * SwingBed.sum(result.fed()))) made = 0;
        double productEnthalpy = made > 0 ? model.flashTP(result.productKelvin(), job.product, product, checkpoint).enthalpy() / made : 0;
        double left = SwingBed.sum(tail), at = Double.isNaN(result.tailKelvin()) ? gas.temperature() : result.tailKelvin(), tailEnthalpy = Double.NaN, tailSlope = Double.NaN;
        if (left > 0) {
            // to the side where it is less: a compound that boils at the temperature has a step on the other
            double here = enthalpy(model, at, low, tail, job.solids, checkpoint) / left;
            double warmer = enthalpy(model, at + STEP, low, tail, job.solids, checkpoint) / left, colder = enthalpy(model, at - STEP, low, tail, job.solids, checkpoint) / left;
            tailEnthalpy = here;
            tailSlope = Math.max(0, Math.min(warmer - here, here - colder) / STEP);
        }
        var set = request.settings();
        var feed = request.feed();
        var read = bed.readings(set, feed, result, bed.solid().light(feed.shares(), set.high(), feed.kelvin(), set.adsorptionSeconds()));
        return new Solved(result, Profile.of(bed.bed()), new Readings(gas.temperature(), feed.flow(), productEnthalpy, made > 0 ? result.productKelvin() : Double.NaN, at, tailEnthalpy, tailSlope,
                made > 0 ? read.purity() : Double.NaN, read.recovery(), read.speed(), read.lift(), read.drop(), cycle.peakKelvin(), read.volumes(), bed.bed().steps()));
    }

    private static double enthalpy(FluidThermodynamics model, double kelvin, double pressure, double[] moles, SolidInventory solids, Runnable checkpoint) {
        return model.flashTP(kelvin, pressure, moles, checkpoint).withSolids(solids).enthalpy();
    }

    /** Runs {@code bed} through {@code request}'s cycle from {@code profile}, or as a new bed where that is null. */
    static SwingCycle.Result run(SwingCycle cycle, SwingBed bed, SwingSequencer.Request request, @Nullable Profile profile, Runnable checkpoint) {
        if (profile == null) bed.fill(request.feed().shares(), SwingSequencer.START_PASCAL, request.feed().kelvin());
        else {
            bed.restore(profile.pressure, profile.gas, profile.loading, profile.kelvin);
            bed.reference = profile.reference;
            letDown(bed, request.settings(), checkpoint);
        }
        return cycle.run(bed, request.settings(), request.feed(), request.carriedEq(), checkpoint);
    }

    /**
     * Lets a bed that stands over the high pressure (the player lowered it) down to it through its product end, over the time
     * of an equalization. A cycle's back-pressure valve holds its pressure from the first step, and a bed cannot give what is
     * over it in one step. The gas is the model bed's: the unit's tail closes the unit's balance.
     */
    private static void letDown(SwingBed bed, SwingSettings set, Runnable checkpoint) {
        if (!(bed.pressure() > set.high())) return;
        double seconds = CycleChart.equalization(CycleChart.unit(set.beds(), set.equalizations(), set.adsorptionSeconds())), largest = CycleChart.largestStep(set.adsorptionSeconds());
        var end = new End().begin(Mode.FEED_FLOW_AND_PRESSURE);
        end.only = Only.OUT;
        end.ramp = true;
        end.rampFrom = bed.pressure();
        end.rampTo = set.high();
        end.rampSeconds = seconds;
        var gone = new Sink(bed.compounds);
        for (double t = 0; t < seconds - 1e-9; ) {
            checkpoint.run();
            end.rampElapsed = t;
            t += bed.step(Math.min(largest, seconds - t), end, gone, gone);
        }
    }
}
