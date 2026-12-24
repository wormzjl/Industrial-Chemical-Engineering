package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.ProgramCompiler;
import com.wormzjl.icheme.science.control.Scan;
import com.wormzjl.icheme.science.control.Signal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The control yard's example plans (batch 2026-12-01-control-system, brief 21): the vessels' volumes, and each plan's cells
 * on its pad: inside the pad, one block a cell, clear of the sign, the station, the operator's spot, the box, the wall and its
 * base, and of the sockets' cells behind the station, the box and the wall; nothing raised west of x 4 (the operator's view of
 * the wall) and nothing in the walkway from the operator's spot to the wall; every line a chain of pipes from its nozzle or tee to its ends, no pipe beside another line's but at a tee, every
 * fitting on a straight pipe.
 */
final class ControlExamplesTest {
    @Test
    void theVesselsHoldTheBriefsVolumes() {
        assertEquals(1.047, ControlExamples.TANK.volume(), .005, "the tank of examples 1, 3, 6 and 8: the smallest at or above 1 m³");
        assertEquals(4.42, ControlExamples.STANDING.volume(), .05, "example 2's standing drum, about 4 m³");
        // Example 6's empty tank reaches its low limit, 20 %, on 167 kg of water at 80 °C (972 kg/m³): 267 process s (67 s of play) at the
        // 0.625 kg/s refill.
        var tank = com.wormzjl.icheme.science.fluid.network.VesselGeometry.round(com.wormzjl.icheme.science.fluid.network.VesselGeometry.Form.VERTICAL_DRUM, 1, 1, 0, 0);
        assertEquals(1.047, tank.capacity(), .005);
        assertEquals(167, 972 * tank.volumeAt(.2 * tank.height()), 6);
    }

    /**
     * The make-up program: its usual flow at the drum's set, more for a lower pressure and for what the compressor lacks, nothing for a compressor that
     * stands, within 0 and its most; and a loop of one inventory comes to rest on it, short of gas or not, on numbers wrong by a factor of 2 too.
     */
    @Test
    void theMakeupProgramRefillsAGasLoopAndRests() {
        var u300 = HydroDieselRig.makeup();
        double set = u300.pressure(), full = u300.suctionFlow();
        assertEquals(u300.usual(), makeup(u300, set, full, 493), 1e-12);
        assertEquals(u300.usual() + 1.4 * .1 / (60 + 67), makeup(u300, set - 1e4, full, 493), 1e-12);
        assertEquals(u300.usual() + 3.4 * .01 * 67 / 60, makeup(u300, set, full - .01, 493), 1e-12);
        assertEquals(u300.usual(), makeup(u300, set, 0, 0), 1e-12, "a compressor that stands");
        assertEquals(u300.most(), makeup(u300, set - 5e5, full / 4, 120), 1e-12);
        assertEquals(0, makeup(u300, set + 5e5, full, 493), 1e-12);
        for (double wrong : new double[]{.5, 1, 2}) {
            double drum = 46.5e5, missing = 24, need = u300.usual(), flow = 0, hold = 67 * 3.4 * wrong, bar = 1.4e-5 * wrong, vented = 0;
            for (int cycle = 0; cycle < 400; cycle++) {
                flow = makeup(u300, drum, full - missing / hold, 493);
                missing -= (flow - need) * 20;
                if (missing < 0) {
                    drum -= missing / bar;
                    missing = 0;
                }
                if (drum > 47e5) {
                    vented += (drum - 47e5) * bar;
                    drum = 47e5;
                }
            }
            assertEquals(need, flow, 1e-4 * need, "at rest");
            assertEquals(set, drum, 100);
            assertTrue(vented < 5, "vented " + vented + " kg");
        }
    }

