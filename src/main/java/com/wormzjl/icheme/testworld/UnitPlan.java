package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

/**
 * Where a unit's equipment stands beside its pipe rack, worked out from its sizes and the distances a refinery keeps (batch 2026-12-25-amine-absorption, {@code TEST_WORLD_LAYOUT_PLAN.md}, sections 2 and 8).
 * It holds places only. What is given is the order: each item takes the first place out from the battery limit that keeps its distance from all that stand already, so a unit sized again keeps its order and
 * its distances.
 *
 * <p>{@code d} counts blocks out from the battery limit, 0 the first of the unit's ground; {@code z} counts them from the rack's centre line, north below 0. The rack takes {@link #rackNorth} to
 * {@link #rackSouth}: a narrow one, with the unit's lines piled tier on tier ({@link #piled}). A unit west of the main rack has its {@code d} to the west, one east of it to the east: nothing is turned, only told off the other way.
 */
final class UnitPlan {
    /** The least and the most bays a unit's rack has across: one more only where its lines would need more than {@link RackTiers#MOST} tiers. */
    static final int NARROWEST = 3, WIDEST = 6;
    /** Its first tier over the ground, the first level over the clear room. */
    static final int FIRST_TIER = RefineryPlot.ROOM;
    /** Free blocks between the rack and what stands beside it; a pump stands closer, by the straight run out of its nozzles alone. */
    static final int OFF_RACK = 3, PUMP_OFF_RACK = HydroUnitRig.RUN;
    /** The ground of the lines' valves, meters and tees at the battery limit, and the free ground round the unit. */
    static final int LIMIT = 6, VERGE = 4;
    /** How far apart along the rack a line's two ends may lie and the line still run beside it: two spans between legs. A longer one goes by the rack. */
    static final int DIRECT = 2 * PipeRack.LEGS;
    /** Free blocks kept beside a piece for a line that others join or leave by a tee, as no tee stands on a rack. */
    static final int TEES = 6;
    /** Free blocks round a fired heater: from anything, from a compressor, from the column it feeds. */
    static final int HEATER = 15, HEATER_COMPRESSOR = 22, HEATER_COLUMN = 10;
    /** Free blocks round a compressor, between two vessels, round a pump. */
    static final int COMPRESSOR = 7, VESSEL = 2, PUMP = 1;
    /** The motor a compressor's place is kept for, kW, and a plunger pump's: over every drive the units have. */
    private static final double COMPRESSOR_MOTOR = 1000, PLUNGER_MOTOR = 500;

    /** Where a line begins or ends that is at no piece: at the battery limit, past the rack's far end, over the corridor at the main rack. */
    static final String LIMIT_END = "limit", FAR_END = "far end", CORRIDOR = "corridor";

    /**
     * A line that may ride the unit's rack.
     *
     * @param line its name on the unit's rig
     * @param kind what it carries, {@link RackTiers#LIQUIDS} or {@link RackTiers#GASES}
     * @param bore m
     * @param from a piece's tag, or one of {@link #LIMIT_END}, {@link #FAR_END}, {@link #CORRIDOR}; {@code to} the same
     */
    record Carried(String line, int kind, double bore, String from, String to) {
        /** Whether it goes over the corridor to the main rack. */
        boolean over() {
            return from.equals(CORRIDOR) || to.equals(CORRIDOR);
        }

        /** Its name on the rack: a line of the unit's own and the line between the units that goes on from it may be called alike. */
        String onRack() {
            return over() ? UnitPlan.over(line) : line;
        }
    }

    /** The name on a unit's rack of the line {@code line} between the units. */
    static String over(String line) {
        return CORRIDOR + " " + line;
    }

    enum Kind {HEATER, REACTOR, VESSEL, COOLER, COMPRESSOR, PUMP, COLUMN}

    enum Row {NORTH, SOUTH}

    /** The blocks a piece takes on the ground, from its origin: x and z, both ends in it. */
    record Foot(int x0, int x1, int z0, int z1) {
        Foot {
            if (x1 < x0 || z1 < z0) throw new IllegalArgumentException("An empty foot");
        }

