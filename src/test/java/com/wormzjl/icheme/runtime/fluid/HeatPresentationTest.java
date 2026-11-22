package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.assembly.AssemblyReport;
import com.wormzjl.icheme.science.assembly.ExchangerBlueprint;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;

/**
 * What a heat unit's screen reads beyond its side's own view (batch 2026-10-27-heat-exchanger-design, HEAT_GUI_PLAN.md
 * section 1): the stream at each port, read from a solved island; the actuator and its effort; an exchanger's lines part by
 * part, with the stream at each part a report holds.
 */
class HeatPresentationTest {
    private final FluidThermodynamics model=FluidTestSupport.networkModel();
    private static final PipeResistance.Geometry STUB=new PipeResistance.Geometry(1,.05,.000045,0);
    private static PhysicalFluidTopology.Position at(int x,int y,int z){return new PhysicalFluidTopology.Position("minecraft:overworld",x,y,z);}
    private static PhysicalFluidTopology.Device plain(long id,int x,int y,int z,Kind kind){return PhysicalFluidTopology.Device.builder(id,at(x,y,z),kind,EAST,STUB,new FlowControl.Passive()).build();}
    private static PhysicalFluidTopology.Port port(PhysicalFluidTopology.Position cell,PhysicalFluidTopology.Direction face,PhysicalFluidTopology.ConnectionRole role){return new PhysicalFluidTopology.Port(cell,face,PassiveNetwork.PhasePort.BULK,role);}
    private static PhysicalFluidTopology.Device side(long id,PipeResistance.Geometry passage,HeatUnit heat) {
        var ports=List.of(port(at(10,0,10),WEST,PhysicalFluidTopology.ConnectionRole.INLET),port(at(0,0,0),EAST,PhysicalFluidTopology.ConnectionRole.OUTLET));
        return PhysicalFluidTopology.Device.builder(id,ports.getFirst().cell(),Kind.HEAT_SIDE,NORTH,passage,new FlowControl.Passive()).ports(ports).heat(heat).build();
    }
    private FluidThermodynamics.State water(double temperature,double pressure) {
        double[] n=new double[model.componentCount()];n[n.length-1]=1;
        n[n.length-1]/=model.flashTP(temperature,pressure,n,()->{}).volume();
        return model.flashTP(temperature,pressure,n,()->{});
    }
    private static final EquipmentShape BAY=EquipmentShape.unit(EquipmentShape.Kind.AIR_COOLER,3,6,EquipmentShape.Heading.SOUTH,4);
    private static final HeatSides.Definition DEFINITION=HeatSides.of(BAY).getFirst();

    /** Water at 85 °C from a 1.3 bar generator through one 3 × 6 m air cooler bay (side 10) into a 1 atm void, after 20 s. */
    private IslandCoordinator.Snapshot bay(HeatUnit unit) {
        var devices=List.of(plain(1,8,0,10,Kind.GENERATOR),plain(20,9,0,10,Kind.PIPE),side(10,DEFINITION.passage(),unit),plain(30,1,0,0,Kind.PIPE),plain(2,2,0,0,Kind.VOID));
        var graph=PhysicalFluidTopology.compile(devices,Map.of(1L,new PassiveNetwork.Reservoir(1,0,water(358.15,130_000),PassiveNetwork.NodeKind.GENERATOR),
                2L,new PassiveNetwork.Reservoir(2,0,water(300,101_325),PassiveNetwork.NodeKind.VOID))).islands().getFirst().graph();
        var result=new PassiveIntervalSolver(model).solve(graph,20,PassiveIntervalSolver.Settings.defaults(),()->{});
        return new IslandCoordinator.Snapshot(1,0,result.graph(),new IslandClock.Snapshot(400,400,0,100),Optional.of(result),"FULL");
    }

    /** A source over fixed registrations, one island for side 10, lines and the views of the parts' devices. */
    private HeatPresentation.Source source(Map<Long,WorldTopologyLedger.Registration> registrations,IslandCoordinator.Snapshot island,Map<Long,FluidWorldAuthority.Lines> lines,Map<Long,FluidView> views) {
        return sourceBySide(registrations,island==null?Map.of():Map.of(10L,island),lines,views);
    }

    private HeatPresentation.Source sourceBySide(Map<Long,WorldTopologyLedger.Registration> registrations,Map<Long,IslandCoordinator.Snapshot> islands,Map<Long,FluidWorldAuthority.Lines> lines,Map<Long,FluidView> views) {
        return sourceBySide(registrations,islands,lines,views,Map.of(),Map.of());
    }

