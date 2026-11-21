package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.Burners;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.ExhaustCoil;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;

import java.util.function.Function;
import java.util.function.LongPredicate;
import java.util.function.LongToDoubleFunction;
import java.util.function.LongUnaryOperator;
import com.wormzjl.icheme.science.fluid.network.ShaftPlan;
import com.wormzjl.icheme.science.machine.PrimeMover;

import java.util.*;

/**
 * The fuelled prime movers' fuel and exhaust (batch 2026-11-10-prime-movers, PRIME_MOVERS_PLAN.md sections 3 to 10): the
 * coupling between a combustion engine's or gas turbine's shaft train, its fuel's island and its steam coil's island.
 * Arithmetic on the server thread only, as the burners' is ({@link FiredHeaters}); {@link ShaftTrains} drives it:
 * <ul>
 * <li>at each commit or replay of a fuel island, the heat the set fired, W: the mass flow into its fuel void over the span
 * times the fuel's lower heating value ({@link Burners#perKilogram}), the supply's pressure and the fuel's phase;</li>
 * <li>at the train's step, the net shaft power that fuel gives ({@link PrimeMover#net}), the train's {@code available};
 * then from the governor's feed-forward the fuel target: the fuel for that power on the Willans line with
 * {@link Burners#MARGIN}, at most what the supply's pressure passes ({@link PrimeMover#supplyShare}, owner P5 A), 0 stopped
 * or on the wrong phase (owner P6 B: an engine takes liquid, a gas turbine gas);</li>
 * <li>at each dispatch, the fuel valve's target ({@link ShaftPlan.Kind#FUEL}, keyed by the fuel void) and a gas turbine's
 * steam coil's gas ({@link ShaftPlan.Kind#EXHAUST}: its capacity rate and the model's exhaust temperature);</li>
 * <li>its status word when short: {@code NO FUEL}, {@code WRONG FUEL}, {@code FUEL NOT COMBUSTIBLE}, {@code LOW FUEL PRESSURE},
 * {@code LOW FUEL}.</li>
 * </ul>
 * All of it is state: a load starts every set unfired, and its first slices light it again (owner P10 A: self-starting).
 */
public final class PrimeMovers {
    /** A set as its page shows it: fired heat, fuel flow, its heat, supply pressure, net shaft power, exhaust flow, its temperature and heat, radiator heat, the coil's heat and the stack. */
    public record View(String model, double fired, double fuelFlow, double heatingValue, double supply, double required, double net, double exhaustFlow, double exhaust,
                       double exhaustHeat, double cooling, double coilHeat, double stack, Burners.Fuel fuel, double delivered) {}

    private static final class Fired {
        double fired, flow, perKilogram, supply = Double.NaN, coilHeat;
        boolean seen, wrongPhase;
        Burners.Fuel fuel;
        ExhaustRecovery.Firing firing;
        double stack, delivered;

    }

    record Route(boolean modular, boolean open, long coil) {
        static Route legacy(long coil) { return new Route(false, true, coil); }
    }

    private final double[] heatingValues, molarMasses;
    private final Map<FluidThermodynamics, double[]> heatingByModel = new WeakHashMap<>();
    private Function<FluidThermodynamics, double[]> localHeating;
    private final Map<Long, Route> routes = new HashMap<>();
    private final Map<Long, Long> stoppedAt = new HashMap<>();
    private final Map<Long, ExhaustRecovery> recovery = new HashMap<>();
    private final Map<Long, Long> recoveryFuel = new HashMap<>();
    private final Map<Long, Fired> sets = new HashMap<>();
    /** Each fuel void's set (its shaft unit), each coil's fuel void: rebuilt by {@link #sync}. */
    private final Map<Long, Long> unitOfFuel = new HashMap<>(), fuelOfCoil = new HashMap<>();
    private final Map<Long, PrimeMover> laws = new HashMap<>();

