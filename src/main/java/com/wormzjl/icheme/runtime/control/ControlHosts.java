package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.fluid.*;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position;
import com.wormzjl.icheme.runtime.instrument.*;
import com.wormzjl.icheme.science.assembly.AssemblyReport;
import com.wormzjl.icheme.science.equipment.*;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.entity.*;

import net.minecraft.core.BlockPos;

import java.util.*;
import java.util.function.LongFunction;

/**
 * The equipment on the data bus: each host's data port, the built-in bindings of equipment, a
 * column's member units and the aliases of a multi-registration unit. It answers the wiring
 * questions and lists every input a controller may read.
 */
final class ControlHosts {
    private final FluidWorldAuthority world;
    private final ControlFacts facts;
    private final Map<Long, DataPort> equipmentPorts = new HashMap<>();
    private final Map<Long, BuiltInInputs.Binding> bindings = new HashMap<>();
    private final Map<Long, List<ControlInput>> memberInputs = new HashMap<>();
    private final Map<Long, Set<Long>> columnMembers = new HashMap<>();
    private final Map<Long, Map<Long, BuiltInInputs.Binding>> memberBindings = new HashMap<>();
    private final Map<Long, Long> aliases = new HashMap<>();
    /** The fixed pollution monitors, by host (WP10): where each reads its cube. */
    private final Map<Long, Monitor> monitors = new HashMap<>();

    /**
     * Channels as built from {@code of}, all they depend on: built again only when that differs (batch
     * 2026-12-23-codebase-optimization: each channel's identity is a digest of its name).
     */
    private record Offered(Object of, List<ControlInput> channels) {
        /** {@code held} while it was built from {@code of}, else the channels {@code build} gives. */
        static Offered of(Offered held, Object of, java.util.function.Supplier<List<ControlInput>> build) {
            return held != null && held.of.equals(of) ? held : new Offered(of, build.get());
        }
    }

    /** A column member's unit by its origin, and the words its channels' names start with. */
    private record Member(long placed, String prefix) {}

    private final Map<Long, Offered> boundChannels = new HashMap<>();
    private final Map<Long, Offered> unitChannels = new HashMap<>();
    private final Map<Long, List<ControlInput>> inlineChannels = new HashMap<>();
    private final Map<Long, List<ControlInput>> monitorChannels = new HashMap<>();
    /** By column host: its members' channels, of the units it holds now. */
    private final Map<Long, Map<Member, Offered>> memberChannels = new HashMap<>();
    private DataBus bus = new DataBus(List.of(), Map.of());
    private long busRevision = -1;
    private boolean restored;

    ControlHosts(FluidWorldAuthority world, ControlFacts facts) {
        this.world = world;
        this.facts = facts;
        facts.ports()
                .values()
                .forEach(
                        p -> {
                            if (p.host() > 0 && !p.kind().power()) equipmentPorts.put(p.host(), p);
                        });
    }

    /** Reconstructs the engine bindings of saved data hosts before the first control cadence. */
    void restoreSavedBindings() {
        if (restored) return;
        restored = true;
        for (var port : equipmentPorts.values()) {
            long host = port.host();
            if (bindings.containsKey(host) || monitors.containsKey(host)) continue;
            var shaft = world.shafts().unit(host);
            if (shaft != null) {
                if (shaft.kind() == com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR) {
                    var shape = SavedEquipment.at(world, shaft.position());
                    if (shape != null && shape.kind() == EquipmentShape.Kind.MOTOR)
                        bindings.put(host, new BuiltInInputs.Binding(host, shape, shaft.position(), List.of()));
                }
                // Creative motors connect their drives through the saved port alone.
                continue;
            }
            // A substation's socket is its buffer unit's (control system brief 18), bound as a motor's is to its shaft unit.
            var buffer = world.powerTopology().buffer(host);
            if (buffer != null) {
                var shape = SavedEquipment.at(world, buffer.position());
                if (shape != null && shape.kind() == EquipmentShape.Kind.SUBSTATION)
                    bindings.put(host, new BuiltInInputs.Binding(host, shape, buffer.position(), List.of()));
                continue;
            }
            var vessel = SavedEquipment.ownedBy(world, port.dimension(), port.owner());
            if (vessel != null) {
                var origin = position(port.dimension(), vessel.origin());
                if (vessel.shape().kind() == EquipmentShape.Kind.COLUMN)
                    bindings.put(host, new BuiltInInputs.Binding(host, vessel.shape(), origin, List.of()));
                else {
                    var binding = equipmentBinding(origin, vessel.shape());
                    if (binding.host() == host) remember(binding);
                }
                continue;
            }
            if (port.kind() == DataPort.Kind.SENSOR && !world.registrations().containsKey(host)) {
                var tag = world.savedBlockEntity(port.dimension(), port.owner());
                var level = world.serverLevel(port.dimension());
                if (level != null && tag != null && "icheme:pollution_monitor".equals(tag.getString("id")))
                    monitors.put(host, new Monitor(level.getServer(), level.dimension(), port.owner()));
            }
        }
    }

    private static Position position(String dimension, BlockPos pos) {
        return new Position(dimension, pos.getX(), pos.getY(), pos.getZ());
    }

