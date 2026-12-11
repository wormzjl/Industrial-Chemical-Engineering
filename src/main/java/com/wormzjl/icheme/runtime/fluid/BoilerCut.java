package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.LongFunction;

/**
 * A boiler unit's line side (steam generation batch, plan section 3.3 "Nozzles and port nodes" and 8a WP3 step 6; the
 * account and log machinery of {@link DesalterCut}). A boiler's drum is no node of any island: each of its valved nozzles ends
 * its line at one fixed boundary node ({@link UnitPorts}), compiled from the boiler's registration, with an account behind it:
 * <ul>
 * <li>FEEDWATER, an inlet: a void at {@code P_high}, 1.1 times the stored drum set, whose valve takes the level law's target
 * into its account; the cycle ({@link BoilerOperation}) takes the account whole into the drum;</li>
 * <li>STEAM and BLOWDOWN, outlets: the cycle credits their accounts (the steam stated at {@code h_g} of the release floor, Q1;
 * the blowdown drum liquid at {@code h_f} with its tags and solids); a generator at the outlet, the stored set less the
 * outlet's loss ({@link BoilerLaws#outlet}), gives each into its line;</li>
 * <li>FUEL, an inlet: a void at 1.5 bar whose valve takes the firing's fuel (a fuel heater's; none in this package).</li>
 * </ul>
 * A header that takes less leaves the steam account full: an account is debited only by what its island booked, so the
 * release stops and the drum rises. Every plan reads its accounts as of its slice's start and waits until the cycle and the
 * islands that write them have booked through it. Arithmetic on the server thread; the accounts are facts ({@link BoilerUnit}),
 * the logs state.
 */
public final class BoilerCut implements IslandCoordinator.Ports {
    /**
     * A valved nozzle of a boiler, in its accounts' order: its port class, which of that class, whether an inlet. RELIEF (batch
     * 2026-12-09-boiler-revision, D4) is a fitted safety valve's outlet: no declared nozzle (index -1, which no port matches;
     * the outlet is the device's RELIEF port) and no built-in valve, its node the unit's safety outlet
     * ({@link UnitPorts#reliefPort}), a generator as STEAM's.
     */
    public enum Nozzle {
        FEEDWATER(PassiveNetwork.PhasePort.BULK,0,true),STEAM(PassiveNetwork.PhasePort.VAPOR,0,false),
        BLOWDOWN(PassiveNetwork.PhasePort.LIQUID,0,false),FUEL(PassiveNetwork.PhasePort.BULK,1,true),
        RELIEF(PassiveNetwork.PhasePort.VAPOR,-1,false);
        public final PassiveNetwork.PhasePort port;public final int index;public final boolean inlet;
        Nozzle(PassiveNetwork.PhasePort port,int index,boolean inlet){this.port=port;this.index=index;this.inlet=inlet;}
        /** The nozzle of the {@code index}-th declared port of class {@code port}, or null (never RELIEF). */
        public static Nozzle of(PassiveNetwork.PhasePort port,int index){for(var n:values())if(n.index>=0&&n.port==port&&n.index==index)return n;return null;}
        /** Whether it is one of the four declared nozzles, with a built-in valve at its slot (every one but RELIEF). */
        public boolean declared(){return index>=0;}
    }
    /** The tag the scale holds. */
    public static final String SCALE_TAG="hardness";
    /** The fuel void's pressure, Pa absolute [cand]. */
    static final double FUEL_PRESSURE=1.5e5;
    static final long RATE_TICKS=DesalterCut.RATE_TICKS;
    static final double TRACE_KG=DesalterCut.TRACE_KG;
    static final double DEADBAND=DesalterCut.DEADBAND;

