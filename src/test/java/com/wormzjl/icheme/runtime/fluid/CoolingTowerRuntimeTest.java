package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CoolingTowerRuntimeTest {
    private final com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model=FluidTestSupport.networkModel();

    /**
     * Batch 2026-11-10-custom-shader-system (fx-noise): a plume leaves only with air rising through the fill. A reversed
     * draught (air drawn down the stack, negative flow) and still air publish no plume; a rising draught keeps its flow.
     */
    @Test void aReversedDraughtPublishesNoPlume(){
        assertEquals(0,FluidWorldAuthority.plumeAir(-250),"reversed: air leaves by the inlets, not the stack");
        assertEquals(0,FluidWorldAuthority.plumeAir(TowerTransfer.NO_AIR/2),"still air");
        assertEquals(0,FluidWorldAuthority.plumeAir(Double.NaN));
        assertEquals(250,FluidWorldAuthority.plumeAir(250),1e-12);
    }

    private PassiveNetwork basin(){
        var tower=CoolingTower.induced(8,2,2,1);
        var amounts=new double[model.componentCount()];amounts[amounts.length-1]=1;
        double scale=128/model.flashTP(308.15,101325,amounts,()->{}).volume();amounts[amounts.length-1]*=scale;
        var state=model.flashTP(308.15,101325,amounts,()->{});
        var inventory=new PassiveNetwork.Inventory(tower.basinVolume(),PhaseLayout.totalAmounts(state),state.internalEnergy(),state.solids(),CoolingTower.BASIN_DEPTH,true).withTower(tower);
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,state,PassiveNetwork.NodeKind.RESERVOIR,inventory)),List.of());
    }
    private static PhysicalFluidTopology.Position at(int x,int y,int z){return new PhysicalFluidTopology.Position(EventPathWorld.DIM,x,y,z);}
    private static long tower(EventPathWorld w,CoolingTower tower,PhysicalFluidTopology.Port... ports){
        long id=w.ledger.nextIdentity();double volume=tower.basinVolume();
        var device=PhysicalFluidTopology.Device.builder(id,at(1,0,1),Kind.RESERVOIR,NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).ports(List.of(ports)).build();
        var spec=new FluidDeviceSpec(volume,298.15,101325,FluidDeviceSpec.nitrogen(w.catalog).composition(),SlurryFeed.NONE,CoolingTower.BASIN_DEPTH,true,VesselGeometry.prism(volume,CoolingTower.BASIN_DEPTH),tower);
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,spec,0))),id+1,null);
        return id;
    }
    private static FluidDeviceSpec water(double temperature,double pressure){return new FluidDeviceSpec(1,temperature,pressure,FluidDeviceSpec.water(EventPathWorld.CATALOG).composition());}

    @Test void aPumpedLoopKeepsUpWithItsIntervalsAtAColdAndAWarmTarget(){
        for(var control:List.of(CoolingTower.induced(8,2,1,1),CoolingTower.induced(8,2,1,1).withSetPoint(303))){
            var w=new EventPathWorld();w.runTo(20);
            long id=tower(w,control,new PhysicalFluidTopology.Port(at(1,0,0),NORTH,PassiveNetwork.PhasePort.SPRAY),new PhysicalFluidTopology.Port(at(0,0,2),WEST,PassiveNetwork.PhasePort.SPRAY),new PhysicalFluidTopology.Port(at(1,0,4),SOUTH,PassiveNetwork.PhasePort.LIQUID));
            w.place(-1,0,2,Kind.PIPE,WEST,.05);w.place(-2,0,2,Kind.GENERATOR,WEST,water(320,400000),.05);
            w.place(1,0,5,Kind.PIPE,SOUTH,.1);w.place(2,0,5,Kind.PIPE,EAST,.1);
            w.place(3,0,5,Kind.PUMP,EAST,new FlowControl.Pump(.02,800000),null,.1);
            w.place(4,0,5,Kind.PIPE,EAST,.1);w.place(5,0,5,Kind.PIPE,EAST,.1);
            for(int z=4;z>=-1;z--)w.place(5,0,z,Kind.PIPE,NORTH,.1);
            for(int x=4;x>=1;x--)w.place(x,0,-1,Kind.PIPE,WEST,.1);
            w.runTo(2400);w.assertKeptUp(control.setPoint()+" K loop");
            var snapshot=w.coordinator.observe(w.registry.owner(id));var last=snapshot.lastResult().orElseThrow();var rates=last.towers().get(id);
            // Built with the basin empty: the seed gas in the line leaves by the spray inlet and the pump primes.
            int pump=java.util.stream.IntStream.range(0,snapshot.graph().pipes().size()).filter(e->snapshot.graph().pipes().get(e).control() instanceof FlowControl.Pump).findFirst().orElseThrow();
            assertTrue(last.averageMassFlows()[pump]>0,"the pump circulates: "+last.endpointModes());
            assertTrue(rates.loss(rates.fill().losses().length-1)>0,"the fill runs: "+rates);
            assertFalse(new IslandCertificate.Summary(new IslandCertificate.Interval(0,100,snapshot.graph(),last),w.coordinator.model(snapshot.id()).molecularWeights()).flushed,"Evaporation is a rate a steady tower repeats, not a flush");
        }
    }

    /**
     * WP1's measurement (batch 2026-12-04-steam-generation, plan 8a "First step"): the tag pass's counters on the pumped loop
     * above, its makeup pure and at Minecraft water's 110 / 110 mg/kg of hardness and dissolved salts, per committed interval
     * of the tower's island. Pure water carries no tag, so the pass never runs; hard water runs it. The counts per interval
     * are printed for the batch review (an expectation to check, not a gate: 0, 0, 0 and 1, 1, 2).
     */
    @Test void theTagPassCountersOnPureAndHardMakeup(){
        for(boolean hard:new boolean[]{false,true}){
            var w=new EventPathWorld();w.runTo(20);
            var control=CoolingTower.induced(8,2,1,1);
            long id=tower(w,control,new PhysicalFluidTopology.Port(at(1,0,0),NORTH,PassiveNetwork.PhasePort.SPRAY),new PhysicalFluidTopology.Port(at(0,0,2),WEST,PassiveNetwork.PhasePort.SPRAY),new PhysicalFluidTopology.Port(at(1,0,4),SOUTH,PassiveNetwork.PhasePort.LIQUID));
            var makeup=water(320,400000);
            if(hard)makeup=makeup.withContents(java.util.Map.of("hardness",java.util.Map.of("Water",1.1e-4),"dissolved_salts",java.util.Map.of("Water",1.1e-4)));
            w.place(-1,0,2,Kind.PIPE,WEST,.05);w.place(-2,0,2,Kind.GENERATOR,WEST,makeup,.05);
            w.place(1,0,5,Kind.PIPE,SOUTH,.1);w.place(2,0,5,Kind.PIPE,EAST,.1);
            w.place(3,0,5,Kind.PUMP,EAST,new FlowControl.Pump(.02,800000),null,.1);
            w.place(4,0,5,Kind.PIPE,EAST,.1);w.place(5,0,5,Kind.PIPE,EAST,.1);
            for(int z=4;z>=-1;z--)w.place(5,0,z,Kind.PIPE,NORTH,.1);
            for(int x=4;x>=1;x--)w.place(x,0,-1,Kind.PIPE,WEST,.1);
            w.runTo(400);
            boolean enabled=com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED;
            com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reset();com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED=true;
            long intervals=0,passes,factorizations,solves;
            try{
                Optional<PassiveIntervalSolver.Result> seen=Optional.empty();
                while(w.ledger.onlineTick()<2400){
                    w.tick();
                    var island=w.registry.owner(id);if(island==null)continue;
                    var last=w.coordinator.observe(island).lastResult();
                    if(last.isPresent()&&!last.equals(seen)){seen=last;intervals++;}
                }
                passes=com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.tagPasses.sum();
                factorizations=com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.tagFactorizations.sum();
                solves=com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.tagSolves.sum();
            }finally{com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED=enabled;}
            w.assertKeptUp(hard?"hard makeup":"pure makeup");
            System.out.printf(java.util.Locale.ROOT,"WP1_TAG_COUNTERS makeup=%s intervals=%d passes=%d factorizations=%d solves=%d per_interval=%.3f/%.3f/%.3f%n",
                    hard?"110/110":"pure",intervals,passes,factorizations,solves,passes/(double)intervals,factorizations/(double)intervals,solves/(double)intervals);
            assertTrue(intervals>0,"the island commits");
            if(!hard)assertEquals(0,passes,"pure makeup carries no tag: the pass never runs");
            else assertTrue(passes>0,"hard makeup runs the pass");
        }
    }

    /**
     * No stream is refused (COOLING_TOWER_PLAN.md). Ethyl mercaptan at 330 K is above its boiling point at one atmosphere
     * (308 K): it flashes at the nozzle, and what stays liquid evaporates in the fill; the island keeps up without a hold.
     */
    @Test void aPumpedVolatileHydrocarbonFlashesAndEvaporatesWithoutAHold(){
        var w=new EventPathWorld();w.runTo(20);
        long id=tower(w,CoolingTower.induced(8,2,1,1),new PhysicalFluidTopology.Port(at(1,7,0),NORTH,PassiveNetwork.PhasePort.SPRAY),new PhysicalFluidTopology.Port(at(1,0,4),SOUTH,PassiveNetwork.PhasePort.LIQUID));
        double[] oil=new double[model.componentCount()];oil[model.components().indexOf("EthylMercaptan")]=1;
        w.place(1,7,-1,Kind.PIPE,NORTH,.05);w.place(1,7,-2,Kind.PUMP,SOUTH,new FlowControl.Pump(.005,800000),null,.05);
        w.place(1,7,-3,Kind.PIPE,NORTH,.05);w.place(1,7,-4,Kind.GENERATOR,NORTH,new FluidDeviceSpec(1,330,300000,oil),.05);
        w.runTo(600);w.assertKeptUp("pumped hydrocarbon");
        var snapshot=w.coordinator.observe(w.registry.owner(id));
        var rates=snapshot.lastResult().orElseThrow().towers().get(id);
        assertFalse(rates.status().startsWith("NO_SPRAY"),"it sprays: "+rates);assertTrue(rates.massLoss()>0,"it leaves with the air: "+rates);
    }

    @Test void anEmptyBasinPublishesItsFansThroughTheScheduledDisplay(){
        var tower=CoolingTower.induced(8,2,1,1);
        var empty=PassiveNetwork.emptyVessel(1,0,tower.basinVolume(),CoolingTower.BASIN_DEPTH,true,model);
        var node=new PassiveNetwork.Reservoir(1,0,empty.state(),empty.kind(),empty.inventory().withTower(tower));
        var result=new PassiveIntervalSolver(model).solve(new PassiveNetwork(List.of(node),List.of()),1,PassiveIntervalSolver.Settings.defaults(),()->{});
        var rates=result.towers().get(1L);assertNotNull(rates);
        assertEquals(0,rates.fill().speed(),"no spray: the fans have no fill temperature to hold");
        assertEquals(0,rates.massLoss());
        var view=new FluidView(1,0,0,0,"EMPTY",null,0,List.of()).withTank(new FluidView.Tank(CoolingTower.BASIN_DEPTH,true,0,0,tower.basinVolume(),null,null))
            .withTower(new FluidView.Tower(tower,rates));
        var display=TankDisplay.of(view,model.components(),model.molecularWeights(),EventPathWorld.CATALOG,
            com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(EventPathWorld.CATALOG));
        assertEquals(rates.fill().speed(),display.fanSpeed());assertEquals(0,display.level());
    }

    @Test void populatedBasinAndAcceptedAtmosphericReadingsSurviveAnExactCheckpoint(){
        var solved=new PassiveIntervalSolver(model).solve(basin(),.1,new PassiveIntervalSolver.Settings(.1,.1,32),()->{});
        var snapshot=new IslandCoordinator.Snapshot(1,0,solved.graph(),new IslandClock.Snapshot(2,2,4,20),Optional.of(solved),"FULL");
        var checkpoint=new FluidCheckpointCodec.Checkpoint(List.of(new FluidCheckpointCodec.IslandEntry("minecraft:overworld","icheme:tjl20_methane_nitrogen",snapshot)));
        var image=FluidCheckpointCodec.encode(checkpoint,key->key.on(model));
        var loaded=FluidCheckpointCodec.decode(image,key->key.on(model));
        var restored=loaded.islands().getFirst().snapshot();
        assertEquals(solved.graph().reservoirs().getFirst().inventory(),restored.graph().reservoirs().getFirst().inventory());
        assertEquals(solved.towers(),restored.lastResult().orElseThrow().towers());
        var boundary=solved.boundaries().getFirst();var loadedBoundary=restored.lastResult().orElseThrow().boundaries().getFirst();
        assertEquals(boundary.kind(),loadedBoundary.kind());
        assertArrayEquals(boundary.moles(),loadedBoundary.moles());
        assertEquals(boundary.totalEnergyJoule(),loadedBoundary.totalEnergyJoule());
        FluidCheckpointCodecTest.assertSameImage(image,FluidCheckpointCodec.encode(loaded,key->key.on(model)),"populated tower");
    }

    @Test void certificateReplayScalesRecordedAtmosphericAndInventoryDeltas(){
        var before=basin();
        var solved=new PassiveIntervalSolver(model).solve(before,.1,new PassiveIntervalSolver.Settings(.1,.1,32),()->{});
        assertFalse(NetworkReduction.atRest(before,model),"A wet basin still exchanges with the atmosphere");
        var interval=new IslandCertificate.Interval(0,2,before,solved);
        var saved=new IslandCertificate.Saved(2,6,interval,IslandCertificate.Signature.of(model,CertificatePolicy.defaults()));
        // Exercise the saved linear arithmetic independently of the stationarity qualification policy.
        var replayed=IslandCertificate.rebuild(saved,model.molecularWeights()).replay(2,6);
        var initial=solved.graph().reservoirs().getFirst().inventory();
        var end=replayed.graph().reservoirs().getFirst().inventory();
        var exchange=replayed.boundaries().stream().filter(b->b.kind()==ConservativeTransport.BoundaryTransfer.Kind.ATMOSPHERE).findFirst().orElseThrow();
        int water=model.componentCount()-1;
        assertEquals(initial.moles()[water]+exchange.moles()[water],end.moles()[water],1e-7);
        assertEquals(initial.internalEnergy()+exchange.totalEnergyJoule(),end.internalEnergy(),1);
        assertEquals(solved.boundaries().getFirst().totalEnergyJoule()*2,exchange.totalEnergyJoule());
        assertEquals(solved.towers(),replayed.towers(),"Rates remain rates during replay");
    }
    // ---------------- WP7: the tower's makeup and blowdown (steam generation batch, mechanism M2) ----------------

    private static PhysicalFluidTopology.Position lane(int x,int y,int z){return at(x,y,z).withLane(PhysicalFluidTopology.PORT_LANE);}
    /** A hidden port device (as a structure registers a tower's, and a converter's): a void or a generator in the port lane of {@code cell}, its one port facing {@code face}. */
    private static long port(EventPathWorld w,PhysicalFluidTopology.Position cell,PhysicalFluidTopology.Direction face,Kind kind,double pressure,double diameter) {
        long id=w.ledger.nextIdentity();
        var device=PhysicalFluidTopology.Device.builder(id,cell,kind,face,new PipeResistance.Geometry(1,diameter,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),FlowControl.ControlValve.converter())
                .ports(List.of(new PhysicalFluidTopology.Port(cell,face,PassiveNetwork.PhasePort.BULK))).build();
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,water(298.15,pressure),0))),id+1,null);
        return id;
    }
    /** Intake water at {@code temperature}: Minecraft water's 110 / 110 mg/kg of hardness and dissolved salts (220 mg/kg of the tower's TDS). */
    private static FluidDeviceSpec intake(double temperature,double pressure) {
        return water(temperature,pressure).withContents(java.util.Map.of("hardness",java.util.Map.of("Water",1.1e-4),"dissolved_salts",java.util.Map.of("Water",1.1e-4)));
    }
    /**
     * A 10 MW tower (two 8 m cells) with its makeup and blowdown unit, on a heat load the test plays: a return port takes the
     * basin's water at {@code loop} kg/s and a supply port gives the same water back into the spray inlet at 308.15 K one slice
     * later (a heater the test stands for, mass and tags carried exactly). Before {@code filled} the supply fills the basin with
     * water at its start's dissolved solids instead (a placed vessel holds nothing). {@code makeupLine}, {@code blowdownLine}:
     * the player's lines at the MAKEUP and BLOWDOWN nozzles; {@code sprayMakeup}: intake water piped into a second spray inlet
     * instead. The makeup line is 0.025 m, sized to its duty (about twice the 6.2 kg/s steady makeup): the makeup has no bound
     * (batch 2026-12-10-test-world-utilities, WP1), and on the 0.1 m line laid before it co-filled the basin with intake
     * water beside the supply, which then started at 478 mg/kg instead of 553.
     */
    private final class Plant {
        final EventPathWorld w=new EventPathWorld();final CoolingTower tower;
        final long basin,makeupIn,give,take,blowdownOut,supply,ret;final TowerCut towers;
        final double loop,fillRate,fillTds;long filledAt=-1;
        /** The liquid the basin's open top spilled, kg (SPILL bookings at the basin). */
        double spilled;
        double[] held;double[][] heldTags;double heldMass;
        /** What each of the unit's ports moved, in its order (makeup in, makeup give, blowdown take, blowdown out): kg, signed as booked (a void's in is below 0), and hardness, kg. */
        final double[] portKg=new double[4],portHardness=new double[4],portJoule=new double[4];
        /** The port islands seen certified, and the ticks each of the four ports' islands stood certified. */
        final java.util.Set<Long> certifiedIslands=new java.util.TreeSet<>();long certifiedTicks;
        int portIndex(long id){return id==makeupIn?0:id==give?1:id==take?2:id==blowdownOut?3:-1;}
        Plant(boolean makeupLine,boolean blowdownLine,boolean sprayMakeup,double startTds) {
            this(makeupLine,blowdownLine,sprayMakeup,startTds,CoolingTower.induced(8,2,2,1),.025,300000,308.15,1000,239);
        }
        /**
         * The plant on {@code tower}, its makeup line {@code makeupBore} m from intake water at {@code makeupPressure} Pa and
         * {@code makeupTemperature} K; the supply fills the basin at up to {@code fillRate} kg/s (0: the makeup alone fills it)
         * and the heat load circulates {@code loop} kg/s once it is full (0: none).
         */
        Plant(boolean makeupLine,boolean blowdownLine,boolean sprayMakeup,double startTds,CoolingTower tower,double makeupBore,double makeupPressure,double makeupTemperature,double fillRate,double loop) {
            this.tower=tower;this.fillRate=fillRate;this.loop=loop;
            fillTds=startTds;w.runTo(20);
            basin=w.ledger.nextIdentity();double volume=tower.basinVolume();
            var ports=new java.util.ArrayList<>(List.of(new PhysicalFluidTopology.Port(at(1,0,0),NORTH,PassiveNetwork.PhasePort.SPRAY),new PhysicalFluidTopology.Port(at(1,0,4),SOUTH,PassiveNetwork.PhasePort.LIQUID),
                    new PhysicalFluidTopology.Port(at(1,0,1),EAST,PassiveNetwork.PhasePort.SPRAY),new PhysicalFluidTopology.Port(at(1,0,1),WEST,PassiveNetwork.PhasePort.LIQUID)));
            if(sprayMakeup)ports.add(new PhysicalFluidTopology.Port(at(0,0,2),WEST,PassiveNetwork.PhasePort.SPRAY));
            var device=PhysicalFluidTopology.Device.builder(basin,at(1,0,1),Kind.RESERVOIR,NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).ports(ports).build();
            var spec=new FluidDeviceSpec(volume,298.15,101325,FluidDeviceSpec.nitrogen(w.catalog).composition(),SlurryFeed.NONE,CoolingTower.BASIN_DEPTH,true,VesselGeometry.prism(volume,CoolingTower.BASIN_DEPTH),tower);
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(basin,new WorldTopologyLedger.Registration(device,spec,0))),basin+1,null);
            // The unit's four hidden ports: the inner pair at the basin's node cell, the outer pair at the nozzles.
            give=port(w,lane(2,0,1),WEST,Kind.GENERATOR,TowerCut.GENERATOR_PRESSURE,.1);take=port(w,lane(0,0,1),EAST,Kind.VOID,TowerCut.VOID_PRESSURE,.1);
            makeupIn=port(w,lane(6,0,1),EAST,Kind.VOID,TowerCut.VOID_PRESSURE,.1);blowdownOut=port(w,lane(6,0,4),EAST,Kind.GENERATOR,TowerCut.GENERATOR_PRESSURE,.1);
            // Makeup at the return's temperature, so the fill sees plan 3.8's load.
            if(makeupLine){w.place(7,0,1,Kind.PIPE,EAST,makeupBore);w.place(8,0,1,Kind.GENERATOR,EAST,intake(makeupTemperature,makeupPressure),makeupBore);}
            if(blowdownLine){w.place(7,0,4,Kind.PIPE,EAST,.1);w.place(8,0,4,Kind.VOID,EAST,water(298.15,101325),.1);}
            if(sprayMakeup){w.place(-1,0,2,Kind.PIPE,WEST,.02);w.place(-2,0,2,Kind.GENERATOR,WEST,intake(308.15,150000),.02);}
            // The heat load's ports.
            w.place(1,0,-1,Kind.PIPE,NORTH,.4);supply=port(w,lane(1,0,-2),SOUTH,Kind.GENERATOR,TowerCut.GENERATOR_PRESSURE,.4);
            w.place(1,0,5,Kind.PIPE,SOUTH,.4);ret=port(w,lane(1,0,6),NORTH,Kind.VOID,TowerCut.VOID_PRESSURE,.4);
            w.ledger.tower(TowerUnit.empty(basin,makeupIn,give,take,blowdownOut,w.model.components().size()));
            towers=new TowerCut(w.ledger,w.coordinator,w.registry::owner,w.model);
            w.coordinator.ports(IslandCoordinator.Ports.both(IslandCoordinator.Ports.both(w.cut,towers),load()));
        }
        private IslandCoordinator.Ports load() {
            return new IslandCoordinator.Ports() {
                public boolean ready(long island,PassiveNetwork graph,long start){return true;}
                public java.util.Map<Long,PortPlan> plans(long island,PassiveNetwork graph,IslandClock.Slice slice) {
                    var plans=new java.util.HashMap<Long,PortPlan>();var m=w.coordinator.model(island);double dt=slice.seconds(m.time());
                    for(var node:graph.reservoirs()) {
                        if(node.id()==ret)plans.put(ret,new PortPlan(ret,ret,filledAt<0?0:loop,0,null));
                        if(node.id()!=supply)continue;
                        int water=m.components().indexOf("Water");var tags=m.tagModel();
                        if(filledAt<0) {
                            // The fill: water at the start's TDS, half hardness and half dissolved salts.
                            var n=new double[m.componentCount()];n[water]=1;double kg=m.molecularWeights()[water];
                            var kgs=new double[tags.tagCount()][m.componentCount()];kgs[tags.indexOf("hardness")][water]=kg*fillTds/2;kgs[tags.indexOf("dissolved_salts")][water]=kg*fillTds/2;
                            plans.put(supply,new PortPlan(supply,supply,fillRate(graph,dt),298.15,n,com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY,Double.NaN,tags.set(kgs)));
                        } else if(held!=null&&heldMass>1e-6&&held.length==m.componentCount()) {
                            double rate=Math.min(loop,heldMass/dt*PortAccounts.TAKE_MARGIN);
                            plans.put(supply,new PortPlan(supply,supply,rate,308.15,held.clone(),com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY,Double.NaN,heldTags==null?null:tags.set(copy(heldTags)),heldMass/dt*PortAccounts.TAKE_MARGIN));
                        } else plans.put(supply,PortAccounts.idle(node,supply));
                    }
                    return plans;
                }
                public void booked(long island,PassiveNetwork graph,long start,long end,PassiveIntervalSolver.Result result) {
                    var m=w.coordinator.model(island);
                    for(var b:result.boundaries())if(b.nodeId()==basin&&b.kind()==ConservativeTransport.BoundaryTransfer.Kind.SPILL){var n=b.moles();var mw=m.molecularWeights();for(int i=0;i<n.length;i++)spilled+=Math.abs(n[i]*mw[i]);}
                    // The unit's audit: what its ports moved, read off the same bookings it reads.
                    for(var b:result.boundaries()){int k=portIndex(b.nodeId());if(k<0||b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE)continue;var n=b.moles();var mw=m.molecularWeights();for(int i=0;i<n.length;i++)portKg[k]+=n[i]*mw[i];portJoule[k]+=b.totalEnergyJoule();}
                    int hard=m.tagModel().indexOf("hardness");
                    for(var b:result.tagBoundaries()){int k=portIndex(b.nodeId());if(k<0||hard<0||b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE)continue;for(double x:b.kg().kg()[hard])portHardness[k]+=x;}
                    for(var b:result.boundaries()) {
                        if(b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE||filledAt<0||(b.nodeId()!=ret&&b.nodeId()!=supply))continue;
                        if(held==null||held.length!=m.componentCount()){held=new double[m.componentCount()];heldTags=null;}
                        var n=b.moles();for(int i=0;i<n.length;i++)held[i]=Math.max(0,held[i]-n[i]);
                        heldMass=PortAccounts.mass(m.molecularWeights(),held);
                    }
                    for(var b:result.tagBoundaries()) {
                        if(b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE||filledAt<0||(b.nodeId()!=ret&&b.nodeId()!=supply))continue;
                        var kg=b.kg().kg();if(heldTags==null)heldTags=new double[kg.length][kg[0].length];
                        // A tag boundary is a magnitude (as BoilerCut.credit reads it): the return takes it in, the supply gives it out.
                        double sign=b.nodeId()==ret?1:-1;
                        for(int t=0;t<kg.length;t++)for(int c=0;c<kg[t].length;c++)heldTags[t][c]=Math.max(0,heldTags[t][c]+sign*kg[t][c]);
                    }
                }
            };
        }
        /** The fill's rate: up to {@code fillRate}, never past the basin's level (its liquid volume over one slice at 1000 kg/m³). */
        private double fillRate(PassiveNetwork graph,double dt) {
            for(var node:graph.reservoirs())if(node.id()==basin){double v=node.state().liquidSlotVolume()+node.state().aqueousSlotVolume();return Math.max(0,Math.min(fillRate,(tower.basinVolume()-v)*1000/dt));}
            return fillRate;
        }
        private static double[][] copy(double[][] a){var out=new double[a.length][];for(int i=0;i<a.length;i++)out[i]=a[i].clone();return out;}
        /** Runs to {@code tick}, switching the supply from the fill to the loop once the basin holds its level. */
        void runTo(long tick) {
            while(w.ledger.onlineTick()<tick) {
                w.tick();
                for(long port:new long[]{makeupIn,give,take,blowdownOut}){Long i=w.registry.owner(port);if(i!=null&&w.coordinator.certified(i)){certifiedIslands.add(i);certifiedTicks++;}}
                if(filledAt<0) {
                    var island=w.registry.owner(basin);if(island==null)continue;
                    var node=w.coordinator.observe(island).graph().reservoirs().stream().filter(r->r.id()==basin).findFirst().orElse(null);
                    if(node!=null&&node.state().liquidSlotVolume()+node.state().aqueousSlotVolume()>=.999*tower.basinVolume())filledAt=w.ledger.onlineTick();
                }
            }
        }
        PassiveNetwork.Reservoir basinNode(){return w.coordinator.observe(w.registry.owner(basin)).graph().reservoirs().stream().filter(r->r.id()==basin).findFirst().orElseThrow();}
        TowerExchange.Rates rates(){return w.coordinator.observe(w.registry.owner(basin)).lastResult().orElseThrow().towers().get(basin);}
    }

    /**
     * Plan 3.8 on the model (WP7): a 10 MW tower, its makeup on a line of intake water (220 mg/kg) and its blowdown to an
     * outfall, holds its basin's level and 550 mg/kg; the evaporation, the blowdown and the makeup each stand within 5 % of
     * {@code TowerLawsTest}'s 3.64, 2.43 and 6.07 kg/s (2.5 cycles: {@code B = E / 1.5}, the makeup {@code E + B}).
     *
     * <p>Its makeup and blowdown lines rest at that load once the fill has settled, over the second half (batch
     * 2026-12-23-tower-rest), and a cut that loads the saved unit plans
     * each of its ports bit for bit as the running one.</p>
     */
    @Test void aTenMegawattTowerHoldsItsLevelAndItsDissolvedSolids(){
        // The supply fills the basin at 553 mg/kg; the makeup, on a line sized to its duty, holds it there with the blowdown.
        var p=new Plant(true,true,false,553e-6);
        p.runTo(30000);
        assertTrue(p.filledAt>0,"the basin fills");
        long from=p.w.ledger.onlineTick();double makeup=0,blowdown=0,evaporation=0;int n=0;var awake=new int[4];var ports=new long[]{p.makeupIn,p.give,p.take,p.blowdownOut};
        // 1200 s of decisions: the level loop swings with the rig's one-slice return, the mean is the steady state.
        while(p.w.ledger.onlineTick()<from+24000){
            p.runTo(p.w.ledger.onlineTick()+100);
            var r=p.towers.rates(p.basin);makeup+=r[0];blowdown+=r[1];evaporation+=p.rates().waterLoss();n++;
            if(n>120)for(int k=0;k<4;k++)if(!p.w.coordinator.certified(p.w.registry.owner(ports[k])))awake[k]++;
        }
        makeup/=n;blowdown/=n;evaporation/=n;
        p.w.assertKeptUp("10 MW tower with its makeup and blowdown");
        var s=p.towers.sample(p.basin);
        System.out.printf(java.util.Locale.ROOT,"WP7_TOWER_RUN filled=%d evaporation=%.4f blowdown=%.4f makeup=%.4f tds=%.1f volume=%.3f duty=%.4e alarms=%s overdrawn=%d clamped=%.3e%n",
                p.filledAt,evaporation,blowdown,makeup,s.concentration()*1e6,s.liquidVolume(),p.rates().coolingDutyWatt(),p.towers.alarms(p.basin),p.towers.overdrawn(),p.towers.clamped());
        assertEquals(3.6416,evaporation,.05*3.6416,"the evaporation");
        assertEquals(2.4277,blowdown,.05*2.4277,"the blowdown");
        assertEquals(6.0693,makeup,.05*6.0693,"the makeup");
        assertEquals(550,s.concentration()*1e6,.05*550,"the basin's dissolved solids");
        assertEquals(p.tower.basinVolume(),s.liquidVolume(),.02*p.tower.basinVolume(),"the basin's level");
        assertEquals(java.util.Set.of(),p.towers.alarms(p.basin));
        assertEquals(0,p.towers.overdrawn());
        System.out.println("TOWER_REST awake of the last "+(n-120)+" cycles: makeup line="+awake[0]+" basin="+awake[1]+" outfall="+awake[3]);
        assertTrue(awake[0]<=.1*(n-120)&&awake[3]<=.1*(n-120),"the makeup and blowdown lines rest: awake "+awake[0]+" and "+awake[3]+" of the last "+(n-120)+" cycles");
        // The saved unit in a cut of its own: the same plan at every port, the last credits with it.
        var saved=FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(p.w.ledger.snapshot()),p.w.ledger.onlineTick(),k->p.w.model).towers().get(p.basin);
        var loaded=new TowerCut(p.w.ledger,p.w.coordinator,p.w.registry::owner,p.w.model);long now=p.w.ledger.onlineTick();
        var running=new PortPlan[4];for(int k=0;k<4;k++)running[k]=plan(p.w,p.towers,ports[k],now);
        p.w.ledger.tower(saved);
        for(int k=0;k<4;k++)assertEquals(running[k],plan(p.w,loaded,ports[k],now),"port "+k+" of the loaded tower");
        assertNotNull(running[1].moles(),"the makeup gives");assertNotNull(running[3].moles(),"the blowdown gives");
        audit(p);
    }
    /** What {@code cut} plans at {@code port} over a cycle from {@code tick}. */
    private static PortPlan plan(EventPathWorld w,TowerCut cut,long port,long tick) {
        long island=w.registry.owner(port);var graph=w.coordinator.observe(island).graph();
        return cut.plan(island,graph,graph.reservoirs().stream().filter(r->r.id()==port).findFirst().orElseThrow(),new IslandClock.Slice(tick,tick+TowerCut.CYCLE_TICKS,1));
    }

    /**
     * Batch review F2: the basin's island held for an hour of process time (its worker fails every attempt) while the makeup
     * line keeps running (the unit waits for it while it is retried, and then runs on). The makeup stops once GIVE holds three cycles of its measure (one more than an outlet keeps, {@code UnitCut.outletRate}), the makeup's plan in force and at least
     * the tower's steady makeup (batch 2026-12-10-test-world-utilities, WP1: 9.50 kg/s on 10 MW), so GIVE stays within four
     * cycles of it (190 kg at the steady makeup and the test's 5 s cycle), and the unit's audit stays exact.
     */
    @Test void aHeldBasinStopsItsMakeupBeforeGiveOutgrowsFourCycles(){
        var p=new Plant(true,true,false,553e-6);
        p.runTo(6000);
        assertTrue(p.filledAt>0,"the basin fills");
        long island=p.w.registry.owner(p.basin);p.w.failing.add(island);
        var time=p.w.model.time();long hour=(long)Math.ceil(3600/time.seconds(1));
        double bound=(TowerCut.HELD_CYCLES+1)*time.seconds(TowerCut.CYCLE_TICKS)*Math.max(TowerLaws.steadyMakeup(p.tower),p.towers.rates(p.basin)[0]),most=0;
        var mw=p.w.model.molecularWeights();
        for(long end=p.w.ledger.onlineTick()+hour;p.w.ledger.onlineTick()<end;) {
            p.runTo(p.w.ledger.onlineTick()+100);
            most=Math.max(most,PortAccounts.mass(mw,p.w.ledger.tower(p.basin).held(TowerUnit.Account.GIVE).account().moles()));
        }
        System.out.printf(java.util.Locale.ROOT,"WP7_F2 held=%s hour_ticks=%d give_most=%.3f bound=%.3f makeup=%.4f%n",p.w.coordinator.observe(island).status(),hour,most,bound,p.towers.rates(p.basin)[0]);
        assertTrue(p.w.coordinator.observe(island).status().startsWith("HELD"),"the basin's island held: "+p.w.coordinator.observe(island).status());
        assertTrue(most>0&&most<=bound,"GIVE within four cycles of its measure: "+most+" of "+bound);
        assertEquals(0,p.towers.rates(p.basin)[0],"the makeup stopped");
        audit(p);
    }

    /**
     * Batch review G1: a net return into the makeup's generator since the last decision leaves the makeup's net mass below
     * 0. The unit saves that (signed) state, a save reads it back, and a cut that loads it decides on it: the level law pairs
     * the basin's change with the signed net makeup.
     */
    @Test void aNetReturnIntoTheMakeupSavesLoadsAndDecides(){
        var p=new Plant(true,true,false,553e-6);
        p.runTo(6000);
        assertTrue(p.filledAt>0,"the basin fills");
        var w=p.w;long island=w.registry.owner(p.give);var graph=w.coordinator.observe(island).graph();var own=w.coordinator.model(island).components();
        double given=w.ledger.tower(p.basin).state().given(),back=given+20;int water=own.indexOf("Water");
        var n=new double[own.size()];n[water]=-back/w.coordinator.model(island).molecularWeights()[water];
        var transfer=new ConservativeTransport.BoundaryTransfer(p.give,n,-back*4186*35,com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY,0,ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE);
        long now=w.ledger.onlineTick();
        p.towers.booked(island,graph,now,now+1,new PassiveIntervalSolver.Result(graph,.05,new double[0],1,0,0,List.of(transfer),java.util.Map.of(),List.of(),new double[0],new double[0],List.of(),List.of(),java.util.Map.of()));
        var state=w.ledger.tower(p.basin).state();
        System.out.printf(java.util.Locale.ROOT,"WP7_G1 given_before=%.3f returned=%.3f given_after=%.3f returned_count=%d%n",given,back,state.given(),p.towers.returned());
        assertEquals(given-back,state.given(),1e-9*back,"the makeup's net mass, signed");
        assertTrue(state.given()<0,"a net return: below 0");
        assertEquals(1,p.towers.returned(),"RETURNED counts it");
        var saved=FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(w.ledger.snapshot()),w.ledger.onlineTick(),k->w.model).towers().get(p.basin);
        assertEquals(withoutCredits(state),withoutCredits(saved.state()),"the signed state reads back");
        assertArrayEquals(state.giveCredit().account().moles(),saved.state().giveCredit().account().moles(),0,"and the last credit to GIVE");
        assertEquals(state.giveCredit().account().energy(),saved.state().giveCredit().account().energy());
        // A cut that loads the saved unit decides on it.
        w.ledger.tower(saved);
        var loaded=new TowerCut(w.ledger,w.coordinator,w.registry::owner,w.model);
        w.coordinator.ports(IslandCoordinator.Ports.both(IslandCoordinator.Ports.both(w.cut,loaded),p.load()));
        long cycle=state.nextCycle();
        p.runTo(cycle+2*TowerCut.CYCLE_TICKS);
        var after=w.ledger.tower(p.basin).state();var rates=loaded.rates(p.basin);
        System.out.printf(java.util.Locale.ROOT,"WP7_G1 loaded next=%d->%d makeup=%.4f blowdown=%.4f%n",cycle,after.nextCycle(),rates[0],rates[1]);
        assertTrue(after.nextCycle()>cycle,"the loaded cut decided");
        assertTrue(Double.isFinite(rates[0])&&rates[0]>=0&&Double.isFinite(rates[1])&&rates[1]>=0,"its rates: "+rates[0]+", "+rates[1]);
    }

    private static TowerUnit.State withoutCredits(TowerUnit.State s){return new TowerUnit.State(s.nextCycle(),s.makeup(),s.blowdown(),s.sample(),s.given(),s.taken(),s.giveBasis(),s.outBasis(),null,null);}

    /** The unit's audit: each stream's accounts hold exactly what its void took less what its generator gave, in mass and hardness. */
    private static void audit(Plant p){
        var u=p.w.ledger.tower(p.basin);var mw=p.w.model.molecularWeights();int hard=p.w.model.tagModel().indexOf("hardness");
        java.util.function.ToDoubleFunction<TowerUnit.Account> kg=a->PortAccounts.mass(mw,u.held(a).account().moles());
        java.util.function.ToDoubleFunction<TowerUnit.Account> hardness=a->{var t=u.held(a).tags();if(t==null)return 0;var v=t.byId().get("hardness");if(v==null)return 0;double x=0;for(double y:v)x+=y;return x;};
        double makeupHeld=kg.applyAsDouble(TowerUnit.Account.MAKEUP)+kg.applyAsDouble(TowerUnit.Account.GIVE),blowdownHeld=kg.applyAsDouble(TowerUnit.Account.BLOWDOWN)+kg.applyAsDouble(TowerUnit.Account.OUT);
        double makeupMoved=-p.portKg[0]-p.portKg[1],blowdownMoved=-p.portKg[2]-p.portKg[3];
        System.out.printf(java.util.Locale.ROOT,"WP7_AUDIT makeup in=%.3f given=%.3f held=%.6f blowdown taken=%.3f out=%.3f held=%.6f hardness makeup=%.9f/%.9f blowdown=%.9f/%.9f%n",
                -p.portKg[0],p.portKg[1],makeupHeld,-p.portKg[2],p.portKg[3],blowdownHeld,p.portHardness[0]-p.portHardness[1],hardness.applyAsDouble(TowerUnit.Account.MAKEUP)+hardness.applyAsDouble(TowerUnit.Account.GIVE),
                p.portHardness[2]-p.portHardness[3],hardness.applyAsDouble(TowerUnit.Account.BLOWDOWN)+hardness.applyAsDouble(TowerUnit.Account.OUT));
        System.out.printf(java.util.Locale.ROOT,"WP7_CERTIFY islands=%s certifiedPortTicks=%d crossed=%d%n",p.certifiedIslands,p.certifiedTicks,p.towers.crossed());
        assertEquals(0,p.towers.crossed(),"no port booking ends past a cycle that has not run");
        assertTrue(-p.portKg[0]>100&&-p.portKg[2]>100,"both streams ran");
        assertEquals(makeupMoved,makeupHeld,1e-9*-p.portKg[0],"the makeup's accounts hold what it took less what it gave");
        assertEquals(blowdownMoved,blowdownHeld,1e-9*-p.portKg[2],"the blowdown's accounts likewise");
        assertEquals(p.portHardness[0]-p.portHardness[1],hardness.applyAsDouble(TowerUnit.Account.MAKEUP)+hardness.applyAsDouble(TowerUnit.Account.GIVE),1e-9*Math.max(1e-6,p.portHardness[0]),"the makeup's hardness");
        assertEquals(p.portHardness[2]-p.portHardness[3],hardness.applyAsDouble(TowerUnit.Account.BLOWDOWN)+hardness.applyAsDouble(TowerUnit.Account.OUT),1e-9*Math.max(1e-6,p.portHardness[2]),"the blowdown's hardness");
    }

    /** The mode of {@code port}'s boundary valve over its island's last interval and its mass flow (kg/s); null before one. */
    private static Object[] portValve(EventPathWorld w,long port){
        Long island=w.registry.owner(port);
        if(island==null||w.coordinator.lastResult(island).isEmpty())return null;
        var r=w.coordinator.lastResult(island).get();var pipes=r.graph().pipes();
        var nodes=r.graph().reservoirs();
        for(int e=0;e<pipes.size();e++){
            var pipe=pipes.get(e);
            if(pipe.control() instanceof FlowControl.ControlValve v&&PortPlan.COLUMN_SENSOR.equals(v.sensor())&&(nodes.get(pipe.first()).id()==port||nodes.get(pipe.second()).id()==port))
                return new Object[]{r.endpointModes().get(e),Math.abs(r.averageMassFlows()[e])};
        }
        return null;
    }

    /**
     * Batch 2026-12-10-test-world-utilities, WP1: an empty basin fills through its makeup at its line's rate, with no makeup
     * bound. The test world's tower (WP2): six 8 m cells, a 384 m³ basin, its makeup on a 0.2 m line from intake water at
     * 4 bar and 298.15 K, its blowdown to an outfall, no heat load, at the game's time factor of 4 (a 20 s cycle).
     * <ul>
     * <li>While it fills, the makeup's valve stands fully open and the line's rate arrives, far below the plan. LEVEL_LOW, a
     * plain level alarm (the owner's decision D2), stands at each decision exactly where the basin is under 0.9 of its level,
     * and at none after the level is reached.</li>
     * <li>The overshoot over the level (the plan's step 6) stays within 1 % of it, far under the spill (1 m over the level,
     * {@code OpenVessel.FREEBOARD}): the level law counts the water in transit in GIVE. The numbers are printed for the
     * review, with the give run's flow and its valve's mode.</li>
     * <li>The unit's accounts hold exactly what its makeup took less what it gave, in mass, hardness and energy.</li>
     * </ul>
     */
    @Test void anEmptyBasinFillsThroughItsMakeupAtItsLinesRate(){
        EventPathWorld.time=com.wormzjl.icheme.science.fluid.SimulationTime.of(4);
        try{
            var p=new Plant(true,true,false,0,CoolingTower.induced(8,2,6,1),.2,4e5,298.15,0,0);
            double level=TowerLaws.level(p.tower),cycle=p.w.model.time().seconds(TowerCut.CYCLE_TICKS);
            double most=0;long end=Long.MAX_VALUE;double taken=0;
            var plans=new java.util.ArrayList<Double>();var rates=new java.util.ArrayList<Double>();var modes=new java.util.ArrayList<Object>();var gives=new java.util.ArrayList<String>();
            var filling=java.util.EnumSet.noneOf(EquipmentAlarm.class);var seen=java.util.EnumSet.noneOf(EquipmentAlarm.class);
            var trace=new StringBuilder();int k=0,low=0,mismatched=0;var after=java.util.EnumSet.noneOf(EquipmentAlarm.class);
            while(p.w.ledger.onlineTick()<end&&p.w.ledger.onlineTick()<200000){
                long from=p.w.ledger.onlineTick();
                for(long t=from+1;t<=from+TowerCut.CYCLE_TICKS;t++){
                    p.runTo(t);
                    var island=p.w.registry.owner(p.basin);
                    if(island!=null){var node=p.basinNode();most=Math.max(most,node.state().liquidSlotVolume()+node.state().aqueousSlotVolume());}
                }
                double in=-p.portKg[0]-taken;taken=-p.portKg[0];
                var alarms=p.towers.alarms(p.basin);seen.addAll(alarms);
                var inForce=p.towers.rates(p.basin);double plan=inForce==null?0:inForce[0];
                if(p.filledAt<0){filling.addAll(alarms);plans.add(plan);rates.add(in/cycle);var v=portValve(p.w,p.makeupIn);modes.add(v==null?null:v[0]);
                    var g=portValve(p.w,p.give);gives.add(g==null?"-":String.format(java.util.Locale.ROOT,"%s@%.1f",g[0],(double)g[1]));}
                else if(end==Long.MAX_VALUE)end=p.filledAt+40L*TowerCut.CYCLE_TICKS;
                var s=p.towers.sample(p.basin);
                boolean lowNow=alarms.contains(EquipmentAlarm.LEVEL_LOW);
                if(s!=null&&lowNow!=s.liquidVolume()<TowerLaws.levelLow(p.tower))mismatched++;
                if(p.filledAt<0&&lowNow)low++;
                if(p.filledAt>=0)after.addAll(alarms);
                if(k<12||k%10==0)trace.append(String.format(java.util.Locale.ROOT," %d:%.1f/%.1f/%.1f%s",k,s==null?Double.NaN:s.liquidVolume(),plan,in/cycle,alarms.isEmpty()?"":alarms.toString()));
                k++;
            }
            // First, since it brings the resting lines up to now: they book what they moved meanwhile.
            p.w.assertKeptUp("an empty basin's fill");
            var u=p.w.ledger.tower(p.basin);var mw=p.w.model.molecularWeights();
            double makeupHeld=PortAccounts.mass(mw,u.held(TowerUnit.Account.MAKEUP).account().moles())+PortAccounts.mass(mw,u.held(TowerUnit.Account.GIVE).account().moles());
            double makeupJoule=u.held(TowerUnit.Account.MAKEUP).account().energy()+u.held(TowerUnit.Account.GIVE).account().energy();
            System.out.printf(java.util.Locale.ROOT,"TOWER_FILL basin=%.1f m3 cycle=%.0f s filled=%d (%.0f s) most=%.3f m3 (%+.3f %% of the level, %+.1f mm; spill at %+.0f mm) spilled=%.3f kg fill cycles=%d plans=%s rates=%s modes=%s gives=%s filling=%s seen=%s low=%d mismatched=%d after=%s%n"
                            +" makeup took=%.1f gave=%.1f held=%.6f joule took=%.6e gave=%.6e held=%.6e%n trace:%s%n",
                    level,cycle,p.filledAt,p.w.model.time().seconds(p.filledAt),most,100*(most-level)/level,1000*(most-level)/p.tower.area(),1000*OpenVessel.FREEBOARD,p.spilled,plans.size(),plans,rates,modes,gives,filling,seen,low,mismatched,after,
                    -p.portKg[0],p.portKg[1],makeupHeld,-p.portJoule[0],p.portJoule[1],makeupJoule,trace);
            assertTrue(p.filledAt>0,"the basin fills");
            // While it fills, the line sets the makeup: every cycle whose plan stands well above what the line carries gets the
            // line's rate, its valve fully open.
            double line=rates.get(3);int short_=0;
            for(int c=3;c<rates.size()-1;c++){
                if(!(plans.get(c)>1.5*line))continue;
                short_++;
                assertEquals(line,rates.get(c),.03*line,"cycle "+c+": the line's rate, far below the plan "+plans.get(c));
                assertEquals(FlowControl.Mode.VALVE_OPEN,modes.get(c),"cycle "+c+": the makeup's valve stands open");
            }
            assertTrue(short_>=3,"the line, not a bound, sets the makeup while the void runs: "+short_+" of "+rates.size());
            assertTrue(low>0,"LEVEL_LOW stands while the basin fills: "+filling);
            assertEquals(0,mismatched,"LEVEL_LOW stands exactly where the basin is under 0.9 of its level");
            assertFalse(after.contains(EquipmentAlarm.LEVEL_LOW),"no LEVEL_LOW once the level is reached: "+after);
            assertEquals(0,p.spilled,"the overshoot spills nothing");
            assertTrue(most<=1.01*level,"the overshoot within 1 % of the level: "+most+" of "+level);
            assertEquals(-p.portKg[0]-p.portKg[1],makeupHeld,1e-9*-p.portKg[0],"the makeup's accounts hold what it took less what it gave");
            assertEquals(-p.portJoule[0]-p.portJoule[1],makeupJoule,1e-9*Math.abs(p.portJoule[0]),"and its energy");
            assertEquals(0,p.towers.crossed(),"no port booking ends past a cycle that has not run");
            assertEquals(0,p.towers.overdrawn());
        }finally{
            EventPathWorld.time=com.wormzjl.icheme.science.fluid.SimulationTime.ONLINE;
        }
    }

    /** A blowdown nozzle with no line: the OUT account fills, the blowdown stops, the basin stays salty: BLOWDOWN_HELD and HIGH_TDS. */
    @Test void anUnpipedBlowdownRaisesItsAlarms(){
        var p=new Plant(true,false,false,650e-6);
        p.runTo(6000);
        var alarms=p.towers.alarms(p.basin);
        System.out.println("WP7_UNPIPED alarms="+alarms+" rates="+java.util.Arrays.toString(p.towers.rates(p.basin))+" tds="+p.towers.sample(p.basin).concentration()*1e6);
        assertTrue(alarms.contains(EquipmentAlarm.BLOWDOWN_HELD),"held: "+alarms);
        assertTrue(alarms.contains(EquipmentAlarm.HIGH_TDS),"over its target with the blowdown at its most: "+alarms);
        assertEquals(0,p.towers.rates(p.basin)[1],"a held blowdown takes nothing");
        assertEquals(0,p.towers.overdrawn());
    }

    /**
     * Makeup piped into the common spray inlet (no line at the MAKEUP nozzle): the unit plans no makeup, the player's water
     * sets the level, and the blowdown law still holds the dissolved solids at or below their target.
     */
    @Test void makeupByTheSprayInletStillHoldsTheDissolvedSolids(){
        var p=new Plant(false,true,true,550e-6);
        p.runTo(9000);
        var s=p.towers.sample(p.basin);
        System.out.println("WP7_SPRAY_MAKEUP rates="+java.util.Arrays.toString(p.towers.rates(p.basin))+" tds="+s.concentration()*1e6+" volume="+s.liquidVolume()+" alarms="+p.towers.alarms(p.basin));
        assertEquals(0,p.towers.rates(p.basin)[0],"no makeup line: the unit plans none");
        assertTrue(s.concentration()<=1.05*550e-6,"held at or below the target: "+s.concentration());
        assertFalse(p.towers.alarms(p.basin).contains(EquipmentAlarm.HIGH_TDS));
        assertEquals(0,p.towers.overdrawn());
    }
}