        /** A plot of ground {@code along} the rack and {@code across} it, its origin its low corner. */
        static Foot plot(int along, int across) {
            return new Foot(0, along - 1, 0, across - 1);
        }

        /** {@code shape}'s as it stands, a pump's or a compressor's with the shaft and the motor on its driven end. */
        static Foot of(EquipmentShape shape) {
            int[] e = HydroUnitRig.body(shape);
            int x0 = e[0], x1 = e[1], z0 = e[4], z1 = e[5];
            double kilowatts = switch (shape.kind()) {
                case PUMP -> PlantBuilder.motorKilowatts(shape);
                case PLUNGER_PUMP -> PLUNGER_MOTOR;
                case COMPRESSOR -> COMPRESSOR_MOTOR;
                default -> 0;
            };
            if (kilowatts > 0) for (var shaft : ShapeRasterizer.shafts(shape)) {
                if (shaft.role() != EquipmentShape.ShaftEnd.Role.DRIVEN_INPUT) continue;
                var design = UnitDesign.of(EquipmentShape.Kind.MOTOR);
                double size = design.snap(kilowatts);
                var heading = shaft.dx() != 0 ? EquipmentShape.Heading.EAST : EquipmentShape.Heading.NORTH;
                int[] m = HydroUnitRig.body(EquipmentShape.designed(EquipmentShape.Kind.MOTOR, size, design.defaultLength(size), heading, 0, ProcessUnit.Bank.ONE));
                // Beyond the coupling the shaft's block, then the motor's length; to its sides the motor about the shaft.
                int length = 1 + (shaft.dx() != 0 ? m[1] - m[0] : m[5] - m[4]) + 1, half = (shaft.dx() != 0 ? m[5] - m[4] : m[1] - m[0]) / 2 + 1;
                int ex = shaft.cell().x() + shaft.dx() * length, ez = shaft.cell().z() + shaft.dz() * length;
                x0 = Math.min(x0, shaft.dx() != 0 ? ex : shaft.cell().x() - half);
                x1 = Math.max(x1, shaft.dx() != 0 ? ex : shaft.cell().x() + half);
                z0 = Math.min(z0, shaft.dz() != 0 ? ez : shaft.cell().z() - half);
                z1 = Math.max(z1, shaft.dz() != 0 ? ez : shaft.cell().z() + half);
            }
            return new Foot(x0, x1, z0, z1);
        }

        int along() {
            return x1 - x0 + 1;
        }

        int across() {
            return z1 - z0 + 1;
        }
    }

    /** A piece in its place: the blocks {@code d0} to {@code d1} out from the limit and {@code z0} to {@code z1} across, all in it; {@code feeds}: of a heater, the column it stands nearer to. */
    record Item(String tag, Kind kind, Foot foot, int d0, int d1, int z0, int z1, @Nullable String feeds) {
        /** The free blocks between the two, corner to corner; under 0 where they stand on one another. */
        double gap(Item other) {
            int d = Math.max(other.d0 - d1, d0 - other.d1) - 1, z = Math.max(other.z0 - z1, z0 - other.z1) - 1;
            return d < 0 && z < 0 ? Math.max(d, z) : Math.hypot(Math.max(d, 0), Math.max(z, 0));
        }

        /** The free blocks the two keep between them. */
        int keeps(Item other) {
            if (kind == Kind.HEATER || other.kind == Kind.HEATER) {
                if (tag.equals(other.feeds) || other.tag.equals(feeds)) return HEATER_COLUMN;
                if (kind == Kind.REACTOR || other.kind == Kind.REACTOR) return VESSEL;
                return kind == Kind.COMPRESSOR || other.kind == Kind.COMPRESSOR ? HEATER_COMPRESSOR : HEATER;
            }
            if (kind == Kind.COMPRESSOR || other.kind == Kind.COMPRESSOR) return COMPRESSOR;
            return kind == Kind.PUMP || other.kind == Kind.PUMP ? PUMP : VESSEL;
        }
    }