    /** The compiled node of boiler {@code boiler}'s {@code nozzle}: its line's end ({@code far}). */
    public static long identity(long boiler,Nozzle nozzle,boolean far){
        if(nozzle==Nozzle.RELIEF)return far?UnitPorts.reliefPort(boiler):UnitPorts.reliefNear(boiler);
        return UnitPorts.identity(boiler,nozzle.ordinal(),far);
    }
    /** A port node: its boiler and its nozzle; {@code far} always true for a unit's node. */
    public record Port(long boiler,Nozzle nozzle,boolean far) {
        /** Whether it gives into its line (an outlet's); else it takes from it (an inlet's). */
        public boolean generator(){return far!=nozzle.inlet;}
        public PassiveNetwork.NodeKind kind(){return generator()?PassiveNetwork.NodeKind.GENERATOR:PassiveNetwork.NodeKind.VOID;}
        public long id(){return identity(boiler,nozzle,far);}
    }
    /** The port node {@code node} names read as a boiler's, or null for a node that is no unit's port (the caller checks the unit is a boiler). */
    public static Port port(long node){
        int slot=UnitPorts.slot(node);if(slot>=0)return new Port(UnitPorts.device(node),Nozzle.values()[slot],true);
        long relief=UnitPorts.reliefOwner(node);return relief>0?new Port(relief,Nozzle.RELIEF,true):null;
    }
    /** Whether {@code r} is a boiler unit: a vessel with boiler facts. */
    public static boolean cut(WorldTopologyLedger.Registration r){return r!=null&&r.device().kind()==TopologyCompiler.Kind.RESERVOIR&&r.spec().boiler()!=null;}
    /** Whether unit {@code id} of {@code topology} is a boiler: registered as one, or holding a boiler unit's facts. */
    static boolean boiler(WorldTopologyLedger topology,long id){return cut(topology.active().get(id))||topology.boiler(id)!=null;}
    /**
     * The drum set a boiler's {@code spec} holds stored, Pa: its boiler facts' set unless a fitted safety valve refuses it
     * ({@link FluidDeviceSpec#setRefused}, as a desalter's); 0 for none.
     */
    static double storedSet(FluidDeviceSpec spec){var b=spec.boiler();if(b==null)return 0;double p=b.set();return p>0&&!spec.refusesSet(p)?p:0;}
    /**
     * The pressure each port node of a boiler with {@code spec} stands at, Pa (plan section 3.3's table): the feedwater void at
     * {@code P_high}, the steam and blowdown generators at the outlet (the stored set less
     * 0.2 bar, {@link BoilerLaws#outlet}; they stay there while a controller holds the set lower), the fuel void at 1.5 bar, a fitted safety valve's
     * generator at its set; the ambient for every one while the stored set is refused (the unit then takes nothing).
     */
    static double pressure(FluidDeviceSpec spec,Nozzle nozzle) {
        double set=storedSet(spec);
        if(!(set>0)||spec.boiler()==null)return DesalterCut.NO_SET;
        return switch(nozzle){case FEEDWATER->BoilerLaws.high(set);case STEAM,BLOWDOWN->BoilerLaws.outlet(set);case FUEL->FUEL_PRESSURE;case RELIEF->spec.relief()>0?spec.relief():DesalterCut.NO_SET;};
    }
    /**
     * The port nodes' states of every boiler unit among {@code records}, put in {@code stock} under their identities, as a
     * desalter's are ({@link DesalterCut#boundaries}): the ambient at the node's pressure at the elevation of its nozzle's cell.
     * A fitted safety valve's node (batch 2026-12-09-boiler-revision, D4) is a generator at the valve's set, as STEAM's: it
     * gives the RELIEF account the cycle's lift credits into the valve's outlet pipe.
     */
    static void boundaries(Collection<WorldTopologyLedger.Registration> records,Map<Long,PassiveNetwork.Reservoir> stock,FluidThermodynamics model) {
        for(var r:records) {
            if(!cut(r))continue;var d=r.device();
            var seen=new EnumMap<PassiveNetwork.PhasePort,Integer>(PassiveNetwork.PhasePort.class);
            for(var port:d.ports()) {
                int index=seen.merge(port.port(),1,Integer::sum)-1;var nozzle=Nozzle.of(port.port(),index);if(nozzle==null)continue;
                var p=new Port(d.id(),nozzle,true);
                var state=com.wormzjl.icheme.science.fluid.network.NetworkReduction.ambient(model,pressure(r.spec(),nozzle));
                stock.put(p.id(),new PassiveNetwork.Reservoir(p.id(),port.cell().y(),state,p.kind()));
            }
            var relief=d.reliefPort();
            if(relief!=null&&r.spec().relief()>0) {
                long id=UnitPorts.reliefPort(d.id());
                var state=com.wormzjl.icheme.science.fluid.network.NetworkReduction.ambient(model,pressure(r.spec(),Nozzle.RELIEF));
                stock.put(id,new PassiveNetwork.Reservoir(id,relief.cell().y(),state,PassiveNetwork.NodeKind.GENERATOR));
            }
        }
    }

    private final WorldTopologyLedger topology;
    private final IslandCoordinator coordinator;
    private final LongFunction<Long> owner;
    private final SimulationTime time;
    private final List<String> axis;private final double[] weights;private final TagModel tags;
    private final BoilerOperation operation;

    private record Entry(long start,long end,boolean arrival,double[] moles,double energy,SolidInventory solids,TagSet tags,double mass) {}
    private record Key(long boiler,Nozzle nozzle) {}
    private final Map<Key,ArrayDeque<Entry>> logs=new HashMap<>();
    // What a plan of an island read (an outlet account's mass, or an inlet's planned rate) is the island's state, saved with
    // it: IslandCoordinator#portRead, keyed by the port node's identity. So are the dated wakes (IslandCoordinator#portWake).
    private final Map<Long,Long> booked=new HashMap<>(),asked=new HashMap<>();
    /** Per outlet account, the last cycle tick its readers were compared at ({@link #cycled}); memory only: see there. */
    private final Map<Key,Long> checked=new HashMap<>();
    private final Set<Long> growth=new LinkedHashSet<>();
    private long overdrawn,returned;
    private final Map<Key,Double> clamped=new LinkedHashMap<>();

