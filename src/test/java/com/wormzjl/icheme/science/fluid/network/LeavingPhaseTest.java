package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.thermo.TestPhases;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A phase that leaves a fitting within a step (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md section 9): two fittings of nitrogen in line, the second with water
 * standing in it, and a hot dry supply. The step's start lays the second out for what the first held as it began, still cold, and so with its water; the first is hot by the
 * end, and takes it. A pass laid out with a phase that cannot stand has no root: in the hydrogen network its Newton followed such a phase down to 1e-40 of the fitting and
 * stalled. It ends now where the phase falls under the vanishing share, and the next pass goes without it.
 */
class LeavingPhaseTest extends PortFixture {
    private static final PipeResistance.Geometry LINE=new PipeResistance.Geometry(10,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final int AQUEOUS=4,WET=2;
    private final PassiveStepSolver solver=new PassiveStepSolver(model);

    private FluidThermodynamics.State dryNitrogen(double t,double p){double[] n=new double[mw.length];n[nitrogen]=1;return model.flashTP(t,p,n,NOOP);}
    /** Nitrogen at its dew point with {@code share} of the moles over it, as water. */
    private FluidThermodynamics.State wetNitrogen(double share) {
        double[] n=new double[mw.length];n[nitrogen]=1;n[water]=.5;
        var soaked=model.flashTP(318.15,1e6,n,NOOP);n[water]=(TestPhases.waterVapor(soaked)+share)/(1-share);
        return model.flashTP(318.15,1e6,n,NOOP);
    }
    /** The line after one step of 3 ms, whose start is the balance's; the next step starts from what the fittings hold. */
    private PassiveNetwork line(double share,double hot) {
        var graph=PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(
                new PassiveNetwork.Reservoir(1,0,dryNitrogen(hot,1.01e6),PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2,0,dryNitrogen(318.15,1e6),PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3,0,wetNitrogen(share),PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(4,0,dryNitrogen(318.15,.99e6),PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10,0,1,LINE),new PassiveNetwork.Pipe(11,1,2,LINE),new PassiveNetwork.Pipe(12,2,3,LINE))),model);
        return after(graph,solver.solve(graph,.003,NOOP));
    }
    private static PassiveNetwork after(PassiveNetwork graph,PassiveStepSolver.Result step) {
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();
        for(int i=0;i<graph.reservoirs().size();i++) {
            var node=graph.reservoirs().get(i);
            nodes.add(node.fixed()?node:new PassiveNetwork.Reservoir(node.id(),node.elevation(),step.states().get(i),node.kind(),step.inventories().get(i)));
        }
        return new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers());
    }

    @Test void aFittingsWaterLeavesInOnePassMore() {
        var graph=line(.007,420);var held=graph.reservoirs().get(WET).state();
        assertEquals(.007,TestPhases.waterLiquid(held)/total(held),.001,"the fitting's water phase");
        double[] start=owned(graph);boolean enabled=SolverDiagnostics.ENABLED;SolverDiagnostics.ENABLED=true;
        try {
            long left=SolverDiagnostics.phasesLeft.sum(),passes=SolverDiagnostics.activeSetPasses.sum(),states=SolverDiagnostics.stateCalls.sum();
            var step=solver.solve(graph,.2,NOOP);
            left=SolverDiagnostics.phasesLeft.sum()-left;passes=SolverDiagnostics.activeSetPasses.sum()-passes;
            System.out.println("LEAVING_PHASE passes="+passes+" left="+left+" stateCalls="+(SolverDiagnostics.stateCalls.sum()-states));
            assertEquals(1,left,"the pass that empties the water ends there");
            assertEquals(2,passes,"the one without it is the step");
            assertEquals(0,TestPhases.waterLiquid(step.states().get(WET)),"no water phase is left");
            double[] now=owned(after(graph,step));
            for(var b:step.boundaries())for(int c=0;c<now.length;c++)now[c]-=b.moles()[c];
            for(int c=0;c<now.length;c++)assertEquals(start[c],now[c],1e-10*Math.max(1,start[c]),"component "+c);
            assertTrue(step.inventories().get(WET).moles()[water]>0,"what is left of the water is in the gas");
        } finally{SolverDiagnostics.ENABLED=enabled;}
    }

    /** The Newton can pass under the share on its way to a point that holds the phase: the check of the point without it gives it back, and the pass after goes to its end. */
    @Test void aPhaseTheConvergedPointGivesBackStands() {
        var graph=line(.05,420);boolean enabled=SolverDiagnostics.ENABLED;SolverDiagnostics.ENABLED=true;
        try {
            long left=SolverDiagnostics.phasesLeft.sum(),passes=SolverDiagnostics.activeSetPasses.sum();
            var step=solver.solve(graph,.4,NOOP);
            left=SolverDiagnostics.phasesLeft.sum()-left;passes=SolverDiagnostics.activeSetPasses.sum()-passes;
            System.out.println("LEAVING_PHASE_BACK passes="+passes+" left="+left+" water="+TestPhases.waterLiquid(step.states().get(WET)));
            assertEquals(1,left,"struck once, and not again after it is given back");
            assertEquals(3,passes,"the one that emptied it, the one without it, and the step");
            assertTrue(TestPhases.waterLiquid(step.states().get(WET))>1e-3,"the step's end holds the water");
        } finally{SolverDiagnostics.ENABLED=enabled;}
    }

    @Test void aPhaseIsJudgedAgainstWhatTheStepStartedWith() {
        var wet=wetNitrogen(.007);var film=film(wet,1e-8);var dry=dryNitrogen(318.15,1e6);
        assertEquals(AQUEOUS,PhaseActiveSet.leaving(wet,wet,film),"0.7 % at the start, 1e-8 now: it leaves");
        assertEquals(0,PhaseActiveSet.leaving(film(wet,1e-9),wet,film),"one that grew since the start stays");
        assertEquals(AQUEOUS,PhaseActiveSet.leaving(dry,wet,film),"where the start had none, against the pass's own");
        assertEquals(0,PhaseActiveSet.leaving(wet,wet,wet));
        int[] struck={0,AQUEOUS},standing={0,0};
        var without=solver.phaseSet.without(List.of(film,film),struck);
        assertSame(film,without.get(0));
        assertEquals(0,FluidThermodynamics.phaseBits(without.get(1))&AQUEOUS);
        assertArrayEquals(film.totals(),without.get(1).totals(),1e-15,"what it held joins the gas");
        PhaseActiveSet.givenBack(List.of(wet,dry),struck,standing);
        assertArrayEquals(new int[]{0,0},standing);assertArrayEquals(new int[]{0,AQUEOUS},struck);
        PhaseActiveSet.givenBack(List.of(wet,wet),struck,standing);
        assertArrayEquals(new int[]{0,AQUEOUS},standing,"given back: it stands");assertArrayEquals(new int[]{0,0},struck);
    }
    /** A pass without the phase that fails gives it back: the fitting as it was before the strike, the other nodes as they are now. */
    @Test void aFailedPassGivesBackWhatWasStruck() {
        var wet=wetNitrogen(.007);var dry=dryNitrogen(318.15,1e6);var now=dryNitrogen(320,1e6);
        int[] struck={AQUEOUS,0},standing={0,0};
        var again=PhaseActiveSet.unstruck(List.of(dry,now),List.of(wet,wet),struck,standing);
        assertSame(wet,again.get(0));assertSame(now,again.get(1));
        assertArrayEquals(new int[]{AQUEOUS,0},standing);assertArrayEquals(new int[]{0,0},struck);
    }
    /** {@code wet} with {@code moles} of its water as liquid. */
    private FluidThermodynamics.State film(FluidThermodynamics.State wet,double moles) {
        double[] aqueous=new double[mw.length];aqueous[water]=moles;
        return model.adoptingState(wet.temperature(),wet.pressure(),wet.vaporAmountsView().clone(),new double[mw.length],aqueous,null);
    }
    private static double total(FluidThermodynamics.State s){double t=0;for(double n:s.totals())t+=n;return t;}
}
