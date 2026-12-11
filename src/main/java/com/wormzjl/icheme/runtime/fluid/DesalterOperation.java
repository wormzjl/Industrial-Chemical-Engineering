package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.runtime.control.InventoryControl;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.DesalterTable;
import com.wormzjl.icheme.science.fluid.network.SaltEntry;
import com.wormzjl.icheme.science.fluid.network.Separation;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.solute.Desalting;
import com.wormzjl.icheme.science.solute.TagKind;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.LongFunction;

/**
 * The desalter units' cycles (batch 2026-11-26-desalter-unit, {@code DESALTER_UNIT_PLAN.md} sections 3 and 6). A unit's
 * vessel is no node of any island: its contents are one mixed holdup ({@link DesalterUnit#contents}). Every
 * {@link #CYCLE_TICKS} of committed online time, once the islands of its four nozzles have booked through the cycle's tick
 * and the table the cycle applies is in, a cycle runs on the server thread, arithmetic only:
 * <ol>
 * <li>it takes the inlet accounts as of its tick into the contents, times the oil account's room (and, while the vessel
 * fills, at most what fills it);</li>
 * <li>the field's removal lands the salt and the hydrolysable chloride that entered on the contents' water
 * ({@link Desalting#land});</li>
 * <li>the field heats the contents with its power over the cycle, booked from its store;</li>
 * <li>the brine is drawn by the interface's volume balance ({@link InventoryControl}): the aqueous phase with the oil it
 * carries ({@link Separation.Carried#massShare});</li>
 * <li>the volume above the vessel's capacity leaves by the oil outlet from the top, gas first, then the oil with the water
 * it carries: the vessel stands at its set once full, and nothing reaches the oil outlet while it fills;</li>
 * <li>each draw is credited to its outlet's account at the table's prices for the phases drawn (each phase's enthalpy per
 * kg times the molar mass), its inert solids by the mass share drawn and its tags by each carrier's share;</li>
 * <li>the next table ({@link DesalterTable}) is asked on the contents as of its tick, on a worker; it applies
 * {@link #APPLY_TICKS} later whatever the worker's timing.</li>
 * </ol>
 * Mass, components, tags and energy move between the contents and the accounts, or are booked from the store: exact by
 * construction. The table's two cycles of lag show only in the contents' temperature and phase split. The server thread
 * never runs a flash.
 */
public final class DesalterOperation {
    /** A cycle each 5 s of online time, the column's (option O-h (h1)). */
    public static final int CYCLE_TICKS=PortAccounts.CYCLE_TICKS;
    /** A table applies at the second cycle after it was asked, as a column's solve does. */
    public static final int APPLY_TICKS=2*CYCLE_TICKS;
    /** The share of a store's content a cycle's field may take, as {@code Separators}' slice did. */
    static final double STORE_SHARE=1-1e-12;
    /** A vessel within this share of its capacity is full. */
    static final double FULL=1e-9;
    /** The temperature a first table starts from, K, where no table was solved before: the job's guess only. */
    static final double GUESS=380;
    /** The notices a unit's status names. */
    public static final String NO_SET="NO SET PRESSURE",TABLE_REFUSED="TABLE REFUSED",BRINE_HELD="BRINE HELD",OVERFULL="OVERFULL",SET_REFUSED="SET PRESSURE REFUSED";

    /** Where the tables are solved: on a worker, the outcome handed back on the server thread (null: the worker did not finish it). */
    public interface Solves {
        /** Submits {@code job} on {@code model} (the contents' own list) for unit {@code unit}; false where the service refuses it now. */
        boolean submit(long unit,FluidThermodynamics model,DesalterTable.Job job,Consumer<DesalterTable.Outcome> done);
    }
    /** Solves each table at once on the calling thread: a test world's, or a world with no worker service. */
    public static final Solves INLINE=(unit,model,job,done)->{done.accept(DesalterTable.solve(model,job,()->{}));return true;};

    private final DesalterCut cut;
    private final WorldTopologyLedger topology;
    private final IslandCoordinator coordinator;
    private final LongFunction<Long> owner;
    private final FluidThermodynamics world;
    private final List<String> axis;private final double[] weights;private final TagModel tags;
    private final int water;
    private Solves solves=INLINE;
    private ElectricStores electric;
    private Integrity integrity;

