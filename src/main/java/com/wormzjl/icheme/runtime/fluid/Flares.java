package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.Flare;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import com.wormzjl.icheme.science.fluid.network.ShaftPlan;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.transport.MixtureViscosity;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import java.util.*;

/**
 * The flare stacks (batch 2026-11-09-flare-stack, FLARE_STACK_PLAN.md): arithmetic on the server thread on the shaft-train
 * hooks, as the burners'. A flare's tip is a void behind its gas inlet; the run into it ends in the tip's bore and carries
 * the tip's valve.
 * <ul>
 * <li>At each dispatch, the tip's plan ({@link ShaftPlan.Kind#FLARE}): open, or shut while the gas at the run's other end
 * carries solids (owner X5: blocked while solids arrive). An open tip passes what the pressure behind it drives (batch
 * 2026-11-11-gas-blanketing, owner D6: "Flare flowrate should vary with backpressure").</li>
 * <li>At each commit or replay, what it received: the mean mass flow, the gas's net heating value and flame temperature,
 * the heat it released, and its status. The gas leaves unburnt (FLAME OUT, no heat) below {@link Flare#FLAME_LIMIT} (owner
 * X2) and while it leaves the tip faster than its stable velocity ({@link Flare#stableVelocity}: the flame lifts off, and
 * relights below it); above the tip's rated heat it burns on (OVER CAPACITY). Both of X4's limits are the flame's status
 * only, never the flow.</li>
 * <li>Of the hydrocarbon liquid in the run (batch 2026-11-28-engine-equipment-tweaks, owner option B): its mass flow, the
 * LIQUID CARRYOVER alarm while any arrives, and its two laws at the oil viscosity of the vessel it leaves
 * ({@link Flare#liquidSoot}, {@link Flare#unburnt}). The unburnt share releases no heat; {@link Releases} books the rest's
 * soot and the unburnt liquid's fall.</li>
 * </ul>
 * An island's amounts are on its own list; each is put on the world list, the order of this class's arrays, before any law.
 * All of it is state: a load starts every flare at no flow, and its first slice reads it again.
 */
public final class Flares {
    /** A flare's status, by name; its text is the status word. */
    public enum Status {
        NO_FLOW("NO FLOW"), FLARING("FLARING"), FLAME_OUT("FLAME OUT"), OVER_CAPACITY("OVER CAPACITY"), BLOCKED("BLOCKED");
        public final String text;
        Status(String text){this.text=text;}
    }
    /** Below this mass flow, kg/s, nothing flows. */
    static final double NO_FLOW=1e-6;
    /**
     * A flare as its page and the data network show it: the mean mass flow (kg/s), the heat released (W), the gas's net
     * heating value (J/scm) and flame temperature (K), the most it burns now (kg/s: its rating, its stable velocity), its rating
     * (W), its status, and the hydrocarbon liquid in its flow (kg/s).
     */
    public record View(double massFlow,double heat,double heatingValue,double flameTemperature,double limit,double rated,Status status,double liquidFlow) {
        public List<EquipmentAlarm> alarms() {
            var status=switch(this.status){case FLAME_OUT->EquipmentAlarm.FLAME_OUT;case OVER_CAPACITY->EquipmentAlarm.OVER_CAPACITY;case BLOCKED->EquipmentAlarm.BLOCKED;default->null;};
            boolean liquid=liquidFlow>=NO_FLOW;
            if(status==null)return liquid?List.of(EquipmentAlarm.LIQUID_CARRYOVER):List.of();
            return liquid?List.of(status,EquipmentAlarm.LIQUID_CARRYOVER):List.of(status);
        }
    }
    /**
     * The hydrocarbon liquid a flare's tip received over its last booked span (batch 2026-11-28-engine-equipment-tweaks, owner
     * option B): its mass flow, kg/s; its oil viscosity at the vessel it left, Pa·s (0 where that holds no oil liquid); its
     * soot yield ({@link Flare#liquidSoot}) and unburnt share ({@link Flare#unburnt}); and, per compound on the world list,
     * the share of what entered the tip that came as that liquid.
     */
    public record Liquid(double flow,double viscosity,double soot,double unburnt,double[] share) {
        public Liquid {share=share.clone();}
        @Override public double[] share(){return share.clone();}
    }

    private final WorldTopologyLedger topology;
    private final List<String> axis;
    private final double[] heatingValues,molarMasses;
    private final double[][] formulas;
    /**
     * A flare's flame as its presentation shows it (batch 2026-11-10-custom-shader-system, W3): its soot index, 0 to 1
     * ({@link Flare#soot}), and its gas's exit velocity at the tip, m/s ({@link Flare#exitVelocity}).
     */
    public record Flame(double soot,double exitVelocity) {
        public static final Flame NONE=new Flame(0,0);
    }
    private final Map<Long,View> views=new HashMap<>();
    private final Map<Long,Flame> flames=new HashMap<>();
    private final Map<Long,Liquid> liquids=new HashMap<>();
    private final Map<Long,Double> limits=new HashMap<>();

