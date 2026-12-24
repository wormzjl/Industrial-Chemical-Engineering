package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A vessel closes to what it holds beside traces far under what a linear solve resolves (batch 2026-12-23-test-world-hydroprocessing,
 * fault 23): the cold separator of a hydrogen loop, 330,531 mol of hydrogen over water, as the first oil's traces reach it.
 */
class TraceVesselClosureTest extends PortFixture {
    /** The separator: the butane and the heaviest cuts as they were measured, all of them stated in the gas. */
    private FluidThermodynamics.State separator() {
        double[] gas=new double[mw.length],free=new double[mw.length];
        gas[index("Hydrogen")]=330531;gas[water]=283;free[water]=34196.6;gas[index("N-butane")]=1.93567e-18;
        double[] cuts={1.30343e-16,4.19748e-15,8.15258e-14,1.76525e-12,4.04387e-11,1.30765e-9,1.72901e-9,1.56492e-9,1.21485e-9,6.43289e-10,3.13100e-10,1.75835e-10};
        for(int k=0;k<cuts.length;k++)gas[index(String.format(Locale.ROOT,"crude_pc%02d",k+1))]=cuts[k];
        return model.state(312.886,1.4502e7,gas,new double[mw.length],free);
    }

    @Test void aVesselClosesBesideTracesUnderTheSolvesRounding() {
        var state=separator();var node=new PassiveNetwork.Reservoir(1,0,state);int[] checks={0};
        var closed=InventoryEquilibrium.solve(model,state,node.inventory(),Double.NaN,()->checks[0]++);
        assertArrayEquals(PhaseLayout.totalAmounts(state),PhaseLayout.totalAmounts(closed),"every trace is kept exactly");
        assertEquals(state.internalEnergy(),closed.internalEnergy(),1e-10*Math.abs(state.internalEnergy()));
        assertEquals(state.volume(),closed.volume(),1e-7*state.volume());
        assertEquals(state.temperature(),closed.temperature(),.1);
        assertTrue(checks[0]<5000,"evaluations "+checks[0]);
    }

    /** One rule for the step and the closures: what is held bounds a step at 99 % of itself, a trace bounds nothing and keeps 1 %. */
    @Test void aTraceBoundsNoClosureStep() {
        var state=separator();var layout=new PhaseLayout(model,state,null,null,PhaseLayout.support(model,state,null,null));
        double[] x=layout.encode(state),d=new double[x.length],candidate=x.clone();
        int trace=layout.amountVariable(index("N-butane")),held=layout.amountVariable(index("Hydrogen"));
        d[trace]=-1e-15;assertEquals(1,layout.amountStep(x,d));
        candidate[trace]+=d[trace];layout.keepTraces(x,candidate);assertEquals(.01*x[trace],candidate[trace]);
        d[held]=-2*x[held];assertEquals(.495,layout.amountStep(x,d),1e-15);
        candidate[held]=-x[held];layout.keepTraces(x,candidate);assertEquals(-x[held],candidate[held],"a held amount is the step's bound to keep");
    }
}
