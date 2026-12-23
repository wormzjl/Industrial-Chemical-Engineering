package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.network.Burners;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.FiredCoil;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PassiveStepSolver;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import com.wormzjl.icheme.science.fluid.network.ShaftPlan;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import java.util.*;

/**
 * The fired heaters' burners (batch 2026-11-09-furnace-fuel-power, FURNACE_FUEL_POWER_PLAN.md): the coupling between a
 * radiant coil's island and its fuel's, which never share a fluid. Arithmetic on the server thread only, as the shaft
 * trains' and the electric stores' hooks are:
 * <ul>
 * <li>at each commit or replay of a radiant coil, its <em>demand</em>: the heat it would take to hold its set point at its
 * design duty, W, read from the slice it solved (its heat where it reached the set point, its available heat over its
 * firing share where it fell short, its design duty where its stream flowed below the set point with no fuel or air to try;
 * 0 for an inlet at the set point). It never reads the capped heat as the demand, so a short slice cannot ratchet the fuel
 * down. Fire follows flow (owner's decisions O6 and P5, batch 2026-11-27-port-lines-and-desalter-unit): a coil whose
 * contents stand still asks for nothing and puts its burners out, as a real heater's are cut back on low pass flow, so the
 * first stream after it finds them out and relights them. Beside it, the coil's heat in the span (0 while still);</li>
 * <li>at each commit or replay of the fuel's island, the heat the burners fired, W: the lower heating value of the
 * components delivered to the firebox over the span (the material records' {@code combustion} sub-records), and the
 * combustion-air fans' draw at that firing, booked on the burners' electric store. A slice whose valve asked for fuel sets
 * whether the burners deliver: the valve passed at least {@link Burners#SHORT} of its target in mass and it burns
 * ({@code delivering}), or it passed less, nothing included ({@code fuelShort}); a slice booked while the coil stands still
 * sets neither, and the still coil's booking clears both. The debt, J, grows by the fuel of the coil's last heat over the
 * span and falls by what burnt, never below 0: fuel burnt with no heat taken is lost up the stack, not credited;</li>
 * <li>at each dispatch, the slice inputs: the fuel valve's mass target, the demand's fuel plus the debt over
 * {@link Burners#RESERVE_SECONDS}, over the fuel's heating value, 0 with the burners out, unpowered or on a still coil (a
 * debt stands until the stream returns) ({@link ShaftPlan.Kind#FUEL}); the radiant coil's limit
 * ({@link ShaftPlan.Kind#BURNERS}), 0 unpowered, 1 while the burners deliver (the receiver lends the slice's fuel and the debt
 * repays it, so the coil fires to its set point at once), else the share of its duty the fired heat allows
 * ({@link Burners#limit}): 0 for burners put out by a still coil, so a stream's first slice takes no heat, its booking asks
 * the duty's fuel, and the coil fires from the slice after that fuel was delivered;</li>
 * <li>a heater whose demand, fired heat or delivery moved wakes the other island, and a fuel island whose next target leaves
 * its valve's deadband wakes itself ({@link IslandCoordinator#shaftsMoved});</li>
 * <li>its alarms ({@link #alarms}): {@code NO POWER}, {@code NO FUEL}, {@code LOW FUEL}, {@code FUEL NOT COMBUSTIBLE}. No fuel
 * means fuel was asked and did not come: a fuel slice that asked passed nothing, or no fuel island books for the burners
 * at all (no fuel line). Fuel first asked is on its way until the fuel island's slice that asks for it is booked, so a
 * relighting stream's unfired slices raise none.</li>
 * </ul>
 * All of it is state: a load starts every heater at no demand, no fuel, no debt and not delivering, and the first slices
 * light it again.
 */
public final class FiredHeaters {
    /** A moved demand or fired heat wakes the other island past this share (plus 1 W). */
    static final double WAKE=1e-2;
    /** A coil carrying less than this, kg/s, stands still (a packed line replays flows of 1e-27 kg/s). */
    static final double STILL=1e-6;
    /** A heater as its page shows it: its radiant demand, the fuel asked for and fired (W), the fuel's mass flow (kg/s) and heat (J/kg), the fans' draw (W), its alarms. */
    public record View(double demand,double asked,double fired,double fuelFlow,double heatingValue,double fanDraw,List<EquipmentAlarm> alarms) {}

