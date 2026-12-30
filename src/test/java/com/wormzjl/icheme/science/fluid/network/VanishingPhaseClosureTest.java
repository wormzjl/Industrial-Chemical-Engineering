package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.fluid.FluidPresetCatalog;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.solver.SparseNewton;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.Arrays;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * A vanishing phase leaves a vessel's closure before its Newton (batch 2026-11-16-solute-reaction-system, WPD-2;
 * {@code InventoryEquilibrium.close}, {@code FluidThermodynamics.belowShare}). An open tank of live crude at its bubble
 * point holds a bubble of about 4e-8 of its moles (2 mL over 1 905 mol, 4e-6 of its volume): the open wall fixes the
 * pressure, so the gas is judged by moles alone and the bubble folds into the liquid; the closure closes the liquid to
 * the inventory's amounts and energy. Above the share, and in a closed tank (D38 C's case, judged by volume), a vapour
 * stays as it was.
 */
class VanishingPhaseClosureTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final double T = 298.1347, P = 101301.76, MOLES = 1904.606;

    /** The medium crude preset dry, its five lightest compounds scaled by {@code light}, {@code total} mol. */
    private static double[] crude(double light, double total) {
        var preset = FluidPresetCatalog.resolve(CATALOG).stream().filter(p -> p.id().equals("icheme:medium_crude")).findFirst().orElseThrow();
        var x = preset.moleFractions().clone(); x[x.length - 1] = 0;
        for (int c = 0; c < 5; c++) x[c] *= light;
        double sum = 0; for (double v : x) sum += v; for (int c = 0; c < x.length; c++) x[c] *= total / sum;
        return x;
    }
    private static double vapourShare(FluidThermodynamics.State s) { return sum(s.vaporAmountsView()) / sum(s.totals()); }
    private static double sum(double[] v) { double s = 0; for (double x : v) s += x; return s; }
    /** The crude whose TP state at T, P holds {@code share} of its moles as vapour (light ends bisected). */
    private static FluidThermodynamics.State atShare(double share) {
        double lo = 0, hi = 1;
        for (int i = 0; i < 60; i++) { double mid = .5 * (lo + hi); if (vapourShare(MODEL.flashTP(T, P, crude(mid, MOLES), NOOP)) > share) hi = mid; else lo = mid; }
        return MODEL.flashTP(T, P, crude(.5 * (lo + hi), MOLES), NOOP);
    }
    private static PassiveNetwork.Inventory open(FluidThermodynamics.State s, double energy) {
        return new PassiveNetwork.Inventory(s.volume(), PhaseLayout.totalAmounts(s), energy, SolidInventory.EMPTY, 1, true).withAmbient(P);
    }
    private static String exact(FluidThermodynamics.State s) {
        return String.format(Locale.ROOT, "T=%a P=%a V=%a U=%a vapour=%a mol", s.temperature(), s.pressure(), s.volume(), s.internalEnergy(), sum(s.vaporAmountsView()));
    }
    /** The closed state's energy row against the inventory's: U + P_ambient (V - V_start) - U_target, over U_target. */
    private static double energyRow(FluidThermodynamics.State closed, PassiveNetwork.Inventory inventory, double workFrom) {
        return (closed.internalEnergy() + inventory.ambient() * (closed.volume() - workFrom) - inventory.internalEnergy()) / Math.abs(inventory.internalEnergy());
    }

    @Test void anOpenTanksVanishingBubbleFoldsAndTheTankCloses() {
        var start = atShare(4.4e-8);
        double share = vapourShare(start);
        assertTrue(share > 1e-9 && share < 1e-6, "a bubble between the trace share and the vanishing share: " + share);
        assertTrue(start.vaporVolume() > 1e-6 * start.volume(), "above the share by volume: " + start.vaporVolume() / start.volume());
        // The booked energy a step leaves it with: half a joule less, as a step's restate finds it.
        var inventory = open(start, start.internalEnergy() - .5);
        var closed = InventoryEquilibrium.close(MODEL, start, inventory, null, start.volume(), NOOP);
        System.out.printf(Locale.ROOT, "VANISHING_CLOSURE open bubble: start share %.3e (volume %.3e) -> %s; energy row %.3e%n", share, start.vaporVolume() / start.volume(), exact(closed), energyRow(closed, inventory, start.volume()));
        assertEquals(0, sum(closed.vaporAmountsView()), "the bubble folded into the liquid");
        assertArrayEquals(inventory.moles(), PhaseLayout.totalAmounts(closed), "every component is the inventory's, exactly");
        assertEquals(0, energyRow(closed, inventory, start.volume()), 1e-11, "closed to the inventory's energy");
        assertEquals(P, closed.pressure(), 1e-6, "at its ambient");
    }

    /**
     * A closure that has no answer after its vanishing bubble was folded (batch 2026-12-30-work-limit-and-last-resort, bundled fuzz seed 47): the
     * vessel's own solve reads the failed Newton's last point, which holds the liquid alone, and refuses. Read in the layout of the start, whose bubble
     * has unknowns of its own, that point ran past its end.
     */
    @Test void aFailedClosureIsReadInTheLayoutItWasSolvedIn() {
        var start = atShare(4.4e-8);
        // 1e9 J taken from 1 905 mol, far below any temperature the crude has: no closure on any phases.
        var inventory = open(start, start.internalEnergy() - 1e9);
        var refused = assertThrows(SparseNewton.Nonconvergence.class, () -> InventoryEquilibrium.solve(MODEL, start, inventory, Double.NaN, NOOP));
        System.out.printf(Locale.ROOT, "VANISHING_CLOSURE no answer: %s%n", refused.getMessage());
    }

    @Test void anOpenTanksVapourAboveTheShareStays() {
        var start = atShare(1e-5);
        var inventory = open(start, start.internalEnergy() - .5);
        var closed = InventoryEquilibrium.close(MODEL, start, inventory, null, start.volume(), NOOP);
        System.out.printf(Locale.ROOT, "VANISHING_CLOSURE open vapour 1e-5: start share %.3e -> %s%n", vapourShare(start), exact(closed));
        assertTrue(vapourShare(closed) > 1e-6, "the vapour stays: " + vapourShare(closed));
    }

    @Test void anOpenVesselThatBoilsKeepsItsVapour() {
        var start = atShare(1e-3);
        var inventory = open(start, start.internalEnergy() + 2000);
        var closed = InventoryEquilibrium.close(MODEL, start, inventory, null, start.volume(), NOOP);
        System.out.printf(Locale.ROOT, "VANISHING_CLOSURE open boiling: start share %.3e -> share %.3e %s%n", vapourShare(start), vapourShare(closed), exact(closed));
        assertTrue(vapourShare(closed) > vapourShare(start), "a heated open vessel boils on: " + vapourShare(closed));
    }

    /**
     * D38 C's case: a closed, liquid-full tank pressed taut (316 kPa, above its 101 325 Pa ambient), whose last bubble is
     * about 2.6e-7 of its moles: kept, judged by volume, on the same path as before the open-vessel rule.
     */
    @Test void aClosedTanksBubbleBelowTheMoleShareStays() {
        double pressed = 316e3, target = 2.6e-7; double lo = 0, hi = 1;
        for (int i = 0; i < 60; i++) { double mid = .5 * (lo + hi); if (vapourShare(MODEL.flashTP(T, pressed, crude(mid * 8, MOLES), NOOP)) > target) hi = mid; else lo = mid; }
        var start = MODEL.flashTP(T, pressed, crude(.5 * (lo + hi) * 8, MOLES), NOOP);
        assertTrue(start.vaporVolume() > 1e-6 * start.volume(), "the bubble is above the share by volume: " + start.vaporVolume() / start.volume());
        var inventory = new PassiveNetwork.Inventory(start.volume(), PhaseLayout.totalAmounts(start), start.internalEnergy() - .5, SolidInventory.EMPTY);
        var closed = InventoryEquilibrium.close(MODEL, start, inventory, null, start.volume(), NOOP);
        System.out.printf(Locale.ROOT, "VANISHING_CLOSURE closed bubble: start share %.3e (volume %.3e, %.1f mL) -> %s%n", vapourShare(start), start.vaporVolume() / start.volume(), start.vaporVolume() * 1e6, exact(closed));
        assertTrue(closed.pressure() > inventory.ambient(), "the wall is taut");
        assertTrue(sum(closed.vaporAmountsView()) > 0, "a closed tank keeps its bubble");
    }
}
