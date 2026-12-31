package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IslandCoordinatorTest {
    /** Merges or splits aligned islands without changing any owned inventory: a topology change with no additions or
     * removals, at the first affected island's committed and online ticks. */
    private void repartition(IslandCoordinator coordinator,UUID event,Set<Long> affected,List<IslandCoordinator.Replacement> replacements) {
        var clock=coordinator.observe(affected.iterator().next()).clock();
        coordinator.topology(Set.of(event),affected,replacements,model,clock.committedTick(),clock.onlineTick(),Map.of(),Set.of(),Map.of(),()->{});
    }
    private final FluidThermodynamics model=FluidTestSupport.networkModel();
    private final AtomicLong time=new AtomicLong();
    private final FakeDispatch dispatch=new FakeDispatch();
    private final List<List<IslandCoordinator.Snapshot>> publications=new ArrayList<>();
    /** The fixture's job limit is its round budget, so a job still running when the round's budget ends is past its limit. */
    private final IslandCoordinator coordinator=new IslandCoordinator(dispatch,publications::add,time::get,new IslandCoordinator.Settings(1000,750,64,false).withJobLimit(1000));
    private final class FakeDispatch implements IslandCoordinator.Dispatcher {
        private long sequence;
        private int capacity=2;
        private final Map<Long,IslandCoordinator.Attempt> attempts=new LinkedHashMap<>();
        private final Map<Long,ProcessSolveJobs.FluidIslandCommand> commands=new HashMap<>();
        private final Set<Long> cancelled=new HashSet<>();
        public int availableWorkers(){return capacity-attempts.size();}
        public long nextRequestId(){return ++sequence;}
        public boolean submit(IslandCoordinator.Attempt attempt,ProcessSolveJobs.FluidIslandCommand command) {
            attempts.put(attempt.slice().requestId(),attempt);commands.put(attempt.slice().requestId(),command);return true;
        }
        public void cancel(long request){cancelled.add(request);}
        private IslandCoordinator.Attempt finish(long request) {
            return finish(coordinator,request);
        }
        private IslandCoordinator.Attempt finish(IslandCoordinator owner,long request) {
            var attempt=attempts.remove(request);var command=commands.remove(request);
            var result=new PassiveIntervalSolver(model).solve(command.snapshot(),command.durationSeconds(),command.settings(),()->{});
            owner.completed(attempt,Optional.of(new ProcessSolveJobs.FluidIslandSolveResult(Optional.of(result),"FULL",10)));
            return attempt;
        }
    }
    private void register(long id,long online,long committed) {
        var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(id,0,model.initialNitrogenCharge(1,298.15,101325,()->{}))),List.of());
        coordinator.register(new IslandCoordinator.Snapshot(id,0,graph,new IslandClock.Snapshot(online,committed,0,100),Optional.empty(),"READY"),model);
    }

    @Test void aCertificateMaterialisesOnlyThroughThePaidShaftInput() {
        var certifiedDispatch=new FakeDispatch();
        var certified=new IslandCoordinator(certifiedDispatch,publications::add,time::get,
                new IslandCoordinator.Settings(1000,750,64,false).withCertificates(CertificatePolicy.defaults()));
        long paidThrough=550;
        var accepted=new ArrayList<Long>();
        certified.shafts(new IslandCoordinator.Shafts() {
            @Override public Map<Long,ShaftPlan> plans(long id,PassiveNetwork graph){return Map.of();}
            @Override public long inputThrough(long id,long tick){return tick<paidThrough?paidThrough:Long.MAX_VALUE;}
            @Override public boolean transientInput(long id){return true;}
            @Override public void booked(long id,PassiveNetwork graph,long start,long end,PassiveIntervalSolver.Result result){accepted.add(end);}
            @Override public void decide(){}
        });
        var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,model.initialNitrogenCharge(1,298.15,101325,()->{}))),List.of());
        certified.register(new IslandCoordinator.Snapshot(1,0,graph,new IslandClock.Snapshot(1000,0,0,100),Optional.empty(),"READY"),model);
        certified.pump();
        while(certified.observe(1).certificate().isEmpty() && accepted.size()<5){
            long request=certifiedDispatch.attempts.keySet().iterator().next();
            certifiedDispatch.finish(certified,request);
            certified.pump();
        }
        assertTrue(certified.observe(1).certificate().isPresent());
        assertTrue(certified.observe(1).certificate().orElseThrow().saved().isEmpty());
        assertEquals(paidThrough,certified.snapshot(1).clock().committedTick());
        assertEquals(paidThrough,accepted.getLast());
        assertTrue(certified.observe(1).certificate().isEmpty());
        certified.snapshot(1);
        assertEquals(1,accepted.stream().filter(tick->tick==paidThrough).count());
    }

    @Test void nonblockingBarrierCommitsACompleteRoundAndThenCatchesUpFairly() {
        register(1,900,0);register(2,900,0);coordinator.pump();
        dispatch.finish(1);coordinator.pump();assertEquals(0,coordinator.snapshot(1).clock().committedTick());assertTrue(publications.isEmpty());
        dispatch.finish(2);coordinator.pump();assertEquals(100,coordinator.snapshot(1).clock().committedTick());assertEquals(2,publications.getFirst().size());
        register(3,900,0);
        dispatch.finish(3);dispatch.finish(4);coordinator.pump();
        assertTrue(dispatch.attempts.values().stream().anyMatch(a->a.islandId()==3));
        while(coordinator.snapshots().stream().anyMatch(s->s.clock().committedTick()<900)) {
            var ids=List.copyOf(dispatch.attempts.keySet());assertFalse(ids.isEmpty());
            for(long request:ids)dispatch.finish(request);coordinator.pump();
        }
        assertEquals(0,coordinator.pendingCount());assertTrue(dispatch.attempts.isEmpty());
    }
    @Test void deadlineKeepsDebtAndDoesNotReuseACancelledButStillRunningOwner() {
        var cut=new ArrayList<String>();coordinator.onCutOff((island,slice,done,sets)->cut.add(island+" "+slice.startTick()+"-"+slice.endTick()+" "+done.replaceAll(" .*","")+" ["+sets+"]"));
        register(1,100,0);register(2,100,0);coordinator.pump();dispatch.finish(1);
        time.set(1000);coordinator.pump();
        assertEquals(List.of("2 0-100 passes=0 []"),cut,"the job past its limit is told once, the one that committed never");
        assertEquals(100,coordinator.snapshot(1).clock().committedTick());assertEquals(0,coordinator.snapshot(2).clock().committedTick());
        assertEquals("HELD: no result within the solve limit",coordinator.snapshot(2).status());
        assertEquals(200,coordinator.snapshot(2).clock().retryAtTick());
        assertTrue(dispatch.cancelled.contains(2L));assertEquals(1,coordinator.pendingCount());
        var late=dispatch.finish(2);coordinator.pump();assertEquals(0,coordinator.snapshot(2).clock().committedTick());assertEquals(0,coordinator.pendingCount());
        coordinator.completed(late,Optional.empty());assertEquals(0,coordinator.snapshot(2).clock().committedTick());
    }
    /** The sets a cut-off job is told with: the player's valves and movers, a port's own valve by its plan. */
    @Test void theSetsOfAJobNameItsValvesMoversAndPorts() {
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();for(int i=1;i<=5;i++)nodes.add(new PassiveNetwork.Reservoir(i,0,model.initialNitrogenCharge(1,298.15,101325,()->{})));
        var line=new PipeResistance.Geometry(1,.1,.000045,0);var pipe=new PassiveNetwork.Pipe(10,0,1,line);
        var graph=new PassiveNetwork(nodes,List.of(pipe,
                new PassiveNetwork.Pipe(11,1,2,line).withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,1.5,new UUID(1,1),1)),
                new PassiveNetwork.Pipe(12,2,3,line).withControl(new FlowControl.Pump(.02,1e5,true)),
                new PassiveNetwork.Pipe(13,3,4,line).withControl(FlowControl.ControlValve.port())));
        assertEquals("11=MASS_FLOW:1.5,12=MOVER:0.02",IslandCoordinator.sets(graph,Map.of()));
    }
    /**
     * Budget miss A (owner, 2026-12-04): a job still running when its round's budget ends is not held. The round commits the
     * others, the job runs on (nothing is cancelled) and commits alone when it finishes within its limit; only past the limit
     * is it held.
     */
    @Test void aJobPastTheRoundBudgetRunsOnAndCommitsAloneWithinItsLimit() {
        var late=new FakeDispatch();
        var owner=new IslandCoordinator(late,publications::add,time::get,new IslandCoordinator.Settings(1000,750,64,false).withJobLimit(10_000));
        for(long id=1;id<=3;id++){var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(id,0,model.initialNitrogenCharge(1,298.15,101325,()->{}))),List.of());
            owner.register(new IslandCoordinator.Snapshot(id,0,graph,new IslandClock.Snapshot(100,0,0,100),Optional.empty(),"READY"),model);}
        owner.pump();assertEquals(2,late.attempts.size());
        late.finish(owner,1);time.set(1000);owner.pump();
        assertEquals(100,owner.snapshot(1).clock().committedTick(),"the round commits the job done at its budget");
        assertEquals(0,owner.snapshot(2).clock().committedTick());
        assertEquals("SOLVING",owner.snapshot(2).status(),"the late job is not held");
        assertTrue(late.cancelled.isEmpty(),"nor cancelled");
        assertEquals(3,late.attempts.keySet().stream().mapToLong(r->late.attempts.get(r).islandId()).max().orElseThrow(),"the freed worker takes the next island");
        time.set(6000);late.finish(owner,2);owner.pump();
        assertEquals(100,owner.snapshot(2).clock().committedTick(),"the late job commits alone, past the round's budget and within its limit");
        assertEquals("FULL",owner.snapshot(2).status());
        // Past its limit a job is held, on the ladder as before.
        long third=late.attempts.keySet().iterator().next();
        time.set(1000+10_000);owner.tick();owner.pump();
        assertTrue(late.cancelled.contains(third));
        assertEquals("HELD: no result within the solve limit",owner.snapshot(3).status());
        assertEquals(0,owner.snapshot(3).clock().committedTick());
    }
    /** A job's limit is its work: a result that comes 46 s after its dispatch, past the former limit and inside the stall guard, is committed. */
    @Test void aResultAfterFortyFiveSecondsIsCommittedInsideTheStallGuard() {
        var slow=new FakeDispatch();var owner=new IslandCoordinator(slow,publications::add,time::get,new IslandCoordinator.Settings(1000,750,64,false).withJobWorkLimit(7));
        owner.register(new IslandCoordinator.Snapshot(1,0,new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,model.initialNitrogenCharge(1,298.15,101325,()->{}))),List.of()),
                new IslandClock.Snapshot(100,0,0,100),Optional.empty(),"READY"),model);
        owner.pump();assertEquals(7,slow.commands.get(1L).workLimit(),"the job carries the configured work limit");
        time.set(1000);owner.pump();time.set(46_000_000_000L);owner.tick();assertEquals("SOLVING",owner.snapshot(1).status());
        slow.finish(owner,1);owner.pump();
        assertEquals("FULL",owner.snapshot(1).status());assertEquals(100,owner.snapshot(1).clock().committedTick());
    }
    @Test void anIndependentGroupUsesFreeWorkersWithoutBreakingTheEarlierBarrierOrDeadline() {
        register(1,100,0);register(2,100,0);register(3,100,0);coordinator.pump();
        time.set(400);dispatch.finish(1);coordinator.pump();
        assertEquals(0,coordinator.snapshot(1).clock().committedTick());
        assertEquals(3,dispatch.attempts.get(3L).islandId());
        time.set(1000);coordinator.pump();
        assertEquals(100,coordinator.snapshot(1).clock().committedTick());
        assertEquals(0,coordinator.snapshot(2).clock().committedTick());assertTrue(dispatch.cancelled.contains(2L));
        assertFalse(dispatch.cancelled.contains(3L),"Later group must retain its own deadline");
        time.set(1100);dispatch.finish(3);coordinator.pump();assertEquals(100,coordinator.snapshot(3).clock().committedTick());
        dispatch.finish(2);coordinator.pump();assertEquals(0,coordinator.snapshot(2).clock().committedTick());assertEquals(0,coordinator.pendingCount());
    }
    @Test void laterIndependentGroupMayPublishWhileEarlierGroupStillComputes() {
        register(1,100,0);register(2,100,0);register(3,100,0);coordinator.pump();
        dispatch.finish(1);coordinator.pump();dispatch.finish(3);coordinator.pump();
        assertEquals(100,coordinator.snapshot(3).clock().committedTick());
        assertEquals(0,coordinator.snapshot(1).clock().committedTick());assertEquals(0,coordinator.snapshot(2).clock().committedTick());
        coordinator.stop();assertEquals(0,coordinator.snapshot(1).clock().committedTick());
        dispatch.finish(2);coordinator.pump();assertEquals(0,coordinator.pendingCount());
    }
    @Test void aDeadlineRetriesAShorterWholeIntervalThenGrowsWithoutDiscardingDebt() {
        register(1,100,0);coordinator.pump();var first=dispatch.attempts.remove(1L);dispatch.commands.remove(1L);
        coordinator.completed(first,Optional.empty());coordinator.pump();
        assertEquals(0,coordinator.snapshot(1).clock().committedTick());
        for(int tick=0;tick<100;tick++)coordinator.tick();
        var retry=dispatch.attempts.get(2L);assertEquals(0,retry.slice().startTick());assertEquals(50,retry.slice().endTick());
        dispatch.finish(2);coordinator.pump();assertEquals(50,coordinator.snapshot(1).clock().committedTick());
        var grown=dispatch.attempts.get(3L);assertEquals(50,grown.slice().startTick());assertEquals(150,grown.slice().endTick());
        assertEquals(100,coordinator.snapshot(1).clock().cadenceTicks());
    }
    @Test void fencesAlignUnequalClocksWithoutApplyingAnEventRetroactively() {
        register(1,200,100);register(2,200,0);var event=UUID.randomUUID();coordinator.fence(event,150,List.of(1L,2L));
        coordinator.pump();dispatch.finish(1);dispatch.finish(2);coordinator.pump();
        assertEquals(150,coordinator.snapshot(1).clock().committedTick());assertEquals(100,coordinator.snapshot(2).clock().committedTick());assertFalse(coordinator.aligned(event,List.of(1L,2L)));
        assertThrows(IllegalStateException.class,()->coordinator.releaseFence(event,List.of(1L,2L)));
        dispatch.finish(3);coordinator.pump();assertTrue(coordinator.aligned(event,List.of(1L,2L)));assertTrue(dispatch.attempts.isEmpty());
        coordinator.releaseFence(event,List.of(1L,2L));assertEquals(150,coordinator.snapshot(1).clock().committedTick());
    }
    /** Owner decision 2026-10-15: a held owner accepts a fenced event at its committed tick; its inventory stands still
     * over the dropped span and the replacement starts there. An owner that is not held still aligns by solving. */
    @Test void aHeldOwnerAcceptsAFencedEventAtItsCommittedTickWithItsInventoryUnchanged() {
        register(1,200,0);coordinator.pump();
        var attempt=dispatch.attempts.values().stream().filter(a->a.islandId()==1).findFirst().orElseThrow();
        dispatch.attempts.remove(attempt.slice().requestId());dispatch.commands.remove(attempt.slice().requestId());
        coordinator.completed(attempt,Optional.of(new ProcessSolveJobs.FluidIslandSolveResult(Optional.empty(),"HELD: test refusal",10)));
        coordinator.pump();assertTrue(dispatch.attempts.isEmpty());
        assertTrue(coordinator.snapshot(1).status().startsWith("HELD"),coordinator.snapshot(1).status());assertEquals(0,coordinator.snapshot(1).clock().committedTick());
        var before=coordinator.snapshot(1).graph();
        var event=UUID.randomUUID();coordinator.fence(event,150,List.of(1L));
        assertTrue(coordinator.aligned(event,List.of(1L)),"the held owner accepts the event without a solve");
        assertEquals(150,coordinator.snapshot(1).clock().committedTick());assertEquals(before,coordinator.snapshot(1).graph());
        assertEquals("WAITING: event alignment",coordinator.snapshot(1).status());
        repartition(coordinator,event,Set.of(1L),List.of(new IslandCoordinator.Replacement(7,before)));
        assertEquals(150,coordinator.snapshot(7).clock().committedTick());assertEquals(before.reservoirs(),coordinator.snapshot(7).graph().reservoirs());
        register(2,200,0);var solving=UUID.randomUUID();coordinator.fence(solving,150,List.of(2L));
        assertFalse(coordinator.aligned(solving,List.of(2L)),"an owner that was not held solves to the fence");
    }
    @Test void stoppingAGroupDiscardsCompletedAndRunningProposalsAndRestartsWithoutBackoff() {
        register(1,100,0);register(2,100,0);
        var before=coordinator.snapshots();
        coordinator.pump();
        var actual=dispatch.attempts.get(1L);
        coordinator.completed(new IslandCoordinator.Attempt(1,1,actual.slice()),Optional.empty());
        dispatch.finish(1);
        coordinator.stop();
        assertEquals(Set.of(2L),dispatch.cancelled);
        assertEquals(0,coordinator.pendingCount());
        assertTrue(publications.isEmpty());
        var saved=coordinator.snapshots();
        for(int i=0;i<saved.size();i++) {
            assertEquals(before.get(i).clock(),saved.get(i).clock());
            assertEquals(before.get(i).status(),saved.get(i).status());
            assertEquals(before.get(i).graph(),saved.get(i).graph());
            assertEquals(before.get(i).lastResult(),saved.get(i).lastResult());
        }
        dispatch.finish(2);coordinator.pump();
        assertEquals(saved,coordinator.snapshots());
        assertTrue(publications.isEmpty());

        var restartedDispatch=new FakeDispatch();
        var restarted=new IslandCoordinator(restartedDispatch,publications::add,time::get,new IslandCoordinator.Settings(1000,750,64,false));
        for(var snapshot:saved)restarted.register(snapshot,model);
        restarted.pump();
        assertEquals(2,restartedDispatch.attempts.size());
        for(long request:List.copyOf(restartedDispatch.attempts.keySet()))restartedDispatch.finish(restarted,request);
        restarted.pump();
        assertTrue(restarted.snapshots().stream().allMatch(snapshot->snapshot.clock().committedTick()==100&&snapshot.status().equals("FULL")));
    }
    @Test void stoppingAnActiveRetryPreservesTheRealHoldAndItsRetryDate() {
        register(1,100,0);
        coordinator.pump();
        time.set(1000);coordinator.pump();
        dispatch.finish(1);
        var held=coordinator.snapshot(1);
        assertEquals("HELD: no result within the solve limit",held.status());
        assertEquals(200,held.clock().retryAtTick());
        for(int tick=0;tick<100;tick++)coordinator.tick();
        assertEquals(50,dispatch.attempts.get(2L).slice().endTick());
        var active=coordinator.snapshot(1);
        coordinator.stop();
        var saved=coordinator.snapshot(1);
        assertEquals(held.status(),saved.status());
        assertEquals(active.clock(),saved.clock());
        assertEquals(held.graph(),saved.graph());
        assertEquals(Set.of(1L,2L),dispatch.cancelled);
        assertEquals(1,publications.size());
        var restartedDispatch=new FakeDispatch();
        var restarted=new IslandCoordinator(restartedDispatch,publications::add,time::get,new IslandCoordinator.Settings(1000,750,64,false));
        restarted.register(saved,model);restarted.pump();
        assertEquals(saved.clock().committedTick(),restartedDispatch.attempts.get(1L).slice().startTick());
    }
    @Test void splitAndMergeAtAnAlignedFencePreserveEveryInventoryAndOnlineDebt() {
        register(1,200,150);register(2,200,150);var merge=UUID.randomUUID();coordinator.fence(merge,150,List.of(1L,2L));
        var first=coordinator.snapshot(1).graph().reservoirs().getFirst();var second=coordinator.snapshot(2).graph().reservoirs().getFirst();
        var combined=new PassiveNetwork(List.of(first,second),List.of(new PassiveNetwork.Pipe(9,0,1,new PipeResistance.Geometry(1,.05,.000045,0))));
        repartition(coordinator,merge,Set.of(1L,2L),List.of(new IslandCoordinator.Replacement(3,combined)));
        assertEquals(1,coordinator.snapshots().size());assertEquals(150,coordinator.snapshot(3).clock().committedTick());assertEquals(200,coordinator.snapshot(3).clock().onlineTick());
        var split=UUID.randomUUID();coordinator.fence(split,150,List.of(3L));
        assertThrows(IllegalStateException.class,()->repartition(coordinator,split,Set.of(3L),List.of(new IslandCoordinator.Replacement(4,new PassiveNetwork(List.of(first),List.of())))));
        assertEquals(1,coordinator.snapshots().size());assertEquals(combined,coordinator.snapshot(3).graph());
        repartition(coordinator,split,Set.of(3L),List.of(new IslandCoordinator.Replacement(4,new PassiveNetwork(List.of(first),List.of())),new IslandCoordinator.Replacement(5,new PassiveNetwork(List.of(second),List.of()))));
        assertEquals(first.inventory(),coordinator.snapshot(4).graph().reservoirs().getFirst().inventory());
        assertEquals(second.inventory(),coordinator.snapshot(5).graph().reservoirs().getFirst().inventory());
        assertEquals(2,coordinator.snapshot(4).revision());
    }

    // ---- scheduling duties driven by their own deadlines, with no pump from outside ----

    @Test void aRoundTimeoutClosesTheRoundFromItsDeadlineAlone() {
        register(1,100,0);register(2,100,0);coordinator.pump();assertEquals(2,dispatch.attempts.size());
        time.set(500);coordinator.tick();
        assertTrue(dispatch.cancelled.isEmpty(),"half the budget: the first check re-arms instead of closing");
        coordinator.tick();assertTrue(dispatch.cancelled.isEmpty());
        time.set(1000);coordinator.tick();
        assertEquals(Set.of(1L,2L),dispatch.cancelled,"the expired round closed on its re-armed deadline");
        for(long id:List.of(1L,2L)){assertEquals(0,coordinator.snapshot(id).clock().committedTick());assertTrue(coordinator.snapshot(id).status().startsWith("HELD"));}
        assertEquals(2,coordinator.pendingCount(),"cancelled jobs keep their owners until the terminal drains");
    }
    /** A lagging server: every tick takes 100 ms of wall time, so the 2 s budget runs out after 20 ticks while
     * the nominal-tick deadline would not look until tick 40. Nothing else pumps; the round must still close
     * within one tick of its wall deadline. */
    @Test void anExpiredRoundClosesWithinOneTickOfItsWallBudgetOnASlowServer() {
        var attempts=new LinkedHashMap<Long,IslandCoordinator.Attempt>();var cancelled=new ArrayList<Long>();
        var slow=new IslandCoordinator.Dispatcher() {
            long sequence;
            public int availableWorkers(){return 2-attempts.size();}
            public long nextRequestId(){return ++sequence;}
            public boolean submit(IslandCoordinator.Attempt attempt,ProcessSolveJobs.FluidIslandCommand command){attempts.put(attempt.slice().requestId(),attempt);return true;}
            public void cancel(long request){cancelled.add(request);}
        };
        var lagging=new IslandCoordinator(slow,changed->{},time::get,new IslandCoordinator.Settings(2_000_000_000L,1_500_000_000L,64,false).withJobLimit(2_000_000_000L));
        for(long id=1;id<=2;id++){var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(id,0,model.initialNitrogenCharge(1,298.15,101325,()->{}))),List.of());
            lagging.register(new IslandCoordinator.Snapshot(id,0,graph,new IslandClock.Snapshot(100,0,0,100),Optional.empty(),"READY"),model);}
        lagging.pump();assertEquals(2,attempts.size());
        int closedAt=-1;
        for(int tick=1;tick<=40&&closedAt<0;tick++) {
            time.addAndGet(100_000_000L);lagging.tick();
            if(!cancelled.isEmpty())closedAt=tick;
        }
        assertTrue(closedAt>=20&&closedAt<=21,"the expired round closed at tick "+closedAt+", its wall budget ran out at tick 20");
        assertEquals(Set.of(1L,2L),new HashSet<>(cancelled));
        for(long id=1;id<=2;id++)assertTrue(lagging.snapshot(id).status().startsWith("HELD"));
    }
    @Test void aHeldOwnerRetriesExactlyAtItsRetryDeadlineAndIsNotVisitedBefore() {
        register(1,100,0);coordinator.pump();var first=dispatch.attempts.remove(1L);dispatch.commands.remove(1L);
        coordinator.completed(first,Optional.of(new ProcessSolveJobs.FluidIslandSolveResult(Optional.empty(),"HELD: test refusal",10)));
        coordinator.pump();assertEquals(200,coordinator.snapshot(1).clock().retryAtTick());
        FluidRuntimeDiagnostics.reset();FluidRuntimeDiagnostics.ENABLED=true;
        try {
            for(int tick=1;tick<100;tick++)coordinator.tick();
            assertTrue(dispatch.attempts.isEmpty());
            assertEquals(0,FluidRuntimeDiagnostics.sample().get("islandVisits"),"nothing looks at a held owner before its retry");
            assertEquals(0,FluidRuntimeDiagnostics.sample().get("readinessPumps"));
            coordinator.tick();
            assertEquals(1,FluidRuntimeDiagnostics.sample().get("deadlinesFired"));assertEquals(1,FluidRuntimeDiagnostics.sample().get("readinessPumps"));
            // A failed solve is retried on a different problem, half the slice (IslandCoordinator.hold).
            var retry=dispatch.attempts.values().iterator().next();assertEquals(0,retry.slice().startTick());assertEquals(50,retry.slice().endTick());
        } finally {FluidRuntimeDiagnostics.ENABLED=false;FluidRuntimeDiagnostics.reset();}
    }
    private void hold(IslandCoordinator.Attempt attempt,String detail) {
        dispatch.attempts.remove(attempt.slice().requestId());dispatch.commands.remove(attempt.slice().requestId());
        coordinator.completed(attempt,Optional.of(new ProcessSolveJobs.FluidIslandSolveResult(Optional.empty(),detail,10)));
        coordinator.pump();
    }
    /** Ticks until the island's next attempt is dispatched; that attempt. */
    private Map.Entry<Integer,IslandCoordinator.Attempt> nextAttempt() {
        for(int tick=0;tick<100_000;tick++){if(!dispatch.attempts.isEmpty())return Map.entry(tick,dispatch.attempts.values().iterator().next());coordinator.tick();}
        throw new AssertionError("no retry within 100,000 ticks");
    }
    /**
     * The hold policy (IslandCoordinator.hold). A failed solve on the same committed state, slice and a fresh solver is
     * the same computation, so every hold hands the retry a fresh retained solver and a different problem: half the
     * slice, down to one tick, and at one tick a wait of cadence * 2^k ticks, at most 64 cadences. A fence, a released
     * fence or a property resume clears the wait and the count.
     */
    @Test void aHeldOwnerRetriesAFreshSolverOnHalvedSlicesAndThenWaitsLongerAtOneTick() {
        register(1,1_000_000,0);coordinator.pump();
        RetainedSolver previous=null;
        int[] slices={100,50,25,12,6,3,1,1,1,1,1,1,1,1,1};
        int[] waits={0,100,100,100,100,100,100,100,200,400,800,1600,3200,6400,6400};
        FluidRuntimeDiagnostics.reset();FluidRuntimeDiagnostics.ENABLED=true;
        try {
            for(int k=0;k<slices.length;k++) {
                var next=nextAttempt();var attempt=next.getValue();var command=dispatch.commands.get(attempt.slice().requestId());
                assertEquals(waits[k],next.getKey(),"wait before attempt "+k);
                assertEquals(slices[k],attempt.slice().endTick()-attempt.slice().startTick(),"slice of attempt "+k);
                assertNotSame(previous,command.retained(),"every retry after a hold runs on a fresh retained solver");
                previous=command.retained();
                hold(attempt,"HELD: Substep refinement exhausted: test");
            }
            assertEquals(slices.length,FluidRuntimeDiagnostics.sample().get("numericalHolds"));assertEquals(0,FluidRuntimeDiagnostics.sample().get("budgetHolds"));
            assertEquals(9,FluidRuntimeDiagnostics.sample().get("retriesDeferred"));
        } finally {FluidRuntimeDiagnostics.ENABLED=false;FluidRuntimeDiagnostics.reset();}
        // An input change clears the wait and the count: retried at once, and the next hold waits one cadence.
        long committed=coordinator.snapshot(1).clock().committedTick();
        coordinator.fence(UUID.randomUUID(),committed+10_000,List.of(1L));coordinator.pump();
        assertEquals(1,dispatch.attempts.size(),"a fence retries a waiting owner at once");
        hold(dispatch.attempts.values().iterator().next(),"HELD: Substep refinement exhausted: test");
        assertEquals(100,nextAttempt().getKey(),"the count restarted");
    }
    /**
     * An unsolvable hold (batch 2026-12-01-hold-report, plan 2a): held, no capability limit, not parked on a reproduced
     * phase hold, and at the top of the retry ladder. A parked phase hold and a capability hold are the player's, never
     * unsolvable; a missing result is not while the slice halves, nor below six holds in a row at one tick, and an
     * accepted interval or an input change (a fence) clears it.
     */
    @Test void aHoldIsUnsolvableOnlyAtTheTopOfItsRetries() {
        assertFalse(coordinator.unsolvable(99),"an unknown island");
        // A phase hold reproduced on its retry: parked, the player's to change.
        register(1,1_000_000,0);coordinator.pump();
        phaseHold(dispatch.attempts.values().iterator().next(),violation(260.12,1));
        phaseHold(nextAttempt().getValue(),violation(258.4,1));
        assertTrue(coordinator.waitsForInputs(1));assertFalse(coordinator.unsolvable(1),"a parked phase hold");
        // A capability limit, as a merge past the compound cap leaves one (MixedSetMergeTest): held from its formation.
        register(2,200,0);coordinator.pump();
        hold(dispatch.attempts.values().stream().filter(a->a.islandId()==2).findFirst().orElseThrow(),"HELD: test refusal");
        var before=coordinator.snapshot(2).graph();var event=UUID.randomUUID();coordinator.fence(event,150,List.of(2L));
        assertTrue(coordinator.aligned(event,List.of(2L)));
        repartition(coordinator,event,Set.of(2L),List.of(new IslandCoordinator.Replacement(7,before,model,"an island carries at most 2 compounds and water; test")));
        assertTrue(coordinator.snapshot(7).status().startsWith("HELD"),coordinator.snapshot(7).status());
        assertFalse(coordinator.unsolvable(7),"a capability hold");
        assertTrue(dispatch.attempts.isEmpty(),"neither dispatches");
        // Missing results in a row: 7 holds halve the slice to one tick (the 7th is the first at one tick), 5 more reach streak 6.
        register(3,1_000_000,0);coordinator.pump();
        assertFalse(coordinator.unsolvable(3),"a running island");
        for(int k=0;k<12;k++) {
            hold(nextAttempt().getValue(),"HELD: Substep refinement exhausted: test");
            assertEquals(k==11,coordinator.unsolvable(3),"after hold "+(k+1));
        }
        hold(nextAttempt().getValue(),"HELD: Substep refinement exhausted: test");
        assertTrue(coordinator.unsolvable(3),"it stays at the top");
        var attempt=nextAttempt().getValue();dispatch.finish(attempt.slice().requestId());coordinator.pump();
        assertFalse(coordinator.snapshot(3).status().startsWith("HELD"),coordinator.snapshot(3).status());
        assertFalse(coordinator.unsolvable(3),"an accepted interval clears it");
        for(int k=0;k<30&&!coordinator.unsolvable(3);k++)hold(nextAttempt().getValue(),"HELD: Substep refinement exhausted: test");
        assertTrue(coordinator.unsolvable(3),"back at the top of the ladder");
        long committed=coordinator.snapshot(3).clock().committedTick();
        coordinator.fence(UUID.randomUUID(),committed+10_000,List.of(3L));coordinator.pump();
        assertFalse(coordinator.unsolvable(3),"an input change clears it");
    }
    /**
     * A one-tick retry that takes the steps and passes of the one before is the same computation again (batch 2026-12-31-hold-17039): what reads the island waits for it no
     * longer, while the retries go on at their own waits. One that ends another way makes the island late again.
     */
    @Test void aRetryThatEndsAsTheOneBeforeIsWaitedForNoLonger() {
        var flowing=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,model.initialNitrogenCharge(1,350,150000,()->{}),PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2,0,model.initialNitrogenCharge(1,350,149000,()->{}))),List.of(new PassiveNetwork.Pipe(1,0,1,new PipeResistance.Geometry(100,.01,.000045,0))));
        coordinator.register(new IslandCoordinator.Snapshot(1,0,flowing,new IslandClock.Snapshot(1_000_000,0,0,100),Optional.empty(),"READY"),model);
        coordinator.pump();
        int[] slices={100,50,25,12,6,3,1,1,1,1},waits={0,100,100,100,100,100,100,100,200,400};
        for(int k=0;k<slices.length;k++) {
            var next=nextAttempt();var attempt=next.getValue();
            assertEquals(waits[k],next.getKey(),"wait before attempt "+k);assertEquals(slices[k],attempt.slice().endTick(),"slice of attempt "+k);
            // The last one ends a step later.
            failAfter(attempt,k==9?2:1);
            assertEquals(k==7||k==8,coordinator.unsolvable(1),"after hold "+(k+1));
            assertEquals(k==7||k==8,coordinator.through(1,1000),"what reads it runs on, after hold "+(k+1));
        }
    }
    /** Solves {@code attempt} until {@code steps} steps are accepted, fails it there and closes it held. */
    private void failAfter(IslandCoordinator.Attempt attempt,int steps) {
        var command=dispatch.commands.get(attempt.slice().requestId());var solver=command.retained();double step=command.durationSeconds()/8;
        assertThrows(IllegalStateException.class,()->solver.solve(model,command.snapshot(),command.durationSeconds(),new PassiveIntervalSolver.Settings(step,step,command.settings().maximumAttempts()),
                ()->{if(solver.tally().line().contains("steps_accepted="+steps+" "))throw new IllegalStateException("cut");}));
        hold(attempt,"HELD: Substep refinement exhausted: test");
    }
    /** A held job says nothing of the island's cost: only solved slices lengthen its cadence, whose multiples are the retries' waits (batch 2026-12-31-hold-17039). */
    @Test void aHeldJobLeavesTheCadence() {
        var adaptive=new IslandCoordinator(dispatch,publications::add,time::get,new IslandCoordinator.Settings(1000,750,64,true));
        var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,model.initialNitrogenCharge(1,298.15,101325,()->{}))),List.of());
        adaptive.register(new IslandCoordinator.Snapshot(1,0,graph,new IslandClock.Snapshot(1_000_000,0,0,100),Optional.empty(),"READY"),model);
        adaptive.pump();
        for(int k=0;k<9;k++) {
            boolean solved=k>=6;
            for(int tick=0;tick<1000&&dispatch.attempts.isEmpty();tick++)adaptive.tick();
            var attempt=dispatch.attempts.values().iterator().next();var command=dispatch.commands.remove(attempt.slice().requestId());dispatch.attempts.remove(attempt.slice().requestId());
            var candidate=solved?Optional.of(new PassiveIntervalSolver(model).solve(command.snapshot(),command.durationSeconds(),command.settings(),()->{})):Optional.<PassiveIntervalSolver.Result>empty();
            adaptive.completed(attempt,Optional.of(new ProcessSolveJobs.FluidIslandSolveResult(candidate,solved?"FULL":"HELD: Substep refinement exhausted: test",900,900,Optional.empty())));
            adaptive.pump();
            assertEquals(k<8?100:125,adaptive.observe(1).clock().cadenceTicks(),"after job "+(k+1));
        }
    }
    /** The retry of a job the limit cut off runs the whole ticks that job had passed, on a fresh solver that starts at the smallest step it had accepted; where it had accepted none, half the slice. */
    @Test void theRetryOfACutOffJobRunsWhatItHadPassed() {
        var flowing=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,model.initialNitrogenCharge(1,350,150000,()->{}),PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2,0,model.initialNitrogenCharge(1,350,149000,()->{}))),List.of(new PassiveNetwork.Pipe(1,0,1,new PipeResistance.Geometry(100,.01,.000045,0))));
        coordinator.register(new IslandCoordinator.Snapshot(1,0,flowing,new IslandClock.Snapshot(1_000,0,0,100),Optional.empty(),"READY"),model);
        coordinator.pump();var first=dispatch.attempts.values().iterator().next();var solver=dispatch.commands.get(first.slice().requestId()).retained();
        FluidRuntimeDiagnostics.reset();FluidRuntimeDiagnostics.ENABLED=true;
        try {
            var command=dispatch.commands.get(first.slice().requestId());
            var small=new PassiveIntervalSolver.Settings(.25,command.settings().maximumStep(),command.settings().maximumAttempts());
            assertThrows(IllegalStateException.class,()->solver.solve(model,command.snapshot(),command.durationSeconds(),small,()->{if(solver.tally().line().contains("steps_accepted=1 "))throw new IllegalStateException("cut");}));
            var cuts=new ArrayList<String>();coordinator.onCutOff((island,slice,done,sets)->cuts.add(done));
            hold(first,ProcessSolveJobs.WORK_LIMIT);assertEquals(1,cuts.size(),"the cut-off is told");
            var retry=nextAttempt();assertEquals(.25,dispatch.commands.get(retry.getValue().slice().requestId()).retained().startsAt());assertEquals(100,retry.getKey());assertEquals(5,retry.getValue().slice().endTick(),"0.25 s of 5 s");
            assertNotSame(solver,dispatch.commands.get(retry.getValue().slice().requestId()).retained());
            assertEquals(1,FluidRuntimeDiagnostics.sample().get("budgetHolds"));
            // That retry stalled before its first step ended: half of it.
            hold(retry.getValue(),ProcessSolveJobs.WALL_DEADLINE);
            assertEquals(2,nextAttempt().getValue().slice().endTick());
        } finally {FluidRuntimeDiagnostics.ENABLED=false;FluidRuntimeDiagnostics.reset();}
    }
    @Test void thePerTickDispatchBudgetResumesOnTheNextTickWithoutPolling() {
        var budgeted=new IslandCoordinator(dispatch,publications::add,time::get,new IslandCoordinator.Settings(1000,750,2,false));
        dispatch.capacity=10;var order=new ArrayList<Long>();
        for(long id=1;id<=5;id++){var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(id,0,model.initialNitrogenCharge(1,298.15,101325,()->{}))),List.of());
            budgeted.register(new IslandCoordinator.Snapshot(id,0,graph,new IslandClock.Snapshot(100,0,0,100),Optional.empty(),"READY"),model);}
        Runnable completeAll=()->{
            for(long request:List.copyOf(dispatch.attempts.keySet())) {
                var attempt=dispatch.attempts.remove(request);var command=dispatch.commands.remove(request);order.add(attempt.islandId());
                var result=new PassiveIntervalSolver(model).solve(command.snapshot(),command.durationSeconds(),command.settings(),()->{});
                budgeted.completed(attempt,Optional.of(new ProcessSolveJobs.FluidIslandSolveResult(Optional.of(result),"FULL",10)));
            }
            budgeted.pump();
        };
        budgeted.pump();assertEquals(2,dispatch.attempts.size());
        completeAll.run();assertTrue(dispatch.attempts.isEmpty(),"the tick's dispatch budget is spent, so the completion pump dispatches nothing");
        budgeted.pumpIfUseful();assertTrue(dispatch.attempts.isEmpty());
        budgeted.tick();assertEquals(2,dispatch.attempts.size(),"the next tick resets the budget and the ready owners go out");
        completeAll.run();budgeted.tick();assertEquals(1,dispatch.attempts.size());completeAll.run();
        assertEquals(List.of(1L,2L,3L,4L,5L),order,"registration order is kept across the budget boundary");
    }
    @Test void theAllocatorShrinkIsObservedExactlyAtItsDeadlineWithNoOtherActivity() {
        long[] epoch={0};var allocator=new com.wormzjl.icheme.runtime.WorkerAllocation.Demand(8);int[] limit={1};var observed=new ArrayList<long[]>();
        var attempts=new LinkedHashMap<Long,IslandCoordinator.Attempt>();var commands=new HashMap<Long,ProcessSolveJobs.FluidIslandCommand>();
        var elastic=new IslandCoordinator.Dispatcher() {
            long sequence;
            @Override public void demand(int eligible){limit[0]=allocator.observe(eligible+attempts.size(),epoch[0]);observed.add(new long[]{epoch[0],limit[0]});}
            @Override public long demandShrinkDelay(){long due=allocator.shrinkTick();return due<0?-1:due-epoch[0];}
            public int availableWorkers(){return limit[0]-attempts.size();}
            public long nextRequestId(){return ++sequence;}
            public boolean submit(IslandCoordinator.Attempt attempt,ProcessSolveJobs.FluidIslandCommand command){attempts.put(attempt.slice().requestId(),attempt);commands.put(attempt.slice().requestId(),command);return true;}
            public void cancel(long request){}
        };
        // A shared epoch: the owner advances it before each tick, as the world does.
        var shared=new IslandCoordinator(elastic,changed->{},time::get,new IslandCoordinator.Settings(1000,750,64,false),()->epoch[0]);
        for(long id=1;id<=3;id++){var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(id,0,model.initialNitrogenCharge(1,298.15,101325,()->{}))),List.of());
            shared.register(new IslandCoordinator.Snapshot(id,0,graph,new IslandClock.Snapshot(100,0,0,100),Optional.empty(),"READY"),model);}
        shared.pump();assertEquals(3,limit[0]);assertEquals(3,attempts.size());
        for(long request:List.copyOf(attempts.keySet())) {
            var attempt=attempts.remove(request);var command=commands.remove(request);var result=new PassiveIntervalSolver(model).solve(command.snapshot(),command.durationSeconds(),command.settings(),()->{});
            shared.completed(attempt,Optional.of(new ProcessSolveJobs.FluidIslandSolveResult(Optional.of(result),"FULL",10)));
        }
        // Park all three owners on an event so nothing but the allocator deadline can wake the coordinator.
        shared.fence(UUID.randomUUID(),100,List.of(1L,2L,3L));shared.pump();
        assertEquals(3,limit[0]);assertEquals(200,allocator.shrinkTick(),"lower demand observed at epoch 0");
        int before=observed.size();
        for(epoch[0]=1;epoch[0]<200;epoch[0]++)shared.tick();
        assertEquals(before,observed.size(),"no demand observation before the shrink deadline");assertEquals(3,limit[0]);
        shared.tick();assertEquals(200,epoch[0]);
        assertEquals(before+1,observed.size());assertEquals(1,limit[0],"the shrink applied exactly at its deadline");
        assertEquals(-1,allocator.shrinkTick());assertEquals(Long.MAX_VALUE,shared.nextDue());
    }
    /** A phase hold (D21 option C): a third fluid phase, a capability limit (the interim ice hold it replaced is gone, WP4). */
    private static com.wormzjl.icheme.science.fluid.thermo.ThermoHold violation(double value,long node) {
        return new com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.UnsupportedPhases("icheme:tjl20_methane_nitrogen",value,101325,
                com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.UnsupportedPhases.Kind.THREE_PHASES,"a third fluid phase is indicated").at(node);
    }
    private void phaseHold(IslandCoordinator.Attempt attempt,com.wormzjl.icheme.science.fluid.thermo.ThermoHold v) {
        dispatch.attempts.remove(attempt.slice().requestId());dispatch.commands.remove(attempt.slice().requestId());
        coordinator.completed(attempt,Optional.of(new ProcessSolveJobs.FluidIslandSolveResult(Optional.empty(),ProcessSolveJobs.PHASE_HOLD+v.getMessage(),10,-1,
                Optional.of(v))));
        coordinator.pump();
    }
    /**
     * F4, T4 (a phase hold since leaving a data range holds nothing, owner rule of 2026-10-16): a phase hold is
     * retried once on a fresh solver (and the halved slice of every hold); when the retry reproduces the same hold - kind
     * and node - no retry on the back-off ladder can pass it, so the island waits for an input change and dispatches nothing. The status line is the dedicated one and the
     * world is told once. A fence (an edit) wakes it at once.
     */
    @Test void aReproducedPhaseHoldWaitsForAnInputChangeInsteadOfTheLadder() {
        var warned=new ArrayList<String>();
        coordinator.onPhaseHold((island,v,where,parked)->warned.add(island+" "+v.reasonKey()+" "+where+" "+parked));
        coordinator.nodeNames(id->"tank at "+id+", 64, 0");
        register(1,1_000_000,0);coordinator.pump();
        FluidRuntimeDiagnostics.reset();FluidRuntimeDiagnostics.ENABLED=true;
        try {
            var first=dispatch.attempts.values().iterator().next();var firstSolver=dispatch.commands.get(first.slice().requestId()).retained();
            phaseHold(first,violation(260.12,1));
            var status=coordinator.snapshot(1).status();
            assertEquals("HELD (phases): a further fluid phase, which the network does not carry at 260.12 K, 101325 Pa in tank at 1, 64, 0 (package icheme:tjl20_methane_nitrogen)",status);
            assertFalse(coordinator.waitsForInputs(1),"the first phase hold is retried");
            var retry=nextAttempt();assertEquals(100,retry.getKey(),"the retry comes a cadence later");
            assertEquals(50,retry.getValue().slice().endTick()-retry.getValue().slice().startTick(),"on the halved slice every hold gives");
            assertNotSame(firstSolver,dispatch.commands.get(retry.getValue().slice().requestId()).retained(),"on a fresh solver");
            phaseHold(retry.getValue(),violation(258.4,1));
            assertTrue(coordinator.waitsForInputs(1),"the retry reproduced it: the island waits for its inputs");
            assertTrue(coordinator.snapshot(1).status().startsWith("HELD (phases): a further fluid phase, which the network does not carry at 258.40 K, 101325 Pa in tank at 1, 64, 0"),coordinator.snapshot(1).status());
            assertTrue(coordinator.snapshot(1).status().endsWith("the retry failed the same way, so the island waits for a change to its network"));
            assertEquals(Long.MAX_VALUE,coordinator.snapshot(1).clock().retryAtTick());
            for(int tick=0;tick<1000;tick++)coordinator.tick();
            assertTrue(dispatch.attempts.isEmpty(),"no further dispatch for 1,000 ticks");
            assertEquals(Long.MAX_VALUE,coordinator.nextDue(),"and no deadline at all");
            // The wait is the clock's (no retry tick), so a saved island that waits for its inputs still waits after a load.
            var restored=new IslandCoordinator(dispatch,publications::add,time::get,new IslandCoordinator.Settings(1000,750,64,false));
            restored.register(coordinator.snapshot(1),model);
            for(int tick=0;tick<200;tick++)restored.tick();
            assertTrue(dispatch.attempts.isEmpty(),"a restored waiting island dispatches nothing");restored.stop();
            assertEquals(1,warned.size(),"one warning for the hold, not one per attempt: "+warned);
            assertEquals("1 phase-hold: phases THREE_PHASES tank at 1, 64, 0 false",warned.getFirst());
            assertEquals(2,FluidRuntimeDiagnostics.sample().get("numericalHolds"));assertEquals(1,FluidRuntimeDiagnostics.sample().get("phaseHolds"));
            assertEquals(0,FluidRuntimeDiagnostics.sample().get("retriesDeferred"));
        } finally {FluidRuntimeDiagnostics.ENABLED=false;FluidRuntimeDiagnostics.reset();}
        // An input change (here a fence, which is how an edit reaches the island) wakes it at once.
        long committed=coordinator.snapshot(1).clock().committedTick();
        coordinator.fence(UUID.randomUUID(),committed+10_000,List.of(1L));coordinator.pump();
        assertEquals(1,dispatch.attempts.size(),"an input change retries the waiting island at once");
        assertFalse(coordinator.waitsForInputs(1));
        // The same hold after the wake is a new episode: retried once again, and logged again only after the rate limit.
        phaseHold(dispatch.attempts.values().iterator().next(),violation(258.4,1));
        assertFalse(coordinator.waitsForInputs(1));assertEquals(1,warned.size(),"the same island and hold within five minutes is not logged again");
    }
    /** A different hold on the retry - another node, another kind - is not a reproduction: the ladder goes on. */
    @Test void aDifferentHoldOnTheRetryKeepsTheLadder() {
        register(1,1_000_000,0);coordinator.pump();
        phaseHold(dispatch.attempts.values().iterator().next(),violation(260.12,1));
        phaseHold(nextAttempt().getValue(),violation(260.12,2));
        assertFalse(coordinator.waitsForInputs(1));
        assertEquals(100,nextAttempt().getKey(),"retried on the ladder");
    }
}