    /** A control loop's plans for a boiler: its drum set (Pa), its blowdown target (kg/kg); NaN for none. */
    public interface Plans{double pressure(long id);double tds(long id);}
    private static final Plans NO_PLANS=new Plans(){public double pressure(long id){return Double.NaN;}public double tds(long id){return Double.NaN;}};
    private Plans controlPlans=NO_PLANS;
    public void controlPlans(Plans value){controlPlans=Objects.requireNonNull(value);}

    public BoilerCut(WorldTopologyLedger topology,IslandCoordinator coordinator,LongFunction<Long> owner,FluidThermodynamics world) {
        this.topology=Objects.requireNonNull(topology);this.coordinator=Objects.requireNonNull(coordinator);this.owner=Objects.requireNonNull(owner);
        this.time=world.time();this.axis=List.copyOf(world.components());this.weights=world.molecularWeights();this.tags=world.tagModel();
        operation=new BoilerOperation(this,topology,coordinator,owner,world);
    }
    /** The unit cycles. */
    public BoilerOperation operation(){return operation;}
    /** Components given beyond what an account held: 0 in a sound run. */
    public long overdrawn(){return overdrawn;}
    /** Generator bookings that sent moles or solids back into their account (logged RETURNED; credited, follow-up of batch review F5 and G2). */
    public long returned(){return returned;}
    /** The moles the accounts' clamps at 0 made: 0 in a sound run (the gates assert it). */
    public double clamped(){double sum=0;for(double c:clamped.values())sum+=c;return sum;}
    private void clamp(Key key,double moles){if(moles>0)clamped.merge(key,moles,Double::sum);}

    // ---------------- the sets in force ----------------

    /** Boiler {@code id}'s drum set in force, Pa: a controller's plan, never above the stored set, else the stored set; 0 for none. */
    double drumSet(long id,FluidDeviceSpec spec){return drumSet(controlPlans,id,spec);}
    /** Boiler {@code id}'s blowdown target in force, kg/kg: a plan inside the range, else its facts'. */
    double tdsSet(long id,FluidDeviceSpec spec){return tdsSet(controlPlans,id,spec);}
    /**
     * The drum set in force under {@code plans} (WP8: the cycle's set; the saved set in {@code spec} never moves): a plan
     * between the least set ({@link FluidDeviceSpec#MIN_RELIEF} plus the outlet's loss) and the stored set, else the stored set; 0 where the stored set is refused.
     */
    public static double drumSet(Plans plans,long id,FluidDeviceSpec spec) {
        double stored=storedSet(spec);if(!(stored>0)||spec.boiler()==null)return 0;
        double p=plans.pressure(id);
        return p>0?Math.max(FluidDeviceSpec.MIN_RELIEF+BoilerLaws.OUTLET_LOSS,Math.min(stored,p)):stored;
    }
    /** The blowdown target in force under {@code plans}, kg/kg: a plan clamped to 500 to 5000 mg/kg, else the saved one. */
    public static double tdsSet(Plans plans,long id,FluidDeviceSpec spec){double t=plans.tds(id);return t>0?Math.clamp(t,BoilerLaws.TDS_MIN,BoilerLaws.TDS_MAX):spec.boiler().tds();}
    /**
     * What a control loop holds of boiler {@code id}'s sets while its plans stand (WP8: its page's lines), each the value in
     * force as above; null for none. A plan on a refused stored set holds nothing: the unit takes nothing either way.
     */
    FluidView.BoilerHeld held(long id,FluidDeviceSpec spec){return held(controlPlans,id,spec);}
    /** What {@code plans} hold of boiler {@code id}'s sets, each the value in force; null for none. */
    public static FluidView.BoilerHeld held(Plans plans,long id,FluidDeviceSpec spec){
        var b=spec.boiler();if(b==null)return null;
        double p=plans.pressure(id);
        return FluidView.BoilerHeld.of(p>0&&storedSet(spec)>0?drumSet(plans,id,spec):null,plans.tds(id)>0?tdsSet(plans,id,spec):null);
    }
    /** Why boiler {@code id}'s stored set takes nothing (a notice), or null where it stands. */
    String pressureRefusal(FluidDeviceSpec spec) {
        var b=spec.boiler();if(b==null||!spec.refusesSet(b.set()))return null;
        return String.format(java.util.Locale.ROOT,"the drum set of %.0f kPa stands at or above the safety valve's set of %.0f kPa; the boiler takes nothing until its set lies below the valve's",b.set()/1000,spec.relief()/1000);
    }

    // ---------------- reads ----------------

