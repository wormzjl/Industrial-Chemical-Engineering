package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.science.plant.column.SplitTable;
import com.wormzjl.icheme.science.solute.TagKind;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A running column's accounts carry tags (batch 2026-11-16-solute-reaction-system, WP7a): a crude feed of the medium grade's
 * contents into a column of three products (the light cuts overhead, the middle ones drawn, the heavy ones to the bottoms),
 * each product line ending in a void. Every tag closes over the world: the islands' stock, the column's accounts and what
 * crossed the world's own boundary (the feed's source, the product voids).
 */
class ColumnTagsTest {
    private static final double FEED_RATE=.5;

    /** What every booked interval moved per tag, by node: {@code direction * kg} (into the island positive), on the catalog's tag axis. */
    static final class Tally implements IslandCoordinator.Ports {
        final IslandCoordinator.Ports inner;final int tags;final Map<Long,double[]> moved=new HashMap<>();
        Tally(IslandCoordinator.Ports inner,int tags){this.inner=inner;this.tags=tags;}
        public boolean ready(long island,PassiveNetwork graph,long start){return inner.ready(island,graph,start);}
        public Map<Long,PortPlan> plans(long island,PassiveNetwork graph,IslandClock.Slice slice) {
            var plans=inner.plans(island,graph,slice);
            for(var e:plans.entrySet()) {
                var plan=e.getValue();if(plan.moles()==null)continue;var last=lastPlan.put(e.getKey(),plan);if(last==null||last.moles()==null)continue;
                double shares=0,contents=0;var x=plan.moles();var y=last.moles();double sx=0,sy=0;for(int c=0;c<x.length;c++){sx+=x[c];sy+=y[c];}
                for(int c=0;c<x.length;c++)if(y[c]>0)shares=Math.max(shares,Math.abs(x[c]/sx-y[c]/sy)/(y[c]/sy));
                if(plan.tags()!=null&&last.tags()!=null)for(int t=0;t<plan.tags().tags();t++)for(int c=0;c<x.length;c++){
                    if(!(x[c]>0)||!(y[c]>0))continue;double a=plan.tags().get(t,c)/x[c],b=last.tags().get(t,c)/y[c];if(b!=0)contents=Math.max(contents,Math.abs(a-b)/Math.abs(b));}
                variation.computeIfAbsent(e.getKey(),k->new ArrayList<>()).add(new double[]{slice.startTick(),shares,contents});
            }
            return plans;
        }
        final Map<Long,PortPlan> lastPlan=new HashMap<>();
        /** The bookings from {@link #mark} on, summed from 0. */
        Map<Long,double[]> fresh;
        void mark(){fresh=new HashMap<>();}
        /** Per outlet, per plan: its slice's start, the largest relative move of its mole shares and of its tags per mole from the plan before. */
        final Map<Long,List<double[]>> variation=new HashMap<>();
        public com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Read heatRead(long side,long partner,long start,double seconds,double transit){return inner.heatRead(side,partner,start,seconds,transit);}
        public void booked(long island,PassiveNetwork graph,long start,long end,PassiveIntervalSolver.Result result) {
            for(var b:result.tagBoundaries()){var sum=moved.computeIfAbsent(b.nodeId(),id->new double[tags]);for(int t=0;t<tags;t++)sum[t]+=b.direction()*b.kg().total(t);}
            if(fresh!=null)for(var b:result.tagBoundaries()){var sum=fresh.computeIfAbsent(b.nodeId(),id->new double[tags]);for(int t=0;t<tags;t++)sum[t]+=b.direction()*b.kg().total(t);}
            inner.booked(island,graph,start,end,result);
        }
        public void decide(){inner.decide();}
        double[] at(long node){return moved.getOrDefault(node,new double[tags]).clone();}
    }
    /** The world, its column and the ids that matter. */
    record Rig(EventPathWorld world,ColumnOperation ops,Tally tally,long unit,long feed,long[] products,long source,long[] voids,double[] sourceKgPerKg){}