    private BuiltInInputs.Binding equipmentBinding(Position origin, EquipmentShape shape) {
        var ids = EquipmentStructure.registrationsAtNodes(world, origin, shape);
        long primary = ids.isEmpty() ? 0 : ids.getFirst();
        return new BuiltInInputs.Binding(primary, shape, origin, ids);
    }

    private void remember(BuiltInInputs.Binding binding) {
        bindings.put(binding.host(), binding);
        for (long id : binding.nodes()) if (id > 0) aliases.put(id, binding.host());
    }

    void bind(InstrumentHosts.Host host) {
        if (host.entity() instanceof EquipmentShellBlockEntity shell && shell.shape() != null) {
            var origin = position(shell.getLevel().dimension().location().toString(), shell.origin());
            var recorded = world.structure(origin);
            var binding = equipmentBinding(origin, recorded == null ? shell.shape() : recorded.shape());
            if (!binding.nodes().isEmpty()) {
                long primary = binding.host();
                if (host.identity() != primary) {
                    if (shell.instruments().dataPort() != null
                            && !facts.wired(shell.instruments().dataPort().id())) {
                        removeHost(host.identity());
                        shell.instruments().dataPort(null);
                        syncPort(host);
                    }
                    // Bind both node IDs in the engine. The primary cell refreshes its own socket on load.
                    if (primary > 0) remember(binding);
                    return;
                }
                remember(binding);
            }
        }
        var r = world.registrations().get(host.identity());
        // An equipment whose shape has no data socket takes no controller (a fired still: owner, 2026-11-09, only the
        // electric still has a data port), whatever its registration drives.
        boolean socketless =
                host.entity() instanceof EquipmentShellBlockEntity owner
                        && owner.shape() != null
                        && ShapeRasterizer.services(owner.shape()).data() == null;
        boolean actuator =
                !socketless
                        && r != null
                        && (r.device().control() instanceof FlowControl.ControlValve
                                || r.device().control() instanceof FlowControl.Mover
                                || r.device().heat() != null
                                // A diverter valve's outlet (owner decision O2).
                                || r.device().kind()
                                        == com.wormzjl.icheme.science.fluid.topology.TopologyCompiler
                                                .Kind.DIVERTER_VALVE);
        var ids = new HashMap<UUID, String>();
        for (var sensor : host.metadata().sensors())
            ids.put(sensor.instance(), facts.identify(sensor).label());
        boolean namesChanged = !ids.equals(host.metadata().sensorIds());
        host.metadata().sensorIds(ids);
        // A valve or a drum a built column holds has no socket of its own (batch 2026-11-28-engine-equipment-tweaks): the
        // column's socket carries its readings and the column works it. A cable laid to it before stays as built, and a
        // sensor fitted on it keeps its connector.
        var old = host.metadata().dataPort();
        if (columnPart(host) && host.metadata().sensors().isEmpty() && (old == null || !facts.wired(old.id()))) {
            removePort(host.identity());
            if (old != null || namesChanged) {
                host.metadata().dataPort(null);
                syncPort(host);
            }
            return;
        }
        // A pipe sensor carries its connector. Removing the last sensor removes that connector too;
        // the cable's built geometry and endpoint ID remain as a disconnected terminal.
        // So does a socketless equipment's actuator port, one an earlier layout gave it.
        if ((host.pipe()
                        || socketless
                                && host.metadata().dataPort() != null
                                && host.metadata().dataPort().kind() == DataPort.Kind.ACTUATOR)
                && !actuator
                && host.metadata().sensors().isEmpty()) {
            removeHost(host.identity());
            if (host.metadata().dataPort() != null || namesChanged) {
                host.metadata().dataPort(null);
                syncPort(host);
            }
            return;
        }
        if (!actuator
                && host.metadata().sensors().isEmpty()
                && host.metadata().dataPort() == null
                && !(host.entity() instanceof EquipmentShellBlockEntity shell
                        && shell.shape() != null
                        && ShapeRasterizer.services(shell.shape()).data() != null)) return;
        var port = equipmentPorts.get(host.identity());
        if (port == null) {
            port = DataPorts.equipment(host, actuator);
            facts.port(port);
            equipmentPorts.put(host.identity(), port);
        } else {
            var refreshed = DataPorts.refresh(port, host, facts::wired);
            if (!refreshed.equals(port)) {
                port = refreshed;
                facts.port(port);
                equipmentPorts.put(host.identity(), port);
            }
        }
        if (namesChanged || !port.equals(host.metadata().dataPort())) {
            host.metadata().dataPort(port);
            syncPort(host);
        }
    }

    /** Whether {@code host} is a valve or a drum that a complete column holds ({@code AssemblyService.columnHolds}). */
    private static boolean columnPart(InstrumentHosts.Host host) {
        if (!(host.entity().getLevel() instanceof net.minecraft.server.level.ServerLevel level)) return false;
        BlockPos at;
        if (host.entity() instanceof EquipmentShellBlockEntity shell && shell.shape() != null && shell.shape().kind() == EquipmentShape.Kind.DRUM)
            at = shell.origin();
        else if (host.pipe() && host.entity() instanceof FluidDeviceBlockEntity valve
                && (com.wormzjl.icheme.world.level.block.FluidDeviceBlock.hasPressureValve(valve.getBlockState())
                        || com.wormzjl.icheme.world.level.block.FluidDeviceBlock.hasActuatedValve(valve.getBlockState())))
            at = valve.getBlockPos();
        else return false;
        return com.wormzjl.icheme.runtime.assembly.AssemblyService.columnHolds(level, at);
    }

