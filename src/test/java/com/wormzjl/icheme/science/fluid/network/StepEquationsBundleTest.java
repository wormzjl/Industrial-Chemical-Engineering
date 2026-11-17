package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A node a pass does not lay out reads no prepared bundle (batch 2026-11-16-solute-reaction-system, WPV-1, seed 116 of the
 * WPC-1 campaign). A bundle holds one temperature's terms and its slot serves any node (P-18): a pass takes over the
 * previous pass's slots by index, and only a laid-out node refills its own. A vessel laid out in one pass and dry in the
 * next of the same step (D59: a trace of gas, nothing arriving) kept its slot's bundle at the earlier trial's temperature,
 * and its gas viscosity refused it ("Prepared viscosities belong to another model/temperature"), holding the island.
 */
class StepEquationsBundleTest extends PortFixture {
    /** A 1 atm nitrogen generator at 304.39 K feeding a 1 m3 nitrogen tank, and beside them a tank holding only a trace of nitrogen at 298.15 K. */
    private PassiveNetwork graph() {
        var n=new double[mw.length];n[nitrogen]=1;
        var supply=model.flashTP(304.39,150000,n,NOOP);
        var trace=new double[mw.length];trace[nitrogen]=101325*1e-7/(FluidThermodynamics.R*298.15);
        var residue=model.flashTP(298.15,101325,trace,NOOP);
        var dry=new PassiveNetwork.Inventory(1,com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(residue),residue.internalEnergy(),residue.solids());
        var line=new PipeResistance.Geometry(10,.02,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,supply,PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(2,0,nitrogenAt(101325)),
                new PassiveNetwork.Reservoir(3,0,residue,PassiveNetwork.NodeKind.RESERVOIR,dry)),List.of(new PassiveNetwork.Pipe(11,0,1,line)));
    }

    @Test void aNodeWithoutALayoutReadsNoBundleOfAnotherTemperature() {
        var solver=new PassiveStepSolver(model);
        solver.solve(graph(),.1,NOOP);
        var pass=solver.preparedPass;int dry=2;
        assertNull(pass.layout[dry],"the trace tank is dry in this pass (D59)");
        assertTrue(FluidThermodynamics.holdsFluid(pass.graph.reservoirs().get(dry).state()),"it holds fluid: its viscosity is no empty vessel's ambient one");
        // Its transport as the pass decodes it with no bundle in its slot.
        Arrays.fill(pass.cachedStates,null);pass.cachedPrepared[dry]=null;
        pass.residual(pass.initial());double plain=pass.cachedTransport[dry].viscosity();
        // The slot as a pass that laid the node out leaves it: a live bundle at that pass's trial temperature.
        Arrays.fill(pass.cachedStates,null);pass.cachedPrepared[dry]=model.prepare(304.39,null);
        assertDoesNotThrow(()->pass.residual(pass.initial()),"a node without a layout reads no bundle of another temperature");
        assertEquals(plain,pass.cachedTransport[dry].viscosity(),"and its transport is the one it has without a bundle");
    }
}
