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
        var presented=IslandSets.presented(new IslandCoordinator.Snapshot(1,0,result.graph(),new IslandClock.Snapshot(0,0,0,100),Optional.of(result),"READY"),MODEL,LONG);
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
        assertThrows(IllegalArgumentException.class,()->new WorldTopologyLedger.MaterialTotal(new double[width],0,Map.of(),Map.of("icheme:sulfur",-1.0)));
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
     * (state format 53, the island's facts by tag id) and runs on. The balance of case 1 closes over both halves: the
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
}
