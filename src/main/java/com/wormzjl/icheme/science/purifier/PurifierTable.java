package com.wormzjl.icheme.science.purifier;

import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;

import java.util.Objects;

/**
 * What a purifier's cycle needs of the thermodynamics, solved on a worker: the temperature both outlets leave at
 * ({@link GasPurifier#split}), and each outlet's enthalpy per mole there with its slope, so that a cycle on the same gas a little
 * warmer or cooler splits its energy with no flash. A table is a pure function of its job, and gives its own job the job's split: where a
 * pure compound boils its enthalpy is a step, the search ends at the step with part of the energy open, and the off gas carries that part.
 */
public final class PurifierTable {
    /** A cycle's feed on {@code model}'s list: its moles, their energy with their solids, J; the product's pressure set, Pa; the temperature the search starts from, K. */
    public record Job(double[] moles, double energy, SolidInventory solids, double pressure, double guess) {
        public Job {
            moles = moles.clone();
            Objects.requireNonNull(solids);
        }

        @Override public double[] moles() {
            return moles.clone();
        }
    }

    /** One outlet: its enthalpy, J/mol of what leaves by it, at the table's temperature, and how that rises, J/(mol K). */
    public record Outlet(double enthalpy, double slope) {
    }

    /** The outlets' temperature, K, the feed's energy the table was solved at, J per mole of it, and each outlet; or why there is none. */
    public sealed interface Outcome permits Table, Refused {
    }

    public record Table(double temperature, double energy, Outlet product, Outlet offGas) implements Outcome {
        /**
         * The product's energy where {@code product} moles of it and {@code offGas} moles of the off gas share {@code energy}, J. The off
         * gas takes the rest, so what the line misses of the curve is never lost.
         */
        public double productEnergy(double product, double offGas, double energy) {
            return product * (this.product.enthalpy + this.product.slope * (temperature(product, offGas, energy) - temperature));
        }

        /** The temperature at which they share it, K: the table's own at the energy it was solved at, and on its lines beside that. */
        public double temperature(double product, double offGas, double energy) {
            double slope = product * this.product.slope + offGas * this.offGas.slope;
            return slope > 0 ? temperature + (energy - (product + offGas) * this.energy) / slope : temperature;
        }
    }

    public record Refused(String reason) implements Outcome {
    }

    /** The step a slope is read over, K. */
    private static final double STEP = 1;

    private PurifierTable() {
    }

    /** The pressure the off gas leaves at beside a product at {@code pressure}, Pa: never over the feed's. */
    public static double offGasPressure(double pressure) {
        return Math.min(GasPurifier.OFF_GAS_PRESSURE, pressure + GasPurifier.PRESSURE_DROP);
    }

    /** The table of {@code job} on {@code model}; {@code checkpoint} as for a flash. */
    public static Outcome solve(FluidThermodynamics model, Job job, Runnable checkpoint) {
        int hydrogen = model.components().indexOf("Hydrogen");
        double vent = offGasPressure(job.pressure);
        GasPurifier.Energy product = (moles, kelvin) -> model.flashTP(kelvin, job.pressure, moles, checkpoint).enthalpy();
        GasPurifier.Energy offGas = (moles, kelvin) -> model.flashTP(kelvin, vent, moles, checkpoint).withSolids(job.solids).enthalpy();
        try {
            var split = GasPurifier.split(job.moles, job.energy, hydrogen, job.guess, product, offGas);
            double total = 0;
            for (double n : job.moles) total += n;
            return new Table(split.temperature(), job.energy / total, outlet(product, split.product(), split.temperature()), outlet(offGas, split.offGas(), split.temperature()));
        } catch (java.util.concurrent.CancellationException stopped) {
            throw stopped;
        } catch (RuntimeException refused) {
            return new Refused(String.valueOf(refused.getMessage()));
        }
    }

    /** An outlet, its slope read to the side where it is less: a compound that boils at {@code kelvin} has a step on the other. */
    private static Outlet outlet(GasPurifier.Energy energy, double[] moles, double kelvin) {
        double total = 0;
        for (double n : moles) total += n;
        double here = energy.at(moles, kelvin) / total, warmer = energy.at(moles, kelvin + STEP) / total, colder = energy.at(moles, kelvin - STEP) / total;
        return new Outlet(here, Math.max(0, Math.min(warmer - here, here - colder) / STEP));
    }
}