    /**
     * A heater's flue for its presentation (batch 2026-11-10-custom-shader-system, W5): the heat fired (W), the fuel's mass flow
     * (kg/s), the flue gas's water (kg per kg of dry flue gas, {@link Burners#waterShare}) and the fuel's phase, as its last
     * fuel slice burnt them; methane's water and {@code GAS} before any fuel arrived.
     */
    public record Flue(double fired,double fuelFlow,double waterShare,Burners.Fuel fuel) {
        /** The flue gas, kg/s: the fuel and its combustion air ({@link Burners#flueFlow}). */
        public double flueFlow(){return Burners.flueFlow(fuelFlow,fired);}
    }

    private static final class Heater {
        final long burners;
        long radiant;
        /** The radiant coil's demand and its heat in its last booked span (0 for still tubes), the fuel fired (W), the fuel's mass flow (kg/s), heat (J/kg). */
        double demand,heat,fired,flow,perKilogram;
        /** Fuel heat the coil's firing needed and the burners have not fired, J, never below 0. */
        double owed;
        double water=Burners.METHANE_WATER;
        Burners.Fuel fuel=Burners.Fuel.GAS;
        boolean demandSeen;
        /** The last fuel slice whose valve had a positive target: it delivered it ({@code delivering}), or less than {@link Burners#SHORT} of it in mass, nothing included ({@code fuelShort}). */
        boolean delivering,fuelShort;
        /** A fuel island has booked a span for these burners since the load: a burner with no fuel line has none. */
        boolean fuelBooked;
        /** The radiant coil's last booked span stood still: the burners are out and ask no fuel. */
        boolean still;
        Long radiantIsland;
        Heater(long burners){this.burners=burners;}
    }

    private final WorldTopologyLedger topology;
    private final IslandCoordinator coordinator;
    private final ElectricStores electric;
    private final double[] heatingValues,molarMasses;
    private final List<String> worldAxis;
    /** The formulas, atoms of C, H, N, O, S per molecule, for the flue's water; null: methane's. */
    private final double[][] formulas;
    private final Map<Long,Heater> heaters=new TreeMap<>();
    /** The burners of each radiant coil: rebuilt when a lookup misses and the registrations moved since. */
    private final Map<Long,Long> byRadiant=new HashMap<>();
    /** The registrations' version ({@link WorldTopologyLedger#version}) at the last rebuild: a coil with no burners misses at every decision. */
    private long synced=-1;

    /**
     * @param heatingValues the network's lower heating values, J/mol, in its conserved order ({@link com.wormzjl.icheme.science.material.MaterialCatalog#heatingValues})
     * @param molarMasses   its molar masses, kg/mol, in the same order
     */
    public FiredHeaters(WorldTopologyLedger topology,IslandCoordinator coordinator,ElectricStores electric,double[] heatingValues,double[] molarMasses) {
        this(topology,coordinator,electric,heatingValues,molarMasses,null);
    }
    /** @param formulas the formulas in the same order ({@link com.wormzjl.icheme.science.material.MaterialCatalog#formulas}), or null: every flue takes methane's water */
    public FiredHeaters(WorldTopologyLedger topology,IslandCoordinator coordinator,ElectricStores electric,double[] heatingValues,double[] molarMasses,double[][] formulas) {
        this(topology,coordinator,electric,heatingValues,molarMasses,formulas,null);
    }
    /** @param worldAxis the order of the world arrays, or null when results use those arrays' basis directly */
    public FiredHeaters(WorldTopologyLedger topology,IslandCoordinator coordinator,ElectricStores electric,double[] heatingValues,double[] molarMasses,double[][] formulas,List<String> worldAxis) {
        this.topology=Objects.requireNonNull(topology);this.coordinator=Objects.requireNonNull(coordinator);this.electric=Objects.requireNonNull(electric);
        if(heatingValues.length!=molarMasses.length||formulas!=null&&formulas.length!=molarMasses.length||worldAxis!=null&&worldAxis.size()!=molarMasses.length)
            throw new IllegalArgumentException("Burner fuel properties and component list disagree");
        this.heatingValues=heatingValues.clone();this.molarMasses=molarMasses.clone();this.formulas=formulas==null?null:formulas.clone();
        this.worldAxis=worldAxis==null?null:List.copyOf(worldAxis);
    }