    /**
     * @param axis          the world's conserved components (the network model's, water last): the order of the arrays
     * @param heatingValues the network's lower heating values, J/mol, in its conserved order
     * @param molarMasses   its molar masses, kg/mol
     * @param formulas      its formulas, atoms of C, H, N, O, S per molecule ({@link com.wormzjl.icheme.science.material.MaterialCatalog#formulas})
     */
    public Flares(WorldTopologyLedger topology,List<String> axis,double[] heatingValues,double[] molarMasses,double[][] formulas) {
        this.topology=Objects.requireNonNull(topology);this.axis=List.copyOf(axis);
        if(heatingValues.length!=molarMasses.length||formulas.length!=molarMasses.length||this.axis.size()!=molarMasses.length)throw new IllegalArgumentException("Components, heating values, molar masses and formulas disagree");
        this.heatingValues=heatingValues.clone();this.molarMasses=molarMasses.clone();this.formulas=formulas.clone();
    }

    /** Amounts {@code moles} on island {@code island}'s own list (its model's) on the world list, the order of this class's arrays. */
    private double[] onWorld(long island,FluidThermodynamics model,double[] moles) {
        return PortAccounts.onWorld(island,model.components(),axis,moles);
    }

    /** The tip diameter of flare {@code id}, m (its device's geometry), or 0 for none. */
    private double tip(long id) {
        var r=topology.active().get(id);
        return r==null||!r.device().flare()?0:r.device().geometry().diameter();
    }

    /** The gas at {@code donor} (its amounts {@code moles} on the world list), at the tip of {@code tip}, and whether solids arrive with it. */
    private record Gas(Flare.Gas gas,boolean solids) {}
    private Gas gas(PassiveNetwork.Reservoir donor,double[] moles,double tip) {
        boolean solids=!donor.inventory().solids().empty()||!donor.state().solids().empty();
        return new Gas(Flare.gas(moles,molarMasses,heatingValues,formulas,donor.state().temperature(),tip),solids);
    }

    /**
     * Each flare's tip at dispatch, open or blocked (reads only): on the run into it, its tip's valve or a safety valve's run
     * (batch 2026-11-11-valve-followups, item 4). {@code graph} is island {@code island}'s, on its model {@code model}'s list.
     */
    void plans(long island,PassiveNetwork graph,FluidThermodynamics model,Map<Long,ShaftPlan> out) {
        sync();
        for(var pipe:graph.pipes()) {
            boolean tipValve=pipe.control() instanceof FlowControl.ControlValve valve&&valve.source()==FlowControl.ValveSource.FLARE;
            if(!tipValve&&!(pipe.control() instanceof FlowControl.PressureValve))continue;
            long id=graph.reservoirs().get(pipe.second()).id();double tip=tip(id);if(tip<=0)continue;
            var donor=graph.reservoirs().get(pipe.first());
            var gas=gas(donor,onWorld(island,model,donor.inventory().moles()),tip);
            limits.put(id,gas.gas().limit());
            out.put(id,new ShaftPlan(ShaftPlan.Kind.FLARE,gas.solids()?0:1));
        }
    }

    /**
     * A committed or replayed span of island {@code island} (its result on its model {@code model}'s list): each flare's flow,
     * heat and status, read on the run into it (its tip's valve, or a safety valve's run: a flare has one gas inlet, so one
     * run). Of the hydrocarbon liquid in that run (the transfer's first phase, batch 2026-11-28-engine-equipment-tweaks), the
     * unburnt share ({@link Flare#unburnt}, at the oil viscosity of the vessel it leaves) releases no heat; the flame holds
     * only while something burns.
     */
    void booked(long island,long start,long end,PassiveIntervalSolver.Result result,FluidThermodynamics model) {
        if(end<=start)return;
        var solved=result.graph();var average=result.averageMassFlows();
        for(int e=0;e<solved.pipes().size();e++) {
            var pipe=solved.pipes().get(e);
            long id=solved.reservoirs().get(pipe.second()).id();double tip=tip(id);if(tip<=0)continue;
            var donor=solved.reservoirs().get(pipe.first());var moles=onWorld(island,model,donor.inventory().moles());
            var gas=gas(donor,moles,tip);
            var g=gas.gas();double flow=Math.max(0,average[e]),limit=limits.getOrDefault(id,g.limit()),rated=Flare.rated(tip);
            double velocity=Flare.exitVelocity(flow,g.density(),tip);
            var liquid=flow>=NO_FLOW?liquid(island,model,donor,transfer(result,pipe.id()),flow):null;
            // The flame holds while the gas burns, leaves the tip no faster than its stable velocity and something burns; it
            // then releases all of its heat but the unburnt liquid's, over the rating or not.
            double heat=Math.max(0,flow*g.perKilogram()-(liquid==null?0:liquid.unburnt()*liquid.flow()*perKilogram(liquid.moles())));
            boolean burns=g.burns()&&velocity<=Flare.stableVelocity(g.nhv())&&heat>0;
            Status status;
            if(gas.solids()&&flow<NO_FLOW)status=Status.BLOCKED;
            else if(flow<NO_FLOW)status=Status.NO_FLOW;
            else if(!burns)status=Status.FLAME_OUT;
            else if(heat>rated)status=Status.OVER_CAPACITY;
            else status=Status.FLARING;
            if(!burns||flow<NO_FLOW)heat=0;
            views.put(id,new View(flow,heat,g.nhv(),g.flame(),limit,rated,status,liquid==null?0:liquid.flow()));
            flames.put(id,new Flame(heat>0?Flare.soot(moles,formulas,heat/rated):0,velocity));
            if(liquid!=null)liquids.put(id,liquid.liquid());else liquids.remove(id);
        }
    }