    private boolean tagged(){return tags.tagCount()>0;}
    private TagSet less(TagSet a,TagSet b){return tags.set(tags.less(a.kg(),b.kg()));}
    private TagSet none(){return tags.set(new double[tags.tagCount()][axis.size()]);}
    private TagSet times(TagSet set,double share){var kg=set.kg();for(var row:kg)for(int c=0;c<row.length;c++)row[c]*=share;return tags.set(kg);}
    private double mass(double[] moles){return PortAccounts.mass(weights,moles);}
    BoilerUnit unit(long boiler){var u=topology.boiler(boiler);return u!=null?u:BoilerUnit.empty(boiler,axis.size());}
    TagSet tagsOf(DesalterUnit.Held h){return h.tags()==null?tags.defaults(h.account().moles()):AccountTags.onAxis(h.tags(),tags);}
    /** An account's contents: moles on the world list, energy, inert solids and tags on the world axis (null untagged). */
    record Held(double[] moles,double energy,SolidInventory solids,TagSet tags) {}
    private static double after(Entry e,long t){return e.end<=t?0:e.start>=t?1:(e.end-t)/(double)(e.end-e.start);}
    /** Account {@code nozzle} of {@code boiler} as of tick {@code t} (as {@link DesalterCut#asOf}). */
    Held asOf(long boiler,Nozzle nozzle,long t) {
        var key=new Key(boiler,nozzle);
        var h=unit(boiler).held(nozzle);
        var moles=h.account().moles().clone();double energy=h.account().energy();var solids=h.solids();var held=tagged()?tagsOf(h):null;
        var log=logs.get(key);
        if(log!=null)for(var e:log) {
            double f=after(e,t);if(f==0)continue;double sign=e.arrival?-1:1;
            for(int i=0;i<moles.length;i++)moles[i]=Math.max(0,moles[i]+sign*f*e.moles[i]);
            energy+=sign*f*e.energy;
            if(!e.solids.empty())solids=e.arrival?solids.less(e.solids.scale(f)):solids.plus(e.solids.scale(f));
            if(held!=null&&e.tags!=null)held=e.arrival?less(held,times(e.tags,f)):held.plus(times(e.tags,f));
        }
        return new Held(moles,energy,solids,held);
    }
    /**
     * The moles of the last cycle's take from account {@code nozzle} of {@code boiler} (a fuel burner's burn, WP4), from its live
     * log, else from its saved state's log (a load restores the logs at the first cycle); null for none.
     */
    double[] lastTaken(long boiler,Nozzle nozzle) {
        double[] last=null;
        var log=logs.get(new Key(boiler,nozzle));
        if(log!=null){for(var e:log)if(!e.arrival&&e.start==e.end)last=e.moles;return last;}
        var s=unit(boiler).state();
        if(s!=null)for(var e:s.logs())if(e.nozzle()==nozzle&&!e.arrival()&&e.start()==e.end()&&e.moles().length==axis.size())last=e.moles();
        return last;
    }
    /** Account {@code nozzle} of {@code boiler}'s mass as of {@code t}, kg. */
    double massAsOf(long boiler,Nozzle nozzle,long t){return mass(asOf(boiler,nozzle,t).moles);}
    private Entry lastCredit(Key key,long t) {
        var log=logs.get(key);if(log==null)return null;
        Entry last=null;for(var e:log)if(e.arrival&&e.start==e.end&&e.end<=t)last=e;
        return last;
    }

    // ---------------- the cycle's bookings ----------------

