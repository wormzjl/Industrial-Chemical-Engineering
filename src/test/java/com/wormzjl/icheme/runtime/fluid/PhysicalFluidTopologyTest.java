package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;
import com.wormzjl.icheme.science.fluid.thermo.TestPhases;

class PhysicalFluidTopologyTest {
    private final FluidThermodynamics model=FluidTestSupport.networkModel();
    private PhysicalFluidTopology.Device device(long id,int x,int z,Kind kind,PhysicalFluidTopology.Direction facing) {
        return PhysicalFluidTopology.Device.builder(id,new PhysicalFluidTopology.Position("minecraft:overworld",x,0,z),com.wormzjl.icheme.fluid.support.FluidTestSupport.mechanical(kind),facing,new PipeResistance.Geometry(1,.05,.000045,0),
                kind==Kind.PUMP?new FlowControl.Pump(.00001,500000):kind==Kind.COMPRESSOR?new FlowControl.Compressor(.00001,3):kind==Kind.VALVE?new FlowControl.PressureValve(150000):new FlowControl.Passive()).build();
    }
    private PassiveNetwork.Reservoir reservoir(long id){return new PassiveNetwork.Reservoir(id,0,model.initialNitrogenCharge(1,298.15,101325,()->{}));}
    @Test void burnerReceiverAcceptsFuelInEitherRunOrderAndKeepsItsOwnValveWithoutAFeed(){
        long burnerId=2,pipeBlockId=3,sinkId=PhysicalFluidTopology.burnerSinkIdentity(burnerId);
        var position=new PhysicalFluidTopology.Position("minecraft:overworld",2,0,0);
        var bore=new PipeResistance.Geometry(1,.08,.000045,0);
        var valve=FlowControl.ControlValve.burner();
        var port=new PhysicalFluidTopology.Port(position,WEST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.VESSEL);
        var heat=new HeatUnit(HeatSides.Unit.FIRED_HEATER,HeatSides.Side.BURNER,20,10);
        var receiver=PhysicalFluidTopology.Device.builder(burnerId,position,Kind.RESERVOIR,NORTH,bore,valve).ports(List.of(port)).heat(heat).build();
        var stock=Map.of(burnerId,reservoir(burnerId),sinkId,nitrogenAt(sinkId,0,PassiveNetwork.NodeKind.VOID,Burners.PRESSURE));

        var disconnectedTopology=PhysicalFluidTopology.compile(List.of(receiver),stock);
        var disconnected=disconnectedTopology.islands().getFirst().graph();
        var burnerPipe=disconnected.pipes().getFirst();
        assertEquals(1,disconnected.pipes().size());
        assertEquals(valve,burnerPipe.control());
        assertEquals(bore.area(),burnerPipe.controlArea());
        assertEquals(burnerId,disconnected.reservoirs().get(burnerPipe.first()).id());
        assertEquals(sinkId,disconnected.reservoirs().get(burnerPipe.second()).id());
        assertFalse(burnerPipe.blocked(1));
        assertTrue(burnerPipe.blocked(-1));
        int isolatedReceiver=burnerPipe.first();
        assertTrue(TankOutlets.of(model,disconnected,isolatedReceiver,null,disconnectedTopology.tankFaces().getOrDefault(burnerId,Map.of())).isEmpty(),
                "the internal firebox valve has no outlet row");
        assertEquals(stock.get(burnerId).state().pressure(),TankOutlets.tank(model,disconnected,isolatedReceiver,null).topPressure());

        for(long supplyId:List.of(1L,4L)) {
            var supplied=new HashMap<>(stock);
            supplied.put(supplyId,nitrogenAt(supplyId,0,PassiveNetwork.NodeKind.GENERATOR,400_000));
            var compiled=PhysicalFluidTopology.compile(List.of(receiver,at(pipeBlockId,1,0,0,Kind.PIPE,NORTH),
                    at(supplyId,0,0,0,Kind.GENERATOR,NORTH)),supplied);
            var graph=compiled.islands().getFirst().graph();
            var inlet=pipeOf(compiled,graph,pipeBlockId);
            double charging=graph.reservoirs().get(inlet.first()).id()==supplyId?1:-1;
            assertInstanceOf(FlowControl.Passive.class,inlet.control());
            assertFalse(inlet.blocked(charging));
            assertTrue(inlet.blocked(-charging));
            assertTrue(graph.pipes().stream().anyMatch(p->p.id()==burnerPipe.id()&&p.control().equals(valve)));
            int receiverNode=charging>0?inlet.second():inlet.first();
            var outlets=TankOutlets.of(model,graph,receiverNode,null,compiled.tankFaces().get(burnerId));
            assertEquals(1,outlets.size(),"only the physical fuel nozzle has an outlet row");
            assertEquals(inlet.id(),outlets.getFirst().pipeId());
            assertEquals(WEST,outlets.getFirst().face());
            assertThrows(IllegalStateException.class,()->TankOutlets.of(model,graph,receiverNode,null,Map.of()),
                    "a missing face on the connected fuel nozzle is refused");
        }

        var held=PhysicalFluidTopology.compile(List.of(receiver.withHeld(true)),stock).islands().getFirst().graph().pipes().getFirst();
        assertEquals(burnerPipe.id(),held.id());
        assertTrue(held.blocked(1));
        assertTrue(held.blocked(-1));
    }
    @Test void valveCharacteristicKeepsTheRegisteredBoreAcrossNarrowerRuns(){
        var valve=device(3,2,0,Kind.VALVE,EAST);
        valve=PhysicalFluidTopology.Device.builder(valve.id(),valve.position(),valve.kind(),valve.facing(),new PipeResistance.Geometry(1,.08,.000045,0),valve.control()).build();
        var compiled=PhysicalFluidTopology.compile(List.of(device(1,0,0,Kind.RESERVOIR,EAST),device(2,1,0,Kind.PIPE,EAST),valve,device(4,3,0,Kind.PIPE,EAST),device(5,4,0,Kind.RESERVOIR,EAST)),Map.of(1L,reservoir(1),5L,reservoir(5)));
        var pipe=compiled.islands().getFirst().graph().pipes().stream().filter(p->p.control() instanceof FlowControl.Valve).findFirst().orElseThrow();
        assertEquals(Math.PI*.08*.08/4,pipe.controlArea());assertTrue(pipe.controlArea()>pipe.minimumArea());
        assertEquals(pipe.controlArea(),pipe.withPorts(pipe.firstPort(),pipe.secondPort()).withBlockedDirections(0).withObservationPoints(List.of()).controlArea());
    }
    @Test void tenPhysicalPipeBlocksCompileToOneTenMetreRunWithEveryDebugMapping() {
        var devices=new ArrayList<PhysicalFluidTopology.Device>();devices.add(device(1,0,0,Kind.RESERVOIR,PhysicalFluidTopology.Direction.EAST));
        for(int x=1;x<=10;x++)devices.add(device(x+1,x,0,Kind.PIPE,PhysicalFluidTopology.Direction.EAST));devices.add(device(12,11,0,Kind.RESERVOIR,PhysicalFluidTopology.Direction.EAST));
        var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,reservoir(1),12L,reservoir(12)));
        assertEquals(1,compiled.islands().size());var graph=compiled.islands().getFirst().graph();assertEquals(2,graph.reservoirs().size());assertEquals(1,graph.pipes().size());
        var pipe=graph.pipes().getFirst();assertEquals(10,pipe.sections().stream().mapToDouble(PipeResistance.Geometry::length).sum());assertEquals(10,compiled.pipeViews().size());
        for(var views:compiled.pipeViews().values()){assertEquals(1,views.size());assertEquals(pipe.id(),views.getFirst().pipeId());}
        assertEquals(PipeResistance.evaluate(new PipeResistance.Geometry(10,.05,.000045,0),.1,1000,.001).pressureDrop(),pipe.loss(.1,1000,.001).pressureDrop(),1e-12);
    }
    @Test void observationalTapsSelectTheCorrectHalfBetweenOpposingActuators(){
        var devices=List.of(device(1,0,0,Kind.RESERVOIR,EAST),device(2,1,0,Kind.PIPE,EAST),device(3,2,0,Kind.COMPRESSOR,EAST),device(4,3,0,Kind.PIPE,EAST),device(5,4,0,Kind.PIPE,EAST),device(6,5,0,Kind.PIPE,EAST),device(7,6,0,Kind.COMPRESSOR,WEST),device(8,7,0,Kind.PIPE,EAST),device(9,8,0,Kind.RESERVOIR,EAST),device(10,0,-1,Kind.PIPE,NORTH),device(11,20,0,Kind.PIPE,EAST));
        var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,reservoir(1),9L,reservoir(9)));var graph=compiled.islands().getFirst().graph();
        for(long id:List.of(4L,5L,6L)){var views=compiled.pipeViews().get(id);assertEquals(2,views.size());var eligible=views.stream().filter(v->Double.isFinite(v.tap())).toList();assertEquals(id==5?2:1,eligible.size());for(var view:eligible){assertTrue(view.tap()>=0&&view.tap()<=1);var pipe=graph.pipes().stream().filter(p->p.id()==view.pipeId()).findFirst().orElseThrow();if(id!=5)assertEquals(id==4?3:7,graph.reservoirs().get(pipe.first()).id());}}
        assertFalse(compiled.pipeViews().containsKey(10L));assertFalse(compiled.pipeViews().containsKey(11L));
    }
    @Test void pipeViewsDescribeGraphForwardDirectionOnEveryWorldAxisIndependentOfIdentityOrder(){
        for(var direction:PhysicalFluidTopology.Direction.values())for(boolean reversed:new boolean[]{false,true}){
            long source=reversed?2:1,sink=reversed?1:2;
            var devices=List.of(at(source,0,0,0,Kind.GENERATOR,NORTH),at(100,direction.x,direction.y,direction.z,Kind.PIPE,NORTH),
                    at(sink,2*direction.x,2*direction.y,2*direction.z,Kind.VOID,NORTH));
            var compiled=PhysicalFluidTopology.compile(devices,Map.of(source,nitrogenAt(source,0,PassiveNetwork.NodeKind.GENERATOR,150000),
                    sink,nitrogenAt(sink,2*direction.y,PassiveNetwork.NodeKind.VOID,101325)));
            var mapping=compiled.pipeViews().get(100L).getFirst();
            assertEquals(reversed?PhysicalFluidTopology.opposite(direction):direction,mapping.flowDirection(),direction+" reversed="+reversed);
            assertEquals(1,compiled.pipeViews().get(100L).size());
            var contacts = compiled.islands().getFirst().boundaryContacts();
            assertEquals(Map.of(
                    new PhysicalFluidTopology.BoundaryEnd(source, mapping.pipeId()),
                    new PhysicalFluidTopology.Contact(devices.getFirst().position(), direction),
                    new PhysicalFluidTopology.BoundaryEnd(sink, mapping.pipeId()),
                    new PhysicalFluidTopology.Contact(devices.getLast().position(), PhysicalFluidTopology.opposite(direction))),
                    contacts, "each end of the same pipe keeps its own outward contact");
        }
        assertNull(new PhysicalFluidTopology.View(0,9,true).flowDirection(),"synthetic views do not invent world geometry");
    }
    @Test void endDrivenRunsSwapTheirLocalFlowDirectionWithTheGraph(){
        var devices=List.of(at(1,0,0,0,Kind.RESERVOIR,NORTH),at(3,1,0,0,Kind.PIPE,NORTH),
                at(5,2,0,0,Kind.COMPRESSOR,WEST),at(4,3,0,0,Kind.PIPE,NORTH),at(2,4,0,0,Kind.RESERVOIR,NORTH));
        var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,reservoir(1),2L,reservoir(2)));
        var mapping=compiled.pipeViews().get(3L).getFirst();
        assertFalse(mapping.forward(),"the compressor discharge reverses the reduction's traversal");
        assertEquals(WEST,mapping.flowDirection());
        var graph=compiled.islands().getFirst().graph();var pipe=pipeOf(compiled,graph,3);
        assertEquals(5,graph.reservoirs().get(pipe.first()).id());assertEquals(1,graph.reservoirs().get(pipe.second()).id());
    }
    @Test void localFlowDirectionFollowsTheSectionRatherThanTheEndpointsOfABentRun(){
        var devices=List.of(at(1,0,0,0,Kind.GENERATOR,NORTH),at(100,1,0,0,Kind.PIPE,NORTH),at(101,2,0,0,Kind.PIPE,NORTH),
                at(102,2,0,1,Kind.PIPE,NORTH),at(103,2,0,2,Kind.PIPE,NORTH),at(2,2,0,3,Kind.VOID,NORTH));
        var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,nitrogenAt(1,0,PassiveNetwork.NodeKind.GENERATOR,150000),
                2L,nitrogenAt(2,0,PassiveNetwork.NodeKind.VOID,101325)));
        assertEquals(1,compiled.islands().getFirst().graph().pipes().size());
        assertEquals(EAST,compiled.pipeViews().get(100L).getFirst().flowDirection());
        assertEquals(SOUTH,compiled.pipeViews().get(102L).getFirst().flowDirection());
        assertEquals(SOUTH,compiled.pipeViews().get(103L).getFirst().flowDirection());
        assertNull(compiled.pipeViews().get(101L).getFirst().flowDirection(),"the corner has no single local tangent and cannot carry a sight glass");
        assertEquals(1,compiled.pipeViews().get(101L).size(),"direction metadata does not duplicate inspection mappings");
    }
    @Test void aConstructedMoversDischargeUsesItsNozzleContactInsteadOfItsRemoteSuctionDatum(){
        var suction=new PhysicalFluidTopology.Position("minecraft:overworld",10,0,10);
        var discharge=new PhysicalFluidTopology.Position("minecraft:overworld",0,2,0);
        var ports=List.of(new PhysicalFluidTopology.Port(suction,WEST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.SUCTION),
                new PhysicalFluidTopology.Port(discharge,EAST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.DISCHARGE));
        var mover=PhysicalFluidTopology.Device.builder(10,suction,Kind.COMPRESSOR,NORTH,new PipeResistance.Geometry(1,.05,.000045,0),new FlowControl.Compressor(.05,3)).ports(ports).build();
        var devices=List.of(at(1,8,0,10,Kind.GENERATOR,NORTH),at(20,9,0,10,Kind.PIPE,NORTH),mover,
                at(30,1,2,0,Kind.PIPE,NORTH),at(2,2,2,0,Kind.VOID,NORTH));
        var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,nitrogenAt(1,0,PassiveNetwork.NodeKind.GENERATOR,150000),
                2L,nitrogenAt(2,2,PassiveNetwork.NodeKind.VOID,101325)));
        assertEquals(EAST,compiled.pipeViews().get(30L).getFirst().flowDirection(),"discharge is locally east despite its westward and lower binding datum");
    }
    /** The mover between two nitrogen tanks is a compressor (decision D2; a liquid-only pump refuses the gas, D1), an actuator
     * that connects along its facing axis like the pump (plan 3.7); test name kept. */
    @Test void pumpControlUsesItsOutletDirectionAndItsSuctionJunctionInEitherOrientation() {
        for(var facing:List.of(PhysicalFluidTopology.Direction.EAST,PhysicalFluidTopology.Direction.WEST)) {
            var devices=List.of(device(1,0,0,Kind.RESERVOIR,facing),device(2,1,0,Kind.PIPE,facing),device(3,2,0,Kind.COMPRESSOR,facing),device(4,3,0,Kind.PIPE,facing),device(5,4,0,Kind.RESERVOIR,facing));
            var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,reservoir(1),5L,reservoir(5)));assertTrue(compiled.islands().getFirst().error().isEmpty());
            var graph=compiled.islands().getFirst().graph();var pump=graph.pipes().stream().filter(p->p.control() instanceof FlowControl.Compressor).findFirst().orElseThrow();
            assertEquals(3,graph.reservoirs().get(pump.first()).id());assertEquals(facing==PhysicalFluidTopology.Direction.EAST?5:1,graph.reservoirs().get(pump.second()).id());
            var result=new PassiveIntervalSolver(model).solve(graph,.05,PassiveIntervalSolver.Settings.defaults(),()->{});
            assertTrue(result.averageMassFlows()[graph.pipes().indexOf(pump)]>0);
        }
    }
    @Test void dimensionsDeadLegsAndUnsupportedPumpPortsCannotCreateHiddenConnections() {
        var facing=PhysicalFluidTopology.Direction.EAST;
        var devices=List.of(device(1,0,0,Kind.RESERVOIR,facing),device(2,1,0,Kind.PIPE,facing),device(3,2,0,Kind.PUMP,facing),device(4,2,1,Kind.PIPE,facing));
        var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,reservoir(1)));
        assertTrue(compiled.diagnostics().get(3L).contains("ERROR"));assertTrue(compiled.diagnostics().containsKey(4L));
        var unanchored=PhysicalFluidTopology.compile(List.of(device(9,0,0,Kind.PIPE,facing),device(10,1,0,Kind.PIPE,facing)),Map.of());assertTrue(unanchored.islands().isEmpty());
        var a=device(20,0,0,Kind.RESERVOIR,facing);var b=PhysicalFluidTopology.Device.builder(21,new PhysicalFluidTopology.Position("minecraft:the_nether",1,0,0),Kind.RESERVOIR,facing,a.geometry(),new FlowControl.Passive()).build();
        var separate=PhysicalFluidTopology.compile(List.of(a,b),Map.of(20L,reservoir(20),21L,reservoir(21)));assertEquals(2,separate.islands().size());
    }
    @Test void zeroStoragePumpBypassDisablesThePumpButStillAllowsPassiveEqualization() {
        var facing=PhysicalFluidTopology.Direction.EAST;
        var devices=List.of(device(1,0,0,Kind.RESERVOIR,facing),device(2,1,0,Kind.PIPE,facing),device(3,2,0,Kind.PUMP,facing),device(4,3,0,Kind.PIPE,facing),device(5,4,0,Kind.RESERVOIR,facing),
                device(6,1,1,Kind.PIPE,facing),device(7,2,1,Kind.PIPE,facing),device(8,3,1,Kind.PIPE,facing));
        var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,new PassiveNetwork.Reservoir(1,0,model.initialNitrogenCharge(1,298.15,150000,()->{})),5L,new PassiveNetwork.Reservoir(5,0,model.initialNitrogenCharge(1,298.15,149000,()->{}))));
        assertTrue(compiled.diagnostics().get(3L).contains("ERROR"));var graph=compiled.islands().getFirst().graph();
        var pump=graph.pipes().stream().filter(p->p.control() instanceof FlowControl.Pump).findFirst().orElseThrow();
        assertEquals(0,((FlowControl.Pump)pump.control()).targetVolumeFlow());
        var result=new PassiveIntervalSolver(model).solve(graph,.05,PassiveIntervalSolver.Settings.defaults(),()->{});
        assertEquals(0,result.averageMassFlows()[graph.pipes().indexOf(pump)],1e-12);
        assertTrue(Arrays.stream(result.averageMassFlows()).anyMatch(q->Math.abs(q)>1e-6));
    }
    /** Plan 3.7: a compressor is an actuator like the pump. It connects only along its facing axis (a pipe at its side
     * stays unconnected), and a zero-storage bypass around it disables it by a zero target while passive equalisation runs. */
    @Test void aCompressorConnectsAlongItsAxisOnlyAndAZeroStorageBypassDisablesIt() {
        var facing=PhysicalFluidTopology.Direction.EAST;
        var side=PhysicalFluidTopology.compile(List.of(device(1,0,0,Kind.RESERVOIR,facing),device(2,1,0,Kind.PIPE,facing),device(3,2,0,Kind.COMPRESSOR,facing),device(4,2,1,Kind.PIPE,facing)),Map.of(1L,reservoir(1)));
        assertTrue(side.diagnostics().get(3L).contains("ERROR"),"one port only: "+side.diagnostics());assertTrue(side.diagnostics().containsKey(4L),"the side pipe is not connected");
        var devices=List.of(device(1,0,0,Kind.RESERVOIR,facing),device(2,1,0,Kind.PIPE,facing),device(3,2,0,Kind.COMPRESSOR,facing),device(4,3,0,Kind.PIPE,facing),device(5,4,0,Kind.RESERVOIR,facing),
                device(6,1,1,Kind.PIPE,facing),device(7,2,1,Kind.PIPE,facing),device(8,3,1,Kind.PIPE,facing));
        var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,new PassiveNetwork.Reservoir(1,0,model.initialNitrogenCharge(1,298.15,150000,()->{})),5L,new PassiveNetwork.Reservoir(5,0,model.initialNitrogenCharge(1,298.15,149000,()->{}))));
        assertTrue(compiled.diagnostics().get(3L).contains("ERROR"));var graph=compiled.islands().getFirst().graph();
        var compressor=graph.pipes().stream().filter(p->p.control() instanceof FlowControl.Compressor).findFirst().orElseThrow();
        assertEquals(0,((FlowControl.Compressor)compressor.control()).targetVolumeFlow());assertEquals(3,((FlowControl.Compressor)compressor.control()).maximumPressureRatio());
        var result=new PassiveIntervalSolver(model).solve(graph,.05,PassiveIntervalSolver.Settings.defaults(),()->{});
        assertEquals(0,result.averageMassFlows()[graph.pipes().indexOf(compressor)],1e-12);
        assertTrue(Arrays.stream(result.averageMassFlows()).anyMatch(q->Math.abs(q)>1e-6));
        assertThrows(IllegalArgumentException.class,()->PhysicalFluidTopology.Device.builder(9,new PhysicalFluidTopology.Position("minecraft:overworld",9,0,0),Kind.COMPRESSOR,facing,
                new PipeResistance.Geometry(1,.05,.000045,0),new FlowControl.Pump(.01,500000)).build(),"a compressor without ports is an in-line mover, a pipe");
    }

    // ---------------- faces to ports (phase-ports WP5, plan 4.1, default A1) ----------------

    private static final PhysicalFluidTopology.Direction N=PhysicalFluidTopology.Direction.NORTH;
    private PhysicalFluidTopology.Device at(long id,int x,int y,int z,Kind kind,PhysicalFluidTopology.Direction facing) {
        return PhysicalFluidTopology.Device.builder(id,new PhysicalFluidTopology.Position("minecraft:overworld",x,y,z),com.wormzjl.icheme.fluid.support.FluidTestSupport.mechanical(kind),facing,new PipeResistance.Geometry(1,.05,.000045,0),
                kind==Kind.PUMP?new FlowControl.Pump(.001,500000):kind==Kind.COMPRESSOR?new FlowControl.Compressor(.00001,3):new FlowControl.Passive()).build();
    }
    private PassiveNetwork.Reservoir nitrogenAt(long id,int y,PassiveNetwork.NodeKind kind,double pressure){return new PassiveNetwork.Reservoir(id,y,model.initialNitrogenCharge(1,298.15,pressure,()->{}),kind);}
    private int component(String name){int i=model.components().indexOf(name);assertTrue(i>=0,name);return i;}
    /** A 1 m3 vessel at 298.15 K and {@code pressure} holding {@code waterVolume} m3 of water under nitrogen (LevelHeadTest's). */
    private FluidThermodynamics.State waterUnderNitrogen(double waterVolume,double pressure) {
        double t=298.15;double[] mw=model.molecularWeights();double[] n=new double[mw.length];int water=component("Water");
        n[water]=waterVolume*997/mw[water];n[component("Nitrogen")]=pressure*(1-waterVolume)/(FluidThermodynamics.R*t);
        var unit=model.flashTP(t,pressure,n,()->{});for(int c=0;c<n.length;c++)n[c]/=unit.volume();
        return model.flashTP(t,pressure,n,()->{});
    }
    private static int node(PassiveNetwork graph,long id){for(int i=0;i<graph.reservoirs().size();i++)if(graph.reservoirs().get(i).id()==id)return i;throw new AssertionError("no node "+id);}
    /** The compiled connection a pipe block belongs to. */
    private static PassiveNetwork.Pipe pipeOf(PhysicalFluidTopology.Compiled compiled,PassiveNetwork graph,long pipeBlock) {
        long id=compiled.pipeViews().get(pipeBlock).getFirst().pipeId();return graph.pipes().stream().filter(p->p.id()==id).findFirst().orElseThrow();
    }
    private static PassiveNetwork.Pipe between(PassiveNetwork graph,int a,int b) {
        return graph.pipes().stream().filter(p->p.first()==a&&p.second()==b||p.first()==b&&p.second()==a).findFirst().orElseThrow(()->new AssertionError("no connection "+a+"-"+b));
    }
    private static double gravityHead(FluidThermodynamics model,PassiveNetwork.Reservoir tank) {
        return PassiveStepSolver.GRAVITY*model.liquidMass(tank.state())*PassiveStepSolver.LEVEL_HEAD_HEIGHT/tank.inventory().volume();
    }

    /**
     * Every face of a tank: a pipe leaving by the UP face is the tank's top outlet (VAPOR), by the DOWN face its bottom
     * outlet (LIQUID), by a horizontal face a side outlet (BULK); the far ends (a generator above, voids elsewhere) stay
     * BULK whichever face they are reached by. The island solves with those ports.
     */
    @Test void everyFaceOfATankCompilesToItsPortAndOnlyTheTankEndCarriesOne() {
        var devices=new ArrayList<PhysicalFluidTopology.Device>();devices.add(at(1,0,0,0,Kind.RESERVOIR,N));
        var boundaries=new HashMap<Long,PassiveNetwork.Reservoir>();boundaries.put(1L,nitrogenAt(1,0,PassiveNetwork.NodeKind.RESERVOIR,101325));
        var expected=new LinkedHashMap<Long,PassiveNetwork.PhasePort>();var far=new HashMap<Long,Long>();var faceOf=new HashMap<Long,PhysicalFluidTopology.Direction>();long id=2;
        for(var face:PhysicalFluidTopology.Direction.values()) {
            devices.add(at(id,face.x,face.y,face.z,Kind.PIPE,N));long block=id++;
            var kind=face==PhysicalFluidTopology.Direction.UP?Kind.GENERATOR:Kind.VOID;
            devices.add(at(id,2*face.x,2*face.y,2*face.z,kind,N));
            boundaries.put(id,nitrogenAt(id,2*face.y,kind==Kind.GENERATOR?PassiveNetwork.NodeKind.GENERATOR:PassiveNetwork.NodeKind.VOID,101325));far.put(block,id++);
            faceOf.put(block,face);
            expected.put(block,face==PhysicalFluidTopology.Direction.UP?PassiveNetwork.PhasePort.VAPOR:face==PhysicalFluidTopology.Direction.DOWN?PassiveNetwork.PhasePort.LIQUID:PassiveNetwork.PhasePort.BULK);
        }
        var compiled=PhysicalFluidTopology.compile(devices,boundaries);
        assertEquals(1,compiled.islands().size(),compiled.diagnostics().toString());var graph=compiled.islands().getFirst().graph();
        assertEquals(6,graph.pipes().size());int tank=node(graph,1);
        expected.forEach((block,port)->{
            var pipe=pipeOf(compiled,graph,block);
            assertEquals(port,pipe.portAt(tank),"pipe block "+block);
            assertEquals(PassiveNetwork.PhasePort.BULK,pipe.portAt(node(graph,far.get(block))),"the far boundary of pipe block "+block);
        });
        assertEquals(1,graph.pipes().stream().filter(p->p.portAt(tank)==PassiveNetwork.PhasePort.VAPOR).count());
        assertEquals(1,graph.pipes().stream().filter(p->p.portAt(tank)==PassiveNetwork.PhasePort.LIQUID).count());
        // The compile records each connection's face (GUI fix F4): the tank page names the four side rows apart.
        var faces=compiled.tankFaces().get(1L);assertEquals(6,faces.size());
        faceOf.forEach((block,face)->assertEquals(face,faces.get(pipeOf(compiled,graph,block).id()),"pipe block "+block));
        var lines=TankOutlets.of(model,graph,tank,null,faces);
        assertEquals(EnumSet.allOf(PhysicalFluidTopology.Direction.class),lines.stream().map(FluidView.Outlet::face).collect(java.util.stream.Collectors.toCollection(()->EnumSet.noneOf(PhysicalFluidTopology.Direction.class))));
        assertEquals(4,lines.stream().filter(o->o.port()==PassiveNetwork.PhasePort.BULK).map(FluidView.Outlet::face).distinct().count(),"four side rows, four faces");
        assertEquals(List.of(),compiled.tankFaces().keySet().stream().filter(k->k!=1L).toList(),"only the tank has faces");
        assertThrows(IllegalStateException.class,()->TankOutlets.of(model,graph,tank,null,Map.of()),"a connection without its compiled face is refused");
        var result=new PassiveIntervalSolver(model).solve(graph,.05,PassiveIntervalSolver.Settings.defaults(),()->{});
        assertEquals(.05,result.advancedSeconds(),0);
    }
    /** Two tanks stacked with a pipe between them: the upper tank's bottom outlet (LIQUID) feeds the lower tank's top (VAPOR). */
    @Test void aStackOfTwoTanksJoinsTheUpperTanksBottomToTheLowerTanksTop() {
        for(boolean upperFirst:new boolean[]{true,false}) {
            long upper=upperFirst?1:3,lower=upperFirst?3:1;
            var devices=List.of(at(upper,0,2,0,Kind.RESERVOIR,N),at(2,0,1,0,Kind.PIPE,N),at(lower,0,0,0,Kind.RESERVOIR,N));
            var compiled=PhysicalFluidTopology.compile(devices,Map.of(upper,nitrogenAt(upper,2,PassiveNetwork.NodeKind.RESERVOIR,101325),lower,nitrogenAt(lower,0,PassiveNetwork.NodeKind.RESERVOIR,101325)));
            var graph=compiled.islands().getFirst().graph();var pipe=pipeOf(compiled,graph,2);
            assertEquals(PassiveNetwork.PhasePort.LIQUID,pipe.portAt(node(graph,upper)),"the upper tank's end leaves by its DOWN face");
            assertEquals(PassiveNetwork.PhasePort.VAPOR,pipe.portAt(node(graph,lower)),"the lower tank's end leaves by its UP face");
        }
        // Two tanks directly on top of each other do not connect (boundaries never join directly), so no port is compiled.
        var touching=PhysicalFluidTopology.compile(List.of(at(1,0,1,0,Kind.RESERVOIR,N),at(2,0,0,0,Kind.RESERVOIR,N)),
                Map.of(1L,nitrogenAt(1,1,PassiveNetwork.NodeKind.RESERVOIR,101325),2L,nitrogenAt(2,0,PassiveNetwork.NodeKind.RESERVOIR,101325)));
        assertTrue(touching.islands().stream().allMatch(i->i.graph().pipes().isEmpty()));
    }
    /**
     * A pump one pipe block below a tank's DOWN face (only pipes connect, decision D20; the pump stood on the face itself until
     * 2026-09-28), in-line and on its side beside an elbow below that pipe (batch 2026-10-28-old-mover-removal). Facing away
     * it draws from the tank's bottom: the passive suction run has the tank's LIQUID port. Facing back it pumps into the
     * tank's bottom: the compiled pump connection runs from the pump's junction to
     * the tank, and the port follows the tank's end through the {@code fromEnd ? b : a} swap, in either identity order
     * (which decides whether the run is stated from the tank or from the pump).
     */
    @Test void aPumpOnATanksBottomFaceTakesTheBottomPortInEitherOrientationAndIdentityOrder() {
        for(boolean tankFirst:new boolean[]{true,false}) {
            long tank=tankFirst?1:2,pump=tankFirst?2:1;
            // Suction from the bottom: tank at y=2, a pipe block (only pipes connect, decision D20), an elbow, the pump beside it facing away, a pipe and a void.
            var drawing=PhysicalFluidTopology.compile(List.of(at(tank,0,2,0,Kind.RESERVOIR,N),at(5,0,1,0,Kind.PIPE,N),at(6,0,0,0,Kind.PIPE,N),at(pump,1,0,0,Kind.PUMP,PhysicalFluidTopology.Direction.EAST),at(3,2,0,0,Kind.PIPE,N),at(4,3,0,0,Kind.VOID,N)),
                    Map.of(tank,nitrogenAt(tank,2,PassiveNetwork.NodeKind.RESERVOIR,101325),4L,nitrogenAt(4,0,PassiveNetwork.NodeKind.VOID,101325)));
            assertTrue(drawing.islands().getFirst().error().isEmpty(),drawing.diagnostics().toString());
            var graph=drawing.islands().getFirst().graph();int t=node(graph,tank),u=node(graph,pump);
            var suction=between(graph,t,u);assertInstanceOf(FlowControl.Passive.class,suction.control());
            assertEquals(PassiveNetwork.PhasePort.LIQUID,suction.portAt(t));assertEquals(PassiveNetwork.PhasePort.BULK,suction.portAt(u));
            var moving=graph.pipes().stream().filter(p->p.control() instanceof FlowControl.Pump).findFirst().orElseThrow();
            assertEquals(u,moving.first());assertTrue(moving.bulk(),"the pump's own connection joins its junction and the void");
            // Discharge into the bottom: a generator and a pipe beyond the pump, the pump facing back into the tank.
            var filling=PhysicalFluidTopology.compile(List.of(at(tank,0,2,0,Kind.RESERVOIR,N),at(5,0,1,0,Kind.PIPE,N),at(6,0,0,0,Kind.PIPE,N),at(pump,1,0,0,Kind.PUMP,PhysicalFluidTopology.Direction.WEST),at(3,2,0,0,Kind.PIPE,N),at(4,3,0,0,Kind.GENERATOR,N)),
                    Map.of(tank,nitrogenAt(tank,2,PassiveNetwork.NodeKind.RESERVOIR,101325),4L,nitrogenAt(4,0,PassiveNetwork.NodeKind.GENERATOR,101325)));
            assertTrue(filling.islands().getFirst().error().isEmpty(),filling.diagnostics().toString());
            graph=filling.islands().getFirst().graph();t=node(graph,tank);u=node(graph,pump);
            var discharge=between(graph,t,u);assertInstanceOf(FlowControl.Pump.class,discharge.control());
            assertEquals(u,discharge.first(),"a mover's connection is stated from its junction");assertEquals(t,discharge.second());
            assertEquals(PassiveNetwork.PhasePort.BULK,discharge.firstPort());assertEquals(PassiveNetwork.PhasePort.LIQUID,discharge.secondPort(),"tank first="+tankFirst);
        }
    }
    /**
     * An inline filter one pipe block above a tank's UP face (decision D20; it stood on the face until 2026-09-28), in both
     * filter orientations:
     * facing UP the tank is on the filter's negative side; facing DOWN it is on the positive side, whose connection is
     * rebuilt onto the filter's positive junction and keeps its ports.
     */
    @Test void aFilterOnATanksTopFaceKeepsTheTopPortInBothOrientations() {
        for(var facing:List.of(PhysicalFluidTopology.Direction.UP,PhysicalFluidTopology.Direction.DOWN)) {
            var devices=List.of(at(1,0,0,0,Kind.RESERVOIR,N),at(5,0,1,0,Kind.PIPE,N),at(2,0,2,0,Kind.FILTER,facing),at(3,0,3,0,Kind.PIPE,N),at(4,0,4,0,Kind.VOID,N));
            var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,nitrogenAt(1,0,PassiveNetwork.NodeKind.RESERVOIR,120000),4L,nitrogenAt(4,4,PassiveNetwork.NodeKind.VOID,101325)),
                    Map.of(2L,InlineFilter.empty()),model.initialNitrogenCharge(1,298.15,101325,()->{}));
            var graph=compiled.islands().getFirst().graph();int tank=node(graph,1);
            var atTank=graph.pipes().stream().filter(p->p.first()==tank||p.second()==tank).toList();
            assertEquals(1,atTank.size());assertEquals(PassiveNetwork.PhasePort.VAPOR,atTank.getFirst().portAt(tank),"filter facing "+facing);
            assertEquals(1,graph.pipes().stream().filter(p->!p.bulk()).count(),"only the tank's end carries a port");
            var filter=graph.pipes().stream().filter(p->p.filter()!=null).findFirst().orElseThrow();assertTrue(filter.bulk());
            var result=new PassiveIntervalSolver(model).solve(graph,1,PassiveIntervalSolver.Settings.defaults(),()->{});
            assertTrue(result.averageMassFlows()[graph.pipes().indexOf(atTank.getFirst())]!=0,"the tank vents through its top and the filter");
        }
    }
    /**
     * Two tanks stacked on a pipe block, the upper one holding 0.3 m3 of water under nitrogen, both at 1 atm. The upper
     * tank's bottom outlet draws water and nothing else into the lower tank's top; as the lower tank's gas is compressed
     * its top outlet draws gas back up into the upper tank's bottom (inflow is not distinguished, decision D3), so the
     * water passes down and the gas up until the lower tank holds all of it, and the two headspaces stand one gas column
     * apart. Every component is conserved. The tank lines read the first interval: the upper tank's bottom outlet
     * "drawing water", the lower tank's top "receiving".
     */
    @Test void aCompiledStackPassesTheUpperTanksWaterDownAndItsGasUp() {
        var start=new PassiveNetwork.Reservoir(1,2,waterUnderNitrogen(.3,101325));
        var devices=List.of(at(1,0,2,0,Kind.RESERVOIR,N),at(2,0,1,0,Kind.PIPE,N),at(3,0,0,0,Kind.RESERVOIR,N));
        var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,start,3L,nitrogenAt(3,0,PassiveNetwork.NodeKind.RESERVOIR,101325)));
        var graph=compiled.islands().getFirst().graph();int upper=node(graph,1),lower=node(graph,3);var line=between(graph,upper,lower);int edge=graph.pipes().indexOf(line);
        double[] before=totals(graph);
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result first=null;
        for(int slice=0;slice<40;slice++) {
            var result=solver.solve(graph,5,PassiveIntervalSolver.Settings.defaults(),()->{});graph=result.graph();if(first==null)first=result;
        }
        double moved=(line.first()==upper?1:-1)*first.averageMassFlows()[edge];
        var out=first.pipeTransfers().stream().filter(t->t.pipeId()==line.id()).findFirst().orElseThrow();var drawn=line.first()==upper?out.forward():out.reverse();
        assertTrue(moved>0,"the water runs down: "+moved);
        assertEquals(0,Arrays.stream(drawn.phaseMoles()[2]).sum(),0,"a bottom outlet over water draws no gas");
        assertEquals(0,Arrays.stream(drawn.phaseMoles()[0]).sum(),0,"nor hydrocarbon liquid");
        var upperLines=TankOutlets.of(model,first.graph(),upper,first,compiled.tankFaces().get(1L));var lowerLines=TankOutlets.of(model,first.graph(),lower,first,compiled.tankFaces().get(3L));
        assertEquals(1,upperLines.size());assertEquals(PassiveNetwork.PhasePort.LIQUID,upperLines.getFirst().port());assertEquals(1,upperLines.getFirst().drawn(),"drawing water");
        assertEquals(moved,upperLines.getFirst().massFlow(),1e-9*Math.abs(moved));assertTrue(upperLines.getFirst().head()>0);
        assertEquals(PassiveNetwork.PhasePort.VAPOR,lowerLines.getFirst().port());assertEquals(-moved,lowerLines.getFirst().massFlow(),1e-9*Math.abs(moved),"the lower top receives");
        assertEquals(FluidView.Outlet.NONE,lowerLines.getFirst().drawn());
        double[] after=totals(graph);for(int c=0;c<before.length;c++)assertEquals(before[c],after[c],1e-10*Math.max(1,before[c]),"component "+c);
        var a=graph.reservoirs().get(upper);var b=graph.reservoirs().get(lower);
        System.out.println("STACK_PASS upperP="+a.state().pressure()+" lowerP="+b.state().pressure()+" upperLiquidKg="+model.liquidMass(a.state())+" lowerLiquidKg="+model.liquidMass(b.state()));
        assertTrue(model.liquidMass(a.state())<1e-6*model.liquidMass(start.state()),"the upper tank has passed down its water");
        assertTrue(b.state().pressure()>a.state().pressure()&&b.state().pressure()-a.state().pressure()<100,"the headspaces rest one gas column apart");
    }
    /**
     * {@code LEVEL_HEAD_REVIEW.md} fixture 6, face to port plus the level head on a compiled stack: a tank holding 0.3 m3
     * of water under nitrogen at 1 atm stands on a pipe block over a void held half the tank's level head above what the
     * two-metre water column alone would lift the tank's headspace to. Only the head (decision D9, at the tank's bottom port,
     * which its DOWN face compiles to) can drive the water down, and it does: the bottom outlet draws water only, and the
     * line comes to rest, still holding water, where the bottom-port pressure plus the column stands at the void's
     * pressure (within the reopen band of a closed one-way run).
     */
    @Test void aTankOverAVoidDrainsOnItsLevelHeadAloneAndRests() {
        var water=waterUnderNitrogen(.3,101325);var start=new PassiveNetwork.Reservoir(1,2,water);
        double rho=TestPhases.waterLiquid(water)*model.molecularWeights()[component("Water")]/TestPhases.waterVolume(water);
        double head=gravityHead(model,start),column=rho*PassiveStepSolver.GRAVITY*2,voidPressure=water.pressure()+column+head/2;
        var devices=List.of(at(1,0,2,0,Kind.RESERVOIR,N),at(2,0,1,0,Kind.PIPE,N),at(3,0,0,0,Kind.VOID,N));
        var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,start,3L,nitrogenAt(3,0,PassiveNetwork.NodeKind.VOID,voidPressure)));
        var graph=compiled.islands().getFirst().graph();int tank=node(graph,1);var line=graph.pipes().getFirst();int edge=0;
        assertEquals(PassiveNetwork.PhasePort.LIQUID,line.portAt(tank));
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result first=null,last=null;double drained=0;
        for(int slice=0;slice<40;slice++) {
            last=solver.solve(graph,5,PassiveIntervalSolver.Settings.defaults(),()->{});graph=last.graph();if(first==null)first=last;
            drained+=(line.first()==tank?1:-1)*last.averageMassFlows()[edge]*5;
        }
        var out=first.pipeTransfers().getFirst();var drawn=line.first()==tank?out.forward():out.reverse();
        var a=graph.reservoirs().get(tank);double restRho=TestPhases.waterLiquid(a.state())*model.molecularWeights()[component("Water")]/TestPhases.waterVolume(a.state());
        double restHead=gravityHead(model,a),imbalance=a.state().pressure()+restHead+restRho*PassiveStepSolver.GRAVITY*2-voidPressure;
        System.out.println("STACK_HEAD head="+head+" column="+column+" void="+voidPressure+" firstFlow="+(line.first()==tank?1:-1)*first.averageMassFlows()[edge]
                +" drained="+drained+" kg restP="+a.state().pressure()+" restHead="+restHead+" imbalance="+imbalance+" lastFlow="+last.averageMassFlows()[edge]+" lastMode="+last.endpointModes().get(edge));
        assertTrue(water.pressure()+column<voidPressure,"the column alone cannot lift the headspace to the void");
        assertTrue(drained>1,"the head drains the tank: "+drained+" kg");
        assertEquals(0,Arrays.stream(drawn.phaseMoles()[2]).sum(),0,"the bottom outlet draws water only");
        assertTrue(restHead>0,"the tank still holds water at rest");
        assertEquals(0,last.averageMassFlows()[edge],1e-9,"and passes nothing");
        assertEquals(0,imbalance,Math.max(1,1e-6*voidPressure),"at rest the bottom port plus the column stands at the void");
    }
    private static double[] totals(PassiveNetwork graph) {
        double[] sum=null;
        for(var n:graph.reservoirs())if(n.kind()==PassiveNetwork.NodeKind.RESERVOIR||n.junction()){var m=n.inventory().moles();if(sum==null)sum=new double[m.length];for(int c=0;c<m.length;c++)sum[c]+=m[c];}
        return sum;
    }

    // ---------------- from OnlyPipesConnectTest ----------------
    /*
     * Owner decision D20 (phase-ports batch, PHASE_PORTS_REVIEW.md "Follow-up rules"): only pipes connect. Two pieces of
     * equipment side by side - a tank, generator, void, pump, compressor, valve or filter against another - exchange nothing;
     * with a pipe block between them they are one line. Step 1 of the network reduction stage, in the compile and in the
     * registry's walks.
     */
    private static PhysicalFluidTopology.Device at(long id,int x,Kind kind,PhysicalFluidTopology.Direction facing) {
        var control=switch(kind){case PUMP->new FlowControl.Pump(.01,500000);case COMPRESSOR->new FlowControl.Compressor(.05,3);case VALVE->new FlowControl.PressureValve(200000);default->new FlowControl.Passive();};
        return PhysicalFluidTopology.Device.builder(id,new PhysicalFluidTopology.Position("minecraft:overworld",x,0,0),com.wormzjl.icheme.fluid.support.FluidTestSupport.mechanical(kind),facing,new PipeResistance.Geometry(1,.05,.000045,0),control).build();
    }
    private PhysicalFluidTopology.Compiled compile(String layout) {
        var devices=new ArrayList<PhysicalFluidTopology.Device>();var boundaries=new LinkedHashMap<Long,PassiveNetwork.Reservoir>();
        for(int i=0;i<layout.length();i++) {
            var kind=switch(layout.charAt(i)){case 'G'->Kind.GENERATOR;case 'V'->Kind.VOID;case 'R'->Kind.RESERVOIR;case 'U'->Kind.PUMP;case 'C'->Kind.COMPRESSOR;case 'Q'->Kind.VALVE;case 'F'->Kind.FILTER;default->Kind.PIPE;};
            var device=at(i+1,i,kind,EAST);devices.add(device);
            if(kind==Kind.GENERATOR)boundaries.put(device.id(),new PassiveNetwork.Reservoir(device.id(),0,model.initialNitrogenCharge(1,298.15,200000,()->{}),PassiveNetwork.NodeKind.GENERATOR));
            if(kind==Kind.VOID)boundaries.put(device.id(),new PassiveNetwork.Reservoir(device.id(),0,model.initialNitrogenCharge(1,298.15,101325,()->{}),PassiveNetwork.NodeKind.VOID));
            if(kind==Kind.RESERVOIR)boundaries.put(device.id(),new PassiveNetwork.Reservoir(device.id(),0,model.initialNitrogenCharge(1,298.15,101325,()->{})));
        }
        var filters=new HashMap<Long,InlineFilter>();for(var d:devices)if(d.kind()==Kind.FILTER)filters.put(d.id(),InlineFilter.empty());
        return PhysicalFluidTopology.compile(devices,boundaries,filters,model.initialNitrogenCharge(1,298.15,101325,()->{}));
    }
    private static Set<Long> islandOf(PhysicalFluidTopology.Compiled compiled,long device) {
        return compiled.islands().stream().filter(i->i.physicalIds().contains(device)&&!i.graph().pipes().isEmpty()&&i.graph().pipes().stream().noneMatch(p->p.blockedDirections()==3)).findFirst().map(PhysicalFluidTopology.Island::physicalIds).orElse(Set.of());
    }

    @Test void equipmentSideBySideExchangesNothing() {
        // An in-line pump or compressor is a pipe carrying its control (batch 2026-10-28-old-mover-removal, option J1): it
        // joins the equipment on its axis as a pipe does.
        for(String layout:List.of("GUPR","RCPV")){var moved=compile(layout);assertEquals(4,islandOf(moved,4).size(),layout+": one line: "+moved.diagnostics());}
        // A valve or a filter against a tank, piped on to a void: nothing reaches the tank.
        for(String layout:List.of("RQPV","RFPV"))assertTrue(islandOf(compile(layout),1).isEmpty(),layout+": the tank is joined to nothing");
        // Two filters and a pump in a row between pipes: no connection across a device-device face.
        assertTrue(islandOf(compile("GPFFPR"),6).isEmpty(),"two filters side by side do not pass fluid");
    }

    @Test void aPipeBlockBetweenTheEquipmentJoinsThem() {
        for(String layout:List.of("GPUPR","RPQPV","RPCPV","RPFPV","GPFPFPR")) {
            var compiled=compile(layout);var island=islandOf(compiled,layout.length());
            assertEquals(layout.length(),island.size(),layout+": one line: "+compiled.diagnostics());
        }
    }

    /**
     * A held device (decision S11, batch 2026-11-03-save-corruption) has no block in the world: it joins nothing, as built
     * either. A held tank is an island of its own, its contents kept; a held pipe leaves dead ends on both sides, as a
     * missing pipe block does. Every copy keeps the hold.
     */
    @Test void aHeldDeviceJoinsNothingAndAHeldTankIsAnIslandOfItsOwn() {
        var line=new ArrayList<PhysicalFluidTopology.Device>(List.of(tank(1,0,0),tank(2,5,0)));
        for(int x=1;x<=4;x++)line.add(pipe(10+x,x,0,PhysicalFluidTopology.ALL_FACES));
        var stock=Map.of(1L,reservoir(1),2L,reservoir(2));
        assertEquals(1,PhysicalFluidTopology.compile(line,stock).islands().size(),"the line joins its tanks");
        var heldTank=new ArrayList<>(line);heldTank.set(1,tank(2,5,0).withHeld(true));
        var compiled=PhysicalFluidTopology.compile(heldTank,stock);
        assertTrue(compiled.islands().stream().anyMatch(i->i.physicalIds().equals(Set.of(2L))&&i.graph().pipes().isEmpty()),"the held tank is an island of its own: "+compiled.islands());
        assertTrue(compiled.islands().stream().noneMatch(i->i.physicalIds().contains(1L)&&i.physicalIds().contains(2L)),"nothing reaches the held tank");
        var heldPipe=new ArrayList<>(line);heldPipe.set(3,pipe(12,2,0,PhysicalFluidTopology.ALL_FACES).withHeld(true));
        compiled=PhysicalFluidTopology.compile(heldPipe,stock);
        assertTrue(compiled.islands().stream().noneMatch(i->i.physicalIds().contains(1L)&&i.physicalIds().contains(2L)),"a held pipe parts the line");
        assertEquals("NO FLOW: unconnected pipe",compiled.diagnostics().get(12L));
        var held=pipe(12,2,0,ALONG_X).withHeld(true);var next=pipe(13,3,0,ALONG_X);
        assertFalse(held.mechanicallyJoins(next,held.position(),EAST)||next.mechanicallyJoins(held,next.position(),WEST),"held, it joins nothing as built");
        assertTrue(held.withJoints(PhysicalFluidTopology.ALL_FACES).withGeometry(new PipeResistance.Geometry(1,.1,.000045,0)).held(),"every copy keeps the hold");
    }

    /** Owner decision 2026-10-16: a valve's half of each link takes the bore of the pipe on that side. (A pump is an
     * in-line mover, a pipe of its own bore, since batch 2026-10-28-old-mover-removal.) */
    @Test void anActuatorTakesTheBoreOfThePipeOnEachSide() {
        var facing=PhysicalFluidTopology.Direction.EAST;
        for(var kind:List.of(Kind.VALVE)) {
            var devices=List.of(device(1,0,0,Kind.RESERVOIR,facing),bore(device(2,1,0,Kind.PIPE,facing),.2),device(3,2,0,kind,facing),bore(device(4,3,0,Kind.PIPE,facing),.3),device(5,4,0,Kind.RESERVOIR,facing));
            var graph=PhysicalFluidTopology.compile(devices,Map.of(1L,reservoir(1),5L,reservoir(5))).islands().getFirst().graph();
            var bores=graph.pipes().stream().flatMap(p->p.sections().stream()).map(PipeResistance.Geometry::diameter).collect(java.util.stream.Collectors.toSet());
            assertEquals(Set.of(.2,.3),bores,kind+": no section keeps the fixed 0.05 m bore");
            double length=graph.pipes().stream().flatMap(p->p.sections().stream()).mapToDouble(PipeResistance.Geometry::length).sum();
            assertEquals(3,length,1e-12,kind+": two pipes and the actuator's own metre");
        }
    }
    private static PhysicalFluidTopology.Device bore(PhysicalFluidTopology.Device d,double diameter) {
        return PhysicalFluidTopology.Device.builder(d.id(),d.position(),d.kind(),d.facing(),new PipeResistance.Geometry(1,diameter,.000045,0),d.control()).build();
    }

    @Test void theRegistryWalksFollowTheSameRule() {
        var w=new EventPathWorld();w.runTo(100);
        // A valve: an in-line pump is a pipe and joins the tank (batch 2026-10-28-old-mover-removal, option J1).
        long tank=w.place(0,0,0,Kind.RESERVOIR,NORTH,.05);long valve=w.place(1,0,0,Kind.VALVE,EAST,.05);w.place(2,0,0,Kind.PIPE,NORTH,.05);
        w.place(3,0,0,Kind.VOID,NORTH,.05);w.runTo(102);
        assertNull(w.registry.owner(valve),"a valve against a tank is in no island");
        assertEquals(List.of(tank),w.registry.members(w.registry.owner(tank)),"the tank is an island of its own");
        // A pipe between them: the placement's walk reaches both, and one island holds the line.
        w.runTo(300);w.place(0,0,1,Kind.PIPE,NORTH,.05);w.runTo(302);
        assertNull(w.registry.owner(valve),"a pipe beside the tank but not between them changes nothing");
        w.runTo(4000);w.assertKeptUp("a valve against a tank");
    }

    // ---------------- explicit pipe joints and rack lanes (batch 2026-10-26-pipe-laying-system) ----------------
    /*
     * A laid pipe connects only through the faces its path uses, so two lines laid side by side stay two lines, while
     * hand-placed pipes (every face) join as they always did; rack lanes meet where their face points coincide.
     */
    private static final int ALONG_X=1<<WEST.ordinal()|1<<EAST.ordinal();
    private PhysicalFluidTopology.Device pipe(long id,int x,int z,int joints) {
        return PhysicalFluidTopology.Device.builder(id,new PhysicalFluidTopology.Position("minecraft:overworld",x,0,z),Kind.PIPE,EAST,new PipeResistance.Geometry(1,.05,.000045,0),
                new FlowControl.Passive()).joints(joints).build();
    }
    private PhysicalFluidTopology.Device tank(long id,int x,int z) {
        return PhysicalFluidTopology.Device.builder(id,new PhysicalFluidTopology.Position("minecraft:overworld",x,0,z),Kind.RESERVOIR,EAST,new PipeResistance.Geometry(1,.05,.000045,0),new FlowControl.Passive()).build();
    }
    /** Two lines of four pipes, at z 0 and z 1, each between two tanks; {@code joints} is every pipe's joint set. */
    private PhysicalFluidTopology.Compiled twoLines(int joints,int teeAt) {
        var devices=new ArrayList<PhysicalFluidTopology.Device>(List.of(tank(1,0,0),tank(2,5,0),tank(3,0,1),tank(4,5,1)));
        for(int x=1;x<=4;x++) {
            devices.add(pipe(10+x,x,0,x==teeAt?joints|1<<SOUTH.ordinal():joints));
            devices.add(pipe(20+x,x,1,x==teeAt?joints|1<<NORTH.ordinal():joints));
        }
        return PhysicalFluidTopology.compile(devices,Map.of(1L,reservoir(1),2L,reservoir(2),3L,reservoir(3),4L,reservoir(4)));
    }

    @Test void twoLinesLaidSideBySideStayTwoLines() {
        var laid=twoLines(ALONG_X,0);
        assertEquals(2,laid.islands().size(),"each laid line is its own island");
        for(var island:laid.islands()) {
            assertEquals(1,island.graph().pipes().size(),"one run between its two tanks");
            assertEquals(4,island.graph().pipes().getFirst().sections().stream().mapToDouble(PipeResistance.Geometry::length).sum());
        }
        var placed=twoLines(PhysicalFluidTopology.ALL_FACES,0);
        assertEquals(1,placed.islands().size(),"hand-placed pipes join every neighbour, as before");
    }

    @Test void aTeeLaidBetweenTheLinesJoinsThemOnlyWhereBothHaveTheJoint() {
        assertEquals(1,twoLines(ALONG_X,2).islands().size(),"both pipes at x 2 carry the joint across: the lines meet there");
        var oneSided=new ArrayList<PhysicalFluidTopology.Device>(List.of(tank(1,0,0),tank(2,5,0),tank(3,0,1),tank(4,5,1)));
        for(int x=1;x<=4;x++){oneSided.add(pipe(10+x,x,0,x==2?ALONG_X|1<<SOUTH.ordinal():ALONG_X));oneSided.add(pipe(20+x,x,1,ALONG_X));}
        assertEquals(2,PhysicalFluidTopology.compile(oneSided,Map.of(1L,reservoir(1),2L,reservoir(2),3L,reservoir(3),4L,reservoir(4))).islands().size(),
                "a joint facing a pipe without one is an open end");
    }

    @Test void onlyALaidPipeHasExplicitJointsAndEveryCopyKeepsThem() {
        assertThrows(IllegalArgumentException.class,()->pipe(1,0,0,64),"past the six faces");
        assertThrows(IllegalArgumentException.class,()->PhysicalFluidTopology.Device.builder(1,new PhysicalFluidTopology.Position("minecraft:overworld",0,0,0),Kind.RESERVOIR,EAST,
                new PipeResistance.Geometry(1,.05,.000045,0),new FlowControl.Passive()).joints(ALONG_X).build(),"a tank has every face");
        var laid=pipe(1,0,0,ALONG_X);
        assertEquals(ALONG_X,laid.withGeometry(new PipeResistance.Geometry(1,.1,.000045,0)).joints());
        assertEquals(ALONG_X,laid.withCutoff(EAST,PhysicalFluidTopology.Cutoff.OPEN).joints());
        assertEquals(ALONG_X,laid.withInlineFilter(EAST,true).joints());
        assertEquals(ALONG_X|1<<NORTH.ordinal(),laid.withJoints(ALONG_X|1<<NORTH.ordinal()).joints());
        assertFalse(laid.mechanicallyConnects(NORTH));assertTrue(laid.mechanicallyConnects(EAST));
    }

    /** A lane on option {@code lane - 1}, {@code slots} wide, whose point on each joint face stands for that place: lanes of one place meet. */
    private PhysicalFluidTopology.Device lane(long id,int x,int z,int lane,int slots,int joints) {
        long points=0;for(int face=0;face<6;face++)if((joints>>face&1)!=0)points|=(long)(lane*8+slots)<<10*face;
        return lane(id,x,z,lane,slots,joints,points);
    }
    private PhysicalFluidTopology.Device lane(long id,int x,int z,int lane,int slots,int joints,long points) {
        return PhysicalFluidTopology.Device.builder(id,new PhysicalFluidTopology.Position("minecraft:overworld",x,0,z,lane),Kind.PIPE,EAST,new PipeResistance.Geometry(1,.05,.000045,0),
                new FlowControl.Passive()).joints(joints).slots(slots).points(points).build();
    }
    private int islands(List<PhysicalFluidTopology.Device> devices,long... tanks) {
        var boundaries=new HashMap<Long,PassiveNetwork.Reservoir>();for(long tank:tanks)boundaries.put(tank,reservoir(tank));
        return PhysicalFluidTopology.compile(devices,boundaries).islands().size();
    }

    /** A line through two rack cells: plain laid pipes at x 0 and 3 meet the lanes across the rack faces (plan 5.2). */
    @Test void aLaneJoinsTheSameLaneNextDoorAndAPlainPipeAcrossARackFace() {
        var line=List.of(tank(1,-1,0),pipe(10,0,0,ALONG_X),lane(11,1,0,2,1,ALONG_X),lane(12,2,0,2,1,ALONG_X),pipe(13,3,0,ALONG_X),tank(2,4,0));
        assertEquals(1,islands(line,1,2),"one line from tank to tank");
        var compiled=PhysicalFluidTopology.compile(line,Map.of(1L,reservoir(1),2L,reservoir(2)));
        assertEquals(1,compiled.islands().getFirst().graph().pipes().size());
        assertEquals(4,compiled.islands().getFirst().graph().pipes().getFirst().sections().stream().mapToDouble(PipeResistance.Geometry::length).sum());
        assertEquals(2,islands(List.of(tank(1,-1,0),pipe(10,0,0,ALONG_X),lane(11,1,0,2,1,ALONG_X),lane(12,2,0,3,1,ALONG_X),pipe(13,3,0,ALONG_X),tank(2,4,0)),1,2),
                "lanes on other positions do not meet");
        assertEquals(2,islands(List.of(tank(1,-1,0),pipe(10,0,0,ALONG_X),lane(11,1,0,2,1,ALONG_X),lane(12,2,0,2,2,ALONG_X),pipe(13,3,0,ALONG_X),tank(2,4,0)),1,2),
                "lanes of other widths do not meet");
        // Racks of opposite facings in line: option 1 in one is option 2 in the other, at the same point (RACK_LAYERS_PLAN I2).
        long shared=(long)77<<10*WEST.ordinal()|(long)77<<10*EAST.ordinal();
        assertEquals(1,islands(List.of(tank(1,-1,0),pipe(10,0,0,ALONG_X),lane(11,1,0,2,1,ALONG_X,shared),lane(12,2,0,3,1,ALONG_X,shared),pipe(13,3,0,ALONG_X),tank(2,4,0)),1,2),
                "lanes of other options meet where their points coincide");
        assertEquals(2,islands(List.of(tank(1,0,0),lane(11,1,0,2,1,ALONG_X),lane(12,2,0,2,1,ALONG_X),pipe(13,3,0,ALONG_X),tank(2,4,0)),1,2),
                "a lane meets a tank only through a plain pipe");
    }

    @Test void parallelLanesInOneRackStayApart() {
        var devices=new ArrayList<PhysicalFluidTopology.Device>(List.of(tank(1,-1,0),pipe(10,0,0,ALONG_X),pipe(13,3,0,ALONG_X),tank(2,4,0)));
        // A second line on another slot of the same rack cells, open at both ends.
        for(int x=1;x<=2;x++){devices.add(lane(10+x,x,0,1,1,ALONG_X));devices.add(lane(20+x,x,0,3,2,ALONG_X));}
        var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,reservoir(1),2L,reservoir(2)));
        assertEquals(1,compiled.islands().size(),"the open lane pair reaches no tank: "+compiled.diagnostics());
        assertTrue(compiled.islands().getFirst().physicalIds().containsAll(List.of(1L,10L,11L,12L,13L,2L)));
        assertFalse(compiled.islands().getFirst().physicalIds().contains(21L));
        assertTrue(compiled.diagnostics().get(21L).startsWith("NO FLOW"),compiled.diagnostics().toString());
    }

    /**
     * A lane meets a plain cell only through a transition pipe (plan 6): a laid pipe of two joints at most and no fitting,
     * whose run can bend to the lane's off-centre point. A hand-placed pipe, a tee and a valve beside the rack meet none.
     */
    @Test void aLaneMeetsOnlyATransitionPipe() {
        var valve=PhysicalFluidTopology.Device.builder(10,new PhysicalFluidTopology.Position("minecraft:overworld",0,0,0),Kind.PIPE,EAST,new PipeResistance.Geometry(1,.05,.000045,0),
                new FlowControl.Passive()).cutoff(PhysicalFluidTopology.Cutoff.OPEN).joints(ALONG_X).build();
        for(var beside:List.of(pipe(10,0,0,PhysicalFluidTopology.ALL_FACES),pipe(10,0,0,ALONG_X|1<<UP.ordinal()),valve))
            assertEquals(2,islands(List.of(tank(1,-1,0),beside,lane(11,1,0,2,1,ALONG_X),pipe(12,2,0,ALONG_X),tank(2,3,0)),1,2),"beside the rack: "+beside);
        assertEquals(1,islands(List.of(tank(1,0,1),pipe(10,0,0,1<<SOUTH.ordinal()|1<<EAST.ordinal()),lane(11,1,0,2,1,ALONG_X),pipe(12,2,0,ALONG_X),tank(2,3,0)),1,2),
                "an elbow into the rack meets the lane");
    }

    @Test void aLaneIsAPlainPipeOfAtMostTwoJointsWithinTheRack() {
        assertThrows(IllegalArgumentException.class,()->lane(1,0,0,2,1,ALONG_X|1<<UP.ordinal()),"a junction in a rack");
        assertThrows(IllegalArgumentException.class,()->lane(1,0,0,4,2,ALONG_X),"past the fourth position");
        assertThrows(IllegalArgumentException.class,()->lane(1,0,0,13,2,ALONG_X),"a crossing wider than one position");
        assertThrows(IllegalArgumentException.class,()->lane(1,0,0,2,5,ALONG_X),"wider than the tier");
        assertThrows(IllegalArgumentException.class,()->lane(1,0,0,0,1,ALONG_X),"a width without a lane");
        assertThrows(IllegalArgumentException.class,()->lane(1,0,0,2,0,ALONG_X),"a lane without a width");
        assertThrows(IllegalArgumentException.class,()->lane(1,0,0,2,1,PhysicalFluidTopology.ALL_FACES),"automatic joints");
        assertThrows(IllegalArgumentException.class,()->lane(1,0,0,0,0,ALONG_X,1),"points without a lane");
        assertThrows(IllegalArgumentException.class,()->lane(1,0,0,2,1,ALONG_X,1L<<60),"points past the six faces");
        assertThrows(IllegalArgumentException.class,()->new PhysicalFluidTopology.Position("minecraft:overworld",0,0,0,RackGeometry.OPTIONS+1));
        // The place past the rack lanes is a running column's port (batch 2026-10-28-column-operation): no lane stands there.
        assertThrows(IllegalArgumentException.class,()->lane(1,0,0,PhysicalFluidTopology.PORT_LANE,1,ALONG_X),"a lane on a column port's place");
        var copied=lane(1,0,0,14,1,ALONG_X).withGeometry(new PipeResistance.Geometry(1,.1,.000045,0));
        assertEquals(1,copied.slots());assertEquals(14,copied.position().lane());assertEquals(14*8+1,copied.point(WEST));
    }

    @Test void sharedRackPipesOwnOnlyTheirRegisteredCellAndKeepTheirFacePoints() {
        var grid = new RackGeometry.Rack(RackGeometry.GRID_FACING, RackGeometry.GRID);
        for (int option = 0; option < RackGeometry.OPTIONS; option++) {
            int side = RackGeometry.seamSide(option);
            if (side < 0) continue;
            var along = side == NORTH.ordinal() ? EAST : SOUTH;
            var back = side == NORTH.ordinal() ? WEST : NORTH;
            int arms = 1 << along.ordinal() | 1 << back.ordinal();
            int laneId = option + 1;
            for (double bore : new double[]{.8, .95}) {
                int code = PipeSizes.code(PipeSizes.outside(bore));
                int width = RackGeometry.width(PipeSizes.outsideOf(code));
                var rackLane = new RackGeometry.Lane(option, width, arms, arms, code);
                long points = RackGeometry.points(grid, rackLane);
                var first = sharedLane(81, 0, 0, laneId, along, bore, width, arms, points);
                var second = sharedLane(82, along.x, along.z, laneId, back, bore, width, arms, points);
                assertEquals(Set.of(first.position()), first.cells());
                assertEquals(1 << along.ordinal(), drawn(List.of(first, second), first.id()));
                assertEquals(1 << back.ordinal(), drawn(List.of(first, second), second.id()));
                assertThrows(IllegalArgumentException.class, () -> first.withJoints(arms | 1 << UP.ordinal()));
                assertThrows(IllegalArgumentException.class, () -> sharedLane(83, 0, 0, laneId, along,
                        bore, width - 1, arms, points));

                var record = new WorldTopologyLedger.Registration(first, FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG), 0);
                var bytes = FluidFacts.events(List.of(new WorldTopologyLedger.Event(UUID.randomUUID(), 12,
                        List.of(new WorldTopologyLedger.Edit(first.id(), record)), Set.of(first.id()))));
                assertEquals(record, FluidFacts.events(bytes, 0, bytes.length).getFirst().edits().getFirst().replacement());
            }
        }
        assertEquals(15, PhysicalFluidTopology.PORT_LANE);
        assertFalse(RackGeometry.isRackLane(PhysicalFluidTopology.PORT_LANE));
    }

    private static PhysicalFluidTopology.Device sharedLane(long id, int x, int z, int lane,
            PhysicalFluidTopology.Direction facing, double bore, int slots, int joints, long points) {
        return PhysicalFluidTopology.Device.builder(id, new PhysicalFluidTopology.Position("minecraft:overworld", x, 0, z, lane), Kind.PIPE,
                facing, new PipeResistance.Geometry(1, bore, .000045, 0), new FlowControl.Passive())
                .slots(slots).joints(joints).points(points).build();
    }

    /** Facts schema 2 writes the joints after the revision; the schema-1 corpus image (no joints field) reads every face. */
    @Test void jointsRoundTripThroughTheFacts() {
        for(var device:List.of(pipe(7,3,0,ALONG_X|1<<UP.ordinal()),pipe(7,3,0,PhysicalFluidTopology.ALL_FACES),pipe(7,3,0,0),lane(7,3,0,3,2,ALONG_X),lane(7,3,0,13,1,ALONG_X))) {
            var laid=new WorldTopologyLedger.Registration(device,FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG),4);
            var bytes=FluidFacts.events(List.of(new WorldTopologyLedger.Event(UUID.randomUUID(),12,List.of(new WorldTopologyLedger.Edit(7,laid)),Set.of(7L))));
            assertEquals(laid,FluidFacts.events(bytes,0,bytes.length).getFirst().edits().getFirst().replacement());
        }
    }

    // ---------------- drawn joints (batch 2026-11-09-drawn-connections) ----------------
    /*
     * A block draws joined the faces the network joins it through, as built (PhysicalFluidTopology.builtFaces on the
     * registry, the drawing's only rule): the cases below are the compile's own, face by face.
     */
    private static final int FACE_W=1<<WEST.ordinal(),FACE_E=1<<EAST.ordinal(),FACE_N=1<<NORTH.ordinal();
    private static int drawn(List<PhysicalFluidTopology.Device> devices,long id) {
        var at=new HashMap<PhysicalFluidTopology.Position,PhysicalFluidTopology.Device>();for(var d:devices)for(var cell:d.cells())at.put(cell,d);
        return PhysicalFluidTopology.builtFaces(at::get,devices.stream().filter(d->d.id()==id).findFirst().orElseThrow());
    }

    /** As {@link #equipmentSideBySideExchangesNothing}: a filter against a tank draws no flange there, the pipe after it both of its own. */
    @Test void equipmentSideBySideDrawsNoJoint() {
        var line=List.of(at(1,0,Kind.RESERVOIR,EAST),at(2,1,Kind.FILTER,EAST),at(3,2,Kind.PIPE,EAST),at(4,3,Kind.VOID,EAST));
        assertEquals(0,drawn(line,1),"the tank draws no joint to the filter");
        assertEquals(FACE_E,drawn(line,2),"the filter draws only its joint to the pipe");
        assertEquals(FACE_W|FACE_E,drawn(line,3));
        assertEquals(FACE_W,drawn(line,4));
        assertTrue(islandOf(compile("RFPV"),1).isEmpty(),"and the network joins the tank to nothing");
    }

    /**
     * An in-line machine (the item's install since 2260953dd) is a pump to the network, so it draws as one: along its axis
     * only, and a pipe placed beside it draws no branch into it, as the network makes none.
     */
    @Test void anInLineMachineDrawsAsAPumpAlongItsAxisOnly() {
        for(boolean liquid:new boolean[]{true,false}) {
            var machine=PhysicalFluidTopology.Device.builder(2,new PhysicalFluidTopology.Position("minecraft:overworld",1,0,0),Kind.PIPE,EAST,new PipeResistance.Geometry(1,.05,.000045,0),
                    com.wormzjl.icheme.science.fluid.network.InlineMovers.design(.05,liquid)).build();
            var mover=liquid?com.wormzjl.icheme.world.level.block.FluidDeviceBlock.InlineMover.PUMP:com.wormzjl.icheme.world.level.block.FluidDeviceBlock.InlineMover.COMPRESSOR;
            assertEquals(mover,com.wormzjl.icheme.world.level.block.FluidDeviceBlock.InlineMover.of(machine.hydraulicKind()),"the block's fitting is the engine's mover");
            var devices=List.of(tank(5,-1,0),pipe(1,0,0,PhysicalFluidTopology.ALL_FACES),machine,pipe(3,2,0,PhysicalFluidTopology.ALL_FACES),tank(6,3,0),pipe(4,1,1,PhysicalFluidTopology.ALL_FACES));
            assertEquals(FACE_W|FACE_E,drawn(devices,2),"along its axis only");
            assertEquals(0,drawn(devices,4)&FACE_N,"the pipe beside it draws no branch into it");
            var compiled=PhysicalFluidTopology.compile(devices,Map.of(5L,reservoir(5),6L,reservoir(6)));
            assertTrue(compiled.islands().stream().noneMatch(i->i.physicalIds().contains(2L)&&i.physicalIds().contains(4L)),"and the network joins them nowhere");
        }
    }

    /** Lanes draw joined where their saved points meet, as the network joins them; a point saved elsewhere draws apart. */
    @Test void lanesDrawJoinedWhereTheirSavedPointsMeet() {
        var met=List.of(tank(1,-1,0),pipe(10,0,0,ALONG_X),lane(11,1,0,2,1,ALONG_X),lane(12,2,0,2,1,ALONG_X),pipe(13,3,0,ALONG_X),tank(2,4,0));
        assertEquals(FACE_W|FACE_E,drawn(met,11));assertEquals(FACE_W|FACE_E,drawn(met,12));
        assertEquals(FACE_W|FACE_E,drawn(met,10),"a transition pipe draws its joint into the rack");
        long moved=(long)99<<10*WEST.ordinal()|(long)(2*8+1)<<10*EAST.ordinal();
        var apart=List.of(tank(1,-1,0),pipe(10,0,0,ALONG_X),lane(11,1,0,2,1,ALONG_X),lane(12,2,0,2,1,ALONG_X,moved),pipe(13,3,0,ALONG_X),tank(2,4,0));
        assertEquals(FACE_W,drawn(apart,11),"no joint drawn where the saved points differ");
        assertEquals(FACE_E,drawn(apart,12));
        assertEquals(2,islands(apart,1,2),"as the network keeps the lanes apart");
    }

    /** Mechanical joints: a closed valve and a generator switched off stay bolted on, though no flow passes. */
    @Test void aClosedValveAndAGeneratorSwitchedOffStayDrawnJoined() {
        var off=PhysicalFluidTopology.Device.builder(1,new PhysicalFluidTopology.Position("minecraft:overworld",0,0,0),Kind.GENERATOR,EAST,new PipeResistance.Geometry(1,.05,.000045,0),new FlowControl.Passive()).generatorEnabled(false).build();
        var closed=PhysicalFluidTopology.Device.builder(2,new PhysicalFluidTopology.Position("minecraft:overworld",1,0,0),Kind.PIPE,EAST,new PipeResistance.Geometry(1,.05,.000045,0),
                new FlowControl.Passive()).cutoff(PhysicalFluidTopology.Cutoff.CLOSED).build();
        var devices=List.of(off,closed,pipe(3,2,0,PhysicalFluidTopology.ALL_FACES));
        assertEquals(FACE_E,drawn(devices,1),"a generator switched off");
        assertEquals(FACE_W|FACE_E,drawn(devices,2),"a closed valve");
    }

    // ---------------- a pipe meets a structure's nozzle (batch 2026-11-16-review-plant-sizing, NOZZLE_JOIN_REVIEW.md) ----------------
    private static int drawn(List<PhysicalFluidTopology.Device> devices,long id,java.util.function.BiPredicate<PhysicalFluidTopology.Position,PhysicalFluidTopology.Direction> nozzle) {
        var at=new HashMap<PhysicalFluidTopology.Position,PhysicalFluidTopology.Device>();for(var d:devices)for(var cell:d.cells())at.put(cell,d);
        return PhysicalFluidTopology.builtFaces(at::get,devices.stream().filter(d->d.id()==id).findFirst().orElseThrow(),nozzle);
    }

    /**
     * A column has no registration: a pipe beside its nozzle's flange cell, the nozzle facing it, draws that face, as the
     * pipe draws a joint to a device. Not where no nozzle faces it, not through a face it has no joint on, and never for
     * a rack lane; a device across the face keeps deciding.
     */
    @Test void aPipeBesideANozzleFacingItDrawsThatFace() {
        var flange=new PhysicalFluidTopology.Position("minecraft:overworld",1,0,0);
        java.util.function.BiPredicate<PhysicalFluidTopology.Position,PhysicalFluidTopology.Direction> nozzle=(cell,outward)->cell.equals(flange)&&outward==WEST;
        assertEquals(FACE_E,drawn(List.of(pipe(1,0,0,PhysicalFluidTopology.ALL_FACES)),1,nozzle),"a hand-placed pipe in front of the nozzle");
        assertEquals(FACE_E,drawn(List.of(pipe(1,0,0,FACE_E|FACE_N)),1,nozzle),"a laid pipe that bends at the nozzle");
        assertEquals(0,drawn(List.of(pipe(1,0,0,PhysicalFluidTopology.ALL_FACES)),1,(cell,outward)->false),"no nozzle there");
        assertEquals(0,drawn(List.of(pipe(1,0,0,PhysicalFluidTopology.ALL_FACES)),1),"the two-argument form meets no nozzle");
        assertEquals(0,drawn(List.of(pipe(1,0,0,FACE_N|1<<SOUTH.ordinal()|FACE_W)),1,nozzle),"a laid pipe with no joint towards the nozzle");
        assertEquals(0,drawn(List.of(pipe(1,0,0,PhysicalFluidTopology.ALL_FACES)),1,(cell,outward)->cell.equals(flange)&&outward==EAST),"a nozzle facing away");
        assertEquals(0,drawn(List.of(lane(1,0,0,2,1,ALONG_X)),1,(cell,outward)->cell.x()==1&&outward==WEST),"a rack lane");
        // A device across the face decides as before: the predicate is not asked there.
        assertEquals(FACE_E,drawn(List.of(pipe(1,0,0,PhysicalFluidTopology.ALL_FACES),tank(2,1,0)),1,(cell,outward)->{if(cell.equals(flange))throw new AssertionError("asked across a device");return false;}));
        assertEquals(FACE_W,drawn(List.of(pipe(1,0,0,FACE_W),pipe(2,-1,0,PhysicalFluidTopology.ALL_FACES)),1,nozzle),"a pipe meets a pipe, and no nozzle through a face it has no joint on");
    }

    /**
     * A cooling tower's MAKEUP and BLOWDOWN nozzles are served by outer hidden ports in their own cells' port lane, facing
     * out (batch 2026-12-10-test-world-utilities): a pipe before one draws that face, as the network joins it. Not one
     * facing away (an inner port meets its basin from inside), and a device across the face keeps deciding.
     */
    @Test void aPipeBeforeATowersOuterPortDrawsThatFace() {
        var flange=new PhysicalFluidTopology.Position("minecraft:overworld",1,0,0,PhysicalFluidTopology.PORT_LANE);
        java.util.function.Function<PhysicalFluidTopology.Direction,PhysicalFluidTopology.Device> port=face->PhysicalFluidTopology.Device.builder(2,flange,Kind.VOID,face,
                new PipeResistance.Geometry(1,.1,.000045,0),FlowControl.ControlValve.converter())
                .ports(List.of(new PhysicalFluidTopology.Port(flange,face,PassiveNetwork.PhasePort.BULK))).build();
        assertEquals(FACE_E,drawn(List.of(pipe(1,0,0,PhysicalFluidTopology.ALL_FACES),port.apply(WEST)),1),"a hand-placed pipe before the outer port");
        assertEquals(FACE_E,drawn(List.of(pipe(1,0,0,FACE_E|FACE_N),port.apply(WEST)),1),"a laid pipe that bends there");
        assertEquals(0,drawn(List.of(pipe(1,0,0,PhysicalFluidTopology.ALL_FACES),port.apply(EAST)),1),"a port facing away");
        assertEquals(0,drawn(List.of(pipe(1,0,0,FACE_N|1<<SOUTH.ordinal()|FACE_W),port.apply(WEST)),1),"no joint towards it");
        assertEquals(0,drawn(List.of(port.apply(WEST)),2),"the port draws nothing of its own");
    }

    /**
     * {@link com.wormzjl.icheme.science.equipment.NozzlePorts#at} finds every port of a column at its flange cell and step,
     * and none at the opposite step; the fluid world's nozzle index ({@link StructureNozzles}) answers the same for a
     * recorded column, and nothing for a structure that is a fluid device or once the column's record is removed.
     */
    @Test void everyColumnNozzleIsFoundAtItsCellAndStep() {
        var components=new com.wormzjl.icheme.science.equipment.ColumnComponents(com.wormzjl.icheme.science.equipment.ColumnComponents.Condenser.EXCHANGER,
                com.wormzjl.icheme.science.equipment.ColumnComponents.Pump.STANDARD,List.of(),false,false);
        var trays=new com.wormzjl.icheme.science.equipment.ColumnTrays(8,4,List.of(),List.of(9),List.of(),components);
        var column=com.wormzjl.icheme.science.equipment.EquipmentShape.column(2,trays,com.wormzjl.icheme.science.equipment.EquipmentShape.Heading.NORTH,com.wormzjl.icheme.science.equipment.EquipmentShape.minimumSkirt(2));
        assertFalse(column.fluidDevice());
        var ports=com.wormzjl.icheme.science.equipment.ShapeRasterizer.ports(column);
        assertFalse(ports.isEmpty());
        var origin=new PhysicalFluidTopology.Position("minecraft:overworld",100,64,-40);
        var index=new StructureNozzles();var record=WorldTopologyLedger.Structure.of(column,com.wormzjl.icheme.science.equipment.Paint.DEFAULT);
        index.index(origin,record,true);
        for(var p:ports) {
            var c=p.cell();
            assertSame(p,com.wormzjl.icheme.science.equipment.NozzlePorts.at(column,c.x(),c.y(),c.z(),p.dx(),p.dy(),p.dz()),"port "+p.nozzle());
            assertNull(com.wormzjl.icheme.science.equipment.NozzlePorts.at(column,c.x(),c.y(),c.z(),-p.dx(),-p.dy(),-p.dz()),"port "+p.nozzle()+" backwards");
            var front=com.wormzjl.icheme.science.equipment.NozzlePorts.front(p);
            assertEquals(new com.wormzjl.icheme.science.equipment.ShapeRasterizer.Cell(c.x()+p.dx(),c.y()+p.dy(),c.z()+p.dz()),front);
            var flange=new PhysicalFluidTopology.Position(origin.dimension(),origin.x()+c.x(),origin.y()+c.y(),origin.z()+c.z());
            var outward=PhysicalFluidTopology.Direction.valueOf(net.minecraft.core.Direction.fromDelta(p.dx(),p.dy(),p.dz()).name());
            assertTrue(index.faces(flange,outward),"the index finds port "+p.nozzle());
            assertFalse(index.faces(flange,PhysicalFluidTopology.opposite(outward)),"port "+p.nozzle()+" backwards in the index");
            assertFalse(index.faces(flange.withLane(2),outward),"a rack lane's place");
            assertEquals(origin,index.origin(flange,outward));assertNull(index.origin(flange,PhysicalFluidTopology.opposite(outward)));
        }
        var first=ports.getFirst().cell();
        var flange=new PhysicalFluidTopology.Position(origin.dimension(),origin.x()+first.x(),origin.y()+first.y(),origin.z()+first.z());
        var outward=PhysicalFluidTopology.Direction.valueOf(net.minecraft.core.Direction.fromDelta(ports.getFirst().dx(),ports.getFirst().dy(),ports.getFirst().dz()).name());
        assertFalse(index.faces(new PhysicalFluidTopology.Position("minecraft:the_nether",flange.x(),flange.y(),flange.z()),outward),"another dimension");
        index.index(origin,record,false);
        assertFalse(index.faces(flange,outward),"a removed record");assertNull(index.origin(flange,outward));
        // A drum is a fluid device: its registration's ports decide, so the index keeps none of its nozzles.
        var drum=com.wormzjl.icheme.science.equipment.EquipmentShape.drum(1.5,4,com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation.HORIZONTAL,com.wormzjl.icheme.science.equipment.EquipmentShape.Heading.NORTH,2,
                com.wormzjl.icheme.science.equipment.EquipmentShape.defaultConnections(1.5,4,com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation.HORIZONTAL,2,true),true);
        assertTrue(drum.fluidDevice());
        index.index(origin,WorldTopologyLedger.Structure.of(drum,com.wormzjl.icheme.science.equipment.Paint.DEFAULT),true);
        for(var p:com.wormzjl.icheme.science.equipment.ShapeRasterizer.ports(drum))
            assertFalse(index.faces(new PhysicalFluidTopology.Position(origin.dimension(),origin.x()+p.cell().x(),origin.y()+p.cell().y(),origin.z()+p.cell().z()),
                    PhysicalFluidTopology.Direction.valueOf(net.minecraft.core.Direction.fromDelta(p.dx(),p.dy(),p.dz()).name())),"a drum's nozzle");
    }

    /**
     * Boxes are bounding boxes and may overlap: two columns side by side, a flange cell of the second inside the first's
     * box. The index asks every structure whose box holds the cell, so it finds that port whichever was recorded first.
     */
    @Test void aNozzleInsideAnotherStructuresBoxIsFoundInEitherOrder() {
        var components=new com.wormzjl.icheme.science.equipment.ColumnComponents(com.wormzjl.icheme.science.equipment.ColumnComponents.Condenser.EXCHANGER,
                com.wormzjl.icheme.science.equipment.ColumnComponents.Pump.STANDARD,List.of(),false,false);
        var trays=new com.wormzjl.icheme.science.equipment.ColumnTrays(8,4,List.of(),List.of(9),List.of(),components);
        var column=com.wormzjl.icheme.science.equipment.EquipmentShape.column(2,trays,com.wormzjl.icheme.science.equipment.EquipmentShape.Heading.NORTH,com.wormzjl.icheme.science.equipment.EquipmentShape.minimumSkirt(2));
        var port=com.wormzjl.icheme.science.equipment.ShapeRasterizer.ports(column).getFirst();
        int dx=port.dx(),dy=port.dy(),dz=port.dz();
        // A cell of the first column's box where it has no nozzle facing either way along the port's step: its corner cells.
        com.wormzjl.icheme.science.equipment.ShapeRasterizer.Cell inside=null;
        for(int x:new int[]{0,column.sizeX()-1})for(int z:new int[]{0,column.sizeZ()-1})for(int y:new int[]{0,column.sizeY()-1})
            if(inside==null&&com.wormzjl.icheme.science.equipment.NozzlePorts.at(column,x,y,z,dx,dy,dz)==null&&com.wormzjl.icheme.science.equipment.NozzlePorts.at(column,x,y,z,-dx,-dy,-dz)==null)
                inside=new com.wormzjl.icheme.science.equipment.ShapeRasterizer.Cell(x,y,z);
        assertNotNull(inside,"a corner of the first column's box without a nozzle");
        var a=new PhysicalFluidTopology.Position("minecraft:overworld",96,64,-48);
        var flange=new PhysicalFluidTopology.Position(a.dimension(),a.x()+inside.x(),a.y()+inside.y(),a.z()+inside.z());
        var b=new PhysicalFluidTopology.Position(a.dimension(),flange.x()-port.cell().x(),flange.y()-port.cell().y(),flange.z()-port.cell().z());
        assertNotEquals(a,b);
        var outward=PhysicalFluidTopology.Direction.valueOf(net.minecraft.core.Direction.fromDelta(dx,dy,dz).name());
        var record=WorldTopologyLedger.Structure.of(column,com.wormzjl.icheme.science.equipment.Paint.DEFAULT);
        for(boolean firstA:new boolean[]{true,false}) {
            var index=new StructureNozzles();
            for(var origin:firstA?List.of(a,b):List.of(b,a))index.index(origin,record,true);
            String order=firstA?"A then B":"B then A";
            assertTrue(index.faces(flange,outward),"the second column's port inside the first's box, "+order);
            assertEquals(b,index.origin(flange,outward),order);
            assertFalse(index.faces(flange,PhysicalFluidTopology.opposite(outward)),"at the opposite step, "+order);
        }
    }
    /**
     * boundaryHalf adds a VOID's own minor loss only when it has no heat, a passive control, no ports and lane 0: the waste
     * outfall (K = 1, batch 2026-11-18-water-intake-outfall). A plain void is placed with K = 0, so its link is its
     * neighbour's half, bit for bit as before the change; the outfall's link is that half plus its own K.
     */
    @Test void aPlainVoidsLinkIsItsNeighboursHalfBitForBitAndTheOutfallAddsItsOwnLoss(){
        for(boolean outfall:new boolean[]{false,true}){
            var sink=outfall?Placement.outfall(2,new PhysicalFluidTopology.Position("minecraft:overworld",2,0,0),NORTH,.05,MaterialCatalog.bundled()).device():at(2,2,0,0,Kind.VOID,NORTH);
            var devices=List.of(at(1,0,0,0,Kind.GENERATOR,NORTH),at(100,1,0,0,Kind.PIPE,NORTH),sink);
            var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,nitrogenAt(1,0,PassiveNetwork.NodeKind.GENERATOR,150000),2L,nitrogenAt(2,0,PassiveNetwork.NodeKind.VOID,101325)));
            var sections=compiled.islands().getFirst().graph().pipes().stream().flatMap(p->p.sections().stream()).toList();
            if(!outfall){assertEquals(List.of(new PipeResistance.Geometry(1,.05,.000045,0)),sections,"a plain void: the pipe's own geometry, bit for bit");continue;}
            double length=0,loss=0;for(var g:sections){length+=g.length();loss+=g.minorLoss();}
            assertEquals(1,length,1e-12,"the same pipe: "+sections);
            assertEquals(Placement.OUTFALL_LOSS,loss,0,"the outfall adds its own K = 1 and nothing else: "+sections);
        }
    }
}