    private static double makeup(ControlExamples.Makeup numbers, double pressure, double suction, double rpm) {
        var tags = new UUID[4];
        for (int i = 0; i < 4; i++) tags[i] = new UUID(1, i);
        var read = Map.of(tags[0], pressure, tags[1], suction, tags[2], rpm, tags[3], 0.0);
        var facts = ControlExamples.programFacts(ControlExamples.makeup(tags[0], tags[1], tags[2], tags[3], 7, numbers), true);
        var compiled = ProgramCompiler.compile(facts.program(), new ProgramCompiler.Catalog() {
            @Override
            public Dimension tag(UUID tag, Dimension dimension) {
                return dimension;
            }

            @Override
            public Dimension handle(UUID handle) {
                return Dimension.MASS_FLOW;
            }
        });
        double[] asked = {Double.NaN};
        Scan.run(compiled, new Scan.Inputs() {
            @Override
            public Signal tag(UUID tag, Dimension dimension) {
                return Signal.of(read.get(tag), dimension);
            }

            @Override
            public Scan.Regulator regulator() {
                return (block, pv, sp, cells, seconds) -> {
                    asked[0] = sp.value();
                    return Scan.Regulated.of(sp);
                };
            }
        }, Scan.Memory.EMPTY, 20);
        return asked[0];
    }

    /**
     * The oil's interlock, a scan each 20 s, of a line that passes 1 kg/s by its sheet: the pump runs once enough has stood for 120 s, stands after 60 s under 0.9 of it, after 20 s
     * under half of it, not after one scan under half (the oil's own return), and the same on a meter that reads the stream below zero.
     */
    @Test
    void theInterlockStopsThePumpSoonForAFlowThatIsGoneAndLateForAShortOne() {
        for (int way = 1; way >= -1; way -= 2) {
            assertEquals("0000001111", runs(way, 1, 1, 1, 1, 1, 1, 1, .95, .91, 1), "runs after 120 s of enough");
            assertEquals("11", runs(way, 1, 1, 1, 1, 1, 1, 1, .08, .77).substring(7), "one scan under half");
            assertEquals("1000", runs(way, 1, 1, 1, 1, 1, 1, 1, 0, 0, 1, 1).substring(7), "gone");
            assertEquals("11100", runs(way, 1, 1, 1, 1, 1, 1, 1, .85, .85, .85, .85, 1).substring(7), "short");
            assertEquals("111111", runs(way, 1, 1, 1, 1, 1, 1, 1, .85, .85, .85, 1, .85, .85).substring(7), "a surge");
        }
    }

    /** The circulation pump's permissive, a scan each 20 s: it stands on an empty basin, runs above 60 %, and stops under 50 % and starts again by itself. */
    @Test
    void theCirculationPumpStandsUntilItsBasinFills() {
        assertEquals("000111100011", states(CrudeUnitPlant.Rig.permissive(new UUID(1, 0), 7), 7, 0, 55, 59, 61, 100, 55, 51, 49, 55, 59, 61, 100));
    }

    /** Example 7's changeover: a pressure difference that passes, as the empty lines' fill, changes nothing; one that stands changes over for good. */
    @Test
    void theFiltersChangeOverForADifferenceThatStandsAlone() {
        var p1 = new UUID(1, 0);
        var draft = ControlExamples.changeover(p1, new UUID(2, 0), 11, 12, 21, 22);
        double fill = 3e5, runs = 1.03e5;
        double[] passing = {fill, fill, fill, fill, runs, runs, runs, runs}, standing = {runs, fill, fill, fill, fill, fill, fill, fill, runs, runs};
        assertEquals("00000000", states(draft, 11, p1, passing));
        assertEquals("11111111", states(draft, 22, p1, passing));
        for (long b : new long[] {11, 12}) assertEquals("0000000111", states(draft, b, p1, standing));
        for (long a : new long[] {21, 22}) assertEquals("1111111000", states(draft, a, p1, standing));
    }

    /** Whether {@link HydroUnitRig#interlock}'s program has the pump run, 1 or 0, at each of the flows {@code shares}, a scan each. */
    private static String runs(int way, double... shares) {
        var tag = new UUID(1, 0);
        return states(HydroUnitRig.interlock(tag, way, 7), 7, tag, java.util.Arrays.stream(shares).map(share -> way * share).toArray());
    }

