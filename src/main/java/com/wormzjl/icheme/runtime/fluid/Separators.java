package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.DesalterField;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.network.ScheduledTransfer;
import com.wormzjl.icheme.science.fluid.network.Separation;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The vessels' separation as a slice input (batch 2026-11-17-three-phase-separator, plan section 4): at dispatch each
 * closed vessel gets what its outlets carry beside their own phase over the slice ({@link Separation#plan}), from its
 * committed state and what its connections moved over the island's last accepted slice. A read of the graph and the last
 * result, no solve. It keeps nothing: the last result is the island's own, so a restored island plans as it did.
 *
 * <p>A desalter (a reservoir whose registration has grids, {@code FluidDeviceSpec#gridArea}; batch
 * 2026-11-16-solute-reaction-system, WP6 P2) settles as its field allows: {@link Separation#FIELD} where its store is
 * powered and its committed state holds no gas, else {@link Separation#NO_FIELD}. Its field's power
 * ({@link DesalterField#power} at the committed temperature, no more than its store holds for the slice) enters its liquid
 * as heat, an energy-only injection keyed by the vessel's identity negated ({@link #fieldKey}); the commit books what the injection gave from its
 * store ({@link ElectricStores#bookedField}), so the store's loss is the liquid's gain.
 */
final class Separators implements IslandCoordinator.Ports {
    /** The share of a store's content a slice may ask for, so the heat the solve integrates never exceeds what the store holds. */
    static final double STORE_SHARE = 1 - 1e-12;

    private final IslandCoordinator coordinator;
    private final ElectricStores electric;
    private final WorldTopologyLedger topology;
    /** The desalters whose field asked more than their store held at the last dispatch: a hint for their booking only. */
    private final Set<Long> short_ = new HashSet<>();

    Separators(IslandCoordinator coordinator, ElectricStores electric, WorldTopologyLedger topology) {
        this.coordinator = Objects.requireNonNull(coordinator);
        this.electric = electric;
        this.topology = topology;
    }

    @Override public boolean ready(long island, PassiveNetwork graph, long start) {
        return true;
    }

    @Override public Map<Long, PortPlan> plans(long island, PassiveNetwork graph, IslandClock.Slice slice) {
        return Map.of();
    }

    /** A desalter's grid plan area, m², or 0 for any other node. */
    private double gridArea(long id) {
        if (topology == null) return 0;
        var r = topology.active().get(id);
        return r == null ? 0 : r.spec().gridArea();
    }

    @Override public void booked(long island, PassiveNetwork graph, long start, long end, PassiveIntervalSolver.Result result) {
        if (electric == null || result == null) return;
        Map<Long, Double> heat = null;
        for (var b : result.boundaries())
            if (b.kind() == ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE && b.nodeId() < 0 && field(b) && gridArea(-b.nodeId()) > 0) {
                if (heat == null) heat = new HashMap<>();
                heat.merge(-b.nodeId(), b.totalEnergyJoule(), Double::sum);
            }
        // Every desalter of the island books its slice: what its field heated with, 0 without a field.
        for (var node : result.graph().reservoirs()) {
            if (!(gridArea(node.id()) > 0)) continue;
            double joules = heat == null ? 0 : heat.getOrDefault(node.id(), 0.0);
            electric.bookedField(node.id(), joules, joules > 0 && short_.contains(node.id()), start, end);
        }
    }

    /**
     * The field's drops at desalter {@code r}: {@link DesalterField#field} at its committed oil's carrier viscosity;
     * {@link Separation#FIELD} where it holds no oil (nothing settles through).
     */
    private static Separation.Drops fieldDrops(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model, PassiveNetwork.Reservoir r) {
        var state = r.state();
        if (!com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.holdsPhase(state, com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.OIL)) return Separation.FIELD;
        var inventory = r.inventory();
        return DesalterField.field(model.phaseCarrierViscosity(state, com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.OIL,
                new com.wormzjl.icheme.science.fluid.transport.MixtureViscosity.Workspace(), model.particles(inventory.tags(), inventory.moles())));
    }

    /** The field's injection key of desalter {@code id}: its identity negated, so it meets no node's or connection's. */
    static long fieldKey(long id) {
        return -id;
    }

    /** Whether a boundary transfer moved energy alone: the field's heat. */
    private static boolean field(ConservativeTransport.BoundaryTransfer b) {
        for (double n : b.moles()) if (n != 0) return false;
        return b.solids().empty();
    }

    @Override public PassiveNetwork dispatch(long island, PassiveNetwork graph, IslandClock.Slice slice) {
        var model = coordinator.model(island);
        var last = coordinator.lastResult(island).orElse(null);
        Map<Long, Separation.Drops> drops = null;
        java.util.List<ScheduledTransfer> heat = null;
        for (int node = 0; node < graph.reservoirs().size(); node++) {
            var r = graph.reservoirs().get(node);
            double area = r.kind() == PassiveNetwork.NodeKind.RESERVOIR ? gridArea(r.id()) : 0;
            if (!(area > 0)) continue;
            short_.remove(r.id());
            boolean powered = electric == null || electric.powered(r.id());
            double power = 0;
            if (powered && DesalterField.holds(r.state())) {
                double law = DesalterField.power(area, r.state().temperature());
                double content = electric == null ? Double.POSITIVE_INFINITY : electric.fieldJoules(r.id()), seconds = slice.seconds(coordinator.time());
                power = law;
                if (content < law * seconds) {
                    power = content / seconds * STORE_SHARE;
                    short_.add(r.id());
                }
            }
            if (drops == null) drops = new HashMap<>();
            drops.put(r.id(), power > 0 ? fieldDrops(model, r) : Separation.NO_FIELD);
            if (power > 0) {
                if (heat == null) heat = new ArrayList<>(graph.scheduledTransfers());
                heat.add(new ScheduledTransfer.Injection(fieldKey(r.id()), node, new double[r.inventory().moles().length], power));
            }
        }
        var heated = heat == null ? graph : new PassiveNetwork(graph.reservoirs(), graph.pipes(), heat);
        var own = drops;
        return Separation.plan(model, heated, last, own == null ? null : reservoir -> own.get(reservoir.id()));
    }
}
