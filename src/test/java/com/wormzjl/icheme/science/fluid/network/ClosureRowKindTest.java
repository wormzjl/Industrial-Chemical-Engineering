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
 * A vessel's closure holds its conservation rows to {@link InventoryEquilibrium#CLOSURE} and its equilibrium rows to the
 * step's tolerance (hold fix 6, 2026-11-24, {@link InventoryEquilibrium#closureNorm}). Cold seed 629's crystal tank stood
 * at 1.0003e-11 on an equilibrium row with every conservation row under 1e-13, and its closure's line search found no
 * descent at that level: the step was refused twenty times. Here a rigid tank of methane and propane, liquid and vapour,
 * is stated slightly off its equilibrium (its pressure variable moved) and given its own amounts, energy and volume as its
 * inventory: its conservation rows stand at rounding and its equilibrium rows at about 3e-10.
 */
class ClosureRowKindTest {
    private static final Runnable NOOP = () -> {};
    private final FluidThermodynamics model = FluidTestSupport.networkModel().on(List.of("Methane", "Propane"));

    private FluidThermodynamics.State twoPhase() {
        var n = new double[model.componentCount()]; n[model.components().indexOf("Methane")] = 60; n[model.components().indexOf("Propane")] = 40;
        var s = model.flashTP(220, 2e6, n, NOOP);
        assertTrue(s.liquidSlotVolume() > 0 && s.vaporVolume() > 0, "liquid and vapour");
        return s;
    }
    private static PhaseLayout layout(FluidThermodynamics model, FluidThermodynamics.State s) {
        return new PhaseLayout(model, s, null, null, PhaseLayout.support(model, s, null, null));
    }
    /** The state with its pressure variable moved by {@code delta} and nothing else. */
    private FluidThermodynamics.State moved(FluidThermodynamics.State s, double delta) {
        var layout = layout(model, s); var x = layout.encode(s); x[layout.pressureVariable()] += delta;
        return layout.decode(x, 0);
    }
    private static PassiveNetwork.Inventory own(FluidThermodynamics.State s, double energy) {
        return new PassiveNetwork.Inventory(s.volume(), PhaseLayout.totalAmounts(s), energy, SolidInventory.EMPTY).withRigid(true);
    }
    /** The closure's rows of {@code s} against {@code inventory}: the largest conservation row and the largest equilibrium row. */
    private double[] rows(FluidThermodynamics.State s, PassiveNetwork.Inventory inventory) {
        var layout = layout(model, s); var x = layout.encode(s); double[] f = new double[layout.size()];
        layout.residual(s, inventory.moles(), inventory.internalEnergy(), inventory.wallCapacity(), Double.NaN, f, 0, x);
        double conservation = 0, equilibrium = 0; int split = layout.conservationRows();
        for (int r = 0; r < f.length; r++) if (r < split) conservation = Math.max(conservation, Math.abs(f[r])); else equilibrium = Math.max(equilibrium, Math.abs(f[r]));
        return new double[]{conservation, equilibrium};
    }

    @Test void aStateWhoseEquilibriumRowsStandUnderTheStepsToleranceIsClosedAtOnce() {
        var base = twoPhase();
        // The equilibrium rows are linear in a small move: scale it to put the largest at 3e-10.
        double probe = 1e-8, reached = rows(moved(base, probe), own(moved(base, probe), moved(base, probe).internalEnergy()))[1];
        var start = moved(base, probe * 3e-10 / reached); var inventory = own(start, start.internalEnergy());
        double[] at = rows(start, inventory);
        System.out.printf(Locale.ROOT, "CLOSURE_ROWS start: conservation %.3e, equilibrium %.3e%n", at[0], at[1]);
        assertTrue(at[0] < 1e-11, "the conservation rows at rounding: " + at[0]);
        assertTrue(at[1] > 1e-11 && at[1] < 1e-9, "an equilibrium row between the closure's and the step's tolerance: " + at[1]);
        assertSame(start, InventoryEquilibrium.close(model, start, inventory, null, Double.NaN, NOOP), "returned at once");
    }

    @Test void aStateWhoseEnergyRowStandsAboveTheClosureIsStillIterated() {
        var base = twoPhase();
        var probe = own(base, base.internalEnergy() + 1); double perJoule = rows(base, probe)[0] - rows(base, own(base, base.internalEnergy()))[0];
        var inventory = own(base, base.internalEnergy() - 2e-11 / perJoule);
        double[] at = rows(base, inventory);
        System.out.printf(Locale.ROOT, "CLOSURE_ROWS energy: conservation %.3e, equilibrium %.3e%n", at[0], at[1]);
        assertEquals(2e-11, at[0], 2e-12, "the energy row at 2e-11");
        var closed = InventoryEquilibrium.close(model, base, inventory, null, Double.NaN, NOOP);
        assertNotSame(base, closed, "iterated");
        double[] end = rows(closed, inventory);
        System.out.printf(Locale.ROOT, "CLOSURE_ROWS energy closed: conservation %.3e, equilibrium %.3e%n", end[0], end[1]);
        assertTrue(end[0] < 1e-11, "closed to the closure's tolerance: " + end[0]);
        assertArrayEquals(inventory.moles(), PhaseLayout.totalAmounts(closed), "every component is the inventory's, exactly");
    }
}