    private static String states(com.wormzjl.icheme.client.gui.control.ProgramDraft draft, long device, double... values) {
        return states(draft, device, new UUID(1, 0), values);
    }

    /** What {@code draft} writes on {@code device}'s switch, 1 or 0, at each of {@code values} on reading {@code tag} (any other reads 1 atm), a scan each 20 s. */
    private static String states(com.wormzjl.icheme.client.gui.control.ProgramDraft draft, long device, UUID tag, double[] values) {
        var facts = ControlExamples.programFacts(draft, true);
        var handles = draft.nodes().stream().filter(n -> n.handle() != null && n.handle().host() == device).map(n -> n.handle().id()).toList();
        assertEquals(1, handles.size());
        var compiled = ProgramCompiler.compile(facts.program(), new ProgramCompiler.Catalog() {
            @Override
            public Dimension tag(UUID asked, Dimension dimension) {
                return dimension;
            }

            @Override
            public Dimension handle(UUID handle) {
                return Dimension.STATE;
            }
        });
        var out = new StringBuilder();
        var memory = Scan.Memory.EMPTY;
        for (double value : values) {
            var result = Scan.run(compiled, new Scan.Inputs() {
                @Override
                public Signal tag(UUID asked, Dimension dimension) {
                    return Signal.of(asked.equals(tag) ? value : 101325, dimension);
                }

                @Override
                public Scan.Regulator regulator() {
                    return (block, pv, sp, cells, seconds) -> Scan.Regulated.of(sp);
                }
            }, memory, 20);
            memory = result.memory();
            out.append(result.handles().get(handles.getFirst()).on() ? 1 : 0);
        }
        return out.toString();
    }

    /**
     * The class comment's rule: no example moves a level more than 2.5 % a cadence at the default time factor where a program or
     * a valve's controller acts on it. Each tank example's largest net flow at each level it acts at, over a cadence of process
     * time (5 s of play at factor 4: 20 s), against the tank's section there.
     */
    @Test
    void noExampleMovesALevelMoreThanTwoAndAHalfPercentACadence() {
        var tank = com.wormzjl.icheme.science.fluid.network.VesselGeometry.round(com.wormzjl.icheme.science.fluid.network.VesselGeometry.Form.VERTICAL_DRUM, 1, 1, 0, 0);
        double cadence = 5.0 * com.wormzjl.icheme.science.fluid.SimulationTime.DEFAULT_FACTOR;
        java.util.function.BiFunction<Double, Double, Double> moved = (net, at) -> 100 * net * cadence / (997 * tank.planArea(at / 100 * tank.height()) * tank.height());
        var one = ControlExamples.plan(ControlYard.Example.LEVEL_HOLD);
        var three = ControlExamples.plan(ControlYard.Example.HIGH_LEVEL_CUTOFF);
        var six = ControlExamples.plan(ControlYard.Example.OVERRIDE);
        var eight = ControlExamples.plan(ControlYard.Example.FILL_AND_DRAIN);
        double feed3 = three.fitting("feed").setFlow(), drain3 = three.fitting("drain").setFlow();
        var cases = new java.util.LinkedHashMap<String, Double>();
        cases.put("1 at 50 %", moved.apply(one.fitting("feed").setFlow(), 50.0));
        cases.put("3 filling at 90 %", moved.apply(feed3 - drain3, 90.0));
        cases.put("3 draining at 90 %", moved.apply(drain3, 90.0));
        cases.put("6 refilling at 20 %", moved.apply(six.fitting("refill").setFlow(), 20.0));
        cases.put("6 the hot at its top at 20 %", moved.apply(ControlExamples.HOT_HIGH - six.fitting("refill").setFlow(), 20.0));
        for (double at : new double[] {20, 80}) {
            cases.put("8 filling at " + at + " %", moved.apply(eight.fitting("feed").setFlow(), at));
            cases.put("8 draining at " + at + " %", moved.apply(eight.fitting("drain").setFlow(), at));
        }
        cases.forEach((what, pct) -> assertTrue(pct <= 2.5, "example " + what + ": " + pct + " % a cadence"));
        assertEquals(2.0, cases.get("3 filling at 90 %"), .1, "example 3 fills about 2 % a cadence at its 90 % latch");
    }