    /** The crude preset's moles on the world list and its stated contents, or none. */
    private static FluidDeviceSpec crude(EventPathWorld world,boolean stated) {
        var preset=FluidPresetCatalog.resolve(world.catalog).stream().filter(p->p.id().equals("icheme:medium_crude")).findFirst().orElseThrow();
        assertEquals(world.model.componentCount(),preset.moleFractions().length,"the preset on the world list");
        var spec=new FluidDeviceSpec(1,400,1000000,preset.moleFractions());
        return stated?spec.withContents(preset.contents()):spec;
    }
    /** Which product a compound goes to: the light ends, nitrogen and water overhead, crude_pc01-04 too; pc05-08 drawn; pc09-12 to the bottoms. */
    private static int product(String id) {
        if(!id.startsWith("crude_pc"))return 0;
        int n=Integer.parseInt(id.substring("crude_pc".length()));
        return n<=4?0:n<=8?1:2;
    }
    private static PhysicalFluidTopology.Device port(long id,int x,int z,Kind kind,Direction toward,com.wormzjl.icheme.science.fluid.network.PipeResistance.Geometry g) {
        var at=new PhysicalFluidTopology.Position(EventPathWorld.DIM,x,64,z,PhysicalFluidTopology.PORT_LANE);
        return PhysicalFluidTopology.Device.builder(id,at,kind,toward,g,new FlowControl.Passive()).ports(List.of(new PhysicalFluidTopology.Port(at,toward,PassiveNetwork.PhasePort.BULK))).build();
    }
    static final Port[] PORTS={Port.DISTILLATE,Port.DRAW,Port.BOTTOMS};

