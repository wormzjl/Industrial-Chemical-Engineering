package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.transport.MixtureViscosity;
import com.wormzjl.icheme.science.solute.Desalting;
import com.wormzjl.icheme.science.solute.TagSet;

import java.util.Objects;

/**
 * A desalter unit's table (batch 2026-11-26-desalter-unit, {@code DESALTER_UNIT_PLAN.md} section 3.2): the one property
 * call of a unit cycle, made on a worker. It states the vessel's contents at the unit's pressure and their own internal
 * energy, and the numbers the cycle's arithmetic reads on the server thread:
 *
 * <ul>
 * <li>the phases of the contents and their prices ({@link HoldupTable.Phases});</li>
 * <li>the field's power ({@link DesalterField#power} where the store is powered and the contents hold no gas,
 *     {@link DesalterField#holds}) and the drops it leaves ({@link DesalterField#field} at the oil's carrier viscosity,
 *     {@link Separation#NO_FIELD} without it): {@code Separators}' rule;</li>
 * <li>the carry-over, {@link Separation#of} on the contents' two layers ({@link Separation#layer}) with the cycle's
 *     flows: the separators' law;</li>
 * <li>the salt at entry, {@link Desalting#removal} on the oil layer's settling number for the brine drop
 *     ({@link Separation#numbers}' first, as the sheet's desalter takes it), its flow the oil that left, or the oil that
 *     entered where none left ({@code SaltEntry.plan}'s rule); none where no oil entered or the contents hold no oil or no
 *     free water.</li>
 * </ul>
 *
 * Pure: no world, no network state, no Minecraft type. The model is the one the contents are on, their own compound list
 * (the caller's view of the world model, {@link FluidThermodynamics#on}).
 */
public final class DesalterTable {
    private DesalterTable() {
    }

    /** Why a table was refused. */
    public static final String EMPTY = "empty", NO_FLASH = "no flash", UNSETTLED = "unsettled";

    /**
     * What a table is solved from: the contents (moles on the model's list, internal energy U on the network's datum, J,
     * inert solids, tags or null for their default contents), the unit's pressure, Pa, and a temperature to start from, K;
     * the vessel's geometry and its grids' plan area, m²; whether the field's store is powered; the last cycle's flows,
     * m³/s, of the oil and the water into and out of the vessel; and the wash water ratio W of what entered, kg/kg.
     */
    public record Job(double[] moles, double energy, SolidInventory solids, TagSet tags, double pressure, double temperatureGuess,
                      VesselGeometry geometry, double gridArea, boolean powered,
                      double oilIn, double oilOut, double waterIn, double waterOut, double wash) {
        public Job {
            moles = moles.clone();
            for (double n : moles) if (!(n >= 0) || Double.isInfinite(n)) throw new IllegalArgumentException("Invalid desalter contents");
            Objects.requireNonNull(solids);
            Objects.requireNonNull(geometry);
            if (!Double.isFinite(energy) || !(pressure > 0) || !Double.isFinite(pressure) || !(temperatureGuess > 0) || !Double.isFinite(temperatureGuess)
                    || !(gridArea >= 0) || !Double.isFinite(gridArea)) throw new IllegalArgumentException("Invalid desalter job");
            for (double q : new double[]{oilIn, oilOut, waterIn, waterOut, wash})
                if (!(q >= 0) || Double.isInfinite(q)) throw new IllegalArgumentException("Invalid desalter flow");
        }
        @Override public double[] moles() { return moles.clone(); }
    }

    /** A table's outcome: a {@link Table}, or {@link Refused}. */
    public sealed interface Outcome permits Table, Refused {
    }

    /** No table: the contents are empty, or their state was not found (a capability limit; the cycle keeps its last table). */
    public record Refused(String reason) implements Outcome {
        public Refused { Objects.requireNonNull(reason); }
    }

    /**
     * A solved table. {@code state}: the contents at the unit's pressure and their internal energy, solids included; its
     * {@code phases}. {@code fieldPower}: W. {@code pH}: its free water's, NaN for none.
     */
    public record Table(FluidThermodynamics.State state, HoldupTable.Phases phases, Separation.Drops drops, double fieldPower, Separation.Carried carried, Desalting.Removal removal, double pH) implements Outcome {
        public Table {
            Objects.requireNonNull(state);
            Objects.requireNonNull(phases);
            Objects.requireNonNull(drops);
            Objects.requireNonNull(carried);
            Objects.requireNonNull(removal);
        }
        double[][] share() { return phases.share(); }
        double[][] enthalpy() { return phases.enthalpy(); }
        double[][] volume() { return phases.volume(); }
        double[] density() { return phases.density(); }
        /** The contents' temperature, K. */
        public double temperature() { return state.temperature(); }
        /** The contents' pressure, Pa. */
        public double pressure() { return state.pressure(); }
    }

    /** The table of {@code job} on {@code model}, the contents' own list; {@code checkpoint} as for a flash. */
    public static Outcome solve(FluidThermodynamics model, Job job, Runnable checkpoint) {
        int n = model.componentCount();
        double[] moles = job.moles();
        if (moles.length != n) throw new IllegalArgumentException("A desalter job on another basis: " + moles.length + " of " + n);
        double total = 0;
        for (double x : moles) total += x;
        if (!(total > 0)) return new Refused(EMPTY);
        FluidThermodynamics.State fluid;
        try {
            fluid = HoldupTable.atEnergy(model, moles, job.energy(), job.solids(), job.pressure(), job.temperatureGuess(), checkpoint);
        } catch (HoldupTable.Unsettled unsettled) {
            return new Refused(UNSETTLED);
        }
        if (fluid == null) return new Refused(NO_FLASH);

        var phases = HoldupTable.phases(model, fluid, moles);

        // The layers, the field and its drops, the carry-over and the salt at entry: the separators' and the desalter's laws.
        var scratch = new MixtureViscosity.Workspace();
        double[] particles = model.particles(job.tags(), moles);
        var oil = Separation.layer(model, fluid, FluidThermodynamics.OIL, job.oilOut(), job.oilIn(), scratch, particles);
        var water = Separation.layer(model, fluid, FluidThermodynamics.AQUEOUS, job.waterOut(), job.waterIn(), scratch, particles);
        double power = job.powered() && DesalterField.holds(fluid) ? DesalterField.power(job.gridArea(), fluid.temperature()) : 0;
        var drops = power > 0 ? oil.held() ? DesalterField.field(oil.viscosity()) : Separation.FIELD : Separation.NO_FIELD;
        var carried = Separation.of(job.geometry(), drops, oil, water, true, 0, 0);
        var removal = Desalting.Removal.NONE;
        if (oil.held() && water.held() && job.oilIn() > 0) {
            var flowing = oil.outflow() > 0 ? oil : new Separation.Layer(oil.volume(), oil.density(), oil.viscosity(), oil.inflow(), oil.inflow());
            removal = Desalting.removal(Separation.numbers(job.geometry(), drops, flowing, water)[0], job.wash());
        }
        var state = job.solids().empty() ? fluid : fluid.withSolids(job.solids());
        return new Table(state, phases, drops, power, carried, removal, WaterReadings.of(state, moles, job.tags(), model));
    }
}
