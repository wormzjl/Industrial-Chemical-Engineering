package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.HeatLaw;
import com.wormzjl.icheme.science.fluid.network.HeatSide;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The junctions of a rebuilt island filled on the laws its islands ran on (batch 2026-12-23-test-world-hydroprocessing,
 * fault 16). A compile knows the facts alone: a cut unit's port stands shut on an ambient state, a shaft-driven machine at
 * rest and a controller's valve at its page's own set, until the first dispatch sets them. Filled on that graph, a loop saw no
 * reactor, boiler or compressor giving anything at any edit: a side line switched on again filled its tee with its own fluid,
 * 625 kg of water where 0.05 kg stood. So the fill reads each outlet port's fluid, and the law of each device the edit leaves
 * alone, as they last ran; of a device it does change, only the flow the engine sets. An inlet port stands where its unit last put
 * it, a reactor's at its outlet set and its bed's drop, unless the edit changes that unit. A compiled exchanger side has its wall at
 * the air's temperature: filled on that, every line behind an exchanger stood cold after any edit, a tonne of feed at 39 °C for
 * 313. So a side is read on its last wall, a coil or a cooler on what it was last given. The compiled graph keeps its own
 * boundaries and laws; its junctions come back filled, and each side with its last wall, against which its first slice gives what
 * the slice before gave (fault 44). A device the edit touches, or one that never ran, starts as the facts state it, as before.
 */
final class RanPlans {
    private RanPlans() {
    }

    /** An original island: its graph after its last interval and the model it is held on. */
    record Ran(PassiveNetwork graph, FluidThermodynamics model) {
    }

    /** {@code built} on {@code own} with its unsized junctions filled ({@link PassiveNetwork#mintJunctions}) on what {@code originals} last ran, the devices {@code edited} aside. */
    static PassiveNetwork mint(PassiveNetwork built, FluidThermodynamics own, List<Ran> originals, Set<Long> edited) {
        var seen = asRan(built, own, originals, edited);
        var minted = PassiveNetwork.mintJunctions(seen, own);
        if (seen == built) return minted;
        var nodes = new ArrayList<PassiveNetwork.Reservoir>(built.reservoirs().size());
        for (int i = 0; i < built.reservoirs().size(); i++) nodes.add((built.reservoirs().get(i).junction() ? minted : built).reservoirs().get(i));
        var pipes = new ArrayList<PassiveNetwork.Pipe>(built.pipes().size());
        for (int e = 0; e < built.pipes().size(); e++) {
            var pipe = built.pipes().get(e);
            pipes.add(pipe.heat() instanceof HeatSide side && seen.pipes().get(e).heat() instanceof HeatSide ran && ran != side ? pipe.withHeat(side.withInputs(ran.wall(), side.bypass(), side.giveBack(), side.active(), side.limit())) : pipe);
        }
        return new PassiveNetwork(nodes, pipes, built.scheduledTransfers());
    }

    /** {@code built} as {@code originals} last ran it; {@code built} itself where nothing of it ran on another law. */
    static PassiveNetwork asRan(PassiveNetwork built, FluidThermodynamics own, List<Ran> originals, Set<Long> edited) {
        var ports = new HashMap<Long, PassiveNetwork.Reservoir>();
        for (var original : originals) {
            for (var node : original.graph.reservoirs())
                if (UnitPorts.owner(node.id()) != 0 && (node.kind() == PassiveNetwork.NodeKind.GENERATOR || node.kind() == PassiveNetwork.NodeKind.VOID && !edited.contains(UnitPorts.owner(node.id())))
                        && listed(node, original.model, own)) ports.put(node.id(), IslandSets.node(node, original.model, own));
        }
        boolean changed = false;
        var nodes = new ArrayList<PassiveNetwork.Reservoir>(built.reservoirs().size());
        for (var node : built.reservoirs()) {
            var ran = ports.get(node.id());
            changed |= ran != null;
            nodes.add(ran == null ? node : new PassiveNetwork.Reservoir(node.id(), node.elevation(), ran.state(), node.kind(), ran.inventory(), ran.water()));
        }
        var seen = lawsAsRan(built, originals, edited);
        return changed ? new PassiveNetwork(nodes, seen.pipes(), built.scheduledTransfers()) : seen;
    }

