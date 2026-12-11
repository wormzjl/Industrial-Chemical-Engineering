package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.runtime.assembly.AssemblyService;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.equipment.CableMedium;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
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
 * The yard's monitoring station for the crude unit (brief 21, section 3): a Control station and a display wall of 7 by 4 panels,
 * cabled to the plant's data network; sensors fitted on the plant, read only; no controller, no loop, no handle write on the
 * plant. The station, the wall and the sensors come at the build, before the plant's start takes its first step: a flowmeter's
 * tap observes and changes no equation, but its fit queues its host again, so its island compiles once before the crude unit
 * runs, not in the middle of a running plant. The cable is laid once the sockets bind, whether or not the plant's start
 * runs: the start's own cables ({@code PlantBuilder.lay}) run through free cells and join a data cable they meet, and the
 * cells where its motors' power cables end are kept free of this cable ({@link #startPowerEnds}), the one place a power cable
 * would replace it. Then the station's arrangement and trends are written and the wall paired.
 */
final class YardStation implements ControlYard.Job {
    /** Online ticks the station waits for its sockets to bind, then cables what is bound. */
    static final int PATIENCE = 600;
    /** The readings the log names, in order: the sensors' names (the log's; a sensor holds no name) and the column's and desalter's channels. */
    static final String CRUDE_FEED = "Crude feed", HEATER_OUTLET = "Heater outlet", COLUMN_TOP = "Column top", COLUMN_DP = "Column differential pressure",
            REFLUX_DRUM = "Reflux drum", DESALTER_INTERFACE = "Desalter interface", NAPHTHA = "Naphtha", KEROSENE = "Kerosene", DIESEL = "Diesel",
            GAS_OIL = "Gas oil", RESIDUE = "Residue";
    static final List<String> WALL = List.of(CRUDE_FEED, HEATER_OUTLET, COLUMN_TOP, COLUMN_DP, REFLUX_DRUM, DESALTER_INTERFACE, NAPHTHA, RESIDUE);
    static final List<String> TRENDS = List.of(CRUDE_FEED, HEATER_OUTLET, COLUMN_TOP);

    private enum Phase { PORTS, FACTS }

    final CrudeUnitPlant.Rig rig;
    final ControlYard.Layout layout;
    /** The cable's box: the plant's and the yard's. */
    final PlantBuilder site;
    final ControlPanelBlockEntity station;
    /** The readings found, by name, in the order fitted. */
    final Map<String, UUID> readings = new LinkedHashMap<>();
    private final List<BlockPos> hosts = new ArrayList<>();
    private Phase phase = Phase.PORTS;
    private boolean held;
    private int waited;
    /** Whether the station has cabled (its ports phase is over). */
    boolean cabled() {
        return phase == Phase.FACTS;
    }

    /** The sockets still unbound when the station cabled, by name (the log's); empty until then and where all bound. */
    final List<String> unbound = new ArrayList<>();

    private YardStation(CrudeUnitPlant.Rig rig, ControlYard.Layout layout, PlantBuilder site, ControlPanelBlockEntity station) {
        this.rig = rig;
        this.layout = layout;
        this.site = site;
        this.station = station;
    }

    /** The station and the wall placed beside the plant {@code rig} as {@code layout} says; the job that cables and sets them. */
    static YardStation build(CrudeUnitPlant.Rig rig, ControlYard.Layout layout) {
        var plant = rig.plant;
        var low = new BlockPos(Math.min(plant.low.getX(), layout.yard().x0()), plant.base.getY(), Math.min(plant.low.getZ(), layout.yard().z0()));
        var high = new BlockPos(Math.max(plant.high.getX(), layout.yard().x1()), Math.max(plant.high.getY(), layout.yard().y1()), Math.max(plant.high.getZ(), layout.yard().z1()));
        var spawn = layout.spawn();
        var site = new PlantBuilder(plant.level, spawn, low.subtract(spawn), high.subtract(spawn));
        // No cable over the spawn, the operator's spot or between the station and the wall above the floor (the operator's view;
        // the station's socket is on its back, so its cable leaves along the floor).
        for (int dy = 0; dy < 3; dy++) {
            site.reserved.add(spawn.above(dy));
            site.reserved.add(layout.operator().above(dy));
        }
        var ground = layout.wall().below(ControlYard.WALL_BASE);
        for (int c = -1; c <= ControlYard.WALL_COLUMNS; c++)
            for (int z = ground.getZ() + 1; z < layout.station().getZ(); z++)
                for (int dy = 1; dy < ControlYard.WALL_BASE + ControlYard.WALL_ROWS; dy++) site.reserved.add(new BlockPos(ground.getX() + c, ground.getY() + dy, z));
        var station = YardKit.panel(site, layout.station(), Direction.SOUTH, true);
        YardKit.wall(site, layout.wall(), ControlYard.WALL_COLUMNS, ControlYard.WALL_ROWS, Direction.SOUTH);
        var job = new YardStation(rig, layout, site, station);
        job.fit();
        return job;
    }

