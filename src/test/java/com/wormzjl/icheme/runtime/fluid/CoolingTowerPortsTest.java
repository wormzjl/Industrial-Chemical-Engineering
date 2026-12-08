package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;
import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * WP7 of the steam generation batch, mechanism M2 (the main thread's decision of 2026-12-08): a tower's makeup and blowdown
 * stand on four hidden port devices in its port lane, each a void or a generator behind a converter's valve, planned by
 * {@link PortPlan}. Two meet the basin through inside contacts (the makeup's generator a SPRAY contact, the blowdown's void a
 * LIQUID contact); two face out at their nozzles and meet the player's lines. This premise test plans fixed rates through a
 * stub: no solver file changes, the fill counts the makeup, the blowdown leaves with the basin's tags, nothing holds.
 */
class CoolingTowerPortsTest {
    private static PhysicalFluidTopology.Position at(int x,int y,int z){return new PhysicalFluidTopology.Position(EventPathWorld.DIM,x,y,z);}
    private static PhysicalFluidTopology.Position lane(int x,int y,int z){return at(x,y,z).withLane(PhysicalFluidTopology.PORT_LANE);}
    private static FluidDeviceSpec water(double temperature,double pressure){return new FluidDeviceSpec(1,temperature,pressure,FluidDeviceSpec.water(EventPathWorld.CATALOG).composition());}
    /** A hidden port device (as a converter's): a void or a generator in the port lane of {@code cell}, its one port facing {@code face}. */
    private static long port(EventPathWorld w,PhysicalFluidTopology.Position cell,PhysicalFluidTopology.Direction face,Kind kind,double pressure) {
        long id=w.ledger.nextIdentity();
        var device=PhysicalFluidTopology.Device.builder(id,cell,kind,face,new PipeResistance.Geometry(1,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),FlowControl.ControlValve.converter())
                .ports(List.of(new PhysicalFluidTopology.Port(cell,face,PassiveNetwork.PhasePort.BULK))).build();
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,water(298.15,pressure),0))),id+1,null);
        return id;
    }

    @Test void fourHiddenPortsCarryTheMakeupAndTheBlowdown(){
        var w=new EventPathWorld();w.runTo(20);
        var tower=CoolingTower.induced(8,2,1,1);
        long basin=w.ledger.nextIdentity();double volume=tower.basinVolume();
        // The basin: its spray inlet (north), its outlet (south), and two inside contacts at its node cell: SPRAY east, LIQUID west.
        var ports=List.of(new PhysicalFluidTopology.Port(at(1,0,0),NORTH,PassiveNetwork.PhasePort.SPRAY),new PhysicalFluidTopology.Port(at(1,0,4),SOUTH,PassiveNetwork.PhasePort.LIQUID),
                new PhysicalFluidTopology.Port(at(1,0,1),EAST,PassiveNetwork.PhasePort.SPRAY),new PhysicalFluidTopology.Port(at(1,0,1),WEST,PassiveNetwork.PhasePort.LIQUID));
        var device=PhysicalFluidTopology.Device.builder(basin,at(1,0,1),Kind.RESERVOIR,NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).ports(ports).build();
        var spec=new FluidDeviceSpec(volume,298.15,101325,FluidDeviceSpec.nitrogen(w.catalog).composition(),SlurryFeed.NONE,CoolingTower.BASIN_DEPTH,true,VesselGeometry.prism(volume,CoolingTower.BASIN_DEPTH),tower);
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(basin,new WorldTopologyLedger.Registration(device,spec,0))),basin+1,null);
        // Warm salted return water into the spray inlet.
        var hot=water(310,400000).withContents(Map.of("dissolved_salts",Map.of("Water",5e-4)));
        w.place(1,0,-1,Kind.PIPE,NORTH,.05);w.place(1,0,-2,Kind.GENERATOR,NORTH,hot,.05);
        // The inner pair: the makeup's generator east of the node cell, the blowdown's void west of it.
        long give=port(w,lane(2,0,1),WEST,Kind.GENERATOR,500000),take=port(w,lane(0,0,1),EAST,Kind.VOID,80000);
        // The outer pair: a makeup void facing a player's line east, a blowdown generator facing a line to an outfall.
        long makeupIn=port(w,lane(6,0,1),EAST,Kind.VOID,80000);
        w.place(7,0,1,Kind.PIPE,EAST,.05);w.place(8,0,1,Kind.GENERATOR,EAST,water(290,300000),.05);
        long blowdownOut=port(w,lane(6,0,4),EAST,Kind.GENERATOR,500000);
        w.place(7,0,4,Kind.PIPE,EAST,.05);w.place(8,0,4,Kind.VOID,EAST,water(298.15,101325),.05);
        double makeupRate=1,blowdownRate=.4,outerRate=.8;
        var booked=new HashMap<Long,double[]>();var tagged=new HashMap<Long,Double>();
        var stub=new IslandCoordinator.Ports() {
            public boolean ready(long island,PassiveNetwork graph,long start){return true;}
            public Map<Long,PortPlan> plans(long island,PassiveNetwork graph,IslandClock.Slice slice) {
                var plans=new HashMap<Long,PortPlan>();
                for(var node:graph.reservoirs()) {
                    long id=node.id();
                    if(id==give)plans.put(id,new PortPlan(id,id,makeupRate,0,null));
                    else if(id==take)plans.put(id,new PortPlan(id,id,blowdownRate,0,null));
                    else if(id==makeupIn||id==blowdownOut)plans.put(id,new PortPlan(id,id,outerRate,0,null));
                }
                return plans;
            }
            public void booked(long island,PassiveNetwork graph,long start,long end,PassiveIntervalSolver.Result result) {
                for(var b:result.boundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE&&(b.nodeId()==give||b.nodeId()==take||b.nodeId()==makeupIn||b.nodeId()==blowdownOut)) {
                    var sum=booked.computeIfAbsent(b.nodeId(),k->new double[2]);double kg=0;var n=b.moles();var mw=w.coordinator.model(island).molecularWeights();
                    for(int i=0;i<n.length;i++)kg+=n[i]*mw[i];sum[0]+=kg;sum[1]+=(end-start);
                }
                for(var b:result.tagBoundaries())if(b.nodeId()==take){double s=0;for(var row:b.kg().kg())for(double v:row)s+=v;tagged.merge(take,s,Double::sum);}
            }
        };
        w.coordinator.ports(IslandCoordinator.Ports.both(w.cut,stub));
        w.runTo(2400);
        w.assertKeptUp("four hidden ports");
        var snapshot=w.coordinator.observe(w.registry.owner(basin));var rates=snapshot.lastResult().orElseThrow().towers().get(basin);
        System.out.println("WP7_PORTS rates="+rates+" booked="+booked.entrySet().stream().map(e->e.getKey()+"="+Arrays.toString(e.getValue())).toList()+" tags="+tagged);
        // The makeup's generator meets the basin by a SPRAY port, so TowerExchange.stream sums it with the return.
        var graph=snapshot.graph();int node=-1,donor=-1;for(int i=0;i<graph.reservoirs().size();i++){if(graph.reservoirs().get(i).id()==basin)node=i;if(graph.reservoirs().get(i).id()==give)donor=i;}
        int sprays=0;boolean fromGive=false;for(var pipe:graph.pipes())if((pipe.first()==node||pipe.second()==node)&&pipe.portAt(node)==PassiveNetwork.PhasePort.SPRAY){sprays++;if(pipe.first()==donor||pipe.second()==donor)fromGive=true;}
        assertEquals(2,sprays,"the return and the makeup reach the fill");assertTrue(fromGive,"the makeup's generator meets the basin directly by its SPRAY contact");
        for(long id:new long[]{give,take,makeupIn,blowdownOut})assertTrue(booked.containsKey(id),"port "+id+" booked");
        assertTrue(Math.abs(booked.get(give)[0])>0&&Math.abs(booked.get(take)[0])>0,"the inner pair moves water");
        assertTrue(rates.inletFlow()>makeupRate*.5,"the fill counts the makeup with the return: "+rates.inletFlow());
        assertTrue(tagged.getOrDefault(take,0.)>0,"the blowdown takes the basin's salts");
    }
}
