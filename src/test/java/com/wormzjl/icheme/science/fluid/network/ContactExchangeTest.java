package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;
import org.junit.jupiter.api.Test;

/** A contact vessel in a network (batch 2026-12-25-amine-absorption, {@link ContactExchange}): gas in at the bottom, a solvent that takes from it, gas out at the top. */
final class ContactExchangeTest extends PortFixture {
    private static final PipeResistance.Geometry LINE=new PipeResistance.Geometry(10,.03,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    /** The phases of a {@link PipeTransfer.Stream}, in its own order. */
    private static final int OIL=0,FREE_WATER=1,VAPOUR=2;
    private static final long IN=10,OUT=11,VESSEL=2;
    /** What of the methane stays in the gas, and the water the solvent gives per mole of what arrives: under what the gas holds at the vessel's pressure, or it would condense there. */
    private static final double KEPT=.1,GIVEN=.004;
    private final int methane=index("Methane");

    private FluidThermodynamics.State gas(double pressure,double methaneShare,double waterShare) {
        var n=new double[mw.length];n[methane]=methaneShare;n[water]=waterShare;n[nitrogen]=1-methaneShare-waterShare;
        return model.flashTP(298.15,pressure,n,NOOP);
    }
    /** 1 m3 of it. */
    private FluidThermodynamics.State cubicMetre(double pressure,double methaneShare) {
        double all=1/gas(pressure,methaneShare,0).volume();var n=new double[mw.length];n[methane]=all*methaneShare;n[nitrogen]=all*(1-methaneShare);
        return model.flashTP(298.15,pressure,n,NOOP);
    }
    private GasContact solvent() {
        double[] kept=new double[mw.length],given=new double[mw.length],price=new double[mw.length];Arrays.fill(kept,1);
        kept[methane]=KEPT;given[water]=GIVEN;
        for(int c:new int[]{methane,nitrogen,water}){var one=new double[mw.length];one[c]=1;price[c]=model.flashTP(298.15,1000,one,NOOP).enthalpy();}
        return new GasContact(kept,given,price,0);
    }
    private PassiveNetwork plant(FluidThermodynamics.State from,PassiveNetwork.Reservoir vessel,double to,GasContact contact) {
        var held=new PassiveNetwork.Reservoir(vessel.id(),vessel.elevation(),vessel.state(),vessel.kind(),vessel.inventory().withContact(contact));
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,from,PassiveNetwork.NodeKind.GENERATOR),held,new PassiveNetwork.Reservoir(3,0,nitrogenAt(to),PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(IN,0,1,LINE),new PassiveNetwork.Pipe(OUT,1,2,LINE).withPorts(PassiveNetwork.PhasePort.VAPOR,PassiveNetwork.PhasePort.BULK)));
    }
    private PassiveNetwork.Reservoir vessel(double pressure){return new PassiveNetwork.Reservoir(VESSEL,0,nitrogenAt(pressure));}
    /** {@code count} slices of 5 s, each closing the books of every compound and of the energy. */
    private PassiveIntervalSolver.Result run(PassiveNetwork graph,int count) {
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result last=null;
        for(int slice=0;slice<count;slice++) {
            double[] before=owned(graph);double energy=ownedEnergy(graph);
            solver.replayStart(graph,last);last=solver.solve(graph,5,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=last.graph();
            assertEquals(5,last.advancedSeconds());
            for(var b:last.boundaries()){var n=b.moles();for(int c=0;c<n.length;c++)before[c]+=n[c];energy+=b.totalEnergyJoule();}
            var after=owned(graph);for(int c=0;c<after.length;c++)assertEquals(before[c],after[c],1e-11*Math.max(1,before[c]),"slice "+slice+" compound "+c);
            assertEquals(energy,ownedEnergy(graph),1e-10*Math.max(1,Math.abs(energy)),"slice "+slice);
        }
        return last;
    }
    private double[] booked(PassiveIntervalSolver.Result result,Kind kind) {
        var sum=new double[mw.length];for(var b:result.boundaries())if(b.kind()==kind){assertEquals(VESSEL,b.nodeId());var n=b.moles();for(int c=0;c<n.length;c++)sum[c]+=n[c];}
        return sum;
    }
    private static PipeTransfer line(PassiveIntervalSolver.Result result,long id){return result.pipeTransfers().stream().filter(t->t.pipeId()==id).findFirst().orElseThrow();}
    private static double pressure(PassiveIntervalSolver.Result result){return result.graph().reservoirs().get(1).state().pressure();}
    private static double sum(double[] n){double all=0;for(double x:n)all+=x;return all;}

    /** 3 of 10 moles are methane and the solvent keeps nine tenths of them: 0.03 methane, 0.7 nitrogen and 0.004 water leave per mole that came. */
    @Test
    void theSolventTakesItsShareOfWhatArrivesAndTheVesselEndsAtTheTreatedGas() {
        var result=run(plant(gas(5e5,.3,0),vessel(3e5),1e5,solvent()),60);
        var came=line(result,IN).forward().phaseMoles()[VAPOUR];var taken=booked(result,Kind.CONTACT);
        assertTrue(came[methane]>0);
        assertEquals(-(1-KEPT)*came[methane],taken[methane],1e-7*came[methane]);assertEquals(GIVEN*sum(came),taken[water],1e-7*sum(came));assertEquals(0,taken[nitrogen],1e-7*sum(came));
        assertEquals(0,sum(booked(result,Kind.DRAIN)));
        var held=result.graph().reservoirs().get(1).inventory().moles();
        assertEquals(.03/.734,held[methane]/sum(held),.01*.03/.734);assertEquals(GIVEN/.734,held[water]/sum(held),.01*GIVEN/.734);
        assertEquals(sum(came)*.734,sum(line(result,OUT).forward().componentMoles()),.01*sum(came),"what comes less what is taken goes on");
    }

    @Test
    void itsPressureFollowsBothEnds() {
        double at=pressure(run(plant(gas(5e5,.3,0),vessel(3e5),1e5,solvent()),20));
        assertTrue(at>1e5&&at<5e5);
        assertTrue(pressure(run(plant(gas(6e5,.3,0),vessel(3e5),1e5,solvent()),20))>at+1e3,"more behind it");
        assertTrue(pressure(run(plant(gas(5e5,.3,0),vessel(3e5),3e5,solvent()),20))>at+1e3,"more before it");
    }

    @Test
    void withoutFlowNothingIsTaken() {
        var graph=plant(nitrogenAt(3e5),vessel(3e5),3e5,solvent());var result=run(graph,3);
        assertTrue(result.boundaries().stream().noneMatch(b->b.kind()==Kind.CONTACT||b.kind()==Kind.DRAIN));
        assertArrayEquals(graph.reservoirs().get(1).inventory().moles(),result.graph().reservoirs().get(1).inventory().moles(),1e-9);
    }

    /** The vessel's own gas goes out by the inlet, and what comes in by the outlet meets no solvent. */
    @Test
    void backwardFlowMeetsNothing() {
        var held=new PassiveNetwork.Reservoir(VESSEL,0,cubicMetre(4e5,.3));
        var forward=plant(nitrogenAt(1e5),held,1e5,solvent());
        // The far end stands higher: gas comes in at the top and leaves at the bottom.
        var nodes=new ArrayList<>(forward.reservoirs());nodes.set(0,new PassiveNetwork.Reservoir(1,0,nitrogenAt(1e5),PassiveNetwork.NodeKind.VOID));
        nodes.set(2,new PassiveNetwork.Reservoir(3,0,gas(5e5,.3,0),PassiveNetwork.NodeKind.GENERATOR));
        var result=run(new PassiveNetwork(nodes,forward.pipes()),4);
        assertTrue(line(result,IN).reverse().massKg()>0&&line(result,OUT).reverse().massKg()>0);
        assertTrue(result.boundaries().stream().noneMatch(b->b.kind()==Kind.CONTACT||b.kind()==Kind.DRAIN));
    }

    @Test
    void anEmptyVesselFillsAndThenTreats() {
        var empty=PassiveNetwork.emptyVessel(VESSEL,0,1,model);
        var result=run(plant(gas(5e5,.3,0),empty,1e5,solvent()),60);
        var held=result.graph().reservoirs().get(1).inventory().moles();
        assertEquals(.03/.734,held[methane]/sum(held),.01*.03/.734);
        assertTrue(booked(result,Kind.CONTACT)[methane]<0);
    }

    /** A wet gas: its water falls to the sump whole. A solvent that dries what is left leaves the vessel holding gas alone. */
    @Test
    void arrivingLiquidFallsToTheSump() {
        var wet=gas(5e5,.3,.2);assertTrue(FluidThermodynamics.holdsPhase(wet,FluidThermodynamics.AQUEOUS));
        var part=solvent();double[] kept=part.kept();kept[water]=.1;
        var result=run(plant(wet,vessel(3e5),1e5,new GasContact(kept,new double[mw.length],part.price(),0)),10);
        var came=line(result,IN).forward().phaseMoles();var drained=booked(result,Kind.DRAIN);
        for(int c=0;c<drained.length;c++)assertEquals(-came[OIL][c]-came[FREE_WATER][c],drained[c],1e-7*sum(came[FREE_WATER]),"compound "+c);
        assertFalse(FluidThermodynamics.holdsPhase(result.graph().reservoirs().get(1).state(),FluidThermodynamics.AQUEOUS));
        assertEquals(-(1-KEPT)*came[VAPOUR][methane],booked(result,Kind.CONTACT)[methane],1e-7*came[VAPOUR][methane]);
    }

    /** A solvent that gives more water than the gas holds at the vessel's pressure: what condenses there falls to the sump, and the vessel keeps none of it. */
    @Test
    void whatCondensesInTheVesselFallsToTheSump() {
        var part=solvent();double[] given=part.given();given[water]=.03;
        var result=run(plant(gas(5e5,.3,0),vessel(3e5),1e5,new GasContact(part.kept(),given,part.price(),0)),30);
        double came=sum(line(result,IN).forward().componentMoles()),drained=-booked(result,Kind.DRAIN)[water];
        var vessel=result.graph().reservoirs().get(1);
        System.out.printf(Locale.ROOT,"CONTACT_CONDENSATE of %.4g mol of water given, %.4g drained, %.3g of the vessel is liquid%n",.03*came,drained,1-vessel.state().vaporVolume()/vessel.inventory().volume());
        assertTrue(drained>.3*.03*came&&drained<.03*came);
        assertTrue(1-vessel.state().vaporVolume()/vessel.inventory().volume()<1e-3);
    }

    /** A solvent that leaves none of a compound: the vessel never holds a negative amount of it, and what it held at first leaves with the gas. */
    @Test
    void aCompoundTakenWholeStaysAtZero() {
        var part=solvent();double[] kept=part.kept();kept[methane]=0;
        var result=run(plant(gas(5e5,.3,0),vessel(3e5),1e5,new GasContact(kept,part.given(),part.price(),0)),10);
        double left=result.graph().reservoirs().get(1).inventory().moles()[methane];
        assertTrue(left>=0&&left<1e-6);
    }

    @Test
    void aContactThatTreatsNothingIsNone() {
        var plain=run(plant(gas(5e5,.3,0),vessel(3e5),1e5,null),10);var none=run(plant(gas(5e5,.3,0),vessel(3e5),1e5,GasContact.none(mw.length)),10);
        assertEquals(pressure(plain),pressure(none),1e-6*pressure(plain));
        var a=plain.graph().reservoirs().get(1).inventory().moles();var b=none.graph().reservoirs().get(1).inventory().moles();
        for(int c=0;c<a.length;c++)assertEquals(a[c],b[c],1e-6*sum(a));
    }

    @Test
    void aContactStandsInAClosedVesselOnItsOwnList() {
        var held=vessel(3e5).inventory();var contact=solvent();
        assertEquals(contact,held.withContact(contact).with(held.moles(),held.internalEnergy(),held.solids()).contact(),"a step keeps it");
        assertNotEquals(held,held.withContact(contact));assertEquals(held,held.withContact(contact).withContact(null));
        assertThrows(IllegalArgumentException.class,()->held.withContact(GasContact.none(mw.length+1)));
        assertThrows(IllegalArgumentException.class,()->PassiveNetwork.emptyVessel(VESSEL,0,1,5,true,model).inventory().withContact(contact));
    }
}
