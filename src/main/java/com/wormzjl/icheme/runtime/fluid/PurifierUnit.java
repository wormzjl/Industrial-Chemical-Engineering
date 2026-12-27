package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.adsorption.AdsorbentBed;
import com.wormzjl.icheme.science.adsorption.SwingJob;
import com.wormzjl.icheme.science.adsorption.SwingSequencer;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.plant.column.ColumnCycle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;

/**
 * A gas purifier unit (batch 2026-12-23-test-world-hydroprocessing, PG): a fact, keyed by the adsorber set's identity. One account a
 * nozzle, in {@link PurifierCut.Nozzle} order. Its {@code charge}: the adsorbent in its beds ({@link AdsorberCharge}). Its
 * {@code holdup}: what the beds hold of the gas, written by every cycle ({@link PurifierOperation}). {@code state}: its cycle's
 * engine state, saved apart from the facts and dropped on any mismatch; null for none.
 */
public record PurifierUnit(long id, List<DesalterUnit.Held> accounts, Charge charge, Holdup holdup, State state) implements LoggedUnitCut.Unit<PurifierCut.Nozzle, PurifierUnit.Entry, PurifierUnit> {
    /** The adsorbent of the whole set, each bed a share: its record's id and its mass, kg; {@link #NONE} for an uncharged set. */
    public record Charge(String adsorbent, double kilograms) {
        public static final Charge NONE = new Charge("", 0);

        public Charge {
            Objects.requireNonNull(adsorbent);
            if (!(kilograms >= 0) || Double.isInfinite(kilograms) || adsorbent.isEmpty() && kilograms > 0) throw new IllegalArgumentException("Invalid adsorbent charge " + kilograms + " kg of '" + adsorbent + "'");
        }

        /** Whether the set holds adsorbent. */
        public boolean holds() {
            return kilograms > 0;
        }
    }

    /** What the beds hold, gas and adsorbed: mol on the accounts' list, and the beds' energy, J: all that came in less all that left, so the
     * held gas's with what the beds store beside it ({@code SwingSequencer.reservoir}: the adsorbent's heat, less the heat of adsorption and the
     * pressure's work); {@link #NONE}, on no list, for nothing. */
    public record Holdup(double[] moles, double energy) {
        public static final Holdup NONE = new Holdup(new double[0], 0);

        public Holdup {
            moles = moles.clone();
            for (double n : moles) if (!(n >= 0) || Double.isInfinite(n)) throw new IllegalArgumentException("Invalid purifier holdup");
            if (!Double.isFinite(energy) || moles.length == 0 && energy != 0) throw new IllegalArgumentException("Invalid purifier holdup energy");
        }

        @Override public double[] moles() {
            return moles.clone();
        }

        @Override public boolean equals(Object o) {
            return o instanceof Holdup h && Arrays.equals(moles, h.moles) && Double.compare(energy, h.energy) == 0;
        }

        @Override public int hashCode() {
            return 31 * Arrays.hashCode(moles) + Double.hashCode(energy);
        }
    }

    /** The next cycle's tick, the bed cycle in force (null: none, and the next one starts on a new model bed), and the accounts' logs. */
    public record State(long nextCycle, Swing swing, List<Entry> logs) {
        public State {
            logs = List.copyOf(logs);
        }
    }

    /**
     * What a set's bed cycles are computed for: the adsorbent's record and its revision, the beds with their inside diameter and
     * the adsorbent's height in them, m, and the gases the model holds: the record's on the world's list, in its order. A bed
     * cycle of another basis is worth nothing.
     */
    public record Basis(String adsorbent, String revision, int beds, double diameter, double height, List<String> held) {
        public Basis {
            Objects.requireNonNull(adsorbent);
            Objects.requireNonNull(revision);
            held = List.copyOf(held);
            if (beds < 2 || !(diameter > 0) || !(height > 0) || held.isEmpty()) throw new IllegalArgumentException("Invalid adsorber beds");
        }

        /** One bed's volume, m3, as the model bed counts it. */
        double volume() {
            return Math.PI * diameter * diameter / 4 * height;
        }
    }

