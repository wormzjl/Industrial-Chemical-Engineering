package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.client.gui.control.ProgramDraft;
import com.wormzjl.icheme.client.gui.control.ProgramTemplates;
import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.runtime.control.ControlSettings;
import com.wormzjl.icheme.runtime.control.ValveSignal;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block.Compare;
import com.wormzjl.icheme.science.control.Block.Constant;
import com.wormzjl.icheme.science.control.Block.Handle;
import com.wormzjl.icheme.science.control.Block.Latch;
import com.wormzjl.icheme.science.control.Block.Not;
import com.wormzjl.icheme.science.control.Block.Or;
import com.wormzjl.icheme.science.control.Block.Tag;
import com.wormzjl.icheme.science.control.Block.Timer;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Wire;
import com.wormzjl.icheme.science.equipment.CableMedium;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ReactorLayout;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.reactor.ReactorDesign;
import com.wormzjl.icheme.world.item.CatalystItem;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * The pieces a hydroprocessing unit's plant is built from (batch 2026-12-23-test-world-hydroprocessing, P4r), each unit's own
 * layout in a class of its own ({@link HydroDieselRig}). The pieces take their sizes from a unit's {@link HydroUnit.Sized} by tag
 * and name no unit.
 *
 * <p>A layout goes in three passes, so a line laid early never walls in a later one:
 * <ol>
 * <li>the units: {@link #exchanger}, {@link #drum}, {@link #pump}, {@link #compressor}, {@link #heater}, {@link #cooler},
 *     {@link #reactor}. Each keeps its own box clear of lines, an exchanger the space its tube bundle is drawn into too;
 * <li>the leads: {@link #lead} takes a nozzle's straight run, and where the nozzle looks down under its unit the way out
 *     from under it; {@link #edge} the straight run off a generator or a void at the unit's edge. A lead's cells are held;
 * <li>the lines: {@link #line} from lead to lead, {@link #tee} from a lead onto a line, each laid at its bore as the pipe
 *     laying tool lays it, so two lines may pass side by side.
 * </ol>
 * Then the valves ({@link #valve}) and, once they stand, their meters, probes, cables and settings ({@link #fitted}).
 */
public class HydroUnitRig {
    /** What works a valve. */
    public enum Duty {
        /** Its own flowmeter, on a set flow, kg/s; shut until {@link #flow} sets one. */
        FLOW,
        /** Its own pressure probe, on the pressure it holds upstream, Pa. */
        PRESSURE,
        /** Its own controller on a drum's body level, by {@link #level}; shut until then. */
        LEVEL,
        /** An automated shutoff valve, by a program or by hand. */
        SHUTOFF
    }

    /** The straight pipes a nozzle or a boundary's line runs before its first bend, at the least. */
    static final int RUN = 2;

    /** A line's end: its pipes from what it meets, {@code meets}, outward. */
    public record Lead(BlockPos meets, List<BlockPos> cells) {
        public Lead {
            cells = List.copyOf(cells);
        }
    }

    /** A valve of the plant: where it stands, its outlet's side, what works it, its set at the start (kg/s or Pa; 0: shut). */
    public record Valve(BlockPos at, Direction outlet, Duty duty, double set) {
    }

    /** A drum level's loop: the valve that works it, its set, percent of the height; {@code boot}: the water's in its boot, percent of the boot's depth. */
    private record Level(String drum, String valve, double percent, boolean boot) {
        String reading() {
            return drum + (boot ? " boot" : " level");
        }
    }

    /** A drum level's loop on the plant's column: the column takes the feed that holds the drum's level, percent of the height, from a controller box. */
    private record FeedLevel(String drum, double percent, BlockPos box) {
    }

    /** A drum level's loop on a pump behind it: the pump's drive passes the flow that holds the drum's level, percent of the height, from a controller box. */
    private record DriveLevel(String drum, String pump, double percent, BlockPos box) {
    }

    /** A cascade: the temperature read on the pipe {@code probe} sets the flow of valve {@code valve}, 0 to {@code most} kg/s, more flow for a higher temperature; from a controller box. */
    private record Cascade(String valve, BlockPos probe, double kelvin, double most, boolean warms, BlockPos box) {
        String reading() {
            return valve + " temperature";
        }
    }

    /**
     * A trip: automated shutoff valve {@code shutoff} shuts for good once the flow read on the pipe {@code meter} falls under {@code low}, kg/s, while it is armed; from a controller box called
     * {@code title}. With a fired heater {@code heater} it holds that coil at {@code outlet}, K, and puts it out too.
     */
    private record Trip(String title, String shutoff, BlockPos meter, double low, BlockPos box, @Nullable String heater, java.util.function.DoubleSupplier outlet) {
        String reading() {
            return shutoff + " flow";
        }
    }

    /** An interlock: pump {@code pump} runs only while the pipe {@code meter} passes enough; from a controller box called {@code title}. */
    private record Interlock(String title, String pump, BlockPos meter, BlockPos box) {
        String reading() {
            return pump + "'s interlock flow";
        }
    }

    /** A gas loop's make-up: valve {@code valve} by drum {@code drum}'s pressure and what compressor {@code compressor} takes, read on the pipe {@code meter} of its suction; from a controller box. */
    private record Refill(String valve, String drum, String compressor, BlockPos meter, BlockPos box) {
        String pressure() {
            return drum + " pressure";
        }

        String flow() {
            return compressor + " flow";
        }
    }

    public final PlantBuilder plant;
    /** The column rig whose helpers the pieces share: power, drives, heaters, supplies. A unit with a column lays it on the same rig. */
    public final CrudeUnitPlant.Rig tools;
    public final HydroUnit.Sized sized;
    public final Map<String, Vessel> units = new LinkedHashMap<>(), motors = new LinkedHashMap<>();
    public final Map<String, List<BlockPos>> lines = new LinkedHashMap<>();
    public final Map<String, Double> bores = new LinkedHashMap<>();
    public final Map<String, Valve> valves = new LinkedHashMap<>();
    /** Each generator and void at the unit's edge by its stream. */
    public final Map<String, BlockPos> ends = new LinkedHashMap<>();
    /** Each reading by what it reads: a valve's own, a drum's level. */
    public final Map<String, UUID> readings = new LinkedHashMap<>();
    private final List<Level> levels = new ArrayList<>();
    private final List<FeedLevel> feeds = new ArrayList<>();
    private final List<DriveLevel> driveLevels = new ArrayList<>();
    private final List<Cascade> cascades = new ArrayList<>();
    private final List<Trip> trips = new ArrayList<>();
    private final List<Interlock> interlocks = new ArrayList<>();
    private final List<Refill> refills = new ArrayList<>();
    /** By the make-up's valve, what its program works with, once switched on. */
    private final Map<String, ControlExamples.Makeup> makeups = new LinkedHashMap<>();
    private final Set<BlockPos> held = new HashSet<>();

    public HydroUnitRig(PlantBuilder plant, CrudeUnitPlant.Rig tools, HydroUnit.Sized sized) {
        this.plant = plant;
        this.tools = tools;
        this.sized = sized;
        plant.bendCost = CrudeUnitPlant.BEND_COST;
    }

    // ---- the units -------------------------------------------------------------------------------------------------------

    /** {@code shape} at the offset ({@code x}, {@code y}, {@code z}) from the plant's base, of stainless steel, its box clear of the lines. */
    public Vessel place(String tag, EquipmentShape shape, int x, int y, int z) {
        return place(tag, shape, null, x, y, z);
    }

    private Vessel place(String tag, EquipmentShape shape, @Nullable ReactorDesign design, int x, int y, int z) {
        var vessel = plant.place(shape.withMaterial(Metallurgy.STAINLESS_STEEL), design, x, y, z);
        units.put(tag, vessel);
        int[] e = body(shape);
        plant.keep(vessel.origin().offset(e[0], -y, e[4]), vessel.origin().offset(e[1], e[3], e[5]));
        // Where its data cable comes to its socket.
        for (var at : CrudeUnitPlant.Rig.dataLead(vessel)) {
            held.add(at);
            plant.kept.add(at);
        }
        IChemE.LOGGER.info("hydro_unit_rig {} {} at {} box x {}..{} y {}..{} z {}..{}", tag, CrudeUnitPlant.describe(shape), new BlockPos(x, y, z).toShortString(), x + e[0], x + e[1], y + e[2], y + e[3], z + e[4], z + e[5]);
        return vessel;
    }

    /** The box of {@code shape}'s own cells, its nozzles' pipes left out: {min x, max x, min y, max y, min z, max z}. */
    static int[] body(EquipmentShape shape) {
        int[] e = {Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE};
        var layout = ShapeRasterizer.layout(shape);
        var cells = new ArrayList<>(layout.shell());
        cells.addAll(layout.interior());
        for (var c : cells) {
            int[] at = {c.x(), c.y(), c.z()};
            for (int k = 0; k < 3; k++) {
                e[2 * k] = Math.min(e[2 * k], at[k]);
                e[2 * k + 1] = Math.max(e[2 * k + 1], at[k]);
            }
        }
        return e;
    }

    /** An exchanger with its channel to {@code channel}, high enough that a line leaves its bottom nozzles straight down; beyond its channel the ground its bundle is drawn over stays clear. */
    public Vessel exchanger(String tag, Heading channel, int x, int z) {
        var built = sized.shape(tag);
        int length = (int) Math.round(built.tangentLength());
        var shape = EquipmentShape.designed(built.kind(), built.diameter(), length, channel, built.support() + RUN, built.bank()).withExchangerType(built.exchangerType());
        var vessel = place(tag, shape, x, 0, z);
        int[] e = body(shape);
        var way = Direction.valueOf(channel.name());
        // The bundle comes out at the shell's height, between the tube side's two lines.
        var low = vessel.origin().offset(e[0], shape.support(), e[4]);
        var high = vessel.origin().offset(e[1], e[3] - 1, e[5]);
        plant.keep(low.relative(way, length), high.relative(way, length));
        return vessel;
    }

    /** A lying drum with its head to {@code head} on saddles {@code support} m high: its inlet, gas outlet and oil outlet, and its boot's drain where the size has a boot. */
    public Vessel drum(String tag, Heading head, int support, int x, int z) {
        var built = sized.shape(tag);
        boolean boot = built.boot();
        double d = built.diameter(), length = built.tangentLength();
        return place(tag, EquipmentShape.drum(d, length, EquipmentShape.Orientation.HORIZONTAL, head, support,
                EquipmentShape.defaultConnections(d, length, EquipmentShape.Orientation.HORIZONTAL, support, boot), boot), x, 0, z);
    }

    /** A standing drum on a skirt {@code support} m high: its inlet high on its left as {@code head} looks, its gas outlet on top, its oil outlet at its foot to {@code head}. */
    public Vessel standing(String tag, Heading head, int support, int x, int z) {
        var built = sized.shape(tag);
        double d = built.diameter(), length = built.tangentLength();
        return place(tag, EquipmentShape.drum(d, length, EquipmentShape.Orientation.VERTICAL, head, support,
                EquipmentShape.defaultConnections(d, length, EquipmentShape.Orientation.VERTICAL, support, false)), x, 0, z);
    }

    /** A pump at its duty with a motor on FE beyond its coupling, rated for it ({@link PlantBuilder#motor(Vessel)}). */
    public Vessel pump(String tag, Heading front, int x, int z) {
        var vessel = place(tag, sized.shape(tag).withFront(front), x, 0, z);
        motor(tag, plant.motor(vessel));
        return vessel;
    }

    /** A compressor frame with a motor on FE of {@code kilowatts} beyond its coupling, of the frame's speed {@code speed}, rpm. */
    public Vessel compressor(String tag, Heading front, double kilowatts, double speed, int x, int z) {
        var vessel = place(tag, sized.shape(tag).withFront(front), x, 0, z);
        motor(tag, plant.motor(vessel, kilowatts, speed > 2000 ? 2 : speed > 1200 ? 4 : speed > 900 ? 6 : 8, speed));
        return vessel;
    }

    private void motor(String tag, Vessel motor) {
        motors.put(tag, motor);
        plant.plinth(motor);
        int[] e = body(motor.shape());
        plant.keep(motor.origin().offset(e[0] - 1, plant.base.getY() - motor.origin().getY(), e[4] - 1), motor.origin().offset(e[1] + 1, e[3] + 1, e[5] + 1));
    }

    /** A fired heater; its fuel line's bore is the sizes' ({@link HydroUnit.Fire}). */
    public Vessel heater(String tag, Heading front, int x, int z) {
        return place(tag, sized.shape(tag).withFront(front), x, 0, z);
    }

    /** An air cooler with its bundle {@code support} m up: a condenser over the drum its condensate runs down to. */
    public Vessel cooler(String tag, Heading front, int support, int x, int z) {
        var built = sized.shape(tag);
        return place(tag, EquipmentShape.designed(built.kind(), built.diameter(), built.tangentLength(), front, support, built.bank()), x, 0, z);
    }

    /** An air cooler. */
    public Vessel cooler(String tag, Heading front, int x, int z) {
        return place(tag, sized.shape(tag).withFront(front), x, 0, z);
    }

    /** A gas purifier: an adsorber set, its feed and product headers' ends to {@code front}, its off gas behind. */
    public Vessel purifier(String tag, Heading front, int x, int z) {
        return place(tag, sized.shape(tag).withFront(front), x, 0, z);
    }

    /** A trickle bed with its design's sets; its catalyst goes in later. */
    public Vessel reactor(String tag, ReactorDesign design, Heading front, int x, int z) {
        return place(tag, ReactorLayout.shape(design, front, ReactorLayout.leastSupport(design), 0), design, x, 0, z);
    }

    /** The power of the motors, the heaters' burners and the coolers' fans: each a source beside its terminal box, or nearby on a cable. */
    public void powered(String... tags) {
        for (var motor : motors.values()) tools.cabled(motor);
        for (var tag : tags) tools.power(unit(tag));
    }

    public Vessel unit(String tag) {
        var vessel = units.get(tag);
        if (vessel == null) throw new IllegalArgumentException("No " + tag + ": " + units.keySet());
        return vessel;
    }

    // ---- the leads -------------------------------------------------------------------------------------------------------

    /**
     * The run out of {@code tag}'s nozzle {@code role}: {@link #RUN} pipes straight, then, where {@code turns} name a way, that
     * way until it is clear of the unit's box.
     */
    public Lead lead(String tag, Role role, Direction... turns) {
        return lead(unit(tag), role, turns);
    }

    Lead lead(Vessel vessel, Role role, Direction... turns) {
        var out = CrudeUnitPlant.out(vessel, role, 0);
        var at = CrudeUnitPlant.front(vessel, role, 0);
        var meets = at.relative(out.getOpposite());
        var cells = new ArrayList<BlockPos>();
        for (int k = 0; k < RUN; k++) cells.add(at.relative(out, k));
        for (var turn : turns) {
            var last = cells.getLast();
            do cells.add(last = last.relative(turn)); while (plant.kept.contains(last));
        }
        return hold(new Lead(meets, cells), vessel.shape().kind() + " " + role);
    }

    /** The run off the boundary block {@code end} (a generator or a void) at the offset ({@code x}, {@code y}, {@code z}), {@code way} into the unit, {@code pipes} long. */
    public Lead edge(String stream, BlockState end, int x, int y, int z, Direction way, int pipes) {
        var at = plant.base.offset(x, y, z);
        if (!plant.level.getBlockState(at).isAir()) throw new IllegalStateException("No room for " + stream + "'s end at " + at.toShortString());
        plant.level.setBlock(at, end, Block.UPDATE_ALL);
        plant.devices.add(at);
        ends.put(stream, at);
        var cells = new ArrayList<BlockPos>();
        for (int k = 1; k <= pipes; k++) cells.add(at.relative(way, k));
        return hold(new Lead(at, cells), stream);
    }

    private Lead hold(Lead lead, String what) {
        for (var at : lead.cells()) {
            if (!plant.inside(at) || !plant.level.getBlockState(at).isAir() || held.contains(at)) throw new IllegalStateException("The run out of " + what + " is blocked at " + at.subtract(plant.base).toShortString() + " from the base");
            held.add(at);
            plant.reserved.add(at);
        }
        return lead;
    }

    /** The feed line a column's rig left open ({@link CrudeUnitPlant.Rig#feedLine}), as an end to lay to. */
    Lead open(BlockPos last, Direction out) {
        plant.reserved.remove(last.relative(out));
        plant.reserved.remove(last);
        return hold(new Lead(last.relative(out.getOpposite()), List.of(last, last.relative(out))), "the open feed line");
    }

    static BlockState generator() {
        return ModBlocks.FLUID_GENERATOR.get().defaultBlockState();
    }

    static BlockState sink() {
        return ModBlocks.FLUID_VOID.get().defaultBlockState();
    }

    // ---- the lines -------------------------------------------------------------------------------------------------------

    /** The line {@code name} from {@code from} to {@code to} at bore {@code bore}, m. */
    public void line(String name, Lead from, Lead to, double bore) {
        var joins = new HashSet<>(from.cells());
        joins.addAll(to.cells());
        joins.add(from.meets());
        joins.add(to.meets());
        lay(name, between(name, from.cells().getLast(), to.cells().getLast(), joins, from, to), from.meets(), to.meets(), bore);
    }

    /** {@code from}'s cells, the route from its last to {@code to}'s last, and {@code to}'s cells back. */
    private List<BlockPos> between(String name, BlockPos a, BlockPos b, Set<BlockPos> joins, Lead from, Lead to) {
        List<BlockPos> route;
        try {
            route = plant.path(a, b, joins, true);
        } catch (IllegalStateException none) {
            throw new IllegalStateException(name + ": no route from " + a.subtract(plant.base).toShortString() + " to " + b.subtract(plant.base).toShortString() + " from the base");
        }
        var cells = new ArrayList<>(from.cells().subList(0, from.cells().size() - 1));
        cells.addAll(route);
        var back = new ArrayList<>(to.cells().subList(0, to.cells().size() - 1));
        Collections.reverse(back);
        cells.addAll(back);
        if (new HashSet<>(cells).size() != cells.size()) throw new IllegalStateException(name + " crosses its own run");
        return cells;
    }

    private void lay(String name, List<BlockPos> cells, BlockPos before, BlockPos after, double bore) {
        for (var at : cells) if (tools.largest(at) < bore) throw new IllegalStateException(name + " at " + bore + " m is over its nozzle's " + tools.largest(at));
        plant.lay(cells, before, after, bore);
        lines.put(name, List.copyOf(cells));
        bores.put(name, bore);
        int bends = 0;
        for (int i = 1; i < cells.size() - 1; i++) if (!PlantBuilder.straight(cells, i)) bends++;
        IChemE.LOGGER.info("hydro_unit_rig line=\"{}\" bore={} pipes={} bends={} from {} to {}", name, bore, cells.size(), bends, cells.getFirst().subtract(plant.base).toShortString(), cells.getLast().subtract(plant.base).toShortString());
    }

    /**
     * The line {@code name} from {@code from} onto the line {@code host}, a tee: on the straight pipe nearest the host's start
     * ({@code first}) or its end that a route reaches, clear of its bends, its valves and its nozzles' runs. The order of a line's
     * tees is the order its stream meets them in.
     */
    public void tee(String name, Lead from, String host, boolean first, double bore) {
        var path = lines.get(host);
        for (int k = RUN; k < path.size() - RUN; k++) {
            int i = first ? k : path.size() - 1 - k;
            if (!clear(path, i)) continue;
            var at = path.get(i);
            var along = PlantBuilder.toward(at, path.get(i + 1)).getAxis();
            for (var side : Direction.values()) {
                var t = at.relative(side);
                if (side.getAxis() == along || !plant.free(t, PlantBuilder.around(at))) continue;
                var joins = new HashSet<>(from.cells());
                joins.add(from.meets());
                joins.add(at);
                List<BlockPos> route;
                try {
                    route = plant.path(from.cells().getLast(), t, joins, true);
                } catch (IllegalStateException none) {
                    continue;
                }
                var cells = new ArrayList<>(from.cells().subList(0, from.cells().size() - 1));
                cells.addAll(route);
                lay(name, cells, from.meets(), at, bore);
                // A line to a void runs from the host: its stream's order.
                if (plant.level.getBlockState(from.meets()).is(ModBlocks.FLUID_VOID.get())) lines.put(name, cells.reversed());
                tees.add(at);
                return;
            }
        }
        throw new IllegalStateException("No tee for " + name + " on " + host);
    }

    private final Set<BlockPos> tees = new HashSet<>();

    /** Whether pipe {@code i} of {@code path} is straight, no nozzle's run, and it and its neighbours carry no valve and no tee. */
    private boolean clear(List<BlockPos> path, int i) {
        if (i < 1 || i > path.size() - 2 || !PlantBuilder.straight(path, i)) return false;
        for (int k = i - 1; k <= i + 1; k++) {
            var at = path.get(k);
            if (tees.contains(at) || valves.values().stream().anyMatch(v -> v.at().equals(at))) return false;
        }
        return true;
    }

    /**
     * A bypass round one side of exchanger {@code tag}: a line {@code name} of bore {@code bore} from its inlet's line onto its
     * outlet's, with a metered valve on it, shut until {@link #flow} sets it. The two lines stand already.
     */
    public void bypass(String name, String inlet, String outlet, double bore) {
        valve(name, name, link(name, inlet, outlet, bore), Duty.FLOW, 0);
    }

    /**
     * An exchanger's bypass that stands open, {@code name} from {@code inlet} to {@code outlet} as {@link #bypass}, with the metered valve {@code valve} in the
     * exchanger's own leg behind the tee: shut, all goes round; open, the two legs' drops share the stream. For an exchanger that needs little of its stream:
     * a valve in the bypass can send no more round than an open line takes beside the exchanger. The valve stands {@code back} pipes or more from the exchanger.
     */
    public void throttled(String valve, String name, String inlet, String outlet, double bore, int back) {
        var path = lines.get(inlet);
        int i = path.size() - 1 - back;
        while (i > RUN && (!clear(path, i) || !open(path, i))) i--;
        valve(valve, inlet, path.get(i), Duty.FLOW, 0);
        link(name, inlet, outlet, bore, i - 2);
    }

    /** A line {@code name} of bore {@code bore} from the line {@code inlet}, near its end, onto the line {@code outlet}, near its start; both stand already. Its second pipe, straight and free for a valve. */
    public BlockPos link(String name, String inlet, String outlet, double bore) {
        return link(name, inlet, outlet, bore, Integer.MAX_VALUE);
    }

    /** The same, its tee no later than the pipe {@code last} of the inlet's line. */
    private BlockPos link(String name, String inlet, String outlet, double bore, int last) {
        var from = lines.get(inlet);
        for (int i = Math.min(last, from.size() - 1 - RUN); i >= RUN; i--) {
            if (!clear(from, i)) continue;
            var at = from.get(i);
            var along = PlantBuilder.toward(at, from.get(i + 1)).getAxis();
            for (var side : Direction.values()) {
                if (side.getAxis() == along) continue;
                var cells = new ArrayList<BlockPos>();
                boolean free = true;
                for (int k = 1; k <= 3 && free; k++) {
                    var cell = at.relative(side, k);
                    free = plant.free(cell, PlantBuilder.around(at.relative(side, k - 1), at.relative(side, k + 1))) && !plant.kept.contains(cell);
                    cells.add(cell);
                }
                if (!free) continue;
                try {
                    tee(name, new Lead(at, cells), outlet, true, bore);
                } catch (IllegalStateException none) {
                    continue;
                }
                tees.add(at);
                return at.relative(side, 2);
            }
        }
        throw new IllegalStateException("No line " + name + " from " + inlet + " to " + outlet);
    }

    // ---- the valves and their controls ----------------------------------------------------------------------------------

    /** Valve {@code name} on the line {@code line}, its outlet along the stream, on the clear pipe nearest the line's start ({@code first}) or its end, its nozzle's straight run left out. */
    public void valve(String name, String line, boolean first, Duty duty, double set) {
        var path = lines.get(line);
        for (int k = 1; k < path.size() - 1; k++) {
            int i = first ? k : path.size() - 1 - k;
            if (!clear(path, i) || !open(path, i)) continue;
            valve(name, line, path.get(i), duty, set);
            return;
        }
        throw new IllegalStateException("No straight pipe for " + name + " on " + line);
    }

    /** Whether a valve on pipe {@code i} of {@code path} can be reached: the cells beside it are free, where its probe and its data socket stand. */
    private boolean open(List<BlockPos> path, int i) {
        var at = path.get(i);
        for (var side : Direction.values()) {
            var beside = at.relative(side);
            if (beside.equals(path.get(i - 1)) || beside.equals(path.get(i + 1)) || side == Direction.DOWN && beside.getY() < plant.base.getY()) continue;
            if (!plant.level.getBlockState(beside).isAir() || plant.kept.contains(beside)) return false;
        }
        return true;
    }

    private void valve(String name, String line, BlockPos at, Duty duty, double set) {
        var path = lines.get(line);
        int i = path.indexOf(at);
        valves.put(name, new Valve(at, PlantBuilder.toward(at, path.get(i + 1)), duty, set));
    }

    /** Drum {@code drum}'s body level held at {@code percent} of its height by valve {@code valve} on its liquid's way out, shut below it. */
    public void level(String drum, String valve, double percent) {
        if (valves.get(valve).duty() != Duty.LEVEL) throw new IllegalArgumentException(valve + " is no level valve");
        levels.add(new Level(drum, valve, percent, false));
    }

    /** The water in drum {@code drum}'s boot held at {@code percent} of the boot's depth by valve {@code valve} on its drain, shut below it. */
    public void boot(String drum, String valve, double percent) {
        if (valves.get(valve).duty() != Duty.LEVEL) throw new IllegalArgumentException(valve + " is no level valve");
        levels.add(new Level(drum, valve, percent, true));
    }

    /**
     * Drum {@code drum}'s body level held at {@code percent} of its height by what the plant's column takes: a controller box at the
     * offset ({@code x}, 0, {@code z}), cabled to the drum and the column. On by {@link #feedLevels}, once the column takes feed.
     */
    public void feedLevel(String drum, double percent, int x, int z) {
        var at = plant.base.offset(x, 0, z);
        for (var d : Direction.values()) plant.reserved.add(at.relative(d));
        plant.reserved.add(at);
        feeds.add(new FeedLevel(drum, percent, at));
    }

    /** The loops of {@link #feedLevel}, on or off. */
    public void feedLevels(boolean on) {
        for (var l : feeds) {
            var box = (com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity) plant.level.getBlockEntity(l.box());
            var column = Objects.requireNonNull(socket(plant.column.origin()));
            YardKit.loop(plant.world, box.identity(), new ControlSettings(l.drum() + " level", on, readings.get(l.drum() + " level"), column.host(), Sensor.Unit.HEIGHT_PERCENT, l.percent(), ControlSettings.Action.OUTLET));
        }
    }

    private BlockPos box(int x, int z) {
        var at = plant.base.offset(x, 0, z);
        for (var d : Direction.values()) plant.reserved.add(at.relative(d));
        plant.reserved.add(at);
        return at;
    }

    /**
     * Drum {@code drum}'s body level held at {@code percent} of its height by the flow its pump {@code pump} takes: a controller box
     * at the offset ({@code x}, 0, {@code z}), cabled to the drum and the pump's drive. On by {@link #driveLevels}, once the drive runs.
     */
    public void driveLevel(String drum, String pump, double percent, int x, int z) {
        driveLevels.add(new DriveLevel(drum, pump, percent, box(x, z)));
    }

    /** The loops of {@link #driveLevel}, on or off. */
    public void driveLevels(boolean on) {
        for (var l : driveLevels) {
            var panel = (com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity) plant.level.getBlockEntity(l.box());
            var driver = plant.world.shafts().driverOf(tools.fluidId(unit(l.pump())));
            YardKit.loop(plant.world, panel.identity(), new ControlSettings(l.drum() + " level", on, readings.get(l.drum() + " level"), driver.id(), Sensor.Unit.HEIGHT_PERCENT, l.percent(), ControlSettings.Action.OUTLET));
        }
    }

    /**
     * Metered valve {@code valve} worked by a cascade: a temperature probe on the line {@code line}, on the clear pipe nearest its
     * start, is held at {@code kelvin} by the valve's flow, 0 to {@code most} kg/s; more flow lowers the temperature. A controller box
     * at the offset ({@code x}, 0, {@code z}). On by {@link #cascades}.
     */
    public void cascade(String valve, String line, double kelvin, double most, int x, int z) {
        cascade(valve, line, kelvin, most, false, x, z);
    }

    /** The same; {@code warms} where more flow raises the temperature, a valve in the exchanger's own leg ({@link #throttled}). */
    public void cascade(String valve, String line, double kelvin, double most, boolean warms, int x, int z) {
        if (valves.get(valve).duty() != Duty.FLOW) throw new IllegalArgumentException(valve + " has no meter");
        var path = lines.get(line);
        for (int i = 1; i < path.size() - 1; i++) {
            if (!clear(path, i) || !open(path, i)) continue;
            tees.add(path.get(i));
            cascades.add(new Cascade(valve, path.get(i), kelvin, most, warms, box(x, z)));
            return;
        }
        throw new IllegalStateException("No clear pipe for a probe on " + line);
    }

    /** The programs of {@link #cascade}, on or off. The control yard's cascade: its outer hold's set flow within the valve's range, its inner on the valve's own meter. */
    public void cascades(boolean on) {
        for (var c : cascades) {
            var panel = (com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity) plant.level.getBlockEntity(c.box());
            var draft = ProgramTemplates.of(ProgramTemplates.Template.CASCADE, Map.of("pv", readings.get(c.reading()), "flow", readings.get(c.valve())),
                    Map.of("out", ControlOutput.of(tools.id(valves.get(c.valve()).at()), ControlOutput.Kind.VALVE_MASS_FLOW)));
            draft = ControlExamples.hold(draft, "outer", 0, c.most(), c.warms() ? com.wormzjl.icheme.science.control.Block.Hold.Action.DIRECT : com.wormzjl.icheme.science.control.Block.Hold.Action.REVERSE);
            draft = ControlExamples.hold(draft, "inner", 0, c.most(), com.wormzjl.icheme.science.control.Block.Hold.Action.DIRECT);
            YardKit.program(plant.world, panel.identity(), ControlExamples.programFacts(ControlExamples.set(draft, "sp", c.kelvin()), on));
        }
    }

    /**
     * A trip on automated shutoff valve {@code shutoff}: a flowmeter on the line {@code line}, on the clear pipe nearest its end, shuts
     * the valve once it reads under {@code low}, kg/s. The valve stays shut until the trip is switched off and on again. A
     * controller box at the offset ({@code x}, 0, {@code z}), called {@code title}: what it guards, in words, for whoever finds the valve
     * shut. Off, the valve stands open; on by {@link #arm}.
     */
    public void trip(String title, String shutoff, String line, double low, int x, int z) {
        trip(title, shutoff, line, low, x, z, null, () -> 0);
    }

    /** {@link #trip} that also puts the fired heater {@code heater} out, which it holds at {@code outlet}, K, while it is armed ({@link ControlExamples#burnerTrip}). */
    public void trip(String title, String shutoff, String line, double low, int x, int z, @Nullable String heater, java.util.function.DoubleSupplier outlet) {
        if (title.length() > com.wormzjl.icheme.science.equipment.DeviceName.MAX) throw new IllegalArgumentException("A longer title than a box holds: " + title);
        if (valves.get(shutoff).duty() != Duty.SHUTOFF) throw new IllegalArgumentException(shutoff + " is no shutoff valve");
        var path = lines.get(line);
        for (int i = path.size() - 2; i >= 1; i--) {
            if (!clear(path, i) || !open(path, i)) continue;
            tees.add(path.get(i));
            trips.add(new Trip(title, shutoff, path.get(i), low, box(x, z), heater, outlet));
            return;
        }
        throw new IllegalStateException("No clear pipe for a flowmeter on " + line);
    }

    /** The radiant coil of fired heater {@code heater}. */
    private long coil(String heater) {
        var vessel = unit(heater);
        var sides = com.wormzjl.icheme.science.equipment.HeatSides.of(vessel.shape());
        var ids = com.wormzjl.icheme.world.level.block.EquipmentStructure.sideIdentities(plant.level, vessel);
        for (int i = 0; i < sides.size(); i++) if (sides.get(i).side() == com.wormzjl.icheme.science.equipment.HeatSides.Side.RADIANT) return ids[i];
        throw new IllegalArgumentException(heater + " has no radiant coil");
    }

    /** The trips of {@link #trip}, armed or not: an operator's switch, whose off also resets them. */
    public void arm(boolean on) {
        for (var t : trips) {
            var panel = (com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity) plant.level.getBlockEntity(t.box());
            // A flowmeter counts along its pipe as the pipe was laid: a stream the other way reads below zero.
            var reading = plant.world.instrumentPipeReading(tools.id(t.meter()));
            double low = reading != null && reading.massFlow() < 0 ? -t.low() : t.low();
            com.wormzjl.icheme.IChemE.LOGGER.info("hydro_unit_trip shutoff={} reads={} kg/s low={} armed={}", t.shutoff(), reading == null ? Double.NaN : reading.massFlow(), low, on);
            long valve = tools.id(valves.get(t.shutoff()).at());
            var draft = on && t.heater() != null ? ControlExamples.burnerTrip(readings.get(t.reading()), valve, low, coil(t.heater()), t.outlet().getAsDouble())
                    : ControlExamples.trip(readings.get(t.reading()), valve, low, on);
            YardKit.program(plant.world, panel.identity(), ControlExamples.programFacts(draft, true), t.title());
        }
    }

    /**
     * The process time a flow is short before its interlock stops the pump, three cycles of a reactor and its controller, and the time it stands again before the pump runs, s: a surge is none.
     * A flow that is gone stops the pump after one cycle of the controller: when the oil comes back at full rate the reactor's inlets give under half of their hydrogen for one cycle.
     */
    static final double INTERLOCK_SHORT = 60, INTERLOCK_STANDS = 120, INTERLOCK_GONE = 20;
    /**
     * The shares of its sheet's flow under which an interlock's flow is short, and gone. Short: U-300's start gives 0.947 of its hydrogen for some 1,000 ticks, while D-301 is
     * still warm, and at 0.95 the box took the oil off twice. Gone: a stopped compressor gives none at once, and no start or feed outage of U-300 or U-400 went under 0.8.
     */
    static final double INTERLOCK_SHORT_SHARE = .9, INTERLOCK_GONE_SHARE = .5;

    /**
     * An interlock on pump {@code pump}, a program saved in a controller box at the offset ({@code x}, 0, {@code z}) called {@code title}: it stops the pump's drive once
     * the line {@code line} has been short for {@link #INTERLOCK_SHORT} or gone for {@link #INTERLOCK_GONE}, and runs it again by itself once the flow has stood for
     * {@link #INTERLOCK_STANDS}. A flowmeter on the clear pipe nearest the line's start reads it. The flow the pump holds stays its drive's own set
     * ({@link #drive}). On by {@link #interlocked}; before, the drive runs as its own page has it.
     */
    public void interlock(String title, String pump, String line, int x, int z) {
        if (title.length() > com.wormzjl.icheme.science.equipment.DeviceName.MAX) throw new IllegalArgumentException("A longer title than a box holds: " + title);
        var at = plant.base.offset(x, 0, z);
        if (!plant.level.getBlockState(at).isAir() || plant.kept.contains(at) || plant.reserved.contains(at)) throw new IllegalStateException("No room for a controller box at " + x + ", " + z);
        var path = lines.get(line);
        for (int i = 1; i < path.size() - 1; i++) {
            if (!clear(path, i) || !open(path, i)) continue;
            tees.add(path.get(i));
            interlocks.add(new Interlock(title, pump, path.get(i), box(x, z)));
            return;
        }
        throw new IllegalStateException("No clear pipe for a flowmeter on " + line);
    }

    /** The interlock on pump {@code pump} ({@link #interlock}) on, by the sheet's flow {@code flow}, kg/s, on its line: the pump stands until enough of it has stood for its time. */
    public void interlocked(String pump, double flow) {
        if (!(flow > 0)) throw new IllegalArgumentException("No flow: " + flow);
        var lock = interlocks.stream().filter(k -> k.pump().equals(pump)).findFirst().orElseThrow();
        var panel = (com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity) plant.level.getBlockEntity(lock.box());
        // A flowmeter counts along its pipe as the pipe was laid: a stream the other way reads below zero.
        var reading = plant.world.instrumentPipeReading(tools.id(lock.meter()));
        double whole = reading != null && reading.massFlow() < 0 ? -flow : flow;
        IChemE.LOGGER.info("hydro_unit_interlock pump={} reads={} kg/s of {}", pump, reading == null ? Double.NaN : reading.massFlow(), whole);
        var driver = plant.world.shafts().driverOf(tools.fluidId(unit(pump)));
        YardKit.program(plant.world, panel.identity(), ControlExamples.programFacts(interlock(readings.get(lock.reading()), whole, driver.id()), true), lock.title());
    }

    /** The program of {@link #interlock}: the flow {@code flow}, of {@code whole} by the sheet, kg/s (below zero: a meter whose stream reads below it), and the drive {@code driver}. */
    static ProgramDraft interlock(UUID flow, double whole, long driver) {
        var out = ControlOutput.of(driver, ControlOutput.Kind.DRIVE_RUN);
        boolean back = whole < 0;
        var nodes = List.of(
                node(new Tag("flow", flow, Dimension.MASS_FLOW), 0, 40),
                node(new Constant("least", Dimension.MASS_FLOW, INTERLOCK_SHORT_SHARE * whole), 0, 0),
                node(new Constant("half", Dimension.MASS_FLOW, INTERLOCK_GONE_SHARE * whole), 0, 110),
                node(new Compare("enough", back ? Compare.Mode.BELOW : Compare.Mode.ABOVE, 0, true), 120, 10),
                node(new Compare("gone", back ? Compare.Mode.ABOVE : Compare.Mode.BELOW, 0, false), 120, 100),
                node(new Not("not_enough"), 230, 50),
                node(new Timer("stands", Timer.Mode.ON_DELAY, INTERLOCK_STANDS), 340, 0),
                node(new Timer("short", Timer.Mode.ON_DELAY, INTERLOCK_SHORT), 340, 50),
                node(new Timer("cycle", Timer.Mode.ON_DELAY, INTERLOCK_GONE), 340, 100),
                node(new Or("off"), 450, 70),
                node(new Latch("run"), 560, 30),
                new ProgramDraft.Node(new Handle("pump", out.id(), Handle.Fail.HOLD, 0), 670, 42, out));
        var wires = List.of(new Wire("flow", 0, "enough", 0), new Wire("least", 0, "enough", 1), new Wire("flow", 0, "gone", 0), new Wire("half", 0, "gone", 1),
                new Wire("enough", 0, "stands", 0), new Wire("enough", 0, "not_enough", 0), new Wire("not_enough", 0, "short", 0), new Wire("gone", 0, "cycle", 0),
                new Wire("short", 0, "off", 0), new Wire("cycle", 0, "off", 1), new Wire("stands", 0, "run", 0), new Wire("off", 0, "run", 1), new Wire("run", 0, "pump", 0));
        return new ProgramDraft(true, nodes, wires);
    }

    private static ProgramDraft.Node node(com.wormzjl.icheme.science.control.Block block, int x, int y) {
        return new ProgramDraft.Node(block, x, y, null);
    }

    /** Each drum's body and boot, of those a loop here holds, that stands over a tenth of its set away from it, with its level and its set, percent. */
    public List<String> offLevels() {
        var out = new ArrayList<String>();
        for (var l : levels) offLevel(out, l.drum(), l.boot(), l.percent());
        for (var l : feeds) offLevel(out, l.drum(), false, l.percent());
        for (var l : driveLevels) offLevel(out, l.drum(), false, l.percent());
        return out;
    }

    private void offLevel(List<String> out, String drum, boolean boot, double set) {
        double level = levelPercent(drum, boot);
        if (!(Math.abs(level / set - 1) <= .1)) out.add(drum + (boot ? " boot " : " level ") + level + " for " + set);
    }

    /** The share of {@code compound}, by mass, in what crossed the boundary {@code stream} over its network's last interval; 0 where nothing did. */
    public double share(String stream, String compound) {
        long end = tools.id(ends.get(stream));
        for (var snapshot : plant.world.diagnosticSnapshots()) {
            var result = snapshot.lastResult().orElse(null);
            if (result == null) continue;
            var model = plant.world.diagnosticModel(snapshot.id());
            var mass = model.molecularWeights();
            int at = model.components().indexOf(compound);
            double part = 0, all = 0;
            for (var b : result.boundaries()) if (b.nodeId() == end) for (int c = 0; c < mass.length; c++) {
                double kilograms = Math.abs(b.moles()[c]) * mass[c];
                all += kilograms;
                if (c == at) part += kilograms;
            }
            if (all > 0) return part / all;
        }
        return 0;
    }

    /**
     * Metered valve {@code valve} on a gas loop's make-up, worked by {@link ControlExamples#makeup}: drum {@code drum}'s pressure, and what compressor
     * {@code compressor} takes, read by a flowmeter on its suction line {@code suction}. A controller box at the offset ({@code x}, 0, {@code z}).
     * On by {@link #makeup}.
     */
    public void refill(String valve, String drum, String compressor, String suction, int x, int z) {
        if (valves.get(valve).duty() != Duty.FLOW) throw new IllegalArgumentException(valve + " has no meter");
        var path = lines.get(suction);
        for (int i = path.size() - 2; i >= 1; i--) {
            if (!clear(path, i) || !open(path, i)) continue;
            tees.add(path.get(i));
            refills.add(new Refill(valve, drum, compressor, path.get(i), box(x, z)));
            return;
        }
        throw new IllegalStateException("No clear pipe for a flowmeter on " + suction);
    }

    /** The program of {@link #refill} on valve {@code valve} with the numbers {@code m}, or off (null): the valve then holds its own set flow. */
    public void makeup(String valve, ControlExamples.@Nullable Makeup m) {
        var r = refills.stream().filter(x -> x.valve().equals(valve)).findFirst().orElseThrow();
        if (m == null) makeups.remove(valve);
        else makeups.put(valve, m);
        var panel = (com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity) plant.level.getBlockEntity(r.box());
        var numbers = m == null ? new ControlExamples.Makeup(1, 1, 1, 1, 1, 1, 1, 1) : m;
        var draft = ControlExamples.makeup(readings.get(r.pressure()), readings.get(r.flow()), com.wormzjl.icheme.runtime.control.ControlFacts.builtInTag(vessel(r.compressor()), "shaft_speed"),
                readings.get(valve), tools.id(valves.get(valve).at()), numbers);
        YardKit.program(plant.world, panel.identity(), ControlExamples.programFacts(draft, m != null), "Make-up hydrogen");
    }

    /** The valves' bodies, on the pipes laid; {@link #installed} says when they stand. */
    public void install() {
        valves.forEach((name, v) -> {
            if (v.duty() == Duty.SHUTOFF) plant.installShutoff(v.at(), v.outlet());
            else plant.install(v.at(), v.outlet());
            IChemE.LOGGER.info("hydro_unit_rig valve=\"{}\" duty={} at {} outlet={}", name, v.duty(), v.at().subtract(plant.base).toShortString(), v.outlet());
        });
    }

    public boolean installed() {
        for (var v : valves.values())
            if (!plant.world.committedDevice(tools.id(v.at())).map(d -> d.control() instanceof FlowControl.ControlValve).orElse(false)) return false;
        return plant.valvesInstalled();
    }

    private boolean fitted;
    private final Set<String> cabled = new HashSet<>();

    /**
     * Every valve's meter or probe with its set, every drum's level sensors, the data cables and the loops on them, once the
     * valves stand; asked again each tick until it returns true, as the sockets bind.
     */
    public boolean fitted() {
        if (!installed()) return false;
        if (!fitted) {
            valves.forEach(this::fit);
            for (var l : levels) sensor(l.reading(), l.drum(), l.boot() ? "level_boot" : "level_body");
            for (var l : feeds) {
                sensor(l.drum() + " level", l.drum(), "level_body");
                YardKit.panel(plant, l.box(), Direction.NORTH, false);
            }
            for (var l : driveLevels) {
                sensor(l.drum() + " level", l.drum(), "level_body");
                YardKit.panel(plant, l.box(), Direction.NORTH, false);
            }
            for (var c : cascades) {
                var probe = YardKit.fit(plant, c.probe(), Sensor.Kind.TEMPERATURE, c.reading());
                if (probe == null) throw new IllegalStateException("No temperature probe for " + c.valve());
                readings.put(c.reading(), probe);
                YardKit.panel(plant, c.box(), Direction.NORTH, false);
            }
            for (var r : refills) {
                var id = YardKit.fit(plant, unit(r.drum()).controller(), Sensor.Kind.PRESSURE, "pressure_top", r.pressure());
                var meter = YardKit.fit(plant, r.meter(), Sensor.Kind.FLOW, r.flow());
                if (id == null || meter == null) throw new IllegalStateException("No pressure sensor or flowmeter for " + r.valve());
                readings.put(r.pressure(), id);
                readings.put(r.flow(), meter);
                YardKit.panel(plant, r.box(), Direction.NORTH, false);
            }
            for (var t : trips) {
                var meter = YardKit.fit(plant, t.meter(), Sensor.Kind.FLOW, t.reading());
                if (meter == null) throw new IllegalStateException("No flowmeter for " + t.shutoff());
                readings.put(t.reading(), meter);
                YardKit.panel(plant, t.box(), Direction.NORTH, false);
            }
            for (var k : interlocks) {
                var meter = YardKit.fit(plant, k.meter(), Sensor.Kind.FLOW, k.reading());
                if (meter == null) throw new IllegalStateException("No flowmeter for " + k.pump() + "'s interlock");
                readings.put(k.reading(), meter);
                YardKit.panel(plant, k.box(), Direction.NORTH, false);
            }
            fitted = true;
        }
        for (var l : levels) if (!wired(l.reading(), unit(l.drum()).controller(), valves.get(l.valve()).at())) return false;
        for (var l : feeds) if (!wired(l.drum() + " level", unit(l.drum()).controller(), l.box(), plant.column.origin())) return false;
        for (var c : cascades) if (!wired(c.reading(), c.probe(), valves.get(c.valve()).at(), c.box())) return false;
        for (var r : refills)
            if (!wired(r.pressure(), unit(r.drum()).controller(), r.meter(), unit(r.compressor()).controller(), valves.get(r.valve()).at(), r.box())) return false;
        for (var t : trips) {
            var hosts = new ArrayList<>(List.of(t.meter(), valves.get(t.shutoff()).at(), t.box()));
            if (t.heater() != null) hosts.add(unit(t.heater()).controller());
            if (!wired(t.reading(), hosts.toArray(BlockPos[]::new))) return false;
        }
        for (var k : interlocks) {
            var driver = plant.world.shafts().driverOf(tools.fluidId(unit(k.pump())));
            if (!wired(k.reading(), driver == null ? null : tools.drivePort(driver.id()), k.pump() + "'s drive", k.meter(), k.box())) return false;
        }
        for (var l : driveLevels) {
            var driver = plant.world.shafts().driverOf(tools.fluidId(unit(l.pump())));
            if (!wired(l.drum() + " level", driver == null ? null : tools.drivePort(driver.id()), l.pump() + "'s drive", unit(l.drum()).controller(), l.box())) return false;
        }
        return true;
    }

    /** The flow, m³/s at suction, each pump's and each frame's drive holds: {@link CrudeUnitPlant.Rig#regulate}. */
    private final Map<String, Double> flows = new LinkedHashMap<>();

    /** {@code tag}'s drive to hold {@code flow}, m³/s at suction, once it is started ({@link #drive}). */
    public void holds(String tag, double flow) {
        flows.put(tag, flow);
    }

    /** {@code tag}'s drive on or off, and the flow it holds while on, m³/s at suction. */
    public void drive(String tag, double flow, boolean on) {
        tools.target(unit(tag), flow, 0);
        tools.drive(unit(tag), on);
        // The make-up counts what the compressor lacks against what it is asked for now.
        for (var r : refills) if (r.compressor().equals(tag) && makeups.containsKey(r.valve())) makeup(r.valve(), makeups.get(r.valve()).asked(flow));
    }

    private boolean built;

    /** Whether the plant stands as it is to be started: its fittings, its drives' stop and set, its power and its cables. Asked again each tick until it is so. */
    public boolean ready() {
        if (built) return true;
        // The drives are told to stand before they have power, then cabled to their machines.
        for (var f : flows.entrySet()) if (tools.plant.world.shafts().driverOf(tools.fluidId(unit(f.getKey()))) == null) return false;
        boolean driven = true;
        for (var f : flows.entrySet()) driven &= tools.regulate(unit(f.getKey()), f.getValue(), 0);
        return built = fitted() & tools.motorsWired() & driven;
    }

    /** What {@link #ready} waits for. */
    public String missing() {
        var out = new ArrayList<String>();
        if (!installed()) out.add("the valves");
        else if (!fitted()) out.add("the data socket of " + unbound + ", " + cabled + " cabled");
        if (!tools.motorsWired()) out.add("the motors' power");
        for (var f : flows.entrySet()) if (!tools.regulate(unit(f.getKey()), f.getValue(), 0)) out.add(f.getKey() + "'s drive");
        return String.join(", ", out);
    }

    /** The data socket at {@code at}; the column's by the column, whose origin holds no block of its own. */
    private com.wormzjl.icheme.runtime.control.@Nullable DataPort socket(BlockPos at) {
        return plant.column != null && at.equals(plant.column.origin()) ? PlantBuilder.port(plant, at, CableMedium.DATA) : YardKit.port(plant, at);
    }

    /** The socket the last {@link #wired} found not yet bound. */
    private String unbound = "";

    /** One data cable through the sockets at {@code hosts}, laid once they are all bound. */
    private boolean wired(String what, BlockPos... hosts) {
        return cabled.contains(what) || cabled(what, new ArrayList<>(), hosts);
    }

    /** {@link #wired(String, BlockPos...)} from the socket {@code first}, {@code name}'s; null: not yet bound. */
    private boolean wired(String what, com.wormzjl.icheme.runtime.control.@Nullable DataPort first, String name, BlockPos... hosts) {
        if (cabled.contains(what)) return true;
        if (first == null) {
            unbound = what + "'s at " + name;
            return false;
        }
        return cabled(what, new ArrayList<>(List.of(first)), hosts);
    }

    private boolean cabled(String what, List<com.wormzjl.icheme.runtime.control.DataPort> ports, BlockPos... hosts) {
        for (var at : hosts) {
            var port = socket(at);
            if (port == null) {
                unbound = what + "'s at " + at.subtract(plant.base).toShortString();
                return false;
            }
            ports.add(port);
        }
        if (YardKit.cable(plant, ports, what) != ports.size()) throw new IllegalStateException("The data cable of " + what + " does not reach every socket");
        cabled.add(what);
        return true;
    }

    private void sensor(String reading, String drum, String mount) {
        var id = YardKit.fit(plant, unit(drum).controller(), Sensor.Kind.LEVEL, mount, reading);
        if (id == null) throw new IllegalStateException("No level sensor on " + drum + "'s " + mount);
        readings.put(reading, id);
    }

    private void fit(String name, Valve v) {
        long id = tools.id(v.at());
        var instruments = plant.world.instruments();
        instruments.legacyInstalled(id, v.duty() == Duty.SHUTOFF ? Instrument.Type.ACTUATED_VALVE : Instrument.Type.PRESSURE_VALVE);
        if (plant.level.getBlockEntity(v.at()) instanceof FluidDeviceBlockEntity pipe) pipe.refreshGeometry(pipe.bore(), true);
        switch (v.duty()) {
            case FLOW, LEVEL -> {
                readings.put(name, instruments.installLocalFlowmeter(id));
                flow(name, v.set());
            }
            case PRESSURE -> {
                var probe = YardKit.fit(plant, v.at(), Sensor.Kind.PRESSURE, name);
                if (probe == null) throw new IllegalStateException("No pressure probe on " + name);
                readings.put(name, probe);
                var r = plant.world.registrations().get(id);
                var law = (FlowControl.ControlValve) r.device().control();
                plant.world.edit(id, r.revision(), r.device().withControl(ValveSignal.select(law, probe, Sensor.Kind.PRESSURE, law.source(), v.set(), law.massTarget(), law.volumeTarget())), r.spec());
            }
            case SHUTOFF -> {
            }
        }
    }

    /** Valve {@code name} on the set flow {@code kilogramsPerSecond}, as its page's Apply sets it; 0 shuts it. */
    public void flow(String name, double kilogramsPerSecond) {
        long id = tools.id(valves.get(name).at());
        var r = plant.world.registrations().get(id);
        var law = (FlowControl.ControlValve) r.device().control();
        plant.world.edit(id, r.revision(), r.device().withControl(ValveSignal.select(law, readings.get(name), Sensor.Kind.FLOW, FlowControl.ValveSource.MASS_FLOW, law.targetPressure(),
                kilogramsPerSecond, law.volumeTarget())), r.spec());
    }

    /** The level loops switched on, on their valves' own controllers. */
    public void controls() {
        var dimension = plant.level.dimension().location().toString();
        for (var l : levels) {
            var v = valves.get(l.valve());
            long id = tools.id(v.at());
            YardKit.hosted(plant.world, id, v.at(), dimension, new ControlSettings(l.reading(), true, readings.get(l.reading()), id, Sensor.Unit.HEIGHT_PERCENT, l.percent(), ControlSettings.Action.OUTLET));
        }
    }

    // ---- the boundaries -------------------------------------------------------------------------------------------------

    /** The supply {@code stream} at its line's bore, holding {@code spec}, on or off. */
    public void supply(String stream, FluidDeviceSpec spec, double bore, boolean on) {
        tools.supply(ends.get(stream), bore, spec, on);
    }

    public void supply(String stream, boolean on) {
        tools.supply(ends.get(stream), on);
    }

    /** The void {@code stream} at its line's bore, at {@code pressure}, Pa. */
    public void sink(String stream, double bore, double pressure, double[] composition) {
        var at = ends.get(stream);
        tools.connect(at, bore);
        long id = tools.id(at);
        var r = plant.world.registrations().get(id);
        plant.world.edit(id, r.revision(), r.device(), new FluidDeviceSpec(1, 298.15, pressure, composition));
    }

    /** {@code stream} as a generator's charge at its own temperature and pressure, each tag it states by carrier; one that states none holds its cuts' own contents. */
    public static FluidDeviceSpec source(FlowStream stream) {
        var model = model();
        var ids = model.components();
        var mass = model.molecularWeights();
        var moles = stream.amounts();
        double total = stream.total();
        var contents = new LinkedHashMap<String, Map<String, Double>>();
        if (stream.tags() != null) {
            var kg = stream.tags().kg();
            for (int g = 0; g < kg.length; g++) {
                var by = new LinkedHashMap<String, Double>();
                for (int c = 0; c < moles.length; c++) if (kg[g][c] > 0 && moles[c] > 0) by.put(ids.get(c), kg[g][c] / (moles[c] * mass[c]));
                if (!by.isEmpty()) contents.put(model.tagModel().tags().get(g).id(), by);
            }
        }
        return new FluidDeviceSpec(1, stream.temperature(), stream.pressure(), java.util.Arrays.stream(moles).map(n -> n / total).toArray()).withContents(contents);
    }

    private static FluidThermodynamics model() {
        var catalog = MaterialRuntime.active();
        return FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog));
    }

    /** Reactor {@code tag}'s beds filled with their design's catalyst in state {@code state}, a zone's limit of 64 items a call. Before a supply opens: a running reactor takes none. */
    public void load(String tag, ReactorDesign design, CatalystState state) {
        load(tag, design, Collections.nCopies(design.zones().size(), state));
    }

    /** {@link #load(String, ReactorDesign, CatalystState)}, each zone's catalyst in its own state of {@code states}. */
    public void load(String tag, ReactorDesign design, List<CatalystState> states) {
        long id = tools.fluidId(unit(tag));
        for (int z = 0; z < design.zones().size(); z++) {
            var stack = CatalystItem.stack(design.zones().get(z).catalyst().orElseThrow(), states.get(z), 64);
            for (int left = 0; left == 0; ) left = plant.world.reactorCatalyst(id, z).insertItem(0, stack.copy(), false).getCount();
            int items = plant.world.reactorCatalystItems(id, z), room = plant.world.reactorCatalystCapacity(id, z);
            if (items != room || items == 0) throw new IllegalStateException(tag + "'s zone " + (z + 1) + " holds " + items + " of " + room + " items");
        }
    }

    // ---- the readings ---------------------------------------------------------------------------------------------------

    /** Drum {@code tag}'s contents as published, or null before its first. */
    @Nullable FluidView.State state(String tag) {
        return plant.world.view(tools.fluidId(unit(tag))).state();
    }

    /** Drum {@code tag}'s pressure, Pa; NaN before its first reading. */
    public double pressure(String tag) {
        var state = state(tag);
        return state == null ? Double.NaN : state.pressure();
    }

    /** Drum {@code tag}'s body level, or its boot's ({@code boot}), percent, as its sensor reads it. */
    public double levelPercent(String tag, boolean boot) {
        long id = tools.fluidId(unit(tag));
        var reading = plant.world.instruments().sensorReadings(id, plant.world.view(id)).stream().filter(r -> r.mount().equals(boot ? "level_boot" : "level_body")).findFirst().orElse(null);
        return reading == null ? Double.NaN : reading.secondary();
    }

    /** The share of {@code component} in drum {@code tag}'s gas, by moles. */
    public double gasShare(String tag, String component) {
        var state = state(tag);
        if (state == null) return Double.NaN;
        var gas = state.phaseMoles()[2];
        double total = java.util.Arrays.stream(gas).sum();
        return total > 0 ? gas[model().components().indexOf(component)] / total : Double.NaN;
    }

    /** The sulfur bound in drum {@code tag}'s oil, a mass share of its liquid oil; NaN where none is held. */
    public double boundSulfur(String tag) {
        return bound(tag, "sulfur");
    }

    /** What drum {@code drum}'s oil holds of {@code tag} (sulfur, nitrogen), bound in it: a mass share of its liquid oil; NaN where none is held. */
    public double bound(String drum, String tag) {
        return bound(tools.fluidId(unit(drum)), tag);
    }

    /** {@link #boundSulfur(String)} of the network's node {@code id}: a vessel's, or a unit's port. */
    double boundSulfur(long id) {
        return bound(id, "sulfur");
    }

    private double bound(long id, String tag) {
        for (var snapshot : plant.world.diagnosticSnapshots())
            for (var node : snapshot.graph().reservoirs()) {
                if (node.id() != id || node.empty()) continue;
                var model = plant.world.diagnosticModel(snapshot.id()).tagModel();
                var held = node.inventory().tags() != null ? node.inventory().tags() : model.defaults(node.inventory().moles());
                var mass = plant.world.diagnosticModel(snapshot.id()).molecularWeights();
                var oil = node.state().liquidAmounts();
                double kilograms = 0;
                for (int c = 0; c < oil.length; c++) kilograms += oil[c] * mass[c];
                return kilograms > 0 ? held.total(model.indexOf(tag)) / kilograms : Double.NaN;
            }
        return Double.NaN;
    }

    /** What passes the pipe at {@code at}, kg/s; 0 where nothing has yet. */
    public double passing(BlockPos at) {
        var reading = plant.world.instrumentPipeReading(tools.id(at));
        return reading == null ? 0 : Math.abs(reading.massFlow());
    }

    /** By network, its last booked interval's end and what it moved at each boundary, kg/s. */
    private final Map<Long, Long> bookedTo = new HashMap<>();
    private final Map<Long, Map<Long, Double>> crossed = new HashMap<>();
    private final Map<Long, Double> total = new HashMap<>();
    /** By boundary, what its last interval that moved something carried: the sulfur in its oil and its hydrogen sulfide's, kg/kg of the stream. */
    private final Map<Long, double[]> sulfur = new HashMap<>();

    /**
     * Books each network's last interval, once: called every tick, so the sums and the vessels' readings stand at the same tick.
     * An edit runs a network to its tick and replaces it before the next call, so each interval is booked as it is published too:
     * U-300's feed switched off ran 55 ticks that way, 250 kg of oil. The network that replaces another of the same lines carries
     * its last interval on, so what a boundary moved is booked by the boundary's own last tick.
     */
    public void book() {
        if (!watching) plant.world.observe((snapshots, metrics) -> {
            book(snapshots);
            count(snapshots, metrics);
        });
        watching = true;
        var now = plant.world.diagnosticSnapshots();
        book(now);
        var ids = now.stream().map(com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Snapshot::id).collect(java.util.stream.Collectors.toSet());
        bookedTo.keySet().retainAll(ids);
        crossed.keySet().retainAll(ids);
    }

    private boolean watching;
    /** By boundary, the last tick booked. */
    private final Map<Long, Long> crossedTo = new HashMap<>();

    private void book(List<com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Snapshot> snapshots) {
        for (var snapshot : snapshots) {
            var result = snapshot.lastResult().orElse(null);
            long to = snapshot.clock().committedTick();
            if (result == null || !(result.advancedSeconds() > 0) || to <= bookedTo.getOrDefault(snapshot.id(), Long.MIN_VALUE)) continue;
            bookedTo.put(snapshot.id(), to);
            var mass = plant.world.diagnosticModel(snapshot.id()).molecularWeights();
            var rates = new HashMap<Long, Double>();
            var fresh = new java.util.HashSet<Long>();
            for (var b : result.boundaries()) if (to > crossedTo.getOrDefault(b.nodeId(), Long.MIN_VALUE)) fresh.add(b.nodeId());
            for (long node : fresh) crossedTo.put(node, to);
            for (var b : result.boundaries()) {
                var n = b.moles();
                double kilograms = 0;
                for (int c = 0; c < n.length; c++) kilograms += n[c] * mass[c];
                rates.merge(b.nodeId(), kilograms / result.advancedSeconds(), Double::sum);
                if (!fresh.contains(b.nodeId())) continue;
                total.merge(b.nodeId(), kilograms, Double::sum);
                if (com.wormzjl.icheme.runtime.fluid.UnitPorts.owner(b.nodeId()) == 0 && ends.values().stream().noneMatch(at -> tools.id(at) == b.nodeId())) elsewhere.merge(b.kind().name(), kilograms, Double::sum);
            }
            crossed.put(snapshot.id(), rates);
            carried(snapshot.id(), result, rates, fresh);
        }
    }

    /** By network, what the engine did since a caller cleared it: solves, accepted and rejected substeps, and the advances that took no solve. Counted by {@link #book}'s listener: the world has one. */
    public final Map<Long, long[]> work = new java.util.TreeMap<>();
    private final Map<Long, Long> counted = new HashMap<>();

    private void count(List<com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Snapshot> snapshots, Map<Long, com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Metrics> metrics) {
        for (var s : snapshots) {
            var m = metrics.get(s.id());
            if (m == null || java.util.Objects.equals(counted.put(s.id(), m.sequence()), m.sequence())) continue;
            var n = work.computeIfAbsent(s.id(), id -> new long[4]);
            if (m.advance() != com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Advance.SOLVED) {
                n[3]++;
                continue;
            }
            n[0]++;
            if (m.accepted() && s.lastResult().isPresent()) {
                n[1] += s.lastResult().get().acceptedSubsteps();
                n[2] += s.lastResult().get().rejectedSubsteps();
            }
        }
    }

    /** By boundary, each tag it gave the plant (above 0) or took since the first {@link #book}, kg. */
    private final Map<Long, Map<String, Double>> tagged = new HashMap<>();

    /** The tag {@code tag} (vanadium, sulfur bound in the oil) that crossed the boundary {@code stream} since the first {@link #book}, kg: above 0 into the plant. */
    public double booked(String stream, String tag) {
        return tagged.getOrDefault(tools.id(ends.get(stream)), Map.of()).getOrDefault(tag, 0.0);
    }

    /** {@code tag}'s last cycle as a reactor, or null before its first. */
    public com.wormzjl.icheme.runtime.fluid.ReactorOperation.@Nullable Shown cycle(String tag) {
        return plant.world.reactors().operation().shown(tools.fluidId(unit(tag)));
    }

    /** Reactor {@code tag}'s hottest thermowell, K; NaN where its last cycle reads none. */
    public double hottest(String tag) {
        var shown = cycle(tag);
        return shown == null || shown.readings() == null ? Double.NaN : java.util.Arrays.stream(shown.readings().wellKelvin()).max().orElse(Double.NaN);
    }

    /** The ground the unit's equipment, pipes and fittings take, from the base: west, east, north, south, and its height. */
    public String footprint() {
        int west = Integer.MAX_VALUE, east = Integer.MIN_VALUE, north = Integer.MAX_VALUE, south = Integer.MIN_VALUE, top = 0;
        var cells = new ArrayList<BlockPos>(plant.devices);
        for (var unit : plant.structures) for (var c : com.wormzjl.icheme.science.equipment.ShapeRasterizer.layout(unit.shape()).shell()) cells.add(unit.origin().offset(c.x(), c.y(), c.z()));
        for (var cell : cells) {
            var at = cell.subtract(plant.base);
            west = Math.min(west, at.getX());
            east = Math.max(east, at.getX());
            north = Math.min(north, at.getZ());
            south = Math.max(south, at.getZ());
            top = Math.max(top, at.getY());
        }
        return "x " + west + ".." + east + " z " + north + ".." + south + " height " + top;
    }

    /** What the nozzles' accounts of the reactor or purifier {@code tag} hold, kg: taken from its lines and not yet worked, or worked and not yet given. */
    public double accounts(String tag) {
        long id = tools.fluidId(unit(tag));
        var reactor = plant.world.powerTopology().reactor(id);
        var purifier = plant.world.powerTopology().purifier(id);
        var held = reactor != null ? reactor.accounts() : purifier != null ? purifier.accounts() : List.<com.wormzjl.icheme.runtime.fluid.DesalterUnit.Held>of();
        var weights = model().molecularWeights();
        double sum = 0;
        for (var nozzle : held) {
            var moles = nozzle.account().moles();
            for (int c = 0; c < moles.length; c++) sum += moles[c] * weights[c];
        }
        return sum;
    }

    /** Where the plant's hydrogen is, kg: each unit's accounts in its nozzles' order, each vessel, the lines. */
    public String hydrogen(List<String> accounts, List<String> vessels) {
        int h = model().components().indexOf("Hydrogen");
        double weight = model().molecularWeights()[h], lines = 0;
        var out = new StringBuilder("H2 kg");
        for (var tag : accounts) {
            long id = tools.fluidId(unit(tag));
            var reactor = plant.world.powerTopology().reactor(id);
            var purifier = plant.world.powerTopology().purifier(id);
            for (var nozzle : reactor != null ? reactor.accounts() : purifier.accounts()) out.append(String.format(java.util.Locale.ROOT, " %s %.1f", tag, nozzle.account().moles()[h] * weight));
        }
        for (var tag : vessels) {
            var state = state(tag);
            double n = 0;
            if (state != null) for (var phase : state.phaseMoles()) n += phase[h];
            out.append(String.format(java.util.Locale.ROOT, " %s %.1f", tag, n * weight));
        }
        for (var snapshot : plant.world.diagnosticSnapshots()) {
            int at = plant.world.diagnosticModel(snapshot.id()).components().indexOf("Hydrogen");
            for (var node : snapshot.graph().reservoirs()) if (at >= 0 && node.junction() && !node.empty() && !node.inventory().placeholder()) lines += node.inventory().moles()[at] * weight;
        }
        return out.append(String.format(java.util.Locale.ROOT, " lines %.1f", lines)).toString();
    }

    /** What the lines' junctions hold in all, kg: the buffers of the network's nodes that are no vessel. */
    public double buffers() {
        double sum = 0;
        for (var snapshot : plant.world.diagnosticSnapshots()) {
            var mass = plant.world.diagnosticModel(snapshot.id()).molecularWeights();
            for (var node : snapshot.graph().reservoirs()) {
                if (!node.junction() || node.empty() || node.inventory().placeholder()) continue;
                // the buffer is the inventory; the node's state is its fluid's properties, at a mass of its own
                var moles = node.inventory().moles();
                for (int c = 0; c < moles.length; c++) sum += moles[c] * mass[c];
                sum += node.inventory().solids().massKg();
            }
        }
        return sum;
    }

    /** The coke on reactor {@code tag}'s catalyst, kg. */
    public double coke(String tag) {
        var reactor = plant.world.view(tools.fluidId(unit(tag))).reactor();
        if (reactor == null) return 0;
        double[] share = reactor.zoneCoke(), catalyst = reactor.catalystKilograms();
        double sum = 0;
        for (int z = 0; z < Math.min(share.length, catalyst.length); z++) sum += share[z] * catalyst[z];
        return sum;
    }

    /** The tags of {@code result}, the sums only at the boundaries {@code fresh}: a network replaced with the same lines carries its last interval on under a new id. */
    private void carried(long network, com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver.Result result, Map<Long, Double> rates, java.util.Set<Long> fresh) {
        var model = plant.world.diagnosticModel(network);
        int tag = model.tagModel().indexOf("sulfur"), gas = model.components().indexOf("HydrogenSulfide");
        var bound = new HashMap<Long, Double>();
        for (var b : result.tagBoundaries()) tagged(b.nodeId(), b.direction(), b.kg(), model, tag, bound, fresh);
        // An interval with no record of its tags, in a network that holds none, carries its cuts' own contents (as PortAccounts reads it): the feed's line.
        if (result.tagBoundaries().isEmpty() && result.graph().reservoirs().stream().allMatch(n -> n.inventory().tags() == null)) for (var b : result.boundaries())
            for (int way = -1; way <= 1; way += 2) {
                double side = way;
                tagged(b.nodeId(), way, model.tagModel().defaults(java.util.Arrays.stream(b.moles()).map(n -> Math.max(0, side * n)).toArray()), model, tag, bound, fresh);
            }
        var free = new HashMap<Long, Double>();
        if (gas >= 0) for (var b : result.boundaries()) free.merge(b.nodeId(), b.moles()[gas] * SULFUR, Double::sum);
        rates.forEach((node, rate) -> {
            double kilograms = Math.abs(rate) * result.advancedSeconds();
            if (kilograms > 0) sulfur.put(node, new double[]{Math.abs(bound.getOrDefault(node, 0.0)) / kilograms, Math.abs(free.getOrDefault(node, 0.0)) / kilograms});
        });
    }

    private void tagged(long node, double way, com.wormzjl.icheme.science.solute.TagSet kg, FluidThermodynamics model, int sulfur, Map<Long, Double> bound,
                        java.util.Set<Long> fresh) {
        bound.merge(node, way * kg.total(sulfur), Double::sum);
        if (!fresh.contains(node)) return;
        var by = tagged.computeIfAbsent(node, id -> new HashMap<>());
        for (int t = 0; t < kg.tags(); t++) by.merge(model.tagModel().tags().get(t).id(), way * kg.total(t), Double::sum);
    }

    /** The oil the drums {@code tags} hold, kg. */
    public double oil(Iterable<String> tags) {
        var mass = plant.world.model().molecularWeights();
        double sum = 0;
        for (var tag : tags) {
            var state = state(tag);
            if (state == null) continue;
            var oil = state.phaseMoles()[0];
            for (int c = 0; c < oil.length; c++) sum += oil[c] * mass[c];
        }
        return sum;
    }

    /** Sulfur, kg/mol. */
    private static final double SULFUR = .03206;

    /**
     * The sulfur in what last crossed the boundary {@code stream}, bound in its oil and as hydrogen sulfide together, kg/kg; NaN before
     * anything has. With no balance booked (a world's own start has none), in what the unit's port gives the stream's line.
     */
    public double sulfur(String stream) {
        if (crossed.isEmpty()) return given(stream);
        var s = sulfur.get(tools.id(ends.get(stream)));
        return s == null ? Double.NaN : s[0] + s[1];
    }

    private double given(String stream) {
        if (!(crossing(stream) > 0)) return Double.NaN;
        long end = tools.id(ends.get(stream));
        for (var snapshot : plant.world.diagnosticSnapshots()) {
            var nodes = snapshot.graph().reservoirs();
            if (nodes.stream().noneMatch(n -> n.id() == end)) continue;
            for (var node : nodes) {
                if (node.kind() != com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind.GENERATOR || node.empty()) continue;
                var model = plant.world.diagnosticModel(snapshot.id());
                var moles = node.inventory().moles();
                var tags = node.inventory().tags() != null ? node.inventory().tags() : model.tagModel().defaults(moles);
                int gas = model.components().indexOf("HydrogenSulfide");
                return (tags.total(model.tagModel().indexOf("sulfur")) + (gas < 0 ? 0 : moles[gas] * SULFUR)) / node.state().mass();
            }
        }
        return Double.NaN;
    }

    /** Of {@link #sulfur}, the dissolved hydrogen sulfide's part, kg/kg. */
    public double dissolvedSulfur(String stream) {
        var s = sulfur.get(tools.id(ends.get(stream)));
        return s == null ? Double.NaN : s[1];
    }

    /** What {@code accounts} hold, kg: a unit's ports keep a cycle's flow or more between its networks and its own cycle. */
    double accounts(List<com.wormzjl.icheme.runtime.fluid.DesalterUnit.Held> accounts) {
        var mass = plant.world.model().molecularWeights();
        double sum = 0;
        for (var held : accounts) {
            var n = held.account().moles();
            for (int c = 0; c < n.length; c++) sum += n[c] * mass[c];
        }
        return sum;
    }

    /** What the lines' junctions hold, kg: no stock, filled and dropped by an edit unbooked (owner's decision D46). */
    public double inLines() {
        double sum = 0;
        for (var snapshot : plant.world.diagnosticSnapshots()) {
            var mass = plant.world.diagnosticModel(snapshot.id()).molecularWeights();
            for (var node : snapshot.graph().reservoirs()) if (node.junction()) for (int c = 0; c < mass.length; c++) sum += node.inventory().moles()[c] * mass[c];
        }
        return sum;
    }

    /** The sulfur bound in what the lines' junctions hold, kg. */
    public double sulfurInLines() {
        double sum = 0;
        for (var snapshot : plant.world.diagnosticSnapshots()) {
            var tags = plant.world.diagnosticModel(snapshot.id()).tagModel();
            for (var node : snapshot.graph().reservoirs()) if (node.junction()) sum += (node.inventory().tags() != null ? node.inventory().tags() : tags.defaults(node.inventory().moles())).total(tags.indexOf("sulfur"));
        }
        return sum;
    }

    /** By kind, what the networks booked anywhere but at a supply, a sink or a unit's port, kg: a junction's mint, a vent, a flush. */
    public Map<String, Double> elsewhere() {
        return elsewhere;
    }

    private final Map<String, Double> elsewhere = new java.util.TreeMap<>();

    /** What the plant's column holds in its accounts, kg; 0 while it stands. */
    public double columnHeld() {
        var unit = plant.world.column(plant.position(plant.column.origin()));
        if (unit == null) return 0;
        var mass = plant.world.model().molecularWeights();
        double sum = 0;
        for (var s : unit.stations()) {
            var n = s.account().moles();
            for (int c = 0; c < n.length; c++) sum += n[c] * mass[c];
        }
        return sum;
    }

    /** What crossed the boundary {@code stream}, kg/s, the mean over its network's last interval: a valve at work moves the flow within one. With no balance booked, the flow its page shows. */
    public double crossing(String stream) {
        long id = tools.id(ends.get(stream));
        if (crossed.isEmpty()) {
            var view = plant.world.view(id);
            return view == null ? 0 : Math.abs(view.massFlow());
        }
        return crossed.values().stream().mapToDouble(rates -> Math.abs(rates.getOrDefault(id, 0.0))).sum();
    }

    /** What crossed the boundary {@code stream} since the first {@link #book}, kg: above 0 into the plant. */
    public double booked(String stream) {
        return total.getOrDefault(tools.id(ends.get(stream)), 0.0);
    }

    /** The reading of line {@code name} at its end: its last pipe that has one, as the pipe at an equipment's nozzle may have none; null before the first. */
    FluidWorldAuthority.@Nullable InstrumentReading reading(String name) {
        for (var at : lines.get(name).reversed()) {
            var reading = plant.world.instrumentPipeReading(tools.id(at));
            if (reading != null) return reading;
        }
        return null;
    }

    /** The temperature of what passes the end of line {@code name}, K; NaN where nothing does. */
    public double temperature(String name) {
        var reading = reading(name);
        return reading == null || !reading.flowing() ? Double.NaN : reading.temperature();
    }

    /** Air cooler {@code tag}'s own control on its outlet's temperature, K, as its page sets it: its louvers and fans hold it. */
    public void cools(String tag, double outlet) {
        for (long id : com.wormzjl.icheme.world.level.block.EquipmentStructure.sideIdentities(plant.level, unit(tag))) {
            var r = plant.world.registrations().get(id);
            if (r == null || r.device().heat() == null) throw new IllegalStateException(tag + " is not registered");
            plant.world.edit(id, r.revision(), r.device().withHeat(r.device().heat().withControl(new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, outlet, 0, 1))), r.spec());
        }
    }

    /** Purifier {@code tag}'s product pressure, Pa, as its page sets it: it takes gas from half a bar over it. */
    public void purifies(String tag, double pressure) {
        long id = tools.fluidId(unit(tag));
        var r = plant.world.registrations().get(id);
        if (r == null || r.spec().purifier() == null) throw new IllegalStateException(tag + " is not registered");
        plant.world.edit(id, r.revision(), r.device(), r.spec().withPurifier(new FluidDeviceSpec.Purifier(pressure)));
    }

    /** What purifier {@code tag} gives, kg/s; 0 before its first cycle. */
    public double product(String tag) {
        var view = plant.world.view(tools.fluidId(unit(tag)));
        return view == null || view.purifier() == null || view.purifier().product() == null ? 0 : view.purifier().product();
    }

    /** The hydrogen sulfide in purifier {@code tag}'s product, by moles; NaN while its last cycle took no gas. */
    public double sulfideOut(String tag) {
        var view = plant.world.view(tools.fluidId(unit(tag)));
        return view == null || view.purifier() == null || view.purifier().sulfideOut() == null ? Double.NaN : view.purifier().sulfideOut();
    }

    /** What {@code tag}'s drive makes its machine carry, m³/s at suction; 0 while it has none. */
    public double driven(String tag) {
        var driver = plant.world.shafts().driverOf(tools.fluidId(unit(tag)));
        var machine = driver == null ? null : plant.world.shafts().machine(driver.id());
        return machine == null || !Double.isFinite(machine.flow()) ? 0 : machine.flow();
    }

    /** What {@code tag}'s drive gives its machine: rpm and kW, as its page shows them. */
    public String duty(String tag) {
        var driver = plant.world.shafts().driverOf(tools.fluidId(unit(tag)));
        var shown = driver == null ? null : plant.world.shafts().view(driver.id());
        return shown == null ? "no drive" : String.format(java.util.Locale.ROOT, "%.0f rpm %.1f kW %s", shown.driverSpeed(), shown.shaftPower() / 1e3, shown.status());
    }

    private static final Set<Role> PURIFIER_NOZZLES = Set.of(Role.FEED, Role.PRODUCT, Role.REGENERATION_OUTLET);

    /**
     * Why the plant is not joined as drawn, or null: a nozzle with no pipe, a pipe that does not meet its nozzle ({@link
     * PlantBuilder#unjoined}), or a pipe of a line that is not joined to the next.
     */
    public @Nullable String unjoined() {
        var wrong = new ArrayList<String>();
        units.forEach((tag, vessel) -> {
            for (var p : ShapeRasterizer.ports(vessel.shape())) {
                // A gas purifier works three of its adsorber set's nozzles; the others stay blind.
                if (vessel.shape().kind() == EquipmentShape.Kind.ADSORBER && !PURIFIER_NOZZLES.contains(vessel.shape().nozzles().get(p.nozzle()).role())) continue;
                var at = vessel.origin().offset(p.cell().x() + p.dx(), p.cell().y() + p.dy(), p.cell().z() + p.dz());
                if (!plant.devices.contains(at)) wrong.add(tag + "'s " + vessel.shape().nozzles().get(p.nozzle()).role() + " has no pipe");
            }
        });
        var nozzles = plant.unjoined();
        if (nozzles != null) wrong.add(nozzles);
        lines.forEach((name, path) -> {
            for (int i = 0; i < path.size(); i++) {
                var r = plant.world.at(plant.position(path.get(i))).orElse(null);
                if (r == null) wrong.add(name + " has no pipe at " + path.get(i).toShortString());
                else if (r.device().geometry().diameter() != bores.get(name)) wrong.add(name + " is " + r.device().geometry().diameter() + " m at " + path.get(i).toShortString());
                else if (i > 0 && (r.device().joints() & 1 << PlantBuilder.toward(path.get(i), path.get(i - 1)).ordinal()) == 0) wrong.add(name + " is open at " + path.get(i).toShortString());
            }
        });
        return wrong.isEmpty() ? null : String.join("; ", wrong);
    }

    /** What instrument host {@code tag}'s vessel is, 0 while none is bound. */
    public long vessel(String tag) {
        var host = InstrumentHosts.at(plant.level, unit(tag).controller());
        return host == null ? 0 : host.identity();
    }
}