    /**
     * @param heatingValues the network's lower heating values, J/mol, in its conserved order
     * @param molarMasses   its molar masses, kg/mol
     */
    public PrimeMovers(double[] heatingValues, double[] molarMasses) {
        if (heatingValues.length != molarMasses.length) throw new IllegalArgumentException("Heating values and molar masses disagree");
        this.heatingValues = heatingValues.clone();
        this.molarMasses = molarMasses.clone();
        localHeating = model -> this.heatingValues;
    }

    void localHeating(Function<FluidThermodynamics, double[]> heating) { localHeating = heating; }

    long recoveryFuel(long coil) { return recoveryFuel.getOrDefault(coil, 0L); }

    Set<Long> recoveryCoils() {
        var coils = new HashSet<>(recoveryFuel.keySet());
        coils.addAll(recovery.keySet());
        return coils;
    }

    long recoveryCoil(long unit) {
        var route = routes.get(unit);
        return route != null && route.modular() ? route.coil() : 0;
    }

    void retireRecovery(long coil, boolean removed, long now, SimulationTime time) {
        var ledger = recovery.get(coil);
        if (ledger == null) return;
        if (removed) {
            ledger.settle();
            recovery.remove(coil);
        } else if (!recoveryFuel.containsKey(coil)) ledger.cutoff(now, time);
    }

    void stopRecovery(long unit, long tick, SimulationTime time) {
        stoppedAt.put(unit, tick);
        var ledger = recovery.get(recoveryCoil(unit));
        if (ledger != null) ledger.cutoff(tick, time);
    }

    ExhaustCoil recoveryGas(long coil, long tick) {
        var ledger = recovery.get(coil);
        return ledger == null ? ExhaustCoil.RECOVERY_COLD : ledger.gas(tick);
    }

    long nextGasChange(long coil, long tick) {
        var ledger = recovery.get(coil);
        return ledger == null ? Long.MAX_VALUE : ledger.nextChange(tick);
    }

    void settleRecoveryForSave(LongUnaryOperator admitted, SimulationTime time) {
        recovery.forEach((coil, ledger) -> {
            long tick = admitted.applyAsLong(coil);
            if (tick < 0) ledger.settle();
            else {
                ledger.cutoff(tick, time);
            }
        });
    }

    boolean hasModularRoutes() { return routes.values().stream().anyMatch(Route::modular); }

    boolean open(long unit) {
        var route = routes.get(unit);
        return route == null || route.open();
    }

    boolean gasTurbineFuel(long fuel) {
        Long unit = unitOfFuel.get(fuel);
        var law = unit == null ? null : laws.get(unit);
        return law != null && law.model().family() == PrimeMover.Family.GAS_TURBINE;
    }

    /** The world's sets: each prime mover unit with its fuel void and law, and its coil's registration ({@code coil}, 0 for none). */
    void sync(Collection<ShaftUnit> units, Function<ShaftUnit, Route> routeOf, Function<ShaftUnit, PrimeMover> law) {
        unitOfFuel.clear();
        fuelOfCoil.clear();
        laws.clear();
        routes.clear();
        recoveryFuel.clear();
        for (var u : units) {
            if (!u.kind().primeMover() || u.fluid() == 0) continue;
            var l = law.apply(u);
            if (l == null) continue;
            unitOfFuel.put(u.fluid(), u.id());
            laws.put(u.id(), l);
            var route = routeOf.apply(u);
            routes.put(u.id(), route);
            long c = route.coil();
            if (c > 0) {
                fuelOfCoil.put(c, u.fluid());
                if (route.modular()) recoveryFuel.put(c, u.fluid());
            }
        }
        sets.keySet().retainAll(laws.keySet());
        stoppedAt.keySet().retainAll(laws.keySet());
    }

    private Fired set(long unit) {
        return sets.computeIfAbsent(unit, k -> new Fired());
    }

    /** The set's law, or null for a unit that is not a prime mover. */
    PrimeMover law(long unit) {
        return laws.get(unit);
    }

    /** The net shaft power the set's last fired fuel gives, W. */
    double available(long unit) {
        var l = laws.get(unit);
        var s = sets.get(unit);
        return l == null || s == null || !open(unit) ? 0 : l.net(s.fired);
    }

