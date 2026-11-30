package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A connection's flow column is differenced on the flow's own side, never across zero flow (batch
 * 2026-11-30-flow-difference-side; {@link StepEquations#differenceSide}). What a pipe carries comes from its upstream end,
 * so its endpoints' rows have a kink at zero flow. From a flow {@code F = -5e-7} kg/s a forward difference of
 * {@code h = 1e-6} kg/s ends at {@code +5e-7}: it would give {@code near slope x |F|/h + far slope x (F+h)/h}, here half of
 * each side's slope, the entry of neither side (the formula; the test is not run with the rule removed). The backward
 * difference ends at {@code -1.5e-6} and stays on the near side, whose slope the Newton step needs.
 *
 * <p>The rig: two 1 m3 tanks of nitrogen and methane at 298.15 K and 1 atm, one 90 % nitrogen and the other 90 % methane,
 * joined by one pipe, after one accepted step (the flow near zero), with the pipe's flow then set to {@code -5e-7} kg/s: the
 * second tank donates, the first receives.
 */
class FlowDifferenceSideTest {
    private static final Runnable NOOP=()->{};
    private static final double FLOW=-5e-7,H=1e-6,DELTA=1e-8;
    private final FluidThermodynamics model=FluidTestSupport.networkModel();
    private final int nitrogen=model.components().indexOf("Nitrogen"),methane=model.components().indexOf("Methane");

    private FluidThermodynamics.State tank(double nitrogenShare) {
        double total=101325/(FluidThermodynamics.R*298.15);double[] n=new double[model.componentCount()];
        n[nitrogen]=nitrogenShare*total;n[methane]=(1-nitrogenShare)*total;
        return model.flashTP(298.15,101325,n,NOOP);
    }
    /** The accepted equations of one step of the two tanks, and their accepted point. */
    private record Solved(StepEquations equations,double[] x) {}
    private Solved solved() {
        var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,tank(.9)),new PassiveNetwork.Reservoir(2,0,tank(.1))),
                List.of(new PassiveNetwork.Pipe(5,0,1,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0))));
        var solver=new PassiveStepSolver(model);
        solver.solve(graph,.05,NOOP);
        var equations=solver.acceptedEquations();
        assertNotNull(equations,"a step was accepted");
        return new Solved(equations,solver.acceptedPoint());
    }

    @Test void aFlowColumnIsDifferencedBackwardOnlyWhereTheForwardStepWouldCrossZero() {
        var e=solved().equations();int flow=e.edgeOffset;
        assertEquals(-H,e.differenceSide(flow,-5e-7,H),"a flow at -5e-7 kg/s: the forward step would cross zero");
        assertEquals(H,e.differenceSide(flow,-2e-6,H),"a flow at -2e-6: the forward step stays negative");
        assertEquals(H,e.differenceSide(flow,0,H),"a flow at zero: forward");
        assertEquals(H,e.differenceSide(flow,5e-7,H),"a positive flow: forward");
        int node=e.offsets[0];
        assertTrue(node<e.edgeOffset,"the first node's column precedes the flow columns");
        assertEquals(H,e.differenceSide(node,-5e-7,H),"a node column: forward at any value");
    }

    @Test void theReceivingTanksBalanceEntryInTheFlowColumnIsTheNearSidesSlope() {
        var solved=solved();var e=solved.equations();double[] x=solved.x().clone();
        int flow=e.edgeOffset;x[flow]=FLOW;
        int size=e.size();int[][] columnRows=e.columnRows();
        int[] offsets=new int[size+1];for(int c=0;c<size;c++)offsets[c+1]=offsets[c]+columnRows[c].length;
        int[] rows=new int[offsets[size]];for(int c=0;c<size;c++)System.arraycopy(columnRows[c],0,rows,offsets[c],columnRows[c].length);
        double[] base=e.residual(x),entries=new double[rows.length];
        assertEquals(1,e.differenceScale(flow,FLOW),"a small flow is differenced at 1e-6 kg/s");
        assertEquals(size,e.differentiateEntries(x,base,H,offsets,rows,entries,NOOP),"the block sweep sweeps every column");
        // The central difference wholly on the negative side: -5e-7 plus and minus 1e-8 kg/s.
        double[] up=x.clone(),down=x.clone();up[flow]=FLOW+DELTA;down[flow]=FLOW-DELTA;
        double[] fu=e.residual(up),fd=e.residual(down);
        // The receiving tank (node 0, the pipe's first end at a negative flow): the row of its block that moves most with
        // the flow is the balance row of the component the two tanks differ in.
        int lo=e.offsets[0],hi=lo+e.layout[0].size(),best=-1;double largest=0;
        for(int k=offsets[flow];k<offsets[flow+1];k++) {
            int row=rows[k];if(row<lo||row>=hi)continue;
            double central=(fu[row]-fd[row])/(2*DELTA);
            if(Math.abs(central)>largest){largest=Math.abs(central);best=k;}
        }
        assertTrue(best>=0&&largest>0,"the receiving tank's rows move with the flow");
        int row=rows[best];double central=(fu[row]-fd[row])/(2*DELTA);
        assertEquals(central,entries[best],1e-4*Math.abs(central),"the entry is the near side's slope (row "+row+")");
    }
}
