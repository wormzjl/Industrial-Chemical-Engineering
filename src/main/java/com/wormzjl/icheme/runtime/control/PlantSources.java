package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.flowsheet.Params;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.LongFunction;
import org.jetbrains.annotations.Nullable;

/**
 * What a console's plant sheet is made of (batch 2026-12-01-control-system, brief 13 section 5.1), read from cached data: the
 * hosts its bus reaches ({@code ControlHosts.visibleHosts}) as tiles, and the islands those hosts lie in as {@link
 * PlantSheet.Island}s (each island's last presented graph, its pipes' last average mass flows, the tanks' nozzle contacts).
 * A constructed structure is one tile keyed by its origin; a device with no structure its own. No solve, no block read.
 */
final class PlantSources {
    private PlantSources() {}

    /** The heat side's pipe's id beside its device's ({@code ControlPlans.apply}). */
    static final long HEAT_SIDE_PIPE = Long.MIN_VALUE / 2;

    /** A tile's parts: its spec, the structure's shape and origin where it has one, its devices. */
    private record Placed(PlantSheet.Spec spec, @Nullable EquipmentShape shape, PhysicalFluidTopology.@Nullable Position origin, List<Long> devices) {
    }

    static PlantSheet sheet(FluidWorldAuthority world, ControlHosts hosts, Set<Long> visible, LongFunction<String> label) {
        var tiles = new LinkedHashMap<String, Placed>();
        var tileOf = new HashMap<Long, String>();
        for (long host : new TreeSet<>(visible)) {
            var binding = hosts.hostBinding(host);
            if (binding != null && binding.shape() != null && binding.origin() != null) {
                var o = binding.origin();
                String key = "s:" + o.dimension() + ":" + o.x() + ":" + o.y() + ":" + o.z();
                if (tiles.containsKey(key)) continue;
                var kind = PlantKinds.structure(binding.shape());
                if (kind == null) continue;
                var devices = new ArrayList<Long>(binding.nodes());
                if (!devices.contains(host)) devices.add(host);
                devices.removeIf(id -> id <= 0);
                devices.sort(null);
                var structure = world.structure(o);
                String name = structure == null ? "" : structure.name();
                var params = kind.placeholder() ? Params.none() : PlantKinds.params(binding.shape());
                var spec = new PlantSheet.Spec(key, stem(label.apply(devices.isEmpty() ? host : devices.getFirst())), name, kind, params, devices,
                        state(world, devices), o.x(), o.z());
                tiles.put(key, new Placed(spec, binding.shape(), o, devices));
                for (long id : devices) tileOf.put(id, key);
                continue;
            }
            var record = world.registrations().get(host);
            if (record == null) continue;
            var device = record.device();
            var kind = PlantKinds.device(device.kind(), device.control());
            if (kind == null || kind.pill()) continue;
            String key = "d:" + host;
            var params = device.kind() == TopologyCompiler.Kind.DIVERTER_VALVE ? PlantKinds.diverter() : Params.none();
            var spec = new PlantSheet.Spec(key, stem(label.apply(host)), "", kind, params, List.of(host), state(world, List.of(host)),
                    device.position().x(), device.position().z());
            tiles.put(key, new Placed(spec, null, null, List.of(host)));
            tileOf.put(host, key);
        }
        // The islands the tiles lie in, each once.
        var islands = new ArrayList<PlantSheet.Island>();
        var seen = new java.util.HashSet<Long>();
        for (long device : new TreeSet<>(tileOf.keySet())) {
            var snapshot = world.presentedIsland(device);
            if (snapshot == null || !seen.add(snapshot.id())) continue;
            islands.add(island(world, snapshot, tiles, tileOf, label));
        }
        var specs = new ArrayList<PlantSheet.Spec>();
        for (var t : tiles.values()) specs.add(t.spec());
        return PlantSheet.build(specs, islands);
    }