    /** Whether fuel arrives: the set's idle fuel is fired at least. */
    boolean firing(long unit) {
        var l = laws.get(unit);
        var s = sets.get(unit);
        return l != null && s != null && open(unit) && s.fired >= .99 * l.model().family().idle() * l.model().ratedFuel();
    }

    /** The fuel target, kg/s, for {@code governorPower} W of net shaft power, 0 for a set that does not run or burns the wrong phase. */
    double target(long unit, double governorPower, boolean running) {
        var l = laws.get(unit);
        if (l == null || !running || !open(unit)) return 0;
        var s = set(unit);
        if (s.wrongPhase && l.model().family() == PrimeMover.Family.ENGINE) return 0;
        double heat = s.perKilogram > 0 ? s.perKilogram : l.defaultHeatingValue();
        double requested = l.fuel(l.grossFor(governorPower)) * Burners.MARGIN;
        return l.admissibleFuelHeat(requested, s.supply) / heat;
    }

    /** Why the set is short of fuel, its status word in place of {@code LOW FUEL}. */
    String shortWord(long unit) {
        var l = laws.get(unit);
        var s = sets.get(unit);
        if (!open(unit)) return "EXHAUST DISCONNECTED";
        if (l == null || s == null || !s.seen) return "NO FUEL";
        if (s.wrongPhase) return "WRONG FUEL";
        if (s.flow > 0 && s.perKilogram == 0) return "FUEL NOT COMBUSTIBLE";
        if (!(s.fired > 0)) return Double.isFinite(s.supply) && l.supplyShare(s.supply) < 1 ? "LOW FUEL PRESSURE" : "NO FUEL";
        return Double.isFinite(s.supply) && s.supply < l.model().required() ? "LOW FUEL PRESSURE" : "LOW FUEL";
    }

    /** The plans at dispatch (reads only): each fuel valve's target from {@code targets} (by fuel void), each coil's gas. */
    void plans(PassiveNetwork graph, Map<Long, Double> targets, Map<Long, ShaftPlan> out, long start, LongPredicate failed) {
        for (var pipe : graph.pipes()) {
            if (pipe.control() instanceof FlowControl.ControlValve valve && valve.source() == FlowControl.ValveSource.ENGINE) {
                long fuel = graph.reservoirs().get(pipe.second()).id();
                Long unit = unitOfFuel.get(fuel);
                if (unit != null) out.put(fuel, new ShaftPlan(ShaftPlan.Kind.FUEL,
                        open(unit) && !failed.test(fuel) ? targets.getOrDefault(fuel, 0.0) : 0));
            } else if (pipe.heat() instanceof ExhaustCoil) {
                long coil = graph.reservoirs().get(pipe.first()).id();
                var ledger = recovery.get(coil);
                var gas = recoveryFuel.containsKey(coil) || ledger != null || ((ExhaustCoil) pipe.heat()).directional()
                        ? ShaftPlan.recovery(recoveryGas(coil,start)) : gas(coil);
                if (gas != null) out.put(coil, gas);
            }
        }
    }

    /** Coil {@code coil}'s gas plan: its set's exhaust capacity rate and temperature, none while it is not fired; null for no set. */
    ShaftPlan gas(long coil) {
        Long fuel = fuelOfCoil.get(coil);
        Long unit = fuel == null ? null : unitOfFuel.get(fuel);
        var l = unit == null ? null : laws.get(unit);
        if (l == null) return null;
        var s = sets.get(unit);
        double fired = s == null ? 0 : s.fired, flue = l.flue(l.exhaustHeat(fired, l.gross(fired)));
        return flue > 0 ? new ShaftPlan(ShaftPlan.Kind.EXHAUST, flue, l.model().exhaust()) : new ShaftPlan(ShaftPlan.Kind.EXHAUST, 0, 0);
    }

    /** The coils whose set's fuel is booked: {@code fuel} void to coil. */
    Map<Long, Long> coils() {
        var out = new HashMap<Long, Long>();
        for (var e : fuelOfCoil.entrySet()) if (!recoveryFuel.containsKey(e.getKey())) out.put(e.getValue(), e.getKey());
        return out;
    }