    /**
     * Books a cycle's move at {@code tick} on account {@code nozzle} of {@code boiler}: an arrival (a credit to an outlet) or a
     * gift (a take from an inlet) of these moles, energy, inert solids and tags (null: none). As {@link DesalterCut#moved}.
     */
    void moved(long boiler,Nozzle nozzle,long tick,boolean arrival,double[] moles,double energy,SolidInventory solids,TagSet tag) {
        var key=new Key(boiler,nozzle);var u=unit(boiler);var h=u.held(nozzle);
        var held=h.account().moles().clone();double heldEnergy=h.account().energy();var stock=h.solids();var kept=tagged()?tagsOf(h):null;
        double sign=arrival?1:-1;
        // A clamp at 0 makes moles no account gave: booked as the port's MINT record, as a booking's clamp is (batch review G3).
        var minted=new double[held.length];
        for(int i=0;i<held.length;i++){held[i]+=sign*moles[i];if(held[i]<0){if(held[i]<-1e-12*Math.max(1,moles[i])){overdrawn++;IChemE.LOGGER.error("boiler status=OVERDRAWN unit={} nozzle={} component={} short={}",boiler,nozzle,i,-held[i]);}clamp(key,-held[i]);minted[i]-=held[i];held[i]=0;}}
        topology.minted(minted);
        heldEnergy+=sign*energy;
        stock=arrival?stock.plus(solids):stock.less(solids);
        if(kept!=null&&tag!=null)kept=arrival?kept.plus(tag):less(kept,tag);
        topology.boiler(u.with(nozzle,new DesalterUnit.Held(new Account(held,heldEnergy),stock,kept==null?null:AccountTags.of(kept,h.tags(),tags))));
        logs.computeIfAbsent(key,k->new ArrayDeque<>()).addLast(new Entry(tick,tick,arrival,moles.clone(),energy,solids,tag,mass(moles)));
        if(!nozzle.inlet)woken(key,mass(held),tick,0);
    }
    /**
     * Every island but {@code except} (0: none) whose last plan read {@code key} at a value {@code now} moves past the deadband
     * solves against it from {@code tick}.
     */
    private void woken(Key key,double now,long tick,long except) {
        var takes=except==0&&!key.nozzle.inlet?coordinator.portReaders(identity(key.boiler,key.nozzle,false)):Map.<Long,Double>of();
        for(var read:coordinator.portReaders(identity(key.boiler,key.nozzle,true)).entrySet()) {
            if(read.getKey()==except)continue;
            double was=read.getValue();Double take=takes.get(read.getKey());
            // An outlet's account that no longer covers its plan's take over a cycle (a certified island replays it) also moves it.
            if(Math.abs(now-was)>DEADBAND*Math.max(now,was)+TRACE_KG||take!=null&&now<take)coordinator.portWake(read.getKey(),tick);
        }
    }
    /** What island {@code island}'s plan read of account {@code key} (state, the island's). */
    private void read(long island,Key key,double value){coordinator.portRead(island,identity(key.boiler,key.nozzle,true),value);}
    /** An outlet plan's take over one cycle (kg, its rate times the cycle), the island's state, on the near port's identity. */
    private void take(long island,Key key,double kg){coordinator.portRead(island,identity(key.boiler,key.nozzle,false),kg);}
    /** A cycle planned inlet {@code nozzle} of {@code boiler} anew at {@code tick}: each island whose plan read another rate solves against the new one. */
    void replanned(long boiler,Nozzle nozzle,double rate,long tick){woken(new Key(boiler,nozzle),rate,tick,0);}
    /** The logs of {@code boiler}'s accounts as saved state. */
    List<BoilerUnit.Entry> logs(long boiler) {
        var out=new ArrayList<BoilerUnit.Entry>();
        for(var n:Nozzle.values()) {
            var log=logs.get(new Key(boiler,n));if(log==null)continue;
            for(var e:log)out.add(new BoilerUnit.Entry(n,e.start,e.end,e.arrival,e.moles,e.energy,e.solids,e.tags==null?null:AccountTags.of(e.tags,null,tags),e.mass));
        }
        return out;
    }
    /** Restores {@code boiler}'s logs from saved state: those on the world list. */
    void restore(long boiler,List<BoilerUnit.Entry> saved) {
        for(var n:Nozzle.values())logs.remove(new Key(boiler,n));
        for(var e:saved) {
            if(e.moles().length!=axis.size())continue;
            logs.computeIfAbsent(new Key(boiler,e.nozzle()),k->new ArrayDeque<>()).addLast(new Entry(e.start(),e.end(),e.arrival(),e.moles(),e.energy(),e.solids(),e.tags()==null?null:AccountTags.onAxis(e.tags(),tags),e.mass()));
        }
    }

    // ---------------- the islands' ports ----------------

