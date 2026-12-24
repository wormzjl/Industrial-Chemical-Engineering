package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.*;
import org.junit.jupiter.api.Test;

class FlowControlTest {
    // W3b: on the refinery network, whose cubic holds water (the tjl20 packages hold none); its first compounds are tjl20's.
    private final FluidThermodynamics model=com.wormzjl.icheme.fluid.support.FluidTestSupport.model(MaterialCatalog.bundled(),"icheme:refinery");
    /** Two 1 m3 vessels of one component at 350 K and {@code pa}, {@code pb}, joined by 10 m of 5 cm pipe with {@code control}. */
    private PassiveNetwork line(double pa,double pb,int component,FlowControl control) {
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();
        for(double p:new double[]{pa,pb}){double[] n=new double[model.componentCount()];n[component]=1;var unit=model.flashTP(350,p,n,()->{});n[component]/=unit.volume();nodes.add(new PassiveNetwork.Reservoir(nodes.size(),0,model.flashTP(350,p,n,()->{})));}
        return new PassiveNetwork(nodes,List.of(new PassiveNetwork.Pipe(5,0,1,new PipeResistance.Geometry(10,.05,.000045,0),control)));
    }
    private PassiveStepSolver.Result run(double pa,double pb,int component,FlowControl control,double dt) {
        return new PassiveStepSolver(model).solve(line(pa,pb,component,control),dt,()->{});
    }
    /** Now a compressor on methane (decision D2; a liquid-only pump refuses gas, decision D1; test name kept): its setting is the suction volume
     * flow at inlet conditions, which it delivers on its law up to its relief rise, less its slip (batch
     * 2026-11-03-rotating-machinery, form F2e: 99.80 % at half the relief rise), and its gas power the polytropic work at η_p 0.78 on suction properties (batch
     * 2026-11-03-rotating-machinery, plan 3.2 and 4.4), {@code σ (P_s/ρ_s)(r^(1/σ) − 1)/η_p} per kilogram with
     * {@code σ = η_p k/(k − 1)} and k from the suction's start state. A ratio of 3 lifts 1 atm suction by 203 kPa, above
     * the 99 kPa the discharge vessel stands higher. */
    @Test void pumpMeetsItsSuctionFlowTargetAndAccountsForAddedEnergy() {
        var graph=line(101325,200000,0,new FlowControl.Compressor(.001,3));
        var result=new PassiveStepSolver(model).solve(graph,.1,()->{});var suction=result.states().getFirst();
        double corner=new com.wormzjl.icheme.science.machine.PositiveDisplacement(.001,2*suction.pressure()).flow(result.devicePressureChanges()[0],1);
        assertEquals(corner,result.massFlows()[0]/(suction.mass()/suction.volume()),1e-8*corner,"the law's suction volume flow at the rise held");
        assertEquals(.001,corner,com.wormzjl.icheme.science.machine.PositiveDisplacement.SLIP*.001,"its setting, less at most its slip");
        assertEquals(FlowControl.Mode.MOVER_LAW,result.modes().getFirst());assertTrue(result.devicePressureChanges()[0]>0);assertTrue(result.pumpWorkJoule()>0);
        double q=result.massFlows()[0],head=result.devicePressureChanges()[0],p=suction.pressure(),rho=suction.mass()/suction.volume();
        double eta=.78,k=model.heatCapacityRatio(graph.reservoirs().getFirst().state()),sigma=eta*k/(k-1);
        assertTrue(k>1.25&&k<1.32,"methane's ideal-gas k at 350 K, about 1.28: "+k);
        double expected=.1*q*sigma*(p/rho)*(Math.pow(1+head/p,1/sigma)-1)/eta;
        assertEquals(expected,result.pumpWorkJoule(),1e-6*expected,"polytropic work on the suction's pressure and density over the step");
    }
    @Test void naturalFlowIsLimitedWithoutInventedPumpWorkAndOpposingHeadShutsThePump() {
        var natural=run(300000,101325,0,new FlowControl.Compressor(.001,3),.1);
        assertTrue(natural.devicePressureChanges()[0]<0);assertEquals(0,natural.pumpWorkJoule());assertTrue(natural.massFlows()[0]>0);
        // 8 bar against 1 atm suction is a ratio of 7.9: a 3:1 machine cannot open.
        var shutoff=run(101325,800000,0,new FlowControl.Compressor(.001,3),.1);
        assertEquals(FlowControl.Mode.CLOSED,shutoff.modes().getFirst());assertEquals(0,shutoff.massFlows()[0],1e-10);assertEquals(0,shutoff.pumpWorkJoule(),1e-6);
    }
    @Test void pressureValveClosesBelowTargetAndRegulatesAboveIt() {
        var closed=run(101325,80000,model.componentCount()-1,new FlowControl.PressureValve(175000),.1);
        assertEquals(FlowControl.Mode.CLOSED,closed.modes().getFirst());assertEquals(0,closed.massFlows()[0],1e-10);
        var regulated=run(200000,101325,model.componentCount()-1,new FlowControl.PressureValve(175000),.1);
        assertEquals(FlowControl.Mode.VALVE_REGULATING,regulated.modes().getFirst());assertEquals(175000,regulated.states().getFirst().pressure(),.01);
        assertTrue(regulated.massFlows()[0]>0);assertTrue(regulated.devicePressureChanges()[0]>0);
    }
    @Test void modularFlowValveMeetsMassAndActualVolumeTargetsWithoutWork(){
        for(var source:java.util.List.of(FlowControl.ValveSource.MASS_FLOW,FlowControl.ValveSource.VOLUME_FLOW)){
            double target=source==FlowControl.ValveSource.MASS_FLOW?.01:.001;
            var result=run(300000,101325,0,new FlowControl.ControlValve(source,target,new java.util.UUID(1,1),1),.1);
            assertEquals(FlowControl.Mode.VALVE_REGULATING,result.modes().getFirst());
            double rho=result.states().getFirst().mass()/result.states().getFirst().volume();
            assertEquals(target,source==FlowControl.ValveSource.MASS_FLOW?result.massFlows()[0]:result.massFlows()[0]/rho,1e-8*target);
            assertTrue(result.devicePressureChanges()[0]>=0);assertEquals(0,result.pumpWorkJoule(),1e-12);
        }
    }
    @Test void bareValveIsFullyOpenAndLargeFlowTargetSaturates(){
        var passive=run(300000,101325,0,new FlowControl.Passive(),.1);
        var bare=run(300000,101325,0,FlowControl.ControlValve.unconfigured(),.1);
        assertEquals(passive.massFlows()[0],bare.massFlows()[0],1e-8*Math.abs(passive.massFlows()[0]));
        assertEquals(FlowControl.Mode.VALVE_OPEN,bare.modes().getFirst());
        var saturated=run(300000,101325,0,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,100,new java.util.UUID(1,2),1),.1);
        assertEquals(FlowControl.Mode.VALVE_OPEN,saturated.modes().getFirst());
        assertTrue(saturated.massFlows()[0]<100);
    }
    @Test void removingASensorRetainsIndependentSiTargets(){
        var v=new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE,350000,2,.03,new java.util.UUID(1,1),1);
        var removed=v.withSource(v.source(),null,2);assertTrue(removed.bare());assertEquals(350000,removed.targetPressure());assertEquals(.03,removed.volumeTarget());assertEquals(2,removed.massTarget());
    }
    /** Owner decision 2026-11-02, "Lower target wins": valves in series carry one flow, the lower target's; a target of 0 closes the line. */
    @Test void flowValvesInSeriesCarryTheLowerTarget(){
        double[] n=new double[model.componentCount()];n[0]=1;
        var a=model.flashTP(350,300000,n,()->{});double[] n2=n.clone();for(int c=0;c<n.length;c++)n[c]/=a.volume();a=model.flashTP(350,300000,n,()->{});var b=model.flashTP(350,101325,n2,()->{});for(int c=0;c<n2.length;c++)n2[c]/=b.volume();b=model.flashTP(350,101325,n2,()->{});
        var nodes=java.util.List.of(new PassiveNetwork.Reservoir(1,0,a,PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(2,0,b,PassiveNetwork.NodeKind.JUNCTION),new PassiveNetwork.Reservoir(3,0,b,PassiveNetwork.NodeKind.VOID));
        var line=new PipeResistance.Geometry(10,.05,.000045,0);
        for(double[] targets:new double[][]{{.01,.01},{.01,.02},{.02,.01},{.01,0},{0,.01}}){
            var graph=new PassiveNetwork(nodes,java.util.List.of(new PassiveNetwork.Pipe(5,0,1,line,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,targets[0],new java.util.UUID(1,1),1)),
                    new PassiveNetwork.Pipe(6,1,2,line,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,targets[1],new java.util.UUID(1,2),1))));
            int low=targets[1]<targets[0]?1:0;double lower=targets[low];
            assertEquals(java.util.BitSet.valueOf(new long[]{1L<<(1-low)}),ControlConstraints.standing(graph),"the higher target stands open");
            var result=new PassiveStepSolver(model).solveRate(graph,()->{});
            assertEquals(lower==0?FlowControl.Mode.CLOSED:FlowControl.Mode.VALVE_REGULATING,result.modes().get(low),java.util.Arrays.toString(targets));
            assertEquals(FlowControl.Mode.VALVE_OPEN,result.modes().get(1-low),java.util.Arrays.toString(targets));
            assertEquals(lower,result.massFlows()[0],1e-9);assertEquals(lower,result.massFlows()[1],1e-9);
            assertEquals(0,result.devicePressureChanges()[1-low],1e-5,"a valve standing open takes no drop");
            assertArrayEquals(result.massFlows(),new PassiveStepSolver(model).solveRate(graph,()->{}).massFlows());
        }
    }
    private PassiveNetwork.Pipe flowValve(long id,int first,int second,double target,java.util.UUID sensor){return new PassiveNetwork.Pipe(id,first,second,new PipeResistance.Geometry(10,.05,.000045,0),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,target,sensor,1));}
    /** In a branched group a column's port keeps its row: a generator's outlet valve, then two lines off a junction behind it. */
    @Test void aPortKeepsItsRowInABranchedGroup(){
        double[] n=new double[model.componentCount()];n[0]=1;var s=model.flashTP(350,200000,n,()->{});
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,s,PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(2,0,s,PassiveNetwork.NodeKind.JUNCTION),new PassiveNetwork.Reservoir(3,0,s,PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(4,0,s,PassiveNetwork.NodeKind.VOID),new PassiveNetwork.Reservoir(5,0,s,PassiveNetwork.NodeKind.VOID));
        var line=new PipeResistance.Geometry(10,.05,.000045,0);var feed=new PassiveNetwork.Pipe(9,0,1,line,new FlowControl.Passive());var player=new java.util.UUID(1,1);
        // The outlet's 5 keeps its row against a player's 2 and 1: the higher of those stands open.
        var players=new PassiveNetwork(nodes,List.of(feed,flowValve(10,1,2,5,PortPlan.COLUMN_SENSOR),flowValve(11,2,3,2,player),flowValve(12,2,4,1,player)));
        assertEquals(java.util.BitSet.valueOf(new long[]{1L<<2}),ControlConstraints.standing(players));
        // All three ports: the outlet's row goes in before the inlets it feeds, so what its account gives stays its plan.
        var ports=new PassiveNetwork(nodes,List.of(feed,flowValve(10,1,2,5,PortPlan.COLUMN_SENSOR),flowValve(11,2,3,3,PortPlan.COLUMN_SENSOR),flowValve(12,2,4,4,PortPlan.COLUMN_SENSOR)));
        assertEquals(java.util.BitSet.valueOf(new long[]{1L<<3}),ControlConstraints.standing(ports));
        // A player's valve in series with an outlet's, lower: it regulates, and the series keeps a port's rank.
        var series=new PassiveNetwork(List.of(nodes.get(0),nodes.get(1),nodes.get(2),nodes.get(3)),List.of(feed,flowValve(10,1,2,5,PortPlan.COLUMN_SENSOR),flowValve(11,2,3,2,player)));
        assertEquals(java.util.BitSet.valueOf(new long[]{1L<<1}),ControlConstraints.standing(series));
    }
    /**
     * D14 (batch 2026-12-10-test-world-utilities): two cut units' outlet ports in parallel, each its own generator's valve, fix
     * the inlet they feed at the sum of their targets. Below that sum the inlet keeps its row and regulates, and the second
     * outlet stands open, whichever of the inlet's and the outlets' targets is lower (two shell boilers' 4.083 kg/s steam ports
     * into a column's steam inlet set to 3.97 and to 4.26 kg/s); above it the inlet stands open behind both, as before.
     */
    @Test void anInletFedByParallelOutletsRegulatesBelowTheirSum(){
        double[] n=new double[model.componentCount()];n[0]=1;
        var a=model.flashTP(350,300000,n,()->{});double[] n2=n.clone();for(int c=0;c<n.length;c++)n[c]/=a.volume();a=model.flashTP(350,300000,n,()->{});var b=model.flashTP(350,101325,n2,()->{});for(int c=0;c<n2.length;c++)n2[c]/=b.volume();b=model.flashTP(350,101325,n2,()->{});
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,a,PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(2,0,a,PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(3,0,b,PassiveNetwork.NodeKind.JUNCTION),new PassiveNetwork.Reservoir(4,0,b,PassiveNetwork.NodeKind.JUNCTION),new PassiveNetwork.Reservoir(5,0,b,PassiveNetwork.NodeKind.VOID));
        // The header between them: an inlet valve on a node a generator's line feeds would rank as an outlet's.
        var header=new PassiveNetwork.Pipe(12,2,3,new PipeResistance.Geometry(10,.05,.000045,0),new FlowControl.Passive());
        for(double inlet:new double[]{.015,.03,.05}){
            var graph=new PassiveNetwork(nodes,List.of(flowValve(10,0,2,.02,PortPlan.COLUMN_SENSOR),flowValve(11,1,2,.02,PortPlan.COLUMN_SENSOR),header,flowValve(13,3,4,inlet,PortPlan.COLUMN_SENSOR)));
            boolean below=inlet<.04;
            assertEquals(java.util.BitSet.valueOf(new long[]{1L<<(below?1:3)}),ControlConstraints.standing(graph),"inlet "+inlet);
            var result=new PassiveStepSolver(model).solveRate(graph,()->{});
            double carried=below?inlet:.04;
            assertEquals(carried,result.massFlows()[3],1e-9,"what the inlet takes at "+inlet);
            assertEquals(carried,result.massFlows()[0]+result.massFlows()[1],1e-9,"the outlets give it");
            assertEquals(below?FlowControl.Mode.VALVE_REGULATING:FlowControl.Mode.VALVE_OPEN,result.modes().get(3),"inlet "+inlet);
            for(int e=0;e<2;e++)assertTrue(result.massFlows()[e]<=.02+1e-9,"an outlet within its target at "+inlet);
        }
    }
    /** The valves of {@code graph} that stand open ({@link ControlConstraints#standing}), each with what the regulating ones leave it, none above its set. */
    private static java.util.Set<Long> standing(PassiveNetwork graph,int expected){
        var stands=ControlConstraints.standing(graph);int edges=graph.pipes().size();assertEquals(expected,stands.cardinality(),"one valve stands for each row too many");
        // The flows: the junction balances and each regulating valve at its set, eliminated.
        var rows=new java.util.ArrayList<double[]>();
        for(int n=0;n<graph.reservoirs().size();n++)if(graph.reservoirs().get(n).junction()){double[] row=new double[edges+1];for(int e=0;e<edges;e++){var p=graph.pipes().get(e);if(p.first()==n)row[e]--;if(p.second()==n)row[e]++;}rows.add(row);}
        for(int e=0;e<edges;e++)if(graph.pipes().get(e).control() instanceof FlowControl.ControlValve v&&!stands.get(e)){double[] row=new double[edges+1];row[e]=1;row[edges]=v.massTarget();rows.add(row);}
        for(int c=0,at=0;c<edges;c++){int pivot=-1;for(int k=at;k<rows.size();k++)if(Math.abs(rows.get(k)[c])>1e-10){pivot=k;break;}
            assertTrue(pivot>=0,"connection "+c+" is fixed");java.util.Collections.swap(rows,at,pivot);double scale=rows.get(at)[c];for(int j=0;j<=edges;j++)rows.get(at)[j]/=scale;
            for(int k=0;k<rows.size();k++)if(k!=at){double f=rows.get(k)[c];for(int j=0;j<=edges;j++)rows.get(k)[j]-=f*rows.get(at)[j];}at++;}
        var open=new java.util.TreeSet<Long>();
        for(int e=0;e<edges;e++)if(graph.pipes().get(e).control() instanceof FlowControl.ControlValve v){assertTrue(rows.get(e)[edges]<=v.massTarget()+1e-9,"valve "+graph.pipes().get(e).id()+" passes "+rows.get(e)[edges]+" for "+v.massTarget());if(stands.get(e))open.add(graph.pipes().get(e).id());}
        return open;
    }
    private PassiveNetwork network(List<PassiveNetwork.NodeKind> kinds,List<PassiveNetwork.Pipe> pipes){
        double[] n=new double[model.componentCount()];n[0]=1;var s=model.flashTP(350,200000,n,()->{});var nodes=new java.util.ArrayList<PassiveNetwork.Reservoir>();
        for(var kind:kinds)nodes.add(new PassiveNetwork.Reservoir(nodes.size()+1,0,s,kind));
        return new PassiveNetwork(nodes,pipes);
    }
    private PassiveNetwork.Pipe line(long id,int first,int second){return new PassiveNetwork.Pipe(id,first,second,new PipeResistance.Geometry(10,.05,.000045,0),new FlowControl.Passive());}
    /**
     * Fault 18 (batch 2026-12-23-test-world-hydroprocessing): a purifier's product, a make-up valve behind the compressor, a
     * bed's inlet that takes what comes (set to 10,000 kg/s) and its quench. The make-up regulates and the bed's inlet stands
     * open. With the purifier at none the make-up brings less than the quench asks for: the quench stands open too, and the two
     * share it; regulated, it would draw the rest out of the bed (fault 25).
     */
    @Test void aMakeUpValveRegulatesBetweenUnitsPorts(){
        var G=PassiveNetwork.NodeKind.GENERATOR;var J=PassiveNetwork.NodeKind.JUNCTION;var V=PassiveNetwork.NodeKind.VOID;var player=new java.util.UUID(1,1);
        java.util.function.DoubleFunction<PassiveNetwork> plant=product->network(List.of(G,G,J,J,V,V),List.of(flowValve(11,0,2,product,PortPlan.COLUMN_SENSOR),flowValve(12,1,2,.054,player),line(10,2,3),
                flowValve(13,3,4,10000,PortPlan.COLUMN_SENSOR),flowValve(14,3,5,.072,PortPlan.COLUMN_SENSOR)));
        assertEquals(java.util.Set.of(13L),standing(plant.apply(.524),1));
        assertEquals(java.util.BitSet.valueOf(new long[]{1L<<3|1L<<4}),ControlConstraints.standing(plant.apply(0)));
    }
    /**
     * Fault 25 (batch 2026-12-23-test-world-hydroprocessing): a purifier's product feeds a bed's hydrogen inlet, set to 0.94 kg/s, and its
     * quench, which takes the rest. While the product is less than the hydrogen asks for, both inlets stand open and share it: the quench
     * is never asked to give. Two quenches: the last inlet of the order opens first, the smaller set keeps its row while the product covers it.
     */
    @Test void anInletThatAsksForMoreThanComesStandsOpen(){
        var G=PassiveNetwork.NodeKind.GENERATOR;var J=PassiveNetwork.NodeKind.JUNCTION;var V=PassiveNetwork.NodeKind.VOID;
        for(double product:new double[]{.0042,.5,2}){
            var stands=ControlConstraints.standing(network(List.of(G,J,J,V,V),List.of(flowValve(11,0,1,product,PortPlan.COLUMN_SENSOR),line(10,1,2),flowValve(12,2,3,.94,PortPlan.COLUMN_SENSOR),flowValve(13,2,4,10000,PortPlan.COLUMN_SENSOR))));
            assertEquals(java.util.BitSet.valueOf(new long[]{product<.94?1L<<2|1L<<3:1L<<3}),stands,"product "+product);
        }
        // The product back over what both ask for: both regulate, and the product gives what they take.
        for(double product:new double[]{2,5})
            assertEquals(java.util.BitSet.valueOf(new long[]{1L}),ControlConstraints.standing(network(List.of(G,J,J,V,V),List.of(flowValve(11,0,1,product,PortPlan.COLUMN_SENSOR),line(10,1,2),
                    flowValve(12,2,3,.94,PortPlan.COLUMN_SENSOR),flowValve(13,2,4,.5,PortPlan.COLUMN_SENSOR)))),"product "+product);
        var two=network(List.of(G,J,J,V,V,V),List.of(flowValve(11,0,1,1,PortPlan.COLUMN_SENSOR),line(10,1,2),flowValve(12,2,3,.94,PortPlan.COLUMN_SENSOR),flowValve(13,2,4,.5,PortPlan.COLUMN_SENSOR),flowValve(14,2,5,10000,PortPlan.COLUMN_SENSOR)));
        assertEquals(java.util.BitSet.valueOf(new long[]{1L<<2|1L<<4}),ControlConstraints.standing(two));
    }
    /** Two players' valves feed one column inlet: the inlet stands open where they bring less than it asks, the higher of them where they bring more. */
    @Test void twoPlayersValvesOnOneInletKeepTheirSets(){
        var G=PassiveNetwork.NodeKind.GENERATOR;var J=PassiveNetwork.NodeKind.JUNCTION;var V=PassiveNetwork.NodeKind.VOID;var player=new java.util.UUID(1,1);
        for(double inlet:new double[]{5,2})
            assertEquals(java.util.Set.of(inlet>3?13L:12L),standing(network(List.of(G,G,J,J,V),List.of(flowValve(11,0,2,1,player),flowValve(12,1,2,2,player),line(10,2,3),flowValve(13,3,4,inlet,PortPlan.COLUMN_SENSOR))),1),"inlet "+inlet);
    }
    /** Two inlets behind one player's valve: the higher stands open where the valve brings less than both ask, the valve where it brings more. */
    @Test void twoInletsBehindOnePlayersValve(){
        var G=PassiveNetwork.NodeKind.GENERATOR;var J=PassiveNetwork.NodeKind.JUNCTION;var V=PassiveNetwork.NodeKind.VOID;var player=new java.util.UUID(1,1);
        for(double supply:new double[]{2,9})
            assertEquals(java.util.Set.of(supply<4?13L:11L),standing(network(List.of(G,J,J,V,V),List.of(flowValve(11,0,1,supply,player),line(10,1,2),flowValve(12,2,3,1,PortPlan.COLUMN_SENSOR),flowValve(13,2,4,3,PortPlan.COLUMN_SENSOR))),1),"supply "+supply);
    }
    /** A column's outlet that branches to an inlet that takes what comes and to a player's valve keeps its row: it never yields to another rank. */
    @Test void aColumnsOutletYieldsToNoOtherRank(){
        var G=PassiveNetwork.NodeKind.GENERATOR;var J=PassiveNetwork.NodeKind.JUNCTION;var V=PassiveNetwork.NodeKind.VOID;var player=new java.util.UUID(1,1);
        assertEquals(java.util.Set.of(11L),standing(network(List.of(G,J,J,V,V),List.of(line(9,0,1),flowValve(10,1,2,5,PortPlan.COLUMN_SENSOR),flowValve(11,2,3,10000,PortPlan.COLUMN_SENSOR),flowValve(12,2,4,1,player))),1));
        // Both branches together ask for less than the outlet gives: its row stays all the same, as before, and the last branch takes the rest.
        assertEquals(java.util.BitSet.valueOf(new long[]{1L<<2}),ControlConstraints.standing(network(List.of(G,J,J,V,V),List.of(line(9,0,1),flowValve(10,1,2,5,PortPlan.COLUMN_SENSOR),flowValve(11,2,3,2,player),flowValve(12,2,4,1,player)))));
    }
    /** A generator's end on {@code component} alone. */
    private PassiveNetwork.Reservoir end(long id,String component,double pressure,PassiveNetwork.NodeKind kind){
        double[] n=new double[model.componentCount()];n[model.components().indexOf(component)]=1;
        return new PassiveNetwork.Reservoir(id,0,model.flashTP(313.15,pressure,n,()->{}),kind);
    }
    /**
     * Fault 16's second cause (batch 2026-12-23-test-world-hydroprocessing): two set valves meet at a tee, the wide-open line of
     * one passing far more than its set. The mint fills the tee with the two sets' share, with and without a dead-end pipe on it.
     * Before, the gas loop's oil line was filled with 233 kg/s through a valve set to 22.7 and its tee held 1.5 mol of hydrogen
     * per kg for the 11 the line carries.
     */
    @Test void theMintFillsATeeWithItsValvesSets(){
        var J=PassiveNetwork.NodeKind.JUNCTION;var player=new java.util.UUID(1,1);double water=22.7;int gas=model.components().indexOf("Hydrogen");
        double hydrogen=11*water/(1-11*model.molecularWeights()[gas])*model.molecularWeights()[gas];
        for(boolean deadEnd:new boolean[]{false,true}){
            var nodes=new java.util.ArrayList<>(List.of(end(1,"Water",60e5,PassiveNetwork.NodeKind.GENERATOR),end(2,"Hydrogen",60e5,PassiveNetwork.NodeKind.GENERATOR),end(3,"Water",47e5,J),end(4,"Water",47e5,J),end(5,"Water",47e5,PassiveNetwork.NodeKind.VOID)));
            var pipes=new java.util.ArrayList<>(List.of(wide(11,0,2,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,water,player,1)),wide(12,1,2,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,hydrogen,player,1)),wide(13,2,3,new FlowControl.Passive()),wide(14,3,4,new FlowControl.Passive())));
            if(deadEnd){nodes.add(end(6,"Water",47e5,J));pipes.add(wide(15,2,5,new FlowControl.Passive()));}
            var tee=PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model).reservoirs().get(2).state();
            assertEquals(11,com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(tee)[gas]/tee.mass(),.11,"mol of hydrogen per kg, dead end "+deadEnd);
        }
    }
    /** A valve its line cannot serve stands open in the mint, as in a solve: the mint is that of the bare valve. */
    @Test void aValveItsLineCannotServeStandsOpenInTheMint(){
        var J=PassiveNetwork.NodeKind.JUNCTION;var player=new java.util.UUID(1,1);
        var minted=new java.util.ArrayList<List<PassiveNetwork.Reservoir>>();
        for(double set:new double[]{1e5,1}){
            var nodes=List.of(end(1,"Water",3e5,PassiveNetwork.NodeKind.GENERATOR),end(2,"Water",2e5,J),end(3,"Water",2e5,J),end(4,"Water",1e5,PassiveNetwork.NodeKind.VOID));
            for(var law:List.<FlowControl>of(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,set,player,1),FlowControl.ControlValve.unconfigured()))
                minted.add(PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,List.of(wide(11,0,1,new FlowControl.Passive()),wide(12,1,2,law),wide(13,2,3,new FlowControl.Passive()))),model).reservoirs());
        }
        for(int j=1;j<3;j++){
            assertEquals(minted.get(1).get(j).state().pressure(),minted.get(0).get(j).state().pressure(),1e-3,"asked for more than it can pass: open");
            assertEquals(minted.get(1).get(j).state().enthalpy(),minted.get(0).get(j).state().enthalpy(),1e-9*Math.abs(minted.get(1).get(j).state().enthalpy()));
        }
        assertTrue(minted.get(2).get(1).state().pressure()>minted.get(3).get(1).state().pressure()+1e4,"set to 1 kg/s it holds the line back: "+minted.get(2).get(1).state().pressure());
    }
    private PassiveNetwork.Pipe wide(long id,int first,int second,FlowControl law){return new PassiveNetwork.Pipe(id,first,second,new PipeResistance.Geometry(10,.1,.000045,0),law);}
    /** A single valve that bounds two columns takes the lower plan, whichever comes first. */
    @Test void aValveBoundingTwoColumnsTakesTheLowerPlan(){
        double[] n=new double[model.componentCount()];n[0]=1;var s=model.flashTP(350,200000,n,()->{});
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,s,PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(2,0,s,PassiveNetwork.NodeKind.JUNCTION),new PassiveNetwork.Reservoir(3,0,s,PassiveNetwork.NodeKind.VOID));
        var graph=new PassiveNetwork(nodes,List.of(new PassiveNetwork.Pipe(9,0,1,new PipeResistance.Geometry(10,.05,.000045,0),new FlowControl.Passive()),flowValve(10,1,2,.5,PortPlan.COLUMN_SENSOR)));
        for(var plans:List.of(new java.util.TreeMap<>(java.util.Map.of(1L,new PortPlan(1,2,.01,0,null),3L,new PortPlan(3,2,.004,0,null))),new java.util.TreeMap<>(java.util.Map.of(1L,new PortPlan(1,2,.004,0,null),3L,new PortPlan(3,2,.01,0,null)))))
            assertEquals(.004,((FlowControl.ControlValve)new PassiveStepSolver(model).ports(graph,plans,()->{}).pipes().get(1).control()).massTarget());
    }
    /**
     * L0 of batch 2026-11-17-column-cold-feed: an outlet planned at an enthalpy per mole stands at it, at the generator's
     * volume, and keeps its graph once there; the same plan without one stands at its temperature as before, bit for bit.
     */
    @Test void anOutletPlannedAtAnEnthalpyStandsAtIt(){
        double p=200000;double[] n=new double[model.componentCount()];n[0]=1;var s=model.flashTP(350,p,n,()->{});
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,s,PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(2,0,s,PassiveNetwork.NodeKind.JUNCTION),new PassiveNetwork.Reservoir(3,0,s,PassiveNetwork.NodeKind.VOID));
        var graph=new PassiveNetwork(nodes,List.of(new PassiveNetwork.Pipe(9,0,1,new PipeResistance.Geometry(10,.05,.000045,0),new FlowControl.Passive()),flowValve(10,1,2,.5,PortPlan.COLUMN_SENSOR)));
        double[] x=n.clone();x[0]=3;
        double h=model.flashTP(420,p,n,()->{}).enthalpy();
        var solver=new PassiveStepSolver(model);
        // By temperature: today's two flashes at the planned temperature, scaled to the generator's volume.
        var byTemperature=solver.ports(graph,Map.of(1L,new PortPlan(1,2,.01,380,x)),()->{}).reservoirs().get(0).state();
        var unit=model.flashTP(380,p,x,()->{});double[] scaled=x.clone();for(int c=0;c<scaled.length;c++)scaled[c]*=nodes.get(0).inventory().volume()/unit.volume();
        var today=model.flashTP(380,p,scaled,()->{});
        assertEquals(today.temperature(),byTemperature.temperature());assertEquals(today.enthalpy(),byTemperature.enthalpy());assertEquals(today.volume(),byTemperature.volume());
        // At an enthalpy: the temperature whose state holds it, the planned temperature only the guess.
        var byEnthalpy=solver.ports(graph,Map.of(1L,new PortPlan(1,2,.01,380,x,com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY,h)),()->{}).reservoirs().get(0).state();
        double total=0;for(double a:com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(byEnthalpy))total+=a;
        assertEquals(h,byEnthalpy.enthalpy()/total,1e-5*8.314*420,"the enthalpy per mole is the plan's within the PH tolerance");
        assertEquals(420,byEnthalpy.temperature(),.01);
        assertEquals(nodes.get(0).inventory().volume(),byEnthalpy.volume(),1e-9*byEnthalpy.volume());
        // Once there, the generator keeps its state (its graph certifies).
        var there=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,byEnthalpy,PassiveNetwork.NodeKind.GENERATOR),nodes.get(1),nodes.get(2)),graph.pipes());
        assertSame(byEnthalpy,solver.ports(there,Map.of(1L,new PortPlan(1,2,.01,380,x,com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY,h)),()->{}).reservoirs().get(0).state());
        // An enthalpy no PH equilibrium reaches (1 GJ/mol): the planned temperature stands, a rejected trial and never a hold;
        // the column books the difference to its account in the condenser's totals.
        var unreached=solver.ports(graph,Map.of(1L,new PortPlan(1,2,.01,380,x,com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY,1e9)),()->{}).reservoirs().get(0).state();
        assertEquals(today.temperature(),unreached.temperature());assertEquals(today.enthalpy(),unreached.enthalpy());
    }
    /**
     * Batches 2026-12-23-engine-rest-rhythm and -desalter-rest: an outlet that leaves some of its account behind stands while
     * the account's makeup is within a thousandth or a trace of its generator's and covers what the slice takes of every
     * part; one that takes all of it stands only where nothing moved.
     */
    @Test void anOutletStandsWhileWhatItLeavesCoversItsMakeup(){
        double p=200000;int size=model.componentCount();double[] n=new double[size];n[0]=.6;n[1]=.4;n[2]=5e-7;n[3]=1e-14;
        var s=model.flashTP(350,p,n,()->{});double h=s.enthalpy()/(n[0]+n[1]+n[2]);
        double[][] kg=new double[2][size];kg[0][0]=1e-4;kg[1][0]=2e-11;var tags=com.wormzjl.icheme.science.solute.TagSet.of(kg);
        var bare=new PassiveNetwork.Reservoir(1,0,s,PassiveNetwork.NodeKind.GENERATOR);
        var node=new PassiveNetwork.Reservoir(1,0,s,PassiveNetwork.NodeKind.GENERATOR,bare.inventory().withTags(tags));
        class Account {
            double[] moles=n.clone();double enthalpy=h,taken=1/12.;double[][] tag=new double[][]{kg[0].clone(),kg[1].clone()};
            boolean stands(){return PassiveStepSolver.stands(node,new PortPlan(1,2,.01,350,moles,com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY,enthalpy,com.wormzjl.icheme.science.solute.TagSet.of(tag),1,taken));}
        }
        var a=new Account();assertTrue(a.stands(),"its own makeup");a.taken=1;assertTrue(a.stands(),"and the whole account taken");
        a=new Account();a.moles[1]*=1.0005;assertTrue(a.stands(),"half a thousandth of a component");
        a.taken=.8;assertTrue(a.stands(),"four fifths of the account taken (a cut unit's outlet at its least account)");
        a.taken=1;assertFalse(a.stands(),"all of it: moved");
        a.taken=1-.5*PassiveStepSolver.VALVE_DEADBAND;assertFalse(a.stands(),"nor with less left than a valve may stand above its target");
        a=new Account();a.moles[1]*=1.003;assertFalse(a.stands(),"three thousandths");
        a=new Account();a.moles[2]*=.5;assertTrue(a.stands(),"half of a trace");
        a.moles[2]*=.1;assertFalse(a.stands(),"a trace the account holds less of than the slice takes");
        a=new Account();a.moles[3]=0;a.taken=.8;assertTrue(a.stands(),"dust the account ran out of");
        a=new Account();a.moles[2]*=2.5;assertTrue(a.stands(),"more of a trace");
        a=new Account();a.enthalpy+=.5*PassiveStepSolver.VALVE_DEADBAND*8.314*350;assertTrue(a.stands(),"half the enthalpy's deadband");
        a.enthalpy=h+2*PassiveStepSolver.VALVE_DEADBAND*8.314*350;assertFalse(a.stands(),"twice it");
        a=new Account();a.tag[0][0]*=1.0005;assertTrue(a.stands(),"half a thousandth of a tag");
        a.tag[0][0]*=1.003;assertFalse(a.stands(),"over three thousandths of it");
        a=new Account();a.tag[1][0]*=.5;assertTrue(a.stands(),"half of a tag's trace");
        a.tag[1][0]=0;assertFalse(a.stands(),"a tag the account ran out of");
    }
    /** Pressure valves on one node are outside "Lower target wins": they hold their accepted openings. */
    @Test void pressureValvesOnOneNodeHoldTheirAcceptedOpenings(){
        double[] n=new double[model.componentCount()];n[0]=1;
        var high=model.flashTP(350,300000,n,()->{});var low=model.flashTP(350,101325,n,()->{});
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,high,PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(2,0,model.flashTP(350,200000,n,()->{}),PassiveNetwork.NodeKind.JUNCTION),new PassiveNetwork.Reservoir(3,0,low,PassiveNetwork.NodeKind.VOID),new PassiveNetwork.Reservoir(4,0,low,PassiveNetwork.NodeKind.VOID));
        var line=new PipeResistance.Geometry(10,.05,.000045,0);var feed=new PassiveNetwork.Pipe(9,0,1,line,new FlowControl.Passive());
        var valve=new PassiveNetwork.Pipe(5,1,2,line,new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE,280000,new UUID(1,1),1));
        var original=new PassiveNetwork(nodes,List.of(feed,valve));
        var solver=new PassiveStepSolver(model);var accepted=solver.solve(original,.1,()->{});solver.markBackwardEulerAccepted(original,accepted);
        var other=new PassiveNetwork.Pipe(6,1,3,line,new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE,280000,new UUID(1,2),1));
        var conflict=new PassiveNetwork(nodes,List.of(feed,valve,other));var result=solver.solve(conflict,.1,()->{});
        assertEquals(FlowControl.Mode.VALVE_CONFLICT,result.modes().get(1));assertEquals(FlowControl.Mode.VALVE_CONFLICT,result.modes().get(2));
        assertTrue(result.massFlows()[1]>0&&result.massFlows()[2]>result.massFlows()[1],"the valve that throttled holds its opening, the new one stands wide: "+result.massFlows()[1]+", "+result.massFlows()[2]);
    }
    /** A valve that stands open leaves every other regulation row: a third valve across the pair keeps its own target. */
    @Test void aValveStandingOpenLeavesIndependentLoopActive(){
        double[] n=new double[model.componentCount()];n[0]=1;
        var high=model.flashTP(350,300000,n,()->{});var low=model.flashTP(350,101325,n,()->{});
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,high,PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(2,0,low,PassiveNetwork.NodeKind.JUNCTION),new PassiveNetwork.Reservoir(3,0,low,PassiveNetwork.NodeKind.VOID));
        var line=new PipeResistance.Geometry(10,.05,.000045,0);
        var valve=new PassiveNetwork.Pipe(5,0,1,line,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,.01,new UUID(1,1),1)).withActuatorArea(Math.PI*.08*.08/4);
        var original=new PassiveNetwork(nodes,List.of(valve,new PassiveNetwork.Pipe(6,1,2,line,new FlowControl.Passive())));
        var solver=new PassiveStepSolver(model);var accepted=solver.solve(original,.1,()->{});solver.markBackwardEulerAccepted(original,accepted);
        var other=new PassiveNetwork.Pipe(6,1,2,line,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,.02,new UUID(1,2),1));
        var independent=new PassiveNetwork.Pipe(7,0,2,line,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,.005,new UUID(1,3),1));
        var conflict=new PassiveNetwork(nodes,List.of(valve,other,independent));var result=solver.solve(conflict,.1,()->{});
        assertEquals(List.of(FlowControl.Mode.VALVE_REGULATING,FlowControl.Mode.VALVE_OPEN,FlowControl.Mode.VALVE_REGULATING),result.modes());
        assertEquals(.01,result.massFlows()[0],1e-8);
        assertEquals(.005,result.massFlows()[2],1e-10);assertEquals(0,result.pumpWorkJoule());
    }

    @Test void aBareValvePassesReverseFlowLikeItsPipe(){
        var plain=run(101325,300000,0,new FlowControl.Passive(),.1);var bare=run(101325,300000,0,FlowControl.ControlValve.unconfigured(),.1);
        assertTrue(bare.massFlows()[0]<0);assertEquals(plain.massFlows()[0],bare.massFlows()[0],1e-10);assertEquals(0,bare.devicePressureChanges()[0],1e-8);
    }
    /** A configured flow valve only throttles: its island rests when nothing drives through it, as the solve finds. */
    @Test void aFlowValveRestsWhenNothingDrivesThroughIt(){
        for(var source:List.of(FlowControl.ValveSource.MASS_FLOW,FlowControl.ValveSource.VOLUME_FLOW)){
            var valve=new FlowControl.ControlValve(source,source==FlowControl.ValveSource.MASS_FLOW?.01:.001,new UUID(1,1),1);
            assertTrue(NetworkReduction.atRest(line(200000,200000,0,valve),model),source+": no drive");
            assertTrue(NetworkReduction.atRest(line(101325,300000,0,valve),model),source+": a drive against it");
            assertEquals(0,run(101325,300000,0,valve,.1).massFlows()[0],1e-12,source+": it passes nothing back");
            assertFalse(NetworkReduction.atRest(line(300000,101325,0,valve),model),source+": a drive through it");
            assertTrue(NetworkReduction.atRest(line(300000,101325,0,valve.withTarget(0)),model),source+": a zero target holds it shut");
            assertEquals(0,run(300000,101325,0,valve.withTarget(0),.1).massFlows()[0],1e-12,source+": the solve passes nothing at a zero target");
        }
    }

}
