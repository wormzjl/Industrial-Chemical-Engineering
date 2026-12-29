package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;
import org.junit.jupiter.api.Test;

/** S49 of batch 2026-12-25-amine-absorption ({@link GasPocket}): which vessels a make-up valve fills, what they hold and what they lack. */
final class GasPocketTest extends PortFixture {
    private static final PipeResistance.Geometry PIPE=new PipeResistance.Geometry(5,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final long VALVE=2,DRUM=4;
    private static final int SOURCE=0,INLET=1,TEE=2,A=3,B=4;

    private static FlowControl.ControlValve valve(boolean regulates){return new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,.1,regulates?new UUID(1,1):null,1);}
    private static PassiveNetwork.Pipe line(long id,int a,int b,FlowControl control){return new PassiveNetwork.Pipe(id,a,b,List.of(PIPE),control);}
    private static PassiveNetwork.Pipe open(long id,int a,int b){return line(id,a,b,new FlowControl.Passive());}
    private PassiveNetwork.Reservoir vessel(long id,FluidThermodynamics.State s){return new PassiveNetwork.Reservoir(id,5,s,PassiveNetwork.NodeKind.RESERVOIR,new PassiveNetwork.Inventory(s.volume(),PhaseLayout.totalAmounts(s),s.internalEnergy()).withRigid(true));}
    /** A source and its valve on a tee, vessel A on that, and vessel B joined to A by {@code link}. */
    private PassiveNetwork plant(FluidThermodynamics.State a,FluidThermodynamics.State b,PassiveNetwork.Pipe... link) {
        var pipes=new ArrayList<>(List.of(open(10,SOURCE,INLET),line(11,INLET,TEE,valve(true)),open(12,TEE,A)));pipes.addAll(List.of(link));
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,5,nitrogenAt(20e5),PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(VALVE,5,nitrogenAt(20e5),PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3,5,nitrogenAt(5e5),PassiveNetwork.NodeKind.JUNCTION),vessel(DRUM,a),vessel(5,b)),pipes);
    }
    private GasPocket read(PassiveNetwork graph,double set){return GasPocket.read(graph,model,DRUM,0,VALVE,graph.reservoirs().get(A).state().pressure(),set);}
    private double gas(FluidThermodynamics.State s){return model.phaseMass(s,FluidThermodynamics.GAS);}

    @Test
    void aPocketRunsThroughOpenLinesAndMachinesAndEndsAtWhatHoldsGasBack() {
        var a=nitrogenAt(5e5);var b=nitrogenAt(8e5);double alone=gas(a),both=gas(a)+gas(b);
        var compressor=new FlowControl.Compressor(.05,3);
        assertEquals(both,read(plant(a,b,open(13,A,B)),6e5).held(),1e-9,"an open line");
        assertEquals(both,read(plant(a,b,line(13,A,B,valve(false))),6e5).held(),1e-9,"a valve that stands open");
        assertEquals(both,read(plant(a,b,line(13,A,B,compressor)),6e5).held(),1e-9,"a compressor");
        assertEquals(both,read(plant(a,b,line(13,B,A,compressor)),6e5).held(),1e-9,"from its discharge");
        assertEquals(alone,read(plant(a,b,line(13,A,B,valve(true))),6e5).held(),1e-9,"a valve that regulates");
        assertEquals(alone,read(plant(a,b,open(13,A,B).withBlockedDirections(3)),6e5).held(),1e-9,"a settled bed");
        assertEquals(alone,read(plant(a,b,new PassiveNetwork.Pipe(13,A,B,List.of(PIPE),new FlowControl.Passive(),0,null,PassiveNetwork.PhasePort.BULK,PassiveNetwork.PhasePort.BULK,2)),6e5).held(),1e-9,"a check valve");
        assertNotEquals(read(plant(a,b,open(13,A,B)),6e5).members(),read(plant(a,b,line(13,A,B,valve(true))),6e5).members());
        var pocket=read(plant(a,b,open(13,A,B)),6e5);assertTrue(pocket.feeds()&&pocket.room()&&!pocket.behind());
    }

    /** The gas side of an absorber ({@link ContactExchange}) is gas like any other: the make-up valve's pocket goes on through it. */
    @Test
    void aPocketRunsThroughAContactVessel() {
        var a=nitrogenAt(5e5);var b=nitrogenAt(8e5);var graph=plant(a,b,open(13,A,B));var nodes=new ArrayList<>(graph.reservoirs());var trays=nodes.get(A);
        nodes.set(A,new PassiveNetwork.Reservoir(trays.id(),trays.elevation(),trays.state(),trays.kind(),trays.inventory().withContact(GasContact.none(mw.length))));
        assertEquals(read(graph,6e5),read(new PassiveNetwork(nodes,graph.pipes()),6e5));
    }

    @Test
    void whatItLacksIsAtEachVesselsOwnPressure() {
        var a=nitrogenAt(5e5);var b=nitrogenAt(8e5);var graph=plant(a,b,open(13,A,B));
        // One bar more in 2 m3 at 298 K, over the ratio of heat capacities a fast filling warms by.
        double bar=1e5*1/(FluidThermodynamics.R*298.15)*mw[nitrogen]/GasBlanket.GAMMA;
        var up=read(graph,6e5);assertEquals(2*bar,up.lack(),.01*bar);
        assertEquals(bar-2*bar,up.below(),.02*bar,"at 6 bar itself A lacks one and B holds two too much");
        assertEquals(-2*bar,read(graph,4e5).lack(),.01*bar,"a set below the reading");
        assertEquals(0,read(graph,5e5).lack());
    }

    @Test
    void liquidIsNoWayForGasAndAFullVesselHasNoRoom() {
        var gas=nitrogenAt(5e5);var half=waterUnderNitrogen(.5,5e5);
        var drain=new PassiveNetwork.Pipe(13,A,B,List.of(PIPE),new FlowControl.Passive(),0,null,PassiveNetwork.PhasePort.LIQUID,PassiveNetwork.PhasePort.BULK);
        assertEquals(gas(half),read(plant(half,gas,drain),6e5).held(),1e-9,"a drum's liquid line, its liquid in it");
        assertEquals(2*gas(gas),read(plant(gas,gas,drain),6e5).held(),1e-9,"a dry one");
        var n=new double[mw.length];n[water]=997/mw[water];var full=model.flashTP(298.15,5e5,n,NOOP);
        assertFalse(read(plant(full,gas,open(13,A,B)),6e5).room());
        assertNull(GasPocket.read(plant(gas,gas),model,1,0,VALVE,5e5,6e5),"at a boundary");
        assertNull(GasPocket.read(plant(gas,gas),model,99,0,VALVE,5e5,6e5),"nowhere on this network");
        assertNull(GasPocket.read(plant(gas,gas),model,DRUM,0,3,5e5,6e5),"no valve");
        // On lines: past the valve on its own line, and before it.
        assertTrue(GasPocket.read(plant(gas,gas),model,99,11,VALVE,5e5,6e5).feeds());
        assertTrue(GasPocket.read(plant(gas,gas),model,99,10,VALVE,5e5,6e5).behind());
    }

    /** A machine takes a volume: 0.05 m3/s at one bar more is 0.05 m3 of that bar's gas a second. On the side it draws from, once, and no other machine between. */
    @Test
    void aMachineDrawsFromItsSuctionByVolume() {
        var a=nitrogenAt(5e5);var b=nitrogenAt(8e5);var compressor=new FlowControl.Compressor(.05,3);
        double bar=1e5/(FluidThermodynamics.R*298.15)*mw[nitrogen];
        var from=read(plant(a,b,line(13,A,B,compressor)),6e5);
        assertTrue(from.draws()&&from.room());assertEquals(.05*bar,from.drawn(),.01*.05*bar);assertEquals(0,read(plant(a,b,line(13,A,B,compressor)),5e5).drawn());
        assertEquals(-.05*bar,read(plant(a,b,line(13,A,B,compressor)),4e5).drawn(),.01*.05*bar,"a set below the reading");
        assertEquals(.05*bar,read(plant(a,b,line(13,A,B,compressor),line(14,A,B,new FlowControl.Passive())),6e5).drawn(),.01*.05*bar,"both its sides in the pocket: once");
        var into=read(plant(a,b,line(13,B,A,compressor)),6e5);assertFalse(into.draws());assertEquals(0,into.drawn(),"read on its discharge");
        var still=read(plant(a,b,line(13,A,B,new FlowControl.Compressor(.05,3,false))),6e5);assertFalse(still.draws());assertEquals(0,still.drawn(),"a machine that stands");assertTrue(still.room());
        assertFalse(read(plant(a,b,line(13,A,B,new FlowControl.Pump(.05,3e5,true))),6e5).draws(),"a pump");
        assertNotEquals(from.members(),read(plant(a,b,open(13,A,B)),6e5).members());
        // What it is seen to pass, where it passes any.
        var graph=plant(a,b,line(13,A,B,compressor));
        assertEquals(.04/.05*from.drawn(),GasPocket.read(graph,model,DRUM,0,VALVE,5e5,6e5,pipe->.04).drawn(),1e-12);
        // Behind one machine another draws from another space.
        assertEquals(from.drawn(),read(plant(a,b,line(13,A,B,compressor),line(14,B,TEE,new FlowControl.Compressor(.1,3))),6e5).drawn(),1e-12);
    }

    @Test
    void anEmptyVesselHasAllItsRoomToFill() {
        var empty=PassiveNetwork.emptyVessel(DRUM,5,1,model);var graph=plant(nitrogenAt(5e5),nitrogenAt(5e5));
        var nodes=new ArrayList<>(graph.reservoirs());nodes.set(A,empty);var pocket=read(new PassiveNetwork(nodes,graph.pipes()),6e5);
        assertTrue(pocket.room());assertEquals(0,pocket.held());assertEquals(6e5/(FluidThermodynamics.R*298.15)*mw[nitrogen]/GasBlanket.GAMMA,pocket.lack(),.01*pocket.lack());
    }
}
