package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator;
import java.util.*;
import java.util.function.LongFunction;

/**
 * A boiler unit's line side (steam generation batch, plan section 3.3 "Nozzles and port nodes" and 8a WP3 step 6; the
 * account and log machinery is {@link LoggedUnitCut}'s). A boiler's drum is no node of any island: each of its valved nozzles ends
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
public final class BoilerCut extends LoggedUnitCut<BoilerCut.Nozzle,BoilerUnit.Entry,BoilerUnit> {
    /**
     * A valved nozzle of a boiler, in its accounts' order: its port class, which of that class, whether an inlet. RELIEF (batch
     * 2026-12-09-boiler-revision, D4) is a fitted safety valve's outlet: no declared nozzle (index -1, which no port matches;
     * the outlet is the device's RELIEF port) and no built-in valve, its node the unit's safety outlet
     * ({@link UnitPorts#reliefPort}), a generator as STEAM's.
     */
    public enum Nozzle implements UnitPorts.Nozzle {
        FEEDWATER(PassiveNetwork.PhasePort.BULK,0,true),STEAM(PassiveNetwork.PhasePort.VAPOR,0,false),
        BLOWDOWN(PassiveNetwork.PhasePort.LIQUID,0,false),FUEL(PassiveNetwork.PhasePort.BULK,1,true),
        RELIEF(PassiveNetwork.PhasePort.VAPOR,-1,false);
        private final UnitPorts.Place place;
        Nozzle(PassiveNetwork.PhasePort port,int index,boolean inlet){place=new UnitPorts.Place(port,index,inlet);}
        @Override public UnitPorts.Place place(){return place;}
        /** The nozzle of the {@code index}-th declared port of class {@code port}, or null (never RELIEF). */
        public static Nozzle of(PassiveNetwork.PhasePort port,int index){return UnitPorts.of(values(),port,index);}
    }
    /** The tag the scale holds. */
    public static final String SCALE_TAG="hardness";
    /** The fuel void's pressure, Pa absolute [cand]. */
    static final double FUEL_PRESSURE=1.5e5;
    static final UnitPorts.Kind<Nozzle> KIND=new UnitPorts.Kind<>("boiler",List.of(Nozzle.values()),BoilerCut::cut,BoilerCut::pressure,
            // A fitted safety valve's node (batch 2026-12-09-boiler-revision, D4) is a generator at the valve's set, as STEAM's: it
            // gives the RELIEF account the cycle's lift credits into the valve's outlet pipe.
            spec->pressure(spec,Nozzle.RELIEF));

    /** The compiled node of boiler {@code boiler}'s {@code nozzle}: its line's end ({@code far}). */
    public static long identity(long boiler,Nozzle nozzle,boolean far){return KIND.identity(boiler,nozzle,far);}
    /** The port node of boiler {@code boiler}'s {@code nozzle}. */
    public static UnitPorts.Port<Nozzle> port(long boiler,Nozzle nozzle){return KIND.port(boiler,nozzle);}
    /** The port node {@code node} names read as a boiler's, or null for a node that is no unit's port (the caller checks the unit is a boiler). */
    public static UnitPorts.Port<Nozzle> port(long node){return KIND.port(node);}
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
    /** The port nodes' states of every boiler unit among {@code records} ({@link UnitPorts.Kind#boundaries}). */
    static void boundaries(Collection<WorldTopologyLedger.Registration> records,Map<Long,PassiveNetwork.Reservoir> stock,FluidThermodynamics model){KIND.boundaries(records,stock,model);}

    private final BoilerOperation operation;

    /** A control loop's plans for a boiler: its drum set (Pa), its blowdown target (kg/kg); NaN for none. */
    public interface Plans{double pressure(long id);double tds(long id);}
    private static final Plans NO_PLANS=new Plans(){public double pressure(long id){return Double.NaN;}public double tds(long id){return Double.NaN;}};
    private Plans controlPlans=NO_PLANS;
    public void controlPlans(Plans value){controlPlans=Objects.requireNonNull(value);}

    public BoilerCut(WorldTopologyLedger topology,IslandCoordinator coordinator,LongFunction<Long> owner,FluidThermodynamics world) {
        super(KIND,new Ledger<BoilerUnit>(topology::boiler,topology::boiler,topology::boilers,topology::removeBoiler),topology,coordinator,owner,world);
        operation=new BoilerOperation(this,topology,coordinator,owner,world);
    }
    /** The unit cycles. */
    @Override public BoilerOperation operation(){return operation;}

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

    // ---------------- the unit ----------------

    @Override boolean holds(long unit){return boiler(topology,unit);}
    @Override BoilerUnit empty(long unit){return BoilerUnit.empty(unit,axis.size());}
    @Override BoilerUnit.Entry entry(Nozzle nozzle,long start,long end,boolean arrival,Contents c) {
        return new BoilerUnit.Entry(nozzle,start,end,arrival,c.moles(),c.energy(),c.solids(),c.tags()==null?null:AccountTags.of(c.tags(),null,tags),mass(c.moles()));
    }
    @Override Collection<String> always(){return List.of(CubicPhaseEvaluator.WATER);}
    /** An inlet's plan reads the rate the cycle planned, never its account (the cycle takes that whole). */
    @Override boolean readsMass(Nozzle nozzle){return !nozzle.inlet();}
    /**
     * The moles of the last cycle's take from account {@code nozzle} of {@code boiler} (a fuel burner's burn, WP4), from its live
     * log, else from its saved state's log (a load restores the logs at the first cycle); null for none.
     */
    double[] lastTaken(long boiler,Nozzle nozzle) {
        Collection<BoilerUnit.Entry> log=log(boiler,nozzle);
        if(log==null){var s=unit(boiler).state();log=s==null?List.of():s.logs();}
        double[] last=null;
        for(var e:log)if(e.nozzle()==nozzle&&!e.arrival()&&e.start()==e.end()&&e.moles().length==axis.size())last=e.moles();
        return last;
    }

    // ---------------- the plans ----------------

    /** An inlet's void: the feed takes the level law's target, the fuel the firing's fuel, each the plan in force (no room: the cycle takes the account whole). */
    @Override double intake(long island,UnitPorts.Port<Nozzle> p,WorldTopologyLedger.Registration r,long start,double seconds) {
        double target=cut(r)&&storedSet(r.spec())>0?operation.inletPlan(p.unit(),p.nozzle()):0;
        if(!Double.isFinite(target)||target<0)target=0;
        read(island,p,target);
        return target;
    }
    /** A cycle planned inlet {@code nozzle} of {@code boiler} anew at {@code tick}: each island whose plan read another rate solves against the new one. */
    void replanned(long boiler,Nozzle nozzle,double rate,long tick){woken(port(boiler,nozzle),rate,tick,0);}
    /**
     * The steam at the account as of its last credit over two cycles, held through the cycle: at a steady load the account then
     * stands at twice the release after each credit, and every slice of the cycle gives the same rate. It plans half its account
     * per cycle, so its bound stays the slice's. The blowdown and the relief at the shared law.
     */
    @Override Rate law(long island,UnitPorts.Port<Nozzle> p,long start,double m,double cap) {
        if(p.nozzle()!=Nozzle.STEAM)return super.law(island,p,start,m,cap);
        var credit=lastCredit(p,start);
        double basis=credit==null?m:massAsOf(p.unit(),p.nozzle(),credit.end());
        read(island,p,basis);
        return new Rate(Math.min(cap,basis/(2*time.seconds(CYCLE_TICKS))),cap);
    }

    // ---------------- the islands' ports ----------------

    /** A kettle's tube side waits for its drum's cycles through its start, as its ports do (WP5). */
    @Override public boolean ready(long island,PassiveNetwork graph,long start){return super.ready(island,graph,start)&&operation.kettles().ready(graph,start,operation);}
    /**
     * A kettle's tube side's read of its drum (steam generation batch, plan section 3.4, WP5): the bath of the drum's last cycle
     * as of the slice start, T_sat and the film {@code 1/(1/h_boil + R)}; no partner while the drum is empty or stopped
     * ({@link KettleHeat#read}). Null for any other side.
     */
    @Override public com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Read heatRead(long side,long partner,long start,double seconds,double transit) {
        return operation.kettles().read(side,partner,start,operation);
    }
}
