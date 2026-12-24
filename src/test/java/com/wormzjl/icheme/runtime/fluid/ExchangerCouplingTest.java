package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.equipment.EquipmentShape.ExchangerBypass;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;

/**
 * W3's gates (batch 2026-10-27-heat-exchanger-design, plan sections 5.2 and 10): an exchanger's two sides in their own
 * islands, coupled through the relay on the coordinator's clock behind the coupling fence (owner Q16, form C).
 */
class ExchangerCouplingTest {
    /** The network model at the time factor of a world built with no model ({@link EventPathWorld#time}: 1 here, a tool's factor sweep sets it). */
    private final FluidThermodynamics model=EventPathWorld.timed(FluidTestSupport.networkModel());
    private static final PipeResistance.Geometry STUB=new PipeResistance.Geometry(1,.05,.000045,0);
    /** A 0.5 m shell over 3 m tubes: 56 m² of tube, UA about 56 kW/K with liquid on both sides. */
    private static final double SHELL=.5,TUBES=3,AREA=com.wormzjl.icheme.science.equipment.design.UnitRatings.tubeSurface(SHELL,TUBES);
    private static final long HOT=10,COLD=11;
    private static PhysicalFluidTopology.Position at(int x,int y,int z){return new PhysicalFluidTopology.Position("minecraft:overworld",x,y,z);}
    private static PhysicalFluidTopology.Device plain(long id,int x,int y,int z,Kind kind){return PhysicalFluidTopology.Device.builder(id,at(x,y,z),kind,EAST,STUB,new FlowControl.Passive()).build();}
    private static PhysicalFluidTopology.Port port(PhysicalFluidTopology.Position cell,PhysicalFluidTopology.Direction face,PhysicalFluidTopology.ConnectionRole role){return new PhysicalFluidTopology.Port(cell,face,PassiveNetwork.PhasePort.BULK,role);}
    private static PhysicalFluidTopology.Device side(long id,PhysicalFluidTopology.Position in,PhysicalFluidTopology.Position out,PipeResistance.Geometry passage,HeatUnit heat) {
        var ports=List.of(port(in,WEST,PhysicalFluidTopology.ConnectionRole.INLET),port(out,EAST,PhysicalFluidTopology.ConnectionRole.OUTLET));
        return PhysicalFluidTopology.Device.builder(id,in,Kind.HEAT_SIDE,NORTH,passage,new FlowControl.Passive()).ports(ports).heat(heat).build();
    }
    private FluidThermodynamics.State water(double temperature,double pressure) {
        double[] n=new double[model.componentCount()];n[n.length-1]=1;
        n[n.length-1]/=model.flashTP(temperature,pressure,n,()->{}).volume();
        return model.flashTP(temperature,pressure,n,()->{});
    }
    private PassiveNetwork.Reservoir source(long id,FluidThermodynamics.State state){return new PassiveNetwork.Reservoir(id,0,state,PassiveNetwork.NodeKind.GENERATOR);}
    private PassiveNetwork.Reservoir sink(long id,double pressure){return new PassiveNetwork.Reservoir(id,0,water(300,pressure),PassiveNetwork.NodeKind.VOID);}