    /** {@code built} with each device's law, and each passage's heat law, as {@code originals} last ran it; {@code built} itself where none ran on another. */
    static PassiveNetwork lawsAsRan(PassiveNetwork built, List<Ran> originals, Set<Long> edited) {
        var laws = new HashMap<Long, FlowControl>();
        var heats = new HashMap<Long, HeatLaw>();
        for (var original : originals) {
            for (var pipe : original.graph.pipes()) if (!(pipe.control() instanceof FlowControl.Passive)) laws.putIfAbsent(place(original.graph, pipe), pipe.control());
            for (var pipe : original.graph.pipes()) if (pipe.heat() != null) heats.put(pipe.id(), pipe.heat());
        }
        boolean changed = false;
        var pipes = new ArrayList<PassiveNetwork.Pipe>(built.pipes().size());
        for (var pipe : built.pipes()) {
            long place = place(built, pipe);
            var law = law(pipe.control(), laws.get(place), edited.contains(place));
            var heat = heat(pipe.heat(), heats.get(pipe.id()));
            changed |= law != pipe.control() || heat != pipe.heat();
            var ran = law == pipe.control() ? pipe : pipe.withControl(law);
            pipes.add(heat == pipe.heat() ? ran : ran.withHeat(heat));
        }
        return changed ? new PassiveNetwork(built.reservoirs(), pipes, built.scheduledTransfers()) : built;
    }

    /** Whether {@code own} lists every compound {@code node} holds: a split's part may have dropped one. */
    private static boolean listed(PassiveNetwork.Reservoir node, FluidThermodynamics model, FluidThermodynamics own) {
        var held = new HashSet<String>();
        IslandSets.held(node, model, held);
        // Water stands apart from the list: an island is wet or dry.
        return (!held.remove(CubicPhaseEvaluator.WATER) || own.wet()) && new HashSet<>(own.compounds()).containsAll(held);
    }

    /** The law {@code built} fills on, {@code ran} the one its device last ran on or null, {@code edited} whether this edit changes the device. */
    private static FlowControl law(FlowControl built, @Nullable FlowControl ran, boolean edited) {
        if (ran == null) return built;
        // A port's valve is set and measured by its unit, whatever a player set on it.
        if (built instanceof FlowControl.Valve && ran instanceof FlowControl.ControlValve port && PortPlan.COLUMN_SENSOR.equals(port.sensor())) return port;
        return switch (built) {
            // A control box gives a valve its own source: the facts name none.
            case FlowControl.ControlValve valve when ran instanceof FlowControl.ControlValve before ->
                    !edited ? before : valve.source() == before.source() && valve.source().planned() ? valve.withMassTarget(before.massTarget()) : valve;
            case FlowControl.Turbine turbine when ran instanceof FlowControl.Turbine before -> turbine.withMassTarget(before.massTarget());
            // Its shaft sets a frame's or a casing's flow where the facts give it none of its own.
            case FlowControl.Compressor frame when ran instanceof FlowControl.Compressor before -> !edited ? before : frame.requestedVolumeFlow() == 0 ? frame.withDisplacement(before.requestedVolumeFlow(), before.power()) : frame;
            case FlowControl.Machine machine when ran instanceof FlowControl.Machine before -> !edited ? before : machine.speed() == 0 ? machine.withSpeed(before.speed()) : machine;
            case FlowControl.Pump ignored when ran instanceof FlowControl.Pump before && !edited -> before;
            default -> built;
        };
    }

    /**
     * The heat law {@code built} fills on, {@code ran} the one its passage last ran on or null: a side on its last wall, without the heat in transit
     * it gave back, and on its last bypass where its facts are the same; any other law as it ran where its facts are the same.
     */
    private static @Nullable HeatLaw heat(@Nullable HeatLaw built, @Nullable HeatLaw ran) {
        if (built == null || ran == null) return built;
        boolean same = built.shape().equals(ran.shape());
        if (built instanceof HeatSide side)
            return ran instanceof HeatSide before && before.partner() == side.partner() && before.cells() == side.cells() ? side.withInputs(before.wall(), same ? before.bypass() : side.bypass(), 0, before.active()) : side;
        return same ? ran : built;
    }

    /** Where {@code pipe}'s device stands, the same in every compile: the unit's port at an end of it, a sink's actuator, else its first node, the device's own. */
    private static long place(PassiveNetwork graph, PassiveNetwork.Pipe pipe) {
        long first = graph.reservoirs().get(pipe.first()).id(), second = graph.reservoirs().get(pipe.second()).id();
        if (UnitPorts.owner(first) != 0) return first;
        if (UnitPorts.owner(second) != 0) return second;
        return pipe.control() instanceof FlowControl.ControlValve valve && valve.source().sink() ? second : first;
    }
}
