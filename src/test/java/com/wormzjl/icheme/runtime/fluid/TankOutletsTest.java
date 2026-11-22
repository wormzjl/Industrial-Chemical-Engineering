package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A tank's outlet lines (plan 4.3 under decision D11, phase-ports WP5): read from the committed graph and the last
 * interval's pipe transfers, never solved. The fixture is plan section 6's first in-game scenario built from blocks: a
 * water/nitrogen tank with a pipe on its top, one side and its bottom, each to a void at 1 atm.
 */
class TankOutletsTest {
    private final FluidThermodynamics model=FluidTestSupport.networkModel();
    private static final PhysicalFluidTopology.Direction N=PhysicalFluidTopology.Direction.NORTH;
    private int component(String name){int i=model.components().indexOf(name);assertTrue(i>=0,name);return i;}
    private PhysicalFluidTopology.Device at(long id,int x,int y,int z,Kind kind) {
        return PhysicalFluidTopology.Device.builder(id,new PhysicalFluidTopology.Position("minecraft:overworld",x,y,z),kind,N,new PipeResistance.Geometry(1,.05,.000045,0),new FlowControl.Passive()).build();
    }
    /** A 1 m3 vessel at 298.15 K and {@code pressure} holding {@code waterVolume} m3 of water under nitrogen (LevelHeadTest's). */
    private FluidThermodynamics.State waterUnderNitrogen(double waterVolume,double pressure) {
        double t=298.15;double[] mw=model.molecularWeights();double[] n=new double[mw.length];int water=component("Water");
        n[water]=waterVolume*997/mw[water];n[component("Nitrogen")]=pressure*(1-waterVolume)/(FluidThermodynamics.R*t);
        var unit=model.flashTP(t,pressure,n,()->{});for(int c=0;c<n.length;c++)n[c]/=unit.volume();
        return model.flashTP(t,pressure,n,()->{});
    }
    private static int node(PassiveNetwork graph,long id){for(int i=0;i<graph.reservoirs().size();i++)if(graph.reservoirs().get(i).id()==id)return i;throw new AssertionError(id);}