    /** A line from generator {@code from} through side {@code id} into void {@code to}, along row {@code z}. */
    private static List<PhysicalFluidTopology.Device> line(long from,long id,long to,int z,PipeResistance.Geometry passage,HeatUnit heat) {
        return List.of(plain(from,0,0,z,Kind.GENERATOR),plain(100+id,1,0,z,Kind.PIPE),side(id,at(2,0,z),at(4,0,z),passage,heat),plain(200+id,5,0,z,Kind.PIPE),plain(to,6,0,z,Kind.VOID));
    }
    /** The exchanger's tube side (hot) and shell side (cold), each in its own line: two islands. */
    private List<PhysicalFluidTopology.Device> exchanger(){return exchanger(HeatUnit.Control.OFF);}
    /** The same with the cold side under {@code cold} (W4). */
    private List<PhysicalFluidTopology.Device> exchanger(HeatUnit.Control cold) {
        return exchanger(cold,com.wormzjl.icheme.science.equipment.ExchangerType.STANDARD);
    }
    private List<PhysicalFluidTopology.Device> exchanger(HeatUnit.Control cold,com.wormzjl.icheme.science.equipment.ExchangerType type) {
        var devices=new ArrayList<PhysicalFluidTopology.Device>();
        devices.addAll(line(1,HOT,2,0,type.tubePassage(SHELL,TUBES),new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.TUBE,AREA,COLD).withExchangerType(type)));
        devices.addAll(line(3,COLD,4,5,type.shellPassage(SHELL,TUBES),new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.SHELL,AREA,HOT).withControl(cold).withExchangerType(type)));
        return devices;
    }

    /**
     * A coordinator on its own epoch whose worker solves each admitted slice at once, as {@link CertifyingRig} does; an
     * island in {@code failing} has its completions fail (held) while the predicate holds. Every committed or replayed
     * span's heat at each side is summed for the energy check. A job may take {@link #lag} online ticks more, and more again
     * on an island in {@link #lags} (a slower machine, codebase review R-ST4); none by default.
     */
    private final class Rig {
        final long[] epoch={0};final Map<Long,IslandCoordinator.Attempt> attempts=new LinkedHashMap<>();
        final Map<Long,ProcessSolveJobs.FluidIslandCommand> commands=new HashMap<>();
        final Map<Long,Long> committed=new HashMap<>();final Map<Long,Double> heat=new HashMap<>();
        final IslandCoordinator coordinator;long requests,hotIsland,coldIsland;
        java.util.function.LongPredicate failing=id->false;
        final CertificatePolicy policy;
        /** The epoch tick each job was admitted at, and the online ticks every job and each island's jobs take more. */
        final Map<Long,Long> submitted=new HashMap<>();int lag;final Map<Long,Integer> lags=new HashMap<>();
        /** Each island's replayed spans, [from, to], in the order the replay listener heard them. */
        final Map<Long,List<List<Long>>> replays=new TreeMap<>();
        Rig(CertificatePolicy policy) {
            this.policy=policy;
            coordinator=new IslandCoordinator(new IslandCoordinator.Dispatcher() {
                public int availableWorkers(){return 64-attempts.size();}
                public long nextRequestId(){return ++requests;}
                public boolean submit(IslandCoordinator.Attempt attempt,ProcessSolveJobs.FluidIslandCommand command){attempts.put(attempt.slice().requestId(),attempt);commands.put(attempt.slice().requestId(),command);submitted.put(attempt.slice().requestId(),epoch[0]);return true;}
                public void cancel(long request){throw new AssertionError("no deadlines here");}
            },this::book,()->0L,new IslandCoordinator.Settings(30_000_000_000L,20_000_000_000L,64,false,100,policy).withTime(model.time()),()->epoch[0]);
            coordinator.onReplayed(changed->{replayed(changed);book(changed);});
        }
        /** Records each replayed span (before {@link #book} moves the committed ticks). */
        void replayed(List<IslandCoordinator.Snapshot> changed) {
            for(var s:changed){long to=s.clock().committedTick(),from=committed.getOrDefault(s.id(),to);replays.computeIfAbsent(s.id(),id->new ArrayList<>()).add(List.of(from,to));}
        }
        /** Each island's heat at its sides over the spans its clock advanced, J (a held publication advances nothing). */
        void book(List<IslandCoordinator.Snapshot> changed) {
            for(var s:changed) {
                long to=s.clock().committedTick(),from=committed.getOrDefault(s.id(),to);committed.put(s.id(),to);
                if(to==from||s.lastResult().isEmpty())continue;
                var result=s.lastResult().orElseThrow();double scale=result.advancedSeconds()>0?model.time().seconds(to-from)/result.advancedSeconds():0;
                for(var b:result.boundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.HEAT)heat.merge(b.nodeId(),b.totalEnergyJoule()*(Math.abs(scale-1)<1e-12?1:scale),Double::sum);
            }
        }
        /** A save and load: a new coordinator at this one's epoch, its islands decoded from this one's checkpoint image and
         * the heat in transit as the facts carry it (the transit as booked). */
        Rig reloaded(){return reloaded(false);}
        /** {@code reversed}: the islands registered in the reverse of the image's order (code base review R23). */
        Rig reloaded(boolean reversed) {
            var saved=coordinator.snapshots();
            var image=FluidCheckpointCodec.encode(new FluidCheckpointCodec.Checkpoint(saved.stream().map(x->new FluidCheckpointCodec.IslandEntry("minecraft:overworld",model.domain().packageId(),x)).toList()),key->key.on(model));
            var copy=new Rig(policy);copy.epoch[0]=epoch[0];copy.hotIsland=hotIsland;copy.coldIsland=coldIsland;copy.heat.putAll(heat);
            var entries=new ArrayList<>(FluidCheckpointCodec.decode(image,key->key.on(model)).islands());if(reversed)Collections.reverse(entries);
            for(var entry:entries){copy.coordinator.register(entry.snapshot(),model);copy.committed.put(entry.snapshot().id(),entry.snapshot().clock().committedTick());}
            copy.coordinator.transit(PhysicalFluidTopology.sideIdentity(Math.min(HOT,COLD)),booked());
            return copy;
        }
        void register(long id,PassiveNetwork graph,int cadence) {
            coordinator.register(new IslandCoordinator.Snapshot(id,0,graph,new IslandClock.Snapshot(epoch[0],epoch[0],0,cadence),Optional.empty(),"READY"),model);
            committed.put(id,epoch[0]);
        }
        /** Completes every job whose lag has passed, pumping after each pass, until none is left that may complete. */
        void drain() {
            for(boolean completed=true;completed;) {
                completed=false;
                for(long request:List.copyOf(attempts.keySet())) {
                    var attempt=attempts.get(request);
                    if(epoch[0]-submitted.getOrDefault(request,epoch[0])<lag+lags.getOrDefault(attempt.islandId(),0))continue;
                    attempts.remove(request);var command=commands.remove(request);submitted.remove(request);completed=true;
                    if(failing.test(attempt.islandId()))coordinator.completed(attempt,Optional.empty());
                    else coordinator.completed(attempt,Optional.of((ProcessSolveJobs.FluidIslandSolveResult)command.solve(FluidTestSupport.NEVER)));
                }
                if(completed)coordinator.pump();
            }
        }
        void run(double seconds){ticks(Math.round(seconds*20));}
        void ticks(long ticks){for(long i=0;i<ticks;i++){epoch[0]++;coordinator.tick();drain();}}
        double seconds(){return epoch[0]/20.0;}
        /** An inlet step (W4): island {@code id} replaced at its committed tick, through a topology event, by its own graph
         * with generator {@code node} delivering {@code state}. */
        void step(long id,long node,FluidThermodynamics.State state) {
            var island=coordinator.snapshot(id);var event=UUID.randomUUID();long tick=island.clock().committedTick();
            coordinator.fence(event,tick,Set.of(id));
            var nodes=new ArrayList<>(island.graph().reservoirs());
            for(int i=0;i<nodes.size();i++)if(nodes.get(i).id()==node)nodes.set(i,new PassiveNetwork.Reservoir(node,nodes.get(i).elevation(),state,PassiveNetwork.NodeKind.GENERATOR));
            var graph=new PassiveNetwork(nodes,island.graph().pipes(),island.graph().scheduledTransfers());
            coordinator.topology(Set.of(event),Set.of(id),List.of(new IslandCoordinator.Replacement(id,graph)),model,tick,island.clock().onlineTick(),Map.of(),Set.of(),Map.of(),()->{});
        }
        IslandCoordinator.Snapshot island(long id){return coordinator.observe(id);}
        /** The heat in transit as of the side further behind (what the give-backs return). */
        double transit(){return coordinator.settledTransit(PhysicalFluidTopology.sideIdentity(Math.min(HOT,COLD)));}
        /** The transit as booked: it also holds the heat the side ahead booked past the other's committed tick. */
        double booked(){return coordinator.transits().getOrDefault(PhysicalFluidTopology.sideIdentity(Math.min(HOT,COLD)),0.);}
    }
    private static PassiveNetwork.Pipe pipe(PassiveNetwork graph,long side){return graph.pipes().stream().filter(p->p.id()==PhysicalFluidTopology.sideIdentity(side)).findFirst().orElseThrow();}
    private static long islandOf(PhysicalFluidTopology.Compiled compiled,long side) {
        for(int i=0;i<compiled.islands().size();i++){var graph=compiled.islands().get(i).graph();if(graph.pipes().stream().anyMatch(p->p.id()==PhysicalFluidTopology.sideIdentity(side)))return i+1;}
        throw new AssertionError("side "+side+" in no island");
    }
    /** A side as it stands in its island now: inlet and outlet node states, its last step's flow (kg/s) and its law. */
    private record Seen(FluidThermodynamics.State in,FluidThermodynamics.State out,double flow,HeatSide law) {}
    private static Seen seen(IslandCoordinator.Snapshot island,long side) {
        var graph=island.graph();var p=pipe(graph,side);int index=graph.pipes().indexOf(p);
        return new Seen(graph.reservoirs().get(p.first()).state(),graph.reservoirs().get(p.second()).state(),island.lastResult().orElseThrow().endpointFlows()[index],(HeatSide)p.heat());
    }
    /** The 8-cell countercurrent steady state of the two sides as they stand (plan section 5.1): each outlet's temperature, K. */
    private double[] steady(Seen hot,Seen cold) {
        double low=Math.min(hot.in.temperature(),cold.in.temperature())-10,high=Math.max(hot.in.temperature(),cold.in.temperature())+10;
        var a=new ExchangerRelay.Stream(curve(hot.in,low,high),hot.in.enthalpy()/hot.in.mass(),hot.flow,hot.law,true);
        var b=new ExchangerRelay.Stream(curve(cold.in,low,high),cold.in.enthalpy()/cold.in.mass(),cold.flow,cold.law,false);
        var wall=ExchangerRelay.wall(a,b,null);assertTrue(wall.converged(),"the steady wall converges");
        double[] reversed=wall.temperatures().clone();for(int k=0;k<reversed.length/2;k++){double t=reversed[k];reversed[k]=reversed[reversed.length-1-k];reversed[reversed.length-1-k]=t;}
        var bAsOwn=new ExchangerRelay.Stream(b.curve(),b.inlet(),b.massFlow(),b.law(),true);
        return new double[]{a.curve().temperatureAt(ExchangerRelay.outlet(a,wall.temperatures())),b.curve().temperatureAt(ExchangerRelay.outlet(bAsOwn,reversed))};
    }
    /** The side's duty as it stands, W. */
    private static double duty(Seen s){return Math.abs(s.flow*(s.out.enthalpy()/s.out.mass()-s.in.enthalpy()/s.in.mass()));}
    /** Decision D4's bound: a settled transit below a thousandth of a 5 s slice's heat wakes nothing. */
    private static void assertSettled(Rig rig,Seen side,String label){assertEquals(0,rig.transit(),1e-3*duty(side)*5,label+": the heat in transit returns to 0");}
    private HeatCurve curve(FluidThermodynamics.State s,double low,double high){return HeatCurve.sample(model,PhaseLayout.totalAmounts(s),s.pressure(),low,high,HeatCurve.Films.DEFAULT,model.defaultParticles(),()->{});}

    /** Hot water at 90 °C from 2 bar and cold water at 20 °C from 1.5 bar, each through its side into a 1 atm void. */
    private Rig waterPair(int hotCadence,int coldCadence,CertificatePolicy policy){return waterPair(hotCadence,coldCadence,policy,HeatUnit.Control.OFF);}
    private Rig waterPair(int hotCadence,int coldCadence,CertificatePolicy policy,HeatUnit.Control cold) {
        return waterPair(hotCadence,coldCadence,policy,cold,com.wormzjl.icheme.science.equipment.ExchangerType.STANDARD);
    }
    private Rig waterPair(int hotCadence,int coldCadence,CertificatePolicy policy,HeatUnit.Control cold,com.wormzjl.icheme.science.equipment.ExchangerType type) {
        var compiled=PhysicalFluidTopology.compile(exchanger(cold,type),Map.of(1L,source(1,water(363.15,200_000)),2L,sink(2,101_325),3L,source(3,water(293.15,150_000)),4L,sink(4,101_325)));
        assertEquals(2,compiled.islands().size(),"each side in its own island");
        var rig=new Rig(policy);rig.hotIsland=islandOf(compiled,HOT);rig.coldIsland=islandOf(compiled,COLD);
        rig.register(rig.hotIsland,compiled.islands().get((int)rig.hotIsland-1).graph(),hotCadence);
        rig.register(rig.coldIsland,compiled.islands().get((int)rig.coldIsland-1).graph(),coldCadence);
        return rig;
    }

    @Test void crossflowKeepsItsRoutingAndLedgerAcrossAStoppedPartner() {
        var rig=waterPair(100,400,CertificatePolicy.disabled(),HeatUnit.Control.OFF,
                com.wormzjl.icheme.science.equipment.ExchangerType.CROSSFLOW);
        rig.run(300);
        var hot=seen(rig.island(rig.hotIsland),HOT);var cold=seen(rig.island(rig.coldIsland),COLD);
        assertEquals(HeatRouting.TWO_PASS_TUBES,hot.law.routing());
        assertEquals(HeatRouting.MIXED_CROSSFLOW,cold.law.routing());
        assertEquals(64,cold.law.cells());
        double runningOutlet=cold.out.temperature();
        assertEquals(0,cold.law.bypass());
        assertLedger(rig,0,"crossflow operating");
        rig.failing=id->id==rig.coldIsland;rig.run(40);
        assertLedger(rig,0,"crossflow partner held");
        rig.failing=id->false;rig.run(300);
        assertEquals(runningOutlet,seen(rig.island(rig.coldIsland),COLD).out.temperature(),.15);
        assertLedger(rig,0,"crossflow resumed");
    }

    @Test void crossflowCheckpointRetainsTheGridAndContinuesTheSameHeatTransfer() {
        var rig=waterPair(100,400,CertificatePolicy.disabled(),HeatUnit.Control.OFF,com.wormzjl.icheme.science.equipment.ExchangerType.CROSSFLOW);
        rig.run(90);var loaded=rig.reloaded();
        assertEquals(HeatRouting.TWO_PASS_TUBES,seen(loaded.island(loaded.hotIsland),HOT).law.routing());
        assertEquals(HeatRouting.MIXED_CROSSFLOW,seen(loaded.island(loaded.coldIsland),COLD).law.routing());
        assertEquals(64,seen(loaded.island(loaded.hotIsland),HOT).law.cells());
        for(int i=0;i<10;i++) {
            rig.run(2);loaded.run(2);
            assertEquals(seen(rig.island(rig.hotIsland),HOT).out.temperature(),seen(loaded.island(loaded.hotIsland),HOT).out.temperature(),.01);
        }
        assertLedger(loaded,0,"crossflow checkpoint");
    }
    private void assertSteady(Rig rig,double tolerance,String label){assertSteady(rig,HOT,COLD,tolerance,label);}
    private void assertSteady(Rig rig,long hotSide,long coldSide,double tolerance,String label) {
        var hot=seen(rig.island(rig.hotIsland),hotSide);var cold=seen(rig.island(rig.coldIsland),coldSide);
        double[] expected=steady(hot,cold);
        System.out.printf(Locale.ROOT,"%s: hot %.3f kg/s %.3f -> %.3f K (steady %.3f), cold %.3f kg/s %.3f -> %.3f K (steady %.3f), transit %.3g J%n",label,
                hot.flow,hot.in.temperature(),hot.out.temperature(),expected[0],cold.flow,cold.in.temperature(),cold.out.temperature(),expected[1],rig.transit());
        assertEquals(expected[0],hot.out.temperature(),tolerance,label+": the hot outlet at the countercurrent steady state");
        assertEquals(expected[1],cold.out.temperature(),tolerance,label+": the cold outlet at the countercurrent steady state");
    }
    /** Energy (plan section 5.2): every joule a side booked is in the other side's stream or in transit. */
    private static void assertLedger(Rig rig,double start,String label){assertLedger(rig,HOT,COLD,start,label);}
    private static void assertLedger(Rig rig,long hotSide,long coldSide,double start,String label) {
        double hot=rig.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(hotSide),0.),cold=rig.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(coldSide),0.);
        assertTrue(hot<0&&cold>0,label+": the hot side gave heat, the cold side took it");
        assertEquals(0,hot+cold+rig.booked()-start,1e-9*Math.abs(hot),label+": the sides' heat and the transit balance");
    }

    // ---- the kettle (W7, plan section 8) ----

    private static final long KETTLE_TUBES=20,KETTLE_SHELL=21;
    /**
     * A kettle of bundle 0.5 m over 3 m tubes (the exchanger's 56 m² of tube): hot water at 150 °C from 6 bar through its
     * tubes into 5 bar, its shell (a lying drum of 0.8 m over 2.4 m, 1.34 m³) holding {@code fill} of its volume of water
     * just below 100 °C (none: an empty vessel), its vapour out to 1 atm through a 0.3 m line. The tubes and the shell are
     * two islands; the tubes under {@code control}.
     */
    private Rig kettle(double fill,HeatUnit.Control control) {
        var geometry=HeatSides.kettleShell(SHELL,TUBES);double capacity=geometry.capacity();
        var devices=new ArrayList<PhysicalFluidTopology.Device>(line(1,KETTLE_TUBES,2,0,HeatSides.tubePassage(SHELL,TUBES),
                new HeatUnit(HeatSides.Unit.KETTLE,HeatSides.Side.TUBE,AREA,KETTLE_SHELL).withControl(control)));
        var node=at(10,0,10);
        devices.add(PhysicalFluidTopology.Device.builder(KETTLE_SHELL,node,Kind.RESERVOIR,NORTH,STUB,new FlowControl.Passive())
                .ports(List.of(new PhysicalFluidTopology.Port(node,EAST,PassiveNetwork.PhasePort.VAPOR,PhysicalFluidTopology.ConnectionRole.VESSEL))).heat(new HeatUnit(HeatSides.Unit.KETTLE,HeatSides.Side.SHELL,AREA,KETTLE_TUBES)).build());
        devices.add(PhysicalFluidTopology.Device.builder(300,at(11,0,10),Kind.PIPE,EAST,new PipeResistance.Geometry(1,.3,.000045,0),new FlowControl.Passive()).build());
        devices.add(plain(4,12,0,10,Kind.VOID));
        PassiveNetwork.Reservoir pool;
        if(fill>0) {
            var liquid=water(372.15,150_000);double[] n=PhaseLayout.totalAmounts(liquid);for(int c=0;c<n.length;c++)n[c]*=fill*capacity;
            var inventory=new PassiveNetwork.Inventory(capacity,n,liquid.internalEnergy()*fill*capacity,com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY,geometry.height(),false,geometry);
            pool=new PassiveNetwork.Reservoir(KETTLE_SHELL,0,FluidTestSupport.inventoryState(model,liquid,inventory),PassiveNetwork.NodeKind.RESERVOIR,inventory);
        } else {
            var empty=PassiveNetwork.emptyVessel(KETTLE_SHELL,0,capacity,geometry.height(),false,model);
            pool=new PassiveNetwork.Reservoir(KETTLE_SHELL,0,empty.state(),empty.kind(),new PassiveNetwork.Inventory(capacity,empty.inventory().moles(),0,empty.inventory().solids(),geometry.height(),false,geometry));
        }
        var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,source(1,water(423.15,600_000)),2L,sink(2,500_000),KETTLE_SHELL,pool,4L,sink(4,101_325)));
        assertEquals(2,compiled.islands().size(),"the tubes and the shell in their own islands");
        var rig=new Rig(CertificatePolicy.disabled());rig.hotIsland=islandOf(compiled,KETTLE_TUBES);rig.coldIsland=3-rig.hotIsland;
        var shellGraph=compiled.islands().get((int)rig.coldIsland-1).graph();
        assertNotNull(shellGraph.reservoirs().stream().filter(r->r.id()==KETTLE_SHELL).findFirst().orElseThrow().inventory().pool(),"the shell carries its pool");
        rig.register(rig.hotIsland,compiled.islands().get((int)rig.hotIsland-1).graph(),100);
        rig.register(rig.coldIsland,shellGraph,100);
        return rig;
    }
    /** The kettle's shell as it stands: its contents, its vapour line's mean flow (kg/s) and its pool's heat (W) over the last interval. */
    private record Boiling(FluidThermodynamics.State contents,double vapour,double heat,Pool pool) {}
    private static Boiling boiling(IslandCoordinator.Snapshot island) {
        var graph=island.graph();var result=island.lastResult().orElseThrow();
        var node=graph.reservoirs().stream().filter(r->r.id()==KETTLE_SHELL).findFirst().orElseThrow();int index=graph.reservoirs().indexOf(node);
        double vapour=0;for(int e=0;e<graph.pipes().size();e++){var p=graph.pipes().get(e);if(p.first()==index)vapour+=result.averageMassFlows()[e];if(p.second()==index)vapour-=result.averageMassFlows()[e];}
        double joule=0;for(var b:result.boundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.HEAT&&b.nodeId()==PhysicalFluidTopology.sideIdentity(KETTLE_SHELL))joule+=b.totalEnergyJoule();
        return new Boiling(node.state(),vapour,joule/result.advancedSeconds(),node.inventory().pool());
    }
    /** Water's latent heat at {@code pressure} and its saturation temperature {@code temperature}, J/kg. */
    private double latent(double temperature,double pressure) {
        var vapour=water(temperature+.05,pressure);var liquid=water(temperature-.05,pressure);
        return vapour.enthalpy()/vapour.mass()-liquid.enthalpy()/liquid.mass();
    }
    /** The kettle's tubes' heat, its pool's and the heat in transit balance, J. */
    private static void assertKettleLedger(Rig rig,String label) {
        double tubes=rig.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(KETTLE_TUBES),0.),pool=rig.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(KETTLE_SHELL),0.);
        double transit=rig.coordinator.transits().getOrDefault(PhysicalFluidTopology.sideIdentity(Math.min(KETTLE_TUBES,KETTLE_SHELL)),0.);
        assertTrue(tubes<0&&pool>0,label+": the tubes gave heat, the pool took it");
        assertEquals(0,tubes+pool+transit,1e-9*Math.abs(tubes),label+": the tubes' heat, the pool's and the transit balance");
    }
    /**
     * W7's gate (plan section 10): the tube bundle boils the pool at its boiling point, and the boil-up is the duty over the
     * latent heat at the pool's pressure. The pool sits at water's saturation temperature at its pressure, the vapour leaves
     * at Q / λ, the tubes' duty is the pool's, and energy is exact across the two islands.
     */
    @Test void aKettlesBoilUpIsItsDutyOverTheLatentHeat() {
        var rig=kettle(.9,HeatUnit.Control.OFF);
        rig.run(60);
        var shell=boiling(rig.island(rig.coldIsland));var tubes=seen(rig.island(rig.hotIsland),KETTLE_TUBES);
        double lambda=latent(shell.contents.temperature(),shell.contents.pressure()),expected=shell.heat/lambda;
        System.out.printf(Locale.ROOT,"kettle: pool %.2f K at %.0f Pa, tubes %.2f kg/s %.2f -> %.2f K (%.1f kW), pool %.1f kW, boil-up %.4f kg/s, Q/lambda %.4f kg/s (lambda %.0f kJ/kg)%n",
                shell.contents.temperature(),shell.contents.pressure(),tubes.flow,tubes.in.temperature(),tubes.out.temperature(),duty(tubes)/1e3,shell.heat/1e3,shell.vapour,expected,lambda/1e3);
        assertTrue(shell.heat>1e5,"the bundle heats the pool: "+shell.heat+" W");
        assertEquals(expected,shell.vapour,.02*expected,"the boil-up is the duty over the latent heat");
        assertEquals(duty(tubes),shell.heat,.02*shell.heat,"the tubes' duty is the pool's");
        var saturated=water(shell.contents.temperature()+.2,shell.contents.pressure());var subcooled=water(shell.contents.temperature()-.2,shell.contents.pressure());
        assertTrue(FluidThermodynamics.holdsVapor(saturated)&&!FluidThermodynamics.holdsLiquid(saturated)&&FluidThermodynamics.holdsLiquid(subcooled)&&!FluidThermodynamics.holdsVapor(subcooled),
                "the pool boils at its saturation temperature");
        assertKettleLedger(rig,"boiling");
    }
    /**
     * The kettle's tubes on an outlet temperature (plan section 6), held by their bypass (the heating medium that leaves without
     * crossing the bundle): the mixed outlet at 120 °C, the pool takes the tubes' duty and the boil-up follows it. An empty shell
     * takes no heat: the tubes pass their water through unchanged.
     */
    @Test void aKettlesOutletIsHeldByItsTubesBypassAndAnEmptyShellTakesNone() {
        var rig=kettle(.9,new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE,393.15,0,0));
        rig.run(60);
        var shell=boiling(rig.island(rig.coldIsland));var tubes=seen(rig.island(rig.hotIsland),KETTLE_TUBES);
        double lambda=latent(shell.contents.temperature(),shell.contents.pressure());
        double q=duty(tubes);
        System.out.printf(Locale.ROOT,"kettle at a 120 C outlet: bypass %.3f, outlet %.2f K, tubes %.1f kW, pool %.1f kW, boil-up %.4f kg/s (Q/lambda %.4f)%n",tubes.law.bypass(),tubes.out.temperature(),q/1e3,shell.heat/1e3,shell.vapour,q/lambda);
        assertTrue(tubes.law.bypass()>0&&tubes.law.bypass()<1,"the bypass holds the outlet: "+tubes.law.bypass());
        assertEquals(393.15,tubes.out.temperature(),.1,"the tubes' mixed outlet at 120 C");
        assertEquals(q,shell.heat,.02*q,"the pool takes the tubes' duty");
        assertEquals(q/lambda,shell.vapour,.02*q/lambda,"the boil-up follows the duty");
        assertKettleLedger(rig,"at a 120 C outlet");
        var dry=kettle(0,HeatUnit.Control.OFF);
        dry.run(20);
        var still=seen(dry.island(dry.hotIsland),KETTLE_TUBES);
        assertEquals(still.in.temperature(),still.out.temperature(),.01,"an empty shell takes no heat");
        assertEquals(0,dry.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(KETTLE_SHELL),0.),"the empty pool books nothing");
    }

    @Test void twoIslandsReachTheCountercurrentSteadyStateAtEqualAndUnequalCadences() {
        for(int[] cadences:new int[][]{{100,100},{20,400},{400,20}}) {
            var rig=waterPair(cadences[0],cadences[1],CertificatePolicy.disabled());String label="cadences "+cadences[0]+"/"+cadences[1]+" ticks";
            rig.run(600);
            assertSteady(rig,.05,label);
            assertSettled(rig,seen(rig.island(rig.hotIsland),HOT),label);
            assertLedger(rig,0,label);
        }
    }
    /**
     * A held side counts as stopped (plan section 5.2): its partner moves no heat while it is held, and the held side sits
     * that span out when it catches up; both settle back to the steady state, energy exact.
     */
    @Test void aHeldSideStopsTheExchangerAndItsPartnerSitsTheHoldOut() {
        var rig=waterPair(100,100,CertificatePolicy.disabled());
        rig.run(300);
        rig.failing=id->id==rig.coldIsland;rig.run(60);
        assertTrue(rig.island(rig.coldIsland).clock().committedTick()<rig.epoch[0]-200,"the cold side is held behind");
        var during=seen(rig.island(rig.hotIsland),HOT);
        System.out.printf(Locale.ROOT,"held: hot %.3f -> %.3f K, cold committed %.1f s of %.1f s%n",during.in.temperature(),during.out.temperature(),rig.island(rig.coldIsland).clock().committedTick()/20.0,rig.seconds());
        assertEquals(during.in.temperature(),during.out.temperature(),.5,"the hot side moves no heat while its partner is held");
        rig.failing=id->false;rig.run(600);
        assertSteady(rig,.05,"after a 60 s hold");assertSettled(rig,seen(rig.island(rig.hotIsland),HOT),"after a 60 s hold");assertLedger(rig,0,"after a 60 s hold");
    }
    /**
     * A feed/effluent exchanger (plan section 5.2): the feed at 20 C passes the tube side, a radiant coil fires it to 90 C,
     * and the effluent passes the shell side back against the feed, all in one island. The loop closes across slices.
     */
    @Test void aFeedEffluentLoopInOneIslandSettles() {
        var devices=new ArrayList<PhysicalFluidTopology.Device>(List.of(plain(1,0,0,0,Kind.GENERATOR),plain(110,1,0,0,Kind.PIPE),
                side(COLD,at(2,0,0),at(4,0,0),HeatSides.tubePassage(SHELL,TUBES),new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.TUBE,AREA,HOT)),plain(210,5,0,0,Kind.PIPE),
                side(12,at(6,0,0),at(8,0,0),HeatSides.heaterPassage(10,1),new HeatUnit(HeatSides.Unit.FIRED_HEATER,HeatSides.Side.RADIANT,200,0).withControl(new HeatUnit.Control(HeatUnit.Mode.FIRING,363.15,0,1))),
                plain(212,9,0,0,Kind.PIPE),side(HOT,at(10,0,0),at(12,0,0),HeatSides.shellPassage(SHELL,TUBES),new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.SHELL,AREA,COLD)),
                plain(211,13,0,0,Kind.PIPE),plain(2,14,0,0,Kind.VOID)));
        var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,source(1,water(293.15,300_000)),2L,sink(2,101_325)));
        assertEquals(1,compiled.islands().size(),"the loop is one island");
        var rig=new Rig(CertificatePolicy.disabled());rig.hotIsland=1;rig.coldIsland=1;rig.register(1,compiled.islands().getFirst().graph(),100);
        rig.run(600);
        assertSteady(rig,.05,"feed/effluent");
        var hot=seen(rig.island(1),HOT);
        assertEquals(363.15,hot.in.temperature(),.05,"the effluent arrives at the coil's set point");
        assertSettled(rig,hot,"feed/effluent");
        assertLedger(rig,0,"feed/effluent");
    }
    /** A gas of {@code water} mole fraction steam, the rest methane, at {@code temperature} K and {@code pressure} Pa, 1 m3. */
    private FluidThermodynamics.State mixture(double temperature,double pressure,double water) {
        double[] n=new double[model.componentCount()];int methane=model.components().indexOf("Methane");
        assertTrue(methane>=0,"the network basis has methane: "+model.components());
        n[methane]=1-water;n[n.length-1]=water;
        double volume=model.flashTP(temperature,pressure,n,()->{}).volume();for(int c=0;c<n.length;c++)n[c]/=volume;
        return model.flashTP(temperature,pressure,n,()->{});
    }
    /**
     * A condensing mixture against water at 20 s slices (plan sections 5.2 and 13): 70 % steam in methane at 3 bar and
     * 140 C, its dew point near 122 C, cooled by water at 20 C. The quasi-steady wall on the two phase-change curves
     * converges, and the islands settle on it.
     */
    @Test void aCondensingMixtureCoolsAgainstWaterAtTwentySecondSlices() {
        var compiled=PhysicalFluidTopology.compile(exchanger(),Map.of(1L,source(1,mixture(413.15,300_000,.7)),2L,sink(2,101_325),3L,source(3,water(293.15,150_000)),4L,sink(4,101_325)));
        var rig=new Rig(CertificatePolicy.disabled());rig.hotIsland=islandOf(compiled,HOT);rig.coldIsland=islandOf(compiled,COLD);
        rig.register(rig.hotIsland,compiled.islands().get((int)rig.hotIsland-1).graph(),400);
        rig.register(rig.coldIsland,compiled.islands().get((int)rig.coldIsland-1).graph(),400);
        rig.run(1200);
        assertSteady(rig,.05,"condensing at 20 s");assertLedger(rig,0,"condensing at 20 s");
        // The wall solve's cost on these curves (plan section 13): sweeps to the tolerance, and the time of one.
        var hot=seen(rig.island(rig.hotIsland),HOT);var cold=seen(rig.island(rig.coldIsland),COLD);
        double low=Math.min(hot.in.temperature(),cold.in.temperature())-10,high=Math.max(hot.in.temperature(),cold.in.temperature())+10;
        var a=new ExchangerRelay.Stream(curve(hot.in,low,high),hot.in.enthalpy()/hot.in.mass(),hot.flow,hot.law,true);
        var b=new ExchangerRelay.Stream(curve(cold.in,low,high),cold.in.enthalpy()/cold.in.mass(),cold.flow,cold.law,false);
        var cold0=ExchangerRelay.wall(a,b,null);assertTrue(cold0.converged(),"the wall converges from the inlets' mean");
        long start=System.nanoTime();int runs=50;for(int i=0;i<runs;i++)ExchangerRelay.wall(a,b,null);double ms=(System.nanoTime()-start)/1e6/runs;
        System.out.printf(Locale.ROOT,"condensing wall: %d sweeps from the mean, %.3f ms each; warm start %d sweep%n",cold0.sweeps(),ms,ExchangerRelay.wall(a,b,cold0.temperatures()).sweeps());
        assertTrue(cold0.sweeps()<=60,"the wall converges in "+cold0.sweeps()+" sweeps");
        assertEquals(1,ExchangerRelay.wall(a,b,cold0.temperatures()).sweeps(),"a steady side keeps its wall");
    }
    /**
     * A side without flow takes none of the heat in transit and books exactly 0 J (plan section 5.2); its flowing partner
     * gives the transit back within its inlet temperatures.
     */
    @Test void aSideWithoutFlowTakesNoneOfTheTransit() {
        var compiled=PhysicalFluidTopology.compile(exchanger(),Map.of(1L,source(1,water(363.15,200_000)),2L,sink(2,101_325),3L,source(3,water(293.15,101_325)),4L,sink(4,101_325)));
        var rig=new Rig(CertificatePolicy.disabled());rig.hotIsland=islandOf(compiled,HOT);rig.coldIsland=islandOf(compiled,COLD);
        rig.register(rig.hotIsland,compiled.islands().get((int)rig.hotIsland-1).graph(),100);
        rig.register(rig.coldIsland,compiled.islands().get((int)rig.coldIsland-1).graph(),100);
        rig.run(120);
        assertEquals(0.0,seen(rig.island(rig.coldIsland),COLD).flow,"the cold side stands still");
        long pair=PhysicalFluidTopology.sideIdentity(Math.min(HOT,COLD));
        double cold=rig.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(COLD),0.),hot=rig.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(HOT),0.),before=rig.booked();
        System.out.printf(Locale.ROOT,"still: hot %.4g J, cold %.4g J, transit %.4g J before%n",hot,cold,before);
        rig.coordinator.transit(pair,before-1e6);rig.run(120);
        assertEquals(cold,rig.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(COLD),0.),"the still side books exactly 0 J");
        assertEquals(0,rig.transit(),1e3,"the flowing side gives the transit back, but for a thousandth");
        assertEquals(before-1e6-rig.booked(),rig.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(HOT),0.)-hot,1e-6,"all of it, as heat into its stream");
    }
    /**
     * A save and load while the sides stand apart (plan section 9, decision D1): at 290 s the 5 s side has booked to 285 s
     * and the 20 s side to 280 s, the 5 s side's last span lying past the other's committed tick. The checkpoint carries the
     * islands, the facts the transit as booked; the side behind reads the other's last span from its saved interval. The run
     * after the load follows the run without it.
     */
    @Test void aLoadWhileTheSidesStandApartContinuesTheRun() {
        var run=waterPair(100,400,CertificatePolicy.disabled());run.run(290);
        assertEquals(285*20,run.island(run.hotIsland).clock().committedTick(),"the 5 s side waits one slice ahead");
        assertEquals(280*20,run.island(run.coldIsland).clock().committedTick(),"the 20 s side stands behind");
        assertTrue(Math.abs(run.booked()-run.transit())>1e6,"the transit as booked holds the side ahead's last span");
        var loaded=run.reloaded();
        assertEquals(run.transit(),loaded.transit(),1e-6*Math.abs(run.booked()),"the side behind reads the same heat in transit after the load");
        double worst=0;
        for(int i=0;i<30;i++) {
            run.run(2);loaded.run(2);
            for(long[] side:new long[][]{{run.hotIsland,HOT},{run.coldIsland,COLD}})
                worst=Math.max(worst,Math.abs(seen(run.island(side[0]),side[1]).out.temperature()-seen(loaded.island(side[0]),side[1]).out.temperature()));
        }
        System.out.printf(Locale.ROOT,"load at 290 s: outlets within %.4f K of the run without it over 60 s%n",worst);
        assertTrue(worst<.05,"the outlets follow the run without the load: "+worst+" K");
        assertLedger(loaded,0,"after the load");
    }
    /**
     * Certificates (plan section 5.2, the wake): two steady sides certify; heat put in transit wakes the certified other
     * side at the first side's next booking, and both settle back.
     */
    @Test void aDirectPassageRespondsToAHotInletStepWithoutABuiltInBypass() {
        var rig=waterPair(100,100,CertificatePolicy.disabled(),HeatUnit.Control.OFF);
        rig.run(300);
        double before=seen(rig.island(rig.coldIsland),COLD).out.temperature();
        rig.step(rig.hotIsland,1,water(378.15,200_000));
        rig.run(300);
        var cold=seen(rig.island(rig.coldIsland),COLD);
        assertTrue(cold.out.temperature()>before);
        assertEquals(0,cold.law.bypass());
        assertLedger(rig,0,"direct passage across a hot inlet step");
    }
    /**
     * An edit rebuilds a network with its laws as the compile makes them, the wall at the air's temperature, and with no flow known
     * (fault 44 of batch 2026-12-23-test-world-hydroprocessing). A player who edits both supplies by a hundredth of a kelvin sees no
     * change at the exchanger: both outlets stand after the first slices as before ({@link RanPlans}). U-400's feed left its
     * exchanger at 85 °C for 274 after each edited set point.
     */
    @Test void anEditOfBothNetworksLeavesTheOutletsWhereTheyStood() {
        var w=new EventPathWorld();var type=com.wormzjl.icheme.science.equipment.ExchangerType.STANDARD;
        long[] supplies=new long[2];double[] inlets={360,300};
        for(int row=0;row<2;row++) {
            supplies[row]=w.place(0,0,5*row,Kind.GENERATOR,EAST,supply(w,inlets[row]),.05);w.place(1,0,5*row,Kind.PIPE,EAST,.05);w.place(5,0,5*row,Kind.PIPE,EAST,.05);w.place(6,0,5*row,Kind.VOID,EAST,.05);
        }
        long tube=w.ledger.nextIdentity(),shell=tube+1;
        w.registry.submit(List.of(placed(w,side(tube,at(2,0,0),at(4,0,0),type.tubePassage(SHELL,TUBES),new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.TUBE,AREA,shell))),
                placed(w,side(shell,at(2,0,5),at(4,0,5),type.shellPassage(SHELL,TUBES),new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.SHELL,AREA,tube)))),shell+1,null);
        w.runTo(3000);
        double hot=outlet(w,tube),cold=outlet(w,shell);assertTrue(cold>inlets[1]+5&&hot<inlets[0]-5,"the exchanger works: "+hot+" and "+cold+" K");
        var before=w.coordinator.snapshots().stream().map(IslandCoordinator.Snapshot::id).toList();
        for(int row=0;row<2;row++) {
            var r=w.ledger.active().get(supplies[row]);
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(supplies[row],new WorldTopologyLedger.Registration(r.device(),supply(w,inlets[row]+.01),r.revision()+1))),w.ledger.nextIdentity(),null);
        }
        double most=0;
        for(long tick=w.ledger.onlineTick()+1,end=tick+200;tick<end;tick++){w.runTo(tick);most=Math.max(most,Math.max(Math.abs(outlet(w,tube)-hot),Math.abs(outlet(w,shell)-cold)));}
        assertTrue(w.coordinator.snapshots().stream().noneMatch(s->before.contains(s.id())),"both networks were built anew");
        assertTrue(most<1,"the outlets moved by "+most+" K");
        assertEquals(List.of(),w.held);
    }
    /** Water at {@code temperature} K and 1.5 bar. */
    private static FluidDeviceSpec supply(EventPathWorld w,double temperature){return new FluidDeviceSpec(1,temperature,150_000,FluidDeviceSpec.water(w.catalog).composition());}
    private static WorldTopologyLedger.Edit placed(EventPathWorld w,PhysicalFluidTopology.Device device){return new WorldTopologyLedger.Edit(device.id(),new WorldTopologyLedger.Registration(device,FluidDeviceSpec.nitrogen(w.catalog),0));}
    /** The temperature in the outlet fitting of side {@code id}, K. */
    private static double outlet(EventPathWorld w,long id) {
        for(var s:w.coordinator.snapshots())for(var p:s.graph().pipes())if(p.id()==PhysicalFluidTopology.sideIdentity(id))return s.graph().reservoirs().get(p.second()).state().temperature();
        throw new AssertionError("no side "+id);
    }
    // ---- the exchanger's real lines (W8, plan section 7) ----

    private static final long BYPASS_VALVE=30,FEED_VALVE=31,EXCHANGER_VALVE=32,INLET_TEE=120,OUTLET_TEE=121;
    /** The bypass line's pipe: 0.15 m, so its valve can pass most of the stream. 0.1 m before decision D15 of batch
     * 2026-11-16-fouling-corrosion: water's film of 5000 W/m²K heats the side to within 0.5 K of the hot inlet, and after the
     * hot inlet's +15 K step the wide-open valve passed 11.29 of the 11.53 kg/s the 45 °C mix needs (it held 46.2 °C). */
    private static final PipeResistance.Geometry WIDE=new PipeResistance.Geometry(1,.15,.000045,0);
    /**
     * The water pair with the cold side's real lines on its row: with {@code bypass}, an inlet tee before the side, a
     * bypass line through a control valve (at 1 kg/s to start) on the next row, and an outlet tee after it; else a control
     * valve on the cold feed (1 kg/s to start). Each valve carries its flowmeter: a bare valve stands open. The hot side as
     * in {@link #waterPair}.
     */
    private Rig lined(boolean bypass,HeatUnit.Control cold) {
        return lined(bypass,cold,ExchangerBypass.NONE);
    }

    private Rig lined(boolean bypass,HeatUnit.Control cold,ExchangerBypass fitted) {
        var hotSide=fitted.tube()?HeatSides.Side.SHELL:HeatSides.Side.TUBE;
        var coldSide=fitted.tube()?HeatSides.Side.TUBE:HeatSides.Side.SHELL;
        var devices=new ArrayList<PhysicalFluidTopology.Device>(line(1,HOT,2,0,HeatSides.tubePassage(SHELL,TUBES),
                new HeatUnit(HeatSides.Unit.EXCHANGER,hotSide,AREA,COLD).withExchangerBypass(fitted)));
        var valve=new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,1,new UUID(8,8),0);
        var shell=new HeatUnit(HeatSides.Unit.EXCHANGER,coldSide,AREA,HOT).withControl(cold).withExchangerBypass(fitted);
        devices.add(plain(3,0,0,5,Kind.GENERATOR));devices.add(plain(111,1,0,5,Kind.PIPE));
        if(bypass) {
            devices.add(plain(INLET_TEE,2,0,5,Kind.PIPE));
            if(fitted.fitted()) {
                var passageValve=new FlowControl.ControlValve(FlowControl.ValveSource.VOLUME_FLOW,200_000,0,.5,new UUID(8,9),0);
                devices.add(PhysicalFluidTopology.Device.builder(EXCHANGER_VALVE,at(3,0,5),Kind.PIPE,EAST,WIDE,passageValve).build());
                valve=new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,0,new UUID(8,8),0);
            } else devices.add(plain(112,3,0,5,Kind.PIPE));
            devices.add(side(COLD,at(4,0,5),at(6,0,5),HeatSides.shellPassage(SHELL,TUBES),shell));
            devices.add(plain(113,7,0,5,Kind.PIPE));devices.add(plain(OUTLET_TEE,8,0,5,Kind.PIPE));devices.add(plain(114,9,0,5,Kind.PIPE));devices.add(plain(4,10,0,5,Kind.VOID));
            devices.add(PhysicalFluidTopology.Device.builder(115,at(2,0,6),Kind.PIPE,EAST,WIDE,new FlowControl.Passive()).build());
            devices.add(PhysicalFluidTopology.Device.builder(BYPASS_VALVE,at(3,0,6),Kind.VALVE,EAST,WIDE,valve).build());
            for(int x=4;x<=8;x++)devices.add(PhysicalFluidTopology.Device.builder(130+x,at(x,0,6),Kind.PIPE,EAST,WIDE,new FlowControl.Passive()).build());
        } else {
            devices.add(PhysicalFluidTopology.Device.builder(FEED_VALVE,at(2,0,5),Kind.VALVE,EAST,STUB,valve).build());devices.add(plain(112,3,0,5,Kind.PIPE));
            devices.add(side(COLD,at(4,0,5),at(6,0,5),HeatSides.shellPassage(SHELL,TUBES),shell));
            devices.add(plain(113,7,0,5,Kind.PIPE));devices.add(plain(4,8,0,5,Kind.VOID));
        }
        var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,source(1,water(363.15,200_000)),2L,sink(2,101_325),3L,source(3,water(293.15,150_000)),4L,sink(4,101_325)));
        assertEquals(2,compiled.islands().size(),"each side with its lines in its own island");
        var rig=new Rig(CertificatePolicy.disabled());rig.hotIsland=islandOf(compiled,HOT);rig.coldIsland=islandOf(compiled,COLD);
        rig.register(rig.hotIsland,compiled.islands().get((int)rig.hotIsland-1).graph(),100);
        rig.register(rig.coldIsland,compiled.islands().get((int)rig.coldIsland-1).graph(),100);
        return rig;
    }
    /** The control valve at node {@code valve} as its island stands: its mass flow target and its connection's last flow, kg/s. */
    private static double[] valve(IslandCoordinator.Snapshot island,long valve) {
        var graph=island.graph();
        for(int e=0;e<graph.pipes().size();e++){var p=graph.pipes().get(e);
            if(p.control() instanceof FlowControl.ControlValve law&&graph.reservoirs().get(p.first()).id()==valve)return new double[]{law.massTarget(),island.lastResult().orElseThrow().endpointFlows()[e]};}
        throw new AssertionError("no valve "+valve);
    }
    private static double temperatureAt(IslandCoordinator.Snapshot island,long node) {
        return island.graph().reservoirs().stream().filter(r->r.id()==node).findFirst().orElseThrow().state().temperature();
    }
    /** A paired station whose actuator is lost keeps its passage transferring heat while its network flows, and its ledger. */
    @Test void aPairedStationThatLosesItsActuatorKeepsItsPassageAndLedger() {
        for(var choice:List.of(ExchangerBypass.TUBE_PAIRED,ExchangerBypass.SHELL_PAIRED)) {
            var rig=lined(true,HeatUnit.Control.OFF,choice);
            var graph=rig.island(rig.coldIsland).graph();
            long side=PhysicalFluidTopology.sideIdentity(COLD);
            rig.coordinator.operations(Map.of(side,pairedTrim(graph,manual(.75))));
            rig.run(120);
            rig.coordinator.operations(Map.of());
            rig.run(20);
            var island=rig.island(rig.coldIsland);
            assertTrue(seen(island,COLD).flow>0,choice+" passage flows");
            assertEquals(0,seen(island,COLD).law.bypass());
            assertLedger(rig,0,choice+" after loss of actuator");
        }
    }

    @Test void pairedValvesSplitRealFlowAndHoldTheMixedOutletOnBothCircuits() {
        for(var choice:List.of(ExchangerBypass.TUBE_PAIRED,ExchangerBypass.SHELL_PAIRED)) {
            var rig=lined(true,HeatUnit.Control.OFF,choice);
            var graph=rig.island(rig.coldIsland).graph();
            long side=PhysicalFluidTopology.sideIdentity(COLD);
            rig.coordinator.operations(Map.of(side,pairedTrim(graph,manual(.75))));
            rig.run(160);
            var island=rig.island(rig.coldIsland);
            assertPairedShare(island,.75,choice+" in manual");
            double desired=temperatureAt(island,OUTLET_TEE)-2;
            var automatic=pairedTrim(graph,new HeatControl(HeatControl.Target.OUTLET_TEMPERATURE,desired,0,.75));
            rig.coordinator.operations(Map.of(side,automatic));
            rig.run(250);
            island=rig.island(rig.coldIsland);
            assertEquals(desired,temperatureAt(island,OUTLET_TEE),.35,choice+" at the physical mixer");
            assertTrue(seen(island,COLD).out.temperature()>desired+1,choice+" has a distinct body outlet");
            assertLedger(rig,0,choice+" automatic trim");

            var loaded=rig.reloaded();
            loaded.coordinator.operations(Map.of(side,automatic));
            loaded.run(50);
            assertEquals(desired,temperatureAt(loaded.island(loaded.coldIsland),OUTLET_TEE),.35,choice+" after restore");
            assertLedger(loaded,0,choice+" after restore");

            for(double share:new double[]{1,0,.75}) {
                loaded.coordinator.operations(Map.of(side,pairedTrim(graph,manual(share))));
                loaded.run(140);
                island=loaded.island(loaded.coldIsland);
                assertPairedShare(island,share,choice+" after closing and reopening a valve");
                assertEquals(0,seen(island,COLD).law.bypass());
            }
            assertLedger(loaded,0,choice+" after both end limits");
        }
    }

    @Test void pairedTrimHandlesReverseFlowSignalLossAndExactShutoff() {
        var rig=lined(true,HeatUnit.Control.OFF,ExchangerBypass.SHELL_PAIRED);
        var graph=rig.island(rig.coldIsland).graph();
        long side=PhysicalFluidTopology.sideIdentity(COLD);
        var operation=pairedTrim(graph,manual(.75));
        double[] flows=new double[graph.pipes().size()];
        int passage=graph.pipes().indexOf(pipe(graph,COLD));
        int[] valves=new int[2];
        for(int i=0;i<graph.pipes().size();i++) {
            var pipe=graph.pipes().get(i);
            long node=graph.reservoirs().get(pipe.first()).id();
            if(node==EXCHANGER_VALVE&&pipe.control() instanceof FlowControl.ControlValve)valves[0]=i;
            if(node==BYPASS_VALVE&&pipe.control() instanceof FlowControl.ControlValve)valves[1]=i;
            if(pipe.id()==operation.physicalBypass().feed().pipe())flows[i]=operation.physicalBypass().feed().forward()?3:-3;
            if(pipe.id()==operation.physicalBypass().product().pipe())flows[i]=operation.physicalBypass().product().forward()?3:-3;
        }
        flows[passage]=2;
        for(int reversed:valves) {
            flows[valves[0]]=2;flows[valves[1]]=1;
            flows[reversed]=-1;
            var planned=new PassiveStepSolver(model).couple(graph,Map.of(side,ExchangerRelay.Read.NONE.withOperation(operation)),flows,5,()->{});
            for(int valve:valves)assertEquals(graph.pipes().get(valve).control(),planned.pipes().get(valve).control());
            assertEquals(0,((HeatSide)pipe(planned,COLD).heat()).bypass());
        }
        flows[valves[0]]=2;flows[valves[1]]=1;
        var pipe=graph.pipes().get(valves[0]);
        var law=(FlowControl.ControlValve)pipe.control();
        var pipes=new ArrayList<>(graph.pipes());
        pipes.set(valves[0],pipe.withControl(law.withSource(law.source(),null,law.revision())));
        var unavailable=new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
        var solver=new PassiveStepSolver(model);
        var planned=solver.couple(unavailable,Map.of(side,ExchangerRelay.Read.NONE.withOperation(operation)),flows,5,()->{});
        for(int valve:valves)assertEquals(unavailable.pipes().get(valve).control(),planned.pipes().get(valve).control());

        // Cross the exact stop in both directions even below the usual valve-target deadband.
        for(int i=0;i<flows.length;i++)flows[i]*=1e-7;
        var opening=solver.couple(graph,Map.of(side,ExchangerRelay.Read.NONE.withOperation(operation)),flows,5,()->{});
        assertEquals(7.5e-8,((FlowControl.ControlValve)opening.pipes().get(valves[1]).control()).massTarget(),1e-16);
        var fullPassage=pairedTrim(graph,manual(1));
        var closed=solver.couple(opening,Map.of(side,ExchangerRelay.Read.NONE.withOperation(fullPassage)),flows,5,()->{});
        assertEquals(0,((FlowControl.ControlValve)closed.pipes().get(valves[1]).control()).massTarget());
    }

    /**
     * The heat curves one slice plan asks for and samples ({@link PassiveStepSolver#coupledCurveCalls},
     * {@link PassiveStepSolver#coupledCurveSamples}), printed one line per case: on the paired rig's cold side reading the
     * hot side's stream as the engine reads it ({@link ExchangerCoupling#stream}), a plain coupled side, a paired trim to an
     * outlet temperature; and both sides of the feed-effluent loop in one graph, each reading the other.
     * The next plan on the same states, by any solver, samples none of them again ({@code SharedCurves}): the outlet's trim asks for the plain
     * side's two and its product's, and a second fresh solver plans the same graph from the same inputs without a sample.
     */
    @Test void aSlicePlanCountsTheHeatCurvesItAsksForAndSamples() {
        var rig=lined(true,HeatUnit.Control.OFF,ExchangerBypass.SHELL_PAIRED);
        rig.run(10);
        var hot=rig.island(rig.hotIsland);
        var partner=ExchangerCoupling.stream(hot.graph(),hot.lastResult().orElseThrow().endpointFlows(),PhysicalFluidTopology.sideIdentity(HOT),model);
        assertNotNull(partner,"the hot side's stream as read");
        assertTrue(partner.massFlow()>0,"the hot side flows forward");
        var graph=rig.island(rig.coldIsland).graph();
        long side=PhysicalFluidTopology.sideIdentity(COLD);
        var live=new ExchangerRelay.Read(partner,false,0,5,0);
        var outlet=pairedTrim(graph,new HeatControl(HeatControl.Target.OUTLET_TEMPERATURE,310,0,.75));
        // Forward flows on the feed, the product, the passage and both valves, so the paired trim is planned.
        double[] flows=new double[graph.pipes().size()];
        for(int i=0;i<graph.pipes().size();i++) {
            var pipe=graph.pipes().get(i);
            long node=graph.reservoirs().get(pipe.first()).id();
            if(node==EXCHANGER_VALVE&&pipe.control() instanceof FlowControl.ControlValve)flows[i]=2;
            if(node==BYPASS_VALVE&&pipe.control() instanceof FlowControl.ControlValve)flows[i]=1;
            if(pipe.id()==outlet.physicalBypass().feed().pipe())flows[i]=outlet.physicalBypass().feed().forward()?3:-3;
            if(pipe.id()==outlet.physicalBypass().product().pipe())flows[i]=outlet.physicalBypass().product().forward()?3:-3;
        }
        flows[graph.pipes().indexOf(pipe(graph,COLD))]=2;
        curves("plain",graph,Map.of(side,live),flows,2,2);
        curves("outlet",graph,Map.of(side,live.withOperation(outlet)),flows,3,1);

        // Both sides of one exchanger in one island, each reading the other's stream from the same graph.
        var devices=new ArrayList<PhysicalFluidTopology.Device>(List.of(plain(1,0,0,0,Kind.GENERATOR),plain(110,1,0,0,Kind.PIPE),
                side(COLD,at(2,0,0),at(4,0,0),HeatSides.tubePassage(SHELL,TUBES),new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.TUBE,AREA,HOT)),plain(210,5,0,0,Kind.PIPE),
                side(12,at(6,0,0),at(8,0,0),HeatSides.heaterPassage(10,1),new HeatUnit(HeatSides.Unit.FIRED_HEATER,HeatSides.Side.RADIANT,200,0).withControl(new HeatUnit.Control(HeatUnit.Mode.FIRING,363.15,0,1))),
                plain(212,9,0,0,Kind.PIPE),side(HOT,at(10,0,0),at(12,0,0),HeatSides.shellPassage(SHELL,TUBES),new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.SHELL,AREA,COLD)),
                plain(211,13,0,0,Kind.PIPE),plain(2,14,0,0,Kind.VOID)));
        var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,source(1,water(293.15,300_000)),2L,sink(2,101_325)));
        assertEquals(1,compiled.islands().size(),"the loop is one island");
        var loop=new Rig(CertificatePolicy.disabled());loop.hotIsland=1;loop.coldIsland=1;loop.register(1,compiled.islands().getFirst().graph(),100);
        loop.run(10);
        var island=loop.island(1);var loopGraph=island.graph();var loopFlows=island.lastResult().orElseThrow().endpointFlows();
        long hotSide=PhysicalFluidTopology.sideIdentity(HOT),coldSide=PhysicalFluidTopology.sideIdentity(COLD);
        var hotStream=ExchangerCoupling.stream(loopGraph,loopFlows,hotSide,model);var coldStream=ExchangerCoupling.stream(loopGraph,loopFlows,coldSide,model);
        assertNotNull(hotStream,"the loop's hot side as read");assertNotNull(coldStream,"the loop's cold side as read");
        curves("loop",loopGraph,Map.of(coldSide,new ExchangerRelay.Read(hotStream,false,0,5,0),hotSide,new ExchangerRelay.Read(coldStream,false,0,5,0)),loopFlows,4,2);
    }
    /** Plans {@code graph} once on a fresh solver, prints its curve counters as {@code CURVES <label> calls=<n> samples=<n>},
     * checks them (the loop's two sides ask for the same two curves), and checks that a second fresh solver plans every connection's control and heat law the same. */
    private void curves(String label,PassiveNetwork graph,Map<Long,ExchangerRelay.Read> reads,double[] flows,long expectedCalls,long expectedSamples) {
        var solver=new PassiveStepSolver(model);
        var planned=solver.couple(graph,reads,flows,5,()->{});
        long calls=solver.coupledCurveCalls(),samples=solver.coupledCurveSamples();
        System.out.println("CURVES "+label+" calls="+calls+" samples="+samples);
        assertEquals(expectedCalls,calls,label+": the curves the plan asks for");
        assertEquals(expectedSamples,samples,label+": the curves it samples");
        var second=new PassiveStepSolver(model);var again=second.couple(graph,reads,flows,5,()->{});
        assertEquals(0,second.coupledCurveSamples(),label+": a second solver samples nothing for the same states");
        assertEquals(planned.pipes().size(),again.pipes().size(),label);
        for(int e=0;e<planned.pipes().size();e++) {
            var a=planned.pipes().get(e);var b=again.pipes().get(e);
            assertEquals(a.control(),b.control(),label+": connection "+e+"'s control");
            assertEquals(a.heat(),b.heat(),label+": connection "+e+"'s heat law");
            if(a.heat() instanceof HeatSide x&&b.heat() instanceof HeatSide y)assertEquals(x.conductance(),y.conductance(),label+": connection "+e+"'s conductance");
        }
    }

    // ---- HEAT_CONTROL_PLAN.md section 10 (batch 2026-11-23-drum-island-hold): the pair holds its target by its legs' energy balance ----
    /**
     * One slice's end on the paired station: the mixer, the legs' mix ({@code (q_p h_p + q_b h_b) / F}, the body's outlet and the
     * bypass valve's outflow, as a temperature on water's line at the mixer's pressure), the mixer's arriving mix (its inflows'
     * {@code sum q_i h_i / sum q_i}, the row's own sum, as a temperature the same way) with its balance, the feed, the passage share, both
     * valves' targets, whether the passage leg regulates (the bypass standing open on a target above the feed), whether the
     * regulating valve ended the slice regulating (at no stop), the side's limit and its heat (W), the slice's rejected substeps,
     * the regulating valve's law as the island stands and its connection's id, and whether it regulated at the slice's start and
     * at every step of the slice ({@link #fittedCase}).
     */
    private record Slice(double mixer,double legs,double arriving,String balance,double feed,double share,double passageTarget,double bypassTarget,boolean passageRegulates,boolean regulating,
                         HeatControl.Limit limit,double heat,int rejected,FlowControl regulator,long regulatorId,boolean held) {
        Slice withHeld(boolean value){return new Slice(mixer,legs,arriving,balance,feed,share,passageTarget,bypassTarget,passageRegulates,regulating,limit,heat,rejected,regulator,regulatorId,value);}
    }
    private static int valveEdge(PassiveNetwork graph,long node) {
        for(int e=0;e<graph.pipes().size();e++){var p=graph.pipes().get(e);if(p.control() instanceof FlowControl.ControlValve&&graph.reservoirs().get(p.first()).id()==node)return e;}
        throw new AssertionError("no valve "+node);
    }
    private static double sideRate(IslandCoordinator.Snapshot island,long side) {
        var r=island.lastResult().orElseThrow();double sum=0;
        for(var b:r.boundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.HEAT&&b.nodeId()==PhysicalFluidTopology.sideIdentity(side))sum+=b.totalEnergyJoule();
        return sum/r.advancedSeconds();
    }
    private Slice fittedSlice(Rig rig,double target) {
        var island=rig.island(rig.coldIsland);var g=island.graph();var result=island.lastResult().orElseThrow();double[] f=result.endpointFlows();
        double feed=tap(g,3,INLET_TEE).flow(g,f);int pe=valveEdge(g,EXCHANGER_VALVE),be=valveEdge(g,BYPASS_VALVE);
        var pv=(FlowControl.ControlValve)g.pipes().get(pe).control();var bv=(FlowControl.ControlValve)g.pipes().get(be).control();
        var side=pipe(g,COLD);int out=f[g.pipes().indexOf(side)]>=0?side.second():side.first();var bp=g.pipes().get(be);int from=f[be]>=0?bp.first():bp.second();
        var leaving=g.reservoirs().get(out).state();var around=g.reservoirs().get(from).state();
        double qp=f[pe],qb=f[be],mix=(qp*leaving.enthalpy()/leaving.mass()+qb*around.enthalpy()/around.mass())/(qp+qb);
        double pressure=g.reservoirs().stream().filter(n->n.id()==OUTLET_TEE).findFirst().orElseThrow().state().pressure();
        var at=water(target,pressure);var up=water(target+.5,pressure);var down=water(target-.5,pressure);
        double cp=up.enthalpy()/up.mass()-down.enthalpy()/down.mass();
        boolean passageRegulates=bv.massTarget()>feed;int regulating=passageRegulates?pe:be;
        // What arrives at the mixer: each connection's flow into it with its donor's enthalpy; and the mixer's holdup and enthalpy.
        int m=-1;for(int n=0;n<g.reservoirs().size();n++)if(g.reservoirs().get(n).id()==OUTLET_TEE)m=n;
        double arriving=0,inflow=0;var balance=new StringBuilder();
        for(int e=0;e<g.pipes().size();e++){var p=g.pipes().get(e);double in=p.second()==m?f[e]:p.first()==m?-f[e]:0;if(!(in>0))continue;
            var donor=g.reservoirs().get(p.second()==m?p.first():p.second()).state();double h=donor.enthalpy()/donor.mass();arriving+=in*h;inflow+=in;
            balance.append(String.format(Locale.ROOT,"in %.5f kg/s at %.2f J/kg; ",in,h));}
        var mixerNode=g.reservoirs().get(m);double held=0;double[] n=mixerNode.inventory().moles();for(int c=0;c<n.length;c++)held+=n[c]*model.molecularWeight(c);
        balance.append(String.format(Locale.ROOT,"holdup %.3f kg, end %.2f J/kg",held,mixerNode.state().enthalpy()/mixerNode.state().mass()));
        return new Slice(temperatureAt(island,OUTLET_TEE),target+(mix-at.enthalpy()/at.mass())/cp,target+(arriving/inflow-at.enthalpy()/at.mass())/cp,balance.toString(),feed,qp/feed,pv.massTarget(),bv.massTarget(),passageRegulates,
                result.endpointModes().get(regulating)==FlowControl.Mode.VALVE_REGULATING,((HeatSide)side.heat()).limit(),sideRate(island,COLD),result.rejectedSubsteps(),
                g.pipes().get(regulating).control(),g.pipes().get(regulating).id(),false);
    }
    /** From {@code rig} under {@code control}: slice 0, then {@code change}, then {@code slices} slices of 5 s, each printed. */
    private List<Slice> fittedCase(String label,Rig rig,HeatControl control,java.util.function.Consumer<Rig> change,double target,int slices) {
        var graph=rig.island(rig.coldIsland).graph();
        rig.coordinator.operations(Map.of(PhysicalFluidTopology.sideIdentity(COLD),pairedTrim(graph,control)));
        var list=new ArrayList<Slice>();
        for(int k=0;k<=slices;k++) {
            if(k==1)change.accept(rig);
            // Each step's valve modes (SolverDiagnostics, opt-in): the slice held its row where the regulating valve regulated at the
            // slice's start and at every step.
            boolean enabled=SolverDiagnostics.ENABLED;SolverDiagnostics.ENABLED=true;SolverDiagnostics.takeStepModes();
            List<Map<Long,String>> steps;
            try{if(k>0)rig.run(5);steps=SolverDiagnostics.takeStepModes();}finally{SolverDiagnostics.ENABLED=enabled;}
            var s=fittedSlice(rig,target);
            if(k>0){long id=s.regulatorId();var own=steps.stream().filter(step->step.containsKey(id)).toList();
                boolean held=list.getLast().regulating()&&list.getLast().regulatorId()==id&&!own.isEmpty();
                for(var step:own)held&=FlowControl.Mode.VALVE_REGULATING.name().equals(step.get(id));
                s=s.withHeld(held);}
            list.add(s);
            System.out.printf(Locale.ROOT,"FB %s slice %d: mixer %.4f K (%+.4f), arriving %+.4f, legs' mix %.4f K (%+.4f); feed %.5f kg/s, passage share %.5f; targets passage %.5f, bypass %.5f kg/s, %s %s%s; limit %s; heat %.1f W; rejected %d%n",
                    label,k,s.mixer(),s.mixer()-target,s.arriving()-target,s.legs(),s.legs()-target,s.feed(),s.share(),s.passageTarget(),s.bypassTarget(),s.passageRegulates()?"the passage":"the bypass",
                    s.regulating()?"regulates":"stands at a stop",s.held()?" (held at every step)":"",s.limit(),s.heat(),s.rejected());
        }
        return list;
    }
    /** {@link #fittedCase} with no change, and the solver's counters over its slices printed. */
    private List<Slice> counted(String label,Rig rig,HeatControl control,double target,int slices) {
        boolean enabled=SolverDiagnostics.ENABLED;SolverDiagnostics.reset();SolverDiagnostics.ENABLED=true;
        try {
            var list=fittedCase(label,rig,control,r->{},target,slices);var sample=SolverDiagnostics.sample();
            System.out.printf(Locale.ROOT,"FB %s counters over %d slices: Newton solves %d, iterations %d; step attempts %d, accepted %d%n",label,slices,
                    sample.value("newtonSolves"),sample.value("newtonIterations"),sample.value("stepAttempts"),sample.value("stepAttemptsAccepted"));
            return list;
        } finally {SolverDiagnostics.ENABLED=enabled;SolverDiagnostics.reset();}
    }
    /** The worst of {@code value} over slices {@code from} on. */
    private static double worst(List<Slice> slices,int from,java.util.function.ToDoubleFunction<Slice> value) {
        double most=0;for(int k=from;k<slices.size();k++)most=Math.max(most,Math.abs(value.applyAsDouble(slices.get(k))));return most;
    }
    /** {@code rig}'s paired station settled on manual 0.75 for 160 s; returns the mixer's temperature then, K. */
    private double settled(Rig rig) {
        var graph=rig.island(rig.coldIsland).graph();
        rig.coordinator.operations(Map.of(PhysicalFluidTopology.sideIdentity(COLD),pairedTrim(graph,manual(.75))));rig.run(160);
        return temperatureAt(rig.island(rig.coldIsland),OUTLET_TEE);
    }
    /** The changes of a fitted pair's cases: the feed's source, its inlet, the other side's inlet and flow. */
    private record Change(String label,java.util.function.Consumer<Rig> change){}
    private final List<Change> fittedChanges=List.of(new Change("2 feed source +20%",r->r.step(r.coldIsland,3,water(293.15,1.2*150_000))),
            new Change("2 feed source -20%",r->r.step(r.coldIsland,3,water(293.15,.8*150_000))),
            new Change("3 own inlet +10 K",r->r.step(r.coldIsland,3,water(303.15,150_000))),
            new Change("4 other inlet +10 K",r->r.step(r.hotIsland,1,water(373.15,200_000))),
            new Change("4 other flow -20%",r->r.step(r.hotIsland,1,water(363.15,101_325+.64*(200_000-101_325)))));
    /**
     * The fitted pair holds its target by its legs' energy balance in the step (HEAT_CONTROL_PLAN.md section 10, form A of
     * 2026-11-24, stage 2): the slice plans the share of the feed through the exchanger from the legs' outflows as it starts and
     * which leg regulates, the other standing open so the feed follows the line; in the step the regulating valve holds the
     * streams arriving at the mixer on the target, {@code sum q_i (h_i − h_T) = 0}, in place of its mass
     * target, and its target is read back from the flow it booked. On step 0's station (water both sides, the mixer 2 K under its
     * manual 0.75 value; its junctions sized as in game): steady within 0.01 K over 24 slices with no cycle, no step rejected and
     * the regulating valve's law the same object from slice to slice once settled; after the feed's, its inlet's and the other
     * side's changes, at every slice's end where the regulating valve stands at no stop and no hand-over came in the slice, the
     * mixer's arriving mix within 0.01 K, and where it held its row at every step the mixer within 0.05 K; a feed source 20 % higher
     * raises the feed 15 % in its slice and settles it to 3 % by slice 6, the bypass shut at HIGHEST in slices 1 and 2; a target out of reach stands at
     * the stop, reported as the side's limit, with no cycle; at most one hand-over per case; the ledger closes. Printed, not
     * asserted: the set point's change at the start (the mixer follows its own residence time), and the solver's counters at
     * steady against the same plant on manual at the settled share (the mass target).
     */
    @Test void aFittedPairHoldsItsTargetByItsLegsEnergyBalanceInTheStep() {
        var station=lined(true,HeatUnit.Control.OFF,ExchangerBypass.TUBE_PAIRED);var graph=station.island(station.coldIsland).graph();
        long side=PhysicalFluidTopology.sideIdentity(COLD);
        double desired=settled(station)-2;
        var outlet=new HeatControl(HeatControl.Target.OUTLET_TEMPERATURE,desired,0,.75);
        fittedCase("0 set point 2 K under manual 0.75",station,outlet,r->{},desired,50);
        var failures=new ArrayList<String>();
        var steady=counted("1 steady",station.reloaded(),outlet,desired,24);
        if(worst(steady,0,s->s.mixer()-desired)>.01)failures.add("steady: the mixer "+worst(steady,0,s->s.mixer()-desired)+" K off");
        if(worst(steady,0,s->s.legs()-desired)>.01)failures.add("steady: the legs' mix "+worst(steady,0,s->s.legs()-desired)+" K off");
        if(worst(steady,0,s->s.arriving()-desired)>.01)failures.add("steady: the mixer's arriving mix "+worst(steady,0,s->s.arriving()-desired)+" K off");
        double lowest=steady.stream().mapToDouble(Slice::share).min().orElseThrow(),highest=steady.stream().mapToDouble(Slice::share).max().orElseThrow();
        if(highest-lowest>1e-4)failures.add("steady: the share cycles between "+lowest+" and "+highest);
        for(int k=1;k<steady.size();k++) {
            if(steady.get(k).rejected()>0)failures.add("steady slice "+k+": "+steady.get(k).rejected()+" steps rejected");
            if(k>=2&&steady.get(k).regulator()!=steady.get(k-1).regulator())failures.add("steady slice "+k+": the regulating valve's law changed, "+steady.get(k-1).regulator()+" to "+steady.get(k).regulator());
        }
        counted("1 steady on manual at the settled share (the mass target)",station.reloaded(),manual(steady.getLast().share()),desired,24);
        for(var change:fittedChanges) {
            var rig=station.reloaded();var slices=fittedCase(change.label(),rig,outlet,change.change(),desired,24);
            check(change.label(),slices,desired,failures);
            assertLedger(rig,0,change.label());
            if(change.label().startsWith("2 feed source +20%")) {
                // The station does not pin the feed: at least 15 % up in the slice of a 20 % higher source. Its settling over the
                // slices after is the exchanger pair's own (the other side read a slice late), not the station's: 3 % at slice 6 is a
                // no-worse-than bound from the run of 2026-11-24, not a requirement of the form.
                double before=slices.getFirst().feed(),settled=slices.getLast().feed();
                for(int k=1;k<=12;k++)System.out.printf(Locale.ROOT,"FB %s feed slice %d: %.5f kg/s (settled %.5f), mixer %+.4f K%n",change.label(),k,slices.get(k).feed(),settled,slices.get(k).mixer()-desired);
                if(!(slices.get(1).feed()>=1.15*before))failures.add(change.label()+": the feed rose to "+slices.get(1).feed()+" in slice 1 from "+before);
                if(Math.abs(slices.get(6).feed()-settled)>.03*settled)failures.add(change.label()+": the feed at slice 6 "+slices.get(6).feed()+" against "+settled);
                // While the fittings' old fluid arrives under the target the bypass stands shut, and the status says so.
                for(int k=1;k<=2;k++){var s=slices.get(k);
                    if(s.share()<1-1e-9||s.limit()!=HeatControl.Limit.HIGHEST)failures.add(change.label()+" slice "+k+": share "+s.share()+", limit "+s.limit()+" (the bypass shut at HIGHEST expected)");}
            }
        }
        // 6: a target 10 K past what the whole feed through the exchanger gives.
        var far=station.reloaded();far.coordinator.operations(Map.of(side,pairedTrim(graph,manual(1))));far.run(100);
        double full=temperatureAt(far.island(far.coldIsland),OUTLET_TEE);
        var unreachable=fittedCase("6 unreachable",far,new HeatControl(HeatControl.Target.OUTLET_TEMPERATURE,full+10,0,.75),r->{},full+10,24);
        for(int k=1;k<unreachable.size();k++) {
            var s=unreachable.get(k);
            if(s.limit()!=HeatControl.Limit.HIGHEST||s.share()<1-1e-9||s.bypassTarget()!=0)failures.add("unreachable slice "+k+": share "+s.share()+", bypass target "+s.bypassTarget()+", limit "+s.limit());
        }
        assertLedger(far,0,"unreachable");
        assertEquals(List.of(),failures);
    }
    /** A change's asserts: at every slice's end where the regulating valve stands at no stop and no hand-over came in the slice,
     * the mixer's arriving mix within 0.01 K; where it regulated at the slice's start and at every step and no hand-over came, the
     * mixer itself within 0.05 K (its balance printed where it misses with its arriving mix on the target), so after a stop the
     * first slice that holds the row all through ends with the mixer on the target, and one such slice follows every stop; at
     * most one hand-over; and the numbers printed. */
    private static void check(String label,List<Slice> slices,double target,List<String> failures) {
        int handOvers=0,over=0;boolean pending=false;
        for(int k=1;k<slices.size();k++) {
            var s=slices.get(k);var before=slices.get(k-1);boolean handOver=s.passageRegulates()!=before.passageRegulates();
            if(handOver)handOvers++;
            if(Math.abs(s.mixer()-target)>.05)over++;
            if(!s.held()||handOver)pending=true;else pending=false;
            if(!s.regulating()||handOver)continue;
            boolean arrives=Math.abs(s.arriving()-target)<=.01;
            if(!arrives)failures.add(label+" slice "+k+": the mixer's arriving mix "+(s.arriving()-target)+" K off");
            if(s.held()&&Math.abs(s.mixer()-target)>.05) {
                failures.add(label+" slice "+k+": the mixer "+(s.mixer()-target)+" K off");
                if(arrives)System.out.printf(Locale.ROOT,"FB %s slice %d: the mixer's balance: start %s; end %s%n",label,k,before.balance(),s.balance());
            }
        }
        if(pending)failures.add(label+": no slice held the row all through after its last stop");
        if(handOvers>1)failures.add(label+": "+handOvers+" hand-overs");
        System.out.printf(Locale.ROOT,"FB %s summary: mixer at slice 1 %+.4f K, slice 2 %+.4f K, worst %.4f K, slices over 0.05 K %d; arriving worst %.4f K; legs' mix at slice 1 %+.4f K, slice 2 %+.4f K, worst %.4f K; hand-overs %d%n",
                label,slices.get(1).mixer()-target,slices.get(2).mixer()-target,worst(slices,1,x->x.mixer()-target),over,worst(slices,1,x->x.arriving()-target),
                slices.get(1).legs()-target,slices.get(2).legs()-target,worst(slices,1,x->x.legs()-target),handOvers);
    }
    private static HeatControl manual(double share) {
        return new HeatControl(HeatControl.Target.MANUAL,0,0,share);
    }

    private static ExchangerRelay.Operation pairedTrim(PassiveNetwork graph,HeatControl setting) {
        return ExchangerRelay.Operation.withPhysicalBypass(null,new ExchangerRelay.PhysicalBypass(BYPASS_VALVE,setting,
                tap(graph,3,INLET_TEE),tap(graph,OUTLET_TEE,4),EXCHANGER_VALVE));
    }

    private static ExchangerRelay.FlowTap tap(PassiveNetwork graph,long from,long to) {
        for(var pipe:graph.pipes()) {
            long first=graph.reservoirs().get(pipe.first()).id(),second=graph.reservoirs().get(pipe.second()).id();
            if(first==from&&second==to)return new ExchangerRelay.FlowTap(pipe.id(),true);
            if(second==from&&first==to)return new ExchangerRelay.FlowTap(pipe.id(),false);
        }
        throw new AssertionError("No compiled tap from "+from+" to "+to);
    }

    private static void assertPairedShare(IslandCoordinator.Snapshot island,double share,String description) {
        var graph=island.graph();
        double[] flows=island.lastResult().orElseThrow().endpointFlows();
        double feed=tap(graph,3,INLET_TEE).flow(graph,flows),product=tap(graph,OUTLET_TEE,4).flow(graph,flows);
        double passage=valve(island,EXCHANGER_VALVE)[1],bypass=valve(island,BYPASS_VALVE)[1];
        assertTrue(feed>0,description+" has a flowing feed");
        assertEquals(feed,product,1e-6,description+" conserves total flow");
        assertEquals(feed,passage+bypass,1e-6,description+" conserves the split");
        assertEquals(share,passage/feed,.01,description+" real passage share");
    }

    /**
     * W8's ratio (plan section 7): a valve on the cold feed holds it at 0.5 times the hot side's flow as read, one slice late
     * across the two islands. The hot side's flow then steps down (its source from 2 to 1.6 bar) and the cold feed follows.
     * (Stepped up, the feed would ask for more than its own source pushes through the open valve: the ratio saturates.)
     */
    @Test void aFeedValveHoldsTheRatioToTheOtherSide() {
        var rig=lined(false,new HeatUnit.Control(HeatUnit.Mode.RATIO,.5,0,0));
        rig.coordinator.operations(Map.of(PhysicalFluidTopology.sideIdentity(COLD),ExchangerRelay.Operation.feed(FEED_VALVE,.5)));
        rig.run(120);
        double hot=seen(rig.island(rig.hotIsland),HOT).flow,cold=seen(rig.island(rig.coldIsland),COLD).flow;
        System.out.printf(Locale.ROOT,"ratio: hot %.3f kg/s, cold %.3f kg/s (%.4f)%n",hot,cold,cold/hot);
        assertEquals(.5*hot,cold,.01*hot,"the cold feed is half the hot flow");
        rig.step(rig.hotIsland,1,water(363.15,160_000));
        rig.run(120);
        double hot2=seen(rig.island(rig.hotIsland),HOT).flow,cold2=seen(rig.island(rig.coldIsland),COLD).flow;
        System.out.printf(Locale.ROOT,"ratio after the step: hot %.3f kg/s, cold %.3f kg/s (%.4f)%n",hot2,cold2,cold2/hot2);
        assertTrue(hot2<.95*hot,"the hot flow stepped down");
        assertEquals(.5*hot2,cold2,.01*hot2,"the cold feed follows");
    }
    @Test void certifiedSidesWakeWhenTheTransitMoves() {
        var rig=waterPair(100,100,CertificatePolicy.defaults());
        for(int i=0;i<240&&!(rig.island(rig.hotIsland).certificate().isPresent()&&rig.island(rig.coldIsland).certificate().isPresent());i++)rig.run(5);
        System.out.printf(Locale.ROOT,"certified at %.0f s: hot %s, cold %s; refusals %s / %s%n",rig.seconds(),rig.island(rig.hotIsland).certificate().isPresent(),rig.island(rig.coldIsland).certificate().isPresent(),
                rig.coordinator.certificationRefusal(rig.hotIsland),rig.coordinator.certificationRefusal(rig.coldIsland));
        assertTrue(rig.island(rig.hotIsland).certificate().isPresent()&&rig.island(rig.coldIsland).certificate().isPresent(),"both steady sides certify");
        boolean enabled=FluidRuntimeDiagnostics.ENABLED;FluidRuntimeDiagnostics.ENABLED=true;long wakes=FluidRuntimeDiagnostics.couplingWakes.sum();
        // The transit as booked moves by -500 kJ: it holds the slice the side ahead booked past the other's commit, which
        // the settled transit leaves out (the wake reads the settled one, so a clock offset wakes nothing).
        long pair=PhysicalFluidTopology.sideIdentity(Math.min(HOT,COLD));double before=rig.booked();
        rig.coordinator.transit(pair,before-5e5);
        rig.run(10);rig.coordinator.snapshot(rig.hotIsland);rig.coordinator.snapshot(rig.coldIsland);rig.run(1);
        long woken=FluidRuntimeDiagnostics.couplingWakes.sum()-wakes;FluidRuntimeDiagnostics.ENABLED=enabled;
        assertTrue(woken>0,"the transit woke a certified side");
        rig.run(900);
        assertSteady(rig,.05,"after the wake");
        assertSettled(rig,seen(rig.island(rig.hotIsland),HOT),"after the wake");
        assertLedger(rig,-5e5,"after the wake");
    }
    /**
     * The certified other side's read gate (codebase review R-ST4, item 3), with certificates on: the water pair run twice to
     * rest, then its hot side woken by a control change at the same tick t in both. It solves the state it rested in again,
     * so nothing its certified cold side reads moves and the cold side rests on. In the second run the hot side's first job
     * takes 130 ticks, so its second slice, [t + 101, t + 201), is dispatched at t + 231 instead of t + 201.
     * <ul>
     * <li>Before R-ST4 each dispatch materialised the certified cold side to the moment of the dispatch: the second one over
     * [t + 101, t + 201) in the first run and [t + 101, t + 231) in the second, so the replayed spans, and the cold side's
     * booked amounts and energies split at them, differed. Now each materialises it to the slice's start.</li>
     * </ul>
     * 600 ticks later, when both runs have committed alike, the replayed spans, the heat each side booked, the heat in
     * transit and the committed ticks are the same bit for bit.
     */
    @Test void aCertifiedOtherSideIsReadAsOfTheSliceStartWhateverItsPartnersJobsTake() {
        var a=waterPair(100,100,CertificatePolicy.defaults());var b=waterPair(100,100,CertificatePolicy.defaults());
        for(int i=0;i<240&&!(certified(a)&&certified(b));i++){a.run(5);b.run(5);}
        assertTrue(certified(a)&&certified(b),"both pairs certify");
        long t=a.epoch[0];assertEquals(t,b.epoch[0]);
        a.coordinator.controlsMoved(List.of(a.hotIsland));b.coordinator.controlsMoved(List.of(b.hotIsland));
        b.lags.put(b.hotIsland,130);
        a.ticks(231);b.ticks(231);
        b.lags.remove(b.hotIsland);
        assertTrue(a.replays.getOrDefault(a.hotIsland,List.of()).stream().anyMatch(s->s.get(1)==t+1),"the control change woke the hot side at the next tick: "+a.replays);
        assertTrue(a.island(a.coldIsland).certificate().isPresent()&&b.island(b.coldIsland).certificate().isPresent(),"the cold side rested through the hot side's slices");
        a.ticks(600);b.ticks(600);
        System.out.printf(Locale.ROOT,"certified read gate: woken at %d; replayed spans %s%n",t,a.replays);
        assertEquals(a.replays,b.replays,"every certified side was materialised over the same spans");
        assertEquals(a.heat,b.heat,"the heat each side booked");
        assertEquals(a.coordinator.transits(),b.coordinator.transits(),"the heat in transit");
        for(long island:new long[]{a.hotIsland,a.coldIsland})assertEquals(a.island(island).clock(),b.island(island).clock(),"island "+island+"'s clock");
    }
    /**
     * A resting side whose island is a unit's port replays to the unit's next cycle and no further
     * ({@link IslandCoordinator.Ports#replayThrough}), so its partner's slice past that cycle waits for it instead of reading the
     * side, and the heat it booked, short of the slice's start (batch 2026-12-23-engine-rest-rhythm: a running column's
     * neighbours rest now, a crude line beside a resting product line among them). A wake dated past the cycle waits with it.
     */
    @Test void aCoupledSideWaitsForTheCycleItsRestingPartnerStandsAt() {
        var rig=waterPair(100,100,CertificatePolicy.defaults());
        for(int i=0;i<240&&!certified(rig);i++)rig.run(5);
        assertTrue(certified(rig),"the pair certifies");
        long t=rig.epoch[0];long[] cycle={t+50};
        rig.coordinator.ports(new IslandCoordinator.Ports() {
            public boolean ready(long island,PassiveNetwork graph,long start){return true;}
            public Map<Long,PortPlan> plans(long island,PassiveNetwork graph,IslandClock.Slice slice){return Map.of();}
            public void booked(long island,PassiveNetwork graph,long start,long end,PassiveIntervalSolver.Result result){}
            @Override public long replayThrough(long island,PassiveNetwork graph,long committed){return island==rig.coldIsland?cycle[0]:Long.MAX_VALUE;}
        });
        rig.coordinator.controlsMoved(List.of(rig.hotIsland));
        rig.ticks(300);
        assertEquals(t+101,rig.island(rig.hotIsland).clock().committedTick(),"the hot side's slice at t + 101 waits for the cold side's unit");
        assertFalse(rig.coordinator.movedAt(rig.coldIsland,t+80),"a wake past the cycle waits for it");
        assertTrue(rig.island(rig.coldIsland).certificate().isPresent(),"and leaves the cold side at rest");
        assertEquals(t+50,rig.island(rig.coldIsland).clock().committedTick(),"at the cycle's tick");
        // The cycle runs, and the unit has its ports weighed again.
        cycle[0]=Long.MAX_VALUE;rig.coordinator.reconsiderShaftInput(rig.coldIsland);
        rig.ticks(1);
        assertTrue(rig.island(rig.hotIsland).clock().committedTick()>t+101,"the hot side solves on");
        assertTrue(rig.replays.get(rig.coldIsland).stream().anyMatch(s->s.get(1)==t+101),"it read the cold side as of its slice's start: "+rig.replays);
    }
    /**
     * The coupling's wake gate (codebase review R-ST4, item 4), with certificates on: the water pair run twice to rest, then
     * its hot inlet stepped from 90 °C to 100 °C at the same tick t in both, every job of the second run taking 7 ticks more
     * from there. The hot side's first commit, of [t, t + 100), moves the stream its certified cold side read: decision D4
     * wakes the cold side.
     * <ul>
     * <li>Before R-ST4 the wake materialised the cold side to the moment that commit's completion was drained: t + 100 in the
     * first run, t + 107 in the second. The cold side then solved on a grid from there, so every later slice, commit and
     * booking differed. Now it is woken as of t + 100, the end of the slice whose record moved, in both.</li>
     * </ul>
     * At t + 2450, when both runs have committed through t + 2400, the replayed spans, the heat each side booked, the heat in
     * transit and the committed ticks are the same bit for bit.
     */
    @Test void aWokenCertifiedSideSolvesFromItsPartnersCommittedTickWhateverTheJobsTake() {
        var a=waterPair(100,100,CertificatePolicy.defaults());var b=waterPair(100,100,CertificatePolicy.defaults());
        for(int i=0;i<240&&!(certified(a)&&certified(b));i++){a.run(5);b.run(5);}
        assertTrue(certified(a)&&certified(b),"both pairs certify");
        long t=a.epoch[0];
        a.step(a.hotIsland,1,water(373.15,200_000));b.step(b.hotIsland,1,water(373.15,200_000));
        // Every job, the hot side's and the woken cold side's, 7 ticks later: the commits keep their order.
        b.lag=7;
        a.ticks(250);b.ticks(250);
        assertTrue(a.island(a.coldIsland).certificate().isEmpty()&&b.island(b.coldIsland).certificate().isEmpty(),"the hotter stream woke the cold side");
        a.ticks(2200);b.ticks(2200);
        System.out.printf(Locale.ROOT,"coupling wake gate: stepped at %d; cold side committed %d / %d%n",t,a.island(a.coldIsland).clock().committedTick(),b.island(b.coldIsland).clock().committedTick());
        assertEquals(a.replays,b.replays,"every certified side was materialised over the same spans");
        assertEquals(a.heat,b.heat,"the heat each side booked");
        assertEquals(a.coordinator.transits(),b.coordinator.transits(),"the heat in transit");
        for(long island:new long[]{a.hotIsland,a.coldIsland})assertEquals(a.island(island).clock(),b.island(island).clock(),"island "+island+"'s clock");
    }
    /**
     * A read never books (code base review R5): two pairs on the same events, one of them read for presentation every tick.
     * The heat in transit, the ports' bookings, the replayed heat and the committed ticks are the same bits at the end, and
     * the read pair's views show each certified side at the read tick (its certificate's state there), not the stale
     * committed one. Saves (materialising reads) on both then book the same spans again.
     */
    @Test void aPresentationReadEveryTickBooksNothing() {
        var plain=waterPair(100,100,CertificatePolicy.defaults());var read=waterPair(100,100,CertificatePolicy.defaults());
        var plainBookings=new ArrayList<String>();var readBookings=new ArrayList<String>();
        plain.coordinator.ports(bookings(plainBookings));read.coordinator.ports(bookings(readBookings));
        for(int i=0;i<240&&!(certified(plain)&&certified(read));i++){plain.run(5);read.run(5);}
        assertTrue(certified(plain)&&certified(read),"both pairs certify");
        int previews=0;
        for(int t=0;t<2_000;t++) {
            plain.run(.05);read.run(.05);
            for(long island:new long[]{read.hotIsland,read.coldIsland}) {
                var stored=read.island(island);var view=read.coordinator.presentation(island);
                assertEquals(stored.clock(),read.island(island).clock(),"a read moves no clock");
                if(stored.certificate().isEmpty()){assertEquals(stored.clock(),view.clock());continue;}
                long expected=Math.min(read.epoch[0],stored.certificate().orElseThrow().horizonTick()-1);
                assertEquals(expected,view.clock().committedTick(),"the view shows the read tick");
                if(expected>stored.clock().committedTick())previews++;
            }
        }
        assertTrue(previews>0,"a view ran ahead of a committed tick");
        assertEquals(plain.coordinator.transits(),read.coordinator.transits(),"the heat in transit");
        assertEquals(plainBookings,readBookings,"the ports' bookings");
        assertEquals(plain.heat,read.heat,"the replayed heat");
        for(long island:new long[]{plain.hotIsland,plain.coldIsland})assertEquals(plain.island(island).clock(),read.island(island).clock(),"island "+island+"'s clock");
        // The view is the state a materialisation reaches at that tick.
        for(long island:new long[]{plain.hotIsland,plain.coldIsland}) {
            var view=read.coordinator.presentation(island);var materialised=plain.coordinator.snapshot(island);
            assertEquals(materialised.clock().committedTick(),view.clock().committedTick(),"island "+island+"'s tick");
            assertEquals(bits(materialised.graph()),bits(view.graph()),"island "+island+"'s inventories");
        }
        for(long island:new long[]{read.hotIsland,read.coldIsland})read.coordinator.snapshot(island);
        assertEquals(plain.coordinator.transits(),read.coordinator.transits(),"the heat in transit after a save");
        assertEquals(plainBookings,readBookings,"the ports' bookings after a save");
    }
    /**
     * Code base review R23: the settled transit adds the heat each side booked past the side behind in a canonical order (the
     * lower island's side first), so the same coupled pairs registered in either order read it bit for bit alike. At 29 s
     * the sides on 5 s and 3 s cadences stand apart (500 and 540 ticks), so a side's booked heat past the other enters it.
     */
    @Test void theSettledTransitIsTheSameWhicheverOrderTheSidesAreRegisteredIn() {
        var rig=waterPair(100,60,CertificatePolicy.disabled());rig.run(29);
        var forward=rig.reloaded(false);var reversed=rig.reloaded(true);
        assertNotEquals(forward.island(forward.hotIsland).clock().committedTick(),forward.island(forward.coldIsland).clock().committedTick(),"the sides stand apart");
        assertNotEquals(Double.doubleToLongBits(forward.booked()),Double.doubleToLongBits(forward.transit()),"booked heat past the side behind enters the sum");
        assertEquals(Double.doubleToLongBits(forward.transit()),Double.doubleToLongBits(reversed.transit()),"the settled transit");
    }
    private static boolean certified(Rig rig){return rig.island(rig.hotIsland).certificate().isPresent()&&rig.island(rig.coldIsland).certificate().isPresent();}
    /** Ports that record every span booked to them, its boundary energies, moles and pump work bit for bit. */
    private static IslandCoordinator.Ports bookings(List<String> into) {
        return new IslandCoordinator.Ports() {
            public boolean ready(long island,PassiveNetwork graph,long start){return true;}
            public Map<Long,PortPlan> plans(long island,PassiveNetwork graph,IslandClock.Slice slice){return Map.of();}
            public void booked(long island,PassiveNetwork graph,long start,long end,PassiveIntervalSolver.Result result) {
                var b=new StringBuilder().append(island).append(':').append(start).append('-').append(end);
                for(var t:result.boundaries()){b.append(',').append(t.nodeId()).append('=').append(Double.doubleToLongBits(t.totalEnergyJoule()));for(double n:t.moles())b.append('/').append(Double.doubleToLongBits(n));}
                into.add(b.append(",w=").append(Double.doubleToLongBits(result.pumpWorkJoule())).toString());
            }
        };
    }
    /** Every node's moles and internal energy, bit for bit. */
    private static String bits(PassiveNetwork graph) {
        var b=new StringBuilder();
        for(var node:graph.reservoirs()){b.append('|').append(node.id());for(double n:node.inventory().moles())b.append(',').append(Double.doubleToLongBits(n));b.append(',').append(Double.doubleToLongBits(node.inventory().internalEnergy()));}
        return b.toString();
    }

    // ---- a fired heater's coils in two islands (the owner's test of 2026-10-28, F1) ----

    private static final long RADIANT=30,CONVECTION=31;
    /** A fired heater's coil over 100 m² (3.5 MW radiant at full firing) firing to 170 °C, below boiling at 10 bar, its other coil {@code partner}. */
    private static HeatUnit fired(HeatSides.Side side,long partner) {
        return new HeatUnit(HeatSides.Unit.FIRED_HEATER,side,100,partner).withControl(new HeatUnit.Control(HeatUnit.Mode.FIRING,443.15,0,1));
    }
    /** {@code side}'s heat over the island's last interval, W. */
    private static double heatRate(IslandCoordinator.Snapshot island,long side) {
        var last=island.lastResult().orElseThrow();double joule=0;
        for(var b:last.boundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.HEAT&&b.nodeId()==PhysicalFluidTopology.sideIdentity(side))joule+=b.totalEnergyJoule();
        return joule/last.advancedSeconds();
    }
    /**
     * A fired heater whose radiant and convection coils each heat their own water line: two islands. The convection coil
     * reads the radiant coil's heat through the relay as of each slice start, so at steady state its flue gas is the radiant
     * heat over 1000 K, as in one island. When the radiant line's feed warms, the radiant coil fires less, and the certified
     * convection island is woken and follows. The coils book nothing into an exchanger's heat in transit: their heat is fuel.
     */
    @Test void aConvectionCoilInAnotherIslandReadsItsRadiantCoil() {
        var devices=new ArrayList<PhysicalFluidTopology.Device>();
        devices.addAll(line(1,RADIANT,2,0,HeatSides.heaterPassage(100,3),fired(HeatSides.Side.RADIANT,CONVECTION)));
        devices.addAll(line(3,CONVECTION,4,10,HeatSides.heaterPassage(100,3),fired(HeatSides.Side.CONVECTION,RADIANT)));
        var compiled=PhysicalFluidTopology.compile(devices,Map.of(1L,source(1,water(323.15,1_000_000)),2L,sink(2,900_000),3L,source(3,water(323.15,1_000_000)),4L,sink(4,900_000)));
        assertEquals(2,compiled.islands().size(),"each coil in its own island");
        var rig=new Rig(CertificatePolicy.defaults());rig.hotIsland=islandOf(compiled,RADIANT);rig.coldIsland=islandOf(compiled,CONVECTION);
        rig.register(rig.hotIsland,compiled.islands().get((int)rig.hotIsland-1).graph(),100);
        rig.register(rig.coldIsland,compiled.islands().get((int)rig.coldIsland-1).graph(),100);
        rig.run(300);
        double radiant=heatRate(rig.island(rig.hotIsland),RADIANT),convection=heatRate(rig.island(rig.coldIsland),CONVECTION);
        var law=(ConvectionCoil)pipe(rig.island(rig.coldIsland).graph(),CONVECTION).heat();
        System.out.printf(Locale.ROOT,"coils apart: radiant %.0f kW, convection %.0f kW, flue %.0f W/K%n",radiant/1e3,convection/1e3,law.flue());
        assertTrue(radiant>0,"the radiant coil fires");
        assertEquals(ConvectionCoil.flueOf(radiant),law.flue(),1e-3*law.flue(),"the flue gas behind the radiant coil's heat");
        assertTrue(convection>0&&convection<law.flue()*(ConvectionCoil.BRIDGEWALL-323.15),"the convection coil takes part of what the gas holds: "+convection);
        assertTrue(rig.coordinator.transits().isEmpty(),"no heat in transit: "+rig.coordinator.transits());
        assertTrue(rig.island(rig.hotIsland).certificate().isPresent()&&rig.island(rig.coldIsland).certificate().isPresent(),"both steady coils certify");
        rig.step(rig.hotIsland,1,water(433.15,1_000_000));
        rig.run(120);
        double warmed=heatRate(rig.island(rig.hotIsland),RADIANT);
        law=(ConvectionCoil)pipe(rig.island(rig.coldIsland).graph(),CONVECTION).heat();
        System.out.printf(Locale.ROOT,"radiant feed at 160 C: radiant %.0f kW, flue %.0f W/K%n",warmed/1e3,law.flue());
        assertTrue(warmed<.9*radiant,"the warmer feed needs less firing: "+warmed);
        assertEquals(ConvectionCoil.flueOf(warmed),law.flue(),1e-3*law.flue(),"the woken convection coil follows");
    }
    private static final long RELAY_RADIANT=800,RELAY_CONVECTION=801;

    private Rig certificationPair(int producerCadence,int recheckSeconds) {
        return certificationPair(producerCadence,recheckSeconds,true);
    }

    private Rig certificationPair(int producerCadence,int recheckSeconds,boolean furnace) {
        var rig=new Rig(new CertificatePolicy(true,1e-7,1e-6,17_280,1,recheckSeconds));
        rig.hotIsland=1;rig.coldIsland=2;
        var radiant=new PassiveNetwork(List.of(source(31,water(320,300_000)),sink(32,200_000)),
                List.of(new PassiveNetwork.Pipe(RELAY_RADIANT,0,1,STUB)
                        .withHeat(furnace?new FiredCoil(370,1e6,1,RELAY_CONVECTION):certificationSide(RELAY_CONVECTION))));
        var still=new PassiveNetwork(List.of(source(33,water(300,200_000)),sink(34,200_000)),
                List.of(new PassiveNetwork.Pipe(RELAY_CONVECTION,0,1,STUB)
                        .withHeat(furnace?new ConvectionCoil(2000,RELAY_RADIANT,0):certificationSide(RELAY_RADIANT))));
        rig.register(rig.hotIsland,radiant,producerCadence);
        rig.register(rig.coldIsland,still,20);
        return rig;
    }

    private static HeatSide certificationSide(long partner) {
        return new HeatSide(20,HeatCurve.Films.DEFAULT,new double[]{300,300},0,0,partner,1);
    }

    @Test void newlySettledHeatTransitRejectsOldEvidenceWithAnUnchangedPartnerStream() {
        for(boolean settled:new boolean[]{true,false}) {
            var rig=certificationPair(100,0,false);
            rig.lags.put(rig.coldIsland,20);
            rig.ticks(20);
            assertEquals(1,rig.attempts.size());
            var producer=rig.coordinator.coupled.get(RELAY_RADIANT);
            // The producer's donor and rate have not moved. Only the heat it put in transit changed.
            int end=settled?20:40;
            producer.record(new ExchangerCoupling.SideRecord(end,producer.current.stream(),-300));
            producer.book(end-20,end,-300);
            rig.coordinator.transit(RELAY_RADIANT,300);
            if(settled)rig.coordinator.islands.get(rig.hotIsland).clock.rest(20,Long.MAX_VALUE);
            rig.lags.clear();
            rig.drain();

            var reader=rig.coordinator.islands.get(rig.coldIsland);
            assertEquals(20,reader.clock.committedTick());
            if(settled) {
                assertNull(reader.certificate);
                assertEquals("dependencies changed during the interval",reader.refusal);
            } else assertNotNull(reader.certificate,"bookings ahead of the reader do not count as settled transit");
        }
    }

    @Test void aRadiantCommitCannotCertifyAnOutstandingReaderOfThePreviousRate() {
        var rig=certificationPair(20,0);
        rig.ticks(20);
        assertTrue(rig.coordinator.coupled.get(RELAY_RADIANT).current.rate()>1000,"the first partner commit moves the admitted zero read");
        var reader=rig.coordinator.islands.get(rig.coldIsland);
        assertEquals(20,reader.clock.committedTick(),"the already-admitted reader still commits");
        assertNull(reader.certificate);
        assertEquals("dependencies changed during the interval",reader.refusal,"the prior read supplies no replay evidence");

        rig.ticks(20);
        assertTrue(rig.island(rig.coldIsland).certificate().isPresent(),"the unchanged new partner rate lets the reader certify");
    }

    @Test void aKnownLaterPartnerRecordAllowsReplayThroughItsEffectiveTick() {
        var rig=certificationPair(100,0);
        rig.lags.put(rig.coldIsland,100);
        rig.ticks(20);
        assertEquals(1,rig.attempts.size(),"only the convection reader is in flight");
        // A producer record can be available ahead of this reader, whose admitted interval ends at 20.
        var producingSide=rig.coordinator.coupled.get(RELAY_RADIANT);
        producingSide.record(new ExchangerCoupling.SideRecord(60,null,4000));
        producingSide.book(40,60,4000*model.time().seconds(20));
        rig.lags.clear();
        rig.drain();
        assertTrue(rig.island(rig.coldIsland).certificate().isPresent(),"a later change does not discard earlier replay");

        rig.epoch[0]=50;
        var beforeWake=rig.coordinator.snapshot(rig.coldIsland);
        assertEquals(50,beforeWake.clock().committedTick());
        assertTrue(beforeWake.certificate().orElseThrow().saved().isEmpty(),"the ephemeral replay limit cannot survive a checkpoint");
        var restored=rig.reloaded().island(rig.coldIsland);
        assertEquals(50,restored.clock().committedTick(),"the save retains the materialized state before the wake");
        assertTrue(restored.certificate().isEmpty(),"reopening solves before any further progress");
        rig.epoch[0]=85;
        assertEquals(60,rig.coordinator.presentation(rig.coldIsland).clock().committedTick(),"a preview honors the known wake");
        assertEquals(60,rig.coordinator.snapshot(rig.coldIsland).clock().committedTick(),"engine replay stops at the effective tick");

        rig.coordinator.islands.get(rig.hotIsland).clock.rest(60,Long.MAX_VALUE);
        rig.coordinator.coupling.flushWakes();
        assertFalse(rig.island(rig.coldIsland).certificate().isPresent(),"the old certificate ends at the dated change");
    }

    @Test void aDatedChangeAtTheHorizonCannotRenewTheOldCertificate() {
        var rig=certificationPair(100,1);
        rig.ticks(20);
        var previous=rig.coordinator.islands.get(rig.coldIsland).certificate;
        assertNotNull(previous);
        assertEquals(40,previous.horizonTick());

        rig.epoch[0]=40;
        assertTrue(rig.coordinator.movedAt(rig.coldIsland,40));
        var reader=rig.coordinator.islands.get(rig.coldIsland);
        assertEquals(40,reader.clock.committedTick());
        assertNull(reader.certificate);
        assertNull(reader.revalidating,"the old horizon interval was measured under the previous input");
    }

}