    private static void syncPort(InstrumentHosts.Host host) {
        host.entity().setChanged();
        InstrumentHosts.loaded(host.entity());
        host.entity()
                .getLevel()
                .sendBlockUpdated(
                        host.entity().getBlockPos(),
                        host.entity().getBlockState(),
                        host.entity().getBlockState(),
                        2);
    }

    void bindColumn(EquipmentShellBlockEntity cell) {
        if (cell.shape() == null || cell.shape().kind() != EquipmentShape.Kind.COLUMN) return;
        var existing = cell.instruments().dataPort();
        if (existing == null) {
            var p = ShapeRasterizer.services(cell.shape()).data();
            var origin = cell.origin();
            var centre =
                    new net.minecraft.world.phys.Vec3(
                            origin.getX() + p.x(), origin.getY() + p.y(), origin.getZ() + p.z());
            existing =
                    facts.ports().values().stream()
                            .filter(
                                    port ->
                                            port.host() > 0
                                                    && !port.kind().power()
                                                    && !world.registrations()
                                                            .containsKey(port.host())
                                                    && world.shafts().unit(port.host()) == null
                                                    // A pollution monitor's socket beside the column's is not the column's (WP10).
                                                    && !monitors.containsKey(port.host())
                                                    && port.dimension()
                                                            .equals(
                                                                    cell.getLevel()
                                                                            .dimension()
                                                                            .location()
                                                                            .toString())
                                                    && port.centre().distanceToSqr(centre) < 1
                                                    && !(cell.getLevel().hasChunkAt(port.owner())
                                                            && cell.getLevel().getBlockState(port.owner()).getBlock()
                                                                    instanceof com.wormzjl.icheme.world.level.block.PollutionMonitorBlock))
                            .findFirst()
                            .orElse(null);
        }
        long id = existing == null ? world.reserveControlIdentity() : existing.host();
        var origin = cell.origin();
        bindings.put(
                id,
                new BuiltInInputs.Binding(
                        id,
                        cell.shape(),
                        new PhysicalFluidTopology.Position(
                                cell.getLevel().dimension().location().toString(),
                                origin.getX(),
                                origin.getY(),
                                origin.getZ()),
                        List.of()));
        bind(new InstrumentHosts.Host(id, cell, List.of(), false));
    }

    /** Where a pollution monitor reads: its server, dimension and block. */
    record Monitor(
            net.minecraft.server.MinecraftServer server,
            net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension,
            BlockPos position) {}

    /**
     * A fixed pollution monitor's host (WP10), as a column's: the socket fact whose owner is its block keeps its host and
     * identity (registry first: a monitor placed again where a lost one stood takes its socket back); else a reserved
     * control identity and a new socket. A wired socket keeps its built entry ({@link DataPorts#remount}).
     */
    long bindMonitor(PollutionMonitorBlockEntity monitor) {
        var level = monitor.getLevel();
        var existing =
                monitorPort(
                        facts.ports().values(),
                        level.dimension().location().toString(),
                        monitor.getBlockPos(),
                        host -> world.registrations().containsKey(host) || world.shafts().unit(host) != null);
        long host = existing == null ? world.reserveControlIdentity() : existing.host();
        var mount = DataPorts.monitor(monitor, host, existing == null ? UUID.randomUUID() : existing.id());
        var port = existing == null ? mount : DataPorts.remount(existing, mount, facts.wired(existing.id()));
        if (!port.equals(existing)) facts.port(port);
        equipmentPorts.put(host, port);
        monitors.put(host, new Monitor(level.getServer(), level.dimension(), monitor.getBlockPos().immutable()));
        if (host != monitor.host() || !port.equals(monitor.dataPort())) monitor.bind(host, port);
        return host;
    }

    /**
     * The sensor socket fact a pollution monitor at {@code owner} owns, or null: a socket of a host that no fluid
     * registration or shaft unit holds ({@code taken}), owned by that block.
     */
    static DataPort monitorPort(
            Collection<DataPort> ports, String dimension, BlockPos owner, java.util.function.LongPredicate taken) {
        return ports.stream()
                .filter(
                        p ->
                                p.kind() == DataPort.Kind.SENSOR
                                        && p.host() > 0
                                        && p.dimension().equals(dimension)
                                        && p.owner().equals(owner)
                                        && !taken.test(p.host()))
                .min(IdOrder.by(p -> p.id()))
                .orElse(null);
    }

    /** Whether {@code host} is a pollution monitor bound this session. */
    boolean monitor(long host) {
        return monitors.containsKey(host);
    }

    /** A monitor channel's reading: its cube's indices from the installed pollution field (no step), 0 while it is off. */
    Sensor.Reading readMonitor(ControlInput input, long tick) {
        var m = monitors.get(input.host());
        var service =
                m == null
                        ? null
                        : com.wormzjl.icheme.runtime.pollution.PollutionService.find(m.server()).orElse(null);
        double[] indices =
                m == null
                        ? new double[com.wormzjl.icheme.science.pollution.Channel.values().length]
                        : com.wormzjl.icheme.runtime.pollution.MonitorSignals.indices(service, m.dimension(), m.position());
        return BuiltInInputs.monitorReading(
                input, indices, com.wormzjl.icheme.runtime.pollution.MonitorSignals.enabled(service), tick);
    }