    /** A committed or replayed span: each fuel void's fired heat, supply and phase, each coil's heat. Returns the units whose fuel was booked. */
    List<Long> booked(long start, long end, PassiveIntervalSolver.Result result, SimulationTime time,
                      FluidThermodynamics model, LongToDoubleFunction shaftLoad, LongUnaryOperator waterAdmitted,
                      MachineHealth health) {
        if (end <= start) return List.of();
        var solved = result.graph();
        var average = result.averageMassFlows();
        double seconds = time.seconds(end - start);
        Map<Long, Double> heat = null;
        Map<Long, PipeTransfer.Stream> fuelStreams = null;
        var out = new ArrayList<Long>();
        for (int e = 0; e < solved.pipes().size(); e++) {
            var pipe = solved.pipes().get(e);
            if (pipe.control() instanceof FlowControl.ControlValve valve && valve.source() == FlowControl.ValveSource.ENGINE) {
                Long unit = unitOfFuel.get(solved.reservoirs().get(pipe.second()).id());
                if (unit == null) continue;
                var l = laws.get(unit);
                var donor = solved.reservoirs().get(pipe.first());
                var s = set(unit);
                var phase = FiredHeaters.phase(donor);
                // The valve stays shut on the wrong phase (owner P6 B): an engine burns liquid, a gas turbine gas.
                s.wrongPhase = donor.state().mass() > 0 && (l.model().family() == PrimeMover.Family.ENGINE ? phase != Burners.Fuel.LIQUID : phase != Burners.Fuel.GAS);
                double flow = Math.max(0, average[e]);
                s.flow = flow;
                if (l.model().family() == PrimeMover.Family.GAS_TURBINE) {
                    if (fuelStreams == null) {
                        fuelStreams = new HashMap<>();
                        for (var transfer : result.pipeTransfers()) fuelStreams.put(transfer.pipeId(), transfer.forward());
                    }
                    var moved = fuelStreams.get(pipe.id());
                    var amounts = moved == null ? null : moved.phaseMoles();
                    double[] lhv = heatingByModel.computeIfAbsent(model, localHeating);
                    double chemical = 0, liquid = 0, solid = moved == null ? 0 : moved.solids().massKg();
                    if (amounts != null) for (int c = 0; c < amounts[2].length; c++) {
                        chemical += amounts[2][c] * lhv[c];
                        liquid += (amounts[0][c] + amounts[1][c]) * model.molecularWeight(c);
                    }
                    double mass = moved == null ? 0 : moved.massKg();
                    if (health != null) health.turbineFuel(solved.reservoirs().get(pipe.second()).id(), start, end,
                            mass > 0 ? liquid / mass : 0, mass > 0 ? solid / mass : 0);
                    s.wrongPhase = mass > 0 && liquid + solid > Burners.GAS_TRACE * mass;
                    s.fired = chemical / seconds;
                    s.flow = mass / seconds;
                    if (mass > 0 && chemical > 0) s.perKilogram = chemical / mass;
                    s.firing = ExhaustRecovery.Firing.of(l, chemical, shaftLoad.applyAsDouble(unit), seconds);
                    s.delivered = s.firing.delivered() / seconds;
                    var route = routes.get(unit);
                    if (route != null && route.modular() && route.coil() > 0) {
                        long coil = route.coil();
                        var ledger = recovery.computeIfAbsent(coil, ignored -> new ExhaustRecovery());
                        ledger.publish(start, end, waterAdmitted.applyAsLong(coil), s.firing.exhaust(), l, time);
                        Long stop = stoppedAt.get(unit);
                        if (stop != null && start < stop) ledger.cutoff(stop, time);
                    }
                } else {
                    double perKilogram = Burners.perKilogram(donor.inventory().moles(), molarMasses, heatingValues);
                    if (perKilogram > 0 || flow > 0) s.perKilogram = perKilogram;
                    s.fired = flow * perKilogram;
                }
                s.supply = donor.state().pressure();
                s.fuel = l.model().family() == PrimeMover.Family.GAS_TURBINE ? Burners.Fuel.GAS : phase;
                s.seen = true;
                out.add(unit);
            } else if (pipe.heat() instanceof ExhaustCoil) {
                long coil = solved.reservoirs().get(pipe.first()).id();
                Long fuel = fuelOfCoil.get(coil);
                Long unit = fuel == null ? null : unitOfFuel.get(fuel);
                var gas = (ExhaustCoil) pipe.heat();
                if (unit == null && !gas.directional()) continue;
                if (heat == null) {
                    heat = new HashMap<>();
                    for (var b : result.boundaries())
                        if (b.kind() == ConservativeTransport.BoundaryTransfer.Kind.HEAT) heat.merge(b.nodeId(), b.totalEnergyJoule(), Double::sum);
                }
                double joules = Math.max(0, heat.getOrDefault(pipe.id(), 0.));
                if (gas.directional()) {
                    var ledger = recovery.get(coil);
                    if (ledger != null) ledger.accept(start, end, gas, joules);
                    if (unit != null) set(unit).stack = ExhaustCoil.stack(gas.gasInlet(), gas.flue(), joules / seconds);
                }
                if (unit != null) set(unit).coilHeat = joules / seconds;
            }
        }
        return out;
    }

