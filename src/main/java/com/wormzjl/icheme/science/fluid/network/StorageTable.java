package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.solver.SparseNewton;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * A storage tank's table (batch 2026-12-25-amine-absorption, {@code STORAGE_CUT_PLAN.md} section 2): the one property call of a tank's cycle, made on a
 * worker. It states the tank's contents at the atmosphere over them and their own internal energy ({@link HoldupTable}), after the exchange every vessel
 * of a network makes at an interval's start ({@link SoluteExchange}: its water's ions, its salts, its solids, its accounts, its cracked mass). So a tank
 * settles what flows into it as the network vessel it stands for would. The laws of what leaves an open vessel are here too, for the cycle's
 * arithmetic: {@link OpenVessel}'s.
 *
 * Pure: no world, no network state, no Minecraft type. The model is the one the contents are on, their own compound list.
 */
public final class StorageTable {
    private StorageTable() {
    }

    /** Why a table was refused. */
    public static final String EMPTY = "empty", NO_FLASH = "no flash", UNSETTLED = "unsettled";

    /** The node a table's one vessel stands at. */
    private static final long NODE = 1;

    /**
     * What a table is solved from: the contents (moles on the model's list, internal energy U on the network's datum, J, inert solids, tags or null for
     * their default contents), a temperature to start from, K, and the tank: its floor's height in the world, block y, its fill height, m, and its shape.
     */
    public record Job(double[] moles, double energy, SolidInventory solids, @Nullable TagSet tags, double temperatureGuess, double floor, double levelHeight, VesselGeometry geometry) {
        public Job {
            moles = moles.clone();
            for (double n : moles) if (!(n >= 0) || Double.isInfinite(n)) throw new IllegalArgumentException("Invalid tank contents");
            Objects.requireNonNull(solids);
            Objects.requireNonNull(geometry);
            if (!Double.isFinite(energy) || !Double.isFinite(floor) || !(temperatureGuess > 0) || !Double.isFinite(temperatureGuess) || !(levelHeight > 0) || !Double.isFinite(levelHeight))
                throw new IllegalArgumentException("Invalid tank job");
        }

        @Override public double[] moles() {
            return moles.clone();
        }
    }

    /** A table's outcome: a {@link Table}, or {@link Refused}. */
    public sealed interface Outcome permits Table, Refused {
    }

    /** No table: the contents are empty, or their state was not found (a capability limit; the cycle keeps its last table). */
    public record Refused(String reason) implements Outcome {
        public Refused {
            Objects.requireNonNull(reason);
        }
    }

    /**
     * A solved table. {@code state}: the contents after their exchange, at the atmosphere over them, solids included; their {@code phases}, on {@code moles},
     * mol. {@code change}: what the exchange made of the contents asked; null where it moved nothing. {@code waterBelow}: whether the water is the lower
     * of two liquids. {@code pH}: its free water's, NaN for none.
     */
    public record Table(FluidThermodynamics.State state, double[] moles, HoldupTable.Phases phases, @Nullable Change change, boolean waterBelow, double pH) implements Outcome {
        public Table {
            Objects.requireNonNull(state);
            Objects.requireNonNull(phases);
        }

        /** The contents' temperature, K. */
        public double temperature() {
            return state.temperature();
        }

        /** The contents' pressure, Pa. */
        public double pressure() {
            return state.pressure();
        }
    }

    /**
     * What an exchange changed, each value after less before: moles by component, J, kg by tag and carrier (null: no tags), and the solids it made and
     * took.
     */
    public record Change(double[] moles, double energy, double @Nullable [][] tags, SolidInventory gained, SolidInventory lost) {
    }

    /** The pressure over the liquid of a tank whose floor stands at {@code floor}, block y, with a fill height of {@code levelHeight} m, Pa. */
    public static double surface(double floor, double levelHeight) {
        return PassiveNetwork.wallAmbient(floor, levelHeight, true);
    }