    /** A table asked at {@code tick}, applying at {@code applyAt}, on {@code model}, the contents' own list then. */
    static final class Pending {
        final long tick,applyAt;final FluidThermodynamics model;final DesalterTable.Job job;
        DesalterTable.Outcome outcome;boolean submitted,retried,answered;
        Pending(long tick,long applyAt,FluidThermodynamics model,DesalterTable.Job job){this.tick=tick;this.applyAt=applyAt;this.model=model;this.job=job;}
    }
    /**
     * A table in force on the world list: per phase (gas, oil, aqueous) and component the share of the component in the phase,
     * its price (J/mol) and its volume per mole (m³/mol); each phase's density; the field, the carry-over, the salt law.
     */
    record Priced(Pending from,FluidThermodynamics.State state,double temperature,double pressure,double[][] share,double[][] enthalpy,double[][] volume,double[] density,
                  double fieldPower,Separation.Carried carried,Desalting.Removal removal,boolean gas) {
        boolean holds(int phase){return density[phase]>0;}
    }
    /** One unit's run (state). */
    static final class Run {
        final long unit;long nextCycle;Priced table;
        final ArrayDeque<Pending> pending=new ArrayDeque<>();
        DesalterUnit.Sample sample;
        /** The last cycle's flows, for the next job: each liquid's volume in and out, m³/s, and the wash ratio, kg/kg. */
        double oilIn,oilOut,waterIn,waterOut,wash;
        SaltEntry.Reading reading=SaltEntry.Reading.NONE;
        List<String> notices=List.of();
        /** The field's mean power over the last cycle, W; the heat it gave since the run was made, J (a counter, not saved). */
        double field,heat;
        Run(long unit,long nextCycle){this.unit=unit;this.nextCycle=nextCycle;}
    }
    private final Map<Long,Run> runs=new TreeMap<>();
    /** A port island booked since the last decision point: a cycle may now be through. */
    private boolean booked;
    private boolean cycling;

    DesalterOperation(DesalterCut cut,WorldTopologyLedger topology,IslandCoordinator coordinator,LongFunction<Long> owner,FluidThermodynamics world) {
        this.cut=cut;this.topology=topology;this.coordinator=coordinator;this.owner=owner;this.world=world;
        axis=List.copyOf(world.components());weights=world.molecularWeights();tags=world.tagModel();water=axis.indexOf(CubicPhaseEvaluator.WATER);
    }
    /** Where this world's tables are solved (by default at once, on the calling thread). */
    public void solves(Solves value){solves=Objects.requireNonNull(value);}
    /** Where this world's fields draw their power; null: they run free. */
    public void electric(ElectricStores value){electric=value;}
    /** Where the units' walls wear (option O-j (j1)); null: they do not. */
    void integrity(Integrity value){integrity=value;}
    long overdrawn(){return 0;}
    private SimulationTime time(){return coordinator.time();}
    private boolean tagged(){return tags.tagCount()>0;}

    // ---------------- runs ----------------

    /** Unit {@code desalter}'s run, made where it has none: from its saved state where it holds one this world can use. */
    Run unit(long desalter) {
        var r=runs.get(desalter);if(r!=null)return r;
        r=restore(desalter);runs.put(desalter,r);schedule();
        return r;
    }
    /** Whether every cycle of unit {@code desalter} at or before {@code tick} has run (a unit not yet seen gets its run). */
    boolean cycledThrough(long desalter,long tick){return unit(desalter).nextCycle>tick;}
    /** Unit {@code desalter}'s next cycle's tick, or {@link Long#MAX_VALUE} for none. */
    long nextCycle(long desalter){var r=runs.get(desalter);return r==null?Long.MAX_VALUE:r.nextCycle;}
    /**
     * Unit {@code desalter}'s next cycle's tick for a replay's bound (DesalterCut#replayThrough), read without restoring its
     * run: the run's, else its saved state's (what a restore gives), else none. A certified port island has one of them (a
     * slice restores the run first), and the value moves only at a cycle, which re-weighs the port islands.
     */
    long cycleDue(long desalter){var r=runs.get(desalter);if(r!=null)return r.nextCycle;var u=topology.desalter(desalter);var s=u==null?null:u.state();return s==null?Long.MAX_VALUE:s.nextCycle();}
    /** A unit gone: its run forgotten. */
    void forget(long desalter){runs.remove(desalter);}
    /** A unit's first cycle: its first cycle tick after now. */
    private long firstCycle(long unit){return cycleAfter(unit,coordinator.now());}
    /**
     * Unit {@code unit}'s first cycle tick after {@code tick}: its cycles stand on one grid, every {@link #CYCLE_TICKS} from
     * an offset its identity staggers (the column's rule), loaded or new.
     */
    static long cycleAfter(long unit,long tick) {
        long offset=Math.floorMod(unit*37,CYCLE_TICKS);
        long base=Math.floorDiv(tick,CYCLE_TICKS)*CYCLE_TICKS+offset;
        return base>tick?base:base+CYCLE_TICKS;
    }
    /**
     * The run of a unit from its saved state (plan section 5): its next cycle, its interface sample, its accounts' logs, and
     * each table it had asked for, asked again (a table is a pure function of its job) to apply at the tick it was to apply.
     * A job on a list this world does not carry is dropped: the cycle runs on without that table, and asks the next.
     */
    private Run restore(long desalter) {
        var u=topology.desalter(desalter);var s=u==null?null:u.state();
        if(s==null)return new Run(desalter,firstCycle(desalter));
        var r=new Run(desalter,s.nextCycle());
        r.sample=s.sample();
        cut.restore(desalter,s.logs());
        var reg=topology.active().get(desalter);
        if(DesalterCut.cut(reg)) {
            var saved=new ArrayList<DesalterUnit.Saved>();if(s.inForce()!=null)saved.add(s.inForce());saved.addAll(s.pending());
            for(var job:saved){var p=pending(job,reg);if(p!=null)r.pending.addLast(p);}
        }
        return r;
    }
    private Pending pending(DesalterUnit.Saved s,WorldTopologyLedger.Registration reg) {
        try {
            var model=world.on(s.compounds().stream().filter(c->!c.equals(CubicPhaseEvaluator.WATER)).toList());
            if(!model.components().equals(s.compounds()))return null;
            var job=new DesalterTable.Job(s.moles(),s.energy(),s.solids(),AccountTags.onAxis(s.tags(),model.tagModel()),s.pressure(),s.temperatureGuess(),
                    reg.spec().geometry(),reg.spec().gridArea(),s.powered(),s.oilIn(),s.oilOut(),s.waterIn(),s.waterOut(),s.wash());
            return new Pending(s.tick(),s.applyAt(),model,job);
        } catch(IllegalArgumentException refused){return null;}
    }
    private static DesalterUnit.Saved saved(Pending p) {
        var j=p.job;
        return new DesalterUnit.Saved(p.tick,p.applyAt,p.model.components(),j.moles(),j.energy(),j.solids(),j.tags()==null?null:AccountTags.of(j.tags(),null,p.model.tagModel()),
                j.pressure(),j.temperatureGuess(),j.powered(),j.oilIn(),j.oilOut(),j.waterIn(),j.waterOut(),j.wash());
    }
    /** A unit's state into the ledger after each cycle, so a save carries it. */
    private void save(Run r) {
        var pending=new ArrayList<DesalterUnit.Saved>();for(var p:r.pending)pending.add(saved(p));
        var inForce=r.table==null?null:saved(r.table.from);
        topology.desalter(cut.unit(r.unit).withState(new DesalterUnit.State(r.nextCycle,inForce,pending,r.sample,cut.logs(r.unit))));
    }

