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
 * A hydroprocessing unit's Control station (batch 2026-12-23-test-world-hydroprocessing, P7): one station at the middle of the
 * north edge of the unit's box, its front to the north, where the operator stands; no display wall and no sensor of its own. Once
 * the unit is set ({@link HydroUnitRig#set}), it is cabled to every unit of the plant with a data
 * socket and to the pipes that carry the rig's sensors, as the control yard's is ({@link YardStation}), and shows them arranged as
 * they stand. It reads alone: no handle. A controller box beside it holds the unit's board ({@link HydroControls#board}): its alarms for a drum that
 * fills and a bed that runs hot.
 */
final class UnitStation {
    /** Blocks between the station and the unit's box, north of it. */
    static final int NORTH = 3;

    private final String unit;
    private final HydroUnitRig rig;
    private final List<String> trends;
    /** The cable's box: the unit's and the strip to the station. */
    final PlantBuilder site;
    final ControlPanelBlockEntity panel;
    /** The box of its alarms, {@link #BOARD} blocks east of it. */
    private final ControlPanelBlockEntity board;
    static final int BOARD = 2;
    /** Whether it has been told to cable; the ticks it has waited since for its sockets. */
    boolean begun;
    private int waited;
    /** Whether it is cabled and shows its unit; the sockets its cable joins, and those not bound by then, by name. */
    boolean cabled;
    int sockets;
    List<String> unbound = List.of();

    private UnitStation(String unit, HydroUnitRig rig, List<String> trends, PlantBuilder site, ControlPanelBlockEntity panel, ControlPanelBlockEntity board) {
        this.unit = unit;
        this.rig = rig;
        this.trends = trends;
        this.site = site;
        this.panel = panel;
        this.board = board;
    }

    /** Where the station of a unit whose box has the corners {@code low} and {@code high} stands. */
    static BlockPos at(BlockPos low, BlockPos high) {
        return new BlockPos(Math.floorDiv(low.getX() + high.getX(), 2), low.getY(), low.getZ() - NORTH);
    }

    /** The station of the unit {@code rig}, called {@code unit}, placed; its trends plot the readings {@code trends} of the rig. Its chunks are held with the plant's. */
    static UnitStation build(String unit, HydroUnitRig rig, List<String> trends) {
        var plant = rig.plant;
        var at = at(plant.low, plant.high);
        var site = new PlantBuilder(plant.level, at, new BlockPos(plant.low.getX(), at.getY(), at.getZ()).subtract(at), plant.high.subtract(at));
        ForcedChunks.claim(plant.level, plant, site.chunks());
        for (var cell : List.of(at, at.above(), at.east(BOARD)))
            if (!plant.level.getBlockState(cell).isAir()) throw new IllegalStateException("No clear ground for the Control station at " + cell.toShortString());
        if (!plant.level.getBlockState(at.below()).isFaceSturdy(plant.level, at.below(), Direction.UP)) throw new IllegalStateException("No ground for the Control station at " + at.toShortString());
        return new UnitStation(unit, rig, trends, site, YardKit.panel(site, at, Direction.NORTH, true), YardKit.panel(site, at.east(BOARD), Direction.NORTH, false));
    }

    /**
     * One tick once {@link #begun}: waits until every socket is bound, {@link YardStation#PATIENCE} ticks at the most or, where
     * this is the {@code last} tick its chunks are held, not at all; then cables what is bound and writes what the station
     * shows. Whether it is done.
     */
    boolean step(boolean last) {
        var hosts = hosts();
        var units = YardKit.dataUnits(rig.plant);
        var ports = new ArrayList<@Nullable DataPort>();
        var names = new ArrayList<String>();
        ports.add(panel.dataPort());
        names.add("station");
        ports.add(board.dataPort());
        names.add("alarm board");
        for (var v : units) {
            ports.add(PlantBuilder.port(rig.plant, v.origin(), CableMedium.DATA));
            names.add(YardKit.socketName(v));
        }
        for (var host : hosts) {
            ports.add(YardKit.port(rig.plant, host));
            names.add("sensor pipe at " + host.toShortString());
        }
        var motors = new ArrayList<Vessel>(rig.tools.motors);
        motors.addAll(rig.motors.values());
        var ends = YardKit.powerEnds(rig.plant, motors);
        boolean all = ports.stream().allMatch(p -> p != null) && ends.stream().allMatch(e -> e != null);
        if (!all && !last && waited++ < YardStation.PATIENCE) return false;
        var done = YardKit.cableBound(site, unit + " station", ports, names, ends, waited, unit + " monitoring");
        sockets = done.sockets();
        unbound = done.unbound();
        show();
        cabled = true;
        IChemE.LOGGER.info("reaction_test_world unit={} station={} at {} units={} sensor_pipes={} sockets={} unbound={}", unit, panel.identity(), site.base.toShortString(), units.size(), hosts.size(), sockets, unbound.size());
        return true;
    }

    /** The pipes that carry a reading of the rig, each once: a vessel's sensors come with the vessel's own socket. */
    private List<BlockPos> hosts() {
        var world = rig.plant.world;
        var out = new ArrayList<BlockPos>();
        for (var sensor : world.instruments().allSensors()) {
            if (!rig.readings.containsValue(sensor.instance())) continue;
            var record = world.registrations().get(sensor.key().host());
            if (record == null || record.device().kind() != TopologyCompiler.Kind.PIPE) continue;
            var p = record.device().position();
            var at = new BlockPos(p.x(), p.y(), p.z());
            if (!out.contains(at)) out.add(at);
        }
        return out;
    }

    /** The station's trends, its units arranged as they stand, and its streams named after the unit's own. */
    private void show() {
        var plotted = new ArrayList<UUID>();
        for (var name : trends) {
            var id = rig.readings.get(name);
            if (id == null) IChemE.LOGGER.warn("reaction_test_world unit={} station has no reading {}", unit, name);
            else if (plotted.size() < ControlFacts.Panel.TRENDS) plotted.add(id);
        }
        var origins = new ArrayList<BlockPos>();
        for (var v : rig.plant.structures) origins.add(v.origin());
        var streams = new LinkedHashMap<BlockPos, String>();
        YardKit.program(site.world, board.identity(), HydroControls.on(rig.board()), unit + " board");
        rig.ends.forEach((stream, at) -> streams.put(at, YardKit.lineLabel(stream)));
        YardKit.console(site, panel.identity(), plotted, YardKit.arrange(YardKit.plan(origins, Map.of())), streams);
    }
}