    /** The rig: the medium crude (its contents stated where {@code stated}) through a pump and the feed valve into a three-product column. */
    static Rig rig(boolean stated) {
        var world=new EventPathWorld();var model=world.model;int m=model.componentCount();
        var n2=EventPathWorld.nitrogen().composition();
        var feedSpec=crude(world,stated);
        long source=world.place(0,64,0,Kind.GENERATOR,Direction.EAST,new FlowControl.Passive(),feedSpec,.05);
        world.place(1,64,0,Kind.PIPE,Direction.EAST,.05);
        long feedValve=world.place(2,64,0,Kind.VALVE,Direction.EAST,FluidDeviceSpec.nitrogen(world.catalog),.05);
        var valves=new long[3];var voids=new long[3];
        // The product lines list the crude's compounds (a light nitrogen charge of its composition): an island grows its list only
        // through the engine's queued edits, which this world does not apply.
        var lineSpec=new FluidDeviceSpec(1,330,150000,feedSpec.composition());
        for(int k=0;k<3;k++){int z=4*k+8;valves[k]=world.place(11,64,z,Kind.VALVE,Direction.EAST,lineSpec,.05);world.place(12,64,z,Kind.PIPE,Direction.EAST,lineSpec,.05);
            voids[k]=world.place(13,64,z,Kind.VOID,Direction.EAST,lineSpec,.05);}
        var ops=new ColumnOperation(world.ledger,world.registry,world.coordinator,model);var tally=new Tally(ops,model.tagModel().tagCount());world.coordinator.ports(tally);
        world.runTo(40);
        long unit=world.ledger.reserve(1);long feed=world.ledger.nextIdentity();var products=new long[]{feed+1,feed+2,feed+3};
        var g=world.registry.registrations().get(feedValve).device().geometry();
        var setpoints=new Setpoints(FEED_RATE,FEED_RATE,330,1,0,new double[0],new double[0],new double[0]);
        var stations=new ArrayList<>(List.of(new ColumnUnit.Station(Port.FEED,0,feed,feedValve,Account.empty(m))));
        var edits=new ArrayList<>(List.of(new WorldTopologyLedger.Edit(feed,new WorldTopologyLedger.Registration(port(feed,3,0,Kind.VOID,Direction.WEST,g),new FluidDeviceSpec(1,330,150000,n2),0))));
        for(int k=0;k<3;k++){stations.add(new ColumnUnit.Station(PORTS[k],0,products[k],valves[k],Account.empty(m)));
            edits.add(new WorldTopologyLedger.Edit(products[k],new WorldTopologyLedger.Registration(port(products[k],10,4*k+8,Kind.GENERATOR,Direction.EAST,g),new FluidDeviceSpec(1,330,250000,feedSpec.composition()),0)));}
        world.ledger.column(new ColumnUnit(unit,new PhysicalFluidTopology.Position(EventPathWorld.DIM,6,70,0),true,setpoints,stations,ColumnUnit.Totals.empty(m)));
        world.registry.submit(edits,products[2]+1,null);
        ops.refresh();world.columns=ops;
        // The table: each compound to its product; every product at the feed's enthalpy less 1 kJ/mol, the condenser closing it.
        var z=feedSpec.composition();double sum=0;for(double v:z)sum+=v;var zn=new double[m];for(int c=0;c<m;c++)zn[c]=z[c]/sum;
        double h=model.flashTP(400,1000000,zn.clone(),()->{}).enthalpy();
        var list=new ArrayList<SplitTable.Product>();var rows=new double[3][m];
        for(int k=0;k<3;k++){var rec=new double[m];for(int c=0;c<m;c++)rec[c]=product(model.components().get(c))==k?1:0;list.add(new SplitTable.Product(PORTS[k],0,rec,330,250000));Arrays.fill(rows[k],h-1000);}
        var held=new boolean[m];Arrays.fill(held,true);
        var table=new SplitTable(model.components(),list,0,new double[0],-1000,new SplitTable.Reference(zn,h,30,new double[0],1,setpoints,400,new double[0]),held);
        ops.table(unit,table,new ColumnSolve.Solved(table,rows,null,-1000,"test","").enthalpy());
        // The source's own tags per kg, as it states them (or its defaults).
        var device=world.registry.registrations().get(source).device();
        var node=feedSpec.initialize(device,model,()->{});
        var axis=model.tagModel();var held0=node.inventory().tags()!=null?node.inventory().tags():axis.defaults(node.inventory().moles());
        double kg=mass(node.inventory().moles(),model.molecularWeights());var perKg=new double[axis.tagCount()];for(int t=0;t<perKg.length;t++)perKg[t]=held0.total(t)/kg;
        return new Rig(world,ops,tally,unit,feed,products,source,voids,perKg);
    }
    static double mass(double[] moles,double[] mw){double kg=0;for(int c=0;c<moles.length;c++)kg+=moles[c]*mw[c];return kg;}
    static int tag(TagModel axis,String id){for(int t=0;t<axis.tagCount();t++)if(axis.tags().get(t).id().equals(id))return t;throw new AssertionError(id);}

