package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.solver.SparseNewton;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * A junction's mixing and normalization rows carry their exact slopes in the junction's own total-amount columns (batch
 * 2026-11-24-junction-trace-slope). Coking seed 15 held because a tee holding four cracked gases at 1e-24 to 1e-21 (scaled)
 * received them from its tank at shares of 1e-6 to 1e-3: the rows stood at those shares, the Newton's difference step of
 * 1e-6 of the trace moved them by 1e-28, below their rounding, the four columns came out empty and every step size met the
 * same singular matrix. The liquids here are two crude cuts and n-pentane at 298.15 K, all liquid, so the tee stays one phase.
 */
class JunctionAmountSlopeTest {
    private static final Runnable NOOP=()->{};
    private final FluidThermodynamics model=FluidTestSupport.networkModel().on(List.of("N-pentane","crude_pc05","crude_pc08","Nitrogen"));
    private final int pentane=model.components().indexOf("N-pentane"),light=model.components().indexOf("crude_pc05"),heavy=model.components().indexOf("crude_pc08");
    private final double[] mw=model.molecularWeights();

    private FluidThermodynamics.State liquid(double pressure,double[] moles){return model.flashTP(298.15,pressure,moles,NOOP);}
    private double[] moles(double pc05,double pc08,double nPentane){double[] n=new double[mw.length];n[light]=pc05;n[heavy]=pc08;n[pentane]=nPentane;return n;}

    /** The rows {@link PhaseLayout#junctionRows} states at {@code x}, with {@code fractions} arriving and {@code weight}. */
    private static double[] rows(PhaseLayout layout,double[] x,double[] fractions,double weight) {
        double[] r=new double[layout.size()];var state=layout.decode(x,0);
        layout.junctionRows(state,fractions,state.enthalpy()/state.mass(),0,0,r,0,x,weight);
        return r;
    }

    /** Proves the formula: with every component above 1e-3 of the total, each exact slope equals a central difference of the rows to 1e-6. */
    @Test void theExactSlopesAreTheRowsDifferenceWhereTheDifferenceResolves() {
        var state=liquid(250000,moles(.5,.3,.2));var layout=new PhaseLayout(model,state);
        double[] x=layout.encode(state),fractions=new double[mw.length];fractions[light]=.45;fractions[heavy]=.4;fractions[pentane]=.15;
        double weight=830;int checked=0;
        for(int component:new int[]{light,heavy,pentane}) {
            int local=layout.amountVariable(component);
            double[] slopes=new double[layout.size()];boolean[] exact=new boolean[layout.size()];
            assertTrue(layout.junctionAmountSlopes(state,weight,local,slopes,exact),"component "+component+" has a total-amount column");
            double h=1e-6*Math.abs(x[local]);double[] up=x.clone(),down=x.clone();up[local]+=h;down[local]-=h;
            double[] above=rows(layout,up,fractions,weight),below=rows(layout,down,fractions,weight);
            double largest=0;for(int r=0;r<slopes.length;r++)if(exact[r])largest=Math.max(largest,Math.abs(slopes[r]));
            for(int r=0;r<slopes.length;r++)if(exact[r]) {
                double difference=(above[r]-below[r])/(2*h);
                assertEquals(slopes[r],difference,1e-6*largest,"component "+component+" row "+r+": exact "+slopes[r]+", difference "+difference);
                checked++;
            }
        }
        // Three columns, each with two mixing rows (three components, the bulk has none) and the normalization.
        assertEquals(9,checked,"rows stated");
        // A slot ratio, the temperature and the pressure have no exact slope here.
        double[] none=new double[layout.size()];boolean[] marked=new boolean[layout.size()];
        assertFalse(layout.junctionAmountSlopes(state,weight,layout.pressureVariable(),none,marked),"the pressure column");
        for(boolean m:marked)assertFalse(m,"nothing written for the pressure column");
    }

    /** The defect's case at the layout level: a trace at X = 1e-22 with 1e-4 arriving gets the exact diagonal, where the difference gives 0. */
    @Test void aTraceBesideALargeArrivingShareHasItsExactDiagonal() {
        var start=liquid(250000,moles(.6,.4,1e-22));var layout=new PhaseLayout(model,start);
        double[] x=layout.encode(start);int local=layout.amountVariable(pentane);
        x[local]=1e-22;var state=layout.decode(x,0);
        double[] fractions=new double[mw.length];fractions[pentane]=1e-4;fractions[light]=.6;fractions[heavy]=.4-1e-4;
        double weight=830;
        double[] slopes=new double[layout.size()];boolean[] exact=new boolean[layout.size()];
        assertTrue(layout.junctionAmountSlopes(state,weight,local,slopes,exact));
        double[] n=PhaseLayout.totalAmounts(state);double share=n[pentane]*mw[pentane]/state.mass();
        double expected=weight*layout.amountScale()*mw[pentane]*(1-share)/state.mass();
        // The pentane's mixing row: the basis holds the bulk (the largest amount) last, so pentane has a row of its own.
        int row=-1;
        double[] probe=x.clone();probe[local]+=1;double[] base=rows(layout,x,fractions,weight),moved=rows(layout,probe,fractions,weight);
        for(int r=0;r<layout.size();r++)if(exact[r]&&Math.abs(base[r]+weight*fractions[pentane])<1e-6*weight*fractions[pentane]&&moved[r]!=base[r])row=r;
        assertTrue(row>=0,"the pentane's mixing row stands at the arriving share");
        assertNotEquals(0,slopes[row],"the trace's diagonal");
        assertEquals(expected,slopes[row],1e-12*Math.abs(expected),"the trace's diagonal");
        // The Newton's own step on this column (1e-6 of the trace) moves the row by less than its rounding.
        double step=1e-6*PhaseLayout.traceDifferenceScale(x[local]);double[] trial=x.clone();trial[local]+=step;
        double difference=(rows(layout,trial,fractions,weight)[row]-base[row])/step;
        System.out.printf(Locale.ROOT,"JUNCTION_TRACE_SLOPE exact %.12e, expected %.12e, difference at the Newton step %.3e (row %.6e)%n",slopes[row],expected,difference,base[row]);
    }