    /**
     * Binds creative motor {@code unit} standing at {@code pos} with its shaft out of {@code facing} as a data host (part C of
     * PUMP_SPEED_SHUT_VALVE_REVIEW.md): its socket ({@link DataPorts#creativeMotor}) is a control fact keyed by the unit, kept
     * where a cable is wired to it ({@link DataPorts#remount}). Its block entity keeps only a copy of the socket fact; the unit and its settings are the engine's.
     */
    void bindCreativeMotor(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos, net.minecraft.core.Direction facing, ShaftUnit unit) {
        var port = equipmentPorts.get(unit.id());
        var mount = DataPorts.creativeMotor(level, pos, facing, unit.id(), port == null ? UUID.randomUUID() : port.id());
        var next = port == null ? mount : DataPorts.remount(port, mount, facts.wired(port.id()));
        if (!next.equals(port)) {
            facts.port(next);
            equipmentPorts.put(unit.id(), next);
        }
        if (level.getBlockEntity(pos) instanceof CreativeMotorBlockEntity motor) motor.bind(next);
    }

    void bindMotor(EquipmentShellBlockEntity cell, ShaftUnit unit) {
        bindUnit(cell, unit.id(), true);
    }

    /**
     * Binds substation {@code unit} as a data host (control system brief 18, 4.4): its sensor socket, keyed by its buffer unit,
     * carries its charge, its electric power and its alarms; it has no handles.
     */
    void bindSubstation(EquipmentShellBlockEntity cell, com.wormzjl.icheme.runtime.fluid.BufferUnit unit) {
        bindUnit(cell, unit.id(), false);
    }

    /** Binds the unit {@code id} a shell's structure stands for, with its socket: an actuator's ({@code actuator}) or a sensor's. */
    private void bindUnit(EquipmentShellBlockEntity cell, long id, boolean actuator) {
        var origin = cell.origin();
        bindings.put(
                id,
                new BuiltInInputs.Binding(
                        id,
                        cell.shape(),
                        new PhysicalFluidTopology.Position(
                                cell.getLevel().dimension().location().toString(),
                                origin.getX(),
                                origin.getY(),
                                origin.getZ()),
                        List.of()));
        var port = equipmentPorts.get(id);
        var previousOwner = port == null ? null : port.owner();
        var host = new InstrumentHosts.Host(id, cell, List.of(), false);
        if (port == null) {
            port = DataPorts.equipment(host, actuator);
            facts.port(port);
            equipmentPorts.put(id, port);
        } else {
            var refreshed = DataPorts.refresh(port, host, facts::wired);
            if (!refreshed.equals(port)) {
                port = refreshed;
                facts.port(port);
                equipmentPorts.put(id, port);
            }
        }
        if (!port.equals(cell.instruments().dataPort())) {
            cell.instruments().dataPort(port);
            cell.setChanged();
            InstrumentHosts.loaded(cell);
            cell.getLevel()
                    .sendBlockUpdated(
                            cell.getBlockPos(), cell.getBlockState(), cell.getBlockState(), 2);
        }
        // A port's copy follows the port (brief 23 review): bound at a cell other than its recorded owner, or other than
        // the structure's origin (where a shaft unit bound before ShaftParts.shell), the old cell's copy goes. An unloaded
        // old cell is cleared at a later bind that finds it loaded.
        clearCopy(cell.getLevel(), previousOwner, cell.getBlockPos(), port.id());
        clearCopy(cell.getLevel(), origin, cell.getBlockPos(), port.id());
    }

    /** Clears the copy of port {@code id} held at {@code at}, if {@code at} is loaded, is not {@code bound} and holds it; loads no chunk. */
    private static void clearCopy(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos at, net.minecraft.core.BlockPos bound, UUID id) {
        if (at == null || at.equals(bound) || !level.hasChunkAt(at)
                || !(level.getBlockEntity(at) instanceof EquipmentShellBlockEntity other)) return;
        var copy = other.instruments().dataPort();
        if (copy == null || !copy.id().equals(id)) return;
        other.instruments().dataPort(null);
        other.setChanged();
        InstrumentHosts.loaded(other);
        level.sendBlockUpdated(at, other.getBlockState(), other.getBlockState(), 2);
    }

    /**
     * Uses the cached assembly report and registration positions; never traverses pipes or loads a
     * chunk.
     */
    void refreshColumnMembers() {
        var columns = bindings.values().stream().filter(b -> b.shape().kind() == EquipmentShape.Kind.COLUMN).toList();
        // The installed sensors' hosts and positions, once: a column's cable serves the instruments on its inner lines.
        var sensorAt = new HashMap<Long, Position>();
        if (!columns.isEmpty())
            for (var sensor : world.instruments().allSensors()) {
                long h = sensor.key().host();
                if (sensorAt.containsKey(h)) continue;
                var r = world.registrations().get(h);
                if (r != null) sensorAt.put(h, r.device().position());
            }
        for (var column : columns) {
            var origin = column.origin();
            var level = world.serverLevel(origin.dimension());
            if (level == null) continue;
            var stored =
                    com.wormzjl.icheme.runtime.assembly.AssemblyService.entry(level, new BlockPos(origin.x(), origin.y(), origin.z()));
            var instruments = new HashMap<Long, Long>();
            for (var e : sensorAt.entrySet())
                if (e.getValue().dimension().equals(origin.dimension()))
                    instruments.put(e.getKey(), BlockPos.asLong(e.getValue().x(), e.getValue().y(), e.getValue().z()));
            refreshColumnMembers(column.host(), stored == null ? null : stored.report(), placed -> {
                var member = position(origin.dimension(), BlockPos.of(placed));
                var shape = SavedEquipment.at(world, member);
                return shape == null ? null : equipmentBinding(member, shape);
            }, instruments);
        }
    }

