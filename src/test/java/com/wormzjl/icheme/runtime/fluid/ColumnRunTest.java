package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import com.wormzjl.icheme.science.plant.column.Condition;
import com.wormzjl.icheme.science.plant.column.DriftBands;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.science.plant.column.SplitTable;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import java.util.*;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A running column in the network (batch 2026-10-28-column-operation, C4, plan 4.3, 4.4, 5 and 9): its feed port takes
 * what its valve passes, each cycle splits what it took into the products' accounts, and the outlet port gives the
 * product into the downstream line, never more than its account holds; every component the column took is in its
 * accounts or downstream, exactly.
 */
class ColumnRunTest {
    /** The ports' bookings, summed by port node, beside the column's own. */
    static final class Counting implements IslandCoordinator.Ports {
        final IslandCoordinator.Ports inner;final Map<Long,double[]> moles=new HashMap<>();final Map<Long,Double> heat=new HashMap<>(),solids=new HashMap<>(),energy=new HashMap<>();
        /** A condenser's read as before U2: no heat rate for a valve. */
        boolean before;
        /** The world list the counts lie on, and the islands whose own lists their boundaries lie on (V2). */
        final com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics world;final IslandCoordinator islands;
        Counting(IslandCoordinator.Ports inner,EventPathWorld w){this.inner=inner;world=w.model;islands=w.coordinator;}
        public boolean ready(long island,PassiveNetwork graph,long start){return inner.ready(island,graph,start);}
        public Map<Long,PortPlan> plans(long island,PassiveNetwork graph,IslandClock.Slice slice){return inner.plans(island,graph,slice);}
        public com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Read heatRead(long side,long partner,long start,double seconds,double transit) {
            var read=inner.heatRead(side,partner,start,seconds,transit);
            if(read!=null)reads.computeIfAbsent(side,k->new ArrayList<>()).add(new double[]{start,seconds,transit,read.transitDue(),read.heatRate()});
            return before&&read!=null&&read.ceiling()>0?com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Read.column(read.transitDue(),read.partnerSeconds(),read.ceiling()):read;
        }
        /** Each side's reads: start tick, seconds, the transit given, the heat due handed over, the heat rate asked (F2). */
        final Map<Long,List<double[]>> reads=new HashMap<>();
        /** Each HEAT node's bookings by commit: start tick, end tick, J (F2). */
        final Map<Long,List<double[]>> slices=new HashMap<>();
        /** Each side's heat as it stood after each commit, by the commit's end tick (batch 2026-11-23-column-fence-lag). */
        final Map<Long,TreeMap<Long,Double>> heatAt=new HashMap<>();
        public void booked(long island,PassiveNetwork graph,long start,long end,PassiveIntervalSolver.Result result) {
            for(var b:result.boundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.HEAT){slices.computeIfAbsent(b.nodeId(),k->new ArrayList<>()).add(new double[]{start,end,b.totalEnergyJoule()});heat.merge(b.nodeId(),b.totalEnergyJoule(),Double::sum);heatAt.computeIfAbsent(b.nodeId(),k->new TreeMap<>()).put(end,heat.get(b.nodeId()));}
            for(var b:result.boundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE){var sum=moles.computeIfAbsent(b.nodeId(),id->new double[world.componentCount()]);var n=IslandSets.amounts(b.moles(),islands.model(island),world);for(int i=0;i<n.length;i++)sum[i]+=n[i];solids.merge(b.nodeId(),b.solids().massKg(),Double::sum);energy.merge(b.nodeId(),b.totalEnergyJoule(),Double::sum);}
            inner.booked(island,graph,start,end,result);
        }
        public void decide(){inner.decide();}
    }
    private static PhysicalFluidTopology.Device port(long id,int x,Kind kind,Direction toward,PipeResistanceGeometry g){return port(id,x,0,kind,toward,g);}
    private static PhysicalFluidTopology.Device port(long id,int x,int z,Kind kind,Direction toward,PipeResistanceGeometry g) {
        var at=new PhysicalFluidTopology.Position(EventPathWorld.DIM,x,64,z,PhysicalFluidTopology.PORT_LANE);
        return PhysicalFluidTopology.Device.builder(id,at,kind,toward,g.geometry,new FlowControl.Passive()).ports(List.of(new PhysicalFluidTopology.Port(at,toward,PassiveNetwork.PhasePort.BULK))).build();
    }
    /** A heat side from x = 2 to 4 along row {@code z}. */
    private static PhysicalFluidTopology.Device heatSide(long id,int z,com.wormzjl.icheme.science.fluid.network.PipeResistance.Geometry passage,HeatUnit heat) {
        var in=new PhysicalFluidTopology.Position(EventPathWorld.DIM,2,64,z);var out=new PhysicalFluidTopology.Position(EventPathWorld.DIM,4,64,z);
        var ports=List.of(new PhysicalFluidTopology.Port(in,Direction.WEST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.INLET),new PhysicalFluidTopology.Port(out,Direction.EAST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.OUTLET));
        return PhysicalFluidTopology.Device.builder(id,in,Kind.HEAT_SIDE,Direction.NORTH,passage,new FlowControl.Passive()).ports(ports).heat(heat).build();
    }
    private record PipeResistanceGeometry(com.wormzjl.icheme.science.fluid.network.PipeResistance.Geometry geometry) {}
    private static double sum(double[] n){double s=0;for(double v:n)s+=v;return s;}

