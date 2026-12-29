package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.TagTransport;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.solute.TagModel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * What the lines hold through a compile (batch 2026-12-25-amine-absorption). An event compiles every network it touches anew: a player's edit, and also a
 * new compound a unit gives, which only lengthens the network's list. A fitting that joins the same runs as before, each device on them on the law it last ran, is the same fitting, and keeps what it holds to the bit: moles, energy, tags and solids. Before, a whole network was filled from a guess wherever a control box worked one
 * of its valves: a hydrocracker's effluent line took 7.7 t of its wash water at its reactor's first new compound. A fitting the edit makes, or whose runs it changes, is filled as it
 * was ({@link RanPlans#mint}), and that fill is a {@code MINT} record at the fitting ({@link #booked}): what it holds after the compile less what it held before.
 */
final class LineCarry {
    private LineCarry() {
    }

    /** One end of a run at a fitting: the run's id, and whether the fitting is its second node. */
    private record End(long pipe, boolean second) {
    }

    /** A fitting of original island {@code island}, on the model it is held on, with its ends. */
    record Held(long island, PassiveNetwork.Reservoir node, FluidThermodynamics model, Map<End, PassiveNetwork.Pipe> ends) {
    }

    /** The {@code MINT} records of a compile's fills, on the new island's list, and those of the tags they brought; they go out with the island's first interval. */
    record Fill(List<ConservativeTransport.BoundaryTransfer> records, List<TagTransport.Boundary> tags) {
        /** This one and {@code other}, which a compile before the first interval left. */
        Fill plus(Fill other) {
            var all = new ArrayList<>(records);
            all.addAll(other.records);
            var allTags = new ArrayList<>(tags);
            allTags.addAll(other.tags);
            return new Fill(all, allTags);
        }

        /** These records moved from {@code from} to {@code to}. */
        Fill on(FluidThermodynamics from, FluidThermodynamics to) {
            var moved = new ArrayList<ConservativeTransport.BoundaryTransfer>(records.size());
            for (var record : records) moved.add(IslandSets.boundary(record, from, to));
            return new Fill(moved, IslandSets.tagBoundaries(tags, from, to));
        }
    }

    /**
     * {@code built} with the names its nodes had in the one of {@code originals} it is over again; {@code built} itself where it is none of them. A compile counts the nodes it adds of its own (an
     * in-line device's far side, an open safety valve's outlet) from minus one up through all it compiles, so a network compiled with others takes other names than one compiled alone.
     * By those names it was another line ({@link PassiveNetwork#sameLines(PassiveNetwork, PassiveNetwork, Set)}): the running point was dropped, and the network started cold.
     */
    static PassiveNetwork named(PassiveNetwork built, Collection<PassiveNetwork> originals) {
        for (var original : originals) {
            if (!over(original, built)) continue;
            var nodes = new ArrayList<PassiveNetwork.Reservoir>(built.reservoirs().size());
            boolean moved = false;
            for (int i = 0; i < built.reservoirs().size(); i++) {
                var node = built.reservoirs().get(i);
                long name = original.reservoirs().get(i).id();
                moved |= name != node.id();
                nodes.add(name == node.id() ? node : new PassiveNetwork.Reservoir(name, node.elevation(), node.state(), node.kind(), node.inventory(), node.water()));
            }
            return moved ? new PassiveNetwork(nodes, built.pipes(), built.scheduledTransfers()) : built;
        }
        return built;
    }

    /** Whether {@code built} is {@code original} over again: the same runs between the same nodes, the compile's own nodes aside by their names. */
    private static boolean over(PassiveNetwork original, PassiveNetwork built) {
        if (original.reservoirs().size() != built.reservoirs().size() || original.pipes().size() != built.pipes().size()) return false;
        for (int i = 0; i < built.reservoirs().size(); i++) {
            var a = original.reservoirs().get(i);
            var b = built.reservoirs().get(i);
            if (a.id() != b.id() && !(own(a.id()) && own(b.id())) || a.kind() != b.kind() || a.elevation() != b.elevation()) return false;
        }
        for (int e = 0; e < built.pipes().size(); e++) {
            var a = original.pipes().get(e);
            var b = built.pipes().get(e);
            if (a.id() != b.id() || a.first() != b.first() || a.second() != b.second()) return false;
        }
        return true;
    }

    /** Whether {@code id} is a node a compile adds of its own: no device's, and no unit's port. */
    private static boolean own(long id) {
        return id < 0 && UnitPorts.owner(id) == 0;
    }

    /** Every fitting of island {@code island}'s {@code graph}, held on {@code model}, that joins a run. */
    static List<Held> fittings(long island, PassiveNetwork graph, FluidThermodynamics model) {
        var ends = ends(graph);
        var held = new ArrayList<Held>();
        for (int i = 0; i < ends.size(); i++) if (ends.get(i) != null) held.add(new Held(island, graph.reservoirs().get(i), model, ends.get(i)));
        return held;
    }

    /** By node index of {@code built}, its devices on the laws they last ran ({@link RanPlans#lawsAsRan}), the fitting of {@code before} it is; {@code restated} as {@link PassiveNetwork#sameLines(PassiveNetwork, PassiveNetwork, Set)} takes it. */
    static Map<Integer, Held> kept(PassiveNetwork built, Collection<Held> before, Set<Long> restated) {
        var byEnds = new HashMap<Object, Held>();
        for (var held : before) byEnds.put(held.ends().keySet(), held);
        var kept = new HashMap<Integer, Held>();
        var ends = ends(built);
        for (int i = 0; i < ends.size(); i++) {
            if (ends.get(i) == null) continue;
            var held = byEnds.get(ends.get(i).keySet());
            if (held != null && held.node().elevation() == built.reservoirs().get(i).elevation() && same(held.ends(), ends.get(i), restated)) kept.put(i, held);
        }
        return kept;
    }

    /** {@code built}, on {@code own}, with the fittings {@code kept} as they were. */
    static PassiveNetwork onto(PassiveNetwork built, FluidThermodynamics own, Map<Integer, Held> kept) {
        if (kept.isEmpty()) return built;
        var nodes = new ArrayList<>(built.reservoirs());
        kept.forEach((i, held) -> {
            var was = IslandSets.node(held.node(), held.model(), own);
            nodes.set(i, new PassiveNetwork.Reservoir(nodes.get(i).id(), was.elevation(), was.state(), was.kind(), was.inventory(), was.water()));
        });
        return new PassiveNetwork(nodes, built.pipes(), built.scheduledTransfers());
    }

    /**
     * What the compile's fills book: at each fitting of {@code filled} not in {@code kept} what it holds, at each fitting of {@code gone}, whose runs the edit
     * changed or took away, less what it held, and at each vessel of {@code charged} the charge it was placed with; one record a node. {@code null} where nothing was filled. The tags are booked where a node states any, a fitting that
     * states none at the model's default contents, as the tag pass books a take.
     */
    static @Nullable Fill booked(PassiveNetwork filled, FluidThermodynamics own, Map<Integer, Held> kept, Collection<Held> gone, java.util.Set<Long> charged) {
        var was = new HashMap<Long, PassiveNetwork.Reservoir>();
        for (var held : gone) was.put(held.node().id(), IslandSets.node(held.node(), held.model(), own));
        var defaults = Stream.concat(filled.reservoirs().stream(), was.values().stream()).anyMatch(node -> node.inventory().tags() != null) ? own.tagModel() : null;
        var records = new ArrayList<ConservativeTransport.BoundaryTransfer>();
        var tags = new ArrayList<TagTransport.Boundary>();
        for (int i = 0; i < filled.reservoirs().size(); i++) {
            var node = filled.reservoirs().get(i);
            if (node.junction() && !kept.containsKey(i) || charged.contains(node.id())) book(node.id(), node, was.remove(node.id()), own.componentCount(), defaults, records, tags);
        }
        was.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> book(e.getKey(), null, e.getValue(), own.componentCount(), defaults, records, tags));
        return records.isEmpty() ? null : new Fill(records, tags);
    }

    private static void book(long id, @Nullable PassiveNetwork.Reservoir after, @Nullable PassiveNetwork.Reservoir before, int compounds, @Nullable TagModel defaults,
                             List<ConservativeTransport.BoundaryTransfer> records, List<TagTransport.Boundary> tags) {
        var net = new double[compounds];
        double energy = 0;
        for (var side : new PassiveNetwork.Reservoir[]{after, before}) {
            if (side == null) continue;
            int sign = side == after ? 1 : -1;
            double[] held = side.inventory().moles();
            for (int c = 0; c < net.length; c++) net[c] += sign * held[c];
            energy += sign * side.inventory().internalEnergy();
            var kg = side.inventory().tags() != null || defaults == null ? side.inventory().tags() : defaults.defaults(held);
            if (kg != null && !kg.zero()) tags.add(new TagTransport.Boundary(id, ConservativeTransport.BoundaryTransfer.Kind.MINT, kg, sign));
        }
        records.add(new ConservativeTransport.BoundaryTransfer(id, net, energy, SolidInventory.EMPTY, 0, ConservativeTransport.BoundaryTransfer.Kind.MINT));
    }

    /** By node index, a fitting's ends; null at any other node and at a fitting no run joins. */
    private static List<Map<End, PassiveNetwork.Pipe>> ends(PassiveNetwork graph) {
        var ends = new ArrayList<Map<End, PassiveNetwork.Pipe>>();
        for (int i = 0; i < graph.reservoirs().size(); i++) ends.add(null);
        for (var pipe : graph.pipes())
            for (boolean second : new boolean[]{false, true}) {
                int at = second ? pipe.second() : pipe.first();
                if (!graph.reservoirs().get(at).junction()) continue;
                if (ends.get(at) == null) ends.set(at, new HashMap<>());
                ends.get(at).put(new End(pipe.id(), second), pipe);
            }
        return ends;
    }

    /** Whether each run is the line it was. */
    private static boolean same(Map<End, PassiveNetwork.Pipe> before, Map<End, PassiveNetwork.Pipe> after, Set<Long> restated) {
        for (var end : after.entrySet()) if (!PassiveNetwork.sameLine(before.get(end.getKey()), end.getValue(), restated.contains(end.getKey().pipe()))) return false;
        return true;
    }
}