    void refreshColumnMembers(long host, AssemblyReport report, LongFunction<BuiltInInputs.Binding> read) {
        refreshColumnMembers(host, report, read, Map.of());
    }

    /**
     * Column {@code host}'s members from its stored {@code report} (whatever its status): its units' devices and channels, and
     * the hosts of {@code instruments} (an installed sensor's host and its packed position in the column's dimension) that stand
     * at a position of the report's footprint or of a fitting, so the column's cable serves its whole multistructure.
     */
    void refreshColumnMembers(long host, AssemblyReport report, LongFunction<BuiltInInputs.Binding> read, Map<Long, Long> instruments) {
        if (report == null || report.members().isEmpty()) {
            memberInputs.remove(host);
            columnMembers.remove(host);
            memberBindings.remove(host);
            memberChannels.remove(host);
            return;
        }
        var inputs = new ArrayList<ControlInput>();
        var members = new HashSet<Long>();
        var origins = new HashSet<>(report.members());
        var previous = memberBindings.getOrDefault(host, Map.of());
        var present = new HashMap<Long, BuiltInInputs.Binding>();
        var held = memberChannels.getOrDefault(host, Map.of());
        var offered = new HashMap<Member, Offered>();
        for (var slot : report.slots())
            for (long placed : slot.units()) {
                if (!origins.contains(placed)) continue;
                var binding = read.apply(placed);
                if (binding == null || binding.host() == 0) binding = previous.get(placed);
                if (binding == null) continue;
                present.put(placed, binding);
                for (long node : binding.nodes()) if (node > 0) members.add(node);
                remember(binding);
                String prefix = slot.slot().part() + "_" + (slot.slot().index() + 1) + "_EQ" + binding.host() + "_";
                var unit = binding;
                var member = new Member(placed, prefix);
                var channels = Offered.of(held.get(member), unit, () -> memberChannels(host, prefix, unit));
                offered.put(member, channels);
                inputs.addAll(channels.channels());
            }
        // The instruments on the column's inner lines: tested against the report's positions, no pipe walked, no chunk loaded.
        var fittings = PlantSources.fittings(report).keySet();
        for (var e : instruments.entrySet())
            if (report.footprint().contains(e.getValue()) || fittings.contains(e.getValue())) members.add(e.getKey());
        memberInputs.put(host, List.copyOf(inputs));
        columnMembers.put(host, Set.copyOf(members));
        memberBindings.put(host, present);
        memberChannels.put(host, offered);
    }

    /** The channels of a column's member {@code unit}, on the column's host {@code host}, their names after {@code prefix}. */
    private static List<ControlInput> memberChannels(long host, String prefix, BuiltInInputs.Binding unit) {
        return BuiltInInputs.member(unit).stream()
                .map(input -> ControlInput.builtIn(host, input.source(), prefix + input.channel(), input.kind(), input.role()))
                .toList();
    }

    /** Connected physical host IDs, independent of chunk loading and menu subscriptions. */
    Set<Long> connectedHosts(long host) {
        var port = equipmentPorts.get(aliases.getOrDefault(host, host));
        if (port == null) return Set.of();
        var result = new HashSet<Long>();
        for (var id : bus().connected(port.id())) {
            var p = facts.port(id);
            if (p != null && p.host() > 0 && p.host() != host) result.add(p.host());
        }
        for (var a : aliases.entrySet()) if (result.contains(a.getValue())) result.add(a.getKey());
        return Set.copyOf(result);
    }

    void removeHost(long host) {
        bindings.remove(host);
        boundChannels.remove(host);
        memberInputs.remove(host);
        columnMembers.remove(host);
        memberBindings.remove(host);
        memberChannels.remove(host);
        monitors.remove(host);
        monitorChannels.remove(host);
        aliases.entrySet().removeIf(a -> a.getKey() == host || a.getValue() == host);
        removePort(host);
    }

    /** Drops {@code host}'s data port alone: its bindings and aliases stay, so a column reads its members through them. */
    private void removePort(long host) {
        unitChannels.remove(host);
        inlineChannels.remove(host);
        var port = equipmentPorts.remove(host);
        if (port != null) facts.removePort(port.id());
    }

    DataBus bus() {
        if (busRevision != facts.topologyRevision()) {
            bus = new DataBus(facts.standing(), facts.ports());
            busRevision = facts.topologyRevision();
        }
        return bus;
    }

    /** The topology revision the bus was built at, after bringing it up to date. */
    long busRevision() {
        bus();
        return busRevision;
    }

