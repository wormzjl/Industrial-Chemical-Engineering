package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.runtime.control.ConverterCommands;
import com.wormzjl.icheme.science.fluid.conversion.ConversionLaws;
import com.wormzjl.icheme.science.fluid.conversion.ConversionRules;
import com.wormzjl.icheme.science.fluid.conversion.ConversionRule;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The fluid converters on the islands' port mechanism (batch 2026-11-12-fluid-conversion, W2; plan 2, 3.2, 3.5 and 5): an
 * open 1 m3 tank with a drain port (a void behind its valve, at the bottom) and a fill port (a generator behind its valve,
 * at the top), and a Forge tank, on the fixture rules' water rule. What crossed the ports equals the Forge tank's volume
 * change by the volume laws and the islands' boundary bookings; a full destination or an empty source moves nothing and
 * holds nothing; a superseded or lapsed reservation is released; balance mode stops inside its deadband; the facts round-trip.
 */
class ConvertersTest {
    static final String WATER="minecraft:water";

    /** The island's bookings at the converter's ports, summed (the ledger the solver keeps). */
    static final class Counting implements IslandCoordinator.Ports {
        final IslandCoordinator.Ports inner;final Set<Long> nodes;final EventPathWorld world;
        double drainMass,drainEnergy,fillMass,fillEnergy;int drainSlices,fillSlices;final List<Long> booked=new ArrayList<>();
        /** The tags booked at the fill port, kg by tag id, signed (entered positive). */
        final Map<String,Double> fillTags=new HashMap<>();
        /** The tags the lines' first fills booked ({@code MINT}), kg by tag id. */
        final Map<String,Double> mintTags=new HashMap<>();
        Counting(IslandCoordinator.Ports inner,EventPathWorld world,Set<Long> nodes){this.inner=inner;this.world=world;this.nodes=nodes;}
        long drain,fill;
        public boolean ready(long island,PassiveNetwork graph,long start){return inner.ready(island,graph,start);}
        public Map<Long,PortPlan> plans(long island,PassiveNetwork graph,IslandClock.Slice slice){return inner.plans(island,graph,slice);}
        public void booked(long island,PassiveNetwork graph,long start,long end,PassiveIntervalSolver.Result result) {
            var w=world.coordinator.model(island).molecularWeights();
            for(var b:result.boundaries()) {
                if(b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE)continue;
                double m=0;var n=b.moles();for(int i=0;i<n.length;i++)m+=n[i]*w[i];
                if(b.nodeId()==drain&&m!=0){drainMass+=-m;drainEnergy+=-b.totalEnergyJoule();drainSlices++;}
                if(b.nodeId()==fill&&m!=0){fillMass+=m;fillEnergy+=b.totalEnergyJoule();fillSlices++;}
            }
            var axis=world.coordinator.model(island).tagModel();
            for(var tb:result.tagBoundaries())if(tb.nodeId()==fill)for(int t=0;t<axis.tagCount();t++)if(tb.kg().total(t)!=0)fillTags.merge(axis.tags().get(t).id(),tb.direction()*tb.kg().total(t),Double::sum);
            for(var tb:result.tagBoundaries())if(tb.kind()==ConservativeTransport.BoundaryTransfer.Kind.MINT)for(int t=0;t<axis.tagCount();t++)mintTags.merge(axis.tags().get(t).id(),tb.direction()*tb.kg().total(t),Double::sum);
            booked.add(end);inner.booked(island,graph,start,end,result);
        }
        public void decide(){inner.decide();}
    }
    record Rig(EventPathWorld world,Converters converters,Counting counting,long vessel) {
        ConverterUnit unit(){return converters.unit(vessel);}
        Converters.Tank tank(){return converters.tank(vessel);}
        long island(){return world.registry.owner(vessel);}
        PassiveNetwork.Reservoir node(){for(var n:world.coordinator.observe(island()).graph().reservoirs())if(n.id()==vessel)return n;throw new AssertionError("no vessel");}
        String describeAll(){var b=new StringBuilder("registered="+world.registry.registrations().keySet()+" events="+world.ledger.events().size()+" ");for(var s:world.coordinator.snapshots())b.append(world.describe(s.id()));return b.toString();}
        /** The vessel's water, kg. */
        double water(){var n=node();var m=world.coordinator.model(island());int w=m.components().indexOf("Water");return n.inventory().moles()[w]*m.molecularWeight(w);}
        /** Runs until {@code slices} more bookings moved fluid through {@code drain} or the fill port. */
        void slices(int slices,boolean drain) {
            int start=drain?counting.drainSlices:counting.fillSlices;long limit=world.ledger.onlineTick()+slices*200L;
            while((drain?counting.drainSlices:counting.fillSlices)<start+slices){world.tick();assertTrue(world.ledger.onlineTick()<limit,"no slice moved fluid by "+limit+": "+converters.status(vessel)+" "+describeAll());}
        }
    }
    static ConversionRules rules() throws IOException {return rules(false);}
    /** The fixture rules; {@code hard}: the water rule states Minecraft water's contents, 110 mg/kg of hardness and of dissolved salts (WP1). */
    static ConversionRules rules(boolean hard) throws IOException {
        var folder=Path.of("src/test/resources/fluid_conversion/fixture");var files=new TreeMap<String,String>();
        try(var list=Files.list(folder)){for(var p:list.toList()){var name=p.getFileName().toString();files.put("test:"+name.substring(0,name.length()-5),Files.readString(p,StandardCharsets.UTF_8));}}
        if(hard)files.put("test:water",files.get("test:water").replace("\"composition\": {\"Water\": 1.0},","\"composition\": {\"Water\": 1.0}, \"contents\": {\"hardness\": 1.1e-4, \"dissolved_salts\": 1.1e-4},"));
        var catalog=EventPathWorld.CATALOG;
        return ConversionRules.parse(files,ConversionRules.names(catalog,FluidMaterialCatalog.networkPackage(catalog)),ns->!ns.equals("absentmod"));
    }
    private static PhysicalFluidTopology.Device port(long id,int x,int y,Kind kind,Direction toward,PipeResistance.Geometry g) {
        var at=new PhysicalFluidTopology.Position(EventPathWorld.DIM,x,y,0,PhysicalFluidTopology.PORT_LANE);
        return PhysicalFluidTopology.Device.builder(id,at,kind,toward,g,new FlowControl.Passive()).ports(List.of(new PhysicalFluidTopology.Port(at,toward,PassiveNetwork.PhasePort.BULK))).build();
    }
    /** The open tank, its two lines and the converter (a Forge tank of {@code capacity} mB), off. */
    static Rig rig(long capacity) throws IOException {return rig(capacity,rules());}
    static Rig rig(long capacity,ConversionRules set) throws IOException {
        var world=new EventPathWorld();var model=world.model;int m=model.componentCount();
        var water=new double[m];water[m-1]=1;
        var node=new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,64,0);var top=new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,65,0);
        long vessel=world.placeVessel(node,List.of(new PhysicalFluidTopology.Port(node,Direction.EAST,PassiveNetwork.PhasePort.LIQUID),
                new PhysicalFluidTopology.Port(top,Direction.EAST,PassiveNetwork.PhasePort.VAPOR)),1,1,true);
        // Each line: the nozzle's pipe, then the valve (two devices that are not pipes never join), then the port inside it.
        world.place(1,64,0,Kind.PIPE,Direction.EAST,.05);world.place(1,65,0,Kind.PIPE,Direction.WEST,.05);
        long drainValve=world.place(2,64,0,Kind.VALVE,Direction.EAST,FluidDeviceSpec.nitrogen(world.catalog),.05);
        long fillValve=world.place(2,65,0,Kind.VALVE,Direction.WEST,FluidDeviceSpec.nitrogen(world.catalog),.05);
        var g=world.registry.registrations().get(drainValve).device().geometry();
        long drain=world.ledger.nextIdentity(),fill=drain+1;
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(drain,new WorldTopologyLedger.Registration(port(drain,3,64,Kind.VOID,Direction.WEST,g),new FluidDeviceSpec(1,298.15,50000,water),0)),
                new WorldTopologyLedger.Edit(fill,new WorldTopologyLedger.Registration(port(fill,3,65,Kind.GENERATOR,Direction.WEST,g),new FluidDeviceSpec(1,298.15,200000,water),0))),fill+1,null);
        var converters=new Converters(world.ledger,world.coordinator::model,world.model.time(),world.ledger::onlineTick,
                id->{var island=world.registry.owner(id);if(island!=null)world.coordinator.portsMoved(island);},()->set);
        var counting=new Counting(converters,world,Set.of(drain,fill));counting.drain=drain;counting.fill=fill;
        world.coordinator.ports(counting);
        converters.register(ConverterUnit.built(vessel,drain,drainValve,fill,fillValve,false,capacity));
        world.runTo(40);
        return new Rig(world,converters,counting,vessel);
    }

    /**
     * WP7b: a bottom nozzle draws the liquid at the bottom. A tank of the medium crude without water holds only oil, and its
     * oil is drawn (before, the empty aqueous slot read as the heavier liquid and the reverse conversion stood at SOURCE_EMPTY);
     * with a water layer above the converter's least volume (its heel and {@code LEAST_LITRES}) the water, as before.
     */
    @Test void aBottomDrawTakesTheOilOfATankWithoutWaterAndAWaterLayerFirst() {
        var model=new EventPathWorld().model;int m=model.componentCount();
        var preset=FluidPresetCatalog.resolve(EventPathWorld.CATALOG).stream().filter(p->p.id().equals("icheme:medium_crude")).findFirst().orElseThrow();
        // 1 m3 of the preset's liquid at 298.15 K and 1 atm: its moles per m3 of the flash, scaled to the liquid's volume.
        var x=preset.moleFractions();var probe=model.flashTP(298.15,101325,x.clone(),()->{});
        double liquid=com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.liquidStreamVolume(probe);
        var n=x.clone();for(int c=0;c<m;c++)n[c]/=liquid;
        var wet=model.flashTP(298.15,101325,n.clone(),()->{});
        double waterLitres=com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.phaseVolume(wet,com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.AQUEOUS)*1000;
        double least=Math.max(Converters.LEAST_LITRES,Converters.HEEL*1000)+Converters.LEAST_LITRES;
        var dryMoles=n.clone();dryMoles[m-1]=0;
        var dry=model.flashTP(298.15,101325,dryMoles,()->{});
        assertEquals(0,model.phaseMass(dry,com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.AQUEOUS),0,"the dry crude holds no water");
        assertEquals(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.OIL,Converters.bottomLiquid(dry,model),"a tank of oil alone draws its oil");
        // A water layer of 100 L under the same oil.
        var layered=n.clone();layered[m-1]+=100/18.015e-3;
        var withWater=model.flashTP(298.15,101325,layered,()->{});
        double layer=com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.phaseVolume(withWater,com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.AQUEOUS)*1000;
        assertTrue(layer>least,"the layer is above the least volume: "+layer+" L");
        assertEquals(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.AQUEOUS,Converters.bottomLiquid(withWater,model),"a water layer is drawn first");
        System.out.printf(Locale.ROOT,"WP7B_DRAW 1 m3 of the medium crude at 298.15 K: water layer %.4f L against heel + LEAST_LITRES = %.1f L; water %.6f mol/m3 (%.4f wt%%)%n",
                waterLitres,least,n[m-1],100*n[m-1]*model.molecularWeight(m-1)/mass(model,n));
    }
    private static double mass(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model,double[] n){double kg=0;for(int c=0;c<n.length;c++)kg+=n[c]*model.molecularWeight(c);return kg;}

    /** Converter {@code id}'s mode, rate (L per process second) and deadband, its thresholds kept, applied at once. */
    static void set(Converters c,long id,ConverterUnit.Mode mode,double rate,double deadband){c.settings(id,new Converters.Settings(mode,rate,deadband,c.unit(id).thresholds()));}

    @Test void whatCrossedThePortsEqualsTheForgeVolumeChangeAndTheBookingsEachWay() throws IOException {
        var rig=rig(2000);var world=rig.world;var c=rig.converters;long id=rig.vessel;
        assertEquals(1500,rig.tank().fill(WATER,1500,false));
        assertEquals(0,rig.tank().fill("minecraft:lava",10,false),"a tank holds one fluid");
        set(c,id,ConverterUnit.Mode.TO_ICHEME,.8,ConverterUnit.DEFAULT_DEADBAND);
        rig.slices(100,false);
        world.assertKeptUp("forward");
        var u=rig.unit();
        // The Forge tank lost exactly the litres the rule's density gives to the mass the engine booked at the fill port.
        var per=ConversionLaws.perLitre(rules().rule("test:water").toIChemE(),world.coordinator.model(rig.island()));
        double litresIn=1500-u.stored()-u.account();
        assertEquals(ConversionLaws.litres(rig.counting.fillMass,per.density()),litresIn,1e-6,"the Forge side: stored "+u.stored()+", account "+u.account());
        assertTrue(litresIn>50,"100 slices at 0.8 L/s: "+litresIn+" L");
        // What came in is in the open tank (a little evaporates to the atmosphere).
        assertEquals(rig.counting.fillMass,rig.water(),.01*rig.counting.fillMass);
        System.out.println("CONVERTERS forward slices="+rig.counting.fillSlices+" kg="+rig.counting.fillMass+" J="+rig.counting.fillEnergy+" L="+litresIn+" rho="+per.density()+" stored="+u.stored()+" account="+u.account()+" vessel_kg="+rig.water());

        // Reverse: the tank's water back into the Forge tank.
        long before=rig.unit().stored();double remainderBefore=rig.unit().remainder(),accountBefore=rig.unit().account();
        set(c,id,ConverterUnit.Mode.TO_FORGE,.4,ConverterUnit.DEFAULT_DEADBAND);
        rig.slices(100,true);
        world.assertKeptUp("reverse");
        u=rig.unit();
        // The remainder never loses volume: the Forge tank gained the booked litres, whole mB plus the remainder.
        double litresOut=(u.stored()-before)+(u.remainder()-remainderBefore)+(u.account()-accountBefore);
        assertTrue(litresOut>20,"100 slices at 0.4 L/s: "+litresOut+" L");
        assertTrue(u.remainder()<1,"a remainder below 1 mB: "+u.remainder());
        assertEquals(WATER,u.fluid());
        // V = m / rho at the drawn water's density: the mass the engine booked at the drain port over the litres the Forge side gained.
        assertEquals(rig.counting.drainMass/litresOut*1000,per.density(),.01*per.density(),"the drawn water's density");
        System.out.println("CONVERTERS reverse slices="+rig.counting.drainSlices+" kg="+rig.counting.drainMass+" J="+rig.counting.drainEnergy+" L="+litresOut+" stored="+u.stored()+" remainder="+u.remainder());
    }

    /**
     * WP1 (batch 2026-12-04-steam-generation, plan 3.2): a fill on a rule that states contents gives them on its water. Every kg
     * booked at the fill port carried 0.11 g of each tag, booked as entered there; the lines' first fill carries what
     * arrives, booked at the fittings (fault 15 of batch 2026-12-23-test-world-hydroprocessing); the island holds exactly the
     * two; and the Forge side still loses exactly the litres the engine booked. The tank reads less than 110 mg/kg: the
     * compile minted the fitting at the fill port with water at the default contents (no tags, nothing booked, D46), and that
     * water went on into the tank.
     */
    @Test void aFillOnARuleWithContentsGivesItsWaterTheirTags() throws IOException {
        var hard=rules(true);
        assertEquals(Map.of("hardness",1.1e-4,"dissolved_salts",1.1e-4),hard.rule("test:water").toIChemE().contents());
        var rig=rig(2000,hard);var world=rig.world;var c=rig.converters;long id=rig.vessel;
        assertEquals(1500,rig.tank().fill(WATER,1500,false));
        set(c,id,ConverterUnit.Mode.TO_ICHEME,.8,ConverterUnit.DEFAULT_DEADBAND);
        rig.slices(100,false);
        world.assertKeptUp("hard forward");
        var u=rig.unit();
        var per=ConversionLaws.perLitre(hard.rule("test:water").toIChemE(),world.coordinator.model(rig.island()));
        double litresIn=1500-u.stored()-u.account();
        assertEquals(ConversionLaws.litres(rig.counting.fillMass,per.density()),litresIn,1e-6,"the mB balance is unchanged");
        var axis=world.coordinator.model(rig.island()).tagModel();var tags=rig.node().inventory().tags();
        assertNotNull(tags,"the tank's water states its tags");
        double water=rig.water();
        for(var tag:List.of("hardness","dissolved_salts")) {
            int t=axis.indexOf(tag);
            assertEquals(1.1e-4*rig.counting.fillMass,rig.counting.fillTags.getOrDefault(tag,0.),1e-9*1.1e-4*rig.counting.fillMass,tag+": booked as entered with the fill's water");
            double held=0,filled=rig.counting.mintTags.getOrDefault(tag,0.);
            for(var nd:world.coordinator.observe(rig.island()).graph().reservoirs())if(!nd.fixed()&&nd.inventory().tags()!=null)held+=nd.inventory().tags().total(t);
            assertTrue(filled>0,tag+": the lines' first fill carried what arrived");
            assertEquals(rig.counting.fillTags.get(tag)+filled,held,1e-9*held,tag+": the island holds what entered and what its lines' fill brought");
            double kg=tags.get(t,axis.water());
            assertTrue(kg/water>.7*1.1e-4&&kg/water<=1.1e-4*(1+1e-9),tag+" per kg of the tank's water: "+kg/water);
        }
        System.out.println("CONVERTERS hard forward kg="+rig.counting.fillMass+" water_kg="+water+" hardness_kg="+tags.get(axis.indexOf("hardness"),axis.water()));
    }

    /**
     * Set points as handles (control system brief 17, step 4): a control loop's planned rate moves what the step converts; a
     * run of 0 stops it and a run of 1 resumes the saved mode; the saved settings do not change, and the Forge side loses
     * exactly the litres the engine booked.
     */
    @Test void aPlannedRateAndRunMoveTheStepAndTheSavedSettingsStay() throws IOException {
        var rig=rig(4000);var world=rig.world;var c=rig.converters;long id=rig.vessel;
        assertEquals(3000,rig.tank().fill(WATER,3000,false));
        set(c,id,ConverterUnit.Mode.TO_ICHEME,.8,ConverterUnit.DEFAULT_DEADBAND);
        double[] run={Double.NaN},rate={Double.NaN};
        c.controlPlans(new Converters.Plans(){public double run(long x){return run[0];}public double rate(long x){return rate[0];}});
        rig.slices(10,false);
        double saved=massRate(rig,1000);
        rate[0]=.4;moved(rig);
        rig.slices(3,false);
        double planned=massRate(rig,1000);
        assertEquals(.5,planned/saved,.02,"half the saved rate: "+planned+" of "+saved);
        run[0]=0;moved(rig);
        world.runTo(world.ledger.onlineTick()+200);
        assertEquals(Converters.Status.OFF,c.status(id));
        assertEquals(0,massRate(rig,600),"a run of 0 converts nothing");
        run[0]=1;moved(rig);
        rig.slices(3,false);
        assertEquals(Converters.Status.CONVERTING,c.status(id),"a run of 1: the saved mode");
        assertEquals(ConverterUnit.Mode.TO_ICHEME,rig.unit().mode(),"the saved mode does not change");
        assertEquals(.8,rig.unit().maxRate(),"the saved rate does not change");
        world.assertKeptUp("a converter on a control loop's plans");
        var u=rig.unit();
        var per=ConversionLaws.perLitre(rules().rule("test:water").toIChemE(),world.coordinator.model(rig.island()));
        assertEquals(ConversionLaws.litres(rig.counting.fillMass,per.density()),3000-u.stored()-u.account(),1e-6,"the Forge side lost what the engine booked");
        assertEquals(.4,Converters.plannedRate(4e-4,2),1e-12,"a plan in m³/s as L/s");
        assertEquals(2,Converters.plannedRate(1,2),"at most the rated flow");
        assertTrue(Double.isNaN(Converters.plannedRate(Double.NaN,2)),"no plan");
    }
    /** A plan changed: its island wakes, as the control service's changed hosts wake it in the game (FluidWorldAuthority.controlInputsChanged). */
    private static void moved(Rig rig){rig.world.coordinator.controlsMoved(List.of(rig.island()));}
    /** The mass the fill port booked over the next {@code ticks} ticks, per tick. */
    private static double massRate(Rig rig,long ticks) {
        double before=rig.counting.fillMass;rig.world.runTo(rig.world.ledger.onlineTick()+ticks);
        return (rig.counting.fillMass-before)/ticks;
    }

    @Test void aFullDestinationOrAnEmptySourceMovesNothingAndHoldsNothing() throws IOException {
        var rig=rig(300);var world=rig.world;var c=rig.converters;long id=rig.vessel;
        // Forward from an empty Forge tank.
        set(c,id,ConverterUnit.Mode.TO_ICHEME,5,ConverterUnit.DEFAULT_DEADBAND);
        world.runTo(world.ledger.onlineTick()+400);
        assertEquals(0,rig.counting.fillSlices);assertEquals(Converters.Status.SOURCE_EMPTY,c.status(id));
        // Fill 300 mB; forward until the Forge tank is empty: then it stops.
        rig.tank().fill(WATER,300,false);
        long limit=world.ledger.onlineTick()+20000;
        while(rig.unit().stored()+rig.unit().account()>=1&&world.ledger.onlineTick()<limit)world.tick();
        world.runTo(world.ledger.onlineTick()+200);
        int slices=rig.counting.fillSlices;world.runTo(world.ledger.onlineTick()+400);
        assertEquals(slices,rig.counting.fillSlices,"an empty source gives no flow");
        assertEquals(Converters.Status.SOURCE_EMPTY,c.status(id));
        // Reverse into a Forge tank already full of water.
        rig.tank().fill(WATER,300,false);assertEquals(300,rig.unit().stored());
        set(c,id,ConverterUnit.Mode.TO_FORGE,5,ConverterUnit.DEFAULT_DEADBAND);
        world.runTo(world.ledger.onlineTick()+400);
        assertEquals(0,rig.counting.drainSlices,"a full destination gives no flow");
        assertEquals(Converters.Status.DESTINATION_FULL,c.status(id));
        // A rule whose ranges do not hold: the vessel's water at 25 C, a 360 K-only set of rules.
        world.assertKeptUp("full and empty");
    }

    @Test void aSupersededOrLapsedReservationIsReleased() throws IOException {
        var rig=rig(2000);var world=rig.world;var c=rig.converters;long id=rig.vessel;
        rig.tank().fill(WATER,1000,false);
        set(c,id,ConverterUnit.Mode.TO_ICHEME,2,ConverterUnit.DEFAULT_DEADBAND);rig.slices(20,false);
        // Past the reverse plan's heel (1 % of the vessel, 10 L): the lines start as their placed gas (the mint's undriven
        // junctions, batch 2026-11-24-test-world-desalter), and 20 fill slices leave 9.54 kg in the vessel.
        while(rig.water()<20)rig.slices(1,false);
        set(c,id,ConverterUnit.Mode.TO_FORGE,4,ConverterUnit.DEFAULT_DEADBAND);
        // Plans outside the engine, as a slice dispatched and never booked (a rejected job, a held island): the second
        // plan supersedes the first's reservation, not adds to it.
        long island=rig.island();var graph=world.coordinator.observe(island).graph();long now=world.ledger.onlineTick();
        c.plans(island,graph,new IslandClock.Slice(now,now+20,1));double one=c.reserved(id);
        assertTrue(one>0,"a reverse plan reserves Forge room");
        c.plans(island,graph,new IslandClock.Slice(now,now+20,2));
        assertEquals(one,c.reserved(id),1e-12,"a new plan replaces the reservation");
        var u=rig.unit();
        long free=(long)Math.floor(u.capacity()-u.stored()-one-u.remainder());
        assertEquals(free,rig.tank().fill(WATER,u.capacity(),true),"the Forge side sees the room less the reservation");
        // The reservation lapses after its slice's end plus RESERVATION_TICKS, and an explicit release drops it too.
        world.ledger.tick();for(long t=0;t<20+Converters.RESERVATION_TICKS;t++)world.ledger.tick();
        assertEquals(0,c.reserved(id),"lapsed");
        c.plans(island,graph,new IslandClock.Slice(world.ledger.onlineTick(),world.ledger.onlineTick()+20,3));assertTrue(c.reserved(id)>0);
        c.release(id);assertEquals(0,c.reserved(id),"released");
        assertEquals((long)Math.floor(u.capacity()-u.stored()-u.remainder()),rig.tank().fill(WATER,u.capacity(),true));
    }

    @Test void balanceModeStopsInsideItsDeadband() throws IOException {
        var rig=rig(1000);var world=rig.world;var c=rig.converters;long id=rig.vessel;
        rig.tank().fill(WATER,600,false);
        set(c,id,ConverterUnit.Mode.BALANCE,5,.05);
        long limit=world.ledger.onlineTick()+40000;
        while(c.status(id)!=Converters.Status.BALANCED&&world.ledger.onlineTick()<limit)world.tick();
        assertEquals(Converters.Status.BALANCED,c.status(id));
        var n=rig.node();double vessel=com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.liquidStreamVolume(n.state())/n.inventory().volume();
        assertTrue(Math.abs(vessel-rig.unit().forgeFill())<=.05+.01,"balanced: vessel "+vessel+", Forge "+rig.unit().forgeFill());
        double in=rig.counting.fillMass,out=rig.counting.drainMass;var held=rig.unit();world.runTo(world.ledger.onlineTick()+600);
        assertEquals(in,rig.counting.fillMass,1e-12,"inside the deadband nothing moves");
        assertEquals(out,rig.counting.drainMass,1e-12);
        assertEquals(held.stored(),rig.unit().stored());
        world.assertKeptUp("balance");
    }

    @Test void theFactsRoundTripAndAnUnknownFluidKeepsItsString() throws IOException {
        var rig=rig(64000);var world=rig.world;long id=rig.vessel;var u=rig.unit();
        world.ledger.converter(new ConverterUnit(id,u.drain(),u.drainValve(),u.fill(),u.fillValve(),true,ConverterUnit.Mode.BALANCE,16,.08,new double[]{.9,Double.NaN,.75,.05},
                64000,"gone:fluid",1234,.625,"gone:fluid",3.25));
        var saved=world.ledger.snapshot();var bytes=FluidFacts.world(saved);
        var read=FluidFacts.world(bytes,0,bytes.length);
        assertEquals(List.copyOf(saved.converters().values()),read.converters());
        var restored=read.snapshot(saved.onlineTick(),List.of(),s->null);
        assertEquals(saved.converters(),restored.converters());
        // A load returns the account to its Forge tank in whole mB (no slice is in flight), the fraction kept.
        var reloaded=new Converters(new WorldTopologyLedger(restored),island->world.model,world.model.time(),()->0L,x->{},()->ConversionRules.NONE);
        var back=reloaded.unit(id);
        assertEquals(1237,back.stored());assertEquals(.25,back.account(),1e-12);assertEquals("gone:fluid",back.fluid());
        // A world before schema 24 has none.
        assertTrue(FluidFacts.World.builder().nextIdentity(saved.nextIdentity()).basis(saved.basis()).registrations(List.copyOf(saved.active().values())).constructed(saved.constructed()).destroyed(saved.destroyed()).restated(saved.restated()).stores(Map.of()).builds(saved.builds()).build().converters().isEmpty());
    }

    /**
     * Settings as a queued engine event (W4, plan 3.4): a queued setting changes nothing until the engine's tick applies it,
     * the next command reads it, and the facts then carry the mode and the four thresholds; a converting island publishes its
     * booked rate and direction, and a Forge fill over its high threshold raises LEVEL HIGH.
     */
    @Test void queuedSettingsApplyOnTheEnginesTickAndCarryTheThresholds() throws IOException {
        var rig=rig(2000);var c=rig.converters;long id=rig.vessel;
        assertEquals(1500,rig.tank().fill(WATER,1500,false));
        var settings=new Converters.Settings(ConverterUnit.Mode.TO_ICHEME,.8,.05,new double[]{.9,.1,.7,Double.NaN});
        c.queue(id,settings);
        assertEquals(ConverterUnit.Mode.OFF,rig.unit().mode(),"queued, not applied");
        assertTrue(c.queued(id));assertEquals(ConverterUnit.Mode.TO_ICHEME,c.next(id).mode(),"the next command reads the queued settings");
        c.applyQueued();
        assertFalse(c.queued(id));
        var u=rig.unit();
        assertEquals(ConverterUnit.Mode.TO_ICHEME,u.mode());assertEquals(.8,u.maxRate(),0);
        assertArrayEquals(new double[]{.9,.1,.7,Double.NaN},u.thresholds(),0);
        assertEquals(java.util.Set.of(EquipmentAlarm.LEVEL_HIGH),Converters.alarms(c.status(id),u.thresholds(),Double.NaN,u.forgeFill()),"the Forge tank at 75 % is over its 70 % threshold");
        rig.slices(5,false);
        assertEquals(Converters.Direction.TO_ICHEME,c.direction(id));
        var rate=c.rate(id);
        assertTrue(rate.litres()>0&&rate.litres()<=.8+1e-9&&rate.mass()>0,"booked to IChemE inside the set rate: "+rate);
        // A mode change from the page's settings keeps the thresholds.
        set(c,id,ConverterUnit.Mode.OFF,.8,.05);
        assertArrayEquals(new double[]{.9,.1,.7,Double.NaN},rig.unit().thresholds(),0);
        assertEquals(Converters.Direction.NONE,c.direction(id),"off converts in no direction");
    }

    @Test void localAndDcsConverterEditsDrainInReceiptOrderWithTheirOwnResults() throws IOException {
        var rig = rig(2000);
        var converters = rig.converters;
        long id = rig.vessel;
        var results = new ArrayList<String>();
        var off = new ConverterCommands.Command(id, ConverterCommands.Action.SET_MODE, ConverterUnit.Mode.OFF, List.of());
        var balance = new ConverterCommands.Command(id, ConverterCommands.Action.SET_MODE, ConverterUnit.Mode.BALANCE, List.of());
        assertNull(converters.queue(id, off::settings, () -> null,
                refusal -> results.add("DCS " + refusal + " " + rig.unit().mode())));
        var local = new Converters.Settings(ConverterUnit.Mode.TO_FORGE, .8, .05, new double[]{.9, .1, .7, Double.NaN});
        assertNull(converters.queue(id, local, refusal -> results.add("Local " + refusal + " " + rig.unit().mode())));
        assertNull(converters.queue(id, balance::settings, () -> "NO DATA LINK",
                refusal -> results.add("DCS " + refusal + " " + rig.unit().mode())));

        assertTrue(results.isEmpty());
        converters.applyQueued();
        assertEquals(List.of("DCS null TO_FORGE", "Local null TO_FORGE", "DCS NO DATA LINK TO_FORGE"), results);
        assertEquals(ConverterUnit.Mode.TO_FORGE, rig.unit().mode());
        assertArrayEquals(local.thresholds(), rig.unit().thresholds());
    }

    /**
     * A liquid hopper (batch 2026-11-15-fluid-interfaces, W4) feeding an open 10 m3 tank through two pipes, the second's
     * cutoff {@code cutoff}: the hopper's own generator is its converter's fill port, at {@link Placement#HOPPER_PRESSURE}.
     */
    static Rig hopperRig(PhysicalFluidTopology.Cutoff cutoff) throws IOException {
        var world=new EventPathWorld();
        long id=world.ledger.nextIdentity();
        var record=Placement.hopper(id,new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,64,0),Direction.EAST,.05,FluidDeviceSpec.nitrogen(world.catalog).composition());
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(id,record)),id+1,null);
        world.place(1,64,0,Kind.PIPE,Direction.EAST,.05);
        long pipe=world.ledger.nextIdentity();
        var second=PhysicalFluidTopology.Device.builder(pipe,new PhysicalFluidTopology.Position(EventPathWorld.DIM,2,64,0),Kind.PIPE,Direction.EAST,
                new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).cutoff(cutoff).build();
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(pipe,new WorldTopologyLedger.Registration(second,FluidDeviceSpec.nitrogen(world.catalog),0))),pipe+1,null);
        var node=new PhysicalFluidTopology.Position(EventPathWorld.DIM,3,64,0);
        world.placeVessel(node,List.of(new PhysicalFluidTopology.Port(node,Direction.WEST,PassiveNetwork.PhasePort.LIQUID)),10,1,true);
        var set=rules();
        var converters=new Converters(world.ledger,world.coordinator::model,world.model.time(),world.ledger::onlineTick,
                x->{var island=world.registry.owner(x);if(island!=null)world.coordinator.portsMoved(island);},()->set);
        var counting=new Counting(converters,world,Set.of(id));counting.fill=id;
        world.coordinator.ports(counting);
        // The hopper stands with nitrogen: its island grows the rule's compounds at its first plan, as the world's tick queues it.
        world.converters=converters;world.beforeSolves=world::grow;
        converters.register(ConverterUnit.hopper(id,Placement.HOPPER_RATE,Placement.HOPPER_CAPACITY));
        world.runTo(40);
        return new Rig(world,converters,counting,id);
    }
    /** The water the hopper's tank holds, kg (the rig's vessel is the hopper). */
    static double tankWater(Rig rig) {
        var world=rig.world;
        for(var s:world.coordinator.snapshots())for(var n:s.graph().reservoirs())if(n.kind()==PassiveNetwork.NodeKind.RESERVOIR&&n.inventory().volume()>5) {
            var m=world.coordinator.model(s.id());int w=m.components().indexOf("Water");return n.inventory().moles()[w]*m.molecularWeight(w);
        }
        return 0;
    }

    /**
     * A hopper (D5, D6): it takes a liquid a forward rule names and nothing else; 3 000 mB of water run into the tank at its
     * 0.1 L per process second, the litres out of its Forge tank equal the mass booked at its port over the rule's density
     * (1 mB = 1 L) and that mass is in the tank; drained at a higher rate it empties to the last mB, and nothing is lost.
     */
    @Test void aHopperConvertsItsForgeTankIntoTheLineAtItsRate() throws IOException {
        var rig=hopperRig(PhysicalFluidTopology.Cutoff.NONE);var world=rig.world;var c=rig.converters;long id=rig.vessel;
        assertTrue(rig.unit().hopper());
        assertEquals(0,rig.tank().fill("test:nitrogen",100,true),"an open hopper takes no gas");
        assertEquals(0,rig.tank().fill("test:hot_water",100,true),"a fluid only a reverse rule names is not a hopper's");
        assertEquals(0,rig.tank().fill("minecraft:lava",100,true),"a fluid no rule names");
        assertFalse(rig.tank().valid("test:hot_water"));assertTrue(rig.tank().valid(WATER));
        assertEquals(3000,rig.tank().fill(WATER,3000,false));
        assertEquals(1000,rig.tank().fill(WATER,2000,false),"its tank holds 4 000 mB");
        rig.slices(40,false);
        world.assertKeptUp("hopper");
        assertEquals(Converters.Status.CONVERTING,c.status(id));
        var rate=c.rate(id);
        assertEquals(Placement.HOPPER_RATE,rate.litres(),1e-6*Placement.HOPPER_RATE,"0.1 L per process second: "+rate);
        var per=ConversionLaws.perLitre(rules().rule("test:water").toIChemE(),world.coordinator.model(rig.island()));
        var u=rig.unit();double litresIn=4000-u.stored()-u.account();
        assertEquals(ConversionLaws.litres(rig.counting.fillMass,per.density()),litresIn,1e-6,"stored "+u.stored()+", account "+u.account());
        assertEquals(rig.counting.fillMass,tankWater(rig),.01*rig.counting.fillMass+1e-6,"what came in is in the tank");
        System.out.println("HOPPER slices="+rig.counting.fillSlices+" kg="+rig.counting.fillMass+" L="+litresIn+" rate="+rate.litres()+" stored="+u.stored()+" account="+u.account());
        // Faster (a test's setting; a placed hopper has none): it empties to the last mB.
        c.settings(id,new Converters.Settings(ConverterUnit.Mode.TO_ICHEME,4,ConverterUnit.DEFAULT_DEADBAND,u.thresholds()));
        long limit=world.ledger.onlineTick()+200000;
        while(rig.unit().stored()+rig.unit().account()>=1&&world.ledger.onlineTick()<limit)world.tick();
        world.runTo(world.ledger.onlineTick()+400);
        world.assertKeptUp("hopper emptied");
        u=rig.unit();
        assertEquals(0,u.stored(),"the Forge tank is empty");
        assertEquals(4000,ConversionLaws.litres(rig.counting.fillMass,per.density())+u.account(),1e-6,"every mB went into the line");
        assertEquals(Converters.Status.SOURCE_EMPTY,c.status(id));
        assertEquals(rig.counting.fillMass,tankWater(rig),.01*rig.counting.fillMass,"and is in the tank");
        System.out.println("HOPPER emptied slices="+rig.counting.fillSlices+" kg="+rig.counting.fillMass+" account="+u.account()+" tank_kg="+tankWater(rig));
    }

    /** A hopper behind a closed cutoff: what it gives stays in the dead-end pipe, its Forge tank and account keep every other mB. */
    @Test void aHopperOnAClosedLineConvertsAlmostNothingAndLosesNothing() throws IOException {
        var rig=hopperRig(PhysicalFluidTopology.Cutoff.CLOSED);var world=rig.world;var c=rig.converters;long id=rig.vessel;
        assertEquals(3000,rig.tank().fill(WATER,3000,false));
        world.runTo(world.ledger.onlineTick()+4000);
        world.assertKeptUp("closed");
        var per=ConversionLaws.perLitre(rules().rule("test:water").toIChemE(),world.model);
        var u=rig.unit();double given=ConversionLaws.litres(rig.counting.fillMass,per.density());
        assertEquals(3000,u.stored()+u.account()+given,1e-6,"nothing lost: stored "+u.stored()+", account "+u.account()+", given "+given);
        assertTrue(given<2,"a dead-end pipe takes at most its own volume: "+given+" L");
        assertEquals(0,tankWater(rig),1e-9,"nothing reached the tank");
        System.out.println("HOPPER closed given="+given+" stored="+u.stored()+" account="+u.account()+" status="+c.status(id));
    }
}
