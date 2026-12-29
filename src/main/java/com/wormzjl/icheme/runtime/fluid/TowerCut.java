package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.network.TowerLaws;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator;
import java.util.*;
import java.util.function.LongFunction;

/**
 * A cooling tower's makeup and blowdown (steam generation batch, plan section 3.8; WP7, mechanism M2, the main thread's
 * decision of 2026-12-08). The tower's four hidden port devices ({@link TowerUnit}) are fixed nodes of the islands they meet:
 * the makeup's void ({@code makeupIn}) on the player's makeup line, the makeup's generator ({@code makeupGive}) and the
 * blowdown's void ({@code blowdownTake}) on the basin's island, the blowdown's generator ({@code blowdownOut}) on the player's
 * blowdown line. Each account is written by one island and by the unit's cycle (the boiler's rule, {@link BoilerCut}):
 * <ul>
 * <li>the cycle runs every {@link #CYCLE_TICKS} of committed online time on the boiler's grid, once every port's island has
 * booked through its tick; every port island ends its slices at the cycle ticks and starts none past a cycle that has not
 * run, so the accounts and the basin's sample are read exactly at the tick;</li>
 * <li>it moves the MAKEUP account whole into GIVE and the BLOWDOWN account whole into OUT, then decides the makeup (the level
 * law, with no bound of its own, on the basin and the water in transit in GIVE) and the blowdown (the salts law) on the basin's
 * state at the tick ({@link TowerControls}), paired with what the makeup gave and the blowdown took since the last decision;</li>
 * <li>a void takes its rate in force; a generator gives what the last cycle credited to its account, at that credit's makeup,
 * while the account keeps {@link #LEAST_HELD} to {@link #MOST_HELD} cycles of it ({@link #outflow}, {@link #give}: every cut
 * unit's outlet law), never more than it holds;</li>
 * <li>after the cycle each port is asked whether it may stand as it is ({@link IslandCoordinator#portPlanned}), so a steady
 * tower's lines rest.</li>
 * </ul>
 * BLOWDOWN_HELD: the OUT account holds more than {@link #HELD_CYCLES} cycles of the blowdown's most (the line takes less than
 * the tower gives); the blowdown then stops. GIVE above {@link #HELD_CYCLES} cycles of the makeup's plan in force, at least the
 * steady makeup, stops the makeup. Arithmetic on the server thread; the accounts are facts, the cycle's state state;
 * the schedule and the bookings are {@link UnitCut}'s.
 */
public final class TowerCut extends UnitCut {
    /**
     * The ports' pressures, Pa absolute [cand]: the makeup's void below what a pumped line or a header stands at, so a line
     * delivers into it; the generators above the basin's and an outfall's, so their valves alone set the rate.
     */
    public static final double VOID_PRESSURE=.8e5,GENERATOR_PRESSURE=5e5;
    /**
     * A give account above this many cycles of what fills it, one more than an outlet keeps, stops that stream: OUT, of the
     * most blowdown, stops the blowdown (BLOWDOWN_HELD); GIVE, of the makeup's plan in force and at least the steady makeup, stops the makeup (batch review F2;
     * batch 2026-12-10-test-world-utilities, WP1).
     */
    public static final double HELD_CYCLES=MOST_HELD+1;

    /** Whether {@code r} is a cooling tower: a vessel with tower facts. */
    public static boolean tower(WorldTopologyLedger.Registration r){return r!=null&&r.device().kind()==TopologyCompiler.Kind.RESERVOIR&&r.spec().tower()!=null;}

    private final int water,hardness,dissolved,salt,hydrolysable;
    private final TowerControls controls=new TowerControls();

    /** One tower's run (state). */
    private static final class Run {
        final long unit;long nextCycle;
        double makeup,blowdown,given,taken;
        /** The GIVE and OUT accounts' mass as the last cycle left them, kg, and the last credit to each (null for none yet). */
        double giveBasis,outBasis;DesalterUnit.Held giveCredit,outCredit;
        /** The basin's state at the last cycle tick its island booked through (engine state; the decided one is saved). */
        TowerControls.Sample sample;
        /** Whether the makeup's void meets a line (its island holds a pipe); without one the level is the player's. */
        boolean makeupLine;
        Set<EquipmentAlarm> alarms=Set.of();
        Run(long unit,long nextCycle){this.unit=unit;this.nextCycle=nextCycle;}
    }
    private final Map<Long,Run> runs=new TreeMap<>();
    private long crossed;