    /** The boiler port node {@code node} names, or null for a node that is no boiler's port. */
    private Port mine(long node){var p=port(node);return p!=null&&boiler(topology,p.boiler)?p:null;}
    @Override public boolean ready(long island,PassiveNetwork graph,long start) {
        boolean ready=true;
        for(var node:graph.reservoirs()){var p=mine(node.id());if(p!=null&&!operation.cycledThrough(p.boiler,start))ready=false;}
        // A kettle's tube side waits for its drum's cycles through its start, as its ports do (WP5).
        return ready&&operation.kettles().ready(graph,start,operation);
    }
    /**
     * A kettle's tube side's read of its drum (steam generation batch, plan section 3.4, WP5): the bath of the drum's last cycle
     * as of the slice start, T_sat and the film {@code 1/(1/h_boil + R)}; no partner while the drum is empty or stopped
     * ({@link KettleHeat#read}). Null for any other side.
     */
    @Override public com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Read heatRead(long side,long partner,long start,double seconds,double transit) {
        return operation.kettles().read(side,partner,start,operation);
    }
    /**
     * Every port island's slices end at its unit's cycle ticks (as a cooling tower's): an outlet's then plans on that cycle's
     * credit, and an inlet's takes the plan the cycle made from the cycle's tick on. An inlet's slice once ran past the tick on
     * the plan before it, and the feed a level step asked came 0 to 80 ticks late in a 100-tick cycle (batch
     * 2026-12-09-boiler-revision, BUILD_REVIEW.md: 1.01 of 2.74 kg/s booked).
     */
    @Override public long inputThrough(long island,PassiveNetwork graph,long committed) {
        long through=Long.MAX_VALUE;
        for(var node:graph.reservoirs()){var p=mine(node.id());if(p!=null)through=Math.min(through,BoilerOperation.cycleAfter(p.boiler,committed));}
        return through;
    }
    /** A certified port island replays to its boiler's next cycle and not past one that has not run (DesalterCut#replayThrough, D17). */
    @Override public long replayThrough(long island,PassiveNetwork graph,long committed) {
        long through=Long.MAX_VALUE;
        for(var node:graph.reservoirs()){var p=mine(node.id());if(p!=null){long next=operation.cycleDue(p.boiler);through=Math.min(through,next>=committed?next:BoilerOperation.cycleAfter(p.boiler,committed));}}
        return through;
    }
    /** After unit {@code boiler}'s cycle, each of its port islands is re-weighed: its replay may now reach the next cycle (as TowerCut#moved). */
    void reweigh(long boiler){for(var n:Nozzle.values()){Long island=owner.apply(identity(boiler,n,true));if(island!=null&&coordinator.certified(island))coordinator.reconsiderShaftInput(island);}}
    @Override public Map<Long,PortPlan> plans(long island,PassiveNetwork graph,IslandClock.Slice slice) {
        Map<Long,PortPlan> plans=null;
        for(var node:graph.reservoirs()) {
            var p=mine(node.id());if(p==null)continue;
            asked.merge(island,slice.startTick(),Math::max);
            var plan=plan(island,node,p,topology.active().get(p.boiler),slice);
            if(plan!=null){if(plans==null)plans=new HashMap<>();plans.put(node.id(),plan);}
        }
        return plans==null?Map.of():plans;
    }
    private PortPlan plan(long island,PassiveNetwork.Reservoir node,Port p,WorldTopologyLedger.Registration r,IslandClock.Slice slice) {
        long s=slice.startTick();long b=p.boiler;double dt=slice.seconds(time);
        operation.unit(b);
        if(!p.generator()) {
            // An inlet's void: the feed takes the level law's target, the fuel the firing's fuel, each the plan in force (no room:
            // the cycle takes the account whole).
            double target=cut(r)&&storedSet(r.spec())>0?operation.inletPlan(b,p.nozzle):0;
            if(!Double.isFinite(target)||target<0)target=0;
            read(island,new Key(b,p.nozzle),target);
            return new PortPlan(node.id(),node.id(),target,0,null);
        }
        if(!cut(r))return PortAccounts.idle(node,node.id());
        return give(island,node,new Key(b,p.nozzle),s,dt);
    }
    /**
     * An outlet's plan: its account as of {@code s} at the account's composition and energy per mole; the steam at the account
     * as of its last credit over two cycles, held through the cycle (at a steady load the account then stands at twice the
     * release after each credit, and every slice of the cycle gives the same rate); the blowdown
     * at the outlet law ({@link DesalterCut}'s form); never more than it holds over the slice.
     */
    private PortPlan give(long island,PassiveNetwork.Reservoir node,Key key,long s,double dt) {
        var held=asOf(key.boiler,key.nozzle,s);double total=0;for(double n:held.moles)total+=n;double m=mass(held.moles);
        read(island,key,m);take(island,key,0);
        if(!(m>TRACE_KG)||!(total>0)||!(dt>0))return PortAccounts.idle(node,node.id());
        var model=coordinator.model(island);
        var mine=PortAccounts.onIsland(model,axis,held.moles);
        if(mine==null){growth.add(key.boiler);return PortAccounts.idle(node,node.id());}
        double cycle=time.seconds(BoilerOperation.CYCLE_TICKS);
        double cap=m/dt*PortAccounts.TAKE_MARGIN,rate;
        if(key.nozzle==Nozzle.STEAM) {
            var credit=lastCredit(key,s);
            double basis=credit==null?m:mass(asOf(key.boiler,key.nozzle,credit.end).moles);
            read(island,key,basis);
            rate=Math.min(cap,basis/(2*cycle));
        } else rate=outletRate(key,s,m,cap);
        take(island,key,rate*cycle);
        var planned=held.tags==null?null:PortAccounts.tagsOnIsland(model.components(),axis,held.tags,model.tagModel());
        double h=held.energy/total;
        // The blowdown takes its whole account over a cycle: its bound is its own rate, so no valve target standing within the
        // deadband above it takes more than the account a certified island replays (the steam keeps the slice's cap: it plans
        // half its account per cycle).
        return new PortPlan(node.id(),node.id(),rate,node.state().temperature(),mine,held.solids,Double.isFinite(h)?h:Double.NaN,planned,key.nozzle==Nozzle.STEAM?cap:rate);
    }
    /** The outlet law of {@link DesalterCut} (the column's {@code outletPlan} form). */
    private double outletRate(Key key,long s,double m,double cap) {
        double cycle=time.seconds(BoilerOperation.CYCLE_TICKS);
        var credit=lastCredit(key,s);
        // The shared margin (PortAccounts#TAKE_MARGIN) under the whole account: a certified island replays its interval's
        // take each cycle, and a credit a rounding smaller would otherwise be overdrawn (follow-up "cut-unit outlets certify").
        if(credit==null||!(credit.mass>0))return Math.min(cap,PortAccounts.TAKE_MARGIN*m/cycle);
        double produced=credit.mass/cycle,held=mass(asOf(key.boiler,key.nozzle,credit.end).moles);
        return Math.min(cap,PortAccounts.TAKE_MARGIN*Math.max(PortAccounts.outletRate(produced,held,produced*cycle,cap),m/(2*cycle)));
    }
    /** Queues the growth of each outlet port island of {@code boiler} whose list lacks a compound the unit holds anywhere. */
    void growOutlets(long boiler) {
        var u=topology.boiler(boiler);if(u==null||growth.contains(boiler))return;
        for(var n:Nozzle.values()) {
            if(n.inlet)continue;
            Long island=owner.apply(identity(boiler,n,true));if(island==null)continue;
            var list=coordinator.model(island).components();
            for(var h:u.holdings()){var m=h.account().moles();for(int i=0;i<m.length;i++)if(m[i]>0&&!list.contains(axis.get(i))){growth.add(boiler);return;}}
        }
    }
    /** Queues, through {@code submit}, an edit of every boiler whose account holds a compound a port's island does not carry. */
    public void grow(Consumer<List<WorldTopologyLedger.Edit>> submit) {
        if(growth.isEmpty())return;
        var waiting=List.copyOf(growth);growth.clear();
        for(long device:waiting) {
            var r=topology.latest().get(device);if(r==null||topology.pending(device))continue;
            submit.accept(List.of(new WorldTopologyLedger.Edit(device,new WorldTopologyLedger.Registration(r.device(),r.spec(),Math.addExact(r.revision(),1)))));
        }
    }
    /**
     * The compounds port node {@code node} may give, for its island's list: Water, and those its boiler's accounts and contents
     * hold. For a unit the caller knows is a boiler: a compile reads the kind from the registrations it holds, so the boiler's
     * own batch names Water before the ledger has the boiler (batch review F1).
     */
    public Set<String> compoundsOf(long node) {
        var p=port(node);if(p==null||!p.generator())return Set.of();
        var found=new TreeSet<String>();found.add(com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator.WATER);
        var u=topology.boiler(p.boiler);if(u==null)return found;
        for(var h:u.holdings()){var held=h.account().moles();for(int i=0;i<held.length;i++)if(held[i]>0)found.add(axis.get(i));}
        return found;
    }

