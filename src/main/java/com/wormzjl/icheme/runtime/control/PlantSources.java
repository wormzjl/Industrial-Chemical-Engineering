package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.assembly.AssemblyService;
import com.wormzjl.icheme.runtime.assembly.AssemblyStore;
import com.wormzjl.icheme.runtime.fluid.BoilerCut;
import com.wormzjl.icheme.runtime.fluid.DesalterCut;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.IslandCoordinator;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.PurifierCut;
import com.wormzjl.icheme.runtime.fluid.ReactorCut;
import com.wormzjl.icheme.runtime.fluid.StorageCut;
import com.wormzjl.icheme.runtime.fluid.TowerCut;
import com.wormzjl.icheme.runtime.fluid.UnitPorts;
import com.wormzjl.icheme.science.assembly.AssemblyReport;
import com.wormzjl.icheme.science.assembly.Blueprint;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.LongPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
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
    record Member(Blueprint.Slot slot, @Nullable EquipmentShape shape, PhysicalFluidTopology.Position origin) {}

    /** A tile in the making: its kind, params, devices, a structure's shape and origin, a column's members and footprint. */
    static final class Placed {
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
        /** A COMPLETE column's: each of its devices' slot, a unit member's and a fitting's (7a). */
        final Map<Long, Blueprint.Slot> slotOf = new HashMap<>();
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
                            Map<String, ControlFacts.Place> places, Map<String, ControlFacts.StreamStyle> styles) {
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
            // The name and a mover's state are sent each publication (words), not cached; a placeholder's state comes from the
            // stored entry, which the cache compares.
            var placed = new Placed(key(o), PlantSources.stem(label.apply(devices.isEmpty() ? host : devices.getFirst())), "",
                    complete ? PlantKinds.COLUMN : PlantKinds.Kind.PLACEHOLDER, complete ? ColumnDoor.drawn(trays) : Params.none(), binding.shape(), o,
                    o.x(), o.z(), complete ? "" : designed ? "not_assembled" : "no_design");
            placed.devices.addAll(devices);
            for (long id : devices) {
                placed.members.put(id, new Member(com.wormzjl.icheme.science.assembly.ColumnBlueprint.COLUMN, binding.shape(), o));
                placed.slotOf.put(id, com.wormzjl.icheme.science.assembly.ColumnBlueprint.COLUMN);
            }
            if (complete) {
                var report = entry.report();
                placed.report = report;
                placed.footprint = report.footprint();
                var units = hosts.memberBindings(host);
                placed.fittings.putAll(fittings(report));
                for (var slot : report.slots()) {
                    if (slot.member() == AssemblyReport.NONE) continue;
                    if (placed.fittings.containsKey(slot.member())) {
                        var at = BlockPos.of(slot.member());
                        var fitting = world.at(new PhysicalFluidTopology.Position(o.dimension(), at.getX(), at.getY(), at.getZ()));
                        if (fitting.isPresent()) {
                            long id = fitting.get().device().id();
                            if (!placed.devices.contains(id)) placed.devices.add(id);
                            placed.slotOf.put(id, slot.slot());
                        }
                        continue;
                    }
                    for (long origin : slot.units()) {
                        memberOrigins.add(origin);
                        var member = units.get(origin);
                        if (member == null) continue;
                        for (long id : devices(member.nodes(), member.host())) {
                            if (!placed.devices.contains(id)) placed.devices.add(id);
                            placed.members.put(id, new Member(slot.slot(), member.shape(), member.origin()));
                            placed.slotOf.put(id, slot.slot());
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
                var placed = new Placed(key(o), stem(label.apply(devices.isEmpty() ? host : devices.getFirst())), "", kind,
                        kind.placeholder() ? Params.none() : PlantKinds.params(binding.shape()), binding.shape(), o, o.x(), o.z(), "");
                placed.devices.addAll(devices);
                tiles.put(placed.key, placed);
                for (long id : devices) tileOf.put(id, placed.key);
                continue;
            }
            var record = world.registrations().get(host);
            if (record == null) continue;
            var device = record.device();
            var kind = inlineTileKind(device);
            if (kind == null || kind.pill()) continue;
            // A fitting of a COMPLETE column's assembly is inside the column's tile.
            if (columnAt(tiles, position(device.position())) != null) continue;
            var params = device.kind() == TopologyCompiler.Kind.DIVERTER_VALVE ? PlantKinds.diverter() : Params.none();
            var placed = new Placed(Long.toString(host), stem(label.apply(host)), "", kind, params, null, null, device.position().x(), device.position().z(), "");
            placed.devices.add(host);
            tiles.put(placed.key, placed);
            tileOf.put(host, placed.key);
        }
        // The islands the tiles lie in, each once.
        var islands = new ArrayList<PlantSheet.Island>();
        var seen = new HashSet<Long>();
        var pipeNodes = new HashMap<Long, Long>();
        for (long device : islandNodes(world, tileOf.keySet())) {
            var snapshot = world.presentedIsland(device);
            if (snapshot == null || !seen.add(snapshot.id())) continue;
            var island = island(world, snapshot, tiles, tileOf, visible, label);
            islands.add(island);
            for (var run : island.runs()) pipeNodes.put(run.id(), device);
        }
        var specs = new ArrayList<PlantSheet.Spec>();
        for (var t : tiles.values())
            specs.add(new PlantSheet.Spec(t.key, t.id, t.name, t.kind, t.params, t.devices, t.state, t.x, t.z, parts(t, label)));
        return PlantSheet.build(specs, islands, places, styles).withPipeNodes(pipeNodes);
    }

    /**
     * {@code devices} and the nodes of the cut units' external lines among them, which lie in islands of their own: a
     * desalter's, a boiler's, a reactor's and a gas purifier's port nodes, one for each connected nozzle, and a fitted safety outlet's; a cooling tower's
     * makeup void and blowdown generator (its inner pair lie in its basin's island).
     */
    private static Set<Long> islandNodes(FluidWorldAuthority world, Set<Long> devices) {
        var ordered = new TreeSet<>(devices);
        var nodes = new LinkedHashSet<>(ordered);
        for (long device : ordered) {
            var record = world.registrations().get(device);
            if (DesalterCut.cut(record)) {
                for (var nozzle : DesalterCut.Nozzle.values())
                    nodes.add(DesalterCut.identity(device, nozzle, true));
                if (record.device().reliefPort() != null) nodes.add(DesalterCut.reliefPort(device));
            }
            // A boiler's lines likewise (steam generation batch, WP3): one island owner for each connected nozzle.
            if (BoilerCut.cut(record)) {
                for (var nozzle : BoilerCut.Nozzle.values())
                    nodes.add(BoilerCut.identity(device, nozzle, true));
                if (record.device().reliefPort() != null) nodes.add(UnitPorts.reliefPort(device));
            }
            if (ReactorCut.cut(record)) for (var nozzle : ReactorCut.Nozzle.values()) nodes.add(ReactorCut.identity(device, nozzle, true));
            if (PurifierCut.cut(record)) for (var nozzle : PurifierCut.Nozzle.values()) nodes.add(PurifierCut.identity(device, nozzle, true));
            // A storage tank's: each line on it is a network of its own.
            if (StorageCut.cut(record)) for (var nozzle : StorageCut.Nozzle.values()) nodes.add(StorageCut.identity(device, nozzle, true));
            if (TowerCut.tower(record)) {
                var unit = world.powerTopology().tower(device);
                if (unit != null) {
                    nodes.add(unit.makeupIn());
                    nodes.add(unit.blowdownOut());
                }
            }
        }
        return nodes;
    }

    /** A cut unit's port node read for the sheet: its unit, and the role of the nozzle its line meets (null: inside the unit, at no nozzle), the {@code ordinal}-th of its role, from 1. */
    record UnitPort(long unit, EquipmentShape.@Nullable Role role, int ordinal) {
        UnitPort(long unit, EquipmentShape.@Nullable Role role) {
            this(unit, role, 1);
        }
    }

    /** Node {@code id}, storage tank {@code unit}'s port, by its nozzle: a tank has several of a role. */
    static @Nullable UnitPort storagePort(long id, long unit) {
        for (var nozzle : StorageCut.Nozzle.values())
            if (StorageCut.identity(unit, nozzle, true) == id)
                return new UnitPort(unit, nozzle == StorageCut.Nozzle.OVERFLOW ? EquipmentShape.Role.OVERFLOW : nozzle.inlet() ? EquipmentShape.Role.FEED : EquipmentShape.Role.LIQUID_OUTLET, nozzle.index() + 1);
        return null;
    }

    /**
     * Node {@code id} read as a cut unit's port (batch 2026-12-12-dcs-boiler-lines): a boiler's ({@code boiler} says which units
     * are) or a desalter's port node by its nozzle, a fitted safety outlet's as RELIEF; a registered hidden port as {@code hidden}
     * reads it (a cooling tower's, {@link #towerRole}), else null. Null for any other node.
     */
    static @Nullable UnitPort unitPort(long id, LongPredicate boiler, LongFunction<UnitPort> hidden) {
        return unitPort(id, boiler, unit -> false, unit -> false, hidden);
    }

    /** {@link #unitPort(long, LongPredicate, LongFunction)}, with {@code reactor} and {@code purifier} saying which units are trickle-bed reactors and gas purifiers (their nozzle roles by name). */
    static @Nullable UnitPort unitPort(long id, LongPredicate boiler, LongPredicate reactor, LongPredicate purifier, LongFunction<UnitPort> hidden) {
        long relief = UnitPorts.reliefOwner(id);
        if (relief > 0) return new UnitPort(relief, EquipmentShape.Role.RELIEF);
        long unit = UnitPorts.device(id);
        if (unit > 0 && reactor.test(unit)) {
            var p = ReactorCut.port(id);
            return p == null ? null : new UnitPort(unit, EquipmentShape.Role.valueOf(p.nozzle().name()));
        }
        if (unit > 0 && purifier.test(unit)) {
            var p = PurifierCut.port(id);
            return p == null ? null : new UnitPort(unit, EquipmentShape.Role.valueOf(p.nozzle().name()));
        }
        if (unit > 0) return new UnitPort(unit, boiler.test(unit) ? role(BoilerCut.port(id).nozzle()) : role(DesalterCut.port(id).nozzle()));
        return id > 0 ? hidden.apply(id) : null;
    }

    /**
     * The nozzle role of a cooling tower's hidden port {@code id}, its ports {@code makeupIn} and {@code blowdownOut} on the
     * player's lines: the makeup's WATER, the blowdown's BLOWDOWN; null for its two inner ports, which meet the basin.
     */
    static EquipmentShape.@Nullable Role towerRole(long id, long makeupIn, long blowdownOut) {
        return id == makeupIn ? EquipmentShape.Role.WATER : id == blowdownOut ? EquipmentShape.Role.BLOWDOWN : null;
    }

    /** The role of the shape's nozzle a boiler's valved nozzle is ({@code BoilerCut.boundaries} pairs them by port class). */
    static EquipmentShape.Role role(BoilerCut.Nozzle nozzle) {
        return switch (nozzle) {
            case FEEDWATER -> EquipmentShape.Role.FEEDWATER;
            case STEAM -> EquipmentShape.Role.VAPOUR_OUTLET;
            case BLOWDOWN -> EquipmentShape.Role.DRAIN;
            case FUEL -> EquipmentShape.Role.FUEL;
            case RELIEF -> EquipmentShape.Role.RELIEF;
        };
    }

    /** The role of the shape's nozzle a desalter's valved nozzle is. */
    static EquipmentShape.Role role(DesalterCut.Nozzle nozzle) {
        return switch (nozzle) {
            case CRUDE -> EquipmentShape.Role.FEED;
            case WASH -> EquipmentShape.Role.WATER;
            case OIL -> EquipmentShape.Role.LIQUID_OUTLET;
            case BRINE -> EquipmentShape.Role.BOOT_DRAIN;
        };
    }

    /**
     * Unit port {@code port}'s node {@code id}: on its unit's tile at the model port its nozzle's role meets ({@code portOf}, of
     * the tile's key and the role), at no port for an inner port (a run there is inside the tile); an open end where no tile
     * holds the unit.
     */
    static PlantSheet.Node unitNode(long id, UnitPort port, Map<Long, String> tileOf, BiFunction<String, EquipmentShape.Role, String> portOf) {
        String tile = tileOf.get(port.unit());
        if (tile == null) return PlantSheet.Node.open(id, "");
        return new PlantSheet.Node(id, tile, port.role() == null ? null : portOf.apply(tile, port.role()), "");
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

    /**
     * A column's parts (7a): every slot of its report that holds something, with its devices (a unit's, a fitting's) and their
     * labels; its state word is sent each publication (words).
     */
    private static List<PlantSheet.Part> parts(Placed t, LongFunction<String> label) {
        if (!t.column()) return List.of();
        return parts(t.report, t.slotOf, label);
    }

    /**
     * A report's fittings by position: a slot's member is a unit's origin where the report lists it among its members, else a
     * fitting's position (its {@code units()} hold that position too, so they do not tell a fitting).
     */
    static Map<Long, Blueprint.Slot> fittings(AssemblyReport report) {
        var origins = new HashSet<>(report.members());
        var out = new LinkedHashMap<Long, Blueprint.Slot>();
        for (var slot : report.slots())
            if (slot.member() != AssemblyReport.NONE && !origins.contains(slot.member())) out.put(slot.member(), slot.slot());
        return out;
    }

    /** {@link #parts(Placed, LongFunction)} of {@code report} with each device's slot {@code slotOf}. */
    static List<PlantSheet.Part> parts(AssemblyReport report, Map<Long, Blueprint.Slot> slotOf, LongFunction<String> label) {
        var bySlot = new LinkedHashMap<Blueprint.Slot, List<Long>>();
        for (var slot : report.slots()) if (slot.member() != AssemblyReport.NONE) bySlot.put(slot.slot(), new ArrayList<>());
        for (var e : slotOf.entrySet()) {
            var list = bySlot.get(e.getValue());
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
            out.add(new PlantSheet.Part(e.getKey().part(), e.getKey().index(), devices, labels, ""));
        }
        return out;
    }

    private static PlantSheet.Island island(FluidWorldAuthority world, IslandCoordinator.Snapshot snapshot, Map<String, Placed> tiles,
                                            Map<Long, String> tileOf, Set<Long> visible, LongFunction<String> label) {
        var graph = snapshot.graph();
        var reservoirs = graph.reservoirs();
        var registrations = world.registrations();
        LongFunction<PhysicalFluidTopology.Device> registered = id -> {
            var record = registrations.get(id);
            return record == null ? null : record.device();
        };
        var nodes = new ArrayList<PlantSheet.Node>();
        for (var r : reservoirs) {
            long id = r.id();
            String key = tileOf.get(id);
            if (key != null) {
                nodes.add(new PlantSheet.Node(id, key, null, "", slot(tiles.get(key).slotOf.get(id))));
                continue;
            }
            // A cut unit's line ends at a port node of its own: on the unit's tile at its nozzle's port.
            long owner = UnitPorts.device(id);
            var unit = owner > 0 && StorageCut.cut(registrations.get(owner)) ? storagePort(id, owner) : unitPort(id, d -> BoilerCut.cut(registrations.get(d)), d -> ReactorCut.cut(registrations.get(d)),
                    d -> PurifierCut.cut(registrations.get(d)), d -> towerPort(world, d));
            if (unit != null) {
                nodes.add(unitNode(id, unit, tileOf, (tile, role) -> port(tiles.get(tile), unit.unit(), role, unit.ordinal())));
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
                nodes.add(new PlantSheet.Node(id, column.key, null, "", slot(column.fittings.get(position(device.position())))));
                continue;
            }
            nodes.add(node(id, device.kind(), device.hydraulicKind(), visible.contains(id), () -> stem(label.apply(id))));
        }
        var last = snapshot.lastResult().map(result -> result.averageMassFlows()).orElse(null);
        var runs = new ArrayList<PlantSheet.Run>();
        var pipes = graph.pipes();
        for (int i = 0; i < pipes.size(); i++) {
            var pipe = pipes.get(i);
            long id = pipe.id();
            long a = reservoirs.get(pipe.first()).id(), b = reservoirs.get(pipe.second()).id();
            if (id < 0 && combustionPassage(registered.apply(a), b)) continue;
            if (fittingPassage(nodes, pipe, tiles, tileOf, registered)) continue;
            // A heat side's own pipe is inside its tile: its ends are the tile's ports (a column's member's by the block's table).
            String side = id < 0 ? tileOf.get(id - HEAT_SIDE_PIPE) : null;
            if (side != null) {
                var placed = tiles.get(side);
                var device = registered.apply(id - HEAT_SIDE_PIPE);
                portNode(nodes, pipe.first(), side, heatPort(placed, device, PhysicalFluidTopology.ConnectionRole.INLET));
                portNode(nodes, pipe.second(), side, heatPort(placed, device, PhysicalFluidTopology.ConnectionRole.OUTLET));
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
                    portNode(nodes, pipe.first(), column.key, block, slot(slot));
                    portNode(nodes, pipe.second(), column.key, block, slot(slot));
                    continue;
                }
            }
            double flow = last != null && i < last.length ? last[i] : Double.NaN;
            var run = new PlantSheet.Run(id, pipe.first(), pipe.second(), tankPort(world, a, id, b, tiles, tileOf),
                    tankPort(world, b, id, a, tiles, tileOf), flow);
            addDiverterLegs(nodes, runs, run, world.pipeDiverters(snapshot.id(), id), tileOf);
        }
        return new PlantSheet.Island(nodes, runs);
    }

    static PlantKinds.@Nullable Kind inlineTileKind(PhysicalFluidTopology.Device device) {
        return PlantKinds.device(device.filter() ? TopologyCompiler.Kind.FILTER : device.kind(), device.control());
    }

    /** A buffered burner's firebox is internal. Its physical fuel supply pipe still ends at the unit's fuel port. */
    static boolean combustionPassage(PhysicalFluidTopology.@Nullable Device receiver, long outlet) {
        return receiver != null && receiver.bufferedBurner() && outlet == PhysicalFluidTopology.burnerSinkIdentity(receiver.id());
    }

    /** Replaces a filter's or ejector's internal pipe with its two terminals on the schematic. */
    static boolean fittingPassage(List<PlantSheet.Node> nodes, PassiveNetwork.Pipe pipe, Map<String, Placed> tiles,
                                  Map<Long, String> tileOf, LongFunction<PhysicalFluidTopology.Device> registered) {
        long id = pipe.id();
        if (id >= 0) return false;
        var filter = passageOwner(id, PhysicalFluidTopology.filterIdentity(0), registered);
        if (filter != null && filter.filter()) {
            var key = tileOf.get(filter.id());
            var column = columnAt(tiles, position(filter.position()));
            if (column != null) {
                var part = column.fittings.get(position(filter.position()));
                String block = part == null ? null : PlantKinds.column(part, null, column.params, condenser(column));
                portNode(nodes, pipe.first(), column.key, block, slot(part));
                portNode(nodes, pipe.second(), column.key, block, slot(part));
                return false; // Keep the passage in the column's inner runs for its instrument markers.
            }
            fittingEnd(nodes, pipe.first(), key, "a", null);
            fittingEnd(nodes, pipe.second(), key, "b", null);
            return true;
        }
        var ejector = passageOwner(id, PhysicalFluidTopology.ejectorIdentity(0), registered);
        var inlet = EquipmentShape.Role.SUCTION;
        if (ejector == null || ejector.kind() != TopologyCompiler.Kind.EJECTOR) {
            ejector = passageOwner(id, PhysicalFluidTopology.motiveIdentity(0), registered);
            inlet = EquipmentShape.Role.MOTIVE;
        }
        if (ejector == null || ejector.kind() != TopologyCompiler.Kind.EJECTOR) return false;
        var key = tileOf.get(ejector.id());
        var placed = key == null ? null : tiles.get(key);
        var slot = placed == null ? null : slot(placed.slotOf.get(ejector.id()));
        fittingEnd(nodes, pipe.first(), key, placed == null ? null : port(placed, ejector.id(), inlet, 1), slot);
        fittingEnd(nodes, pipe.second(), key, placed == null ? null : port(placed, ejector.id(), EquipmentShape.Role.DISCHARGE, 1), slot);
        return true;
    }

    private static PhysicalFluidTopology.@Nullable Device passageOwner(long pipe, long base,
                                                                         LongFunction<PhysicalFluidTopology.Device> registered) {
        long device = pipe - base;
        return device > 0 ? registered.apply(device) : null;
    }

    private static void fittingEnd(List<PlantSheet.Node> nodes, int index, @Nullable String key, @Nullable String port, @Nullable String slot) {
        if (key == null) nodes.set(index, PlantSheet.Node.open(nodes.get(index).id(), ""));
        else portNode(nodes, index, key, port, slot);
    }

    /** Defined sides share a model port for their nozzles. Other sides take their real inlet or outlet contact. */
    static @Nullable String heatPort(Placed placed, PhysicalFluidTopology.@Nullable Device device, PhysicalFluidTopology.ConnectionRole end) {
        if (device == null || device.heat() == null) return null;
        var member = placed.column() ? placed.members.get(device.id()) : null;
        var shape = placed.column() ? member == null ? null : member.shape() : placed.shape;
        if (shape != null) {
            for (var side : HeatSides.of(shape))
                if (side.side() == device.heat().side())
                    return port(placed, device.id(), end == PhysicalFluidTopology.ConnectionRole.INLET ? side.inlet() : side.outlet(), 1);
        }
        for (var nozzle : device.ports())
            if (nozzle.role() == end)
                return tilePort(placed, device.id(), new PhysicalFluidTopology.Contact(nozzle.cell(), nozzle.face()), device);
        return null;
    }

    /** A diverter is a bend in the compiled pipe. Split only the drawing at the visible valve's two active ports. */
    static void addDiverterLegs(List<PlantSheet.Node> nodes, List<PlantSheet.Run> runs, PlantSheet.Run run,
                               List<PhysicalFluidTopology.DiverterWaypoint> diverters, Map<Long, String> tileOf) {
        int first = run.first(), leg = 0;
        String firstPort = run.firstPort();
        for (var diverter : diverters) {
            String tile = tileOf.get(diverter.device());
            if (tile == null) continue;
            int at = nodes.size();
            nodes.add(new PlantSheet.Node(diverter.device(), tile, null, ""));
            String outlet = PlantKinds.end("splitter", false, diverter.outlet() + 1);
            String arrivedAt = diverter.firstFacesInlet() ? "in" : outlet;
            runs.add(new PlantSheet.Run(run.id(), first, at, firstPort, arrivedAt, run.flow(), leg++));
            first = at;
            firstPort = diverter.firstFacesInlet() ? outlet : "in";
        }
        runs.add(leg == 0 ? run : new PlantSheet.Run(run.id(), first, run.second(), firstPort, run.secondPort(), run.flow(), leg));
    }

    /** Registered device {@code id} as a cooling tower's hidden port (a void or a generator of a tower unit), else null. */
    private static @Nullable UnitPort towerPort(FluidWorldAuthority world, long id) {
        var record = world.registrations().get(id);
        if (record == null) return null;
        var kind = record.device().kind();
        if (kind != TopologyCompiler.Kind.VOID && kind != TopologyCompiler.Kind.GENERATOR) return null;
        var tower = world.powerTopology().towerOf(id);
        return tower == null ? null : new UnitPort(tower.id(), towerRole(id, tower.makeupIn(), tower.blowdownOut()));
    }

    /**
     * The node of device {@code id} no tile holds (owner, 2026-12-02: the console sees only what its cable reaches). A source or
     * sink the bus reaches ({@code reached}) is a pill with its name and direction; one it does not reach an open end, unnamed. A
     * plain pipe or fitting ({@code kind} and {@code hydraulic} both PIPE) folds into its line; a pipe carrying a control or a filter
     * (an in-line pump, compressor, valve, ejector: its hydraulic kind not PIPE) is a device, so the run ends open there and no
     * line is drawn through a valve the console cannot see; so does any other device the bus does not reach.
     */
    static PlantSheet.Node node(long id, TopologyCompiler.Kind kind, TopologyCompiler.Kind hydraulic, boolean reached, java.util.function.Supplier<String> name) {
        if (kind == TopologyCompiler.Kind.GENERATOR || kind == TopologyCompiler.Kind.VOID)
            return PlantSheet.Node.open(id, reached ? (kind == TopologyCompiler.Kind.GENERATOR ? PlantSheet.SOURCE : PlantSheet.SINK) + name.get() : "");
        if (kind == TopologyCompiler.Kind.PIPE && hydraulic == TopologyCompiler.Kind.PIPE) return PlantSheet.Node.fold(id);
        return PlantSheet.Node.open(id, "");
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
        if (placed.shape != null) return PlantKinds.port(placed.shape, role, ordinal);
        if (placed.kind.placeholder()) return PlantKinds.placeholder(role);
        return PlantKinds.port(placed.kind.type(), role, ordinal);
    }

    /** Makes node {@code index} tile {@code key}'s node meeting {@code port} (null: the tile at no model port; a run there ends open). */
    private static void portNode(List<PlantSheet.Node> nodes, int index, String key, @Nullable String port) {
        portNode(nodes, index, key, port, null);
    }

    /** {@link #portNode(List, int, String, String)}, the node in column slot {@code slot} where it is no other slot's already. */
    private static void portNode(List<PlantSheet.Node> nodes, int index, String key, @Nullable String port, @Nullable String slot) {
        var n = nodes.get(index);
        nodes.set(index, new PlantSheet.Node(n.id(), key, port, "", n.slot() != null ? n.slot() : slot));
    }

    /** A slot's text on the sheet, {@code part:index} (PlantBubbles.slot), or null. */
    static @Nullable String slot(Blueprint.@Nullable Slot slot) {
        return slot == null ? null : slot.part() + ":" + slot.index();
    }

    /**
     * The model port pipe {@code pipe} meets at node {@code tank} (its other end node {@code other}): the structure's nozzle at the
     * contact (its role and its ordinal among its role's nozzles) through the table, a vessel block's phase port, or an in-line
     * device's end by its flow direction; null where the node is no tile's. A reservoir's contact is the compiler's; any other
     * node's (a pump casing, an in-line valve the compiler keeps as a node) is found from its own contacts ({@link #nodeContact}).
     * A COMPLETE column's fitting kept as a node (a product, feed or steam valve) is no member of the column: its ends are its
     * slot's block port, as a fitting pipe's are. No missing member, shape, record or facing throws: the end is null there.
     * Read when the sheet is built, on a change of its key, not at each publication.
     */
    private static @Nullable String tankPort(FluidWorldAuthority world, long tank, long pipe, long other, Map<String, Placed> tiles, Map<Long, String> tileOf) {
        String key = tileOf.get(tank);
        if (key == null) return null;
        var contact = world.tankContacts(tank).get(pipe);
        var device = world.committedDevice(tank).orElse(null);
        if (contact == null && device != null)
            contact = nodeContact(device, pipe, other, at -> world.connectedDevice(device, at), world::pipeIds);
        if (contact == null) return null;
        var placed = tiles.get(key);
        return placed == null ? null : tilePort(placed, tank, contact, device);
    }

    /**
     * {@link #tankPort}'s end of node {@code tank} on tile {@code placed}, at contact {@code contact}, its registered device
     * {@code device} (null where none is registered): null where no port can be named.
     */
    static @Nullable String tilePort(Placed placed, long tank, PhysicalFluidTopology.Contact contact, PhysicalFluidTopology.@Nullable Device device) {
        if (device != null) {
            for (var port : device.ports()) {
                if (!port.cell().equals(contact.cell()) || port.face() != contact.direction()) continue;
                String auxiliary = switch (port.role()) {
                    case BLANKET -> "blanket";
                    case RELIEF -> "relief";
                    default -> null;
                };
                if (auxiliary != null && PlantKinds.auxiliaryPortDirection(placed.kind.type(), auxiliary) != null)
                    return auxiliary;
            }
        }
        EquipmentShape shape = placed.shape;
        if (placed.column()) {
            var member = placed.members.get(tank);
            if (member == null) {
                var slot = placed.slotOf.get(tank);
                // A block port takes no nozzle role, so the condenser (read for a role's tube) plays no part.
                return slot == null ? null : PlantKinds.column(slot, null, placed.params, com.wormzjl.icheme.science.equipment.ColumnComponents.Condenser.AIR_COOLER);
            }
            shape = member.shape();
        }
        if (shape == null) {
            if (device == null) return null;
            if (device.kind() == TopologyCompiler.Kind.RESERVOIR)
                return PlantKinds.vessel(device.portAt(contact.cell(), contact.direction()));
            // An in-line device the compiler keeps as a node: its upstream end faces against its flow, its downstream end along it.
            var facing = device.facing();
            if (facing == null) return null;
            if (contact.direction() != facing && contact.direction() != opposite(facing)) return null;
            return PlantKinds.end(placed.kind.type(), contact.direction() != facing, 1);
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

    /**
     * Where compiled pipe {@code pipe} meets node device {@code device}, its other end node {@code other}: the first of the
     * device's own contacts (its ports, else its connected faces) that joins a physical device of that pipe ({@code
     * pipeIds}: a device's compiled pipes) or the other end's device itself; null where none does. The compiler keeps the
     * contact of a reservoir's end only; a stream's end at any other node is found here, from the compiled island's own ends.
     */
    static PhysicalFluidTopology.@Nullable Contact nodeContact(PhysicalFluidTopology.Device device, long pipe, long other,
                                                              Function<PhysicalFluidTopology.Contact, Long> connectedDevice,
                                                             LongFunction<List<Long>> pipeIds) {
        for (var contact : device.contacts()) {
            var next = connectedDevice.apply(contact);
            if (next == null) continue;
            if (next == other || pipeIds.apply(next).contains(pipe)) return contact;
        }
        return null;
    }

    private static PhysicalFluidTopology.Direction opposite(PhysicalFluidTopology.Direction d) {
        return switch (d) {
            case DOWN -> PhysicalFluidTopology.Direction.UP;
            case UP -> PhysicalFluidTopology.Direction.DOWN;
            case NORTH -> PhysicalFluidTopology.Direction.SOUTH;
            case SOUTH -> PhysicalFluidTopology.Direction.NORTH;
            case WEST -> PhysicalFluidTopology.Direction.EAST;
            case EAST -> PhysicalFluidTopology.Direction.WEST;
        };
    }

    /** The origin of tank {@code tank}'s structure on tile {@code placed}: the tile's, or a column member's own. */
    private static PhysicalFluidTopology.@Nullable Position origin(Placed placed, long tank) {
        if (!placed.column()) return placed.origin;
        var member = placed.members.get(tank);
        return member == null ? null : member.origin();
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

    /**
     * A mover's state word from what its own page shows (the view last published for it, cached; "" where it has none): "failed" where its health is spent, "no_power" where
     * its store reads NO POWER, "no_driver" where its drive has none; else its switch, "on" or "off" (never "running" from the
     * switch alone). "" where none of {@code devices} is a mover.
     */
    static String state(FluidWorldAuthority world, List<Long> devices) {
        for (long id : devices) {
            var record = world.registrations().get(id);
            if (record == null) continue;
            var control = record.device().control();
            boolean on;
            if (control instanceof FlowControl.Pump p) on = p.enabled();
            else if (control instanceof FlowControl.Compressor c) on = c.enabled();
            else if (control instanceof FlowControl.Machine m) on = m.enabled();
            else continue;
            // The view last published for its page (cached; none while it is unloaded or not yet presented: then no word).
            var view = world.publishedView(id);
            if (view == null) return "";
            return word(on, view.pump() != null ? view.pump().health() : Double.NaN, view.power() != null ? view.power().status() : "",
                    view.drive() != null ? view.drive().status() : "");
        }
        return "";
    }

    /** The state word of a mover switched {@code on} with health {@code health} (NaN: none), store status {@code power} and drive status {@code drive}. */
    static String word(boolean on, double health, String power, String drive) {
        if (health <= 0) return "failed";
        if ("NO POWER".equals(power)) return "no_power";
        if ("NO DRIVER".equals(drive)) return "no_driver";
        return on ? "on" : "off";
    }

    /**
     * The words a sheet's tiles show that the cached sheet does not hold, made again each publication: per tile with any, its key,
     * its state word, its structure's name, and its parts' state words by slot.
     */
    static ListTag words(FluidWorldAuthority world, ControlHosts hosts, PlantSheet sheet) {
        var list = new ListTag();
        for (var t : sheet.tiles()) {
            if (t.hosts().isEmpty()) continue;
            String state = t.parts().isEmpty() ? state(world, t.hosts()) : "";
            String name = "";
            for (long h : t.hosts()) {
                var binding = hosts.hostBinding(h);
                if (binding == null || binding.origin() == null || !key(binding.origin()).equals(t.key())) continue;
                var structure = world.structure(binding.origin());
                if (structure != null) name = structure.name();
                break;
            }
            var parts = new ListTag();
            for (var p : t.parts()) {
                String s = state(world, p.devices());
                if (s.isEmpty()) continue;
                var row = new CompoundTag();
                row.putString("slot", p.part() + ":" + p.index());
                row.putString("state", s);
                parts.add(row);
            }
            if (state.isEmpty() && name.isEmpty() && parts.isEmpty()) continue;
            var row = new CompoundTag();
            row.putString("key", t.key());
            if (!state.isEmpty()) row.putString("state", state);
            if (!name.isEmpty()) row.putString("name", name);
            if (!parts.isEmpty()) row.put("parts", parts);
            list.add(row);
        }
        return list;
    }

    /**
     * What the sheet of {@code reached} is made from in the fluid world, as values compared with {@code equals}: each reached
     * host and its registration's revision, and each island those hosts lie in once (its graph's id, every node's and pipe's
     * id and registration revision, every pipe's ends). A pipe laid, a valve fitted or a pump's law edited moves it. The
     * island is read as stored ({@link FluidWorldAuthority#islandShape}): a presentation has the same identities and ends
     * and costs a whole materialised copy (brief 23). {@code owners} names a device's island ({@code registry.owner}): a
     * device of an island already read is not read again. A device it names no island for is read as before.
     */
    static List<Long> key(FluidWorldAuthority world, LongFunction<Long> owners, Set<Long> reached) {
        var out = new ArrayList<Long>();
        var seen = new HashSet<Long>();
        var read = new HashSet<Long>();
        for (long device : islandNodes(world, reached)) {
            out.add(device);
            out.add(revision(world, device));
            var owner = owners.apply(device);
            if (owner != null && !read.add(owner)) continue;
            var snapshot = world.islandShape(device);
            if (snapshot == null || !seen.add(snapshot.id())) continue;
            out.add(snapshot.id());
            var graph = snapshot.graph();
            out.add((long) graph.reservoirs().size());
            for (var r : graph.reservoirs()) {
                out.add(r.id());
                out.add(revision(world, r.id()));
            }
            for (var p : graph.pipes()) {
                out.add(p.id());
                out.add((long) p.first());
                out.add((long) p.second());
                out.add(revision(world, p.id()));
            }
        }
        return out;
    }

    private static long revision(FluidWorldAuthority world, long id) {
        var record = id > 0 ? world.registrations().get(id) : null;
        return record == null ? -1 : record.revision();
    }
}