    /**
     * What the router is asked on every pad: the sockets of the station, the wall, the box, the beacon, the valves and the
     * vessels each on a free cell, all joined by one tree over the cells the rig leaves free (inside the pad, out of the
     * walkway's reservation, no block); every probed pipe with a free neighbour that tree reaches (a pipe sensor's socket
     * takes a side its pipe leaves free).
     */
    @Test
    void everySocketTakesAFreeCellAndOneCableReachesThemAll() {
        for (var e : ControlYard.Example.values()) {
            var plan = ControlExamples.plan(e);
            var blocks = new HashSet<BlockPos>();
            for (var f : fixed(plan).entrySet()) if (!f.getValue().endsWith("socket") && !f.getValue().equals("wall cable")) blocks.add(f.getKey());
            for (var u : plan.units()) blocks.addAll(u.cells());
            for (var line : plan.lines()) {
                blocks.addAll(line.pipes());
                for (var end : new ControlExamples.End[] {line.start(), line.finish()}) if (end != null) blocks.add(end.at());
            }
            java.util.function.Predicate<BlockPos> free = c -> inside(c) && !reserved(c) && !blocks.contains(c);
            int front = ControlYard.PAD_DEPTH - 1;
            var sockets = new ArrayList<CableTree.Socket>();
            var names = new ArrayList<String>();
            sockets.add(new CableTree.Socket(new BlockPos(0, 0, front - 1), new BlockPos(0, 0, front)));
            names.add("station");
            sockets.add(new CableTree.Socket(new BlockPos(0, ControlYard.PAD_WALL_BASE, 0), new BlockPos(0, ControlYard.PAD_WALL_BASE, 1)));
            names.add("wall");
            if (plan.box() != null) {
                sockets.add(new CableTree.Socket(plan.box().east(), plan.box()));
                names.add("box");
            }
            if (plan.beacon() != null) {
                sockets.add(new CableTree.Socket(plan.beacon().north(), plan.beacon()));
                names.add("beacon");
            }
            for (var f : plan.fittings())
                if (f.kind() == ControlExamples.FittingKind.FLOW_VALVE || f.kind() == ControlExamples.FittingKind.SHUTOFF) {
                    sockets.add(new CableTree.Socket(socket(plan, f), f.at()));
                    names.add(f.name());
                }
            for (var u : plan.units()) {
                var s = vesselSocket(u);
                if (s == null) continue;
                sockets.add(s);
                names.add(u.name());
            }
            for (int i = 0; i < sockets.size(); i++) {
                var s = sockets.get(i);
                var why = !inside(s.cell()) ? "outside the pad" : reserved(s.cell()) ? "reserved for the walkway" : "a block of the plan";
                assertTrue(free.test(s.cell()) || s.cell().getX() == 0 && s.cell().getZ() == front - 1,
                        e + ": " + names.get(i) + "'s socket cell is not free at " + s.cell() + " (" + why + ")");
                assertTrue(blocks.contains(s.front()) || s.front().equals(new BlockPos(0, ControlYard.PAD_WALL_BASE, 1)), e + ": " + names.get(i) + "'s socket fronts no block");
            }
            var cable = CableTree.plan(sockets, free);
            for (int i = 0; i < sockets.size(); i++) assertTrue(cable.joined().contains(i), e + ": no free run reaches " + names.get(i) + "'s socket at " + sockets.get(i).cell());
            // Every cell the tree reaches, then each probed pipe's free sides among them.
            var reach = new HashSet<BlockPos>(cable.cells());
            var queue = new ArrayDeque<>(cable.cells());
            while (!queue.isEmpty()) {
                var c = queue.removeFirst();
                for (var d : Direction.values()) {
                    var n = c.relative(d);
                    if (free.test(n) && reach.add(n)) queue.addLast(n);
                }
            }
            for (var p : plan.probes()) {
                if (p.at() == null) continue;
                boolean side = false;
                for (var d : Direction.values()) side |= reach.contains(p.at().relative(d));
                assertTrue(side, e + ": probe " + p.name() + "'s pipe at " + p.at() + " has no free side the cable reaches");
            }
        }
    }