    @Test void aTankWithTopSideAndBottomOutletsListsWhatEachDrew() {
        // Tank 1 at the origin; pipes 2 (top), 4 (east side), 6 (bottom); voids 3, 5, 7 beyond them. Vent pressure 120 kPa,
        // below the humid-vent floor of decision D14.
        var devices=List.of(at(1,0,0,0,Kind.RESERVOIR),at(2,0,1,0,Kind.PIPE),at(3,0,2,0,Kind.VOID),at(4,1,0,0,Kind.PIPE),at(5,2,0,0,Kind.VOID),at(6,0,-1,0,Kind.PIPE),at(7,0,-2,0,Kind.VOID));
        var boundaries=new HashMap<Long,PassiveNetwork.Reservoir>();boundaries.put(1L,new PassiveNetwork.Reservoir(1,0,waterUnderNitrogen(.5,120000)));
        for(long v:new long[]{3,5,7})boundaries.put(v,new PassiveNetwork.Reservoir(v,devices.get((int)v-1).position().y(),model.initialNitrogenCharge(1,298.15,101325,()->{}),PassiveNetwork.NodeKind.VOID));
        var compiled=PhysicalFluidTopology.compile(devices,boundaries);var graph=compiled.islands().getFirst().graph();int tank=node(graph,1);
        var faces=compiled.tankFaces().get(1L);
        assertTrue(TankOutlets.of(model,graph,tank,null,faces).stream().allMatch(o->o.massFlow()==0&&o.drawn()==FluidView.Outlet.NONE),"no interval: no flow");
        var result=new PassiveIntervalSolver(model).solve(graph,5,PassiveIntervalSolver.Settings.defaults(),()->{});
        var outlets=TankOutlets.of(model,result.graph(),tank,result,faces);
        assertEquals(3,outlets.size());var byPort=new EnumMap<PassiveNetwork.PhasePort,FluidView.Outlet>(PassiveNetwork.PhasePort.class);
        for(var o:outlets)assertNull(byPort.put(o.port(),o),"one outlet per port kind here");
        var top=byPort.get(PassiveNetwork.PhasePort.VAPOR);var side=byPort.get(PassiveNetwork.PhasePort.BULK);var bottom=byPort.get(PassiveNetwork.PhasePort.LIQUID);
        for(var o:outlets)System.out.println("TANK_OUTLET port="+o.port()+" massFlow="+o.massFlow()+" moleFlow="+o.moleFlow()+" drawn="+o.drawn()+" head="+o.head());
        assertTrue(top.massFlow()>0&&side.massFlow()>0&&bottom.massFlow()>0,"every outlet draws to its void");
        assertEquals(2,top.drawn(),"top: drawing gas");assertEquals(1,bottom.drawn(),"bottom: drawing water");
        // Each row carries the face it leaves the tank by (GUI fix F4).
        assertEquals(PhysicalFluidTopology.Direction.UP,top.face());assertEquals(PhysicalFluidTopology.Direction.EAST,side.face());assertEquals(PhysicalFluidTopology.Direction.DOWN,bottom.face());
        // What each line carried (the solver's samples): the top no condensed phase, the bottom no gas, the side both.
        var transfers=new HashMap<Long,PipeTransfer>();for(var t:result.pipeTransfers())transfers.put(t.pipeId(),t);
        var topOut=out(result.graph(),tank,top.pipeId(),transfers);var bottomOut=out(result.graph(),tank,bottom.pipeId(),transfers);var sideOut=out(result.graph(),tank,side.pipeId(),transfers);
        assertEquals(0,Arrays.stream(topOut.phaseMoles()[0]).sum()+Arrays.stream(topOut.phaseMoles()[1]).sum(),0,"the top outlet drew gas only");
        assertEquals(0,Arrays.stream(bottomOut.phaseMoles()[2]).sum(),0,"the bottom outlet drew water only");
        assertTrue(Arrays.stream(sideOut.phaseMoles()[1]).sum()>0&&Arrays.stream(sideOut.phaseMoles()[2]).sum()>0,"the side outlet draws all phases together");
        // Net flows are the interval's mean mass flows of each connection, out of the tank.
        for(var o:outlets){int edge=edge(result.graph(),o.pipeId());var p=result.graph().pipes().get(edge);
            assertEquals((p.first()==tank?1:-1)*result.averageMassFlows()[edge],o.massFlow(),1e-9*Math.abs(o.massFlow()),"port "+o.port());}
        // The level head is shown at the bottom outlet only, as the solver states it on the committed state (decision D9).
        var committed=result.graph().reservoirs().get(tank);
        assertEquals(PassiveStepSolver.GRAVITY*model.liquidMass(committed.state())*PassiveStepSolver.LEVEL_HEAD_HEIGHT/committed.inventory().volume(),bottom.head(),0);
        assertEquals(0,top.head());assertEquals(0,side.head());
        var readings=TankOutlets.tank(model,committed,result);
        assertEquals(committed.state().pressure(),readings.topPressure());
        assertEquals(readings.topPressure()+bottom.head(),readings.bottomPressure());
        assertEquals(committed.inventory().volume(),readings.capacity());
    }
    @Test void registeredNozzlesOnTheSameFaceKeepTheirOwnTransportAndAvailability() {
        var east=PhysicalFluidTopology.Direction.EAST;
        var positions=List.of(at(5,0,0,0,Kind.RESERVOIR).position(),at(5,0,2,0,Kind.RESERVOIR).position(),
                at(5,0,4,0,Kind.RESERVOIR).position(),at(5,0,6,0,Kind.RESERVOIR).position());
        var ports=positions.stream().map(cell->new PhysicalFluidTopology.Port(cell,east,PassiveNetwork.PhasePort.BULK)).toList();
        var geometry=new PipeResistance.Geometry(1,.05,.000045,0);
        var tank=PhysicalFluidTopology.Device.builder(5,positions.getFirst(),Kind.RESERVOIR,N,geometry,new FlowControl.Passive()).ports(ports).build();
        var devices=List.of(tank,at(2,1,0,0,Kind.PIPE),at(1,2,0,0,Kind.GENERATOR),
                at(8,1,2,0,Kind.PIPE),at(9,2,2,0,Kind.VOID),at(10,1,4,0,Kind.PIPE));
        var state=waterUnderNitrogen(.5,120000);
        var boundaries=Map.of(1L,new PassiveNetwork.Reservoir(1,0,state,PassiveNetwork.NodeKind.GENERATOR),
                5L,new PassiveNetwork.Reservoir(5,0,state),9L,new PassiveNetwork.Reservoir(9,2,state,PassiveNetwork.NodeKind.VOID));
        var compiled=PhysicalFluidTopology.compile(devices,boundaries);
        var graph=compiled.islands().getFirst().graph();
        int vessel=node(graph,5);
        var contacts=compiled.tankContacts().get(5L);
        var flowingContact=new PhysicalFluidTopology.Contact(positions.getFirst(),east);
        var idleContact=new PhysicalFluidTopology.Contact(positions.get(1),east);
        var deadEndContact=new PhysicalFluidTopology.Contact(positions.get(2),east);
        assertEquals(Set.of(flowingContact,idleContact),Set.copyOf(contacts.values()));
        var flowing=graph.pipes().stream().filter(pipe->flowingContact.equals(contacts.get(pipe.id()))).findFirst().orElseThrow();
        int components=model.componentCount();
        double[][] incoming=new double[3][components],outgoing=new double[3][components];
        incoming[2][component("Nitrogen")]=12;
        outgoing[1][component("Water")]=4;
        var entered=new PipeTransfer.Stream(3,incoming,new double[]{0,0,8});
        var left=new PipeTransfer.Stream(2,outgoing,new double[]{0,4,0});
        boolean first=flowing.first()==vessel;
        var observation=new PassiveStepSolver.PipeObservation(flowing.id(),150000,140000,0,0,1,310,true,
                List.of(1.0),List.of(0.0),first?-.5:.5,1);
        var transfers=graph.pipes().stream().map(pipe->{
            if(pipe.id()==flowing.id())return new PipeTransfer(pipe.id(),first?left:entered,first?entered:left);
            var zero=new PipeTransfer.Stream(0,new double[3][components],new double[3]);
            return new PipeTransfer(pipe.id(),zero,zero);
        }).toList();
        var zero=new double[graph.pipes().size()];
        var result=new PassiveIntervalSolver.Result(graph,4,zero,2,0,0,List.of(),Map.of(),List.of(),zero,zero,transfers,
                List.of(observation),Map.of());
        var clock=new IslandClock.Snapshot(80,80,0,100);
        var snapshot=new IslandCoordinator.Snapshot(1,0,graph,clock,Optional.of(result),"READY");
        var readings=TankOutlets.nozzles(tank,vessel,new FluidWorldAuthority.ViewIndex(snapshot),contacts,deadEndContact::equals);

        assertEquals(positions,readings.stream().map(FluidView.VesselNozzle::cell).toList());
        var flowingNozzle=readings.getFirst();
        assertTrue(flowingNozzle.connected());
        assertTrue(flowingNozzle.sampled());
        assertEquals(.75,flowingNozzle.entering().massFlow());
        assertEquals(3,flowingNozzle.entering().phaseMoles()[2][component("Nitrogen")]);
        assertEquals(2,flowingNozzle.entering().phaseVolumes()[2]);
        assertEquals(310,flowingNozzle.entering().temperature());
        assertEquals(first?150000:140000,flowingNozzle.entering().pressure());
        assertEquals(.5,flowingNozzle.leaving().massFlow());
        assertEquals(1,flowingNozzle.leaving().phaseMoles()[1][component("Water")]);
        assertNull(flowingNozzle.leaving().temperature());
        assertNull(flowingNozzle.leaving().pressure());

        // The same pipe reading can carry an accepted stream at a physical nozzle whose pressure
        // the hydraulic endpoint did not observe, as on a stack inlet.
        var nozzle = TankOutlets.nozzleSample(flowingContact, true, PassiveNetwork.PhasePort.BULK,
                vessel, new FluidWorldAuthority.ViewIndex(snapshot), flowing, false);
        assertEquals(310, nozzle.entering().temperature());
        assertEquals(.75, nozzle.entering().massFlow());
        assertNull(nozzle.entering().pressure());

        var idle=readings.get(1);
        assertTrue(idle.connected());
        assertTrue(idle.sampled());
        assertNull(idle.entering());
        assertNull(idle.leaving());
        assertTrue(readings.get(2).connected());
        assertFalse(readings.get(2).sampled());
        assertFalse(readings.get(3).connected());
        assertFalse(readings.get(3).sampled());

        var waiting=new IslandCoordinator.Snapshot(1,0,graph,clock,Optional.empty(),"WAITING");
        var pending=TankOutlets.nozzles(tank,vessel,new FluidWorldAuthority.ViewIndex(waiting),contacts,deadEndContact::equals);
        assertTrue(pending.getFirst().connected());
        assertFalse(pending.getFirst().sampled());
        assertNull(pending.getFirst().entering());
        assertNull(pending.getFirst().leaving());
    }

