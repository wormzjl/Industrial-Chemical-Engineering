package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * The booking that gives a step's end from its flows and its start state ({@link ConservativeTransport#bookFromStart}, batch
 * 2026-12-30-work-limit-and-last-resort), against the booking on the step's converged end.
 */
final class StandaloneBookingTest extends PortFixture {
    private static final int ROUNDS=12;
    private static PipeResistance.Geometry line(double length,double diameter){return new PipeResistance.Geometry(length,diameter,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);}
    private static PassiveNetwork.Pipe pipe(long id,int a,int b,PipeResistance.Geometry g,PhasePort from){return new PassiveNetwork.Pipe(id,a,b,g).withPorts(from,PhasePort.BULK);}
    /** {@code moles} flashed at {@code t} and {@code p}, scaled to {@code volume} m3. */
    private FluidThermodynamics.State filled(double t,double p,double volume,double[] moles) {
        double scale=volume/model.flashTP(t,p,moles,NOOP).volume();var n=moles.clone();for(int c=0;c<n.length;c++)n[c]*=scale;
        return model.flashTP(t,p,n,NOOP);
    }
    private double[] mixture(double methane,double wet) {
        var n=new double[mw.length];n[index("Methane")]=methane;n[water]=wet;n[nitrogen]=1-methane-wet;return n;
    }

    /** One converged step of {@code graph}, and the two bookings of its flows: on the converged end, and on the start. */
    private final class Step {
        final PassiveStepSolver solver=new PassiveStepSolver(model);final PassiveNetwork graph;final ConservativeTransport.Projection exact,own;
        Step(PassiveNetwork graph,double dt) {
            this.graph=graph;var result=solver.solve(graph,dt,NOOP);var equations=solver.acceptedEquations();
            var ends=equations.states(solver.acceptedPoint());double[] flows=result.massFlows(),heads=result.devicePressureChanges();
            exact=ConservativeTransport.reconstruct(graph,ends,flows,heads,dt,model,NOOP,null,false,equations.draws(flows,ends),equations.supports,null,equations.releases,equations::bookedHeat,equations::moverPower);
            double[] pressures=new double[ends.size()];for(int i=0;i<pressures.length;i++)pressures[i]=graph.reservoirs().get(i).junction()?ends.get(i).pressure():Double.NaN;
            own=ConservativeTransport.bookFromStart(graph,graph.reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList(),flows,heads,dt,model,NOOP,null,
                    guide->equations.draws(flows,guide),equations.supports,null,equations.releases,equations::bookedHeat,equations::moverPower,pressures,ROUNDS).projection();
            new StepObservations(solver,model).checkConservation(graph,own);
            closes(graph,own);
        }
        /** The largest share by which a vessel's amount misses the exact booking's, and the largest difference of a fitting's temperature, K. */
        double[] misses() {
            double amount=0,kelvin=0;
            for(int i=0;i<graph.reservoirs().size();i++) {
                var node=graph.reservoirs().get(i);if(node.fixed())continue;
                if(node.junction()){kelvin=Math.max(kelvin,Math.abs(own.states().get(i).temperature()-exact.states().get(i).temperature()));continue;}
                double a=sum(exact.inventories().get(i).moles()),b=sum(own.inventories().get(i).moles());amount=Math.max(amount,Math.abs(a-b)/a);
            }
            return new double[]{amount,kelvin};
        }
    }
    private static double sum(double[] n){double all=0;for(double x:n)all+=x;return all;}
    /** What the island holds changes by what crossed its boundaries, each component and the energy to 1e-9 of what is there and moves. */
    private void closes(PassiveNetwork graph,ConservativeTransport.Projection booked) {
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();
        for(int i=0;i<graph.reservoirs().size();i++){var n=graph.reservoirs().get(i);nodes.add(new PassiveNetwork.Reservoir(n.id(),n.elevation(),booked.states().get(i),n.kind(),booked.inventories().get(i)));}
        var end=new PassiveNetwork(nodes,graph.pipes());double[] expected=owned(graph),size=expected.clone(),held=owned(end);double energy=ownedEnergy(graph),scale=Math.abs(energy);
        for(var b:booked.boundaries()){var n=b.moles();for(int c=0;c<n.length;c++){expected[c]+=n[c];size[c]+=Math.abs(n[c]);}energy+=b.totalEnergyJoule();scale+=Math.abs(b.totalEnergyJoule());}
        for(int c=0;c<held.length;c++)assertEquals(expected[c],held[c],1e-9*size[c],"compound "+c);
        assertEquals(energy,ownedEnergy(end),1e-9*scale,"energy");
        for(var inventory:booked.inventories())for(double n:inventory.moles())assertTrue(n>=0,"no negative amount: "+n);
    }
    /** {@code graph} after {@code count} steps of {@code dt}. */
    private PassiveNetwork after(PassiveNetwork graph,double dt,int count) {
        var solver=new PassiveStepSolver(model);for(int k=0;k<count;k++)graph=PassiveIntervalSolver.replace(graph,solver.solve(graph,dt,NOOP));return graph;
    }