    @Override
    public String name() {
        return "monitoring station";
    }

    @Override
    public boolean step() {
        switch (phase) {
            case PORTS -> {
                if (!held) {
                    // Held while the station cables, whatever the plant's start does: its units bind their sockets on load.
                    ControlYard.keep(rig.plant.level, rig.plant.chunks());
                    ControlYard.keep(rig.plant.level, layout.chunks());
                    held = true;
                }
                var ports = ports();
                var ends = startPowerEnds();
                boolean all = ports.stream().allMatch(p -> p != null) && ends.stream().allMatch(e -> e != null);
                if (!all && waited++ < PATIENCE) return false;
                for (var end : ends) if (end != null) site.reserved.add(end);
                var bound = YardKit.present(ports);
                if (bound.size() < ports.size()) {
                    var names = names();
                    for (int i = 0; i < ports.size(); i++) if (ports.get(i) == null) unbound.add(names.get(i));
                    IChemE.LOGGER.warn("control_yard station: {} of {} sockets bound after {} ticks; cabling those; unbound: {}", bound.size(), ports.size(), waited,
                            String.join(", ", unbound));
                }
                YardKit.cable(site, bound, "monitoring");
                phase = Phase.FACTS;
                return false;
            }
            case FACTS -> {
                var wall = YardKit.wallRecord(site, layout.wall());
                if (wall == null) {
                    if (waited++ < 2 * PATIENCE) return false;
                    throw new IllegalStateException("The main wall formed no wall at " + layout.wall().toShortString());
                }
                facts(wall);
                return true;
            }
        }
        return true;
    }

    /**
     * The cells where the plant's start ends its motors' power cables ({@link CrudeUnitPlant.Rig#motorsWired}: each motor's
     * power socket), null where not yet bound; empty where the start lays none. A power cable laid into a cell holding this
     * data cable would replace it; the start's data cable joins it ({@code PlantBuilder.lay}).
     */
    private List<@Nullable BlockPos> startPowerEnds() {
        var out = new ArrayList<@Nullable BlockPos>();
        if (rig.motorSources.isEmpty()) return out;
        for (var motor : rig.motors) {
            var port = PlantBuilder.port(rig.plant, motor.origin(), CableMedium.POWER);
            out.add(port == null ? null : port.cell());
        }
        return out;
    }

    /** The sensors of section 3 fitted where a mount takes them, at the build (the channels are found on their sockets later). */
    private void fit() {
        var plant = rig.plant;
        fit(CRUDE_FEED, straight(rig.routes.get(CrudeUnitPlant.preheat(0)), true), Sensor.Kind.FLOW);
        fit(HEATER_OUTLET, straight(rig.routes.get(CrudeUnitPlant.CHARGE), false), Sensor.Kind.TEMPERATURE);
        fit(COLUMN_TOP, straight(rig.routes.get("overhead"), true), Sensor.Kind.PRESSURE);
        fit(REFLUX_DRUM, plant.drum == null ? null : plant.drum.controller(), Sensor.Kind.LEVEL);
        fit(NAPHTHA, beside(rig.ends.get("distillate")), Sensor.Kind.FLOW);
        fit(KEROSENE, beside(rig.ends.get("draw1")), Sensor.Kind.FLOW);
        fit(DIESEL, beside(rig.ends.get("draw2")), Sensor.Kind.FLOW);
        fit(GAS_OIL, beside(rig.ends.get("draw3")), Sensor.Kind.FLOW);
        fit(RESIDUE, beside(rig.ends.get(CrudeUnitPlant.RESIDUE)), Sensor.Kind.FLOW);
    }

    private void fit(String name, @Nullable BlockPos host, Sensor.Kind kind) {
        if (host == null) {
            IChemE.LOGGER.warn("control_yard sensor={}: no place for it on the plant", name);
            return;
        }
        var id = YardKit.fit(rig.plant, host, kind, name);
        if (id == null) return;
        readings.put(name, id);
        hosts.add(host);
    }