    @Test void anEmptyTankPublishesItsCapacityWithoutInventingPressures() {
        var empty=PassiveNetwork.emptyVessel(1,64,25,5,model);
        var readings=TankOutlets.tank(model,empty,null);
        assertEquals(25,readings.capacity());assertNull(readings.topPressure());assertNull(readings.bottomPressure());assertEquals(0,readings.level(null));
    }

    @Test void twoConnectedVesselsReportOnlyTheirOwnAcceptedReleases() {
        var drumDevice = at(1, 0, 64, 0, Kind.RESERVOIR);
        var pipeDevice = at(2, 1, 64, 0, Kind.PIPE);
        var tankDevice = at(3, 2, 64, 0, Kind.RESERVOIR);
        var drum = PassiveNetwork.emptyVessel(1, 64, 5, 2, model);
        var tank = PassiveNetwork.emptyVessel(3, 64, 25, 5, true, model);
        var compiled = PhysicalFluidTopology.compile(List.of(drumDevice, pipeDevice, tankDevice), Map.of(1L, drum, 3L, tank));
        assertEquals(1, compiled.islands().size());
        var graph = compiled.islands().getFirst().graph();
        assertEquals(1, graph.pipes().size());

        int nitrogen = component("Nitrogen"), water = component("Water");
        double[] molesVented = new double[model.componentCount()];
        double[] molesSpilled = new double[model.componentCount()];
        molesVented[nitrogen] = -2 / model.molecularWeights()[nitrogen];
        molesSpilled[water] = -4 / model.molecularWeights()[water];
        var vent = new ConservativeTransport.BoundaryTransfer(3, molesVented, 0, SolidInventory.EMPTY, 0,
                ConservativeTransport.BoundaryTransfer.Kind.VENT);
        var spill = new ConservativeTransport.BoundaryTransfer(3, molesSpilled, 0, SolidInventory.EMPTY, 0,
                ConservativeTransport.BoundaryTransfer.Kind.SPILL);
        double[] rates = new double[graph.pipes().size()];
        var result = new PassiveIntervalSolver.Result(graph, 2, rates, 1, 0, 0, List.of(vent, spill), Map.of(),
                List.of(), rates, rates, List.of());
        String releases = IslandCoordinator.releaseLine(Optional.of(result), model);
        assertEquals("; venting 1.00 kg/s; spilling 2.00 kg/s", releases);

        String status = ViewBuilder.deviceSolveStatus("FULL" + releases + "; outside data range: at another device");
        var drumReading = TankOutlets.tank(model, graph, node(graph, 1), result);
        var tankReading = TankOutlets.tank(model, graph, node(graph, 3), result);
        assertEquals("FULL", ViewBuilder.withVesselReleases(status, drumReading));
        assertEquals("FULL / venting 1.00 kg/s; spilling 2.00 kg/s", ViewBuilder.withVesselReleases(status, tankReading));
    }

