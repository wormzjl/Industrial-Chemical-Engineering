package com.wormzjl.icheme.science.fluid.network;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A shaft train's slice input to one connection (batch 2026-11-03-rotating-machinery, W3, build plan section 2): read on
 * the server at dispatch, as a heat side's read is, and applied to the graph the slice solves. Keyed by the actuator's
 * device identity, the id of the node its connection leaves. {@code SPEED}: a machine's share of its rated speed;
 * {@code DISPLACEMENT}: a reciprocating frame's displacement at its train's speed, m³/s (reading A32), and the shaft power its driver can give it there, W ({@code second}, 0 for none stated); {@code GOVERNOR}: a
 * governor valve's mass target, kg/s (owner decision D27); {@code FANS} (W5): the most of full speed an air cooler's or
 * an induced-draft tower's fans may turn, 0 when its electric store ran empty, 1 otherwise (reading A61: the player's
 * fan setting and control stay as they were); {@code FAILED} (W10b, owner decision D34): 0 for a machine whose health reached
 * 0, closed as a stopped mover is (a machine at no speed, a set-flow pump switched off; a steam turbine's admission shut,
 * code base review N4), its settings kept; 1 for an in-line
 * pump repaired since, switched back on (an island keeps the controls its last slice solved with, and a machine's speed
 * plan restores a casing by itself). {@code BURNERS} (batch 2026-11-09-furnace-fuel-power): a radiant coil's limit
 * ({@link FiredCoil#limit}), keyed by the coil's device; {@code FUEL}: a fired heater's fuel valve's mass target, kg/s, keyed
 * by its fuel receiver, or the firebox void in a legacy graph. {@code FLARE} (batch 2026-11-09-flare-stack): a flare's tip, open (any positive value) or blocked (0), keyed by the
 * flare, the node its run enters. {@code EXHAUST} (batch 2026-11-10-prime-movers): a gas turbine's steam coil's gas, its
 * capacity rate W/K ({@code value}) and its inlet K ({@code second}), keyed by the coil's device; a prime mover's fuel valve
 * takes {@code FUEL}, keyed by its fuel void, the node its run enters.
 */
public record ShaftPlan(Kind kind, double value, double second, FlowControl.ControlValve valve, ExhaustCoil exhaust) {
    public ShaftPlan(Kind kind, double value, double second, FlowControl.ControlValve valve) {
        this(kind, value, second, valve, null);
    }

    public static ShaftPlan recovery(ExhaustCoil exhaust) {
        return new ShaftPlan(Kind.EXHAUST, exhaust.flue(), exhaust.gasInlet(), null, exhaust);
    }

    /**
     * {@code TRIM} (batch 2026-11-16-fouling-corrosion, WP2, owner decision D5): a control valve whose trim failed stands
     * open, as an unconfigured valve does ({@link FlowControl.ControlValve#unconfigured}), its registered settings kept; a
     * trim repaired since takes its registered control {@code valve} back. Keyed by the valve's device. {@code REACTION}
     * (batch 2026-11-16-solute-reaction-system, WPK-3): a connection's reaction heat, J per kg of what passes it, either
     * sign ({@link PassiveNetwork.Pipe#withReactionHeat}), keyed by the connection's id; a slice without one sets 0.
     */
    public enum Kind { SPEED, DISPLACEMENT, GOVERNOR, FANS, FAILED, BURNERS, FUEL, FLARE, EXHAUST, TRIM, REACTION }

    /** A connection's reaction heat for one slice, J/kg (WPK-3), keyed by the connection's id. */
    public static ShaftPlan reaction(double joulePerKg) {
        return new ShaftPlan(Kind.REACTION, joulePerKg);
    }

    /** A plan of one value. */
    public ShaftPlan(Kind kind, double value) {
        this(kind, value, 0);
    }

    /** A plan of two values and no valve. */
    public ShaftPlan(Kind kind, double value, double second) {
        this(kind, value, second, null);
    }

    /** A valve trim's plan: open as unconfigured for {@code restore} null (failed), else that control (repaired). */
    public static ShaftPlan trim(FlowControl.ControlValve restore) {
        return new ShaftPlan(Kind.TRIM, restore == null ? 0 : 1, 0, restore);
    }

    public ShaftPlan {
        java.util.Objects.requireNonNull(kind);
        if ((valve != null) != (kind == Kind.TRIM && value > 0) || kind == Kind.TRIM && value > 1) throw new IllegalArgumentException("Invalid trim plan");
        if (!(second >= 0) || !Double.isFinite(second) || !(value >= 0 || kind == Kind.REACTION) || !Double.isFinite(value) || (kind == Kind.FANS || kind == Kind.FAILED || kind == Kind.BURNERS) && value > 1) throw new IllegalArgumentException("Invalid shaft plan " + value);
    }

    /** A furnace valve leaves its receiver for a synthetic firebox. Legacy burner, engine and flare valves use their sink. */
    public static long sinkActuator(PassiveNetwork graph, PassiveNetwork.Pipe pipe, FlowControl.ControlValve valve) {
        var sink = graph.reservoirs().get(pipe.second());
        if (valve.source() == FlowControl.ValveSource.BURNER && sink.kind() == PassiveNetwork.NodeKind.VOID && sink.id() < 0) {
            var first = graph.reservoirs().get(pipe.first());
            if (first.kind() == PassiveNetwork.NodeKind.RESERVOIR) return first.id();
        }
        return sink.id();
    }

    /**
     * {@code graph} with each planned connection at its plan: a machine at its speed, a frame at its displacement (within
     * {@link FlowControl.Mover#MAXIMUM_VOLUME_FLOW}), a governor valve at its mass target. A governor target inside
     * {@link PassiveStepSolver#VALVE_DEADBAND} of the valve's own keeps the valve's (a steady island stays certified,
     * reading A26). An air cooler's passage and a tower's basin take a {@code FANS} plan as their fan limit (W5). Pure: no
     * solve, no state.
     */
    public static PassiveNetwork apply(PassiveNetwork graph, Map<Long, ShaftPlan> plans) {
        if (plans.isEmpty() && !reacting(graph)) return graph;
        List<PassiveNetwork.Pipe> pipes = null;
        List<PassiveNetwork.Reservoir> nodes = null;
        for (int n = 0; n < graph.reservoirs().size(); n++) {
            var node = graph.reservoirs().get(n);
            var plan = plans.get(node.id());
            var tower = node.inventory().tower();
            if (plan == null || plan.kind != Kind.FANS || tower == null || tower.fanLimit() == plan.value) continue;
            if (nodes == null) nodes = new ArrayList<>(graph.reservoirs());
            nodes.set(n, new PassiveNetwork.Reservoir(node.id(), node.elevation(), node.state(), node.kind(), node.inventory().withTower(tower.withFanLimit(plan.value))));
        }
        for (int e = 0; e < graph.pipes().size(); e++) {
            var pipe = graph.pipes().get(e);
            // WPK-3: a connection's reaction heat, keyed by its id; a slice without a plan sets 0.
            var reaction = plans.get(pipe.id());
            double q = reaction != null && reaction.kind == Kind.REACTION ? reaction.value : 0;
            if (q != pipe.reactionHeat()) {
                if (pipes == null) pipes = new ArrayList<>(graph.pipes());
                pipe = pipe.withReactionHeat(q);
                pipes.set(e, pipe);
            }
            // A furnace valve belongs to its fuel receiver, a flare's tip limit to the flare.
            if (pipe.control() instanceof FlowControl.ControlValve fuel && fuel.source().sink()) {
                var plan = plans.get(sinkActuator(graph, pipe, fuel));
                if (plan == null || plan.kind != (fuel.source() == FlowControl.ValveSource.FLARE ? Kind.FLARE : Kind.FUEL)) continue;
                var next = Math.abs(plan.value - fuel.massTarget()) <= PassiveStepSolver.VALVE_DEADBAND * Math.max(plan.value, fuel.massTarget()) + 1e-9 && (plan.value > 0) == (fuel.massTarget() > 0)
                        ? fuel : fuel.withMassTarget(plan.value);
                if (next == fuel) continue;
                if (pipes == null) pipes = new ArrayList<>(graph.pipes());
                pipes.set(e, pipe.withControl(next));
                continue;
            }
            // A safety valve's run straight into a flare (batch 2026-11-11-valve-followups, item 4): one line, the valve's law and
            // the tip's bore, no tip valve of its own (owner D6). The tip blocks while solids arrive (owner X5): the line
            // closes both ways, as the tip valve's zero target closes its run, and opens again with the plan. The closure is the
            // line's fitting mask, which an interval start keeps (a solids closure it lifts, D33); the compile leaves that
            // mask free on this line, whose ends are the guarded vessel and the flare, neither a check valve.
            if (pipe.control() instanceof FlowControl.PressureValve) {
                var plan = plans.get(graph.reservoirs().get(pipe.second()).id());
                if (plan == null || plan.kind != Kind.FLARE) continue;
                int blocked = plan.value > 0 ? 0 : 3;
                if (blocked == pipe.forbiddenDirections()) continue;
                if (pipes == null) pipes = new ArrayList<>(graph.pipes());
                pipes.set(e, pipe.withForbiddenDirections(blocked));
                continue;
            }
            var plan = plans.get(graph.reservoirs().get(pipe.first()).id());
            if (plan == null) continue;
            if (plan.kind == Kind.BURNERS) {
                // A limit inside the deadband of the coil's own keeps the coil's (a steady island stays certified); 0 is exact.
                if (pipe.heat() instanceof FiredCoil coil && coil.limit() != plan.value && !(coil.limit() > 0 && plan.value > 0
                        && Math.abs(coil.limit() - plan.value) <= PassiveStepSolver.VALVE_DEADBAND * Math.max(coil.limit(), plan.value))) {
                    if (pipes == null) pipes = new ArrayList<>(graph.pipes());
                    pipes.set(e, pipe.withHeat(coil.withLimit(plan.value)));
                }
                continue;
            }
            if (plan.kind == Kind.EXHAUST) {
                if (pipe.heat() instanceof ExhaustCoil coil) {
                    var next = plan.exhaust != null ? plan.exhaust : coil.withGas(plan.second, plan.value);
                    if (!coil.equals(next)) {
                        if (pipes == null) pipes = new ArrayList<>(graph.pipes());
                        pipes.set(e, pipe.withHeat(next));
                    }
                }
                continue;
            }
            if (plan.kind == Kind.FANS) {
                if (pipe.heat() instanceof AirCooled cooled && cooled.fanLimit() != plan.value) {
                    if (pipes == null) pipes = new ArrayList<>(graph.pipes());
                    pipes.set(e, pipe.withHeat(cooled.withFanLimit(plan.value)));
                }
                continue;
            }
            FlowControl next = switch (pipe.control()) {
                case FlowControl.Machine machine when plan.kind == Kind.FAILED -> plan.value == 0 ? machine.withSpeed(0) : machine;
                case FlowControl.Compressor c when plan.kind == Kind.FAILED -> c.withEnabled(plan.value>0);
                case FlowControl.Pump pump when plan.kind == Kind.FAILED -> pump.enabled() == (plan.value > 0) ? pump : new FlowControl.Pump(pump.requestedVolumeFlow(), pump.maximumAddedPressure(), plan.value > 0);
                // A failed steam turbine (code base review N4): its admission shut, as a stop or a trip shuts it; its train's
                // governor plan opens it again once it is repaired.
                case FlowControl.Turbine turbine when plan.kind == Kind.FAILED -> plan.value == 0 && turbine.massTarget() != 0 ? turbine.withMassTarget(0) : turbine;
                case FlowControl.ControlValve valve when plan.kind == Kind.TRIM -> {
                    var stands = plan.valve == null ? FlowControl.ControlValve.unconfigured() : plan.valve;
                    yield stands.equals(valve) ? valve : stands;
                }
                case FlowControl.Machine machine when plan.kind == Kind.SPEED -> machine.withSpeed(plan.value);
                case FlowControl.Compressor compressor when plan.kind == Kind.DISPLACEMENT -> {
                    double flow = Math.min(FlowControl.Mover.MAXIMUM_VOLUME_FLOW, plan.value);
                    // The power moves with what else the train turns: inside the governor's deadband it stands, so a steady island stays certified.
                    double power = Math.abs(plan.second - compressor.power()) <= PassiveStepSolver.VALVE_DEADBAND * plan.second && compressor.power() > 0 ? compressor.power() : plan.second;
                    yield flow == compressor.requestedVolumeFlow() && power == compressor.power() ? compressor : compressor.withDisplacement(flow, power);
                }
                case FlowControl.ControlValve valve when plan.kind == Kind.GOVERNOR && valve.source() == FlowControl.ValveSource.SHAFT_SPEED ->
                        Math.abs(plan.value - valve.massTarget()) <= PassiveStepSolver.VALVE_DEADBAND * Math.max(plan.value, valve.massTarget()) + 1e-9
                                ? valve : valve.withMassTarget(plan.value);
                case FlowControl.Turbine turbine when plan.kind == Kind.GOVERNOR ->
                        (plan.value == turbine.massTarget() || plan.value > 0 && turbine.massTarget() > 0
                                && Math.abs(plan.value - turbine.massTarget()) <= PassiveStepSolver.VALVE_DEADBAND * Math.max(plan.value, turbine.massTarget()) + 1e-9)
                                ? turbine : turbine.withMassTarget(plan.value);
                default -> pipe.control();
            };
            if (next == pipe.control()) continue;
            if (pipes == null) pipes = new ArrayList<>(graph.pipes());
            pipes.set(e, pipe.withControl(next));
        }
        if (pipes == null && nodes == null) return graph;
        return new PassiveNetwork(nodes == null ? graph.reservoirs() : nodes, pipes == null ? graph.pipes() : pipes, graph.scheduledTransfers());
    }

    /** Whether a connection of {@code graph} holds a reaction heat (WPK-3), which a slice without its plan clears. */
    private static boolean reacting(PassiveNetwork graph) {
        for (var pipe : graph.pipes()) if (pipe.reactionHeat() != 0) return true;
        return false;
    }

    /** Whether {@code solved} is {@code dispatched} with only a shaft plan changed: a machine's speed, a frame's displacement, a
     * governor valve's mass target or a failed pump's switch (W10b). */
    public static boolean planned(FlowControl dispatched, FlowControl solved) {
        return switch (dispatched) {
            case FlowControl.Machine a when solved instanceof FlowControl.Machine b -> a.sameButSpeed(b);
            case FlowControl.Pump a when solved instanceof FlowControl.Pump b -> a.requestedVolumeFlow() == b.requestedVolumeFlow() && a.maximumAddedPressure() == b.maximumAddedPressure();
            case FlowControl.Compressor a when solved instanceof FlowControl.Compressor b -> a.maximumPressureRatio() == b.maximumPressureRatio() && a.setFlow()==b.setFlow() && a.setPressure()==b.setPressure();
            case FlowControl.ControlValve a when solved instanceof FlowControl.ControlValve b -> a.source().planned() && b.source() == a.source()
                    && a.targetPressure() == b.targetPressure() && a.volumeTarget() == b.volumeTarget() && java.util.Objects.equals(a.sensor(), b.sensor()) && a.revision() == b.revision();
            case FlowControl.Turbine a when solved instanceof FlowControl.Turbine b -> a.design().equals(b.design());
            default -> false;
        };
    }
}