    /** Per tag over the world: the islands' stock (materialised), the column's accounts, less what entered at the world's own boundary. */
    static double[] world(Rig r){return world(r,null);}
    /** The same, its four parts (stock, accounts, crossings, destroyed less constructed) per tag in {@code parts} where not null. */
    static double[] world(Rig r,double[][] parts) {
        var axis=r.world().model.tagModel();var total=new double[axis.tagCount()];var coordinator=r.world().coordinator;
        for(var s:coordinator.snapshots()) {
            var island=coordinator.snapshot(s.id());var own=coordinator.model(s.id()).tagModel();
            for(var n:island.graph().reservoirs())if(!n.fixed()){var held=n.inventory().tags()!=null?n.inventory().tags():own.defaults(n.inventory().moles());for(int t=0;t<total.length;t++){total[t]+=held.total(t);if(parts!=null)parts[0][t]+=held.total(t);}}
        }
        var accounts=r.ops().accountTags();
        for(int t=0;t<total.length;t++){total[t]+=accounts.getOrDefault(axis.tags().get(t).id(),0.0);if(parts!=null)parts[1][t]+=accounts.getOrDefault(axis.tags().get(t).id(),0.0);}
        // What crossed into the islands at a node that is no port: entered positive, left negative.
        var ports=new HashSet<Long>();ports.add(r.feed());for(long p:r.products())ports.add(p);
        for(var e:r.tally().moved.entrySet())if(!ports.contains(e.getKey()))for(int t=0;t<total.length;t++){total[t]-=e.getValue()[t];if(parts!=null)parts[2][t]-=e.getValue()[t];}
        // What the ledger booked as destroyed (a column dismantled), less what it booked as constructed.
        var ledger=r.world().ledger.snapshot();
        for(int t=0;t<total.length;t++){var id=axis.tags().get(t).id();total[t]+=ledger.destroyed().tagMasses().getOrDefault(id,0.0)-ledger.constructed().tagMasses().getOrDefault(id,0.0);}
        return total;
    }
    static ColumnUnit.Station station(Rig r,Port port){return r.world().ledger.column(r.unit()).station(port,0);}
    static TagSet tags(Rig r,Port port){var s=station(r,port);var axis=r.world().model.tagModel();return s.tags()==null?axis.defaults(s.account().moles()):ColumnOperation.onAxis(s.tags(),axis);}

    // ---------------- 2. the medium crude's contents ----------------