    /** A warm vessel feeds one with water under gas through a fitting, whose gas leaves by a fitting to a void. */
    @Test void aConvergedStepIsBookedFromItsStartAsFromItsEnd() {
        var bore=line(20,.02);
        var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,filled(330,5e5,2,mixture(.3,0))),new PassiveNetwork.Reservoir(2,0,filled(300,3.5e5,.01,mixture(.3,0)),NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3,0,filled(300,3e5,2,mixture(.02,.97))),new PassiveNetwork.Reservoir(4,0,filled(300,2e5,.01,mixture(.02,0)),NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(5,0,nitrogenAt(101325),NodeKind.VOID)),
                List.of(pipe(11,0,1,bore,PhasePort.BULK),pipe(12,1,2,bore,PhasePort.BULK),pipe(13,2,3,bore,PhasePort.VAPOR),pipe(14,3,4,bore,PhasePort.BULK)));
        var step=new Step(after(graph,.5,2),.5);var misses=step.misses();
        System.out.printf(Locale.ROOT,"BOOKED_FROM_START two vessels: amounts within %.3g, fittings within %.3g K%n",misses[0],misses[1]);
        assertTrue(misses[0]<1e-6,"vessel amounts: "+misses[0]);assertTrue(misses[1]<.5,"fitting temperatures: "+misses[1]);
    }
    /** The gas over a tank of water is swept out by nitrogen: more of its methane would leave in the step at its start share than the tank holds. */
    @Test void aLightComponentThatLeavesFasterThanItArrivesIsNotOverdrawn() {
        var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,nitrogenAt(4e5),NodeKind.GENERATOR),new PassiveNetwork.Reservoir(2,0,filled(298.15,3e5,.2,mixture(.001,.995))),
                new PassiveNetwork.Reservoir(3,0,nitrogenAt(101325),NodeKind.VOID)),
                List.of(pipe(11,0,1,line(10,.05),PhasePort.BULK),pipe(12,1,2,line(10,.05),PhasePort.VAPOR)));
        double dt=4;var step=new Step(after(graph,.5,2),dt);int methane=index("Methane");
        double before=step.graph.reservoirs().get(1).inventory().moles()[methane],left=step.own.inventories().get(1).moles()[methane];
        var start=step.graph.reservoirs().get(1).state();double[] gas=FluidThermodynamics.phaseMoles(start,FluidThermodynamics.GAS);double share=gas[methane]/sum(gas),gone=0;
        for(var b:step.own.boundaries())if(b.nodeId()==3)gone-=sum(b.moles());
        System.out.printf(Locale.ROOT,"BOOKED_FROM_START methane %.4g mol, %.4g at the start's share of %.4g mol of gas, %.4g left, %.4g on the step's end%n",before,share*gone,gone,left,step.exact.inventories().get(1).moles()[methane]);
        assertTrue(share*gone>before,"the start's share would take more than there is");
        assertTrue(left>0&&left<before);
    }
    /** A solvent takes nine tenths of the methane that arrives and gives water ({@link ContactExchange}); the vessel's gas goes on through its top. */
    @Test void aContactVesselTakesOfWhatIsBookedToArrive() {
        double[] kept=new double[mw.length],given=new double[mw.length],price=new double[mw.length];Arrays.fill(kept,1);int methane=index("Methane");kept[methane]=.1;given[water]=.004;
        for(int c:new int[]{methane,nitrogen,water}){var one=new double[mw.length];one[c]=1;price[c]=model.flashTP(298.15,1000,one,NOOP).enthalpy();}
        var vessel=new PassiveNetwork.Reservoir(2,0,nitrogenAt(3e5));
        var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,filled(320,5e5,1,mixture(.3,0)),NodeKind.GENERATOR),new PassiveNetwork.Reservoir(4,0,filled(300,4e5,.01,mixture(.1,0)),NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(2,0,vessel.state(),vessel.kind(),vessel.inventory().withContact(new GasContact(kept,given,price,0))),new PassiveNetwork.Reservoir(3,0,nitrogenAt(101325),NodeKind.VOID)),
                List.of(pipe(11,0,1,line(10,.03),PhasePort.BULK),pipe(12,1,2,line(10,.03),PhasePort.BULK),pipe(13,2,3,line(10,.03),PhasePort.VAPOR)));
        var step=new Step(after(graph,.5,2),2);var misses=step.misses();double taken=0;
        for(var b:step.own.boundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.CONTACT)taken-=b.moles()[methane];
        System.out.printf(Locale.ROOT,"BOOKED_FROM_START contact vessel: amounts within %.3g, fittings within %.3g K, %.4g mol of methane taken%n",misses[0],misses[1],taken);
        assertTrue(taken>0);assertTrue(misses[0]<1e-4,"vessel amounts: "+misses[0]);assertTrue(misses[1]<.5,"fitting temperatures: "+misses[1]);
    }
    /** Ten fittings of 1 kg pass 1 kg/s for 5 s: read at the start's enthalpy the first would end at five times the front. */
    @Test void aHotFrontLeavesEveryFittingBetweenItsStartAndTheInlet() {
        double cold=300,hot=360,dt=5;var nodes=new ArrayList<PassiveNetwork.Reservoir>();var pipes=new ArrayList<PassiveNetwork.Pipe>();double[] kilogram=new double[mw.length];kilogram[water]=1/mw[water];
        nodes.add(new PassiveNetwork.Reservoir(1,0,model.flashTP(hot,3e5,kilogram,NOOP),NodeKind.GENERATOR));
        for(int i=0;i<10;i++){var s=model.flashTP(cold,3e5,kilogram,NOOP);nodes.add(new PassiveNetwork.Reservoir(2+i,0,s,NodeKind.JUNCTION,PassiveNetwork.mintedJunction(s,1)));}
        nodes.add(new PassiveNetwork.Reservoir(12,0,model.flashTP(cold,101325,kilogram,NOOP),NodeKind.VOID));
        for(int i=0;i<11;i++)pipes.add(new PassiveNetwork.Pipe(20+i,i,i+1,line(10,.05)));
        var graph=new PassiveNetwork(nodes,pipes);double[] flows=new double[11];Arrays.fill(flows,1);double[] pressures=new double[12];Arrays.fill(pressures,Double.NaN);
        var booked=ConservativeTransport.bookFromStart(graph,nodes.stream().map(PassiveNetwork.Reservoir::state).toList(),flows,new double[11],dt,model,NOOP,null,guide->null,null,null,null,null,null,pressures,ROUNDS).projection();
        closes(graph,booked);double before=hot;
        for(int i=1;i<=10;i++) {
            double t=booked.states().get(i).temperature(),m=mass(booked.inventories().get(i).moles());
            assertTrue(t>=cold&&t<=before,"fitting "+i+" at "+t+" K, the one before at "+before);before=t;
            var s=booked.states().get(i);assertEquals(booked.inventories().get(i).internalEnergy()/m,s.enthalpy()/s.mass(),1e-3,"its record and its state agree");
        }
        double share=1-m(graph)/(m(graph)+dt);assertEquals(cold+share*(hot-cold),booked.states().get(1).temperature(),.1,"the first mixes what it held with what came");
    }
    private double m(PassiveNetwork graph){return mass(graph.reservoirs().get(1).inventory().moles());}

    /** The booking on a step's end is the one entry's with {@code fromStart} off, bit for bit, on what {@link ConservativeTransportTest} books. */
    @Test void theBookingOnAStepsEndIsUnchanged() {
        var crude=FluidTestSupport.model(MaterialCatalog.bundled(),"icheme:tjl20_methane");var nodes=new ArrayList<PassiveNetwork.Reservoir>();
        for(int component:new int[]{0,1,1}){double[] n=new double[crude.componentCount()];n[component]=1/crude.hydrocarbon.molecularWeight(component);nodes.add(new PassiveNetwork.Reservoir(nodes.size()+1,0,crude.flashTP(350,101325,n,NOOP)));}
        var branches=same(crude,new PassiveNetwork(nodes,List.of(new PassiveNetwork.Pipe(4,0,1,line(10,.05)),new PassiveNetwork.Pipe(5,0,2,line(10,.05)))),nodes.stream().map(PassiveNetwork.Reservoir::state).toList(),new double[]{.1,.2},1);
        double w=crude.hydrocarbon.molecularWeight(0);
        assertEquals(.7,branches.inventories().get(0).moles()[0]*w,1e-15);assertEquals(.1,branches.inventories().get(1).moles()[0]*w,1e-15);assertEquals(.2,branches.inventories().get(2).moles()[0]*w,1e-15);
        var a=model.initialNitrogenCharge(1,320,110000,NOOP);var b=model.initialNitrogenCharge(1,320,101325,NOOP);
        var graph=new PassiveNetwork(List.of(charged(1,a),charged(2,b)),List.of(new PassiveNetwork.Pipe(3,0,1,line(100,.05))));
        var solver=new PassiveStepSolver(model);
        for(int step=0;step<5;step++) {
            var result=solver.solve(graph,.01,NOOP);var booked=same(model,graph,solver.acceptedEquations().states(solver.acceptedPoint()),result.massFlows(),.01);
            for(int i=0;i<2;i++)assertArrayEquals(result.inventories().get(i).moles(),booked.inventories().get(i).moles(),"the step's own booking");
            graph=PassiveIntervalSolver.replace(graph,result);
        }
        var tank=PassiveNetwork.emptyVessel(2,0,1,model);
        var kept=same(model,new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,nitrogenAt(3e5)),tank),List.of(new PassiveNetwork.Pipe(3,0,1,line(10,.05)))),List.of(nitrogenAt(3e5),tank.state()),new double[]{0},1);
        assertArrayEquals(tank.inventory().moles(),kept.inventories().get(1).moles());
    }
    private static PassiveNetwork.Reservoir charged(long id,FluidThermodynamics.State s){return new PassiveNetwork.Reservoir(id,0,s,NodeKind.RESERVOIR,new PassiveNetwork.Inventory(1,PhaseLayout.totalAmounts(s),s.internalEnergy()));}
    private static ConservativeTransport.Projection same(FluidThermodynamics model,PassiveNetwork graph,List<FluidThermodynamics.State> states,double[] flows,double dt) {
        var heads=new double[flows.length];var today=ConservativeTransport.reconstruct(graph,states,flows,heads,dt,model,NOOP);
        var entry=ConservativeTransport.reconstruct(graph,states,flows,heads,dt,model,NOOP,null,false,null,null,null,null,null,null,false);
        assertEquals(numbers(today),numbers(entry));return entry;
    }
    private static List<Long> numbers(ConservativeTransport.Projection p) {
        var bits=new ArrayList<Long>();
        for(var i:p.inventories()){bits.add(Double.doubleToRawLongBits(i.internalEnergy()));for(double n:i.moles())bits.add(Double.doubleToRawLongBits(n));}
        for(var s:p.states()){bits.add(Double.doubleToRawLongBits(s.temperature()));bits.add(Double.doubleToRawLongBits(s.pressure()));for(double n:PhaseLayout.totalAmounts(s))bits.add(Double.doubleToRawLongBits(n));}
        for(var b:p.boundaries()){bits.add(b.nodeId());bits.add(Double.doubleToRawLongBits(b.totalEnergyJoule()));for(double n:b.moles())bits.add(Double.doubleToRawLongBits(n));}
        for(double n:p.externalMoles())bits.add(Double.doubleToRawLongBits(n));bits.add(Double.doubleToRawLongBits(p.externalEnergy()));bits.add(Double.doubleToRawLongBits(p.pumpWork()));
        return bits;
    }
}
