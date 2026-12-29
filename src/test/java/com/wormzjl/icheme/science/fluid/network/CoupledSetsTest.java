package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * The quasi-steady balance solves the junctions nothing couples apart ({@link BalanceStart.BalanceNet#sets}; batch
 * 2026-12-23-test-world-hydroprocessing, fault 20). A residue unit's reactor effluent, between a port at 150 bar and a
 * separator at 145 bar, was filled at 32 bar because the idle let-down lines of the same island, which no line joins to
 * it, kept 90 kg/s of residual in the one line search all of them shared.
 */
class CoupledSetsTest extends PortFixture {
    private static final UUID SENSOR=new UUID(7,7);
    private static final double BAR=1e5;

    private static PipeResistance.Geometry line(double length,double bore){return new PipeResistance.Geometry(length,bore,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);}
    private static PipeResistance.Geometry tubes(double length,int count){return new PipeResistance.Geometry(length,.018,1.5e-6,0,count);}
    private static FlowControl valve(double massFlow){return new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,massFlow,SENSOR,0);}
    private FluidThermodynamics.State hydrogen(double volume,double temperature,double pressure) {
        var n=new double[mw.length];n[index("Hydrogen")]=1;var unit=model.flashTP(temperature,pressure,n,NOOP);n[index("Hydrogen")]=volume/unit.volume();return model.flashTP(temperature,pressure,n,NOOP);
    }
    private PassiveNetwork.Reservoir fitting(long id,double z){return PassiveNetwork.placeholderJunction(id,z,nitrogenAt(101_325));}
    private static PassiveNetwork.Pipe pipe(long id,int first,int second,PipeResistance.Geometry geometry){return new PassiveNetwork.Pipe(id,first,second,geometry);}
    private static PassiveNetwork.Pipe drain(long id,int first,int second,PipeResistance.Geometry geometry,FlowControl control){return new PassiveNetwork.Pipe(id,first,second,List.of(geometry),control,0,null,PassiveNetwork.PhasePort.LIQUID,PassiveNetwork.PhasePort.BULK);}

    private BalanceStart.BalanceNet balance(PassiveNetwork graph,List<FlowControl.Mode> modes) {
        return new PassiveStepSolver(model).balance.new BalanceNet(graph,null,new ArrayList<>(modes),new boolean[graph.pipes().size()],NOOP,new double[0]);
    }

    /** What stands behind a ring is stated after all of it, whatever its number: a pump's kickback, 5 to 6 to 7 to 5, fed at 5 from a drum (0), with the line 6 to 1 to 2 behind it. */
    @Test void whatStandsBehindARingFollowsIt() {
        int[] from={0,5,6,7,6,1,3},to={5,6,7,5,1,2,3};
        var stated=new boolean[]{false,true,true,true,false,true,true,true};
        var at=new int[8][];for(int j=0;j<8;j++){int node=j;at[j]=java.util.stream.IntStream.range(0,from.length).filter(e->from[e]==node||to[e]==node).toArray();}
        var order=Arrays.stream(BalanceStart.downstream(stated,from,to,at)).boxed().toList();
        assertEquals(Set.of(1,2,3,5,6,7),new HashSet<>(order));assertEquals(6,order.size());
        for(int ring:new int[]{5,6,7})assertTrue(order.indexOf(ring)<order.indexOf(1),order.toString());
        assertTrue(order.indexOf(1)<order.indexOf(2),order.toString());
    }

    /** The nodes of {@link #plant} the effluent takes: the port, the exchanger's shell and tube ends, the separator, the tee and the ends of the exchanger's runs. */
    private static final int[] EFFLUENT={0,1,2,3,7,8,9,14,15};
    /**
     * The smallest network of the plant that was filled wrong, in its order (the sweeps go by it). The effluent: a port (0), a
     * tee (7) with a shut bypass (9), an exchanger's shell (1, 14) and tubes (2, 15), the separator (3). The rest no line joins to it:
     * the separator's oil line (10) behind its shut valve, two flash drums that hold nothing yet (4, 5) and their fittings.
     */
    PassiveNetwork plant() {
        var nodes=List.of(new PassiveNetwork.Reservoir(1,1,hydrogen(1,313.96235287369007,150*BAR),PassiveNetwork.NodeKind.GENERATOR),fitting(2,4),fitting(3,4),new PassiveNetwork.Reservoir(4,4,hydrogen(27.227136331111165,344.321377103725,14_515_119.14744386),PassiveNetwork.NodeKind.RESERVOIR),
                PassiveNetwork.emptyVessel(5,4,24.0855,model),PassiveNetwork.emptyVessel(6,2,24.0855,model),fitting(7,13),fitting(8,6),fitting(9,2),fitting(10,8),fitting(11,8),fitting(12,9),fitting(13,8),fitting(14,13),fitting(15,3),fitting(16,3));
        var pipes=List.of(new PassiveNetwork.Pipe(101,0,7,line(21.5,.25),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,3.998883839999999,PortPlan.COLUMN_SENSOR,0)),pipe(102,1,7,line(3,.25)),pipe(103,14,8,line(4,.25)),pipe(104,2,8,line(15,.25)),pipe(105,15,3,line(22.5,.25)),
                drain(106,3,10,line(56.5,.2),new FlowControl.Passive()),drain(107,4,12,line(27.5,.15),new FlowControl.Passive()),new PassiveNetwork.Pipe(108,10,4,line(2.5,.2),new FlowControl.ControlValve(FlowControl.ValveSource.VOLUME_FLOW,0,SENSOR,0)),
                pipe(109,5,11,line(2.5,.35)),pipe(110,6,13,line(33,.35)),new PassiveNetwork.Pipe(111,7,9,List.of(line(.5,.25),line(1.5,.15)),new FlowControl.Passive()),
                new PassiveNetwork.Pipe(112,12,11,List.of(line(.5,.35),line(1.5,.15)),valve(0)),pipe(113,1,14,tubes(10,221)),pipe(114,2,15,tubes(1.875,2358)));
        return new PassiveNetwork(nodes,pipes);
    }
    /** The effluent's nodes and lines of {@link #plant} alone. */
    PassiveNetwork effluent() {
        var graph=plant();var at=new HashMap<Integer,Integer>();for(int i:EFFLUENT)at.put(i,at.size());
        var pipes=new ArrayList<PassiveNetwork.Pipe>();for(var p:graph.pipes())if(at.containsKey(p.first())&&at.containsKey(p.second()))pipes.add(new PassiveNetwork.Pipe(p.id(),at.get(p.first()),at.get(p.second()),p.sections(),p.control()));
        return new PassiveNetwork(Arrays.stream(EFFLUENT).mapToObj(graph.reservoirs()::get).toList(),pipes);
    }

    @Test void anIdleSetLeavesTheOthersTheirRoot() {
        var alone=PassiveNetwork.mintJunctions(effluent(),model);var beside=PassiveNetwork.mintJunctions(plant(),model);
        for(int i=0;i<EFFLUENT.length;i++) {
            double p=alone.reservoirs().get(i).state().pressure();
            assertTrue(p>145*BAR&&p<=150*BAR,"between the separator and the port: "+p);
            // The tolerance is the island's, so the two roots agree to that and not to the bit.
            assertEquals(p,beside.reservoirs().get(EFFLUENT[i]).state().pressure(),1e-5*p,"node "+EFFLUENT[i]);
        }
    }

    /** Two fittings whose balance does not end: 5 kg/s stated into a line that passes 0.03 at its cap. */
    private PassiveNetwork overfed() {
        var nodes=List.of(new PassiveNetwork.Reservoir(71,0,nitrogenAt(149*BAR),PassiveNetwork.NodeKind.GENERATOR),fitting(72,0),fitting(73,0),new PassiveNetwork.Reservoir(75,0,nitrogenAt(146*BAR),PassiveNetwork.NodeKind.VOID));
        return new PassiveNetwork(nodes,List.of(new PassiveNetwork.Pipe(171,0,1,line(2,.25),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,5,SENSOR,0)),pipe(172,1,2,line(1,.15)),pipe(173,2,3,line(5,.0015))));
    }
    /** A loop beside a set that fails: its own root to the bit, whichever comes first. */
    @Test void aSetThatFailsMovesNoOther() {
        var other=overfed();
        // Its ends are the island's highest and lowest pressures and its caps the largest, so hull and tolerance are the ones it has alone.
        var nodes=List.of(new PassiveNetwork.Reservoir(51,0,nitrogenAt(170*BAR),PassiveNetwork.NodeKind.GENERATOR),fitting(52,9),fitting(53,3),new PassiveNetwork.Reservoir(54,12,nitrogenAt(130*BAR),PassiveNetwork.NodeKind.VOID));
        var pipes=List.of(pipe(151,0,1,line(20,.4)),pipe(152,1,2,line(30,.35)),pipe(153,2,3,line(25,.4)));
        double[] alone=solved(new PassiveNetwork(nodes,pipes),0,new boolean[]{true});
        double[] before=solved(joined(new PassiveNetwork(nodes,pipes),other),0,new boolean[]{true,false}),after=solved(joined(other,new PassiveNetwork(nodes,pipes)),other.reservoirs().size(),new boolean[]{false,true});
        assertTrue(alone[1]>130*BAR&&alone[1]<170*BAR,"a root: "+alone[1]);
        assertArrayEquals(alone,before);assertArrayEquals(alone,after);
    }
    /** The fill beside a set whose balance never ends: the effluent's valve is held to its flow all the same. */
    @Test void aFillHoldsItsValvesBesideASetThatFails() {
        var alone=new PassiveStepSolver(model).balanceStarts(effluent());var beside=new PassiveStepSolver(model).balanceStarts(joined(effluent(),overfed()));
        assertTrue(Double.isNaN(beside.flows()[effluent().pipes().size()+1]),"the other set fails");
        for(int i=0;i<EFFLUENT.length;i++)if(alone.states().get(i)!=null)assertEquals(alone.states().get(i).pressure(),beside.states().get(i).pressure(),1e-5*alone.states().get(i).pressure(),"node "+EFFLUENT[i]);
        assertEquals(3.998883839999999,alone.flows()[0]);assertEquals(alone.flows()[0],beside.flows()[0]);
    }
    /**
     * A compressor's discharge line before a reactor's inlet that stands over the compressor's suction. The compressor's flow does not
     * answer to the line's pressure and the shut inlet takes nothing under its own, so nothing says where the line stands until it stands
     * over the inlet: it was filled at the suction's pressure, and a longer one at two thirds of it.
     */
    @Test void aCompressorsLineStandsAtItsReceiver() {
        for(double receiver:new double[]{130,139,145,160})for(int plain:new int[]{0,1,2,4,8}) {
            var nodes=new ArrayList<PassiveNetwork.Reservoir>(List.of(new PassiveNetwork.Reservoir(1,0,hydrogen(1,303.15,137.8*BAR),PassiveNetwork.NodeKind.GENERATOR)));
            for(int i=0;i<plain+2;i++)nodes.add(fitting(10+i,0));
            nodes.add(new PassiveNetwork.Reservoir(2,0,hydrogen(1,298.15,receiver*BAR),PassiveNetwork.NodeKind.VOID));
            var pipes=new ArrayList<PassiveNetwork.Pipe>(List.of(pipe(100,0,1,line(3,.2)),new PassiveNetwork.Pipe(101,1,2,List.of(line(4,.2)),new FlowControl.Compressor(.312,3))));
            for(int i=0;i<plain;i++)pipes.add(pipe(102+i,2+i,3+i,line(23,.2)));
            pipes.add(new PassiveNetwork.Pipe(150,plain+2,plain+3,List.of(line(3,.2)),valve(10_000)));
            var filled=PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);
            for(int i=2;i<plain+3;i++)assertEquals(receiver*BAR,filled.reservoirs().get(i).state().pressure(),.2*BAR,receiver+" bar, "+plain+" lines, fitting "+i);
            assertEquals(137.8*BAR,filled.reservoirs().get(1).state().pressure(),.2*BAR);
        }
    }
    /** A fill mixes each fitting from those that already hold their fluid: it costs the same whichever way they are numbered, and no placeholder's gas stays in them. */
    @Test void aFillGoesDownTheFlow() {
        int[] checks=new int[2];
        for(int way=0;way<2;way++) {
            int n=8,at=way;var nodes=new ArrayList<PassiveNetwork.Reservoir>(List.of(new PassiveNetwork.Reservoir(1,0,waterSupply(6*BAR),PassiveNetwork.NodeKind.GENERATOR)));
            for(int i=0;i<n;i++)nodes.add(fitting(10+i,0));nodes.add(new PassiveNetwork.Reservoir(2,0,waterSupply(3*BAR),PassiveNetwork.NodeKind.VOID));
            var pipes=new ArrayList<PassiveNetwork.Pipe>();java.util.function.IntUnaryOperator index=i->i==0||i==n+1?i:at==0?i:n+1-i;
            for(int i=0;i<=n;i++)pipes.add(pipe(100+i,index.applyAsInt(i),index.applyAsInt(i+1),line(5,.05)));
            var net=balance(new PassiveNetwork(nodes,pipes),Collections.nCopies(n+1,FlowControl.Mode.PASSIVE));var filled=net.seeded(net.solve(NOOP),()->checks[at]++);
            for(int i=1;i<=n;i++){double[] held=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(filled.reservoirs().get(i).state());for(int c=0;c<held.length;c++)if(c!=water)assertEquals(0,held[c],"fitting "+i);}
        }
        assertEquals(checks[0],checks[1],.05*checks[0],Arrays.toString(checks));
    }
    /** A shut branch of two fittings above a line in flow: it carries nothing and hangs on its column, and the line balances in a few steps. */
    @Test void aDeadEndStandsOnItsColumn() {
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,nitrogenAt(150*BAR),PassiveNetwork.NodeKind.GENERATOR),fitting(2,0),fitting(3,0),new PassiveNetwork.Reservoir(4,0,nitrogenAt(145*BAR),PassiveNetwork.NodeKind.VOID),above(5,9),above(6,2));
        var pipes=List.of(pipe(11,0,1,line(5,.1)),pipe(12,1,2,line(5,.1)),pipe(13,2,3,line(5,.1)),pipe(14,1,4,line(5,.15)),pipe(15,5,4,line(5,.15)));
        var net=balance(new PassiveNetwork(nodes,pipes),Collections.nCopies(5,FlowControl.Mode.PASSIVE));double[] p=net.solve(NOOP);
        assertTrue(net.converged,Arrays.toString(p));assertTrue(net.iterations<15,"steps "+net.iterations);
        assertEquals(0,net.flow(3,p[1],p[4]));assertEquals(0,net.flow(4,p[5],p[4]));
        double column=nitrogenAt(p[1]).mass()/nitrogenAt(p[1]).volume()*PassiveStepSolver.GRAVITY*9;
        assertEquals(p[1]-column,p[4],.02*column);assertTrue(p[5]>p[4]&&p[5]<p[1],Arrays.toString(p));
        assertEquals(net.flow(0,p[0],p[1]),net.flow(2,p[2],p[3]),1e-3);
    }
    /**
     * Fault 24: a drum of hydrogen, a dead branch of six fittings to a reactor's shut port, and wash water at 140 bar behind a valve set
     * to 0 (U-500's branch behind D-501). What stands behind a shut valve does not reach the branch: it holds the drum's hydrogen. Nor
     * does what stands behind a check valve that lets only the branch out.
     */
    @Test void aDeadBranchHoldsNothingFromBehindAShutValve() {
        var n=new double[mw.length];n[n.length-1]=1;var water=model.flashTP(298.15,140*BAR,n,NOOP);
        for(boolean first:new boolean[]{true,false})for(boolean check:new boolean[]{false,true}) {
            var nodes=new ArrayList<PassiveNetwork.Reservoir>();nodes.add(new PassiveNetwork.Reservoir(1,4,hydrogen(20,318,131*BAR)));nodes.add(new PassiveNetwork.Reservoir(2,2,water,PassiveNetwork.NodeKind.GENERATOR));
            for(int k=0;k<6;k++)nodes.add(fitting(3+k,4+k));
            nodes.add(fitting(9,3));
            var pipes=new ArrayList<PassiveNetwork.Pipe>();pipes.add(new PassiveNetwork.Pipe(101,0,2,List.of(line(8,.25)),new FlowControl.Passive(),0,null,PassiveNetwork.PhasePort.VAPOR,PassiveNetwork.PhasePort.BULK));
            for(int k=0;k<5;k++)pipes.add(pipe(102+k,2+k,3+k,line(10,.25)));
            pipes.add(pipe(110,1,8,line(5,.1)));pipes.add(check?pipe(111,first?8:6,first?6:8,line(5,.1)).withBlockedDirections(first?1:2):first?new PassiveNetwork.Pipe(111,8,6,line(5,.1),valve(0)):new PassiveNetwork.Pipe(111,6,8,line(5,.1),valve(0)));
            var filled=PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);
            for(int k=2;k<8;k++){var s=filled.reservoirs().get(k).state();var all=PhaseLayout.totalAmounts(s);double sum=Arrays.stream(all).sum();
                assertEquals(1,all[index("Hydrogen")]/sum,1e-12,"fitting "+k+" holds hydrogen alone");assertEquals(131*BAR,s.pressure(),.1*BAR,"fitting "+k);}
            var behind=PhaseLayout.totalAmounts(filled.reservoirs().get(8).state());assertEquals(1,behind[behind.length-1]/Arrays.stream(behind).sum(),1e-12,"the wash water's own line holds water");
        }
    }
    private static PassiveNetwork joined(PassiveNetwork a,PassiveNetwork b) {
        var nodes=new ArrayList<>(a.reservoirs());nodes.addAll(b.reservoirs());var pipes=new ArrayList<>(a.pipes());int at=a.reservoirs().size();
        for(var p:b.pipes())pipes.add(new PassiveNetwork.Pipe(p.id(),p.first()+at,p.second()+at,p.sections(),p.control()));
        return new PassiveNetwork(nodes,pipes);
    }
    /** The balanced pressures of the loop's four nodes from {@code first} on, its sets having converged as {@code converged} says. */
    private double[] solved(PassiveNetwork graph,int first,boolean[] converged) {
        var net=balance(graph,graph.pipes().stream().map(e->e.control() instanceof FlowControl.Passive?FlowControl.Mode.PASSIVE:FlowControl.Mode.VALVE_REGULATING).toList());double[] p=net.solve(NOOP);
        boolean[] found=new boolean[net.sets.size()];boolean all=true;for(int i=0;i<found.length;i++)all&=found[i]=net.sets.get(i).converged;
        assertArrayEquals(converged,found);assertEquals(all,net.converged);
        for(int e=0;e<graph.pipes().size();e++){int a=graph.pipes().get(e).first(),b=graph.pipes().get(e).second(),at=net.set[a]>=0?net.set[a]:net.set[b];assertEquals(at<0||found[at],net.converged(e),"connection "+e);}
        return Arrays.copyOfRange(p,first,first+4);
    }

    /** A back-pressure valve that is shut ends a set on each side of it; opened wide it joins them. */
    @Test void aValveThatOpensJoinsTwoSets() {
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,nitrogenAt(5*BAR),PassiveNetwork.NodeKind.GENERATOR),fitting(2,0),fitting(3,0),new PassiveNetwork.Reservoir(4,0,nitrogenAt(1.05*BAR),PassiveNetwork.NodeKind.VOID));
        var pipes=List.of(pipe(11,0,1,line(5,.1)),new PassiveNetwork.Pipe(12,1,2,line(5,.05),new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE,3*BAR,SENSOR,0)),pipe(13,2,3,line(5,.05)));
        var modes=new ArrayList<>(List.of(FlowControl.Mode.PASSIVE,FlowControl.Mode.CLOSED,FlowControl.Mode.PASSIVE));
        var net=new PassiveStepSolver(model).balance.new BalanceNet(new PassiveNetwork(nodes,pipes),null,modes,new boolean[3],NOOP,new double[0]);
        assertEquals(2,net.sets.size());
        double[] p=net.solve(NOOP);
        assertEquals(FlowControl.Mode.VALVE_OPEN,modes.get(1),"it cannot hold 3 bar");
        assertEquals(1,net.sets.size());assertEquals(2,net.sets.getFirst().members.length);assertTrue(net.converged);
        assertTrue(p[1]>3*BAR&&p[1]<5*BAR&&p[2]>1.05*BAR&&p[2]<p[1],Arrays.toString(p));
        double q=net.flow(0,p[0],p[1]);assertTrue(q>0);assertEquals(q,net.flow(1,p[1],p[2]),1e-5*q);assertEquals(q,net.flow(2,p[2],p[3]),1e-5*q);
    }

    /** Three fittings at 0.2 bar, 0.1 kg/s metered in, a drum at 1.01 bar that holds nothing behind them: nothing leaves until all three stand over the drum. */
    @Test void aSetNothingLeavesRisesAsOne() {
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,nitrogenAt(5*BAR),PassiveNetwork.NodeKind.GENERATOR),low(2),low(3),low(4),PassiveNetwork.emptyVessel(5,0,20,model));
        var pipes=List.of(new PassiveNetwork.Pipe(11,0,1,line(5,.1),valve(.1)),pipe(12,1,2,line(2,.35)),pipe(13,2,3,line(2,.35)),pipe(14,3,4,line(2,.35)));
        var net=balance(new PassiveNetwork(nodes,pipes),List.of(FlowControl.Mode.VALVE_REGULATING,FlowControl.Mode.PASSIVE,FlowControl.Mode.PASSIVE,FlowControl.Mode.PASSIVE));
        double[] p=net.solve(NOOP);
        assertTrue(net.converged,Arrays.toString(p));
        double drum=nodes.get(4).state().pressure();for(int i=1;i<4;i++)assertTrue(p[i]>drum&&p[i]<1.01*drum,"over the drum: "+p[i]);
        assertEquals(.1,net.flow(3,p[3],drum),1e-3);
    }
    private PassiveNetwork.Reservoir low(long id){return PassiveNetwork.placeholderJunction(id,0,nitrogenAt(.2*BAR));}

    /**
     * Three make-up frames, two fittings in every line, into a loop at 145 bar, all of it left at 135: the first frame lifts 21.8 bar to 65 at most and the loop's valve
     * passes nothing in, so at first the line between them stands on nothing but its own pressures. It drains into the later frames until the first delivers. The
     * residue of its last row cancels to zero, and with no step for it the balance swept the line 0.03 bar at a time (batch 2026-12-25-amine-absorption, U-500's hold).
     */
    @Test void aLineOnlyItsOwnPressuresHoldFindsItsRoot() {
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();var pipes=new ArrayList<PassiveNetwork.Pipe>();double[] swept={.4948,.26,.1351};
        nodes.add(new PassiveNetwork.Reservoir(1,0,hydrogen(1,320,21.8*BAR),PassiveNetwork.NodeKind.GENERATOR));
        for(int k=0;k<4;k++)for(int m=0;m<2;m++) {
            int from=nodes.size()-1;nodes.add(PassiveNetwork.placeholderJunction(10+2*k+m,0,hydrogen(1,k==0?320:316,(k==0?21.8:135)*BAR)));
            var control=k>0&&m==0?new FlowControl.Compressor(swept[k-1],3,true,swept[k-1],0,1.4e6):new FlowControl.Passive();
            pipes.add(new PassiveNetwork.Pipe(100+2*k+m,from,from+1,List.of(line(5,.15)),control));
        }
        int last=nodes.size()-1;
        nodes.add(PassiveNetwork.placeholderJunction(20,0,hydrogen(1,319,145*BAR)));pipes.add(new PassiveNetwork.Pipe(120,last,last+1,List.of(line(5,.15)),valve(.8065)));
        nodes.add(new PassiveNetwork.Reservoir(21,0,hydrogen(1,319,145.2*BAR),PassiveNetwork.NodeKind.GENERATOR));pipes.add(new PassiveNetwork.Pipe(121,last+2,last+1,List.of(line(5,.15)),new FlowControl.Passive()));
        nodes.add(new PassiveNetwork.Reservoir(22,0,hydrogen(1,319,144.8*BAR),PassiveNetwork.NodeKind.VOID));pipes.add(new PassiveNetwork.Pipe(122,last+1,last+3,List.of(line(5,.15)),new FlowControl.Passive()));
        var graph=new PassiveNetwork(nodes,pipes);var solver=new PassiveStepSolver(model);
        var start=solver.balance.balanceStart(graph,solver.devices.initialModes(graph),new boolean[pipes.size()],null,NOOP);
        double[] p=start.graph().reservoirs().stream().mapToDouble(n->n.state().pressure()/BAR).toArray();
        assertTrue(start.converged(),Arrays.toString(p));
        for(int m=0;m<2;m++){assertEquals(42,p[3+m],1,Arrays.toString(p));assertEquals(82,p[5+m],1,Arrays.toString(p));assertEquals(145,p[7+m],1,Arrays.toString(p));}
        for(int e=0;e<=8;e++)assertEquals(.806,start.lawFlows()[e],.01,"connection "+e);
    }

    /** A pressure valve that regulates behind a meter passes the meter's kilogram, not what its open pipe would from its set. */
    @Test void aRegulatingPressureValvePassesWhatArrives() {
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,waterSupply(60*BAR),PassiveNetwork.NodeKind.GENERATOR),PassiveNetwork.placeholderJunction(2,0,waterSupply(60*BAR)),PassiveNetwork.placeholderJunction(3,0,waterSupply(20*BAR)),new PassiveNetwork.Reservoir(4,0,waterSupply(2*BAR),PassiveNetwork.NodeKind.VOID));
        var hold=new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE,20*BAR,SENSOR,0);
        var pipes=List.of(new PassiveNetwork.Pipe(11,0,1,line(1,.1),valve(1)),new PassiveNetwork.Pipe(12,1,2,line(1,.1),hold),pipe(13,2,3,line(1,.1)));
        var modes=new ArrayList<>(List.of(FlowControl.Mode.VALVE_REGULATING,FlowControl.Mode.VALVE_REGULATING,FlowControl.Mode.PASSIVE));
        var start=new PassiveStepSolver(model).balance.balanceStart(new PassiveNetwork(nodes,pipes),modes,new boolean[3],null,NOOP);
        assertTrue(start.converged());assertEquals(FlowControl.Mode.VALVE_REGULATING,start.modes().get(1));
        for(double q:start.lawFlows())assertEquals(1,q,1e-3);
    }

    /** Four fittings that start at the supply's 100 bar, each outlet at its flow cap: no small step and no single sweep leaves the set nearer its root. */
    @Test void aSetAtItsCapsWalksOn() {
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,nitrogenAt(100*BAR),PassiveNetwork.NodeKind.GENERATOR),capped(2),capped(3),capped(4),capped(5),
                new PassiveNetwork.Reservoir(6,0,nitrogenAt(BAR),PassiveNetwork.NodeKind.VOID),new PassiveNetwork.Reservoir(7,0,nitrogenAt(BAR),PassiveNetwork.NodeKind.VOID),new PassiveNetwork.Reservoir(8,0,nitrogenAt(BAR),PassiveNetwork.NodeKind.VOID));
        var pipes=List.of(pipe(11,0,1,line(1,.25)),pipe(12,1,2,line(2,.15)),pipe(13,1,3,line(5,.35)),pipe(14,2,3,line(5,.02)),pipe(15,2,4,line(1,.1)),pipe(16,2,5,line(5,.05)),pipe(17,3,6,line(2,.25)),pipe(18,4,7,line(5,.1)));
        var net=balance(new PassiveNetwork(nodes,pipes),Collections.nCopies(8,FlowControl.Mode.PASSIVE));
        double[] p=net.solve(NOOP);
        assertTrue(net.converged,Arrays.toString(p));
        double in=net.flow(0,100*BAR,p[1]),out=0;for(int e=5;e<8;e++)out+=net.flow(e,p[pipes.get(e).first()],BAR);
        assertEquals(in,out,1e-4*in);
    }
    private PassiveNetwork.Reservoir capped(long id){return PassiveNetwork.placeholderJunction(id,0,nitrogenAt(100*BAR));}
    private PassiveNetwork.Reservoir above(long id,double z){return PassiveNetwork.placeholderJunction(id,z,nitrogenAt(149*BAR));}
}