    private HeatPresentation.Source sourceBySide(Map<Long,WorldTopologyLedger.Registration> registrations,
            Map<Long,IslandCoordinator.Snapshot> islands,Map<Long,FluidWorldAuthority.Lines> lines,Map<Long,FluidView> views,
            Map<Long,ExchangerTrim> trims,Map<Long,List<PhysicalFluidTopology.View>> pipes) {
        return new HeatPresentation.Source() {
            @Override public WorldTopologyLedger.Registration registration(long id){return registrations.get(id);}
            @Override public IslandCoordinator.Snapshot island(long device){return islands.get(device);}
            @Override public FluidWorldAuthority.Lines lines(long side){return lines.get(side);}
            @Override public ExchangerTrim trim(long side){return trims.get(side);}
            @Override public List<PhysicalFluidTopology.View> pipeViews(long device){return pipes.getOrDefault(device,List.of());}
            @Override public WorldTopologyLedger.Registration at(PhysicalFluidTopology.Position position){
                for(var r:registrations.values())if(r.device().position().equals(position))return r;return null;
            }
            @Override public FluidView view(long device){return views.get(device);}
            @Override public double[] weights(){return model.molecularWeights();}
            @Override public double portPressure(PassiveNetwork.Reservoir node,PassiveNetwork.PhasePort port){return node.state().pressure()+PortStreams.portHead(model,node,port,node.state());}
        };
    }

    @Test
    void furnacePortsAppearOnlyAfterEachCoilsOwnAcceptedInterval() {
        var convection = new HeatUnit(HeatSides.Unit.FIRED_HEATER, HeatSides.Side.CONVECTION, 20, 11);
        var radiant = new HeatUnit(HeatSides.Unit.FIRED_HEATER, HeatSides.Side.RADIANT, 30, 10);
        var registrations = Map.of(10L, registration(side(10, STUB, convection)),
                11L, registration(side(11, STUB, radiant)));
        var convectionView = new FluidView.Heat("FIRED_HEATER", "CONVECTION", true, 320, 0,
                null, null, 0.0, 570.0, null, null);
        var radiantView = new FluidView.Heat("FIRED_HEATER", "RADIANT", true, 450, 0,
                null, null, 0.0, 570.0, null, null);

        var cold = furnaceInterval(10, 5, 0, 310);
        var hot = furnaceInterval(11, 11, -2, 430);
        var pending = new IslandCoordinator.Snapshot(10, 0, cold.graph(), cold.clock(), Optional.empty(), "READY");
        var beforeAcceptance = sourceBySide(registrations, Map.of(10L, pending, 11L, hot), Map.of(), Map.of());
        var first = HeatPresentation.complete(convectionView, 10, convection, null, beforeAcceptance);
        assertNull(first.port("CONVECTION_INLET"));
        assertNull(first.port("CONVECTION_OUTLET"));
        assertEquals(-2, first.port("RADIANT_INLET").massFlow());
        assertEquals(450, first.port("RADIANT_OUTLET").temperature(), 1e-10);

        var accepted = sourceBySide(registrations, Map.of(10L, cold, 11L, hot), Map.of(), Map.of());
        var fromConvection = HeatPresentation.complete(convectionView, 10, convection, null, accepted);
        var fromRadiant = HeatPresentation.complete(radiantView, 11, radiant, null, accepted);
        assertEquals(4, fromConvection.ports().size());
        assertEquals(4, fromRadiant.ports().size());
        for (var port : fromConvection.ports()) {
            var samePort = fromRadiant.port(port.role());
            assertEquals(port.massFlow(), samePort.massFlow());
            assertEquals(port.temperature(), samePort.temperature());
        }
        assertEquals(0, fromRadiant.port("CONVECTION_INLET").massFlow());
        assertEquals(330, fromRadiant.port("CONVECTION_OUTLET").temperature(), 1e-10);

        var noRadiantIsland = sourceBySide(registrations, Map.of(10L, cold), Map.of(), Map.of());
        var missing = HeatPresentation.complete(radiantView, 11, radiant, null, noRadiantIsland);
        assertNull(missing.port("RADIANT_INLET"));
        assertEquals(0, missing.port("CONVECTION_INLET").massFlow());
    }