    // ---------------- the schedule (plan section 6) ----------------

    /** The next cycle deadline: the earliest cycle still ahead; one already due waits for its ports' bookings or its table. */
    private void schedule() {
        long now=coordinator.now(),next=Long.MAX_VALUE;
        for(var r:runs.values())next=Math.min(next,r.nextCycle>now?r.nextCycle:now+CYCLE_TICKS);
        coordinator.schedule(IslandScheduler.Kind.DESALTER_CYCLE,next,this::due);
    }
    /** A port island booked: at the next decision point a cycle may be through. */
    void booked(){booked=true;}
    /** The decision point: the tables the service refused are asked again; a cycle a booking let through runs. */
    void decide() {
        if(cycling)return;
        resend();
        if(booked){booked=false;due();}
    }
    /** Runs every cycle that is due, whose ports have booked through its tick and whose table is in, then schedules the next. */
    private void due() {
        if(cycling)return;cycling=true;
        try {
            long now=coordinator.now();
            for(var r:List.copyOf(runs.values())) {
                if(runs.get(r.unit)!=r)continue;
                while(r.nextCycle<=now&&portsThrough(r,r.nextCycle)&&applied(r,r.nextCycle)){cycle(r,r.nextCycle);r.nextCycle+=CYCLE_TICKS;save(r);cut.flushWakes();cut.growOutlets(r.unit);cut.reweigh(r.unit);}
            }
        } finally{cycling=false;}
        schedule();
    }
    /** Whether every port island of {@code r} has booked through {@code tick} (inlets and outlets alike: a fence of 0). */
    private boolean portsThrough(Run r,long tick) {
        for(var n:DesalterCut.Nozzle.values()){Long island=owner.apply(DesalterCut.identity(r.unit,n,true));if(island!=null&&!coordinator.through(island,tick))return false;}
        return true;
    }
    /**
     * Whether the cycle at {@code tick} may run: no table applies there, or its outcome is in. Each outcome applying at or
     * before the tick is installed in order; a refused one keeps the table in force (with a notice), an empty one installs none.
     */
    private boolean applied(Run r,long tick) {
        while(!r.pending.isEmpty()&&r.pending.peekFirst().applyAt<=tick) {
            var p=r.pending.peekFirst();
            if(!p.submitted)submit(r,p);
            if(!p.answered)return false;
            r.pending.removeFirst();
            switch(p.outcome) {
                case DesalterTable.Table t->{r.table=priced(p,t);r.notices=without(r.notices,TABLE_REFUSED);}
                case DesalterTable.Refused refused->{if(!DesalterTable.EMPTY.equals(refused.reason()))r.notices=with(r.notices,TABLE_REFUSED,TABLE_REFUSED+": "+refused.reason()+"; the last table kept");}
            }
        }
        return true;
    }
    private void submit(Run r,Pending p) {
        p.submitted=solves.submit(r.unit,p.model,p.job,outcome->done(r,p,outcome));
    }
    /** Asks again for each table the service refused (R-ST4), until it is taken. */
    private void resend() {
        for(var r:List.copyOf(runs.values()))for(var p:List.copyOf(r.pending))if(!p.submitted)submit(r,p);
    }
    /**
     * A table's outcome, on the server thread. One the worker did not finish is asked once more; a second is a refusal, so
     * the table in force stays. A cycle that waits for it runs now.
     */
    private void done(Run r,Pending p,DesalterTable.Outcome outcome) {
        if(runs.get(r.unit)!=r||p.answered)return;
        if(outcome==null&&!p.retried){p.retried=true;p.submitted=false;return;}
        p.outcome=outcome==null?new DesalterTable.Refused("worker did not finish"):outcome;p.answered=true;
        if(!cycling&&r.nextCycle<=coordinator.now()&&r.nextCycle>=p.applyAt)due();
    }
    private static List<String> with(List<String> notices,String word,String notice){var out=new ArrayList<>(without(notices,word));out.add(notice);return List.copyOf(out);}
    private static List<String> without(List<String> notices,String word){return notices.stream().filter(n->!n.startsWith(word)).toList();}

