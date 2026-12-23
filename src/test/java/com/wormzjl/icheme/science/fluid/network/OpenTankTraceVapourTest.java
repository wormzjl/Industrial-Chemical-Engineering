package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * Hold 2056 of the owner's test world (batch 2026-12-04-test-world-pump-control, HOLD_2056_REVIEW.md): an open 2 290 m3
 * naphtha tank holding 37.8 m3 of light naphtha over 0.40 m3 of water at 302.19 K, its equilibrium oil, water and a trace of
 * vapour (1.9e-6 of its moles). The interval start's solute exchange restates an open vessel by a TP flash at its temperature
 * and pressure ({@code SoluteExchange.stated}), which held the vapour at 9.99e-7 of the moles, under the vanishing share.
 * The closure solved that start without the vapour, the phase check seeded it back above the share from the tank's own
 * split, and the pass loop refused that seed as a repeat of the start's regime, every retry: the island held on "Inventory
 * equilibrium phase cycle". The tank is the save's (island 2056's compound list, its inventory as saved).
 */
class OpenTankTraceVapourTest {
    private static final Runnable NOOP = () -> {};
    private static final List<String> COMPOUNDS = List.of("Methane", "Ethane", "Propane", "Isobutane", "N-butane", "Isopentane", "N-pentane",
            "crude_pc01", "crude_pc02", "crude_pc03", "crude_pc04", "crude_pc05", "crude_pc06", "crude_pc07", "crude_pc08", "crude_pc09", "crude_pc10",
            "crude_pc11", "crude_pc12", "Nitrogen", "Hydrogen", "HydrogenSulfide", "Ethylene", "Propylene", "Butene-1", "Isobutene", "HydrogenChloride");
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel().on(COMPOUNDS, true);
    /** Tank 1838's inventory as saved, mol, in the island's order with water last. */
    private static final double[] MOLES = {46.986079699262454, 780.634829806383, 6989.500467012147, 7630.226159956285, 21284.55666625751,
            26239.828160924615, 37986.041731911675, 149463.26327274882, 66428.07566674359, 0.18193575265230646, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            2.4852854160124706E-12, 0, 6.807270481167198E-8, 3.3835258400135156E-7, 2.267969341510031E-9, 1.035930409959807E-7, 2.6774503447603117E-10,
            22561.85409940058};
    private static final double ENERGY = -1.0034152422794565E10, T = 302.18531465505555, P = 102649.7803485, CAPACITY = 2290.221044466959, LEVEL = 9.0;

    private static double sum(double[] values) { double s = 0; for (double v : values) s += v; return s; }

    @Test void anOpenTankStartedWithItsTraceVapourUnderTheShareClosesWithThatVapour() {
        assertEquals(COMPOUNDS.size() + 1, MOLES.length);
        var inventory = new PassiveNetwork.Inventory(CAPACITY, MOLES.clone(), ENERGY, SolidInventory.EMPTY, LEVEL, true).withAmbient(P);
        double all = sum(MOLES), share = FluidThermodynamics.VANISHING_SHARE * all;
        // The exchange's restatement of an open vessel: its amounts flashed at its temperature and pressure.
        var start = MODEL.flashTP(T, P, MOLES.clone(), NOOP);
        double started = sum(start.vaporAmountsView());
        System.out.println(String.format(Locale.ROOT, "OPEN_TANK start %s vapour %.6f mol (share %.4e)", InventoryEquilibrium.regime(start), started, started / all));
        assertTrue(started > 0 && started < share, "the start holds its vapour under the vanishing share, as the exchange left it: " + started / all);
        var closed = InventoryEquilibrium.solve(MODEL, start, inventory, Double.NaN, NOOP);
        double held = sum(closed.vaporAmountsView());
        System.out.println(String.format(Locale.ROOT, "OPEN_TANK closed %s T %.6f K P %.2f Pa vapour %.6f mol (share %.4e) V %.6f m3",
                InventoryEquilibrium.regime(closed), closed.temperature(), closed.pressure(), held, held / all, closed.volume()));
        assertEquals("LGA", InventoryEquilibrium.regime(closed), "oil, water and the trace of vapour its equilibrium holds");
        assertTrue(held > share, "the vapour stands above the vanishing share");
        // What the closure gives with no cutoff at all. The replay's 0.643 was the cutoff's own error: measured on the phase it left, a
        // compound left out was more than the vapour could miss (fault 12 of batch 2026-12-23-test-world-hydroprocessing).
        assertEquals(.41443, held, .41443 * .001, "the vapour of the untruncated tank");
        assertArrayEquals(MOLES, PhaseLayout.totalAmounts(closed), 1e-12 * all, "the amounts are the inventory's");
        assertEquals(ENERGY, closed.internalEnergy(), 1e-9 * Math.abs(ENERGY), "the energy is the inventory's");
        assertEquals(P, closed.pressure(), 1e-9 * P, "an open tank stands at its ambient");
    }
}
