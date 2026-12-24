package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.fluid.support.ConservationAssertions;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** A vessel that runs dry within a step, behind a flow valve (batch 2026-12-23-test-world-hydroprocessing, fault 21). */
class DrainedVesselTest extends PortFixture {
    private static PassiveNetwork.Pipe pipe(long id,int a,int b,FlowControl control){return new PassiveNetwork.Pipe(id,a,b,List.of(new PipeResistance.Geometry(5,.05,4.5e-5,0)),control);}
    /** A drum of 4 m3 holding {@code kilograms} of water at 330 K and the ambient, 6 m above a void, behind a valve set to {@code target} kg/s. */
    private PassiveNetwork drum(double kilograms,double target) {
        double[] n=new double[mw.length];n[water]=kilograms/mw[water];
        var state=model.flashTP(330,PhaseLayout.AMBIENT_PRESSURE,n,NOOP);
        var drum=new PassiveNetwork.Reservoir(1,6,state,PassiveNetwork.NodeKind.RESERVOIR,new PassiveNetwork.Inventory(4,PhaseLayout.totalAmounts(state),state.internalEnergy(),state.solids()));
        var nodes=List.of(drum,PassiveNetwork.placeholderJunction(2,3,nitrogenAt(PhaseLayout.AMBIENT_PRESSURE)),new PassiveNetwork.Reservoir(3,0,nitrogenAt(PhaseLayout.AMBIENT_PRESSURE),PassiveNetwork.NodeKind.VOID));
        var valve=new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,target,PortPlan.COLUMN_SENSOR,0);
        return PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,List.of(pipe(11,0,1,new FlowControl.Passive()),pipe(12,1,2,valve))),model);
    }

    /**
     * The solver keeps the factorizations of four structures. A pass that runs a vessel dry states it as a junction; written into
     * the array the kept keys hold, that made them unfindable, and an island with a drum that runs dry kept every one (600 MB an
     * interval on 50 nodes).
     */
    @Test void aVesselThatRunsDryLeavesNoStructureBehind() {
        var solver=new PassiveStepSolver(model);
        for(double kilograms:new double[]{.5,.6,.7,.8,.9,1,1.1,1.2}) {
            var graph=drum(kilograms,3);var result=solver.solve(graph,1,NOOP);
            assertTrue(mass(result.inventories().get(0).moles())<1e-6,"the drum runs dry: "+kilograms);
            assertTrue(solver.keptStructures()<=4,"structures kept: "+solver.keptStructures());
        }
    }

    /**
     * A drum of 2.16 kg behind a valve set to 1.56 kg/s keeps 0.6 kg over a step of 1 s. The open valve empties it, and the pass that
     * regulates after that still stated it empty, giving 2.16 kg/s to a valve that takes 1.56: no root, and the valve opened again.
     */
    @Test void aValveThatRegulatesHoldsBackTheDrumItsOpenPassEmptied() {
        for(double target:new double[]{.8,1.56,2}) {
            var graph=drum(2.16,target);
            var result=new PassiveStepSolver(model).solve(graph,1,NOOP,List.of(FlowControl.Mode.PASSIVE,FlowControl.Mode.VALVE_OPEN));
            assertEquals(FlowControl.Mode.VALVE_REGULATING,result.modes().get(1));
            assertEquals(target,result.massFlows()[1],1e-6*target);assertEquals(2.16-target,mass(result.inventories().get(0).moles()),1e-6);
        }
    }
}