    // ---------------- the table on the world list ----------------

    private static final int GAS=FluidThermodynamics.GAS,OIL=FluidThermodynamics.OIL,AQ=FluidThermodynamics.AQUEOUS;

    /**
     * Table {@code t} of {@code p} on the world list by compound id. A compound off its list (it first arrived after the job)
     * takes each held phase's per-kg values (plan section 9); its phase is chosen by {@link #share}.
     */
    private Priced priced(Pending p,DesalterTable.Table t) {
        int n=axis.size();var list=p.model.components();
        double[][] share=new double[3][n],h=new double[3][n],v=new double[3][n];
        boolean[] on=new boolean[n];
        for(int k=0;k<list.size();k++) {
            int w=axis.indexOf(list.get(k));if(w<0)continue;on[w]=true;
            for(int q=0;q<3;q++){share[q][w]=t.share()[q][k];h[q][w]=t.enthalpy()[q][k];v[q][w]=t.volume()[q][k];}
        }
        double[] mw=p.model.molecularWeights();
        for(int q=0;q<3;q++) {
            if(!(t.density()[q]>0))continue;
            double hk=Double.NaN,vk=Double.NaN;
            for(int k=0;k<list.size();k++)if(mw[k]>0){hk=t.enthalpy()[q][k]/mw[k];vk=t.volume()[q][k]/mw[k];break;}
            if(Double.isNaN(vk))continue;
            for(int w=0;w<n;w++)if(!on[w]){h[q][w]=hk*weights[w];v[q][w]=vk*weights[w];}
        }
        return new Priced(p,t.state(),t.temperature(),t.pressure(),share,h,v,t.density().clone(),t.fieldPower(),t.carried(),t.removal(),t.gas());
    }
    /**
     * Component {@code w}'s share in phase {@code q} by table {@code t}. A component the table split takes its split; one it
     * held none of (off its list, or water where the job held none) is wholly in its home phase, the aqueous for water and
     * the oil else, or in the first phase the table holds (oil, aqueous, gas).
     */
    private double share(Priced t,int q,int w) {
        double sum=t.share[GAS][w]+t.share[OIL][w]+t.share[AQ][w];
        if(sum>0)return t.share[q][w];
        int home=w==water?AQ:OIL;
        if(!t.holds(home))home=t.holds(OIL)?OIL:t.holds(AQ)?AQ:GAS;
        return q==home?1:0;
    }
    /** The volume of phase {@code q} of {@code moles} by table {@code t}, m³. */
    private double phaseVolume(Priced t,double[] moles,int q) {
        double v=0;for(int w=0;w<moles.length;w++)if(moles[w]>0)v+=moles[w]*share(t,q,w)*t.volume[q][w];
        return v;
    }
    /** The mass of phase {@code q} of {@code moles} by table {@code t}, kg. */
    private double phaseMass(Priced t,double[] moles,int q) {
        double m=0;for(int w=0;w<moles.length;w++)if(moles[w]>0)m+=moles[w]*share(t,q,w)*weights[w];
        return m;
    }
    private double volume(Priced t,double[] moles){return phaseVolume(t,moles,GAS)+phaseVolume(t,moles,OIL)+phaseVolume(t,moles,AQ);}

    // ---------------- the cycle (plan section 3.3) ----------------

    /** What one inlet gave a cycle: its moles on the world list, energy, inert solids and tags (null untagged). */
    private record Take(double[] moles,double energy,SolidInventory solids,TagSet tags) {}

