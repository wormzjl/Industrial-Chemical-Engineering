package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import static org.junit.jupiter.api.Assertions.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.transport.MixtureViscosity;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * Owner decisions D42 and D43 (PHASE_PORTS_REVIEW.md "The certificate is the gauge: rest at 0.1 Pa, zero-flow loops, saved
 * crude cases (2026-10-13)"): the rest step reads drives and flows against a gauge of 0.1 Pa, and a loop of connections
 * is at rest only when its net drive is below that too. The rule on graphs stated directly; the world gate tests are
 * {@code runtime.fluid.RestResolutionWorldTest}.
 */
class RestResolutionTest {
    private final FluidThermodynamics model=FluidTestSupport.networkModel();
    private final PipeResistance.Geometry run=new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private FluidThermodynamics.State water(double pressure) {
        double[] n=new double[model.hydrocarbon.componentCount()+1];n[n.length-1]=1;
        return model.flashTP(298.15,pressure,n,()->{});
    }
    /** A water generator {@code excess} Pa above a 1 atm nitrogen void, through a water junction {@code junction} Pa above the
     * void, all level, 1 m runs. */
    private PassiveNetwork line(double excess,double junction) {
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,water(101325+excess),PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2,0,water(101325+junction),PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3,0,model.initialNitrogenCharge(1,298.15,101325,()->{}),PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10,0,1,run),new PassiveNetwork.Pipe(11,1,2,run)));
    }
    /** {@link #line(double, double)} with the junction standing where the generator does. */
    private PassiveNetwork line(double excess){return line(excess,excess);}

    /** Restated under owner decision D58: the gauge stands where stock is (the generator and the void), and a junction's own
     * pressure is its relaxation row's state, no gauge; a drive is read from stock to stock along the junctions. */
    @Test void aDriveAtOrBelowTheResolutionIsNoDriveAndOneAboveItIsSolved() {
        assertTrue(NetworkReduction.atRest(line(.05),model),"the generator 0.05 Pa above its void: a gauge reads no difference");
        assertFalse(NetworkReduction.atRest(line(.2),model),"0.2 Pa drives the generator's water into the void");
        assertFalse(NetworkReduction.atRest(line(.2,0),model),"0.2 Pa drives it whatever the junction's own pressure");
        assertTrue(NetworkReduction.atRest(line(0,.2),model),"a junction 0.2 Pa above both 1 atm ends is no drive: it holds no stock");
        assertTrue(NetworkReduction.atRest(line(0,-.2),model),"nor 0.2 Pa below them");
        // The state is never rounded: the rest interval returns the graph to the last bit.
        var graph=line(.05);var rest=NetworkReduction.restInterval(graph,5);
        assertSame(graph,rest.graph());assertEquals(101325+.05,rest.graph().reservoirs().get(1).state().pressure(),0.0);
    }

    @Test void aFlowAboveWhatTheResolutionDrivesIsAFlow() {
        var graph=line(0);
        // Poiseuille on 1 m of 0.05 m: 0.1 Pa / (128 mu L / (pi rho d^4)), 0.017 kg/s in 298 K water (the generator's run,
        // water at both ends) and 0.001 kg/s in 1 atm nitrogen (the run into the void: the smaller of its two ends).
        double water=NetworkReduction.resolutionFlow(graph,model,0,new MixtureViscosity.Workspace());
        double q=NetworkReduction.resolutionFlow(graph,model,1,new MixtureViscosity.Workspace());
        assertEquals(.0172,water,.0172*.05,"water run's flow resolution");
        assertEquals(.00099,q,.00099*.05,"the run into the nitrogen void reads the gas end");
        assertTrue(NetworkReduction.atRest(graph,model,new double[]{.5*water,.5*q}),"half the resolution flow: no flow");
        assertFalse(NetworkReduction.atRest(graph,model,new double[]{0,2*q}),"twice the resolution flow: a flow, whatever the drive reads");
    }

    /** An interval of {@code seconds} over {@code graph} that ends as it began, each connection passing {@code share} of what the resolution drives through it. */
    private PassiveIntervalSolver.Result passing(PassiveNetwork graph,double share,double seconds) {
        double[] q=new double[graph.pipes().size()];for(int e=0;e<q.length;e++)q[e]=share*NetworkReduction.resolutionFlow(graph,model,e,new MixtureViscosity.Workspace());
        var rest=NetworkReduction.restInterval(graph,seconds);var states=graph.reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList();
        return new PassiveIntervalSolver.Result(graph,seconds,q,1,0,0,List.of(),Map.of(),rest.endpointModes(),rest.endpointHeads(),q,PipeTransfer.sample(graph,states,q,seconds));
    }
    /** Main ruling of 2026-12-28: what an interval moved is read against the same gauge as what could move it, a flow on its connection and its loss along the path. */
    @Test void anIntervalThatMovedNothingAGaugeReadsWasRest() {
        var line=still(1);var chain=still(3);
        assertTrue(NetworkReduction.movedNothing(line,model,passing(line,.4,5),5,null),"0.04 Pa spent in each of two runs");
        assertFalse(NetworkReduction.movedNothing(line,model,passing(line,1.1,5),5,null),"a flow over the resolution");
        assertFalse(NetworkReduction.movedNothing(line,model,passing(line,.6,5),5,null),"0.12 Pa between the generator and the void, whatever each run spends");
        assertFalse(NetworkReduction.movedNothing(line,model,passing(line,.4,4),5,null),"a second short of its interval");
        assertTrue(NetworkReduction.movedNothing(chain,model,passing(chain,.2,5),5,null),"0.08 Pa over four");
        assertFalse(NetworkReduction.movedNothing(chain,model,passing(chain,.3,5),5,null),"0.12 Pa over four");
        assertFalse(NetworkReduction.movedNothing(line(0),model,passing(line(0),0,5),5,null),"water that meets gas comes down whatever one interval found");
    }
    /** A 1 atm nitrogen generator, {@code fittings} junctions in a row and a void, all nitrogen. */
    private PassiveNetwork still(int fittings) {
        var gas=model.initialNitrogenCharge(1,298.15,101325,()->{});var nodes=new ArrayList<PassiveNetwork.Reservoir>();var pipes=new ArrayList<PassiveNetwork.Pipe>();
        for(int i=0;i<fittings+2;i++)nodes.add(new PassiveNetwork.Reservoir(1+i,0,gas,i==0?PassiveNetwork.NodeKind.GENERATOR:i==fittings+1?PassiveNetwork.NodeKind.VOID:PassiveNetwork.NodeKind.JUNCTION));
        for(int i=0;i<fittings+1;i++)pipes.add(new PassiveNetwork.Pipe(10+i,i,i+1,run));
        return new PassiveNetwork(nodes,pipes);
    }
    /** What drives just over the resolution is solved on, interval after interval: it fills what it runs into. */
    @Test void aDriveJustOverTheResolutionKeepsRunning() {
        var graph=line(.13);
        assertFalse(NetworkReduction.atRest(graph,model));
        var solved=new PassiveIntervalSolver(model).solve(graph,5,new PassiveIntervalSolver.Settings(5,80,1024),()->{});
        for(double q:solved.averageMassFlows())assertTrue(q>0,"it flows: "+Arrays.toString(solved.averageMassFlows()));
    }

    /** Four nitrogen junctions in a ring (0-1-2-3-0); node {@code fixed}, when not negative, is a generator instead. */
    private PassiveNetwork ring(int fixed) {
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();var gas=model.initialNitrogenCharge(1,298.15,101325,()->{});
        for(int i=0;i<4;i++)nodes.add(new PassiveNetwork.Reservoir(i+1,0,gas,i==fixed?PassiveNetwork.NodeKind.GENERATOR:PassiveNetwork.NodeKind.JUNCTION));
        var pipes=new ArrayList<PassiveNetwork.Pipe>();for(int i=0;i<4;i++)pipes.add(new PassiveNetwork.Pipe(10+i,i,(i+1)%4,run));
        return new PassiveNetwork(nodes,pipes);
    }
    private static double[][] drives(double... forward){var d=new double[forward.length][];for(int i=0;i<d.length;i++)d[i]=new double[]{forward[i],-forward[i]};return d;}

    /** A 1 atm water generator, three junctions in a row and a 1 atm nitrogen void: a chain of four connections. */
    private PassiveNetwork chain() {
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();
        nodes.add(new PassiveNetwork.Reservoir(1,0,water(101325),PassiveNetwork.NodeKind.GENERATOR));
        for(int i=0;i<3;i++)nodes.add(new PassiveNetwork.Reservoir(2+i,0,water(101325),PassiveNetwork.NodeKind.JUNCTION));
        nodes.add(new PassiveNetwork.Reservoir(5,0,model.initialNitrogenCharge(1,298.15,101325,()->{}),PassiveNetwork.NodeKind.VOID));
        var pipes=new ArrayList<PassiveNetwork.Pipe>();for(int i=0;i<4;i++)pipes.add(new PassiveNetwork.Pipe(10+i,i,i+1,run));
        return new PassiveNetwork(nodes,pipes);
    }

    @Test void aPathOfJunctionsIsDrivenByTheDifferenceBetweenTheNodesAtItsEnds() {
        var chain=chain();
        assertTrue(NetworkReduction.pathDriven(chain,drives(.05,.05,.05,.05)),"0.05 Pa on each tee: 0.2 Pa between the generator and the void");
        assertFalse(NetworkReduction.pathDriven(chain,drives(.02,.02,.02,.02)),"0.08 Pa end to end: below the gauge");
        assertFalse(NetworkReduction.pathDriven(chain,drives(.05,-.05,.05,-.05)),"no drive between the ends");
    }

    /** A 1 atm water generator, a junction and a 1 atm nitrogen void: connection 0 from the generator into the junction,
     * connection 1 from the junction into the void, and {@code parallel} more connections from the generator into the
     * junction. */
    private PassiveNetwork leg(int parallel) {
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,water(101325),PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2,0,water(101325),PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3,0,model.initialNitrogenCharge(1,298.15,101325,()->{}),PassiveNetwork.NodeKind.VOID));
        var pipes=new ArrayList<PassiveNetwork.Pipe>(List.of(new PassiveNetwork.Pipe(10,0,1,run),new PassiveNetwork.Pipe(11,1,2,run)));
        for(int i=0;i<parallel;i++)pipes.add(new PassiveNetwork.Pipe(12+i,0,1,run));
        return new PassiveNetwork(nodes,pipes);
    }

    /** Batch 2026-11-23-drum-island-hold (E1): the drum's drain leg read +99.71 Pa leaving the drum in its own column and 0
     * back in the junction's, and the walk that left and returned by that one connection kept an idle island solved every
     * slice; a connection carries one flow, so its two columns are no drive. */
    @Test void aPathDoesNotReturnByTheConnectionItLeftBy() {
        double[][] drain={{99.71,0},{-813.5,Double.NEGATIVE_INFINITY}};
        assertFalse(NetworkReduction.pathDriven(leg(0),drain),"99.71 - 813.5 Pa towards the void; the return by connection 0 is no path");
        double[][] parallel={{99.71,0},{-813.5,Double.NEGATIVE_INFINITY},{0,0}};
        assertTrue(NetworkReduction.pathDriven(leg(1),parallel),"out by connection 0 and back by another connection: 99.71 Pa round the junction");
    }

    /** Batch 2026-11-23-drum-island-hold (E1): the dead leg behind the column port (three junctions, columns of -9.35, 3.84
     * and 3.37 Pa one way and 0 the other) read a drive by adding each vertical connection's two columns between two
     * junctions every round; the one path, from its far end to the port, sums 0. */
    @Test void aPathCrossesEachConnectionOnceInTheDirectionTravelled() {
        var dead=chain();
        double[][] leg={{Double.NEGATIVE_INFINITY,0},{-9.35,0},{3.84,0},{3.37,0}};
        assertFalse(NetworkReduction.pathDriven(dead,leg),"from the far end to the port: 0 Pa; nothing leaves the port");
        double[][] bistable={{Double.NEGATIVE_INFINITY,0},{-9.35,0},{3.84,0},{3.37,.2}};
        assertTrue(NetworkReduction.pathDriven(dead,bistable),"0.2 Pa from the far end to the port is a drive");
    }

    /** Four nitrogen junctions in a ring (0-1-2-3-0) and a water generator (node 4) joined to junction 0 by connection 4 and,
     * when {@code both}, to junction 2 by connection 5. */
    private PassiveNetwork ringWithStock(boolean both) {
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();var gas=model.initialNitrogenCharge(1,298.15,101325,()->{});
        for(int i=0;i<4;i++)nodes.add(new PassiveNetwork.Reservoir(i+1,0,gas,PassiveNetwork.NodeKind.JUNCTION));
        nodes.add(new PassiveNetwork.Reservoir(5,0,water(101325),PassiveNetwork.NodeKind.GENERATOR));
        var pipes=new ArrayList<PassiveNetwork.Pipe>();for(int i=0;i<4;i++)pipes.add(new PassiveNetwork.Pipe(10+i,i,(i+1)%4,run));
        pipes.add(new PassiveNetwork.Pipe(14,4,0,run));if(both)pipes.add(new PassiveNetwork.Pipe(15,4,2,run));
        return new PassiveNetwork(nodes,pipes);
    }

    /** Batch 2026-11-23-drum-island-hold (E1): a walk round a ring of junctions adds the ring's net drive every lap; a path
     * visits each junction once, so the stock node's paths, not the laps, decide. */
    @Test void aPathVisitsEachJunctionOnce() {
        assertFalse(NetworkReduction.pathDriven(ringWithStock(false),drives(.04,.04,.04,.04,0)),"one connection to the ring: no path, whatever the laps add");
        assertFalse(NetworkReduction.pathDriven(ringWithStock(true),drives(.04,.04,.04,.04,0,0)),"0.08 Pa on the best path; the laps would read 0.16 Pa and more");
        assertTrue(NetworkReduction.pathDriven(ringWithStock(true),drives(.06,.06,.06,.06,0,0)),"0.12 Pa from the generator through two junctions and back");
    }

    @Test void aLoopIsDrivenByItsNetDriveNotByEachConnection() {
        var ring=ring(-1);
        assertTrue(NetworkReduction.loopDriven(ring,drives(.05,.05,.05,.05)),"0.05 Pa on each of four connections: 0.2 Pa net around the loop circulates");
        assertFalse(NetworkReduction.loopDriven(ring,drives(.02,.02,.02,.02)),"0.08 Pa net: below the gauge, no circulation");
        assertFalse(NetworkReduction.loopDriven(ring,drives(.05,-.05,.05,-.05)),"no net drive around the loop");
        var blocked=drives(.05,.05,.05,.05);blocked[2][0]=Double.NEGATIVE_INFINITY;
        assertFalse(NetworkReduction.loopDriven(ring,blocked),"a direction one connection forbids carries no circulation");
        assertFalse(NetworkReduction.loopDriven(ring(2),drives(.05,.05,.05,.05)),"nothing circulates through a generator");
    }
}
