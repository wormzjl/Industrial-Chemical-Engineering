package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import java.util.*;

/**
 * A trickle-bed reactor unit: a fact, keyed by the reactor vessel's identity. One account per nozzle, in {@link ReactorCut.Nozzle} order: what left an island at
 * the nozzle and has not yet entered the bed (an inlet), or what left the bed and has not yet entered the next island (the
 * effluent). The bed holds no fluid: a cycle takes the inlets and credits the effluent.
 * Then each zone's catalyst, top first: its mass, kg (a bulk solid), the design it is (one interned
 * instance shared by every zone and reactor that holds it, {@link CatalystDesigns}) and its one state. Moles on
 * the world list, tags by id. {@code state}: the cycle's engine state ({@link State}), saved apart from the facts and dropped
 * on any mismatch; null for none.
 *
 * <p>What a reactor holds in memory: these facts, its cycle state (a job's inputs, a few scalars, its accounts'
 * mass logs) and its cycle's table and readings (on {@link ReactorOperation}). Shared data goes by reference; the solve's
 * working arrays are the worker's.
 */
public record ReactorUnit(long id, List<DesalterUnit.Held> accounts, List<Zone> zones, State state) implements LoggedUnitCut.Unit<ReactorCut.Nozzle, ReactorUnit.Entry, ReactorUnit> {
    /**
     * A zone's catalyst: its mass, kg; its design (null with none); its state (null with none). A zone with no catalyst passes
     * its stream.
     */
    public record Zone(double catalystKilograms, CatalystDesign design, CatalystState state) {
        public static final Zone EMPTY = new Zone(0, null, null);

        public Zone {
            if (!(catalystKilograms >= 0) || Double.isInfinite(catalystKilograms)) throw new IllegalArgumentException("A reactor zone's catalyst mass is not negative and finite");
            if (catalystKilograms > 0 && (design == null || state == null)) throw new IllegalArgumentException("A reactor zone's catalyst has a design and a state");
        }

        /** Whether the zone holds catalyst. */
        public boolean holds() {
            return catalystKilograms > 0;
        }
    }

    /**
     * The cycle's engine state: the next cycle's tick; the job of the table in force and of each table in flight
     * (a table is a pure function of its job: a load solves each again and applies it at the same tick; no table is saved);
     * the tick of the last request (the bands space them); and each nozzle's log of the masses that entered and left
     * its account (the effluent's last credit whole), back to the earliest tick its readers can still ask.
     */
    public record State(long nextCycle, Job inForce, List<Job> pending, long lastAsked, List<Entry> logs) {
        public State {
            pending = List.copyOf(pending);
            logs = List.copyOf(logs);
        }
    }

    /**
     * A table's job as asked at {@code tick}, applying at {@code applyAt}: its compounds (the solve's axis), what the three
     * inlets gave over the last cycle as flows on those compounds (mol/s, tags kg/s by id, W), the quench of each distributor
     * at its take, each zone's catalyst as it stood, the outlet set and each distributor's quench set as they stood, and the
     * hours a zone's deposit is laid over.
     */
    public record Job(long tick, long applyAt, List<String> compounds, Flow feed, Flow hydrogen, List<Flow> quench, List<Zone> zones, double outletSet,
                      double[] quenchSets, double stepHours) {
        public Job {
            quenchSets = quenchSets.clone();
            compounds = List.copyOf(compounds);
            quench = List.copyOf(quench);
            zones = List.copyOf(zones);
            Objects.requireNonNull(feed);
            Objects.requireNonNull(hydrogen);
            int n = compounds.size();
            if (feed.moles().length != n || hydrogen.moles().length != n || quench.stream().anyMatch(q -> q.moles().length != n))
                throw new IllegalArgumentException("A saved reactor job on another list");
            if (applyAt < tick || !(outletSet > 0) || !(stepHours > 0) || quenchSets.length != quench.size()) throw new IllegalArgumentException("Invalid reactor job");
        }

        @Override public double[] quenchSets() {
            return quenchSets.clone();
        }
    }

