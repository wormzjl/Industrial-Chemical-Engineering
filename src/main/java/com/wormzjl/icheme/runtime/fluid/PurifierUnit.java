package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.state.SolidInventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A gas purifier unit (batch 2026-12-23-test-world-hydroprocessing, PG): a fact, keyed by the adsorber set's identity. One account a
 * nozzle, in {@link PurifierCut.Nozzle} order; the unit itself holds no fluid. {@code state}: its cycle's engine state, saved apart
 * from the facts and dropped on any mismatch; null for none.
 */
public record PurifierUnit(long id, List<DesalterUnit.Held> accounts, State state) implements LoggedUnitCut.Unit<PurifierCut.Nozzle, PurifierUnit.Entry, PurifierUnit> {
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
        if (id <= 0 || accounts.size() != PurifierCut.Nozzle.values().length) throw new IllegalArgumentException("A purifier unit has one account per nozzle");
        int width = accounts.getFirst().account().moles().length;
        for (var h : accounts)
            if (h.account().moles().length != width || h.tags() != null && !h.tags().on(width)) throw new IllegalArgumentException("Purifier accounts on one axis");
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
        return new PurifierUnit(id, list, state);
    }

    @Override public List<DesalterUnit.Held> holdings() {
        return accounts;
    }

    @Override public PurifierUnit withLogs(List<Entry> logs) {
        return state == null ? this : withState(new State(state.nextCycle(), state.inForce(), logs));
    }

    PurifierUnit withState(State value) {
        return new PurifierUnit(id, accounts, value);
    }
}
