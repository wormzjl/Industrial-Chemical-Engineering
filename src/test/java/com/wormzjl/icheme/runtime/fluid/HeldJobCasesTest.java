package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.junit.jupiter.api.Test;

/**
 * The jobs that held a large plant, solved again (P7 of batch 2026-12-30-engine-structure-review). Each case under
 * {@code /fluid/jobs/} is one network and one interval as text ({@link SolverJobText}), cut from a save of a test world run by
 * {@code tools/held-job-cases/}. A case must solve, for at most half as much work again as it took when its bound was set, and end in a state that
 * keeps the rules of every plant ({@link #plantRules}); then its own outcome is checked, the one its fault got wrong.
 *
 * <p>The step's own check closes mass and energy in each solve. A bound that a change of the solver moves is restated here with the
 * change; the outcomes are physics and stay.</p>
 */
class HeldJobCasesTest {
    private record Solved(PassiveIntervalSolver.Result result,double[] flows) {
        PassiveNetwork.Reservoir node(long id){return result.graph().reservoirs().stream().filter(n->n.id()==id).findFirst().orElseThrow(()->new AssertionError("no node "+id));}
        /** The mean flow from node {@code from} to its neighbour {@code to}, kg/s. */
        double flow(long from,long to) {
            var g=result.graph();
            for(int i=0;i<g.pipes().size();i++){long a=g.reservoirs().get(g.pipes().get(i).first()).id(),b=g.reservoirs().get(g.pipes().get(i).second()).id();
                if(a==from&&b==to)return flows[i];if(a==to&&b==from)return -flows[i];}
            throw new AssertionError("no pipe "+from+" to "+to);
        }
        /** As {@link #flow}, at the interval's end. */
        double end(long from,long to){return new Solved(result,result.endpointFlows()).flow(from,to);}
    }

    /** Solves case {@code path} for at most {@code calls} state calls. */
    private static Solved solve(String path,long calls) throws IOException {
        String text;try(var in=Objects.requireNonNull(HeldJobCasesTest.class.getResourceAsStream(path),path)){text=new String(in.readAllBytes(),StandardCharsets.UTF_8);}
        var job=SolverJobText.read(text,FluidTestSupport.networkModel());var solver=new RetainedSolver();solver.committed(job.committed());
        boolean counted=SolverDiagnostics.ENABLED;SolverDiagnostics.ENABLED=true;long before=SolverDiagnostics.stateCalls.sum();
        try {
            var result=solver.solve(job.model(),job.network(),job.seconds(),job.settings(),()->{long used=SolverDiagnostics.stateCalls.sum()-before;if(used>calls)throw new AssertionError(path+" takes more than "+calls+" state calls");},job.reads(),job.ports());
            System.out.println("HELD_JOB "+path+" steps "+result.acceptedSubsteps()+"/"+result.rejectedSubsteps()+" calls "+(SolverDiagnostics.stateCalls.sum()-before)+" of "+calls);
            assertEquals(job.seconds(),result.advancedSeconds(),1e-9*job.seconds(),"the whole interval");
            plantRules(job,result);
            return new Solved(result,result.averageMassFlows());
        } finally {SolverDiagnostics.ENABLED=counted;}
    }
    /** What holds in every plant at the interval's end: a supply takes nothing and a sink gives nothing, and a flow valve passes at most its set, never backward. */
    private static void plantRules(SolverJobText.Job job,PassiveIntervalSolver.Result r) {
        var g=r.graph();
        for(int i=0;i<g.pipes().size();i++) {
            var pipe=g.pipes().get(i);double flow=r.endpointFlows()[i];var from=g.reservoirs().get(flow>=0?pipe.first():pipe.second());var to=g.reservoirs().get(flow>=0?pipe.second():pipe.first());
            double least=1e-9+1e-9*Math.abs(flow);String at="connection "+i+", "+flow+" kg/s: ";
            if(Math.abs(flow)<=least)continue;
            assertNotEquals(PassiveNetwork.NodeKind.VOID,from.kind(),at+"a sink gives");
            assertNotEquals(PassiveNetwork.NodeKind.GENERATOR,to.kind(),at+"a supply takes");
            if(!(pipe.control() instanceof FlowControl.ControlValve valve)||valve.bare()&&!valve.pressureControl())continue;
            assertTrue(flow>0,at+"backward through a valve");
            if(valve.source()!=FlowControl.ValveSource.MASS_FLOW&&valve.source()!=FlowControl.ValveSource.VOLUME_FLOW)continue;
            var plan=job.ports().values().stream().filter(p->g.reservoirs().get(pipe.first()).id()==p.node()||g.reservoirs().get(pipe.second()).id()==p.node()).findFirst();
            double set=plan.isPresent()?plan.get().massTarget():valve.targetMassFlow(from.state().mass()/from.state().volume());
            assertTrue(flow<=set*(1+1e-3)+least,at+"over the valve's set of "+set);
        }
    }