    /** One cycle at online tick {@code tick}. */
    private void cycle(Run r,long tick) {
        var reg=topology.active().get(r.unit);
        if(!DesalterCut.cut(reg))return;
        var spec=reg.spec();var geometry=spec.geometry();double capacity=geometry.capacity(),set=cut.pressureSet(r.unit,spec),C=time().seconds(CYCLE_TICKS);
        var notices=new ArrayList<String>();for(var x:r.notices)if(x.startsWith(TABLE_REFUSED))notices.add(x);
        // A pressure set the safety valve refuses (DesalterCut.pressureSet): a controller's plan, the stored set acting; or the stored set, none acting. Named here.
        var refusal=cut.pressureRefusal(r.unit,spec);if(refusal!=null)notices.add(SET_REFUSED+": "+refusal);
        var c=cut.unit(r.unit).contents();
        double[] n=c.account().moles().clone();double energy=c.account().energy();var solids=c.solids();
        TagSet held=tagged()?cut.tagsOf(c):null;
        var t=r.table;
        r.field=0;
        // A unit with no set pressure takes nothing until the player sets one (option O-a (a1)); one whose set the safety valve
        // refuses likewise, its refusal named above.
        if(!(set>0)){if(refusal==null)notices.add(NO_SET+": the vessel takes nothing until it has a set pressure");r.notices=List.copyOf(notices);r.oilIn=r.oilOut=r.waterIn=r.waterOut=0;return;}

        // 1-2. The inlets as of the tick, times the oil account's room. No cap by the vessel's room (a correction to the plan's
        // "while filling, at most the volume room", measured at the build: read at every cycle, the brine's draw left that room
        // and the take only replaced the brine, 1e-4 kg a cycle to the oil outlet on 20 kg/s of crude): what stands above the
        // capacity leaves by the oil outlet at step 6, so the vessel passes what enters once full and nothing before.
        Long oilIsland=owner.apply(DesalterCut.identity(r.unit,DesalterCut.Nozzle.OIL,true));
        double share=cut.room(r.unit,DesalterCut.Nozzle.OIL,tick,oilIsland==null?0:sliceSeconds(oilIsland));
        var crude=cut.asOf(r.unit,DesalterCut.Nozzle.CRUDE,tick);var wash=cut.asOf(r.unit,DesalterCut.Nozzle.WASH,tick);
        share=Math.max(0,Math.min(1,share));
        double[] taken=new double[n.length];
        TagSet takenTags=null;
        for(var nozzle:List.of(DesalterCut.Nozzle.CRUDE,DesalterCut.Nozzle.WASH)) {
            var a=nozzle==DesalterCut.Nozzle.CRUDE?crude:wash;
            if(!(share>0))break;
            double[] moles=a.moles().clone();for(int i=0;i<moles.length;i++)moles[i]*=share;
            if(!(PortAccounts.mass(weights,moles)>DesalterCut.TRACE_KG))continue;
            var take=new Take(moles,a.energy()*share,a.solids().scale(share),a.tags()==null?null:times(a.tags(),share));
            cut.moved(r.unit,nozzle,tick,false,take.moles,take.energy,take.solids,take.tags);
            for(int i=0;i<n.length;i++){n[i]+=take.moles[i];taken[i]+=take.moles[i];}
            energy+=take.energy;solids=solids.plus(take.solids);
            if(take.tags!=null)takenTags=takenTags==null?take.tags:takenTags.plus(take.tags);
        }

        // 3. The salt at entry, on what entered: the field's removal lands the salt and the hydrolysable chloride that came
        // on the oil carriers on the contents' water, where they hold free water (SaltEntry's rule).
        var reading=SaltEntry.Reading.NONE;
        if(takenTags!=null) {
            var kg=takenTags.kg();
            if(t!=null&&t.removal!=Desalting.Removal.NONE&&water>=0&&phaseVolume(t,n,AQ)>0) {
                int salt=tags.indexOf("salt"),hyd=tags.indexOf("hydrolysable_chloride");
                double saltIn=0,hydIn=0;for(int i=0;i<water;i++){if(salt>=0)saltIn+=kg[salt][i];if(hyd>=0)hydIn+=kg[hyd][i];}
                var landing=Desalting.land(salt,hyd,water,t.removal.salt(),t.removal.hydrolysable(),kg);
                for(int q=0;q<kg.length;q++)kg[q][water]+=landing.moved()[q];
                double[] oilIn=taken.clone();oilIn[water]=0;
                reading=new SaltEntry.Reading(saltIn,salt<0?0:landing.moved()[salt],hydIn,hyd<0?0:landing.moved()[hyd],r.wash,oilIn);
            }
            held=held.plus(tags.set(kg));
        }

        // 4. The field's heat over the cycle, from its store: the store's loss is the contents' gain.
        if(t!=null&&t.fieldPower>0&&(electric==null||electric.powered(r.unit))) {
            double want=t.fieldPower*C,content=electric==null?Double.POSITIVE_INFINITY:electric.fieldJoules(r.unit);
            double q=Math.min(want,content*STORE_SHARE);
            energy+=q;r.field=q/C;r.heat+=q;
            if(electric!=null)electric.bookedField(r.unit,q,content<want,tick-CYCLE_TICKS,tick);
        }

        // The phase fractions each outlet draws: the brine {gas, oil, aqueous}, the oil outlet likewise.
        double[] brineDraw=new double[3],oilDraw=new double[3];
        if(t!=null) {
            // 5. The interface: the brine valve holds the free water at its set volume by the volume balance over the cycle. The
            // volume it holds is the one that stands between cycles, before this cycle's take (a correction at the build: held
            // after the take, the standing layer sat one cycle's water below the set, 0.0063 m³ of 1.047 on 1.25 kg/s of water
            // in, measured).
            double vw=phaseVolume(t,n,AQ),vo=phaseVolume(t,n,OIL),vg=phaseVolume(t,n,GAS),standing=phaseVolume(t,c.account().moles(),AQ);
            double desired=geometry.volumeAt(cut.interfaceSet(r.unit,spec));
            var before=r.sample;
            double previous=Double.NaN,elapsed=C,mean=0;
            if(before!=null&&before.tick()<tick){elapsed=time().seconds(tick-before.tick());previous=before.volume();mean=before.drawn()/elapsed;}
            double decision=InventoryControl.target(standing,desired,mean,previous,elapsed,InventoryControl.horizon(C,elapsed,2*C),true);
            double draw=Math.min(decision*C,vw);
            brineDraw[AQ]=vw>0?draw/vw:0;
            if(draw>0&&vo>0&&t.density[AQ]>0&&t.density[OIL]>0) {
                // The oil the brine carries, by the carried draw's law: its mass share of what the brine outlet draws.
                double ms=Separation.Carried.massShare(t.carried.oilInWater(),t.density[AQ],t.density[OIL]);
                double oilMass=ms<1?draw*t.density[AQ]*ms/(1-ms):vo*t.density[OIL];
                brineDraw[OIL]=Math.min(1,oilMass/(vo*t.density[OIL]));
            }
            r.sample=new DesalterUnit.Sample(tick,standing,decision,draw);
            if(draw>0&&cut.room(r.unit,DesalterCut.Nozzle.BRINE,tick,0)<=0)notices.add(BRINE_HELD+": the brine line takes nothing; its account fills");

            // 6. The pressure: the volume above the capacity leaves by the oil outlet from the top, gas first, then the oil
            // with the water it carries, then the water. While the vessel fills, nothing reaches it.
            double oilLeft=vo*(1-brineDraw[OIL]),waterLeft=vw*(1-brineDraw[AQ]);
            double excess=vg+oilLeft+waterLeft-capacity;
            if(excess>0) {
                double gas=Math.min(vg,excess);oilDraw[GAS]=vg>0?gas/vg:0;excess-=gas;
                if(excess>0&&oilLeft>0) {
                    // The water's volume per m³ of oil drawn, from its mass share of the oil outlet's draw.
                    double ms=t.density[OIL]>0&&t.density[AQ]>0?Separation.Carried.massShare(t.carried.waterInOil(),t.density[OIL],t.density[AQ]):0;
                    double waterPerOil=ms>0&&ms<1?ms/(1-ms)*t.density[OIL]/t.density[AQ]:0;
                    double xo=Math.min(oilLeft,excess/(1+waterPerOil)),xw=Math.min(waterLeft,xo*waterPerOil);
                    oilDraw[OIL]=xo/vo;oilDraw[AQ]=vw>0?xw/vw:0;excess-=xo+xw;
                }
                double rest=vw*(1-brineDraw[AQ]-oilDraw[AQ]);
                if(excess>0&&rest>0){double more=Math.min(rest,excess);oilDraw[AQ]+=more/vw;excess-=more;}
                if(excess>FULL*capacity)notices.add(OVERFULL+": the contents stand above the vessel's capacity");
            }
            r.oilOut=(oilDraw[GAS]*vg+(oilDraw[OIL]+brineDraw[OIL])*vo)/C;r.waterOut=(brineDraw[AQ]+oilDraw[AQ])*vw/C;
            r.oilIn=phaseVolume(t,taken,OIL)/C;r.waterIn=phaseVolume(t,taken,AQ)/C;
            double oilMassIn=phaseMass(t,taken,OIL);r.wash=oilMassIn>0?phaseMass(t,taken,AQ)/oilMassIn:0;
        } else {
            // No table yet: the contents fill, priced and drawn from the first table on.
            r.oilOut=r.waterOut=r.oilIn=r.waterIn=0;
            double waterIn=water<0?0:taken[water]*weights[water],oilIn=PortAccounts.mass(weights,taken)-waterIn;r.wash=oilIn>0?waterIn/oilIn:0;
        }

        // 7. The credits. Steps 5 and 6 state each outlet's fractions of the phases as they stand before the draws, so each
        // nozzle draws its fractions of those phases, at the table's prices, whichever draws first. The solids by the mass
        // share of the fluid standing at its turn; the tags by each carrier's share of what stands, except the water's ions
        // where the contents hold free water: a dissolved or an acid-gas tag on the water rides the aqueous phase's water
        // alone (the tag pass's scope FREE), so a nozzle takes the share of the aqueous phase standing at its turn that it
        // draws, never any with the water dissolved in the oil; their energy off the contents.
        double[] before=n.clone(),drawn=new double[3];
        if(t!=null)for(var nozzle:List.of(DesalterCut.Nozzle.BRINE,DesalterCut.Nozzle.OIL)) {
            var fractions=nozzle==DesalterCut.Nozzle.BRINE?brineDraw:oilDraw;
            // Each component's fraction drawn of it (its phases' fractions on the table's shares) and its price per mole.
            double[] part=new double[n.length],price=new double[n.length];
            for(int w=0;w<n.length;w++) {
                if(!(n[w]>0))continue;
                for(int q=0;q<3;q++){double f=fractions[q]*share(t,q,w);part[w]+=f;price[w]+=f*t.enthalpy[q][w];}
            }
            var draw=draw(before,n,part,fractions[AQ],drawn[AQ]);
            for(int q=0;q<3;q++)drawn[q]+=fractions[q];
            double[] moles=draw.moles();double joule=0;
            for(int w=0;w<n.length;w++)if(moles[w]>0)joule+=moles[w]*price[w]/part[w];
            double mass=PortAccounts.mass(weights,moles),fluid=PortAccounts.mass(weights,n);
            if(!(mass>0))continue;
            var s=fluid>0&&!solids.empty()?solids.scale(Math.min(1,mass/fluid)):SolidInventory.EMPTY;
            if(!s.empty())joule+=s.moments().enthalpy(t.temperature,t.pressure);
            TagSet tg=null;
            if(held!=null) {
                var kg=held.kg();
                // Free water at this point of the loop: the nozzle takes the share draw.ions() of the water's ions standing.
                boolean free=water>=0&&t.holds(AQ)&&n[water]>0&&share(t,AQ,water)>0;
                double aqueous=draw.ions();
                for(int q=0;q<kg.length;q++) {
                    var row=kg[q];var cls=tags.tags().get(q).tagClass();
                    boolean ion=free&&cls!=TagKind.TagClass.BOUND;
                    for(int w=0;w<row.length;w++)row[w]=ion&&w==water?row[w]*aqueous:n[w]>0?row[w]*Math.min(1,moles[w]/n[w]):0;
                }
                tg=tags.set(kg);
            }
            cut.moved(r.unit,nozzle,tick,true,moles,joule,s,tg);
            for(int w=0;w<n.length;w++)n[w]=Math.max(0,n[w]-moles[w]);
            energy-=joule;solids=solids.less(s);
            if(tg!=null)held=tags.set(tags.less(held.kg(),tg.kg()));
        }
        var contents=new DesalterUnit.Held(new Account(n,energy),solids,held==null?null:AccountTags.of(held,c.tags(),tags));
        topology.desalter(cut.unit(r.unit).withContents(contents));
        r.reading=reading;r.notices=List.copyOf(notices);
        // The wall reads the contents as the table states them (option O-j (j1)): a value, never a solve.
        if(t!=null&&integrity!=null) {
            var j=t.from.job;
            var inventory=new com.wormzjl.icheme.science.fluid.network.PassiveNetwork.Inventory(capacity,j.moles(),j.energy(),j.solids(),spec.levelHeight(),false,geometry,null,null,false).withTags(j.tags());
            integrity.unitBooked(r.unit,new com.wormzjl.icheme.science.fluid.network.PassiveNetwork.Reservoir(r.unit,reg.device().position().y(),t.state,com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind.RESERVOIR,inventory),t.from.model,tick,0);
        }

        // 8. The next table, on the contents as of the tick.
        request(r,tick,contents,set,spec);
    }
    /** One nozzle's draw in step 7: its moles, and the share of the water's ions standing at its turn that it takes. */
    record Draw(double[] moles,double ions) {}