    private record Rig(EventPathWorld world,ColumnOperation ops,Counting counting,long unit,long feed,long product,long tank,long steamSource,long waterSource,long tube,long shell,long waterValve,
                       long utilitySource,long utilityTube,long utilityShell,long utilityValve,long fanSide,long motor,ElectricStores stores,ShaftTrains shafts,long source){}
    /** A 3 bar nitrogen feed line into a feed port, a distillate port out to a tank, a table sending everything to the distillate; jobs taking {@code lag} ticks. */
    private Rig rig(int lag){return rig(lag,null);}
    private Rig rig(int lag,Fake solves){return rig(lag,solves,false,false);}
    private Rig rig(int lag,Fake solves,boolean steam,boolean blocked){return rig(lag,solves,steam,blocked,false);}
    /**
     * The rig with its tables from {@code solves}, or installed at once where null; with {@code steam}, a 450 K steam line into
     * a steam port at 0.2 mol per mol of feed; with {@code blocked}, nothing downstream of the product valve; with
     * {@code condenser}, a water-cooled condenser: a 3 bar cooling-water line through its tubes, its shell held by the column.
     */
    private Rig rig(int lag,Fake solves,boolean steam,boolean blocked,boolean condenser) {
        var world=new EventPathWorld();world.lag=lag;var model=world.model;int m=model.componentCount();
        if(!Double.isNaN(steamKettle))world.boilers();
        var n2=EventPathWorld.nitrogen().composition();
        var water=new double[m];water[m-1]=1;
        boolean liquid=pumped||feedSolids!=SlurryFeed.NONE;
        long generator,feedValve;
        if(preheat){
            // The feed line through the pumparound cooler's tubes on row 20 (W0 of batch 2026-11-23-column-fence-lag): its valve
            // at x = 6 and the feed port at x = 7 behind the exchanger.
            generator=world.place(0,64,20,Kind.GENERATOR,Direction.EAST,new FluidDeviceSpec(1,feedTemperature,300000,n2),.05);
            world.place(1,64,20,Kind.PIPE,Direction.EAST,lineBore);world.place(5,64,20,Kind.PIPE,Direction.EAST,lineBore);
            feedValve=world.place(6,64,20,Kind.VALVE,Direction.EAST,FluidDeviceSpec.nitrogen(world.catalog),lineBore);
        } else {
            generator=liquid?world.place(0,64,0,Kind.GENERATOR,Direction.EAST,new FlowControl.Passive(),new FluidDeviceSpec(1,300,300000,water,feedSolids),.05):world.place(0,64,0,Kind.GENERATOR,Direction.EAST,new FluidDeviceSpec(1,feedTemperature,300000,n2),.05);
            if(pumped)world.place(1,64,0,Kind.PUMP,Direction.EAST,new FlowControl.Pump(.01,500000),null,.05);else world.place(1,64,0,Kind.PIPE,Direction.EAST,lineBore);
            feedValve=world.place(2,64,0,Kind.VALVE,Direction.EAST,FluidDeviceSpec.nitrogen(world.catalog),lineBore);
        }
        long productValve=world.place(11,64,0,Kind.VALVE,Direction.EAST,FluidDeviceSpec.nitrogen(world.catalog),lineBore),tank=0,steamSource=0,steamValve=0;
        if(!blocked){
            world.place(12,64,0,Kind.PIPE,Direction.EAST,productBore);
            if(!Double.isNaN(secondValve))world.place(13,64,0,Kind.PIPE,Direction.EAST,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,secondValve,new UUID(1,2),1),null,productBore);
            tank=openOutlet?world.place(Double.isNaN(secondValve)?13:14,64,0,Kind.VOID,Direction.EAST,new FluidDeviceSpec(1,300,150000,n2),.05)
                    :world.place(Double.isNaN(secondValve)?13:14,64,0,Kind.RESERVOIR,Direction.EAST);
        }
        long waterSource=0,waterValve=0;
        // One cooling-water line a condenser shell, each on its own row (S3b: shells in parallel); with a bore for the
        // water valve, a flow station on the first shell's return (its valve between two pipes), which the column sets (U2).
        for(int k=0;condenser&&k<shells;k++){long source=world.place(0,64,4+8*k,Kind.GENERATOR,Direction.EAST,new FluidDeviceSpec(1,waterTemperature,waterPressure,water),.05);if(k==0)waterSource=source;
            world.place(1,64,4+8*k,Kind.PIPE,Direction.EAST,.05);world.place(5,64,4+8*k,Kind.PIPE,Direction.EAST,.05);int end=6;
            if(k==0&&!Double.isNaN(waterValveBore)){waterValve=world.place(6,64,4,Kind.VALVE,Direction.EAST,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,.05,new UUID(5,5),1),null,waterValveBore);world.place(7,64,4,Kind.PIPE,Direction.EAST,.05);end=8;}
            world.place(end,64,4+8*k,Kind.VOID,Direction.EAST,new FluidDeviceSpec(1,300,200000,water),.05);}
        // A reboiler's heating or a pumparound cooler's water (W4): one line on row 20 through an exchanger's tubes, its shell held by the column.
        long utilitySource=preheat?generator:0,utilityValve=0;
        if(utility!=null&&!preheat&&!kettle){utilitySource=world.place(0,64,20,Kind.GENERATOR,Direction.EAST,new FluidDeviceSpec(1,utilityTemperature,utilityPressure,water),.05);
            world.place(1,64,20,Kind.PIPE,Direction.EAST,utilityBore);world.place(5,64,20,Kind.PIPE,Direction.EAST,utilityBore);int end=6;
            // With a bore for its valve, a flow station on the return the column sets (W4: a reboiler's tubes in the COLUMN mode).
            if(!Double.isNaN(utilityValveBore)){utilityValve=world.place(6,64,20,Kind.VALVE,Direction.EAST,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,.05,new UUID(6,6),1),null,utilityValveBore);world.place(7,64,20,Kind.PIPE,Direction.EAST,.05);end=8;}
            world.place(end,64,20,Kind.VOID,Direction.EAST,new FluidDeviceSpec(1,300,200000,water),.05);}
        // The steam line is sized for its 0.1 mol/s (1 cm): a 5 cm valve regulating 6 g/s from 3 to 1.5 bar holds its island (README, open items).
        if(steam){steamSource=world.place(0,64,2,Kind.GENERATOR,Direction.EAST,new FluidDeviceSpec(1,450,300000,water),.05);world.place(1,64,2,Kind.PIPE,Direction.EAST,.01);steamValve=world.place(2,64,2,Kind.VALVE,Direction.EAST,FluidDeviceSpec.nitrogen(world.catalog),.01);}
        if(ejector){motiveSource=world.place(0,64,36,Kind.GENERATOR,Direction.EAST,new FluidDeviceSpec(1,520,1e6,water),.05);world.place(1,64,36,Kind.PIPE,Direction.EAST,.05);motiveValve=world.place(2,64,36,Kind.VALVE,Direction.EAST,FluidDeviceSpec.nitrogen(world.catalog),.05);}
        var ops=new ColumnOperation(world.ledger,world.registry,world.coordinator,model);var counting=new Counting(ops,world);
        world.coordinator.ports(world.boilers==null?counting:IslandCoordinator.Ports.both(counting,IslandCoordinator.Ports.both(world.cut,world.boilers)));
        world.runTo(40);
        // Start: a feed port inside the feed valve, a distillate port inside the product valve.
        long unit=world.ledger.reserve(1);long feed=world.ledger.nextIdentity(),product=feed+1,steamPort=feed+2,tube=condenser?feed+3:0,shell=condenser?feed+4:0;
        var tubes=new ArrayList<Long>();for(int k=0;condenser&&k<shells;k++)tubes.add(feed+3+2*k);
        var g=new PipeResistanceGeometry(world.registry.registrations().get(feedValve).device().geometry());
        long utilityTube=utility==null?0:feed+3+2L*tubes.size(),utilityShell=utility==null?0:utilityTube+1;
        boolean pumparound=utility==Utility.PUMPAROUND;
        var setpoints=new Setpoints(feedRate,feedRate,330,1,utility==Utility.REBOILER?reboilerPerFeed:0,steam?new double[]{.2}:new double[0],new double[0],pumparound?new double[]{-pumparoundPerFeed}:new double[0]);
        var stations=new ArrayList<>(List.of(new ColumnUnit.Station(Port.FEED,0,feed,feedValve,Account.empty(m)),new ColumnUnit.Station(productPort,0,product,productValve,Account.empty(m))));
        if(steam)stations.add(new ColumnUnit.Station(Port.STEAM,0,steamPort,steamValve,Account.empty(m)));
        // The utility sides as a Start after W4 finds them; none where the unit was saved before them.
        var utilities=utility==null||!utilitySaved?ColumnUnit.Utilities.NONE:pumparound?new ColumnUnit.Utilities(List.of(),List.of(List.of(utilityTube))):new ColumnUnit.Utilities(List.of(utilityTube),List.of());
        var edits=new ArrayList<>(List.of(new WorldTopologyLedger.Edit(feed,new WorldTopologyLedger.Registration(preheat?port(feed,7,20,Kind.VOID,Direction.WEST,g):port(feed,3,Kind.VOID,Direction.WEST,g),new FluidDeviceSpec(1,330,150000,n2),0)),
                new WorldTopologyLedger.Edit(product,new WorldTopologyLedger.Registration(port(product,10,Kind.GENERATOR,Direction.EAST,g),new FluidDeviceSpec(1,330,250000,n2),0))));
        if(steam)edits.add(new WorldTopologyLedger.Edit(steamPort,new WorldTopologyLedger.Registration(port(steamPort,3,2,Kind.VOID,Direction.WEST,g),new FluidDeviceSpec(1,420,150000,n2),0)));
        long last=steamPort;
        for(long t:tubes) {
            long s=t+1;int z=4+8*(int)((t-tube)/2);last=s;
            var passage=com.wormzjl.icheme.science.equipment.HeatSides.tubePassage(.5,3);double area=com.wormzjl.icheme.science.equipment.design.UnitRatings.tubeSurface(.5,3);
            edits.add(new WorldTopologyLedger.Edit(t,new WorldTopologyLedger.Registration(heatSide(t,z,passage,new HeatUnit(com.wormzjl.icheme.science.equipment.HeatSides.Unit.EXCHANGER,com.wormzjl.icheme.science.equipment.HeatSides.Side.TUBE,area,s)),new FluidDeviceSpec(1,300,300000,water),0)));
            edits.add(new WorldTopologyLedger.Edit(s,new WorldTopologyLedger.Registration(heatSide(s,z+4,passage,new HeatUnit(com.wormzjl.icheme.science.equipment.HeatSides.Unit.EXCHANGER,com.wormzjl.icheme.science.equipment.HeatSides.Side.SHELL,area,t)).withSuspendedBy(unit),FluidDeviceSpec.nitrogen(world.catalog),0)));
        }
        if(utility!=null) {
            var passage=com.wormzjl.icheme.science.equipment.HeatSides.tubePassage(.5,3);double area=utilityArea*com.wormzjl.icheme.science.equipment.design.UnitRatings.tubeSurface(.5,3);
            // A stand-in boiler unit's shell (WP6): a side outside the column, its partner held inside, in no island (held by no unit of its own).
            if(!Double.isNaN(steamKettle)||reboilerKettle) {
                // A kettle on the pumparound (WP6): its shell (a reservoir partnered with its tubes) the pumparound's side outside
                // the column, its tubes held by the column. In steam service (joined) the shell is a boiler unit, with its boiler
                // facts (KettleHeat's); built for a reboiler it has none.
                double kettleArea=KettleSteamTest.AREA;var geometry=com.wormzjl.icheme.science.equipment.HeatSides.kettleShell(KettleSteamTest.BUNDLE,KettleSteamTest.TUBES);
                var node=new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,64,KETTLE_Z);
                var shellDevice=PhysicalFluidTopology.Device.builder(utilityTube,node,Kind.RESERVOIR,Direction.NORTH,new com.wormzjl.icheme.science.fluid.network.PipeResistance.Geometry(1,.05,com.wormzjl.icheme.science.fluid.network.PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive())
                        .ports(List.of(new PhysicalFluidTopology.Port(node,Direction.WEST,PassiveNetwork.PhasePort.BULK),new PhysicalFluidTopology.Port(node,Direction.NORTH,PassiveNetwork.PhasePort.VAPOR),new PhysicalFluidTopology.Port(node,Direction.SOUTH,PassiveNetwork.PhasePort.LIQUID)))
                        .heat(new HeatUnit(com.wormzjl.icheme.science.equipment.HeatSides.Unit.KETTLE,com.wormzjl.icheme.science.equipment.HeatSides.Side.SHELL,kettleArea,utilityShell)).build();
                var spec=new FluidDeviceSpec(geometry.capacity(),298.15,101325,FluidDeviceSpec.nitrogen(world.catalog).composition(),SlurryFeed.NONE,geometry.height(),false,geometry,null);
                if(!Double.isNaN(steamKettle))spec=spec.withBoiler(new FluidDeviceSpec.Boiler(kettleArea,0,FluidDeviceSpec.Heater.PROCESS,steamKettle,KettleSteamTest.TDS,true));
                edits.add(new WorldTopologyLedger.Edit(utilityTube,new WorldTopologyLedger.Registration(shellDevice,spec,0)));
                edits.add(new WorldTopologyLedger.Edit(utilityShell,new WorldTopologyLedger.Registration(heatSide(utilityShell,24,com.wormzjl.icheme.science.equipment.HeatSides.tubePassage(KettleSteamTest.BUNDLE,KettleSteamTest.TUBES),
                        new HeatUnit(com.wormzjl.icheme.science.equipment.HeatSides.Unit.KETTLE,com.wormzjl.icheme.science.equipment.HeatSides.Side.TUBE,kettleArea,utilityTube)).withSuspendedBy(unit),FluidDeviceSpec.nitrogen(world.catalog),0)));
            } else {
            var outside=heatSide(utilityTube,20,passage,new HeatUnit(com.wormzjl.icheme.science.equipment.HeatSides.Unit.EXCHANGER,com.wormzjl.icheme.science.equipment.HeatSides.Side.TUBE,area,utilityShell));
            edits.add(new WorldTopologyLedger.Edit(utilityTube,new WorldTopologyLedger.Registration(kettle?outside.withSuspendedBy(STAND_IN_HOLDER):outside,
                    preheat?new FluidDeviceSpec(1,feedTemperature,300000,n2):new FluidDeviceSpec(1,utilityTemperature,utilityPressure,water),0)));
            edits.add(new WorldTopologyLedger.Edit(utilityShell,new WorldTopologyLedger.Registration(heatSide(utilityShell,24,passage,new HeatUnit(com.wormzjl.icheme.science.equipment.HeatSides.Unit.EXCHANGER,com.wormzjl.icheme.science.equipment.HeatSides.Side.SHELL,area,utilityTube)).withSuspendedBy(unit),FluidDeviceSpec.nitrogen(world.catalog),0)));
            }
            last=utilityShell;
        }
        // The air condenser's bank as a powered member (W5): its process side, held, with four fans on its electric store.
        long fanSide=0;var members=ColumnUnit.Members.NONE;
        if(fanMember){fanSide=last+1;last=fanSide;members=new ColumnUnit.Members(List.of(fanSide),List.of(),List.of());
            var passage=com.wormzjl.icheme.science.equipment.HeatSides.tubePassage(.5,3);
            edits.add(new WorldTopologyLedger.Edit(fanSide,new WorldTopologyLedger.Registration(heatSide(fanSide,28,passage,new HeatUnit(com.wormzjl.icheme.science.equipment.HeatSides.Unit.AIR_COOLER,com.wormzjl.icheme.science.equipment.HeatSides.Side.PROCESS,airSurface,0).withFans(4)).withSuspendedBy(unit),FluidDeviceSpec.nitrogen(world.catalog),0)));}
        // The reflux pump as a powered member (W5): a held casing on 10 L/s at 50 m, driven by an 11 kW motor through one shaft.
        long pump=0,motor=0;
        if(pumpMember){pump=last+1;last=pump;members=liftedPort==null?new ColumnUnit.Members(members.fans(),List.of(pump),List.of()):new ColumnUnit.Members(members.fans(),List.of(),List.of(),List.of(new ColumnUnit.ProductPump(liftedPort,0,List.of(pump))));
            var in=new PhysicalFluidTopology.Position(EventPathWorld.DIM,2,64,32);var out=new PhysicalFluidTopology.Position(EventPathWorld.DIM,4,64,32);
            var ports=List.of(new PhysicalFluidTopology.Port(in,Direction.WEST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.SUCTION),new PhysicalFluidTopology.Port(out,Direction.EAST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.DISCHARGE));
            var casing=PhysicalFluidTopology.Device.builder(pump,in,Kind.PUMP,Direction.EAST,com.wormzjl.icheme.science.equipment.HeatSides.tubePassage(.5,3),new FlowControl.Machine(REFLUX_PUMP,1,true)).ports(ports).build();
            edits.add(new WorldTopologyLedger.Edit(pump,new WorldTopologyLedger.Registration(casing.withSuspendedBy(unit),FluidDeviceSpec.nitrogen(world.catalog),0)));}
        // The ejector, held, and its motive port inside its valve.
        if(ejector){
            motivePort=last+1;long held=last+2;last=held;
            stations.add(new ColumnUnit.Station(Port.MOTIVE,0,motivePort,motiveValve,Account.empty(m)));
            edits.add(new WorldTopologyLedger.Edit(motivePort,new WorldTopologyLedger.Registration(port(motivePort,3,36,Kind.VOID,Direction.WEST,g),new FluidDeviceSpec(1,450,com.wormzjl.icheme.science.machine.SteamEjector.LEAST_MOTIVE,n2),0)));
            var in=new PhysicalFluidTopology.Position(EventPathWorld.DIM,10,64,40);
            var ports=List.of(new PhysicalFluidTopology.Port(in,Direction.WEST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.SUCTION),
                    new PhysicalFluidTopology.Port(in,Direction.EAST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.DISCHARGE),
                    new PhysicalFluidTopology.Port(new PhysicalFluidTopology.Position(EventPathWorld.DIM,10,65,40),Direction.UP,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.INLET));
            var unitDevice=PhysicalFluidTopology.Device.builder(held,in,Kind.EJECTOR,Direction.EAST,com.wormzjl.icheme.science.equipment.HeatSides.tubePassage(.5,3),new FlowControl.Ejector(new com.wormzjl.icheme.science.machine.SteamEjector(.05))).ports(ports).build();
            edits.add(new WorldTopologyLedger.Edit(held,new WorldTopologyLedger.Registration(unitDevice.withSuspendedBy(unit),FluidDeviceSpec.nitrogen(world.catalog),0)));
            members=new ColumnUnit.Members(members.fans(),members.reflux(),members.pumparounds(),List.of(new ColumnUnit.ProductPump(Port.OFF_GAS,0,List.of(held))));}
        world.ledger.column(new ColumnUnit(unit,new PhysicalFluidTopology.Position(EventPathWorld.DIM,6,70,0),true,setpoints,stations,ColumnUnit.Totals.empty(m),tubes,null,false,airSurface,utilities,members));
        world.registry.submit(edits,last+1,null);
        if(pumpMember){
            motor=world.ledger.reserve(3);var fixed=com.wormzjl.icheme.science.equipment.MachineDuty.Drive.FIXED;var none=com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE;
            java.util.function.IntFunction<PhysicalFluidTopology.Position> cell=k->new PhysicalFluidTopology.Position(EventPathWorld.DIM,40+k,64,40);
            world.ledger.shaft(new ShaftUnit(motor,com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR,cell.apply(0),0,List.of(new ShaftUnit.End(cell.apply(0),1,0,0,true)),0,11e3,2950,2,fixed,ShaftUnit.Settings.DEFAULT,none,null));
            world.ledger.shaft(ShaftUnit.shaft(motor+1,cell.apply(1),0));
            world.ledger.shaft(new ShaftUnit(motor+2,com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CASING,cell.apply(2),0,List.of(new ShaftUnit.End(cell.apply(2),-1,0,0,false)),pump,0,2950,0,fixed,ShaftUnit.Settings.DEFAULT,none,null));
        }
        // The members' power (W5): the world's stores and trains, the config's switch as the rig sets it.
        ElectricStores stores=null;ShaftTrains shafts=null;
        if(!members.none()){stores=new ElectricStores(world.ledger,d->null,world.coordinator,()->new ElectricStores.Settings(2.5,needPower));
            shafts=new ShaftTrains(world.ledger,d->null,world.coordinator);shafts.electric(stores);shafts.host(ShaftTrains.Host.NONE);ops.power(new ColumnPower(world.ledger,stores,shafts));}
        // The water valve's lines complete (U2): the column sets it.
        if(waterValve!=0)world.coordinator.operations(Map.of(PhysicalFluidTopology.sideIdentity(tube),com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Operation.column(waterValve,com.wormzjl.icheme.science.equipment.HeatSides.WATER_RANGE)));
        if(utilityValve!=0)world.coordinator.operations(Map.of(PhysicalFluidTopology.sideIdentity(utilityTube),com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Operation.column(utilityValve,com.wormzjl.icheme.science.equipment.HeatSides.WATER_RANGE)));
        if(solves!=null){solves.model=model;ops.solves(solves);}
        ops.refresh();world.columns=ops;
        if(solves==null){var s=liquid?waterTable(model,setpoints,productPort):table(model,setpoints,setpoints.steamPerFeed(),productPort);var t=s.table();
            // The reboiler's heat or the pumparound's removal in the table, the solved condenser closing the balance with it (W4).
            // A pumparound that preheats the feed gives its heat back with the feed: the products are priced from the feed at its
            // source and the condenser closes on the whole 1 kJ/mol.
            if(utility!=null){double q=setpoints.reboilerPerFeed(),pa=pumparound&&!preheat?-pumparoundPerFeed:0;
                t=new SplitTable(t.axis(),t.products(),q,setpoints.pumparoundsPerFeed(),t.condenserPerFeed()-q-pa,t.reference(),t.held());}
            if(preheat){double h=model.flashTP(feedTemperature,300000,n2.clone(),()->{}).enthalpy()/sum(n2);var rows=s.enthalpy();
                for(int i=0;i<m-1;i++)rows[0][i]=h-1000;s=new ColumnSolve.Solved(t,rows,null,s.solvedCondenser(),"test","");}
            if(waterShare!=1||!Double.isNaN(waterBelow)||productTemperature!=330||airArea.length>0) {
                var p=t.products().getFirst();var products=List.of(new SplitTable.Product(p.port(),p.index(),p.recovery(),productTemperature,p.pressure()));
                t=Double.isNaN(waterBelow)&&airArea.length==0?new SplitTable(t.axis(),products,t.reboilerPerFeed(),t.pumparoundPerFeed(),t.condenserPerFeed(),t.reference(),t.held(),waterShare*t.condenserPerFeed())
                        :new SplitTable(t.axis(),products,t.reboilerPerFeed(),t.pumparoundPerFeed(),t.condenserPerFeed(),t.reference(),t.held(),waterShare*t.condenserPerFeed(),
                                Double.isNaN(waterBelow)?SplitTable.WATER_NEVER:waterBelow,airArea);
            }
            ops.table(unit,t,s.enthalpy());}
        return new Rig(world,ops,counting,unit,feed,product,tank,steamSource,waterSource,tube,shell,waterValve,utilitySource,utilityTube,utilityShell,utilityValve,fanSide,motor,stores,shafts,generator);
    }
    /** A rig's utility line (W4): a reboiler's heating, or the first pumparound's cooler. */
    private enum Utility { REBOILER, PUMPAROUND }
    /** The rig's utility line, or none; its fluid (water), K and Pa; whether its unit names the side (false: a unit saved before W4). */
    /**
     * The rig's pumparound cooled by a stand-in boiler unit (WP6, before WP5's kettle): its outside side registered in no island,
     * the unit's cycle driven by the test ({@link StandIn}), its solves {@link #kettleSolves}.
     */
    private boolean kettle;
    /** The pumparound's side a real kettle in steam service at this drum set, Pa (WP6, joined); NaN: none. */
    private double steamKettle=Double.NaN;
    /** The pumparound's side a kettle built for a reboiler (WP6): its shell, no boiler unit. */
    private boolean reboilerKettle;
    /** The row the joined kettle's shell stands on. */
    private static final int KETTLE_Z=40;
    /** What holds the stand-in's side out of every island: no unit of the rig. */
    private static final long STAND_IN_HOLDER=9_999_999L;
    private Utility utility;private double utilityTemperature=450,utilityPressure=300000,utilityValveBore=Double.NaN,utilityBore=.05,utilityArea=1;private boolean utilitySaved=true;
    /** The rig's reboiler duty and its pumparound's removal, J per mol of feed. */
    private double reboilerPerFeed=400,pumparoundPerFeed=400;
    /** A liquid water feed on the rig's line through a pump, ahead of its boundary valve. */
    private boolean pumped;
    /** The rig's nitrogen feed line runs through the pumparound cooler's tubes, which then preheat the feed (W0 of batch 2026-11-23-column-fence-lag). */
    private boolean preheat;
    /** The rig's condenser shells in parallel, each with its own cooling-water line, and its feed rate, mol/s (S3b). */
    private int shells=1;private double feedRate=.5;
    /** The share of the condenser duty the rig's table gives its cooling water: 1 water-cooled, less an air-then-water condenser's trim. */
    private double waterShare=1;
    /** The temperature below which the rig's table gives a booking difference to the water, K (NaN: the share's default), and its product's, K. */
    private double waterBelow=Double.NaN,productTemperature=330;
    /** The rig's cooling water, K and Pa, and the bore of a valve on its first line the column sets, m (NaN: a plain pipe), U2. */
    private double waterTemperature=300,waterPressure=300000,waterValveBore=Double.NaN;
    /** The rig's air condenser: its bare tube, m² (0: none), and its table's tube per mol/s of feed at each fan step, m² (U2). */
    private double airSurface=0;private double[] airArea=new double[0];
    /** Whether the rig's air condenser bank and its reflux pump are powered members (W5), and the config's {@code machinesNeedPower}. */
    private boolean fanMember,pumpMember;private boolean needPower=true;
    /** The product the rig's pump member lifts out of a column under vacuum (batch 2026-12-22-test-world-vacuum-unit), or null: it is the reflux pump. */
    private Port liftedPort;
    /** A steam ejector as the column's vacuum (batch 2026-12-22-test-world-vacuum-unit): a held ejector of a 0.05 m suction, its motive steam from {@link #motiveSource}, 520 K at 10 bar, through a valve into {@link #motivePort} on row 36. */
    private boolean ejector;private long motiveSource,motivePort,motiveValve;
    /** The rig's reflux pump's law (W5): 10 L/s at 50 m and 70 %, about 7 kW of shaft power at its rating. */
    private static final com.wormzjl.icheme.science.machine.CentrifugalPump REFLUX_PUMP=new com.wormzjl.icheme.science.machine.CentrifugalPump(.01,50,.7);
    /** The bore of the rig's product line and of its feed line and valves, m. */
    private double productBore=.05,lineBore=.05;
    /** A player's flow valve on the rig's product line, kg/s, or NaN for a plain pipe. */
    private double secondValve=Double.NaN;
    /** The rig's nitrogen feed at its source, K; whether its product line ends in a void at 1.5 bar (a long run) rather than a tank. */
    private boolean openOutlet;
    private double feedTemperature=340;
    /** The solids in the rig's feed, and the port its product leaves by. */
    private SlurryFeed feedSolids=SlurryFeed.NONE;private Port productPort=Port.DISTILLATE;
    /** The rig's table for a water feed: everything to the distillate, 1 kJ/mol cooler. */
    private static ColumnSolve.Solved waterTable(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model,Setpoints setpoints,Port port) {
        int m=model.componentCount();var water=new double[m];water[m-1]=1;double h=model.flashTP(300,300000,water.clone(),()->{}).enthalpy();
        var rows=new double[1][m];Arrays.fill(rows[0],h-1000);
        var all=new double[m];Arrays.fill(all,1);var held=new boolean[m];Arrays.fill(held,true);
        var table=new SplitTable(model.components(),List.of(new SplitTable.Product(port,0,all,330,250000)),0,new double[0],-1000,
                new SplitTable.Reference(water,h,30,new double[0],1,setpoints,330,new double[0]),held);
        return new ColumnSolve.Solved(table,rows,null,-1000,"test","");
    }

    @Test void aRunningColumnTakesItsFeedAndGivesItsProductDownstreamConservingEveryComponent() {
        var r=rig(0);var world=r.world();var ops=r.ops();var counting=r.counting();long unit=r.unit(),feed=r.feed(),product=r.product(),tank=r.tank();int m=world.model.componentCount();
        world.runTo(3000);
        var u=world.ledger.column(unit);var totals=u.totals();
        var arrived=counting.moles.getOrDefault(feed,new double[m]);var given=counting.moles.getOrDefault(product,new double[m]);
        assertTrue(totals.taken().total()>40,"the column took its feed at its set rate, 0.5 mol/s from the first cycle's demand on, 150 s: "+totals.taken().total()+" mol, status "+ops.status(unit));
        for(int i=0;i<m;i++) {
            double in=-arrived[i],inlet=u.station(Port.FEED,0).account().moles()[i],taken=totals.taken().moles()[i];
            assertEquals(in,inlet+taken,1e-9*Math.max(1,in),"component "+i+": what arrived is in the feed account or taken");
            double made=totals.produced().moles()[i],outlet=u.station(Port.DISTILLATE,0).account().moles()[i];
            assertEquals(taken,made,1e-9*Math.max(1,taken),"component "+i+": the cycle puts every taken mole in a product");
            assertEquals(made,outlet+given[i],1e-9*Math.max(1,made),"component "+i+": what was made is in the outlet account or downstream");
            assertTrue(outlet>=0);
        }
        var stock=0.0;for(var s:world.coordinator.snapshots())for(var n:s.graph().reservoirs())if(n.id()==tank)stock=sum(n.inventory().moles());
        assertTrue(sum(given)>15&&stock>sum(given)*.5,"the product reached the tank, the outlet filling its buffer toward 60 s of production first: given "+sum(given)+", tank "+stock);
        assertTrue(totals.condenser()<0,"the condenser removed heat: "+totals.condenser());
        assertTrue(world.held.isEmpty(),"no island held: "+world.held);
        assertEquals(0,ops.clamped(),"no account's clamp made moles");
    }
    /**
     * A booking records; the column acts at the decision point after it (batch 2026-11-11-drum-operation-holds, defect 5). A
     * certified island whose horizon passed before its deadline fired (a restored world, a fence released late) materialises
     * to the horizon; a column whose cycle waited behind it used to run that cycle from the island's booking, inside the
     * materialisation, and read the same island through the cycle's tick: the second materialisation ended the certificate the
     * first one still read, and the server stopped (NullPointerException in certifiedStatus).
     */
    @Test void aHorizonPassedBeforeItsDeadlineFiresWithACycleDueBehindIt() {
        var r=rig(0,null,false,false,true);var world=r.world();
        // The condenser's cooling-water island, certified, run to one tick short of its horizon; the ports' islands hold over
        // the last 6000 ticks (once no retry passes a held island the cycles run on past it), so only the water island is waited on.
        long wake=-1;Long water=null;
        while(world.ledger.onlineTick()<4_000_000) {
            water=world.registry.owner(r.waterSource());
            var certified=water==null?Optional.<IslandCoordinator.Certified>empty():world.coordinator.presentation(water).certificate();
            long horizon=certified.map(IslandCoordinator.Certified::horizonTick).orElse(Long.MAX_VALUE);
            if(horizon==Long.MAX_VALUE){world.runTo(world.ledger.onlineTick()+100);continue;}
            if(horizon-world.ledger.onlineTick()<=1){wake=horizon;break;}
            if(horizon-world.ledger.onlineTick()>6000){world.runTo(horizon-6000);continue;}
            world.failing.add(world.registry.owner(r.feed()));world.failing.add(world.registry.owner(r.product()));
            world.runTo(horizon-1);
        }
        assertTrue(wake>0,"the water island certified with a horizon, one tick ahead");
        // Online time passes the horizon and the cycles after it with no pass over due deadlines; one pass then pops the
        // horizon ahead of the cycles.
        while(world.ledger.onlineTick()<wake+r.ops().fence()+ColumnOperation.CYCLE_TICKS+1)world.ledger.tick();
        assertDoesNotThrow(world::tick,"the horizon's materialisation with a cycle due behind it");
        var after=world.coordinator.presentation(water);
        assertTrue(after.clock().committedTick()>=wake,"the water island reached its horizon: "+after.status());
        world.runTo(world.ledger.onlineTick()+1000);
        assertTrue(world.coordinator.presentation(water).clock().committedTick()>wake+r.ops().fence(),"it solves on past the cycle that waited on it");
    }
    /** The islands at {@code r}'s feed, its product and its condenser's water. */
    private static List<Long> neighbours(Rig r){return List.of(r.world().registry.owner(r.feed()),r.world().registry.owner(r.product()),r.world().registry.owner(r.waterSource()));}
    /** Runs {@code r} until every neighbour rests, by {@code latest}. */
    private static void rest(Rig r,long latest,String message) {
        var world=r.world();world.runTo(world.ledger.onlineTick()+200);
        while(!neighbours(r).stream().allMatch(world.coordinator::certified)) {
            assertTrue(world.ledger.onlineTick()<latest,()->message+": "+neighbours(r).stream().map(i->i+" "+world.coordinator.certified(i)+" "+world.coordinator.certificationRefusal(i)).toList());
            world.runTo(world.ledger.onlineTick()+10);
        }
    }
    /** The start of the interval each neighbour's certificate replays: the same for as long as it rests. */
    private static List<Long> resting(Rig r) {
        return neighbours(r).stream().map(i->r.world().coordinator.observe(i).certificate().map(IslandCoordinator.Certified::sinceTick).orElse(-1L)).toList();
    }
    /**
     * A running column's cycles wake a neighbour only where they moved what its plan reads (batch 2026-12-23-engine-rest-rhythm):
     * at a steady feed the feed's, the product's and the condenser water's islands rest over most cycles, which still take the
     * set feed and book every mole and joule. A resting line's flow stands within a thousandth of the column's, so an account
     * drifts by the difference until its plan is a thousandth off, some twenty to a hundred cycles, and that cycle wakes its
     * island. A halved feed wakes the feed's island as of the next cycle's own tick, and the three rest again at the new rate.
     * Before, each cycle woke all three, so none ever rested.
     */
    @Test void aSteadyColumnsNeighboursRestOverItsCyclesAndWakeWhereACycleMovesThem() {
        openOutlet=true;
        var r=rig(0,null,false,false,true);var world=r.world();var ops=r.ops();int m=world.model.componentCount();
        double[] plan={Double.NaN};ops.feedPlans(u->plan[0]);
        rest(r,30_000,"a steady column's neighbours rest");
        double cycleFeed=.5*world.model.time().seconds(ColumnOperation.CYCLE_TICKS),before=world.ledger.column(r.unit()).totals().taken().total();
        long from=ops.run(r.unit()).nextCycle;int[] rested=new int[3];
        for(int c=0;c<200;c++) {
            world.runTo(world.ledger.onlineTick()+ColumnOperation.CYCLE_TICKS);
            var islands=neighbours(r);for(int k=0;k<rested.length;k++)if(world.coordinator.certified(islands.get(k)))rested[k]++;
        }
        assertEquals(200,(ops.run(r.unit()).nextCycle-from)/ColumnOperation.CYCLE_TICKS,"the cycles ran");
        for(int k=0;k<rested.length;k++)assertTrue(rested[k]>=160,"at rest after most of 200 cycles, the feed's, the product's and the water's islands: "+Arrays.toString(rested));
        assertEquals(200*cycleFeed,world.ledger.column(r.unit()).totals().taken().total()-before,1e-3*200*cycleFeed,"at the set feed");
        rest(r,world.ledger.onlineTick()+5_000,"at rest together");var at=resting(r);
        // The set feed halves between two cycles: the feed's island solves again from the next cycle's tick.
        plan[0]=.25;
        long cycle=ops.run(r.unit()).nextCycle,feed=world.registry.owner(r.feed());
        world.runTo(cycle-1);assertEquals(at,resting(r),"nothing wakes before the cycle");
        world.runTo(cycle+1);
        assertFalse(world.coordinator.certified(feed),"the cycle woke the feed's island");
        assertEquals(cycle,world.coordinator.observe(feed).clock().committedTick(),"it solves from the cycle's tick");
        world.runTo(cycle+2000);
        rest(r,cycle+30_000,"they rest again at the new feed");
        before=world.ledger.column(r.unit()).totals().taken().total();
        world.runTo(world.ledger.onlineTick()+20*ColumnOperation.CYCLE_TICKS);
        assertEquals(20*cycleFeed/2,world.ledger.column(r.unit()).totals().taken().total()-before,2e-3*20*cycleFeed/2,"at the halved feed");
        closes(r.counting(),world.ledger.column(r.unit()),r.feed(),r.product(),m);
        double removed=-world.ledger.column(r.unit()).totals().condenser(),water=r.counting().heat.getOrDefault(PhysicalFluidTopology.sideIdentity(r.tube()),0.);
        double owed=world.coordinator.transitAsOf(PhysicalFluidTopology.sideIdentity(r.tube()),PhysicalFluidTopology.sideIdentity(r.shell()),world.ledger.onlineTick());
        assertEquals(removed,water+owed,1e-6*removed,"the water took the condenser's heat or is owed it");
        assertEquals(0,ops.clamped(),"no account's clamp made moles");
        assertTrue(world.held.isEmpty(),"no island held: "+world.held);
    }
    /** What a resting neighbour's plan read is saved with it: a loaded world's cycles leave it at rest as long as the saving world's do, and both book the same bits. */
    @Test void aRestingNeighbourStaysAtRestOverALoad() {
        openOutlet=true;
        var r=rig(0,null,false,false,true);var world=r.world();
        world.runTo(20_000);rest(r,60_000,"the settled neighbours rest");
        // The islands first, as a save reads them: a resting one books its replay up to now into the column's accounts.
        var islands=world.entries();var at=resting(r);
        var saved=FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(world.ledger.snapshot()),world.ledger.onlineTick(),k->world.model);
        var again=new EventPathWorld(1,saved,islands);
        var ops=new ColumnOperation(again.ledger,again.registry,again.coordinator,again.model);
        // The heat in transit is a fact of the world, restored with it.
        world.coordinator.transits().forEach(again.coordinator::transit);
        again.coordinator.ports(ops);ops.refresh();again.columns=ops;
        var loaded=new Rig(again,ops,r.counting(),r.unit(),r.feed(),r.product(),r.tank(),r.steamSource(),r.waterSource(),r.tube(),r.shell(),r.waterValve(),r.utilitySource(),r.utilityTube(),r.utilityShell(),r.utilityValve(),r.fanSide(),r.motor(),r.stores(),r.shafts(),r.source());
        assertEquals(at,resting(loaded),"they rest as saved");
        long cycle=ops.run(r.unit()).nextCycle;double before=again.ledger.column(r.unit()).totals().taken().total();
        for(int c=1;c<=40;c++) {
            long end=world.ledger.onlineTick()+ColumnOperation.CYCLE_TICKS;world.runTo(end);again.runTo(end);
            assertEquals(resting(r),resting(loaded),"the same islands rest in the world that ran on and in the loaded one, "+c+" cycles later");
        }
        assertEquals(40,(ops.run(r.unit()).nextCycle-cycle)/ColumnOperation.CYCLE_TICKS,"the loaded column's cycles ran");
        var ran=world.ledger.column(r.unit()).totals();var reloaded=again.ledger.column(r.unit()).totals();
        assertTrue(reloaded.taken().total()>before,"it took its feed");
        assertArrayEquals(ran.taken().moles(),reloaded.taken().moles(),"both took the same feed");
        assertArrayEquals(ran.produced().moles(),reloaded.produced().moles(),"and made the same products");
        assertEquals(0,ops.clamped(),"no account's clamp made moles");
    }
    /** What the ports carried after Stop was pressed and before their event committed is booked (merge review, finding 4). */
    @Test void aStopBooksWhatItsPortsCarryUntilTheyLeave() {
        var r=rig(0);var world=r.world();var ops=r.ops();var counting=r.counting();long unit=r.unit();int m=world.model.componentCount();
        world.runTo(3000);
        ops.stop(unit,false,edits->world.registry.submit(edits,world.ledger.nextIdentity(),null));
        assertTrue(world.ledger.column(unit).running(),"the unit runs until its ports leave");
        world.runTo(3400);
        var u=world.ledger.column(unit);assertFalse(u.running(),"its ports left: "+ops.status(unit));
        var arrived=counting.moles.getOrDefault(r.feed(),new double[m]);var given=counting.moles.getOrDefault(r.product(),new double[m]);
        for(int i=0;i<m;i++) {
            double in=-arrived[i],inlet=u.station(Port.FEED,0).account().moles()[i],taken=u.totals().taken().moles()[i];
            assertEquals(in,inlet+taken,1e-9*Math.max(1,in),"component "+i+": every arrival is booked");
            assertEquals(u.totals().produced().moles()[i],u.station(Port.DISTILLATE,0).account().moles()[i]+given[i],1e-9*Math.max(1,in),"component "+i+": every gift is debited");
        }
        assertTrue(world.registry.registrations().values().stream().noneMatch(x->x.device().suspendedBy()==unit),"it holds nothing");
    }
    /**
     * An outlet whose account holds only round-off gives nothing (stage 5): its generator stands at its own state and its
     * valve shuts, the residue kept for the next production. A Stop's booking left 1e-17 kg on a full-size column's off-gas,
     * whose valve was planned at 4e-17 kg/s and held its island singular after the next Start. An account of a gram plans a flow.
     */
    @Test void anOutletHoldingOnlyRoundOffGivesNothing() {
        var r=rig(0);var world=r.world();var ops=r.ops();long unit=r.unit();int m=world.model.componentCount();
        world.runTo(3000);
        var island=world.coordinator.snapshots().stream().filter(s->s.graph().reservoirs().stream().anyMatch(n->n.id()==r.product())).findFirst().orElseThrow();
        var node=island.graph().reservoirs().stream().filter(n->n.id()==r.product()).findFirst().orElseThrow();
        // A slice well past every credit: the account itself is what the plan reads.
        var slice=new IslandClock.Slice(100000,100005,1);
        java.util.function.DoubleFunction<PortPlan> planned=moles->{
            var u=world.ledger.column(unit);var n=EventPathWorld.nitrogen().composition();double t=0;for(double x:n)t+=x;for(int i=0;i<n.length;i++)n[i]*=moles/t;
            world.ledger.column(u.withStations(true,u.stations().stream().map(s->s.device()==r.product()?s.withAccount(new Account(n,0)):s).toList()));
            return ops.plans(island.id(),island.graph(),slice).get(r.product());
        };
        var residue=planned.apply(1e-16);
        assertEquals(0,residue.massTarget(),"round-off gives nothing: "+residue.massTarget());
        assertArrayEquals(com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(node.state()),residue.moles(),"the generator keeps its own state");
        var gram=planned.apply(.001/.028);
        assertTrue(gram.massTarget()>0,"a gram plans a flow: "+gram.massTarget());
    }
    /**
     * Batch 2026-11-23-drum-island-hold (D2 (b)): an outlet whose account holds less than a thousandth of one cycle's
     * design production gives nothing, as one holding round-off does. That is what the take margin leaves of a slice that took
     * the account (a millionth of the take): planned as a stream of its own, 0.0046 mol at the account's whole energy
     * residue sent a generator to 728 K behind a valve regulating 1.26e-5 kg/s, and its island accepted no step.
     */
    @Test void anOutletHoldingTheTakeMarginsRemainderGivesNothing() {
        var r=rig(0);var world=r.world();var ops=r.ops();long unit=r.unit();
        world.runTo(3000);
        var island=world.coordinator.snapshots().stream().filter(s->s.graph().reservoirs().stream().anyMatch(n->n.id()==r.product())).findFirst().orElseThrow();
        var node=island.graph().reservoirs().stream().filter(n->n.id()==r.product()).findFirst().orElseThrow();
        var slice=new IslandClock.Slice(100000,100005,1);
        java.util.function.DoubleFunction<PortPlan> planned=moles->{
            var u=world.ledger.column(unit);var n=EventPathWorld.nitrogen().composition();double t=0;for(double x:n)t+=x;for(int i=0;i<n.length;i++)n[i]*=moles/t;
            world.ledger.column(u.withStations(true,u.stations().stream().map(s->s.device()==r.product()?s.withAccount(new Account(n,0)):s).toList()));
            return ops.plans(island.id(),island.graph(),slice).get(r.product());
        };
        // One cycle's design production of this outlet, mol: the design feed of a cycle times the product's share of the feed.
        var u0=world.ledger.column(unit);var station=u0.stations().stream().filter(s->s.device()==r.product()).findFirst().orElseThrow();var table=u0.state().table();
        double cycle=u0.setpoints().designFeedRate()*ops.bufferSeconds()/ColumnOperation.BUFFER_CYCLES*table.perFeed(table.product(station.port(),station.index())),least=ColumnOperation.LEAST_CYCLES*cycle;
        assertTrue(cycle>0,"the outlet has a design production: "+cycle+" mol a cycle");
        var remainder=planned.apply(.5*least);
        assertEquals(0,remainder.massTarget(),"half a thousandth of a cycle's design production ("+.5*least+" mol) gives nothing");
        assertArrayEquals(com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(node.state()),remainder.moles(),"the generator keeps its own state");
        var more=planned.apply(2*least);
        assertTrue(more.massTarget()>0,"two thousandths plan a flow: "+more.massTarget());
        // The remainder of a take of the whole account is far below the floor wherever the account holds under a thousand cycles.
        assertTrue((1-ColumnOperation.TAKE_MARGIN)*ColumnOperation.BUFFER_CYCLES*2<ColumnOperation.LEAST_CYCLES,"a full buffer's remainder is under the floor");
    }
    /**
     * An inlet's target under a thousandth of the design feed is no stream (W4 of batch 2026-11-23-column-fence-lag): the
     * rig's nitrogen feed demanded at its design 0.5 mol/s, aiming at 30 s of it (15 mol). Its gain 2 − held/aim falls below a
     * thousandth past 29.985 mol: at 29.99 mol the plan is exactly 0, at 29.9 mol it is the rate times the gain times the
     * molar mass, as before the floor.
     */
    @Test void anInletAccountStandingFullPlansNothing() {
        double design=.5,aimSeconds=ColumnOperation.INLET_AIM_CYCLES*CYCLE_SECONDS,molar=.0280134,aim=design*aimSeconds;
        double floor=ColumnOperation.LEAST_CYCLES*design*molar;
        double full=ColumnOperation.inletTarget(new ColumnOperation.Level(0,29.99,design,molar),aimSeconds,design);
        double near=ColumnOperation.inletTarget(new ColumnOperation.Level(0,29.9,design,molar),aimSeconds,design);
        System.out.printf(Locale.ROOT,"W4_INLET_FLOOR floor=%.6e kg/s (%.6e mol/s) at 29.99 mol: %.6e kg/s, at 29.9 mol: %.6e kg/s%n",floor,ColumnOperation.LEAST_CYCLES*design,full,near);
        assertEquals(0,full,0,"an account standing full plans nothing");
        assertEquals(design*(2-29.9/aim)*molar,near,1e-15,"a little further from full: its target as before");
        assertTrue(near>floor,"and that is above the floor");
    }
    /** Dismantling a running column: a save before its release commits finds every held device's unit, and the unit goes with its ports (merge review, finding 3). */
    @Test void aDismantledColumnLeavesWithItsPorts() {
        var r=rig(0);var world=r.world();var ops=r.ops();long unit=r.unit();
        world.runTo(3000);
        var held=world.ledger.column(unit);double accounts=0;
        ops.stop(unit,true,edits->world.registry.submit(edits,world.ledger.nextIdentity(),null));
        assertNotNull(world.ledger.snapshot(),"a save before the release commits");
        assertTrue(world.ledger.column(unit).leaving());
        double[] before=world.ledger.snapshot().destroyed().moles();
        world.runTo(3400);
        assertNull(world.ledger.column(unit),"the unit left with its ports");
        double[] after=world.ledger.snapshot().destroyed().moles();
        for(int i=0;i<after.length;i++)accounts+=after[i]-before[i];
        assertTrue(accounts>0,"its accounts are booked as destroyed: "+held.stations());
    }
    /** A Stop pressed while the Start's event is still queued queues behind it: the column stops once that Start has committed, and holds nothing. */
    @Test void aStopWhileTheStartIsQueuedTakesEffectBehindIt() {
        var r=rig(0);var world=r.world();long unit=r.unit();
        assertTrue(world.ledger.pending(r.feed()),"the Start is still queued");
        r.ops().stop(unit,false,edits->world.registry.submit(edits,world.ledger.nextIdentity(),null));
        assertTrue(world.ledger.column(unit).running(),"the unit runs until its ports leave");
        world.runTo(600);
        assertFalse(world.ledger.column(unit).running(),"it stopped: "+r.ops().status(unit));
        assertFalse(world.registry.registrations().containsKey(r.feed())||world.registry.registrations().containsKey(r.product()),"its ports left");
    }
    /** A dismantle in that window: the unit leaves too, not a running unit with no structure and its ports still splitting the lines. */
    @Test void aDismantleWhileTheStartIsQueuedTakesTheUnitWithIt() {
        var r=rig(0);var world=r.world();long unit=r.unit();
        assertTrue(world.ledger.pending(r.feed()),"the Start is still queued");
        r.ops().stop(unit,true,edits->world.registry.submit(edits,world.ledger.nextIdentity(),null));
        world.runTo(600);
        assertNull(world.ledger.column(unit),"the unit left with its ports");
        assertFalse(world.registry.registrations().containsKey(r.feed())||world.registry.registrations().containsKey(r.product()),"its ports left");
    }
    /** A second press changes nothing: the first Stop's event carries it, and a dismantle only takes the unit along. */
    @Test void aDismantleAfterAQueuedStopQueuesNothingMore() {
        var r=rig(0);var world=r.world();var ops=r.ops();long unit=r.unit();
        world.runTo(3000);
        ops.stop(unit,false,edits->world.registry.submit(edits,world.ledger.nextIdentity(),null));
        int queued=world.ledger.events().size();
        ops.stop(unit,true,edits->world.registry.submit(edits,world.ledger.nextIdentity(),null));
        assertEquals(queued,world.ledger.events().size(),"no second event");
        assertTrue(world.ledger.column(unit).running(),"the unit runs until its ports leave");
        world.runTo(3400);
        assertNull(world.ledger.column(unit),"the unit left with its ports");
    }
    /** A pump on the feed line, ahead of the boundary valve: the valve meters its small flow with the pump on its law near its relief rise, below its set flow, closed before the first demand (merge review, finding 2). */
    @Test void aPumpOnTheFeedLineRidesBehindItsValve() {
        pumped=true;var r=rig(0);var world=r.world();long unit=r.unit();
        world.runTo(3000);
        assertTrue(world.held.isEmpty(),"no island held: "+world.held);
        var u=world.ledger.column(unit);
        assertTrue(u.totals().taken().total()>40,"the column took its feed: "+u.totals().taken().total()+" mol, "+r.ops().status(unit));
        var island=world.coordinator.snapshots().stream().filter(s->s.graph().pipes().stream().anyMatch(p->p.control() instanceof FlowControl.Pump)).findFirst().orElseThrow();
        var result=island.lastResult().orElseThrow();
        for(int e=0;e<island.graph().pipes().size();e++)if(island.graph().pipes().get(e).control() instanceof FlowControl.Pump pump) {
            assertEquals(FlowControl.Mode.MOVER_LAW,result.endpointModes().get(e));
            var drawn=island.graph().reservoirs().get(island.graph().pipes().get(e).first()).state();
            assertTrue(result.averageMassFlows()[e]<.995*pump.targetVolumeFlow()*drawn.mass()/drawn.volume(),"the valve meters less than the pump's set flow");
        }
    }
    /**
     * A hold is the simulator's, not the plant's: while its port islands are held and retried the column waits at their committed tick, as for
     * a late job, so no feed reads zero; past one no retry passes ({@link IslandCoordinator#unsolvable}) it runs on, and says its feed is short. A hold tells nobody:
     * an island whose job runs past the last wake and then holds books nothing, and a look a cycle later runs the overdue cycle (merge review, finding 14).
     */
    @Test void theColumnWaitsForAHeldPortAndRunsPastOneNoRetryPasses() {
        var r=rig(0);var world=r.world();long unit=r.unit();
        world.runTo(2000);
        long feed=world.registry.owner(r.feed()),product=world.registry.owner(r.product());
        world.lag=150;world.failing.add(feed);world.failing.add(product);
        world.runTo(3500);
        assertFalse(world.held.isEmpty(),"the islands held");
        assertFalse(world.coordinator.unsolvable(feed),"still retried");
        long waits=r.ops().run(unit).nextCycle;var taken=world.ledger.column(unit).totals().taken().moles();
        assertTrue(waits<=PortAccounts.cycleAfter(world.coordinator.observe(feed).clock().committedTick()),"no cycle past the held feed's tick: "+waits);
        world.runTo(4000);
        assertEquals(waits,r.ops().run(unit).nextCycle,"it waits");
        assertArrayEquals(taken,world.ledger.column(unit).totals().taken().moles(),"and books nothing");
        assertFalse(r.ops().status(unit).startsWith("LIMITED: feed"),r.ops().status(unit));
        untilUnsolvable(world,feed);untilUnsolvable(world,product);
        world.runTo(world.ledger.onlineTick()+300);
        assertTrue(r.ops().run(unit).nextCycle>world.ledger.onlineTick()-300,"the cycles it missed ran, in order");
        assertTrue(r.ops().status(unit).startsWith("LIMITED: feed"),r.ops().status(unit));
    }
    /** Runs until no retry passes island {@code island}'s hold (six one-tick failures and their waits). */
    private static void untilUnsolvable(EventPathWorld world,long island) {
        for(long end=world.ledger.onlineTick()+12_000;!world.coordinator.unsolvable(island)&&world.ledger.onlineTick()<end;)world.tick();
        assertTrue(world.coordinator.unsolvable(island),"the retries ran out: "+world.coordinator.observe(island).status());
    }
    /**
     * (n1) of batch 2026-11-24-test-world-desalter: a feed island no retry passes while the column's cycles run on past it by more than
     * {@link ColumnOperation#KEEP_TICKS} still reads the level of its slice start. Its plan for that slice is the one it read
     * before the cycles ran on, so a late job plans what a prompt one would have (the review world's feed valve read 0 kg/s
     * once the column pruned its level, run 58).
     */
    @Test void aHeldInletIslandStillReadsTheLevelOfItsSliceStart() {
        var r=rig(0);var world=r.world();
        world.runTo(2000);
        long owner=world.registry.owner(r.feed());
        world.failing.add(owner);
        world.runTo(2200);
        long start=world.coordinator.observe(owner).clock().committedTick();
        var slice=new IslandClock.Slice(start,start+20,1);
        double before=feedTarget(r,owner,slice);
        // The column waits for it until no retry passes, and then runs on past it.
        untilUnsolvable(world,owner);
        long cycle=r.ops().run(r.unit()).nextCycle;
        world.runTo(world.ledger.onlineTick()+ColumnOperation.KEEP_TICKS+1000);
        assertEquals(start,world.coordinator.observe(owner).clock().committedTick(),"the feed island is still held");
        assertTrue(r.ops().run(r.unit()).nextCycle>cycle+ColumnOperation.KEEP_TICKS,"the cycles ran on past it by more than the kept window");
        assertTrue(before>0,"the feed's plan before: "+before);
        assertEquals(before,feedTarget(r,owner,slice),"the late plan reads the level of its slice start");
    }
    private static double feedTarget(Rig r,long owner,IslandClock.Slice slice) {
        var plans=r.ops().plans(owner,r.world().coordinator.observe(owner).graph(),slice);
        var plan=plans.get(r.feed());
        assertNotNull(plan,"a plan for the feed port: "+plans.keySet());
        return plan.massTarget();
    }
    /** A product line too narrow for the column's rate fills the outlet's buffer: the cut does not depend on when the jobs complete (merge review, finding 9). */
    @Test void aFullBufferDoesNotDependOnWhenItsIslandsJobsComplete() {
        for(double bore:new double[]{.003,.005}) {
            productBore=bore;var a=rig(0);var b=rig(0);
            b.world().runTo(100);b.world().lags.put(b.world().registry.owner(b.product()),60);
            a.world().runTo(6000);b.world().runTo(6000);
            // The slow world's cycles wait for its islands: the two are compared after the same cycle.
            long cycle=a.ops().run(a.unit()).nextCycle;while(b.ops().run(b.unit()).nextCycle<cycle)b.world().tick();
            var x=a.world().ledger.column(a.unit());var y=b.world().ledger.column(b.unit());
            assertTrue(a.ops().status(a.unit()).startsWith("LIMITED: outlet"),a.ops().status(a.unit()));
            assertArrayEquals(x.totals().taken().moles(),y.totals().taken().moles(),"what the column took at "+bore);
            assertArrayEquals(x.totals().produced().moles(),y.totals().produced().moles(),"what it made at "+bore);
        }
    }
    /** Every component and the energy of unit {@code u} close from port {@code in} through distillate port {@code out}: nothing was given that the account did not hold. */
    private static void closes(Counting counting,ColumnUnit u,long in,long out,int m) {
        var arrived=counting.moles.getOrDefault(in,new double[m]);var given=counting.moles.getOrDefault(out,new double[m]);
        var feed=u.station(Port.FEED,0).account();var made=u.station(Port.DISTILLATE,0).account();
        for(int i=0;i<m;i++) {
            double through=u.totals().taken().moles()[i];
            assertEquals(-arrived[i],feed.moles()[i]+through,1e-9*Math.max(1,through),"component "+i+": what arrived is in the feed account or taken");
            assertEquals(u.totals().produced().moles()[i],made.moles()[i]+given[i],1e-9*Math.max(1,through),"component "+i+": what was made is in the outlet account or given");
        }
        double took=-counting.energy.getOrDefault(in,0.),gave=counting.energy.getOrDefault(out,0.);
        assertEquals(gave,took-feed.energy()-made.energy()+u.totals().condenser(),1e-9*Math.max(1,Math.abs(took)),"the energy closes on the condenser");
    }
    /** What the island's last job solved of {@code port}'s line: each column-worked or player's flow valve as mode, flow and target. */
    private static List<String> valves(EventPathWorld world,long port) {
        var s=world.coordinator.snapshot(world.registry.owner(port));var result=s.lastResult().orElseThrow();var line=new ArrayList<String>();
        for(int e=0;e<s.graph().pipes().size();e++)if(s.graph().pipes().get(e).control() instanceof FlowControl.ControlValve c)line.add(result.endpointModes().get(e)+" "+result.endpointFlows()[e]+" of "+c.massTarget());

        return line;
    }
    /** A player's flow valve above the plan on a product line stands open: the plan's target holds and every component stays exact (owner 2026-11-02, "Lower target wins"; merge review, finding 1). */
    @Test void aSecondFlowValveAboveThePlanStandsOpen() {
        // Read while the line flows: the rig's closed tank fills to the port's pressure and stops the line near 4750 ticks since
        // the fence of 0 (batch 2026-11-23-column-fence-lag: the product leaves sooner, so the tank fills sooner; at 440 ticks
        // the line still flowed at 5000).
        secondValve=1;var r=rig(0);var world=r.world();world.runTo(4000);int m=world.model.componentCount();
        assertTrue(world.held.isEmpty(),"no island held: "+world.held);
        closes(r.counting(),world.ledger.column(r.unit()),r.feed(),r.product(),m);
        assertEquals(0,r.ops().clamped(),"no account's clamp made moles");
        var line=valves(world,r.product());
        System.out.println("FENCE_W2_SECOND fence="+r.ops().fence()+" "+line);
        assertTrue(line.get(0).startsWith("VALVE_REGULATING")&&line.get(1).startsWith("VALVE_OPEN"),line.toString());
        assertTrue(sum(r.counting().moles.get(r.product()))>15,"the outlet gave");
    }
    /** A player's flow valve below the plan regulates the line: the port stands open, what the outlet gives is the lower target, and its buffer fills. */
    @Test void aSecondFlowValveBelowThePlanRegulatesTheLine() {
        secondValve=.002;productBore=.01;var r=rig(0);var world=r.world();world.runTo(8000);int m=world.model.componentCount();
        assertTrue(world.held.isEmpty(),"no island held: "+world.held);
        closes(r.counting(),world.ledger.column(r.unit()),r.feed(),r.product(),m);
        assertEquals(0,r.ops().clamped(),"no account's clamp made moles");
        var line=valves(world,r.product());
        assertTrue(line.get(0).startsWith("VALVE_OPEN")&&line.get(1).startsWith("VALVE_REGULATING"),line.toString());
        assertTrue(r.ops().status(r.unit()).startsWith("LIMITED: outlet"),r.ops().status(r.unit()));
    }
    private record Chain(EventPathWorld world,ColumnOperation ops,Counting counting,long first,long second,long feed,long outlet,long inlet,long product){}
    /** Column one's distillate into column two's feed, one nitrogen line through both: with {@code shared} through one valve that bounds both, else a valve of each. */
    private Chain chain(boolean shared,double firstRate,double secondRate) {
        var world=new EventPathWorld();var model=world.model;int m=model.componentCount();var n2=EventPathWorld.nitrogen().composition();
        world.place(0,64,0,Kind.GENERATOR,Direction.EAST,new FluidDeviceSpec(1,340,300000,n2),.05);world.place(1,64,0,Kind.PIPE,Direction.EAST,.05);
        long feedValve=world.place(2,64,0,Kind.VALVE,Direction.EAST),outletValve=world.place(11,64,0,Kind.VALVE,Direction.EAST),inletValve=outletValve;int inletAt=12;
        if(!shared){world.place(12,64,0,Kind.PIPE,Direction.EAST,.05);inletValve=world.place(13,64,0,Kind.VALVE,Direction.EAST);inletAt=14;}
        long productValve=world.place(inletAt+7,64,0,Kind.VALVE,Direction.EAST);world.place(inletAt+8,64,0,Kind.PIPE,Direction.EAST,.05);world.place(inletAt+9,64,0,Kind.RESERVOIR,Direction.EAST);
        var ops=new ColumnOperation(world.ledger,world.registry,world.coordinator,model);var counting=new Counting(ops,world);world.coordinator.ports(counting);
        world.runTo(40);
        long first=world.ledger.reserve(2),second=first+1,feed=world.ledger.nextIdentity(),outlet=feed+1,inlet=feed+2,product=feed+3;
        var g=new PipeResistanceGeometry(world.registry.registrations().get(feedValve).device().geometry());var none=new double[0];
        var a=new Setpoints(firstRate,firstRate,330,1,0,none,none,none);
        var upstream=table(model,a);
        var upstreamPrices=upstream.enthalpy();
        var distillate=upstream.table().products().getFirst();
        var fractions=upstream.table().reference().feedFractions();
        double delivered=0;
        for(int i=0;i<m;i++)delivered+=fractions[i]*upstreamPrices[0][i];
        // The line transports the distillate account's enthalpy through adiabatic valves.
        // Recover its temperature at each port's pressure, including the downstream inlet.
        double outletPressure=distillate.pressure(),inletPressure=150_000;
        var atOutlet=model.equilibriumPH(distillate.temperature(),outletPressure,delivered,fractions.clone(),()->{});
        var atInlet=model.equilibriumPH(distillate.temperature(),inletPressure,delivered,fractions.clone(),()->{});
        assertNotNull(atOutlet,"the upstream product at the generator pressure");
        assertNotNull(atInlet,"the upstream product at the downstream inlet pressure");
        // The second column removes 1 kJ/mol from that feed. Price the product by its recovered PH state.
        var secondProduct=model.equilibriumPH(atInlet.temperature(),outletPressure,atInlet.enthalpy()-1000,fractions.clone(),()->{});
        assertNotNull(secondProduct,"the downstream product at the generator pressure");
        var b=new Setpoints(secondRate,secondRate,secondProduct.temperature(),1,0,none,none,none);
        var secondReference=new SplitTable.Reference(fractions,atInlet.enthalpy(),30,none,1,b,atInlet.temperature(),none);
        var secondTable=new SplitTable(model.components(),
                List.of(new SplitTable.Product(Port.DISTILLATE,0,distillate.recovery(),secondProduct.temperature(),outletPressure)),
                0,none,secondProduct.enthalpy()-atInlet.enthalpy(),secondReference,upstream.table().held());
        var secondPrices=new double[1][m];
        Arrays.fill(secondPrices[0],secondProduct.enthalpy());
        world.ledger.column(new ColumnUnit(first,new PhysicalFluidTopology.Position(EventPathWorld.DIM,6,70,0),true,a,List.of(new ColumnUnit.Station(Port.FEED,0,feed,feedValve,Account.empty(m)),new ColumnUnit.Station(Port.DISTILLATE,0,outlet,outletValve,Account.empty(m))),ColumnUnit.Totals.empty(m),0));
        world.ledger.column(new ColumnUnit(second,new PhysicalFluidTopology.Position(EventPathWorld.DIM,inletAt+3,70,0),true,b,List.of(new ColumnUnit.Station(Port.FEED,0,inlet,inletValve,Account.empty(m)),new ColumnUnit.Station(Port.DISTILLATE,0,product,productValve,Account.empty(m))),ColumnUnit.Totals.empty(m),0));
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(feed,new WorldTopologyLedger.Registration(port(feed,3,Kind.VOID,Direction.WEST,g),new FluidDeviceSpec(1,330,150000,n2),0)),
                new WorldTopologyLedger.Edit(outlet,new WorldTopologyLedger.Registration(port(outlet,10,Kind.GENERATOR,Direction.EAST,g),new FluidDeviceSpec(1,atOutlet.temperature(),outletPressure,n2),0)),
                new WorldTopologyLedger.Edit(inlet,new WorldTopologyLedger.Registration(port(inlet,inletAt,Kind.VOID,Direction.WEST,g),new FluidDeviceSpec(1,atInlet.temperature(),inletPressure,n2),0)),
                new WorldTopologyLedger.Edit(product,new WorldTopologyLedger.Registration(port(product,inletAt+6,Kind.GENERATOR,Direction.EAST,g),new FluidDeviceSpec(1,secondProduct.temperature(),outletPressure,n2),0))),product+1,null);
        ops.refresh();world.columns=ops;
        ops.table(first,upstream.table(),upstreamPrices);
        ops.table(second,secondTable,secondPrices);
        return new Chain(world,ops,counting,first,second,feed,outlet,inlet,product);
    }
    /** One column's outlet into another's inlet: two port valves in series, or one valve bounding both. The lower target wins, each column's books stay exact, and neither gives what it does not hold (owner 2026-11-02, "Lower target wins"). */
    @Test void aColumnsOutletFeedsAnother() {
        for(boolean shared:new boolean[]{false,true}) {
            var c=chain(shared,.5,.3);var world=c.world();world.runTo(9000);int m=world.model.componentCount();
            assertTrue(world.held.isEmpty(),"no island held, shared "+shared+": "+world.held);
            closes(c.counting(),world.ledger.column(c.first()),c.feed(),c.outlet(),m);
            closes(c.counting(),world.ledger.column(c.second()),c.inlet(),c.product(),m);
            assertEquals(0,c.ops().clamped(),"no account's clamp made moles, shared "+shared);
            double given=sum(c.counting().moles.getOrDefault(c.outlet(),new double[m])),taken=-sum(c.counting().moles.getOrDefault(c.inlet(),new double[m]));
            assertTrue(given>100,"the line carried: "+given+" mol, "+c.ops().status(c.first())+" / "+c.ops().status(c.second()));
            assertEquals(given,taken,5,"what one gave the other took, but for the line's own holdup");
            var line=valves(world,c.inlet());
            assertTrue(c.ops().status(c.first()).startsWith("LIMITED: outlet"),"the slower column limits the faster: "+c.ops().status(c.first())+" "+line);
            if(!shared)assertEquals(1,line.stream().filter(v->v.startsWith("VALVE_OPEN")).count(),line.toString());
        }
    }
    /** Solids in the feed leave by the bottoms, every gram: what arrived is at the inlet, in the bottoms' account or given (merge review, finding 10). */
    @Test void solidsInTheFeedLeaveByTheBottoms() {
        // Lines sized for the 18 g/s: slower than its deposition velocity, a line plugs with the solid (SolidMobility).
        feedSolids=new SlurryFeed(1e-4,List.of(new SlurryFeed.Grade("icheme:demo_particle",com.wormzjl.icheme.science.fluid.state.ParticleSize.micrometres("10"),1)));productPort=Port.BOTTOMS;lineBore=productBore=.005;
        var r=rig(0);var world=r.world();world.runTo(6000);
        var u=world.ledger.column(r.unit());
        double arrived=r.counting().solids.getOrDefault(r.feed(),0.),given=r.counting().solids.getOrDefault(r.product(),0.);
        double inlet=u.station(Port.FEED,0).solids().massKg(),bottoms=u.station(Port.BOTTOMS,0).solids().massKg();

        assertTrue(arrived>0,"solids reached the feed port");assertTrue(given>0,"the bottoms gave solids");
        assertEquals(arrived,inlet+bottoms+given,1e-9*arrived,"inlet "+inlet+", bottoms "+bottoms+", given "+given);
        var stock=0.0;for(var s:world.coordinator.snapshots())for(var n:s.graph().reservoirs())if(n.id()==r.tank())stock=n.inventory().solids().massKg();
        assertTrue(stock>0,"the tank downstream holds them");
    }
    /** A crystal melts as it is taken: its component, with its stored energy made true by its offset; an inert solid stays solid (plan section 11). */
    @Test void aCrystalMeltsAsTheColumnTakesIt() {
        var r=rig(0);var ops=r.ops();int m=r.world().model.componentCount();double[] weights=r.world().model.molecularWeights();
        var ice=new com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial("icheme:ice","1",917,2100,new com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial.Crystal(r.world().model.components().get(m-1),-3e5));
        var sand=new com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial("icheme:sand","1",2600,800,null);
        var size=com.wormzjl.icheme.science.fluid.state.ParticleSize.micrometres("100");
        var stock=new com.wormzjl.icheme.science.fluid.state.SolidInventory(List.of(new com.wormzjl.icheme.science.fluid.state.SolidInventory.Population(ice,size,.5),new com.wormzjl.icheme.science.fluid.state.SolidInventory.Population(sand,size,2)));
        var held=new double[m];held[0]=3;
        var taken=ops.melted(held,100,stock);
        assertEquals(.5/weights[m-1],taken.moles()[m-1],1e-12);assertEquals(3,taken.moles()[0],0);
        assertEquals(100+.5*-3e5,taken.energy(),1e-9);
        assertEquals(1,stock.withoutCrystals().populations().size());
    }
    /** A port its design lost keeps its account and takes no part in the cycle (merge review, finding 16). */
    @Test void aStationItsDesignLostKeepsItsAccount() {
        var r=rig(0);var world=r.world();long unit=r.unit();int m=world.model.componentCount();
        var u=world.ledger.column(unit);var held=new double[m];held[0]=4;var lost=new ColumnUnit.Station(Port.DRAW,3,0,u.station(Port.FEED,0).valve(),new Account(held,-1e4));
        assertEquals(List.of(lost),new ColumnUnit(unit,u.master(),false,u.setpoints(),List.of(lost),u.totals()).lost(u.stations()));
        var stations=new ArrayList<>(u.stations());stations.add(lost);
        world.ledger.column(u.withStations(true,stations));r.ops().refresh();
        world.runTo(1500);
        assertEquals(4,world.ledger.column(unit).station(Port.DRAW,3).account().total());
        assertTrue(world.ledger.column(unit).totals().taken().total()>0,"the column runs");
        assertTrue(r.ops().view(unit,world.coordinator.now()).streams().stream().noneMatch(s->s.port()==Port.DRAW));
    }
    @Test void aCondenserTemperatureMustBeFinite() {
        assertThrows(IllegalArgumentException.class,()->new Setpoints(.5,.5,Double.POSITIVE_INFINITY,1,0,new double[0],new double[0],new double[0]));
    }
    /**
     * The Operation tab's view (C7, plan section 13) is a read of the run's last cycle: reading it again reads the same and
     * changes no fact or state. It gives each port's rate over that cycle, the feed's temperature on the table's slope,
     * and the condenser duty booked against the table's.
     */
    @Test void theOperationViewIsAReadOfTheLastCycle() {
        var r=rig(0);var world=r.world();var ops=r.ops();long unit=r.unit();
        world.runTo(3000);
        var before=world.ledger.column(unit);var last=ops.last(unit);long now=world.coordinator.now();
        var view=ops.view(unit,now);
        assertEquals(view,ops.view(unit,now),"a read again reads the same");
        assertSame(before,world.ledger.column(unit),"a read changes no fact or state");
        assertSame(last,ops.last(unit));
        assertTrue(view.running()&&view.editable()&&view.solve()!=null,view.toString());
        var feed=view.streams().stream().filter(s->s.port()==Port.FEED).findFirst().orElseThrow();
        assertEquals(last.feed().total()/5,feed.rate(),1e-12);
        assertEquals(before.setpoints().feedRate(),feed.targetRate(),0);
        assertTrue(Double.isNaN(feed.targetMassRate()),"the synthetic unit has no saved design composition");
        assertFalse(feed.targetExpected());
        assertTrue(feed.temperature()>250&&feed.temperature()<450,"the feed's temperature on the table's slope: "+feed.temperature());
        var product=view.streams().stream().filter(s->s.port()==Port.DISTILLATE).findFirst().orElseThrow();
        assertEquals(last.products().getFirst().total()/5,product.rate(),1e-12);
        assertTrue(product.targetExpected());
        assertEquals(feed.targetRate(),product.targetRate(),1e-12,"the one-product split takes all the reference feed");
        assertTrue(product.held()>0,"the outlet's buffer holds product: "+product.held());
        var condenser=view.duties().getFirst();
        assertEquals(com.wormzjl.icheme.science.plant.column.OperationView.DutyKind.CONDENSER,condenser.kind());
        assertEquals(last.condenser()/5,condenser.booked(),1e-9*Math.abs(condenser.booked()));
        var components=world.model.components();
        double[] weights=world.model.molecularWeights();
        int water=components.indexOf(SplitTable.WATER), other=water==0?1:0;
        var design=new ColumnOperatingPoint("test:column","",List.of(components.get(other),SplitTable.WATER),List.of(1.0,3.0),
                490,150_000,500,320,1,0,List.of(),List.of(),List.of()).withHydraulics(
                new ColumnOperatingPoint.DesignHydraulics(2,18_300,.72,4));
        var withDesign=ops.view(unit,now,design,2);
        var designedFeed=withDesign.streams().getFirst();
        assertEquals(feed.targetRate()*(weights[other]+3*weights[water])/4,designedFeed.targetMassRate(),1e-12);
        assertEquals(feed.massRate(),designedFeed.massRate(),0,"the design composition does not affect the actual rate");
        var feedComposition=withDesign.compositions().stream()
                .filter(s->s.kind()==OperationView.CompositionKind.FEED).findFirst().orElseThrow();
        var productComposition=withDesign.compositions().stream()
                .filter(s->s.kind()==OperationView.CompositionKind.DISTILLATE).findFirst().orElseThrow();
        assertEquals(List.of(new OperationView.Fraction(com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.NITROGEN,1,1)),feedComposition.fractions());
        assertEquals(feedComposition.fractions(),productComposition.fractions(),"the booked product carries the same nitrogen");
        assertEquals(18_300,withDesign.trays().designDrop(),0);
        assertEquals(.72,withDesign.trays().designFlood(),0);
        assertEquals(4,withDesign.trays().designTray());
        assertTrue(Double.isNaN(ops.view(unit,now,design,2.5).trays().designDrop()),"a different built diameter has no design comparison");
        world.ledger.column(before.withStations(false,before.stations().stream().map(s->s.withDevice(0)).toList()));
        assertEquals(OperationView.Phase.STOPPED,ops.view(unit,now).phase(),"a stopped unit reads stopped");
    }
    /**
     * The determinism gate (plan section 9): the same world with its jobs completing three ticks later books the same feed,
     * the same products and the same duties, bit for bit, and gives the same product downstream.
     */
    @Test void aColumnsProductsDoNotDependOnWhenItsIslandsJobsComplete() {
        var a=rig(0);var b=rig(3);a.world().runTo(3000);b.world().runTo(3000);
        var ta=a.world().ledger.column(a.unit()).totals();var tb=b.world().ledger.column(b.unit()).totals();
        assertTrue(ta.taken().total()>40,"the column ran: "+ta.taken().total());
        assertArrayEquals(ta.taken().moles(),tb.taken().moles(),"the feed taken");
        assertArrayEquals(ta.produced().moles(),tb.produced().moles(),"the products");
        assertEquals(ta.condenser(),tb.condenser(),"the condenser duty");
        assertArrayEquals(a.counting().moles.get(a.product()),b.counting().moles.get(b.product()),"the product given downstream");
    }
    /**
     * The water side's determinism gate (batch 2026-11-23-column-fence-lag, W2): a water-cooled column run twice, the second
     * time with every job of its product's island 15 ticks late. The product island's bookings, and the booking differences
     * they owe the condenser's water, then land later against the water's own slices. At every commit end both water islands
     * reached, the heat the water took is the same bit for bit, and so are the feed taken and the products after the same
     * cycle (the condenser's total also holds the booking differences that have landed, so it is not compared).
     */
    @Test void aCondensersWaterDoesNotDependOnWhenTheProductsJobsComplete() {
        var a=rig(0,null,true,false,true);var b=rig(0,null,true,false,true);
        // With steam and a feed step the product's energy per mole moves from cycle to cycle, so its island books a
        // difference from the account's share (its flash's tolerance), which the water is owed.
        double[] plan={.25};a.ops().feedPlans(u->plan[0]);b.ops().feedPlans(u->plan[0]);
        b.world().runTo(100);a.world().runTo(100);b.world().lags.put(b.world().registry.owner(b.product()),15);
        double da=-cycles(a,2000),db=-cycles(b,2000);plan[0]=Double.NaN;da-=cycles(a,4000);db-=cycles(b,4000);
        da=-a.world().ledger.column(a.unit()).totals().condenser()-da;db=-b.world().ledger.column(b.unit()).totals().condenser()-db;
        System.out.printf(Locale.ROOT,"FENCE_W2_BOOKED fence=%d booking differences a=%.6e J b=%.6e J%n",a.ops().fence(),da,db);
        long cycle=a.ops().run(a.unit()).nextCycle;while(b.ops().run(b.unit()).nextCycle<cycle)b.world().tick();
        while(a.ops().run(a.unit()).nextCycle<b.ops().run(b.unit()).nextCycle)a.world().tick();
        long side=PhysicalFluidTopology.sideIdentity(a.tube());
        var ha=a.counting().heatAt.get(side);var hb=b.counting().heatAt.get(side);
        int shared=0,differ=0;long first=-1;
        for(var e:ha.entrySet()){var other=hb.get(e.getKey());if(other==null)continue;shared++;if(!other.equals(e.getValue())){differ++;if(first<0)first=e.getKey();}}
        System.out.printf(Locale.ROOT,"FENCE_W2_WATER fence=%d shared commits=%d differing=%d first at %d; condenser a=%.6f b=%.6f J%n",a.ops().fence(),shared,differ,first,
                a.world().ledger.column(a.unit()).totals().condenser(),b.world().ledger.column(b.unit()).totals().condenser());
        assertTrue(shared>20,"the two water islands share commit ends: "+shared);
        assertEquals(0,differ,"the water's heat at every shared commit end, first differing at "+first);
        var ta=a.world().ledger.column(a.unit()).totals();var tb=b.world().ledger.column(b.unit()).totals();
        assertArrayEquals(ta.taken().moles(),tb.taken().moles(),"the feed taken");
        assertArrayEquals(ta.produced().moles(),tb.produced().moles(),"the products");
    }
    /**
     * The certified port's determinism gate (codebase review R-ST4, item 1), with the coordinator's certificates on (the rig's
     * defaults): the condenser rig with an air-cooled condenser, run twice. Its water island carries steady water and takes
     * no heat, so it certifies and nothing wakes it, and every cycle waits for it through the cycle's tick less the fence,
     * after the feed's island (the utility sides are looked at after the stations). In the second run every job of the
     * feed's island takes 30 ticks more for 1000 ticks once the water certified, so those cycles look 30 ticks later.
     * <ul>
     * <li>Before R-ST4 the wait ({@code IslandCoordinator.through}) materialised the certified water to the moment the cycle
     * looked: over spans that ended 30 ticks later in the second run, so the water's replayed spans, and its booked amounts
     * and energies split at them, differed. Now it is materialised to the tick the cycle needs.</li>
     * <li>The ports' wakes act as of their ticks ({@code IslandCoordinator.movedAt}), so a port island that certifies a few
     * ticks after a wake is woken all the same.</li>
     * </ul>
     * At a tick both runs have committed alike the replayed spans, the totals, every boundary's booking and the heat in
     * transit are the same bit for bit.
     */
    @Test void aCertifiedPortIslandIsMaterialisedAtTheCyclesTickWhateverItsOtherPortsJobsTake() {
        waterShare=0;productTemperature=305;
        var a=rig(0,null,false,false,true);var b=rig(0,null,false,false,true);
        // Each island's replayed spans, by the tick each ended at, as the replay listener hears them.
        var replays=new ArrayList<Map<Long,List<Long>>>();
        for(var r:List.of(a,b)){var spans=new TreeMap<Long,List<Long>>();replays.add(spans);
            r.world().coordinator.onReplayed(changed->{for(var s:changed)spans.computeIfAbsent(s.id(),k->new ArrayList<>()).add(s.clock().committedTick());});}
        Long water=null;
        while(water==null||a.world().coordinator.observe(water).certificate().isEmpty()) {
            assertTrue(a.world().ledger.onlineTick()<4000,"the water island certifies at rest");
            a.world().runTo(a.world().ledger.onlineTick()+10);b.world().runTo(b.world().ledger.onlineTick()+10);
            water=a.world().registry.owner(a.waterSource());
        }
        long certified=a.world().ledger.onlineTick();
        assertTrue(b.world().coordinator.observe(b.world().registry.owner(b.waterSource())).certificate().isPresent(),"both runs alike so far");
        long feed=b.world().registry.owner(b.feed());
        b.world().lags.put(feed,30);
        a.world().runTo(certified+1000);b.world().runTo(certified+1000);
        b.world().lags.remove(feed);
        a.world().runTo(certified+2000);b.world().runTo(certified+2000);
        var spans=replays.get(0).getOrDefault(water,List.of());
        System.out.printf(Locale.ROOT,"certified port gate: the water certified by %d; %d replayed spans of it, ending at %s%n",certified,spans.size(),spans);
        assertTrue(spans.size()>1,"the cycles' waits materialised the certified water: "+replays.get(0));
        assertEquals(replays.get(0),replays.get(1),"every certified island was materialised over the same spans");
        var ta=a.world().ledger.column(a.unit()).totals();var tb=b.world().ledger.column(b.unit()).totals();
        assertTrue(ta.taken().total()>40,"the column ran: "+ta.taken().total());
        assertArrayEquals(ta.taken().moles(),tb.taken().moles(),"the feed taken");
        assertArrayEquals(ta.produced().moles(),tb.produced().moles(),"the products");
        assertEquals(ta.condenser(),tb.condenser(),"the condenser duty");
        assertEquals(a.counting().moles.keySet(),b.counting().moles.keySet());
        for(var e:a.counting().moles.entrySet())assertArrayEquals(e.getValue(),b.counting().moles.get(e.getKey()),"what boundary "+e.getKey()+" exchanged");
        assertEquals(a.counting().energy,b.counting().energy,"every boundary's energy, the water's source and sink among them");
        assertEquals(a.counting().heat,b.counting().heat,"every side's heat");
        assertEquals(a.world().coordinator.transits(),b.world().coordinator.transits(),"the heat in transit");
    }
    /**
     * The refused solve's determinism gate (codebase review R-ST4, item 2, in the form of R-ST3's): the rig with its solves,
     * run twice, the second time on a loaded machine whose solve service refuses every job asked before the cycle after the
     * first. The start solve is asked at the first cycle.
     * <ul>
     * <li>Before R-ST4 the refused solve was dropped and the next cycle asked its own: the table applied a cycle later, and the
     * column took its feed a cycle later.</li>
     * <li>Now it is held and asked again at each decision point until the service takes it (a cycle later), for the same
     * pending solve: its table applies at the second cycle after the first, as in the first run.</li>
     * </ul>
     * At 3000 ticks the solves (by their contents), the table's ticks, the totals and every boundary's booking are the same
     * bit for bit.
     */
    @Test void aSolveTheServiceRefusesIsAskedAgainForTheSameCycle() {
        var fa=new Fake(0);var a=rig(0,fa);fa.world=a.world();
        var fb=new Fake(0);var b=rig(0,fb);fb.world=b.world();
        long first=b.ops().run(b.unit()).nextCycle;
        fb.refuseFrom=0;fb.refuseUntil=first+ColumnOperation.CYCLE_TICKS;
        fa.runTo(3000);fb.runTo(3000);
        System.out.printf(Locale.ROOT,"refused solve gate: %d refusals, %d solves, the first cycle at %d%n",fb.refused,fb.jobs.size(),first);
        assertTrue(fb.refused>0,"the service refused the start solve in the second run");
        assertEquals(0,fa.refused,"and nothing in the first");
        assertEquals(contents(fa.jobs),contents(fb.jobs),"the solves asked, by their contents");
        var ra=a.ops().run(a.unit());var rb=b.ops().run(b.unit());
        assertNotNull(ra.table,"a table stands");
        assertEquals(ra.tableTick,rb.tableTick,"the cycle that asked the table in force");
        assertEquals(ra.applied,rb.applied,"the cycle it applied at");
        var ta=a.world().ledger.column(a.unit()).totals();var tb=b.world().ledger.column(b.unit()).totals();
        assertTrue(ta.taken().total()>20,"the column ran: "+ta.taken().total());
        assertArrayEquals(ta.taken().moles(),tb.taken().moles(),"the feed taken");
        assertArrayEquals(ta.produced().moles(),tb.produced().moles(),"the products");
        assertEquals(ta.condenser(),tb.condenser(),"the condenser duty");
        assertEquals(a.counting().moles.keySet(),b.counting().moles.keySet());
        for(var e:a.counting().moles.entrySet())assertArrayEquals(e.getValue(),b.counting().moles.get(e.getKey()),"what boundary "+e.getKey()+" exchanged");
        assertEquals(a.counting().energy,b.counting().energy,"every boundary's energy");
    }
    /** What each solve asked: its trigger, set points and what it was given, as text (a job's arrays compare by content). */
    private static List<String> contents(List<ColumnSolve.Job> jobs) {
        var out=new ArrayList<String>();
        for(var j:jobs){var s=j.setpoints();var t=j.taken();
            out.add(j.trigger()+" feed="+s.feedRate()+" reflux="+s.refluxRatio()+" condenser="+s.condenserTemperature()+" steam="+Arrays.toString(s.steamPerFeed())
                    +" taken="+Arrays.toString(t.feed())+" h="+t.feedEnthalpy()+" "+t.steam());}
        return out;
    }

    /** The cycle at {@code expected} ran at {@code actual}: a cycle runs once its inlets booked through it, a tick or so later. */
    private static void assertCycle(long expected,long actual,String message){assertTrue(Math.abs(actual-expected)<ColumnOperation.CYCLE_TICKS/2,message+": expected "+expected+", was "+actual);}
    /** A solve's table: everything to the distillate at 330 K, 1 kJ/mol below what the feed brings, so the condenser removes it. */
    static ColumnSolve.Solved table(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model,Setpoints setpoints){return table(model,setpoints,setpoints.steamPerFeed());}
    static ColumnSolve.Solved table(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model,Setpoints setpoints,double[] steam){return table(model,setpoints,steam,Port.DISTILLATE);}
    /** The table at the steam ratios {@code steam}: the water leaves at the steam's own enthalpy, so the closure holds at any ratio. */
    static ColumnSolve.Solved table(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model,Setpoints setpoints,double[] steam,Port port) {
        var n2=EventPathWorld.nitrogen().composition();
        return table(model,setpoints,steam,port,model.flashTP(340,300000,n2.clone(),()->{}).enthalpy()/sum(n2));
    }
    /** The table with the feed at {@code h} J/mol: the products priced 1 kJ/mol below it. */
    static ColumnSolve.Solved table(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model,Setpoints setpoints,double[] steam,Port port,double h) {
        int m=model.componentCount();var n2=EventPathWorld.nitrogen().composition();
        var water=new double[m];water[m-1]=1;double hs=model.flashTP(450,300000,water,()->{}).enthalpy();
        var rows=new double[1][m];Arrays.fill(rows[0],h-1000);rows[0][m-1]=hs;
        var z=new double[m];for(int i=0;i<m;i++)z[i]=n2[i]/sum(n2);
        var all=new double[m];Arrays.fill(all,1);var held=new boolean[m];Arrays.fill(held,true);
        var table=new SplitTable(model.components(),List.of(new SplitTable.Product(port,0,all,330,250000)),0,new double[0],-1000,
                new SplitTable.Reference(z,h,30,steam,1,setpoints,330,new double[steam.length]),held);
        return new ColumnSolve.Solved(table,rows,null,-1000,"test","");
    }
    /** A solver answering every job {@code delay} ticks after it was asked (0: at once): {@link #table}, or a failure where {@code fail} holds. */
    static final class Fake implements ColumnOperation.Solves {
        static final com.wormzjl.icheme.science.column.v3.V3ColumnInput DESIGN;
        static{var c=MaterialCatalog.bundled();DESIGN=com.wormzjl.icheme.science.column.v3.V3ColumnPresets.input(c.presets().column(c.presets().network().defaultColumnPreset()),c);}
        com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model;EventPathWorld world;final long delay;
        java.util.function.Predicate<ColumnSolve.Job> fail=j->false,unfinished=j->false,frozen=j->false;
        /** The hydraulics each table carries (W3): none by default. */
        java.util.function.Function<ColumnSolve.Job,SplitTable.Flood> flood=j->SplitTable.Flood.NONE;
        /** The duties each table carries beyond the condenser's (W4), or null for none. */
        java.util.function.UnaryOperator<SplitTable> duties;
        /** The table at the job's pumparound duties (L4), or null: the fake's own. */
        java.util.function.BiFunction<ColumnSolve.Job,SplitTable,SplitTable> atDuties;
        /** Each pumparound's draw liquid the table's solve sampled (L5), or null: none, as a table solved before L5. */
        java.util.function.Function<ColumnSolve.Job,List<com.wormzjl.icheme.science.fluid.network.HeatCurve>> curves;
        final List<ColumnSolve.Job> jobs=new ArrayList<>();final List<Long> asked=new ArrayList<>();
        final TreeMap<Long,List<Runnable>> due=new TreeMap<>();
        /** The service refuses every job asked from {@link #refuseFrom} to before {@link #refuseUntil} (at capacity, a machine's load); never by default. */
        long refuseFrom=Long.MAX_VALUE,refuseUntil=Long.MIN_VALUE;int refused;
        /** The port the fake's tables send the product to. */
        Port port=Port.DISTILLATE;
        /** Whether the fake's tables are solved at the feed each job was given, as V3 solves it, rather than at 340 K. */
        boolean atTheFeed;
        Fake(long delay){this.delay=delay;}
        /** The columns' design. */
        com.wormzjl.icheme.science.column.v3.V3ColumnInput design=DESIGN;
        public com.wormzjl.icheme.science.column.v3.V3ColumnInput design(ColumnUnit unit){return design;}
        /** The design with its top at {@code top} Pa. */
        Fake top(double top) {
            var d=DESIGN;design=new com.wormzjl.icheme.science.column.v3.V3ColumnInput(d.schemaVersion(),d.packageId(),d.assayId(),d.componentBasis(),d.feedComponentMolarFlowsMolPerSecond(),d.feedTemperatureKelvin(),d.stageCount(),
                    d.feedStageNumber(),top,d.stagePressureDropPascal(),d.specifications(),d.sideDraws(),d.steamFeeds(),d.pumparounds(),d.columnDiameterMetres());
            return this;
        }
        public boolean submit(long unit,ColumnSolve.Job job,java.util.function.Consumer<ColumnSolve.Outcome> done) {
            long now=world.ledger.onlineTick();
            if(now>=refuseFrom&&now<refuseUntil){refused++;return false;}
            jobs.add(job);asked.add(now);
            var taken=job.taken();var ratios=new double[taken.steam().size()];for(int j=0;j<ratios.length;j++)ratios[j]=taken.feedRate()>0?taken.steam().get(j).rate()/taken.feedRate():job.setpoints().steamPerFeed()[j];
            ColumnSolve.Outcome o=frozen.test(job)?new ColumnSolve.Frozen("distillate",new ColumnSolve.Solid("Water","icheme:crystal_ice_ih"),270):fail.test(job)?new ColumnSolve.Failed("test refusal"):unfinished.test(job)?new ColumnSolve.Failed("DEADLINE",true)
                    :atTheFeed&&Double.isFinite(taken.feedEnthalpy())?table(model,job.setpoints(),job.trigger()==DriftBands.Trigger.START?job.setpoints().steamPerFeed():ratios,port,taken.feedEnthalpy())
                    :table(model,job.setpoints(),job.trigger()==DriftBands.Trigger.START?job.setpoints().steamPerFeed():ratios,port);
            if(o instanceof ColumnSolve.Solved s&&flood.apply(job).known())o=new ColumnSolve.Solved(s.table().withFlood(flood.apply(job)),s.enthalpy(),null,s.solvedCondenser(),"test","");
            if(o instanceof ColumnSolve.Solved s&&duties!=null)o=new ColumnSolve.Solved(duties.apply(s.table()),s.enthalpy(),null,s.solvedCondenser(),"test","");
            if(o instanceof ColumnSolve.Solved s&&atDuties!=null)o=new ColumnSolve.Solved(atDuties.apply(job,s.table()),s.enthalpy(),null,s.solvedCondenser(),"test","");
            if(o instanceof ColumnSolve.Solved s&&curves!=null)o=new ColumnSolve.Solved(s.table(),s.enthalpy(),null,s.solvedCondenser(),"test","",null,List.of(),curves.apply(job));
            var answer=o;
            if(delay==0)done.accept(answer);else due.computeIfAbsent(now+delay,t->new ArrayList<>()).add(()->done.accept(answer));
            return true;
        }
        /** Runs the world tick by tick to {@code tick}, each answer at its tick. */
        void runTo(long tick) {
            while(world.ledger.onlineTick()<tick) {
                world.runTo(world.ledger.onlineTick()+1);
                var ready=due.headMap(world.ledger.onlineTick(),true);var answers=new ArrayList<Runnable>();ready.values().forEach(answers::addAll);ready.clear();
                answers.forEach(Runnable::run);
            }
        }
        List<Long> asked(DriftBands.Trigger trigger){var out=new ArrayList<Long>();for(int i=0;i<jobs.size();i++)if(jobs.get(i).trigger()==trigger)out.add(asked.get(i));return out;}
    }

    /**
     * Fixed application (owner Q5, plan section 9): a start asks its solve at the column's first cycle and its table applies at
     * the second cycle after, whether the solve answers at once, before that cycle, or after it (the cycle then waits); the
     * three worlds book the same feed, products and condenser duty bit for bit.
     */
    @Test void aTableAppliesAtTheSecondCycleAfterItsTriggerHoweverLongItsSolveTakes() {
        var worlds=new ArrayList<Rig>();var fakes=new ArrayList<Fake>();
        for(long delay:new long[]{0,150,350}){var f=new Fake(delay);var r=rig(0,f);f.world=r.world();worlds.add(r);fakes.add(f);}
        for(var f:fakes)while(f.asked.isEmpty())f.runTo(f.world.ledger.onlineTick()+1);
        long start=fakes.get(0).asked(DriftBands.Trigger.START).get(0),cycle=worlds.get(0).ops().run(worlds.get(0).unit()).nextCycle-ColumnOperation.CYCLE_TICKS;
        for(int k=0;k<3;k++) {
            var f=fakes.get(k);var r=worlds.get(k);
            assertEquals(List.of(start),f.asked(DriftBands.Trigger.START),"one start solve, at the first cycle");
            var run=r.ops().run(r.unit());
            if(f.delay>ColumnOperation.APPLY_TICKS){f.runTo(start+f.delay-1);assertNull(run.table,"its cycle waits for the solve");}
            while(run.table==null)f.runTo(f.world.ledger.onlineTick()+1);
            assertTrue(r.ops().status(r.unit()).startsWith("RUNNING")||r.ops().status(r.unit()).startsWith("LIMITED"),r.ops().status(r.unit()));
            assertEquals(cycle,run.tableTick,"the start solve was asked at the first cycle");
            assertEquals(run.tableTick+ColumnOperation.APPLY_TICKS,run.applied,"its table applied at the second cycle after");
            f.runTo(3000);
            assertNotNull(r.ops().run(r.unit()).table);
        }
        var ta=worlds.get(0).world().ledger.column(worlds.get(0).unit()).totals();
        assertTrue(ta.taken().total()>20,"the column ran: "+ta.taken().total());
        for(int k=1;k<3;k++) {
            var tb=worlds.get(k).world().ledger.column(worlds.get(k).unit()).totals();
            assertArrayEquals(ta.taken().moles(),tb.taken().moles(),"the feed taken, solve delay "+fakes.get(k).delay);
            assertArrayEquals(ta.produced().moles(),tb.produced().moles(),"the products, solve delay "+fakes.get(k).delay);
            assertEquals(ta.condenser(),tb.condenser(),"the condenser duty, solve delay "+fakes.get(k).delay);
        }
    }
    /**
     * A setpoint edit solves at the next cycle (plan section 6); a refused one asks that one solve and no second (W2): the
     * table stays, the cycle keeps the accepted steam ratio, the status names the refusal and the view carries the accepted
     * set points beside the requested ones. Applying other values solves once more.
     */
    @Test void aRefusedSetpointAsksOneSolveAndTheCycleKeepsTheAcceptedOnes() {
        var f=new Fake(0);var r=rig(0,f,true,false);f.world=r.world();var world=r.world();
        f.runTo(1000);
        var kept=r.ops().run(r.unit()).table;assertNotNull(kept);
        var u=world.ledger.column(r.unit());var s=u.setpoints();
        world.ledger.column(u.withSetpoints(new Setpoints(s.designFeedRate(),s.feedRate(),s.condenserTemperature(),2,s.reboilerPerFeed(),new double[]{.4},s.drawsPerFeed(),s.pumparoundsPerFeed())));
        f.fail=j->j.setpoints().refluxRatio()==2;
        f.runTo(5000);
        var asked=f.asked(DriftBands.Trigger.SETPOINT);
        assertEquals(1,asked.size(),"one solve, no retry: "+asked);
        assertTrue(asked.get(0)<=1000+ColumnOperation.CYCLE_TICKS,"at the next cycle: "+asked);
        var run=r.ops().run(r.unit());
        assertSame(kept,run.table,"the table stays");
        assertTrue(r.ops().status(r.unit()).contains("setpoint solve failed (test refusal)"),r.ops().status(r.unit()));
        assertNotNull(Condition.find(r.ops().conditions(r.unit()),Condition.SETPOINT_REFUSED));
        assertEquals(2,world.ledger.column(r.unit()).setpoints().refluxRatio(),"the requested set points stay the unit's fact");
        // The steam inlet is demanded at the accepted ratio, not the refused one.
        var level=run.levels.get(r.feed()+2).peekLast();
        assertEquals(s.feedRate()*.2,level.rate(),1e-12,"the accepted steam ratio");
        var view=r.ops().view(r.unit(),world.ledger.onlineTick());
        assertNotNull(view.accepted(),"the accepted set points beside the requested ones");
        assertEquals(1,view.accepted().refluxRatio());assertEquals(2,view.setpoints().refluxRatio());
        var steam=view.streams().stream().filter(port->port.port()==Port.STEAM).findFirst().orElseThrow();
        var product=view.streams().stream().filter(port->port.port()==Port.DISTILLATE).findFirst().orElseThrow();
        double[] weights=world.model.molecularWeights();
        double waterWeight=weights[world.model.components().indexOf(SplitTable.WATER)];
        assertEquals(s.feedRate()*.4,steam.targetRate(),1e-12,"the comparison shows the requested ratio");
        assertEquals(steam.targetRate()*waterWeight,steam.targetMassRate(),1e-12);
        var productComponents=run.last.products().getFirst().moles();
        assertTrue(productComponents[world.model.components().indexOf(SplitTable.WATER)]>0,"the product contains steam water");
        double productMass=0,referenceFeedWeight=0;
        var fractions=kept.reference().feedFractions();
        for(int c=0;c<weights.length;c++) {
            productMass+=productComponents[c]*weights[c];
            referenceFeedWeight+=fractions[c]*weights[c];
        }
        double acceptedSteamRatio=kept.reference().steamRatios()[0];
        assertEquals(productMass/run.lastSeconds,product.massRate(),1e-12,"actual uses the complete mixed product account");
        assertEquals(s.feedRate()*(1+acceptedSteamRatio),product.targetRate(),1e-12);
        assertEquals(s.feedRate()*(referenceFeedWeight+acceptedSteamRatio*waterWeight),product.targetMassRate(),1e-12,
                "the expected mixed product uses the accepted reference steam");
        // Other values: one solve, which applies, and the refusal goes.
        f.fail=j->false;var v=world.ledger.column(r.unit());
        world.ledger.column(v.withSetpoints(new Setpoints(s.designFeedRate(),s.feedRate(),s.condenserTemperature(),3,s.reboilerPerFeed(),new double[]{.4},s.drawsPerFeed(),s.pumparoundsPerFeed())));
        f.runTo(world.ledger.onlineTick()+1000);
        assertEquals(2,f.asked(DriftBands.Trigger.SETPOINT).size(),"the new values solved once");
        assertEquals(3,r.ops().run(r.unit()).table.reference().setpoints().refluxRatio());
        assertFalse(r.ops().status(r.unit()).contains("failed"),r.ops().status(r.unit()));
        assertNull(r.ops().view(r.unit(),world.ledger.onlineTick()).accepted(),"accepted and requested agree");
    }
    /**
     * A refused drift state is not solved again while the state taken stays inside its bands, and is solved once outside them
     * (W2): the feed rate cut to half asks a THROUGHPUT solve that is refused; the column runs on the old table for a long
     * time with no second solve; cut to a fifth, outside the refused state's band, it solves once.
     */
    @Test void aRefusedStateIsNotSolvedAgainInsideItsBands() {
        var f=new Fake(0);var r=rig(0,f);f.world=r.world();var world=r.world();
        f.runTo(1500);
        var kept=r.ops().run(r.unit()).table;var u=world.ledger.column(r.unit());
        world.ledger.column(u.withSetpoints(u.setpoints().withFeedRate(.25)));
        f.fail=j->j.trigger()==DriftBands.Trigger.THROUGHPUT;
        f.runTo(8000);
        assertEquals(1,f.asked(DriftBands.Trigger.THROUGHPUT).size(),"one solve of the state: "+f.asked(DriftBands.Trigger.THROUGHPUT));
        assertSame(kept,r.ops().run(r.unit()).table,"the old table runs");
        assertTrue(r.ops().status(r.unit()).contains("the throughput solve failed (test refusal)"),r.ops().status(r.unit()));
        assertTrue(EquipmentAlarm.column(r.ops().conditions(r.unit())).contains(EquipmentAlarm.OFF_TABLE),"the column reads OFF TABLE");
        f.fail=j->false;var v=world.ledger.column(r.unit());long moved=world.ledger.onlineTick();
        world.ledger.column(v.withSetpoints(v.setpoints().withFeedRate(.1)));
        f.runTo(moved+2000);
        // (The fake's tables stand at the design throughput, so its later tables cross THROUGHPUT again: only the first counts here.)
        var asked=f.asked(DriftBands.Trigger.THROUGHPUT);
        assertTrue(asked.size()>=2&&asked.get(1)>moved&&asked.get(1)<=moved+2*ColumnOperation.CYCLE_TICKS,"outside the refused state's band, at the next cycle: "+asked);
        assertNotSame(kept,r.ops().run(r.unit()).table);
        assertFalse(r.ops().status(r.unit()).contains("failed"),r.ops().status(r.unit()));
    }
    /**
     * A start's feed island that carries none of the design's feed (F and (r3) of batch 2026-11-27-port-lines-and-desalter-unit):
     * the 3 bar nitrogen line here, the bundled design's crude. The start solves the design's feed on that island's list, so a
     * refused start is not asked again while the island stays as it is. The feed port names the design's compounds for its
     * island and the column queues one growth of it; once the island carries them, the start is asked again and its table applies.
     */
    @Test void aRefusedStartIsAskedAgainOnceItsFeedIslandCarriesTheDesignsFeed() {
        var f=new Fake(0);f.fail=j->j.trigger()==DriftBands.Trigger.START;
        var r=rig(0,f);f.world=r.world();var world=r.world();
        var ids=world.model.components();var design=new TreeSet<String>();var flows=Fake.DESIGN.feedComponentMolarFlowsMolPerSecond();
        for(int c=0;c<flows.length;c++){String id=Fake.DESIGN.componentBasis().componentId(c);if(flows[c]>0&&ids.contains(id))design.add(id);}
        java.util.function.Supplier<List<String>> island=()->world.coordinator.model(world.registry.owner(r.feed())).components();
        f.runTo(1500);
        assertFalse(island.get().containsAll(design),"the nitrogen line's island lacks the design's feed: "+island.get());
        assertEquals(1,f.asked(DriftBands.Trigger.START).size(),"one start, refused, not asked again: "+f.asked(DriftBands.Trigger.START));
        assertNull(r.ops().run(r.unit()).table);
        assertTrue(r.ops().compounds(r.feed()).containsAll(design),"the feed port names the design's feed: "+r.ops().compounds(r.feed()));
        var edits=new ArrayList<WorldTopologyLedger.Edit>();r.ops().grow(edits::addAll);
        assertEquals(1,edits.size(),"one growth: "+edits);assertEquals(r.feed(),edits.getFirst().id());
        f.fail=j->false;long grown=world.ledger.onlineTick();
        world.registry.submit(edits,world.ledger.nextIdentity(),null);
        f.runTo(grown+1500);
        assertTrue(island.get().containsAll(design),"the island carries the design's feed: "+island.get());
        var starts=f.asked(DriftBands.Trigger.START);
        System.out.printf(Locale.ROOT,"refused start gate: design %d compounds, island %d, starts at %s, grown at %d%n",design.size(),island.get().size(),starts,grown);
        assertEquals(2,starts.size(),"asked again once: "+starts);
        assertTrue(starts.get(1)>grown,"after the island grew: "+starts);
        assertNotNull(r.ops().run(r.unit()).table,"its table applies");
    }
    /**
     * A solve the worker did not finish (a deadline) is not a refusal (W2): it is asked once more 30 s after it applied; a
     * second such failure refuses the state.
     */
    @Test void anUnfinishedSolveIsAskedOnceMore() {
        var f=new Fake(0);var r=rig(0,f);f.world=r.world();var world=r.world();
        f.runTo(1500);
        var u=world.ledger.column(r.unit());
        world.ledger.column(u.withSetpoints(u.setpoints().withFeedRate(.25)));
        f.unfinished=j->j.trigger()==DriftBands.Trigger.THROUGHPUT;
        f.runTo(1600+ColumnOperation.APPLY_TICKS+ColumnOperation.TRANSIENT_WAIT+50);
        assertFalse(r.ops().status(r.unit()).contains("failed"),"the first was no refusal: "+r.ops().status(r.unit()));
        f.runTo(world.ledger.onlineTick()+6000);
        var asked=f.asked(DriftBands.Trigger.THROUGHPUT);
        assertEquals(2,asked.size(),"once more, then no more: "+asked);
        assertCycle(asked.get(0)+ColumnOperation.APPLY_TICKS+ColumnOperation.TRANSIENT_WAIT,asked.get(1),"30 s after the first applied");
        assertTrue(r.ops().status(r.unit()).contains("the throughput solve failed (DEADLINE)"),"the second refuses the state: "+r.ops().status(r.unit()));
    }
    /**
     * A compound that solidifies in the column (owner D6 of batch 2026-11-16-fouling-corrosion): a solve whose product holds a
     * crystal trips the column (FROZEN, UPSET, the alarm UPSET) and the cycle takes nothing; the same state is not asked again;
     * a solve of a state that leaves its bands and finds no crystal clears the trip and installs its table.
     */
    @Test void aSolveThatFindsTheColumnFrozenTripsItUntilACleanSolve() {
        var f=new Fake(0);var r=rig(0,f);f.world=r.world();var world=r.world();var ops=r.ops();long unit=r.unit();
        f.runTo(1500);
        assertTrue(ops.status(unit).startsWith("RUNNING")||ops.status(unit).startsWith("LIMITED"),ops.status(unit));
        assertNull(Condition.find(ops.conditions(unit),Condition.FROZEN),"nothing froze yet");
        var u=world.ledger.column(unit);
        world.ledger.column(u.withSetpoints(u.setpoints().withFeedRate(.25)));
        f.frozen=j->j.trigger()==DriftBands.Trigger.THROUGHPUT;
        f.runTo(1600+ColumnOperation.APPLY_TICKS+50);
        assertTrue(ops.status(unit).startsWith("UPSET: Water solidifies in this column at its distillate"),ops.status(unit));
        assertEquals(Condition.FROZEN,Condition.binding(ops.conditions(unit)).condition());
        assertTrue(EquipmentAlarm.column(ops.conditions(unit)).contains(EquipmentAlarm.UPSET));
        double taken=sum(world.ledger.column(unit).totals().taken().moles());int asked=f.asked(DriftBands.Trigger.THROUGHPUT).size();
        f.runTo(world.ledger.onlineTick()+3000);
        assertEquals(taken,sum(world.ledger.column(unit).totals().taken().moles()),0,"a frozen column takes nothing");
        assertEquals(asked,f.asked(DriftBands.Trigger.THROUGHPUT).size(),"the frozen state is not asked again inside its bands");
        f.frozen=j->false;
        u=world.ledger.column(unit);
        world.ledger.column(u.withSetpoints(u.setpoints().withFeedRate(.4)));
        f.runTo(world.ledger.onlineTick()+3000);
        assertNull(Condition.find(ops.conditions(unit),Condition.FROZEN),ops.status(unit));
        assertFalse(ops.status(unit).startsWith("UPSET"),ops.status(unit));
        assertTrue(sum(world.ledger.column(unit).totals().taken().moles())>taken,"the clean solve's table runs");
    }
    /**
     * A trip (W1.7, F2): the cycle takes nothing and the column's channels still answer, its flows 0 and its pressures and
     * temperatures the table's; the status is UPSET, the binding the closure, the alarm UPSET.
     */
    @Test void aTrippedColumnsChannelsStillAnswer() {
        var r=rig(0);var world=r.world();var ops=r.ops();long unit=r.unit();
        world.runTo(1500);
        var run=ops.run(unit);var t=run.table;
        // A table whose solved condenser duty is a hundred times the closure: the next cycle departs and trips.
        ops.table(unit,new SplitTable(t.axis(),t.products(),t.reboilerPerFeed(),t.pumparoundPerFeed(),100*t.condenserPerFeed(),t.reference(),t.held()),run.enthalpy);
        run.probes=new ColumnUnit.Probes(150000,370,180000,430,145000,330,.15,.3);
        world.runTo(1800);
        assertTrue(ops.last(unit).tripped(),ops.status(unit));
        assertTrue(ops.status(unit).startsWith("UPSET: the condenser duty departs"),ops.status(unit));
        assertEquals(Condition.CLOSURE,ops.last(unit).binding().condition());
        assertTrue(EquipmentAlarm.column(ops.conditions(unit)).contains(EquipmentAlarm.UPSET));
        assertEquals(370,ops.instrument(unit,"COLUMN:top",com.wormzjl.icheme.runtime.instrument.Sensor.Kind.TEMPERATURE).value(),"the table's temperature");
        assertEquals(180000,ops.instrument(unit,"COLUMN:bottom",com.wormzjl.icheme.runtime.instrument.Sensor.Kind.PRESSURE).value(),"the table's pressure");
        assertEquals(0,ops.instrument(unit,"REFLUX",com.wormzjl.icheme.runtime.instrument.Sensor.Kind.FLOW).value(),"no flow");
        assertEquals(0,ops.instrument(unit,"COLUMN_PORT:FEED:0",com.wormzjl.icheme.runtime.instrument.Sensor.Kind.FLOW).value(),"no feed taken");
        assertNotNull(ops.instrument(unit,"COLUMN_PORT:DISTILLATE:0",com.wormzjl.icheme.runtime.instrument.Sensor.Kind.TEMPERATURE),"a product's temperature, the table's");
    }
    /**
     * L0 and L1 of batch 2026-11-17-column-cold-feed: a column started on a feed 40 K colder than its table (the condenser
     * would heat the overhead, and the state's solve is refused) passes it to the bottoms: every mole and joule taken is in
     * the bottoms, no duty is booked, and the bottoms leave at the feed's own temperature. When the feed turns hot the column
     * runs on its table, with no latch.
     */
    @Test void aColdFeedPassesToTheBottomsAtItsTemperatureAndAHotOneRuns() {
        feedTemperature=300;productPort=Port.BOTTOMS;
        var f=new Fake(0);f.port=Port.BOTTOMS;f.fail=j->j.trigger()!=DriftBands.Trigger.START;
        var r=rig(0,f);f.world=r.world();var world=r.world();var ops=r.ops();long unit=r.unit();int m=world.model.componentCount();
        f.runTo(3000);
        var u=world.ledger.column(unit);var totals=u.totals();
        assertTrue(ops.last(unit).passing(),ops.status(unit));
        assertTrue(ops.status(unit).startsWith("PASSING: the condenser would heat the overhead; the column runs as one stage"),ops.status(unit));
        assertTrue(EquipmentAlarm.column(ops.conditions(unit)).contains(EquipmentAlarm.UPSET),"a passing column makes no products");
        assertTrue(totals.taken().total()>40,"the column took its feed: "+totals.taken().total()+" mol");
        for(int i=0;i<m;i++)assertEquals(totals.taken().moles()[i],totals.produced().moles()[i],0,"component "+i+": every taken mole to the bottoms");
        assertEquals(totals.taken().energy(),totals.produced().energy(),0,"at the feed's own energy");
        assertEquals(0,totals.reboiler(),0);assertEquals(0,totals.pumparounds(),0);
        // The condenser's totals hold only the outlet's booking residual, the PH flash's tolerance (L0).
        assertEquals(0,totals.condenser(),1e-6*Math.abs(totals.taken().energy()),"no duty: "+totals.condenser()+" J");
        double given=sum(r.counting().moles.getOrDefault(r.product(),new double[m]));
        assertTrue(given>10,"the bottoms left downstream: "+given+" mol");
        var bottoms=world.coordinator.snapshots().stream().flatMap(s->s.graph().reservoirs().stream()).filter(n->n.id()==r.product()).findFirst().orElseThrow();
        assertEquals(300,bottoms.state().temperature(),1,"the bottoms at the feed's temperature, not the table's 330 K");
        // The feed turns hot: the column runs on its table.
        var source=world.registry.registrations().get(r.source());
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(r.source(),new WorldTopologyLedger.Registration(source.device(),new FluidDeviceSpec(1,340,300000,EventPathWorld.nitrogen().composition()),source.revision()+1))),world.ledger.nextIdentity(),null);
        // From here the fake solves the state it is given, as V3 does (batch 2026-11-23-column-fence-lag, W2): the hot feed's
        // first cycles trip on the cold table's closure, the trip closes the inlets at once, and only a solve of the state
        // taken lets the column run again. With a fence of 440 ticks the old plans kept the hot feed coming for 4.4 cycles
        // after the trip, which warmed the account past the trip on the cold table alone.
        f.fail=j->false;f.atTheFeed=true;
        double before=world.ledger.column(unit).totals().condenser();
        f.runTo(9000);
        var feedAccount=world.ledger.column(unit).station(Port.FEED,0).account();
        System.out.printf(Locale.ROOT,"FENCE_W2_COLD fence=%d feed %.4f mol at %.2f J/mol, taken %.4f mol, the table at %.2f J/mol | %s%n",ops.fence(),feedAccount.total(),feedAccount.energy()/feedAccount.total(),
                world.ledger.column(unit).totals().taken().total(),ops.run(unit).table.reference().feedEnthalpy(),ops.status(unit));
        assertFalse(ops.last(unit).passing(),ops.status(unit));
        assertTrue(ops.status(unit).startsWith("RUNNING")||ops.status(unit).startsWith("LIMITED"),ops.status(unit));
        assertTrue(world.ledger.column(unit).totals().condenser()<before-1000,"the condenser removes heat again: "+world.ledger.column(unit).totals().condenser()+" J");
        assertTrue(world.held.isEmpty(),"no island held: "+world.held);
    }
    /**
     * The table is state the topology unit saves (plan section 12): a world read from its checkpoint resumes the running
     * column on its saved table and windows, takes its feed on, and asks no start solve.
     */
    @Test void aReloadResumesOnTheSavedTableWithoutASolve() {
        var f=new Fake(0);var r=rig(0,f);f.world=r.world();var world=r.world();
        f.runTo(1500);
        var before=r.ops().run(r.unit());assertNotNull(before.table);
        var probes=new ColumnUnit.Probes(150000,370,180000,430,145000,330,.15,.3);before.probes=probes;
        f.runTo(1600);
        double taken=world.ledger.column(r.unit()).totals().taken().total();assertTrue(taken>0,"it ran before the save");
        var bytes=FluidCheckpointCodec.encodeTopology(world.ledger.snapshot());
        var saved=FluidCheckpointCodec.decodeTopology(bytes,world.ledger.onlineTick(),k->world.model);
        var state=saved.columns().get(r.unit()).state();
        assertNotNull(state,"the running unit's engine state is in the topology unit");
        assertArrayEquals(before.table.products().getFirst().recovery(),state.table().products().getFirst().recovery());
        assertArrayEquals(before.enthalpy,state.enthalpy());
        assertEquals(before.tableTick,state.tableTick());
        assertEquals(probes,state.probes(),"accepted probe readings round trip with rebuildable state");
        assertFalse(state.levels().isEmpty(),"the inlet's levels through the fence");
        var again=new EventPathWorld(1,saved,world.entries());
        var g=new Fake(0);g.world=again;g.model=again.model;
        var ops=new ColumnOperation(again.ledger,again.registry,again.coordinator,again.model);
        ops.solves(g);again.coordinator.ports(ops);ops.refresh();
        var restored=ops.view(r.unit(),again.ledger.onlineTick());
        assertEquals(OperationView.Solve.Route.RESTORED,restored.solve().route());
        assertEquals((again.ledger.onlineTick()-saved.columns().get(r.unit()).state().applied())/20d,restored.solve().age(),0,
                "age starts at the accepted tick");
        assertNotNull(ops.run(r.unit()).table,"the saved table at once");
        g.runTo(again.ledger.onlineTick()+1000);
        assertTrue(g.asked(DriftBands.Trigger.START).isEmpty(),"no start solve: "+g.jobs);
        assertTrue(again.ledger.column(r.unit()).totals().taken().total()>taken+10,"it takes its feed on after the reload");
        assertEquals(370,ops.instrument(r.unit(),"COLUMN:top",com.wormzjl.icheme.runtime.instrument.Sensor.Kind.TEMPERATURE).value());
        assertEquals(.15*ops.run(r.unit()).last.feedMoles()/5,ops.instrument(r.unit(),"REFLUX",com.wormzjl.icheme.runtime.instrument.Sensor.Kind.FLOW).value(),1e-12,"internal flow follows accepted throughput after reload");
        // A stopped unit keeps no engine state.
        var u=again.ledger.column(r.unit());assertNull(u.withStations(false,u.stations().stream().map(s->s.withDevice(0)).toList()).state());
    }

    @Test void aColdReloadAsksForAFreshSolveFromTheRegistryOrAnOlderSavedShell() {
        var condenser = ColumnComponents.Condenser.AIR_COOLER;
        var trays = ColumnTrays.of(Fake.DESIGN);
        var components = new ColumnComponents(condenser, ColumnComponents.Pump.STANDARD,
                Collections.nCopies(trays.pumparounds().size(), ColumnComponents.Pump.STANDARD), false, false);
        double diameter = 4;
        var shape = EquipmentShape.column(diameter, trays.withComponents(components).withOperating(ColumnOperatingPoint.of(Fake.DESIGN)),
                EquipmentShape.Heading.NORTH, EquipmentShape.minimumSkirt(diameter));
        for (boolean legacy : List.of(false, true)) {
            var original = rig(0, new Fake(0));
            var world = original.world();
            long unit = original.unit();
            var master = world.ledger.column(unit).master();
            if (!legacy) world.ledger.structure(master, WorldTopologyLedger.Structure.of(shape, Paint.DEFAULT));
            var bytes = FluidCheckpointCodec.encodeTopology(world.ledger.snapshot());
            var saved = FluidCheckpointCodec.decodeTopology(bytes, world.ledger.onlineTick(), k -> world.model);
            var again = new EventPathWorld(1, saved, world.entries());

            var olderShell = new CompoundTag();
            EquipmentShellBlockEntity.writeShape(olderShell, shape);
            olderShell.putString("id", "icheme:equipment_shell");
            olderShell.putIntArray("Cell", new int[] {1, 0, 0});
            var shellAt = new BlockPos(master.x() + 1, master.y(), master.z());
            var solve = new Fake(0);
            solve.world = again;
            solve.model = again.model;
            var equipment = new SavedEquipment();
            var ops = new ColumnOperation(again.ledger, again.registry, again.coordinator,
                    again.model.components(), again.model.molecularWeights());
            ops.solves(new ColumnOperation.Solves() {
                private EquipmentShape structure(ColumnUnit column) {
                    return equipment.at(column.master(), again.ledger::structure, at -> {
                        assertTrue(legacy, "a registry shape needs no shell tag");
                        return shellAt.equals(at) ? olderShell : null;
                    });
                }

                @Override public V3ColumnInput design(ColumnUnit column) {
                    return com.wormzjl.icheme.science.plant.column.ColumnPoint.of(structure(column)).input();
                }

                @Override public ColumnComponents.Condenser condenser(ColumnUnit column) {
                    return SavedEquipment.columnCondenser(structure(column));
                }

                @Override public boolean submit(long id, ColumnSolve.Job job, java.util.function.Consumer<ColumnSolve.Outcome> done) {
                    return solve.submit(id, job, done);
                }
            });
            again.coordinator.ports(ops);
            ops.refresh();
            solve.runTo(again.ledger.onlineTick() + 700);
            var start = solve.jobs.stream().filter(job -> job.trigger() == DriftBands.Trigger.START).findFirst().orElseThrow();
            assertEquals(diameter, start.design().columnDiameterMetres());
            assertEquals(condenser, start.condenser());
            assertNotNull(ops.run(unit).table, "the solve was applied");
        }
    }

    @Test void aLegacyShapeMissIsReadAgainWhenItsChunkLoads() {
        var equipment = new SavedEquipment();
        var master = new PhysicalFluidTopology.Position(EventPathWorld.DIM, 15, 70, 0);
        var owner = new BlockPos(16, 70, 0);
        var shape = EquipmentShape.column(4, ColumnTrays.simple(12, 6), EquipmentShape.Heading.NORTH,
                EquipmentShape.minimumSkirt(4));
        var shell = new CompoundTag();
        EquipmentShellBlockEntity.writeShape(shell, shape);
        shell.putString("id", "icheme:equipment_shell");
        shell.putIntArray("Cell", new int[] {1, 0, 0});
        var tags = new HashMap<BlockPos, CompoundTag>();
        assertNull(equipment.at(master, ignored -> null, tags::get));
        tags.put(owner, shell);
        assertNull(equipment.at(master, ignored -> null, ignored -> fail("the miss must be cached")));

        equipment.invalidate(master.dimension(), ChunkPos.asLong(1, 0));
        assertEquals(shape, equipment.at(master, ignored -> null, tags::get));
        assertEquals(shape, equipment.at(master, ignored -> null, ignored -> fail("the resolved shape must be cached")));
        equipment.invalidate(master);
        tags.clear();
        assertNull(equipment.at(master, ignored -> null, tags::get));
    }

    /**
     * WP8 of batch 2026-11-27-port-lines-and-desalter-unit: the run's first table with hydraulics moves each port to its stage
     * pressure once, the table's drop at its own feed shared over the trays. The Fake's design is the default crude column
     * (40 trays, top 250 kPa); a drop of 1,000 + 3,000 Pa gives 102.56 Pa an interval, so the feed on tray 37 (a void) goes
     * from the rig's 150 kPa to 253.69 kPa and the bottoms (a generator) from 250 kPa to 254.00 kPa. A port with an event
     * queued keeps its move until the event applies; a second table moves nothing; a run restored with its table, and its
     * rebuildProbes solve, move nothing.
     */
    @Test void theRunsFirstTableMovesEachPortToItsStageOnce() {
        productPort=Port.BOTTOMS;
        var f=new Fake(0);f.port=Port.BOTTOMS;f.flood=j->new SplitTable.Flood(1,12,true,1000,3000);var r=rig(0,f);f.world=r.world();var world=r.world();var ops=r.ops();long unit=r.unit();
        f.runTo(1500);
        var run=ops.run(unit);assertNotNull(run.table,ops.status(unit));
        var design=Fake.DESIGN;double interval=4000.0/(design.stageCount()-1),target=design.topPressurePascal()+(design.feedStageNumber()-1)*interval,bottoms=design.topPressurePascal()+(design.stageCount()-1)*interval;
        assertEquals(250_000,design.topPressurePascal());
        assertEquals(253_692.3,target,.1);
        assertEquals(254_000,bottoms,1e-6);
        assertEquals(Map.of(r.feed(),target,r.product(),bottoms),run.moves,"the feed and the bottoms move");
        // A port with an event queued keeps its move until the event applies; the other goes at once.
        var queued=world.ledger.latest().get(r.feed());var outlet=world.ledger.latest().get(r.product());
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(r.feed(),new WorldTopologyLedger.Registration(queued.device(),queued.spec(),queued.revision()+1))),world.ledger.nextIdentity(),null);
        long submitted=world.ledger.onlineTick();
        var edits=new ArrayList<WorldTopologyLedger.Edit>();ops.move(edits::addAll);
        assertEquals(1,edits.size(),"the bottoms only, the feed waits for its queued event: "+edits);
        assertEquals(r.product(),edits.getFirst().id());
        assertEquals(outlet.spec().withPressure(bottoms),edits.getFirst().replacement().spec(),"the spec the same but for its pressure");
        assertEquals(Map.of(r.feed(),target),run.moves);
        world.registry.submit(edits,world.ledger.nextIdentity(),null);edits.clear();
        // The event applies once the islands fenced for it are aligned at its tick.
        for(long cap=world.ledger.onlineTick()+2000;world.ledger.pending(r.feed())&&world.ledger.onlineTick()<cap;)f.runTo(world.ledger.onlineTick()+1);
        assertFalse(world.ledger.pending(r.feed()),"the queued event applied");
        long applied=world.ledger.onlineTick();
        ops.move(edits::addAll);
        assertEquals(1,edits.size(),edits::toString);
        var moved=edits.getFirst();
        assertEquals(r.feed(),moved.id());
        assertEquals(target,moved.replacement().spec().pressure(),0);
        assertEquals(queued.revision()+2,moved.replacement().revision());
        assertEquals(queued.spec().withPressure(target),moved.replacement().spec(),"the spec the same but for its pressure");
        assertTrue(run.moves.isEmpty());
        world.registry.submit(edits,world.ledger.nextIdentity(),null);
        f.runTo(world.ledger.onlineTick()+300);
        double node=Double.NaN,outletNode=Double.NaN;
        for(var island:world.coordinator.snapshots())for(var n:island.graph().reservoirs()){if(n.id()==r.feed())node=n.state().pressure();if(n.id()==r.product())outletNode=n.state().pressure();}
        System.out.printf(Locale.ROOT,"port move gate: feed %.1f Pa to %.1f Pa, node %.1f Pa; bottoms %.1f Pa to %.1f Pa, node %.1f Pa; queued event applied %d ticks after its submission; status %s%n",
                queued.spec().pressure(),target,node,outlet.spec().pressure(),bottoms,outletNode,applied-submitted,ops.status(unit));
        assertEquals(target,node,1e-6,"the feed's node at its stage");
        assertEquals(bottoms,outletNode,1e-6,"the bottoms' node at its stage");
        assertTrue(ops.status(unit).startsWith("RUNNING"),ops.status(unit));
        // A second table moves nothing.
        ops.table(unit,run.table.withFlood(new SplitTable.Flood(1,12,true,2000,6000)),run.enthalpy);
        assertTrue(run.moves.isEmpty(),"a later table: "+run.moves);
        // A run restored with its table moves nothing, nor does the solve that rebuilds its probes.
        var bytes=FluidCheckpointCodec.encodeTopology(world.ledger.snapshot());
        var saved=FluidCheckpointCodec.decodeTopology(bytes,world.ledger.onlineTick(),k->world.model);
        var again=new EventPathWorld(1,saved,world.entries());
        var g=new Fake(0);g.world=again;g.model=again.model;g.flood=f.flood;
        var restored=new ColumnOperation(again.ledger,again.registry,again.coordinator,again.model);
        restored.solves(g);again.coordinator.ports(restored);restored.refresh();
        var back=restored.run(unit);
        assertNotNull(back.table,"restored with its table");
        assertTrue(back.moves.isEmpty(),"a restored run: "+back.moves);
        g.runTo(again.ledger.onlineTick()+1000);
        assertFalse(g.jobs.isEmpty(),"its probes are rebuilt by a solve");
        assertTrue(back.moves.isEmpty(),"after the rebuildProbes solve: "+back.moves);
        assertEquals(target,again.ledger.latest().get(r.feed()).spec().pressure(),0,"the feed keeps its stage pressure");
    }
    /**
     * WP8: a port with an event already queued when the run's first table is installed (the save window's one path: its move
     * waits in memory) keeps its move through every call while the event waits, and a later call moves it once the event
     * applied. The start is refused so the table is installed by hand, behind the queued event.
     */
    @Test void aPortWithAnEventQueuedAtTheFirstTableIsMovedByALaterCall() {
        var f=new Fake(0);f.fail=j->true;var r=rig(0,f);f.world=r.world();var world=r.world();var ops=r.ops();long unit=r.unit();
        f.runTo(1500);
        var run=ops.run(unit);assertNull(run.table,ops.status(unit));
        var queued=world.ledger.latest().get(r.feed());
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(r.feed(),new WorldTopologyLedger.Registration(queued.device(),queued.spec(),queued.revision()+1))),world.ledger.nextIdentity(),null);
        assertTrue(world.ledger.pending(r.feed()),"queued before the table");
        var u=world.ledger.column(unit);var s=table(world.model,u.setpoints());
        ops.table(unit,s.table().withFlood(new SplitTable.Flood(1,12,true,1000,3000)),s.enthalpy());
        var design=Fake.DESIGN;double target=design.topPressurePascal()+(design.feedStageNumber()-1)*4000.0/(design.stageCount()-1);
        assertEquals(Map.of(r.feed(),target),run.moves,"the feed's move, taken at the install");
        var edits=new ArrayList<WorldTopologyLedger.Edit>();ops.move(edits::addAll);
        assertTrue(edits.isEmpty(),"waits for the queued event: "+edits);
        assertEquals(Map.of(r.feed(),target),run.moves,"kept");
        int calls=0;
        for(long cap=world.ledger.onlineTick()+2000;world.ledger.pending(r.feed())&&world.ledger.onlineTick()<cap;calls++){f.runTo(world.ledger.onlineTick()+1);if(world.ledger.pending(r.feed())){ops.move(edits::addAll);assertTrue(edits.isEmpty(),edits::toString);}}
        assertFalse(world.ledger.pending(r.feed()),"the queued event applied");
        assertEquals(Map.of(r.feed(),target),run.moves,"still kept until a call");
        ops.move(edits::addAll);
        System.out.printf(Locale.ROOT,"queued port gate: kept through %d ticks, then %s%n",calls,edits);
        assertEquals(1,edits.size(),edits::toString);
        assertEquals(r.feed(),edits.getFirst().id());
        assertEquals(queued.spec().withPressure(target),edits.getFirst().replacement().spec());
        assertEquals(queued.revision()+2,edits.getFirst().replacement().revision());
        assertTrue(run.moves.isEmpty());
        edits.clear();ops.move(edits::addAll);
        assertTrue(edits.isEmpty(),"moved once: "+edits);
    }
    /** A first table without hydraulics (the Fake's default, a prescribed drop) moves no port (WP8). */
    @Test void aFirstTableWithoutHydraulicsMovesNoPort() {
        var f=new Fake(0);var r=rig(0,f);f.world=r.world();
        f.runTo(1500);
        var run=r.ops().run(r.unit());
        assertNotNull(run.table,r.ops().status(r.unit()));
        assertTrue(run.moves.isEmpty(),run.moves::toString);
    }
    /** A solver's hydraulics where the worst tray stands at 0.6 of flood per unit of reflux ratio at the design feed (0.5 mol/s): tray 12, vapour limited. */
    private static SplitTable.Flood floodByReflux(ColumnSolve.Job job){return new SplitTable.Flood(.6*job.setpoints().refluxRatio()/.5,12,true,1000,3000);}
    private void reflux(Rig r,double ratio){var u=r.world().ledger.column(r.unit());var s=u.setpoints();
        r.world().ledger.column(u.withSetpoints(new Setpoints(s.designFeedRate(),s.feedRate(),s.condenserTemperature(),ratio,s.reboilerPerFeed(),s.steamPerFeed(),s.drawsPerFeed(),s.pumparoundsPerFeed())));}
    /**
     * T5 and T7 (batch 2026-11-10-column-failure-modes, W3.1, W3.2): a reflux raised from 1 to 2 solves to 120 % of flood at
     * the set feed; the cycle takes 1/1.2 of it, the status reads the limit and the alarm FLOODING is raised, the channels
     * answer through it (the live drop, the feed). Lowered to 1.5 the feed comes back whole, at 90 % of flood: HIGH LOAD on
     * the line and no alarm. No solve beyond the two set-point solves.
     */
    @Test void aRefluxThatFloodsCutsTheFeedToItsLimitAndLoweringItLiftsIt() {
        var f=new Fake(0);f.flood=ColumnRunTest::floodByReflux;var r=rig(0,f);f.world=r.world();var world=r.world();var ops=r.ops();long unit=r.unit();
        f.runTo(1500);
        assertTrue(ops.status(unit).startsWith("RUNNING"),ops.status(unit));
        assertTrue(EquipmentAlarm.column(ops.conditions(unit)).isEmpty(),"60 % of flood: nothing");
        reflux(r,2);
        f.runTo(3000);
        assertEquals(1,f.asked(DriftBands.Trigger.SETPOINT).size());
        assertTrue(ops.status(unit).startsWith("LIMITED: flooding, 83 %"),ops.status(unit));
        assertTrue(ops.status(unit).contains("tray 13 at 100 % of flood"),ops.status(unit));
        var last=ops.last(unit);
        assertEquals(Condition.FLOODING,last.binding().condition());
        assertEquals(.5/1.2,last.feedMoles()/5,1e-9,"the feed taken falls to the cap");
        assertEquals(java.util.Set.of(EquipmentAlarm.FLOODING),EquipmentAlarm.column(ops.conditions(unit)),"FLOODING while the limit binds");
        var high=Condition.find(ops.conditions(unit),Condition.HIGH_LOAD);
        assertNotNull(high);assertEquals(1,high.value(),1e-9);
        // The channels answer during a limit: the live drop at the feed taken (the fake's tables stand at the design rate), the feed.
        double drop=ops.instrument(unit,ColumnOperation.DIFFERENTIAL,com.wormzjl.icheme.runtime.instrument.Sensor.Kind.PRESSURE).value();
        assertEquals(1000/1.44+3000,drop,1e-6,"the dry drop by the square of the feed, the liquid head as solved");
        assertTrue(ops.instrument(unit,"COLUMN_PORT:FEED:0",com.wormzjl.icheme.runtime.instrument.Sensor.Kind.FLOW).value()>0);
        reflux(r,1.5);
        f.runTo(4500);
        assertEquals(2,f.asked(DriftBands.Trigger.SETPOINT).size(),"two set-point solves and no other: "+f.jobs.stream().map(ColumnSolve.Job::trigger).toList());
        assertEquals(1,f.asked(DriftBands.Trigger.START).size());
        assertEquals(3,f.jobs.size(),"no solve beyond the start and the two set points");
        assertTrue(ops.status(unit).startsWith("RUNNING; tray 13 at 90 % of flood"),ops.status(unit));
        assertEquals(.5,ops.last(unit).feedMoles()/5,1e-9,"the whole set feed");
        assertTrue(EquipmentAlarm.column(ops.conditions(unit)).isEmpty(),"HIGH LOAD raises no alarm");
    }
    /**
     * T8 (W3, step 6): the table's hydraulics are state the topology unit saves. A restored state limits as before the save,
     * with no solve; a state written without them (here: an empty flood record, which reads as absent) is dropped, and the
     * unit then solves once from its start.
     */
    /**
     * A feed-rate loop (W6.3): a planned feed below the set rate holds the feed the cycle takes at the plan; a plan above
     * the set rate changes nothing; with no plan (the loop off) the set rate returns. The unit's saved set points stay.
     */
    @Test void aFeedLoopsPlanHoldsTheFeedBelowTheSetRateAndOffReturnsIt() {
        var f=new Fake(0);var r=rig(0,f);f.world=r.world();var world=r.world();
        double[] plan={Double.NaN};
        r.ops().feedPlans(u->plan[0]);
        f.runTo(1500);
        var saved=world.ledger.column(r.unit()).setpoints();
        double seconds=ColumnOperation.CYCLE_TICKS/20.0;
        double free=r.ops().run(r.unit()).last.feedMoles()/seconds;
        assertTrue(free>0,"the column takes feed");
        plan[0]=free/2;
        f.runTo(3000);
        assertEquals(free/2,r.ops().run(r.unit()).last.feedMoles()/seconds,free*.02,"the feed held at the plan");
        assertEquals(free/2,r.ops().feedRate(world.ledger.column(r.unit())),1e-12);
        assertSame(saved,world.ledger.column(r.unit()).setpoints(),"the saved set points do not change");
        plan[0]=saved.feedRate()*2;
        assertEquals(saved.feedRate(),r.ops().feedRate(world.ledger.column(r.unit())),0,"a plan above the set rate: the set rate");
        plan[0]=Double.NaN;
        f.runTo(4500);
        assertEquals(free,r.ops().run(r.unit()).last.feedMoles()/seconds,free*.02,"no plan: the set rate returns");
        assertSame(saved,world.ledger.column(r.unit()).setpoints());
    }
    /**
     * A planned set point (control system brief 17, step 3): a controller's reflux ratio asks one SETPOINT solve and the cycle
     * runs on its table; the saved set points do not change and the page's entry shows them; with the plan gone one more
     * SETPOINT solve returns the saved ones. Every component and the energy close over both changes.
     */
    @Test void aPlannedSetPointSolvesOnceAndTheSavedOnesReturnWhenItGoes() {
        var f=new Fake(0);var r=rig(0,f);f.world=r.world();var world=r.world();int m=world.model.componentCount();
        double[] reflux={Double.NaN};
        r.ops().setPlans((unit,saved)->Double.isNaN(reflux[0])?null:saved.withRefluxRatio(reflux[0]));
        f.runTo(1500);
        var saved=world.ledger.column(r.unit()).setpoints();
        assertTrue(f.asked(DriftBands.Trigger.SETPOINT).isEmpty());
        reflux[0]=saved.refluxRatio()*2;
        f.runTo(3000);
        assertEquals(1,f.asked(DriftBands.Trigger.SETPOINT).size(),"one solve of the plan");
        assertEquals(reflux[0],r.ops().run(r.unit()).table.reference().setpoints().refluxRatio(),"the cycle runs on the plan's table");
        assertSame(saved,world.ledger.column(r.unit()).setpoints(),"the saved set points do not change");
        var view=r.ops().view(r.unit(),world.ledger.onlineTick());
        assertEquals(saved.refluxRatio(),view.setpoints().refluxRatio(),"the page's entry holds the saved value");
        assertNull(view.accepted(),"the set points in force are the table's");
        reflux[0]=Double.NaN;
        f.runTo(4500);
        assertEquals(2,f.asked(DriftBands.Trigger.SETPOINT).size(),"one more solve, back to the saved set points");
        assertEquals(saved.refluxRatio(),r.ops().run(r.unit()).table.reference().setpoints().refluxRatio());
        assertEquals(3,f.jobs.size(),"no solve beyond the start and the two set points");
        closes(r.counting(),world.ledger.column(r.unit()),r.feed(),r.product(),m);
    }
    /**
     * A plan refused (brief 17, step 3): a planned set point whose solve fails raises SETPOINT_REFUSED and the column keeps its
     * table, solving it no more; a plan the set points themselves refuse is dropped with SETPOINT_REFUSED, asks no solve, and
     * the saved set points act.
     */
    @Test void aRefusedPlanRaisesSetpointRefusedAndTheColumnKeepsItsTable() {
        var f=new Fake(0);var r=rig(0,f);f.world=r.world();var world=r.world();
        var plan=new java.util.concurrent.atomic.AtomicReference<ColumnOperation.SetPlans>((unit,saved)->null);
        r.ops().setPlans((unit,saved)->plan.get().plan(unit,saved));
        f.runTo(1500);
        var kept=r.ops().run(r.unit()).table;assertNotNull(kept);
        f.fail=j->j.setpoints().refluxRatio()==7;
        plan.set((unit,saved)->saved.withRefluxRatio(7));
        f.runTo(3000);
        assertEquals(1,f.asked(DriftBands.Trigger.SETPOINT).size(),"one solve, no retry");
        assertSame(kept,r.ops().run(r.unit()).table,"the table stays");
        assertNotNull(Condition.find(r.ops().conditions(r.unit()),Condition.SETPOINT_REFUSED));
        plan.set((unit,saved)->{throw new IllegalArgumentException("test refusal");});
        f.runTo(4500);
        assertEquals(1,f.asked(DriftBands.Trigger.SETPOINT).size(),"the saved set points are the table's: no solve");
        assertSame(kept,r.ops().run(r.unit()).table);
        var refusal=Condition.find(r.ops().conditions(r.unit()),Condition.SETPOINT_REFUSED);
        assertNotNull(refusal);assertTrue(refusal.text().contains("test refusal"),refusal.text());
        assertTrue(r.ops().status(r.unit()).startsWith("RUNNING"),r.ops().status(r.unit()));
    }
    /**
     * Set points before the first run (W7): {@code editColumn} gives a column that never ran a stopped unit with no stations
     * on the edited set points. The facts carry it through a save, and the engine runs no cycle for it.
     */
    @Test void aStoppedUnitWithNoStationsSurvivesTheFacts() {
        var f=new Fake(0);var r=rig(0,f);f.world=r.world();var world=r.world();
        var design=world.ledger.column(r.unit()).setpoints();
        var edited=new Setpoints(design.designFeedRate(),design.feedRate()/2,design.condenserTemperature(),design.refluxRatio()*1.1,design.reboilerPerFeed(),
                design.steamPerFeed(),design.drawsPerFeed(),design.pumparoundsPerFeed());
        var master=new PhysicalFluidTopology.Position("minecraft:overworld",500,64,500);
        var stopped=new ColumnUnit(world.ledger.reserve(1),master,false,edited,List.of(),ColumnUnit.Totals.empty(world.model.componentCount()));
        world.ledger.column(stopped);r.ops().refresh();
        f.runTo(300);
        assertNull(r.ops().run(stopped.id()),"no run for a stopped unit");
        var saved=FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(world.ledger.snapshot()),world.ledger.onlineTick(),k->world.model);
        var back=saved.columns().get(stopped.id());
        assertNotNull(back,"the stopped unit is a fact of the save");
        assertFalse(back.running());
        assertTrue(back.stations().isEmpty());
        assertEquals(master,back.master());
        assertFalse(back.setpoints().intensivelyDiffers(edited),"its set points round trip");
        assertEquals(edited.feedRate(),back.setpoints().feedRate(),0);
    }
    @Test void aSavedFloodLimitRestoresAndAStateWithoutItSolvesAgain() {
        var f=new Fake(0);f.flood=j->new SplitTable.Flood(1.2/.5,12,true,1000,3000);var r=rig(0,f);f.world=r.world();var world=r.world();
        f.runTo(1500);
        assertTrue(r.ops().status(r.unit()).startsWith("LIMITED: flooding, 83 %"),r.ops().status(r.unit()));
        // Accepted readings, as a real solve leaves them: a state without them rebuilds them by a solve.
        r.ops().run(r.unit()).probes=new ColumnUnit.Probes(150000,370,180000,430,145000,330,.15,.3);
        f.runTo(1600);
        var bytes=FluidCheckpointCodec.encodeTopology(world.ledger.snapshot());
        var saved=FluidCheckpointCodec.decodeTopology(bytes,world.ledger.onlineTick(),k->world.model);
        assertEquals(f.flood.apply(null),saved.columns().get(r.unit()).state().table().flood(),"the hydraulics round trip");
        var again=new EventPathWorld(1,saved,world.entries());
        var g=new Fake(0);g.world=again;g.model=again.model;
        var ops=new ColumnOperation(again.ledger,again.registry,again.coordinator,again.model);
        ops.solves(g);again.coordinator.ports(ops);ops.refresh();
        g.runTo(again.ledger.onlineTick()+1000);
        assertTrue(g.jobs.isEmpty(),"no solve: "+g.jobs);
        assertTrue(ops.status(r.unit()).startsWith("LIMITED: flooding, 83 %"),"it limits as before the save: "+ops.status(r.unit()));
        // The same state with its flood record empty: dropped by the reader, so the unit solves again.
        var u=world.ledger.column(r.unit());
        var state=FluidFacts.topologyState(List.of(),Map.of(u.id(),u));
        var flood=u.state().table().flood();
        var record=new java.io.ByteArrayOutputStream();record.write(5);
        for(double v:new double[]{flood.perFeed()}){long bits=Double.doubleToRawLongBits(v);for(int s=56;s>=0;s-=8)record.write((int)(bits>>>s));}
        record.write(flood.tray());record.write(flood.vapourLimited()?1:0);
        for(double v:new double[]{flood.dryPascal(),flood.liquidPascal()}){long bits=Double.doubleToRawLongBits(v);for(int s=56;s>=0;s-=8)record.write((int)(bits>>>s));}
        byte[] needle=record.toByteArray();int at=-1;
        for(int i=0;i+needle.length<=state.length&&at<0;i++)if(Arrays.equals(state,i,i+needle.length,needle,0,needle.length))at=i;
        assertTrue(at>0,"the flood record in the state");
        var older=new byte[state.length-needle.length+1];System.arraycopy(state,0,older,0,at);older[at]=0;System.arraycopy(state,at+needle.length,older,at+1,state.length-at-needle.length);
        assertNull(FluidFacts.topologyState(older,0,older.length).columns().get(u.id()),"a state without its hydraulics is dropped");
        var bare=new EventPathWorld(1,saved,world.entries());bare.ledger.column(bare.ledger.column(r.unit()).withState(null));
        var h=new Fake(0);h.world=bare;h.model=bare.model;h.flood=f.flood;
        var fresh=new ColumnOperation(bare.ledger,bare.registry,bare.coordinator,bare.model);
        fresh.solves(h);bare.coordinator.ports(fresh);fresh.refresh();
        h.runTo(bare.ledger.onlineTick()+1000);
        assertEquals(1,h.asked(DriftBands.Trigger.START).size(),"one start solve");
        assertTrue(fresh.status(r.unit()).startsWith("LIMITED: flooding, 83 %"),fresh.status(r.unit()));
    }
    /**
     * A finding of stage 1 (W3, step 7b): the condenser's water reads its ceiling from the accepted condenser temperature, not
     * a requested one whose solve has not applied.
     */
    @Test void theWatersCeilingFollowsTheAcceptedCondenserTemperature() {
        var r=rig(0,null,false,false,true);var world=r.world();var ops=r.ops();
        world.runTo(1500);
        var u=world.ledger.column(r.unit());var s=u.setpoints();
        world.ledger.column(u.withSetpoints(new Setpoints(s.designFeedRate(),s.feedRate(),320,s.refluxRatio(),s.reboilerPerFeed(),s.steamPerFeed(),s.drawsPerFeed(),s.pumparoundsPerFeed())));
        world.runTo(1800);
        var read=ops.heatRead(PhysicalFluidTopology.sideIdentity(r.tube()),PhysicalFluidTopology.sideIdentity(r.shell()),world.ledger.onlineTick(),5,0);
        assertEquals(330-com.wormzjl.icheme.science.equipment.HeatSides.WATER_APPROACH,read.ceiling(),1e-12,"the accepted 330 K less the approach");
    }
    /**
     * A blocked product cuts the feed (plan section 7, owner Q1): with nothing downstream of the product valve the outlet's
     * buffer fills to 120 s of design production, the cycle's throughput falls to nothing, and the feed valve closes on
     * the inlet's full account.
     */
    @Test void aBlockedProductCutsTheFeed() {
        var r=rig(0,null,false,true);var world=r.world();
        world.runTo(5000);
        double arrived=-sum(r.counting().moles.getOrDefault(r.feed(),new double[1]));
        world.runTo(6000);
        var u=world.ledger.column(r.unit());
        assertTrue(r.ops().status(r.unit()).startsWith("LIMITED: outlet"),r.ops().status(r.unit()));
        double held=u.station(Port.DISTILLATE,0).account().total(),buffer=.5*(ColumnOperation.BUFFER_CYCLES*ColumnOperation.CYCLE_TICKS/20.0);
        assertEquals(com.wormzjl.icheme.science.plant.column.Condition.PRODUCT_FULL,r.ops().last(r.unit()).binding().condition());
        assertTrue(EquipmentAlarm.column(r.ops().conditions(r.unit())).contains(EquipmentAlarm.BLOCKED),"the column raises BLOCKED: "+r.ops().conditions(r.unit()));
        assertEquals(buffer,held,1e-6*buffer,"the outlet holds its full buffer");
        assertEquals(held,u.totals().taken().total(),1e-9,"the column took what its outlet holds, no more");
        double later=-sum(r.counting().moles.getOrDefault(r.feed(),new double[1]));
        // The inlet's gain falls to 0 as its account reaches twice its aim: the valve closes on the full account. With a fence
        // of 0 it reads the account's level of the last cycle and approaches the full account by its time constant (the aim,
        // 30 s), never past it; with 440 ticks it read a level 4.4 cycles old, overshot into the closed clamp and stood shut.
        double full=2*.5*r.ops().inletAimSeconds(),feedHeld=u.station(Port.FEED,0).account().total();
        System.out.printf(Locale.ROOT,"FENCE_W2_BLOCKED fence=%d arrived to 5000 %.6f mol, in the last 50 s %.6f mol; feed account %.6f mol of a full %.6f%n",r.ops().fence(),arrived,later-arrived,feedHeld,full);
        assertEquals(full,feedHeld,1e-3*full,"the feed account stands full");
        assertTrue(feedHeld<=full*(1+1e-9),"never past it");
        assertTrue(later-arrived<.01*.5*50,"the feed valve closes: "+(later-arrived)+" mol in the last 50 s, against 25 mol open");
        // Past 29.985 mol the gain is under a thousandth and the inlet plans no stream (W4): the valve stands shut.
        world.runTo(6100);double shut=-sum(r.counting().moles.getOrDefault(r.feed(),new double[1]));
        world.runTo(7100);double after=-sum(r.counting().moles.getOrDefault(r.feed(),new double[1]));
        System.out.printf(Locale.ROOT,"W4_BLOCKED arrived from 6100 to 7100 %.6e mol; feed account %.6f mol%n",after-shut,world.ledger.column(r.unit()).station(Port.FEED,0).account().total());
        assertEquals(0,after-shut,1e-9,"past the floor nothing arrives");
    }
    /**
     * A product the column makes less of does not fill its receiver: the outlet, blocked and half full, keeps its buffer when the make halves,
     * and the column runs on until that is full.
     */
    @Test void aReceiverDoesNotShrinkWithTheMake() {
        assertEquals(10,ColumnOperation.capacity(10,null,12),0);assertEquals(20,ColumnOperation.capacity(10,20.0,12),0);
        assertEquals(10,ColumnOperation.capacity(10,20.0,9),0);assertEquals(30,ColumnOperation.capacity(30,20.0,12),0);
        var r=rig(0,null,false,true);var world=r.world();
        double buffer=.5*(ColumnOperation.BUFFER_CYCLES*ColumnOperation.CYCLE_TICKS/20.0);
        java.util.function.DoubleSupplier held=()->world.ledger.column(r.unit()).station(Port.DISTILLATE,0).account().total();
        while(held.getAsDouble()<.6*buffer)world.runTo(world.ledger.onlineTick()+100);
        var u=world.ledger.column(r.unit());var s=u.setpoints();
        world.ledger.column(u.withSetpoints(new Setpoints(s.designFeedRate()/2,s.feedRate()/2,s.condenserTemperature(),s.refluxRatio(),s.reboilerPerFeed(),s.steamPerFeed(),s.drawsPerFeed(),s.pumparoundsPerFeed())));
        world.runTo(world.ledger.onlineTick()+1000);
        assertTrue(held.getAsDouble()>.65*buffer,"it still takes feed: "+held.getAsDouble()+" of "+buffer+" mol, "+r.ops().status(r.unit()));
        world.runTo(world.ledger.onlineTick()+6000);
        assertEquals(buffer,held.getAsDouble(),1e-6*buffer,"full at what it could hold before");
        assertEquals(com.wormzjl.icheme.science.plant.column.Condition.PRODUCT_FULL,r.ops().last(r.unit()).binding().condition());
    }
    /**
     * Rule B with A where a solve fails (owner Q1, C1): the steam supply lost, the column first takes its feed as it comes
     * and solves on the short steam's ratio; that solve refused (no steam, no reboiler), it cuts every input together, so the
     * feed stops, and says so. While the steam stays lost its shortage stays inside the refused state's bands: no solve is
     * asked again (W2). The steam back, rule A clears and rule B takes it.
     */
    @Test void underRuleBAShortSteamSolvesOnItsRatioAndAFailedSolveFallsBackToA() {
        var f=new Fake(0);var r=rig(0,f,true,false);f.world=r.world();var world=r.world();
        f.runTo(2500);
        assertTrue(world.ledger.column(r.unit()).totals().taken().total()>20,"it ran on its steam");
        int settled=f.asked(DriftBands.Trigger.STEAM_RATIO).size();
        f.fail=j->j.taken().steam().getFirst().rate()==0;
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(r.steamSource(),null)),world.ledger.nextIdentity(),null);
        long lost=world.ledger.onlineTick();
        while(r.ops().run(r.unit()).ruleA==false&&world.ledger.onlineTick()<lost+4000)f.runTo(world.ledger.onlineTick()+10);
        var run=r.ops().run(r.unit());
        assertTrue(run.ruleA,"a failed solve of the lost steam brought rule A: "+f.jobs.stream().map(j->j.trigger()+" "+j.taken().steam().getFirst().rate()).toList());
        var asked=f.asked(DriftBands.Trigger.STEAM_RATIO);
        assertTrue(asked.size()>settled,"it solved on the short steam");
        assertTrue(r.ops().status(r.unit()).contains("rule A")&&r.ops().status(r.unit()).contains("steam"),r.ops().status(r.unit()));
        double before=world.ledger.column(r.unit()).totals().taken().total();
        f.runTo(world.ledger.onlineTick()+500);
        assertEquals(before,world.ledger.column(r.unit()).totals().taken().total(),1e-9,"rule A: no steam, no feed taken");
        // The steam still lost: its shortage stays inside the refused state's bands, so no solve is asked again and A stays.
        int refused=f.asked(DriftBands.Trigger.STEAM_RATIO).size();
        f.runTo(world.ledger.onlineTick()+3000);
        assertEquals(refused,f.asked(DriftBands.Trigger.STEAM_RATIO).size(),"no solve of the refused state again: "+f.asked(DriftBands.Trigger.STEAM_RATIO));
        assertTrue(r.ops().run(r.unit()).ruleA,"rule A stays while the steam is lost");
        // The steam back: no longer short, rule A clears and the column takes its feed again under rule B.
        var water=new double[world.model.componentCount()];water[water.length-1]=1;
        world.place(0,64,2,Kind.GENERATOR,Direction.EAST,new FluidDeviceSpec(1,450,300000,water),.05);
        double stopped=world.ledger.column(r.unit()).totals().taken().total();
        f.runTo(world.ledger.onlineTick()+3000);
        assertFalse(r.ops().run(r.unit()).ruleA,"rule A cleared: "+r.ops().status(r.unit()));
        assertTrue(world.ledger.column(r.unit()).totals().taken().total()>stopped+10,"the feed is taken again");
    }
    /**
     * A steam lost at once on a table whose closure the steam carries (batch 2026-11-10-column-failure-modes, stage 5 case 3):
     * rule B's first short cycle trips. The solve that trip asks is of what moved, the steam's ratio, not a closure's; its
     * refusal brings rule A, which cuts the feed with the steam: LIMITED with LOW STEAM, no longer tripped. A trip asking a
     * closure solve instead stood UPSET with its inlets closed, so the steam back never reached it.
     */
    @Test void aTripOnALostSteamAsksTheSteamsSolveAndARefusalFallsBackToA() {
        var f=new Fake(0);var r=rig(0,f,true,false);f.world=r.world();var world=r.world();var ops=r.ops();long unit=r.unit();
        f.runTo(2500);
        assertTrue(world.ledger.column(unit).totals().taken().total()>20,"it ran on its steam");
        // The water leaves 3000 J/mol above the steam's enthalpy, the solved condenser duty with it: at the design's 0.2 mol
        // of steam per mol of feed the closure holds, and without the steam it departs 150 %.
        var run=ops.run(unit);var t=run.table;double x=3000;
        var enthalpy=Arrays.stream(run.enthalpy).map(double[]::clone).toArray(double[][]::new);enthalpy[0][enthalpy[0].length-1]+=x;
        ops.table(unit,new SplitTable(t.axis(),t.products(),t.reboilerPerFeed(),t.pumparoundPerFeed(),t.condenserPerFeed()+.2*x,t.reference(),t.held()),enthalpy);
        f.fail=j->j.trigger()!=DriftBands.Trigger.START;
        int before=f.jobs.size();
        // The steam lost at once: its source gone and its port's account emptied.
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(r.steamSource(),null)),world.ledger.nextIdentity(),null);
        var u=world.ledger.column(unit);var stations=new ArrayList<ColumnUnit.Station>();
        for(var s:u.stations())stations.add(s.port()==Port.STEAM?s.withAccount(Account.empty(world.model.componentCount())):s);
        world.ledger.column(u.withStations(u.running(),stations));
        long lost=world.ledger.onlineTick();
        while(!ops.run(unit).ruleA&&world.ledger.onlineTick()<lost+4000)f.runTo(world.ledger.onlineTick()+10);
        var asked=f.jobs.subList(before,f.jobs.size()).stream().map(ColumnSolve.Job::trigger).toList();
        assertFalse(asked.isEmpty(),"the trip asked a solve");
        assertEquals(DriftBands.Trigger.STEAM_RATIO,asked.getFirst(),"the trip's solve is the steam's: "+asked);
        assertFalse(asked.contains(DriftBands.Trigger.CLOSURE),"no closure solve: "+asked);
        assertTrue(ops.run(unit).ruleA,"its refusal brought rule A: "+ops.status(unit));
        f.runTo(world.ledger.onlineTick()+2*ColumnOperation.CYCLE_TICKS);
        assertFalse(ops.last(unit).tripped(),"rule A cuts the feed with the steam, no trip: "+ops.status(unit));
        assertEquals(Condition.STEAM_SHORT,ops.last(unit).binding().condition(),ops.status(unit));
        assertTrue(EquipmentAlarm.column(ops.conditions(unit)).contains(EquipmentAlarm.LOW_STEAM),"LOW STEAM: "+ops.status(unit));
    }
    /**
     * A water-cooled condenser (C6b, plan section 10): its tubes stay in the cooling-water line while its shell is the
     * column's; the heat each cycle's condenser removes goes into transit to the water and the water takes it. Every joule
     * the column's condenser removed is in the water or still in transit.
     */
    @Test void aWaterCooledCondenserGivesItsDutyToItsCoolingWater() {
        var r=rig(0,null,false,false,true);var world=r.world();
        world.runTo(4000);
        var u=world.ledger.column(r.unit());
        assertEquals(r.tube(),u.condenser());
        double removed=-u.totals().condenser(),water=r.counting().heat.getOrDefault(PhysicalFluidTopology.sideIdentity(r.tube()),0.),owed=world.coordinator.transitAsOf(PhysicalFluidTopology.sideIdentity(r.tube()),PhysicalFluidTopology.sideIdentity(r.shell()),world.ledger.onlineTick());
        assertTrue(removed>10000,"the column's condenser removed heat: "+removed+" J");
        assertEquals(removed,water+owed,1e-6*removed,"the water took it or it is in transit: water "+water+" J, owed "+owed+" J");
        assertTrue(water>.5*removed,"the water took most of it: "+water+" of "+removed+" J");
        assertTrue(r.ops().status(r.unit()).startsWith("RUNNING")||r.ops().status(r.unit()).startsWith("LIMITED: outlet"),r.ops().status(r.unit()));
        assertTrue(world.held.isEmpty(),"no island held: "+world.held);
    }
    /**
     * An air-then-water condenser (COOLER_MODEL_PLAN.md section 6, C1b): its trim's water takes the table's share of each
     * cycle's duty, the air the rest; an outlet's booking difference goes by the temperature its port offered the product
     * at, to the water below the 40 °C split and to the air at or above it (the owner's "divide by temperature"). The totals
     * book every joule; the water took its part or holds it in transit. Since L0 the difference is the flash's tolerance.
     */
    @Test void anAirThenWaterCondenserDividesItsBookingDifferencesByTemperature() {
        waterShare=.4;
        for(double offered:new double[]{330,305}) {
            productTemperature=offered;
            var r=rig(0,null,false,false,true);var world=r.world();
            double cycles=-cycles(r,4000);
            var u=world.ledger.column(r.unit());
            double removed=-u.totals().condenser(),water=r.counting().heat.getOrDefault(PhysicalFluidTopology.sideIdentity(r.tube()),0.),owed=world.coordinator.transitAsOf(PhysicalFluidTopology.sideIdentity(r.tube()),PhysicalFluidTopology.sideIdentity(r.shell()),world.ledger.onlineTick());
            double differences=removed-cycles;boolean cold=offered<com.wormzjl.icheme.science.equipment.HeatSides.AIR_SPLIT_TEMPERATURE;
            System.out.printf(Locale.ROOT,"C1B_BOOKING offered=%.2f K cycles=%.1f J differences=%.1f J water=%.1f J owed=%.1f J%n",offered,cycles,differences,water,owed);
            assertTrue(cycles>10000,"the column's condenser removed heat: "+cycles+" J");
            // L0 (batch 2026-11-17-column-cold-feed): the outlet gives its account's energy, so its booking differs from the
            // account by the PH flash's tolerance alone (before L0, at the table's 330 K: -35166.6 J; at 305 K: 1048.5 J).
            assertEquals(0,differences,1e-6*cycles,"the outlet's booking is its account's: "+differences+" J");
            assertEquals(.4*cycles+(cold?differences:0),water+owed,1e-6*removed,"at "+offered+" K the water took its part or it is in transit: water "+water+" J, owed "+owed+" J, cycles "+cycles+" J, differences "+differences+" J");
            assertTrue(world.held.isEmpty(),"no island held: "+world.held);
            // The share and the temperature are state: the topology unit carries them through a save.
            var saved=FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(world.ledger.snapshot()),world.ledger.onlineTick(),k->world.model);
            var table=saved.columns().get(r.unit()).state().table();
            assertEquals(.4*table.condenserPerFeed(),table.condenserWaterPerFeed(),1e-12*Math.abs(table.condenserPerFeed()));
            assertEquals(com.wormzjl.icheme.science.equipment.HeatSides.AIR_SPLIT_TEMPERATURE,table.waterBelow());
        }
    }
    /** An air-cooled condenser (C1b): its water takes no cycle's duty and no booking difference, as before. */
    @Test void anAirCooledCondensersWaterTakesNothing() {
        waterShare=0;productTemperature=305;
        var r=rig(0,null,false,false,true);var world=r.world();
        world.runTo(4000);
        double removed=-world.ledger.column(r.unit()).totals().condenser(),water=r.counting().heat.getOrDefault(PhysicalFluidTopology.sideIdentity(r.tube()),0.),owed=world.coordinator.transitAsOf(PhysicalFluidTopology.sideIdentity(r.tube()),PhysicalFluidTopology.sideIdentity(r.shell()),world.ledger.onlineTick());
        assertTrue(removed>10000,"the column's condenser removed heat: "+removed+" J");
        assertEquals(0,water,"the water took nothing");
        assertEquals(0,owed,"nothing is owed to it");
    }
    /**
     * U2 (COOLER_MODEL_PLAN.md section 8): a condenser's water side whose lines hold a feed valve the column sets takes the flow
     * that carries the heat it is owed, Q / (h(T_out) - h(T_in)), the water rising its 10 K range but never past the receiver
     * (330 K) less 5 K. Water at 300 K leaves at 310 K; at 318 K it reaches only the 325 K ceiling, so it takes some 10/7 of the
     * flow; at half the feed the duty halves and so does the flow. Every joule is in the water or in transit, and the status
     * names the flow and the outlet.
     */
    @Test void aCondensersWaterValveCarriesItsDutyOverTheWatersRise() {
        waterValveBore=.01;
        var flows=new ArrayList<Double>();
        for(double[] c:new double[][]{{300,.5},{318,.5},{300,.25}}) {
            waterTemperature=c[0];feedRate=c[1];
            var r=rig(0,null,false,false,true);var world=r.world();
            world.runTo(4000);
            var u=world.ledger.column(r.unit());var last=r.ops().last(r.unit());
            double q=-last.condenser()/CYCLE_SECONDS;var v=waterValve(r);
            double out=Math.min(v[1]+com.wormzjl.icheme.science.equipment.HeatSides.WATER_RANGE,330-com.wormzjl.icheme.science.equipment.HeatSides.WATER_APPROACH);
            double expected=q/(specific(world.model,out,v[2])-specific(world.model,v[1],v[2]));
            double removed=-u.totals().condenser(),water=r.counting().heat.getOrDefault(PhysicalFluidTopology.sideIdentity(r.tube()),0.),owed=world.coordinator.transitAsOf(PhysicalFluidTopology.sideIdentity(r.tube()),PhysicalFluidTopology.sideIdentity(r.shell()),world.ledger.onlineTick());
            String status=r.ops().status(r.unit());
            System.out.printf(Locale.ROOT,"U2_VALVE water=%.1f K feed=%.2f mol/s duty=%.1f W inlet=%.2f K outlet=%.2f K target=%.6f kg/s expected=%.6f kg/s | %s%n",c[0],c[1],q,v[1],out,v[0],expected,status);
            assertEquals(expected,v[0],.01*expected,"the valve carries the duty over the water's rise");
            assertEquals(removed,water+owed,1e-6*removed,"every joule is in the water or in transit");
            assertTrue(status.startsWith("RUNNING")||status.startsWith("LIMITED: outlet"),status);
            assertTrue(status.contains("cooling water")&&status.contains(String.format(Locale.ROOT,"out at %.1f °C",out-273.15)),status);
            assertTrue(world.held.isEmpty(),"no island held: "+world.held);
            flows.add(v[0]);
        }
        assertEquals(flows.get(0)*10/7.,flows.get(1),.03*flows.get(1),"hotter water, a 7 K rise: more flow");
        assertEquals(flows.get(0)/2,flows.get(2),.03*flows.get(2),"half the duty, half the flow");
    }
    /**
     * U2: without its valve (no lines complete) the condenser's water runs bit for bit as before U2: the same world with the
     * condenser's read as it was then (no heat rate) books the same heat, the same transit and the same totals.
     */
    @Test void withoutItsValveACondensersWaterRunsAsBefore() {
        var now=rig(0,null,false,false,true);now.world().runTo(3000);
        var before=rig(0,null,false,false,true);before.counting().before=true;before.world().runTo(3000);
        long side=PhysicalFluidTopology.sideIdentity(now.tube()),partner=PhysicalFluidTopology.sideIdentity(now.shell());
        assertEquals(before.counting().heat.get(side),now.counting().heat.get(side),0.,"the water's heat");
        assertEquals(before.world().coordinator.transitAsOf(side,partner,3000),now.world().coordinator.transitAsOf(side,partner,3000),0.,"the transit");
        var a=before.world().ledger.column(before.unit()).totals();var b=now.world().ledger.column(now.unit()).totals();
        assertEquals(a.condenser(),b.condenser(),0.,"the condenser's total");
        assertEquals(a.taken().energy(),b.taken().energy(),0.);assertArrayEquals(a.taken().moles(),b.taken().moles(),0.);
        assertEquals(a.produced().energy(),b.produced().energy(),0.);assertArrayEquals(a.produced().moles(),b.produced().moles(),0.);
        assertFalse(now.ops().status(now.unit()).contains("cooling water"),"no valve, no flow on the status");
    }
    /** U2: a water valve that cannot pass the flow, wide open on a line with no pressure behind it (the supply at the return's pressure), leaves the column short of its condenser. */
    @Test void aShortWaterValveLimitsTheColumn() {
        waterValveBore=.002;waterPressure=200000;
        var r=rig(0,null,false,false,true);
        r.world().runTo(4000);
        String status=r.ops().status(r.unit());
        System.out.printf(Locale.ROOT,"U2_SHORT valve=%.6f kg/s | %s%n",waterValve(r)[0],status);
        assertTrue(status.startsWith("LIMITED: condenser"),status);
        assertTrue(status.contains("cooling water"),"the status names the flow the column asks: "+status);
    }
    /**
     * U2: an air condenser's built banks run their fans at the least speed that holds the air's duty, the power by the cube of
     * the speed (HeatSides.fanPower). The table's surface per mol/s of feed falls from 100 m² at natural draught to 50 at full
     * fans; 40 m² of banks at 0.5 mol/s need 80 m² per mol/s, at 40 % of full speed. 12.5 m² hold 0.25 mol/s at full fans: the
     * column is limited to half its feed.
     */
    @Test void anAirCondensersFansHoldItsDutyAndAShortFaceLimitsTheColumn() {
        waterShare=0;airArea=new double[]{100,93.75,87.5,81.25,75,68.75,62.5,56.25,50};
        airSurface=40;
        var r=rig(0);r.world().runTo(3000);
        String status=r.ops().status(r.unit());var last=r.ops().last(r.unit());
        var view=r.ops().view(r.unit(),r.world().ledger.onlineTick());
        var fans=view.duties().stream().filter(d->d.kind()==OperationView.DutyKind.FANS).findFirst().orElseThrow();
        double speed=r.ops().run(r.unit()).table.fans(40,last.feedMoles()/CYCLE_SECONDS);
        System.out.printf(Locale.ROOT,"U2_FANS speed=%.4f booked=%.1f W solved=%.1f W | %s%n",speed,fans.booked(),fans.solved(),status);
        assertTrue(status.startsWith("RUNNING")||status.startsWith("LIMITED: outlet"),status);
        assertTrue(speed>0&&speed<1,"the fans run below full speed: "+speed);
        assertEquals(com.wormzjl.icheme.science.equipment.HeatSides.fanPower(40,speed),fans.booked(),1e-9*fans.booked());
        assertEquals(last.condenser()/CYCLE_SECONDS,view.airCondenser().dutyWatts(),0,"the air duty is thermal cooling, apart from fan power");
        assertEquals(.4,r.ops().run(r.unit()).table.fans(40,.5),1e-12,"40 % of full speed at the set feed");
        assertEquals(com.wormzjl.icheme.science.equipment.HeatSides.fanPower(40,1)*.4*.4*.4,fans.solved(),1e-9*fans.solved(),"the power by the cube of the speed");
        assertTrue(status.contains(String.format(Locale.ROOT,"air fans %.0f %%",100*speed)),status);
        airSurface=12.5;
        var shortFace=rig(0);shortFace.world().runTo(3000);
        status=shortFace.ops().status(shortFace.unit());
        System.out.printf(Locale.ROOT,"U2_FANS_SHORT | %s%n",status);
        assertTrue(status.startsWith("LIMITED: condenser, 50 %"),status);
        assertTrue(status.contains("air fans 100 %"),status);
    }
    /**
     * Member power (W5): the 40 m² bank of the test above, its four fans on their own store. An empty store holds the bank at
     * natural draught, 100 m² per mol/s: 0.4 of the 0.5 mol/s, so the column runs at 80 % on NO POWER of the condenser
     * (member 0), its fans standing. FE back, the cadence restarts the fans and the column takes its whole feed with its fans
     * at 40 %, drawing their power from the store. With {@code machinesNeedPower} off, the empty store changes nothing.
     */
    @Test void anAirCondensersFansWithoutPowerHoldWhatNaturalDraughtHoldsAndPowerBackResumes() {
        waterShare=0;airArea=new double[]{100,93.75,87.5,81.25,75,68.75,62.5,56.25,50};
        airSurface=40;fanMember=true;
        var r=rig(0);powered(r,3000,false);
        String status=r.ops().status(r.unit());
        System.out.printf(Locale.ROOT,"W5_FANS_UNPOWERED | %s%n",status);
        assertTrue(status.startsWith("LIMITED: power, 80 %"),status);
        assertTrue(status.contains("air fans 0 %, 0.0 kW"),status);
        var c=Condition.find(r.ops().conditions(r.unit()),Condition.NO_POWER);
        assertNotNull(c,"NO POWER is raised");assertEquals(ColumnUnit.Members.CONDENSER,c.index());assertEquals(.8,c.value(),1e-9);
        assertTrue(EquipmentAlarm.column(r.ops().conditions(r.unit())).contains(EquipmentAlarm.NO_POWER),"the NO POWER alarm");
        powered(r,6000,true);
        status=r.ops().status(r.unit());var view=r.stores().view(r.fanSide());
        System.out.printf(Locale.ROOT,"W5_FANS_POWERED draw=%.1f W | %s%n",view.power(),status);
        assertTrue(status.startsWith("RUNNING")||status.startsWith("LIMITED: outlet"),status);
        assertTrue(status.contains("air fans 40 %"),status);
        assertNull(Condition.find(r.ops().conditions(r.unit()),Condition.NO_POWER),"power back clears NO POWER");
        assertEquals(ElectricStores.fanDraw(r.world().ledger.active().get(r.fanSide()).device().heat(),.4),view.power(),1e-6*view.power(),"the bank draws its fans' power at 40 %");
        needPower=false;
        var free=rig(0);powered(free,3000,false);
        status=free.ops().status(free.unit());
        assertTrue(status.startsWith("RUNNING")||status.startsWith("LIMITED: outlet"),"with machinesNeedPower off nothing changes: "+status);
        assertTrue(status.contains("air fans 40 %"),status);
    }
    /**
     * Member power (W5): the reflux pump, a held casing whose 11 kW motor's store starts empty. Its driver gives no power, so
     * the column takes nothing (NO POWER of the reflux pump, member 1, share 0). FE back, the cadence restarts the motor, the
     * column takes its feed again and the train books the pump's rated shaft power at the cycle's share. With
     * {@code machinesNeedPower} off, the empty store changes nothing.
     */
    @Test void aRefluxPumpWithoutPowerStopsTheFeedAndPowerBackResumes() {
        pumpMember=true;
        var r=rig(0);powered(r,3000,false);
        String status=r.ops().status(r.unit());
        System.out.printf(Locale.ROOT,"W5_PUMP_UNPOWERED | %s | %s%n",status,r.shafts().view(r.motor()).status());
        assertTrue(status.startsWith("LIMITED: power, 0 %"),status);
        var c=Condition.find(r.ops().conditions(r.unit()),Condition.NO_POWER);
        assertNotNull(c,"NO POWER is raised");assertEquals(ColumnUnit.Members.REFLUX_PUMP,c.index());assertEquals(0,c.value());
        assertTrue(EquipmentAlarm.column(r.ops().conditions(r.unit())).contains(EquipmentAlarm.NO_POWER),"the NO POWER alarm");
        assertEquals(0,r.ops().last(r.unit()).feedMoles(),"the feed stops");
        powered(r,6000,true);
        status=r.ops().status(r.unit());var motor=r.shafts().view(r.motor());
        System.out.printf(Locale.ROOT,"W5_PUMP_POWERED demand=%.1f W electric=%.1f W | %s | %s%n",motor.demand(),motor.electricPower(),status,motor.status());
        assertTrue(status.startsWith("RUNNING")||status.startsWith("LIMITED: outlet"),status);
        assertNull(Condition.find(r.ops().conditions(r.unit()),Condition.NO_POWER),"power back clears NO POWER");
        assertTrue(r.ops().last(r.unit()).feedMoles()>0,"the feed resumes");
        // The rig's tables come in without an inspection (ops.table): no suction density, so the rating's design water (D5).
        assertEquals(0,r.ops().run(r.unit()).pumpDensities.length,"no suction density without an inspection");
        double rated=com.wormzjl.icheme.science.fluid.network.InlineMovers.ratedShaftPower(new FlowControl.Machine(REFLUX_PUMP,1,true),Double.NaN);
        assertEquals(rated*r.ops().last(r.unit()).alpha(),motor.demand(),1e-6*rated,"the train carries the pump's rated shaft power at the share");
        assertTrue(motor.electricPower()>motor.demand(),"the motor draws it over its efficiency");
        // D5: on the liquid it pumps, its rating read at the same head and flow. A 750 kg/m3 reflux (set here: the rig's tables
        // bring no inspection, and no probes, so only the density moves) books three quarters of its figure on water.
        r.ops().run(r.unit()).pumpDensities=new double[]{750};
        powered(r,7500,true);
        double onOil=com.wormzjl.icheme.science.fluid.network.InlineMovers.ratedShaftPower(new FlowControl.Machine(REFLUX_PUMP,1,true),750);
        assertEquals(.75*rated,onOil,1e-12*rated,"three quarters of the figure on water");
        var oil=r.shafts().view(r.motor());
        System.out.printf(Locale.ROOT,"W5_PUMP_ON_OIL demand=%.1f W water=%.1f W%n",oil.demand(),rated*r.ops().last(r.unit()).alpha());
        assertEquals(onOil*r.ops().last(r.unit()).alpha(),oil.demand(),1e-6*rated,"the train carries the pump's rated shaft power on its liquid at the share");
        needPower=false;
        var free=rig(0);powered(free,3000,false);
        status=free.ops().status(free.unit());
        assertTrue(status.startsWith("RUNNING")||status.startsWith("LIMITED: outlet"),"with machinesNeedPower off nothing changes: "+status);
    }
    /**
     * A product of a column under vacuum leaves through a pump the column holds (batch 2026-12-22-test-world-vacuum-unit), so
     * the network meets it behind that pump: the bottoms on 254.00 kPa (the case of
     * {@link #theRunsFirstTableMovesEachPortToItsStageOnce}) behind a pump of 50 m stand at 254,000 + 1000 x 9.80665 x 50 =
     * 744,333 Pa, on the design liquid as the Fake's solves bring no inspection. The feed, which no pump of the column moves,
     * goes to its stage as before.
     */
    @Test void aProductPumpedOutStandsAtItsPumpsDelivery() {
        productPort=Port.BOTTOMS;pumpMember=true;liftedPort=Port.BOTTOMS;needPower=false;
        var f=new Fake(0);f.port=Port.BOTTOMS;f.flood=j->new SplitTable.Flood(1,12,true,1000,3000);var r=rig(0,f);f.world=r.world();
        f.runTo(1500);
        var run=r.ops().run(r.unit());assertNotNull(run.table,r.ops().status(r.unit()));
        var design=Fake.DESIGN;double interval=4000.0/(design.stageCount()-1);
        assertEquals(design.topPressurePascal()+(design.feedStageNumber()-1)*interval,run.moves.get(r.feed()),1e-6,"the feed at its stage");
        assertEquals(744_332.5,run.moves.get(r.product()),.1,"the bottoms at their pump's delivery");
    }
    /**
     * A product pump without power stops the feed as the reflux pump does, named by its own index after the pumparounds' pumps;
     * power back resumes it. The bottoms of a column under vacuum have no other way out.
     */
    @Test void aProductPumpWithoutPowerStopsTheFeedAndPowerBackResumes() {
        productPort=Port.BOTTOMS;pumpMember=true;liftedPort=Port.BOTTOMS;
        var r=rig(0);powered(r,3000,false);
        String status=r.ops().status(r.unit());
        assertTrue(status.startsWith("LIMITED: power, 0 %"),status);
        var c=Condition.find(r.ops().conditions(r.unit()),Condition.NO_POWER);
        assertNotNull(c,"NO POWER is raised");assertEquals(2,c.index(),"the first product pump, after the fans and the reflux pump of a column with no pumparound");
        assertEquals(0,r.ops().last(r.unit()).feedMoles(),"the feed stops");
        powered(r,6000,true);
        status=r.ops().status(r.unit());
        assertTrue(status.startsWith("RUNNING")||status.startsWith("LIMITED: outlet"),status);
        assertTrue(r.ops().last(r.unit()).feedMoles()>0,"the feed resumes");
        double rated=com.wormzjl.icheme.science.fluid.network.InlineMovers.ratedShaftPower(new FlowControl.Machine(REFLUX_PUMP,1,true),Double.NaN);
        assertEquals(rated*r.ops().last(r.unit()).alpha(),r.shafts().view(r.motor()).demand(),1e-6*rated,"its rated shaft power at the share");
    }
    /** The top of the ejector columns here, Pa: deep enough that the least ejector draws no more steam than the rig feeds gas, 0.4 mol/s beside 0.5. */
    private static final double EJECTOR_TOP=300;
    /** The steam {@link #ejector} draws, mol/s. */
    private static double motiveRate(Rig r){var model=r.world().model;return new com.wormzjl.icheme.science.machine.SteamEjector(.05).ratedSteam(EJECTOR_TOP)/model.molecularWeights()[model.components().indexOf(SplitTable.WATER)];}
    /** Rig {@code r}'s motive steam source at {@code pressure} Pa. */
    private void motive(Rig r,double pressure) {
        var source=r.world().registry.registrations().get(motiveSource);var world=r.world();
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(motiveSource,new WorldTopologyLedger.Registration(source.device(),source.spec().withPressure(pressure),source.revision()+1))),world.ledger.nextIdentity(),null);
    }
    /**
     * A column on a steam ejector (batch 2026-12-22-test-world-vacuum-unit) takes the ejector's steam through its motive port
     * beside the feed: as much at half the feed as at the whole, its water in the product and its heat on the condenser, so
     * every component and the energy close from both inlets to the outlet and what the duties booked. Machines need power and
     * the ejector asks none.
     */
    @Test void aColumnOnAnEjectorTakesItsMotiveSteamWhateverItFeeds() {
        ejector=true;openOutlet=true;var f=new Fake(0).top(EJECTOR_TOP);var r=rig(0,f);f.world=r.world();var world=r.world();
        f.runTo(4000);
        double rate=motiveRate(r);var run=r.ops().run(r.unit());
        assertEquals(rate,run.last.motive().total()/run.lastSeconds,1e-9*rate,"the ejector's steam each cycle: "+r.ops().status(r.unit()));
        assertEquals(1,run.last.alpha(),1e-9,"at the set feed: "+r.ops().status(r.unit()));
        assertNull(Condition.find(r.ops().conditions(r.unit()),Condition.NO_POWER));assertNull(Condition.find(r.ops().conditions(r.unit()),Condition.MOTIVE_SHORT));
        assertTrue(run.last.motiveDuty()<0,"the condenser takes its heat");
        double in=run.last.feed().energy()+run.last.motive().energy(),out=0;for(var p:run.last.products())out+=p.energy();
        assertEquals(out-in,run.last.condenser(),1e-9*Math.abs(in),"the condenser closes the cycle on both inlets");
        assertEquals(run.last.solvedCondenser()-run.last.condenser(),run.table.condenserPerFeed()*run.last.feedMoles()-(run.last.condenser()-run.last.motiveDuty()),1e-9*Math.abs(run.last.condenser()),"the steam's heat stands in both duties");
        var view=r.ops().view(r.unit(),world.ledger.onlineTick());
        assertEquals(rate,view.ejector().motiveMolarRate(),1e-9*rate);assertTrue(view.ejector().motivePressure()>9.5e5&&view.ejector().motivePressure()<=1e6,"the line's pressure: "+view.ejector().motivePressure());
        assertTrue(view.streams().stream().noneMatch(s->s.port()==Port.MOTIVE),"not a stream of the balance table");
        var product=view.streams().stream().filter(s->s.port()==Port.DISTILLATE).findFirst().orElseThrow();
        assertEquals(product.targetRate(),product.rate(),1e-9*product.rate(),"the product is expected with the steam's water in it");
        var u=world.ledger.column(r.unit());var s=u.setpoints();
        world.ledger.column(u.withSetpoints(new Setpoints(s.designFeedRate(),s.feedRate()/2,s.condenserTemperature(),s.refluxRatio(),0,s.steamPerFeed(),s.drawsPerFeed(),s.pumparoundsPerFeed())));
        f.runTo(8000);
        assertEquals(s.feedRate()/2,run.last.feedMoles()/run.lastSeconds,1e-9*s.feedRate());
        assertEquals(rate,run.last.motive().total()/run.lastSeconds,1e-9*rate,"a nozzle passes its steam whatever the ejector lifts");
        // Everything closes over the run, from both inlets.
        u=world.ledger.column(r.unit());var c=r.counting();int m=world.model.componentCount();var none=new double[m];
        double[] fed=c.moles.getOrDefault(r.feed(),none),steam=c.moles.getOrDefault(motivePort,none),given=c.moles.getOrDefault(r.product(),none),taken=u.totals().taken().moles(),made=u.totals().produced().moles();
        for(int i=0;i<m;i++) {
            double scale=1e-9*Math.max(1,taken[i]);
            assertEquals(-fed[i]-steam[i],u.station(Port.FEED,0).account().moles()[i]+u.station(Port.MOTIVE,0).account().moles()[i]+taken[i],scale,"component "+i+" arrived");
            assertEquals(taken[i],made[i],scale,"component "+i+" taken is made");
            assertEquals(made[i],u.station(Port.DISTILLATE,0).account().moles()[i]+given[i],scale,"component "+i+" given");
        }
        double took=-c.energy.get(r.feed())-c.energy.get(motivePort),held=u.stations().stream().mapToDouble(x->x.account().energy()).sum();
        assertEquals(c.energy.get(r.product()),took-held+u.totals().condenser(),1e-9*Math.abs(took),"the energy closes on the condenser");
    }
    /**
     * An ejector whose steam falls under what it needs to discharge to the atmosphere holds no vacuum: the feed stops, the
     * status names the steam it needs, and steam back at its pressure resumes the feed.
     */
    @Test void anEjectorWithoutItsSteamStopsTheFeedAndSteamBackResumes() {
        ejector=true;openOutlet=true;var f=new Fake(0).top(EJECTOR_TOP);var r=rig(0,f);f.world=r.world();
        f.runTo(3000);
        assertTrue(r.ops().last(r.unit()).feedMoles()>0,r.ops().status(r.unit()));
        motive(r,8e5);f.runTo(6000);
        String status=r.ops().status(r.unit());
        assertTrue(status.startsWith("LIMITED: motive steam, 0 %, the ejector needs 0.01 kg/s of steam at 844 kPa or more"),status);
        assertEquals(0,r.ops().last(r.unit()).feedMoles(),"the feed stops");
        motive(r,1e6);f.runTo(9000);
        assertEquals(1,r.ops().last(r.unit()).alpha(),1e-9,"the feed resumes: "+r.ops().status(r.unit()));
    }
    /**
     * A receiver behind a steam ejector stands at the ejector's discharge, 120 kPa, whatever the column's top: the gas and the
     * water leave at it with no pump, the distillate at the reflux pump's delivery from it; a side draw leaves its own stage.
     */
    @Test void theReceiverBehindAnEjectorStandsAtItsDischarge() {
        var pump=new FlowControl.Machine(REFLUX_PUMP,1,true);var set=new FlowControl.Ejector(new com.wormzjl.icheme.science.machine.SteamEjector(.05));
        var members=new ColumnUnit.Members(List.of(),List.of(1L),List.of(),List.of(new ColumnUnit.ProductPump(Port.OFF_GAS,0,List.of(2L)),new ColumnUnit.ProductPump(Port.DRAW,0,List.of(3L))));
        java.util.function.LongFunction<FlowControl.Mover> movers=id->id==2?set:pump;
        assertEquals(120_000,ProductDelivery.pressure(members,movers,Port.OFF_GAS,0,1e4,Double.NaN),0);
        assertEquals(120_000,ProductDelivery.pressure(members,movers,Port.SOUR_WATER,0,1e4,Double.NaN),0);
        assertEquals(120_000+800*9.80665*50,ProductDelivery.pressure(members,movers,Port.DISTILLATE,0,1e4,800),1e-6);
        assertEquals(12_000+800*9.80665*50,ProductDelivery.pressure(members,movers,Port.DRAW,0,12_000,800),1e-6);
        assertEquals(14_000,ProductDelivery.pressure(members,movers,Port.FEED,0,14_000,Double.NaN),0,"an inlet at its stage");
    }
    /**
     * A product's delivery: a pump of head H lifts a liquid of density rho by rho g H over its stage; the vacuum pump gives its
     * largest discharge whatever it draws from; without a pump the product stands at its stage.
     */
    @Test void aProductsDeliveryIsItsStagePlusItsPumpsRatedHead() {
        var pump=new FlowControl.Machine(REFLUX_PUMP,1,true);
        assertEquals(12_000,ProductDelivery.pressure(12_000,null,800),0);
        assertEquals(12_000+800*9.80665*50,ProductDelivery.pressure(12_000,pump,800),1e-6);
        assertEquals(ProductDelivery.pressure(12_000,pump,1000),ProductDelivery.pressure(12_000,pump,Double.NaN),0,"no density: the design liquid");
        var vacuum=new FlowControl.Machine(new com.wormzjl.icheme.science.machine.VacuumPump(com.wormzjl.icheme.science.machine.VacuumPump.Type.LIQUID_RING_ONE_STAGE,.5,1450),1,true);
        assertEquals(com.wormzjl.icheme.science.machine.VacuumPump.MAXIMUM_DISCHARGE,ProductDelivery.pressure(10_000,vacuum,Double.NaN),0);
    }
    /**
     * A column's bottoms stand under the liquid in its sump and skirt: a leg of its own density from the sump's normal level down to the outlet's cell. None with no liquid known, none where the
     * outlet stands at that level, and none under a kettle, which the bottoms leave from.
     */
    @Test void theBottomsStandUnderTheLiquidInTheSkirt() {
        var trays=com.wormzjl.icheme.science.equipment.ColumnTrays.simple(20,10);
        var tall=com.wormzjl.icheme.science.equipment.EquipmentShape.column(2,trays,com.wormzjl.icheme.science.equipment.EquipmentShape.Heading.NORTH,10);
        double level=tall.sumpLevel();
        assertTrue(level>10,"a 10 m skirt: "+level);
        assertEquals(620*9.80665*(level-.5),ProductDelivery.sumpHead(tall,0,620),1e-6);
        assertEquals(620*9.80665*(level-3.5),ProductDelivery.sumpHead(tall,3,620),1e-6,"three blocks up");
        assertEquals(0,ProductDelivery.sumpHead(tall,(int)Math.ceil(level),620),0,"at the level");
        assertEquals(0,ProductDelivery.sumpHead(tall,0,Double.NaN),0,"no liquid yet");
        var kettle=com.wormzjl.icheme.science.equipment.ColumnComponents.named("exchanger","standard",List.of(),false,true);
        var boiled=com.wormzjl.icheme.science.equipment.EquipmentShape.column(2,trays.withComponents(kettle),com.wormzjl.icheme.science.equipment.EquipmentShape.Heading.NORTH,10);
        assertEquals(0,ProductDelivery.sumpHead(boiled,0,620),0,"a kettle");
    }
    /**
     * D6 A of the Codex GUI/runtime review: n casings in parallel on one loop each book 1/n of the loop's modeled flow, so
     * their flows sum to the loop's; a single casing carries the whole loop; with no estimate each gets none (NaN), and the
     * power then reads its own rating (ColumnPower.pump). Each pumps the loop's liquid: its density reaches every casing whole
     * (D5), NaN as NaN.
     */
    @Test void parallelPumpsOnALoopEachTakeAnEqualShareOfItsFlow() {
        var flows=new LinkedHashMap<Long,Double>();var densities=new LinkedHashMap<Long,Double>();
        var power=new ColumnOperation.Power(){
            public boolean needed(){return true;}
            public double surface(long side){return 0;}
            public boolean fans(long side,double fans,long tick){return true;}
            public boolean pump(long mover,double share,double volumeFlow,double density,long tick){flows.put(mover,volumeFlow);densities.put(mover,density);return true;}
        };
        assertTrue(ColumnOperation.pumps(power,List.of(1L,2L,3L),.8,.3,720,10));
        assertEquals(Set.of(1L,2L,3L),flows.keySet(),"every casing books");
        for(double q:flows.values())assertEquals(.1,q,1e-15,"a third of the loop each");
        assertEquals(.3,flows.values().stream().mapToDouble(Double::doubleValue).sum(),1e-15,"together the loop's flow");
        for(double rho:densities.values())assertEquals(720,rho,0,"each on the loop's liquid, undivided");
        flows.clear();densities.clear();
        assertTrue(ColumnOperation.pumps(power,List.of(4L),.8,.3,720,10));
        assertEquals(.3,flows.get(4L),0,"a single casing carries the whole loop");
        flows.clear();densities.clear();
        assertTrue(ColumnOperation.pumps(power,List.of(1L,2L),.8,Double.NaN,Double.NaN,10));
        assertTrue(flows.size()==2&&flows.values().stream().allMatch(f -> Double.isNaN(f)),"no estimate stays none: "+flows);
        assertTrue(densities.values().stream().allMatch(rho -> Double.isNaN(rho)),"no density stays none: "+densities);
    }
    /**
     * D5 of the Codex GUI/runtime review: a held pump books its rated shaft power on the liquid it pumps, its rating read at
     * the same rated head and flow: {@code P_r = rho g Q_r H_r / eta} scales with the density, so the rig's reflux pump
     * (36 m³/h at 50 m, 70 %: 7.00 kW on the design water at 1000 kg/m³) books 5.25 kW on 750 kg/m³ oil. With no density (no
     * inspection yet) it books its figure on water; a set-flow pump's head on what it is fed scales the same way.
     */
    @Test void aHeldPumpBooksItsRatedShaftPowerOnTheLiquidItPumps() {
        var machine=new FlowControl.Machine(REFLUX_PUMP,1,true);
        double water=com.wormzjl.icheme.science.fluid.network.InlineMovers.ratedShaftPower(machine);
        assertEquals(1000*com.wormzjl.icheme.science.machine.CentrifugalPump.GRAVITY*.01*50/.7,water,1e-9*water,"on the design water");
        double oil=com.wormzjl.icheme.science.fluid.network.InlineMovers.ratedShaftPower(machine,750);
        assertEquals(REFLUX_PUMP.ratedShaftPower(750),oil,1e-12*water,"on 750 kg/m3 oil: its law's rated point on it");
        assertEquals(.75*water,oil,1e-12*water,"three quarters of its figure on water");
        assertEquals(water,com.wormzjl.icheme.science.fluid.network.InlineMovers.ratedShaftPower(machine,Double.NaN),0,"no density: its figure on water");
        var setFlow=new FlowControl.Pump(.01,5e5);
        double pumped=com.wormzjl.icheme.science.fluid.network.InlineMovers.ratedShaftPower(setFlow);
        assertEquals(.75*pumped,com.wormzjl.icheme.science.fluid.network.InlineMovers.ratedShaftPower(setFlow,750),1e-12*pumped,"a set-flow pump's head on what it is fed");
    }
    /** Runs {@code r} to online tick {@code end}, its members' stores on the cadence, and with {@code supply} FE offered to each every tick. */
    private static void powered(Rig r,long end,boolean supply) {
        for(long t=r.world().ledger.onlineTick();t<end;t++) {
            r.world().runTo(t+1);
            if(supply&&r.fanSide()!=0)r.stores().receive(r.fanSide(),Integer.MAX_VALUE,false);
            if(supply&&r.motor()!=0)r.stores().receive(r.motor(),Integer.MAX_VALUE,false);
            if((t+1)%ElectricStores.CADENCE==0){r.stores().cadence();r.shafts().cadence();}
        }
    }
    /** The water valve's mass flow target, kg/s, the water's inlet temperature (the generator's), K, and the pressure at the
     * water side's inlet node, Pa, as their islands stand. */
    private double[] waterValve(Rig r) {
        double target=Double.NaN,p=Double.NaN;long side=PhysicalFluidTopology.sideIdentity(r.tube());var seen=new ArrayList<String>();
        for(var island:r.world().coordinator.snapshots()) {
            var graph=island.graph();
            seen.add(island.id()+": nodes "+graph.reservoirs().stream().map(PassiveNetwork.Reservoir::id).toList()+" pipes "+graph.pipes().stream().map(PassiveNetwork.Pipe::id).toList());
            for(var pipe:graph.pipes()) {
                if(pipe.control() instanceof FlowControl.ControlValve law&&graph.reservoirs().get(pipe.first()).id()==r.waterValve())target=law.massTarget();
                if(pipe.id()==side)p=graph.reservoirs().get(pipe.first()).state().pressure();
            }
        }
        if(Double.isNaN(target)||Double.isNaN(p))throw new AssertionError("valve "+r.waterValve()+" target "+target+", side "+side+" pressure "+p+"; islands "+seen+"; held "+r.world().held);
        return new double[]{target,waterTemperature,p};
    }
    /** Water's specific enthalpy on the rig's model at {@code t} K and {@code p} Pa, J/kg. */
    private static double specific(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model,double t,double p) {
        var water=new double[model.componentCount()];water[water.length-1]=1;var s=model.flashTP(t,p,water,()->{});
        return s.enthalpy()/s.mass();
    }
    /** Runs the rig to online tick {@code end} a few ticks at a time and sums each cycle's condenser duty, J (column sign: removed, negative). */
    private static double cycles(Rig r,long end) {
        double sum=0;var seen=r.ops().last(r.unit());
        for(long t=r.world().ledger.onlineTick();t<end;) {
            t=Math.min(end,t+5);r.world().runTo(t);
            var step=r.ops().last(r.unit());
            if(step!=null&&step!=seen){if(!step.tripped())sum+=step.condenser();seen=step;}
        }
        return sum;
    }
    /** A column's cycle, s. */
    private static final double CYCLE_SECONDS=ColumnOperation.CYCLE_TICKS/20.0;
    /**
     * Condenser shells in parallel (S3b): identical shells split the overhead equally, so each takes its share of the duty.
     * A column with two shells at 0.5 mol/s holds in each shell's water what one shell's water holds from the same column at
     * 0.25 mol/s, the same flow per shell: the same share of its duty, within 1 %; every joule is in a water side or in
     * transit, and the shares are equal.
     */
    @Test void twoCondenserShellsEachHoldWhatOneShellHoldsAtHalfTheFeed() {
        shells=2;feedRate=.5;
        var two=rig(0,null,false,false,true);two.world().runTo(4000);
        shells=1;feedRate=.25;
        var one=rig(0,null,false,false,true);one.world().runTo(4000);
        // A resting water island books its heat up to now when it is read, as a save or an event reads it.
        two.world().coordinator.snapshots();one.world().coordinator.snapshots();
        var u=two.world().ledger.column(two.unit());
        assertEquals(List.of(two.tube(),two.tube()+2),u.condensers());
        double removed=-u.totals().condenser(),taken=0;var each=new ArrayList<Double>();
        for(long tube:u.condensers()) {
            double water=two.counting().heat.getOrDefault(PhysicalFluidTopology.sideIdentity(tube),0.);
            double owed=two.world().coordinator.transitAsOf(PhysicalFluidTopology.sideIdentity(tube),PhysicalFluidTopology.sideIdentity(tube+1),two.world().ledger.onlineTick());
            each.add(water);taken+=water+owed;
        }
        assertTrue(removed>10000,"the column's condenser removed heat: "+removed+" J");
        assertEquals(removed,taken,1e-6*removed,"every joule is in a water side or in transit");
        assertEquals(each.get(0),each.get(1),1e-9*each.get(0),"identical shells take equal shares");
        double single=one.counting().heat.getOrDefault(PhysicalFluidTopology.sideIdentity(one.tube()),0.);
        double oneRemoved=-one.world().ledger.column(one.unit()).totals().condenser(),oneTaken=one.world().ledger.column(one.unit()).totals().taken().total(),twoTaken=u.totals().taken().total();
        // A cycle waits until every water side has booked through its fence, so the two-shell column may run a 5 s cycle fewer
        // in the same time: its feed taken is twice the single shell's within one cycle's take.
        assertEquals(oneTaken,twoTaken/2,.25*CYCLE_SECONDS*(1+1e-9),"the feed taken per shell, within one cycle: "+twoTaken+" against "+oneTaken);
        // What a shell's water holds follows its duty: each shell of two takes the share of its duty one shell takes of the same duty.
        assertEquals(single/oneRemoved,each.get(0)/(removed/2),.01*single/oneRemoved,"a shell's water takes its share of its duty as one shell does: "+each+" of "+removed
                +" against "+single+" of "+oneRemoved);
        for(var r:List.of(one,two))assertTrue(r.ops().status(r.unit()).startsWith("RUNNING")||r.ops().status(r.unit()).startsWith("LIMITED: outlet"),r.ops().status(r.unit()));
        assertTrue(two.world().held.isEmpty()&&one.world().held.isEmpty(),"no island held");
    }
    /** A cooling-water shortage limits the column (C6b): the water lost, the heat owed fills the condenser's hold and the throughput falls to nothing. */
    @Test void aCoolingWaterShortageLimitsTheColumn() {
        var r=rig(0,null,false,false,true);var world=r.world();
        world.runTo(3000);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(r.waterSource(),null)),world.ledger.nextIdentity(),null);
        world.runTo(7000);
        double before=world.ledger.column(r.unit()).totals().taken().total();
        world.runTo(8000);
        var u=world.ledger.column(r.unit());
        assertTrue(r.ops().status(r.unit()).startsWith("LIMITED: condenser"),r.ops().status(r.unit()));
        assertEquals(before,u.totals().taken().total(),1e-9,"no feed taken while the condenser cannot reject heat");
        double hold=(ColumnOperation.CONDENSER_HOLD_CYCLES*ColumnOperation.CYCLE_TICKS/20.0)*1000*.5,owed=world.coordinator.transitAsOf(PhysicalFluidTopology.sideIdentity(r.tube()),PhysicalFluidTopology.sideIdentity(r.shell()),world.ledger.onlineTick());
        assertTrue(owed<=hold*1.2,"the heat owed stays near the hold: "+owed+" J of "+hold+" J");
    }
    /** The heat the utility side of rig {@code r} took up, J (negative: it gave), and what is still in transit to it, J. */
    private static double[] utilityHeat(Rig r) {
        long side=PhysicalFluidTopology.sideIdentity(r.utilityTube()),partner=PhysicalFluidTopology.sideIdentity(r.utilityShell());
        return new double[]{r.counting().heat.getOrDefault(side,0.),r.world().coordinator.transitAsOf(side,partner,r.world().ledger.onlineTick())};
    }
    /** Every component and the energy of the rig's unit close with all its duties: what its ports gave is what they took, less the accounts, plus the duties booked. */
    private static void closesWithDuties(Rig r) {
        var u=r.world().ledger.column(r.unit());var c=r.counting();var t=u.totals();
        double took=-c.energy.getOrDefault(r.feed(),0.),gave=c.energy.getOrDefault(r.product(),0.);
        double held=u.station(Port.FEED,0).account().energy()+u.station(Port.DISTILLATE,0).account().energy();
        assertEquals(gave,took-held+t.condenser()+t.reboiler()+t.pumparounds(),1e-9*Math.max(1,Math.abs(took)),"the column's energy closes on its duties");
    }
    /**
     * W4: a reboiler with a heating utility (steam through an exchanger's tubes, its shell held by the column) is owed its duty
     * through the heat in transit, as the condenser's water is: the steam gave every joule the totals booked into the column,
     * or it is still owed, and the column runs at its set feed.
     */
    @Test void aReboilersHeatClosesAgainstItsUtilitysIsland() {
        utility=Utility.REBOILER;
        var r=rig(0);r.world().runTo(4000);
        var u=r.world().ledger.column(r.unit());var heat=utilityHeat(r);
        double booked=u.totals().reboiler();
        assertTrue(booked>10000,"the reboiler put heat into the column: "+booked+" J");
        assertEquals(booked,-(heat[0]+heat[1]),1e-6*booked,"the steam gave it or owes it: gave "+(-heat[0])+" J, owed "+(-heat[1])+" J");
        assertTrue(-heat[0]>.5*booked,"the steam gave most of it: "+(-heat[0])+" of "+booked+" J");
        closesWithDuties(r);
        String status=r.ops().status(r.unit());
        assertTrue(status.startsWith("RUNNING")||status.startsWith("LIMITED: outlet"),status);
        assertTrue(r.world().held.isEmpty(),"no island held: "+r.world().held);
    }
    /**
     * W4: a reboiler's tubes in the COLUMN mode with a complete flow station: the column sets the steam's valve to carry its
     * duty from the steam's inlet down to the floor (the bottoms plus the approach), the heat rate over h(inlet) − h(floor),
     * and the heat closes against the steam's island.
     */
    @Test void aReboilersSteamValveCarriesItsDutyDownToTheFloor() {
        utility=Utility.REBOILER;reboilerPerFeed=4e4;utilityValveBore=.005;
        var r=rig(0);var world=r.world();world.runTo(4000);
        var last=r.ops().last(r.unit());double q=last.reboiler()/CYCLE_SECONDS;
        double target=Double.NaN,p=Double.NaN;long side=PhysicalFluidTopology.sideIdentity(r.utilityTube());
        for(var island:world.coordinator.snapshots())for(var pipe:island.graph().pipes()) {
            if(pipe.control() instanceof FlowControl.ControlValve law&&island.graph().reservoirs().get(pipe.first()).id()==r.utilityValve())target=law.massTarget();
            if(pipe.id()==side)p=island.graph().reservoirs().get(pipe.first()).state().pressure();
        }
        double floor=330+com.wormzjl.icheme.science.equipment.HeatSides.WATER_APPROACH;
        double expected=q/(specific(world.model,utilityTemperature,p)-specific(world.model,floor,p));
        String status=r.ops().status(r.unit());
        System.out.printf(Locale.ROOT,"W4_VALVE steam=%.1f K at %.0f Pa duty=%.1f W floor=%.2f K target=%.6f kg/s expected=%.6f kg/s | %s%n",utilityTemperature,p,q,floor,target,expected,status);
        assertEquals(expected,target,.03*expected,"the valve carries the duty down to the floor");
        var heat=utilityHeat(r);double booked=world.ledger.column(r.unit()).totals().reboiler();
        assertEquals(booked,-(heat[0]+heat[1]),1e-6*booked,"the steam gave it or owes it");
        assertTrue(status.startsWith("RUNNING")||status.startsWith("LIMITED: outlet"),status);
        assertTrue(world.held.isEmpty(),"no island held: "+world.held);
    }
    /** W4, decision D1: a reboiler whose steam is lost cannot heat; the heat owed fills its hold and the feed is cut, HEATING LIMITED, no solve. */
    @Test void aShortReboilerUtilityLimitsTheColumn() {
        utility=Utility.REBOILER;
        var solves=new Fake(0);solves.duties=t->new SplitTable(t.axis(),t.products(),reboilerPerFeed,t.pumparoundPerFeed(),t.condenserPerFeed()-reboilerPerFeed,t.reference(),t.held());
        var r=rig(0,solves);solves.world=r.world();
        solves.runTo(3000);
        int asked=solves.jobs.size();
        r.world().registry.submit(List.of(new WorldTopologyLedger.Edit(r.utilitySource(),null)),r.world().ledger.nextIdentity(),null);
        solves.runTo(7000);
        double before=r.world().ledger.column(r.unit()).totals().taken().total();
        solves.runTo(8000);
        var u=r.world().ledger.column(r.unit());String status=r.ops().status(r.unit());
        assertTrue(status.startsWith("LIMITED: reboiler"),status);
        assertEquals(before,u.totals().taken().total(),1e-9,"no feed taken while the reboiler has no heat");
        assertTrue(EquipmentAlarm.column(r.ops().conditions(r.unit())).contains(EquipmentAlarm.HEATING_LIMITED),r.ops().conditions(r.unit()).toString());
        // The shortage asks no solve of its own: only the throughput band, as for any cut feed, while the column still takes some.
        assertTrue(solves.jobs.stream().skip(asked).allMatch(j->j.trigger()==DriftBands.Trigger.THROUGHPUT),"solves after the loss: "+solves.jobs.stream().skip(asked).map(ColumnSolve.Job::trigger).toList());
        double hold=(ColumnOperation.CONDENSER_HOLD_CYCLES*ColumnOperation.CYCLE_TICKS/20.0)*reboilerPerFeed*.5,owed=-utilityHeat(r)[1];
        assertTrue(owed<=hold*1.2,"the heat owed stays near the hold: "+owed+" J of "+hold+" J");
    }
    /**
     * W4 and L2 of batch 2026-11-17-column-cold-feed: a pumparound cooler whose cooling water is lost books what it takes
     * (nothing) and the column keeps its feed: PUMPAROUND short is a notice (COOLING LIMITED), the condenser takes the rest;
     * with its water its heat closes. Before L2 the loss cut the feed to nothing (LIMITED: pumparound).
     */
    @Test void aShortPumparoundCoolerKeepsTheFeed() {
        utility=Utility.PUMPAROUND;utilityTemperature=300;openOutlet=true;
        var r=rig(0);r.world().runTo(3000);
        var u=r.world().ledger.column(r.unit());var heat=utilityHeat(r);double removed=-u.totals().pumparounds();
        assertTrue(removed>5000,"the pumparound removed heat: "+removed+" J");
        assertEquals(removed,heat[0]+heat[1],1e-6*removed,"its water took it or it is in transit");
        closesWithDuties(r);
        r.world().registry.submit(List.of(new WorldTopologyLedger.Edit(r.utilitySource(),null)),r.world().ledger.nextIdentity(),null);
        r.world().runTo(7000);
        double before=r.world().ledger.column(r.unit()).totals().taken().total(),paBefore=r.world().ledger.column(r.unit()).totals().pumparounds();
        r.world().runTo(8000);
        String status=r.ops().status(r.unit());
        assertTrue(status.startsWith("RUNNING")||status.startsWith("LIMITED: outlet"),status);
        assertTrue(status.contains("pumparound 1's cooler takes 0 % of its duty, the condenser the rest"),status);
        double taken=r.world().ledger.column(r.unit()).totals().taken().total()-before;
        assertEquals(.5*50,taken,.5*5,"the column keeps its feed, 0.5 mol/s: "+taken+" mol in 50 s");
        assertEquals(paBefore,r.world().ledger.column(r.unit()).totals().pumparounds(),1e-9*Math.abs(paBefore),"the cooler takes nothing more");
        var notice=Condition.find(r.ops().conditions(r.unit()),Condition.PUMPAROUND_SHORT);
        assertNotNull(notice,r.ops().conditions(r.unit()).toString());
        assertEquals(0,notice.index(),"the first pumparound");assertEquals(0,notice.value(),1e-9,"none of its duty taken");
        var binding=Condition.binding(r.ops().conditions(r.unit()));
        assertTrue(binding==null||binding.condition()!=Condition.PUMPAROUND_SHORT,"a notice binds nothing: "+binding);
        assertTrue(EquipmentAlarm.column(r.ops().conditions(r.unit())).contains(EquipmentAlarm.COOLING_LIMITED));
        closesWithDuties(r);
    }
    /**
     * L2 and L4 of batch 2026-11-17-column-cold-feed: a pumparound cooler on a narrow cooling-water line takes less than its
     * duty. The column keeps its feed, reads the notice and solves at the duty relaxed half way to what the cooler takes,
     * and its table settles within the band (5 %) of what the cooler takes in at most six solves.
     */
    @Test void aPumparoundCoolerShortOfItsDutySettlesItsTableOnWhatItTakes() {
        utility=Utility.PUMPAROUND;utilityTemperature=300;utilityBore=.002;utilityPressure=205000;openOutlet=true;
        var f=new Fake(0);
        f.atDuties=(job,t)->{double[] d=job.pumparounds();var ref=t.reference();
            var reference=new SplitTable.Reference(ref.feedFractions(),ref.feedEnthalpy(),ref.enthalpySlope(),ref.steamRatios(),ref.alpha(),ref.setpoints(),ref.feedTemperature(),ref.steamTemperatures(),d);
            return new SplitTable(t.axis(),t.products(),0,d,t.condenserPerFeed()-(d.length>0?d[0]:0),reference,t.held());};
        var r=rig(0,f);f.world=r.world();var world=r.world();
        f.runTo(30000);
        var solves=f.asked(DriftBands.Trigger.PUMPAROUND);var table=r.ops().run(r.unit()).table;var last=r.ops().last(r.unit());
        double duty=table.pumparoundPerFeed()[0],booked=last.pumparounds()[0]/last.feedMoles(),set=-pumparoundPerFeed;
        System.out.printf(Locale.ROOT,"L4_SETTLE solves=%d set=%.2f table=%.2f booked=%.2f J/mol status=%s%n",solves.size(),set,duty,booked,r.ops().status(r.unit()));
        for(var j:f.jobs)System.out.println("L4_JOB "+j.trigger()+" "+Arrays.toString(j.pumparounds()));
        assertTrue(booked>set*.98,"the cooler takes less than its duty: "+booked+" of "+set+" J/mol");
        assertTrue(!solves.isEmpty()&&solves.size()<=6,"settled in at most six solves: "+solves);
        assertEquals(booked,duty,DriftBands.PUMPAROUND*Math.abs(duty),"the table within the band of what the cooler takes");
        assertTrue(last.alpha()>.99,"the column keeps its feed: "+last.alpha());
        assertTrue(world.held.isEmpty(),"no island held: "+world.held);
    }
    /**
     * A duty cut to half at a cold start climbs by halves to its set point, which its cooler takes in full (batch
     * 2026-12-22-test-world-vacuum-unit). Where the column solves every duty it ends on the set point, not inside the 5 % band
     * under it. Where it solves none over 90 %, it ends at the last that solves, 87.5 %, and asks no other solve.
     */
    @Test void aDutyCutAtAColdStartClimbsToTheLastTheColumnSolves() {
        for(double most:new double[]{1,.9}) {
            utility=Utility.PUMPAROUND;utilityTemperature=300;openOutlet=true;utilityArea=1;
            double set=-pumparoundPerFeed;
            var f=new Fake(0);
            f.atDuties=(job,t)->{
                double[] d={.5*set};
                if(job.trigger()!=DriftBands.Trigger.START){var ladder=new ArrayList<double[]>(List.of(job.pumparounds()));ladder.addAll(job.fallbacks());d=ladder.stream().filter(q->q[0]/set<=most).findFirst().orElseThrow();}
                var ref=t.reference();
                var reference=new SplitTable.Reference(ref.feedFractions(),ref.feedEnthalpy(),ref.enthalpySlope(),ref.steamRatios(),ref.alpha(),ref.setpoints(),ref.feedTemperature(),ref.steamTemperatures(),d);
                return new SplitTable(t.axis(),t.products(),0,d,t.condenserPerFeed()-d[0],reference,t.held()).withPumparoundDraw(new double[]{400});};
            var oil=com.wormzjl.icheme.science.fluid.network.HeatCurve.of(List.of(new double[]{0,280,.4},new double[]{2000*140,420,.4}));
            f.curves=job->List.of(oil);
            var r=rig(0,f);f.world=r.world();
            f.runTo(15000);
            var table=r.ops().run(r.unit()).table;var last=r.ops().last(r.unit());int solves=f.jobs.size();
            double at=table.reference().pumparounds()[0]/set,booked=last.pumparounds()[0]/last.feedMoles()/set;
            for(var j:f.jobs)System.out.printf(Locale.ROOT,"CLIMB_JOB most=%.2f %s asks %.4f of the set point%n",most,j.trigger(),j.pumparounds()[0]/set);
            assertEquals(1,booked,.02,"the cooler takes its duty");
            assertEquals(most==1?1:.875,at,most==1?0:.01,"the table's duty: "+r.ops().status(r.unit()));
            assertTrue(f.asked(DriftBands.Trigger.PUMPAROUND).size()<=5,"few solves: "+f.asked(DriftBands.Trigger.PUMPAROUND));
            assertFalse(EquipmentAlarm.column(r.ops().conditions(r.unit())).contains(EquipmentAlarm.OFF_TABLE),"no alarm: "+r.ops().conditions(r.unit()));
            f.runTo(30000);
            assertEquals(solves,f.jobs.size(),"no other solve on the same feed");
            assertTrue(r.world().held.isEmpty(),"no island held: "+r.world().held);
            closesWithDuties(r);
        }
    }
    /**
     * L5 of batch 2026-11-17-column-cold-feed: a pumparound cooler's water takes heat from the pumparound's own stream through
     * its wall. The draw liquid (2000 J/kgK, film 0.4 W/m²K, the fake's) leaves its tray at 400 K at the design circulation
     * (D3): the set 200 W (400 J/mol at 0.5 mol/s) over a 60 K fall, 1/600 kg/s, 3.3 W/K. On the rig's 56 m² (UA about
     * 22 W/K, NTU 6.7) the 300 K water could take 333 W and takes the duty; on a tenth of it (NTU 0.67, effectiveness
     * 0.49) about 164 W, 82 % of the duty: the column keeps its feed and its table settles on what the cooler takes (L4).
     */
    @Test void aPumparoundCoolerTakesWhatItsWallMovesFromTheDraw() {
        double[] taken=new double[2];
        for(int k=0;k<2;k++) {
            utility=Utility.PUMPAROUND;utilityTemperature=300;openOutlet=true;utilityArea=k==0?1:.1;
            var f=new Fake(0);
            f.atDuties=(job,t)->{double[] d=job.pumparounds();var ref=t.reference();
                var reference=new SplitTable.Reference(ref.feedFractions(),ref.feedEnthalpy(),ref.enthalpySlope(),ref.steamRatios(),ref.alpha(),ref.setpoints(),ref.feedTemperature(),ref.steamTemperatures(),d);
                return new SplitTable(t.axis(),t.products(),0,d,t.condenserPerFeed()-(d.length>0?d[0]:0),reference,t.held()).withPumparoundDraw(new double[]{400});};
            var oil=com.wormzjl.icheme.science.fluid.network.HeatCurve.of(List.of(new double[]{0,280,.4},new double[]{2000*140,420,.4}));
            f.curves=job->List.of(oil);
            var r=rig(0,f);f.world=r.world();
            f.runTo(30000);
            var table=r.ops().run(r.unit()).table;var last=r.ops().last(r.unit());
            double duty=table.pumparoundPerFeed()[0],booked=last.pumparounds()[0]/last.feedMoles(),set=-pumparoundPerFeed;taken[k]=booked;
            System.out.printf(Locale.ROOT,"L5_WALL area=%.1f solves=%d set=%.2f table=%.2f booked=%.2f J/mol status=%s%n",utilityArea,f.asked(DriftBands.Trigger.PUMPAROUND).size(),set,duty,booked,r.ops().status(r.unit()));
            assertTrue(last.alpha()>.99,"the column keeps its feed: "+last.alpha());
            assertTrue(r.world().held.isEmpty(),"no island held: "+r.world().held);
            if(k==0) {
                assertEquals(set,booked,.02*Math.abs(set),"the whole surface takes the duty");
                assertNull(Condition.find(r.ops().conditions(r.unit()),Condition.PUMPAROUND_SHORT),r.ops().conditions(r.unit()).toString());
                assertTrue(f.asked(DriftBands.Trigger.PUMPAROUND).isEmpty(),"no turndown solve");
            } else {
                assertEquals(.82*set,booked,.06*Math.abs(set),"a tenth of the surface takes what its wall moves, about 82 % of the duty");
                assertEquals(booked,duty,DriftBands.PUMPAROUND*Math.abs(duty),"the table within the band of what the cooler takes");
                // The Operation tab (package 4): the pumparound's duty taken beside the duty its set point asks at the set feed.
                var pa=r.ops().view(r.unit(),r.world().ledger.onlineTick()).duties().stream().filter(d->d.kind()==OperationView.DutyKind.PUMPAROUND).findFirst().orElseThrow();
                assertEquals(set*.5,pa.solved(),1e-9,"asked: the set point at the set 0.5 mol/s");
                assertEquals(booked*last.feedMoles()/ColumnOperation.CYCLE_TICKS*20,pa.booked(),1e-9*Math.abs(pa.booked()),"taken: what the last cycle booked");
            }
            closesWithDuties(r);
        }
        assertTrue(taken[1]>taken[0],"the short surface takes less: "+Arrays.toString(taken));
    }
    /**
     * F2 of batch 2026-11-27-port-lines-and-desalter-unit: a pumparound's cooler is owed its heat at the duty's rate. On the
     * rig's whole surface (L5: it takes the set 200 W, 400 J/mol at 0.5 mol/s) with the condenser's cooling water beside it,
     * over ten cycles once steady: every read of the cooler's side hands over no more than the rate asked times the slice;
     * the heat its island books in each slice, solved or replayed (it rests at the steady duty, batch
     * 2026-12-23-engine-rest-rhythm: the read it rests on is its last), is the duty within 1 %; its store never passes one
     * cycle and one slice of the duty. Batch 2026-12-08-flow-valve-pocket-hold, O1: the condenser's water beside it is owed its heat by the same rule,
     * every read handing it at most the rate asked times the slice (before, it read all it was owed at once).
     */
    @Test void aPumparoundCoolerIsOwedItsHeatAtTheDutysRate() {
        utility=Utility.PUMPAROUND;utilityTemperature=300;openOutlet=true;utilityArea=1;
        var f=new Fake(0);
        f.atDuties=(job,t)->{double[] d=job.pumparounds();var ref=t.reference();
            var reference=new SplitTable.Reference(ref.feedFractions(),ref.feedEnthalpy(),ref.enthalpySlope(),ref.steamRatios(),ref.alpha(),ref.setpoints(),ref.feedTemperature(),ref.steamTemperatures(),d);
            return new SplitTable(t.axis(),t.products(),0,d,t.condenserPerFeed()-(d.length>0?d[0]:0),reference,t.held()).withPumparoundDraw(new double[]{400});};
        var oil=com.wormzjl.icheme.science.fluid.network.HeatCurve.of(List.of(new double[]{0,280,.4},new double[]{2000*140,420,.4}));
        f.curves=job->List.of(oil);
        var r=rig(0,f,false,false,true);f.world=r.world();
        f.runTo(30000);
        long from=r.world().ledger.onlineTick();
        f.runTo(from+10*ColumnOperation.CYCLE_TICKS);
        assertTrue(r.world().held.isEmpty(),"no island held: "+r.world().held);
        double duty=pumparoundPerFeed*.5;
        long tube=PhysicalFluidTopology.sideIdentity(r.utilityTube()),pair=PhysicalFluidTopology.sideIdentity(Math.min(r.utilityTube(),r.utilityShell()));
        double cycle=duty*r.world().coordinator.time().seconds(ColumnOperation.CYCLE_TICKS);
        int n=0;double most=0;
        for(var read:standing(r,tube,from)) {
            n++;
            double seconds=read[1],transit=read[2],due=read[3],asked=read[4];
            assertEquals(duty,asked,.01*duty,"the rate asked is the duty");
            assertTrue(due<=asked*seconds*(1+1e-9),"the cooler is handed at most its rate over the slice: "+due+" J against "+asked*seconds);
            assertTrue(transit<=cycle+duty*seconds*(1+1e-9),"the store holds at most a cycle and a slice: "+transit+" J against "+(cycle+duty*seconds));
            most=Math.max(most,transit);
        }
        assertTrue(n>=1,"the cooler was read: "+n);
        // Each slice's bookings (an island books a slice in its own steps), summed: the duty within 1 % over the slice. On this
        // rig a slice is one cycle (100 ticks, 5 s), so the cut does not bind here; aPumparoundCoolersCutHandsALumpOutAtTheRate
        // covers the cut, and the world's 4 s slices on 20 s cycles are world run 3's.
        var bySlice=new TreeMap<Long,Double>();var ends=new HashMap<Long,Long>();
        for(var slice:r.counting().slices.getOrDefault(pair,List.of()))if(slice[0]>=from){bySlice.merge((long)slice[0],slice[2],Double::sum);ends.merge((long)slice[0],(long)slice[1],Math::max);}
        for(var e:bySlice.entrySet()) {
            double length=r.world().coordinator.time().seconds(ends.get(e.getKey())-e.getKey());
            assertEquals(duty,e.getValue()/length,.01*duty,"each slice books the duty: "+e.getValue()+" J over "+length+" s");
        }
        assertTrue(bySlice.size()>=3,"the cooler's island booked: "+bySlice.size());
        // The condenser's water is owed its heat by the same rule (O1): each read hands it at most the rate asked over the slice.
        int water=0;double apart=0;
        for(var read:standing(r,PhysicalFluidTopology.sideIdentity(r.tube()),from)){
            water++;double seconds=read[1],due=read[3],asked=read[4];apart=Math.max(apart,Math.abs(read[3]-read[2])/Math.max(1,Math.abs(read[2])));
            assertTrue(due<=asked*seconds*(1+1e-9),"the condenser's water is handed at most its rate over the slice: "+due+" J against "+asked*seconds);
        }
        System.out.printf(Locale.ROOT,"F2_RATE reads=%d slices=%d duty=%.2f W cycle=%.1f J store_most=%.2f J condenser_reads=%d apart=%.3g%n",n,bySlice.size(),duty,cycle,most,water,apart);
        assertTrue(water>=1,"the condenser's water was read: "+water);
        closesWithDuties(r);
    }
    /** The reads side {@code side} ran on from {@code from}: the one that stood there and every later one. */
    private static List<double[]> standing(Rig r,long side,long from) {
        var reads=r.counting().reads.getOrDefault(side,List.of());int first=0;
        for(int i=0;i<reads.size();i++)if(reads.get(i)[0]<=from)first=i;
        return reads.subList(first,reads.size());
    }
    @Test void aPumparoundCoolersCutHandsALumpOutAtTheRate() {
        // A lump of five slices handed out in five equal parts, the store at 0 after the fifth.
        double asked=100,seconds=4,store=5*asked*seconds;
        for(int k=0;k<5;k++){double part=ColumnOperation.owedOverSlice(store,asked,seconds);assertEquals(asked*seconds,part,1e-9);store-=part;}
        assertEquals(0,store,1e-9,"empty after the fifth slice");
        // A backlog raises the part by its share over the hold; a due under the rate's slice and a negative due pass whole.
        assertEquals((asked+3*asked*20/240.)*seconds,ColumnOperation.owedOverSlice(1e9,asked+3*asked*20/240.,seconds),1e-9);
        assertEquals(150,ColumnOperation.owedOverSlice(150,asked,seconds),0);
        assertEquals(-50,ColumnOperation.owedOverSlice(-50,asked,seconds),0);
        // A giving side (the reboiler's heating, O1) takes the call on the heat's magnitude, as heatRead makes it: a lump of
        // -5 x asked x seconds comes out in five parts of -asked x seconds; a positive due (more given than owed) passes whole.
        double sign=ColumnOperation.Utility.REBOILER.sign(),given=-5*asked*seconds;
        for(int k=0;k<5;k++){double part=sign*ColumnOperation.owedOverSlice(sign*given,asked,seconds);assertEquals(-asked*seconds,part,1e-9);given-=part;}
        assertEquals(0,given,1e-9,"the giving side's lump is out after the fifth slice");
        assertEquals(150,sign*ColumnOperation.owedOverSlice(sign*150,asked,seconds),0);
    }
    /**
     * A stand-in boiler unit on the rig's pumparound (WP6, before WP5's kettle in steam service): a side outside the column in no
     * island, whose partner the column holds, and a cycle the test runs on its own grid, as {@code BoilerOperation}'s would call
     * {@code PumparoundKettleHeat}: at its tick, once the column has cycled through it, it takes
     * {@link ColumnOperation#kettleTakes} of what the column owes it at its last T_sat and books it ({@link ColumnOperation#taken}).
     */
    private static final class StandIn implements ColumnOperation.Kettles {
        final long side;final double saturation;long next;double taken;int takes;
        StandIn(long side,long first,double saturation){this.side=side;this.next=first;this.saturation=saturation;}
        public boolean boiler(long device){return device==side;}
        public long nextCycle(long boiler){return boiler==side?next:Long.MAX_VALUE;}
    }
    /** Runs the rig to {@code until} with the stand-in's cycles at their ticks, each after the column's cycle at or before it. */
    private static void runKettle(Rig r,Fake f,StandIn k,long until) {
        var world=r.world();var ops=r.ops();
        while(k.next<=until) {
            f.runTo(k.next);
            cycled(r,f,k.next);
            double take=ColumnOperation.kettleTakes(ops.owed(r.utilityTube(),k.next),k.saturation);
            ops.taken(r.utilityTube(),k.next,take);k.taken+=take;if(take>0)k.takes++;
            k.next+=ColumnOperation.CYCLE_TICKS;ops.decide();
        }
        f.runTo(until);
    }
    /** Runs the rig until its column has cycled through {@code tick}. */
    private static void cycled(Rig r,Fake f,long tick) {
        for(int guard=0;r.ops().run(r.unit()).nextCycle<=tick;guard++){assertTrue(guard<2000,"the column cycles through tick "+tick);f.runTo(r.world().ledger.onlineTick()+1);}
    }
    /**
     * The kettle rig's solves (WP6): the pumparound's draw tray at {@code draw} K on an oil curve of 2000 J/kgK from 380 to 560 K
     * (film 0.4 W/m²K, as L5's), the table at the duties each job asks. The pumparound's stream then circulates at the design
     * 1/600 kg/s (the set 200 W over a 60 K fall), 3.33 W/K.
     */
    private Fake kettleSolves(double draw) {
        var f=new Fake(0);
        f.atDuties=(job,t)->{double[] d=job.pumparounds();var ref=t.reference();
            var reference=new SplitTable.Reference(ref.feedFractions(),ref.feedEnthalpy(),ref.enthalpySlope(),ref.steamRatios(),ref.alpha(),ref.setpoints(),ref.feedTemperature(),ref.steamTemperatures(),d);
            return new SplitTable(t.axis(),t.products(),0,d,t.condenserPerFeed()-(d.length>0?d[0]:0),reference,t.held()).withPumparoundDraw(new double[]{draw});};
        var oil=com.wormzjl.icheme.science.fluid.network.HeatCurve.of(List.of(new double[]{0,380,.4},new double[]{2000*180,560,.4}));
        f.curves=job->List.of(oil);
        return f;
    }
    /** The heat the rig's pumparound pair holds in transit, J. */
    private static double pumparoundTransit(Rig r){return r.world().coordinator.transits().getOrDefault(PhysicalFluidTopology.sideIdentity(Math.min(r.utilityTube(),r.utilityShell())),0.);}
    /** T_sat at {@code pascal} on the rig's own steam table (the model's water, {@code BoilerTable}), K. */
    private static double saturation(Rig r,double pascal){return com.wormzjl.icheme.science.fluid.network.BoilerTable.of(r.world().model.on(List.of())).saturationTemperature(pascal);}
    /**
     * WP6 (plan section 3.5, D2 C): a pumparound cooled by a kettle in steam service at 10 bar. The draw tray stands at 280 °C;
     * the drum boils at T_sat 179.96 °C on the model's table. The stream cooled down to T_sat plus 5 K gives 3.33 W/K over 95 K,
     * about 317 W, more than the set 200 W (400 J/mol at 0.5 mol/s), so the unit takes what the column owes it at the duty's
     * rate: the column books its whole duty with no notice, the unit took every joule the totals removed or it is still owed (at
     * most two cycles of the duty), and the column's energy closes on its duties.
     */
    @Test void aPumparoundOwedToABoilerUnitIsTakenInFullAt10Bar() {
        utility=Utility.PUMPAROUND;kettle=true;openOutlet=true;
        var f=kettleSolves(553.15);var r=rig(0,f);f.world=r.world();double tsat=saturation(r,10e5);
        assertEquals(453.11,tsat,.05,"T_sat at 10 bar on the model's table");
        var k=new StandIn(r.utilityTube(),150,tsat);r.ops().kettles(k);
        assertNull(r.world().registry.owner(r.utilityTube()),"the unit's side stands in no island");
        runKettle(r,f,k,3000);
        var u=r.world().ledger.column(r.unit());var last=r.ops().last(r.unit());
        double removed=-u.totals().pumparounds(),transit=pumparoundTransit(r),cycle=pumparoundPerFeed*feedRate*r.world().coordinator.time().seconds(ColumnOperation.CYCLE_TICKS);
        System.out.printf(Locale.ROOT,"WP6_KETTLE_10 tsat=%.2f K removed=%.1f J taken=%.1f J transit=%.1f J takes=%d booked=%.2f J/mol status=%s%n",tsat,removed,k.taken,transit,k.takes,last.pumparounds()[0]/last.feedMoles(),r.ops().status(r.unit()));
        assertTrue(removed>5000,"the pumparound removed heat: "+removed+" J");
        assertEquals(removed,k.taken+transit,1e-9*removed,"the unit took it or it is still owed");
        assertTrue(transit>=0&&transit<=2*cycle*(1+1e-9),"at most two cycles owed: "+transit+" J against "+2*cycle);
        assertEquals(-pumparoundPerFeed,last.pumparounds()[0]/last.feedMoles(),1e-6*pumparoundPerFeed,"the column books its whole duty");
        assertNull(Condition.find(r.ops().conditions(r.unit()),Condition.PUMPAROUND_SHORT),r.ops().conditions(r.unit()).toString());
        assertTrue(f.asked(DriftBands.Trigger.PUMPAROUND).isEmpty(),"no turndown solve");
        assertTrue(r.world().held.isEmpty(),"no island held: "+r.world().held);
        closesWithDuties(r);
    }
    /**
     * WP6 (plan section 3.5, D2 C): the same pumparound, its draw tray at 220 °C, on a kettle at 17 bar. The drum boils at T_sat
     * 204.41 °C; the stream cooled from 220 °C down to T_sat plus 5 K gives 3.33 W/K over 10.6 K, about 35 W, 17.6 % of the set
     * 200 W. The unit takes that each cycle and leaves the rest owed: the pumparound's hold (12 cycles of its duty) fills, then
     * the column books what the unit takes, PUMPAROUND short at about 17.6 % (a notice), the feed kept at 0.5 mol/s, no island
     * held, every joule the totals removed taken or still owed.
     */
    @Test void aBoilerUnitAt17BarOnA220DegreePumparoundTakesWhatItsStreamGivesAndTheColumnReadsPumparoundShort() {
        utility=Utility.PUMPAROUND;kettle=true;openOutlet=true;
        var f=kettleSolves(493.15);var r=rig(0,f);f.world=r.world();double tsat=saturation(r,17e5);
        assertEquals(477.56,tsat,.05,"T_sat at 17 bar on the model's table");
        var k=new StandIn(r.utilityTube(),150,tsat);r.ops().kettles(k);
        // Each end of the window stands after the column's cycle of its tick, which runs once its ports' lines are through it.
        runKettle(r,f,k,7000);cycled(r,f,7000);
        var before=r.world().ledger.column(r.unit()).totals();double fedBefore=before.taken().total(),paBefore=before.pumparounds(),takenBefore=k.taken;
        runKettle(r,f,k,8000);cycled(r,f,8000);
        var u=r.world().ledger.column(r.unit());double removed=-u.totals().pumparounds(),transit=pumparoundTransit(r);
        double seconds=r.world().coordinator.time().seconds(8000-7000),gives=2000/600.*(493.15-(tsat+5)),set=pumparoundPerFeed*feedRate;
        double rate=(k.taken-takenBefore)/seconds,booked=(paBefore-u.totals().pumparounds())/seconds;
        var notice=Condition.find(r.ops().conditions(r.unit()),Condition.PUMPAROUND_SHORT);
        System.out.printf(Locale.ROOT,"WP6_KETTLE_17 tsat=%.2f K gives=%.2f W took=%.2f W booked=%.2f W removed=%.1f J taken=%.1f J transit=%.1f J notice=%s status=%s%n",tsat,gives,rate,booked,removed,k.taken,transit,notice,r.ops().status(r.unit()));
        assertEquals(gives,rate,.02*gives,"the unit takes what the stream gives down to T_sat plus 5 K");
        assertEquals(rate,booked,.05*rate,"the column books what the unit takes");
        assertEquals(removed,k.taken+transit,1e-9*removed,"every joule removed is taken or still owed");
        assertEquals(.5*50,u.totals().taken().total()-fedBefore,.5*5,"the column keeps its feed, 0.5 mol/s");
        assertNotNull(notice,r.ops().conditions(r.unit()).toString());
        assertEquals(0,notice.index(),"the first pumparound");
        assertEquals(gives/set,notice.value(),.03,"the share of its duty taken");
        assertTrue(EquipmentAlarm.column(r.ops().conditions(r.unit())).contains(EquipmentAlarm.COOLING_LIMITED));
        assertTrue(r.world().held.isEmpty(),"no island held: "+r.world().held);
        closesWithDuties(r);
    }
    /**
     * WP6 (plan section 3.5, D2 C): a 17 bar kettle on a pumparound drawn at 480 K. T_sat plus the 5 K approach (482.56 K)
     * reaches the draw tray, so the unit takes nothing: the heat owed fills the pumparound's hold, then the column books none of
     * it, PUMPAROUND short at 0 %, the feed kept, no island held, every joule removed still owed.
     */
    @Test void aBoilerUnitWhoseSaturationAndApproachReachTheDrawTakesNothing() {
        utility=Utility.PUMPAROUND;kettle=true;openOutlet=true;
        var f=kettleSolves(480);var r=rig(0,f);f.world=r.world();double tsat=saturation(r,17e5);
        assertTrue(tsat+5>=480,"T_sat plus the approach reaches the draw: "+tsat);
        var k=new StandIn(r.utilityTube(),150,tsat);r.ops().kettles(k);
        runKettle(r,f,k,7000);
        double before=r.world().ledger.column(r.unit()).totals().taken().total(),paBefore=r.world().ledger.column(r.unit()).totals().pumparounds();
        runKettle(r,f,k,8000);
        var u=r.world().ledger.column(r.unit());double removed=-u.totals().pumparounds(),transit=pumparoundTransit(r);
        System.out.printf(Locale.ROOT,"WP6_KETTLE_NONE tsat=%.2f K removed=%.1f J taken=%.1f J transit=%.1f J status=%s%n",tsat,removed,k.taken,transit,r.ops().status(r.unit()));
        assertEquals(0,k.taken,0,"the unit takes nothing");
        assertTrue(removed>0,"the column removed some heat before its hold filled: "+removed);
        assertEquals(removed,transit,1e-9*removed,"every joule removed is still owed");
        assertEquals(paBefore,u.totals().pumparounds(),1e-9*Math.abs(paBefore),"the column books no more of the duty");
        assertEquals(.5*50,u.totals().taken().total()-before,.5*5,"the column keeps its feed, 0.5 mol/s");
        var notice=Condition.find(r.ops().conditions(r.unit()),Condition.PUMPAROUND_SHORT);
        assertNotNull(notice,r.ops().conditions(r.unit()).toString());
        assertEquals(0,notice.index(),"the first pumparound");assertEquals(0,notice.value(),1e-9,"none of its duty taken");
        assertTrue(r.world().held.isEmpty(),"no island held: "+r.world().held);
        closesWithDuties(r);
    }
    /**
     * The joined kettle's lines (WP6), as {@code KettleSteamTest}'s: the drum filled to its level at its set, its liquid at the
     * blowdown target; its FEED from 105 °C water at 20 bar holding 110 mg/kg of dissolved salts and of hardness; its steam
     * through a mass-flow valve that takes all the steam made into a 5 bar void; its blowdown to the ambient. Then the unit's
     * heat as {@code FluidWorldAuthority} wires it: {@link PumparoundKettleHeat} for the drums the column serves, the column
     * waiting on the units' cycles. Returns what the drum took, J, summed at each give.
     */
    private double[] steamKettleLines(Rig r,Fake f) {
        var w=r.world();long shell=r.utilityTube();
        var op=w.boilers.operation();var heat=new PumparoundKettleHeat(r.ops(),op);double[] took={0};
        op.columns(new BoilerOperation.Heat() {
            public double give(long unit,FluidDeviceSpec.Heater heater,double wanted,long tick){double g=heat.give(unit,heater,wanted,tick);took[0]+=g;return g;}
            public boolean through(long unit,FluidDeviceSpec.Heater heater,long tick){return heat.through(unit,heater,tick);}
        },heat::serves);
        r.ops().kettles(new ColumnOperation.Kettles() {
            public boolean boiler(long device){return w.ledger.boiler(device)!=null;}
            public long nextCycle(long boiler){return op.nextCycle(boiler);}
        });
        // The shell's registration commits, then its drum is filled (KettleSteamTest's order).
        f.runTo(w.ledger.onlineTick()+20);
        BoilerOperationTest.prefill(w,shell,com.wormzjl.icheme.science.equipment.HeatSides.kettleShell(KettleSteamTest.BUNDLE,KettleSteamTest.TUBES),steamKettle,KettleSteamTest.TDS,0);
        double[] water=KettleSteamTest.water(w);int z=KETTLE_Z;
        w.place(-1,64,z,Kind.PIPE,Direction.NORTH,.05);
        w.place(-2,64,z,Kind.GENERATOR,Direction.NORTH,new FluidDeviceSpec(1,378.15,20e5,water).withContents(Map.of("dissolved_salts",Map.of("Water",110e-6),"hardness",Map.of("Water",110e-6))),.05);
        w.place(0,64,z-1,Kind.PIPE,Direction.NORTH,.1);
        w.place(0,64,z-2,Kind.VALVE,Direction.NORTH,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,5,KettleSteamTest.STEAM_VALVE,1),null,.1);
        w.place(0,64,z-3,Kind.PIPE,Direction.NORTH,.1);
        w.place(0,64,z-4,Kind.VOID,Direction.NORTH,new FluidDeviceSpec(1,460,5e5,water),.1);
        w.place(0,64,z+1,Kind.PIPE,Direction.NORTH,.05);
        w.place(0,64,z+2,Kind.VOID,Direction.NORTH,new FluidDeviceSpec(1,298.15,101325,EventPathWorld.nitrogen().composition()),.05);
        return took;
    }
    /**
     * WP6, joined: a real column's pumparound (the set 200 W, its draw at 280 °C on the kettle rig's oil) on a real kettle in steam
     * service at 10 bar, wired as the world wires it. The column serves the shell; the heat the column books is what the drum
     * took or still owes, to the joule; the drum raises steam; the column books its whole duty with no notice; nothing holds.
     */
    @Test void aColumnsPumparoundRaisesSteamInARealKettle() {
        utility=Utility.PUMPAROUND;openOutlet=true;steamKettle=10e5;
        var f=kettleSolves(553.15);var r=rig(0,f);f.world=r.world();var took=steamKettleLines(r,f);
        var op=r.world().boilers.operation();
        assertTrue(r.ops().serves(r.utilityTube()),"the column serves the kettle's shell");
        f.runTo(8000);
        var u=r.world().ledger.column(r.unit());var last=r.ops().last(r.unit());var reading=op.reading(r.utilityTube());
        double removed=-u.totals().pumparounds(),transit=pumparoundTransit(r);
        System.out.printf(Locale.ROOT,"WP6_JOINED removed=%.1f J took=%.1f J transit=%.1f J booked=%.2f J/mol status=%s drum: firing=%.1f W steam=%.6f kg/s P=%.0f Pa alarms=%s notices=%s%n",
                removed,took[0],transit,last.pumparounds()[0]/last.feedMoles(),r.ops().status(r.unit()),reading.firing(),reading.steam(),reading.pressure(),reading.alarms(),reading.notices());
        assertTrue(removed>10000,"the pumparound removed heat: "+removed+" J");
        assertEquals(removed,took[0]+transit,1e-9*removed,"the drum took what the column booked, or it is still owed");
        assertTrue(transit>=0&&transit<=2*pumparoundPerFeed*feedRate*r.world().coordinator.time().seconds(ColumnOperation.CYCLE_TICKS)*(1+1e-9),"at most two cycles owed: "+transit);
        assertEquals(-pumparoundPerFeed,last.pumparounds()[0]/last.feedMoles(),1e-6*pumparoundPerFeed,"the column books its whole duty");
        assertNull(Condition.find(r.ops().conditions(r.unit()),Condition.PUMPAROUND_SHORT),r.ops().conditions(r.unit()).toString());
        assertEquals(pumparoundPerFeed*feedRate,reading.firing(),1e-6*pumparoundPerFeed*feedRate,"the drum's last cycle took the duty");
        assertTrue(reading.steam()>0,"the drum raises steam: "+reading.steam());
        assertTrue(r.world().held.isEmpty(),"no island held: "+r.world().held);
        closesWithDuties(r);
    }
    /**
     * WP6: a column that never starts (its first solve refused, every retry too) leaves its kettle cycling with no heat: the
     * drum's cycles go on at their ticks, it takes nothing, nothing holds.
     */
    @Test void aKettleOnAColumnThatNeverStartsCyclesOnWithNoHeat() {
        utility=Utility.PUMPAROUND;openOutlet=true;steamKettle=10e5;
        var f=kettleSolves(553.15);f.fail=j->true;var r=rig(0,f);f.world=r.world();var took=steamKettleLines(r,f);
        var op=r.world().boilers.operation();
        f.runTo(500);
        long first=op.nextCycle(r.utilityTube());
        f.runTo(3000);
        long now=r.world().ledger.onlineTick(),next=op.nextCycle(r.utilityTube());
        System.out.printf(Locale.ROOT,"WP6_NEVER_STARTS first=%d next=%d now=%d took=%.1f J column=%s drum=%s%n",first,next,now,took[0],r.ops().status(r.unit()),op.reading(r.utilityTube()));
        assertNull(r.ops().run(r.unit()).table,"the column never starts");
        assertTrue(next>now-BoilerOperation.CYCLE_TICKS,"the drum's cycles keep up: next "+next+" at "+now);
        assertTrue(next-first>=20*BoilerOperation.CYCLE_TICKS,"twenty cycles and more: "+first+" to "+next);
        assertEquals(0,took[0],0,"it takes nothing");
        assertTrue(r.world().held.isEmpty(),"no island held: "+r.world().held);
    }
    /**
     * WP6: a pumparound whose kettle was built for a reboiler (its shell no boiler unit) raises no steam: its cooler takes none
     * of the duty, PUMPAROUND short at 0 % with its notice naming the service, the feed kept, nothing held, no heat owed.
     */
    @Test void aPumparoundOnAReboilerServiceKettleReadsPumparoundShortNamingTheService() {
        utility=Utility.PUMPAROUND;utilityTemperature=300;openOutlet=true;reboilerKettle=true;
        var f=kettleSolves(553.15);var r=rig(0,f);f.world=r.world();
        f.runTo(3000);
        var notice=Condition.find(r.ops().conditions(r.unit()),Condition.PUMPAROUND_SHORT);
        System.out.printf(Locale.ROOT,"WP6_REBOILER_KETTLE notice=%s transit=%.1f J status=%s%n",notice,pumparoundTransit(r),r.ops().status(r.unit()));
        assertNotNull(notice,r.ops().conditions(r.unit()).toString());
        assertEquals(0,notice.value(),1e-12,"none of its duty taken");
        assertTrue(notice.text().contains("reboiler service"),notice.text());
        assertEquals(0,pumparoundTransit(r),0,"no heat owed to it");
        assertTrue(r.ops().last(r.unit()).alpha()>.99,"the column keeps its feed");
        assertTrue(r.world().held.isEmpty(),"no island held: "+r.world().held);
        closesWithDuties(r);
    }
    /**
     * W0 of batch 2026-11-23-column-fence-lag: a feed step from 0.25 to 0.5 mol/s (a feed loop's plan lifted) on a running
     * column with a condenser's cooling water and a pumparound cooler (400 J/mol), and how late its products and utilities
     * follow. Printed: the ticks after the step at which the distillate island's flow, the condenser water's and the
     * pumparound side's heat rate (each over the last cycle, sampled every 20 ticks) pass 63 % of their change, and how often
     * the column's waits answered false. Three cases: every job at once; every job 15 ticks late; and the pumparound cooler's
     * cold side on the feed line, preheating the feed from 300 K, with the feed's temperature (its arrivals' enthalpy over each
     * cycle, at 1.5 bar) at every cycle for 120 cycles after the step and its largest departure from where it settles. Asserted
     * only what the physics fixes: the steady flows and duties at each feed, the preheat's 400 J/mol, conservation.
     */
    @Test void aFeedStepReachesTheProductsAndTheUtilities() {
        respond("open",0,false);
        respond("open",15,false);
        respond("preheat",0,true);
    }
    /** The tick the network with node or connection {@code part} has committed; 0 while none has it. */
    private static long committed(EventPathWorld world,long part) {
        return world.coordinator.snapshots().stream().filter(i->i.graph().reservoirs().stream().anyMatch(n->n.id()==part)||i.graph().pipes().stream().anyMatch(p->p.id()==part))
                .mapToLong(i->world.coordinator.committedTick(i.id())).findFirst().orElse(0);
    }
    private void respond(String label,int lag,boolean closed) {
        utility=Utility.PUMPAROUND;utilityTemperature=300;openOutlet=true;preheat=closed;feedTemperature=closed?300:340;
        var r=rig(lag,null,false,false,true);var world=r.world();var ops=r.ops();var model=world.model;
        double[] plan={.25};ops.feedPlans(u->plan[0]);
        long step=8000,end=step+120*ColumnOperation.CYCLE_TICKS,every=20,window=ColumnOperation.CYCLE_TICKS;int lagSamples=(int)(window/every);
        long condenserSide=PhysicalFluidTopology.sideIdentity(r.tube()),paSide=PhysicalFluidTopology.sideIdentity(r.utilityTube());
        var ticks=new ArrayList<Long>();var product=new ArrayList<Double>();var water=new ArrayList<Double>();var pa=new ArrayList<Double>();var feedMoles=new ArrayList<Double>();var feedEnergy=new ArrayList<Double>();
        // What each series' network has committed at every sample: a network may commit a slice earlier or later against the tick for good.
        var parts=Map.of("distillate",r.product(),"condenser",condenserSide,"pumparound",paSide);var done=new HashMap<String,ArrayList<Long>>();for(var name:parts.keySet())done.put(name,new ArrayList<>());
        long readyAtStep=0,throughAtStep=0;
        for(long t=0;t<=end;t+=every) {
            world.runTo(t);
            if(t==step){plan[0]=Double.NaN;readyAtStep=ops.readyWaits;throughAtStep=ops.throughWaits;}
            ticks.add(t);product.add(sum(r.counting().moles.getOrDefault(r.product(),new double[model.componentCount()])));
            water.add(r.counting().heat.getOrDefault(condenserSide,0.));pa.add(r.counting().heat.getOrDefault(paSide,0.));
            feedMoles.add(-sum(r.counting().moles.getOrDefault(r.feed(),new double[model.componentCount()])));feedEnergy.add(-r.counting().energy.getOrDefault(r.feed(),0.));
            for(var e:parts.entrySet())done.get(e.getKey()).add(committed(world,e.getValue()));
        }
        double seconds=world.coordinator.time().seconds(window);
        var series=new LinkedHashMap<String,double[]>();
        for(var e:Map.of("distillate",product,"condenser",water,"pumparound",pa).entrySet()){var c=e.getValue();var rate=new double[c.size()];
            for(int k=lagSamples;k<c.size();k++)rate[k]=(c.get(k)-c.get(k-lagSamples))/seconds;series.put(e.getKey(),rate);}
        var line=new StringBuilder(String.format(Locale.ROOT,"FENCE_W0 case=%s lag=%d fence=%d",label,lag,r.ops().fence()));
        var finals=new HashMap<String,double[]>();
        for(String name:List.of("distillate","condenser","pumparound")) {
            double[] rate=series.get(name);long t63=-1;
            // The mean over 2,000 ticks: what was booked, over the time that was committed.
            var booked=Map.of("distillate",product,"condenser",water,"pumparound",pa).get(name);var clock=done.get(name);double[] mean=new double[2];
            for(int k=0;k<2;k++){int to=(int)((k==0?step:end)/every),from=to-(int)(2000/every);mean[k]=(booked.get(to)-booked.get(from))/world.coordinator.time().seconds(clock.get(to)-clock.get(from));}
            double before=mean[0],after=mean[1];finals.put(name,mean);
            for(int k=0;k<rate.length;k++)if(ticks.get(k)>step&&(rate[k]-before)/(after-before)>=.63){t63=ticks.get(k)-step;break;}
            line.append(String.format(Locale.ROOT," | %s %.4f->%.4f t63=%d",name,before,after,t63));
        }
        line.append(String.format(Locale.ROOT," | readyWaits=%d (after the step %d) throughWaits=%d (after the step %d)",ops.readyWaits,ops.readyWaits-readyAtStep,ops.throughWaits,ops.throughWaits-throughAtStep));
        System.out.println(line);
        var n2=EventPathWorld.nitrogen().composition();
        double source=model.flashTP(feedTemperature,300000,n2.clone(),()->{}).enthalpy()/sum(n2);
        if(closed) {
            // The feed's temperature at every cycle: its arrivals' enthalpy per mole over the cycle that ended there.
            var temperature=new ArrayList<Double>();var rise=new ArrayList<Double>();var at=new ArrayList<Long>();
            for(int k=lagSamples;k<ticks.size();k+=lagSamples){long t=ticks.get(k);if(t<step-20*window)continue;
                double dn=feedMoles.get(k)-feedMoles.get(k-lagSamples),de=feedEnergy.get(k)-feedEnergy.get(k-lagSamples);
                if(!(dn>0))continue;double h=de/dn;at.add(t);rise.add(h-source);temperature.add(feedTemperatureOf(model,n2,h,150000));}
            double settled=0,start=0;int ns=0,n0=0;for(int k=0;k<at.size();k++){if(at.get(k)>end-20*window){settled+=temperature.get(k);ns++;}if(at.get(k)<=step){start+=temperature.get(k);n0++;}}
            settled/=ns;start/=n0;double worst=0;long worstAt=-1;
            for(int k=0;k<at.size();k++){if(at.get(k)<=step)continue;System.out.printf(Locale.ROOT,"FENCE_W0_FEED fence=%d cycle=%d tick=%d T=%.4f K rise=%.2f J/mol%n",r.ops().fence(),(at.get(k)-step)/window,at.get(k),temperature.get(k),rise.get(k));
                double d=temperature.get(k)-settled;if(Math.abs(d)>Math.abs(worst)){worst=d;worstAt=at.get(k)-step;}}
            double overshoot=0;for(int k=0;k<at.size();k++)if(at.get(k)>step&&Math.signum(settled-start)!=0)overshoot=Math.max(overshoot,Math.signum(settled-start)*(temperature.get(k)-settled));
            System.out.printf(Locale.ROOT,"FENCE_W0_LOOP fence=%d before=%.4f K settled=%.4f K largest departure=%+.4f K at %d ticks after the step, overshoot past the settled value=%.4f K%n",r.ops().fence(),start,settled,worst,worstAt,overshoot);
            double steadyRise=0;int nr=0;for(int k=0;k<at.size();k++)if(at.get(k)>end-20*window){steadyRise+=rise.get(k);nr++;}steadyRise/=nr;
            assertEquals(pumparoundPerFeed,steadyRise,.02*pumparoundPerFeed,"the cooler's whole duty heats the feed: "+steadyRise+" J/mol");
        }
        // The steady flows and duties at each feed: the distillate the feed, the pumparound its 400 J/mol, the water the condenser's.
        double condenserPerFeed=closed?1000:600;
        for(int k=0;k<2;k++) {
            double feed=k==0?.25:.5;
            assertEquals(feed,finals.get("distillate")[k],.02*feed,label+": the distillate at "+feed+" mol/s");
            assertEquals(pumparoundPerFeed*feed,finals.get("pumparound")[k],.02*pumparoundPerFeed*feed,label+": the pumparound's duty at "+feed+" mol/s");
            assertEquals(condenserPerFeed*feed,finals.get("condenser")[k],.02*condenserPerFeed*feed,label+": the condenser's water at "+feed+" mol/s");
        }
        closesWithDuties(r);
        assertTrue(world.held.isEmpty(),label+": no island held: "+world.held);
    }
    /** The temperature, K, at which {@code z} has enthalpy {@code h} J/mol at {@code p} Pa on {@code model}: Newton on the flash. */
    private static double feedTemperatureOf(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model,double[] z,double h,double p) {
        double t=300,n=sum(z);
        for(int k=0;k<40;k++){double f=model.flashTP(t,p,z.clone(),()->{}).enthalpy()/n-h;if(Math.abs(f)<1e-6)break;
            double cp=model.flashTP(t+.5,p,z.clone(),()->{}).enthalpy()/n-model.flashTP(t-.5,p,z.clone(),()->{}).enthalpy()/n;t-=f/cp;}
        return t;
    }
    /**
     * W4: a unit saved before its utility sides (none named) keeps its reboiler's duty free until its next Start, as before
     * W4: the line's side, whose partner the column holds, moves no heat and is owed nothing, the duty is booked in the
     * totals alone and the column runs at its set feed.
     */
    @Test void aUnitSavedWithoutUtilitiesRunsAsBefore() {
        utility=Utility.REBOILER;utilitySaved=false;
        var old=rig(0);old.world().runTo(3000);
        var heat=utilityHeat(old);
        assertEquals(0,heat[0],0.,"the side moves no heat");assertEquals(0,heat[1],0.,"nothing is owed to it");
        var u=old.world().ledger.column(old.unit());
        assertTrue(u.utilities().none());
        assertTrue(u.totals().reboiler()>0,"the reboiler's duty is booked, free");
        closesWithDuties(old);
        String status=old.ops().status(old.unit());
        assertTrue(status.startsWith("RUNNING")||status.startsWith("LIMITED: outlet"),status);
        assertNull(Condition.find(old.ops().conditions(old.unit()),Condition.HEATING_SHORT),"a free duty limits nothing");
    }
    // ---------------- WP8 of batch 2026-11-16-fouling-corrosion: a column that carries solids fouls and wears ----------------

    /**
     * WP8 (plan section 13.1): a column fed about 1 wt% of inert solids fouls its trays toward {@code f∞ = φ/0.02} and loses
     * wall at the solids' rate; on a table at 95 % of flood its feed limit falls with the trays' capacity, FLOODING binding.
     * The fouling time is set to 180 process seconds (the default is 10 process hours), so the run's 1,800 s reach the
     * asymptote; a cycle is 20 process seconds, and the solids that waited in the inlet before the first table move with its
     * first cycle: at a time near one cycle their slug would latch the trays above the asymptote, since fouling never falls.
     */
    @Test void aColumnFedSolidsFoulsItsTraysAndItsFeedLimitFalls() {
        feedSolids=new SlurryFeed(4e-3,List.of(new SlurryFeed.Grade("icheme:demo_particle",com.wormzjl.icheme.science.fluid.state.ParticleSize.micrometres("10"),1)));productPort=Port.BOTTOMS;lineBore=productBore=.005;
        var r=rig(0);var world=r.world();var ops=r.ops();long unit=r.unit();
        ops.wear(()->new Integrity.Settings(true,20,true,true,true,.05),list->null);
        var run=ops.run(unit);ops.table(unit,run.table.withFlood(new SplitTable.Flood(.95/feedRate,12,false,1000,3000)),run.enthalpy);
        world.runTo(9000);
        var u=world.ledger.column(unit);double share=ops.run(unit).share;
        assertTrue(share>.003&&share<.03,"about 1 wt% of solids: "+share);
        double target=com.wormzjl.icheme.science.integrity.ColumnWear.asymptote(share);
        assertEquals(target,u.trayFouling(),.1*target,"the trays at their asymptote");
        double capacity=com.wormzjl.icheme.science.integrity.ColumnWear.capacity(u.trayFouling());
        var last=ops.last(unit);
        assertEquals(Condition.FLOODING,last.binding().condition(),ops.status(unit));
        assertEquals(capacity/.95,last.alpha(),.02,"the feed limited to the fouled trays' capacity");
        assertTrue(u.wallLoss()>0,"the solids wear the wall");
        assertEquals(com.wormzjl.icheme.science.integrity.ColumnWear.solids(u.material(),share),ops.run(unit).wallRate,1e-12,"no corrosion part: only the solids'");
        if(com.wormzjl.icheme.science.integrity.ColumnWear.fouled(u.trayFouling()))assertNotNull(Condition.find(ops.conditions(unit),Condition.TRAYS_FOULED));
        var view=ops.view(unit,world.ledger.onlineTick());
        assertEquals(u.trayFouling(),view.wear().fouling(),0);assertEquals(Metallurgy.CARBON_STEEL,view.wear().material());
        assertEquals(1,view.trays().flood(),1e-12,"the published load reaches the effective fouled capacity");
        assertEquals(ops.drop(unit),view.trays().drop(),1e-12,"the total drop uses the last cycle's feed");
        assertTrue(Double.isNaN(view.trays().designFlood()),"the running table provides no clean design result");
    }

    /**
     * WP7g follow-up: erosion is each cycle's own. A column that eroded while fed (the solids' rate at the bottom, no corrosion
     * part) and then takes no feed (its reflux pump without power) loses no wall: its rate is 0 and its loss stays.
     */
    @Test void aColumnThatErodedWhileFedLosesNoWallOnACycleWithoutFeed() {
        feedSolids=new SlurryFeed(4e-3,List.of(new SlurryFeed.Grade("icheme:demo_particle",com.wormzjl.icheme.science.fluid.state.ParticleSize.micrometres("10"),1)));productPort=Port.BOTTOMS;lineBore=productBore=.005;pumpMember=true;
        var r=rig(0);var world=r.world();var ops=r.ops();long unit=r.unit();
        ops.wear(()->new Integrity.Settings(true,20,true,true,true,.05),list->null);
        powered(r,3000,true);
        assertTrue(ops.last(unit).feedMoles()>0,ops.status(unit));
        assertTrue(ops.run(unit).wallRate>0,"fed: the solids erode the bottom");
        assertTrue(world.ledger.column(unit).wallLoss()>0,"fed: the wall is lost");
        powered(r,4500,false);
        assertEquals(0,ops.last(unit).feedMoles(),"no power: no feed taken");
        double before=world.ledger.column(unit).wallLoss();
        powered(r,6000,false);
        assertEquals(0,ops.last(unit).feedMoles(),"still no feed taken");
        assertEquals(0,ops.run(unit).wallRate,0,"no feed: no erosion");
        assertNull(ops.run(unit).wallMechanism);
        assertEquals(before,world.ledger.column(unit).wallLoss(),0,"no wall lost on cycles without feed");
    }

    /**
     * WP8: without solids the trays stay clean and only the corrosion part books, at the rate of the matrix on the bottoms
     * of the installed table (here a standard that reads the feed's gas as oxygen: an oxygen fire on carbon steel).
     */
    @Test void withoutSolidsTheTraysStayCleanAndOnlyTheBottomsCorrosionBooks() {
        productPort=Port.BOTTOMS;
        var r=rig(0);var world=r.world();var ops=r.ops();long unit=r.unit();var model=world.model;int m=model.componentCount();
        var n2=EventPathWorld.nitrogen().composition();int gas=0;for(int i=1;i<m;i++)if(n2[i]>n2[gas])gas=i;
        var formulas=new double[m][5];formulas[gas]=new double[]{0,0,0,2,0};
        var standards=com.wormzjl.icheme.science.integrity.CorrosionStandards.on(model.components(),model.molecularWeights(),formulas,new double[m],new double[m],new double[m],com.wormzjl.icheme.science.aqueous.WaterReader.of(com.wormzjl.icheme.science.aqueous.AqueousRecords.NONE,model.components()));
        ops.wear(()->Integrity.Settings.DEFAULT,standards);
        world.runTo(3000);
        var u=world.ledger.column(unit);var run=ops.run(unit);var t=run.table;int k=t.product(Port.BOTTOMS,0);
        var bottoms=t.split(t.reference().feedFractions())[k];var p=t.products().get(k);
        var water=new double[m];int w=model.components().indexOf(SplitTable.WATER);var oil=bottoms.clone();if(w>=0){water[w]=bottoms[w];oil[w]=0;}
        var expected=com.wormzjl.icheme.science.integrity.CorrosionLaw.inside(Metallurgy.CARBON_STEEL,standards.apply(model.components()).digest(bottoms,p.temperature(),p.pressure(),oil,water));
        assertEquals(com.wormzjl.icheme.science.integrity.Mechanism.OXYGEN_FIRE,expected.mechanism());
        assertEquals(0,u.trayFouling(),0,"no solids: clean trays");
        assertEquals(0,run.share,0);
        assertEquals(expected.rate(),run.wallRate,0,"the corrosion part alone");
        double perCycle=expected.rate()*5/(Integrity.Settings.DEFAULT.yearProcessHours()*3600);double cycles=u.wallLoss()/perCycle;
        assertTrue(cycles>=1,"the wall thins: "+u.wallLoss());
        assertEquals(Math.rint(cycles),cycles,1e-6,"booked a whole number of cycles");
        assertEquals(com.wormzjl.icheme.science.integrity.Mechanism.OXYGEN_FIRE,run.wallMechanism,"the bottom's (WP7g: the worst spot)");
    }

    /**
     * WP8: a wall that is through raises LEAKING (UPSET) and the cycle takes nothing; with corrosion and erosion both off
     * nothing fails from it. Repair and Clean are refused while the column runs and accepted once it has stopped; the
     * repaired column runs again.
     */
    @Test void aThroughWallTripsTheColumnUntilItIsRepairedStoppedAndCleanWaitsForTheStopToo() {
        var r=rig(0);var world=r.world();var ops=r.ops();long unit=r.unit();
        world.runTo(1500);
        var u=world.ledger.column(unit);world.ledger.column(u.withWear(.7,u.material().allowance()));
        world.runTo(1700);
        assertEquals(Condition.LEAKING,Condition.binding(ops.conditions(unit)).condition(),ops.status(unit));
        assertTrue(ops.status(unit).startsWith("UPSET: the wall is through"),ops.status(unit));
        assertTrue(EquipmentAlarm.column(ops.conditions(unit)).contains(EquipmentAlarm.UPSET));
        assertNotNull(Condition.find(ops.conditions(unit),Condition.TRAYS_FOULED));
        double taken=sum(world.ledger.column(unit).totals().taken().moles());
        world.runTo(3000);
        assertEquals(taken,sum(world.ledger.column(unit).totals().taken().moles()),0,"a leaking column takes nothing");
        // With corrosion and erosion both off nothing fails from a wall (as Integrity): the column takes its feed again.
        ops.wear(()->new Integrity.Settings(false,20,true,false,true,10),list->null);
        world.runTo(3500);
        assertNull(Condition.find(ops.conditions(unit),Condition.LEAKING),ops.status(unit));
        assertTrue(sum(world.ledger.column(unit).totals().taken().moles())>taken);
        ops.wear(()->Integrity.Settings.DEFAULT,list->null);
        world.runTo(3800);
        assertEquals(Condition.LEAKING,Condition.binding(ops.conditions(unit)).condition(),ops.status(unit));
        var answers=new ArrayList<Integrity.Outcome>();
        ops.queueRepair(unit,answers::add);ops.apply();
        assertEquals(List.of(Integrity.Outcome.NOT_IDLE),answers,"refused while it runs");
        var table=ops.run(unit).table;var enthalpy=ops.run(unit).enthalpy;
        ops.stop(unit,false,edits->world.registry.submit(edits,world.ledger.nextIdentity(),null));
        world.runTo(4200);
        assertFalse(world.ledger.column(unit).running(),ops.status(unit));
        answers.clear();
        ops.queueRepair(unit,answers::add);ops.queueRepair(unit,answers::add);double fouled=world.ledger.column(unit).trayFouling();
        assertEquals(List.of(),answers,"answered at the engine's drain");
        ops.apply();
        assertEquals(List.of(Integrity.Outcome.REPAIRED,Integrity.Outcome.NOTHING_TO_REPAIR),answers);
        u=world.ledger.column(unit);
        assertEquals(0,u.wallLoss(),0);assertEquals(fouled,u.trayFouling(),0,"a repair leaves the trays' deposit");assertFalse(u.running());
        answers.clear();ops.queueRepair(Long.MAX_VALUE,answers::add);ops.apply();
        assertEquals(List.of(Integrity.Outcome.NOTHING_TO_REPAIR),answers,"no such unit");
        // A Start again: its ports in their places, its table installed; the repaired column takes its feed.
        long feed=world.ledger.nextIdentity(),product=feed+1;var fs=u.station(Port.FEED,0);var ps=u.station(Port.DISTILLATE,0);
        var g=new PipeResistanceGeometry(world.registry.registrations().get(fs.valve()).device().geometry());var n2=EventPathWorld.nitrogen().composition();
        world.ledger.column(u.withStations(true,List.of(fs.withDevice(feed),ps.withDevice(product))));
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(feed,new WorldTopologyLedger.Registration(port(feed,3,Kind.VOID,Direction.WEST,g),new FluidDeviceSpec(1,330,150000,n2),0)),
                new WorldTopologyLedger.Edit(product,new WorldTopologyLedger.Registration(port(product,10,Kind.GENERATOR,Direction.EAST,g),new FluidDeviceSpec(1,330,250000,n2),0))),product+1,null);
        ops.refresh();ops.table(unit,table,enthalpy);
        taken=sum(world.ledger.column(unit).totals().taken().moles());
        world.runTo(6000);
        assertNull(Condition.find(ops.conditions(unit),Condition.LEAKING),ops.status(unit));
        assertTrue(sum(world.ledger.column(unit).totals().taken().moles())>taken,"the repaired column runs again: "+ops.status(unit));
    }
}