    /**
     * The plant's sockets the station cables: the station's and the wall's, every unit's that has one ({@link #units()}), and
     * the fitted sensors' pipes; null where none is bound yet.
     */
    private List<@Nullable DataPort> ports() {
        var plant = rig.plant;
        var out = new ArrayList<@Nullable DataPort>();
        out.add(station.dataPort());
        out.add(YardKit.port(site, layout.wall()));
        // A unit's port by its structure's origin among the bound ports: the origin (its box's corner) need hold no shell cell
        // (a round shell's, a motor's), so the block entity there is not asked.
        for (var unit : units()) out.add(PlantBuilder.port(plant, unit.origin(), CableMedium.DATA));
        for (var host : hosts) out.add(YardKit.port(plant, host));
        return out;
    }

    /** Each of {@link #ports()}' sockets named for the log: the station, the wall, a unit's kind and origin, a sensor's pipe. */
    private List<String> names() {
        var out = new ArrayList<String>();
        out.add("station");
        out.add("wall");
        for (var unit : units()) out.add(unit.shape().kind().name().toLowerCase(java.util.Locale.ROOT) + " at " + unit.origin().toShortString());
        for (var host : hosts) out.add("sensor pipe at " + host.toShortString());
        return out;
    }

    /**
     * The column, then every other unit of the plant in the order placed whose shape has a data socket (owner, 2026-12-11:
     * "Data cable should connect to all equipment in the test world"): the heaters, exchangers, coolers and condensers, the
     * desalter, the pumps and their motors, the boilers and the cooling tower. A drum the built column holds has no socket
     * of its own ({@code ControlHosts}: the column's carries its readings); a sensor fitted on it brings its connector, which
     * {@link #ports()} cables as the sensor's.
     */
    List<Vessel> units() {
        var plant = rig.plant;
        var out = new ArrayList<Vessel>();
        if (plant.column != null) out.add(plant.column);
        for (var v : plant.structures) {
            if (v == plant.column || ShapeRasterizer.services(v.shape()).data() == null) continue;
            if (v.shape().kind() == EquipmentShape.Kind.DRUM && AssemblyService.columnHolds(plant.level, v.origin())) continue;
            out.add(v);
        }
        return out;
    }

    private void facts(UUID wall) {
        var world = site.world;
        var column = PlantBuilder.port(rig.plant, rig.plant.column.origin(), CableMedium.DATA);
        if (column != null) readings.put(COLUMN_DP, YardKit.builtIn(column, "differential_pressure"));
        var desalter = rig.desalter == null ? null : PlantBuilder.port(rig.plant, rig.desalter.origin(), CableMedium.DATA);
        if (desalter != null) readings.put(DESALTER_INTERFACE, YardKit.builtIn(desalter, "interface"));
        var places = arrangement(rig);
        YardKit.console(site, station.identity(), pick(TRENDS), places, streamNames());
        YardKit.pairWall(world, wall, station.identity());
        var named = new ArrayList<String>();
        for (var name : WALL) named.add(name + "=" + (readings.containsKey(name) ? readings.get(name) : "none"));
        IChemE.LOGGER.info("control_yard station={} wall={} readings {}", station.identity(), wall, String.join(", ", named));
    }

    private Map<BlockPos, String> streamNames() {
        var names = new LinkedHashMap<BlockPos, String>();
        rig.ends.forEach((line, at) -> names.put(at, switch (line) {
            case "feed", CrudeUnitPlant.CRUDE -> CRUDE_FEED;
            case "distillate" -> NAPHTHA;
            case "draw1" -> KEROSENE;
            case "draw2" -> DIESEL;
            case "draw3" -> GAS_OIL;
            case "offgas" -> "Offgas";
            case "water" -> "Overhead water";
            case "steam1" -> "Stripping steam";
            case "fuel startup" -> "Startup fuel gas";
            case CrudeUnitPlant.RESIDUE -> RESIDUE;
            case CrudeUnitPlant.WASH_WATER -> "Wash water";
            case CrudeUnitPlant.BRINE -> "Brine";
            default -> {
                if (line.startsWith("steam")) yield "Stripping steam " + line.substring("steam".length());
                if (line.startsWith("fuel")) yield "Fuel gas " + line.substring("fuel".length());
                yield YardKit.lineLabel(line);
            }
        }));
        rig.utilities.forEach((at, line) -> names.put(at,
                YardKit.lineLabel(line) + (rig.sinks.contains(at) ? " return" : " supply")));
        if (rig.residueExchanger != null && rig.ends.containsKey(CrudeUnitPlant.RESIDUE)) {
            var outlet = EquipmentShape.Role.SHELL_OUTLET;
            var valve = PlantBuilder.front(rig.residueExchanger, outlet).relative(PlantBuilder.out(rig.residueExchanger, outlet));
            // The standalone rundown valve is off the data bus, so the visible shell line ends there.
            if (rig.plant.valves.containsKey(valve)) names.put(valve, RESIDUE);
        }
        return names;
    }