    /**
     * The defect's case at the step level: a tee holding n-pentane at 1e-22 of its amount, the light cut arriving from one
     * generator and pentane from another through a thin line, the tee draining to a void; the step starts with the pentane
     * line flowing. The step converges, the tee ends at the mixing value of its rows, and every component closes.
     */
    @Test void aTeeHoldingATraceItsInflowBringsConvergesAtTheMixingValue() {
        var feed=liquid(300000,moles(1,0,0));var pentaneFeed=liquid(300000,moles(0,0,1));
        var tee=liquid(250000,moles(1,0,1e-22));var air=model.initialNitrogenCharge(1,298.15,101325,NOOP);
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,feed,PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(2,0,pentaneFeed,PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(3,0,tee,PassiveNetwork.NodeKind.JUNCTION),new PassiveNetwork.Reservoir(4,0,air,PassiveNetwork.NodeKind.VOID));
        PipeResistance.Geometry main=new PipeResistance.Geometry(10,.01,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),thin=new PipeResistance.Geometry(10,.003,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
        var graph=PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(nodes,List.of(new PassiveNetwork.Pipe(10,0,2,main),new PassiveNetwork.Pipe(11,1,2,thin),
                new PassiveNetwork.Pipe(12,2,3,main))),model);
        var held=graph.reservoirs().get(2).inventory().moles();double heldTotal=0;for(double v:held)heldTotal+=v;
        assertTrue(held[pentane]<=1e-21*heldTotal,"the tee holds pentane as a trace: "+held[pentane]+" of "+heldTotal);

        double[] flows={.1,.005,.105};var solver=new PassiveStepSolver(model);
        var modes=new ArrayList<FlowControl.Mode>();for(int i=0;i<flows.length;i++)modes.add(FlowControl.Mode.PASSIVE);
        solver.carry=new PassiveStepSolver.CarriedPoint(graph.pipes().stream().map(PassiveNetwork.Pipe::identity).toList(),PassiveStepSolver.nodeIds(graph),
                graph.reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList(),List.of(),false,flows.clone(),flows.clone(),new double[flows.length],List.copyOf(modes));
        double dt=4;PassiveStepSolver.Result result;
        try{result=solver.solve(graph,dt,NOOP);}
        catch(SparseNewton.Nonconvergence failure){fail("the step is held: "+failure.getMessage());return;}

        double[] q=result.massFlows();
        assertTrue(q[1]>0,"pentane flows into the tee: "+q[1]+" kg/s");
        // The tee's rows mix its start stock with what arrives over the step (backward Euler on its own holdup).
        double heldMass=0;for(int c=0;c<held.length;c++)heldMass+=held[c]*mw[c];
        double mixing=(held[pentane]*mw[pentane]/dt+q[1])/(heldMass/dt+q[0]+q[1]);
        var end=result.states().get(2);double share=PhaseLayout.totalAmounts(end)[pentane]*mw[pentane]/end.mass();
        System.out.printf(Locale.ROOT,"JUNCTION_TRACE_STEP flows %.6e %.6e %.6e kg/s; pentane share %.12e against the mixing value %.12e; %d Newton iterations%n",
                q[0],q[1],q[2],share,mixing,result.numerical().iterations());
        assertEquals(mixing,share,1e-9,"the tee's pentane share is its rows' mixing value");

        // The tee's own holdup closes against the boundaries, component by component and in mass.
        double[] external=new double[mw.length];for(var transfer:result.boundaries()){var n=transfer.moles();for(int c=0;c<n.length;c++)external[c]+=n[c];}
        var after=result.inventories().get(2).moles();double massError=0,startMass=0;
        for(int c=0;c<after.length;c++) {
            double error=Math.abs(after[c]-held[c]-external[c])/Math.max(1,held[c]);
            assertTrue(error<1e-12,"component "+c+" ledger "+error);
            massError+=(after[c]-held[c]-external[c])*mw[c];startMass+=held[c]*mw[c];
        }
        assertTrue(Math.abs(massError)<1e-12*Math.max(1,startMass),"mass ledger "+massError);
    }
}
