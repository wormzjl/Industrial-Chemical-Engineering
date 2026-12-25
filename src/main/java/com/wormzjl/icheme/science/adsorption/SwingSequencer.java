package com.wormzjl.icheme.science.adsorption;

import com.wormzjl.icheme.science.adsorption.SwingCycle.Feed;
import java.util.Arrays;

import static com.wormzjl.icheme.science.adsorption.SwingBed.sum;
import static com.wormzjl.icheme.science.adsorption.SwingSolid.GAS_CONSTANT;

/**
 * The set of beds as the lines see it: a continuous unit on the engine's cycles (the law check's {@code unit}). Every engine
 * cycle it takes feed and books a product and a tail; what it holds is kept by compound. When the sequencer starts a bed
 * cycle, one cycle of the model bed is solved on the feed since the last one and gives a table: the product per mole of feed,
 * and what the beds hold. The tail closes the balance, so every compound is conserved.
 *
 * <p>The solve is not in here. When the unit is {@link #due} the caller solves {@link #request} and hands the result to
 * {@link #start}; then it calls {@link #book}. An engine cycle without feed calls nothing: the beds stay shut.
 */
public final class SwingSequencer {
    /** The pressure the model bed starts at, in the first feed, Pa. What the unit holds fills from the feed itself. */
    public static final double START_PASCAL = 1e3;

    /** What ends the adsorption step. */
    public enum StepMode {
        /** A time. */
        TIME,
        /** A volume of feed: the cycle stretches when the feed is low. */
        FEED_VOLUME
    }

    /**
     * What the player set: beds, equalizations, what ends the adsorption step with its time (s) or its volume (bed volumes of
     * feed at the high pressure; the other one is not read), the purge ratio and the two pressures (Pa).
     */
    public record Program(int beds, int equalizations, StepMode mode, double adsorptionSeconds, double volumes, double purge, double high, double low) {
        public Program {
            if (mode == StepMode.FEED_VOLUME && (!(volumes > 0) || Double.isInfinite(volumes))) throw new IllegalArgumentException("feed per step " + volumes + " bed volumes");
            // the other limits are the settings' own; the time of the feed volume mode comes with the feed
            new SwingSettings(beds, equalizations, mode == StepMode.TIME ? adsorptionSeconds : 1, purge, high, low);
        }
    }

    /**
     * A bed cycle to solve: its feed and settings, the pressures carried from the last cycle (null before the first), and
     * whether the model bed is new: then it is first filled with the feed's gas at {@link #START_PASCAL} and the feed's
     * temperature.
     */
    public record Request(Feed feed, SwingSettings settings, double[] carriedEq, boolean fill) {
    }

    /** The table in force: product per mole of feed and what the beds hold (mol) by compound, the bed cycle (s), its feed (mol). */
    private record Table(double[] yield, double[] held, double cycleSeconds, double perCycle, double productKelvin) {
    }

    private final Program program;
    private final double bedVolume;
    private final int compounds;
    /** What the unit holds, mol by compound. */
    private final double[] holdup;
    /** What the beds held by the table before, and what the unit is to hold now. */
    private final double[] before, target;
    /** The feed taken since the bed cycle began: mol by compound, over {@code takenSeconds}, last at {@code kelvin}. */
    private final double[] taken;
    private double takenSeconds, kelvin = Double.NaN;
    private Table table;
    private double[] eq;
    /** The place in the bed cycle: 1 and more asks for the next. */
    private double phase = 1;

    /** A new unit: it holds nothing. {@code bedVolume} is one bed's, m3 ({@link SwingBed#volume}). */
    public SwingSequencer(Program program, double bedVolume, int compounds) {
        if (!(bedVolume > 0)) throw new IllegalArgumentException("a bed of " + bedVolume + " m3");
        this.program = program;
        this.bedVolume = bedVolume;
        this.compounds = compounds;
        holdup = new double[compounds];
        before = new double[compounds];
        target = new double[compounds];
        taken = new double[compounds];
    }

    /** True when the next bed cycle starts: {@link #request} and {@link #start} come before {@link #book}. */
    public boolean due() {
        return table == null || phase >= 1;
    }

