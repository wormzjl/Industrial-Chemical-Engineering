package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.state.ParticleSize;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * A rigid vessel whose liquid no longer fills it opens a gas space at its closure (batch 2026-11-16-solute-reaction-system,
 * WPS-2; owner decision D40 A amended, 2026-11-18: "A, closure stage"). The hold of WPS-1 (COKING_HOLD_REVIEW.md, hold-fuzz
 * seed 4): a rigid, liquid-full tank of hot oil 230 kPa above its bubble line turned 7.117 kg of its 890.6 kg of oil into coke;
 * the contents shrank by 1.7e-3 of the tank, more than the liquid's compressibility takes up over its margin, and the
 * liquid-only closure stalled at the pressure floor. The vessel should fall to its bubble pressure and open a gas space.
 * Here a 1 m3 tank of the heavy cut with 1 % of a light one by mass, 890.6 kg, at 753.15 K: the same coke share, taken from
 * the heavy cut as the solid exchange takes it, and 0.5 MJ/kg taken from the stock (the coking heat of the hold's time; none
 * since T2, kept here as the closure's stimulus).
 */
class RigidGasSpaceTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "crude_pc05", "crude_pc11"));
    private final int pc05 = MODEL.components().indexOf("crude_pc05"), pc11 = MODEL.components().indexOf("crude_pc11"), water = MODEL.componentCount() - 1;
    private final double[] mw = MODEL.molecularWeights();
    private static final double T = 753.15, MARGIN = 230e3, OIL = 890.6, COKE_SHARE = 7.117 / 890.6, HEAT = 500_000;

    @AfterEach void counters() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); }
    private static void countFromHere() { SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true; }

    private static boolean gas(FluidThermodynamics.State s) { double n = 0; for (double v : s.vaporAmountsView()) n += v; return n > 0; }
    /** The pressure at which the TP flash of {@code n} at {@code t} first holds a gas, Pa (bisection in log P). */
    static double bubble(FluidThermodynamics model, double t, double[] n) {
        double lo = 1e2, hi = 5e7;
        assertTrue(gas(model.flashTP(t, lo, n, NOOP)) && !gas(model.flashTP(t, hi, n, NOOP)), "the bubble line is bracketed");
        for (int i = 0; i < 80; i++) { double mid = Math.sqrt(lo * hi); if (gas(model.flashTP(t, mid, n, NOOP))) lo = mid; else hi = mid; }
        return hi;
    }
    /** {@code n} (per kg-scaled amounts) flashed at {@code t} and {@code p} and scaled to fill 1 m3. */
    private static FluidThermodynamics.State unit(double t, double p, double[] n) {
        var once = MODEL.flashTP(t, p, n, NOOP);
        for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        return MODEL.flashTP(t, p, n, NOOP);
    }
    /** The oil (1 % light cut by mass) and {@code freeWater} m3 of water, liquid-full in 1 m3 at {@code t}, {@link #MARGIN} above its bubble line. */
    private FluidThermodynamics.State full(double t, double freeWater) {
        var n = new double[mw.length];
        n[pc05] = .01 * OIL / mw[pc05]; n[pc11] = .99 * OIL / mw[pc11]; n[water] = freeWater * 950 / mw[water];
        var probe = unit(t, 2e6, n.clone());
        double p = bubble(MODEL, t, PhaseLayout.totalAmounts(probe)) + MARGIN;
        var state = unit(t, p, PhaseLayout.totalAmounts(probe));
        assertFalse(gas(state), "liquid-full");
        return state;
    }
    /** A vessel of {@code full} whose heavy cut gave {@code kg} of coke, as the solid exchange states it: its TP restate and its inventory. */
    private record Coked(FluidThermodynamics.State restated, PassiveNetwork.Inventory inventory, double kg) {}
    private Coked coked(FluidThermodynamics.State full, double kg, boolean rigid) {
        var n = PhaseLayout.totalAmounts(full); var amounts = n.clone(); amounts[pc11] -= kg / mw[pc11];
        var solids = new SolidInventory(List.of(new SolidInventory.Population(MODEL.solids.require("icheme:coke"), ParticleSize.micrometres("50"), kg)));
        double t = full.temperature(), p = full.pressure();
        var before = MODEL.flashTP(t, p, n, NOOP); var after = MODEL.flashTP(t, p, amounts, NOOP).withSolids(solids);
        double energy = after.internalEnergy() - before.internalEnergy() - kg * HEAT;
        var inventory = new PassiveNetwork.Inventory(full.volume(), n, full.internalEnergy()).withRigid(rigid).with(amounts, full.internalEnergy() + energy, solids);
        return new Coked(after, inventory, kg);
    }
    private static double oilMass(FluidThermodynamics.State s, double[] mw) { double kg = 0; var n = PhaseLayout.totalAmounts(s); for (int c = 0; c < n.length - 1; c++) kg += n[c] * mw[c]; return kg; }
    /** The closed state meets its inventory: its amounts exactly, its energy and its wall's volume to the closure's tolerance. */
    private static void assertClosed(FluidThermodynamics.State s, PassiveNetwork.Inventory inventory, String what) {
        assertArrayEquals(inventory.moles(), PhaseLayout.totalAmounts(s), 1e-12 * java.util.Arrays.stream(inventory.moles()).sum(), what + ": the amounts are the inventory's");
        assertEquals(inventory.internalEnergy(), s.internalEnergy(), 1e-9 * Math.abs(inventory.internalEnergy()), what + ": the energy is the inventory's");
        assertEquals(inventory.solids(), s.solids(), what + ": the solids are the inventory's");
    }

    /** Test 1: the hold's kind. The closure opens the gas space at the bubble pressure, the volume the wall's. */
    @Test void aRigidLiquidFullTankThatCokesPastItsMarginOpensAGasSpaceAtItsBubblePressure() {
        var full = full(T, 0);
        double bubble0 = full.pressure() - MARGIN;
        var c = coked(full, COKE_SHARE * oilMass(full, mw), true);
        double shrink = (c.inventory().volume() - c.restated().volume()) / c.inventory().volume();
        countFromHere();
        var s = InventoryEquilibrium.solve(MODEL, c.restated(), c.inventory(), Double.NaN, NOOP);
        long seeds = SolverDiagnostics.phaseSeeds.sum();
        double bubble = bubble(MODEL, s.temperature(), PhaseLayout.totalAmounts(s)), share = s.slotVolume(FluidThermodynamics.State.VAPOR) / s.volume();
        System.out.printf(Locale.ROOT, "WPS2_CLOSURE rigid: before %.3f K %.0f Pa (bubble %.0f Pa); coke %.4f kg, TP restate short of the wall by %.4e; closed %.4f K (%+.4f K) %.0f Pa (bubble there %.0f Pa, %+.0f Pa), gas %.4e of the volume, %.4e mol; seeds %d%n",
                full.temperature(), full.pressure(), bubble0, c.kg(), shrink, s.temperature(), s.temperature() - full.temperature(), s.pressure(), bubble, s.pressure() - bubble,
                share, java.util.Arrays.stream(s.vaporAmountsView()).sum(), seeds);
        assertTrue(shrink > 1e-3, "the shrink of the hold's kind: " + shrink);
        assertTrue(gas(s) && FluidThermodynamics.holdsPhase(s, FluidThermodynamics.OIL), "liquid and gas");
        assertEquals(c.inventory().volume(), s.volume(), 1e-9 * c.inventory().volume(), "the wall's volume");
        assertClosed(s, c.inventory(), "rigid");
        assertEquals(bubble, s.pressure(), 5e3, "at the bubble pressure of its contents at its temperature");
        assertTrue(s.temperature() < full.temperature(), "the coking heat cools it");
        assertTrue(seeds >= 1, "the gas space was seeded");
    }

    /** Test 2: a shrink inside the margin (1e-4 of the volume): the liquid takes it up, no gas, no seed. */
    @Test void aShrinkInsideTheMarginStaysLiquid() {
        var full = full(T, 0);
        var big = coked(full, COKE_SHARE * oilMass(full, mw), true);
        double shrink = (big.inventory().volume() - big.restated().volume()) / big.inventory().volume();
        var c = coked(full, big.kg() * 1e-4 / shrink, true);
        countFromHere();
        var s = InventoryEquilibrium.solve(MODEL, c.restated(), c.inventory(), Double.NaN, NOOP);
        System.out.printf(Locale.ROOT, "WPS2_CLOSURE inside the margin: coke %.5f kg; closed %.4f K %.0f Pa (from %.0f Pa); seeds %d%n", c.kg(), s.temperature(), s.pressure(), full.pressure(), SolverDiagnostics.phaseSeeds.sum());
        assertFalse(gas(s), "liquid-only");
        assertEquals(0, SolverDiagnostics.phaseSeeds.sum(), "no seed");
        assertEquals(c.inventory().volume(), s.volume(), 1e-9 * c.inventory().volume());
        assertClosed(s, c.inventory(), "inside the margin");
        assertTrue(s.pressure() < full.pressure() && s.pressure() > full.pressure() - MARGIN, "the pressure falls within the margin: " + s.pressure());
    }

    /** Test 3a: the same coke in a bag (not rigid): its wall goes slack, no stall; the rule is the rigid vessel's alone. */
    @Test void aBagThatCokesPastItsMarginClosesAsBefore() {
        var full = full(T, 0);
        var c = coked(full, COKE_SHARE * oilMass(full, mw), false);
        var s = InventoryEquilibrium.solve(MODEL, c.restated(), c.inventory(), Double.NaN, NOOP);
        System.out.printf(Locale.ROOT, "WPS2_CLOSURE bag: closed %.4f K %.0f Pa, volume %.6f of %.6f, gas %s%n", s.temperature(), s.pressure(), s.volume(), c.inventory().volume(), gas(s));
        assertTrue(s.volume() <= c.inventory().volume() * (1 + 1e-9), "within its wall");
        assertClosed(s, c.inventory(), "bag");
    }

    /** Test 3b: oil over free water, rigid and liquid-full at 420 K, the same coke share: the gas space opens beside both liquids. */
    @Test void aRigidOilAndWaterTankThatShrinksOpensItsGasBesideBothLiquids() {
        var full = full(420, .1);
        assertTrue(FluidThermodynamics.holdsPhase(full, FluidThermodynamics.AQUEOUS), "free water");
        var c = coked(full, COKE_SHARE * oilMass(full, mw), true);
        countFromHere();
        var s = InventoryEquilibrium.solve(MODEL, c.restated(), c.inventory(), Double.NaN, NOOP);
        System.out.printf(Locale.ROOT, "WPS2_CLOSURE oil and water: before %.3f K %.0f Pa; closed %.4f K %.0f Pa, gas %.4e of the volume; seeds %d%n", full.temperature(), full.pressure(),
                s.temperature(), s.pressure(), s.slotVolume(FluidThermodynamics.State.VAPOR) / s.volume(), SolverDiagnostics.phaseSeeds.sum());
        assertTrue(gas(s) && FluidThermodynamics.holdsPhase(s, FluidThermodynamics.OIL) && FluidThermodynamics.holdsPhase(s, FluidThermodynamics.AQUEOUS), "gas, oil and water");
        assertEquals(c.inventory().volume(), s.volume(), 1e-9 * c.inventory().volume());
        assertClosed(s, c.inventory(), "oil and water");
    }
}