    /** The rig's reservation for the walkway (ControlExamples.Rig.walkway): x 0 to 3, z 2 to 10, all heights, less the ground of x 0. */
    private static boolean reserved(BlockPos c) {
        return c.getX() < ControlExamples.WALKWAY && c.getZ() >= 2 && c.getZ() < ControlYard.PAD_DEPTH - 1 && c.getY() >= (c.getX() == 0 ? 1 : 0);
    }

    /**
     * A vessel's data socket ({@code SocketGeometry.data}, then {@code DataPorts.create}'s cell rule): the cell its gland
     * opens into, stepped outward past the vessel's own shell cells (a junction box's cell is the shell's), and the shell
     * cell it fronts; null where the vessel has none.
     */
    static CableTree.Socket vesselSocket(ControlExamples.Unit u) {
        var s = com.wormzjl.icheme.science.equipment.SocketGeometry.data(u.shape());
        if (s == null) return null;
        var out = Direction.values()[s.face()];
        double cx = u.at().getX() + s.x(), cy = u.at().getY() + s.y(), cz = u.at().getZ() + s.z();
        double[] centre = {cx, cy, cz};
        int axis = out.getAxis().ordinal();
        double ahead = centre[axis] - .075 * out.getAxisDirection().getStep();
        int boundary = out.getAxisDirection() == Direction.AxisDirection.POSITIVE ? (int) Math.ceil(ahead) : (int) Math.floor(ahead) - 1;
        var cell = new BlockPos(axis == 0 ? boundary : (int) Math.floor(cx), axis == 1 ? boundary : (int) Math.floor(cy), axis == 2 ? boundary : (int) Math.floor(cz));
        var shell = new HashSet<>(u.cells());
        for (int step = 0; step < 8 && shell.contains(cell); step++) cell = cell.relative(out);
        return new CableTree.Socket(cell, cell.relative(out.getOpposite()));
    }

    /**
     * The pad's own blocks: the station (two high) at the south-west corner, the sign beside it, the operator's spot (two high,
     * kept clear), the wall (4 by 2) on its base along the north edge, each plan's box and beacon; and the cells kept free for
     * the cables: behind the station, east of the box (its socket), the base's lowest cell under the wall's origin and the cells
     * behind that origin down to the ground.
     */
    private static Map<BlockPos, String> fixed(ControlExamples.Plan plan) {
        var out = new HashMap<BlockPos, String>();
        int front = ControlYard.PAD_DEPTH - 1;
        out.put(new BlockPos(0, 0, front), "station");
        out.put(new BlockPos(0, 1, front), "station");
        out.put(new BlockPos(0, 0, front - 1), "station socket");
        out.put(new BlockPos(1, 0, front), "sign");
        out.put(new BlockPos(2, 0, front), "operator");
        out.put(new BlockPos(2, 1, front), "operator");
        for (int c = 0; c < ControlYard.PAD_WALL_COLUMNS; c++)
            for (int r = 0; r < ControlYard.PAD_WALL_BASE + ControlYard.PAD_WALL_ROWS; r++)
                out.put(new BlockPos(c, r, 1), c == 0 && r == 0 ? "wall cable" : r < ControlYard.PAD_WALL_BASE ? "wall base" : "wall");
        for (int r = 0; r <= ControlYard.PAD_WALL_BASE; r++) out.put(new BlockPos(0, r, 0), "wall socket");
        if (plan.box() != null) {
            out.put(plan.box(), "box");
            out.put(plan.box().east(), "box socket");
        }
        if (plan.beacon() != null) {
            out.put(plan.beacon(), "beacon");
            // A floor beacon's socket faces north (AlarmGeometry.socketOutward of UP).
            out.put(plan.beacon().north(), "beacon socket");
        }
        for (var f : plan.fittings())
            if (f.kind() == ControlExamples.FittingKind.FLOW_VALVE || f.kind() == ControlExamples.FittingKind.SHUTOFF) out.put(socket(plan, f), f.name() + " socket");
        return out;
    }