    /**
     * The bed cycle to solve now. {@code f} is what the unit takes in this engine cycle (mol by compound, not nothing) and
     * {@code feedKelvin} its temperature: the first bed cycle is solved on them, the later ones on the mean of what was taken
     * since the last. Changes nothing.
     */
    public Request request(double[] f, double engineSeconds, double feedKelvin) {
        boolean known = takenSeconds > 0;
        double[] from = known ? taken : f;
        double all = sum(from), t = known ? kelvin : feedKelvin, flow = all / (known ? takenSeconds : engineSeconds);
        if (!(all > 0)) throw new IllegalArgumentException("a bed cycle needs feed");
        double[] shares = new double[compounds];
        for (int i = 0; i < compounds; i++) shares[i] = from[i] / all;
        int beds = program.beds, equalizations = program.equalizations;
        double adsorption = program.adsorptionSeconds;
        if (program.mode == StepMode.FEED_VOLUME) {
            adsorption = adsorptionSeconds(beds, equalizations, program.volumes, program.high, bedVolume, flow, t);
        }
        return new Request(new Feed(flow, shares, t), new SwingSettings(beds, equalizations, adsorption, program.purge, program.high, program.low), eq, table == null);
    }

    /**
     * The time a bed is on feed where a volume of feed ends its step, s: a bed takes {@code volumes} bed volumes (of
     * {@code bedVolume} m3) at the pressure {@code high} (Pa) from a set that takes {@code flow} mol/s at {@code kelvin}.
     */
    public static double adsorptionSeconds(int beds, int equalizations, double volumes, double high, double bedVolume, double flow, double kelvin) {
        double perStep = high * volumes * bedVolume / (GAS_CONSTANT * kelvin); // mol a bed takes in its step
        double cycle = beds * perStep / flow;
        return beds >= 3 ? cycle * CycleChart.adsorbing(beds) / beds : cycle / (2 * (1 + equalizations / 5.0));
    }

    /** Starts the bed cycle on its solved result. */
    public void start(SwingCycle.Result r) {
        double fedAll = sum(r.fed());
        System.arraycopy(table != null ? table.held : holdup, 0, before, 0, compounds);
        double[] yield = new double[compounds];
        for (int i = 0; i < compounds; i++) yield[i] = fedAll > 0 ? Math.max(0, r.product()[i]) / fedAll : 0;
        table = new Table(yield, r.held().clone(), r.cycleSeconds(), fedAll * r.cycleSeconds(), r.productKelvin());
        eq = r.eq().clone();
        phase -= Math.floor(phase);
        Arrays.fill(taken, 0);
        takenSeconds = 0;
    }

    /**
     * Books one engine cycle: takes {@code f} (mol by compound, not nothing) at {@code feedKelvin} and writes the product and
     * the tail, mol by compound. The unit moves toward what the table's beds hold over the bed cycle; the tail is the rest.
     */
    public void book(double[] f, double engineSeconds, double feedKelvin, double[] product, double[] tail) {
        if (table == null) throw new IllegalStateException("no bed cycle has started");
        double all = sum(f);
        phase += program.mode == StepMode.FEED_VOLUME ? all / table.perCycle : engineSeconds / table.cycleSeconds;
        double p = Math.min(1, phase);
        for (int i = 0; i < compounds; i++) {
            target[i] = before[i] + p * (table.held[i] - before[i]);
            double have = holdup[i] + f[i];
            product[i] = Math.min(table.yield[i] * all, have);
            tail[i] = Math.max(0, have - product[i] - target[i]);
            holdup[i] = have - product[i] - tail[i];
            taken[i] += f[i];
        }
        takenSeconds += engineSeconds;
        kelvin = feedKelvin;
    }

    /** What the unit holds, mol by compound: a copy. */
    public double[] holdup() {
        return holdup.clone();
    }

    /** The place in the bed cycle, 0 to 1; 1 and more before the next starts. */
    public double phase() {
        return phase;
    }

    /** The bed cycle in force, s; NaN before the first. */
    public double cycleSeconds() {
        return table == null ? Double.NaN : table.cycleSeconds;
    }

    /** The product's temperature in the bed cycle in force, K; NaN before the first and without product. */
    public double productKelvin() {
        return table == null ? Double.NaN : table.productKelvin;
    }
}