    /** Follows the registrations: a heater for every burners registration, keyed by it; a gone one leaves. On a missed lookup. */
    void sync() {
        synced=topology.version();
        var present=new HashSet<Long>();byRadiant.clear();
        for(var r:topology.active().values()){var d=r.device();if(!d.burner())continue;present.add(d.id());byRadiant.put(d.heat().partner(),d.id());
            heaters.computeIfAbsent(d.id(),Heater::new).radiant=d.heat().partner();}
        heaters.keySet().retainAll(present);
    }
    private Heater ofBurners(long id) {
        var h=heaters.get(id);if(h!=null)return h;
        var r=topology.active().get(id);if(r==null||!r.device().burner())return null;
        sync();return heaters.get(id);
    }
    private Heater ofRadiant(long id) {
        Long burners=byRadiant.get(id);
        if(burners==null&&synced!=topology.version()){sync();burners=byRadiant.get(id);}
        return burners==null?null:heaters.get(burners);
    }

    /** Whether heater {@code burners}' burners are lit: its radiant coil's burners switched on. */
    private boolean lit(Heater h) {
        var coil=topology.active().get(h.radiant);
        return coil!=null&&coil.device().heat()!=null&&coil.device().heat().control().share()>0;
    }

    /**
     * The fuel the heater asks for, kg/s: its demand's fuel and its debt paid over {@link Burners#RESERVE_SECONDS}, over the
     * fuel's heat; 0 with its burners out or unpowered, on a still coil (its debt waits for the stream), or with neither a
     * demand nor a debt.
     */
    private double target(Heater h) {
        if(!lit(h)||!electric.powered(h.burners)||h.still)return 0;
        double fired=Burners.fired(h.demand)+h.owed/Burners.RESERVE_SECONDS;
        if(!(fired>0))return 0;
        // Until fuel has arrived, its heat is unknown: the valve asks for the demand's fuel on methane's heat (50 MJ/kg).
        double perKilogram=h.perKilogram>0?h.perKilogram:5e7;
        return fired/perKilogram;
    }

    /** Each heater's slice inputs at dispatch (reads only): its fuel valve's target, its radiant coil's limit. */
    void plans(PassiveNetwork graph,Map<Long,ShaftPlan> out) {
        for(var pipe:graph.pipes()) {
            if(pipe.control() instanceof FlowControl.ControlValve valve&&valve.source()==FlowControl.ValveSource.BURNER) {
                var h=ofBurners(ShaftPlan.sinkActuator(graph,pipe,valve));
                if(h!=null)out.put(h.burners,new ShaftPlan(ShaftPlan.Kind.FUEL,target(h)));
            } else if(pipe.heat() instanceof FiredCoil coil) {
                long id=graph.reservoirs().get(pipe.first()).id();var h=ofRadiant(id);
                // Burners that delivered their last fuel fire the coil's whole duty: the receiver lends the slice's fuel, the debt repays it.
                if(h!=null)out.put(id,new ShaftPlan(ShaftPlan.Kind.BURNERS,!electric.powered(h.burners)?0:h.delivering?1:Burners.limit(h.fired,coil.duty())));
            }
        }
    }

    /** Material delivered to one firebox over the accepted span, on the island's conserved basis. */
    private static final class FuelTransfer {
        final double[] moles;
        double solids;
        FuelTransfer(int components){moles=new double[components];}
        void add(double[] moved,double solidMass) {
            for(int c=0;c<moles.length;c++)moles[c]+=Math.max(0,-moved[c]);
            solids+=solidMass;
        }
    }

    private static Map<Long,FuelTransfer> fuelTransfers(PassiveIntervalSolver.Result result) {
        var transfers=new HashMap<Long,FuelTransfer>();
        for(var b:result.boundaries()) {
            if(b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE||b.solidDirection()>0)continue;
            var moved=b.moles();
            transfers.computeIfAbsent(b.nodeId(),id->new FuelTransfer(moved.length)).add(moved,b.solids().massKg());
        }
        return transfers;
    }