    private final Map<String, Item> items = new LinkedHashMap<>();
    /** What stands on the ground of another item, by their tags ({@link #inside}): the item keeps the distances to the rest for them. */
    private final Map<String, Item> held = new LinkedHashMap<>();
    private int rack;
    /** The rack's bays across. */
    final int width;
    /** Each line's tier on the rack, the lowest 0 ({@link PipeRack#tier}). */
    private Map<String, RackTiers.Seat> tiers = Map.of();

    UnitPlan(int width) {
        this.width = width;
    }

    /** The rack's first and last column across, from the centre line. */
    int rackNorth() {
        return -(width / 2);
    }

    int rackSouth() {
        return rackNorth() + width - 1;
    }

    /**
     * The plan {@code order} gives, {@code lines} piled tier on tier on its rack; {@code first} is the rack's first bay out from the limit, over the corridor. The rack is {@link #NARROWEST} bays wide unless the lines
     * need more tiers than a rack may have.
     *
     * @throws IllegalStateException where no width does
     */
    static UnitPlan piled(int first, List<Carried> lines, IntFunction<UnitPlan> order) {
        for (int width = NARROWEST; width <= WIDEST; width++) {
            var plan = order.apply(width);
            var probe = plan.rack(RefineryPlot.Side.EAST, BlockPos.ZERO, first, ROAD, RackTiers.MOST);
            var tiers = RackTiers.pile(probe, plan.loads(first, lines));
            if (tiers == null) continue;
            plan.tiers = tiers;
            return plan;
        }
        throw new IllegalStateException("No rack up to " + WIDEST + " wide takes " + lines);
    }

    /** The road of the corridor under a rack, from the limit. */
    private static final List<PipeRack.Span> ROAD = List.of(new PipeRack.Span(-RefineryPlot.CLEAR - RefineryPlot.ROAD, -RefineryPlot.CLEAR - 1));

    /** Blocks under {@link #DIRECT} at which a line has a lane kept all the same: its nozzles may lie farther out than its pieces' middles, from which it is counted here. */
    private static final int CLOSE = 4;

    /** Those of {@code lines} whose ends lie far enough apart to ride, from the limit. */
    List<RackTiers.Load> loads(int first, List<Carried> lines) {
        var out = new ArrayList<RackTiers.Load>();
        for (var line : lines) {
            int a = line.over() ? -RefineryPlot.CLEAR : station(line.from()), b = line.over() ? first - 2 : station(line.to());
            if (line.over() || Math.abs(a - b) > DIRECT - CLOSE) out.add(new RackTiers.Load(line.onRack(), line.kind(), line.bore(), List.of(new RackTiers.Leg(new BlockPos(a, 0, 0), new BlockPos(b, 0, 0))), line.over()));
        }
        return out;
    }

    /** Each line's tier on the rack by its name there ({@link Carried#onRack}), the lowest 0. */
    Map<String, RackTiers.Seat> tiers() {
        return tiers;
    }

    /** The height of the rack's highest tier over the ground. */
    int top() {
        return FIRST_TIER + PipeRack.PITCH * (RackTiers.count(tiers) - 1);
    }

    /** How far out from the limit a line's end lies: a column's at its shell, another piece's at its middle. */
    private int station(String end) {
        if (end.equals(LIMIT_END)) return LIMIT - 2;
        if (end.equals(FAR_END)) return rack + VERGE - 2;
        var item = item(end);
        return item.kind() == Kind.COLUMN && item.foot().x0() < 0 ? item.d0() - item.foot().x0() : (item.d0() + item.d1()) / 2;
    }

    Collection<Item> items() {
        return items.values();
    }

    /** What stands on the ground of one of {@link #items}. */
    Collection<Item> held() {
        return held.values();
    }

    Item item(String tag) {
        var item = items.containsKey(tag) ? items.get(tag) : held.get(tag);
        if (item == null) throw new IllegalArgumentException("No place for " + tag + ": " + items.keySet() + " " + held.keySet());
        return item;
    }