    /**
     * Panel {@code panel}'s bus endpoint (brief 7): a box's, a console's (and an alarm beacon's, or any id that is no panel) is
     * its own id, its socket's; a built-in controller's is its host's equipment port, null where the host has none. Every
     * reach of a panel goes through it.
     */
    UUID endpoint(UUID panel) {
        var p = facts.panel(panel);
        if (p == null || !p.hosted()) return panel;
        var port = equipmentPorts.get(aliases.getOrDefault(p.host(), p.host()));
        return port == null ? null : port.id();
    }

    /** The bus sockets panel {@code panel}'s endpoint reaches, its own among them; none for a built-in controller with no port. */
    Set<UUID> reached(UUID panel) {
        var end = endpoint(panel);
        return end == null ? Set.of() : bus().connected(end);
    }

    /** Whether panel {@code from}'s endpoint reaches panel {@code to}'s (a DCS and the boxes on its bus). */
    boolean reaches(UUID from, UUID to) {
        return within(reached(from), to);
    }

    /**
     * Whether panel {@code panel}'s endpoint is among {@code reached} (a set {@link #reached} gave, often immutable): false for a
     * built-in controller whose host has no socket, never a lookup of null.
     */
    boolean within(Set<UUID> reached, UUID panel) {
        var end = endpoint(panel);
        return end != null && reached.contains(end);
    }

    boolean canLinkWall(ControlFacts.Panel source, ControlFacts.Panel wall) {
        return source != null && source.dcs() && !source.isWall() && !source.hosted() && !facts.heldPanel(source.id())
                && wall != null && wall.isWall() && !facts.heldPanel(wall.id())
                && source.dimension().equals(wall.dimension()) && reaches(source.id(), wall.id());
    }

    ControlFacts.@org.jetbrains.annotations.Nullable Panel wallSource(ControlFacts.Panel wall) {
        if (wall == null || !wall.isWall() || wall.wall().source() == null) return null;
        var source = facts.panel(wall.wall().source());
        return canLinkWall(source, wall) ? source : null;
    }

    /** The host whose own controller panel {@code panel} is, or 0. */
    private long ownHost(UUID panel) {
        var p = facts.panel(panel);
        return p == null ? 0 : p.host();
    }

    /** Whether {@code host} is {@code own} or one of its aliases. */
    private boolean same(long own, long host) {
        return own != 0 && aliases.getOrDefault(host, host) == aliases.getOrDefault(own, own);
    }

    /** Whether {@code controller} reaches host {@code host}: by its bus endpoint, or, a built-in controller, its own host always. */
    boolean wired(UUID controller, long host) {
        if (same(ownHost(controller), host)) return true;
        var end = endpoint(controller);
        if (end == null) return false;
        for (var entry : columnMembers.entrySet())
            if (entry.getValue().contains(host)) {
                var primary = equipmentPorts.get(entry.getKey());
                if (primary != null && bus().connected(end, primary.id())) return true;
            }
        var port = equipmentPorts.get(aliases.getOrDefault(host, host));
        return port != null && bus().connected(end, port.id());
    }

    /** The hosts whose sockets panel {@code panel}'s bus reaches, and a built-in controller's own host, cable or not. */
    Set<Long> busHosts(UUID panel) {
        var end = endpoint(panel);
        var out = new HashSet<Long>(end == null ? Set.of() : bus().hosts(end, facts::port));
        long own = ownHost(panel);
        if (own != 0) out.add(own);
        return out;
    }

    /**
     * Every input a controller may read this cadence, by instance: installed sensors (each given
     * its stable ID), the built-in channels of bound equipment, inline movers' channels and column
     * members' channels.
     */
    Map<UUID, ControlInput> inputs() {
        var sensors = new HashMap<UUID, ControlInput>();
        world.instruments()
                .allSensors()
                .forEach(
                        s -> {
                            facts.identify(s);
                            // A composition sensor is read through its channels, each its own tag (brief 6).
                            for (var input : ControlInput.of(s)) sensors.put(input.instance(), input);
                        });
        for (var binding : bindings.values())
            for (var input : boundChannels(binding)) sensors.put(input.instance(), input);
        // A boiler's group and a cooling tower's dissolved solids channel (steam generation batch, WP8): on their equipment's
        // host, read at the unit's own node (unitChannels), else on the unit's own data port.
        for (var binding : bindings.values())
            for (var input : unitChannels(binding.host(), binding.nodes())) sensors.put(input.instance(), input);
        for (long host : equipmentPorts.keySet())
            if (!bindings.containsKey(host))
                for (var input : unitChannels(host, List.of(host)))
                    sensors.put(input.instance(), input);
        for (var entry : equipmentPorts.entrySet())
            if (!bindings.containsKey(entry.getKey())) {
                var r = world.registrations().get(entry.getKey());
                if (r != null && r.device().control() instanceof FlowControl.Mover)
                    for (var input : inlineChannels.computeIfAbsent(entry.getKey(), BuiltInInputs::inline))
                        sensors.put(input.instance(), input);
            }
        for (var channels : memberInputs.values())
            for (var input : channels) sensors.put(input.instance(), input);
        for (long host : monitors.keySet())
            for (var input : monitorChannels.computeIfAbsent(host, BuiltInInputs::monitor)) sensors.put(input.instance(), input);
        return sensors;
    }

    /** The built-in channels of {@code binding}, on its host. */
    List<ControlInput> boundChannels(BuiltInInputs.Binding binding) {
        return boundChannels.compute(binding.host(), (host, held) -> Offered.of(held, binding, () -> BuiltInInputs.channels(binding))).channels();
    }

