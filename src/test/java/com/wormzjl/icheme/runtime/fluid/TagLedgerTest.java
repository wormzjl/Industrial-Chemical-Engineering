package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tags through the runtime, in memory (batch 2026-11-16-solute-reaction-system, WP2b): a stock's tags survive the
 * coordinator's rounds, a certified island's replay (WP2 decisions D-h and D-j), a move between compound lists, a vessel
 * respecified, a junction carried across a replacement, and the world ledger's construction and destruction totals. The
 * balance per tag, within 1e-12 of its largest term, a stock without tags at its defaults (D-k):
 * {@code end - start = entered - left}, the right side summed from the tag bookings of every committed result and every
 * replayed span.
 */
class TagLedgerTest {
    private static final Runnable NOOP=()->{};
    private static final PipeResistance.Geometry LINE=new PipeResistance.Geometry(10,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final FluidThermodynamics REFINERY=FluidTestSupport.model(MaterialCatalog.bundled(),"icheme:refinery");
    /** An island of the refinery package on nitrogen, two crude cuts and the water. */
    private static final FluidThermodynamics MODEL=REFINERY.on(List.of("Nitrogen","crude_pc05","crude_pc11"));
    /** The same package on a longer list. */
    private static final FluidThermodynamics LONG=REFINERY.on(List.of("Nitrogen","crude_pc03","crude_pc05","crude_pc08","crude_pc11"));
    private final TagModel tags=MODEL.tagModel();
    private final int nitrogen=MODEL.components().indexOf("Nitrogen"),pc05=MODEL.components().indexOf("crude_pc05"),pc11=MODEL.components().indexOf("crude_pc11");
    private final double[] mw=MODEL.molecularWeights();
    /** Pipe ids of the line generator, tank A, junction, tank B, void. */
    private static final long FEED=11,DRAW=12;
    private static final long GENERATOR=1,TANK_A=2,JUNCTION=3,TANK_B=4,VOID=5;

    @AfterEach void counters(){SolverDiagnostics.ENABLED=false;SolverDiagnostics.reset();FluidRuntimeDiagnostics.ENABLED=false;FluidRuntimeDiagnostics.reset();}

    // ---------------- fixtures ----------------

    /** {@code volume} m3 of nitrogen with 1 mol % of crude_pc05, a vapour at 400 K, at {@code p}. */
    private FluidThermodynamics.State gas(double p,double volume) {
        var n=new double[mw.length];n[nitrogen]=.99;n[pc05]=.01;
        var unit=MODEL.flashTP(400,p,n,NOOP);
        for(int c=0;c<n.length;c++)n[c]*=volume/unit.volume();
        var state=MODEL.flashTP(400,p,n,NOOP);
        assertFalse(FluidThermodynamics.holdsLiquid(state),"the cut stays a vapour");
        return state;
    }
    private int tag(String id) {
        for(int t=0;t<tags.tagCount();t++)if(tags.tags().get(t).id().equals(id))return t;
        throw new AssertionError(id);
    }
    /** Defaults of {@code moles} with tag {@code id}'s row times {@code factor}. */
    private TagSet scaled(TagModel axis,double[] moles,String id,double factor) {
        var kg=axis.defaults(moles).kg();int t=-1;
        for(int i=0;i<axis.tagCount();i++)if(axis.tags().get(i).id().equals(id))t=i;
        for(int c=0;c<kg[t].length;c++)kg[t][c]*=factor;
        return TagSet.of(kg,moles.length);
    }
    private static PassiveNetwork.Reservoir tagged(PassiveNetwork.Reservoir node,TagSet value) {
        return new PassiveNetwork.Reservoir(node.id(),node.elevation(),node.state(),node.kind(),node.inventory().withTags(value));
    }
    /**
     * A generator of 1.5 bar, tank A (1 m3), a junction, tank B (1 m3) and a 1 atm void in a line, every pipe 10 m of 5 cm.
     * With {@code withTags} the generator states three times the default {@code nitrogen} and tank A twice its default;
     * tank B and the (sized) junction hold none (their defaults).
     */
    private PassiveNetwork line(boolean withTags) {
        var generator=new PassiveNetwork.Reservoir(GENERATOR,0,gas(1.5e5,1),NodeKind.GENERATOR);
        var a=new PassiveNetwork.Reservoir(TANK_A,0,gas(1.3e5,1));
        var junction=new PassiveNetwork.Reservoir(JUNCTION,0,gas(1.2e5,1),NodeKind.JUNCTION);
        var b=new PassiveNetwork.Reservoir(TANK_B,0,gas(1.1e5,1));
        var sink=new PassiveNetwork.Reservoir(VOID,0,gas(101325,1),NodeKind.VOID);
        if(withTags){generator=tagged(generator,scaled(tags,generator.inventory().moles(),"nitrogen",3));a=tagged(a,scaled(tags,a.inventory().moles(),"nitrogen",2));}
        var graph=new PassiveNetwork(List.of(generator,a,junction,b,sink),List.of(new PassiveNetwork.Pipe(FEED,0,1,LINE),new PassiveNetwork.Pipe(DRAW,1,2,LINE),
                new PassiveNetwork.Pipe(13,2,3,LINE),new PassiveNetwork.Pipe(14,3,4,LINE)));
        // The junction sized as an island's is when it is formed: what the coordinator is given holds no unsized buffer.
        return PassiveNetwork.mintJunctions(graph,MODEL);
    }
    private static TagSet of(PassiveNetwork.Reservoir node,TagModel axis) {
        var held=node.inventory().tags();
        return held!=null?held:axis.defaults(node.inventory().moles());
    }
    private static PassiveNetwork.Reservoir node(PassiveNetwork graph,long id) {
        return graph.reservoirs().stream().filter(n->n.id()==id).findFirst().orElseThrow();
    }
    /** Per tag: the stock of the vessels and junctions, a stock without tags at its defaults. */
    private static double[] stock(PassiveNetwork graph,TagModel axis) {
        var total=new double[axis.tagCount()];
        for(var node:graph.reservoirs())if(!node.fixed()){var held=of(node,axis);for(int t=0;t<total.length;t++)total[t]+=held.total(t);}
        return total;
    }

    /** What crossed the boundary of one rig's island: every committed result once, and every replayed span. */
    private final class Ledger {
        final CertifyingRig rig;final double[] entered=new double[tags.tagCount()],left=new double[tags.tagCount()];
        final Set<PassiveIntervalSolver.Result> seen=Collections.newSetFromMap(new IdentityHashMap<>());
        double seconds;int replayedRead;
        Ledger(CertifyingRig rig){this.rig=rig;}
        void book(PassiveIntervalSolver.Result result) {
            if(!seen.add(result))return;seconds+=result.advancedSeconds();
            for(var b:result.tagBoundaries())for(int t=0;t<entered.length;t++)(b.direction()>0?entered:left)[t]+=b.kg().total(t);
        }
        /** Books the island's committed result, if new, and the spans replayed since the last call. */
        void collect() {
            rig.stored(1).lastResult().ifPresent(this::book);
            for(;replayedRead<rig.replayed.size();replayedRead++)book(rig.replayed.get(replayedRead).lastResult().orElseThrow());
        }
        void tick(){rig.tick();collect();}
        void run(long ticks){for(long i=0;i<ticks;i++)tick();}
        /** {@code end - start = entered - left} per tag. */
        void assertBalanced(PassiveNetwork start,PassiveNetwork end,String what) {
            var s=stock(start,tags);var e=stock(end,tags);
            for(int t=0;t<s.length;t++) {
                double largest=Math.max(Math.max(s[t],e[t]),Math.max(entered[t],left[t]));
                assertEquals(e[t]-s[t],entered[t]-left[t],1e-12*largest,what+", "+tags.tags().get(t).id()+": start "+s[t]+", end "+e[t]+", entered "+entered[t]+", left "+left[t]);
            }
        }
    }
    private static long[] counted(Runnable run) {
        SolverDiagnostics.reset();SolverDiagnostics.ENABLED=true;
        try{run.run();return new long[]{SolverDiagnostics.tagPasses.sum()};}
        finally{SolverDiagnostics.ENABLED=false;}
    }
    private static TagSet tagsOf(IslandCoordinator.Snapshot snapshot,long id){return node(snapshot.graph(),id).inventory().tags();}

    // ---------------- 1. the coordinator's rounds ----------------

    @Test void theBalanceClosesOverEveryAcceptedRound() {
        var rig=new CertifyingRig(new CertificatePolicy(false,1e-9,1e-6,17_280,2,0),MODEL,0).recording();var ledger=new Ledger(rig);
        var start=line(true);rig.register(1,start);
        ledger.run(1_000);
        var end=rig.read(1);ledger.collect();
        assertTrue(ledger.seen.size()>=5,"several accepted rounds: "+ledger.seen.size());
        assertEquals(end.clock().committedTick()/20.0,ledger.seconds,1e-9,"every committed round is booked once");
        assertTrue(ledger.entered[tag("nitrogen")]>0&&ledger.left[tag("nitrogen")]>0,"the generator supplied and the void received nitrogen");
        for(var node:end.graph().reservoirs())if(!node.fixed())assertNotNull(node.inventory().tags(),"node "+node.id()+" ends explicit");
        ledger.assertBalanced(start,end.graph(),"over all rounds");
    }

    // ---------------- 2. and 3. a certified island's replay ----------------

    /** A rig on the line, run until certified at a steady flow. */
    private Ledger certified(boolean withTags) {
        var rig=new CertifyingRig(new CertificatePolicy(true,1e-6,1e-3,5,2,0),MODEL,0).recording();var ledger=new Ledger(rig);
        rig.register(1,line(withTags));
        for(int i=0;i<40_000&&rig.stored(1).certificate().isEmpty();i++)ledger.tick();
        assertTrue(rig.stored(1).certificate().isPresent(),"the line did not certify: "+rig.coordinator.certificationRefusal(1));
        return ledger;
    }

    @Test void aCertifiedIslandsTagsDoNotDependOnWhenItIsMaterialised() {
        var direct=certified(true);var steps=certified(true);
        var certificate=direct.rig.stored(1).certificate().orElseThrow().saved().orElseThrow();
        long base=certificate.baseTick(),duration=certificate.interval().endTick()-certificate.interval().startTick(),span=3*duration;
        assertEquals(base,steps.rig.stored(1).certificate().orElseThrow().baseTick(),"the two rigs are one world");
        assertTrue(direct.rig.epoch[0]<base+duration&&base+span<direct.rig.stored(1).certificate().orElseThrow().horizonTick(),"the span lies inside the window");
        var start=line(true);
        // (a) once, at base + 3 intervals.
        int directFrom=direct.rig.replayed.size();
        direct.run(base+span-direct.rig.epoch[0]);
        long[] a=counted(()->direct.rig.read(1));direct.collect();
        // (b) at a third, two thirds and the whole of it.
        int stepsFrom=steps.rig.replayed.size();
        long[] b=counted(()->{for(int k=1;k<=3;k++){steps.run(base+k*duration-steps.rig.epoch[0]);steps.rig.read(1);}});steps.collect();
        System.out.println("TAG_COUNTERS case2a passes="+a[0]+" case2b passes="+b[0]);
        var atA=direct.rig.read(1);var atB=steps.rig.read(1);
        assertEquals(base+span,atA.clock().committedTick());assertEquals(base+span,atB.clock().committedTick());
        for(long id:new long[]{TANK_A,JUNCTION,TANK_B})assertEquals(tagsOf(atA,id),tagsOf(atB,id),"node "+id+": the same bits whenever materialised");
        // The replayed spans' bookings of (b) add up to (a)'s.
        var spansA=direct.rig.replayed.subList(directFrom,direct.rig.replayed.size());var spansB=steps.rig.replayed.subList(stepsFrom,steps.rig.replayed.size());
        assertEquals(1,spansA.size());assertEquals(3,spansB.size());
        var bookedA=new TreeMap<String,Double>();var bookedB=new TreeMap<String,Double>();
        for(var s:spansA)for(var x:s.lastResult().orElseThrow().tagBoundaries())for(int t=0;t<tags.tagCount();t++)bookedA.merge(x.nodeId()+"/"+x.kind()+"/"+x.direction()+"/"+t,x.kg().total(t),Double::sum);
        for(var s:spansB)for(var x:s.lastResult().orElseThrow().tagBoundaries())for(int t=0;t<tags.tagCount();t++)bookedB.merge(x.nodeId()+"/"+x.kind()+"/"+x.direction()+"/"+t,x.kg().total(t),Double::sum);
        bookedA.values().removeIf(v->v==0);bookedB.values().removeIf(v->v==0);
        assertEquals(bookedA.keySet(),bookedB.keySet());
        for(var key:bookedA.keySet())assertEquals(bookedA.get(key),bookedB.get(key),1e-12*bookedA.get(key),key);
        direct.assertBalanced(start,atA.graph(),"(a)");steps.assertBalanced(start,atB.graph(),"(b)");
        // Step 5's numbers on the fed tank: of A = T0 + k kappa M O_in it holds A N / (N + k O_out).
        var recorded=certificate.interval().result();var baseGraph=recorded.graph();
        var feed=recorded.pipeTransfers().stream().filter(p->p.pipeId()==FEED).findFirst().orElseThrow();
        var draw=recorded.pipeTransfers().stream().filter(p->p.pipeId()==DRAW).findFirst().orElseThrow();
        assertEquals(0,feed.reverse().massKg(),"nothing flows back to the generator");assertEquals(0,draw.reverse().massKg(),"nothing flows back from the junction");
        var in=feed.forward().phaseMoles();var out=draw.forward().phaseMoles();
        var supplier=node(baseGraph,GENERATOR).inventory();var supplied=supplier.tags();var supplierMoles=supplier.moles();
        var before=node(baseGraph,TANK_A).inventory().tags();var held=node(atA.graph(),TANK_A).inventory();var n=held.moles();
        int t=tag("nitrogen");double k=span/(double)duration;
        for(int c=0;c<n.length;c++) {
            double oIn=k*(in[0][c]+in[1][c]+in[2][c]),oOut=k*(out[0][c]+out[1][c]+out[2][c]);
            double amount=before.get(t,c)+(supplierMoles[c]>0?supplied.get(t,c)*oIn/supplierMoles[c]:0);
            double expected=n[c]+oOut>0?amount*n[c]/(n[c]+oOut):amount;
            assertEquals(expected,held.tags().get(t,c),1e-12*Math.max(amount,1e-300),"tank A, carrier "+c);
        }
        assertTrue(held.tags().get(t,pc05)>0,"the cut carries nitrogen");
    }

    @Test void aCertifiedIslandWithoutTagsReplaysWithoutATagPass() {
        var ledger=certified(false);var rig=ledger.rig;
        var certificate=rig.stored(1).certificate().orElseThrow().saved().orElseThrow();
        long base=certificate.baseTick(),duration=certificate.interval().endTick()-certificate.interval().startTick();
        int from=rig.replayed.size();
        long[] passes=counted(()->{ledger.run(base+2*duration-rig.epoch[0]);rig.read(1);rig.coordinator.presentation(1);ledger.run(duration/2);rig.coordinator.presentation(1);rig.read(1);});
        assertEquals(0,passes[0],"no tag pass is counted");
        for(var node:rig.read(1).graph().reservoirs())assertNull(node.inventory().tags(),"node "+node.id());
        for(var node:rig.coordinator.presentation(1).graph().reservoirs())assertNull(node.inventory().tags(),"node "+node.id()+" in a preview");
        assertTrue(rig.replayed.size()>from);
        for(var s:rig.replayed.subList(from,rig.replayed.size())){assertTrue(s.lastResult().orElseThrow().tagBoundaries().isEmpty());for(var node:s.graph().reservoirs())assertNull(node.inventory().tags());}
    }

    // ---------------- 4. compound lists ----------------

    @Test void aGraphMovedToALongerListAndBackKeepsEachTagByCompound() {
        var graph=line(true);var result=new PassiveIntervalSolver(MODEL).solve(graph,5,PassiveIntervalSolver.Settings.defaults(),NOOP);
        assertFalse(result.tagBoundaries().isEmpty());
        var moved=IslandSets.graph(result.graph(),MODEL,LONG);
        for(int i=0;i<moved.reservoirs().size();i++) {
            var x=result.graph().reservoirs().get(i).inventory().tags();var y=moved.reservoirs().get(i).inventory().tags();
            if(x==null){assertNull(y);continue;}
            assertEquals(LONG.componentCount(),y.carriers());
            for(int t=0;t<x.tags();t++) {
                for(int c=0;c<MODEL.compounds().size();c++)assertEquals(Double.doubleToLongBits(x.get(t,c)),Double.doubleToLongBits(y.get(t,LONG.compounds().indexOf(MODEL.compounds().get(c)))),"tag "+t+" on "+MODEL.compounds().get(c));
                assertEquals(Double.doubleToLongBits(x.get(t,MODEL.componentCount()-1)),Double.doubleToLongBits(y.get(t,LONG.componentCount()-1)),"tag "+t+" on the water");
                assertEquals(0,y.get(t,LONG.compounds().indexOf("crude_pc08")),"a padded compound holds none");
            }
        }
        var back=IslandSets.graph(moved,LONG,MODEL);
        for(int i=0;i<back.reservoirs().size();i++)assertEquals(result.graph().reservoirs().get(i).inventory().tags(),back.reservoirs().get(i).inventory().tags(),"node "+i+": the same bits");
        // A solved interval's tag bookings move with it.
        var there=IslandSets.result(result,MODEL,LONG);var again=IslandSets.result(there,LONG,MODEL);
        assertEquals(result.tagBoundaries().size(),there.tagBoundaries().size());
        for(int i=0;i<result.tagBoundaries().size();i++)assertEquals(result.tagBoundaries().get(i),again.tagBoundaries().get(i));
        // And presentation: padded to the longer list.
        var presented=new IslandSets.Presented().of(new IslandCoordinator.Snapshot(1,0,result.graph(),new IslandClock.Snapshot(0,0,0,100),Optional.of(result),"READY"),MODEL,LONG);
        assertEquals(moved.reservoirs().get(1).inventory().tags(),presented.graph().reservoirs().get(1).inventory().tags());
        assertEquals(there.tagBoundaries(),presented.lastResult().orElseThrow().tagBoundaries());
        // A tag amount on a compound the target list lacks is refused, never dropped.
        int pc08=LONG.compounds().indexOf("crude_pc08");var tank=moved.reservoirs().get(1);var kg=tank.inventory().tags().kg();kg[0][pc08]=1e-6;
        var nodes=new ArrayList<>(moved.reservoirs());nodes.set(1,tagged(tank,TagSet.of(kg,LONG.componentCount())));
        var lacking=new PassiveNetwork(nodes,moved.pipes(),moved.scheduledTransfers());
        var refused=assertThrows(IllegalStateException.class,()->IslandSets.graph(lacking,LONG,MODEL));
        assertTrue(refused.getMessage().contains("tags hold"),refused.getMessage());
    }

    // ---------------- 5. the world ledger's totals ----------------

    @Test void placedAndRemovedStocksBookTheirTagsByIdANullStockAtItsDefaults() {
        var components=new ArrayList<>(MODEL.compounds());components.add("Water");
        var basis=new WorldTopologyLedger.FluidBasis("test:refinery",components,"test:refinery@r1");int width=components.size();
        var ledger=new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0,1,Map.of(),List.of(),WorldTopologyLedger.MaterialTotal.empty(width),WorldTopologyLedger.MaterialTotal.empty(width),basis));
        ledger.tick();
        var withContents=tagged(new PassiveNetwork.Reservoir(7,0,gas(1.3e5,1)),scaled(tags,new PassiveNetwork.Reservoir(7,0,gas(1.3e5,1)).inventory().moles(),"nitrogen",3));
        var plain=new PassiveNetwork.Reservoir(8,0,gas(1.1e5,2));
        ledger.commit(ledger.queue(List.of(new WorldTopologyLedger.Edit(7,registration(7,0,width)),new WorldTopologyLedger.Edit(8,registration(8,2,width))),Set.of(7L,8L),9));
        ledger.commit(ledger.applyBatch(List.of(ledger.events().getFirst().id()),List.of(withContents),List.of(),mw,tags,9));
        var constructed=ledger.snapshot().constructed().tagMasses();
        int t=tag("nitrogen");String id=tags.tags().get(t).id();
        assertEquals(withContents.inventory().tags().total(t),constructed.get(id),0,"a vessel placed with contents: its tags by id");
        for(int i=0;i<tags.tagCount();i++)if(withContents.inventory().tags().total(i)==0)assertFalse(constructed.containsKey(tags.tags().get(i).id()),"a zero total is not in the map");
        ledger.commit(ledger.queue(List.of(new WorldTopologyLedger.Edit(7,null),new WorldTopologyLedger.Edit(8,null)),Set.of(7L,8L),9));
        ledger.commit(ledger.applyBatch(List.of(ledger.events().getFirst().id()),List.of(),List.of(withContents,plain),mw,tags,9));
        var destroyed=ledger.snapshot().destroyed().tagMasses();
        double expected=withContents.inventory().tags().total(t)+tags.defaults(plain.inventory().moles()).total(t);
        assertTrue(tags.defaults(plain.inventory().moles()).total(t)>0,"the plain vessel's defaults hold nitrogen");
        assertEquals(expected,destroyed.get(id),1e-15*expected,"removed: the stated tags and the plain vessel's defaults");
        // The old overload books none, and refuses a stock that holds tags rather than dropping them.
        assertThrows(IllegalArgumentException.class,()->WorldTopologyLedger.MaterialTotal.empty(width).plus(List.of(withContents),components,mw));
        assertTrue(WorldTopologyLedger.MaterialTotal.empty(width).plus(List.of(plain),components,mw).tagMasses().isEmpty());
        // WP4d-1: a ledger total takes the signed value (an account's debt); a non-finite one is refused.
        assertEquals(-1.0,new WorldTopologyLedger.MaterialTotal(new double[width],0,Map.of(),Map.of("icheme:sulfur",-1.0)).tagMasses().get("icheme:sulfur"));
        assertThrows(IllegalArgumentException.class,()->new WorldTopologyLedger.MaterialTotal(new double[width],0,Map.of(),Map.of("icheme:sulfur",Double.NaN)));
    }
    /** A 1 m3 nitrogen tank's registration on a ledger axis of {@code width} entries (nitrogen first). */
    private static WorldTopologyLedger.Registration registration(long id,int x,int width) {
        var device=PhysicalFluidTopology.Device.builder(id,new PhysicalFluidTopology.Position("minecraft:overworld",x,12,0),Kind.RESERVOIR,EAST,new PipeResistance.Geometry(1,.05,.000045,0),new FlowControl.Passive()).build();
        var composition=new double[width];composition[0]=1;
        return new WorldTopologyLedger.Registration(device,new FluidDeviceSpec(1,298.15,101325,composition),0);
    }

    // ---------------- 5, 6 and 7 through the registry ----------------

    /**
     * Three nitrogen tanks on a tee of pipes in a world, reloaded with tank one holding tags, the tee's junction holding
     * tags and tank three none: what the world's events then do with them.
     */
    private final class Tee {
        final EventPathWorld world;final long first,third,island;final TagSet stated,junction;final TagModel axis;
        Tee() {
            var w=new EventPathWorld();w.runTo(100);
            long a=w.place(0,0,0,Kind.RESERVOIR,NORTH,.05);w.place(1,0,0,Kind.PIPE,NORTH,.05);long b=w.place(2,0,0,Kind.RESERVOIR,NORTH,.05);
            w.place(1,0,1,Kind.PIPE,NORTH,.05);long c=w.place(1,0,2,Kind.RESERVOIR,NORTH,.05);w.runTo(300);
            first=a;third=c;
            long owner=w.registry.owner(a);var islandModel=w.coordinator.model(owner);axis=islandModel.tagModel();
            var entries=new ArrayList<FluidCheckpointCodec.IslandEntry>();TagSet one=null,two=null;
            for(var entry:w.entries()) {
                var s=entry.snapshot();if(s.id()!=owner){entries.add(entry);continue;}
                var nodes=new ArrayList<PassiveNetwork.Reservoir>();
                for(var node:s.graph().reservoirs()) {
                    if(node.id()==a){one=content(node.inventory().moles(),1);nodes.add(tagged(node,one));}
                    else if(node.junction()&&two==null){two=content(node.inventory().moles(),2);nodes.add(tagged(node,two));}
                    else nodes.add(node);
                }
                var graph=new PassiveNetwork(nodes,s.graph().pipes(),s.graph().scheduledTransfers());
                entries.add(new FluidCheckpointCodec.IslandEntry(entry.dimension(),entry.packageId(),entry.compounds(),entry.wet(),
                        new IslandCoordinator.Snapshot(s.id(),s.revision(),graph,s.clock(),s.lastResult(),s.status(),s.fences(),s.certificate(),s.payloadGeneration())));
            }
            assertNotNull(two,"the tee compiles a junction");
            stated=one;junction=two;
            world=new EventPathWorld(1,w.ledger.snapshot(),entries);
            island=world.registry.owner(a);
            assertEquals(stated,tagsOf(world.coordinator.observe(island),a),"the reload keeps the stated tags");
        }
        /**
         * Ticks until {@code applied} holds, and returns the island's graph as it stood at the end of the tick before: what
         * the event's apply read (an event applies at the start of a tick, once its island is aligned, ahead of the solves).
         */
        PassiveNetwork runUntil(java.util.function.BooleanSupplier applied) {
            PassiveNetwork held=null;
            for(int i=0;i<200&&!applied.getAsBoolean();i++){held=world.coordinator.snapshot(island).graph();world.tick();}
            assertTrue(applied.getAsBoolean(),"the event applied");
            return held;
        }
        /** {@code (t + 1) * factor * 1e-4} kg per kg of each carrier held. */
        TagSet content(double[] moles,double factor) {
            var weights=axis.molarMass();var kg=new double[axis.tagCount()][moles.length];
            for(int t=0;t<kg.length;t++)for(int c=0;c<moles.length;c++)kg[t][c]=(t+1)*factor*1e-4*moles[c]*weights[c];
            return TagSet.of(kg,moles.length);
        }
    }

    @Test void aVesselRespecifiedKeepsItsTagsAndACarriedJunctionItsContentPerKg() {
        var tee=new Tee();var w=tee.world;
        long junctionId=w.coordinator.observe(tee.island).graph().reservoirs().stream().filter(n->n.junction()&&tee.junction.equals(n.inventory().tags())).findFirst().orElseThrow().id();
        // The island as the event leaves it, before any solve moves a tag.
        PassiveNetwork[] replaced=new PassiveNetwork[1];
        w.beforeSolves=()->{if(replaced[0]==null&&w.registry.owner(tee.first)!=tee.island)replaced[0]=w.coordinator.observe(w.registry.owner(tee.first)).graph();};
        var old=w.ledger.active().get(tee.first);var spec=old.spec();
        var larger=new FluidDeviceSpec(2*spec.volume(),spec.temperature(),spec.pressure(),spec.composition());
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(tee.first,new WorldTopologyLedger.Registration(old.device(),larger,old.revision()+1))),w.ledger.nextIdentity(),null);
        var read=tee.runUntil(()->replaced[0]!=null);
        var held=node(read,tee.first).inventory().tags();
        assertNotNull(held);
        var vessel=node(replaced[0],tee.first);
        assertEquals(2*spec.volume(),vessel.inventory().volume(),0,"respecified");
        assertEquals(held,vessel.inventory().tags(),"6: a vessel respecified keeps its tags bit for bit");
        var oldJunction=node(read,junctionId);
        // 7: the replacement is one structure with the original: its junction is carried, its contents per kg kept.
        var carried=node(replaced[0],oldJunction.id());
        var was=oldJunction.inventory().tags();assertNotNull(was);
        assertEquals(was.rescaled(oldJunction.inventory().moles(),carried.inventory().moles()),carried.inventory().tags(),"7: the carried junction's tags, rescaled");
        var before=oldJunction.inventory().moles();var after=carried.inventory().moles();
        for(int c=0;c<before.length;c++)if(before[c]>0)for(int t=0;t<tee.axis.tagCount();t++)
            assertEquals(was.get(t,c)/before[c],carried.inventory().tags().get(t,c)/after[c],1e-15*was.get(t,c)/before[c],"content per mol of carrier "+c);
    }

    @Test void aVesselRemovedByATopologyEventBooksItsTagsAsDestroyed() {
        var tee=new Tee();var w=tee.world;
        assertNull(node(w.coordinator.snapshot(tee.island).graph(),tee.third).inventory().tags(),"tank three holds no tags when reloaded");
        assertTrue(w.ledger.snapshot().destroyed().tagMasses().isEmpty());
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(tee.first,null),new WorldTopologyLedger.Edit(tee.third,null)),w.ledger.nextIdentity(),null);
        var read=tee.runUntil(()->!w.ledger.active().containsKey(tee.first));
        var one=of(node(read,tee.first),tee.axis);var three=of(node(read,tee.third),tee.axis);
        var destroyed=w.ledger.snapshot().destroyed().tagMasses();var world=w.model.tagModel();
        for(int t=0;t<world.tagCount();t++) {
            String id=world.tags().get(t).id();double expected=one.total(t)+three.total(t);
            assertEquals(expected,destroyed.getOrDefault(id,0.0),1e-15*expected,id+": what the two vessels held when removed");
            assertEquals(tee.axis.tags().get(t).id(),id,"the island's tag axis is the world's");
        }
    }


    // ---------------- 8. a generator's stated contents across a save (WP2c) ----------------

    /**
     * A generator whose spec states contents (2 g of the nitrogen tag per kg of crude_pc05, 1 g of the sulfur tag per kg of
     * each cut) fills tank A through the coordinator's rounds; the island is saved and loaded through the codec halfway
     * (state format 54, the island's facts by tag id) and runs on. The balance of case 1 closes over both halves: the
     * reload neither makes nor loses a tag.
     */
    @Test void aGeneratorsStatedContentsBalanceAcrossASaveAndALoad() {
        var policy=new CertificatePolicy(false,1e-9,1e-6,17_280,2,0);
        var composition=new double[MODEL.componentCount()];composition[nitrogen]=.99;composition[pc05]=.01;
        var spec=new FluidDeviceSpec(1,400,1.5e5,composition).withContents(Map.of("nitrogen",Map.of("crude_pc05",2e-3),"sulfur",Map.of("crude_pc05",1e-3,"crude_pc11",1e-3)));
        var device=PhysicalFluidTopology.Device.builder(GENERATOR,new PhysicalFluidTopology.Position("minecraft:overworld",0,0,0),Kind.GENERATOR,EAST,LINE,new FlowControl.Passive()).build();
        var generator=spec.initialize(device,MODEL,NOOP);
        var stated=generator.inventory().tags();
        assertNotNull(stated,"the generator states its contents");
        double[] moles=generator.inventory().moles();
        assertEquals(2e-3*moles[pc05]*mw[pc05],stated.get(tag("nitrogen"),pc05),1e-18,"the nitrogen tag on the cut, as stated");
        assertEquals(0,stated.get(tag("nitrogen"),nitrogen),"a compound the stated tag does not name holds none");
        assertEquals(tags.defaults(moles).get(tag("salt"),pc05),stated.get(tag("salt"),pc05),"a tag the spec does not name keeps its default profile");
        var line=line(false);var nodes=new ArrayList<>(line.reservoirs());
        nodes.set(0,new PassiveNetwork.Reservoir(GENERATOR,0,generator.state(),NodeKind.GENERATOR,generator.inventory()));
        var start=new PassiveNetwork(nodes,line.pipes(),line.scheduledTransfers());
        var first=new CertifyingRig(policy,MODEL,0).recording();var before=new Ledger(first);
        first.register(1,start);before.run(500);before.collect();
        var saved=first.read(1);
        assertNotNull(node(saved.graph(),TANK_A).inventory().tags(),"tank A was filled with tags");
        var entry=new FluidCheckpointCodec.IslandEntry("minecraft:overworld","icheme:refinery",MODEL.compounds(),true,saved);
        var image=FluidCheckpointCodec.encode(new FluidCheckpointCodec.Checkpoint(List.of(entry)),key->key.on(REFINERY));
        var loaded=FluidCheckpointCodec.decode(image,key->key.on(REFINERY)).islands().getFirst().snapshot();
        for(var n:saved.graph().reservoirs())assertEquals(n.inventory().tags(),node(loaded.graph(),n.id()).inventory().tags(),"node "+n.id()+" reloads its tags");
        var second=new CertifyingRig(policy,MODEL,first.epoch[0]).recording();var after=new Ledger(second);
        second.coordinator.register(loaded,MODEL);
        // The loaded island's last result is the one the first half booked.
        second.stored(1).lastResult().ifPresent(after.seen::add);
        after.run(500);
        var end=second.read(1);after.collect();
        assertTrue(after.seen.size()>=3,"the second half solved: "+after.seen.size());
        var s=stock(start,tags);var e=stock(end.graph(),tags);
        for(int t=0;t<s.length;t++) {
            double entered=before.entered[t]+after.entered[t],left=before.left[t]+after.left[t];
            double largest=Math.max(Math.max(s[t],e[t]),Math.max(entered,left));
            assertEquals(e[t]-s[t],entered-left,1e-12*largest,tags.tags().get(t).id()+": start "+s[t]+", end "+e[t]+", entered "+entered+", left "+left);
        }
        assertTrue(before.entered[tag("sulfur")]>0&&after.entered[tag("sulfur")]>0,"the generator supplied its stated sulfur in both halves");
    }

    // ---------------- 9. the speciation exchange (WP4b-2) ----------------

    /** The refinery package on nitrogen, the light cut and hydrogen chloride. */
    private static final FluidThermodynamics ACID=REFINERY.on(List.of("Nitrogen","crude_pc05","HydrogenChloride"));
    private final int acid=ACID.components().indexOf("HydrogenChloride"),acidWater=ACID.componentCount()-1;
    private int acidTag(String id){var axis=ACID.tagModel();for(int t=0;t<axis.tagCount();t++)if(axis.tags().get(t).id().equals(id))return t;throw new AssertionError(id);}
    /** 1 m3 at {@code t} and 2 bar: {@code free} m3 of water, 0.2 m3 of the light cut, the rest nitrogen, {@code hcl} mol of hydrogen chloride per mol of water. */
    private static FluidThermodynamics.State acidDrum(double t,double free,double hcl) {
        var w=ACID.molecularWeights();var names=ACID.components();var n=new double[w.length];int h2o=w.length-1;
        n[h2o]=free*990/w[h2o];n[names.indexOf("crude_pc05")]=.2*700/w[names.indexOf("crude_pc05")];
        n[names.indexOf("Nitrogen")]=2e5*Math.max(.05,.8-free)/(FluidThermodynamics.R*t);
        if(hcl>0)n[names.indexOf("HydrogenChloride")]=hcl*n[h2o];
        var once=ACID.flashTP(t,2e5,n,NOOP);for(int c=0;c<n.length;c++)n[c]/=once.volume();
        return ACID.flashTP(t,2e5,n,NOOP);
    }
    /** Chlorine over the vessels and junctions, mol: the compound and its ion tag on every carrier. */
    private double chlorine(PassiveNetwork graph) {
        double m=ACID.tagModel().tags().get(acidTag("acid_chloride")).molarMass(),sum=0;
        for(var node:graph.reservoirs())if(!node.fixed()){sum+=node.inventory().moles()[acid];sum+=of(node,ACID.tagModel()).total(acidTag("acid_chloride"))/m;}
        return sum;
    }
    /** Per record: the fluid's SOLUTE moles of the compound and the ion tag's SOLUTE kg over its molar mass, in that order. */
    private double[] exchanged(PassiveIntervalSolver.Result result) {
        double m=ACID.tagModel().tags().get(acidTag("acid_chloride")).molarMass(),fluid=0,tag=0;
        for(var b:result.boundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.SOLUTE)fluid+=b.moles()[acid];
        for(var b:result.tagBoundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.SOLUTE)tag+=b.direction()*b.kg().total(acidTag("acid_chloride"))/m;
        return new double[]{fluid,tag};
    }
    /** Per tag {@code end - start = entered - left} over one result. */
    private void balanced(PassiveNetwork start,PassiveIntervalSolver.Result result,String what) {
        var axis=ACID.tagModel();var s=stock(start,axis);var e=stock(result.graph(),axis);var in=new double[s.length];var out=new double[s.length];
        for(var b:result.tagBoundaries())for(int t=0;t<s.length;t++)(b.direction()>0?in:out)[t]+=b.kg().total(t);
        for(int t=0;t<s.length;t++){double largest=Math.max(Math.max(s[t],e[t]),Math.max(in[t],out[t]));assertEquals(e[t]-s[t],in[t]-out[t],1e-12*largest,what+", "+axis.tags().get(t).id());}
    }
    private static PassiveNetwork.Reservoir withAcid(PassiveNetwork.Reservoir node,int tag,int[] carriers,double kg) {
        var axis=ACID.tagModel();var held=axis.defaults(node.inventory().moles()).kg();for(int c:carriers)held[tag][c]=kg;
        return tagged(node,TagSet.of(held,axis.carrierCount()));
    }

    @Test void aClosedDrumsExchangeIsBookedMoleForMoleOnTheIonTag() {
        var start=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,acidDrum(313.15,.3,1e-4))),List.of());
        var result=new PassiveIntervalSolver(ACID).solve(start,5,PassiveIntervalSolver.Settings.defaults(),NOOP);
        var x=exchanged(result);
        System.out.printf(java.util.Locale.ROOT,"WP4B2_LEDGER wet drum: fluid %.9e mol, tag %.9e mol, chlorine %.12e -> %.12e%n",x[0],x[1],chlorine(start),chlorine(result.graph()));
        assertTrue(x[0]<0,"the compound was ionised");
        assertEquals(0,x[0]+x[1],1e-12*Math.abs(x[0]),"per record: the fluid's moles and the tag's");
        assertEquals(chlorine(start),chlorine(result.graph()),1e-12*chlorine(start),"chlorine closes");
        balanced(start,result,"wet drum");
    }

    @Test void aDryVesselsIonsReturnWithTheirChlorine() {
        var node=withAcid(new PassiveNetwork.Reservoir(1,0,acidDrum(450,0,0)),acidTag("acid_chloride"),new int[]{ACID.components().indexOf("crude_pc05"),acidWater},1e-3*.035453);
        var start=new PassiveNetwork(List.of(node),List.of());
        var result=new PassiveIntervalSolver(ACID).solve(start,5,PassiveIntervalSolver.Settings.defaults(),NOOP);
        var x=exchanged(result);
        assertEquals(2e-3,x[0],1e-15,"both carriers' ions back");
        assertEquals(0,x[0]+x[1],1e-12*x[0]);
        assertEquals(0,result.graph().reservoirs().getFirst().inventory().tags().total(acidTag("acid_chloride")),"no ion left");
        assertEquals(chlorine(start),chlorine(result.graph()),1e-12*chlorine(start),"chlorine closes");
        balanced(start,result,"dry vessel");
    }

    @Test void aFedDrumClosesChlorineAcrossTheIsland() {
        // A generator of nitrogen with 0.1 mol % of hydrogen chloride at 2.2 bar, the wet drum, a 2 bar void.
        var w=ACID.molecularWeights();var feed=new double[w.length];feed[ACID.components().indexOf("Nitrogen")]=.999;feed[acid]=.001;
        var unit=ACID.flashTP(313.15,2.2e5,feed,NOOP);for(int c=0;c<feed.length;c++)feed[c]/=unit.volume();
        var generator=new PassiveNetwork.Reservoir(GENERATOR,0,ACID.flashTP(313.15,2.2e5,feed,NOOP),NodeKind.GENERATOR);
        // The drum at its default contents, stated, so the tag pass runs from the first interval.
        var plain=new PassiveNetwork.Reservoir(TANK_A,0,acidDrum(313.15,.3,0));var drum=tagged(plain,ACID.tagModel().defaults(plain.inventory().moles()));
        var gas=new double[w.length];gas[ACID.components().indexOf("Nitrogen")]=1;var vent=ACID.flashTP(313.15,2e5,gas,NOOP);
        var sink=new PassiveNetwork.Reservoir(VOID,0,vent,NodeKind.VOID);
        var start=new PassiveNetwork(List.of(generator,drum,sink),List.of(new PassiveNetwork.Pipe(FEED,0,1,LINE),new PassiveNetwork.Pipe(DRAW,1,2,LINE)));
        var solver=new PassiveIntervalSolver(ACID);var graph=start;
        for(int k=0;k<3;k++) {
            var result=solver.solve(graph,5,PassiveIntervalSolver.Settings.defaults(),NOOP);
            double before=chlorine(graph),after=chlorine(result.graph()),in=0,scale=Math.max(after,before);
            for(var b:result.boundaries())if(b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.SOLUTE){in+=b.moles()[acid];scale=Math.max(scale,Math.abs(b.moles()[acid]));}
            for(var b:result.tagBoundaries())if(b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.SOLUTE)in+=b.direction()*b.kg().total(acidTag("acid_chloride"))/.035453;
            var x=exchanged(result);
            System.out.printf(java.util.Locale.ROOT,"WP4B2_LEDGER fed drum interval %d: chlorine %.9e -> %.9e, crossed %.9e, exchanged fluid %.9e tag %.9e%n",k,before,after,in,x[0],x[1]);
            if(k>0)assertTrue(x[0]<0,"interval "+k+": what arrived is split at the next start");
            assertEquals(0,x[0]+x[1],1e-12*Math.max(Math.abs(x[0]),1e-300),"interval "+k+": per record");
            assertEquals(after-before,in,1e-12*scale,"interval "+k+": chlorine closes across the island");
            balanced(graph,result,"interval "+k);
            graph=result.graph();
        }
    }

    /**
     * The fed drum: a generator at 2.2 bar of nitrogen with 0.1 mol % of hydrogen chloride and the water the drum's gas holds
     * at 2.1 bar, a drum of 0.3 m3 of water under nitrogen (no oil, which the gas would strip), a 2 bar void; all at 313.15 K.
     */
    private PassiveNetwork fedDrum() {
        var w=ACID.molecularWeights();int n2=ACID.components().indexOf("Nitrogen");
        var held=new double[w.length];held[acidWater]=.3*990/w[acidWater];held[n2]=2.1e5*.7/(FluidThermodynamics.R*313.15);
        var once=ACID.flashTP(313.15,2.1e5,held,NOOP);for(int c=0;c<held.length;c++)held[c]/=once.volume();
        var water=ACID.flashTP(313.15,2.1e5,held,NOOP);var vapour=water.vaporAmounts();double sum=0;for(double v:vapour)sum+=v;
        var feed=new double[w.length];feed[acidWater]=vapour[acidWater]/sum;feed[acid]=.001;feed[n2]=1-feed[acidWater]-feed[acid];
        var unit=ACID.flashTP(313.15,2.2e5,feed,NOOP);for(int c=0;c<feed.length;c++)feed[c]/=unit.volume();
        var generator=new PassiveNetwork.Reservoir(GENERATOR,0,ACID.flashTP(313.15,2.2e5,feed,NOOP),NodeKind.GENERATOR);
        var plain=new PassiveNetwork.Reservoir(TANK_A,0,water);var drum=tagged(plain,ACID.tagModel().defaults(plain.inventory().moles()));
        var gas=new double[w.length];gas[ACID.components().indexOf("Nitrogen")]=1;
        var sink=new PassiveNetwork.Reservoir(VOID,0,ACID.flashTP(313.15,2e5,gas,NOOP),NodeKind.VOID);
        // The drum's gas leaves from its top (its vapour nozzle), so the drum keeps its water and oil.
        var top=new PassiveNetwork.Pipe(DRAW,1,2,List.of(LINE),new FlowControl.Passive(),0,null,PassiveNetwork.PhasePort.VAPOR,PassiveNetwork.PhasePort.BULK);
        return new PassiveNetwork(List.of(generator,drum,sink),List.of(new PassiveNetwork.Pipe(FEED,0,1,LINE),top));
    }

    @Test void aCertifiedFedDrumKeepsItsCertificateAndItsSpanScalesTheExchange() {
        var rig=new CertifyingRig(new CertificatePolicy(true,1e-6,1e-3,5,2,0),ACID,0).recording();
        rig.register(1,fedDrum());
        long at=rig.certifiedAt(1,40_000);
        assertTrue(at>0,"the fed drum did not certify: "+rig.coordinator.certificationRefusal(1));
        var certificate=rig.stored(1).certificate().orElseThrow();var saved=certificate.saved().orElseThrow();
        var recorded=saved.interval().result();
        double perInterval=0;for(var b:recorded.boundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.SOLUTE)perInterval+=b.moles()[acid];
        assertTrue(perInterval<0,"the certified interval ionises what arrived: "+perInterval);
        long base=certificate.baseTick(),duration=saved.interval().endTick()-saved.interval().startTick();
        int from=rig.replayed.size();
        // Three intervals' length, read at each: the certificate stands, each span's exchange is the interval's times its length.
        for(int k=1;k<=3;k++){rig.run(base+k*duration-rig.epoch[0]);rig.read(1);}
        assertEquals(base,rig.stored(1).certificate().orElseThrow().baseTick(),"the same certificate across three intervals");
        var spans=rig.replayed.subList(from,rig.replayed.size());
        assertFalse(spans.isEmpty(),"the reads replayed");
        double total=0;long ticks=0;
        for(var s:spans) {
            var r=s.lastResult().orElseThrow();double moles=0;
            for(var b:r.boundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.SOLUTE)moles+=b.moles()[acid];
            double seconds=r.advancedSeconds(),expected=perInterval*seconds/recorded.advancedSeconds();
            assertEquals(expected,moles,1e-12*Math.abs(expected),"a span of "+seconds+" s");
            var x=exchanged(r);assertEquals(0,x[0]+x[1],1e-12*Math.abs(x[0]),"the span's tag bookings mole for mole");
            total+=moles;ticks+=Math.round(seconds*20);
        }
        System.out.printf(java.util.Locale.ROOT,"WP4B2_CERTIFIED certified at tick %d, interval %d ticks, %.6e mol ionised per interval, %d spans over %d ticks, %.6e mol%n",at,duration,perInterval,spans.size(),ticks,total);
    }

    // ---------------- 10. coke fines become a solid (WP4c) ----------------

    /** A closed vessel of 0.6 m3 of the heavy cut under nitrogen at 673.15 K and 10 bar, with {@code share} of the cut's mass as coke fines. */
    private PassiveNetwork.Reservoir residue(double share) {
        var n=new double[mw.length];n[pc11]=.6*900/mw[pc11];n[nitrogen]=10e5*.4/(FluidThermodynamics.R*673.15);
        var once=MODEL.flashTP(673.15,10e5,n,NOOP);for(int c=0;c<n.length;c++)n[c]/=once.volume();
        var plain=new PassiveNetwork.Reservoir(TANK_A,0,MODEL.flashTP(673.15,10e5,n,NOOP));
        var kg=tags.defaults(plain.inventory().moles()).kg();kg[tag("coke_fines")][pc11]=share*plain.inventory().moles()[pc11]*mw[pc11];
        return tagged(plain,TagSet.of(kg,mw.length));
    }
    /**
     * Carbon of the heavy cut's line, kg, over the vessels and junctions: the cut's moles times its molar mass (the fines tag
     * counts a share of that mass, kg of tag per kg of carrier) and the solids.
     */
    private double carbon(PassiveNetwork graph) {
        double sum=0;
        for(var node:graph.reservoirs())if(!node.fixed())sum+=node.inventory().moles()[pc11]*mw[pc11]+node.inventory().solids().massKg();
        return sum;
    }

    @Test void aClosedResiduesCarbonIsExactAcrossOneExchange() {
        var start=new PassiveNetwork(List.of(residue(.02)),List.of());
        var result=new PassiveIntervalSolver(MODEL).solve(start,5,PassiveIntervalSolver.Settings.defaults(),NOOP);
        var end=result.graph().reservoirs().getFirst();
        double fluid=0,tag=0,solid=0;
        for(var b:result.boundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.SOLUTE){fluid+=b.moles()[pc11]*mw[pc11];solid+=b.solidDirection()*b.solids().massKg();}
        for(var b:result.tagBoundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.SOLUTE)tag+=b.direction()*b.kg().total(tag("coke_fines"));
        System.out.printf(java.util.Locale.ROOT,"WP4C_LEDGER closed residue: cut %.12e kg, tag %.12e kg, solid %.12e kg; carbon %.15e -> %.15e%n",fluid,tag,solid,carbon(start),carbon(result.graph()));
        assertTrue(solid>0,"the fines became a solid");
        assertEquals(solid,-tag,1e-12*solid,"the tag gives what the solid gains");
        assertEquals(solid,-fluid,1e-12*solid,"the cut gives what the solid gains");
        assertEquals(solid,end.inventory().solids().massKg(),1e-12*solid);
        assertEquals(0,end.inventory().tags().total(tag("coke_fines")));
        assertEquals(carbon(start),carbon(result.graph()),1e-12*carbon(start),"carbon closes");
        ledgerBalanced(start,result);
    }
    private void ledgerBalanced(PassiveNetwork start,PassiveIntervalSolver.Result result) {
        var s=stock(start,tags);var e=stock(result.graph(),tags);var in=new double[s.length];var out=new double[s.length];
        for(var b:result.tagBoundaries())for(int t=0;t<s.length;t++)(b.direction()>0?in:out)[t]+=b.kg().total(t);
        for(int t=0;t<s.length;t++){double largest=Math.max(Math.max(s[t],e[t]),Math.max(in[t],out[t]));assertEquals(e[t]-s[t],in[t]-out[t],1e-12*largest,tags.tags().get(t).id());}
    }

    /** 1 m3 of the light cut alone at 350 K and {@code p}, liquid-full. */
    private FluidThermodynamics.State oil(double p) {
        var n=new double[mw.length];n[pc05]=1;
        var once=MODEL.flashTP(350,p,n,NOOP);n[pc05]/=once.volume();
        return MODEL.flashTP(350,p,n,NOOP);
    }
    /**
     * A liquid line: a generator of the light cut at 3 bar whose cut carries {@code share} of its mass as coke fines (a
     * dissolved tag rides on the liquid), tank A full of the cut at 2 bar, a 1 bar void of the cut; the fines that arrive in
     * tank A pass its flag and become the solid at each start.
     */
    private PassiveNetwork finesLine(double share) {
        var g=new PassiveNetwork.Reservoir(GENERATOR,0,oil(3e5),NodeKind.GENERATOR);
        var kg=tags.defaults(g.inventory().moles()).kg();kg[tag("coke_fines")][pc05]=share*g.inventory().moles()[pc05]*mw[pc05];
        return new PassiveNetwork(List.of(tagged(g,TagSet.of(kg,mw.length)),new PassiveNetwork.Reservoir(TANK_A,0,oil(2e5)),new PassiveNetwork.Reservoir(VOID,0,oil(1e5),NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(FEED,0,1,LINE),new PassiveNetwork.Pipe(DRAW,1,2,LINE)));
    }

    @Test void theWorldsTotalsCloseWithACokingVesselAndItsCertificateIsReported() {
        var rig=new CertifyingRig(new CertificatePolicy(true,1e-6,1e-3,5,2,0),MODEL,0).recording();var ledger=new Ledger(rig);
        var start=finesLine(1e-3);rig.register(1,start);
        long at=-1;
        for(int i=0;i<40_000&&at<0;i++){ledger.tick();if(rig.stored(1).certificate().isPresent())at=rig.epoch[0];}
        // Past the certificate: three of its intervals replayed by reads.
        if(at>0){var saved=rig.stored(1).certificate().orElseThrow().saved().orElseThrow();long d=saved.interval().endTick()-saved.interval().startTick();
            for(int k=1;k<=3;k++){ledger.run(d);rig.read(1);ledger.collect();}}
        var end=rig.read(1);ledger.collect();
        double made=0,solids=0;
        for(var r:ledger.seen)for(var b:r.boundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.SOLUTE)made+=b.solidDirection()*b.solids().massKg();
        for(var node:end.graph().reservoirs())if(!node.fixed())solids+=node.inventory().solids().massKg();
        String refusal=String.valueOf(rig.coordinator.certificationRefusal(1));
        System.out.printf(java.util.Locale.ROOT,"WP4C_WORLD fed coking vessel: certified at tick %d (%s); %d results, %.6e kg of coke made, %.6e kg held; fines left %.6e kg%n",
                at,at>0?"certificate kept: "+rig.stored(1).certificate().isPresent():"refusal "+refusal,ledger.seen.size(),made,solids,ledger.left[tag("coke_fines")]);
        assertTrue(made>0,"the vessel made coke");
        ledger.assertBalanced(start,end.graph(),"with a coking vessel");
    }

    // ---------------- 11. accounts with a sign (WP4d-1) ----------------

    /** The refinery package on nitrogen, the light cut, hydrogen chloride and ammonia. */
    private static final FluidThermodynamics BOTH=REFINERY.on(List.of("Nitrogen","crude_pc05","HydrogenChloride","Ammonia"));
    private int bothTag(String id){var axis=BOTH.tagModel();for(int t=0;t<axis.tagCount();t++)if(axis.tags().get(t).id().equals(id))return t;throw new AssertionError(id);}
    /** Over the vessels and junctions, mol: {@code compound}'s moles and {@code tag}'s signed kg over its molar mass. */
    private double element(PassiveNetwork graph,String compound,String tag) {
        var axis=BOTH.tagModel();int k=BOTH.components().indexOf(compound),t=bothTag(tag);double m=axis.tags().get(t).molarMass(),sum=0;
        for(var node:graph.reservoirs())if(!node.fixed()){
            sum+=node.inventory().moles()[k]+of(node,axis).total(t)/m;
            // WP4d-4: a vessel's solid salt holds one of each gas per mole.
            for(var p:node.inventory().solids().populations())if(p.material().id().equals("icheme:ammonium_chloride"))sum+=p.massKg()/.05349;
        }
        return sum;
    }

    @Test void chlorineAndNitrogenCloseOverADryDrumsSolidSalt() {
        // WP4d-4: a generator of nitrogen with 50 ppm of acid and 100 ppm of ammonia at 2.2 bar into a dry drum of nitrogen at
        // 2.1 bar, a 2 bar void; all at 373.15 K. The drum's gases join their solid at each start.
        var w=BOTH.molecularWeights();var names=BOTH.components();int n2=names.indexOf("Nitrogen"),hcl=names.indexOf("HydrogenChloride"),nh3=names.indexOf("Ammonia");
        var feed=new double[w.length];feed[n2]=1-150e-6;feed[hcl]=50e-6;feed[nh3]=100e-6;
        var unit=BOTH.flashTP(373.15,2.2e5,feed,NOOP);for(int c=0;c<feed.length;c++)feed[c]/=unit.volume();
        var generator=new PassiveNetwork.Reservoir(GENERATOR,0,BOTH.flashTP(373.15,2.2e5,feed,NOOP),NodeKind.GENERATOR);
        var held=new double[w.length];held[n2]=2.1e5/(FluidThermodynamics.R*373.15);
        var drum=new PassiveNetwork.Reservoir(TANK_A,0,BOTH.flashTP(373.15,2.1e5,held,NOOP));
        var gas=new double[w.length];gas[n2]=1;
        var sink=new PassiveNetwork.Reservoir(VOID,0,BOTH.flashTP(373.15,2e5,gas,NOOP),NodeKind.VOID);
        PassiveNetwork graph=new PassiveNetwork(List.of(generator,drum,sink),List.of(new PassiveNetwork.Pipe(FEED,0,1,LINE),new PassiveNetwork.Pipe(DRAW,1,2,LINE)));
        var solver=new PassiveIntervalSolver(BOTH);double solid=0;
        for(int k=0;k<5;k++) {
            var result=solver.solve(graph,5,PassiveIntervalSolver.Settings.defaults(),NOOP);
            for(var pair:List.of(List.of("HydrogenChloride","acid_chloride"),List.of("Ammonia","ammonium"))) {
                double before=element(graph,pair.get(0),pair.get(1)),after=element(result.graph(),pair.get(0),pair.get(1)),in=crossed(result,pair.get(0),pair.get(1));
                assertEquals(after-before,in,1e-12*Math.max(1e-3,Math.abs(before)),"interval "+k+": "+pair.get(1)+" closes over the drum's solid salt");
            }
            graph=result.graph();
            solid=0;for(var p:graph.reservoirs().get(1).inventory().solids().populations())if(p.material().id().equals("icheme:ammonium_chloride"))solid+=p.massKg();
            System.out.printf(java.util.Locale.ROOT,"WP4D4_LEDGER interval %d: the drum holds %.6e kg of solid salt%n",k,solid);
        }
        assertTrue(solid>0,"the dry drum's gases joined their solid");
    }
    /** What crossed the island's boundary of {@code compound} and {@code tag}, mol, entered less left, the SOLUTE kind excepted (it is inside). */
    private double crossed(PassiveIntervalSolver.Result result,String compound,String tag) {
        var axis=BOTH.tagModel();int k=BOTH.components().indexOf(compound),t=bothTag(tag);double m=axis.tags().get(t).molarMass(),in=0;
        for(var b:result.boundaries())if(b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.SOLUTE)in+=b.moles()[k];
        for(var b:result.tagBoundaries())if(b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.SOLUTE)in+=b.direction()*b.kg().total(t)/m;
        return in;
    }

    @Test void chlorineAndNitrogenCloseWithDebtsInTheIsland() {
        // A generator of nitrogen with 0.1 mol % of each gas at 2.2 bar, a wet drum holding a debt of each account on its water
        // and on its cut, a 2 bar void; all at 313.15 K.
        var w=BOTH.molecularWeights();var names=BOTH.components();int h2o=w.length-1,n2=names.indexOf("Nitrogen"),hcl=names.indexOf("HydrogenChloride"),nh3=names.indexOf("Ammonia"),cut=names.indexOf("crude_pc05");
        var feed=new double[w.length];feed[n2]=.998;feed[hcl]=.001;feed[nh3]=.001;
        var unit=BOTH.flashTP(313.15,2.2e5,feed,NOOP);for(int c=0;c<feed.length;c++)feed[c]/=unit.volume();
        var generator=new PassiveNetwork.Reservoir(GENERATOR,0,BOTH.flashTP(313.15,2.2e5,feed,NOOP),NodeKind.GENERATOR);
        var held=new double[w.length];held[h2o]=.3*990/w[h2o];held[cut]=.1*700/w[cut];held[n2]=2.1e5*.6/(FluidThermodynamics.R*313.15);held[hcl]=1e-3;held[nh3]=1e-3;
        var once=BOTH.flashTP(313.15,2.1e5,held,NOOP);for(int c=0;c<held.length;c++)held[c]/=once.volume();
        var plain=new PassiveNetwork.Reservoir(TANK_A,0,BOTH.flashTP(313.15,2.1e5,held,NOOP));
        var axis=BOTH.tagModel();var kg=axis.defaults(plain.inventory().moles()).kg();
        kg[bothTag("acid_chloride")][h2o]=-3e-4*.035453;kg[bothTag("acid_chloride")][cut]=-2e-4*.035453;kg[bothTag("ammonium")][h2o]=-4e-4*.014007;
        var drum=tagged(plain,axis.set(kg));
        var gas=new double[w.length];gas[n2]=1;
        var sink=new PassiveNetwork.Reservoir(VOID,0,BOTH.flashTP(313.15,2e5,gas,NOOP),NodeKind.VOID);
        var top=new PassiveNetwork.Pipe(DRAW,1,2,List.of(LINE),new FlowControl.Passive(),0,null,PassiveNetwork.PhasePort.VAPOR,PassiveNetwork.PhasePort.BULK);
        PassiveNetwork graph=new PassiveNetwork(List.of(generator,drum,sink),List.of(new PassiveNetwork.Pipe(FEED,0,1,LINE),top));
        var solver=new PassiveIntervalSolver(BOTH);
        for(int k=0;k<3;k++) {
            var result=solver.solve(graph,5,PassiveIntervalSolver.Settings.defaults(),NOOP);
            for(var pair:List.of(List.of("HydrogenChloride","acid_chloride"),List.of("Ammonia","ammonium"))) {
                double before=element(graph,pair.get(0),pair.get(1)),after=element(result.graph(),pair.get(0),pair.get(1)),in=crossed(result,pair.get(0),pair.get(1));
                System.out.printf(java.util.Locale.ROOT,"WP4D1_LEDGER interval %d %s: %.12e -> %.12e, crossed %.12e%n",k,pair.get(1),before,after,in);
                assertEquals(after-before,in,1e-12*Math.max(1e-3,Math.abs(before)),"interval "+k+": "+pair.get(1)+" closes across the island");
            }
            var s=stock(graph,axis);var e=stock(result.graph(),axis);var into=new double[s.length];var out=new double[s.length];
            for(var b:result.tagBoundaries())for(int t=0;t<s.length;t++)(b.direction()>0?into:out)[t]+=b.kg().total(t);
            for(int t=0;t<s.length;t++){double largest=Math.max(Math.max(Math.abs(s[t]),Math.abs(e[t])),Math.max(into[t],out[t]));assertEquals(e[t]-s[t],into[t]-out[t],1e-12*Math.max(largest,1e-300),"interval "+k+", "+axis.tags().get(t).id());}
            for(var b:result.tagBoundaries())for(int t=0;t<s.length;t++)for(int c=0;c<w.length;c++)assertTrue(b.kg().get(t,c)>=0,"every booking not negative");
            graph=result.graph();
        }
    }

    // ---------------- the salt at a dry side, settled in a wet drum (WP4d-2) ----------------

    private static final FluidThermodynamics SALT=REFINERY.on(List.of("Nitrogen","HydrogenChloride","Ammonia"));

    @Test void aDrySidesSaltClosesChlorineAndNitrogenAndTheDrumSettlesItsDebt() {
        // A generator at 2.2 bar of nitrogen with 50 ppm of the acid, 100 ppm of the base and the drum gas's water, a dry side
        // (a salt term by hand on the feed), a wet drum of 0.3 m3 of water, out by its vapour nozzle to a 2 bar void; 313.15 K.
        var w=SALT.molecularWeights();var names=SALT.components();int n2=names.indexOf("Nitrogen"),hcl=names.indexOf("HydrogenChloride"),nh3=names.indexOf("Ammonia"),h2o=w.length-1;
        var axis=SALT.tagModel();int acidT=-1,baseT=-1;
        for(int t=0;t<axis.tagCount();t++){if(axis.tags().get(t).id().equals("acid_chloride"))acidT=t;if(axis.tags().get(t).id().equals("ammonium"))baseT=t;}
        final int acidTag=acidT,baseTag=baseT;
        var held=new double[w.length];held[h2o]=.3*990/w[h2o];held[n2]=2.1e5*.7/(FluidThermodynamics.R*313.15);
        var once=SALT.flashTP(313.15,2.1e5,held,NOOP);for(int c=0;c<held.length;c++)held[c]/=once.volume();
        var water=SALT.flashTP(313.15,2.1e5,held,NOOP);var vapour=water.vaporAmounts();double sum=0;for(double v:vapour)sum+=v;
        var feed=new double[w.length];feed[h2o]=vapour[h2o]/sum;feed[hcl]=5e-5;feed[nh3]=1e-4;feed[n2]=1-feed[h2o]-feed[hcl]-feed[nh3];
        var unit=SALT.flashTP(313.15,2.2e5,feed,NOOP);for(int c=0;c<feed.length;c++)feed[c]/=unit.volume();
        var generator=new PassiveNetwork.Reservoir(GENERATOR,0,SALT.flashTP(313.15,2.2e5,feed,NOOP),NodeKind.GENERATOR);
        var plain=new PassiveNetwork.Reservoir(TANK_A,0,water);var drum=tagged(plain,axis.defaults(plain.inventory().moles()));
        var gas=new double[w.length];gas[n2]=1;
        var sink=new PassiveNetwork.Reservoir(VOID,0,SALT.flashTP(313.15,2e5,gas,NOOP),NodeKind.VOID);
        var top=new PassiveNetwork.Pipe(DRAW,1,2,List.of(LINE),new FlowControl.Passive(),0,null,PassiveNetwork.PhasePort.VAPOR,PassiveNetwork.PhasePort.BULK);
        var graph=new PassiveNetwork(List.of(generator,drum,sink),List.of(new PassiveNetwork.Pipe(FEED,0,1,LINE),top));
        int r=-1;var records=MaterialCatalog.bundled().reactions();for(int k=0;k<records.size();k++)if(records.get(k).id().equals("ammonium_chloride"))r=k;
        var plan=com.wormzjl.icheme.science.reaction.TagPlan.of(records,Map.of(),Map.of(),Map.of(),Map.of(FEED,List.of(new com.wormzjl.icheme.science.reaction.TagPlan.Salt(r,((com.wormzjl.icheme.science.reaction.Reaction.Equilibrium)records.get(r).law()).constant(393.15),1.5))));
        double mCl=axis.tags().get(acidTag).molarMass(),mN=axis.tags().get(baseTag).molarMass();
        java.util.function.BiFunction<PassiveNetwork,Integer,Double> element=(g,which)->{double s=0;for(var node:g.reservoirs())if(!node.fixed())s+=which==0?node.inventory().moles()[hcl]+of(node,axis).total(acidTag)/mCl:node.inventory().moles()[nh3]+of(node,axis).total(baseTag)/mN;return s;};
        var settings=PassiveIntervalSolver.Settings.defaults();var solver=new PassiveIntervalSolver(SALT);double deposited=0,largestDebt=0;
        for(int k=0;k<30;k++) {
            var result=solver.solve(graph,5,settings,NOOP,settings.initialStep(),Map.of(),Map.of(),plan);
            double xi=0;
            for(var b:result.tagBoundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.DEPOSIT)xi+=b.kg().total(acidTag)/mCl;
            deposited+=xi;
            for(int which=0;which<2;which++) {
                int compound=which==0?hcl:nh3,t=which==0?acidTag:baseTag;double m=which==0?mCl:mN;
                double before=element.apply(graph,which),after=element.apply(result.graph(),which),in=0,scale=Math.max(Math.abs(after),Math.abs(before)),fluid=0,tag=0;
                for(var b:result.boundaries()){if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.SOLUTE){fluid+=b.moles()[compound];continue;}in+=b.moles()[compound];scale=Math.max(scale,Math.abs(b.moles()[compound]));}
                for(var b:result.tagBoundaries()){double v=b.direction()*b.kg().total(t)/m;if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.SOLUTE)tag+=v;else in+=v;}
                assertEquals(after-before,in,1e-12*scale,"interval "+k+": "+(which==0?"chlorine":"nitrogen")+" closes over the compounds, the accounts, the deposit and the boundaries");
                assertEquals(0,fluid+tag,1e-12*Math.max(Math.abs(fluid),1e-300),"interval "+k+": the exchange mole for mole");
            }
            // The debt the side posted arrives in the drum; the next start's exchange settles it against the compound there, so
            // at each end the drum holds no more debt than the interval's own posting.
            double account=node(result.graph(),TANK_A).inventory().tags().total(acidTag);
            assertTrue(account>=-xi*mCl*(1+1e-9),"interval "+k+": the drum's acid account "+account+" against this interval's posting "+(-xi*mCl));
            largestDebt=Math.min(largestDebt,account);
            graph=result.graph();
        }
        System.out.printf(java.util.Locale.ROOT,"WP4D2_LEDGER 30 intervals: %.6e mol of salt deposited; the drum's account at least %.6e kg%n",deposited,largestDebt);
        assertTrue(deposited>0,"the side made salt");
    }

    // ---------------- the wall's salt washed back and cleaned (WP4d-3) ----------------

    @Test void chlorineAndNitrogenCloseOverTheWallsSaltThroughTheWashAndTheCleaning() {
        // As the dry-side case: 17 intervals dry (a salt term on the feed), then 3 with a barely wet supply (the feed a wash of the
        // wall's whole salt, offered again each interval), then the cleaning of what is left.
        var w=SALT.molecularWeights();var names=SALT.components();int n2=names.indexOf("Nitrogen"),hcl=names.indexOf("HydrogenChloride"),nh3=names.indexOf("Ammonia"),h2o=w.length-1;
        var axis=SALT.tagModel();int acidT=-1,baseT=-1;
        for(int t=0;t<axis.tagCount();t++){if(axis.tags().get(t).id().equals("acid_chloride"))acidT=t;if(axis.tags().get(t).id().equals("ammonium"))baseT=t;}
        final int acidTag=acidT,baseTag=baseT;
        var held=new double[w.length];held[h2o]=.3*990/w[h2o];held[n2]=2.1e5*.7/(FluidThermodynamics.R*313.15);
        var once=SALT.flashTP(313.15,2.1e5,held,NOOP);for(int c=0;c<held.length;c++)held[c]/=once.volume();
        var water=SALT.flashTP(313.15,2.1e5,held,NOOP);var vapour=water.vaporAmounts();double sum=0;for(double v:vapour)sum+=v;
        // The water a gas at 2.2 bar holds at saturation: the dry supply 95 % of it, the wet one 2e-6 mol/mol above it.
        var at22=SALT.flashTP(313.15,2.2e5,held,NOOP).vaporAmounts();double sum22=0;for(double v:at22)sum22+=v;double saturated=at22[h2o]/sum22;
        var feed=new double[w.length];feed[h2o]=.95*saturated;feed[hcl]=5e-5;feed[nh3]=1e-4;feed[n2]=1-feed[h2o]-feed[hcl]-feed[nh3];
        var unit=SALT.flashTP(313.15,2.2e5,feed,NOOP);for(int c=0;c<feed.length;c++)feed[c]/=unit.volume();
        var dryState=SALT.flashTP(313.15,2.2e5,feed,NOOP);
        assertFalse(FluidThermodynamics.holdsPhase(dryState,FluidThermodynamics.AQUEOUS),"the dry supply holds no liquid water");
        var dry=new PassiveNetwork.Reservoir(GENERATOR,0,dryState,NodeKind.GENERATOR);
        var wetFeed=feed.clone();wetFeed[h2o]=saturated+2e-6;wetFeed[n2]=1-wetFeed[h2o]-wetFeed[hcl]-wetFeed[nh3];var wetUnit=SALT.flashTP(313.15,2.2e5,wetFeed,NOOP);for(int c=0;c<wetFeed.length;c++)wetFeed[c]/=wetUnit.volume();
        var wetState=SALT.flashTP(313.15,2.2e5,wetFeed,NOOP);
        assertTrue(FluidThermodynamics.holdsPhase(wetState,FluidThermodynamics.AQUEOUS),"the wet supply holds liquid water");
        var wet=new PassiveNetwork.Reservoir(GENERATOR,0,wetState,NodeKind.GENERATOR);
        var plain=new PassiveNetwork.Reservoir(TANK_A,0,water);var drum=tagged(plain,axis.defaults(plain.inventory().moles()));
        var gas=new double[w.length];gas[n2]=1;
        var sink=new PassiveNetwork.Reservoir(VOID,0,SALT.flashTP(313.15,2e5,gas,NOOP),NodeKind.VOID);
        var top=new PassiveNetwork.Pipe(DRAW,1,2,List.of(LINE),new FlowControl.Passive(),0,null,PassiveNetwork.PhasePort.VAPOR,PassiveNetwork.PhasePort.BULK);
        var feedPipe=new PassiveNetwork.Pipe(FEED,0,1,LINE);
        var graph=new PassiveNetwork(List.of(dry,drum,sink),List.of(feedPipe,top));
        int r=-1;var records=MaterialCatalog.bundled().reactions();for(int k=0;k<records.size();k++)if(records.get(k).id().equals("ammonium_chloride"))r=k;
        var law=(com.wormzjl.icheme.science.reaction.Reaction.Equilibrium)records.get(r).law();
        var saltPlan=com.wormzjl.icheme.science.reaction.TagPlan.of(records,Map.of(),Map.of(),Map.of(),Map.of(FEED,List.of(new com.wormzjl.icheme.science.reaction.TagPlan.Salt(r,law.constant(393.15),1.5))));
        double mCl=axis.tags().get(acidTag).molarMass(),mN=axis.tags().get(baseTag).molarMass();
        java.util.function.BiFunction<PassiveNetwork,Integer,Double> element=(g,which)->{double s=0;for(var node:g.reservoirs())if(!node.fixed())s+=which==0?node.inventory().moles()[hcl]+of(node,axis).total(acidTag)/mCl:node.inventory().moles()[nh3]+of(node,axis).total(baseTag)/mN;return s;};
        var settings=PassiveIntervalSolver.Settings.defaults();var solver=new PassiveIntervalSolver(SALT);
        double wall=0,washed=0,deposited=0;double[] start={element.apply(graph,0),element.apply(graph,1)},crossed=new double[2];
        for(int k=0;k<20;k++) {
            boolean wetting=k>=17;
            if(k==17)graph=new PassiveNetwork(List.of(wet,graph.reservoirs().get(1),sink),graph.pipes());
            var plan=wetting?(wall>0?com.wormzjl.icheme.science.reaction.TagPlan.of(records,Map.of(),Map.of(),Map.of(),Map.of(),Map.of(FEED,List.of(new com.wormzjl.icheme.science.reaction.TagPlan.Wash(r,wall*law.saltMolarMass(),law.solubilityKgPerKgWater())))):com.wormzjl.icheme.science.reaction.TagPlan.EMPTY):saltPlan;
            var result=solver.solve(graph,5,settings,NOOP,settings.initialStep(),Map.of(),Map.of(),plan);
            // The wall's salt, mol: what left the stream as DEPOSIT less what entered it, in each account (one mole of each per mole of salt).
            double[] moved=new double[2];
            for(var b:result.tagBoundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.DEPOSIT){moved[0]+=-b.direction()*b.kg().total(acidTag)/mCl;moved[1]+=-b.direction()*b.kg().total(baseTag)/mN;}
            assertEquals(moved[0],moved[1],1e-12*Math.max(Math.abs(moved[0]),1e-300),"interval "+k+": one mole of each account per mole of salt");
            wall+=moved[1];if(moved[1]>0)deposited+=moved[1];else washed-=moved[1];
            assertTrue(wall>=-1e-12*deposited,"interval "+k+": the wall never gives more than it holds: "+wall);
            for(int which=0;which<2;which++){
                int compound=which==0?hcl:nh3,t=which==0?acidTag:baseTag;double m=which==0?mCl:mN;
                for(var b:result.boundaries())if(b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.SOLUTE)crossed[which]+=b.moles()[compound];
                for(var b:result.tagBoundaries())if(b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.SOLUTE&&b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.DEPOSIT)crossed[which]+=b.direction()*b.kg().total(t)/m;
            }
            graph=result.graph();
            for(int which=0;which<2;which++){double now=element.apply(graph,which)+wall,scale=Math.max(Math.abs(now),Math.abs(start[which]+crossed[which]));
                assertEquals(start[which]+crossed[which],now,1e-12*scale,"interval "+k+": "+(which==0?"chlorine":"nitrogen")+" over the fluid, the accounts, the wall and the boundaries");}
        }
        // The cleaning removes what is left on the wall: the island and the boundaries close with it counted as removed.
        double removed=wall;wall=0;
        for(int which=0;which<2;which++)assertEquals(start[which]+crossed[which]-removed,element.apply(graph,which)+wall,1e-12*Math.abs(start[which]+crossed[which]),"after the cleaning");
        System.out.printf(java.util.Locale.ROOT,"WP4D3_LEDGER %.6e mol of salt deposited, %.6e washed back, %.6e cleaned%n",deposited,washed,removed);
        assertTrue(deposited>0&&washed>0&&removed>0,"the wall took salt, gave some back and was cleaned of the rest");
    }

    // ---------------- 12. a compound's account (WPK-2) ----------------

    /** The refinery package on nitrogen, the light cut and oxygen. */
    private static final FluidThermodynamics OXY=REFINERY.on(List.of("Nitrogen","crude_pc05","Oxygen"));
    /** {@code volume} m3 of nitrogen with 1 mol % of crude_pc05 on OXY, a vapour at 400 K, at {@code p}. */
    private static FluidThermodynamics.State oxyGas(double p,double volume) {
        var names=OXY.components();var n=new double[OXY.componentCount()];n[names.indexOf("Nitrogen")]=.99;n[names.indexOf("crude_pc05")]=.01;
        var unit=OXY.flashTP(400,p,n,NOOP);for(int c=0;c<n.length;c++)n[c]*=volume/unit.volume();
        return OXY.flashTP(400,p,n,NOOP);
    }

    /**
     * WPK-2: a generator whose light cut carries an oxygen account (0.1 kg per kg of the cut, a gift of oxygen) feeds a tank;
     * what arrives as the tag is settled into oxygen at the next start. Per interval the account's SOLUTE kg over its molar
     * mass and the fluid's SOLUTE oxygen sum to 0, oxygen over the vessels (the compound and its account) changes by what
     * crossed, and every tag's ledger closes.
     */
    @Test void anAccountThatEntersAVesselAsATagLeavesAsItsCompound() {
        var axis=OXY.tagModel();int o2=OXY.components().indexOf("Oxygen"),pc=OXY.components().indexOf("crude_pc05"),t=-1;
        for(int k=0;k<axis.tagCount();k++)if(axis.tags().get(k).id().equals("oxygen_account"))t=k;
        int account=t;double m=axis.tags().get(account).molarMass();
        var g=new PassiveNetwork.Reservoir(GENERATOR,0,oxyGas(1.5e5,1),NodeKind.GENERATOR);
        var kg=axis.defaults(g.inventory().moles()).kg();kg[account][pc]=.1*g.inventory().moles()[pc]*OXY.molecularWeight(pc);
        var plain=new PassiveNetwork.Reservoir(TANK_A,0,oxyGas(1.3e5,1));
        var start=new PassiveNetwork(List.of(tagged(g,axis.set(kg)),tagged(plain,axis.defaults(plain.inventory().moles())),new PassiveNetwork.Reservoir(VOID,0,oxyGas(101325,1),NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(FEED,0,1,LINE),new PassiveNetwork.Pipe(DRAW,1,2,LINE)));
        java.util.function.ToDoubleFunction<PassiveNetwork> oxygen=graph->{double sum=0;for(var node:graph.reservoirs())if(!node.fixed())sum+=node.inventory().moles()[o2]+of(node,axis).total(account)/m;return sum;};
        var solver=new PassiveIntervalSolver(OXY);var graph=start;double settled=0;
        for(int k=0;k<3;k++) {
            var result=solver.solve(graph,5,PassiveIntervalSolver.Settings.defaults(),NOOP);
            double before=oxygen.applyAsDouble(graph),after=oxygen.applyAsDouble(result.graph()),in=0,fluid=0,tag=0,scale=Math.max(Math.abs(before),Math.abs(after));
            for(var b:result.boundaries()){if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.SOLUTE)fluid+=b.moles()[o2];else{in+=b.moles()[o2];scale=Math.max(scale,Math.abs(b.moles()[o2]));}}
            for(var b:result.tagBoundaries()){double x=b.direction()*b.kg().total(account)/m;if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.SOLUTE)tag+=x;else{in+=x;scale=Math.max(scale,Math.abs(x));}}
            System.out.printf(java.util.Locale.ROOT,"WPK2_LEDGER interval %d: oxygen %.12e -> %.12e mol, crossed %.12e, settled fluid %.12e tag %.12e%n",k,before,after,in,fluid,tag);
            assertEquals(0,fluid+tag,1e-12*Math.max(Math.abs(fluid),1e-300),"interval "+k+": the compound gains what the account gives");
            assertEquals(after-before,in,1e-12*scale,"interval "+k+": oxygen closes across the island");
            var s=stock(graph,axis);var e=stock(result.graph(),axis);var en=new double[s.length];var out=new double[s.length];
            for(var b:result.tagBoundaries())for(int x=0;x<s.length;x++)(b.direction()>0?en:out)[x]+=b.kg().total(x);
            for(int x=0;x<s.length;x++){double largest=Math.max(Math.max(Math.abs(s[x]),Math.abs(e[x])),Math.max(en[x],out[x]));assertEquals(e[x]-s[x],en[x]-out[x],1e-12*largest,"interval "+k+", "+axis.tags().get(x).id());}
            settled+=fluid;graph=result.graph();
        }
        assertTrue(settled>0,"what arrived as the account became oxygen");
    }

    /**
     * WPK-2b: the dry path. A generator of dry air (21 % oxygen) whose oxygen and nitrogen carry an oxygen debt of -0.010 kg
     * per kg of air feeds a tank of dry air and a void: the debt rides on the two gases, the tank settles it against its
     * oxygen at each start; oxygen (the compound and its account) and every tag's ledger close per interval.
     */
    @Test void anAccountOnADryGasClosesItsLedger() {
        var air=REFINERY.on(List.of("Nitrogen","Oxygen"));var axis=air.tagModel();var names=air.components();
        int o2=names.indexOf("Oxygen"),n2=names.indexOf("Nitrogen"),account=-1;
        for(int k=0;k<axis.tagCount();k++)if(axis.tags().get(k).id().equals("oxygen_account"))account=k;
        int t=account;double m=axis.tags().get(t).molarMass();var w=air.molecularWeights();
        java.util.function.DoubleFunction<FluidThermodynamics.State> gas=p->{var n=new double[air.componentCount()];double total=p/(FluidThermodynamics.R*300);n[o2]=.21*total;n[n2]=.79*total;return air.flashTP(300,p,n,NOOP);};
        var g=new PassiveNetwork.Reservoir(GENERATOR,0,gas.apply(1.5e5),NodeKind.GENERATOR);
        var kg=new double[axis.tagCount()][air.componentCount()];var moles=g.inventory().moles();
        kg[t][o2]=-.010*moles[o2]*w[o2];kg[t][n2]=-.010*moles[n2]*w[n2];
        var plain=new PassiveNetwork.Reservoir(TANK_A,0,gas.apply(1.3e5));
        var start=new PassiveNetwork(List.of(tagged(g,axis.set(kg)),tagged(plain,axis.defaults(plain.inventory().moles())),new PassiveNetwork.Reservoir(VOID,0,gas.apply(101325),NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(FEED,0,1,LINE),new PassiveNetwork.Pipe(DRAW,1,2,LINE)));
        java.util.function.ToDoubleFunction<PassiveNetwork> oxygen=graph->{double sum=0;for(var node:graph.reservoirs())if(!node.fixed())sum+=node.inventory().moles()[o2]+of(node,axis).total(t)/m;return sum;};
        var solver=new PassiveIntervalSolver(air);var graph=start;double settled=0;
        for(int k=0;k<3;k++) {
            var result=solver.solve(graph,5,PassiveIntervalSolver.Settings.defaults(),NOOP);
            double before=oxygen.applyAsDouble(graph),after=oxygen.applyAsDouble(result.graph()),in=0,fluid=0,tag=0,scale=Math.max(Math.abs(before),Math.abs(after));
            for(var b:result.boundaries()){if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.SOLUTE)fluid+=b.moles()[o2];else{in+=b.moles()[o2];scale=Math.max(scale,Math.abs(b.moles()[o2]));}}
            for(var b:result.tagBoundaries()){double x=b.direction()*b.kg().total(t)/m;if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.SOLUTE)tag+=x;else{in+=x;scale=Math.max(scale,Math.abs(x));}}
            System.out.printf(java.util.Locale.ROOT,"WPK2B_LEDGER interval %d: oxygen %.12e -> %.12e mol, crossed %.12e, settled fluid %.12e tag %.12e%n",k,before,after,in,fluid,tag);
            assertEquals(0,fluid+tag,1e-12*Math.max(Math.abs(fluid),1e-300),"interval "+k+": the compound gives what the account owed");
            assertEquals(after-before,in,1e-12*scale,"interval "+k+": oxygen closes across the island");
            var s=stock(graph,axis);var e=stock(result.graph(),axis);var en=new double[s.length];var out=new double[s.length];
            for(var b:result.tagBoundaries())for(int x=0;x<s.length;x++)(b.direction()>0?en:out)[x]+=b.kg().total(x);
            for(int x=0;x<s.length;x++){double largest=Math.max(Math.max(Math.abs(s[x]),Math.abs(e[x])),Math.max(en[x],out[x]));assertEquals(e[x]-s[x],en[x]-out[x],1e-12*largest,"interval "+k+", "+axis.tags().get(x).id());}
            settled+=fluid;graph=result.graph();
        }
        assertTrue(settled<0,"the debt that arrived took oxygen from the tank");
    }
    // ---------------- a vessel that carries over (the separator branch's Separation, merged in WPM-1) ----------------

    private static final FluidThermodynamics SEP=REFINERY.on(List.of("Nitrogen","crude_pc05"));
    /** Pipe ids of the drum's oil, boot and gas lines, and the voids they end in. */
    private static final long OIL_LINE=21,BOOT_LINE=22,GAS_LINE=23,OIL_VOID=2,BOOT_VOID=3,GAS_VOID=4;

    /**
     * A lying drum with a boot (2 m by 6 m, the separator batch's sized drum) at 2.5 bar and 298.15 K: 40 % of it crude_pc05,
     * 2 % water, the rest nitrogen, its oil, boot and gas lines (10 m of 2 cm) to 1 atm voids. It carries 5 % water in its
     * oil and 20 % oil in its water ({@link Separation.Carried}). Salt, 1 g per kg, on its water; sulfur, 1 % of its oil's
     * mass, on its oil; none of either on the other carrier.
     */
    private PassiveNetwork carryingDrum(){return drum(new Separation.Carried(.05,.2,0),true);}
    /**
     * The same drum carrying {@code carried}; {@code wet}: its 2 % of free water, else only a trace of water (1e-4 mol per mol
     * of oil), all of it dissolved in the oil (WP6 P3a).
     */
    private PassiveNetwork drum(Separation.Carried carried,boolean wet) {
        var w=SEP.molecularWeights();int n2=SEP.components().indexOf("Nitrogen"),oil=SEP.components().indexOf("crude_pc05"),water=SEP.componentCount()-1;
        var g=VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM,2,6,2.0/3,.7);double t=298.15,p=250000;
        var n=new double[w.length];n[oil]=.4*g.capacity()*700/w[oil];n[water]=wet?.02*g.capacity()*997/w[water]:1e-4*n[oil];n[n2]=p*.58*g.capacity()/(FluidThermodynamics.R*t);
        var state=SEP.flashTP(t,p,n,NOOP);
        for(int i=0;i<10;i++) {
            n[oil]*=.4*g.capacity()/FluidThermodynamics.phaseVolume(state,FluidThermodynamics.OIL);
            if(wet)n[water]*=.02*g.capacity()/FluidThermodynamics.phaseVolume(state,FluidThermodynamics.AQUEOUS);else n[water]=1e-4*n[oil];
            n[n2]*=.58*g.capacity()/FluidThermodynamics.phaseVolume(state,FluidThermodynamics.GAS);
            state=SEP.flashTP(t,p,n,NOOP);
        }
        var axis=SEP.tagModel();var moles=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(state);
        var kg=new double[axis.tagCount()][axis.carrierCount()];
        kg[sepTag("salt")][water]=1e-3*moles[water]*w[water];kg[sepTag("sulfur")][oil]=1e-2*moles[oil]*w[oil];
        var inventory=new PassiveNetwork.Inventory(g.capacity(),moles,state.internalEnergy(),state.solids(),g.height(),false,g)
                .withCarried(carried).withTags(TagSet.of(kg,axis.carrierCount()));
        var air=new double[w.length];air[n2]=1;
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();nodes.add(new PassiveNetwork.Reservoir(1,0,state,NodeKind.RESERVOIR,inventory));
        for(long id:new long[]{OIL_VOID,BOOT_VOID,GAS_VOID})nodes.add(new PassiveNetwork.Reservoir(id,0,SEP.flashTP(t,101325,air,NOOP),NodeKind.VOID));
        var line=new PipeResistance.Geometry(10,.02,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
        return new PassiveNetwork(nodes,List.of(
                new PassiveNetwork.Pipe(OIL_LINE,0,1,line).withPorts(PassiveNetwork.PhasePort.BOOT_HC,PassiveNetwork.PhasePort.BULK),
                new PassiveNetwork.Pipe(BOOT_LINE,0,2,line).withPorts(PassiveNetwork.PhasePort.BOOT_WATER,PassiveNetwork.PhasePort.BULK),
                new PassiveNetwork.Pipe(GAS_LINE,0,3,line).withPorts(PassiveNetwork.PhasePort.VAPOR,PassiveNetwork.PhasePort.BULK)));
    }
    private int sepTag(String id){var axis=SEP.tagModel();for(int t=0;t<axis.tagCount();t++)if(axis.tags().get(t).id().equals(id))return t;throw new AssertionError(id);}

    /**
     * Tags through a vessel that carries over: the oil line takes 5 % water with the oil, the boot 20 % oil with the water,
     * and each tag goes with its carrier's mass. Over 20 slices of 1 s every tag closes over the world (the drum and what
     * the voids received) to 1e-12 relative, and the free water the oil line carried took salt in proportion to its mass: per
     * slice, the salt into the oil line's void over the free water it received is the drum's salt per kg of free water at the
     * slice's start (salt is an ion: it rides the free water, never the water dissolved in the oil nor the vapour; WP6 P3a).
     * The salt's wash or deposit is never coupled to the carry-over (owner, separator batch): nothing reads it.
     */
    @Test void aVesselThatCarriesOverMovesEachTagWithItsCarrier() {
        var axis=SEP.tagModel();int salt=sepTag("salt"),sulfur=sepTag("sulfur"),water=SEP.componentCount()-1;double mw=SEP.molecularWeights()[water];
        var start=carryingDrum();var solver=new PassiveIntervalSolver(SEP);var graph=start;
        double[] left=new double[axis.tagCount()];double carriedWater=0,carriedSalt=0,worst=0;
        for(int k=0;k<20;k++) {
            var drum=graph.reservoirs().getFirst().inventory();
            var held=graph.reservoirs().getFirst().state();
            double ratio=drum.tags().get(salt,water)/(held.aqueousAmountsView()[water]*mw);
            var result=solver.solve(graph,1,PassiveIntervalSolver.Settings.defaults(),NOOP);
            assertEquals(new Separation.Carried(.05,.2,0),result.graph().reservoirs().getFirst().inventory().carried(),"the slice input stands");
            double saltIn=0;
            for(var b:result.tagBoundaries()){for(int t=0;t<left.length;t++)left[t]-=b.direction()*b.kg().total(t);if(b.nodeId()==OIL_VOID)saltIn-=b.direction()*b.kg().total(salt);}
            // Salt is an ion: it rides the free water, so the water the oil line carried it with is its aqueous phase's (stream
            // phase 1, the carried water), not the oil's dissolved water (phase 0; moved pin, WP6 P3a: phases 0 and 1 before).
            double waterIn=0;for(var transfer:result.pipeTransfers())if(transfer.pipeId()==OIL_LINE)waterIn+=(transfer.forward().phaseMoles()[1][water]-transfer.reverse().phaseMoles()[1][water])*mw;
            assertTrue(waterIn>0,"slice "+k+": the oil line carried water");
            double share=saltIn/waterIn;worst=Math.max(worst,Math.abs(share/ratio-1));
            carriedWater+=waterIn;carriedSalt+=saltIn;
            balanced(SEP,graph,result,"slice "+k);
            graph=result.graph();
        }
        var s=stock(start,axis);var e=stock(graph,axis);
        System.out.printf(java.util.Locale.ROOT,"WPM1_CARRY salt %.12e -> %.12e kg + %.12e left; sulfur %.12e -> %.12e kg + %.12e left; oil line liquid water %.6e kg, salt %.6e kg, worst share error %.3e%n",
                s[salt],e[salt],left[salt],s[sulfur],e[sulfur],left[sulfur],carriedWater,carriedSalt,worst);
        for(int t:new int[]{salt,sulfur})assertEquals(s[t],e[t]+left[t],1e-12*s[t],axis.tags().get(t).id()+" closes over the world");
        assertTrue(left[salt]>0&&left[sulfur]>0,"both tags left the drum");
        assertTrue(carriedSalt>0,"the carried water took salt");
        // Against the drum at the slice's start: inside the slice its gas line takes vapour without salt, so its liquid water's
        // salt per kg rises a little over the substeps (1.7e-6 at most here).
        assertEquals(0,worst,1e-5,"the carried water's salt per kg is the drum's");
    }
    /**
     * WP6 P3a, the network twin of WP8b's cold drum: the same drum carrying nothing over. Its oil line takes the oil phase
     * with the water dissolved in it and none of the salt (the old rule sent the salt with all the liquid water: the share
     * of it in the oil, printed); the boot takes the salt with the free water; salt closes over the world to 1e-12.
     */
    @Test void ionsRideTheFreeWaterAndNoneLeavesWithTheOil() {
        var axis=SEP.tagModel();int salt=sepTag("salt"),water=SEP.componentCount()-1;double mw=SEP.molecularWeights()[water];
        var start=drum(new Separation.Carried(0,0,0),true);var solver=new PassiveIntervalSolver(SEP);var graph=start;
        double left=0,oilSalt=0,bootSalt=0,dissolved=0,oldShare=0;
        for(int k=0;k<20;k++) {
            var drum=graph.reservoirs().getFirst();var held=drum.state();
            double perLiquid=drum.inventory().tags().get(salt,water)/((held.liquidAmountsView()[water]+held.aqueousAmountsView()[water])*mw);
            var result=solver.solve(graph,1,PassiveIntervalSolver.Settings.defaults(),NOOP);
            for(var b:result.tagBoundaries()){left-=b.direction()*b.kg().total(salt);if(b.nodeId()==OIL_VOID)oilSalt-=b.direction()*b.kg().total(salt);if(b.nodeId()==BOOT_VOID)bootSalt-=b.direction()*b.kg().total(salt);}
            for(var transfer:result.pipeTransfers())if(transfer.pipeId()==OIL_LINE){double d=(transfer.forward().phaseMoles()[0][water]-transfer.reverse().phaseMoles()[0][water])*mw;dissolved+=d;oldShare+=d*perLiquid;}
            balanced(SEP,graph,result,"slice "+k);
            graph=result.graph();
        }
        var s=stock(start,axis);var e=stock(graph,axis);
        System.out.printf(java.util.Locale.ROOT,"WP6P3A_DRUM salt %.12e -> %.12e kg + %.12e left; by the oil %.3e kg, by the boot %.6e kg; the oil's dissolved water %.6e kg (the old rule's salt with it %.6e kg, %.4f %% of what left)%n",
                s[salt],e[salt],left,oilSalt,bootSalt,dissolved,oldShare,100*oldShare/left);
        assertTrue(dissolved>0,"the oil line carried dissolved water");
        assertEquals(0,oilSalt,0,"no salt with the oil");
        assertTrue(bootSalt>0,"the salt leaves with the free water");
        assertEquals(s[salt],e[salt]+left,1e-12*s[salt],"salt closes over the world");
    }

    /**
     * WP6 P3a: a drum whose only water is a trace dissolved in its oil (no aqueous phase) keeps the salt on that water: the oil
     * line takes it with the water it carries, nothing strands, and salt closes over the world to 1e-12.
     */
    @Test void withOnlyDissolvedWaterTheSaltRidesThatWater() {
        var axis=SEP.tagModel();int salt=sepTag("salt"),water=SEP.componentCount()-1;
        var start=drum(new Separation.Carried(0,0,0),false);
        var first=start.reservoirs().getFirst().state();
        assertTrue(first.slot(FluidThermodynamics.AQUEOUS)<0||first.aqueousAmountsView()[water]==0,"no free water");
        var solver=new PassiveIntervalSolver(SEP);var graph=start;double left=0,oilSalt=0;
        for(int k=0;k<10;k++) {
            var result=solver.solve(graph,1,PassiveIntervalSolver.Settings.defaults(),NOOP);
            for(var b:result.tagBoundaries()){left-=b.direction()*b.kg().total(salt);if(b.nodeId()==OIL_VOID)oilSalt-=b.direction()*b.kg().total(salt);}
            balanced(SEP,graph,result,"slice "+k);
            graph=result.graph();
        }
        var s=stock(start,axis);var e=stock(graph,axis);var end=graph.reservoirs().getFirst().inventory().tags();
        System.out.printf(java.util.Locale.ROOT,"WP6P3A_DRY salt %.12e -> %.12e kg + %.12e left, by the oil %.6e kg%n",s[salt],e[salt],left,oilSalt);
        assertTrue(oilSalt>0,"the salt rides the dissolved water out");
        for(int c=0;c<axis.carrierCount();c++)if(c!=water)assertEquals(0,end.get(salt,c),0,"the salt stays on the water");
        assertEquals(s[salt],e[salt]+left,1e-12*s[salt],"salt closes over the world");
    }
    /** Per tag {@code end - start = entered - left} over one result, on {@code model}'s axis. */
    private static void balanced(FluidThermodynamics model,PassiveNetwork start,PassiveIntervalSolver.Result result,String what) {
        var axis=model.tagModel();var s=stock(start,axis);var e=stock(result.graph(),axis);var in=new double[s.length];var out=new double[s.length];
        for(var b:result.tagBoundaries())for(int t=0;t<s.length;t++)(b.direction()>0?in:out)[t]+=b.kg().total(t);
        for(int t=0;t<s.length;t++){double largest=Math.max(Math.max(s[t],e[t]),Math.max(in[t],out[t]));assertEquals(e[t]-s[t],in[t]-out[t],1e-12*largest,what+", "+axis.tags().get(t).id());}
    }
}
