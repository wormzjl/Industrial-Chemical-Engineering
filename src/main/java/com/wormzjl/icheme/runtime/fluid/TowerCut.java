package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.network.TowerLaws;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator;
import java.util.*;
import java.util.function.Consumer;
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
 * <li>a void takes its rate in force; a generator gives what its account holds over the time left to the next cycle, at the
 * account's composition and energy per mole, never more than it holds.</li>
 * </ul>
 * BLOWDOWN_HELD: the OUT account holds more than {@link #HELD_CYCLES} cycles of the blowdown's most (the line takes less than
 * the tower gives); the blowdown then stops. GIVE above {@link #HELD_CYCLES} cycles of the makeup's plan in force, at least the
 * steady makeup, stops the makeup. Arithmetic on the server thread; the accounts are facts, the cycle's state state.
 */
public final class TowerCut implements IslandCoordinator.Ports {
    static final int CYCLE_TICKS=PortAccounts.CYCLE_TICKS;
    static final double TRACE_KG=DesalterCut.TRACE_KG;
    /** A port plan's input moves its island only past this share of the larger value ({@code BoilerCut}'s, the valves'). */
    static final double DEADBAND=DesalterCut.DEADBAND;
    /**
     * The ports' pressures, Pa absolute [cand]: the makeup's void below what a pumped line or a header stands at, so a line
     * delivers into it; the generators above the basin's and an outfall's, so their valves alone set the rate.
     */
    public static final double VOID_PRESSURE=.8e5,GENERATOR_PRESSURE=5e5;
    /**
     * A give account above this many cycles of what fills it stops that stream: OUT, of the most blowdown, stops the blowdown
     * (BLOWDOWN_HELD); GIVE, of the makeup's plan in force and at least the steady makeup, stops the makeup (batch review F2;
     * batch 2026-12-10-test-world-utilities, WP1).
     */
    public static final double HELD_CYCLES=2;

    /** Whether {@code r} is a cooling tower: a vessel with tower facts. */
    public static boolean tower(WorldTopologyLedger.Registration r){return r!=null&&r.device().kind()==TopologyCompiler.Kind.RESERVOIR&&r.spec().tower()!=null;}
    /** Unit {@code unit}'s first cycle tick after {@code tick}: the boiler's grid, staggered by its identity. */
    static long cycleAfter(long unit,long tick){return DesalterOperation.cycleAfter(unit,tick);}

    private final WorldTopologyLedger topology;
    private final IslandCoordinator coordinator;
    private final LongFunction<Long> owner;
    private final SimulationTime time;
    private final List<String> axis;private final double[] weights;private final TagModel tags;
    private final int water,hardness,dissolved,salt,hydrolysable;
    private final TowerControls controls=new TowerControls();

    /** One tower's run (state). */
    private static final class Run {
        final long unit;long nextCycle;
        double makeup,blowdown,given,taken;
        /** The GIVE and OUT accounts' mass as the last cycle left them, kg: each generator gives its basis over a cycle. */
        double giveBasis,outBasis;
        /** The basin's state at the last cycle tick its island booked through (engine state; the decided one is saved). */
        TowerControls.Sample sample;
        /** Whether the makeup's void meets a line (its island holds a pipe); without one the level is the player's. */
        boolean makeupLine;
        Set<EquipmentAlarm> alarms=Set.of();
        Run(long unit,long nextCycle){this.unit=unit;this.nextCycle=nextCycle;}
    }
    private final Map<Long,Run> runs=new TreeMap<>();
    private final Set<Long> growth=new LinkedHashSet<>();
    private long overdrawn,crossed,returned;private double clamped;

    public TowerCut(WorldTopologyLedger topology,IslandCoordinator coordinator,LongFunction<Long> owner,FluidThermodynamics world) {
        this.topology=Objects.requireNonNull(topology);this.coordinator=Objects.requireNonNull(coordinator);this.owner=Objects.requireNonNull(owner);
        time=world.time();axis=List.copyOf(world.components());weights=world.molecularWeights();tags=world.tagModel();
        water=axis.indexOf(CubicPhaseEvaluator.WATER);
        hardness=tags.indexOf("hardness");dissolved=tags.indexOf("dissolved_salts");salt=tags.indexOf("salt");hydrolysable=tags.indexOf("hydrolysable_chloride");
    }
    /** Components given beyond what an account held: 0 in a sound run. */
    public long overdrawn(){return overdrawn;}
    /** Generator bookings that sent moles or solids back into their account (logged RETURNED; credited, follow-up of batch review F5 and G2). */
    public long returned(){return returned;}
    /** Bookings of a port island that ended past a cycle that had not run (decision D A keeps it 0). */
    public long crossed(){return crossed;}
    /** The moles the accounts' clamps at 0 made: 0 in a sound run. */
    public double clamped(){return clamped;}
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
        if(s==null)r=new Run(tower,cycleAfter(tower,coordinator.now()));
        else {r=new Run(tower,s.nextCycle());r.makeup=s.makeup();r.blowdown=s.blowdown();r.given=s.given();r.taken=s.taken();r.giveBasis=s.giveBasis();r.outBasis=s.outBasis();controls.restore(tower,s.sample());}
        runs.put(tower,r);return r;
    }
    private void save(Run r) {
        var u=topology.tower(r.unit);if(u==null)return;
        topology.tower(u.withState(new TowerUnit.State(r.nextCycle,r.makeup,r.blowdown,controls.last(r.unit),r.given,r.taken,r.giveBasis,r.outBasis)));
    }

    // ---------------- reads ----------------

    private boolean tagged(){return tags.tagCount()>0;}
    private double mass(double[] moles){return PortAccounts.mass(weights,moles);}
    private TagSet tagsOf(DesalterUnit.Held h){return h.tags()==null?tags.defaults(h.account().moles()):AccountTags.onAxis(h.tags(),tags);}
    private double tag(double[][] kg,int tag,int component){return tag<0||component<0?0:Math.max(0,kg[tag][component]);}
    /** The dissolved solids a tag set holds on its water, kg ({@link TowerLaws#tds}). */
    private double tds(double[][] kg,int component){return TowerLaws.tds(tag(kg,hardness,component),tag(kg,dissolved,component),tag(kg,salt,component),tag(kg,hydrolysable,component));}
    /** The basin's state at tick {@code tick} from its node on an island of {@code model}. */
    private TowerControls.Sample sample(PassiveNetwork.Reservoir node,FluidThermodynamics model,long tick) {
        var state=node.state();double volume=Math.max(0,state.liquidSlotVolume())+Math.max(0,state.aqueousSlotVolume());
        double liquid=model.liquidMass(state);int w=model.components().indexOf(CubicPhaseEvaluator.WATER);
        double waterKg=w<0?0:(state.liquidAmountsView()[w]+state.aqueousAmounts()[w])*model.molecularWeights()[w];
        var held=node.inventory().tags();double salts=held==null||w<0?0:tds(held.kg(),w);
        return new TowerControls.Sample(tick,time.seconds(tick),volume,waterKg,salts,volume>0&&liquid>0?liquid/volume:0);
    }

    // ---------------- the islands' ports ----------------

    @Override public boolean ready(long island,PassiveNetwork graph,long start) {
        for(var node:graph.reservoirs()){var u=unitOf(node.id());if(u!=null&&run(u.id()).nextCycle<=start)return false;}
        return true;
    }
    /** A port island's slices end at its tower's cycle ticks. */
    @Override public long inputThrough(long island,PassiveNetwork graph,long committed) {
        long through=Long.MAX_VALUE;
        for(var node:graph.reservoirs()){var u=unitOf(node.id());if(u!=null)through=Math.min(through,cycleAfter(u.id(),committed));}
        return through;
    }
    /**
     * A certified port island replays to its tower's next cycle and not past one that has not run (decision D A): the
     * accounts and the basin's sample stay exact at the cycle tick with no logs.
     */
    @Override public long replayThrough(long island,PassiveNetwork graph,long committed) {
        long through=Long.MAX_VALUE;
        for(var node:graph.reservoirs()){var u=unitOf(node.id());if(u!=null){long next=run(u.id()).nextCycle;through=Math.min(through,next>=committed?next:cycleAfter(u.id(),committed));}}
        return through;
    }
    @Override public Map<Long,PortPlan> plans(long island,PassiveNetwork graph,IslandClock.Slice slice) {
        Map<Long,PortPlan> plans=null;
        for(var node:graph.reservoirs()) {
            var u=unitOf(node.id());if(u==null)continue;
            var plan=plan(island,graph,node,u,slice);
            if(plans==null)plans=new HashMap<>();plans.put(node.id(),plan);
        }
        return plans==null?Map.of():plans;
    }
    private PortPlan plan(long island,PassiveNetwork graph,PassiveNetwork.Reservoir node,TowerUnit u,IslandClock.Slice slice) {
        var run=run(u.id());boolean live=tower(topology.active().get(u.id()));long id=node.id();
        if(id==u.makeupIn())run.makeupLine=!graph.pipes().isEmpty();
        if(!u.gives(id)) {
            double rate=!live?0:id==u.makeupIn()?run.makeup:run.blowdown;rate=Double.isFinite(rate)&&rate>0?rate:0;
            coordinator.portRead(island,id,rate);
            return new PortPlan(id,id,rate,0,null);
        }
        read(island,id,0,0);
        if(!live)return PortAccounts.idle(node,id);
        var h=u.held(u.account(id));var moles=h.account().moles();double total=0;for(double n:moles)total+=n;double m=mass(moles);
        double dt=slice.seconds(time),cycle=time.seconds(CYCLE_TICKS);
        if(!(m>TRACE_KG)||!(total>0)||!(dt>0))return PortAccounts.idle(node,id);
        var model=coordinator.model(island);
        var mine=PortAccounts.onIsland(model,axis,moles);
        if(mine==null){growth.add(id);return PortAccounts.idle(node,id);}
        // The account as the last cycle left it, given over a cycle under the shared margin: every slice of the cycle plans
        // the same rate, so a certified island's replay repeats it, and a cycle that refills the account as much keeps it.
        double basis=id==u.makeupGive()?run.giveBasis:run.outBasis;if(!(basis>0))basis=m;
        double cap=m/dt*PortAccounts.TAKE_MARGIN,rate=Math.min(cap,PortAccounts.TAKE_MARGIN*basis/cycle);
        read(island,id,rate,rate*cycle);
        var planned=tagged()?PortAccounts.tagsOnIsland(model.components(),axis,tagsOf(h),model.tagModel()):null;
        double e=h.account().energy()/total;
        return new PortPlan(id,id,rate,node.state().temperature(),mine,h.solids(),Double.isFinite(e)?e:Double.NaN,planned,cap);
    }
    /** What island {@code island}'s generator plan read: its rate (kg/s, on the port's identity) and its take over a cycle (kg, on its negation). */
    private void read(long island,long port,double rate,double take){coordinator.portRead(island,port,rate);coordinator.portRead(island,-port,take);}
    /** The compounds port node {@code node} may give, for its island's list: Water, and those its account holds. */
    public Set<String> compounds(long node) {
        var u=unitOf(node);if(u==null||!u.gives(node))return Set.of();
        var found=new TreeSet<String>();found.add(CubicPhaseEvaluator.WATER);
        var held=u.held(u.account(node)).account().moles();for(int i=0;i<held.length;i++)if(held[i]>0)found.add(axis.get(i));
        return found;
    }
    /** Whether {@code node} is a tower's port node. */
    public boolean holds(long node){return unitOf(node)!=null;}
    /** Queues, through {@code submit}, a new revision of each generator port whose account holds a compound its island lacks. */
    public void grow(Consumer<List<WorldTopologyLedger.Edit>> submit) {
        if(growth.isEmpty())return;
        var waiting=List.copyOf(growth);growth.clear();
        for(long device:waiting) {
            var r=topology.latest().get(device);if(r==null||topology.pending(device))continue;
            submit.accept(List.of(new WorldTopologyLedger.Edit(device,new WorldTopologyLedger.Registration(r.device(),r.spec(),Math.addExact(r.revision(),1)))));
        }
    }

    /** What the island's tower ports took and gave over {@code start} to {@code end}, and the basin's state at a cycle tick. */
    @Override public void booked(long island,PassiveNetwork graph,long start,long end,PassiveIntervalSolver.Result result) {
        if(end<=start)return;
        Map<Long,double[]> moles=null;Map<Long,Double> energy=null;Map<Long,SolidInventory[]> solids=null;
        var model=coordinator.model(island);var own=model.components();
        for(var b:result.boundaries()) {
            if(b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE||unitOf(b.nodeId())==null)continue;
            if(moles==null){moles=new TreeMap<>();energy=new HashMap<>();solids=new HashMap<>();}
            var sum=moles.computeIfAbsent(b.nodeId(),k->new double[axis.size()]);var n=PortAccounts.onWorld(island,own,axis,b.moles());for(int i=0;i<n.length;i++)sum[i]+=n[i];
            energy.merge(b.nodeId(),b.totalEnergyJoule(),Double::sum);PortAccounts.solids(solids,b);
        }
        if(moles!=null) {
            Map<Long,TagSet[]> moved=tagged()?PortAccounts.tagsMoved(island,own,axis,tags,result,moles):Map.of();
            for(var e:moles.entrySet())credit(e.getKey(),e.getValue(),energy.get(e.getKey()),solids.get(e.getKey()),moved.get(e.getKey()));
        }
        // A booking past a cycle that has not run (none: inputThrough, ready and replayThrough end every one at the tick).
        for(var node:graph.reservoirs()){var u=unitOf(node.id());if(u!=null&&end>run(u.id()).nextCycle){crossed++;IChemE.LOGGER.error("tower status=CROSSED unit={} island={} start={} end={} cycle={}",u.id(),island,start,end,run(u.id()).nextCycle);break;}}
        // The basin's state at its cycle tick: its island's slices end there.
        var reservoirs=result.graph().reservoirs();
        for(var node:reservoirs) {
            var u=unitOf(node.id());if(u==null||node.id()!=u.makeupGive())continue;
            var run=run(u.id());if(end<run.nextCycle)continue;
            for(var basin:reservoirs)if(basin.id()==u.id()){run.sample=sample(basin,model,end);break;}
        }
    }
    /** Books one port's transfer into its account: a void's arrival, a generator's gift. */
    private void credit(long port,double[] n,double joule,SolidInventory[] solid,TagSet[] tag) {
        var u=unitOf(port);var account=u.account(port);var h=u.held(account);var run=run(u.id());
        var held=h.account().moles();double energy=h.account().energy();var stock=h.solids();var kept=tagged()?tagsOf(h):null;
        if(!u.gives(port)) {
            var arrived=new double[n.length];double back=0;for(int i=0;i<n.length;i++){arrived[i]=Math.max(0,-n[i]);back+=Math.max(0,n[i]);}
            // Solids out of a void into the island ({@code solid[0]}) are back flow as its moles are: no account gave them.
            if(back>1e-12||!solid[0].empty())IChemE.LOGGER.error("tower status=REVERSED unit={} port={} side=void mol={} solidsKg={}",u.id(),account,back,solid[0].massKg());
            if(back>0)topology.minted(PortAccounts.back(n));
            var melted=PortAccounts.melt(solid[1],axis,weights,arrived);double came=-joule+melted.energy();
            var inert=melted.inert();var taken=kept==null?null:PortAccounts.arrived(tags,tag,axis.size());
            for(int i=0;i<held.length;i++)held[i]+=arrived[i];energy+=came;stock=stock.plus(inert);if(kept!=null)kept=kept.plus(taken);
            if(port==u.blowdownTake()&&taken!=null)run.taken+=tds(taken.kg(),water);
        } else {
            var minted=new double[n.length];
            var gift=PortAccounts.give(held,energy,kept,stock,n,joule,solid,tag==null?null:tag[0],tag==null?null:tag[1],tags,axis,weights,(i,was,g)->{overdrawn++;IChemE.LOGGER.error("tower status=OVERDRAWN unit={} port={} component={} held={} given={}",u.id(),account,i,was,g);},minted);
            clamped+=gift.clamped();topology.minted(minted);
            if(gift.back()>1e-12||!gift.returnedSolids().empty()){returned++;IChemE.LOGGER.warn("tower status=RETURNED unit={} port={} side=generator mol={}",u.id(),account,gift.back());}
            energy=gift.energy();kept=gift.tags();stock=gift.stock();
            // The level law pairs the basin's change with the makeup's net flow: what it gave less what flowed back.
            if(port==u.makeupGive())run.given+=mass(gift.given())-mass(gift.returned());
        }
        topology.tower(u.with(account,new DesalterUnit.Held(new Account(held,energy),stock,kept==null?null:AccountTags.of(kept,h.tags(),tags))));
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
     * After the cycle at {@code tick}, each island whose last plan read a port value the cycle moved past the deadband acts on
     * its new plan from the tick, as a boiler's ({@code BoilerCut#woken}): a void's rate in force; a generator's rate on its
     * new basis, or a take over a cycle its account no longer covers (a certified island would replay it and overdraw). The
     * others keep replaying between moves. Every port island is re-weighed: its replay may now reach the next cycle.
     */
    private void moved(TowerUnit u,Run r,long tick) {
        boolean live=tower(topology.active().get(u.id()));double cycle=time.seconds(CYCLE_TICKS);
        for(long port:u.ports()) {
            double now,held=Double.POSITIVE_INFINITY;
            if(!u.gives(port))now=!live?0:port==u.makeupIn()?r.makeup:r.blowdown;
            else{held=mass(u.held(u.account(port)).account().moles());now=!live||!(held>TRACE_KG)?0:PortAccounts.TAKE_MARGIN*held/cycle;}
            var takes=u.gives(port)?coordinator.portReaders(-port):Map.<Long,Double>of();
            for(var read:coordinator.portReaders(port).entrySet()) {
                double was=read.getValue();Double take=takes.get(read.getKey());
                if(Math.abs(now-was)>DEADBAND*Math.max(now,was)+TRACE_KG/cycle||take!=null&&held<take)coordinator.portWake(read.getKey(),tick);
            }
            Long island=owner.apply(port);if(island!=null)coordinator.reconsiderShaftInput(island);
        }
    }
    private void cycle(Run r,long tick) {
        var u=topology.tower(r.unit);var spec=topology.active().get(r.unit).spec();var tower=spec.tower();
        // What the makeup's void took from its line over the last cycle: the MAKEUP account, emptied at every cycle.
        double taken=mass(u.held(TowerUnit.Account.MAKEUP).account().moles());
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
        // What the void took counts against the last sample only where that sample is the last cycle's.
        double takenVolume=last!=null&&last.tick()==tick-CYCLE_TICKS?taken/density:Double.NaN;
        // The makeup's water in transit at the tick: GIVE after the move, given into the basin over the next cycle.
        var d=controls.decide(r.unit,tower,tdsSet(controlPlans,r.unit,spec),sample,new TowerControls.Booked(r.given/density,r.taken,takenVolume,r.giveBasis/density),cycle,r.makeupLine,blowdownHeld);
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