    public TowerCut(WorldTopologyLedger topology,IslandCoordinator coordinator,LongFunction<Long> owner,FluidThermodynamics world) {
        super("tower",topology,coordinator,owner,world);
        water=axis.indexOf(CubicPhaseEvaluator.WATER);
        hardness=tags.indexOf("hardness");dissolved=tags.indexOf("dissolved_salts");salt=tags.indexOf("salt");hydrolysable=tags.indexOf("hydrolysable_chloride");
    }
    /** Bookings of a port island that ended past a cycle that had not run (decision D A keeps it 0). */
    public long crossed(){return crossed;}
    /** Tower {@code id}'s alarms at its last decision. */
    public Set<EquipmentAlarm> alarms(long id){var r=runs.get(id);return r==null?Set.of():r.alarms;}
    /** Tower {@code id}'s basin sample at its last decision, or null. */
    public TowerControls.Sample sample(long id){return controls.last(id);}
    /** Tower {@code id}'s makeup and blowdown rates in force, kg/s ({@code [makeup, blowdown]}), or null for a tower with no run. */
    public double[] rates(long id){var r=runs.get(id);return r==null?null:new double[]{r.makeup,r.blowdown};}
    /** What a controller plans for a tower's blowdown target, kg/kg (steam generation batch, WP8 after WP7); NaN for none. */
    @FunctionalInterface public interface Plans{double tds(long id);}
    private static final Plans NO_PLANS=id->Double.NaN;
    private Plans controlPlans=NO_PLANS;
    /** Where the blowdown law reads a controller's plan ({@code FluidWorldAuthority}: the set point handle TOWER_TDS). */
    public void controlPlans(Plans value){controlPlans=java.util.Objects.requireNonNull(value);}
    /**
     * Tower {@code id}'s blowdown target in force, kg/kg: a plan above 0 inside {@link TowerLaws#TDS_MIN} to
     * {@link TowerLaws#TDS_MAX}, else its facts' ({@link FluidDeviceSpec#towerTarget}). A plan moves the cycle's target, never
     * the saved one.
     */
    public static double tdsSet(Plans plans,long id,FluidDeviceSpec spec){double t=plans.tds(id);return t>0?Math.clamp(t,TowerLaws.TDS_MIN,TowerLaws.TDS_MAX):spec.towerTarget();}
    /** The target a controller holds tower {@code id} at, kg/kg, or null where no plan stands (the page's line). */
    public Double held(long id){return held(controlPlans,id);}
    /** As {@link #held(long)}, with {@code plans}. */
    public static Double held(Plans plans,long id){double t=plans.tds(id);return t>0?Math.clamp(t,TowerLaws.TDS_MIN,TowerLaws.TDS_MAX):null;}

    // ---------------- runs ----------------

    private Run run(long tower) {
        var r=runs.get(tower);if(r!=null)return r;
        var u=topology.tower(tower);var s=u==null?null:u.state();
        if(s==null)r=new Run(tower,PortAccounts.cycleAfter(coordinator.now()));
        else {r=new Run(tower,PortAccounts.cycleAt(s.nextCycle()));r.makeup=s.makeup();r.blowdown=s.blowdown();r.given=s.given();r.taken=s.taken();r.giveBasis=s.giveBasis();r.outBasis=s.outBasis();r.giveCredit=listed(s.giveCredit());r.outCredit=listed(s.outCredit());controls.restore(tower,s.sample());}
        runs.put(tower,r);return r;
    }
    /** A saved credit on the world list, or null (another list: none known). */
    private DesalterUnit.Held listed(DesalterUnit.Held credit){return credit!=null&&credit.account().moles().length==axis.size()?credit:null;}
    private void save(Run r) {
        var u=topology.tower(r.unit);if(u==null)return;
        topology.tower(u.withState(new TowerUnit.State(r.nextCycle,r.makeup,r.blowdown,controls.last(r.unit),r.given,r.taken,r.giveBasis,r.outBasis,r.giveCredit,r.outCredit)));
    }

    // ---------------- reads ----------------