    /**
     * One nozzle's draw in step 7. Its moles: {@code before[w] × part[w]}, its fraction of each component before the cycle's
     * draws, never more than {@code standing[w]} (a draw rounded past a component's moles takes them all). Its share of the
     * water's ions standing: its fraction of the aqueous phase before the draws, {@code aqueous}, over the fraction the
     * nozzles before it left, {@code 1 − drawn}; at most 1, and 0 where they left none.
     */
    static Draw draw(double[] before,double[] standing,double[] part,double aqueous,double drawn) {
        double[] moles=new double[standing.length];
        for(int w=0;w<standing.length;w++)if(standing[w]>0&&part[w]>0)moles[w]=Math.min(standing[w],before[w]*part[w]);
        double left=1-drawn;
        return new Draw(moles,left>0?Math.min(1,aqueous/left):0);
    }
    private TagSet times(TagSet set,double share){var kg=set.kg();for(var row:kg)for(int c=0;c<row.length;c++)row[c]*=share;return tags.set(kg);}
    /** The process seconds of island {@code island}'s slice: its cadence. */
    private double sliceSeconds(long island) {
        var i=coordinator.islands.get(island);
        return i==null?0:time().seconds(i.clock.snapshot().cadenceTicks());
    }
    /** Asks the table of {@code contents} as of {@code tick} (plan section 3.3, step 8): it applies {@link #APPLY_TICKS} later. */
    private void request(Run r,long tick,DesalterUnit.Held contents,double set,FluidDeviceSpec spec) {
        double[] n=contents.account().moles();
        double total=0;for(double x:n)total+=x;
        if(!(total>0))return;
        var compounds=new ArrayList<String>();for(int w=0;w<n.length;w++)if(n[w]>0&&w!=water)compounds.add(axis.get(w));
        var model=world.on(compounds);
        var moles=PortAccounts.onIsland(model.components(),axis,n);if(moles==null)return;
        TagSet jobTags=tagged()?PortAccounts.tagsOnIsland(model.components(),axis,cut.tagsOf(contents),model.tagModel()):null;
        double guess=r.table!=null?r.table.temperature:GUESS;
        boolean powered=electric==null||electric.powered(r.unit);
        var job=new DesalterTable.Job(moles,contents.account().energy(),contents.solids(),jobTags,set,guess,spec.geometry(),spec.gridArea(),powered,r.oilIn,r.oilOut,r.waterIn,r.waterOut,r.wash);
        var p=new Pending(tick,tick+APPLY_TICKS,model,job);r.pending.addLast(p);
        submit(r,p);
    }