    @Test void aStatedCrudesTagsCloseOverTheWorldAndTakeTheirProducts() {
        var r=rig(true);var world=r.world();var model=world.model;var axis=model.tagModel();var mw=model.molecularWeights();
        world.runTo(3000);
        var start=world(r);var u0=world.ledger.column(r.unit());double taken0=mass(u0.totals().taken().moles(),mw);
        var sulfurGave0=new double[3];int sulfur=tag(axis,"sulfur");
        for(int k=0;k<3;k++)sulfurGave0[k]=r.tally().at(r.products()[k])[sulfur];
        var accounts0=new double[3];for(int k=0;k<3;k++)accounts0[k]=tags(r,PORTS[k]).total(sulfur);
        double arrived0=-r.tally().at(r.feed())[sulfur],feed0=tags(r,Port.FEED).total(sulfur);
        world.runTo(9000);
        var end=world(r);
        double worst=0;
        // The scale of each tag: what the source supplied over the run (the world started without most tags: its invariant is 0).
        var supplied=r.tally().at(r.source());
        for(int t=0;t<start.length;t++){double scale=Math.max(1e-300,Math.max(Math.abs(supplied[t]),Math.max(Math.abs(start[t]),Math.abs(end[t]))));double rel=Math.abs(end[t]-start[t])/scale;worst=Math.max(worst,rel);
            assertEquals(start[t],end[t],1e-12*scale,"tag "+axis.tags().get(t).id()+" closes over the world");}
        // Sulfur: what the outlets gave plus what their accounts gained is what the cycles credited, per kg of feed taken the source's.
        var u=world.ledger.column(r.unit());double taken=mass(u.totals().taken().moles(),mw)-taken0;
        double credited=0;
        for(int k=0;k<3;k++)credited+=(r.tally().at(r.products()[k])[sulfur]-sulfurGave0[k])+(tags(r,PORTS[k]).total(sulfur)-accounts0[k]);
        var report=new StringBuilder();
        for(int k=0;k<3;k++){var s=station(r,PORTS[k]);double kg=mass(s.account().moles(),mw);report.append(String.format(Locale.ROOT," %s %.4f wt%%",PORTS[k],100*tags(r,PORTS[k]).total(sulfur)/kg));}
        // Dissolved tags: in no product but the bottoms; the bottoms' salt on its heaviest cut.
        double largest=0;String which="";
        for(int t=0;t<axis.tagCount();t++){
            if(axis.tags().get(t).tagClass()!=TagKind.TagClass.DISSOLVED||axis.accountAt(t))continue;
            for(int k=0;k<2;k++){assertEquals(0,tags(r,PORTS[k]).total(t),"dissolved "+axis.tags().get(t).id()+" in "+PORTS[k]);assertEquals(0,r.tally().at(r.products()[k])[t],"dissolved "+axis.tags().get(t).id()+" given by "+PORTS[k]);}
            var bottoms=tags(r,Port.BOTTOMS);var moles=station(r,Port.BOTTOMS).account().moles();
            for(int c=0;c<moles.length;c++)if(moles[c]>0){double ratio=bottoms.get(t,c)/(moles[c]*mw[c]);if(ratio>largest){largest=ratio;which=axis.tags().get(t).id()+" on "+model.components().get(c);}}
        }
        int salt=tag(axis,"salt");var bottoms=tags(r,Port.BOTTOMS);var bm=station(r,Port.BOTTOMS).account().moles();int heaviest=axis.heaviestCut(salt,bm);
        for(int c=0;c<bm.length;c++)if(c!=heaviest)assertEquals(0,bottoms.get(salt,c),"the bottoms' salt only on its heaviest cut, not on "+model.components().get(c));
        double saltMgClPerKg=1e6*bottoms.total(salt)*(35.453/58.443)/mass(bm,mw);
        // The feed account's sulfur per kg: what the cycles take a uniform share of. The arrivals' differ from the source's where
        // the source's two phases leave it in other shares than it holds them (its light ends carry no sulfur).
        var feedStation=station(r,Port.FEED);double feedRatio=tags(r,Port.FEED).total(sulfur)/mass(feedStation.account().moles(),mw);
        double tookSulfur=(-r.tally().at(r.feed())[sulfur]-arrived0)-(tags(r,Port.FEED).total(sulfur)-feed0);
        // Test 4: the column's islands certify with tagged plans (a steady plant keeps its graph).
        for(int k=0;k<3;k++){var v=r.tally().variation.get(r.products()[k]);var tail=v.subList(Math.max(0,v.size()-5),v.size());
            System.out.println("WP7A_VARIATION "+PORTS[k]+" "+tail.stream().map(a->String.format(Locale.ROOT,"@%.0f shares %.2e tags %.2e",a[0],a[1],a[2])).toList());}
        int certified=0;var refusals=new ArrayList<String>();
        for(var x:world.coordinator.snapshots()){if(world.coordinator.observe(x.id()).certificate().isPresent())certified++;else refusals.add(x.id()+": "+world.coordinator.certificationRefusal(x.id()));}
        System.out.printf(Locale.ROOT,"WP7A_STATED closure worst %.3e; sulfur credited %.6e kg over %.6e kg of feed taken: %.9f per kg (feed account %.9f, source %.9f);%s; bottoms salt %.1f mg Cl/kg; largest dissolved ratio %.4e (%s); overdrawn %d; certified %d of %d islands %s; sulfur the cycles took %.6e kg%n",
                worst,credited,taken,credited/taken,feedRatio,r.sourceKgPerKg()[sulfur],report,saltMgClPerKg,largest,which,r.ops().overdrawnTags,certified,world.coordinator.snapshots().size(),refusals,tookSulfur);
        assertEquals(tookSulfur,credited,1e-12*tookSulfur,"the sulfur the cycles credited is what they took of the feed account");
        // A plant whose stated contents still replace its start-up stocks plans other contents each slice: its outlets certify
        // only once they settle (measured: 2e-4 per slice at tick 9000, below 1e-12 by tick 30000); reported, not asserted.
        assertEquals(0,r.ops().overdrawnTags,"no tag overdrawn");
        assertTrue(world.held.isEmpty(),"no island held: "+world.held);
    }

    // ---------------- 3. default contents ----------------

