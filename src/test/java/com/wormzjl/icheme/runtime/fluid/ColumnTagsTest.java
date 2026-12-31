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
        /** WP7c: by node, the moles its boundaries moved on the world list (into the island positive), where {@link #coordinator} is set. */
        final Map<Long,double[]> movedMoles=new HashMap<>();IslandCoordinator coordinator;List<String> worldList;double[] marks;
        /** WP7d: by node, the energy its boundaries moved, J (into the island positive), where {@link #coordinator} is set. */
        final Map<Long,Double> movedEnergy=new HashMap<>();double ledgerEnergy;double[] madeHcl=new double[2],madeH2s=new double[2];
        /** T3 stage 3: the ledger's net moles made over all compounds between the marks (tick 3000 to 9000). */
        double madeMoles;
        /** Option B of the 700 K trace: the mass the ledger booked as destroyed between the marks, kg (the cracking's reactants). */
        double destroyedKg;
        /** By port, the start ticks of the slices its plans asked nothing over, from the first that asked something. */
        final Map<Long,List<Long>> stood=new HashMap<>();
        /** Run before the column hears of an island's booking, and after; null for nothing. */
        java.util.function.LongConsumer before,after;
        Tally(IslandCoordinator.Ports inner,int tags){this.inner=inner;this.tags=tags;}
        public boolean ready(long island,PassiveNetwork graph,long start){return inner.ready(island,graph,start);}
        public Map<Long,PortPlan> plans(long island,PassiveNetwork graph,IslandClock.Slice slice) {
            var plans=inner.plans(island,graph,slice);
            for(var e:plans.entrySet()) {
                var plan=e.getValue();
                if(plan.massTarget()>0)stood.putIfAbsent(e.getKey(),new ArrayList<>());else if(stood.containsKey(e.getKey()))stood.get(e.getKey()).add(slice.startTick());
                if(plan.moles()==null)continue;var last=lastPlan.put(e.getKey(),plan);if(last==null||last.moles()==null||last.moles().length!=plan.moles().length)continue;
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
            if(coordinator!=null){var own=coordinator.model(island).components();
                for(var b:result.boundaries())movedEnergy.merge(b.nodeId(),b.totalEnergyJoule(),Double::sum);
                for(var b:result.boundaries()){if(b.moles()==null||b.kind()==com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind.MINT)continue;var n=com.wormzjl.icheme.science.plant.port.PortAccounts.onWorld(island,own,worldList,b.moles());var sum=movedMoles.computeIfAbsent(b.nodeId(),id->new double[worldList.size()]);for(int c=0;c<n.length;c++)sum[c]+=n[c];}}
            if(fresh!=null)for(var b:result.tagBoundaries()){var sum=fresh.computeIfAbsent(b.nodeId(),id->new double[tags]);for(int t=0;t<tags;t++)sum[t]+=b.direction()*b.kg().total(t);}
            if(before!=null)before.accept(island);
            inner.booked(island,graph,start,end,result);
            if(after!=null)after.accept(island);
        }
        public void decide(){inner.decide();}
        public PassiveNetwork dispatch(long island,PassiveNetwork graph,IslandClock.Slice slice){return inner.dispatch(island,graph,slice);}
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
    static TagSet tags(Rig r,Port port){var s=station(r,port);var axis=r.world().model.tagModel();return s.tags()==null?axis.defaults(s.account().moles()):AccountTags.onAxis(s.tags(),axis);}

    // ---------------- 1b. a compound an outlet's line does not list ----------------

    /**
     * The feed gains hydrogen in mid run (batch 2026-12-25-amine-absorption): the distillate, whose line does not list it, gives its other
     * compounds on at their share of its rate, and the hydrogen waits in the account at its own enthalpy until the list has grown. This
     * world applies the growth only where the test asks for it, so the wait is as long as the test needs. What the line gives is read over six
     * slices: as it comes to rest one slice is cut short (33 ticks for 100) and the next ones start from there, at the same rate.
     */
    @Test void aCompoundTheLineDoesNotListWaitsAndTheOthersGoOn() {
        var r=rig(false);var world=r.world();var axis=world.model.components();int hydrogen=axis.indexOf("Hydrogen"),m=axis.size();
        r.tally().coordinator=world.coordinator;r.tally().worldList=axis;
        world.runTo(6000);
        long distillate=r.products()[0];var before=r.tally().stood.get(distillate).size();
        // Hydrogen's price in the distillate stands 40 kJ/mol over the others'.
        var run=r.ops().run(r.unit());var rows=ColumnSolve.copy(run.enthalpy);double others=rows[0][0];rows[0][hydrogen]=others+40000;
        r.ops().table(r.unit(),run.table,rows);
        var source=world.ledger.latest().get(r.source());var x=source.spec().composition();assertEquals(0,x[hydrogen],0,"the crude has none");
        double sum=0;for(double v:x)sum+=v;x[hydrogen]=.02*sum;
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(r.source(),new WorldTopologyLedger.Registration(source.device(),new FluidDeviceSpec(1,source.spec().temperature(),source.spec().pressure(),x),source.revision()+1))),world.ledger.nextIdentity(),null);
        long from=world.ledger.onlineTick();
        while(!(station(r,Port.DISTILLATE).account().moles()[hydrogen]>0)&&world.ledger.onlineTick()<from+3000)world.runTo(world.ledger.onlineTick()+20);
        assertTrue(station(r,Port.DISTILLATE).account().moles()[hydrogen]>0,"the distillate holds hydrogen");
        double least=Double.POSITIVE_INFINITY,made=0;var gave=new double[24];
        for(int c=0;c<24;c++) {
            double had=Arrays.stream(r.tally().movedMoles.get(distillate)).sum(),was=Arrays.stream(world.ledger.column(r.unit()).totals().produced().moles()).sum();
            world.runTo(world.ledger.onlineTick()+100);
            gave[c]=Arrays.stream(r.tally().movedMoles.get(distillate)).sum()-had;
            if(c>=5)least=Math.min(least,Arrays.stream(gave,c-5,c+1).average().getAsDouble());
            made=r.ops().run(r.unit()).last.products().get(0).total()-r.ops().run(r.unit()).last.products().get(0).moles()[hydrogen];
            closes(r,m);
        }
        var held=station(r,Port.DISTILLATE).account();double rest=0;for(int c=0;c<m;c++)if(c!=hydrogen)rest+=held.moles()[c];
        System.out.printf(Locale.ROOT,"WAITS crude: others made %.3f mol a cycle, given at least %.3f; %.3f mol of hydrogen waits at %.0f J/mol over the others; slices stood in since %s%n",
                made,least,held.moles()[hydrogen],(held.energy()-rest*others)/held.moles()[hydrogen]-others,r.tally().stood.get(distillate).subList(before,r.tally().stood.get(distillate).size()));
        assertEquals(0,r.tally().movedMoles.get(distillate)[hydrogen],0,"no hydrogen leaves on a list without it");
        assertEquals(before,r.tally().stood.get(distillate).size(),"no slice stands");
        assertTrue(least>.8*made,"the others go on: "+least+" of "+made);
        assertEquals(40000,(held.energy()-rest*others)/held.moles()[hydrogen]-others,400,"the hydrogen waits at its own enthalpy");
        world.beforeSolves=()->r.ops().grow(e->world.registry.submit(e,world.ledger.nextIdentity(),null));
        world.runTo(world.ledger.onlineTick()+6000);
        assertTrue(r.tally().movedMoles.get(distillate)[hydrogen]>0,"the hydrogen leaves when the list has grown");
        assertEquals(before,r.tally().stood.get(distillate).size(),"no slice stands as the list grows");
        assertTrue(world.held.isEmpty(),"no island held: "+world.held);assertEquals(0,r.ops().clamped(),"no account's clamp made moles");
        closes(r,m);
    }
    /** What arrived is held or taken, what was made is held or given, compound by compound; and the energy closes on the condenser. */
    private static void closes(Rig r,int m) {
        var u=r.world().ledger.column(r.unit());var taken=u.totals().taken();var made=u.totals().produced().moles();double scale=taken.total(),out=0;var none=new double[m];
        var feed=u.station(Port.FEED,0).account();var arrived=r.tally().movedMoles.getOrDefault(r.feed(),none);var given=new double[m];
        for(int k=0;k<3;k++){var a=u.station(PORTS[k],0).account();var g=r.tally().movedMoles.getOrDefault(r.products()[k],none);for(int c=0;c<m;c++)given[c]+=a.moles()[c]+g[c];out+=a.energy()+r.tally().movedEnergy.getOrDefault(r.products()[k],0.);}
        for(int c=0;c<m;c++){assertEquals(-arrived[c],feed.moles()[c]+taken.moles()[c],1e-9*scale,"what arrived: "+c);assertEquals(made[c],given[c],1e-9*scale,"what was made: "+c);}
        assertEquals(0,taken.energy()+u.totals().condenser()-out,1e-9*Math.abs(taken.energy()),"the energy closes");
    }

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
        // Dissolved tags: in no product but the bottoms; the bottoms' salt on the cuts the bottoms hold (the feed's even spread kept
        // where the bottoms hold its carrier, the rest on their heaviest cut), none on the water.
        double largest=0;String which="";
        for(int t=0;t<axis.tagCount();t++){
            if(axis.tags().get(t).tagClass()!=TagKind.TagClass.DISSOLVED||axis.accountAt(t))continue;
            for(int k=0;k<2;k++){assertEquals(0,tags(r,PORTS[k]).total(t),"dissolved "+axis.tags().get(t).id()+" in "+PORTS[k]);assertEquals(0,r.tally().at(r.products()[k])[t],"dissolved "+axis.tags().get(t).id()+" given by "+PORTS[k]);}
            var bottoms=tags(r,Port.BOTTOMS);var moles=station(r,Port.BOTTOMS).account().moles();
            for(int c=0;c<moles.length;c++)if(moles[c]>0){double ratio=bottoms.get(t,c)/(moles[c]*mw[c]);if(ratio>largest){largest=ratio;which=axis.tags().get(t).id()+" on "+model.components().get(c);}}
        }
        int salt=tag(axis,"salt");var bottoms=tags(r,Port.BOTTOMS);var bm=station(r,Port.BOTTOMS).account().moles();
        for(int c=0;c<bm.length;c++)if(!(bm[c]>0)||Double.isNaN(axis.cutLowerKelvinAt(c)))assertEquals(0,bottoms.get(salt,c),"the bottoms' salt only on a cut they hold, not on "+model.components().get(c));
        assertTrue(bottoms.get(salt,axis.heaviestCut(salt,bm))>0,"the heaviest cut holds salt");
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
        // The Operation page's streams (the contents display): each product's last cycle read as a stock, its carriers' own tags.
        var shown=r.ops().contents(r.unit(),FluidWorldAuthority.contentsAxis(world.catalog,model));
        var top=shown.stream().filter(x->x.kind()==com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind.DISTILLATE).findFirst().orElseThrow();
        var foot=shown.stream().filter(x->x.kind()==com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind.BOTTOMS).findFirst().orElseThrow();
        assertTrue(shown.stream().anyMatch(x->x.kind()==com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind.FEED),"the feed's held stock");
        System.out.printf(Locale.ROOT,"CONTENTS_COLUMN distillate sulfur %.4f wt%%, bottoms sulfur %.4f wt%% nickel %.2f mg/kg salt %.2f mg NaCl/kg; carriers %d and %d%n",
                top.reading().sulfur(),foot.reading().sulfur(),foot.reading().nickel(),foot.reading().salt(),top.carriers().size(),foot.carriers().size());
        assertTrue(foot.reading().sulfur()>top.reading().sulfur(),"the bottoms hold more sulfur than the distillate");
        // The feed reads what the last cycle took of it, also where the cycle left nothing in the port (owner, 2026-12-31: "not showing feed's tags").
        var feedKind=com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind.FEED;
        var before=shown.stream().filter(x->x.kind()==feedKind).findFirst().orElseThrow();
        assertEquals(100*feedRatio,before.reading().sulfur(),.02*100*feedRatio,"the feed's sulfur, wt%");
        var full=world.ledger.column(r.unit());var drained=new ArrayList<ColumnUnit.Station>();
        for(var s:full.stations())drained.add(s.port()==Port.FEED?s.withAccount(Account.empty(mw.length)).withTags(null):s);
        world.ledger.column(full.withStations(true,drained));
        var after=r.ops().contents(r.unit(),FluidWorldAuthority.contentsAxis(world.catalog,model)).stream().filter(x->x.kind()==feedKind).findFirst();
        world.ledger.column(full);
        assertEquals(before,after.orElse(null),"the feed's contents with nothing in its port");
        assertTrue(foot.carriers().stream().anyMatch(c->c.tags().stream().anyMatch(s->s.id().equals("salt"))),"the bottoms carry the salt");
        assertTrue(top.carriers().stream().noneMatch(c->c.tags().stream().anyMatch(s->s.id().equals("salt"))),"a dissolved tag in no product but the bottoms");
        // A plant whose stated contents still replace its start-up stocks plans other contents each slice: its outlets certify
        // only once they settle (measured: 2e-4 per slice at tick 9000, below 1e-12 by tick 30000); reported, not asserted.
        assertEquals(0,r.ops().overdrawnTags,"no tag overdrawn");
        assertEquals(0,r.ops().clamped(),"no account's clamp made moles");
        assertTrue(world.held.isEmpty(),"no island held: "+world.held);
    }

    // ---------------- WP7c: the acid and base gases at the top ----------------

    private static final double CL_MG_PER_KG=15.16,WATER_PER_KG=.03738,RECEIVER_K=332.15,RECEIVER_PA=250000;
    static final Port[] TOP_PORTS={Port.OFF_GAS,Port.SOUR_WATER,Port.DISTILLATE,Port.DRAW,Port.BOTTOMS};
    /** The five-product table: water to the sour water, the compounds lighter than the first cut to the off gas, pc01-04 distilled, pc05-08 drawn, pc09-12 to the bottoms. */
    private static Port topProduct(String id) {
        if(id.equals(SplitTable.WATER))return Port.SOUR_WATER;
        if(!id.startsWith("crude_pc"))return Port.OFF_GAS;
        int n=Integer.parseInt(id.substring("crude_pc".length()));
        return n<=4?Port.DISTILLATE:n<=8?Port.DRAW:Port.BOTTOMS;
    }
    /** Today's three-product table: the overhead takes the water and the light ends too. */
    private static Port plainProduct(String id){int k=product(id);return PORTS[k];}

    /**
     * The medium crude with 0.03738 kg of water per kg (the preset's steam ratio) and its contents stated, plus
     * {@code acid_chloride} of 15.16 mg of Cl per kg of crude on its cuts and {@code ammonium} at {@code ammonia} mol per mol of
     * that acid on its water, through a pump and the feed valve into a column of the products {@code ports}.
     */
    static Rig topRig(Port[] ports,java.util.function.Function<String,Port> route,double ammonia){return topRig(ports,route,ammonia,true,330,0);}
    /**
     * The same, the feed's {@code acid_chloride} stated where {@code acid} (else only the preset's contents, its hydrolysable
     * chloride), the bottoms product at {@code bottomsK}, and where {@code tau} is above 0 a sump that holds the rig's
     * bottoms (at the feed rate) for {@code tau} seconds, its molar volume a flash of the bottoms at their temperature (WP7d).
     */
    static Rig topRig(Port[] ports,java.util.function.Function<String,Port> route,double ammonia,boolean acid,double bottomsK,double tau) {
        var world=new EventPathWorld();var model=world.model;int m=model.componentCount();var mw=model.molecularWeights();var names=model.components();
        var preset=FluidPresetCatalog.resolve(world.catalog).stream().filter(p->p.id().equals("icheme:medium_crude")).findFirst().orElseThrow();
        var z=preset.moleFractions().clone();int water=m-1;
        double dry=0,cuts=0;for(int c=0;c<m;c++){dry+=z[c]*mw[c];if(names.get(c).startsWith("crude_pc"))cuts+=z[c]*mw[c];}
        z[water]+=WATER_PER_KG*dry/mw[water];
        var contents=new TreeMap<String,Map<String,Double>>(preset.contents());
        var acidRow=new TreeMap<String,Double>();for(var id:names)if(id.startsWith("crude_pc"))acidRow.put(id,CL_MG_PER_KG*1e-6*dry/cuts);
        if(acid)contents.put("acid_chloride",acidRow);
        if(ammonia>0){double molAcidPerKg=CL_MG_PER_KG*1e-6/.035453;contents.put("ammonium",Map.of(com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator.WATER,ammonia*molAcidPerKg*.014007/WATER_PER_KG));}
        var feedSpec=new FluidDeviceSpec(1,400,1000000,z).withContents(contents);
        var n2=EventPathWorld.nitrogen().composition();
        long source=world.place(0,64,0,Kind.GENERATOR,Direction.EAST,new FlowControl.Passive(),feedSpec,.05);
        world.place(1,64,0,Kind.PIPE,Direction.EAST,.05);
        long feedValve=world.place(2,64,0,Kind.VALVE,Direction.EAST,FluidDeviceSpec.nitrogen(world.catalog),.05);
        int count=ports.length;var valves=new long[count];var voids=new long[count];
        // The product lines list the crude's compounds, the two gases and the cracking's gases (T3 stage 3; a trace of each),
        // as an island grows its list only through the engine's queued edits, which this world does not apply.
        var line=z.clone();for(var id:List.of("HydrogenChloride","Ammonia","Ethylene","Propylene","HydrogenSulfide"))line[names.indexOf(id)]+=1e-9;
        var lineSpec=new FluidDeviceSpec(1,330,150000,line);
        for(int k=0;k<count;k++){int at=4*k+8;valves[k]=world.place(11,64,at,Kind.VALVE,Direction.EAST,lineSpec,.05);world.place(12,64,at,Kind.PIPE,Direction.EAST,lineSpec,.05);
            voids[k]=world.place(13,64,at,Kind.VOID,Direction.EAST,lineSpec,.05);}
        var ops=new ColumnOperation(world.ledger,world.registry,world.coordinator,model);var tally=new Tally(ops,model.tagModel().tagCount());tally.coordinator=world.coordinator;tally.worldList=names;world.coordinator.ports(tally);
        world.runTo(40);
        long unit=world.ledger.reserve(1);long feed=world.ledger.nextIdentity();var products=new long[count];for(int k=0;k<count;k++)products[k]=feed+1+k;
        var g=world.registry.registrations().get(feedValve).device().geometry();
        var setpoints=new Setpoints(FEED_RATE,FEED_RATE,330,1,0,new double[0],new double[0],new double[0]);
        var stations=new ArrayList<>(List.of(new ColumnUnit.Station(Port.FEED,0,feed,feedValve,Account.empty(m))));
        var edits=new ArrayList<>(List.of(new WorldTopologyLedger.Edit(feed,new WorldTopologyLedger.Registration(port(feed,3,0,Kind.VOID,Direction.WEST,g),new FluidDeviceSpec(1,330,150000,n2),0))));
        for(int k=0;k<count;k++){stations.add(new ColumnUnit.Station(ports[k],0,products[k],valves[k],Account.empty(m)));
            edits.add(new WorldTopologyLedger.Edit(products[k],new WorldTopologyLedger.Registration(port(products[k],10,4*k+8,Kind.GENERATOR,Direction.EAST,g),new FluidDeviceSpec(1,330,250000,line),0)));}
        world.ledger.column(new ColumnUnit(unit,new PhysicalFluidTopology.Position(EventPathWorld.DIM,6,70,0),true,setpoints,stations,ColumnUnit.Totals.empty(m)));
        world.registry.submit(edits,products[count-1]+1,null);
        ops.refresh();world.columns=ops;
        double sum=0;for(double v:z)sum+=v;var zn=new double[m];for(int c=0;c<m;c++)zn[c]=z[c]/sum;
        double h=model.flashTP(400,1000000,zn.clone(),()->{}).enthalpy();
        var list=new ArrayList<SplitTable.Product>();var rows=new double[count][m];
        for(int k=0;k<count;k++){var rec=new double[m];for(int c=0;c<m;c++)rec[c]=route.apply(names.get(c))==ports[k]?1:0;
            boolean top=ports[k]==Port.OFF_GAS||ports[k]==Port.SOUR_WATER||ports[k]==Port.DISTILLATE;
            list.add(new SplitTable.Product(ports[k],0,rec,top?RECEIVER_K:ports[k]==Port.BOTTOMS?bottomsK:330,RECEIVER_PA));Arrays.fill(rows[k],h-1000);}
        var held=new boolean[m];Arrays.fill(held,true);
        var table=new SplitTable(names,list,0,new double[0],-1000,new SplitTable.Reference(zn,h,30,new double[0],1,setpoints,400,new double[0]),held);
        if(tau>0) {
            var b=new double[m];double n=0;for(int c=0;c<m;c++)if(route.apply(names.get(c))==Port.BOTTOMS){b[c]=zn[c]*FEED_RATE;n+=b[c];}
            double vm=FluidThermodynamics.liquidStreamVolume(model.flashTP(bottomsK,RECEIVER_PA,b.clone(),()->{}))/n;
            table=table.withSump(new SplitTable.Sump(tau*n*vm,vm));
        }
        ops.table(unit,table,new ColumnSolve.Solved(table,rows,null,-1000,"test","").enthalpy());
        return new Rig(world,ops,tally,unit,feed,products,source,voids,new double[model.tagModel().tagCount()]);
    }
    /** Each world compound's moles over the world: the islands' stock, the column's accounts, less what crossed at a node that is no port, plus destroyed less constructed. */
    static double[] worldMoles(Rig r) {
        var world=r.world();var names=world.model.components();var out=new double[names.size()];var coordinator=world.coordinator;
        for(var s:coordinator.snapshots()){var island=coordinator.snapshot(s.id());var own=coordinator.model(s.id()).components();
            for(var n:island.graph().reservoirs())if(!n.fixed()){var x=com.wormzjl.icheme.science.plant.port.PortAccounts.onWorld(s.id(),own,names,n.inventory().moles());for(int c=0;c<out.length;c++)out[c]+=x[c];}}
        for(var st:world.ledger.column(r.unit()).stations()){var x=st.account().moles();for(int c=0;c<out.length;c++)out[c]+=x[c];if(st.owed()!=null){var o=st.owed().account().moles();for(int c=0;c<out.length;c++)out[c]-=o[c];}}
        var ports=new HashSet<Long>();ports.add(r.feed());for(long p:r.products())ports.add(p);
        for(var e:r.tally().movedMoles.entrySet())if(!ports.contains(e.getKey()))for(int c=0;c<out.length;c++)out[c]-=e.getValue()[c];
        var ledger=world.ledger.snapshot();var d=ledger.destroyed().moles();var b=ledger.constructed().moles();
        for(int c=0;c<out.length;c++)out[c]+=d[c]-b[c];
        return out;
    }
    /** Chlorine (the hydrolysable and the acid tags' kg plus the compound's moles times 0.035453) and nitrogen of the ammonium and ammonia over the world, kg. */
    static double[] elements(Rig r) {
        var axis=r.world().model.tagModel();var tags=world(r);var moles=worldMoles(r);var names=r.world().model.components();
        return new double[]{tags[tag(axis,"hydrolysable_chloride")]+tags[tag(axis,"acid_chloride")]+moles[names.indexOf("HydrogenChloride")]*.035453,tags[tag(axis,"ammonium")]+moles[names.indexOf("Ammonia")]*.014007};
    }

    /** One run of a top rig: its numbers and the assertions every form shares (closures, no acid in the oil products). */
    private static Rig runTop(Port[] ports,java.util.function.Function<String,Port> route,double ammonia,String label){return runTop(ports,route,ammonia,label,-1);}
    /** The sour water's acid_chloride (kg) and water (kg) credited so far: its account plus what it gave. */
    static double[] sourWater(Rig r) {
        var model=r.world().model;var axis=model.tagModel();int cl=tag(axis,"acid_chloride"),water=model.componentCount()-1;var mw=model.molecularWeights();
        long device=r.products()[java.util.Arrays.asList(TOP_PORTS).indexOf(Port.SOUR_WATER)];var gave=r.tally().at(device);var gaveMoles=r.tally().movedMoles.getOrDefault(device,new double[mw.length]);
        // And what the column took of the feed: its arrivals at the feed port less its feed account, acid and water.
        var u=r.world().ledger.column(r.unit());
        return new double[]{tags(r,Port.SOUR_WATER).total(cl)+gave[cl],(station(r,Port.SOUR_WATER).account().moles()[water]+gaveMoles[water])*mw[water],
                -r.tally().at(r.feed())[cl]-tags(r,Port.FEED).total(cl),u.totals().taken().moles()[water]*mw[water]};
    }
    private static Rig runTop(Port[] ports,java.util.function.Function<String,Port> route,double ammonia,String label,long mark) {
        return runTop(topRig(ports,route,ammonia),label,mark>0?ColumnTagsTest::sourWater:null);
    }
    /** The column's energy that left its own balance: produced less taken, reboiler, condenser and pumparounds, J. */
    static double columnEnergy(Rig r){var t=r.world().ledger.column(r.unit()).totals();return t.produced().energy()-t.taken().energy()-t.reboiler()-t.condenser()-t.pumparounds();}
    /** The ledger's conversion energy: constructed less destroyed, J. */
    static double ledgerEnergy(Rig r){var l=r.world().ledger.snapshot();return l.constructed().totalEnergy()-l.destroyed().totalEnergy();}
    /** The mass the ledger booked as destroyed, kg. */
    static double ledgerDestroyedKg(Rig r){return mass(r.world().ledger.snapshot().destroyed().moles(),r.world().model.molecularWeights());}
    /** The ledger's net moles made over every compound (T3 stage 3). */
    static double ledgerMoles(Rig r){var l=r.world().ledger.snapshot();double s=0;for(double v:l.constructed().moles())s+=v;for(double v:l.destroyed().moles())s-=v;return s;}
    /** Rig {@code r} run to tick 9000 with the closures every form shares, {@code marker}'s figures kept at tick 3000. */
    private static Rig runTop(Rig r,String label,java.util.function.Function<Rig,double[]> marker) {
        var world=r.world();var axis=world.model.tagModel();var names=world.model.components();
        world.runTo(3000);
        if(marker!=null)r.tally().marks=marker.apply(r);
        int hclIndex=names.indexOf("HydrogenChloride");r.tally().madeHcl[0]=world.ledger.snapshot().constructed().moles()[hclIndex]-world.ledger.snapshot().destroyed().moles()[hclIndex];
        int h2sIndex=names.indexOf("HydrogenSulfide");if(h2sIndex>=0)r.tally().madeH2s[0]=world.ledger.snapshot().constructed().moles()[h2sIndex]-world.ledger.snapshot().destroyed().moles()[h2sIndex];
        var tags0=world(r);var moles0=worldMoles(r);var el0=elements(r);double column0=columnEnergy(r),ledger0=ledgerEnergy(r),ledgerMoles0=ledgerMoles(r),destroyedKg0=ledgerDestroyedKg(r),taken0=r.world().ledger.column(r.unit()).totals().taken().energy();
        world.runTo(9000);
        var tags1=world(r);var moles1=worldMoles(r);var el1=elements(r);
        r.tally().madeHcl[1]=world.ledger.snapshot().constructed().moles()[hclIndex]-world.ledger.snapshot().destroyed().moles()[hclIndex];
        if(h2sIndex>=0)r.tally().madeH2s[1]=world.ledger.snapshot().constructed().moles()[h2sIndex]-world.ledger.snapshot().destroyed().moles()[h2sIndex];
        // Energy: the ledger's conversions (WP7c's gases at their products' prices, WP7d's heat), checked by each test; the
        // column's own totals are printed beside them (their condenser total also holds the outlets' booking differences).
        double column=columnEnergy(r)-column0,ledger=ledgerEnergy(r)-ledger0,through=Math.abs(r.world().ledger.column(r.unit()).totals().taken().energy()-taken0);
        r.tally().ledgerEnergy=ledger;r.tally().madeMoles=ledgerMoles(r)-ledgerMoles0;r.tally().destroyedKg=ledgerDestroyedKg(r)-destroyedKg0;
        var supplied=r.tally().at(r.source());
        double worstTag=0,worstMole=0;
        // The scale of each tag: what the source supplied, what the ledger converted of it (WP7c, WP7d), the totals.
        var converted=world.ledger.snapshot().destroyed().tagMasses();
        for(int t=0;t<tags0.length;t++){double scale=Math.max(1e-300,Math.max(Math.abs(supplied[t])+Math.abs(converted.getOrDefault(axis.tags().get(t).id(),0.)),Math.max(Math.abs(tags0[t]),Math.abs(tags1[t]))));worstTag=Math.max(worstTag,Math.abs(tags1[t]-tags0[t])/scale);
            assertEquals(tags0[t],tags1[t],1e-12*scale,label+": tag "+axis.tags().get(t).id()+" closes over the world");}
        // The scale of each compound: what crossed at a node (the lines hold a trace of each gas that only the voids take), what the ledger converted, the totals.
        var crossed=new double[names.size()];for(var moved:r.tally().movedMoles.values())for(int c=0;c<crossed.length;c++)crossed[c]=Math.max(crossed[c],Math.abs(moved[c]));var books=world.ledger.snapshot();var made=books.constructed().moles();var taken=books.destroyed().moles();
        for(int c=0;c<moles0.length;c++){double scale=Math.max(1e-300,Math.max(Math.max(crossed[c],Math.max(made[c],taken[c])),Math.max(Math.abs(moles0[c]),Math.abs(moles1[c]))));worstMole=Math.max(worstMole,Math.abs(moles1[c]-moles0[c])/scale);
            assertEquals(moles0[c],moles1[c],1e-12*scale,label+": "+names.get(c)+"'s moles close over the world");}
        double clScale=Math.max(Math.abs(supplied[tag(axis,"acid_chloride")])+Math.abs(supplied[tag(axis,"hydrolysable_chloride")])+crossed[hclIndex]*.035453,Math.abs(el0[0]));
        assertEquals(el0[0],el1[0],1e-12*clScale,label+": chlorine closes");
        double nScale=Math.max(1e-300,Math.max(Math.abs(supplied[tag(axis,"ammonium")])+crossed[names.indexOf("Ammonia")]*.014007,Math.abs(el0[1])));
        assertEquals(el0[1],el1[1],1e-12*nScale,label+": nitrogen closes");
        int cl=tag(axis,"acid_chloride");
        for(var p:new Port[]{Port.BOTTOMS,Port.DRAW})assertEquals(0,tags(r,p).total(cl),label+": no acid_chloride in "+p);
        System.out.printf(Locale.ROOT,"WP7C_CLOSURE %s tags worst %.3e, moles worst %.3e, chlorine %.3e, nitrogen %.3e, conversions %.6e J (the column's totals %.6e J of %.6e J taken); overdrawn %d%n",label,worstTag,worstMole,
                Math.abs(el1[0]-el0[0])/clScale,Math.abs(el1[1]-el0[1])/nScale,ledger,column,through,r.ops().overdrawnTags);
        assertTrue(world.held.isEmpty(),label+": no island held: "+world.held);
        return r;
    }

    /**
     * WP7c: a wet crude whose acid_chloride is stated on its cuts runs through a column with an off gas and a sour water: the
     * acid leaves at the top and the sour water holds it as ions, 11.44 mmol/kg at pH 1.94 (the check script's, with Henry's
     * constants; here the kernel's fugacity coefficients); no acid in the oil products; chlorine closes across tag and compound.
     */
    @Test void aColumnGivesItsAcidToTheTopAndTheSourWaterHoldsItAsIons() {
        var r=runTop(TOP_PORTS,ColumnTagsTest::topProduct,0,"acid",3000);var world=r.world();var model=world.model;var axis=model.tagModel();var names=model.components();var mw=model.molecularWeights();
        int cl=tag(axis,"acid_chloride"),hcl=names.indexOf("HydrogenChloride"),water=names.size()-1;
        // The sour water's acid per kg of water over the window (from tick 3000: the start-up's water came before the acid):
        // its account's gain plus what it gave, over the same of its water.
        var now=sourWater(r);var at=r.tally().marks;
        double clTotal=now[0]-at[0],waterTotal=now[1]-at[1];
        // The feed the column took over the window: the line delivers water and oil in other shares than the source holds them.
        double fed=1e3*(now[2]-at[2])/.035453/(now[3]-at[3]);
        double mmol=1e3*clTotal/.035453/waterTotal;
        double pH=r.ops().sourPh(r.unit());
        // The two fugacities per mole at the receiver, from the last cycle's products.
        var og=station(r,Port.OFF_GAS);double ogHcl=og.account().moles()[hcl]+r.tally().movedMoles.getOrDefault(r.products()[0],new double[names.size()])[hcl];
        double totalHcl=ogHcl+clTotal/.035453;
        for(var p:new Port[]{Port.DISTILLATE})assertEquals(0,tags(r,p).total(cl),"no acid_chloride in "+p);
        // The last cycle's receiver: the off gas as vapour, the distillate and the sour water as liquids; Henry's form beside it.
        var last=r.ops().lastStep(r.unit());var t=world.ledger.column(r.unit());
        var phases=new double[3][];var portsAt=new Port[]{Port.OFF_GAS,Port.DISTILLATE,Port.SOUR_WATER};
        for(int i=0;i<3;i++)phases[i]=last.products().get(java.util.Arrays.asList(TOP_PORTS).indexOf(portsAt[i])).moles();
        double kernel=com.wormzjl.icheme.science.fluid.network.SoluteExchange.fugacityPerMole(model,RECEIVER_K,RECEIVER_PA,hcl,phases,new boolean[]{true,false,false});
        double nGas=0;for(double v:phases[0])nGas+=v;double hHcl=.1*Math.pow(100,(RECEIVER_K-298.15)/75);
        double henry=RECEIVER_PA/(nGas+phases[2][water]*(RECEIVER_PA/101325)/hHcl);
        double[] f={kernel,henry};
        System.out.printf(Locale.ROOT,"WP7C_ACID sour water %.4f mmol/kg of water (%.6e kg Cl on %.4f kg water; the feed taken %.4f, the source 11.4396), pH %.4f; HCl in the off gas %.4e of the acid; fugacity per mole kernel %.4e Pa/mol, Henry %.4e Pa/mol; largest product move %.3e%n",
                mmol,clTotal,waterTotal,fed,pH,ogHcl/totalHcl,f[0],f[1],r.ops().largestMove);
        // Less the molecular share that leaves in the off gas (below 1e-5) and the credits' lag at the window's ends.
        assertEquals(fed,mmol,2e-5*fed,"the sour water holds the acid the column took, per kg of the water it took");
        assertEquals(11.44,mmol,.15,"near the source's 11.44 mmol/kg");
        assertEquals(1.94,pH,.05,"the sour water's pH");
        assertTrue(ogHcl<=1e-5*totalHcl,"the off gas takes 1e-5 of the acid or less: "+ogHcl/totalHcl);
    }

    /** WP7c: with ammonium at 2 mol per mol of acid on the feed's water the sour water stands near pH 8.2 and about half the ammonia leaves in the off gas. */
    @Test void theWaterOfAColdStartBoilsOutOfTheBottomsStore() {
        var r=topRig(TOP_PORTS,ColumnTagsTest::topProduct,0,false,330,0);var world=r.world();var model=world.model;var names=model.components();int m=names.size(),water=m-1;
        r.ops().solves(new ColumnOperation.Solves() {
            @Override public com.wormzjl.icheme.science.column.v3.V3ColumnInput design(ColumnUnit unit){return ColumnRunTest.Fake.DESIGN;}
            @Override public boolean submit(long unit,ColumnSolve.Job job,java.util.function.Consumer<ColumnSolve.Outcome> done){return false;}});
        world.runTo(3000);
        // The store: oil at 560 K over three hundredths of its moles of water, half of what its outlet holds.
        final double OIL=.5*r.ops().run(r.unit()).capacities.get(r.products()[4]);
        var oil=new double[m];oil[names.indexOf("crude_pc09")]=.6*OIL;oil[names.indexOf("crude_pc10")]=.4*OIL;var wet=new double[m];wet[water]=.03*OIL;
        var store=new Account(oil,model.flashTP(560,RECEIVER_PA,oil.clone(),()->{}).enthalpy()).plus(new Account(wet,model.flashTP(330,RECEIVER_PA,wet.clone(),()->{}).enthalpy()));
        var u=world.ledger.column(r.unit());var stations=new ArrayList<>(u.stations());
        for(int i=0;i<stations.size();i++)if(stations.get(i).port()==Port.BOTTOMS)stations.set(i,stations.get(i).withAccount(store).withTags(null));
        world.ledger.column(u.withStations(true,stations));
        var moles0=worldMoles(r);var tags0=world(r);var totals0=world.ledger.column(r.unit()).totals();double held0=accounts(r),ledger0=ledgerEnergy(r);
        double boot0=station(r,Port.SOUR_WATER).account().moles()[water]+r.tally().movedMoles.getOrDefault(r.products()[1],new double[m])[water];
        world.runTo(5000);
        var u1=world.ledger.column(r.unit());var bottoms=station(r,Port.BOTTOMS).account();
        var state=model.equilibriumPH(500,RECEIVER_PA,bottoms.energy(),bottoms.moles(),()->{});
        assertEquals(0,Arrays.stream(state.vaporAmounts()).sum(),1e-9*bottoms.total(),"the store is a liquid at "+state.temperature()+" K");
        assertTrue(bottoms.moles()[water]<.8*.03*OIL,"water left in the store: "+bottoms.moles()[water]+" mol");
        double boot=station(r,Port.SOUR_WATER).account().moles()[water]+r.tally().movedMoles.getOrDefault(r.products()[1],new double[m])[water]-boot0;
        double fed=u1.totals().taken().moles()[water]-totals0.taken().moles()[water];
        assertTrue(boot>fed+.2*.03*OIL,"the boot got "+boot+" mol, the feed brought "+fed);
        // Every mole, tag and joule is somewhere.
        var moles1=worldMoles(r);for(int c=0;c<m;c++)assertEquals(moles0[c],moles1[c],1e-9*Math.max(1,store.total()),names.get(c));
        var tags1=world(r);for(int q=0;q<tags0.length;q++)assertEquals(tags0[q],tags1[q],1e-9*Math.max(1e-3,Math.abs(tags0[q])),model.tagModel().tags().get(q).id());
        double condensed=u1.totals().condenser()-totals0.condenser();
        assertTrue(condensed<-4e4*.2*.03*OIL,"the condenser took the steam's heat: "+condensed+" J");assertTrue(fed>0,"the column went on taking its feed");
        assertEquals(u1.totals().taken().energy()-totals0.taken().energy()+condensed+ledgerEnergy(r)-ledger0,accounts(r)-held0,1e-9*Math.abs(store.energy()),"the energy closes on the condenser");
        System.out.printf(Locale.ROOT,"STORE_BOILS %.1f mol of oil, water %.3f to %.3f mol, the boot %.3f of which %.3f came with the feed, condenser %.4e J%n",OIL,.03*OIL,bottoms.moles()[water],boot,fed,condensed);
        assertTrue(world.held.isEmpty(),"no island held: "+world.held);assertEquals(0,r.ops().overdrawnTags);
    }
    /** The energy of the products' accounts and of what their ports gave, J. */
    private static double accounts(Rig r) {
        double joule=0;for(int k=0;k<TOP_PORTS.length;k++){var s=station(r,TOP_PORTS[k]);joule+=s.account().energy()-(s.owed()==null?0:s.owed().account().energy())+r.tally().movedEnergy.getOrDefault(r.products()[k],0.);}
        return joule;
    }

    /**
     * An outlet's slice is planned on what its account held. Whatever takes that away before the slice books, no mole, tag or joule is made: what the line took beyond the account is owed,
     * and the next cycle's make pays it. Here all of the bottoms goes back to the feed ahead of every third booking of their line (the fifth joined run of 2026-12-30: T-302's sump).
     */
    @Test void aLineThatTookMoreThanTheAccountHeldIsPaidByTheNextMake() {
        var r=topRig(TOP_PORTS,ColumnTagsTest::topProduct,0,false,330,0);var world=r.world();var model=world.model;var names=model.components();int m=names.size();
        world.runTo(3000);
        var moles0=worldMoles(r);var tags0=world(r);var totals0=world.ledger.column(r.unit()).totals();double held0=accounts(r)+station(r,Port.FEED).account().energy(),fed0=r.tally().movedEnergy.getOrDefault(r.feed(),0.),ledger0=ledgerEnergy(r);
        double through=moles(totals0.taken().moles());int[] bookings=new int[2];double[] most=new double[1];
        r.tally().before=island->{
            if(world.registry.owner(r.products()[4])!=island||bookings[0]++%3!=0)return;
            var u=world.ledger.column(r.unit());var s=u.station(Port.BOTTOMS,0);if(!(s.account().total()>0))return;
            bookings[1]++;
            var stations=new ArrayList<ColumnUnit.Station>();
            for(var st:u.stations())stations.add(st==s?s.withAccount(Account.empty(m)).withTags(AccountTags.of(model.tagModel().defaults(new double[m]),s.tags(),model.tagModel()))
                    :st.port()==Port.FEED?st.withAccount(st.account().plus(s.account())).withTags(AccountTags.of(AccountTags.onAxis(st.tags(),model.tagModel()).plus(AccountTags.onAxis(s.tags(),model.tagModel())),st.tags(),model.tagModel())):st);
            world.ledger.column(u.withStations(true,stations));
        };
        // The cycle of the same tick may pay it already, so it is read where it is booked.
        r.tally().after=island->{var owed=station(r,Port.BOTTOMS).owed();if(owed!=null)most[0]=Math.max(most[0],owed.account().total());};
        for(int tick=3020;tick<=6000;tick+=20) {
            if(tick==5000)r.tally().before=null;
            world.runTo(tick);
            var now=worldMoles(r);for(int c=0;c<m;c++)assertEquals(moles0[c],now[c],1e-9*through,names.get(c)+" at tick "+tick);
        }
        System.out.printf(Locale.ROOT,"COLUMN_OWES %d of %d bookings found the bottoms gone; owed at most %.4f mol, %.4f mol in all; now %s%n",bookings[1],bookings[0],most[0],r.ops().clamped(),station(r,Port.BOTTOMS).owed());
        assertTrue(bookings[1]>3&&most[0]>0&&r.ops().clamped()>0,"the line took more than was there");
        assertNull(station(r,Port.BOTTOMS).owed(),"and it is paid");
        var tags1=world(r);for(int q=0;q<tags0.length;q++)assertEquals(tags0[q],tags1[q],1e-9*Math.max(1e-3,Math.abs(tags0[q])),model.tagModel().tags().get(q).id());
        var totals1=world.ledger.column(r.unit()).totals();
        assertEquals(-(r.tally().movedEnergy.get(r.feed())-fed0)+totals1.condenser()-totals0.condenser()+ledgerEnergy(r)-ledger0,accounts(r)+station(r,Port.FEED).account().energy()-held0,1e-9*Math.abs(totals1.taken().energy()),"the energy closes on the condenser");
        assertTrue(world.held.isEmpty(),"no island held: "+world.held);
    }
    private static double moles(double[] n){double s=0;for(double v:n)s+=v;return s;}

    /** What a station owes is a fact: a save holds it, and a column dismantled with it books what it held less what it owed. */
    @Test void whatAColumnOwesIsSavedAndLeavesWithIt() {
        var r=topRig(TOP_PORTS,ColumnTagsTest::topProduct,0,false,330,0);var world=r.world();var model=world.model;int m=model.componentCount();
        world.runTo(3000);
        var u=ColumnOperation.explicit(world.ledger.column(r.unit()),model.tagModel());var n=new double[m];n[0]=1e6;n[m-1]=2;
        var owed=new ColumnUnit.Owed(new Account(n,-5e5),new AccountTags(new TreeMap<>(Map.of("acid_chloride",n))));
        world.ledger.column(u=u.withStations(true,u.stations().stream().map(s->s.port()==Port.BOTTOMS?s.withOwed(owed):s).toList()));
        var read=FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(world.ledger.snapshot()),world.ledger.onlineTick(),k->model).columns().get(r.unit());
        for(var s:u.stations()) {
            var again=read.station(s.port(),s.index()).owed();
            if(s.owed()==null){assertNull(again,s.port()+" owes nothing");continue;}
            assertArrayEquals(n,again.account().moles(),0);assertEquals(-5e5,again.account().energy(),0);assertEquals(owed.tags(),again.tags());
        }
        var before=world.ledger.snapshot();var holds=new double[m];double joule=0;for(var s:u.stations()){var x=s.account().moles();for(int c=0;c<m;c++)holds[c]+=x[c];joule+=s.account().energy();}
        world.ledger.removeColumn(r.unit());
        var after=world.ledger.snapshot();
        for(int c=0;c<m;c++)assertEquals(holds[c]-n[c],after.destroyed().moles()[c]-before.destroyed().moles()[c]-after.constructed().moles()[c]+before.constructed().moles()[c],1e-9*Math.max(1,n[c]),model.components().get(c));
        assertEquals(joule+5e5,after.destroyed().totalEnergy()-before.destroyed().totalEnergy(),1e-6*Math.abs(joule));
    }

    @Test void withTwiceTheAmmoniaTheSourWaterIsBasicAndHalfTheAmmoniaLeavesAsGas() {
        var r=runTop(TOP_PORTS,ColumnTagsTest::topProduct,2,"ammonia");var world=r.world();var model=world.model;var axis=model.tagModel();var names=model.components();
        int nh4=tag(axis,"ammonium"),nh3=names.indexOf("Ammonia");
        long og=r.products()[0],sw=r.products()[1];
        double gas=station(r,Port.OFF_GAS).account().moles()[nh3]+r.tally().movedMoles.getOrDefault(og,new double[names.size()])[nh3];
        double ions=(tags(r,Port.SOUR_WATER).total(nh4)+r.tally().at(sw)[nh4])/.014007;
        double pH=r.ops().sourPh(r.unit());
        System.out.printf(Locale.ROOT,"WP7C_AMMONIA pH %.4f; ammonia in the off gas %.4f of the total%n",pH,gas/(gas+ions));
        assertEquals(8.2,pH,.3,"the sour water's pH");
        assertEquals(.5,gas/(gas+ions),.1,"about half the ammonia as its gas");
    }

    /** WP7c: today's three-product column (no sour water, no off gas) with the same feed: all the chlorine leaves as hydrogen chloride in the distillate. */
    @Test void withoutASourWaterAllTheAcidIsItsGasInTheDistillate() {
        var r=runTop(PORTS,ColumnTagsTest::plainProduct,0,"three");var world=r.world();var model=world.model;var axis=model.tagModel();var names=model.components();
        int cl=tag(axis,"acid_chloride"),hcl=names.indexOf("HydrogenChloride");
        for(var p:PORTS)assertEquals(0,tags(r,p).total(cl),"no acid_chloride in "+p);
        var ledger=world.ledger.snapshot();double made=ledger.constructed().moles()[hcl],consumed=ledger.destroyed().tagMasses().getOrDefault("acid_chloride",0.);
        double held=station(r,Port.DISTILLATE).account().moles()[hcl];
        System.out.printf(Locale.ROOT,"WP7C_THREE HCl made %.6e mol (%.6e kg Cl), tag consumed %.6e kg; in the distillate account %.6e mol; pH %s%n",made,made*.035453,consumed,held,r.ops().sourPh(r.unit()));
        assertTrue(made>0,"the ledger books the compound made");
        assertEquals(made*.035453,consumed,1e-12*consumed,"and the tag consumed");
        assertTrue(Double.isNaN(r.ops().sourPh(r.unit())),"no sour water: no pH");
        for(var p:new Port[]{Port.DRAW,Port.BOTTOMS})assertEquals(0,station(r,p).account().moles()[hcl],"no HCl in "+p);
    }

    // ---------------- WP7d: the column's bottom is a reaction site ----------------

    /** Per tag the column took of the feed (its arrivals less its feed account) and the bottoms credited (account plus gifts), kg; then the bottoms' moles and energy credited. */
    static double[] bottoms(Rig r) {
        var axis=r.world().model.tagModel();int n=axis.tagCount();long device=r.products()[java.util.Arrays.asList(TOP_PORTS).indexOf(Port.BOTTOMS)];
        var out=new double[2*n+2];var feedTags=tags(r,Port.FEED);var botTags=tags(r,Port.BOTTOMS);var gave=r.tally().at(device);
        for(int t=0;t<n;t++){out[t]=-r.tally().at(r.feed())[t]-feedTags.total(t);out[n+t]=botTags.total(t)+gave[t];}
        var s=station(r,Port.BOTTOMS);double moles=s.account().total();for(double v:r.tally().movedMoles.getOrDefault(device,new double[r.world().model.componentCount()]))moles+=v;
        out[2*n]=moles;out[2*n+1]=s.account().energy()+r.tally().movedEnergy.getOrDefault(device,0.);
        return out;
    }

    /**
     * WP7d: the medium crude with its stated contents (its hydrolysable chloride; no acid_chloride) through the five-product
     * column, its bottoms at 620 K in a sump of 810 s: the hydrolysable chloride hydrolyses and its acid leaves at the top in
     * the sour water; the bottoms' asphaltenes and resins lose 1.397 % and 0.701 % to cores; nothing cokes. Since T3 stage 3
     * the sump cracks (613 K window): the ledger books the moles it made (the gas to the off-gas, the rest in the bottoms)
     * at their products' price, less the heat it took off the bottoms.
     */
    @Test void theBottomHydrolysesTheChlorideAndMakesCoresInTheSump() {
        var r=runTop(topRig(TOP_PORTS,ColumnTagsTest::topProduct,0,false,620,810),"bottom620",ColumnTagsTest::bottoms);
        var world=r.world();var axis=world.model.tagModel();int n=axis.tagCount();
        var at=r.tally().marks;var now=bottoms(r);
        int asph=tag(axis,"asphaltenes"),res=tag(axis,"resins"),cores=tag(axis,"asphaltene_cores"),hyd=tag(axis,"hydrolysable_chloride"),cl=tag(axis,"acid_chloride"),fines=tag(axis,"coke_fines");
        double tookA=now[asph]-at[asph],gotA=now[n+asph]-at[n+asph],tookR=now[res]-at[res],gotR=now[n+res]-at[n+res],gotC=now[n+cores]-at[n+cores];
        double xa=1-gotA/tookA,xr=1-gotR/tookR,madeC=.825*(tookA-gotA)+.55*(tookR-gotR);
        var sw=sourWater(r);double tau=r.ops().residence(r.unit());
        System.out.printf(Locale.ROOT,"WP7D_BOTTOM620 residence %.2f s; asphaltenes %.6f, resins %.6f lost to cores; cores credited %.6e kg against made %.6e; sour water %.6e kg Cl (%.4f mmol/kg of its water since tick 0), pH %.4f; bottoms hold %.3e kg hydrolysable, %.3e kg acid%n",
                tau,xa,xr,gotC,madeC,sw[0],1e3*sw[0]/.035453/sw[1],r.ops().sourPh(r.unit()),tags(r,Port.BOTTOMS).total(hyd),tags(r,Port.BOTTOMS).total(cl));
        assertEquals(810,tau,1e-6,"the sump's residence time at the rig's bottoms rate");
        assertEquals(.013972,xa,2e-5,"asphaltenes to cores");
        assertEquals(.007012,xr,2e-5,"resins to cores");
        assertEquals(madeC,gotC,1e-9*madeC,"the bottoms' cores as made");
        assertEquals(0,tags(r,Port.BOTTOMS).total(hyd),1e-18,"no hydrolysable chloride in the bottoms");
        assertEquals(0,tags(r,Port.BOTTOMS).total(cl),0,"no acid chloride in the bottoms");
        assertTrue(sw[0]>0,"the sour water holds the acid");
        assertEquals(0,tags(r,Port.BOTTOMS).total(fines),0,"no coke at 620 K");
        // The rig prices every compound of every product alike per mole, so the moles made cost their net count.
        double hcl=r.tally().madeHcl[1]-r.tally().madeHcl[0],net=r.tally().madeMoles,heat=net*rowEnergy(r)-r.tally().ledgerEnergy;
        System.out.printf(Locale.ROOT,"T3_BOTTOM620 moles made %.9e (acid gas %.9e, cracked %.9e), heat booked %.9e J%n",net,hcl,net-hcl,heat);
        assertTrue(net-hcl>0,"the sump cracks: more moles");
        int eth=world.model.components().indexOf("Ethylene");
        assertTrue(gotMoles(r,TOP_PORTS,Port.OFF_GAS,eth)>0,"the cracked gas leaves with the off-gas");
        assertEquals(0,gotMoles(r,TOP_PORTS,Port.BOTTOMS,eth),0,"none of it with the bottoms");
        assertEquals(T3_HEAT620,heat,1e-6*T3_HEAT620,"the ledger's energy: the moles made at their price, less the cracking's heat (moved pin, was 0)");
    }

    /**
     * WP7d: the same at 700 K in a sump of 3 600 s: coke, 60 % fines in the bottoms, 40 % on the trays; the coke carries no
     * heat since T2 (core_coking r3, X4). Since T3 stage 3 the sump cracks, and the heat it takes is the bottoms' one heat.
     */
    @Test void aHotLongSumpCokesAndItsDepositFoulsTheTrays() {
        var r=runTop(topRig(TOP_PORTS,ColumnTagsTest::topProduct,0,false,700,3600),"bottom700",ColumnTagsTest::bottoms);
        var world=r.world();var axis=world.model.tagModel();int n=axis.tagCount();var at=r.tally().marks;var now=bottoms(r);
        int fines=tag(axis,"coke_fines");
        double gotF=now[n+fines]-at[n+fines],coke=gotF/.6;
        var table=world.ledger.column(r.unit());
        double share=r.ops().solidShare(r.unit()),asymptote=com.wormzjl.icheme.science.integrity.ColumnWear.asymptote(share);
        double gas=r.tally().madeMoles*rowEnergy(r),booked=gas-r.tally().ledgerEnergy,perKg=booked/r.tally().destroyedKg;
        System.out.printf(Locale.ROOT,"WP7D_BOTTOM700 residence %.1f s; fines credited %.6e kg, coke %.6e kg, deposit %.6e kg; trays' share at the last cycle %.4e, asymptote 0 -> %.4e, fouling %.6e; heat the ledger booked %.9e J over %.9e kg destroyed: %.9e J/kg%n",
                r.ops().residence(r.unit()),gotF,coke,.4*coke,share,asymptote,table.trayFouling(),booked,r.tally().destroyedKg,perKg);
        System.out.printf(Locale.ROOT,"T3_BOTTOM700 moles made %.9e (hydrogen sulfide %.9e) at %.9e J/mol = %.9e J; the ledger's energy %.9e J%n",
                r.tally().madeMoles,r.tally().madeH2s[1]-r.tally().madeH2s[0],rowEnergy(r),gas,r.tally().ledgerEnergy);
        assertTrue(gotF>0,"coke fines in the bottoms");
        // The window, not the last cycle: the rig's sump passes some cycles whole (residence 0, no solid share then).
        assertTrue(.4*coke>0&&table.trayFouling()>0,"the deposit fouls the trays");
        assertEquals(T3_HEAT700_PER_KG,perKg,1e-6*T3_HEAT700_PER_KG,"the heat taken off the bottoms per kg the cracking took: the cracking's alone, the coke carries none");
    }
    /**
     * T3 stage 3's moved pins: the heat the sump's cracking took over ticks 3000 to 9000 in the 620 K and 700 K rigs, J. The
     * 700 K rig's summed heat (1.033347164e6 J on fit-r1, 1.024019329e6 on form-r2) summed an unsettled draw, so since the tag
     * spread's follow-up 4 it is pinned per kg the ledger booked as destroyed, J/kg. The column's fence of 0 (batch
     * 2026-11-23-column-fence-lag, W2) moved the 700 K pin from 6.374877047e5 (+0.20 %): a transient, the window sums
     * the unsettled draw, which reaches the sump at other ticks now. Batch 2026-12-23-engine-rest-rhythm moved it from
     * 6.387680300e5 (+0.23 %) for the same reason: the ports' islands rest while a cycle leaves their plans within a thousandth.
     * Batch 2026-12-23-test-world-hydroprocessing moved it from 6.402096571e5 (+0.006 %): every unit cycles on one grid now.
     */
    private static final double T3_HEAT620=1.030121493e4,T3_HEAT700_PER_KG=6.402459866e5;

    /**
     * T3 stage 3: a column whose table has no off-gas (the light ends leave with the distillate) keeps the cracking's gas in
     * the bottoms: the sump at 620 K for 810 s cracks, and its ethylene leaves with the bottoms alone.
     */
    @Test void withoutAnOffGasTheCrackedGasStaysInTheBottoms() {
        var ports=new Port[]{Port.SOUR_WATER,Port.DISTILLATE,Port.DRAW,Port.BOTTOMS};
        java.util.function.Function<String,Port> route=id->{var p=topProduct(id);return p==Port.OFF_GAS?Port.DISTILLATE:p;};
        var r=topRig(ports,route,0,false,620,810);var world=r.world();int eth=world.model.components().indexOf("Ethylene");
        world.runTo(3000);
        var got=new double[ports.length];for(int k=0;k<ports.length;k++)got[k]=gotMoles(r,ports,ports[k],eth);
        System.out.println("T3_NO_OFF_GAS ethylene by product "+Arrays.toString(got));
        assertEquals(810,r.ops().residence(r.unit()),1e-6,"the sump runs");
        assertTrue(got[3]>0,"the cracked gas leaves with the bottoms");
        for(int k=0;k<3;k++)assertEquals(0,got[k],0,ports[k]+" holds no cracked gas");
        assertTrue(world.held.isEmpty(),"no island held: "+world.held);
    }
    /** Moles of compound {@code c} product {@code p} of a rig of the products {@code ports} took: its station's account and what left by its port. */
    private static double gotMoles(Rig r,Port[] ports,Port p,int c) {
        int k=Arrays.asList(ports).indexOf(p);var moved=r.tally().movedMoles.get(r.products()[k]);
        return station(r,p).account().moles()[c]+(moved==null?0:moved[c]);
    }
    /** The rig's price per mole of every product (topRig's rows): the wet feed's enthalpy per mole at 400 K, 1 MPa, less 1 kJ/mol. */
    private static double rowEnergy(Rig r) {
        var model=r.world().model;int m=model.componentCount();var mw=model.molecularWeights();var names=model.components();
        var preset=FluidPresetCatalog.resolve(r.world().catalog).stream().filter(p->p.id().equals("icheme:medium_crude")).findFirst().orElseThrow();
        var z=preset.moleFractions().clone();double dry=0;for(int c=0;c<m;c++)dry+=z[c]*mw[c];z[m-1]+=WATER_PER_KG*dry/mw[m-1];
        double sum=0;for(double v:z)sum+=v;for(int c=0;c<m;c++)z[c]/=sum;
        return model.flashTP(400,1000000,z,()->{}).enthalpy()-1000;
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
        assertEquals(0,r.ops().clamped(),"no account's clamp made moles");
        assertTrue(world.held.isEmpty(),"no island held: "+world.held);
        System.out.println("WP7A_DEFAULT_CERT "+certified(r));
    }
    static String certified(Rig r) {
        var world=r.world();var out=new ArrayList<String>();
        for(var x:world.coordinator.snapshots())out.add(x.id()+(world.coordinator.observe(x.id()).certificate().isPresent()?" certified":": "+world.coordinator.certificationRefusal(x.id())));
        return out.toString();
    }

    // ---------------- WP7g: the column is one wall ----------------

    /** The top's readings the spots' rig stands at: a top at 390 K and 260 kPa, the bottom at 280 kPa, 0.05 kg of reflux per mol of feed. */
    static final ColumnUnit.Probes TOP_PROBES=new ColumnUnit.Probes(260000,390,280000,560,250000,330,.05,.08);
    /** The five-product top rig, its bottoms at 600 K (the sulfur oil attacks there), with the network's corrosion standard, the default walls' settings and {@link #TOP_PROBES}. */
    static Rig spotsRig(double ammonia) {
        var r=topRig(TOP_PORTS,ColumnTagsTest::topProduct,ammonia,true,600,0);
        r.ops().wear(()->Integrity.Settings.DEFAULT,FluidWorldAuthority.corrosionStandards(r.world().catalog,r.world().model));
        r.ops().run(r.unit()).probes=TOP_PROBES;
        return r;
    }
    private static final com.wormzjl.icheme.science.integrity.ColumnParts.Kind FEED=com.wormzjl.icheme.science.integrity.ColumnParts.Kind.FEED,BOTTOM=com.wormzjl.icheme.science.integrity.ColumnParts.Kind.BOTTOM,
            DRAW=com.wormzjl.icheme.science.integrity.ColumnParts.Kind.DRAW,TOP=com.wormzjl.icheme.science.integrity.ColumnParts.Kind.TOP,CONDENSER=com.wormzjl.icheme.science.integrity.ColumnParts.Kind.CONDENSER;
    /** The last cycle's rate of {@code kind}'s spot on the column's material, mm/y; NaN where the column has none. */
    private static double spot(Rig r,com.wormzjl.icheme.science.integrity.ColumnParts.Kind kind) {
        var u=r.world().ledger.column(r.unit());
        return r.ops().run(r.unit()).spots.stream().filter(s->s.part().kind()==kind).findFirst().map(s->com.wormzjl.icheme.science.integrity.CorrosionLaw.inside(u.material(),s.digest()).rate()).orElse(Double.NaN);
    }

    /**
     * WP7g: the column is one wall. The last cycle read the feed, the bottom, the draw, the top and the condenser; the wall
     * loses its worst spot's rate over each cycle's time; the conditions name no spot; the wall loss alone round trips the
     * facts; a wall through trips LEAKING; the constructor's repair resets the wall loss.
     */
    @Test void theColumnIsOneWallLostAtItsWorstSpotsRate() {
        var r=spotsRig(0);var world=r.world();var ops=r.ops();long unit=r.unit();
        world.runTo(3000);
        var run=ops.run(unit);
        assertEquals(List.of(FEED,BOTTOM,DRAW,TOP,CONDENSER),run.spots.stream().map(s->s.part().kind()).toList(),"the feed, then the five products' spots");
        var settings=Integrity.Settings.DEFAULT;double seconds=world.coordinator.time().seconds(ColumnOperation.CYCLE_TICKS),year=settings.yearProcessHours()*3600;
        long tick=world.ledger.onlineTick();int cycles=0;
        com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reset();com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED=true;
        try {
            for(int i=0;i<6;i++) {
                var before=world.ledger.column(unit);tick+=ColumnOperation.CYCLE_TICKS;world.runTo(tick);var after=world.ledger.column(unit);
                if(after.totals().taken().total()==before.totals().taken().total())continue;
                cycles++;
                double worst=0;for(var k:List.of(FEED,BOTTOM,DRAW,TOP,CONDENSER))worst=Math.max(worst,spot(r,k));
                assertEquals(worst,run.wallRate,1e-12*worst,"the worst spot's rate (no solids: no erosion)");
                assertEquals(before.wallLoss()+run.wallRate*seconds/year,after.wallLoss(),1e-12*Math.max(after.wallLoss(),1e-12),"the one wall loses the worst rate over the cycle's time");
            }
            // B: one flash of the taken feed per cycle that took feed, none failed.
            assertEquals(cycles,com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.columnFeedFlashes.sum(),"one feed flash per cycle that took feed");
            assertEquals(0,com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.columnFeedFlashFailures.sum());
        } finally {
            com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED=false;com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reset();
        }
        assertTrue(cycles>=3,"cycles that took feed: "+cycles);
        var u=world.ledger.column(unit);
        System.out.printf(Locale.ROOT,"WP7G_RIG %s governs %.4f mm/y on %s (%s, wet %s, pH %.4f); feed %.4e, bottom %.4e, draw %.4e, top %.4f, condenser %.4f mm/y%n",
                run.wallPart.label(),run.wallRate,u.material(),run.wallMechanism,run.wallWet,run.wallPh,spot(r,FEED),spot(r,BOTTOM),spot(r,DRAW),spot(r,TOP),spot(r,CONDENSER));
        assertEquals(com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL,u.material());
        assertTrue(run.wallPart.kind()==TOP||run.wallPart.kind()==CONDENSER,"the acid's top governs: "+run.wallPart);
        assertEquals(com.wormzjl.icheme.science.integrity.Mechanism.ACID_CHLORIDE,run.wallMechanism);
        assertTrue(run.wallWet&&run.wallPh<2,"wet at its pH: "+run.wallPh);
        var view=ops.view(unit,world.ledger.onlineTick()).wear();
        assertEquals(run.wallRate,view.rate(),0);assertEquals(run.wallMechanism,view.mechanism());assertTrue(view.wet());assertEquals(run.wallPh,view.ph(),0);
        // The facts: the wall loss round trips, with no list beside it.
        var bytes=FluidFacts.section(f->new ColumnFacts().write(f,world.ledger.snapshot()));
        var builder=FluidFacts.World.builder();FluidFacts.read(bytes,0,bytes.length,"columns",q->{new ColumnFacts().read(q,builder);return null;});
        var back=builder.build().columns().stream().filter(c->c.id()==unit).findFirst().orElseThrow();
        assertEquals(u.wallLoss(),back.wallLoss(),0);assertEquals(u.material(),back.material());
        // Thin, then through: the conditions name no spot.
        double allowance=u.material().allowance();
        world.ledger.column(world.ledger.column(unit).withWear(u.trayFouling(),.9*allowance));
        tick+=ColumnOperation.CYCLE_TICKS;world.runTo(tick);
        var texts=ops.conditions(unit).stream().map(c->c.text()).toList();
        assertTrue(texts.stream().anyMatch(s->s.startsWith("thin wall: ")||s.startsWith("weeping: ")),texts.toString());
        for(var s:texts)for(var label:List.of("feed","bottom","draw","top","condenser"))assertFalse(s.contains(label),"no spot named: "+s);
        world.ledger.column(world.ledger.column(unit).withWear(u.trayFouling(),allowance));
        tick+=3*ColumnOperation.CYCLE_TICKS;world.runTo(tick);
        assertEquals(com.wormzjl.icheme.science.plant.column.Condition.LEAKING,com.wormzjl.icheme.science.plant.column.Condition.binding(ops.conditions(unit)).condition(),ops.status(unit));
        assertTrue(ops.status(unit).startsWith("UPSET: the wall is through"),ops.status(unit));
        assertEquals(0,ops.view(unit,world.ledger.onlineTick()).wear().wallLeft(),0,"the page shows no wall left");
        // Stopped and repaired: the wall loss alone resets.
        ops.stop(unit,false,edits->world.registry.submit(edits,world.ledger.nextIdentity(),null));
        tick+=20*ColumnOperation.CYCLE_TICKS;world.runTo(tick);
        assertFalse(world.ledger.column(unit).running(),ops.status(unit));
        var fouling=world.ledger.column(unit).trayFouling();
        var answers=new ArrayList<Integrity.Outcome>();ops.queueRepair(unit,answers::add);ops.apply();
        assertEquals(List.of(Integrity.Outcome.REPAIRED),answers);
        var repaired=world.ledger.column(unit);
        assertEquals(0,repaired.wallLoss(),0);assertEquals(fouling,repaired.trayFouling(),0,"the trays as they were");
        var stopped=ops.view(unit,world.ledger.onlineTick()).wear();
        assertEquals(1,stopped.wallLeft(),0);assertEquals(0,stopped.rate(),0);assertNull(stopped.mechanism(),"stopped: no attack shown");
    }

    /** WP7g: ammonium at 2 mol per mol of acid stops the top's acid attack; the feed or the bottom then governs the wall. */
    @Test void ammoniaAtTwicePerAcidHandsTheWallToTheFeedOrTheBottom() {
        var acid=spotsRig(0);acid.world().runTo(3000);
        var base=spotsRig(2);base.world().runTo(3000);
        var b=base.ops().run(base.unit());
        System.out.printf(Locale.ROOT,"WP7G_AMMONIA %s governs %.6f mm/y (%s, wet %s); feed %.6e, bottom %.6f, top %.4e (was %.4f), condenser %.4e (was %.4f) mm/y%n",
                b.wallPart.label(),b.wallRate,b.wallMechanism,b.wallWet,spot(base,FEED),spot(base,BOTTOM),spot(base,TOP),spot(acid,TOP),spot(base,CONDENSER),spot(acid,CONDENSER));
        assertTrue(b.wallPart.kind()==FEED||b.wallPart.kind()==BOTTOM,"the feed or the bottom: "+b.wallPart);
        assertTrue(spot(base,CONDENSER)<1e-3*spot(acid,CONDENSER),"the acid's rate gone: "+spot(base,CONDENSER));
        assertEquals(Math.max(spot(base,FEED),spot(base,BOTTOM)),b.wallRate,0);
        assertEquals(spot(acid,BOTTOM),spot(base,BOTTOM),1e-9*spot(acid,BOTTOM),"the bottom's rate");
    }

    // ---------------- 5. save and load ----------------

    /**
     * A column with tagged accounts and credits inside the fence, saved and loaded between two cycles while its feed line rests:
     * the stations' tags and the credits' read back equal, and the next 20 slices' tag bookings at the ports are the same bits as
     * the world that went on without the load.
     */
    @Test void aSavedColumnsTagsAndCreditsReloadToTheSameBookings(){reloads(5080,0);}

    /**
     * The same, saved while the column's cycle of that very tick waits for its ports: the loaded world runs it too. The feed line is
     * awake then, and one that wakes with a load rests a slice later, so the numbers agree to round-off.
     */
    @Test void aCycleDueAtTheSaveRunsAfterTheLoad(){reloads(5000,1e-12);}

    private void reloads(long at,double bound) {
        var r=rig(true);var world=r.world();var axis=world.model.tagModel();
        world.runTo(at);
        assertEquals(at-Math.floorMod(at,ColumnOperation.CYCLE_TICKS)+(bound>0?0:ColumnOperation.CYCLE_TICKS),r.ops().run(r.unit()).nextCycle,"the next cycle at the save");
        // The islands first, as a save reads them: a resting one books its replay up to now into the column's accounts.
        var islands=world.entries();
        var bytes=FluidCheckpointCodec.encodeTopology(world.ledger.snapshot());
        var saved=FluidCheckpointCodec.decodeTopology(bytes,world.ledger.onlineTick(),k->world.model);
        var before=world.ledger.column(r.unit());var after=saved.columns().get(r.unit());
        for(int i=0;i<before.stations().size();i++){var a=before.stations().get(i);var b=after.stations().get(i);
            assertArrayEquals(a.account().moles(),b.account().moles());assertEquals(a.tags(),b.tags(),a.port()+": its tags by id read back equal");}
        assertNotNull(before.state());assertFalse(before.state().credits().isEmpty(),"credits inside the fence");
        assertCredits(before.state().credits(),after.state().credits());
        assertTrue(before.state().credits().stream().allMatch(c->c.tags()!=null),"every credit holds its tags");
        var again=new EventPathWorld(1,saved,islands);
        var ops=new ColumnOperation(again.ledger,again.registry,again.coordinator,again.model);var tally=new Tally(ops,axis.tagCount());again.coordinator.ports(tally);ops.refresh();again.columns=ops;
        r.tally().mark();tally.mark();
        long end=world.ledger.onlineTick()+2000;
        world.runTo(end);again.runTo(end);
        for(int k=0;k<3;k++) {
            long p=r.products()[k];var first=r.tally().fresh.get(p);var second=tally.fresh.get(p);
            assertNotNull(first,PORTS[k]+" gave after the load");
            for(int t=0;t<axis.tagCount();t++)assertEquals(first[t],second[t],bound*Math.abs(first[t]),PORTS[k]+" "+axis.tags().get(t).id()+": the bookings after the load");
            var a=world.ledger.column(r.unit()).station(PORTS[k],0);var b=again.ledger.column(r.unit()).station(PORTS[k],0);
            if(bound>0){for(int c=0;c<a.account().moles().length;c++)assertEquals(a.account().moles()[c],b.account().moles()[c],bound*a.account().total(),PORTS[k]+": the account after 20 slices");continue;}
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
