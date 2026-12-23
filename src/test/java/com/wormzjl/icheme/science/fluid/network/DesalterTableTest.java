package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.Desalting;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A desalter unit's table (batch 2026-11-26-desalter-unit, plan section 3.2, gate 1): the sample (medium) crude with 5 %
 * of the default 3.5 by 16 m vessel's volume as free water, at V-101's set (1421 kPa) and temperature (393.6 K), with
 * V-101's flows (0.194 m³/s of oil, 0.00845 m³/s of brine). The table states the contents at their own internal energy,
 * prices and measures each phase so that the shares close on the state, and takes the field, the carry-over and the salt
 * law from the kernels the world and the sheet call. The plan's computed numbers (section 1): N about 18 and X_salt 0.930
 * with the field; 0.1 mm drops without it.
 */
final class DesalterTableTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String NETWORK = CATALOG.presets().network().packageId();
    private static final FluidThermodynamics MODEL = FluidThermodynamics.forNetwork(CATALOG, NETWORK);
    private static final V3ColumnInput BASE = com.wormzjl.icheme.science.column.v3.V3ColumnPresets.input(CATALOG.presets().column(CATALOG.presets().network().defaultColumnPreset()), CATALOG);
    private static final EquipmentShape VESSEL = EquipmentShape.unit(EquipmentShape.Kind.DESALTER, 3.5, 16, EquipmentShape.Heading.NORTH, 0);
    private static final double SET = 1421e3, HOT = 393.6, OIL_FLOW = .194, BRINE_FLOW = .00845, WASH = .05;
    private static final Runnable NOOP = () -> {
    };

    /** The medium crude and its free water filling 95 and 5 % of {@code capacity} at {@code t} and {@code p}: amounts on the model's list. */
    private static double[] charge(double capacity, double t, double p) {
        var ids = BASE.componentBasis().componentIds();
        double[] flows = BASE.feedComponentMolarFlowsMolPerSecond(), n = new double[MODEL.componentCount()];
        int water = n.length - 1;
        double oilMass = 0;
        for (int i = 0; i < flows.length; i++)
            if (flows[i] > 0) {
                int at = MODEL.components().indexOf(ids.get(i));
                n[at] += flows[i];
                oilMass += flows[i] * MODEL.molecularWeight(at);
            }
        // The wash water first at 5 % of the oil's mass, as on the sheet; a share of it dissolves in the hot oil.
        n[water] = .05 * oilMass / MODEL.molecularWeight(water);
        for (int pass = 0; pass < 12; pass++) {
            var state = MODEL.flashTP(t, p, n.clone(), NOOP);
            double oil = FluidThermodynamics.phaseVolume(state, FluidThermodynamics.OIL), aqueous = FluidThermodynamics.phaseVolume(state, FluidThermodynamics.AQUEOUS);
            for (int i = 0; i < water; i++) n[i] *= .95 * capacity / oil;
            n[water] *= aqueous > 0 ? .05 * capacity / aqueous : 2;
        }
        return n;
    }

    private static DesalterTable.Job job(double[] n, double energy, boolean powered) {
        var g = VESSEL.fluidGeometry();
        return new DesalterTable.Job(n, energy, SolidInventory.EMPTY, null, SET, 380, g, VESSEL.gridArea(), powered, OIL_FLOW, OIL_FLOW, BRINE_FLOW, BRINE_FLOW, WASH);
    }

    /**
     * Gas in the vessel (owner, 2026-12-23): the field holds, and a table read on contents that have moved since keeps the
     * gas's concentrations. With half as much nitrogen again the liquid dissolves what a flash of those contents says to 2 %;
     * by the old table's share it would hold half as much again. With less than it dissolves there is no gas.
     */
    @Test void aGasOverTheCrudeKeepsItsConcentrationsAndTheFieldHolds() {
        double[] n = charge(VESSEL.fluidGeometry().capacity(), HOT, SET);
        int nitrogen = MODEL.components().indexOf("Nitrogen"), gas = FluidThermodynamics.GAS;
        double total = 0;
        for (double x : n) total += x;
        n[nitrogen] += .1 * total;
        var held = MODEL.flashTP(HOT, SET, n.clone(), NOOP);
        var table = assertInstanceOf(DesalterTable.Table.class, DesalterTable.solve(MODEL, job(n, held.internalEnergy(), true), NOOP));
        assertTrue(table.density()[gas] > 0, "gas stands over the crude");
        assertEquals(DesalterField.power(VESSEL.gridArea(), table.temperature()), table.fieldPower(), "the field holds under it");
        assertTrue(table.drops().water() > Separation.NO_FIELD.water(), "and grows the drops");
        double[][] same = DesalterTable.split(table.share(), n, n);
        for (int p = 0; p < 3; p++) for (int i = 0; i < n.length; i++) if (n[i] > 0) assertEquals(table.share()[p][i], same[p][i], 1e-11, "its own contents: component " + i);

        double[] more = n.clone();
        more[nitrogen] *= 1.5;
        var flash = MODEL.flashTP(HOT, SET, more.clone(), NOOP);
        double[][] split = DesalterTable.split(table.share(), n, more);
        double dissolved = more[nitrogen] * (1 - split[gas][nitrogen]), real = more[nitrogen] - FluidThermodynamics.phaseMoles(flash, gas)[nitrogen];
        double byShare = more[nitrogen] * (1 - table.share()[gas][nitrogen]);
        System.out.println("DESALTER_SPLIT dissolved=" + dissolved + " flash=" + real + " byShare=" + byShare);
        assertEquals(real, dissolved, .02 * real, "the nitrogen the crude dissolves");
        for (int i = 0; i < n.length; i++) assertEquals(1, split[0][i] + split[1][i] + split[2][i], 1e-12, "component " + i + "'s shares");
        double[] less = n.clone();
        less[nitrogen] = .5 * dissolved;
        for (double share : DesalterTable.split(table.share(), n, less)[gas]) assertEquals(0, share, "all of it dissolved");
    }

    @Test void theTableStatesTheContentsAtTheirEnergyAndPricesThemExactly() {
        var g = VESSEL.fluidGeometry();
        double[] n = charge(g.capacity(), HOT, SET);
        var held = MODEL.flashTP(HOT, SET, n.clone(), NOOP);
        var table = assertInstanceOf(DesalterTable.Table.class, DesalterTable.solve(MODEL, job(n, held.internalEnergy(), true), NOOP));
        var s = table.state();
        int[] phases = {FluidThermodynamics.GAS, FluidThermodynamics.OIL, FluidThermodynamics.AQUEOUS};
        assertEquals(HOT, table.temperature(), 1e-6, "the (P, U) state of a TP state is that state");
        assertEquals(SET, table.pressure());
        double h = 0, v = 0;
        for (int i = 0; i < n.length; i++) {
            if (!(n[i] > 0)) continue;
            double shares = 0;
            for (int p : phases) {
                shares += table.share()[p][i];
                h += n[i] * table.share()[p][i] * table.enthalpy()[p][i];
                v += n[i] * table.share()[p][i] * table.volume()[p][i];
            }
            assertEquals(1, shares, 1e-12, "component " + i + "'s shares");
        }
        assertEquals(s.enthalpy(), h, 1e-9 * Math.abs(s.enthalpy()), "the prices close on the state's enthalpy");
        assertEquals(s.volume(), v, 1e-9 * s.volume(), "the volumes close on the state's volume");
        assertEquals(0, table.density()[FluidThermodynamics.GAS], "no gas at the set");
        for (int p : phases) assertArrayEquals(table.share()[p], DesalterTable.split(table.share(), n, n)[p], "a liquid-full table states its shares");

        // The field and its drops: Separators' rule; the carry-over and the salt law: the kernels the sheet and the world call.
        double area = VESSEL.gridArea();
        assertEquals(DesalterField.power(area, s.temperature()), table.fieldPower(), "the field's law at the contents' temperature");
        double[] particles = MODEL.particles(null, n);
        double mu = MODEL.phaseCarrierViscosity(s, FluidThermodynamics.OIL, new com.wormzjl.icheme.science.fluid.transport.MixtureViscosity.Workspace(), particles);
        assertEquals(DesalterField.field(mu), table.drops(), "the field's drops at the oil's carrier viscosity");
        assertEquals(0, table.carried().waterInOil(), "the field settles the water");
        assertEquals(0, table.carried().oilInWater(), "the water layer settles the oil");
        double sheet = DesalterField.numbers(MODEL, s, g, true, OIL_FLOW, BRINE_FLOW, particles)[0];
        var removal = table.removal();
        assertEquals(sheet, removal.number(), .01 * sheet, "the oil layer's number, the sheet's law on a 5 % layer");
        var law = Desalting.removal(removal.number(), WASH);
        assertEquals(law.salt(), removal.salt(), "the salt law");
        assertEquals(law.hydrolysable(), removal.hydrolysable(), "the salt law");
        System.out.printf(Locale.ROOT, "desalter table: T %.6f K, oil %.3f m3 (%.1f kg/m3, %.4f mPa s), water %.3f m3 (%.1f kg/m3), field %.1f W on %.2f m2, N %.3f (sheet %.3f), X_salt %.4f, X_hyd %.4f%n",
                s.temperature(), FluidThermodynamics.phaseVolume(s, FluidThermodynamics.OIL), table.density()[FluidThermodynamics.OIL], mu * 1e3,
                FluidThermodynamics.phaseVolume(s, FluidThermodynamics.AQUEOUS), table.density()[FluidThermodynamics.AQUEOUS], table.fieldPower(), area,
                removal.number(), sheet, removal.salt(), removal.hydrolysable());
        assertEquals(.930, removal.salt(), .05 * .930, "the plan's computed share of the salt (section 1)");
    }

    @Test void withoutPowerTheFineDropsLeaveWaterInTheOil() {
        var g = VESSEL.fluidGeometry();
        double[] n = charge(g.capacity(), HOT, SET);
        var held = MODEL.flashTP(HOT, SET, n.clone(), NOOP);
        var table = assertInstanceOf(DesalterTable.Table.class, DesalterTable.solve(MODEL, job(n, held.internalEnergy(), false), NOOP));
        assertEquals(0, table.fieldPower());
        assertSame(Separation.NO_FIELD, table.drops());
        var removal = table.removal();
        System.out.printf(Locale.ROOT, "desalter table, no field: N %.4f, X_salt %.4f, X_hyd %.4f, water in oil %.4g%n", removal.number(), removal.salt(), removal.hydrolysable(), table.carried().waterInOil());
        assertTrue(removal.number() < 1, "the fine drops do not settle");
        assertTrue(removal.salt() < .3, "little of the salt leaves the oil");
        assertTrue(table.carried().waterInOil() > 0, "the oil carries the fine drops' water");
    }

    @Test void emptyContentsAreRefused() {
        var empty = new double[MODEL.componentCount()];
        var refused = assertInstanceOf(DesalterTable.Refused.class, DesalterTable.solve(MODEL, job(empty, 0, true), NOOP));
        assertEquals(DesalterTable.EMPTY, refused.reason());
    }

    /**
     * The unit has no cracking term (plan section 3.7): at the desalter's temperature every carrier's {@code k} over a
     * residence time (956 s) is below the in-island screen, {@code Reactions.CRACK_SCREEN} = 1e-9, which drops such a term.
     */
    @Test void nothingCracksAtTheDesaltersTemperature() {
        var plan = MODEL.tagModel().cracking();
        double most = 0;
        if (plan != null) for (int c = 0; c < MODEL.componentCount(); c++) if (plan.reactant(c) >= 0) most = Math.max(most, plan.rate(c, HOT) * 956);
        System.out.printf(Locale.ROOT, "desalter table: largest k x 956 s at %.1f K = %.3g%n", HOT, most);
        assertTrue(most < 1e-9, "below the cracking screen");
    }
}
