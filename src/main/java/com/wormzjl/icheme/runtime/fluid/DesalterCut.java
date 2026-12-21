package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.fluid.SimulationTime;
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
 * A desalter unit's line side (batch 2026-11-26-desalter-unit, {@code DESALTER_UNIT_PLAN.md}; from the island cut of batch
 * 2026-11-24-test-world-desalter). Every grid desalter is a unit (option O-a (a1)): its vessel is no node of any island, and
 * each of its four nozzles ends its line at one fixed boundary node, compiled from the desalter's registration
 * ({@link PhysicalFluidTopology#compile}), with an account behind it:
 * <ul>
 * <li>an inlet (crude, wash): the line ends at a void whose planned valve takes the crude valve's set (the wash valve's
 * ratio of the crude account's arrivals), into its account; the unit cycle ({@link DesalterOperation}) takes the account into
 * the vessel's contents;</li>
 * <li>an outlet (oil, brine): the cycle credits its account from the contents; a generator gives it into the downstream
 * line, each cycle's credit flat over the next cycle ({@link #outletRate}).</li>
 * </ul>
 * A full downstream pushes back through room ({@link #room}): a reader that stops taking shuts what feeds its account, never a
 * wait. Every plan reads its accounts as of its slice's start (a fence of 0, as a column's), and waits until the cycle and
 * the islands that write them have booked through it. Arithmetic on the server thread; the accounts are facts
 * ({@link DesalterUnit}), the logs state.
 */
public final class DesalterCut implements IslandCoordinator.Ports {
    /** A valved nozzle of a desalter, in its accounts' order: its port class, which of that class, whether an inlet. */
    public enum Nozzle {
        CRUDE(PassiveNetwork.PhasePort.BULK,0,true),WASH(PassiveNetwork.PhasePort.BULK,1,true),
        OIL(PassiveNetwork.PhasePort.BOOT_HC,0,false),BRINE(PassiveNetwork.PhasePort.BOOT_WATER,0,false);
        public final PassiveNetwork.PhasePort port;public final int index;public final boolean inlet;
        Nozzle(PassiveNetwork.PhasePort port,int index,boolean inlet){this.port=port;this.index=index;this.inlet=inlet;}
        /** The nozzle of the {@code index}-th declared port of class {@code port}, or null. */
        public static Nozzle of(PassiveNetwork.PhasePort port,int index){for(var n:values())if(n.port==port&&n.index==index)return n;return null;}
    }
    /** The window, online ticks, over which an account's arrival and gift rates are read (longer than any slice and four cycles). */
    static final long RATE_TICKS=400;
    /** The pressure a port node stands at where its vessel has no set, Pa: the ambient (its unit takes nothing). */
    static final double NO_SET=101325;
    /** Below this mass an account gives nothing and has room, kg. */
    static final double TRACE_KG=1e-6;
    /** A planned mass within this share of the one a reader read leaves its plan where it stands (no wake). */
    static final double DEADBAND=com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.VALVE_DEADBAND;

    /**
     * The compiled node of desalter {@code desalter}'s {@code nozzle}: its line's end ({@code far}). The vessel's side ({@code far}
     * false) was island D's near node in the island cut and is no node of a unit; its identity stays reserved.
     */
    public static long identity(long desalter,Nozzle nozzle,boolean far){return UnitPorts.identity(desalter,nozzle.ordinal(),far);}
    /** A port node: its desalter and its nozzle; {@code far} always true for a unit's node. */
    public record Port(long desalter,Nozzle nozzle,boolean far) {
        /** Whether it gives into its line (an outlet's); else it takes from it (an inlet's). */
        public boolean generator(){return far!=nozzle.inlet;}
        public PassiveNetwork.NodeKind kind(){return generator()?PassiveNetwork.NodeKind.GENERATOR:PassiveNetwork.NodeKind.VOID;}
        public long id(){return identity(desalter,nozzle,far);}
    }
    /** The port node {@code node} names, or null for any other node (a unit has only far nodes). */
    public static Port port(long node) {
        int slot=UnitPorts.slot(node);if(slot<0)return null;
        return new Port(UnitPorts.device(node),Nozzle.values()[slot],true);
    }
    /** A fitted safety outlet's boundary is separate from the four process accounts. */
    public static long reliefPort(long desalter){return UnitPorts.reliefPort(desalter);}
    /** The desalter owning this safety outlet boundary, or zero for another node. */
    public static long reliefOwner(long node){return UnitPorts.reliefOwner(node);}
    /** Whether {@code r} is a desalter unit: a vessel with grids (option O-a (a1): every one; one with no set takes nothing). */
    public static boolean cut(WorldTopologyLedger.Registration r){return r!=null&&r.device().kind()==TopologyCompiler.Kind.RESERVOIR&&r.spec().gridArea()>0;}
    /** The pressure a port node stands at, Pa: its vessel's set {@code set} (the ambient where it has none). */
    static double pressure(double set){return set>0?set:NO_SET;}
    /**
     * The port nodes' states of every desalter unit among {@code records}, put in {@code stock} under their identities, as a
     * buffered burner's firebox is ({@link PhysicalRegistry#addBurnerSinks}): the ambient at the node's pressure
     * ({@link com.wormzjl.icheme.science.fluid.network.NetworkReduction#ambient}, a pressure and never a fluid, owner
     * decision D55) at the elevation of its nozzle's cell. A generator's plan restates it at every slice. A port node is the
     * first boundary of its island (its identity is the lowest), so the island's junctions are built as placeholders on it
     * ({@code PhysicalFluidTopology}, option (z4)), which take what first reaches them (batch 2026-11-26-desalter-unit, step
     * 5): no port's nitrogen seeds the line.
     */
    static void boundaries(Collection<WorldTopologyLedger.Registration> records,Map<Long,PassiveNetwork.Reservoir> stock,FluidThermodynamics model) {
        for(var r:records) {
            if(!cut(r))continue;var d=r.device();double set=storedSet(r.spec());
            var seen=new EnumMap<PassiveNetwork.PhasePort,Integer>(PassiveNetwork.PhasePort.class);
            for(var port:d.ports()) {
                int index=seen.merge(port.port(),1,Integer::sum)-1;var nozzle=Nozzle.of(port.port(),index);if(nozzle==null)continue;
                var p=new Port(d.id(),nozzle,true);
                var state=com.wormzjl.icheme.science.fluid.network.NetworkReduction.ambient(model,pressure(set));
                stock.put(p.id(),new PassiveNetwork.Reservoir(p.id(),port.cell().y(),state,p.kind()));
            }
            var relief=d.reliefPort();
            if(relief!=null&&r.spec().relief()>0) {
                // The vessel runs at the prescribed pressure. Its pressure safety valve stays closed in this model: its node
                // stands at the stored set in force, which no writer leaves at or above the valve's set (FluidDeviceSpec.setRefused:
                // a valve edit, a structure's re-registration) and which storedSet refuses where one still does (the ambient
                // then, below every valve's least set). Its run is a branch forbidden both ways besides (PhysicalFluidTopology,
                // the cut desalter's relief): it passes nothing, and no stated pressure here asks it to.
                long id=reliefPort(d.id());
                var state=com.wormzjl.icheme.science.fluid.network.NetworkReduction.ambient(model,pressure(set));
                stock.put(id,new PassiveNetwork.Reservoir(id,relief.cell().y(),state,PassiveNetwork.NodeKind.GENERATOR));
            }
        }
    }

    private final WorldTopologyLedger topology;
    private final IslandCoordinator coordinator;
    private final LongFunction<Long> owner;
    private final SimulationTime time;
    private final List<String> axis;private final double[] weights;private final TagModel tags;
    /** The unit cycles (plan section 3.3). */
    private final DesalterOperation operation;

    /** A booking at a nozzle (state): an arrival into its account or a gift out of it, over {@code start} to {@code end} (one tick, {@code start == end}, for a cycle's take or credit). */
    private record Entry(long start,long end,boolean arrival,double[] moles,double energy,SolidInventory solids,TagSet tags,double mass) {}
    private record Key(long desalter,Nozzle nozzle) {}
    private final Map<Key,ArrayDeque<Entry>> logs=new HashMap<>();
    // What a plan of an island read of an account (its mass) is the island's state, saved with it: IslandCoordinator#portRead,
    // keyed by the port node's identity. So are the dated wakes (IslandCoordinator#portWake).
    /** Per outlet account, the last cycle tick its readers were compared at ({@link #cycled}); memory only: see there. */
    private final Map<Key,Long> checked=new HashMap<>();
    /** Per island, the end of its last booking; per island, the last slice start it planned (state). */
    private final Map<Long,Long> booked=new HashMap<>(),asked=new HashMap<>();
    /** The writers a ready check found behind, to ask the coordinator at the next decision point; those it answered. */
    private record Wait(long island,long tick) {}
    private final Set<Wait> waits=new LinkedHashSet<>();
    private final Map<Long,Long> passed=new HashMap<>();
    /** The desalters whose islands must grow before a generator gives (a registration bump, as a column's port's). */
    private final Set<Long> growth=new LinkedHashSet<>();
    private long overdrawn,returned;
    /** The moles each account's clamps at 0 made ({@link PortAccounts#take}), by account; none in a sound run. */
    private final Map<Key,Double> clamped=new LinkedHashMap<>();

    /**
     * @param owner a port node's island ({@link PhysicalRegistry#portOwner}), null for none
     * @param world the world model: its list, molar masses and tag axis
     */
    public DesalterCut(WorldTopologyLedger topology,IslandCoordinator coordinator,LongFunction<Long> owner,FluidThermodynamics world) {
        this.topology=Objects.requireNonNull(topology);this.coordinator=Objects.requireNonNull(coordinator);this.owner=Objects.requireNonNull(owner);
        this.time=world.time();this.axis=List.copyOf(world.components());this.weights=world.molecularWeights();this.tags=world.tagModel();
        operation=new DesalterOperation(this,topology,coordinator,owner,world);
    }
    /** The unit cycles: where their tables are solved and their fields draw power. */
    public DesalterOperation operation(){return operation;}
    /**
     * A control loop's plans for a desalter (control system brief 17): its pressure control set (Pa absolute), its interface
     * height (m over its body bottom), its crude feed (kg/s) and its wash ratio; NaN for none. The saved spec does not change.
     */
    public interface Plans{double pressure(long id);double interfaceHeight(long id);double feed(long id);double ratio(long id);}
    private static final Plans NO_PLANS=new Plans(){public double pressure(long id){return Double.NaN;}public double interfaceHeight(long id){return Double.NaN;}public double feed(long id){return Double.NaN;}public double ratio(long id){return Double.NaN;}};
    private Plans controlPlans=NO_PLANS;
    public void controlPlans(Plans value){controlPlans=Objects.requireNonNull(value);}
    /**
     * The pressure control set a desalter's {@code spec} holds in force, Pa: its stored set (the player's, else its design
     * operating pressure, {@link FluidDeviceSpec#controlPressure}) unless a fitted safety valve refuses it (owner decision D7
     * of the Codex GUI/runtime review, {@link FluidDeviceSpec#setRefused}: the valve stays a closed branch, so the vessel never
     * runs at its set); 0 for none. No writer stores a refused set; one that still reaches the cycle (a save from before the
     * rule) holds none, so the unit takes nothing and its cycle names why ({@link #pressureRefusal}). Its port nodes stand at
     * it ({@link #boundaries}).
     */
    static double storedSet(FluidDeviceSpec spec){double p=spec.controlPressure();return p>0&&!spec.refusesSet(p)?p:0;}
    /**
     * Desalter {@code id}'s pressure control set in force, Pa: a controller's plan, held inside the control valve's range,
     * else its {@link #storedSet}. A plan the safety valve refuses, as the stored set is refused, leaves the stored set in
     * force and the unit's cycle names it ({@link #pressureRefusal}), as a column's refused plan keeps its saved set points.
     */
    double pressureSet(long id,FluidDeviceSpec spec){double p=plannedPressure(id);return p>0&&!spec.refusesSet(p)?p:storedSet(spec);}
    /** Desalter {@code id}'s planned pressure set inside the control valve's range, Pa; NaN for no plan. */
    private double plannedPressure(long id){double p=controlPlans.pressure(id);return p>0?Math.clamp(p,FluidDeviceSpec.MIN_RELIEF,FluidDeviceSpec.MAX_RELIEF):Double.NaN;}
    /**
     * Why desalter {@code id}'s pressure set in force is not the one asked (a notice of its unit's status), or null where
     * none is refused: a controller's plan, the stored set, or both, at or above the safety valve's set ({@link #pressureSet}).
     */
    String pressureRefusal(long id,FluidDeviceSpec spec){
        double p=plannedPressure(id),s=spec.controlPressure(),r=spec.relief();
        if(p>0&&!spec.refusesSet(p))return null;
        boolean plan=p>0,stored=s>0&&spec.refusesSet(s);
        var f=java.util.Locale.ROOT;
        if(plan&&!stored)return String.format(f,"a controller's plan of %.0f kPa stands at or above the safety valve's set of %.0f kPa; the vessel's own set of %.0f kPa kept",p/1000,r/1000,s/1000);
        if(!stored)return null;
        return (plan?String.format(f,"a controller's plan of %.0f kPa and the vessel's own set of %.0f kPa stand",p/1000,s/1000):String.format(f,"the vessel's own set of %.0f kPa stands",s/1000))
                +String.format(f," at or above the safety valve's set of %.0f kPa; the vessel takes nothing until its set lies below the valve's",r/1000);
    }
    /** Desalter {@code id}'s interface height in force, m: a plan inside the vessel's range ({@link FluidDeviceSpec#interfaceTakes}), else its spec's. */
    double interfaceSet(long id,FluidDeviceSpec spec){double h=controlPlans.interfaceHeight(id);return h>0?Math.min(h,Math.nextDown(.9*spec.geometry().height())):spec.interfaceSet();}
    /** Desalter {@code id}'s crude feed in force, kg/s: a plan of 0 to the crude valve's most, else its spec's. */
    double feedSet(long id,FluidDeviceSpec spec){double f=controlPlans.feed(id);return f>=0?Math.min(f,com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_FEED_RATE):spec.feedSet();}
    /** Desalter {@code id}'s wash ratio in force: a plan of 0 to the wash valve's most, else its spec's. */
    double ratioSet(long id,FluidDeviceSpec spec){double w=controlPlans.ratio(id);return w>=0?Math.min(w,com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_WASH_RATIO):spec.ratioSet();}
    /**
     * What a control loop holds of desalter {@code id}'s sets while its plans stand, each the value in force as above (brief
     * 17: its page's lines); null for none. A refused pressure plan holds nothing: the spec's set acts.
     */
    FluidView.DesalterHeld held(long id,FluidDeviceSpec spec){
        double p=plannedPressure(id);
        return FluidView.DesalterHeld.of(p>0&&!spec.refusesSet(p)?p:null,controlPlans.interfaceHeight(id)>0?interfaceSet(id,spec):null,
                controlPlans.feed(id)>=0?feedSet(id,spec):null,controlPlans.ratio(id)>=0?ratioSet(id,spec):null);
    }
    /** Components given beyond what an account held (logged OVERDRAWN): 0 in a sound run. */
    public long overdrawn(){return overdrawn+operation.overdrawn();}
    /** Generator bookings that sent moles or solids back into their account (logged RETURNED; credited, follow-up of batch review F5 and G2). */
    public long returned(){return returned;}
    /** The moles the accounts' clamps at 0 made, summed over every account: 0 in a sound run (the gates assert it). */
    public double clamped(){double sum=0;for(double c:clamped.values())sum+=c;return sum;}
    private void clamp(Key key,double moles){if(moles>0)clamped.merge(key,moles,Double::sum);}

    // ---------------- reads ----------------

    private boolean tagged(){return tags.tagCount()>0;}
    private TagSet less(TagSet a,TagSet b){return tags.set(tags.less(a.kg(),b.kg()));}
    private TagSet none(){return tags.set(new double[tags.tagCount()][axis.size()]);}
    private TagSet times(TagSet set,double share){var kg=set.kg();for(var row:kg)for(int c=0;c<row.length;c++)row[c]*=share;return tags.set(kg);}
    private double mass(double[] moles){return PortAccounts.mass(weights,moles);}
    DesalterUnit unit(long desalter){var u=topology.desalter(desalter);return u!=null?u:DesalterUnit.empty(desalter,axis.size());}
    TagSet tagsOf(DesalterUnit.Held h){return h.tags()==null?tags.defaults(h.account().moles()):AccountTags.onAxis(h.tags(),tags);}
    /** An account's contents: moles on the world list, energy, inert solids and tags on the world axis (null untagged). */
    record Held(double[] moles,double energy,SolidInventory solids,TagSet tags) {}
    /** The share of {@code e} that lies after {@code t}: a span by time, a one-tick booking whole or not at all. */
    private static double after(Entry e,long t){return e.end<=t?0:e.start>=t?1:(e.end-t)/(double)(e.end-e.start);}
    /**
     * Account {@code nozzle} of {@code desalter} as of tick {@code t}: what it holds now, less every arrival booked after
     * {@code t} and plus every gift booked after it, a span across {@code t} shared by time. A cycle's take or credit at
     * {@code t} is in it.
     */
    Held asOf(long desalter,Nozzle nozzle,long t) {
        var key=new Key(desalter,nozzle);
        var h=unit(desalter).held(nozzle);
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
     * Account {@code key}'s arrival (or gift) rate as of {@code t}, kg/s: what was booked over the window before {@code t}, a
     * span by its share inside it, a one-tick booking whole where its tick is inside it.
     */
    private double rate(Key key,long t,boolean arrival) {
        var log=logs.get(key);if(log==null)return 0;
        long from=t-RATE_TICKS;double kg=0;
        for(var e:log) {
            if(e.arrival!=arrival)continue;
            if(e.end==e.start){if(e.end>from&&e.end<=t)kg+=e.mass;continue;}
            long overlap=Math.min(e.end,t)-Math.max(e.start,from);
            if(overlap>0)kg+=e.mass*overlap/(double)(e.end-e.start);
        }
        return kg/time.seconds(RATE_TICKS);
    }
    /**
     * The room of account {@code nozzle} of {@code desalter} as of {@code t}, 0 to 1 (plan section 3.6, back-pressure by room):
     * 1 while it holds a trace; 0 while it holds more and nothing came or went over the window; else
     * {@code clamp(2 − m / (r T), 0, 1)}, {@code r} the larger of its arrival and gift rates and {@code T} one cycle plus
     * {@code slice} seconds (option O-d (c1a)): an account the cycle empties or fills each cycle holds at most
     * {@code r (C + slice)} at a reading, so a reader that takes all it plans leaves room 1; one that stops taking lets its
     * account fill, and the room closes.
     */
    double room(long desalter,Nozzle nozzle,long t,double slice) {
        var key=new Key(desalter,nozzle);double m=mass(asOf(desalter,nozzle,t).moles);
        if(!(m>TRACE_KG))return 1;
        double r=Math.max(rate(key,t,false),rate(key,t,true));if(!(r>0))return 0;
        double span=time.seconds(DesalterOperation.CYCLE_TICKS)+Math.max(0,slice);
        return Math.max(0,Math.min(1,2-m/(r*span)));
    }
    private double room(long island,Key key,long t,double slice) {
        double m=mass(asOf(key.desalter,key.nozzle,t).moles);read(island,key,m);
        double room=room(key.desalter,key.nozzle,t,slice);
        // The room stays 1 while the account holds at most r T (above a trace); where it is already below 1 every move counts.
        double r=Math.max(rate(key,t,false),rate(key,t,true)),span=time.seconds(DesalterOperation.CYCLE_TICKS)+Math.max(0,slice);
        take(island,key,room<1||!(r>0)?0:Math.max(TRACE_KG,r*span));
        return room;
    }
    /** The last cycle's credit to outlet {@code nozzle} at or before {@code t}: its tick and its mass, or null for none in the log. */
    private Entry lastCredit(Key key,long t) {
        var log=logs.get(key);if(log==null)return null;
        Entry last=null;for(var e:log)if(e.arrival&&e.start==e.end&&e.end<=t)last=e;
        return last;
    }

    // ---------------- the cycle's bookings ----------------

    /**
     * Books a cycle's move at {@code tick} on account {@code nozzle} of {@code desalter}: an arrival (a credit to an outlet) or
     * a gift (a take from an inlet) of these moles, energy, inert solids and tags (null: none). The account is a fact, changed at
     * once; the one-tick entry is in its log for the plans that read it as of an earlier tick; each island whose last plan read
     * the account at a mass this moves past the deadband solves against it from {@code tick}.
     */
    void moved(long desalter,Nozzle nozzle,long tick,boolean arrival,double[] moles,double energy,SolidInventory solids,TagSet tag) {
        var key=new Key(desalter,nozzle);var u=unit(desalter);var h=u.held(nozzle);
        var held=h.account().moles().clone();double held_energy=h.account().energy();var stock=h.solids();var kept=tagged()?tagsOf(h):null;
        double sign=arrival?1:-1;
        // A clamp at 0 makes moles no account gave: booked as the port's MINT record, as a booking's clamp is (batch review G3).
        var minted=new double[held.length];
        for(int i=0;i<held.length;i++){held[i]+=sign*moles[i];if(held[i]<0){if(held[i]<-1e-12*Math.max(1,moles[i])){overdrawn++;IChemE.LOGGER.error("desalter status=OVERDRAWN unit={} nozzle={} component={} short={}",desalter,nozzle,i,-held[i]);}clamp(key,-held[i]);minted[i]-=held[i];held[i]=0;}}
        topology.minted(minted);
        held_energy+=sign*energy;
        stock=arrival?stock.plus(solids):stock.less(solids);
        if(kept!=null&&tag!=null)kept=arrival?kept.plus(tag):less(kept,tag);
        topology.desalter(u.with(nozzle,new DesalterUnit.Held(new Account(held,held_energy),stock,kept==null?null:AccountTags.of(kept,h.tags(),tags))));
        logs.computeIfAbsent(key,k->new ArrayDeque<>()).addLast(new Entry(tick,tick,arrival,moles.clone(),energy,solids,tag,mass(moles)));
        woken(key,mass(held),tick,0);
    }
    /**
     * Every island but {@code except} (0: none) whose last plan read {@code key} at a mass {@code now} moves past the deadband
     * solves against it from {@code tick}.
     */
    private void woken(Key key,double now,long tick,long except) {
        var bounds=coordinator.portReaders(identity(key.desalter,key.nozzle,false));
        for(var read:coordinator.portReaders(identity(key.desalter,key.nozzle,true)).entrySet()) {
            long island=read.getKey();double was=read.getValue();Double bound=bounds.get(island);
            // The booking island's own move is what its plan gave, not a new input: its mass read is compared for the others only.
            boolean moved=island!=except&&Math.abs(now-was)>DEADBAND*Math.max(now,was)+TRACE_KG;
            // Each plan's bound on its own account: an outlet's take over a cycle, which the account must cover (a certified island
            // replays it); an inlet's room threshold, past which its own arrivals close the room it planned with.
            boolean bounded=bound!=null&&(key.nozzle.inlet?now>bound:island!=except&&now<bound);
            if(moved||bounded)coordinator.portWake(island,tick);
        }
    }
    /** The read key of the set inlet {@code nozzle}'s plan used: its port identity with bit 62 flipped, which no port identity has. */
    private static long setKey(long desalter,Nozzle nozzle){return identity(desalter,nozzle,true)^(1L<<62);}
    /** The set an inlet's plan multiplies by its room: the crude set or the wash ratio, 0 where the unit takes nothing. */
    private double inletSet(long desalter,Nozzle nozzle,WorldTopologyLedger.Registration r) {
        if(!cut(r)||!(pressureSet(desalter,r.spec())>0))return 0;
        return nozzle==Nozzle.CRUDE?feedSet(desalter,r.spec()):ratioSet(desalter,r.spec());
    }
    /** Each inlet island whose plan used another set than the unit's now (a control loop's plan) solves against the new one. */
    private void setsMoved() {
        if(topology.desalters().isEmpty())return;
        long now=topology.onlineTick();
        for(long d:List.copyOf(topology.desalters().keySet())) {
            var r=topology.active().get(d);if(r==null)continue;
            for(var nozzle:new Nozzle[]{Nozzle.CRUDE,Nozzle.WASH}) {
                double set=inletSet(d,nozzle,r);
                for(var read:coordinator.portReaders(setKey(d,nozzle)).entrySet()) {
                    double was=read.getValue();
                    if(Math.abs(set-was)>DEADBAND*Math.max(Math.abs(set),Math.abs(was)))coordinator.portWake(read.getKey(),now);
                }
            }
        }
    }
    /** What island {@code island}'s plan read of account {@code key} (state, the island's). */
    private void read(long island,Key key,double value){coordinator.portRead(island,identity(key.desalter,key.nozzle,true),value);}
    /** A plan's bound on its own account (kg; the island's state, on the near port's identity): an outlet's take over one cycle
     * (its rate times the cycle), an inlet's room threshold ({@link #room(long,Key,long,double)}). */
    private void take(long island,Key key,double kg){coordinator.portRead(island,identity(key.desalter,key.nozzle,false),kg);}
    /**
     * At each outlet account's cycle tick, its readers compared with the account as the cycle left it: a cycle that credited
     * nothing books no move ({@link #moved}), and a certified island would otherwise replay a plan whose account no longer
     * refills until it overdrew. A key seen for the first time (a load) is compared from its next cycle: by then the saving
     * world had compared it at the same tick.
     */
    private void cycled() {
        for(var key:List.copyOf(logs.keySet())) {
            if(key.nozzle.inlet)continue;
            long next=operation.nextCycle(key.desalter);if(next==Long.MAX_VALUE)continue;
            long last=next-DesalterOperation.CYCLE_TICKS;Long was=checked.put(key,last);
            if(was!=null&&last>was)woken(key,mass(asOf(key.desalter,key.nozzle,last).moles),last,0);
        }
    }
    /** The logs of {@code desalter}'s four accounts as saved state ({@link DesalterUnit.State#logs}). */
    List<DesalterUnit.Entry> logs(long desalter) {
        var out=new ArrayList<DesalterUnit.Entry>();
        for(var n:Nozzle.values()) {
            var log=logs.get(new Key(desalter,n));if(log==null)continue;
            for(var e:log)out.add(new DesalterUnit.Entry(n,e.start,e.end,e.arrival,e.moles,e.energy,e.solids,e.tags==null?null:AccountTags.of(e.tags,null,tags),e.mass));
        }
        return out;
    }
    /** Restores {@code desalter}'s logs from saved state: those on the world list (another list: none). */
    void restore(long desalter,List<DesalterUnit.Entry> saved) {
        for(var n:Nozzle.values())logs.remove(new Key(desalter,n));
        for(var e:saved) {
            if(e.moles().length!=axis.size())continue;
            logs.computeIfAbsent(new Key(desalter,e.nozzle()),k->new ArrayDeque<>()).addLast(new Entry(e.start(),e.end(),e.arrival(),e.moles(),e.energy(),e.solids(),e.tags()==null?null:AccountTags.onAxis(e.tags(),tags),e.mass()));
        }
    }

    // ---------------- the islands' ports (IslandCoordinator.Ports) ----------------

    /** The nodes whose islands write what port {@code p}'s plan reads, besides its own island and the cycle: the wash valve reads the crude account's arrivals. */
    private static List<Port> writers(Port p) {
        return p.nozzle==Nozzle.WASH?List.of(new Port(p.desalter,Nozzle.CRUDE,true)):List.of();
    }
    /**
     * The desalter port node {@code node} names, or null for any other node. Only boilers and desalters name their ports by
     * slot ({@code UnitPorts}), so a slot port that is not a boiler's is a desalter's; a boiler's port is its own cut's
     * (steam generation batch, WP3).
     */
    private Port mine(long node){var p=port(node);return p!=null&&!BoilerCut.boiler(topology,p.desalter)&&!ReactorCut.reactor(topology,p.desalter)?p:null;}
    @Override public boolean ready(long island,PassiveNetwork graph,long start) {
        boolean ready=true;
        for(var node:graph.reservoirs()) {
            var p=mine(node.id());if(p==null)continue;
            // Every cycle through the slice's start has run: it takes from the inlets' accounts and credits the outlets'.
            if(!operation.cycledThrough(p.desalter,start))ready=false;
            for(var w:writers(p)) {
                Long other=owner.apply(w.id());
                if(other==null||other==island||booked.getOrDefault(other,Long.MIN_VALUE)>=start||passed.getOrDefault(other,Long.MIN_VALUE)>=start)continue;
                // Asked at the next decision point: the coordinator's answer may materialise a certified island.
                waits.add(new Wait(other,start));ready=false;
            }
        }
        return ready;
    }
    /**
     * An outlet port island's slices end at its unit's cycle ticks (plan section 3.5): each then starts after a cycle and plans
     * on that cycle's credit. A slice across a cycle tick (an edit rebuilds the islands on its own tick) planned on the
     * leftover alone, and its cap spread that over the slice: 7.8 kg/s from 39 kg on a 29.6 kg/s line, the credit landing 10
     * ticks in (measured at the build). The ticks are the unit's grid ({@link DesalterOperation#cycleAfter}).
     */
    @Override public long inputThrough(long island,PassiveNetwork graph,long committed) {
        long through=Long.MAX_VALUE;
        for(var node:graph.reservoirs()){var p=mine(node.id());if(p!=null&&p.generator())through=Math.min(through,DesalterOperation.cycleAfter(p.desalter,committed));}
        return through;
    }
    /**
     * A certified port island replays to its unit's next cycle and not past one that has not run, as a cooling tower's
     * (TowerCut#replayThrough, decision D A; batch 2026-12-10-test-world-utilities, D17): an outlet's account holds what its
     * last cycle credited, so a replay past the next cycle takes what no cycle gave. At the review plant's stop the save
     * replayed the brine port 2.4 times past what its account held, and the clamp minted the rest.
     */
    @Override public long replayThrough(long island,PassiveNetwork graph,long committed) {
        long through=Long.MAX_VALUE;
        for(var node:graph.reservoirs()){var p=mine(node.id());if(p!=null){long next=operation.cycleDue(p.desalter);through=Math.min(through,next>=committed?next:DesalterOperation.cycleAfter(p.desalter,committed));}}
        return through;
    }
    /** After unit {@code desalter}'s cycle, each of its port islands is re-weighed: its replay may now reach the next cycle (as TowerCut#moved). */
    void reweigh(long desalter){for(var n:Nozzle.values()){Long island=owner.apply(identity(desalter,n,true));if(island!=null&&coordinator.certified(island))coordinator.reconsiderShaftInput(island);}}
    @Override public Map<Long,PortPlan> plans(long island,PassiveNetwork graph,IslandClock.Slice slice) {
        Map<Long,PortPlan> plans=null;
        for(var node:graph.reservoirs()) {
            var p=mine(node.id());if(p==null)continue;
            asked.merge(island,slice.startTick(),Math::max);
            var plan=plan(island,node,p,topology.active().get(p.desalter),slice);
            if(plan!=null){if(plans==null)plans=new HashMap<>();plans.put(node.id(),plan);}
        }
        return plans==null?Map.of():plans;
    }
    private PortPlan plan(long island,PassiveNetwork.Reservoir node,Port p,WorldTopologyLedger.Registration r,IslandClock.Slice slice) {
        long s=slice.startTick();long d=p.desalter;double dt=slice.seconds(time);
        operation.unit(d);
        if(!p.generator()) {
            // An inlet's void: its valve takes the crude set (the wash its ratio of the crude account's arrivals) times its room.
            // The set it planned with is a read too: a control loop's plan moves it with no booking ({@link #setsMoved}).
            coordinator.portRead(island,setKey(d,p.nozzle),inletSet(d,p.nozzle,r));
            double target=0;
            if(cut(r)&&pressureSet(d,r.spec())>0) {
                var spec=r.spec();
                if(p.nozzle==Nozzle.CRUDE)target=feedSet(d,spec)*room(island,new Key(d,Nozzle.CRUDE),s,dt);
                else {
                    var crude=new Key(d,Nozzle.CRUDE);double arriving=rate(crude,s,true);read(island,crude,mass(asOf(d,Nozzle.CRUDE,s).moles));
                    target=ratioSet(d,spec)*arriving*room(island,new Key(d,Nozzle.WASH),s,dt);
                }
            }
            return new PortPlan(node.id(),node.id(),Double.isFinite(target)?Math.max(0,target):0,0,null);
        }
        if(!cut(r))return PortAccounts.idle(node,node.id());
        return give(island,node,new Key(d,p.nozzle),s,dt);
    }
    /**
     * An outlet's plan (plan section 3.5): its account as of {@code s} at the account's composition and energy per mole, at
     * {@link #outletRate}, never more than it holds over the slice.
     */
    private PortPlan give(long island,PassiveNetwork.Reservoir node,Key key,long s,double dt) {
        var held=asOf(key.desalter,key.nozzle,s);double total=0;for(double n:held.moles)total+=n;double m=mass(held.moles);
        read(island,key,m);take(island,key,0);
        if(!(m>TRACE_KG)||!(total>0)||!(dt>0))return PortAccounts.idle(node,node.id());
        var model=coordinator.model(island);
        var mine=PortAccounts.onIsland(model,axis,held.moles);
        // A compound the island does not carry first grows it (a topology event, queued on the engine's tick), as a column outlet's.
        if(mine==null){growth.add(key.desalter);return PortAccounts.idle(node,node.id());}
        // Never more than the account over the slice less the shared margin, and that is the plan's bound ({@link PortPlan#most}):
        // the unit's outlet law asks the whole account over a cycle, and a valve standing within its deadband (1e-3) above that
        // took 0.088 % more than the account held (measured at the build); the solver keeps no standing target above the bound.
        double cap=m/dt*PortAccounts.TAKE_MARGIN,rate=outletRate(key,s,m,cap);
        take(island,key,rate*time.seconds(DesalterOperation.CYCLE_TICKS));
        var planned=held.tags==null?null:PortAccounts.tagsOnIsland(model.components(),axis,held.tags,model.tagModel());
        double h=held.energy/total;
        // The outlet takes its whole account over a cycle: its bound is its own rate, so no valve target standing within the
        // deadband above it (0.12 % measured) takes more than the account a certified island replays.
        return new PortPlan(node.id(),node.id(),rate,node.state().temperature(),mine,held.solids,Double.isFinite(h)?h:Double.NaN,planned,rate);
    }
    /**
     * The outlet law (plan section 3.5, the column's {@code outletPlan} form): the last cycle's credit over one cycle, the
     * produced rate, times {@code clamp(m_c / aim, 0, 2)} with {@code m_c} the account as of that credit and the aim one cycle's
     * production ({@link PortAccounts#outletRate}): at steady state each credit leaves flat over the next cycle, and an account
     * the line could not empty gives up to twice that until it has. Never above {@code cap}. With no credit in the log (a
     * load's first slices), the account over one cycle.
     */
    private double outletRate(Key key,long s,double m,double cap) {
        double cycle=time.seconds(DesalterOperation.CYCLE_TICKS);
        var credit=lastCredit(key,s);
        // The shared margin (PortAccounts#TAKE_MARGIN) under the whole account: a certified island replays its interval's
        // take each cycle, and a credit a rounding smaller would otherwise be overdrawn (follow-up "cut-unit outlets certify").
        if(credit==null||!(credit.mass>0))return Math.min(cap,PortAccounts.TAKE_MARGIN*m/cycle);
        double produced=credit.mass/cycle,held=mass(asOf(key.desalter,key.nozzle,credit.end).moles);
        // An account its line did not empty drains over two cycles at least, whatever the credits since (a correction measured
        // at the build: the first full cycle's 88.6 kg met an oil island that could not yet take pentane, its room shut the next
        // take, the next credit was 0.007 kg, and the law gave 0.003 kg/s on an open line). At steady state the account at a
        // slice's start is at most one credit, so m / 2C stays at or below half the law and never sets the rate.
        return Math.min(cap,PortAccounts.TAKE_MARGIN*Math.max(PortAccounts.outletRate(produced,held,produced*cycle,cap),m/(2*cycle)));
    }
    /**
     * Queues the growth of each outlet port island of {@code desalter} whose list lacks a compound the unit holds anywhere, so
     * the first credit to that outlet finds its island able to take it (a cycle's call).
     */
    void growOutlets(long desalter) {
        var u=topology.desalter(desalter);if(u==null||growth.contains(desalter))return;
        for(var n:Nozzle.values()) {
            if(n.inlet)continue;
            Long island=owner.apply(identity(desalter,n,true));if(island==null)continue;
            var list=coordinator.model(island).components();
            for(var h:u.holdings()){var m=h.account().moles();for(int i=0;i<m.length;i++)if(m[i]>0&&!list.contains(axis.get(i))){growth.add(desalter);return;}}
        }
    }
    /**
     * Queues, through {@code submit}, an edit of every desalter unit whose account holds a compound a port's island does not
     * carry: its registration at its next revision, which recompiles its four islands with {@link #compounds}.
     */
    public void grow(Consumer<List<WorldTopologyLedger.Edit>> submit) {
        if(growth.isEmpty())return;
        var waiting=List.copyOf(growth);growth.clear();
        for(long device:waiting) {
            var r=topology.latest().get(device);if(r==null||topology.pending(device))continue;
            submit.accept(List.of(new WorldTopologyLedger.Edit(device,new WorldTopologyLedger.Registration(r.device(),r.spec(),Math.addExact(r.revision(),1)))));
        }
    }
    /**
     * The compounds port node {@code node} may give, for its island's list: Water (a desalter is wet), and those its
     * desalter's accounts and contents hold (what enters the vessel may leave by either outlet), so the first growth grows
     * both outlets' islands at once. For a unit the caller knows is a desalter: the compile's registration decides the kind,
     * never the slot number (batch review F1).
     */
    public Set<String> compoundsOf(long node) {
        var p=port(node);if(p==null||!p.generator())return Set.of();
        var found=new TreeSet<String>();found.add(com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator.WATER);
        var u=topology.desalter(p.desalter);if(u==null)return found;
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
        // The tags each node took or gave, on the world axis, as a column port's (WP7a): the tag pass's bookings, or, for an
        // island whose every stock stands at its defaults (no tag pass), its moles at the default profile.
        Map<Long,TagSet[]> moved=tagged()?PortAccounts.tagsMoved(island,own,axis,tags,result,moles):Map.of();
        for(var e:moles.entrySet())credit(island,mine(e.getKey()),e.getValue(),energy.get(e.getKey()),solids.get(e.getKey()),moved.get(e.getKey()),start,end);
        operation.booked();
    }
    /** Books one node's transfer into its nozzle's account, logs it, and dates a wake for each reader whose plan it moves. */
    private void credit(long island,Port p,double[] n,double joule,SolidInventory[] solid,TagSet[] tag,long start,long end) {
        var key=new Key(p.desalter,p.nozzle);var u=unit(p.desalter);var h=u.held(p.nozzle);
        var held=h.account().moles();double energy=h.account().energy();var stock=h.solids();var kept=tagged()?tagsOf(h):null;
        var entries=new ArrayList<Entry>(2);
        if(!p.generator()) {
            // A void takes: its booking is what left the island, negative; the crystals melt into the account (as a column inlet's).
            var arrived=new double[n.length];double back=0;for(int i=0;i<n.length;i++){arrived[i]=Math.max(0,-n[i]);back+=Math.max(0,n[i]);}
            // Solids out of a void into the island ({@code solid[0]}) are back flow as its moles are: no account gave them.
            if(back>1e-12||!solid[0].empty())IChemE.LOGGER.error("desalter status=REVERSED unit={} nozzle={} side=void mol={} solidsKg={}",p.desalter,p.nozzle,back,solid[0].massKg());
            if(back>0)topology.minted(PortAccounts.back(n));
            var melted=PortAccounts.melt(solid[1],axis,weights,arrived);double came=-joule+melted.energy();
            var inert=melted.inert();var taken=kept==null?null:PortAccounts.arrived(tags,tag,axis.size());
            for(int i=0;i<held.length;i++)held[i]+=arrived[i];energy+=came;stock=stock.plus(inert);if(kept!=null)kept=kept.plus(taken);
            entries.add(new Entry(start,end,true,arrived,came,inert,taken,mass(arrived)));
        } else {
            // A generator gives exactly what the island booked, component by component, and exactly its energy; what flowed
            // back into the port returns into its account ({@link PortAccounts#give}).
            var minted=new double[n.length];
            var gift=PortAccounts.give(held,energy,kept,stock,n,joule,solid,tag==null?null:tag[0],tag==null?null:tag[1],tags,axis,weights,(i,was,g)->{overdrawn++;IChemE.LOGGER.error("desalter status=OVERDRAWN unit={} nozzle={} component={} held={} given={}",p.desalter,p.nozzle,i,was,g);},minted);
            clamp(key,gift.clamped());topology.minted(minted);
            if(gift.back()>1e-12||!gift.returnedSolids().empty()){returned++;IChemE.LOGGER.warn("desalter status=RETURNED unit={} nozzle={} side=generator mol={}",p.desalter,p.nozzle,gift.back());}
            energy=gift.energy();kept=gift.tags();stock=gift.stock();
            // The gift's row carries the booking's whole energy; the return (its moles with its crystals melted in, its inert
            // solids, and the tags booked into the port, which may come without moles), an arrival over the same span, carries
            // its crystals' melting energy.
            entries.add(new Entry(start,end,false,gift.given(),joule,solid[0],tag==null?null:tag[0],mass(gift.given())));
            if(gift.returnedAny()||kept!=null&&tag!=null&&tag[1]!=null&&!tag[1].zero())entries.add(new Entry(start,end,true,gift.returned(),gift.returnedEnergy(),gift.returnedSolids(),kept==null?null:tag!=null&&tag[1]!=null?tag[1]:none(),mass(gift.returned())));
        }
        topology.desalter(u.with(p.nozzle,new DesalterUnit.Held(new Account(held,energy),stock,kept==null?null:AccountTags.of(kept,h.tags(),tags))));
        logs.computeIfAbsent(key,k->new ArrayDeque<>()).addAll(entries);
        // The saved state's logs follow every booking, not only the cycle's save (DesalterOperation#save): a save between two
        // cycles carries what the islands booked since the last one, which the account already holds (follow-up "cut-unit
        // outlets certify": a certified island's span booked at the save, missing from the log, moved asOf after a load).
        var v=unit(p.desalter);var st=v.state();
        if(st!=null)topology.desalter(v.withState(new DesalterUnit.State(st.nextCycle(),st.inForce(),st.pending(),st.sample(),logs(p.desalter))));
        // The booking island's own move is what its plan gave, never a new input to it: only the other readers are compared (the
        // wash island reads the crude account's arrivals). Its plan's inputs move at the cycle ({@link #moved}, {@link #cycled}).
        woken(key,mass(held),end,island);
    }
    @Override public void decide() {
        // The writers a ready check found behind: the coordinator's answer here (it may materialise a certified island).
        if(!waits.isEmpty()){var asked=List.copyOf(waits);waits.clear();for(var w:asked)if(coordinator.through(w.island,w.tick))passed.merge(w.island,w.tick,Math::max);}
        operation.decide();
        setsMoved();
        cycled();
        flushWakes();
        prune();retire();
    }
    /** The dated wakes: each island acts on its new plan as of the wake's tick ({@link IslandCoordinator#movedAt}). */
    void flushWakes() {
        coordinator.flushPortWakes();
    }
    /**
     * Drops each log's entries no reader can ask for again: before its readers' lowest planned start and its unit's next
     * cycle, less the rate window.
     */
    private void prune() {
        for(var e:logs.entrySet()) {
            var key=e.getKey();long floor=operation.nextCycle(key.desalter);boolean known=true;
            var readers=new ArrayList<Port>(List.of(new Port(key.desalter,key.nozzle,true)));
            if(key.nozzle==Nozzle.CRUDE)readers.add(new Port(key.desalter,Nozzle.WASH,true));
            for(var r:readers){Long island=owner.apply(r.id());if(island==null)continue;Long a=asked.get(island);if(a==null){known=false;break;}floor=Math.min(floor,a);}
            var log=e.getValue();
            if(known&&floor!=Long.MAX_VALUE)PortAccounts.keep(log,Entry::end,floor-RATE_TICKS-DesalterOperation.CYCLE_TICKS);
            while(log.size()>4096)log.removeFirst();
        }
    }
    /** A desalter no longer registered as a unit leaves with its accounts and contents, booked as destroyed. */
    private void retire() {
        if(topology.desalters().isEmpty())return;
        for(long id:List.copyOf(topology.desalters().keySet()))if(!cut(topology.active().get(id))){topology.removeDesalter(id);logs.keySet().removeIf(k->k.desalter==id);checked.keySet().removeIf(k->k.desalter==id);operation.forget(id);}
    }
}