    /** The rack's last bay out from the limit; 0 before {@link #rack(int)}. */
    int rack() {
        return rack;
    }

    /** How many blocks the unit's ground goes out: from the limit to {@link #VERGE} past what stands farthest. */
    int deep() {
        return Math.max(rack, items.values().stream().mapToInt(Item::d1).max().orElseThrow()) + VERGE + 1;
    }

    /** The ground's first and last block across, {@link #VERGE} past what stands there. */
    int north() {
        return Math.min(rackNorth(), items.values().stream().mapToInt(Item::z0).min().orElseThrow()) - VERGE;
    }

    int south() {
        return Math.max(rackSouth(), items.values().stream().mapToInt(Item::z1).max().orElseThrow()) + VERGE;
    }

    // ---- the places on a side of the main rack ----------------------------------------------------------------------------

    /** The block {@code d} out from the limit and {@code across} from the centre line, from where those are 0, on the ground of a unit on {@code side}. */
    static BlockPos at(RefineryPlot.Side side, int d, int across) {
        return new BlockPos(side == RefineryPlot.Side.WEST ? -d : d, 0, across);
    }

    /** Where {@code tag}'s origin stands from there: its blocks are then those of its place here. */
    BlockPos origin(RefineryPlot.Side side, String tag) {
        var item = item(tag);
        return new BlockPos((side == RefineryPlot.Side.WEST ? -item.d1() : item.d0()) - item.foot().x0(), 0, item.z0() - item.foot().z0());
    }

    /** The low and the high corner of the unit's ground from there. */
    BlockPos low(RefineryPlot.Side side) {
        return new BlockPos(side == RefineryPlot.Side.WEST ? 1 - deep() : 0, 0, north());
    }

    BlockPos high(RefineryPlot.Side side) {
        return new BlockPos(side == RefineryPlot.Side.WEST ? 0 : deep() - 1, 0, south());
    }

    /** The unit's rack from its bay {@code from} out, in the world, {@code limit} the block at the limit on the centre line; {@code roads} pass under it. */
    PipeRack rack(RefineryPlot.Side side, BlockPos limit, int from, List<PipeRack.Span> roads) {
        return rack(side, limit, from, roads, RackTiers.count(tiers)).carrying(tiers, limit.getX(), side == RefineryPlot.Side.EAST ? 1 : -1);
    }

    private PipeRack rack(RefineryPlot.Side side, BlockPos limit, int from, List<PipeRack.Span> roads, int count) {
        int a = limit.getX() + at(side, from, 0).getX(), b = limit.getX() + at(side, rack, 0).getX(), ground = limit.getY();
        return new PipeRack(true, Math.min(a, b), Math.max(a, b), limit.getZ() + rackNorth(), width, ground, roads, PipeRack.piled(ground + FIRST_TIER, count));
    }

    // ---- the order ---------------------------------------------------------------------------------------------------------

    /** {@code tag} next in {@code row}, by the rack's edge, not nearer to the limit than {@code from}. */
    UnitPlan next(Row row, String tag, Kind kind, Foot foot, int from) {
        return next(row, tag, kind, foot, from, 0, null);
    }

    /** The same, {@code back} blocks farther from the rack; {@code feeds}: of a heater, the column it may stand nearer to. */
    UnitPlan next(Row row, String tag, Kind kind, Foot foot, int from, int back, @Nullable String feeds) {
        for (int d = Math.max(from, LIMIT); ; d++) {
            var item = beside(row, tag, kind, foot, d, back, feeds);
            if (!clear(item)) continue;
            return add(item);
        }
    }

    /** The ground what stands here takes beside its rack, its origin its low corner: along from the end of the limit's strip, across from {@link #OFF_RACK} off the rack; at least {@code least}. */
    Foot plot(Foot least) {
        return Foot.plot(Math.max(least.along(), items.values().stream().mapToInt(Item::d1).max().orElseThrow() + 1 - LIMIT),
                Math.max(least.across(), rackNorth() - OFF_RACK - items.values().stream().mapToInt(Item::z0).min().orElseThrow()));
    }

