package com.wormzjl.icheme.science.purifier;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A purifier's table on pure compounds that boil on their way to an outlet's pressure: it gives its own job the job's split. */
final class PurifierTableTest {
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();

    /** One kmol of {@code compound} with the energy of {@code vapour} of it as vapour and the rest as liquid. */
    private static double energy(String compound, double cold, double warm, double pressure, double vapour) {
        var moles = moles(compound);
        return (1 - vapour) * MODEL.flashTP(cold, pressure, moles, () -> {
        }).enthalpy() + vapour * MODEL.flashTP(warm, pressure, moles, () -> {
        }).enthalpy();
    }

    private static double[] moles(String compound) {
        var moles = new double[MODEL.components().size()];
        moles[MODEL.components().indexOf(compound)] = 1000;
        return moles;
    }

    private static PurifierTable.Table serves(String label, String compound, double energy, double product, double guess) {
        var job = new PurifierTable.Job(moles(compound), energy, SolidInventory.EMPTY, product, guess);
        var table = assertInstanceOf(PurifierTable.Table.class, PurifierTable.solve(MODEL, job, () -> {
        }), label);
        double made = GasPurifier.SLIP * 1000, rest = 1000 - made;
        System.out.println("PURIFIER_TABLE " + label + " " + table);
        assertEquals(table.temperature(), table.temperature(made, rest, energy), 1e-9, label + ": its own feed leaves at its own temperature");
        assertEquals(made * table.product().enthalpy(), table.productEnergy(made, rest, energy), 1e-9 * Math.abs(energy), label + ": and takes the product's energy");
        // A gas's or a liquid's heat capacity, not a latent heat over a degree.
        assertTrue(table.product().slope() < 500 && table.offGas().slope() < 500, label + ": the slopes are read beside the step: " + table);
        assertEquals(table.temperature(), table.temperature(made, rest, energy + 1000), .1, label + ": a feed 1 J/mol richer leaves beside it");
        return table;
    }

    @Test
    void aCompoundThatBoilsOnTheWayIsServedByItsOwnTable() {
        // Liquid propane at 298 K boils at 5 bar, near 275 K; liquid carbon dioxide at 290 K and 60 bar let down to 5 bar.
        serves("liquid propane", "Propane", energy("Propane", 298, 298, 12e5, 0), 10e5, 310);
        serves("liquid carbon dioxide", "CarbonDioxide", energy("CarbonDioxide", 290, 290, 60e5, 0), 55e5, 310);
        // Steam at 20 bar (it boils at 485.5 K), a tenth, a half and nine tenths of it vapour.
        for (double vapour : new double[]{.1, .5, .9}) serves("wet steam, " + vapour, "Water", energy("Water", 485, 486, 20e5, vapour), 19e5, 310);
    }
}
