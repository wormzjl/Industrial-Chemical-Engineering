package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.client.gui.control.ProgramDraft;
import com.wormzjl.icheme.client.gui.control.ProgramTemplates;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.control.AlarmSettings;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.runtime.control.ControlSettings;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.runtime.control.ProgramFacts;
import com.wormzjl.icheme.runtime.control.ValveSignal;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.control.Wire;
import com.wormzjl.icheme.science.equipment.CableMedium;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.NozzlePorts;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.level.block.AlarmBeaconBlock;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.entity.AlarmBeaconBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The control yard's eight examples (brief 21, section 4), each on its own pad: its own island of water or nitrogen at 25 °C
 * (the hot water 80 °C) between generators and voids, no pump, no heater and no power; its own data network with its own Control
 * station, a display wall of 4 by 2 panels and, where a program runs, a controller box (a station runs no program). Every
 * example is a {@link Plan}, pure: its vessels, its lines of pipes in pad cells, its fittings and its sensors, so a unit test
 * checks the cells without a world. The world builds the plan at once; its job then waits for the valves' commit, fits the
 * sensors and the valves' own flowmeters with their set flows, cables the network, and writes the facts a player's screens
 * would queue: a valve's own controller, a box's program, a beacon's settings, the station's trends and the wall's pairing.
 * Vessels are placed empty (D54) and fill from their own feed.
 *
 * <p>Sized for the default time factor ({@code SimulationTime.DEFAULT_FACTOR}, 4: a second of play is 4 process seconds,
 * a cadence, 5 s of play, is 20), so each example shows its point within five minutes of play from an empty start, with no
 * state shorter than six cadences (30 s of play). The rule: <b>no example moves a level more than 2.5 % a cadence at the
 * default factor</b> where a program or a valve's controller acts on it (a 1 m tank's level moves 1 % for 11.7 kg in its
 * straight side; from empty, the first cadence fills the bottom head 4 to 7 %, below every reading a program acts on). The
 * tanks of examples 1, 3, 6 and 8 are the smallest vessel the drum rules build at or above 1 m³ with a compact footprint
 * ({@link #TANK}: 1 m by 1 m on a 2 m skirt, 1.047 m³, level height 1.5 m; 20, 35, 50, 60, 80 and 90 % hold 0.170, 0.347,
 * 0.524, 0.641, 0.877 and 0.991 m³, measured on {@code VesselGeometry}; a 0.5 m by 5 m drum holds 1.015 m³ but stands 8
 * blocks high). Water 997 kg/m³ at 25 °C, 972 kg/m³ at 80 °C; line limits 3 m/s for water, 15 m/s for nitrogen. The hand
 * calculation (brief 24's long run reads its steady values here), its times in process seconds and in seconds of play at
 * factor 4, and the level a cadence moves where the program acts:
 * <pre>
 * #  rig                         flows                          times from empty: process s / play s     a cadence        steady state, band
 * 1  tank 1.047 m³               feed 0.5 kg/s (0.075 m)        522 kg to 50 %: 1044 / 261              0.85 % at 50 %   level 50 % ± 2, outlet 0.5 kg/s
 * 2  standing drum 4.42 m³ N2    feed 0.0125 kg/s (0.05 m),     5 to 10 kg to 2 bar: 400 to 800 /       5 kPa (feed      2.00 bar ± 2 %, outlet 0.0125 kg/s
 *                                outlet line 0.075 m            100 to 200                              alone)
 * 3  tank 1.047 m³               feed 1.5 (0.075 m), drain      988 kg to 90 % at a net 1 kg/s:         2.0 % at 90 %;   cutoff latched shut, beacon lit;
 *                                0.5 kg/s (0.05 m)              988 / 247; then drains 1976 / 494       drain 1.0 %      tank empty, flows 0 until Reset
 * 4  no vessel                   A 1 kg/s (0.075 m), B (0.05)   a few cadences                          -                A 1, B 0.25 kg/s ± 2 %
 * 5  no vessel                   hot 0.5 kg/s at 80 °C, cold    a few cadences                          -                cold 0.5 kg/s, mix 52.5 °C ± 1.05 K
 * 6  tank 1.047 m³ water 80 °C   refill 0.625 kg/s (0.05 m),    337 kg to 35 % (program on): 539 /      1.1 % at 35 %;   hot 0.625 kg/s, level 20 % ± 2,
 *                                cold 1 kg/s (0.05 m), hot      135; then hot 1 against 0.625 in: 172   0.65 % at 20 %   mix (0.625 x 80 + 1 x 25) / 1.625
 *                                out 0.075 m, mix 0.075 m       kg to 20 %: 459 / 115; 998 / 250 in     (1.5 % at the    = 46.2 °C
 *                                                               all                                     hot's 1.5 kg/s)
 * 7  no vessel                   supply 0.75 kg/s (0.075 m)     a few cadences (program on once the     -                duty pair open, 0.75 kg/s
 *                                                               supply runs at 0.75 kg/s)
 * 8  tank 1.047 m³               feed 1.25, drain 1.25 kg/s     874 kg to 80 %: 699 / 175; then 705 kg  2.1 % at 20 and  never steady: 20 to 80 %, a period
 *                                (0.075 m)                      each way: 564 / 141                     80 %             of 1128 / 282
 * </pre>
 */
public final class ControlExamples {
    private ControlExamples() {}

    /** Online ticks a phase waits on the engine (a commit, a socket) before the job gives up, logged. */
    static final int PATIENCE = 1200;
    /** Water and nitrogen at 25 °C; the hot water of examples 5 and 6 at 80 °C. */
    static final double COLD = 298.15, HOT = 353.15;
    /** The mix's target in examples 5 and 6, 52.5 °C. */
    public static final double MIX = 325.65;
    /** Example 6's hot refill, kg/s: the hot flow its guard holds at 20 %. */
    public static final double REFILL = 0.625;
    /** Example 6's hot flow's top, kg/s: its holds' high limit (the mix needs 1). */
    static final double HOT_HIGH = 1.5;
    /** The supplies' pressures: water at 3 bar, nitrogen at 5 bar; the sinks at 1 atm. */
    static final double WATER_SUPPLY = 300_000, NITROGEN_SUPPLY = 500_000, ATMOSPHERE = 101_325;
    /** Line bores, m (the sizes LineSizing's water limits give: 3 m/s and 0.45 bar per 100 m; nitrogen at 2 bar under 15 m/s). */
    static final double BORE_SMALL = 0.05, BORE_LARGE = 0.075;
    /**
     * The tank of examples 1, 3, 6 and 8: 1 m by 1 m standing on a 2 m skirt, 1.047 m³; its shell 3 by 4 by 3 cells from its
     * origin, its side inlet facing west at (-1, 2, 1), its bottom outlet north at (1, 0, -1), its top outlet at (1, 4, 1).
     * Example 2's standing drum: 1.5 m by 2 m, 4.42 m³ (side inlet at (-1, 3, 1), top outlet at (1, 5, 1)).
     */
    static final EquipmentShape TANK = EquipmentShape.drum(1, 1, EquipmentShape.Orientation.VERTICAL, EquipmentShape.Heading.NORTH, 2),
            STANDING = EquipmentShape.drum(1.5, 2, EquipmentShape.Orientation.VERTICAL, EquipmentShape.Heading.NORTH, 2);

    // ---- the plan, pure ----------------------------------------------------------------------------------------------

    /** A boundary's fluid. */
    enum Fluid { WATER, HOT_WATER, NITROGEN }

    /** A generator (a supply) or a void (a sink) at a pad cell. */
    record End(BlockPos at, boolean supply, Fluid fluid, double pressure) {}

    /** A vessel of the example: {@code shape} with its origin at pad cell {@code at}. */
    record Unit(String name, EquipmentShape shape, BlockPos at) {
        /** The pad cell of the pipe in front of its {@code role} nozzle. */
        BlockPos front(Role role) {
            var c = NozzlePorts.front(port(role));
            return at.offset(c.x(), c.y(), c.z());
        }

        /** The way its {@code role} nozzle faces. */
        Direction out(Role role) {
            var p = port(role);
            return Direction.fromDelta(p.dx(), p.dy(), p.dz());
        }

        ShapeRasterizer.Port port(Role role) {
            for (var p : ShapeRasterizer.ports(shape)) if (shape.nozzles().get(p.nozzle()).role() == role) return p;
            throw new IllegalStateException("No " + role + " on " + name);
        }

        /** Its shell's pad cells. */
        List<BlockPos> cells() {
            var out = new ArrayList<BlockPos>();
            for (var c : ShapeRasterizer.layout(shape).shell()) out.add(at.offset(c.x(), c.y(), c.z()));
            return out;
        }
    }

    /** A line: its pipes in order, the ends beyond its first and last pipes (null: a nozzle or a tee), its bore. */
    record Line(String name, List<BlockPos> pipes, @Nullable End start, @Nullable End finish, double bore) {}

    enum FittingKind { FLOW_VALVE, SHUTOFF, HAND_VALVE, FILTER }

    /**
     * A fitting on a pipe of a line: its kind, its outlet (along the flow), its name; a flow valve's set flow, kg/s (0: its
     * handle's), and whether it carries its own flowmeter (not a valve its own controller works on a vessel's reading).
     */
    record Fitting(BlockPos at, FittingKind kind, Direction outlet, String name, double setFlow, boolean meter) {
        Fitting(BlockPos at, FittingKind kind, Direction outlet, String name, double setFlow) {
            this(at, kind, outlet, name, setFlow, kind == FittingKind.FLOW_VALVE);
        }
    }

    /** A sensor: on the pipe at {@code at}, or on the vessel {@code unit}. */
    record Probe(String name, Sensor.Kind kind, @Nullable BlockPos at, @Nullable String unit) {}

    /** An example's rig in pad cells (x west to east from 0 to 8, z north to south from 0 to 11, y up from the pad's ground). */
    record Plan(ControlYard.Example example, List<Unit> units, List<Line> lines, List<Fitting> fittings, List<Probe> probes, @Nullable BlockPos box,
                @Nullable BlockPos beacon, List<BlockPos> joins) {
        Unit unit(String name) {
            for (var u : units) if (u.name.equals(name)) return u;
            throw new IllegalArgumentException(name);
        }

        Fitting fitting(String name) {
            for (var f : fittings) if (f.name.equals(name)) return f;
            throw new IllegalArgumentException(name);
        }
    }

    /** {@code n} cells from {@code from} along {@code d}, {@code from} first. */
    static List<BlockPos> run(BlockPos from, Direction d, int n) {
        var out = new ArrayList<BlockPos>();
        for (int k = 0; k < n; k++) out.add(from.relative(d, k));
        return out;
    }

    static BlockPos cell(int x, int y, int z) {
        return new BlockPos(x, y, z);
    }

    @SafeVarargs
    static List<BlockPos> cells(List<BlockPos>... parts) {
        var out = new ArrayList<BlockPos>();
        for (var p : parts) out.addAll(p);
        return out;
    }

    /** The walkway's width from the pad's west edge and its clear height: blocks. */
    static final int WALKWAY = 4, WALKWAY_HEIGHT = 3;

    /**
     * Whether pad cell {@code p} is in the walkway (parent's condition): the west strip, x 0 to 3, the rows between the
     * operator's spot and the wall's base (z 2 to 10), below 3 blocks over the ground. No rig block stands in it; the cables
     * only on the ground of the pad's west edge.
     */
    static boolean walkway(BlockPos p) {
        return p.getX() >= 0 && p.getX() < WALKWAY && p.getZ() >= 2 && p.getZ() <= ControlYard.PAD_DEPTH - 2 && p.getY() >= 0 && p.getY() < WALKWAY_HEIGHT;
    }

    /**
     * The controller box's cell on the pad's front row, east of the operator's spot, its front west to the operator, its
     * socket east of it at (4, 0, 11), out of the walkway.
     */
    static final BlockPos BOX = cell(3, 0, 11);

    /** The plan of {@code example}. */
    static Plan plan(ControlYard.Example example) {
        return switch (example) {
            case LEVEL_HOLD -> levelHold();
            case PRESSURE_HOLD -> pressureHold();
            case HIGH_LEVEL_CUTOFF -> highLevelCutoff();
            case FILL_AND_DRAIN -> fillAndDrain();
            case RATIO -> ratio();
            case CASCADE -> cascade();
            case OVERRIDE -> override();
            case FILTER_CHANGEOVER -> filterChangeover();
        };
    }

    /**
     * 4. Ratio: line A, water at 3 bar from the pad's front through a flow valve at 1 kg/s, north to a void; line B, water at
     * 3 bar through a flow valve whose handle the box's Ratio program writes (B = 0.25 A), north and east into line A at a tee.
     */
    static Plan ratio() {
        var a = run(cell(7, 0, 9), Direction.NORTH, 9);
        var b = cells(run(cell(5, 0, 9), Direction.NORTH, 5), List.of(cell(6, 0, 5)));
        return new Plan(ControlYard.Example.RATIO, List.of(),
                List.of(new Line("A", a, new End(cell(7, 0, 10), true, Fluid.WATER, WATER_SUPPLY), new End(cell(7, 0, 0), false, Fluid.WATER, ATMOSPHERE), BORE_LARGE),
                        new Line("B", b, new End(cell(5, 0, 10), true, Fluid.WATER, WATER_SUPPLY), null, BORE_SMALL)),
                List.of(new Fitting(cell(7, 0, 8), FittingKind.FLOW_VALVE, Direction.NORTH, "A", 1),
                        new Fitting(cell(5, 0, 8), FittingKind.FLOW_VALVE, Direction.NORTH, "B", 0)),
                List.of(), BOX, null, List.of(cell(6, 0, 5), cell(7, 0, 5)));
    }

    /**
     * 5. Cascade: hot water at 80 °C through a flow valve at 0.5 kg/s (west) and cold water through a flow valve whose handle the
     * box's Cascade program writes (east) run north and meet at a tee; the mix north past a temperature probe to a void. The
     * mix held at 52.5 °C: 0.5 kg/s of cold water.
     */
    static Plan cascade() {
        var hot = run(cell(5, 0, 9), Direction.NORTH, 6);
        var cold = run(cell(7, 0, 9), Direction.NORTH, 6);
        var mix = run(cell(6, 0, 4), Direction.NORTH, 4);
        return new Plan(ControlYard.Example.CASCADE, List.of(),
                List.of(new Line("hot", hot, new End(cell(5, 0, 10), true, Fluid.HOT_WATER, WATER_SUPPLY), null, BORE_SMALL),
                        new Line("cold", cold, new End(cell(7, 0, 10), true, Fluid.WATER, WATER_SUPPLY), null, BORE_SMALL),
                        new Line("mix", mix, null, new End(cell(6, 0, 0), false, Fluid.WATER, ATMOSPHERE), BORE_LARGE)),
                List.of(new Fitting(cell(5, 0, 8), FittingKind.FLOW_VALVE, Direction.NORTH, "hot", .5),
                        new Fitting(cell(7, 0, 8), FittingKind.FLOW_VALVE, Direction.NORTH, "cold", 0)),
                List.of(new Probe("mix", Sensor.Kind.TEMPERATURE, cell(6, 0, 2), null)), BOX, null, List.of(hot.getLast(), cold.getLast(), mix.getFirst()));
    }

    /**
     * 6. Override: the hot tank at (5, 0, 6), refilled with water at 80 °C through a flow valve at 0.625 kg/s (its line from the
     * pad's front, {@link #feed}); its liquid out north through a flow valve whose handle the box's Override program writes, to
     * a tee with cold water at 1 kg/s from the north-east; the mix north to the back row, then west past a temperature probe
     * at (5, 0, 0) to a void. A level pipe's four taps stand on top in one place, so the fitter's aim takes the west tap,
     * whose data socket opens south: on this east-west cell into the free cell (5, 0, 1), where on the north-south run it
     * would open into the tee. The program holds
     * the mix at 52.5 °C (hot 1 kg/s) unless the tank would fall under 20 %; it is written off and switched on once the tank
     * holds 35 %.
     */
    static Plan override() {
        var tank = new Unit("tank", TANK, cell(5, 0, 6));
        var refill = feed(tank.front(Role.SIDE));
        var vent = run(tank.front(Role.VAPOUR_OUTLET), Direction.UP, 3);
        var hot = run(tank.front(Role.LIQUID_OUTLET), Direction.NORTH, 3);
        var cold = List.of(cell(8, 0, 1), cell(8, 0, 2), cell(7, 0, 2));
        var mix = cells(run(cell(6, 0, 2), Direction.NORTH, 3), List.of(cell(5, 0, 0)));
        return new Plan(ControlYard.Example.OVERRIDE, List.of(tank),
                List.of(new Line("refill", refill, null, new End(refill.getLast().east(), true, Fluid.HOT_WATER, WATER_SUPPLY), BORE_SMALL),
                        new Line("vent", vent, null, new End(vent.getLast().above(), false, Fluid.NITROGEN, ATMOSPHERE), BORE_SMALL),
                        new Line("hot", hot, null, null, BORE_LARGE),
                        new Line("cold", cold, new End(cell(8, 0, 0), true, Fluid.WATER, WATER_SUPPLY), null, BORE_SMALL),
                        new Line("mix", mix, null, new End(cell(4, 0, 0), false, Fluid.WATER, ATMOSPHERE), BORE_LARGE)),
                List.of(new Fitting(refill.get(refill.size() - 2), FittingKind.FLOW_VALVE, Direction.WEST, "refill", REFILL),
                        new Fitting(hot.get(1), FittingKind.FLOW_VALVE, Direction.NORTH, "hot", 0),
                        new Fitting(cell(8, 0, 1), FittingKind.FLOW_VALVE, Direction.SOUTH, "cold", 1)),
                List.of(new Probe("level", Sensor.Kind.LEVEL, null, "tank"), new Probe("mix", Sensor.Kind.TEMPERATURE, cell(5, 0, 0), null)), BOX, null,
                List.of(hot.getLast(), cold.getLast(), mix.getFirst()));
    }

    /**
     * 7. Filter changeover: water at 3 bar through a flow valve at 0.75 kg/s past the pressure probe P1 splits to two filters, each
     * between two automated shutoff valves, a hand valve in duty branch A (west, beside the supply at x 5; branch B at x 8);
     * the branches meet and rise past the probe P2 to a void. Each shutoff's data socket, on the west side of its north-south
     * run, takes a free cell at x 4 or x 7. The box's Filter program: P1 - P2 over 50 kPa (band 5 kPa) latches the changeover to branch B; an alarm
     * "FILTER CHANGED".
     */
    static Plan filterChangeover() {
        var supply = run(cell(6, 0, 3), Direction.SOUTH, 3);
        var west = run(cell(5, 0, 5), Direction.SOUTH, 6);
        var east = cells(List.of(cell(7, 0, 5)), run(cell(8, 0, 5), Direction.SOUTH, 6), List.of(cell(7, 0, 10)));
        var outlet = List.of(cell(6, 0, 10), cell(6, 1, 10));
        return new Plan(ControlYard.Example.FILTER_CHANGEOVER, List.of(),
                List.of(new Line("supply", supply, new End(cell(6, 0, 2), true, Fluid.WATER, WATER_SUPPLY), null, BORE_LARGE),
                        new Line("A", west, null, null, BORE_LARGE),
                        new Line("B", east, null, null, BORE_LARGE),
                        new Line("outlet", outlet, null, new End(cell(6, 2, 10), false, Fluid.WATER, ATMOSPHERE), BORE_LARGE)),
                List.of(new Fitting(cell(6, 0, 3), FittingKind.FLOW_VALVE, Direction.SOUTH, "supply", .75),
                        new Fitting(cell(5, 0, 6), FittingKind.SHUTOFF, Direction.SOUTH, "A in", 0),
                        new Fitting(cell(5, 0, 7), FittingKind.FILTER, Direction.SOUTH, "A filter", 0),
                        new Fitting(cell(5, 0, 8), FittingKind.HAND_VALVE, Direction.SOUTH, "hand valve", 0),
                        new Fitting(cell(5, 0, 9), FittingKind.SHUTOFF, Direction.SOUTH, "A out", 0),
                        new Fitting(cell(8, 0, 6), FittingKind.SHUTOFF, Direction.SOUTH, "B in", 0),
                        new Fitting(cell(8, 0, 7), FittingKind.FILTER, Direction.SOUTH, "B filter", 0),
                        new Fitting(cell(8, 0, 9), FittingKind.SHUTOFF, Direction.SOUTH, "B out", 0)),
                List.of(new Probe("P1", Sensor.Kind.PRESSURE, cell(6, 0, 4), null), new Probe("P2", Sensor.Kind.PRESSURE, cell(6, 1, 10), null)),
                BOX, null, List.of(cell(6, 0, 5), cell(5, 0, 5), cell(7, 0, 5), cell(6, 0, 10), cell(5, 0, 10), cell(7, 0, 10)));
    }

    /**
     * 1. Level hold: the tank at (5, 0, 5); water at 3 bar from the pad's front into its west side through a flow valve at
     * 0.5 kg/s ({@link #feed}); its liquid out north through the outlet valve, whose own controller holds the level at 50 %, to
     * a void at 1 atm; its vapour up to a void.
     */
    static Plan levelHold() {
        var drum = new Unit("drum", TANK, cell(5, 0, 5));
        var feed = feed(drum.front(Role.SIDE));
        var out = run(drum.front(Role.LIQUID_OUTLET), Direction.NORTH, 3);
        var vent = run(drum.front(Role.VAPOUR_OUTLET), Direction.UP, 3);
        return new Plan(ControlYard.Example.LEVEL_HOLD, List.of(drum),
                List.of(new Line("feed", feed, null, new End(feed.getLast().east(), true, Fluid.WATER, WATER_SUPPLY), BORE_LARGE),
                        new Line("outlet", out, null, new End(out.getLast().north(), false, Fluid.WATER, ATMOSPHERE), BORE_LARGE),
                        new Line("vent", vent, null, new End(vent.getLast().above(), false, Fluid.NITROGEN, ATMOSPHERE), BORE_LARGE)),
                List.of(new Fitting(feed.get(feed.size() - 2), FittingKind.FLOW_VALVE, Direction.WEST, "feed", .5),
                        new Fitting(out.get(1), FittingKind.FLOW_VALVE, Direction.NORTH, "outlet", 0, false)),
                List.of(new Probe("level", Sensor.Kind.LEVEL, null, "drum")), null, null, List.of());
    }

    /**
     * 2. Pressure hold: the standing drum at (5, 0, 5) of nitrogen; nitrogen at 5 bar from the pad's front into its side
     * through a flow valve at 0.0125 kg/s ({@link #feed}); its gas out of the top through the outlet valve, whose own controller
     * holds 2 bar, to a void at 1 atm (the outlet line 0.075 m: 9.8 m/s at 1 atm). The pressure probe on the first pipe of the
     * gas line, below the valve.
     */
    static Plan pressureHold() {
        var drum = new Unit("drum", STANDING, cell(5, 0, 5));
        var feed = feed(drum.front(Role.SIDE));
        var gas = run(drum.front(Role.VAPOUR_OUTLET), Direction.UP, 3);
        return new Plan(ControlYard.Example.PRESSURE_HOLD, List.of(drum),
                List.of(new Line("feed", feed, null, new End(feed.getLast().east(), true, Fluid.NITROGEN, NITROGEN_SUPPLY), BORE_SMALL),
                        new Line("outlet", gas, null, new End(gas.getLast().above(), false, Fluid.NITROGEN, ATMOSPHERE), BORE_LARGE)),
                List.of(new Fitting(feed.get(feed.size() - 2), FittingKind.FLOW_VALVE, Direction.WEST, "feed", .0125),
                        new Fitting(gas.get(1), FittingKind.FLOW_VALVE, Direction.UP, "outlet", 0, false)),
                List.of(new Probe("pressure", Sensor.Kind.PRESSURE, gas.getFirst(), null)), null, null, List.of());
    }

    /** The tank of examples 3 and 8 at (5, 0, 5): its side inlet faces west at (4, 2, 6), its bottom outlet north at (6, 0, 4). */
    static Unit tank() {
        return new Unit("tank", TANK, cell(5, 0, 5));
    }

    /**
     * A feed line from {@code front} (a side inlet's pipe, up on the vessel's west side at x 4): down to the ground, south along
     * x 4 to z 10, then east along z 10 to x 7, its source at (8, 0, 10). Nothing of it stands west of x 4 (the pad's west strip
     * is the walkway from the operator's spot to the wall), and its valves stand on the run along z 10, where a valve's data
     * socket, on the south side of an east-west run ({@code ValveGeometry.socket}, {@code actuatedSocket}), takes a free cell
     * on the pad's front row: (5, 0, 11), (6, 0, 11) or (7, 0, 11). The single valve at (6, 0, 10); two at (5, 0, 10) and
     * (7, 0, 10).
     */
    static List<BlockPos> feed(BlockPos front) {
        return cells(run(front, Direction.DOWN, front.getY() + 1), run(new BlockPos(front.getX(), 0, front.getZ() + 1), Direction.SOUTH, 10 - front.getZ()),
                run(new BlockPos(front.getX() + 1, 0, 10), Direction.EAST, 3));
    }

    /**
     * 3. High-level cutoff: water at 3 bar from the pad's front through an automated shutoff valve, then a flow valve at
     * 1.5 kg/s, into the tank ({@link #feed}); its liquid out north through a flow valve at 0.5 kg/s to a void; a vent up to a
     * void. A level meter and an alarm beacon; the cutoff program (90 %, band 2 %) and an alarm "HIGH LEVEL" on the box; the
     * beacon on any alarm.
     */
    static Plan highLevelCutoff() {
        var tank = tank();
        var feed = feed(tank.front(Role.SIDE));
        var drain = run(tank.front(Role.LIQUID_OUTLET), Direction.NORTH, 3);
        var vent = run(tank.front(Role.VAPOUR_OUTLET), Direction.UP, 3);
        return new Plan(ControlYard.Example.HIGH_LEVEL_CUTOFF, List.of(tank),
                List.of(new Line("feed", feed, null, new End(feed.getLast().east(), true, Fluid.WATER, WATER_SUPPLY), BORE_LARGE),
                        new Line("drain", drain, null, new End(drain.getLast().north(), false, Fluid.WATER, ATMOSPHERE), BORE_SMALL),
                        new Line("vent", vent, null, new End(vent.getLast().above(), false, Fluid.NITROGEN, ATMOSPHERE), BORE_LARGE)),
                List.of(new Fitting(feed.get(feed.size() - 3), FittingKind.FLOW_VALVE, Direction.WEST, "feed", 1.5),
                        new Fitting(feed.getLast(), FittingKind.SHUTOFF, Direction.WEST, "cutoff", 0),
                        new Fitting(drain.get(1), FittingKind.FLOW_VALVE, Direction.NORTH, "drain", .5)),
                List.of(new Probe("level", Sensor.Kind.LEVEL, null, "tank")), BOX, cell(8, 0, 9), List.of());
    }

    /**
     * 8. Fill and drain cycle: water at 3 bar from the pad's front through a shutoff and a flow valve at 1.25 kg/s into the tank
     * ({@link #feed}); its liquid out north through a shutoff and a flow valve at 1.25 kg/s to a void; a vent. The box's program:
     * above 80 % sets a latch, below 20 % resets it; the latch opens the drain and, through a Not, shuts the feed.
     */
    static Plan fillAndDrain() {
        var tank = tank();
        var feed = feed(tank.front(Role.SIDE));
        var drain = run(tank.front(Role.LIQUID_OUTLET), Direction.NORTH, 4);
        var vent = run(tank.front(Role.VAPOUR_OUTLET), Direction.UP, 3);
        return new Plan(ControlYard.Example.FILL_AND_DRAIN, List.of(tank),
                List.of(new Line("feed", feed, null, new End(feed.getLast().east(), true, Fluid.WATER, WATER_SUPPLY), BORE_LARGE),
                        new Line("drain", drain, null, new End(drain.getLast().north(), false, Fluid.WATER, ATMOSPHERE), BORE_LARGE),
                        new Line("vent", vent, null, new End(vent.getLast().above(), false, Fluid.NITROGEN, ATMOSPHERE), BORE_LARGE)),
                List.of(new Fitting(feed.get(feed.size() - 3), FittingKind.FLOW_VALVE, Direction.WEST, "feed", 1.25),
                        new Fitting(feed.getLast(), FittingKind.SHUTOFF, Direction.WEST, "feed shutoff", 0),
                        new Fitting(drain.get(1), FittingKind.SHUTOFF, Direction.NORTH, "drain shutoff", 0),
                        new Fitting(drain.get(3), FittingKind.FLOW_VALVE, Direction.NORTH, "drain", 1.25)),
                List.of(new Probe("level", Sensor.Kind.LEVEL, null, "tank")), BOX, null, List.of());
    }

    // ---- the world ---------------------------------------------------------------------------------------------------

    /** Example {@code example} built alone on a pad whose north-west ground cell is {@code low} (a GameTest's): its job, to step once a tick. */
    public static Rig start(ServerLevel level, ControlYard.Example example, BlockPos low) {
        var box = new ControlYard.Box(low.getX(), low.getY(), low.getZ(), low.getX() + ControlYard.PAD_WIDTH - 1, low.getY() + ControlYard.HEIGHT,
                low.getZ() + ControlYard.PAD_DEPTH - 1);
        return new Rig(level, new ControlYard.Pad(example, box), plan(example));
    }

    /** The examples of {@code layout} built, their jobs added to {@code jobs}; one example's fault leaves the others standing. */
    static void build(ServerLevel level, ControlYard.Layout layout, List<ControlYard.Job> jobs) {
        for (var pad : layout.pads()) {
            var plan = plan(pad.example());
            if (plan == null) continue;
            try {
                jobs.add(new Rig(level, pad, plan));
            } catch (RuntimeException failure) {
                IChemE.LOGGER.error("control_yard example={} failed; the rest of the yard goes on", pad.example().number, failure);
            }
        }
    }

    private enum Phase { COMMIT, FIT, PORTS, FACTS, WATCH }

    /** An example built and set going: its blocks placed at once, then one phase a tick as the engine answers. */
    public static final class Rig implements ControlYard.Job {
        final ControlYard.Pad pad;
        final Plan plan;
        public final PlantBuilder plant;
        final Map<String, Vessel> vessels = new LinkedHashMap<>();
        /** Each fitting's and end's fluid id, by its world position. */
        final Map<BlockPos, Long> devices = new LinkedHashMap<>();
        /** The readings by name: the sensors fitted and the flow valves' own meters. */
        final Map<String, UUID> readings = new LinkedHashMap<>();
        final ControlPanelBlockEntity station;
        final @Nullable ControlPanelBlockEntity box;
        final @Nullable AlarmBeaconBlockEntity beacon;
        private Phase phase = Phase.COMMIT;
        private int waited;
        /** The cabling's sockets: the example's (station, wall, box, beacon, vessels, valves, probed pipes), those bound, those joined. */
        public int socketsWanted, socketsBound, socketsJoined;
        /**
         * Examples 6 and 7: the program, written off, to switch on once the example has started (6: its hot tank holds
         * {@link #SWITCH_ON} %; 7: its supply runs at its set flow); null after.
         */
        @Nullable ProgramDraft pending;
        /** The hot tank's level at which example 6's program is switched on, %. */
        static final double SWITCH_ON = 35;
        /**
         * The longest the watch waits for the start, ticks of play: twice the hand-calculated time (example 6: 337 kg at 0.625 kg/s,
         * 539 process seconds, 135 s of play at the default time factor; example 7: its supply's flow within six
         * cadences, 30 s of play).
         */
        static final int ARM_TANK = 2 * 135 * SimulationTime.TICKS_PER_SECOND, ARM_FLOW = 2 * 30 * SimulationTime.TICKS_PER_SECOND;

        Rig(ServerLevel level, ControlYard.Pad pad, Plan plan) {
            this.pad = pad;
            this.plan = plan;
            var low = pad.at(0, 0, 0);
            plant = ColumnTestWorld.refineryBuilder(level, low, BlockPos.ZERO,
                    new BlockPos(ControlYard.PAD_WIDTH - 1, ControlYard.HEIGHT, ControlYard.PAD_DEPTH - 1));
            for (var u : plan.units) vessels.put(u.name, plant.place(u.shape, u.at.getX(), u.at.getY(), u.at.getZ()));
            for (var line : plan.lines) {
                for (var at : line.pipes) plant.pipe(world(at));
                for (var end : new End[] {line.start, line.finish}) if (end != null) end(end);
            }
            for (var line : plan.lines) {
                long id = id(line.pipes.getFirst());
                if (plant.world.resizeLine(id, line.bore, d -> PipeSizes.MAX_BORE) <= 0)
                    IChemE.LOGGER.warn("control_yard example={} line={}: the bore {} m was refused", plan.example.number, line.name, line.bore);
            }
            for (var f : plan.fittings) fitting(f);
            station = YardKit.panel(plant, pad.station(), Direction.SOUTH, true);
            // The base, less its lowest cell under the wall's origin: the cable from the station runs along the pad's west edge and
            // under the base to the wall's socket behind it.
            var base = pad.wall().below(ControlYard.PAD_WALL_BASE);
            ControlYard.base(level, base.east(), ControlYard.PAD_WALL_COLUMNS - 1, ControlYard.PAD_WALL_BASE);
            ControlYard.base(level, base.above(), 1, ControlYard.PAD_WALL_BASE - 1);
            walkway();
            YardKit.wall(plant, pad.wall(), ControlYard.PAD_WALL_COLUMNS, ControlYard.PAD_WALL_ROWS, Direction.SOUTH);
            box = plan.box == null ? null : YardKit.panel(plant, world(plan.box), Direction.WEST, false);
            if (plan.beacon != null) {
                var at = world(plan.beacon);
                level.setBlock(at, ModBlocks.ALARM_BEACON.get().defaultBlockState().setValue(AlarmBeaconBlock.FACING, Direction.UP), net.minecraft.world.level.block.Block.UPDATE_ALL);
                beacon = (AlarmBeaconBlockEntity) level.getBlockEntity(at);
                plant.world.controls().loaded(beacon);
                plant.devices.add(at);
            } else beacon = null;
            IChemE.LOGGER.info("control_yard example={} placed at {}", plan.example.number, low.toShortString());
        }

        @Override
        public String name() {
            return "example " + plan.example.number;
        }

        BlockPos world(BlockPos cell) {
            return pad.at(cell.getX(), cell.getY(), cell.getZ());
        }

        long id(BlockPos cell) {
            var at = world(cell);
            return plant.world.at(plant.position(at)).orElseThrow(() -> new IllegalStateException("Nothing registered at " + at.toShortString())).device().id();
        }

        private void end(End end) {
            var at = world(end.at);
            var block = end.supply ? ModBlocks.FLUID_GENERATOR.get() : ModBlocks.FLUID_VOID.get();
            plant.level.setBlock(at, block.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
            plant.devices.add(at);
            long id = id(end.at);
            devices.put(at, id);
            var catalog = MaterialRuntime.active();
            var fluid = end.fluid == Fluid.NITROGEN ? FluidDeviceSpec.nitrogen(catalog).composition() : FluidDeviceSpec.water(catalog).composition();
            var spec = new FluidDeviceSpec(1, end.fluid == Fluid.HOT_WATER ? HOT : COLD, end.pressure, fluid);
            if (end.supply) PlantBuilder.charge(plant.world, id, spec);
            else {
                var r = plant.world.registrations().get(id);
                plant.world.edit(id, r.revision(), r.device(), spec);
            }
        }

        /** A fitting placed as the fitting item places one: the block's state, the queued install. */
        private void fitting(Fitting f) {
            var at = world(f.at);
            var level = plant.level;
            var state = level.getBlockState(at).setValue(FluidDeviceBlock.FACING, f.outlet);
            state = switch (f.kind) {
                case FLOW_VALVE -> state.setValue(FluidDeviceBlock.FITTING, FluidDeviceBlock.Fitting.PRESSURE_VALVE);
                case SHUTOFF -> state.setValue(FluidDeviceBlock.FITTING, FluidDeviceBlock.Fitting.ACTUATED);
                case HAND_VALVE -> state.setValue(FluidDeviceBlock.FITTING, FluidDeviceBlock.Fitting.OPEN);
                case FILTER -> state.setValue(FluidDeviceBlock.FITTING, FluidDeviceBlock.Fitting.FILTER);
            };
            level.setBlock(at, FluidDeviceBlock.connectedState(state, level, at), net.minecraft.world.level.block.Block.UPDATE_ALL);
            long id = id(f.at);
            var axis = PhysicalFluidTopology.Direction.valueOf(f.outlet.name());
            var world = plant.world;
            boolean ok = switch (f.kind) {
                case FLOW_VALVE -> world.installPipePressureValve(id, axis);
                case SHUTOFF -> world.installPipeActuatedValve(id, axis);
                case HAND_VALVE -> world.installPipeValve(id, axis, PhysicalFluidTopology.Cutoff.OPEN);
                case FILTER -> world.installPipeFilter(id, axis);
            };
            if (!ok) throw new IllegalStateException("The " + f.name + " fitting at " + at.toShortString() + " did not install");
            devices.put(at, id);
        }

        static Instrument.Type type(FittingKind kind) {
            return switch (kind) {
                case FLOW_VALVE -> Instrument.Type.PRESSURE_VALVE;
                case SHUTOFF -> Instrument.Type.ACTUATED_VALVE;
                case HAND_VALVE -> Instrument.Type.SHUTOFF;
                case FILTER -> Instrument.Type.FILTER;
            };
        }

        @Override
        public boolean step() {
            var world = plant.world;
            switch (phase) {
                case COMMIT -> {
                    if (!committed()) {
                        if (waited++ < PATIENCE) return false;
                        throw new IllegalStateException("The example's fittings did not commit in " + PATIENCE + " ticks");
                    }
                    waited = 0;
                    phase = Phase.FIT;
                }
                case FIT -> {
                    for (var f : plan.fittings) {
                        long id = devices.get(world(f.at));
                        world.instruments().legacyInstalled(id, type(f.kind));
                        if (plant.level.getBlockEntity(world(f.at)) instanceof FluidDeviceBlockEntity e) e.refreshGeometry(e.bore(), true);
                        if (f.meter) flowValve(f, id);
                    }
                    for (var p : plan.probes) {
                        var host = p.unit != null ? vessels.get(p.unit).controller() : world(p.at);
                        var id = YardKit.fit(plant, host, p.kind, "example " + plan.example.number + " " + p.name);
                        if (id != null) readings.put(p.name, id);
                    }
                    phase = Phase.PORTS;
                }
                case PORTS -> {
                    // Only the fittings with a data socket: a hand valve and a filter have none.
                    var ports = ports();
                    if (ports.contains(null) && waited++ < PATIENCE) return false;
                    var bound = YardKit.present(ports);
                    if (bound.size() < ports.size())
                        IChemE.LOGGER.warn("control_yard example={}: {} of {} sockets bound; cabling those", plan.example.number, bound.size(), ports.size());
                    socketsWanted = ports.size();
                    socketsBound = bound.size();
                    socketsJoined = YardKit.cable(plant, bound, "example " + plan.example.number);
                    waited = 0;
                    phase = Phase.FACTS;
                }
                case FACTS -> {
                    var wall = YardKit.wallRecord(plant, pad.wall());
                    if (wall == null) {
                        if (waited++ < PATIENCE) return false;
                        throw new IllegalStateException("The example's wall formed no record");
                    }
                    facts(wall);
                    phase = Phase.WATCH;
                }
                case WATCH -> {
                    return watch();
                }
            }
            return false;
        }

        /** Whether every fitting's valve, shutoff or filter has committed, and every vessel's level view is published. */
        private boolean committed() {
            var world = plant.world;
            for (var f : plan.fittings) {
                var d = world.committedDevice(devices.get(world(f.at)));
                if (d.isEmpty()) return false;
                boolean done = switch (f.kind) {
                    case FLOW_VALVE, SHUTOFF -> d.get().control() instanceof FlowControl.ControlValve;
                    case HAND_VALVE -> d.get().cutoff() != PhysicalFluidTopology.Cutoff.NONE;
                    case FILTER -> d.get().inlineFilter();
                };
                if (!done) return false;
            }
            for (var v : vessels.values()) {
                var host = InstrumentHosts.at(plant.level, v.controller());
                if (host == null || world.view(host.identity()).tank() == null) return false;
            }
            return true;
        }

        /** A flow valve's own flowmeter, then its set flow as its page's Apply sets it (a handle's valve: closed until its controller writes). */
        private void flowValve(Fitting f, long id) {
            var world = plant.world;
            var meter = world.instruments().installLocalFlowmeter(id);
            readings.put(f.name + " flow", meter);
            if (f.setFlow <= 0) return;
            var r = world.registrations().get(id);
            var law = (FlowControl.ControlValve) r.device().control();
            var next = ValveSignal.select(law, meter, Sensor.Kind.FLOW, FlowControl.ValveSource.MASS_FLOW, law.targetPressure(), f.setFlow, law.volumeTarget());
            world.edit(id, r.revision(), r.device().withControl(next), r.spec());
        }

        /**
         * Keeps the pad's walkway and the operator's view clear of cable: the west strip's cells reserved to the yard's height,
         * all but the ground cells of the pad's west edge, so the station's cable runs along that edge to the wall's socket and
         * every other cable east of the strip.
         */
        private void walkway() {
            for (int x = 0; x < WALKWAY; x++)
                for (int z = 2; z < ControlYard.PAD_DEPTH - 1; z++)
                    for (int y = x == 0 ? 1 : 0; y <= ControlYard.HEIGHT; y++) plant.reserved.add(world(cell(x, y, z)));
        }

        /** The sockets the example cables: the station's, the wall's, the box's and the beacon's, the vessels', the fittings' and the probed pipes'. */
        private List<@Nullable DataPort> ports() {
            var out = new ArrayList<@Nullable DataPort>();
            out.add(station.dataPort());
            out.add(YardKit.port(plant, pad.wall()));
            if (box != null) out.add(box.dataPort());
            if (beacon != null) out.add(beacon.dataPort());
            for (var v : vessels.values()) out.add(PlantBuilder.port(plant, v.origin(), CableMedium.DATA));
            for (var f : plan.fittings)
                if (f.kind == FittingKind.FLOW_VALVE || f.kind == FittingKind.SHUTOFF) out.add(YardKit.port(plant, world(f.at)));
            for (var p : plan.probes) if (p.at != null) out.add(YardKit.port(plant, world(p.at)));
            return out;
        }

        /** The controller box's identity, or null where the example has none (a hosted loop). */
        public @Nullable UUID boxId() {
            return box == null ? null : box.identity();
        }

        /** The fluid id of the fitting {@code name}. */
        public long valve(String name) {
            return devices.get(world(plan.fitting(name).at));
        }

        /** The reading {@code name}: a probe's, or a flow valve's own meter's ({@code "<valve> flow"}); null where none was fitted. */
        public @Nullable UUID reading(String name) {
            return readings.get(name);
        }

        /** The instrument host of the vessel {@code name} (its level view's), or 0 while none is bound. */
        public long vessel(String name) {
            var host = InstrumentHosts.at(plant.level, vessels.get(name).controller());
            return host == null ? 0 : host.identity();
        }

        /** The fluid id of the pipe probe {@code name} stands on. */
        public long pipe(String name) {
            for (var p : plan.probes) if (p.name.equals(name) && p.at != null) return id(p.at);
            throw new IllegalArgumentException(name);
        }

        /** The alarm beacon's position, or null where the example has none. */
        public @Nullable BlockPos beacon() {
            return plan.beacon == null ? null : world(plan.beacon);
        }

        /** Whether the example's facts are written (its program on, for example 6 once its tank holds 60 %). */
        public boolean ready() {
            return phase == Phase.WATCH && pending == null;
        }

        /** The facts of section 4: the example's control, then the station's trends and arrangement and the wall's pairing. */
        private void facts(UUID wall) {
            var world = plant.world;
            var dimension = plant.level.dimension().location().toString();
            switch (plan.example) {
                case LEVEL_HOLD -> {
                    var level = reading("level");
                    if (level == null) throw new IllegalStateException("No level meter on the drum");
                    var at = world(plan.fitting("outlet").at);
                    YardKit.hosted(world, valve("outlet"), at, dimension,
                            new ControlSettings("LIC-1", true, level, valve("outlet"), Sensor.Unit.HEIGHT_PERCENT, 50, ControlSettings.Action.OUTLET));
                }
                case PRESSURE_HOLD -> {
                    var pressure = reading("pressure");
                    if (pressure == null) throw new IllegalStateException("No pressure probe on the gas line");
                    var at = world(plan.fitting("outlet").at);
                    YardKit.hosted(world, valve("outlet"), at, dimension,
                            new ControlSettings("PIC-2", true, pressure, valve("outlet"), Sensor.Unit.ABSOLUTE_PASCAL, 200_000, ControlSettings.Action.OUTLET));
                }
                case HIGH_LEVEL_CUTOFF -> {
                    var draft = ProgramTemplates.of(ProgramTemplates.Template.CUTOFF, Map.of("level", need("level")),
                            Map.of("out", ControlOutput.of(valve("cutoff"), ControlOutput.Kind.VALVE_SWITCH)));
                    draft = with(draft, new Block.Alarm("alarm", 2, "HIGH LEVEL"), 430, 100, new Wire("lat", 0, "alarm", 0));
                    YardKit.program(world, box.identity(), programFacts(draft, true));
                    var a = world.controls().facts().alarm(beacon.identity());
                    world.controls().facts().alarm(a.edit(new AlarmSettings("HIGH LEVEL", true, AlarmSettings.Source.ANY_ALARM, null, Sensor.Unit.STATE,
                            AlarmSettings.Comparison.ABOVE, 0)));
                }
                case FILL_AND_DRAIN -> YardKit.program(world, box.identity(), programFacts(cycle(reading("level"), valve("feed shutoff"), valve("drain shutoff")), true));
                case RATIO -> {
                    var draft = ProgramTemplates.of(ProgramTemplates.Template.RATIO, Map.of("wild", need("A flow")),
                            Map.of("out", ControlOutput.of(valve("B"), ControlOutput.Kind.VALVE_MASS_FLOW)));
                    YardKit.program(world, box.identity(), programFacts(set(draft, "k", .25), true));
                }
                case CASCADE -> {
                    var draft = ProgramTemplates.of(ProgramTemplates.Template.CASCADE, Map.of("pv", need("mix"), "flow", need("cold flow")),
                            Map.of("out", ControlOutput.of(valve("cold"), ControlOutput.Kind.VALVE_MASS_FLOW)));
                    // The template's holds have no limits (the search law refuses them: SET LIMITS); a player sets them on the
                    // hold's page. The outer hold's cold flow 0 to 1 kg/s, more cold cooling the mix; the inner, the valve's own pair.
                    draft = hold(draft, "outer", 0, 1, Block.Hold.Action.REVERSE);
                    draft = hold(draft, "inner", 0, 1, Block.Hold.Action.DIRECT);
                    YardKit.program(world, box.identity(), programFacts(set(draft, "sp", MIX), true));
                }
                case OVERRIDE -> {
                    var draft = ProgramTemplates.of(ProgramTemplates.Template.OVERRIDE, Map.of("level", need("level"), "temp", need("mix")),
                            Map.of("out", ControlOutput.of(valve("hot"), ControlOutput.Kind.VALVE_MASS_FLOW)));
                    // The hot flow 0 to HOT_HIGH kg/s (the mix needs 1): more hot lowers the tank and warms the mix.
                    draft = hold(draft, "guard", 0, HOT_HIGH, Block.Hold.Action.REVERSE);
                    draft = hold(draft, "main", 0, HOT_HIGH, Block.Hold.Action.DIRECT);
                    pending = set(set(draft, "low", 20), "set", MIX);
                    // Off until the hot tank holds 35 % (watch): a placed tank is empty, and the guard would hold its outlet shut.
                    YardKit.program(world, box.identity(), programFacts(pending, false));
                }
                case FILTER_CHANGEOVER -> {
                    var draft = ProgramTemplates.of(ProgramTemplates.Template.FILTER, Map.of("p1", need("P1"), "p2", need("P2")),
                            Map.of("vb", ControlOutput.of(valve("B in"), ControlOutput.Kind.VALVE_SWITCH), "va", ControlOutput.of(valve("A in"), ControlOutput.Kind.VALVE_SWITCH)));
                    draft = set(draft, "lim", 50_000);
                    draft = withHandle(draft, "vb2", ControlOutput.of(valve("B out"), ControlOutput.Kind.VALVE_SWITCH), 420, 22, new Wire("lat", 0, "vb2", 0));
                    draft = withHandle(draft, "va2", ControlOutput.of(valve("A out"), ControlOutput.Kind.VALVE_SWITCH), 510, 142, new Wire("inv", 0, "va2", 0));
                    draft = with(draft, new Block.Alarm("alarm", 3, "FILTER CHANGED"), 420, 160, new Wire("lat", 0, "alarm", 0));
                    // Off until the supply runs (watch): while the empty lines fill, P1 - P2 is the whole supply pressure, and the
                    // latch would change over at once.
                    pending = draft;
                    YardKit.program(world, box.identity(), programFacts(draft, false));
                }
            }
            var places = places();
            var trends = new ArrayList<UUID>(readings.values());
            YardKit.console(plant, station.identity(), trends, places, streamNames());
            YardKit.pairWall(world, wall, station.identity());
            IChemE.LOGGER.info("control_yard example={} station={} wall={} readings={}", plan.example.number, station.identity(), wall, readings.keySet());
        }

        private Map<BlockPos, String> streamNames() {
            var names = new LinkedHashMap<BlockPos, String>();
            for (var line : plan.lines) {
                var label = YardKit.lineLabel(line.name);
                if (line.start != null && line.finish != null) {
                    names.put(world(line.start.at), label + (line.start.supply ? " supply" : " outlet"));
                    names.put(world(line.finish.at), label + (line.finish.supply ? " supply" : " outlet"));
                } else if (line.start != null) names.put(world(line.start.at), label);
                else if (line.finish != null) names.put(world(line.finish.at), label);
            }
            return names;
        }

        /** The station's arrangement: the vessels, the fittings and the ends at their plan places. */
        Map<String, ControlFacts.Place> places() {
            var units = new ArrayList<BlockPos>();
            for (var v : vessels.values()) units.add(v.origin());
            var ids = new LinkedHashMap<Long, BlockPos>();
            for (var e : devices.entrySet()) ids.put(e.getValue(), e.getKey());
            return YardKit.arrange(YardKit.plan(units, ids));
        }

        /**
         * Done, or (examples 6 and 7) waiting for the example's start before its program is switched on, as a player's Run
         * switch on the Program page, read every second from the engine's published views: example 6's hot tank at
         * {@link #SWITCH_ON} %, example 7's supply within 2 % of its set flow. Past twice the hand-calculated time the job
         * ends with a fault (logged; the yard lets its chunks go once its last job ends). A world closed while it waits does
         * not resume it: the program stays off (open in the batch README).
         */
        private boolean watch() {
            if (pending == null) return true;
            if (++waited % 20 != 0) return false;
            boolean tank = plan.example == ControlYard.Example.OVERRIDE;
            double value = tank ? tankLevel() : supplyFlow();
            double target = tank ? SWITCH_ON : .98 * plan.fitting("supply").setFlow;
            if (!(value >= target)) {
                int limit = tank ? ARM_TANK : ARM_FLOW;
                if (waited < limit) return false;
                pending = null;
                throw new IllegalStateException("The example's program stayed off: " + (tank ? "level " : "supply ") + ControlYard.fmt(value)
                        + (tank ? " %" : " kg/s") + " after " + limit / 20 + " s, twice the hand-calculated time");
            }
            YardKit.program(plant.world, box.identity(), programFacts(pending, true));
            IChemE.LOGGER.info("control_yard example={} program on at {}={}", plan.example.number, tank ? "level %" : "supply kg/s", ControlYard.fmt(value));
            pending = null;
            return true;
        }

        /** Example 6's hot tank level, % (NaN while not published). */
        private double tankLevel() {
            var host = InstrumentHosts.at(plant.level, vessels.get("tank").controller());
            if (host == null) return Double.NaN;
            var view = plant.world.view(host.identity());
            return view.tank() == null || view.state() == null ? Double.NaN : 100 * view.tank().level(view.state()) / view.tank().levelHeight();
        }

        /** Example 7's supply flow, kg/s (NaN while not published). */
        private double supplyFlow() {
            var r = plant.world.instrumentPipeReading(valve("supply"));
            return r == null ? Double.NaN : r.massFlow();
        }

        private UUID need(String name) {
            var id = readings.get(name);
            if (id == null) throw new IllegalStateException("No reading " + name + " in example " + plan.example.number);
            return id;
        }
    }

    // ---- programs ----------------------------------------------------------------------------------------------------

    /** {@code draft} with {@code block} added at ({@code x}, {@code y}) and {@code wires} added. */
    static ProgramDraft with(ProgramDraft draft, Block block, int x, int y, Wire... wires) {
        var nodes = new ArrayList<>(draft.nodes());
        nodes.add(new ProgramDraft.Node(block, x, y, null));
        var all = new ArrayList<>(draft.wires());
        all.addAll(List.of(wires));
        return new ProgramDraft(draft.enabled(), nodes, all);
    }

    /** {@code draft} with a handle block {@code id} on {@code output} at ({@code x}, {@code y}) and {@code wires} added. */
    static ProgramDraft withHandle(ProgramDraft draft, String id, ControlOutput output, int x, int y, Wire... wires) {
        var nodes = new ArrayList<>(draft.nodes());
        nodes.add(new ProgramDraft.Node(new Block.Handle(id, output.id(), Block.Handle.Fail.HOLD, 0), x, y, output));
        var all = new ArrayList<>(draft.wires());
        all.addAll(List.of(wires));
        return new ProgramDraft(draft.enabled(), nodes, all);
    }

    /** {@code draft} with its hold {@code id}'s limits {@code low} to {@code high} and its {@code action}, as its page sets them. */
    static ProgramDraft hold(ProgramDraft draft, String id, double low, double high, Block.Hold.Action action) {
        var nodes = new ArrayList<ProgramDraft.Node>();
        boolean found = false;
        for (var n : draft.nodes()) {
            if (n.block() instanceof Block.Hold h && h.id().equals(id)) {
                nodes.add(n.with(new Block.Hold(id, low, high, action, h.out())));
                found = true;
            } else nodes.add(n);
        }
        if (!found) throw new IllegalArgumentException("No hold " + id);
        return new ProgramDraft(draft.enabled(), nodes, draft.wires());
    }

    /** {@code draft} with its constant or entry {@code id} set to {@code value}. */
    static ProgramDraft set(ProgramDraft draft, String id, double value) {
        var nodes = new ArrayList<ProgramDraft.Node>();
        for (var n : draft.nodes()) {
            var b = n.block();
            if (b instanceof Block.Constant c && c.id().equals(id)) nodes.add(n.with(new Block.Constant(id, c.dimension(), value)));
            else if (b instanceof Block.Entry e && e.id().equals(id)) nodes.add(n.with(new Block.Entry(id, e.dimension(), value)));
            else nodes.add(n);
        }
        return new ProgramDraft(draft.enabled(), nodes, draft.wires());
    }

    /** The saved facts of {@code draft}, its run switch {@code enabled}. */
    static ProgramFacts programFacts(ProgramDraft draft, boolean enabled) {
        var places = new LinkedHashMap<String, ProgramFacts.Place>();
        for (var e : draft.places().entrySet()) places.put(e.getKey(), new ProgramFacts.Place(e.getValue()[0], e.getValue()[1]));
        return new ProgramFacts(enabled, draft.program(), places, draft.handles());
    }

    /**
     * Example 8's program: the level above 80 % sets a latch, below 20 % resets it; the latch opens the drain's shutoff and,
     * through a Not, shuts the feed's.
     */
    static ProgramDraft cycle(@Nullable UUID level, long feed, long drain) {
        if (level == null) throw new IllegalStateException("No level meter on the tank");
        var feedOut = ControlOutput.of(feed, ControlOutput.Kind.VALVE_SWITCH);
        var drainOut = ControlOutput.of(drain, ControlOutput.Kind.VALVE_SWITCH);
        var nodes = List.of(
                new ProgramDraft.Node(new Block.Tag("level", level, Dimension.LEVEL_SHARE), 0, 30, null),
                new ProgramDraft.Node(new Block.Constant("high", Dimension.LEVEL_SHARE, 80), 0, 0, null),
                new ProgramDraft.Node(new Block.Constant("low", Dimension.LEVEL_SHARE, 20), 0, 70, null),
                new ProgramDraft.Node(new Block.Compare("above", Block.Compare.Mode.ABOVE, 0, false), 120, 0, null),
                new ProgramDraft.Node(new Block.Compare("below", Block.Compare.Mode.BELOW, 0, false), 120, 70, null),
                new ProgramDraft.Node(new Block.Latch("lat"), 230, 30, null),
                new ProgramDraft.Node(new Block.Handle("drain", drainOut.id(), Block.Handle.Fail.HOLD, 0), 340, 12, drainOut),
                new ProgramDraft.Node(new Block.Not("inv"), 340, 70, null),
                new ProgramDraft.Node(new Block.Handle("feed", feedOut.id(), Block.Handle.Fail.HOLD, 0), 440, 82, feedOut));
        var wires = List.of(new Wire("level", 0, "above", 0), new Wire("high", 0, "above", 1), new Wire("level", 0, "below", 0), new Wire("low", 0, "below", 1),
                new Wire("above", 0, "lat", 0), new Wire("below", 0, "lat", 1), new Wire("lat", 0, "drain", 0), new Wire("lat", 0, "inv", 0), new Wire("inv", 0, "feed", 0));
        return new ProgramDraft(true, nodes, wires);
    }

    /** A trip on one shutoff valve: a flow under {@code low}, kg/s, while {@code armed}, shuts it, and it stays shut until the switch goes off; the switch off, it stands open. A {@code low} below zero is for a meter whose stream reads below zero. */
    static ProgramDraft trip(UUID flow, long valve, double low, boolean armed) {
        var out = ControlOutput.of(valve, ControlOutput.Kind.VALVE_SWITCH);
        var nodes = List.of(
                new ProgramDraft.Node(new Block.Tag("flow", flow, Dimension.MASS_FLOW), 0, 0, null),
                new ProgramDraft.Node(new Block.Constant("low", Dimension.MASS_FLOW, low), 0, 40, null),
                new ProgramDraft.Node(new Block.Toggle("armed", armed), 0, 90, null),
                new ProgramDraft.Node(new Block.Compare("below", low < 0 ? Block.Compare.Mode.ABOVE : Block.Compare.Mode.BELOW, 0, false), 120, 0, null),
                new ProgramDraft.Node(new Block.Not("off"), 120, 90, null),
                new ProgramDraft.Node(new Block.Latch("tripped"), 230, 30, null),
                new ProgramDraft.Node(new Block.Not("run"), 340, 30, null),
                new ProgramDraft.Node(new Block.Handle("fuel", out.id(), Block.Handle.Fail.HOLD, 0), 440, 42, out));
        var wires = List.of(new Wire("flow", 0, "below", 0), new Wire("low", 0, "below", 1), new Wire("armed", 0, "off", 0), new Wire("below", 0, "tripped", 0),
                new Wire("off", 0, "tripped", 1), new Wire("tripped", 0, "run", 0), new Wire("run", 0, "fuel", 0));
        return new ProgramDraft(true, nodes, wires);
    }

    /** An outlet no gas preheated by its own effluent stands under, K: a coil set to it fires nothing. */
    static final double COIL_OUT = 373.15;

    /**
     * {@link #trip}, armed, that also puts a fired heater out: it holds the coil {@code coil} at {@code outlet}, K, and once it has tripped at {@link #COIL_OUT}. The
     * shutoff valve alone leaves the burners the heater's own fuel store, a minute of full fire: a gas that wants a quarter of it stays hot for four.
     */
    static ProgramDraft burnerTrip(UUID flow, long valve, double low, long coil, double outlet) {
        var trip = trip(flow, valve, low, true);
        var out = ControlOutput.of(coil, ControlOutput.Kind.HEAT_OUTLET);
        var nodes = new java.util.ArrayList<>(trip.nodes());
        nodes.add(new ProgramDraft.Node(new Block.Constant("coil_out", Dimension.TEMPERATURE, COIL_OUT), 230, 120, null));
        nodes.add(new ProgramDraft.Node(new Block.Constant("coil_set", Dimension.TEMPERATURE, outlet), 230, 170, null));
        nodes.add(new ProgramDraft.Node(new Block.Select("holds"), 340, 120, null));
        nodes.add(new ProgramDraft.Node(new Block.Handle("coil", out.id(), Block.Handle.Fail.HOLD, 0), 440, 132, out));
        var wires = new java.util.ArrayList<>(trip.wires());
        wires.addAll(List.of(new Wire("tripped", 0, "holds", 0), new Wire("coil_out", 0, "holds", 1), new Wire("coil_set", 0, "holds", 2), new Wire("holds", 0, "coil", 0)));
        return new ProgramDraft(true, nodes, wires);
    }

    /**
     * What a make-up gas program works with. The gas a loop lacks is made good over {@code seconds}: what its compressor lacks in flow, m³/s, times the
     * suction's density and the loop's hold-up in seconds of flow; and over {@link #settling} what its drum lacks in pressure times the loop's kilograms a pascal.
     *
     * @param usual             what the loop uses at rest, kg/s
     * @param most              the most the valve may pass, kg/s
     * @param pressure          the drum's set, Pa
     * @param kilogramsPerPascal the gas the loop takes up for a pascal more in its drum
     * @param suctionFlow       what the compressor is asked for at suction, m³/s
     * @param suctionDensity    the gas's density there, kg/m³
     * @param holdUpSeconds     the gas the loop holds outside its drum, in seconds of the compressor's flow
     * @param seconds           the process time a lack is made good in: some three of the controllers' cycles, or more
     */
    record Makeup(double usual, double most, double pressure, double kilogramsPerPascal, double suctionFlow, double suctionDensity, double holdUpSeconds, double seconds) {
        public Makeup {
            for (double v : new double[]{usual, most, pressure, kilogramsPerPascal, suctionFlow, suctionDensity, holdUpSeconds, seconds})
                if (!(v > 0) || !Double.isFinite(v)) throw new IllegalArgumentException("Invalid make-up: " + v);
        }

        /**
         * The process time the drum's pressure is made good in. The drum feels a change of the make-up only once the gas has been round the loop, so
         * its part takes that much longer: at {@code seconds} alone U-300's loop swung for good by 0.09 bar, a round in 300 s, some four times its delay.
         */
        double settling() {
            return seconds + holdUpSeconds;
        }

        Makeup asked(double flow) {
            return new Makeup(usual, most, pressure, kilogramsPerPascal, flow, suctionDensity, holdUpSeconds, seconds);
        }
    }

    /** The least speed at which a compressor counts as running, rpm. */
    private static final double RUNNING = 10;

    /**
     * The make-up of a gas loop, from two readings an operator watches: the drum's pressure and the compressor's flow at suction. A drum's pressure adds up the
     * error of the flow, so the search law of a {@code Hold} would swing on it; and while the loop is short of gas a purifier holds the drum at its own inlet's
     * pressure, so that the pressure no longer says how much is missing. The compressor's flow does. The program has no memory: nothing winds up, and it is
     * switched on at any time. A compressor that stands ({@code speed}) asks for nothing.
     */
    static ProgramDraft makeup(UUID pressure, UUID suction, UUID speed, UUID meter, long valve, Makeup m) {
        var out = ControlOutput.of(valve, ControlOutput.Kind.VALVE_MASS_FLOW);
        var nodes = List.of(
                new ProgramDraft.Node(new Block.Entry("pressure_set", Dimension.PRESSURE, m.pressure()), 0, 0, null),
                new ProgramDraft.Node(new Block.Tag("drum_pressure", pressure, Dimension.PRESSURE), 0, 45, null),
                new ProgramDraft.Node(new Block.Subtract("pressure_lack"), 120, 15, null),
                new ProgramDraft.Node(new Block.Linear("refill_drum", m.kilogramsPerPascal() / m.settling(), 0, Dimension.MASS_FLOW), 230, 15, null),
                new ProgramDraft.Node(new Block.Entry("usual_flow", Dimension.MASS_FLOW, m.usual()), 230, 70, null),
                new ProgramDraft.Node(new Block.Add("drum_and_usual"), 350, 35, null),
                new ProgramDraft.Node(new Block.Entry("compressor_set", Dimension.VOLUME_FLOW, m.suctionFlow()), 0, 100, null),
                new ProgramDraft.Node(new Block.Tag("compressor_flow", suction, Dimension.VOLUME_FLOW), 0, 145, null),
                new ProgramDraft.Node(new Block.Subtract("flow_lack"), 120, 115, null),
                new ProgramDraft.Node(new Block.Linear("refill_loop", m.suctionDensity() * m.holdUpSeconds() / m.seconds(), 0, Dimension.MASS_FLOW), 230, 115, null),
                new ProgramDraft.Node(new Block.Tag("speed", speed, Dimension.SPEED), 0, 200, null),
                new ProgramDraft.Node(new Block.Constant("least_speed", Dimension.SPEED, RUNNING), 0, 245, null),
                new ProgramDraft.Node(new Block.Compare("running", Block.Compare.Mode.ABOVE, 0, false), 120, 215, null),
                new ProgramDraft.Node(new Block.Constant("no_flow", Dimension.MASS_FLOW, 0), 230, 215, null),
                new ProgramDraft.Node(new Block.Select("if_running"), 350, 130, null),
                new ProgramDraft.Node(new Block.Add("wanted"), 460, 70, null),
                new ProgramDraft.Node(new Block.Limit("valve_range", 0, m.most()), 570, 70, null),
                new ProgramDraft.Node(new Block.Tag("valve_flow", meter, Dimension.MASS_FLOW), 570, 120, null),
                new ProgramDraft.Node(new Block.Hold("hold_flow", 0, m.most(), Block.Hold.Action.DIRECT, Dimension.MASS_FLOW), 680, 85, null),
                new ProgramDraft.Node(new Block.Handle("make_up_valve", out.id(), Block.Handle.Fail.HOLD, 0), 790, 95, out));
        var wires = List.of(new Wire("pressure_set", 0, "pressure_lack", 0), new Wire("drum_pressure", 0, "pressure_lack", 1), new Wire("pressure_lack", 0, "refill_drum", 0),
                new Wire("refill_drum", 0, "drum_and_usual", 0), new Wire("usual_flow", 0, "drum_and_usual", 1),
                new Wire("compressor_set", 0, "flow_lack", 0), new Wire("compressor_flow", 0, "flow_lack", 1), new Wire("flow_lack", 0, "refill_loop", 0),
                new Wire("speed", 0, "running", 0), new Wire("least_speed", 0, "running", 1),
                new Wire("running", 0, "if_running", 0), new Wire("refill_loop", 0, "if_running", 1), new Wire("no_flow", 0, "if_running", 2),
                new Wire("drum_and_usual", 0, "wanted", 0), new Wire("if_running", 0, "wanted", 1), new Wire("wanted", 0, "valve_range", 0),
                new Wire("valve_flow", 0, "hold_flow", 0), new Wire("valve_range", 0, "hold_flow", 1), new Wire("hold_flow", 0, "make_up_valve", 0));
        return new ProgramDraft(true, nodes, wires);
    }

    /** The program of {@code draft} for a check: its pure blocks and wires. */
    static Program program(ProgramDraft draft) {
        return draft.program();
    }
}