    /** The forward stream of pipe {@code pipe} in {@code result}, or null where the result holds none. */
    private static PipeTransfer.Stream transfer(PassiveIntervalSolver.Result result,long pipe) {
        for(var t:result.pipeTransfers())if(t.pipeId()==pipe)return t.forward();
        return null;
    }

    /** A run's liquid and its amounts on the world list (per unit of the forward stream, mol). */
    private record Carried(Liquid liquid,double[] moles) {
        double flow(){return liquid.flow();}
        double unburnt(){return liquid.unburnt();}
    }

    /**
     * The hydrocarbon liquid of {@code stream} (the run into a tip, on island {@code island}'s list), at {@code flow} kg/s of
     * the whole run: its mass share of the stream, the viscosity of {@code donor}'s oil liquid, its two laws and its share per
     * compound. Null for no liquid.
     */
    private Carried liquid(long island,FluidThermodynamics model,PassiveNetwork.Reservoir donor,PipeTransfer.Stream stream,double flow) {
        if(stream==null||!(stream.massKg()>0))return null;
        var phases=stream.phaseMoles();
        var oil=onWorld(island,model,phases[0]);var all=onWorld(island,model,stream.componentMoles());
        double mass=0;
        for(int c=0;c<oil.length;c++)mass+=oil[c]*molarMasses[c];
        double share=Math.min(1,mass/stream.massKg());
        if(!(share*flow>=NO_FLOW))return null;
        var shares=new double[oil.length];
        for(int c=0;c<oil.length;c++)shares[c]=all[c]>0?Math.min(1,oil[c]/all[c]):0;
        var state=donor.state();var inventory=donor.inventory();
        double viscosity=FluidThermodynamics.holdsPhase(state,FluidThermodynamics.OIL)
                ?model.phaseCarrierViscosity(state,FluidThermodynamics.OIL,new MixtureViscosity.Workspace(),model.particles(inventory.tags(),inventory.moles())):0;
        if(!Double.isFinite(viscosity))viscosity=0;
        return new Carried(new Liquid(share*flow,viscosity,Flare.liquidSoot(viscosity),Flare.unburnt(viscosity),shares),oil);
    }

    /** The heat of amounts {@code moles} (world list), J/kg; 0 for none. */
    private double perKilogram(double[] moles) {
        double heat=0,mass=0;
        for(int c=0;c<moles.length;c++){double n=Math.max(0,moles[c]);heat+=n*heatingValues[c];mass+=n*molarMasses[c];}
        return mass>0?heat/mass:0;
    }

    /** Flare {@code id}'s liquid over its last booked span; null for none, or no flare. */
    public Liquid liquid(long id) {
        if(tip(id)<=0)return null;
        return liquids.get(id);
    }

    /** Flare {@code id}'s flame for its presentation: its last booked span, else none. Null for no flare. */
    public Flame flame(long id) {
        if(tip(id)<=0)return null;
        return flames.getOrDefault(id,Flame.NONE);
    }

    /** Flare {@code id} as its page shows it: its last booked span, else no flow. Null for no flare. */
    public View view(long id) {
        double tip=tip(id);if(tip<=0)return null;
        var v=views.get(id);
        return v!=null?v:new View(0,0,0,Flare.AMBIENT,limits.getOrDefault(id,0.),Flare.rated(tip),Status.NO_FLOW,0);
    }

    /** Flare {@code id}'s active alarms. */
    public List<EquipmentAlarm> alarms(long id) {
        var v=view(id);return v==null?List.of():v.alarms();
    }

    /** Forgets flares that left: at each dispatch. */
    void sync() {
        views.keySet().removeIf(id->tip(id)<=0);limits.keySet().removeIf(id->tip(id)<=0);flames.keySet().removeIf(id->tip(id)<=0);liquids.keySet().removeIf(id->tip(id)<=0);
    }
}