    /** The table of {@code job} on {@code model}, the contents' own list; {@code checkpoint} as for a flash. */
    public static Outcome solve(FluidThermodynamics model, Job job, Runnable checkpoint) {
        double[] asked = job.moles();
        if (asked.length != model.componentCount()) throw new IllegalArgumentException("A tank job on another basis: " + asked.length + " of " + model.componentCount());
        double total = 0;
        for (double x : asked) total += x;
        if (!(total > 0)) return new Refused(EMPTY);
        double pressure = surface(job.floor(), job.levelHeight());
        FluidThermodynamics.State before;
        try {
            before = HoldupTable.atEnergy(model, asked, job.energy(), job.solids(), pressure, job.temperatureGuess(), checkpoint);
        } catch (HoldupTable.Unsettled unsettled) {
            return new Refused(UNSETTLED);
        }
        if (before == null) return new Refused(NO_FLASH);
        var held = new PassiveNetwork.Inventory(job.geometry().capacity(), asked, job.energy(), job.solids(), job.levelHeight(), true, job.geometry()).withTags(job.tags());
        var after = exchanged(model, new PassiveNetwork.Reservoir(NODE, job.floor(), with(before, job.solids()), PassiveNetwork.NodeKind.RESERVOIR, held), checkpoint);
        var fluid = before;
        Change change = null;
        if (after != held) {
            change = change(held, after);
            fluid = null;
            try {
                fluid = HoldupTable.atEnergy(model, after.moles(), after.internalEnergy(), after.solids(), pressure, before.temperature(), checkpoint);
            } catch (HoldupTable.Unsettled unsettled) {
                // The contents before their exchange have a state; they stand as they are until the next table.
            }
            if (fluid == null) {
                fluid = before;
                after = held;
                change = null;
            }
        }
        double[] moles = after.moles();
        var state = with(fluid, after.solids());
        return new Table(state, moles, HoldupTable.phases(model, fluid, moles), change, model.heavierLiquid(state) == FluidThermodynamics.AQUEOUS,
                WaterReadings.of(state, moles, after.tags(), model));
    }

    private static FluidThermodynamics.State with(FluidThermodynamics.State fluid, SolidInventory solids) {
        return solids.empty() ? fluid : fluid.withSolids(solids);
    }

    /** What {@code vessel} holds after a network's exchange at an interval's start; the same inventory where that moves nothing, or finds no answer: a vessel's own is a state then too. */
    private static PassiveNetwork.Inventory exchanged(FluidThermodynamics model, PassiveNetwork.Reservoir vessel, Runnable checkpoint) {
        try {
            var done = SoluteExchange.exchange(new PassiveNetwork(List.of(vessel), List.of()), model, checkpoint);
            return done.converted() ? done.graph().reservoirs().getFirst().inventory() : vessel.inventory();
        } catch (SparseNewton.Nonconvergence | IllegalArgumentException unanswered) {
            // A thermo hold is an IllegalArgumentException too.
            return vessel.inventory();
        }
    }

    private static Change change(PassiveNetwork.Inventory before, PassiveNetwork.Inventory after) {
        double[] moles = after.moles(), was = before.moles();
        for (int c = 0; c < moles.length; c++) moles[c] -= was[c];
        double[][] tags = null;
        if (after.tags() != null) {
            tags = after.tags().kg();
            if (before.tags() != null) {
                var kg = before.tags().kg();
                for (int t = 0; t < tags.length; t++) for (int c = 0; c < tags[t].length; c++) tags[t][c] -= kg[t][c];
            }
        }
        return new Change(moles, after.internalEnergy() - before.internalEnergy(), tags, after.solids().less(before.solids()), before.solids().less(after.solids()));
    }

    /**
     * The volume share of the lower of two liquid layers in what a bottom nozzle of {@code bore} m draws from {@code geometry} ({@link PhaseDraw#lowerShare}),
     * {@code lower} m³ of it under {@code upper} m³ of the other.
     */
    public static double lowerShare(VesselGeometry geometry, double bore, double lower, double upper) {
        return !(lower > 0) ? 0 : !(upper > 0) ? 1 : PhaseDraw.lowerShare(geometry, bore, lower, upper);
    }

    /** The share of {@code gas} m³ that leaves through a tank's roof over {@code seconds}: all of it from {@link OpenVessel#RELEASE_TIME} on, no faster than {@link OpenVessel#VENT_SPEED} through {@code footprint} m². */
    public static double ventShare(double gas, double footprint, double seconds) {
        return gas > 0 ? Math.min(OpenVessel.releaseShare(seconds), OpenVessel.VENT_SPEED * footprint * seconds / gas) : 0;
    }

    /** The volume up to the shell's top, m³, of a tank that holds {@code volume} up to its fill height of {@code levelHeight} m. */
    public static double topVolume(double volume, double levelHeight) {
        return volume * (levelHeight + OpenVessel.FREEBOARD) / levelHeight;
    }

    /** The head of {@code mass} kg of liquid over {@code footprint} m², Pa. */
    public static double head(double mass, double footprint) {
        return PassiveStepSolver.GRAVITY * mass / footprint;
    }
}
