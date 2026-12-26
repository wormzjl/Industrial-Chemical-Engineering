package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.state.SolidInventory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * A gas purifier unit (batch 2026-12-23-test-world-hydroprocessing, PG): a fact, keyed by the adsorber set's identity. One account a
 * nozzle, in {@link PurifierCut.Nozzle} order; the unit itself holds no fluid. Its {@code charge}: the adsorbent
 * in its beds ({@link AdsorberCharge}). Its {@code holdup}: what the beds hold of the gas; nothing fills it yet. {@code state}: its
 * cycle's engine state, saved apart from the facts and dropped on any mismatch; null for none.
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

    /** What the beds hold, gas and adsorbed: mol on the accounts' list and its energy, J; {@link #NONE}, on no list, for nothing. */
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

    /** The next cycle's tick, the feed the table in force was asked on (null: none; a table is a pure function of it), and the accounts' logs. */
    public record State(long nextCycle, Saved inForce, List<Entry> logs) {
        public State {
            logs = List.copyOf(logs);
        }
    }

    /** A table's job on the world list: the feed's moles, energy and inert solids, the product's pressure and the search's first temperature. */
    public record Saved(double[] moles, double energy, SolidInventory solids, double pressure, double guess) {
        public Saved {
            moles = moles.clone();
            Objects.requireNonNull(solids);
        }

        @Override public double[] moles() {
            return moles.clone();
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

    @Override public List<DesalterUnit.Held> holdings() {
        return accounts;
    }

    @Override public PurifierUnit withLogs(List<Entry> logs) {
        return state == null ? this : withState(new State(state.nextCycle(), state.inForce(), logs));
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