    /** The channels host {@code host} offers for the units among its equipment's {@code nodes} ({@link Units}). */
    private List<ControlInput> unitChannels(long host, List<Long> nodes) {
        var units = Units.of(nodes, world.registrations()::get);
        if (units.equals(Units.NONE)) return List.of();
        return unitChannels.compute(host, (h, held) -> Offered.of(held, units, () -> units.channels(host))).channels();
    }

    /**
     * The registration whose boiler or tower unit host {@code host} serves (WP8): its own {@code record} where it is one, else
     * the first node of its equipment that is (a kettle's shell behind its tubes, a tower's basin behind its fill); else
     * {@code record}.
     */
    com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.Registration unitRecord(long host, com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.Registration record) {
        if (cutUnit(record)) return record;
        var binding = hostBinding(host);
        long node = binding == null ? 0 : unitNode(binding.nodes(), world.registrations()::get, ControlHosts::cutUnit);
        return node > 0 ? world.registrations().get(node) : record;
    }

    /**
     * The first of {@code nodes} whose registration ({@code registrations}) {@code unit} accepts, 0 for none: the one
     * lookup the handles ({@link #unitRecord}) and the boiler and tower channels ({@link Units}) share, so a unit at a
     * later node (a kettle's shell behind its tube sides, a tower's basin behind its fill) is found for both.
     */
    static long unitNode(List<Long> nodes, LongFunction<com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.Registration> registrations,
            java.util.function.Predicate<com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.Registration> unit) {
        for (long node : nodes) if (node > 0 && unit.test(registrations.apply(node))) return node;
        return 0;
    }

    /**
     * The units among an equipment's nodes that offer channels on its host (WP8), each the first node that is one
     * ({@link #unitNode}; 0 for none), with what of its registration its channels depend on: a boiler's {@code drum} and its
     * {@code heater}, a cooling tower's {@code basin}, a trickle-bed reactor's vessel {@code reactor} and its {@code facts} (W4.2), an {@code adsorber} set.
     */
    record Units(long drum, FluidDeviceSpec.Heater heater, long basin, long reactor, FluidDeviceSpec.Reactor facts, long adsorber) {
        static final Units NONE = new Units(0, null, 0, 0, null, 0);

        static Units of(List<Long> nodes, LongFunction<com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.Registration> registrations) {
            long drum = unitNode(nodes, registrations, com.wormzjl.icheme.runtime.fluid.BoilerCut::cut);
            long basin = unitNode(nodes, registrations, com.wormzjl.icheme.runtime.fluid.TowerCut::tower);
            long reactor = unitNode(nodes, registrations, com.wormzjl.icheme.runtime.fluid.ReactorCut::cut);
            return new Units(drum, drum > 0 ? registrations.apply(drum).spec().boiler().heater() : null, basin,
                    reactor, reactor > 0 ? registrations.apply(reactor).spec().reactor() : null, unitNode(nodes, registrations, com.wormzjl.icheme.runtime.fluid.PurifierCut::cut));
        }

        /**
         * Their channels on host {@code host}: the BOILER group read at the drum, the tower's dissolved solids at its basin, the
         * REACTOR group at its vessel, its thermowells and zones counted from its facts (W4.2, W4.3), the ADSORBER group at its set.
         */
        List<ControlInput> channels(long host) {
            var out = new ArrayList<ControlInput>();
            if (drum > 0) out.addAll(BuiltInInputs.boiler(host, drum, heater));
            if (basin > 0) out.add(BuiltInInputs.towerTds(host, basin));
            if (reactor > 0) out.addAll(BuiltInInputs.reactor(host, reactor, facts));
            if (adsorber > 0) out.addAll(BuiltInInputs.adsorber(host, adsorber));
            return List.copyOf(out);
        }
    }

    /** The host whose handles serve unit {@code unit}'s set points: itself, else the equipment host one of whose nodes it is. */
    long unitHost(long unit) {
        if (bindings.containsKey(unit)) return unit;
        var alias = aliases.get(unit);
        if (alias != null) return alias;
        for (var binding : bindings.values()) if (binding.nodes().contains(unit)) return binding.host();
        return unit;
    }

    private static boolean cutUnit(com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.Registration r) {
        return com.wormzjl.icheme.runtime.fluid.BoilerCut.cut(r) || com.wormzjl.icheme.runtime.fluid.TowerCut.tower(r)
                || com.wormzjl.icheme.runtime.fluid.ReactorCut.cut(r) || com.wormzjl.icheme.runtime.fluid.PurifierCut.cut(r);
    }


    /** The equipment binding a built-in input reads: its source's unit, else its host's. */
    /** Host {@code host}'s equipment binding (an alias's too), or null where it has none: the plant sheet's structures (brief 13). */
    BuiltInInputs.Binding hostBinding(long host) {
        return bindings.get(aliases.getOrDefault(host, host));
    }

    /** Column {@code host}'s member units' bindings by their origins, as {@link #refreshColumnMembers} last read them (7a). */
    Map<Long, BuiltInInputs.Binding> memberBindings(long host) {
        return memberBindings.getOrDefault(host, Map.of());
    }

    BuiltInInputs.Binding binding(ControlInput input) {
        return bindings.getOrDefault(
                aliases.getOrDefault(input.source(), input.source()), bindings.get(input.host()));
    }

