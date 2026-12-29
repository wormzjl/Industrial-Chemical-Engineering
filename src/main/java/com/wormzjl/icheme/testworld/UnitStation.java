package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.science.equipment.CableMedium;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A test world unit's Control station (batch 2026-12-23-test-world-hydroprocessing, P7; the vacuum unit's too): one station at the middle of the
 * north edge of the unit's box, its front to the north, where the operator stands; no display wall and no sensor of its own. Once
 * the unit is set ({@link HydroUnitRig#set}), it is cabled to every unit of the plant with a data
 * socket and to the pipes that carry the rig's sensors, as the control yard's is ({@link YardStation}), and shows them arranged as
 * they stand. It reads alone: no handle. A controller box beside a hydroprocessing unit's holds the unit's board ({@link HydroControls#board}): its
 * alarms for a drum that fills and a bed that runs hot.
 */
final class UnitStation {
    /** Blocks between the station and the unit's box, north of it. */
    static final int NORTH = 3;

    private final String unit;
    private final PlantBuilder plant;
    private final java.util.function.Supplier<Shown> shown;
    private final List<String> trends;
    /** The cable's box: the unit's and the strip to the station. */
    final PlantBuilder site;
    final ControlPanelBlockEntity panel;
    /** The box of its alarms, {@link #BOARD} blocks east of it; null where the unit's alarms stand in boxes of its own. */
    private final @Nullable ControlPanelBlockEntity board;
    static final int BOARD = 2;
    /** Whether it has been told to cable; the ticks it has waited since for its sockets. */
    boolean begun;
    private int waited;
    /** Whether it is cabled and shows its unit; the sockets its cable joins, and those not bound by then, by name. */
    boolean cabled;
    int sockets;
    List<String> unbound = List.of();

    /**
     * What a station reads of its unit once it cables: the readings by name, the motors whose power cables it keeps clear of, the
     * boundary streams' names by their ends, and the program of its alarm board (null where it was placed without one).
     */
    record Shown(Map<String, UUID> readings, List<Vessel> motors, Map<BlockPos, String> streams, @Nullable com.wormzjl.icheme.runtime.control.ProgramFacts board) {}

    private UnitStation(String unit, PlantBuilder plant, java.util.function.Supplier<Shown> shown, List<String> trends, PlantBuilder site, ControlPanelBlockEntity panel, @Nullable ControlPanelBlockEntity board) {
        this.unit = unit;
        this.plant = plant;
        this.shown = shown;
        this.trends = trends;
        this.site = site;
        this.panel = panel;
        this.board = board;
    }

    /** Where a station stands and which way its panel looks, its alarms' box beside it. */
    record Stand(BlockPos at, Direction front) {
        BlockPos board() {
            return at.relative(front.getClockWise(), BOARD);
        }
    }

    /** Where the station of a unit whose box has the corners {@code low} and {@code high} stands. */
    static BlockPos at(BlockPos low, BlockPos high) {
        return new BlockPos(Math.floorDiv(low.getX() + high.getX(), 2), low.getY(), low.getZ() - NORTH);
    }

    /** The station of the unit {@code rig}, called {@code unit}, placed; its trends plot the readings {@code trends} of the rig. Its chunks are held with the plant's. */
    static UnitStation build(String unit, HydroUnitRig rig, List<String> trends) {
        return build(unit, rig.plant, () -> {
            var motors = new ArrayList<Vessel>(rig.tools.motors);
            motors.addAll(rig.motors.values());
            var streams = new LinkedHashMap<BlockPos, String>();
            rig.ends.forEach((stream, at) -> streams.put(at, YardKit.lineLabel(stream)));
            return new Shown(rig.readings, motors, streams, HydroControls.on(rig.board()));
        }, trends, true);
    }

    /** The station of the unit {@code plant}, which shows {@code shown}; {@code board}: with a controller box for its alarms beside it. */
    static UnitStation build(String unit, PlantBuilder plant, java.util.function.Supplier<Shown> shown, List<String> trends, boolean board) {
        return build(unit, plant, shown, trends, board, new Stand(at(plant.low, plant.high), Direction.NORTH));
    }

    /** The same at {@code stand}. */
    static UnitStation build(String unit, PlantBuilder plant, java.util.function.Supplier<Shown> shown, List<String> trends, boolean board, Stand stand) {
        var at = stand.at();
        var beside = stand.board();
        // The unit's box and the station.
        var low = new BlockPos(Math.min(plant.low.getX(), Math.min(at.getX(), beside.getX())), at.getY(), Math.min(plant.low.getZ(), Math.min(at.getZ(), beside.getZ())));
        var high = new BlockPos(Math.max(plant.high.getX(), Math.max(at.getX(), beside.getX())), plant.high.getY(), Math.max(plant.high.getZ(), Math.max(at.getZ(), beside.getZ())));
        var site = new PlantBuilder(plant.level, at, low.subtract(at), high.subtract(at));
        ForcedChunks.claim(plant.level, plant, site.chunks());
        for (var cell : board ? List.of(at, at.above(), beside) : List.of(at, at.above()))
            if (!plant.level.getBlockState(cell).isAir()) throw new IllegalStateException("No clear ground for the Control station at " + cell.toShortString());
        if (!plant.level.getBlockState(at.below()).isFaceSturdy(plant.level, at.below(), Direction.UP)) throw new IllegalStateException("No ground for the Control station at " + at.toShortString());
        return new UnitStation(unit, plant, shown, trends, site, YardKit.panel(site, at, stand.front(), true), board ? YardKit.panel(site, beside, stand.front(), false) : null);
    }

    /**
     * One tick once {@link #begun}: waits until every socket is bound, {@link YardStation#PATIENCE} ticks at the most or, where
     * this is the {@code last} tick its chunks are held, not at all; then cables what is bound and writes what the station
     * shows. Whether it is done.
     */
    boolean step(boolean last) {
        var shown = this.shown.get();
        var hosts = hosts(shown);
        var units = YardKit.dataUnits(plant);
        var ports = new ArrayList<@Nullable DataPort>();
        var names = new ArrayList<String>();
        ports.add(panel.dataPort());
        names.add("station");
        if (board != null) {
            ports.add(board.dataPort());
            names.add("alarm board");
        }
        for (var v : units) {
            ports.add(PlantBuilder.port(plant, v.origin(), CableMedium.DATA));
            names.add(YardKit.socketName(v));
        }
        for (var host : hosts) {
            ports.add(YardKit.port(plant, host));
            names.add("sensor pipe at " + host.toShortString());
        }
        var ends = YardKit.powerEnds(plant, shown.motors());
        boolean all = ports.stream().allMatch(p -> p != null) && ends.stream().allMatch(e -> e != null);
        if (!all && !last && waited++ < YardStation.PATIENCE) return false;
        var done = YardKit.cableBound(site, unit + " station", ports, names, ends, waited, unit + " monitoring");
        sockets = done.sockets();
        unbound = done.unbound();
        show(shown);
        cabled = true;
        IChemE.LOGGER.info("unit_station unit={} station={} at {} units={} sensor_pipes={} sockets={} unbound={}", unit, panel.identity(), site.base.toShortString(), units.size(), hosts.size(), sockets, unbound.size());
        return true;
    }

    /** The pipes that carry a reading of the rig, each once: a vessel's sensors come with the vessel's own socket. */
    private List<BlockPos> hosts(Shown shown) {
        var world = plant.world;
        var out = new ArrayList<BlockPos>();
        for (var sensor : world.instruments().allSensors()) {
            // A composition sensor's readings go by its channels' tags.
            if (!shown.readings().containsValue(sensor.instance()) && sensor.channels().stream().noneMatch(c -> shown.readings().containsValue(c.tag(sensor.instance())))) continue;
            var record = world.registrations().get(sensor.key().host());
            if (record == null || record.device().kind() != TopologyCompiler.Kind.PIPE) continue;
            var p = record.device().position();
            var at = new BlockPos(p.x(), p.y(), p.z());
            if (!out.contains(at)) out.add(at);
        }
        return out;
    }

    /** The station's trends, its units arranged as they stand, and its streams named after the unit's own. */
    private void show(Shown shown) {
        var plotted = new ArrayList<UUID>();
        for (var name : trends) {
            var id = shown.readings().get(name);
            if (id == null) IChemE.LOGGER.warn("unit_station unit={} has no reading {}", unit, name);
            else if (plotted.size() < ControlFacts.Panel.TRENDS) plotted.add(id);
        }
        var origins = new ArrayList<BlockPos>();
        for (var v : plant.structures) origins.add(v.origin());
        if (board != null && shown.board() != null) YardKit.program(site.world, board.identity(), shown.board(), unit + " board");
        YardKit.console(site, panel.identity(), plotted, YardKit.arrange(YardKit.plan(origins, Map.of())), shown.streams());
    }
}
