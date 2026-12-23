package com.wormzjl.icheme.science.purifier;

import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;

import java.util.Objects;

/**
 * What a purifier's cycle needs of the thermodynamics, solved on a worker: the temperature both outlets leave at
 * ({@link GasPurifier#split}), and each outlet's enthalpy per mole there with its slope, so that a cycle on the same gas a little
 * warmer or cooler splits its energy with no flash. A table is a pure function of its job.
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

    /** The outlets' temperature, K, and each outlet; or why there is none. */
    public sealed interface Outcome permits Table, Refused {
    }

    public record Table(double temperature, Outlet product, Outlet offGas) implements Outcome {
        /**
         * The product's energy where {@code product} moles of it and {@code offGas} moles of the off gas share {@code energy}, J. The off
         * gas takes the rest, so what the line misses of the curve is never lost.
         */
        public double productEnergy(double product, double offGas, double energy) {
            return product * (this.product.enthalpy + this.product.slope * (temperature(product, offGas, energy) - temperature));
        }

        /** The temperature at which they share it, K, on the table's lines. */
        public double temperature(double product, double offGas, double energy) {
            double slope = product * this.product.slope + offGas * this.offGas.slope;
            return slope > 0 ? temperature + (energy - product * this.product.enthalpy - offGas * this.offGas.enthalpy) / slope : temperature;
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
            return new Table(split.temperature(), outlet(product, split.product(), split.temperature()), outlet(offGas, split.offGas(), split.temperature()));
        } catch (java.util.concurrent.CancellationException stopped) {
            throw stopped;
        } catch (RuntimeException refused) {
            return new Refused(String.valueOf(refused.getMessage()));
        }
    }

    private static Outlet outlet(GasPurifier.Energy energy, double[] moles, double kelvin) {
        double total = 0;
        for (double n : moles) total += n;
        double here = energy.at(moles, kelvin) / total;
        return new Outlet(here, Math.max(0, (energy.at(moles, kelvin + STEP) / total - here) / STEP));
    }
}
