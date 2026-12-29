package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.solver.SparseNewton;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.solute.CrackingPlan;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.Arrays;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * An exchange states a rigid vessel at its wall (hold fix 1, 2026-11-24, {@link SoluteExchange#stated}). Coking seed 4's
 * tank (the 2026-11-24 full lane, island 35, committed at tick 2001): 890.53 kg of crude at 753.06 K and 261.35 kPa, liquid
 * full in its 1 m3 rigid wall. Its crack (here the plan's rate on every ready carrier for 8.606 s, fitted so the moles after
 * are the 1674.80 mol the seed's refresh held) turns 149 kg into lighter products. Stated at its old temperature and pressure
 * the tank held 19.2 m3 and the refresh's closure merged its two phases at 39 MPa and stopped at the iteration limit; at its
 * wall it is one dense liquid at 739.1 K and 39.9 MPa.
 */
class ExchangeAtWallVolumeTest {
    private static final Runnable NOOP = () -> {};
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    /** Coking seed 4's tank at its commit (tick 2001): the first 19 compounds of the network package, mol. */
    private static final double[] STOCK = {0.015932479493661122, 0.005296802523749092, 0.061371276909965355, 0.04497371079221328, 0.16371747543297355,
            0.14694023627926733, 0.22347781706175984, 1.8537813352902066, 1.9927098114194977, 2.787141309469007, 3.7547560662189707, 4.935424527986316,
            6.8628192214690475, 9.962442613759602, 20.880015578861972, 72.28488569780063, 192.55675913477393, 363.12966000787026, 251.34126232108673};
    private static final double T = 753.0551552545484, P = 261354.24574159004, U = 8.134174655424968E8;
    /** The seconds of cracking at the plan's rate that make the seed's 1674.80 mol. */
    private static final double SECONDS = 8.606293299992736;

    @AfterEach void counters() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); }

    private static double[] stock(double scale) {
        var n = new double[MODEL.componentCount()];
        for (int c = 0; c < STOCK.length; c++) n[c] = STOCK[c] * scale;
        return n;
    }
    /** A rigid vessel of {@code state} holding {@code n} and {@code u}, its {@code cracked} at the plan's rate for {@link #SECONDS}. */
    private static PassiveNetwork.Reservoir cracking(FluidThermodynamics.State state, double[] n, double u) {
        var plan = MODEL.tagModel().cracking(); var axis = MODEL.tagModel(); var m = axis.molarMass();
        var plain = new PassiveNetwork.Reservoir(1, 0, state).inventory();
        // The proxy of the seed's tags: cracked alone (the full lane printed no tags), as fitted to the seed's moles.
        var held = new double[axis.tagCount()][axis.carrierCount()];
        for (int c = 0; c < plan.carriers() && c < axis.carrierCount(); c++) if (plan.ready(c)) held[plan.cracked()][c] = Math.min(plan.rate(c, T) * n[c] * m[c] * SECONDS, n[c] * m[c]);
        var inventory = new PassiveNetwork.Inventory(plain.volume(), n, u, plain.solids()).withRigid(true).withTags(TagSet.of(held, MODEL.componentCount()));
        return new PassiveNetwork.Reservoir(1, 0, state, PassiveNetwork.NodeKind.RESERVOIR, inventory);
    }
    private static int phases(FluidThermodynamics.State s) { return Integer.bitCount(FluidThermodynamics.phaseBits(s)); }
    private static void sameAmounts(double[] expected, FluidThermodynamics.State s) {
        var got = PhaseLayout.totalAmounts(s);
        for (int c = 0; c < expected.length; c++) assertEquals(expected[c], got[c], 1e-14 * Math.max(expected[c], 1e-30), "component " + c);
    }

    @Test void aCrackedLiquidFullTankIsStatedAtItsWallAsOneDenseLiquid() {
        var n = stock(1); var start = MODEL.flashTP(T, P, n, NOOP);
        assertEquals(1, phases(start), "the committed tank is liquid full");
        var node = cracking(start, n, U); double wall = node.inventory().volume();
        var plan = MODEL.tagModel().cracking();
        var exchanged = SoluteExchange.crack(node, MODEL, MODEL.tagModel(), plan, NOOP);
        assertNotNull(exchanged, "the crack is due");
        var after = exchanged.node(); var s = after.state(); var inventory = after.inventory();
        double total = Arrays.stream(inventory.moles()).sum();
        System.out.printf(Locale.ROOT, "EXCHANGE_AT_WALL liquid-full: %.4f mol after; booked %.6e J; state T=%.4f K P=%.6e Pa V=%.12f m3, %d phase(s)%n",
                total, exchanged.boundaries().getFirst().totalEnergyJoule(), s.temperature(), s.pressure(), s.volume(), phases(s));
        assertEquals(1674.7975, total, 1e-3, "the seed's moles after its crack");
        assertEquals(wall, s.volume(), 1e-9 * wall, "the stated volume is the wall's");
        assertEquals(inventory.internalEnergy(), s.internalEnergy(), 1e-12 * Math.abs(inventory.internalEnergy()), "the state's energy is the inventory's");
        sameAmounts(inventory.moles(), s);
        assertEquals(1, phases(s), "one dense phase");
        assertEquals(3.989e7, s.pressure(), .01 * 3.989e7, "the pressure of the cracked tank at its wall");
        // The refresh's closure on that state (the interval start's, InventoryEquilibrium.completed).
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        var closed = InventoryEquilibrium.solve(MODEL, s, inventory, Double.NaN, NOOP);
        long iterations = SolverDiagnostics.newtonIterations.sum();
        System.out.printf(Locale.ROOT, "EXCHANGE_AT_WALL refresh: %d Newton iterations; T=%.4f K P=%.6e Pa V=%.12f m3%n", iterations, closed.temperature(), closed.pressure(), closed.volume());
        assertTrue(iterations < SparseNewton.ITERATIONS, "the refresh closes in " + iterations + " iterations");
        assertEquals(wall, closed.volume(), 1e-8 * wall);
    }

    @Test void aTankWithAGasSpaceStaysTwoPhaseAtItsWall() {
        var n = stock(.5);
        var start = MODEL.equilibriumAtVolume(T, P, .5 * U, 1, n, NOOP);
        assertNotNull(start); assertEquals(2, phases(start), "half the stock in the 1 m3 wall: liquid and vapour");
        var node = cracking(start, n, .5 * U); double wall = node.inventory().volume();
        var exchanged = SoluteExchange.crack(node, MODEL, MODEL.tagModel(), MODEL.tagModel().cracking(), NOOP);
        assertNotNull(exchanged, "the crack is due");
        var s = exchanged.node().state(); var inventory = exchanged.node().inventory();
        System.out.printf(Locale.ROOT, "EXCHANGE_AT_WALL gas space: start V=%.9f T=%.4f P=%.6e; after T=%.4f K P=%.6e Pa Vl=%.6f Vv=%.6f m3%n",
                start.volume(), start.temperature(), start.pressure(), s.temperature(), s.pressure(), s.liquidSlotVolume(), s.vaporVolume());
        assertEquals(wall, s.volume(), 1e-9 * wall, "the stated volume is the wall's");
        assertEquals(inventory.internalEnergy(), s.internalEnergy(), 1e-12 * Math.abs(inventory.internalEnergy()));
        sameAmounts(inventory.moles(), s);
        assertEquals(2, phases(s), "the gas space stays");
    }
}