    private IslandCoordinator.Snapshot furnaceInterval(long device, double seconds, double flow, double inletTemperature) {
        var inlet = new PassiveNetwork.Reservoir(device, 0, water(inletTemperature, 120_000));
        var outlet = new PassiveNetwork.Reservoir(device + 100, 0, water(inletTemperature + 20, 100_000));
        var pipe = new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(device), 0, 1, List.of(STUB),
                new FlowControl.Passive());
        var graph = new PassiveNetwork(List.of(inlet, outlet), List.of(pipe));
        var result = new PassiveIntervalSolver.Result(graph, seconds, new double[]{flow}, 1, 0, 0,
                List.of(), Map.of(), List.of(FlowControl.Mode.PASSIVE), new double[]{0}, new double[]{flow}, List.of());
        return new IslandCoordinator.Snapshot(device, 0, graph, new IslandClock.Snapshot(400, 400, 0, 100),
                Optional.of(result), "FULL");
    }

    private static WorldTopologyLedger.Registration registration(PhysicalFluidTopology.Device device){return new WorldTopologyLedger.Registration(device,FluidDeviceSpec.water(),1);}

    @Test void acceptedPortVolumesAreRatesAtTheSameDensityAsTheirMassFlow(){
        var state=water(310,200000);var node=new PassiveNetwork.Reservoir(10,0,state);var source=source(Map.of(),null,Map.of(),Map.of());
        var publicState=FluidView.State.from(state,state.volume());
        for(double flow:new double[]{-3,0,7}){
            var port=HeatPresentation.port("OUTLET",node,flow,source);assertEquals(flow,port.massFlow());
            assertEquals(Math.abs(flow)*state.volume()/publicState.mass(),Arrays.stream(port.phaseVolumes()).sum(),1e-10,"Volume rate must not be the node inventory");
            double mass=0;var n=port.phaseMoles();var weights=model.molecularWeights();for(var phase:n)for(int c=0;c<phase.length;c++)mass+=phase[c]*weights[c];assertEquals(Math.abs(flow),mass,1e-10);
        }
    }
    /**
     * An air cooler's ports are its inlet node and its outlet junction at its own pipe's flow: their temperatures, and phases
     * whose mass per second is that flow. Its actuator is its fans, at the share they turn.
     */
    @Test void anAirCoolersPortsAreItsInletNodeAndOutletJunctionAtItsFlow() {
        var unit=new HeatUnit(HeatSides.Unit.AIR_COOLER,HeatSides.Side.PROCESS,DEFINITION.area(),0).withControl(HeatUnit.Control.OFF.withShare(1));
        var island=bay(unit);var graph=island.graph();
        var own=graph.pipes().stream().filter(p->p.id()==PhysicalFluidTopology.sideIdentity(10)).findFirst().orElseThrow();
        double flow=island.lastResult().orElseThrow().averageMassFlows()[graph.pipes().indexOf(own)];
        assertTrue(flow>1,"water flows: "+flow);
        var view=new FluidView.Heat("AIR_COOLER","PROCESS",false,graph.reservoirs().get(own.second()).state().temperature(),-1e6,1.0,1e4,null,null,null,null);
        var shown=HeatPresentation.complete(view,10,unit,own.heat(),source(Map.of(10L,registration(side(10,DEFINITION.passage(),unit))),island,Map.of(),Map.of()));
        assertEquals(List.of("PROCESS_INLET","PROCESS_OUTLET"),shown.ports().stream().map(FluidView.Port::role).toList());
        var inlet=shown.port("PROCESS_INLET");var outlet=shown.port("PROCESS_OUTLET");
        assertEquals(graph.reservoirs().get(own.first()).state().temperature(),inlet.temperature(),1e-12);
        assertEquals(graph.reservoirs().get(own.second()).state().temperature(),outlet.temperature(),1e-12);
        assertTrue(inlet.temperature()>outlet.temperature()+5,"the bay cools the water");
        double[] w=model.molecularWeights();
        for(var p:List.of(inlet,outlet)) {
            assertEquals(flow,p.massFlow(),1e-12);
            double mass=0;var n=p.phaseMoles();for(var phase:n)for(int c=0;c<phase.length;c++)mass+=phase[c]*w[c];
            assertEquals(flow,mass,1e-9*flow,"the port's phases carry its flow");
        }
        assertEquals("louvers",shown.actuator());assertEquals(1.0,shown.effort(),"full fans: all the air");assertEquals(((AirCooled)own.heat()).limit().name(),shown.limit());
        assertNull(shown.lines(),"an air cooler has no lines");
    }

    @Test void fittedSidePublishesItsExactTieInSamplesAndSeparateNozzleSamplesFromEitherMenu() {
        var policy=EquipmentShape.ExchangerBypass.TUBE_PAIRED;
        var trim=new HeatUnit.Control(HeatUnit.Mode.OFF,0,0,.2);
        var tube=new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.TUBE,100,11).withExchangerBypass(policy).withTrim(trim);
        var shell=new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.SHELL,100,10).withExchangerBypass(policy);
        var registrations=Map.of(10L,registration(side(10,STUB,tube)),11L,registration(side(11,STUB,shell)));
        var nodes=List.of(
                new PassiveNetwork.Reservoir(10,0,water(300,140_000)),
                new PassiveNetwork.Reservoir(70,0,water(360,120_000)),
                new PassiveNetwork.Reservoir(30,0,water(298,150_000)),
                new PassiveNetwork.Reservoir(36,0,water(348,110_000)),
                new PassiveNetwork.Reservoir(31,0,water(298,148_000)),
                new PassiveNetwork.Reservoir(1,0,water(297,155_000)),
                new PassiveNetwork.Reservoir(2,0,water(290,100_000)),
                new PassiveNetwork.Reservoir(32,0,water(298,148_000)));
        var always=new FlowControl.Passive();
        var graph=new PassiveNetwork(nodes,List.of(
                new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(10),0,1,List.of(STUB),always),
                new PassiveNetwork.Pipe(90,5,2,List.of(STUB),always),
                new PassiveNetwork.Pipe(91,6,3,List.of(STUB),always),
                new PassiveNetwork.Pipe(92,4,3,List.of(STUB),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,2,new UUID(1,2),0)),
                new PassiveNetwork.Pipe(93,7,0,List.of(STUB),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,8,new UUID(1,3),0))));
        var tubes=fittedInterval(graph,new double[]{8,10,-10,2,8});
        var shells=furnaceInterval(11,5,12,410);
        var tubeHeat=new FluidView.Heat("EXCHANGER","TUBE",true,360,0,null,null,null,null,null,0.0);
        var shellHeat=new FluidView.Heat("EXCHANGER","SHELL",true,430,0,null,null,null,null,null,0.0);
        var branches=Map.of(10L,new ExchangerTrim(30,WEST,36,EAST,31,true,32));
        // Both compiled legs run into their tee; their signs in the publication still follow their nominal feed/product directions.
        var views=Map.of(30L,List.of(new PhysicalFluidTopology.View(0,90,true,1,EAST)),
                36L,List.of(new PhysicalFluidTopology.View(0,91,true,1,WEST)));
        var source=sourceBySide(registrations,Map.of(10L,tubes,11L,shells),Map.of(),Map.of(),branches,views);
        var fromTube=HeatPresentation.complete(tubeHeat,10,tube,null,source).exchanger();
        var fromShell=HeatPresentation.complete(shellHeat,11,shell,null,source).exchanger();
        for(var measured:List.of(fromTube,fromShell)) {
            assertEquals(trim,measured.trim());
            assertEquals(10,measured.tube().inlet().massFlow());
            assertEquals(10,measured.tube().outlet().massFlow());
            assertEquals(348,measured.tube().outlet().temperature(),1e-8);
            assertEquals(110_000,measured.tube().outlet().pressure(),.01);
            assertEquals(360,measured.tube().nozzleOutlet().temperature(),1e-8);
            assertEquals(8,measured.tube().nozzleOutlet().massFlow());
            assertEquals(2,measured.tube().bypassFlow());
            assertEquals(.2,measured.tube().bypassShare());
            assertEquals(1,measured.tube().valvePosition());
            assertEquals(1,measured.tube().exchangerValvePosition());
            assertNull(measured.shell().exchangerValvePosition());
            assertEquals("FULLY_OPEN",measured.tube().trimStatus());
            assertEquals(12,measured.shell().inlet().massFlow());
            assertEquals(430,measured.shell().outlet().temperature(),1e-8);
        }
        var reversed=fittedInterval(graph,new double[]{-8,-10,10,-2,-8});
        var reverseSource=sourceBySide(registrations,Map.of(10L,reversed),Map.of(),Map.of(),branches,views);
        var backward=HeatPresentation.complete(tubeHeat,10,tube,null,reverseSource).exchanger().tube();
        assertEquals("REVERSED",backward.trimStatus());
        assertEquals(-10,backward.inlet().massFlow());
        assertEquals(-2,backward.bypassFlow());
        assertNull(backward.bypassShare());
        var idleSource=sourceBySide(registrations,Map.of(),Map.of(),Map.of(),branches,views);
        var idle=HeatPresentation.complete(tubeHeat,10,tube,null,idleSource).exchanger().tube();
        assertEquals("UNAVAILABLE",idle.trimStatus());
        assertNull(idle.outlet());
        assertNull(idle.heatWatt());
    }

    private static IslandCoordinator.Snapshot fittedInterval(PassiveNetwork graph,double[] flows) {
        var result=new PassiveIntervalSolver.Result(graph,5,flows,1,0,0,List.of(),Map.of(),
                List.of(FlowControl.Mode.PASSIVE,FlowControl.Mode.PASSIVE,FlowControl.Mode.PASSIVE,FlowControl.Mode.VALVE_OPEN,FlowControl.Mode.VALVE_OPEN),
                new double[flows.length],flows,List.of());
        return new IslandCoordinator.Snapshot(10,0,graph,new IslandClock.Snapshot(400,400,0,100),Optional.of(result),"FULL");
    }

}
