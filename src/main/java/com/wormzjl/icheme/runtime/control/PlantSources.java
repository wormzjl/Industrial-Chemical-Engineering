package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.assembly.AssemblyService;
import com.wormzjl.icheme.runtime.assembly.AssemblyStore;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.IslandCoordinator;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.science.assembly.AssemblyReport;
import com.wormzjl.icheme.science.assembly.Blueprint;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.LongFunction;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * What a console's plant sheet is made of (batch 2026-12-01-control-system, brief 13 sections 5.1 and 7a), read from cached data:
 * the hosts its bus reaches ({@code ControlHosts.visibleHosts}) as tiles, and the islands those hosts lie in as {@link
 * PlantSheet.Island}s (each island's last presented graph, its pipes' last average mass flows, the tanks' nozzle contacts). A
 * constructed structure is one tile keyed by its origin; a device with no structure its own. A COMPLETE column (its stored
 * assembly entry, read as {@code ControlHosts.refreshColumnMembers} reads it) is one tile for its whole assembly: its units,
 * fittings and footprint pipes are inside it, and a run leaving it meets the block's port by the slot it leaves at. No solve,
 * no block read.
 */
final class PlantSources {
    private PlantSources() {}

    /** The heat side's pipe's id beside its device's ({@code ControlPlans.apply}). */
    static final long HEAT_SIDE_PIPE = Long.MIN_VALUE / 2;

    /** A device of a column's assembly: its slot, its structure's shape and origin (the tower's, or its unit's own). */
    private record Member(Blueprint.Slot slot, EquipmentShape shape, PhysicalFluidTopology.Position origin) {}

    /** A tile in the making: its kind, params, devices, a structure's shape and origin, a column's members and footprint. */
    private static final class Placed {
        final String key, id, name;
        final PlantKinds.Kind kind;
        final Params params;
        final List<Long> devices = new ArrayList<>();
        final @Nullable EquipmentShape shape;
        final PhysicalFluidTopology.@Nullable Position origin;
        final int x, z;
        String state;
        /** A COMPLETE column's: its devices' slots, its fittings' slots by position, its footprint, its report. */
        final Map<Long, Member> members = new HashMap<>();
        final Map<Long, Blueprint.Slot> fittings = new HashMap<>();
        Set<Long> footprint = Set.of();
        @Nullable AssemblyReport report;

        Placed(String key, String id, String name, PlantKinds.Kind kind, Params params, @Nullable EquipmentShape shape,
               PhysicalFluidTopology.@Nullable Position origin, int x, int z, String state) {
            this.key = key;
            this.id = id;
            this.name = name;
            this.kind = kind;
            this.params = params;
            this.shape = shape;
            this.origin = origin;
            this.x = x;
            this.z = z;
            this.state = state;
        }

        boolean column() {
            return report != null;
        }
    }

    /** The stored assembly entries of the columns {@code visible} holds, in host order: the sheet's rebuild compares them by reference. */
    static List<Object> entries(FluidWorldAuthority world, ControlHosts hosts, Set<Long> visible) {
        var out = new ArrayList<Object>();
        for (long host : new TreeSet<>(visible)) {
            var origin = hosts.columnMaster(host);
            if (origin == null) continue;
            out.add(entry(world, origin));
        }
        return out;
    }

    private static AssemblyStore.@Nullable Entry entry(FluidWorldAuthority world, PhysicalFluidTopology.Position origin) {
        var level = world.serverLevel(origin.dimension());
        return level == null ? null : AssemblyService.entry(level, new BlockPos(origin.x(), origin.y(), origin.z()));
    }

    static String key(PhysicalFluidTopology.Position o) {
        return o.x() + "," + o.y() + "," + o.z();
    }

    static long position(PhysicalFluidTopology.Position p) {
        return BlockPos.asLong(p.x(), p.y(), p.z());
    }

    static PlantSheet sheet(FluidWorldAuthority world, ControlHosts hosts, Set<Long> visible, LongFunction<String> label,
                            Map<String, ControlFacts.Place> places) {
        var tiles = new LinkedHashMap<String, Placed>();
        var tileOf = new HashMap<Long, String>();
        var memberOrigins = new HashSet<Long>();
        var ordered = new TreeSet<>(visible);
        // Columns first: a COMPLETE column takes its members, which are then no tiles of their own.
        for (long host : ordered) {
            var binding = hosts.hostBinding(host);
            if (binding == null || binding.shape() == null || binding.origin() == null || binding.shape().kind() != EquipmentShape.Kind.COLUMN) continue;
            var o = binding.origin();
            if (tiles.containsKey(key(o))) continue;
            var trays = binding.shape().trays();
            boolean designed = trays != null && trays.components() != null;
            var entry = designed ? entry(world, o) : null;
            boolean complete = entry != null && entry.status() == AssemblyStore.Status.COMPLETE && entry.report() != null;
            var devices = devices(binding.nodes(), host);
            var structure = world.structure(o);
            var placed = new Placed(key(o), PlantSources.stem(label.apply(devices.isEmpty() ? host : devices.getFirst())), structure == null ? "" : structure.name(),
                    complete ? PlantKinds.COLUMN : PlantKinds.Kind.PLACEHOLDER, complete ? ColumnDoor.drawn(trays) : Params.none(), binding.shape(), o,
                    o.x(), o.z(), complete ? state(world, devices) : designed ? "not_assembled" : "no_design");
            placed.devices.addAll(devices);
            for (long id : devices) placed.members.put(id, new Member(com.wormzjl.icheme.science.assembly.ColumnBlueprint.COLUMN, binding.shape(), o));
            if (complete) {
                var report = entry.report();
                placed.report = report;
                placed.footprint = report.footprint();
                var units = hosts.memberBindings(host);
                for (var slot : report.slots()) {
                    if (slot.member() == AssemblyReport.NONE) continue;
                    if (slot.units().isEmpty()) {
                        placed.fittings.put(slot.member(), slot.slot());
                        continue;
                    }
                    for (long origin : slot.units()) {
                        memberOrigins.add(origin);
                        var member = units.get(origin);
                        if (member == null) continue;
                        for (long id : devices(member.nodes(), member.host())) {
                            placed.devices.add(id);
                            placed.members.put(id, new Member(slot.slot(), member.shape(), member.origin()));
                        }
                    }
                }
            }
            tiles.put(placed.key, placed);
            for (long id : placed.devices) tileOf.put(id, placed.key);
        }
        for (long host : ordered) {
            if (tileOf.containsKey(host)) continue;
            var binding = hosts.hostBinding(host);
            if (binding != null && binding.shape() != null && binding.origin() != null) {
                var o = binding.origin();
                if (tiles.containsKey(key(o)) || memberOrigins.contains(position(o)) || binding.shape().kind() == EquipmentShape.Kind.COLUMN) continue;
                var kind = PlantKinds.structure(binding.shape());
                if (kind == null) continue;
                var devices = devices(binding.nodes(), host);
                if (devices.stream().anyMatch(tileOf::containsKey)) continue;
                var structure = world.structure(o);
                var placed = new Placed(key(o), stem(label.apply(devices.isEmpty() ? host : devices.getFirst())), structure == null ? "" : structure.name(), kind,
                        kind.placeholder() ? Params.none() : PlantKinds.params(binding.shape()), binding.shape(), o, o.x(), o.z(), state(world, devices));
                placed.devices.addAll(devices);
                tiles.put(placed.key, placed);
                for (long id : devices) tileOf.put(id, placed.key);
                continue;
            }
            var record = world.registrations().get(host);
            if (record == null) continue;
            var device = record.device();
            var kind = PlantKinds.device(device.kind(), device.control());
            if (kind == null || kind.pill()) continue;
            // A fitting of a COMPLETE column's assembly is inside the column's tile.
            if (columnAt(tiles, position(device.position())) != null) continue;
            var params = device.kind() == TopologyCompiler.Kind.DIVERTER_VALVE ? PlantKinds.diverter() : Params.none();
            var placed = new Placed(Long.toString(host), stem(label.apply(host)), "", kind, params, null, null, device.position().x(), device.position().z(),
                    state(world, List.of(host)));
            placed.devices.add(host);
            tiles.put(placed.key, placed);
            tileOf.put(host, placed.key);
        }
        // The islands the tiles lie in, each once.
        var islands = new ArrayList<PlantSheet.Island>();
        var seen = new HashSet<Long>();
        for (long device : new TreeSet<>(tileOf.keySet())) {
            var snapshot = world.presentedIsland(device);
            if (snapshot == null || !seen.add(snapshot.id())) continue;
            islands.add(island(world, snapshot, tiles, tileOf, label));
        }
        var specs = new ArrayList<PlantSheet.Spec>();
        for (var t : tiles.values())
            specs.add(new PlantSheet.Spec(t.key, t.id, t.name, t.kind, t.params, t.devices, t.state, t.x, t.z, parts(world, t, label)));
        return PlantSheet.build(specs, islands, places);
    }

    /** {@code nodes} and {@code host}, the positive ones, sorted. */
    private static List<Long> devices(List<Long> nodes, long host) {
        var out = new ArrayList<Long>(nodes);
        if (!out.contains(host)) out.add(host);
        out.removeIf(id -> id <= 0);
        out.sort(null);
        return out;
    }

    /** The COMPLETE column whose fittings or footprint hold position {@code at}, or null. */
    private static @Nullable Placed columnAt(Map<String, Placed> tiles, long at) {
        for (var t : tiles.values()) if (t.column() && (t.fittings.containsKey(at) || t.footprint.contains(at))) return t;
        return null;
    }

    /** A column's parts (7a): every slot of its report that holds something, its devices, labels and state. */
    private static List<PlantSheet.Part> parts(FluidWorldAuthority world, Placed t, LongFunction<String> label) {
        if (!t.column()) return List.of();
        var bySlot = new LinkedHashMap<Blueprint.Slot, List<Long>>();
        for (var slot : t.report.slots()) if (slot.member() != AssemblyReport.NONE) bySlot.put(slot.slot(), new ArrayList<>());
        for (var e : t.members.entrySet()) {
            var list = bySlot.get(e.getValue().slot());
            if (list != null) list.add(e.getKey());
        }
        var out = new ArrayList<PlantSheet.Part>();
        for (var e : bySlot.entrySet()) {
            var devices = e.getValue();
            devices.sort(null);
            var labels = new ArrayList<String>();
            for (long d : devices) {
                String l = stem(label.apply(d));
                if (!labels.contains(l)) labels.add(l);
            }
            out.add(new PlantSheet.Part(e.getKey().part(), e.getKey().index(), devices, labels, state(world, devices)));
        }
        return out;
    }

    private static PlantSheet.Island island(FluidWorldAuthority world, IslandCoordinator.Snapshot snapshot, Map<String, Placed> tiles,
                                            Map<Long, String> tileOf, LongFunction<String> label) {
        var graph = snapshot.graph();
        var reservoirs = graph.reservoirs();
        var nodes = new ArrayList<PlantSheet.Node>();
        for (var r : reservoirs) {
            long id = r.id();
            String key = tileOf.get(id);
            if (key != null) {
                nodes.add(new PlantSheet.Node(id, key, null, ""));
                continue;
            }
            var record = id > 0 ? world.registrations().get(id) : null;
            if (record == null) {
                nodes.add(PlantSheet.Node.fold(id));
                continue;
            }
            var device = record.device();
            var column = columnAt(tiles, position(device.position()));
            if (column != null) {
                // A fitting or a footprint pipe of a COMPLETE column: inside its tile (a valve's ends are set by its pipe below).
                nodes.add(new PlantSheet.Node(id, column.key, null, ""));
                continue;
            }
            var kind = device.kind();
            if (kind == TopologyCompiler.Kind.GENERATOR) nodes.add(PlantSheet.Node.open(id, PlantSheet.SOURCE + stem(label.apply(id))));
            else if (kind == TopologyCompiler.Kind.VOID) nodes.add(PlantSheet.Node.open(id, PlantSheet.SINK + stem(label.apply(id))));
            else if (kind == TopologyCompiler.Kind.PIPE) nodes.add(PlantSheet.Node.fold(id));
            // A device the bus does not reach: the run ends open there, no symbol, no value.
            else nodes.add(PlantSheet.Node.open(id, ""));
        }
        var last = snapshot.lastResult().map(result -> result.averageMassFlows()).orElse(null);
        var runs = new ArrayList<PlantSheet.Run>();
        var pipes = graph.pipes();
        for (int i = 0; i < pipes.size(); i++) {
            var pipe = pipes.get(i);
            long id = pipe.id();
            // A heat side's own pipe is inside its tile: its ends are the tile's ports (a column's member's by the block's table).
            String side = id < 0 ? tileOf.get(id - HEAT_SIDE_PIPE) : null;
            if (side != null) {
                var placed = tiles.get(side);
                long device = id - HEAT_SIDE_PIPE;
                var heat = world.registrations().get(device).device().heat();
                var shape = placed.column() ? placed.members.get(device).shape() : placed.shape;
                String in = null, out = null;
                if (heat != null && shape != null)
                    for (var d : HeatSides.of(shape))
                        if (d.side() == heat.side()) {
                            in = port(placed, device, d.inlet(), 1);
                            out = port(placed, device, d.outlet(), 1);
                        }
                portNode(nodes, pipe.first(), side, in);
                portNode(nodes, pipe.second(), side, out);
                continue;
            }
            // An in-line device's pipe is inside its tile: its ends are the tile's ports; a column's valve's both ends its block port.
            String inline = tileOf.get(id);
            if (inline != null && tiles.get(inline).shape == null) {
                String type = tiles.get(inline).kind.type();
                portNode(nodes, pipe.first(), inline, PlantKinds.end(type, true, 1));
                portNode(nodes, pipe.second(), inline, PlantKinds.end(type, false, 1));
                continue;
            }
            var fittingRecord = id > 0 ? world.registrations().get(id) : null;
            if (fittingRecord != null) {
                long at = position(fittingRecord.device().position());
                var column = columnAt(tiles, at);
                if (column != null) {
                    var slot = column.fittings.get(at);
                    String block = slot == null ? null : PlantKinds.column(slot, null, column.params, condenser(column));
                    portNode(nodes, pipe.first(), column.key, block);
                    portNode(nodes, pipe.second(), column.key, block);
                    continue;
                }
            }
            double flow = last != null && i < last.length ? last[i] : Double.NaN;
            runs.add(new PlantSheet.Run(id, pipe.first(), pipe.second(), tankPort(world, reservoirs.get(pipe.first()).id(), id, tiles, tileOf),
                    tankPort(world, reservoirs.get(pipe.second()).id(), id, tiles, tileOf), flow));
        }
        return new PlantSheet.Island(nodes, runs);
    }

    private static com.wormzjl.icheme.science.equipment.ColumnComponents.Condenser condenser(Placed column) {
        return column.shape.trays().components().condenser();
    }

    /** The port a nozzle of {@code role} (the {@code ordinal}-th of its role) of device {@code device}'s structure meets on tile {@code placed}. */
    private static @Nullable String port(Placed placed, long device, EquipmentShape.Role role, int ordinal) {
        if (placed.column()) {
            var member = placed.members.get(device);
            return member == null ? null : PlantKinds.column(member.slot(), role, placed.params, condenser(placed));
        }
        if (placed.kind.placeholder()) return PlantKinds.placeholder(role);
        return PlantKinds.port(placed.kind.type(), role, ordinal);
    }

    /** Makes node {@code index} tile {@code key}'s node meeting {@code port} (null: the tile at no model port; a run there ends open). */
    private static void portNode(List<PlantSheet.Node> nodes, int index, String key, @Nullable String port) {
        nodes.set(index, new PlantSheet.Node(nodes.get(index).id(), key, port, ""));
    }

    /**
     * The model port pipe {@code pipe} meets at tank {@code tank}: the structure's nozzle at the contact (its role and its ordinal
     * among its role's nozzles) through the table, or a vessel block's phase port; null where the tank is no tile's.
     */
    private static @Nullable String tankPort(FluidWorldAuthority world, long tank, long pipe, Map<String, Placed> tiles, Map<Long, String> tileOf) {
        String key = tileOf.get(tank);
        if (key == null) return null;
        var contact = world.tankContacts(tank).get(pipe);
        if (contact == null) return null;
        var placed = tiles.get(key);
        var shape = placed.column() ? placed.members.get(tank).shape() : placed.shape;
        if (shape == null) {
            var record = world.registrations().get(tank);
            if (record == null) return null;
            for (var p : record.device().ports())
                if (same(p.cell(), contact.cell()) && p.face() == contact.direction()) return PlantKinds.vessel(p.port());
            return null;
        }
        var nozzles = shape.nozzles();
        var o = origin(placed, tank);
        if (o == null) return null;
        for (var p : ShapeRasterizer.ports(shape)) {
            var c = contact.cell();
            if (c.x() != o.x() + p.cell().x() || c.y() != o.y() + p.cell().y() || c.z() != o.z() + p.cell().z()) continue;
            if (!contact.direction().name().equals(face(p.dx(), p.dy(), p.dz()))) continue;
            var role = nozzles.get(p.nozzle()).role();
            int ordinal = 0;
            for (int i = 0; i <= p.nozzle(); i++) if (nozzles.get(i).role() == role) ordinal++;
            return port(placed, tank, role, ordinal);
        }
        return null;
    }

    /** The origin of tank {@code tank}'s structure on tile {@code placed}: the tile's, or a column member's own. */
    private static PhysicalFluidTopology.@Nullable Position origin(Placed placed, long tank) {
        if (!placed.column()) return placed.origin;
        var member = placed.members.get(tank);
        return member == null ? null : member.origin();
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
    static String state(FluidWorldAuthority world, List<Long> devices) {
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