    /**
     * A valve's data socket cell: on the side {@code cross(run, up)} of its run, the run taken along its axis's positive
     * direction ({@code ValveGeometry.socket}, {@code actuatedSocket}): west of a north-south run, south of an east-west one,
     * west of a vertical one.
     */
    static BlockPos socket(ControlExamples.Plan plan, ControlExamples.Fitting f) {
        var line = plan.lines().stream().filter(l -> l.pipes().contains(f.at())).findFirst().orElseThrow();
        int i = line.pipes().indexOf(f.at());
        var other = i + 1 < line.pipes().size() ? line.pipes().get(i + 1) : line.pipes().get(i - 1);
        var axis = Direction.getNearest(other.getX() - f.at().getX(), other.getY() - f.at().getY(), other.getZ() - f.at().getZ()).getAxis();
        return f.at().relative(axis == Direction.Axis.X ? Direction.SOUTH : Direction.WEST);
    }

    @Test
    void aFloorBeaconsSocketFacesNorth() {
        assertEquals(Direction.NORTH.ordinal(), com.wormzjl.icheme.science.equipment.AlarmGeometry.socketOutward(Direction.UP.ordinal()));
    }

    @Test
    void everyValveSocketTakesAFreeCellOutOfTheWalkway() {
        for (var e : ControlYard.Example.values()) {
            var plan = ControlExamples.plan(e);
            for (var f : plan.fittings()) {
                if (f.kind() != ControlExamples.FittingKind.FLOW_VALVE && f.kind() != ControlExamples.FittingKind.SHUTOFF) continue;
                var at = socket(plan, f);
                assertTrue(inside(at), e + ": " + f.name() + "'s socket leaves the pad at " + at);
                assertFalse(ControlExamples.walkway(at), e + ": " + f.name() + "'s socket in the walkway at " + at);
            }
        }
    }

    /**
     * Nothing raised west of x 4: the operator at (2, 11) sees the wall over the ground's row only; and nothing in the walkway
     * (x 0 to 3, z 2 to 10, below 3 blocks), so the operator walks to the wall.
     */
    private static void inView(ControlYard.Example e, String what, BlockPos p) {
        assertFalse(p.getY() >= 1 && p.getX() < 4, e + ": " + what + " stands in the operator's view at " + p);
        assertFalse(ControlExamples.walkway(p), e + ": " + what + " stands in the walkway at " + p);
    }

    @Test
    void theWalkwayIsTheWestStripBetweenTheOperatorAndTheWall() {
        assertTrue(ControlExamples.walkway(new BlockPos(0, 0, 10)) && ControlExamples.walkway(new BlockPos(3, 2, 2)));
        assertFalse(ControlExamples.walkway(new BlockPos(4, 0, 6)), "the rig's first column");
        assertFalse(ControlExamples.walkway(new BlockPos(2, 0, 11)), "the operator's spot");
        assertFalse(ControlExamples.walkway(new BlockPos(1, 0, 1)), "the wall's base");
        assertFalse(ControlExamples.walkway(new BlockPos(1, 3, 6)), "three blocks up");
    }

    private static boolean inside(BlockPos p) {
        return p.getX() >= 0 && p.getX() < ControlYard.PAD_WIDTH && p.getZ() >= 0 && p.getZ() < ControlYard.PAD_DEPTH && p.getY() >= 0 && p.getY() <= ControlYard.HEIGHT;
    }

    private static boolean beside(BlockPos a, BlockPos b) {
        return a.distManhattan(b) == 1;
    }

