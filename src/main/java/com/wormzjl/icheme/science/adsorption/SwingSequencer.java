package com.wormzjl.icheme.science.adsorption;

import com.wormzjl.icheme.science.adsorption.SwingCycle.Feed;
import java.util.Arrays;
import java.util.Objects;

import static com.wormzjl.icheme.science.adsorption.SwingBed.sum;
import static com.wormzjl.icheme.science.adsorption.SwingSolid.GAS_CONSTANT;

/**
 * The set of beds as the lines see it: a continuous unit on the engine's cycles (the law check's {@code unit}). Every engine
 * cycle it takes feed and books a product and a tail; what it holds is kept by compound. When the sequencer starts a bed
 * cycle, one cycle of the model bed is solved on the feed since the last one and gives a table: the product per mole of feed,
 * and what the beds hold. The tail closes the balance, so every compound is conserved.
 *
 * <p>The solve is not in here. When the unit is {@link #due} the caller solves {@link #request} and hands the result to
 * {@link #start}, or calls {@link #again} where the solve was refused; then it calls {@link #book}. An engine cycle without
 * feed calls nothing: the beds stay shut.
 *
 * <p>A changed program ({@link #program(Program)}) waits for the next bed cycle: {@link #request} is made on it, and
 * {@link #start} puts it in force.
 */
