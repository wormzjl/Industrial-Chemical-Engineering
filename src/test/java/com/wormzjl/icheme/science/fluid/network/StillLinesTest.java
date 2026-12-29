package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.thermo.TestPhases;
import com.wormzjl.icheme.science.machine.CentrifugalPump;
import org.junit.jupiter.api.Test;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * S48 of batch 2026-12-25-amine-absorption ({@link StillLines}): liquid runs down into a still line under its vessel and the gas in
 * it rises, so a pump that was built on gas has its liquid. U-500's P-502 under D-502: a drum 6 m over a centrifugal pump whose
 * suction line of 21 m and 0.25 m bore was minted on gas, against 142 bar.
 */
final class StillLinesTest extends PortFixture {
    private static final PipeResistance.Geometry SUCTION=new PipeResistance.Geometry(21,.25,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),DISCHARGE=new PipeResistance.Geometry(20,.15,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final double SIZE=20,DRUM=9,PUMP=3,DELIVERY=142e5;
    private static final int LINE=1;

    /** A closed vessel of {@link #SIZE} m3 holding {@code level} of water under nitrogen at 2 bar. */
    private PassiveNetwork.Reservoir drum(double level) {
        var unit=waterUnderNitrogen(level,2e5);var n=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(unit);for(int c=0;c<n.length;c++)n[c]*=SIZE;
        return vessel(model.flashTP(298.15,2e5,n,NOOP));
    }
    private PassiveNetwork.Reservoir vessel(FluidThermodynamics.State s) {
        return new PassiveNetwork.Reservoir(1,DRUM,s,PassiveNetwork.NodeKind.RESERVOIR,new PassiveNetwork.Inventory(SIZE,com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(s),s.internalEnergy()).withRigid(true));
    }
    private PassiveNetwork.Reservoir fitting(long id,double y,FluidThermodynamics.State s){return new PassiveNetwork.Reservoir(id,y,s,PassiveNetwork.NodeKind.JUNCTION);}
    private static FlowControl.Machine pump(double speed){return new FlowControl.Machine(new CentrifugalPump(.05,2000,.7),speed,true);}
    private static PassiveNetwork.Pipe outlet(int to){return new PassiveNetwork.Pipe(10,0,to,List.of(SUCTION),new FlowControl.Passive(),0,null,PassiveNetwork.PhasePort.LIQUID,PassiveNetwork.PhasePort.BULK);}
    /** The drum, its suction line's fitting on {@code held}, the pump at {@code speed} and what it delivers against. */
    private PassiveNetwork plant(PassiveNetwork.Reservoir drum,FluidThermodynamics.State held,double speed) {
        return new PassiveNetwork(List.of(drum,fitting(2,PUMP,held),fitting(3,PUMP,waterSupply(200e5)),new PassiveNetwork.Reservoir(4,PUMP,waterSupply(DELIVERY),PassiveNetwork.NodeKind.VOID)),
                List.of(outlet(LINE),new PassiveNetwork.Pipe(11,LINE,2,DISCHARGE,pump(speed)),new PassiveNetwork.Pipe(12,2,3,DISCHARGE,new FlowControl.Passive())));
    }
    private PassiveIntervalSolver.Result run(PassiveNetwork graph,PassiveIntervalSolver.Result committed) {
        // Every job of an island starts so: from its committed interval, on a solver that holds nothing else.
        var solver=new PassiveIntervalSolver(model);solver.replayStart(graph,committed);
        return solver.solve(graph,5,PassiveIntervalSolver.Settings.defaults(),NOOP);
    }
    private static double density(PassiveNetwork graph,int node){var s=graph.reservoirs().get(node).state();return s.mass()/s.volume();}
    private static double sum(double[] n){return Arrays.stream(n).sum();}

    /** What {@code r}'s vessels and fittings hold more than {@code before}'s, less what crossed its boundaries: nothing. */
    private void assertClosed(PassiveNetwork before,PassiveIntervalSolver.Result r) {
        double[] a=owned(before),b=owned(r.graph()),gross=new double[a.length];double energy=ownedEnergy(r.graph())-ownedEnergy(before),scale=Math.abs(ownedEnergy(before));
        for(int c=0;c<a.length;c++){gross[c]=Math.abs(a[c]);b[c]-=a[c];}
        for(var booked:r.boundaries()) {
            assertNotEquals(ConservativeTransport.BoundaryTransfer.Kind.MINT,booked.kind());
            var n=booked.moles();for(int c=0;c<b.length;c++){b[c]-=n[c];gross[c]+=Math.abs(n[c]);}
            energy-=booked.totalEnergyJoule();scale+=Math.abs(booked.totalEnergyJoule());
        }
        energy-=r.pumpWorkJoule();scale+=Math.abs(r.pumpWorkJoule());
        for(int c=0;c<b.length;c++)assertEquals(0,b[c],1e-11*Math.max(1,gross[c]),model.components().get(c));
        assertEquals(0,energy,1e-9*scale,"energy");
    }

    /** The exchange alone closes to the bit, on moles and energy; the pump lifts in the interval it is made in. */
    @Test
    void aPumpOnGasUnderItsDrumsLiquidLifts() {
        var first=run(plant(drum(.04),nitrogenAt(2e5),1),null);
        // Nothing is known of the lines' flows before the first interval: no trade, only the gas that rises in its seconds (RisingGas), 0.3 of the fitting's 0.56 kg.
        assertEquals(FlowControl.Mode.CLOSED,first.endpointModes().get(1));assertTrue(density(first.graph(),LINE)<10,density(first.graph(),LINE)+" kg/m3");
        var graph=first.graph();var flows=first.endpointFlows();
        var swap=StillLines.exchange(graph,graph,model,new boolean[3],flows,NOOP);assertTrue(swap.moved());
        double[] a=owned(graph),b=owned(swap.graph());
        for(int c=0;c<a.length;c++)assertEquals(a[c],b[c],Math.ulp(a[c])*2,model.components().get(c));
        assertEquals(ownedEnergy(graph),ownedEnergy(swap.graph()),4*Math.ulp(ownedEnergy(graph)));
        assertEquals(PassiveNetwork.bufferMass(graph.reservoirs().get(LINE),model),PassiveNetwork.bufferMass(swap.graph().reservoirs().get(LINE),model),1e-12);
        assertEquals(1,swap.transfers().size());assertEquals(0,swap.transfers().getFirst().netMassKg(),1e-15);
        assertFalse(StillLines.exchange(swap.graph(),swap.graph(),model,new boolean[3],flows,NOOP).moved(),"once");

        var second=run(graph,first);
        assertClosed(graph,second);
        assertTrue(second.endpointFlows()[1]>10,second.endpointFlows()[1]+" kg/s, "+second.endpointModes());
        assertTrue(density(second.graph(),LINE)>900);
        double pressure=second.graph().reservoirs().getFirst().state().pressure();
        System.out.printf(Locale.ROOT,"STILL_LINE drum %.4g bar, %.1f kg/s, steps %d+%d, buffer %.3f kg%n",pressure/1e5,second.endpointFlows()[1],second.acceptedSubsteps(),second.rejectedSubsteps(),PassiveNetwork.bufferMass(graph.reservoirs().get(LINE),model));
        assertClosed(second.graph(),run(second.graph(),second));
    }

    /** A line that climbs over the nozzle keeps its gas, whether a fitting or only the pipe between two of them stands there: the pump stays closed. */
    @Test
    void aLineOverTheNozzleKeepsItsGas() {
        var plain=plant(drum(.5),nitrogenAt(2e5),1);var pipes=new ArrayList<>(plain.pipes());pipes.set(0,pipes.getFirst().withCrest(DRUM+1));
        var over=new PassiveNetwork(List.of(plain.reservoirs().get(0),fitting(2,DRUM+1,nitrogenAt(2e5)),plain.reservoirs().get(2),plain.reservoirs().get(3),fitting(5,PUMP,nitrogenAt(2e5))),
                List.of(outlet(LINE),new PassiveNetwork.Pipe(13,LINE,4,SUCTION),new PassiveNetwork.Pipe(11,4,2,DISCHARGE,pump(1)),new PassiveNetwork.Pipe(12,2,3,DISCHARGE,new FlowControl.Passive())));
        for(var graph:List.of(new PassiveNetwork(plain.reservoirs(),pipes),over)) {
            PassiveIntervalSolver.Result r=null;int pump=graph.pipes().size()-2;
            for(int k=0;k<4;k++){r=run(r==null?graph:r.graph(),r);assertEquals(FlowControl.Mode.CLOSED,r.endpointModes().get(pump));assertEquals(0,r.endpointFlows()[pump]);}
            assertTrue(density(r.graph(),LINE)<5);
        }
        // Up to the nozzle's own height, over and down again, it floods.
        pipes.set(0,pipes.getFirst().withCrest(DRUM));var before=run(new PassiveNetwork(plain.reservoirs(),pipes),null);
        assertTrue(run(before.graph(),before).endpointFlows()[1]>10);
    }

    /** A nozzle in the drum's side, a block over the drum's own height: the line starts there. Level with it the line floods, over it it keeps its gas, and a drum without liquid gives none. */
    @Test
    void aLineStartsAtItsNozzlesHeight() {
        for(double top:new double[]{DRUM+1,DRUM+2}) {
            var plain=PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(drum(.5),fitting(2,top,nitrogenAt(2e5)),fitting(3,PUMP,nitrogenAt(2e5))),
                    List.of(outlet(LINE).withCrest(top).withNozzle(DRUM+1),new PassiveNetwork.Pipe(11,LINE,2,SUCTION))),model);
            var swap=StillLines.exchange(plain,plain,model,new boolean[2],new double[2],NOOP);
            for(int j:new int[]{1,2})assertEquals(top==DRUM+1,density(swap.graph(),j)>900,top+" at "+j);
        }
        var dry=PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(vessel(model.initialNitrogenCharge(SIZE,298.15,2e5,NOOP)),fitting(2,PUMP,model.initialNitrogenCharge(1,350,2e5,NOOP))),
                List.of(outlet(LINE).withCrest(DRUM+1).withNozzle(DRUM+1))),model);
        assertFalse(StillLines.exchange(dry,dry,model,new boolean[1],new double[1],NOOP).moved());
    }

    /** The pressure a fitting starts on is the one the step's balance gives it at rest: the drum's, the head of the liquid in it, and the column of the line. */
    @Test
    void aFloodedFittingStartsAtItsPressureAtRest() {
        var graph=PassiveNetwork.sizeJunctionHoldups(plant(drum(.5),nitrogenAt(2e5),0),model);
        var swap=StillLines.exchange(graph,graph,model,new boolean[3],new double[3],NOOP);var rest=run(swap.graph(),null);
        assertEquals(0,rest.endpointFlows()[0],1e-9);
        assertEquals(rest.graph().reservoirs().get(LINE).state().pressure()-rest.graph().reservoirs().getFirst().state().pressure(),
                swap.graph().reservoirs().get(LINE).state().pressure()-swap.graph().reservoirs().getFirst().state().pressure(),200);
    }

    /** The drum's first liquid before the pump starts, or after: the same plant at the end. */
    @Test
    void theOrderOfTheFirstLiquidAndTheStartIsNoMatter() {
        var ends=new ArrayList<PassiveNetwork>();
        for(boolean liquidFirst:new boolean[]{true,false}) {
            var last=run(plant(vessel(model.initialNitrogenCharge(SIZE,298.15,2e5,NOOP)),nitrogenAt(2e5),0),null);
            for(int event=0;event<2;event++) {
                boolean liquid=liquidFirst==(event==0);var nodes=new ArrayList<>(last.graph().reservoirs());var pipes=new ArrayList<>(last.graph().pipes());
                if(liquid)nodes.set(0,drum(.2));else pipes.set(1,new PassiveNetwork.Pipe(11,LINE,2,DISCHARGE,pump(1)));
                last=run(new PassiveNetwork(nodes,pipes),last);
                if(event==0)assertEquals(liquidFirst,density(last.graph(),LINE)>900,"a drum's liquid fills its line whether the pump runs or not");
            }
            var r=run(last.graph(),last);assertTrue(r.endpointFlows()[1]>10,"liquid first "+liquidFirst+": "+r.endpointModes());assertTrue(density(r.graph(),LINE)>900);
            ends.add(r.graph());
        }
        for(var end:ends)assertTrue(TestPhases.waterVolume(end.reservoirs().getFirst().state())<.2*SIZE);
    }

    /** A drain at rest under a drum fills to its shut end, hop by hop; water sinks under oil and oil stays over water. */
    @Test
    void aDrainAtRestFillsAndWaterSinksUnderOil() {
        double[] n=new double[mw.length];int hexane=index("N-hexane");n[hexane]=1;var oil=model.flashTP(298.15,2e5,n,NOOP);
        for(var held:List.of(nitrogenAt(2e5),oil)) {
            var graph=new PassiveNetwork(List.of(drum(.5),fitting(2,6,held),fitting(3,1,held),new PassiveNetwork.Reservoir(4,0,nitrogenAt(101325),PassiveNetwork.NodeKind.VOID)),
                    List.of(outlet(LINE),new PassiveNetwork.Pipe(11,LINE,2,DISCHARGE),new PassiveNetwork.Pipe(12,2,3,List.of(DISCHARGE),new FlowControl.Passive()).withForbiddenDirections(3)));
            var sized=PassiveNetwork.sizeJunctionHoldups(graph,model);
            var swap=StillLines.exchange(sized,sized,model,new boolean[]{false,false,true},new double[3],NOOP);
            for(int j:new int[]{1,2}){assertTrue(density(swap.graph(),j)>900,held+" at "+j);assertEquals(1,mass(swap.graph().reservoirs().get(j).inventory().moles())/mass(sized.reservoirs().get(j).inventory().moles()),1e-12);}
            assertEquals(2,swap.transfers().size());for(var t:swap.transfers())assertEquals(0,t.netMassKg(),1e-12);
            double[] a=owned(sized),b=owned(swap.graph());for(int c=0;c<a.length;c++)assertEquals(a[c],b[c],1e-15*Math.max(1,a[c]));
            assertEquals(ownedEnergy(sized),ownedEnergy(swap.graph()),1e-15*Math.abs(ownedEnergy(sized)));
        }
        double[] m=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(oil);for(int c=0;c<m.length;c++)m[c]*=.5*SIZE/oil.volume();m[nitrogen]=2e5*.5*SIZE/(FluidThermodynamics.R*298.15);
        var graph=PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(vessel(model.flashTP(298.15,2e5,m,NOOP)),fitting(2,6,waterSupply(2e5))),List.of(outlet(LINE))),model);
        assertFalse(StillLines.exchange(graph,graph,model,new boolean[1],new double[1],NOOP).moved());
    }

    /** A line that flows is its flow's to fill, and one that lets nothing back up keeps its gas; no flows known, nothing is still. */
    @Test
    void aLineThatFlowsOrLetsNothingBackIsUntouched() {
        var graph=PassiveNetwork.sizeJunctionHoldups(plant(drum(.5),nitrogenAt(2e5),1),model);var shut=new boolean[3];
        assertFalse(StillLines.exchange(graph,graph,model,shut,new double[]{5,5,5},NOOP).moved());
        assertFalse(StillLines.exchange(graph,graph,model,shut,null,NOOP).moved());
        var pipes=new ArrayList<>(graph.pipes());pipes.set(0,pipes.getFirst().withForbiddenDirections(2));var check=new PassiveNetwork(graph.reservoirs(),pipes);
        assertFalse(StillLines.exchange(check,check,model,shut,new double[3],NOOP).moved());
        pipes.set(0,graph.pipes().getFirst().withBlockedDirections(3));
        assertFalse(StillLines.exchange(graph,new PassiveNetwork(graph.reservoirs(),pipes),model,shut,new double[3],NOOP).moved(),"a settled bed");
        assertTrue(StillLines.exchange(graph,graph,model,shut,new double[3],NOOP).moved());
        // A drum with no room for the line's gas keeps it out.
        var full=PassiveNetwork.sizeJunctionHoldups(plant(drum(.99),nitrogenAt(2e5),1),model);
        assertFalse(StillLines.exchange(full,full,model,shut,new double[3],NOOP).moved());
    }

    /** The sum of the contents of a line and its drum stands as the streams carry them: the tag pass closes on the transfers. */
    @Test
    void theStreamsCarryWhatTheyMove() {
        var graph=PassiveNetwork.sizeJunctionHoldups(plant(drum(.5),nitrogenAt(2e5),1),model);
        var swap=StillLines.exchange(graph,graph,model,new boolean[3],new double[3],NOOP);var moved=swap.transfers().getFirst();
        double[] rose=moved.reverse().componentMoles(),own=graph.reservoirs().get(LINE).inventory().moles(),down=moved.forward().componentMoles(),now=swap.graph().reservoirs().get(LINE).inventory().moles();
        for(int c=0;c<own.length;c++){assertEquals(own[c],rose[c],1e-15*Math.max(1,own[c]));assertEquals(now[c],down[c],1e-15*Math.max(1,now[c]));}
        assertTrue(sum(down)>0&&sum(rose)>0);
    }
}