    // ---------------- the cases (N: the section of NETWORK_FAULTS_REVIEW.md, batch 2026-12-25-amine-absorption) ----------------

    /** U-800's header gets 1.61 kg/s and its user takes 1.34. The header rises over the import's 156 bar, the import stays shut and the spillback sends the rest
     * back at its set of 160 bar (N1). */
    @Test void theHeaderRisesAndItsSpillbackOpens() throws IOException {
        var job=solve("/fluid/jobs/header-spillback-opens.json",73_000);
        assertEquals(160,job.node(416).state().pressure()/1e5,.05,"the header at its spillback's set, bar");
        assertEquals(0,job.flow(12,472),"the import, kg/s");
        assertEquals(1.3442,job.flow(467,11),.0014,"the user's set, kg/s");
    }
    /** 286 nodes. A machine gives 0.75450356649 kg/s into a header and the valve behind it takes 0.75450356640 (N20). */
    @Test void aHeaderWhoseFlowsBalanceToTheLastDigits() throws IOException {
        solve("/fluid/jobs/header-in-balance.json",420_000);
    }
    /** 238 nodes. Nothing enters the wash header, whose pump has no water; its fittings stand at what their open ways lead to (N20). */
    @Test void aWashHeaderWithoutWater() throws IOException {
        solve("/fluid/jobs/wash-header-without-water.json",110_000);
    }
    /** Light purges push the header's heavier gas out while its outlet is asked for 0.6 kg/s, less than they give: it takes that, and no more (N40). */
    @Test void theHeadersOutletTakesLessThanItsGasGives() throws IOException {
        var job=solve("/fluid/jobs/header-outlet-asks-less.json",3_300);
        assertEquals(.6,job.flow(-9326,-72057594037538560L),6e-4,"the outlet's set, kg/s");
    }
    /** U-500's make-up ring passes on more than its unit takes while its first gas leaves; the unit still gets its 0.668 kg/s (N36). */
    @Test void aMakeupRingAsItsFirstGasLeaves() throws IOException {
        var job=solve("/fluid/jobs/makeup-ring-old-gas.json",48_000);
        assertEquals(.66841,job.end(8892,8231),7e-4,"the unit's hydrogen, kg/s");
    }
    /** A set valve lets water into the empty suction line of a plunger pump that could move far more. The pump moves the 0.489 kg/s that come, on its suction limit
     * at 0.69 bar (N37). */
    @Test void theWashPumpMovesWhatItsLineBrings() throws IOException {
        var job=solve("/fluid/jobs/wash-pump-line-fills.json",23_000);
        assertEquals(.4894,job.end(-72057594037449502L,2338),5e-4,"the valve's set, kg/s");
        assertEquals(.4894,job.end(2338,3497),5e-4,"the pump moves it, kg/s");
        assertEquals(.693,job.node(2338).state().pressure()/1e5,.007,"the suction, bar");
    }
    /** Hot oil reaches a valve over an exchanger full of light gas: it falls through, and the valve goes on its set (N39). */
    @Test void theFirstOilFallsThroughTheValveIntoTheExchanger() throws IOException {
        var job=solve("/fluid/jobs/exchanger-valve-first-oil.json",90_000);
        assertEquals(8.8034,job.end(7117,6815),.0088,"the valve's set, kg/s");
    }
    /** Water replaces the gas between a separator's level valve and the unit boundary behind it: the line passes the boundary's 2.36 kg/s, not the valve's volume of
     * water (N41). */
    @Test void waterBeforeASetAndAUnitBoundary() throws IOException {
        var job=solve("/fluid/jobs/wash-water-arrives.json",190_000);
        assertEquals(2.3562,job.end(-14362,-72057594037474464L),.0024,"the boundary's set, kg/s");
    }
    /** U-600's rich solvent line and a fitting that would take 1.5e-19 mol (N45). The case holds no tags' reactions; its fault was in the tags' first fill. */
    @Test void aFirstFillOfNextToNothing() throws IOException {
        solve("/fluid/jobs/first-fill-of-nothing.json",15_000);
    }
    /** P-502 starts into a line that never held anything, against 135 bar (N16). */
    @Test void theBottomsPumpFillsItsEmptyDischarge() throws IOException {
        var job=solve("/fluid/jobs/bottoms-pump-starts.json",150_000);
        assertTrue(job.end(6802,6806)>0,"the pump delivers");
        assertEquals(0,job.end(10414,7025),"nothing over the column's relief, kg/s");
    }
    /** P-502 at more speed than its column has liquid for: it moves the 23.4 kg/s the column gives, on its suction limit (N16). */
    @Test void theBottomsPumpOutrunsItsColumn() throws IOException {
        var job=solve("/fluid/jobs/bottoms-pump-outruns.json",85_000);
        assertEquals(23.376,job.end(6802,6806),.024,"what the column gives, kg/s");
    }
    /** Three nodes that a full plant's run cut off at the solve limit. */
    @Test void aTeeBetweenATankAndASetValve() throws IOException {
        var job=solve("/fluid/jobs/tee-at-a-tank.json",770);
        assertEquals(1.3464,job.end(13,15),.0014,"the valve's set, kg/s");
    }
    /** U-400 without feed: condensate stands in a cooler's outlet leg (N19). */
    @Test void aCoolersLegWithoutFeed() throws IOException {
        solve("/fluid/jobs/siphon-breaks.json",28_000);
    }
    /** U-400's loop, 48 nodes, as its lines fill for the first time. */
    @Test void theResidueLoopFills() throws IOException {
        solve("/fluid/jobs/residue-loop-fills.json",62_000);
    }
    /** U-400's loop as the first oils come, cut off at the solve limit in the run. */
    @Test void theResidueLoopAsTheOilsCome() throws IOException {
        solve("/fluid/jobs/residue-loop-oils-come.json",23_000);
    }
    /** U-400's loop on gas, 23 steps for one interval: small states change much a step. */
    @Test void theResidueLoopOnGas() throws IOException {
        solve("/fluid/jobs/residue-loop-gas.json",200_000);
    }
    /** U-500 alone at its start: every step size ended in a cycle of device states. */
    @Test void theCrackerLoopStarts() throws IOException {
        solve("/fluid/jobs/cracker-loop-start.json",98_000);
    }
    /** U-500's oil side, cut off at the solve limit in the run. */
    @Test void theCrackersOilSide() throws IOException {
        solve("/fluid/jobs/cracker-loop-oils-come.json",42_000);
    }
    /** U-300's loop, cut off at the solve limit in the run. */
    @Test void theDieselLoopStands() throws IOException {
        solve("/fluid/jobs/diesel-loop-stands.json",19_000);
    }
    /** U-700's sour water, its pump at a tenth of its speed before shut valves: held in the joined world, 18 steps here (N41). */
    @Test void theSourWaterLineBehindShutValves() throws IOException {
        solve("/fluid/jobs/sour-water-line.json",110_000);
    }
    /** 112 nodes over U-800 and three loops after a long hold (joined run 4, tick 12,885). */
    @Test void theHydrogenNetworkAfterALongHold() throws IOException {
        solve("/fluid/jobs/hydrogen-network-late.json",190_000);
    }
    /**
     * The drum that gathers a plant's sour water, 1.2 bar. One of the check valves before it had renewed its stock for so long that 5e-317 mol of a residue cut were left, a
     * share of 0 in both phases (batch 2026-12-31-hold-17039).
     */
    @Test void theSourWaterDrumBehindAWashedOutStock() throws IOException {
        solve("/fluid/jobs/sour-water-drum.json",6_700);
    }
    /** The stock of that case alone: its flash splits what divides into no share too, and loses none of it. */
    @Test void aFlashKeepsACompoundTooScarceToSplit() throws IOException {
        String text;try(var in=Objects.requireNonNull(HeldJobCasesTest.class.getResourceAsStream("/fluid/jobs/sour-water-drum.json"))){text=new String(in.readAllBytes(),StandardCharsets.UTF_8);}
        var job=SolverJobText.read(text,FluidTestSupport.networkModel());long port=-72057594037465470L;
        // The plan as the valve's stock made it, before a port left such a trace out ({@link com.wormzjl.icheme.science.fluid.network.PortPlan}).
        var plan=job.ports().get(port);var held=plan.moles();held[job.model().components().indexOf("crude_pc09")]=5.344098e-317;double total=0;for(double n:held)total+=n;
        double pressure=job.network().reservoirs().stream().filter(n->n.id()==port).findFirst().orElseThrow().state().pressure();
        var split=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(job.model().equilibriumPH(plan.temperature(),pressure,plan.enthalpy()*total,held.clone(),()->{}));
        for(int c=0;c<held.length;c++)assertEquals(held[c],split[c],1e-12*held[c]+Double.MIN_VALUE,job.model().components().get(c));
    }
    /** The rich solvent drum of three absorbers, cut off at the solve limit in the run. */
    @Test void theRichSolventDrum() throws IOException {
        solve("/fluid/jobs/rich-solvent-drum.json",4_300);
    }
}