    private double tag(double[][] kg,int tag,int component){return tag<0||component<0?0:Math.max(0,kg[tag][component]);}
    /** The dissolved solids a tag set holds on its water, kg ({@link TowerLaws#tds}). */
    private double tds(double[][] kg,int component){return TowerLaws.tds(tag(kg,hardness,component),tag(kg,dissolved,component),tag(kg,salt,component),tag(kg,hydrolysable,component));}
    /**
     * The basin's state at tick {@code tick} from its node on an island of {@code model}. A resting island advances its nodes'
     * inventories and keeps their solved states ({@link IslandCertificate}), so the water the inventory gained or lost since is
     * read off the inventory, at the state's density. Read from the state alone, the level stood still through a rest and then
     * dropped by all of it in one cycle, which the level law took for an outflow (batch 2026-12-23-tower-rest).
     */
    private TowerControls.Sample sample(PassiveNetwork.Reservoir node,FluidThermodynamics model,long tick) {
        var state=node.state();double volume=Math.max(0,state.liquidSlotVolume())+Math.max(0,state.aqueousSlotVolume());
        double liquid=model.liquidMass(state);int w=model.components().indexOf(CubicPhaseEvaluator.WATER);
        double waterKg=w<0?0:(state.liquidAmountsView()[w]+state.aqueousAmounts()[w])*model.molecularWeights()[w];
        double density=volume>0&&liquid>0?liquid/volume:0,rested=w<0?0:(node.inventory().moles()[w]-PhaseLayout.totalAmounts(state)[w])*model.molecularWeights()[w];
        if(density>0){volume=Math.max(0,volume+rested/density);waterKg=Math.max(0,waterKg+rested);}
        var held=node.inventory().tags();double salts=held==null||w<0?0:tds(held.kg(),w);
        return new TowerControls.Sample(tick,time.seconds(tick),volume,waterKg,salts,density);
    }

    // ---------------- the islands' ports ----------------

    @Override long unitAt(long node){var u=unitOf(node);return u==null?0:u.id();}
    @Override boolean cycledThrough(long unit,long tick){return run(unit).nextCycle>tick;}
    @Override long cycleDue(long unit){return run(unit).nextCycle;}
    @Override PortPlan plan(long island,PassiveNetwork graph,PassiveNetwork.Reservoir node,IslandClock.Slice slice) {
        var u=unitOf(node.id());var run=run(u.id());
        if(node.id()==u.makeupIn())run.makeupLine=!graph.pipes().isEmpty();
        var plan=planned(island,node,u,run,slice.seconds(time));
        coordinator.portRead(island,node.id(),plan.massTarget());
        return plan;
    }
    /** The plan of port {@code node} of tower {@code u} over {@code seconds}, its cycles run through there. */
    private PortPlan planned(long island,PassiveNetwork.Reservoir node,TowerUnit u,Run run,double seconds) {
        long id=node.id();boolean live=tower(topology.active().get(u.id()));
        if(!u.gives(id)){double rate=!live?0:id==u.makeupIn()?run.makeup:run.blowdown;return new PortPlan(id,id,Double.isFinite(rate)&&rate>0?rate:0,0,null);}
        if(!live)return PortAccounts.idle(node,id);
        boolean give=id==u.makeupGive();var held=contents(u.held(u.account(id)));
        var credit=give?run.giveCredit:run.outCredit;var made=credit==null?null:contents(credit);
        double basis=give?run.giveBasis:run.outBasis,credited=made==null?0:mass(made.moles());if(!(basis>0))basis=mass(held.moles());
        return give(island,node,id,held,made,()->null,seconds,outflow(basis,credited,credited),true);
    }
    /** The compounds port node {@code node} may give, for its island's list: Water, and those its account holds. */
    public Set<String> compounds(long node) {
        var u=unitOf(node);if(u==null||!u.gives(node))return Set.of();
        var found=new TreeSet<String>();found.add(CubicPhaseEvaluator.WATER);
        var held=u.held(u.account(node)).account().moles();for(int i=0;i<held.length;i++)if(held[i]>0)found.add(axis.get(i));
        return found;
    }
    /** Whether {@code node} is a tower's port node. */
    public boolean holds(long node){return unitOf(node)!=null;}
    /** What the island's tower ports took and gave over {@code start} to {@code end}, and the basin's state at a cycle tick. */
    @Override public void booked(long island,PassiveNetwork graph,long start,long end,PassiveIntervalSolver.Result result) {
        if(end<=start)return;
        for(var t:transfers(island,result))credit(t);
        // A booking past a cycle that has not run (none: inputThrough, ready and replayThrough end every one at the tick).
        for(var node:graph.reservoirs()){var u=unitOf(node.id());if(u!=null&&end>run(u.id()).nextCycle){crossed++;IChemE.LOGGER.error("tower status=CROSSED unit={} island={} start={} end={} cycle={}",u.id(),island,start,end,run(u.id()).nextCycle);break;}}
        // The basin's state at its cycle tick: its island's slices end there.
        var reservoirs=result.graph().reservoirs();
        for(var node:reservoirs) {
            var u=unitOf(node.id());if(u==null||node.id()!=u.makeupGive())continue;
            var run=run(u.id());if(end<run.nextCycle)continue;
            for(var basin:reservoirs)if(basin.id()==u.id()){run.sample=sample(basin,coordinator.model(island),end);break;}
        }
    }
    /** Books one port's transfer into its account: a void's arrival, a generator's gift. */
    private void credit(Transfer t) {
        long port=t.node();var u=unitOf(port);var account=u.account(port);var run=run(u.id());
        var s=settle(u.id(),account,u.gives(port),u.held(account),t);
        if(port==u.blowdownTake()&&s.in().tags()!=null)run.taken+=tds(s.in().tags().kg(),water);
        // The level law pairs the basin's change with the makeup's net flow: what it gave less what flowed back.
        if(port==u.makeupGive())run.given+=mass(s.out().moles())-(s.in()==null?0:mass(s.in().moles()));
        topology.tower(u.with(account,s.held()));
        // What the makeup gave and the blowdown took since the last decision is state: a save between cycles keeps it.
        if(port==u.makeupGive()||port==u.blowdownTake())save(run);
    }