    /** A committed or replayed span of {@code island}: each radiant coil's demand and each burners' fired heat in it, the fans' draw. */
    void booked(long island,long start,long end,PassiveIntervalSolver.Result result) {
        if(end<=start)return;
        double seconds=coordinator.time().seconds(end-start);var solved=result.graph();var average=result.averageMassFlows();
        Map<Long,Double> heat=null;
        Map<Long,FuelTransfer> fuel=null;
        var wake=new TreeSet<Long>();
        boolean self=false;
        for(int e=0;e<solved.pipes().size();e++) {
            var pipe=solved.pipes().get(e);
            if(pipe.control() instanceof FlowControl.ControlValve valve&&valve.source()==FlowControl.ValveSource.BURNER) {
                var h=ofBurners(ShaftPlan.sinkActuator(solved,pipe,valve));if(h==null)continue;
                if(fuel==null)fuel=fuelTransfers(result);
                var delivered=fuel.get(solved.reservoirs().get(pipe.second()).id());
                double joules=0,mass=0;
                if(delivered!=null) {
                    var moles=worldAxis==null?delivered.moles:PortAccounts.onWorld(island,coordinator.model(island).components(),worldAxis,delivered.moles);
                    mass=PortAccounts.mass(molarMasses,moles)+delivered.solids;
                    for(int c=0;c<moles.length;c++)joules+=moles[c]*heatingValues[c];
                    if(mass>0) {
                        h.perKilogram=joules/mass;
                        h.water=formulas==null?Burners.METHANE_WATER:Burners.waterShare(moles,formulas);
                        h.fuel=delivered.solids>0?Burners.Fuel.SOLID:result.pipeTransfers().stream().filter(t->t.pipeId()==pipe.id())
                                .findFirst().map(PipeTransfer::forward).map(FiredHeaters::phase).orElse(h.fuel);
                    }
                }
                double fired=joules/seconds,before=h.fired,asked=valve.massTarget();
                h.flow=mass/seconds;h.fired=fired;
                // A shut valve is no evidence of the supply: only a slice that asked for fuel sets whether it delivered. Fuel
                // planned while the stream flowed and booked after the coil stood still does not relight burners out on no flow.
                boolean wasDelivering=h.delivering;
                h.fuelBooked=true;
                if(asked>0&&!h.still){h.fuelShort=h.flow<Burners.SHORT*asked;h.delivering=joules>0&&!h.fuelShort;}
                // The coil's firing over this island's own span at its last heat rate, less what burnt: no credit for fuel burnt with no heat taken.
                h.owed=Math.max(0,h.owed+Burners.fired(h.heat)*seconds-joules);
                electric.bookedBurners(h.burners,ElectricStores.burnerDraw(topology.active().get(h.burners),fired),start,end);
                if((moved(before,fired)||wasDelivering!=h.delivering)&&h.radiantIsland!=null)wake.add(h.radiantIsland);
                // A target outside the solved valve's deadband ends this island's rest, so a debt is not replayed for a whole certificate.
                if(!keeps(target(h),asked))self=true;
            } else if(pipe.heat() instanceof FiredCoil coil) {
                long id=solved.reservoirs().get(pipe.first()).id();var h=ofRadiant(id);if(h==null)continue;
                if(heat==null){heat=new HashMap<>();for(var b:result.boundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.HEAT)heat.merge(b.nodeId(),b.totalEnergyJoule(),Double::sum);}
                double rate=heat.getOrDefault(pipe.id(),0.)/seconds,flow=Math.abs(average[e]);
                h.heat=flow<STILL?0:Math.max(0,rate);
                var inlet=solved.reservoirs().get(average[e]>=0?pipe.first():pipe.second()).state();
                double demand;
                // Fire follows flow (WP4): still contents ask for nothing and put the burners out.
                boolean wasDelivering=h.delivering;h.still=flow<STILL;
                // A stop clears the delivery's verdict: a restart is judged on its own fuel slices.
                if(h.still){demand=0;h.delivering=false;h.fuelShort=false;}
                else if(coil.firing()>0&&coil.firing()<1)demand=coil.available()/coil.firing();
                else if(coil.firing()==1)demand=Math.max(0,rate);
                else demand=inlet.temperature()<coil.setTemperature()-.05&&coil.duty()>0?coil.duty():0;
                demand=Math.min(coil.duty(),demand);
                double before=h.demand;h.demand=demand;h.radiantIsland=island;h.demandSeen=true;
                if(moved(Burners.fired(before),Burners.fired(demand))||wasDelivering!=h.delivering)wake.addAll(fuelIslands(h));
            }
        }
        wake.remove(island);
        if(self)wake.add(island);
        if(!wake.isEmpty())coordinator.shaftsMoved(wake);
    }

    /** Whether a fuel valve at {@code asked} kg/s keeps it for a plan of {@code target}: {@link ShaftPlan#apply}'s deadband. */
    private static boolean keeps(double target,double asked) {
        return Math.abs(target-asked)<=PassiveStepSolver.VALVE_DEADBAND*Math.max(target,asked)+1e-9&&(target>0)==(asked>0);
    }

    /** Resolve the receiver's current island after its supply line splits or rejoins. */
    private Collection<Long> fuelIslands(Heater h) {
        return islandsOf.apply(h.burners);
    }
    /** Every island holding device {@code id} (the registry's), for {@link #fuelIslands}; none until {@link #islands} is set. */
    private java.util.function.LongFunction<java.util.Collection<Long>> islandsOf=id->List.of();
    /** Sets the lookup of the islands holding a device ({@code PhysicalRegistry.islands}). */
    void islands(java.util.function.LongFunction<java.util.Collection<Long>> lookup){islandsOf=java.util.Objects.requireNonNull(lookup);}