    private List<UUID> pick(List<String> names) {
        var out = new ArrayList<UUID>();
        for (var n : names) if (readings.containsKey(n)) out.add(readings.get(n));
        return out;
    }

    /**
     * A plain pipe of the laid paths {@code paths} (the first): the first straight one two or more cells from its start, or
     * ({@code first} false) the last straight one before its end; null where there is none.
     */
    @Nullable BlockPos straight(@Nullable List<List<BlockPos>> paths, boolean first) {
        if (paths == null || paths.isEmpty()) return null;
        var path = paths.getFirst();
        if (first) {
            for (int i = 2; i < path.size() - 1; i++) if (PlantBuilder.straight(path, i) && plain(path.get(i))) return path.get(i);
        } else {
            for (int i = path.size() - 2; i >= 1; i--) if (PlantBuilder.straight(path, i) && plain(path.get(i))) return path.get(i);
        }
        return null;
    }

    /** The plain pipe beside the boundary end {@code end} (a void's or a generator's line), or null. */
    @Nullable BlockPos beside(@Nullable BlockPos end) {
        if (end == null) return null;
        for (var d : Direction.values()) {
            var at = end.relative(d);
            if (rig.plant.devices.contains(at) && plain(at)) return at;
        }
        return null;
    }

    /** Whether {@code at} is a pipe with no valve and two neighbours on its line (no tee). */
    private boolean plain(BlockPos at) {
        var level = rig.plant.level;
        var state = level.getBlockState(at);
        if (!state.is(ModBlocks.FLUID_PIPE.get()) || state.getValue(FluidDeviceBlock.PRESSURE_CONTROL)) return false;
        int joined = 0;
        for (var d : Direction.values()) if (state.getValue(FluidDeviceBlock.connection(d))) joined++;
        return joined == 2;
    }

    /** The generated console's process arrangement, in design pixels. Folded column members retain their underlying places. */
    static Map<String, ControlFacts.Place> arrangement(CrudeUnitPlant.Rig rig) {
        var units = new ArrayList<BlockPos>();
        for (var v : rig.plant.structures) units.add(v.origin());
        var places = YardKit.arrange(YardKit.plan(units, Map.of()));
        if (rig.heaters.isEmpty() || rig.plant.column == null) return places;
        // The crude enters at the upper left. Keep the startup heater and wash branch with the desalter
        // between the pumparound connections. The bottoms exchanger and parallel charge heaters sit below.
        place(places, rig.plant.column, 420, 14);
        place(places, rig.chargePump, 210, 112);
        place(places, rig.startupHeater, 56, 105);
        place(places, rig.desalter, 196, 224);
        place(places, rig.washPump, 70, 238);
        place(places, rig.residueExchanger, 112, 350);
        for (int i = 0; i < rig.heaters.size(); i++) place(places, rig.heaters.get(i), 266, 280 + i * 98);
        // The utilities beside what they serve (batch 2026-12-12-dcs-boiler-lines; the owner: "placed close to the column"):
        // the boilers staggered under the column's draws, right of its bottoms line, their header under the column to its
        // steam inlet (the header's mixer, at the mean of the column's and the boilers' places, then stands clear of their
        // pills); the cooling tower and its circulation pump on the row above the column's condenser.
        for (int i = 0; i < rig.boilers.size(); i++) place(places, rig.boilers.get(i), i == 0 ? 868 : 700, 392 + i * 98);
        place(places, rig.tower, 238, -14);
        place(places, rig.cwPump, 336, 0);
        return places;
    }

    private static void place(Map<String, ControlFacts.Place> places, @Nullable Vessel unit, int x, int y) {
        if (unit != null) places.put(YardKit.key(unit.origin()), new ControlFacts.Place(x, y));
    }
}