    private static PlantSheet.Island island(FluidWorldAuthority world, com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Snapshot snapshot,
                                            Map<String, Placed> tiles, Map<Long, String> tileOf, LongFunction<String> label) {
        var graph = snapshot.graph();
        var reservoirs = graph.reservoirs();
        var nodes = new ArrayList<PlantSheet.Node>();
        for (var r : reservoirs) {
            long id = r.id();
            String key = tileOf.get(id);
            if (key != null) {
                var spec = tiles.get(key).spec();
                nodes.add(new PlantSheet.Node(id, key, null, "", spec.x(), spec.z()));
                continue;
            }
            var record = id > 0 ? world.registrations().get(id) : null;
            if (record == null) {
                nodes.add(PlantSheet.Node.fold(id, 0, 0));
                continue;
            }
            var kind = record.device().kind();
            if (kind == TopologyCompiler.Kind.GENERATOR) nodes.add(PlantSheet.Node.open(id, PlantSheet.SOURCE + stem(label.apply(id))));
            else if (kind == TopologyCompiler.Kind.VOID) nodes.add(PlantSheet.Node.open(id, PlantSheet.SINK + stem(label.apply(id))));
            else if (kind == TopologyCompiler.Kind.PIPE) nodes.add(PlantSheet.Node.fold(id, record.device().position().x(), record.device().position().z()));
            // A device the bus does not reach: the run ends open there, no symbol, no value.
            else nodes.add(PlantSheet.Node.open(id, ""));
        }
        var last = snapshot.lastResult().map(result -> result.averageMassFlows()).orElse(null);
        var runs = new ArrayList<PlantSheet.Run>();
        var pipes = graph.pipes();
        for (int i = 0; i < pipes.size(); i++) {
            var pipe = pipes.get(i);
            long id = pipe.id();
            // A heat side's own pipe and an in-line device's pipe are inside their tile: their ends are the tile's ports.
            String side = tileOf.get(id - HEAT_SIDE_PIPE);
            if (side != null && id < 0) {
                var placed = tiles.get(side);
                var heat = world.registrations().get(id - HEAT_SIDE_PIPE).device().heat();
                String in = null, out = null;
                if (heat != null && placed.shape() != null)
                    for (var d : HeatSides.of(placed.shape()))
                        if (d.side() == heat.side()) {
                            in = PlantKinds.port(placed.spec().kind().type(), d.inlet(), 1);
                            out = PlantKinds.port(placed.spec().kind().type(), d.outlet(), 1);
                        }
                portNode(nodes, pipe.first(), side, in);
                portNode(nodes, pipe.second(), side, out);
                continue;
            }
            String inline = tileOf.get(id);
            if (inline != null && tiles.get(inline).shape() == null) {
                String type = tiles.get(inline).spec().kind().type();
                portNode(nodes, pipe.first(), inline, PlantKinds.end(type, true, 1));
                portNode(nodes, pipe.second(), inline, PlantKinds.end(type, false, 1));
                continue;
            }
            double flow = last != null && i < last.length ? last[i] : Double.NaN;
            runs.add(new PlantSheet.Run(id, pipe.first(), pipe.second(), port(world, reservoirs.get(pipe.first()).id(), id, tiles, tileOf),
                    port(world, reservoirs.get(pipe.second()).id(), id, tiles, tileOf), flow));
        }
        return new PlantSheet.Island(nodes, runs);
    }

    /** Makes node {@code index} tile {@code key}'s port node at {@code port} (a nozzle with no model port ends its runs open). */
    private static void portNode(List<PlantSheet.Node> nodes, int index, String key, @Nullable String port) {
        var n = nodes.get(index);
        nodes.set(index, port == null ? PlantSheet.Node.open(n.id(), "") : new PlantSheet.Node(n.id(), key, port, "", n.x(), n.z()));
    }

    /**
     * The model port pipe {@code pipe} meets at tank {@code tank}: the structure's nozzle at the contact (its role and its ordinal
     * among its role's nozzles) through the table, or a vessel block's phase port; null where the tank is no tile's.
     */
    private static @Nullable String port(FluidWorldAuthority world, long tank, long pipe, Map<String, Placed> tiles, Map<Long, String> tileOf) {
        String key = tileOf.get(tank);
        if (key == null) return null;
        var contact = world.tankContacts(tank).get(pipe);
        if (contact == null) return null;
        var placed = tiles.get(key);
        String type = placed.spec().kind().type();
        if (placed.shape() == null) {
            var record = world.registrations().get(tank);
            if (record == null) return null;
            for (var p : record.device().ports())
                if (same(p.cell(), contact.cell()) && p.face() == contact.direction()) return PlantKinds.vessel(p.port());
            return null;
        }
        var shape = placed.shape();
        var nozzles = shape.nozzles();
        var o = placed.origin();
        for (var p : ShapeRasterizer.ports(shape)) {
            var c = contact.cell();
            if (c.x() != o.x() + p.cell().x() || c.y() != o.y() + p.cell().y() || c.z() != o.z() + p.cell().z()) continue;
            if (!contact.direction().name().equals(face(p.dx(), p.dy(), p.dz()))) continue;
            var role = nozzles.get(p.nozzle()).role();
            int ordinal = 0;
            for (int i = 0; i <= p.nozzle(); i++) if (nozzles.get(i).role() == role) ordinal++;
            return PlantKinds.port(type, role, ordinal);
        }
        return null;
    }

    private static boolean same(PhysicalFluidTopology.Position a, PhysicalFluidTopology.Position b) {
        return a.x() == b.x() && a.y() == b.y() && a.z() == b.z() && a.dimension().equals(b.dimension());
    }

    private static String face(int dx, int dy, int dz) {
        if (dx > 0) return "EAST";
        if (dx < 0) return "WEST";
        if (dy > 0) return "UP";
        if (dy < 0) return "DOWN";
        if (dz > 0) return "SOUTH";
        return "NORTH";
    }

    /** A label's stem: without a heat side's " / SIDE". */
    static String stem(String label) {
        int at = label.indexOf(" / ");
        return at < 0 ? label : label.substring(0, at);
    }

    /** A tile's state word from published data: a mover's running or stopped; "" where it has none. */
    private static String state(FluidWorldAuthority world, List<Long> devices) {
        for (long id : devices) {
            var record = world.registrations().get(id);
            if (record == null) continue;
            var control = record.device().control();
            if (control instanceof FlowControl.Pump p) return p.enabled() ? "running" : "stopped";
            if (control instanceof FlowControl.Compressor c) return c.enabled() ? "running" : "stopped";
            if (control instanceof FlowControl.Machine m) return m.enabled() ? "running" : "stopped";
        }
        return "";
    }
}
