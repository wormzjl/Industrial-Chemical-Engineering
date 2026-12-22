package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator;
import java.util.*;
import java.util.function.LongFunction;
import java.util.function.Predicate;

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
 * line, each cycle's credit flat over the next cycle ({@link LoggedUnitCut}).</li>
 * </ul>
 * A full downstream pushes back through room ({@link #room}): a reader that stops taking shuts what feeds its account, never a
 * wait. Every plan reads its accounts as of its slice's start (a fence of 0, as a column's), and waits until the cycle and
 * the islands that write them have booked through it. Arithmetic on the server thread; the accounts are facts
 * ({@link DesalterUnit}), the logs state. The accounts, their logs and their plans are {@link LoggedUnitCut}'s.
 */
public final class DesalterCut extends LoggedUnitCut<DesalterCut.Nozzle,DesalterUnit.Entry,DesalterUnit> {
    /** A valved nozzle of a desalter, in its accounts' order: its port class, which of that class, whether an inlet. */
    public enum Nozzle implements UnitPorts.Nozzle {
        CRUDE(PassiveNetwork.PhasePort.BULK,0,true),WASH(PassiveNetwork.PhasePort.BULK,1,true),
        OIL(PassiveNetwork.PhasePort.BOOT_HC,0,false),BRINE(PassiveNetwork.PhasePort.BOOT_WATER,0,false);
        private final UnitPorts.Place place;
        Nozzle(PassiveNetwork.PhasePort port,int index,boolean inlet){place=new UnitPorts.Place(port,index,inlet);}
        @Override public UnitPorts.Place place(){return place;}
        /** The nozzle of the {@code index}-th declared port of class {@code port}, or null. */
        public static Nozzle of(PassiveNetwork.PhasePort port,int index){return UnitPorts.of(values(),port,index);}
    }
    /** The pressure a port node stands at where its vessel has no set, Pa: the ambient (its unit takes nothing). */
    static final double NO_SET=101325;
    static final UnitPorts.Kind<Nozzle> KIND=new UnitPorts.Kind<>("desalter",List.of(Nozzle.values()),DesalterCut::cut,(spec,nozzle)->pressure(storedSet(spec)),
            // The vessel runs at the prescribed pressure. Its pressure safety valve stays closed in this model: its node stands at
            // the stored set in force, which no writer leaves at or above the valve's set (FluidDeviceSpec.setRefused: a valve
            // edit, a structure's re-registration) and which storedSet refuses where one still does (the ambient then, below every
            // valve's least set). Its run is a branch forbidden both ways besides (PhysicalFluidTopology, the cut desalter's
            // relief): it passes nothing, and no stated pressure here asks it to.
            spec->pressure(storedSet(spec)));

    /**
     * The compiled node of desalter {@code desalter}'s {@code nozzle}: its line's end ({@code far}). The vessel's side ({@code far}
     * false) was island D's near node in the island cut and is no node of a unit; its identity stays reserved.
     */
    public static long identity(long desalter,Nozzle nozzle,boolean far){return KIND.identity(desalter,nozzle,far);}
    /** The port node of desalter {@code desalter}'s {@code nozzle}. */
    public static UnitPorts.Port<Nozzle> port(long desalter,Nozzle nozzle){return KIND.port(desalter,nozzle);}
    /** The port node {@code node} names, or null for any other node (the caller checks the unit is a desalter). */
    public static UnitPorts.Port<Nozzle> port(long node){return KIND.port(node);}
    /** A fitted safety outlet's boundary is separate from the four process accounts. */
    public static long reliefPort(long desalter){return UnitPorts.reliefPort(desalter);}
    /** The desalter owning this safety outlet boundary, or zero for another node. */
    public static long reliefOwner(long node){return UnitPorts.reliefOwner(node);}
    /** Whether {@code r} is a desalter unit: a vessel with grids (option O-a (a1): every one; one with no set takes nothing). */
    public static boolean cut(WorldTopologyLedger.Registration r){return r!=null&&r.device().kind()==TopologyCompiler.Kind.RESERVOIR&&r.spec().gridArea()>0;}
    /** The pressure a port node stands at, Pa: its vessel's set {@code set} (the ambient where it has none). */
    static double pressure(double set){return set>0?set:NO_SET;}
    /** The port nodes' states of every desalter unit among {@code records} ({@link UnitPorts.Kind#boundaries}). */
    static void boundaries(Collection<WorldTopologyLedger.Registration> records,Map<Long,PassiveNetwork.Reservoir> stock,FluidThermodynamics model){KIND.boundaries(records,stock,model);}

    /** The unit cycles (plan section 3.3). */
    private final DesalterOperation operation;
    /** Per island, the end of its last booking. */
    private final Map<Long,Long> booked=new HashMap<>();
    /** The writers a ready check found behind, to ask the coordinator at the next decision point; those it answered. */
    private record Wait(long island,long tick) {}
    private final Set<Wait> waits=new LinkedHashSet<>();
    private final Map<Long,Long> passed=new HashMap<>();

    /**
     * @param owner a port node's island ({@link PhysicalRegistry#portOwner}), null for none
     * @param world the world model: its list, molar masses and tag axis
     */
    public DesalterCut(WorldTopologyLedger topology,IslandCoordinator coordinator,LongFunction<Long> owner,FluidThermodynamics world) {
        super(KIND,new Ledger<DesalterUnit>(topology::desalter,topology::desalter,topology::desalters,topology::removeDesalter),topology,coordinator,owner,world);
        operation=new DesalterOperation(this,topology,coordinator,owner,world);
    }
    /** The unit cycles: where their tables are solved and their fields draw power. */
    @Override public DesalterOperation operation(){return operation;}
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
    double feedSet(long id,FluidDeviceSpec spec){double f=controlPlans.feed(id);return f>=0?Math.min(f,EquipmentShape.MAX_FEED_RATE):spec.feedSet();}
    /** Desalter {@code id}'s wash ratio in force: a plan of 0 to the wash valve's most, else its spec's. */
    double ratioSet(long id,FluidDeviceSpec spec){double w=controlPlans.ratio(id);return w>=0?Math.min(w,EquipmentShape.MAX_WASH_RATIO):spec.ratioSet();}
    /**
     * What a control loop holds of desalter {@code id}'s sets while its plans stand, each the value in force as above (brief
     * 17: its page's lines); null for none. A refused pressure plan holds nothing: the spec's set acts.
     */
    FluidView.DesalterHeld held(long id,FluidDeviceSpec spec){
        double p=plannedPressure(id);
        return FluidView.DesalterHeld.of(p>0&&!spec.refusesSet(p)?p:null,controlPlans.interfaceHeight(id)>0?interfaceSet(id,spec):null,
                controlPlans.feed(id)>=0?feedSet(id,spec):null,controlPlans.ratio(id)>=0?ratioSet(id,spec):null);
    }
    /** Components given beyond what an account or the contents held (logged OVERDRAWN): 0 in a sound run. */
    @Override public long overdrawn(){return super.overdrawn()+operation.overdrawn();}

    // ---------------- the unit ----------------

    /**
     * Only boilers, reactors and desalters name their ports by slot ({@link UnitPorts}), so a slot port that is not a boiler's or a
     * reactor's is a desalter's.
     */
    @Override boolean holds(long unit){return !BoilerCut.boiler(topology,unit)&&!ReactorCut.reactor(topology,unit);}
    @Override DesalterUnit empty(long unit){return DesalterUnit.empty(unit,axis.size());}
    @Override DesalterUnit.Entry entry(Nozzle nozzle,long start,long end,boolean arrival,Contents c) {
        return new DesalterUnit.Entry(nozzle,start,end,arrival,c.moles(),c.energy(),c.solids(),c.tags()==null?null:AccountTags.of(c.tags(),null,tags),mass(c.moles()));
    }
    /** Water: a desalter is wet. */
    @Override Collection<String> always(){return List.of(CubicPhaseEvaluator.WATER);}
    /** The wash valve reads the crude account's arrivals. */
    @Override List<Nozzle> readers(Nozzle nozzle){return nozzle==Nozzle.CRUDE?List.of(Nozzle.CRUDE,Nozzle.WASH):List.of(nozzle);}

    // ---------------- the inlets' plans ----------------

    /** The set an inlet's plan multiplies by its room: the crude set or the wash ratio, 0 where the unit takes nothing. */
    private double inletSet(long desalter,Nozzle nozzle,WorldTopologyLedger.Registration r) {
        if(!cut(r)||!(pressureSet(desalter,r.spec())>0))return 0;
        return nozzle==Nozzle.CRUDE?feedSet(desalter,r.spec()):ratioSet(desalter,r.spec());
    }
    /**
     * An inlet's void: its valve takes the crude set (the wash its ratio of the crude account's arrivals) times its room. The
     * set it planned with is a read too: a control loop's plan moves it with no booking ({@link #setsMoved}).
     */
    @Override double intake(long island,UnitPorts.Port<Nozzle> p,WorldTopologyLedger.Registration r,long start,double seconds) {
        double set=inletSet(p.unit(),p.nozzle(),r);readSet(island,p,set);
        if(!cut(r)||!(pressureSet(p.unit(),r.spec())>0))return 0;
        if(p.nozzle()==Nozzle.CRUDE)return set*room(island,p,start,seconds);
        var crude=port(p.unit(),Nozzle.CRUDE);double arriving=rate(crude,start,true);read(island,crude,massAsOf(p.unit(),Nozzle.CRUDE,start));
        return set*arriving*room(island,p,start,seconds);
    }
    /** Each inlet island whose plan used another set than the unit's now (a control loop's plan) solves against the new one. */
    @Override void setsMoved() {
        if(topology.desalters().isEmpty())return;
        long now=topology.onlineTick();
        for(long d:topology.desalters().keySet()) {
            var r=topology.active().get(d);if(r==null)continue;
            for(var nozzle:Nozzle.values())if(nozzle.inlet())setMoved(port(d,nozzle),inletSet(d,nozzle,r),now);
        }
    }

    // ---------------- the islands' ports (IslandCoordinator.Ports) ----------------

    /** Every cycle through the slice's start has run, and the wash port's plan waits for the crude island's bookings too: it reads the crude account's arrivals. */
    @Override public boolean ready(long island,PassiveNetwork graph,long start) {
        boolean ready=super.ready(island,graph,start);
        for(var node:graph.reservoirs()) {
            var p=mine(node.id());if(p==null||p.nozzle()!=Nozzle.WASH)continue;
            Long other=owner.apply(identity(p.unit(),Nozzle.CRUDE,true));
            if(other==null||other==island||booked.getOrDefault(other,Long.MIN_VALUE)>=start||passed.getOrDefault(other,Long.MIN_VALUE)>=start)continue;
            // Asked at the next decision point: the coordinator's answer may materialise a certified island.
            waits.add(new Wait(other,start));ready=false;
        }
        return ready;
    }
    /** Its outlets' slices alone end at the cycle ticks: an inlet's plan is its set times its room, which no cycle decides. */
    @Override boolean paced(long node){var p=mine(node);return p!=null&&p.generator();}
    @Override public void booked(long island,PassiveNetwork graph,long start,long end,PassiveIntervalSolver.Result result) {
        if(end>start&&meets(graph))booked.merge(island,end,Math::max);
        super.booked(island,graph,start,end,result);
    }
    @Override public void decide() {
        // The writers a ready check found behind: the coordinator's answer here (it may materialise a certified island).
        if(!waits.isEmpty()){var behind=List.copyOf(waits);waits.clear();for(var w:behind)if(coordinator.through(w.island,w.tick))passed.merge(w.island,w.tick,Math::max);}
        super.decide();
    }
    @Override void swept(Predicate<Long> gone){super.swept(gone);booked.keySet().removeIf(gone);passed.keySet().removeIf(gone);}
}