public final class SwingSequencer {
    /** The pressure the model bed starts at, in the first feed, Pa. What the unit holds fills from the feed itself. */
    public static final double START_PASCAL = 1e3;
    /** The shortest and the longest time a sequencer keeps a bed on feed, s: the range of a set time, and what a volume of feed may ask for. */
    public static final double SHORTEST_STEP = 10, LONGEST_STEP = 3600;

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
     * A bed cycle to solve: its feed and settings, what ends its adsorption step, the pressures carried from the last cycle
     * (null before the first), and whether the model bed is new: then it is first filled with the feed's gas at
     * {@link #START_PASCAL} and the feed's temperature. {@code volumeSeconds} is the time the feed per step takes, s, whatever
     * the sequencer's range (NaN where a time ends the step).
     */
    public record Request(Feed feed, SwingSettings settings, double volumeSeconds, double[] carriedEq, boolean fill) {
        /** This request with its feed at {@code kelvin}: a step a volume of feed ends takes the longer the colder the feed. */
        public Request at(double kelvin) {
            if (kelvin == feed.kelvin()) return this;
            double volume = volumeSeconds * (feed.kelvin() / kelvin), seconds = Double.isNaN(volume) ? settings.adsorptionSeconds() : ranged(volume);
            return new Request(new Feed(feed.flow(), feed.shares(), kelvin),
                    new SwingSettings(settings.beds(), settings.equalizations(), seconds, settings.purge(), settings.high(), settings.low()), volume, carriedEq, fill);
        }
    }

    /** The table in force: what ends its steps, product per mole of feed and what the beds hold (mol) by compound, the bed cycle (s), its feed (mol), its product's
     * temperature (K; NaN where the product leaves with the feed's heat: a repeated bed cycle's, {@link #again}, and one without product), the model beds'
     * reservoir in it and how much that is over the bed cycle before's (J). */
    public record Table(StepMode mode, double[] yield, double[] held, double cycleSeconds, double perCycle, double productKelvin, double reservoir, double rise) {
        public Table {
            Objects.requireNonNull(mode);
            if (yield.length != held.length || !(cycleSeconds > 0) || !(perCycle >= 0) || !Double.isFinite(reservoir) || !Double.isFinite(rise)) throw new IllegalArgumentException("Invalid bed cycle table");
        }

        /** The part of the bed cycle that {@code all} mol in {@code engineSeconds} go through; without feed the clock stands. */
        private double step(double all, double engineSeconds) {
            return !(all > 0) ? 0 : mode == StepMode.FEED_VOLUME ? all / perCycle : engineSeconds / cycleSeconds;
        }
    }

    /**
     * A sequencer as it is saved, its holdup aside: the program in force, the one that waits (null: none), what the beds held
     * by the table before, the feed taken since the bed cycle began with its time (s) and last temperature (K; NaN before the
     * first), the table in force with the equalization pressures carried (null, both, before the first), the place in the
     * bed cycle and the table of a bed cycle that ends within the next booking (null: none does); the unit's
     * reservoir, J. The arrays are the caller's to leave alone.
     */
    public record Saved(Program program, Program pending, double[] before, double[] taken, double takenSeconds, double kelvin, Table table, double[] eq, double phase, Table ended, double reservoir) {
        public Saved {
            Objects.requireNonNull(program);
            if (before.length != taken.length || (table == null) != (eq == null) || table != null && table.held.length != taken.length || ended != null && (table == null || ended.held.length != taken.length) || !(takenSeconds >= 0) || !(phase >= 0 && phase <= 1) || !Double.isFinite(reservoir))
                throw new IllegalArgumentException("Invalid saved sequencer");
        }
    }

    private Program program;
    /** The changed program that waits for the next bed cycle, and the one the last request was made on; null for none. */
    private Program pending, asked;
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
    /** The place in the bed cycle, 0 to 1. */
    private double phase;
    /** The table of the bed cycle that ends within the next booking; null where none does. */
    private Table ended;
    /** What the beds' energy has over that of the held moles as gas at the tail's temperature, J. */
    private double reservoir;
    /** The share of the last booking's product that the bed cycle which ended in it made, and whether that one's leaves with the feed's heat. */
    private double endedProduct;
    private boolean endedAtFeed;

    /** A new unit: it holds nothing. {@code bedVolume} is one bed's, m3 ({@link SwingBed#volume}). */
    public SwingSequencer(Program program, double bedVolume, int compounds) {
        this(program, bedVolume, new double[compounds]);
    }

    /** A unit that holds {@code holdup} (mol by compound) and has no bed cycle: a new one, or one whose saved form is lost. */
    public SwingSequencer(Program program, double bedVolume, double[] holdup) {
        if (!(bedVolume > 0)) throw new IllegalArgumentException("a bed of " + bedVolume + " m3");
        this.program = program;
        this.bedVolume = bedVolume;
        this.holdup = holdup.clone();
        compounds = holdup.length;
        before = new double[compounds];
        target = new double[compounds];
        taken = new double[compounds];
    }

    /** The sequencer {@link #saved} was taken of, with the holdup it had then: it runs on to the bit. */
    public static SwingSequencer restore(double bedVolume, double[] holdup, Saved saved) {
        if (saved.taken.length != holdup.length) throw new IllegalArgumentException("a holdup of " + holdup.length + " compounds, a sequencer of " + saved.taken.length);
        var s = new SwingSequencer(saved.program, bedVolume, holdup);
        s.pending = saved.pending;
        System.arraycopy(saved.before, 0, s.before, 0, s.compounds);
        System.arraycopy(saved.taken, 0, s.taken, 0, s.compounds);
        s.takenSeconds = saved.takenSeconds;
        s.kelvin = saved.kelvin;
        s.table = saved.table;
        s.eq = saved.eq;
        s.phase = saved.phase;
        s.ended = saved.ended;
        s.reservoir = saved.reservoir;
        return s;
    }

    /** What {@link #restore} needs besides {@link #holdup}. */
    public Saved saved() {
        return new Saved(program, pending, before.clone(), taken.clone(), takenSeconds, kelvin, table, eq, phase, ended, reservoir);
    }

    /**
     * Sets, before the first bed cycle, the reservoir (J) the unit starts from: what its energy has over its holdup as gas at the
     * molar enthalpy of the first feed it books. Until a feed comes it is 0, and nothing is booked that would read it.
     *
     * <p>A new unit holds nothing and starts from 0. One whose saved form is lost, or whose beds changed, starts from what its old beds
     * stored, a constant that stays in the unit's energy and in the reservoir alike and so cancels where the tail is booked: the tail goes
     * on without a step. The new model bed starts clean and gives off its heat of adsorption again, so each such start leaves the unit's
     * energy lower by one set of beds' store in the end.
     *
     * <p>The held gas may be valued at the feed's molar enthalpy because the network's energies are on the sensible datum (no formation
     * enthalpies): gases near the ambient temperature are worth nearly the same a mole, whatever they are.
     */
    public void starts(double reservoir) {
        if (table != null) throw new IllegalStateException("a bed cycle has started");
        this.reservoir = reservoir;
    }

    /** Sets the program from the next bed cycle on; the last one set counts. */
    public void program(Program next) {
        pending = next.equals(program) ? null : next;
    }

    /** The program in force. */
    public Program program() {
        return program;
    }

    /** The changed program that waits for the next bed cycle; null for none. */
    public Program pending() {
        return pending;
    }

    /**
     * True when the next bed cycle starts within the engine cycle that takes {@code f} (mol by compound) in {@code engineSeconds}:
     * {@link #request} and {@link #start} (or {@link #again}) come before {@link #book}.
     */
    public boolean due(double[] f, double engineSeconds) {
        return table == null || ended == null && phase + table.step(sum(f), engineSeconds) > 1;
    }

    /**
     * The bed cycle to solve now. {@code f} is what the unit takes in this engine cycle (mol by compound, not nothing) and
     * {@code feedKelvin} its temperature: the first bed cycle is solved on them, the later ones on the mean of what was taken
     * since the last. It is made on the changed program where one waits. Changes nothing a booking reads.
     */
    public Request request(double[] f, double engineSeconds, double feedKelvin) {
        var program = pending != null ? pending : this.program;
        asked = program;
        boolean known = takenSeconds > 0;
        double[] from = known ? taken : f;
        double all = sum(from), t = known ? kelvin : feedKelvin, flow = all / (known ? takenSeconds : engineSeconds);
        if (!(all > 0)) throw new IllegalArgumentException("a bed cycle needs feed");
        double[] shares = new double[compounds];
        for (int i = 0; i < compounds; i++) shares[i] = from[i] / all;
        int beds = program.beds, equalizations = program.equalizations;
        double adsorption = program.adsorptionSeconds, volume = Double.NaN;
        if (program.mode == StepMode.FEED_VOLUME) {
            volume = adsorptionSeconds(beds, equalizations, program.volumes, program.high, bedVolume, flow, t);
            adsorption = ranged(volume);
        }
        return new Request(new Feed(flow, shares, t), new SwingSettings(beds, equalizations, adsorption, program.purge, program.high, program.low), volume,
                eq != null && eq.length == equalizations ? eq : null, table == null);
    }

    /** {@code seconds} within the sequencer's shortest and longest step. */
    private static double ranged(double seconds) {
        return Math.max(SHORTEST_STEP, Math.min(LONGEST_STEP, seconds));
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

    /** Starts the bed cycle on its solved result, with the program its {@link #request} was made on. */
    public void start(SwingCycle.Result r) {
        begin();
        if (asked != null) {
            if (asked.equals(pending)) pending = null;
            else if (!asked.equals(program) && pending == null) pending = program; // set back while the cycle was solved
            program = asked;
            asked = null;
        }
        double fedAll = sum(r.fed());
        if (table == null) System.arraycopy(holdup, 0, before, 0, compounds);
        double[] yield = new double[compounds];
        for (int i = 0; i < compounds; i++) yield[i] = fedAll > 0 ? Math.max(0, r.product()[i]) / fedAll : 0;
        table = new Table(program.mode, yield, r.held().clone(), r.cycleSeconds(), fedAll * r.cycleSeconds(), r.productKelvin(), r.reservoir(), r.reservoir() - (table == null ? 0 : table.reservoir));
        eq = r.eq().clone();
    }

    /**
     * The bed cycle in force runs once more on its table: its solve was refused. A program that waits still waits.
     *
     * <p>A repeated bed cycle is a frozen bed. It makes the same product and holds what it held, so nothing more is adsorbed, and a bed
     * that adsorbs nothing more gives off no more heat: it stores what it stored (a rise of 0), and its product leaves with the feed's
     * heat ({@link #productAtFeed}). The energy then says what the moles say for as long as the refusals last. The reservoir standing
     * alone would not do: the table's own product, warm in a start, would go on leaving and the tail gas would pay for its heat.
     */
    public void again() {
        if (table == null) throw new IllegalStateException("no bed cycle has started");
        asked = null;
        begin();
        table = new Table(table.mode, table.yield, table.held, table.cycleSeconds, table.perCycle, Double.NaN, table.reservoir, 0);
    }

    /** The bed cycle in force, if there is one, ends within the next booking: the next one starts from what its table holds. */
    private void begin() {
        ended = table;
        if (table != null) System.arraycopy(table.held, 0, before, 0, compounds);
        Arrays.fill(taken, 0);
        takenSeconds = 0;
    }

    /**
     * Books one engine cycle: takes {@code f} (mol by compound, not nothing) at {@code feedKelvin} and writes the product and
     * the tail, mol by compound. The unit moves toward what the table's beds hold over the bed cycle; the tail is the rest.
     *
     * <p>Feed is booked by the table of the bed cycle it falls in; an engine cycle that spans two bed cycles is split by its share
     * of each. The new cycle's part stops at that cycle's own end, where it is as long as an engine cycle or shorter: the next one
     * starts with the next engine cycle.
     *
     * <p>The reservoir changes because feed is adsorbed and the beds are pressurized with it, so its change goes with the feed taken, as
     * the product's heat does: a bed cycle that takes a share of the feed it was solved on moves it by that share of the model's rise,
     * and the tail keeps the model's temperature at any feed. Only the changes count: the level cancels against the unit's energy.
     */
    public void book(double[] f, double engineSeconds, double feedKelvin, double[] product, double[] tail) {
        if (table == null) throw new IllegalStateException("no bed cycle has started");
        double all = sum(f), old = 0, oldMade = 0, newMade = 0; // old: the share of this engine cycle before the bed cycle that ends in it does
        if (ended != null) {
            double left = 1 - phase, step = ended.step(all, engineSeconds);
            old = step > left ? left / step : 1;
            phase = 0;
        }
        phase = Math.min(1, phase + (1 - old) * table.step(all, engineSeconds));
        for (int i = 0; i < compounds; i++) {
            target[i] = before[i] + phase * (table.held[i] - before[i]);
            double have = holdup[i] + f[i], byOld = ended == null ? 0 : old * ended.yield[i], byNew = (1 - old) * table.yield[i];
            oldMade += byOld;
            newMade += byNew;
            product[i] = Math.min((byOld + byNew) * all, have);
            tail[i] = Math.max(0, have - product[i] - target[i]);
            holdup[i] = have - product[i] - tail[i];
            taken[i] += f[i];
        }
        endedProduct = oldMade > 0 ? oldMade / (oldMade + newMade) : 0;
        endedAtFeed = ended != null && Double.isNaN(ended.productKelvin);
        reservoir += (1 - old) * all / table.perCycle * table.rise + (ended == null ? 0 : old * all / ended.perCycle * ended.rise);
        ended = null;
        takenSeconds += engineSeconds;
        kelvin = feedKelvin;
    }

    /** The share of the last booking's product that the bed cycle which ended in it made: 0 where none did. */
    public double endedProduct() {
        return endedProduct;
    }

    /** Whether the product of the bed cycle in force leaves with the feed's molar enthalpy: a repeated bed cycle's ({@link #again}). */
    public boolean productAtFeed() {
        return table != null && Double.isNaN(table.productKelvin);
    }

    /** {@link #productAtFeed} of the bed cycle that ended in the last booking; false where none did. */
    public boolean endedProductAtFeed() {
        return endedAtFeed;
    }

    /** What the beds' energy has over that of the held moles as gas at the tail's temperature, J ({@link SwingCycle.Result#reservoir}). */
    public double reservoir() {
        return reservoir;
    }

    /** What the unit holds, mol by compound: a copy. */
    public double[] holdup() {
        return holdup.clone();
    }

    /** The table in force; null before the first bed cycle. */
    public Table table() {
        return table;
    }

    /** The place in the bed cycle, 0 to 1. */
    public double phase() {
        return phase;
    }

    /** Whether the bed cycle in force is at the longest step because its feed is too small for the volume asked. */
    public boolean longest() {
        return at(LONGEST_STEP);
    }

    /** Whether the bed cycle in force is at the shortest step because its feed is too large for the volume asked. */
    public boolean shortest() {
        return at(SHORTEST_STEP);
    }

    private boolean at(double seconds) {
        return table != null && program.mode == StepMode.FEED_VOLUME && table.cycleSeconds == CycleChart.cycleSeconds(program.beds, program.equalizations, seconds);
    }

    /** The bed cycle in force, s; NaN before the first. */
    public double cycleSeconds() {
        return table == null ? Double.NaN : table.cycleSeconds;
    }

    /** The product's temperature in the bed cycle in force, K; NaN before the first and without product. */
    public double productKelvin() {
        return table == null ? Double.NaN : productAtFeed() ? kelvin : table.productKelvin;
    }
}