    @Test
    void everyPlanFitsItsPad() {
        int plans = 0;
        for (var e : ControlYard.Example.values()) {
            var plan = ControlExamples.plan(e);
            if (plan == null) continue;
            plans++;
            var taken = fixed(plan);
            var pipeLine = new HashMap<BlockPos, String>();
            var ends = new HashMap<BlockPos, String>();
            for (var u : plan.units())
                for (var c : u.cells()) {
                    assertTrue(inside(c), e + ": " + u.name() + " leaves the pad at " + c);
                    inView(e, u.name(), c);
                    assertNull(taken.put(c, u.name()), e + ": " + u.name() + " meets another block at " + c);
                }
            for (var line : plan.lines()) {
                var pipes = line.pipes();
                for (int i = 0; i < pipes.size(); i++) {
                    var p = pipes.get(i);
                    assertTrue(inside(p), e + ": line " + line.name() + " leaves the pad at " + p);
                    inView(e, "line " + line.name(), p);
                    assertNull(taken.put(p, line.name()), e + ": line " + line.name() + " meets another block at " + p);
                    pipeLine.put(p, line.name());
                    if (i > 0) assertTrue(beside(pipes.get(i - 1), p), e + ": line " + line.name() + " breaks at " + p);
                    for (int j = 0; j < i - 1; j++) assertFalse(beside(pipes.get(j), p), e + ": line " + line.name() + " touches itself at " + p);
                }
                for (var end : new ControlExamples.End[] {line.start(), line.finish()}) {
                    if (end == null) continue;
                    assertTrue(inside(end.at()), e + ": the end of " + line.name() + " leaves the pad");
                    inView(e, "the end of " + line.name(), end.at());
                    assertNull(taken.put(end.at(), line.name() + " end"), e + ": the end of " + line.name() + " meets another block at " + end.at());
                    ends.put(end.at(), line.name());
                }
                if (line.start() != null) assertTrue(beside(line.start().at(), pipes.getFirst()), e + ": " + line.name() + "'s start");
                if (line.finish() != null) assertTrue(beside(line.finish().at(), pipes.getLast()), e + ": " + line.name() + "'s finish");
            }
            Set<BlockPos> joins = new HashSet<>(plan.joins());
            for (var a : pipeLine.entrySet())
                for (var d : Direction.values()) {
                    var n = a.getKey().relative(d);
                    var other = pipeLine.get(n);
                    if (other != null && !other.equals(a.getValue()))
                        assertTrue(joins.contains(a.getKey()) || joins.contains(n), e + ": " + a.getValue() + " at " + a.getKey() + " touches " + other + " at " + n);
                    var end = ends.get(n);
                    if (end != null && !end.equals(a.getValue())) fail(e + ": " + a.getValue() + " at " + a.getKey() + " touches the end of " + end);
                }
            for (var f : plan.fittings()) {
                var line = plan.lines().stream().filter(l -> l.pipes().contains(f.at())).findFirst().orElseThrow(() -> new AssertionError(e + ": " + f.name() + " on no line"));
                int i = line.pipes().indexOf(f.at());
                var before = i > 0 ? line.pipes().get(i - 1) : null;
                var after = i + 1 < line.pipes().size() ? line.pipes().get(i + 1) : null;
                if (before == null || after == null) {
                    var end = before == null ? line.start() : line.finish();
                    assertNotNull(end, e + ": " + f.name() + " at a line's open end");
                    if (before == null) before = end.at();
                    else after = end.at();
                }
                assertEquals(f.at().subtract(before), after.subtract(f.at()), e + ": " + f.name() + " is not on a straight pipe");
                var flow = after.subtract(f.at());
                var along = Direction.fromDelta(flow.getX(), flow.getY(), flow.getZ());
                assertTrue(f.outlet() == along || f.outlet() == along.getOpposite(), e + ": " + f.name() + "'s outlet is off its line");
            }
            for (var p : plan.probes()) if (p.at() != null) assertTrue(pipeLine.containsKey(p.at()), e + ": probe " + p.name() + " on no pipe");
        }
        assertTrue(plans > 0, "no plan checked");
    }
}