    @Test void localViewsRetainSharedSolverStatesWithoutForeignDetails() {
        assertEquals("HELD", ViewBuilder.deviceSolveStatus("HELD (phases): in reservoir 3"));
        assertEquals("WAITING", ViewBuilder.deviceSolveStatus("WAITING: an exchanger's other side changed"));
        assertEquals("STEADY", ViewBuilder.deviceSolveStatus("STEADY: replaying 8 kg/s since 5.0 s of play"));
        assertEquals("STEADY: no flow", ViewBuilder.deviceSolveStatus("STEADY: no flow since 5.0 s of play"));
        assertEquals(FluidPropertyReloadGuard.HOLD, ViewBuilder.deviceSolveStatus(FluidPropertyReloadGuard.HOLD));
    }

    @Test void theLeadingPhaseIsTheOneThatCarriedTheMostMass() {
        double[] w={.016,.028,.018};double[][] n=new double[3][3];
        n[2][1]=1;n[1][2]=10;// 0.028 kg of gas, 0.18 kg of water: an overflow at a top port
        assertEquals(1,TankOutlets.leading(new PipeTransfer.Stream(.208,n,new double[]{0,1.8e-4,.02}),w));
        n[1][2]=1;// 0.028 kg of gas, 0.018 kg of water
        assertEquals(2,TankOutlets.leading(new PipeTransfer.Stream(.046,n,new double[]{0,1.8e-5,.02}),w));
        assertEquals(FluidView.Outlet.NONE,TankOutlets.leading(new PipeTransfer.Stream(0,new double[3][3],new double[3]),w));
    }
    private static PipeTransfer.Stream out(PassiveNetwork graph,int tank,long pipe,Map<Long,PipeTransfer> transfers) {
        var p=graph.pipes().get(edge(graph,pipe));var t=transfers.get(pipe);return p.first()==tank?t.forward():t.reverse();
    }
    private static int edge(PassiveNetwork graph,long id){for(int i=0;i<graph.pipes().size();i++)if(graph.pipes().get(i).id()==id)return i;throw new AssertionError(id);}
}