    private static boolean moved(double before,double after){return (before>0)!=(after>0)||Math.abs(after-before)>WAKE*Math.max(before,after)+1;}

    /** A powered unit changed: its heater's islands read the new plans (the store's cadence wakes the fuel island only). */
    void powerMoved(long burners) {
        var h=heaters.get(burners);if(h==null)return;
        var wake=new ArrayList<Long>();if(h.radiantIsland!=null)wake.add(h.radiantIsland);wake.addAll(fuelIslands(h));
        if(!wake.isEmpty())coordinator.shaftsMoved(wake);
    }

    /** Heater {@code burners}' active alarms, in their order. */
    public List<EquipmentAlarm> alarms(long burners) {
        var h=ofBurners(burners);if(h==null)return List.of();
        var out=new ArrayList<EquipmentAlarm>();
        if(!lit(h))return out;
        if(!electric.powered(h.burners)){out.add(EquipmentAlarm.NO_POWER);return out;}
        double asked=Burners.fired(h.demand);
        if(!(asked>0)||!h.demandSeen)return out;
        if(h.flow>0&&h.perKilogram==0)out.add(EquipmentAlarm.NOT_COMBUSTIBLE);
        // No fuel: a slice that asked passed nothing, or no fuel island books for the burners; fuel first asked is on its way.
        else if(!(h.fired>0)){if(h.fuelShort||!h.fuelBooked)out.add(EquipmentAlarm.NO_FUEL);}
        else if(h.fuelShort)out.add(EquipmentAlarm.LOW_FUEL);
        return out;
    }

    /** Every heater with an active alarm, by its burners' identity. */
    public Map<Long,List<EquipmentAlarm>> alarms() {
        var out=new TreeMap<Long,List<EquipmentAlarm>>();
        for(long id:heaters.keySet()){var a=alarms(id);if(!a.isEmpty())out.put(id,a);}
        return out;
    }

    /** Heater {@code burners}' debt, J: the fuel heat its coil's firing needed and its burners have not fired; 0 for none. */
    double debt(long burners){var h=ofBurners(burners);return h==null?0:h.owed;}

    /** The burners of radiant coil {@code radiant}, or 0. */
    public long burnersOf(long radiant){var h=ofRadiant(radiant);return h==null?0:h.burners;}

    /** The phase a burner's fuel arrives in: solids carried with it, else liquid where its liquid moles outweigh its vapour's. */
    static Burners.Fuel phase(PassiveNetwork.Reservoir donor) {
        if(!donor.inventory().solids().empty()||!donor.state().solids().empty())return Burners.Fuel.SOLID;
        var s=donor.state();double liquid=0,vapor=0;
        for(double n:s.liquidAmountsView())liquid+=Math.max(0,n);
        for(double n:s.aqueousAmountsView())liquid+=Math.max(0,n);
        for(double n:s.vaporAmountsView())vapor+=Math.max(0,n);
        return liquid>vapor?Burners.Fuel.LIQUID:Burners.Fuel.GAS;
    }

    private static Burners.Fuel phase(PipeTransfer.Stream fuel) {
        var phases=fuel.phaseMoles();
        double liquid=0,vapor=0;
        for(int c=0;c<phases[0].length;c++){liquid+=phases[0][c]+phases[1][c];vapor+=phases[2][c];}
        return liquid>vapor?Burners.Fuel.LIQUID:Burners.Fuel.GAS;
    }

    /** Heater {@code burners}' flue as its last fuel slice burnt (a read), or null for none. */
    public Flue flue(long burners) {
        var h=ofBurners(burners);if(h==null)return null;
        return new Flue(h.fired,h.flow,h.water,h.fuel);
    }

    /** Heater {@code burners} as its page shows it, or null for none. */
    public View view(long burners) {
        var h=ofBurners(burners);if(h==null)return null;
        return new View(h.demand,Burners.fired(h.demand),h.fired,h.flow,h.perKilogram,ElectricStores.burnerDraw(topology.active().get(h.burners),h.fired),alarms(burners));
    }

    /** The design fuel of burners registration {@code r}, W: its radiant coil's duty at full firing. */
    static double designFired(WorldTopologyLedger.Registration r) {
        var heat=r==null?null:r.device().heat();
        return heat==null?0:Burners.fired(HeatSides.coilDuty(HeatSides.Side.RADIANT,heat.area(),1));
    }
}