    /** A flow on a job's compounds: mol/s, tags kg/s by id (null: none stated), W. */
    public record Flow(double[] moles, AccountTags tags, double energy) {
        public Flow {
            moles = moles.clone();
            for (double x : moles) if (!(x >= 0) || Double.isInfinite(x)) throw new IllegalArgumentException("Invalid reactor flow");
            if (!Double.isFinite(energy)) throw new IllegalArgumentException("Invalid reactor flow energy");
        }

        @Override public double[] moles() {
            return moles.clone();
        }
    }

    /**
     * One booking of a nozzle's account (state): an arrival into it or a gift out of it over online ticks {@code start} to
     * {@code end} (a cycle's take or credit is at one tick), by its mass. A reader asks a mass as of an earlier tick, or a rate;
     * the composition is read from the account itself ({@link ReactorCut}). The last credit to the effluent keeps its {@code moles} on the
     * world list, energy, inert solids and tags too: the outlet gives the credits in their order ({@link UnitCut#give}). For any other
     * booking, and one saved before batch 2026-12-23-test-world-hydroprocessing, they are null.
     */
    public record Entry(ReactorCut.Nozzle nozzle, long start, long end, boolean arrival, double mass, double[] moles, double energy, SolidInventory solids, AccountTags tags)
            implements LoggedUnitCut.Booking<ReactorCut.Nozzle> {
        public Entry {
            Objects.requireNonNull(nozzle);
            Objects.requireNonNull(solids);
            moles = moles == null ? null : moles.clone();
            if (end < start || !(mass >= 0) || Double.isInfinite(mass) || !Double.isFinite(energy)) throw new IllegalArgumentException("Invalid reactor booking");
        }

        public Entry(ReactorCut.Nozzle nozzle, long start, long end, boolean arrival, double mass) {
            this(nozzle, start, end, arrival, mass, null, 0, SolidInventory.EMPTY, null);
        }

        @Override public double[] moles() {
            return moles == null ? null : moles.clone();
        }
    }

    public ReactorUnit {
        accounts = List.copyOf(accounts);
        zones = List.copyOf(zones);
        if (id <= 0 || accounts.size() != ReactorCut.Nozzle.values().length) throw new IllegalArgumentException("A reactor unit has one account per nozzle");
        if (zones.isEmpty() || zones.size() > com.wormzjl.icheme.science.reactor.ReactorDesign.MOST_ZONES) throw new IllegalArgumentException("A reactor unit has one to four zones");
        int width = accounts.getFirst().account().moles().length;
        for (var h : accounts) if (h.account().moles().length != width || h.tags() != null && !h.tags().on(width)) throw new IllegalArgumentException("Reactor accounts on one axis");
    }

    /** A unit whose accounts are empty, on a list of {@code components}, with {@code zones} empty zones. */
    static ReactorUnit empty(long id, int components, int zones) {
        var list = new ArrayList<DesalterUnit.Held>();
        for (var ignored : ReactorCut.Nozzle.values()) list.add(DesalterUnit.Held.empty(components));
        return new ReactorUnit(id, list, Collections.nCopies(zones, Zone.EMPTY), null);
    }

    @Override public DesalterUnit.Held held(ReactorCut.Nozzle nozzle) {
        return accounts.get(nozzle.ordinal());
    }

    @Override public ReactorUnit with(ReactorCut.Nozzle nozzle, DesalterUnit.Held held) {
        var list = new ArrayList<>(accounts);
        list.set(nozzle.ordinal(), held);
        return new ReactorUnit(id, list, zones, state);
    }

    ReactorUnit withZones(List<Zone> value) {
        return new ReactorUnit(id, accounts, value, state);
    }

    @Override public ReactorUnit withLogs(List<Entry> logs) {
        return state == null ? this : withState(new State(state.nextCycle(), state.inForce(), state.pending(), state.lastAsked(), logs));
    }

    ReactorUnit withState(State value) {
        return new ReactorUnit(id, accounts, zones, value);
    }

    /** The accounts: every place the unit holds fluid, for the world's totals (the catalyst's holdings are its facts', outside the fluid books). */
    @Override public List<DesalterUnit.Held> holdings() {
        return accounts;
    }
}