    /** What {@code own}, a north row of the same rack, has stands on the ground of the item {@code place}, which is its {@link #plot}. */
    UnitPlan inside(String place, UnitPlan own) {
        var ground = item(place);
        int out = ground.d0() - LIMIT;
        for (var item : own.items()) {
            var moved = new Item(item.tag(), item.kind(), item.foot(), item.d0() + out, item.d1() + out, item.z0(), item.z1(), item.feeds());
            if (moved.d1() > ground.d1() || moved.z0() < ground.z0() || moved.z1() > ground.z1()) throw new IllegalStateException(moved + " is off " + ground);
            if (items.containsKey(item.tag()) || held.put(item.tag(), moved) != null) throw new IllegalArgumentException(item.tag() + " stands twice");
        }
        return this;
    }

    /** A make-up stage next in the south row: the frame {@code frame} by the rack's edge and its cooler {@code cooler} behind it, their middles in line. */
    UnitPlan stage(String frame, Foot machine, String cooler, Foot bundle, int from) {
        for (int d = Math.max(from, LIMIT); ; d++) {
            var first = beside(Row.SOUTH, frame, Kind.COMPRESSOR, machine, d, 0, null);
            int middle = d + machine.along() / 2 - bundle.along() / 2;
            var second = beside(Row.SOUTH, cooler, Kind.COOLER, bundle, middle, machine.across() + COMPRESSOR, null);
            if (middle < LIMIT || !clear(first) || !clear(second)) continue;
            add(first);
            return add(second);
        }
    }

    /** The rack from the main rack to {@code beyond} blocks past the last of the two rows. */
    UnitPlan rack(int beyond) {
        rack = items.values().stream().mapToInt(Item::d1).max().orElseThrow() + beyond;
        return this;
    }

    /** The reactors in one line across the rack's end: {@code north} beside the way out of the rack on the one side and, where the unit has two, {@code south} on the other. */
    UnitPlan reactors(String north, Foot foot, @Nullable String south, @Nullable Foot second) {
        if (rack == 0) throw new IllegalStateException("The rack comes first");
        for (int d = rack + 1 + OFF_RACK; ; d++) {
            var a = item(north, Kind.REACTOR, foot, d, rackNorth() - foot.across(), null);
            var b = south == null || second == null ? null : item(south, Kind.REACTOR, second, d, rackSouth() + 1, null);
            if (!clear(a) || b != null && !clear(b)) continue;
            add(a);
            return b == null ? this : add(b);
        }
    }

    /** Heater {@code tag} in the far corner outside its reactor {@code reactor}, their middles in line, as near to it as the others let it. */
    UnitPlan corner(String tag, Foot foot, String reactor) {
        var own = item(reactor);
        boolean north = own.z1() < 0;
        int d = Math.max(rack + 1 + OFF_RACK, (own.d0() + own.d1() + 1) / 2 - foot.along() / 2);
        for (int out = VESSEL; ; out++) {
            var item = item(tag, Kind.HEATER, foot, d, north ? own.z0() - out - foot.across() : own.z1() + 1 + out, null);
            if (clear(item)) return add(item);
        }
    }

    private Item beside(Row row, String tag, Kind kind, Foot foot, int d, int back, @Nullable String feeds) {
        int off = back + (kind == Kind.PUMP ? PUMP_OFF_RACK : OFF_RACK);
        return item(tag, kind, foot, d, row == Row.NORTH ? rackNorth() - off - foot.across() : rackSouth() + 1 + off, feeds);
    }

    private static Item item(String tag, Kind kind, Foot foot, int d, int z, @Nullable String feeds) {
        return new Item(tag, kind, foot, d, d + foot.along() - 1, z, z + foot.across() - 1, feeds);
    }

    private boolean clear(Item item) {
        return items.values().stream().allMatch(other -> item.gap(other) >= item.keeps(other));
    }

    private UnitPlan add(Item item) {
        if (items.putIfAbsent(item.tag(), item) != null) throw new IllegalArgumentException(item.tag() + " stands twice");
        return this;
    }
}