    /**
     * The bed cycle in force: its basis, the sequencer, where the model bed stands and the cycle's readings; the product's share
     * of the feed by its table ({@code share}, by mass) and the feed's mass per mole of held gas, kg ({@code kilograms}), both of
     * the last cycle's feed; the product's molar enthalpy, J/mol, of the bed cycle before ({@code endedEnthalpy}).
     */
    public record Swing(Basis basis, SwingSequencer.Saved sequencer, SwingJob.Profile profile, SwingJob.Readings readings, double share, double kilograms, double endedEnthalpy) {
        public Swing {
            Objects.requireNonNull(basis);
            Objects.requireNonNull(readings);
            int n = basis.held.size();
            if (sequencer.table() == null || sequencer.before().length != n || profile.kelvin().length != AdsorbentBed.CELLS || profile.gas().length != n * AdsorbentBed.CELLS
                    || !(share >= 0 && share <= 1) || !(kilograms >= 0) || !Double.isFinite(endedEnthalpy)) throw new IllegalArgumentException("Invalid saved bed cycle");
        }
    }

    /** One booking of a nozzle's account, as {@link DesalterUnit.Entry}. */
    public record Entry(PurifierCut.Nozzle nozzle, long start, long end, boolean arrival, double[] moles, double energy, SolidInventory solids, AccountTags tags, double mass)
            implements LoggedUnitCut.Booking<PurifierCut.Nozzle> {
        public Entry {
            Objects.requireNonNull(nozzle);
            moles = moles.clone();
            Objects.requireNonNull(solids);
            if (end < start) throw new IllegalArgumentException("A purifier booking ends before it starts");
        }

        @Override public double[] moles() {
            return moles.clone();
        }
    }

    public PurifierUnit {
        accounts = List.copyOf(accounts);
        Objects.requireNonNull(charge);
        if (id <= 0 || accounts.size() != PurifierCut.Nozzle.values().length) throw new IllegalArgumentException("A purifier unit has one account per nozzle");
        int width = accounts.getFirst().account().moles().length;
        for (var h : accounts)
            if (h.account().moles().length != width || h.tags() != null && !h.tags().on(width)) throw new IllegalArgumentException("Purifier accounts on one axis");
        int held = holdup.moles.length;
        if (held != 0 && held != width) throw new IllegalArgumentException("A purifier's holdup on its accounts' axis");
    }

    /** An uncharged unit whose beds hold nothing. */
    public PurifierUnit(long id, List<DesalterUnit.Held> accounts, State state) {
        this(id, accounts, Charge.NONE, Holdup.NONE, state);
    }

    /** A unit whose accounts are empty, on a list of {@code components}. */
    static PurifierUnit empty(long id, int components) {
        var list = new ArrayList<DesalterUnit.Held>();
        for (var ignored : PurifierCut.Nozzle.values()) list.add(DesalterUnit.Held.empty(components));
        return new PurifierUnit(id, list, null);
    }

    @Override public DesalterUnit.Held held(PurifierCut.Nozzle nozzle) {
        return accounts.get(nozzle.ordinal());
    }

    @Override public PurifierUnit with(PurifierCut.Nozzle nozzle, DesalterUnit.Held held) {
        var list = new ArrayList<>(accounts);
        list.set(nozzle.ordinal(), held);
        return new PurifierUnit(id, list, charge, holdup, state);
    }

    /** The accounts, and what the beds hold as one more: it carries no solids and none of the feed's contents, which leave with the tail gas. */
    @Override public List<DesalterUnit.Held> holdings() {
        if (holdup.moles.length == 0) return accounts;
        var all = new ArrayList<>(accounts);
        all.add(new DesalterUnit.Held(new ColumnCycle.Account(holdup.moles(), holdup.energy()), SolidInventory.EMPTY, new AccountTags(new TreeMap<>())));
        return all;
    }

    @Override public PurifierUnit withLogs(List<Entry> logs) {
        return state == null ? this : withState(new State(state.nextCycle(), state.swing(), logs));
    }

    PurifierUnit withState(State value) {
        return new PurifierUnit(id, accounts, charge, holdup, value);
    }

    PurifierUnit withCharge(Charge value) {
        return new PurifierUnit(id, accounts, value, holdup, state);
    }

    PurifierUnit withHoldup(Holdup value) {
        return new PurifierUnit(id, accounts, charge, value, state);
    }
}