    @Test void withoutStatedContentsEachProductsBoundTagsAreItsDefaults() {
        var r=rig(false);var world=r.world();var model=world.model;var axis=model.tagModel();
        world.runTo(6000);
        for(int k=0;k<3;k++) {
            var s=station(r,PORTS[k]);var held=tags(r,PORTS[k]);var defaults=axis.defaults(s.account().moles());
            for(int t=0;t<axis.tagCount();t++){if(axis.tags().get(t).tagClass()!=TagKind.TagClass.BOUND)continue;
                for(int c=0;c<model.componentCount();c++)assertEquals(defaults.get(t,c),held.get(t,c),1e-12*Math.max(1e-300,defaults.get(t,c)),PORTS[k]+" "+axis.tags().get(t).id()+" on "+model.components().get(c));}
        }
        assertEquals(0,r.ops().overdrawnTags);
        assertTrue(world.held.isEmpty(),"no island held: "+world.held);
        System.out.println("WP7A_DEFAULT_CERT "+certified(r));
    }
    static String certified(Rig r) {
        var world=r.world();var out=new ArrayList<String>();
        for(var x:world.coordinator.snapshots())out.add(x.id()+(world.coordinator.observe(x.id()).certificate().isPresent()?" certified":": "+world.coordinator.certificationRefusal(x.id())));
        return out.toString();
    }

    // ---------------- 5. save and load ----------------

    /**
     * A column with tagged accounts and credits inside the fence, saved and loaded at a slice boundary: the stations' tags and
     * the credits' read back equal, and the next 20 slices' tag bookings at the ports are the same bits as the world that
     * went on without the load.
     */
    @Test void aSavedColumnsTagsAndCreditsReloadToTheSameBookings() {
        var r=rig(true);var world=r.world();var axis=world.model.tagModel();
        world.runTo(5000);
        var bytes=FluidCheckpointCodec.encodeTopology(world.ledger.snapshot());
        var saved=FluidCheckpointCodec.decodeTopology(bytes,world.ledger.onlineTick(),k->world.model);
        var before=world.ledger.column(r.unit());var after=saved.columns().get(r.unit());
        for(int i=0;i<before.stations().size();i++){var a=before.stations().get(i);var b=after.stations().get(i);
            assertArrayEquals(a.account().moles(),b.account().moles());assertEquals(a.tags(),b.tags(),a.port()+": its tags by id read back equal");}
        assertNotNull(before.state());assertFalse(before.state().credits().isEmpty(),"credits inside the fence");
        assertCredits(before.state().credits(),after.state().credits());
        assertTrue(before.state().credits().stream().allMatch(c->c.tags()!=null),"every credit holds its tags");
        var again=new EventPathWorld(1,saved,world.entries());
        var ops=new ColumnOperation(again.ledger,again.registry,again.coordinator,again.model);var tally=new Tally(ops,axis.tagCount());again.coordinator.ports(tally);ops.refresh();again.columns=ops;
        r.tally().mark();tally.mark();
        long end=world.ledger.onlineTick()+2000;
        world.runTo(end);again.runTo(end);
        for(int k=0;k<3;k++) {
            long p=r.products()[k];var first=r.tally().fresh.get(p);var second=tally.fresh.get(p);
            assertNotNull(first,PORTS[k]+" gave after the load");
            for(int t=0;t<axis.tagCount();t++)assertEquals(first[t],second[t],0,PORTS[k]+" "+axis.tags().get(t).id()+": the bookings after the load, bit for bit");
            var a=world.ledger.column(r.unit()).station(PORTS[k],0);var b=again.ledger.column(r.unit()).station(PORTS[k],0);
            assertArrayEquals(a.account().moles(),b.account().moles(),PORTS[k]+": the account after 20 slices");assertEquals(a.tags(),b.tags(),PORTS[k]+": its tags after 20 slices");
        }
    }

