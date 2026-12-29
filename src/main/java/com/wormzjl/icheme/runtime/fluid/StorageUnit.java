package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.plant.column.ColumnCycle;
import com.wormzjl.icheme.science.solute.TagModel;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * A storage tank's unit (batch 2026-12-25-amine-absorption, {@code STORAGE_CUT_PLAN.md}): a fact, keyed by the tank's identity. Its {@code contents}, one
 * mixed holdup on the world list (its internal energy its inert solids' with its fluid's, as a vessel's), are the account of every nozzle: what a line
 * brings is in them at its booking, and what one takes leaves them there, so nothing stands between the tank and its lines. {@code state}: its cycle's
 * engine state, saved apart from the facts and dropped on any mismatch; null for none.
 */
public record StorageUnit(long id, DesalterUnit.Held contents, @Nullable State state) implements LoggedUnitCut.Unit<StorageCut.Nozzle, StorageUnit.Entry, StorageUnit> {
    /**
     * The cycle's engine state: the next cycle's tick; the job of the table in force and of the one in flight (a table is a pure function of its job, so
     * a load solves each again and saves none); the head over the foot as the last cycle left it, Pa; what each nozzle may still give, in
     * {@link StorageCut.Nozzle} order (an inlet's empty); what the last cycle vented and spilled, kg; and each nozzle's log of masses.
     */
    public record State(long nextCycle, @Nullable Saved inForce, @Nullable Saved pending, double head, List<DesalterUnit.Held> allotted, double vented, double spilled, List<Entry> logs) {
        public State {
            allotted = List.copyOf(allotted);
            logs = List.copyOf(logs);
            if (allotted.size() != StorageCut.Nozzle.values().length) throw new IllegalArgumentException("A tank's state has one allotment a nozzle");
            if (!(head >= 0) || !(vented >= 0) || !(spilled >= 0) || Double.isInfinite(head + vented + spilled)) throw new IllegalArgumentException("Invalid tank state");
        }
    }

    /** A table's job as asked at {@code tick}, applying at {@code applyAt}: its contents on {@code compounds}. */
    public record Saved(long tick, long applyAt, List<String> compounds, double[] moles, double energy, SolidInventory solids, @Nullable AccountTags tags, double temperatureGuess) {
        public Saved {
            compounds = List.copyOf(compounds);
            moles = moles.clone();
            Objects.requireNonNull(solids);
            if (moles.length != compounds.size()) throw new IllegalArgumentException("A saved tank job on another list");
        }

        @Override public double[] moles() {
            return moles.clone();
        }
    }

    /** One booking at a nozzle (state): an arrival or a gift over online ticks {@code start} to {@code end}, its mass alone, kg. */
    public record Entry(StorageCut.Nozzle nozzle, long start, long end, boolean arrival, double mass) implements LoggedUnitCut.Booking<StorageCut.Nozzle> {
        public Entry {
            Objects.requireNonNull(nozzle);
            if (end < start) throw new IllegalArgumentException("A tank's booking ends before it starts");
        }
    }

    public StorageUnit {
        Objects.requireNonNull(contents);
        int width = contents.account().moles().length;
        if (id <= 0 || contents.tags() != null && !contents.tags().on(width)) throw new IllegalArgumentException("Invalid storage unit");
        if (state != null) for (var h : state.allotted()) if (h.account().moles().length != width) throw new IllegalArgumentException("A tank's allotments on its contents' axis");
    }

    /** A tank that holds nothing, on a list of {@code components}. */
    static StorageUnit empty(long id, int components) {
        return new StorageUnit(id, DesalterUnit.Held.empty(components), null);
    }

    /** The unit of a tank placed holding {@code node}'s inventory ({@link StartingCharge}). */
    static StorageUnit placed(PassiveNetwork.Reservoir node, TagModel axis) {
        var held = node.inventory();
        var tags = held.tags() == null ? null : AccountTags.of(held.tags(), null, axis);
        return new StorageUnit(node.id(), new DesalterUnit.Held(new ColumnCycle.Account(held.moles(), held.internalEnergy()), held.solids(), tags), null);
    }

    /** The contents, whichever nozzle asks. */
    @Override public DesalterUnit.Held held(StorageCut.Nozzle nozzle) {
        return contents;
    }

    @Override public StorageUnit with(StorageCut.Nozzle nozzle, DesalterUnit.Held held) {
        return withContents(held);
    }

    StorageUnit withContents(DesalterUnit.Held value) {
        return new StorageUnit(id, value, state);
    }

    StorageUnit withState(@Nullable State value) {
        return new StorageUnit(id, contents, value);
    }

    @Override public StorageUnit withLogs(List<Entry> logs) {
        return state == null ? this : withState(new State(state.nextCycle(), state.inForce(), state.pending(), state.head(), state.allotted(), state.vented(), state.spilled(), logs));
    }

    /** This unit with {@code value} as what {@code nozzle} may still give; itself where its cycle has not run. */
    StorageUnit withAllotted(StorageCut.Nozzle nozzle, DesalterUnit.Held value) {
        if (state == null) return this;
        var list = new ArrayList<>(state.allotted());
        list.set(nozzle.ordinal(), value);
        return withState(new State(state.nextCycle(), state.inForce(), state.pending(), state.head(), list, state.vented(), state.spilled(), state.logs()));
    }

    /** The contents: every place the unit holds material, for the world's totals. */
    @Override public List<DesalterUnit.Held> holdings() {
        return List.of(contents);
    }
}