    /**
     * The hosts a controller's bus reaches, with the aliases of each unit and a column's members.
     */
    Set<Long> visibleHosts(UUID controller) {
        var hostIds = busHosts(controller);
        for (var a : aliases.entrySet())
            if (hostIds.contains(a.getValue())) hostIds.add(a.getKey());
        for (var entry : columnMembers.entrySet())
            if (hostIds.contains(entry.getKey())) hostIds.addAll(entry.getValue());
        return hostIds;
    }

    /** The column hosts whose data socket {@code controller}'s bus reaches, in host order (W6.2: the DCS's column page). */
    List<Long> columns(UUID controller) {
        var out = new ArrayList<Long>();
        for (long host : bindings.keySet()) if (columnMaster(host) != null && wired(controller, host)) out.add(host);
        out.sort(null);
        return out;
    }

    /** Whether {@code host} is a fluid converter's (batch 2026-11-12-fluid-conversion, W4): its vessel's binding. */
    boolean converter(long host) {
        var b = bindings.get(host);
        return b != null && b.shape().kind().converter() && b.node(0) == host;
    }

    /** The converter hosts whose data socket {@code controller}'s bus reaches, in host order (W4: the DCS's converter page). */
    List<Long> converters(UUID controller) {
        var out = new ArrayList<Long>();
        for (long host : bindings.keySet()) if (converter(host) && wired(controller, host)) out.add(host);
        out.sort(null);
        return out;
    }

    /** The master position of column host {@code host}, or null where {@code host} is no column's (W6.3: a column loop's output). */
    PhysicalFluidTopology.Position columnMaster(long host) {
        var binding = bindings.get(host);
        return binding != null && binding.shape().kind() == EquipmentShape.Kind.COLUMN ? binding.origin() : null;
    }

    /**
     * Whether a device of control {@code control} may host a controller of its own (brief 7): a control valve that
     * {@link ValveSignal#exempt} does not exempt (no equipment or column works it), or an automated shutoff valve that no
     * column works. Nothing else in this part.
     */
    static boolean hostsController(Object control) {
        return control instanceof FlowControl.ControlValve valve && BuiltInHosts.valve(valve.source(), valve.sensor());
    }

    /**
     * Whether device {@code device} is of a kind that may hold a controller of its own: a valve by {@link #hostsController(Object)};
     * a heat side with an actuator ({@link BuiltInHosts#heat}) and an in-line pump or compressor ({@link BuiltInHosts#mover},
     * brief 9). False for none.
     */
    static boolean hostsController(PhysicalFluidTopology.Device device) {
        return device != null && (hostsController(device.control()) || BuiltInHosts.heat(device.heat())
                || BuiltInHosts.mover(device.control(), !device.ports().isEmpty(), false));
    }

    /**
     * Whether host {@code host} may hold a controller of its own now: a registered one whose law allows one and that no running
     * column works as a boundary valve (its law stays the player's there, but the column sets its flow); a shaft unit of a
     * kind {@link BuiltInHosts#drive} admits, not held and on no train a running column works (brief 8,
     * {@code world.controlReserved}); a heat side with an actuator and an in-line pump or compressor that no column or ratio works
     * (brief 9, {@code world.controlReserved}), a mover that is no shaft unit's casing.
     */
    boolean hostsController(long host) {
        var r = world.registrations().get(host);
        if (r == null) {
            var unit = world.shafts().unit(host);
            return unit != null && BuiltInHosts.drive(unit.kind()) && !world.controlReserved(host);
        }
        var device = r.device();
        if (hostsController(device.control())) return !world.columnBoundary(host);
        return hostWord(host) != null && hostWord(host).isEmpty();
    }

    /**
     * What a heat side's or an in-line mover's screen shows of its own controller (brief 9; display data): null for a device of
     * another kind (a valve's screen reads its own rule); "" where it may hold one now; {@code reserved} where a column or a ratio
     * works it; {@code no_bypass} on an exchanger side with no bypass fitted.
     */
    String hostWord(long host) {
        var r = world.registrations().get(host);
        if (r == null) return null;
        var device = r.device();
        boolean heat = BuiltInHosts.heat(device.heat());
        boolean mover = BuiltInHosts.mover(device.control(), !device.ports().isEmpty(), world.shafts().unitOf(host));
        if (!heat && !mover) return ControlOutputs.noBypass(device) ? "no_bypass" : null;
        return world.controlReserved(host) ? "reserved" : "";
    }

    /**
     * Who works host {@code host}'s handles where no controller holds them (brief 14, 6.4): {@code column} where a running column
     * works it (its boundary valve, a member it reserves), {@code ratio} where a heat side's ratio does (its RATIO mode, a feed
     * asked of its exchanger's lines), else "" (its own setting acts).
     */
    String workedBy(long host) {
        if (world.columnBoundary(host)) return "column";
        if (!world.controlReserved(host)) return "";
        var r = world.registrations().get(host);
        var heat = r == null ? null : r.device().heat();
        if (heat != null && (heat.control().mode() == com.wormzjl.icheme.runtime.fluid.HeatUnit.Mode.RATIO
                || world.asked(host) == com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Lines.FEED)) return "ratio";
        return "column";
    }

    /** The data port registered for an equipment host, or null. */
    DataPort port(long host) {
        return equipmentPorts.get(host);
    }
}