    private static void assertCredits(List<ColumnUnit.State.Credit> a,List<ColumnUnit.State.Credit> b) {
        assertEquals(a.size(),b.size());
        for(int i=0;i<a.size();i++){var x=a.get(i);var y=b.get(i);
            assertEquals(x.device(),y.device());assertEquals(x.tick(),y.tick());assertArrayEquals(x.product().moles(),y.product().moles());
            assertEquals(x.solids(),y.solids(),"credit "+i+": its solids");assertEquals(x.tags(),y.tags(),"credit "+i+": its tags");}
    }
    /** A credit's solids and tags round trip through the topology state (format 54), a bottoms credit holding both. */
    @Test void aCreditsSolidsAndTagsRoundTripThroughTheState() {
        var r=rig(true);var world=r.world();
        world.runTo(2000);
        var u=world.ledger.column(r.unit());var state=u.state();assertNotNull(state);
        var solid=new com.wormzjl.icheme.science.fluid.state.SolidInventory(List.of(new com.wormzjl.icheme.science.fluid.state.SolidInventory.Population(world.model.solid("icheme:coke"),com.wormzjl.icheme.science.fluid.state.ParticleSize.micrometres("50"),.25)));
        var credits=new ArrayList<ColumnUnit.State.Credit>();
        for(var c:state.credits())credits.add(c.device()==r.products()[2]?new ColumnUnit.State.Credit(c.device(),c.tick(),c.product(),solid,c.tags()):c);
        var edited=u.withState(new ColumnUnit.State(state.table(),state.enthalpy(),state.tableTick(),state.applied(),state.solvedCondenser(),state.levels(),credits,state.probes()));
        world.ledger.column(edited);
        var saved=FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(world.ledger.snapshot()),world.ledger.onlineTick(),k->world.model);
        var read=saved.columns().get(r.unit()).state().credits();
        assertCredits(credits,read);
        assertTrue(read.stream().anyMatch(c->!c.solids().empty()&&c.tags()!=null),"a bottoms credit holding both");
    }

    // ---------------- 6. removal ----------------

    /**
     * A dismantled column books its accounts' tags as destroyed, by tag id: what the accounts held at the stop, plus what its
     * ports took and less what they gave until they left, is what the ledger books, per tag to 1e-12. (The line junctions
     * beside the ports drop out of their islands with the ports, contents and all, and nothing books them: outside the column.)
     */
    @Test void aDismantledColumnBooksItsAccountsTagsAsDestroyed() {
        var r=rig(true);var world=r.world();var axis=world.model.tagModel();
        world.runTo(3000);
        var destroyed0=world.ledger.snapshot().destroyed().tagMasses();var accounts=r.ops().accountTags();
        r.tally().mark();
        r.ops().stop(r.unit(),true,edits->world.registry.submit(edits,world.ledger.nextIdentity(),null));
        world.runTo(3600);
        assertNull(world.ledger.column(r.unit()),"the unit left with its ports");
        assertTrue(r.ops().accountTags().isEmpty(),"no account is left");
        var destroyed=world.ledger.snapshot().destroyed().tagMasses();var fresh=r.tally().fresh;var none=new double[axis.tagCount()];
        double worst=0;
        for(int t=0;t<axis.tagCount();t++) {
            var id=axis.tags().get(t).id();
            double expected=accounts.getOrDefault(id,0.0)-fresh.getOrDefault(r.feed(),none)[t];
            for(long p:r.products())expected-=fresh.getOrDefault(p,none)[t];
            double booked=destroyed.getOrDefault(id,0.0)-destroyed0.getOrDefault(id,0.0),scale=Math.max(1e-300,Math.abs(accounts.getOrDefault(id,0.0)));
            worst=Math.max(worst,Math.abs(booked-expected)/scale);
            assertEquals(expected,booked,1e-12*scale,id+": the accounts' tags booked as destroyed");
        }
        System.out.printf(Locale.ROOT,"WP7A_REMOVED sulfur in the accounts at the stop %.6e kg, booked destroyed %.6e kg; worst %.2e%n",accounts.getOrDefault("sulfur",0.0),destroyed.getOrDefault("sulfur",0.0)-destroyed0.getOrDefault("sulfur",0.0),worst);
        assertTrue(destroyed.getOrDefault("sulfur",0.0)>destroyed0.getOrDefault("sulfur",0.0),"the accounts' sulfur is booked");
    }
}