    /** Set {@code unit} as its page shows it, or null. */
    public View view(long unit) {
        var l = laws.get(unit);
        if (l == null) return null;
        var s = sets.get(unit);
        double fired = s == null ? 0 : s.fired, gross = l.gross(fired), exhaust = l.exhaustHeat(fired, gross), flue = l.flue(exhaust), coil = s == null ? 0 : s.coilHeat;
        return new View(l.model().name(), fired, s == null ? 0 : s.flow, s == null ? 0 : s.perKilogram, s == null ? Double.NaN : s.supply, l.model().required(), l.net(fired),
                l.exhaustFlow(exhaust), fired > 0 ? l.model().exhaust() : PrimeMover.AIR, exhaust, l.cooling(fired, gross), coil,
                s != null && s.stack > 0 && routes.getOrDefault(unit, Route.legacy(0)).modular() ? s.stack
                        : fired > 0 ? ExhaustCoil.stack(l.model().exhaust(), flue, coil) : PrimeMover.AIR,
                s == null || s.fuel == null ? l.model().family() == PrimeMover.Family.ENGINE ? Burners.Fuel.LIQUID : Burners.Fuel.GAS : s.fuel,
                s == null ? 0 : s.delivered);
    }

    /**
     * The water the fuel forms, kg per joule fired: methane 2.25 kg per kg at 50 MJ/kg, diesel (CH1.85) 1.24 kg per kg at
     * 42.8 MJ/kg. The stack's plume reads it; the set's own balance does not.
     */
    static final double GAS_WATER = 2.25 / PrimeMover.METHANE_LHV, LIQUID_WATER = 1.24 / PrimeMover.DIESEL_LHV;

    /**
     * A set's stack as the flue smoke draws it ({@code FluidNetwork.HeaterFlue}): its firing over its rated fuel, its stack's
     * temperature, its exhaust flow, kg/s, the exhaust's water per kg of the rest, and its fuel's phase; null where {@code fuel}
     * is no set's fuel void.
     */
    public record Flue(double firing, double stack, double flow, double water, Burners.Fuel fuel) {}

    /** The stack of the set whose fuel void is {@code fuel} (a read), or null. */
    public Flue flue(long fuel) {
        Long unit = unitOfFuel.get(fuel);
        var l = unit == null ? null : laws.get(unit);
        var v = l == null ? null : view(unit);
        if (v == null) return null;
        double formed = v.fired() * (v.fuel() == Burners.Fuel.GAS ? GAS_WATER : LIQUID_WATER), rest = v.exhaustFlow() - formed;
        return new Flue(Math.clamp(v.fired() / l.model().ratedFuel(), 0, 1), v.stack(), v.exhaustFlow(), rest > 0 ? formed / rest : 0, v.fuel());
    }
}