    /** What the island's port nodes took and gave over {@code start} to {@code end}: an arrival into an account, a gift out of it. */
    @Override public void booked(long island,PassiveNetwork graph,long start,long end,PassiveIntervalSolver.Result result) {
        if(end<=start)return;
        boolean holds=false;for(var node:graph.reservoirs())if(mine(node.id())!=null){holds=true;break;}
        if(!holds)return;
        booked.merge(island,end,Math::max);
        Map<Long,double[]> moles=null;Map<Long,Double> energy=null;Map<Long,SolidInventory[]> solids=null;
        var own=coordinator.model(island).components();
        for(var b:result.boundaries()) {
            if(b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE||mine(b.nodeId())==null)continue;
            if(moles==null){moles=new TreeMap<>();energy=new HashMap<>();solids=new HashMap<>();}
            var sum=moles.computeIfAbsent(b.nodeId(),id->new double[axis.size()]);var n=PortAccounts.onWorld(island,own,axis,b.moles());for(int i=0;i<n.length;i++)sum[i]+=n[i];
            energy.merge(b.nodeId(),b.totalEnergyJoule(),Double::sum);PortAccounts.solids(solids,b);
        }
        if(moles==null)return;
        Map<Long,TagSet[]> moved=tagged()?PortAccounts.tagsMoved(island,own,axis,tags,result,moles):Map.of();
        for(var e:moles.entrySet())credit(island,mine(e.getKey()),e.getValue(),energy.get(e.getKey()),solids.get(e.getKey()),moved.get(e.getKey()),start,end);
        operation.booked();
    }
    /** Books one node's transfer into its nozzle's account, logs it, and dates a wake for each reader whose plan it moves. */
    private void credit(long island,Port p,double[] n,double joule,SolidInventory[] solid,TagSet[] tag,long start,long end) {
        var key=new Key(p.boiler,p.nozzle);var u=unit(p.boiler);var h=u.held(p.nozzle);
        var held=h.account().moles();double energy=h.account().energy();var stock=h.solids();var kept=tagged()?tagsOf(h):null;
        var entries=new ArrayList<Entry>(2);
        if(!p.generator()) {
            var arrived=new double[n.length];double back=0;for(int i=0;i<n.length;i++){arrived[i]=Math.max(0,-n[i]);back+=Math.max(0,n[i]);}
            // Solids out of a void into the island ({@code solid[0]}) are back flow as its moles are: no account gave them.
            if(back>1e-12||!solid[0].empty())IChemE.LOGGER.error("boiler status=REVERSED unit={} nozzle={} side=void mol={} solidsKg={}",p.boiler,p.nozzle,back,solid[0].massKg());
            if(back>0)topology.minted(PortAccounts.back(n));
            var melted=PortAccounts.melt(solid[1],axis,weights,arrived);double came=-joule+melted.energy();
            var inert=melted.inert();var taken=kept==null?null:PortAccounts.arrived(tags,tag,axis.size());
            for(int i=0;i<held.length;i++)held[i]+=arrived[i];energy+=came;stock=stock.plus(inert);if(kept!=null)kept=kept.plus(taken);
            entries.add(new Entry(start,end,true,arrived,came,inert,taken,mass(arrived)));
        } else {
            var minted=new double[n.length];
            var gift=PortAccounts.give(held,energy,kept,stock,n,joule,solid,tag==null?null:tag[0],tag==null?null:tag[1],tags,axis,weights,(i,was,g)->{overdrawn++;IChemE.LOGGER.error("boiler status=OVERDRAWN unit={} nozzle={} component={} held={} given={}",p.boiler,p.nozzle,i,was,g);},minted);
            clamp(key,gift.clamped());topology.minted(minted);
            if(gift.back()>1e-12||!gift.returnedSolids().empty()){returned++;IChemE.LOGGER.warn("boiler status=RETURNED unit={} nozzle={} side=generator mol={}",p.boiler,p.nozzle,gift.back());}
            energy=gift.energy();kept=gift.tags();stock=gift.stock();
            // The gift's row carries the booking's whole energy; the return (its moles with its crystals melted in, its inert
            // solids, and the tags booked into the port, which may come without moles), an arrival over the same span, carries
            // its crystals' melting energy.
            entries.add(new Entry(start,end,false,gift.given(),joule,solid[0],tag==null?null:tag[0],mass(gift.given())));
            if(gift.returnedAny()||kept!=null&&tag!=null&&tag[1]!=null&&!tag[1].zero())entries.add(new Entry(start,end,true,gift.returned(),gift.returnedEnergy(),gift.returnedSolids(),kept==null?null:tag!=null&&tag[1]!=null?tag[1]:none(),mass(gift.returned())));
        }
        topology.boiler(u.with(p.nozzle,new DesalterUnit.Held(new Account(held,energy),stock,kept==null?null:AccountTags.of(kept,h.tags(),tags))));
        logs.computeIfAbsent(key,k->new ArrayDeque<>()).addAll(entries);
        // The saved state's logs follow every booking, not only the cycle's save (BoilerOperation#save), as DesalterCut's.
        var v=unit(p.boiler);var st=v.state();
        if(st!=null)topology.boiler(v.withState(new BoilerUnit.State(st.nextCycle(),st.level(),st.salts(),st.feed(),st.firing(),st.fuel(),st.out(),st.in(),logs(p.boiler))));
        // The booking island's own debit is what its plan gave, never a new input to it: only the other readers are compared.
        // Its plan's inputs move at the cycle ({@link #moved}, {@link #cycled}).
        if(!p.nozzle.inlet)woken(key,mass(held),end,island);
    }
    /**
     * At each outlet account's cycle tick, its readers compared with the account as the cycle left it: a cycle that credited
     * nothing books no move ({@link #moved}), and a certified island would otherwise replay a plan whose account no longer
     * refills (firing stopped, BOIL_DRY) until it overdrew. A key seen for the first time (a load) is compared from its next
     * cycle: by then the saving world had compared it at the same tick.
     */
    private void cycled() {
        for(var key:List.copyOf(logs.keySet())) {
            if(key.nozzle.inlet)continue;
            long next=operation.nextCycle(key.boiler);if(next==Long.MAX_VALUE)continue;
            long last=next-BoilerOperation.CYCLE_TICKS;Long was=checked.put(key,last);
            if(was!=null&&last>was)woken(key,massAsOf(key.boiler,key.nozzle,last),last,0);
        }
    }
    @Override public void decide() {
        operation.decide();
        cycled();
        flushWakes();
        prune();retire();
    }
    /** The dated wakes: each island acts on its new plan as of the wake's tick. */
    void flushWakes() {
        coordinator.flushPortWakes();
    }
    /** Drops each log's entries no reader can ask for again (as {@link DesalterCut}'s). */
    private void prune() {
        for(var e:logs.entrySet()) {
            var key=e.getKey();long floor=operation.nextCycle(key.boiler);boolean known=true;
            Long island=owner.apply(identity(key.boiler,key.nozzle,true));
            if(island!=null){Long a=asked.get(island);if(a==null)known=false;else floor=Math.min(floor,a);}
            var log=e.getValue();
            if(known&&floor!=Long.MAX_VALUE)PortAccounts.keep(log,Entry::end,floor-RATE_TICKS-BoilerOperation.CYCLE_TICKS);
            while(log.size()>4096)log.removeFirst();
        }
    }
    /** A boiler no longer registered as a unit leaves with its accounts, contents and scale, booked as destroyed. */
    private void retire() {
        if(topology.boilers().isEmpty())return;
        for(long id:List.copyOf(topology.boilers().keySet()))if(!cut(topology.active().get(id))){topology.removeBoiler(id);logs.keySet().removeIf(k->k.boiler==id);checked.keySet().removeIf(k->k.boiler==id);operation.forget(id);}
    }
}