    // ---------------- reads ----------------

    /** What a reader sees of a unit: its table's temperature and pressure (NaN without one), each phase's volume, m³ (null without a table), the field's power, its notices and its salt reading. */
    public record Reading(double temperature,double pressure,double[] volumes,double field,boolean gas,List<String> notices,SaltEntry.Reading salt) {}
    /** The heat unit {@code unit}'s field gave its contents since its run was made, J (a counter for the gates). */
    double heated(long unit){var r=runs.get(unit);return r==null?0:r.heat;}
    /** Unit {@code unit}'s reading, or null for a unit with no run. */
    public Reading reading(long unit) {
        var r=runs.get(unit);if(r==null)return null;
        var u=topology.desalter(unit);var t=r.table;
        double[] volumes=null;
        if(t!=null&&u!=null){var n=u.contents().account().moles();volumes=new double[]{phaseVolume(t,n,GAS),phaseVolume(t,n,OIL),phaseVolume(t,n,AQ)};}
        return new Reading(t==null?Double.NaN:t.temperature,t==null?Double.NaN:t.pressure,volumes,r.field,t!=null&&t.gas,r.notices,r.reading);
    }
    /**
     * What a view shows of a unit (plan section 6, "The view"): the tick of its last cycle on its grid; its contents as its
     * table in force states them, in the view's rows (oil, aqueous, gas), the volume the sum of the three phases', the mass the
     * fluid's; what its outlets carry beside their own phase by that table; the contents' tags on the world list (null
     * untagged). The state and the carry-over are null without a table or contents.
     */
    public record Shown(long tick,FluidView.State state,FluidView.CarryOver carried,TagSet tags) {}
    /**
     * Unit {@code unit}'s {@link Shown} in a vessel of {@code capacity} m³, or null for a unit with no run: arithmetic on the
     * table's shares and molar volumes, as the cycle reads them, never a flash.
     */
    public Shown shown(long unit,double capacity) {
        var r=runs.get(unit);if(r==null)return null;
        long tick=Math.max(0,r.nextCycle-CYCLE_TICKS);
        var u=topology.desalter(unit);var t=r.table;
        if(t==null||u==null)return new Shown(tick,null,null,null);
        var held=u.contents();double[] n=held.account().moles();
        double total=0;for(double x:n)total+=x;
        if(!(total>0))return new Shown(tick,null,null,null);
        int[] rows={OIL,AQ,GAS};
        double[][] moles=new double[3][n.length];double[] volumes=new double[3];double mass=0;
        for(int k=0;k<3;k++){for(int w=0;w<n.length;w++)if(n[w]>0)moles[k][w]=n[w]*share(t,rows[k],w);volumes[k]=phaseVolume(t,n,rows[k]);}
        for(int w=0;w<n.length;w++)if(n[w]>0)mass+=n[w]*weights[w];
        var state=new FluidView.State(t.pressure,t.temperature,volumes[0]+volumes[1]+volumes[2],mass,volumes,moles,held.solids(),capacity);
        var carried=new FluidView.CarryOver(t.carried.waterInOil(),t.carried.oilInWater(),null);
        return new Shown(tick,state,carried,tagged()?cut.tagsOf(held):null);
    }
}