    // ---------------- the cycle ----------------

    @Override public void decide() {
        long now=coordinator.now();
        for(var r:List.copyOf(runs.values())) {
            if(runs.get(r.unit)!=r)continue;
            var u=topology.tower(r.unit);
            if(u==null||!tower(topology.active().get(r.unit))){retire(r.unit);continue;}
            while(r.nextCycle<=now&&portsThrough(u,r.nextCycle)){long tick=r.nextCycle;cycle(r,tick);r.nextCycle+=CYCLE_TICKS;save(r);u=topology.tower(r.unit);moved(u,r,tick);}
        }
        coordinator.flushPortWakes();
    }
    private boolean portsThrough(TowerUnit u,long tick) {
        for(long port:u.ports()){Long island=owner.apply(port);if(island!=null&&!coordinator.through(island,tick))return false;}
        return true;
    }
    /**
     * After the cycle at {@code tick}, each port's island whose plan the cycle moved solves against it from the tick
     * ({@link IslandCoordinator#portPlanned}); the others keep replaying. A tower that waited for a held basin runs its
     * missed cycles at one tick, so the wakes act after each of them. Every port island is re-weighed: its replay may now
     * reach the next cycle.
     */
    private void moved(TowerUnit u,Run r,long tick) {
        double cycle=time.seconds(CYCLE_TICKS);
        for(long port:u.ports()) {
            Long island=owner.apply(port);if(island!=null)coordinator.portPlanned(island,port,false,tick,node->planned(island,node,u,r,cycle));
        }
        // Before the next cycle's wait, which materialises a certified port island through its tick: on its old plan otherwise.
        coordinator.flushPortWakes();
        reconsider(u);
    }
    private void cycle(Run r,long tick) {
        var u=topology.tower(r.unit);var spec=topology.active().get(r.unit).spec();var tower=spec.tower();
        if(!u.held(TowerUnit.Account.MAKEUP).empty())r.giveCredit=u.held(TowerUnit.Account.MAKEUP);if(!u.held(TowerUnit.Account.BLOWDOWN).empty())r.outCredit=u.held(TowerUnit.Account.BLOWDOWN);
        u=move(u,TowerUnit.Account.MAKEUP,TowerUnit.Account.GIVE);u=move(u,TowerUnit.Account.BLOWDOWN,TowerUnit.Account.OUT);topology.tower(u);
        r.giveBasis=mass(u.held(TowerUnit.Account.GIVE).account().moles());r.outBasis=mass(u.held(TowerUnit.Account.OUT).account().moles());
        // The give accounts' bound (batch review F2), one rule for both and before the sample test, so it also holds while the
        // basin's island is held, parked or suspended: a give account above HELD_CYCLES cycles of what fills it stops the
        // stream that fills it. OUT's measure is the most blowdown. The makeup has no most (batch 2026-12-10-test-world-utilities,
        // WP1): GIVE's measure is the makeup's plan in force over the cycle that filled it, at least the tower's steady makeup
        // (TowerLaws.steadyMakeup), so the bound is never 0 while the basin sits at its level. A filling basin's plan is large
        // and its GIVE may hold that much; a stopped makeup's plan is 0, and GIVE then stands on the steady makeup's bound.
        double cycle=time.seconds(CYCLE_TICKS);
        boolean makeupHeld=held(r.giveBasis,Math.max(r.makeup,TowerLaws.steadyMakeup(tower)),cycle),blowdownHeld=held(r.outBasis,TowerLaws.mostBlowdown(tower),cycle);
        if(makeupHeld)r.makeup=0;if(blowdownHeld)r.blowdown=0;
        var sample=r.sample;var last=controls.last(r.unit);
        // A decision needs the basin's state at this tick: its island held or gone, the other rates in force stand.
        if(sample==null||sample.tick()!=tick||last!=null&&last.tick()>=tick)return;
        double density=sample.density()>0?sample.density():1000;
        // The makeup's water in transit at the tick: GIVE after the move, on its way into the basin.
        var d=controls.decide(r.unit,tower,tdsSet(controlPlans,r.unit,spec),sample,new TowerControls.Booked(r.given/density,r.taken,r.giveBasis/density),r.makeup,r.blowdown,cycle,r.makeupLine,blowdownHeld);
        r.makeup=makeupHeld?0:d.makeup();r.blowdown=d.blowdown();r.alarms=d.alarms();r.given=0;r.taken=0;
    }
    /** Whether a give account holding {@code kg} stops the stream that fills it: above {@link #HELD_CYCLES} cycles of {@code rate} kg/s. */
    private static boolean held(double kg,double rate,double cycle){return kg>HELD_CYCLES*cycle*rate;}
    /** Moves account {@code from} whole into account {@code to}. */
    private TowerUnit move(TowerUnit u,TowerUnit.Account from,TowerUnit.Account to) {
        var a=u.held(from);if(a.empty())return u;var b=u.held(to);
        var moles=b.account().moles();var add=a.account().moles();for(int i=0;i<moles.length;i++)moles[i]+=add[i];
        AccountTags kept=null;
        if(tagged()&&(a.tags()!=null||b.tags()!=null))kept=AccountTags.of(tagsOf(b).plus(tagsOf(a)),b.tags()!=null?b.tags():a.tags(),tags);
        var sum=new DesalterUnit.Held(new Account(moles,b.account().energy()+a.account().energy()),b.solids().plus(a.solids()),kept);
        return u.with(to,sum).with(from,DesalterUnit.Held.empty(moles.length));
    }
    /** Units registered but not yet in the ledger, by port: the islands {@code placeTower}'s event compiles see them. */
    private final Map<Long,TowerUnit> staged=new HashMap<>();
    /** The unit port {@code port} is one of: the ledger's, else a staged one; null for none. */
    private TowerUnit unitOf(long port){var u=topology.towerOf(port);return u!=null?u:staged.isEmpty()?null:staged.get(port);}
    /**
     * Stages tower {@code unit} before the event that registers its ports: the islands that event compiles end their slices
     * at its cycles from their first schedule. {@link #install} then puts it in the ledger.
     */
    public void stage(TowerUnit unit){for(long port:unit.ports())staged.put(port,unit);}
    /**
     * Installs or replaces tower {@code unit}: each island that holds one of its ports is weighed again, since its slices
     * now end at the unit's cycle ticks ({@link #inputThrough}) and wait for its cycles ({@link #ready}).
     */
    public void install(TowerUnit unit) {
        var before=topology.tower(unit.id());
        topology.tower(unit);for(long port:unit.ports())staged.remove(port,unit);
        reconsider(unit);if(before!=null)reconsider(before);
    }
    private void reconsider(TowerUnit u){for(long port:u.ports()){Long island=owner.apply(port);if(island!=null)coordinator.reconsiderShaftInput(island);}}
    /** A tower no longer registered leaves with its accounts, booked as destroyed; an island still holding a port is weighed again. */
    private void retire(long id){var u=topology.tower(id);topology.removeTower(id);controls.forget(id);runs.remove(id);if(u!=null)reconsider(u);}
}
