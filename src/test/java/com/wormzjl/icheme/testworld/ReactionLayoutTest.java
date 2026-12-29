package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.science.control.WallShapes;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.testworld.ControlYard.Box;
import com.wormzjl.icheme.testworld.RefineryPlot.Lot;
import com.wormzjl.icheme.testworld.RefineryPlot.Side;
import com.wormzjl.icheme.testworld.UnitPlan.Foot;
import com.wormzjl.icheme.testworld.UnitPlan.Item;
import com.wormzjl.icheme.testworld.UnitPlan.Kind;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The reaction test world as a refinery (batch 2026-12-25-amine-absorption, {@code TEST_WORLD_LAYOUT_PLAN.md}): the distances of its section 2 and the plot of its section 1, asked of the blocks each piece takes
 * at its present size. The distances are written out here a second time on purpose: the plan's own constants are what this holds.
 */
final class ReactionLayoutTest {
    private static final BlockPos SPAWN = new BlockPos(13, -59, -7);
    private final RefineryPlot plot = RefineryPlot.of(SPAWN);

    /** The world's units with every piece {@code more} blocks larger each way. */
    private static List<Lot> grown(int more, int main) {
        return List.of(new Lot("U-500", Side.WEST, UnitPlans.cracker(grown(HydroCrackerUnit.SIZED, more), main)), new Lot("U-400", Side.WEST, UnitPlans.residue(grown(HydroResidueUnit.SIZED, more), main)),
                new Lot("U-300", Side.WEST, UnitPlans.diesel(grown(HydroUnit.SIZED, more), main)), new Lot("U-800", Side.EAST, UnitPlans.hydrogen(grown(HydrogenUnit.SIZED, more), main)),
                new Lot("U-600", Side.EAST, UnitPlans.treating(grown(TreatingUnit.SIZED, more), main)), new Lot("U-700", Side.EAST, UnitPlans.sourWater(grown(SourWaterUnit.SIZED, more), main)));
    }

    private static UnitPlans.Feet grown(HydroUnit.Sized sized, int more) {
        var feet = UnitPlans.feet(sized);
        return (tag, row) -> {
            var foot = feet.of(tag, row);
            return new Foot(foot.x0(), foot.x1() + more, foot.z0(), foot.z1() + more);
        };
    }

    /** The free blocks between two boxes on the ground, corner to corner; under 0 where they meet. */
    private static double apart(Box a, Box b) {
        int x = Math.max(b.x0() - a.x1(), a.x0() - b.x1()) - 1, z = Math.max(b.z0() - a.z1(), a.z0() - b.z1()) - 1;
        return x < 0 && z < 0 ? Math.max(x, z) : Math.hypot(Math.max(x, 0), Math.max(z, 0));
    }

    private static double rule(Item a, Item b) {
        var kinds = List.of(a.kind(), b.kind());
        if (kinds.contains(Kind.HEATER)) {
            var pair = List.of(a.tag(), b.tag());
            // A heater stands by what it feeds.
            if (pair.contains("H-503") && pair.contains("T-501")) return 10;
            if (kinds.contains(Kind.REACTOR)) return 2;
            return kinds.contains(Kind.COMPRESSOR) ? 22 : 15;
        }
        if (kinds.contains(Kind.COMPRESSOR)) return 7;
        return kinds.contains(Kind.PUMP) ? 1 : 2;
    }

    private static List<String> tooNear(RefineryPlot plot) {
        var wrong = new ArrayList<String>();
        for (var place : plot.places()) {
            var items = List.copyOf(place.lot.plan().items());
            for (int i = 0; i < items.size(); i++) for (int j = 0; j < i; j++) {
                double free = apart(place.ground(items.get(i)), place.ground(items.get(j))), asked = rule(items.get(i), items.get(j));
                if (free < asked) wrong.add(items.get(i).tag() + " stands " + free + " from " + items.get(j).tag() + ", " + asked + " asked");
            }
        }
        return wrong;
    }

    /** Heaters 15 from all but what they feed and 22 from compressors, compressors 7, vessels 2, pumps 1: as sized, and with every piece one, two and three blocks larger each way. */
    @Test
    void everyPieceKeepsItsDistance() {
        assertEquals(List.of(), tooNear(plot));
        for (int k = 1; k <= 3; k++) {
            int more = k;
            assertEquals(List.of(), tooNear(RefineryPlot.piled(main -> grown(more, main), SPAWN)), more + " blocks larger");
        }
    }

    /** The order beside each rack does not depend on the sizes. */
    @Test
    void aLargerPieceKeepsTheOrder() {
        for (var larger : RefineryPlot.piled(main -> grown(3, main), SPAWN).places()) {
            var plan = plot.place(larger.lot.name()).lot.plan();
            for (boolean north : new boolean[]{true, false}) assertEquals(order(plan, north), order(larger.lot.plan(), north), larger.lot.name());
        }
    }

    private static List<String> order(UnitPlan plan, boolean north) {
        return plan.items().stream().filter(i -> i.z1() < 0 == north && i.kind() != Kind.HEATER && i.kind() != Kind.COOLER).sorted(Comparator.comparingInt(Item::d0)).map(Item::tag).toList();
    }

    /** What stands beside a rack is 3 off it, a pump 1; the rack reaches past every piece of its two rows. */
    @Test
    void theRackIsClear() {
        for (var place : plot.places()) {
            var rack = place.rack();
            int north = rack.side, south = rack.side + rack.width - 1;
            assertEquals(place.lot.plan().width, rack.width);
            for (var item : place.lot.plan().items()) {
                var ground = place.ground(item);
                double free = apart(new Box(rack.first, SPAWN.getY(), north, rack.last, SPAWN.getY(), south), ground);
                assertTrue(free >= (item.kind() == Kind.PUMP ? 1 : 3), item.tag() + " stands " + free + " from its rack");
                if (item.kind() != Kind.REACTOR && item.kind() != Kind.HEATER) assertTrue(rack.first <= ground.x0() && ground.x1() <= rack.last, item.tag() + " is past the rack's end");
            }
        }
    }

    /** An exchanger's bundle is drawn away from the rack, its shell's length and one block: nothing stands there. */
    @Test
    void everyBundleCanBeDrawn() {
        for (var place : plot.places()) for (var item : place.lot.plan().items()) {
            if (!item.tag().startsWith("E-")) continue;
            boolean north = item.z1() < 0;
            int out = item.foot().across() + 1;
            var drawn = Box.of(place.at(item.d0(), north ? item.z0() - out : item.z1() + 1), place.at(item.d1(), north ? item.z0() - 1 : item.z1() + out));
            for (var other : place.lot.plan().items()) assertTrue(!drawn.intersects(place.ground(other)), item.tag() + "'s bundle meets " + other.tag());
        }
    }

    /** The places in the world are the plan's: each piece's blocks counted from its origin, and nothing over the unit's own ground. */
    @Test
    void aPiecesOriginStandsInItsPlace() {
        for (var place : plot.places()) for (var item : place.lot.plan().items()) {
            var origin = place.origin(item.tag());
            var foot = item.foot();
            assertEquals(place.ground(item), Box.of(origin.offset(foot.x0(), 0, foot.z0()), origin.offset(foot.x1(), 0, foot.z1())), item.tag());
            var ground = place.ground();
            assertTrue(ground.contains(place.ground(item).low()) && ground.contains(place.ground(item).high()), item.tag() + " is off its unit's ground");
        }
    }

    /** The ground written down for a column holds its rig's own units, by the rig's layout, and four blocks round them. */
    @Test
    void aColumnsGroundHoldsItsRig() {
        var catalog = HydroSizing.CATALOG;
        holds(UnitPlans.DIESEL_STRIPPER, HydroUnit.options(catalog, HydroUnit.SIZED));
        holds(UnitPlans.CRACKER_COLUMN, HydroCrackerUnit.options(catalog, HydroCrackerUnit.SIZED));
        holds(UnitPlans.REGENERATOR, TreatingUnit.options(catalog, TreatingUnit.SIZED));
        holds(UnitPlans.WATER_STRIPPER, SourWaterUnit.options(catalog, SourWaterUnit.SIZED));
    }

    /** The ground written down for a loop absorber is its own, as it is designed on its unit's settled streams. */
    @Test
    void anAbsorbersGroundIsItsOwn() throws Exception {
        for (var unit : Map.of(HydroUnit.ABSORBER, HydroUnit.simulatorCase(), HydroResidueUnit.ABSORBER, HydroResidueUnit.simulatorCase(), HydroCrackerUnit.ABSORBER, HydroCrackerUnit.simulatorCase()).entrySet()) {
            var absorber = unit.getKey();
            var body = SheetBody.unpack(unit.getValue());
            var streams = SimulatorResults.read(body.results(), FlowsheetFile.read(body.sheet()), HydroSizing.MODEL).run().streams();
            var shape = HydroSizing.on(() -> absorber.shape(absorber.design(HydroSizing.CATALOG, streams, absorber.pressure()), Heading.SOUTH));
            assertEquals(Foot.of(shape), UnitPlans.tower(absorber), absorber.tag());
        }
    }

    private static void holds(Foot foot, CrudeUnitPlant.Options options) {
        // The layout's box is 16 blocks round the units.
        BlockPos low = options.layout().below(), high = options.layout().above();
        assertTrue(foot.x0() <= low.getX() + 12 && foot.x1() >= high.getX() - 12 && foot.z0() <= low.getZ() + 12 && foot.z1() >= high.getZ() - 12, foot + " for " + low + " to " + high);
    }

    /** What a pump draws by, a cooler takes in by and a drum gives its liquid by looks to the rack; an exchanger's bundle comes out away from it, and a pump's motor stands there. */
    @Test
    void thePiecesLookToTheRack() {
        for (var row : UnitPlan.Row.values()) {
            var rack = row == UnitPlan.Row.NORTH ? Heading.SOUTH : Heading.NORTH;
            assertEquals(rack, UnitPlans.front(SourWaterUnit.SIZED.shape(SourWaterUnit.DRUM), row));
            assertEquals(rack, UnitPlans.front(SourWaterUnit.SIZED.shape(SourWaterUnit.WASH_PUMP), row));
            assertEquals(rack, UnitPlans.front(TreatingUnit.SIZED.shape(TreatingUnit.LEAN_COOLER), row));
            assertEquals(rack, UnitPlans.front(HydrogenUnit.SIZED.shape(HydrogenUnit.ADSORBERS), row));
            assertNotEquals(rack, UnitPlans.front(TreatingUnit.SIZED.shape(TreatingUnit.EXCHANGER), row));
        }
        // The motor behind the pump: its foot reaches back from its origin's row, not to the rack.
        var feet = UnitPlans.feet(SourWaterUnit.SIZED);
        assertTrue(feet.of(SourWaterUnit.FEED_PUMP, UnitPlan.Row.NORTH).z0() < 0 && feet.of(SourWaterUnit.WASH_PUMP, UnitPlan.Row.SOUTH).z0() == 0);
    }

    /** What makes U-400's products until its columns come stands on the ground kept for them, at the distances of the rest; that ground grows with its pieces and is never under 30 by 32. */
    @Test
    void theProductSectionStandsOnTheColumnsGround() {
        for (int more = 0; more <= 3; more++) {
            var place = RefineryPlot.piled(piece(more), SPAWN).place("U-400");
            var plan = place.lot.plan();
            var ground = plan.item(UnitPlans.PRODUCT_PLACE);
            assertTrue(ground.d1() - ground.d0() >= 29 && ground.z1() - ground.z0() >= 31, ground.toString());
            var held = List.copyOf(plan.held());
            assertEquals(5, held.size());
            for (var item : held) {
                assertTrue(ground.d0() <= item.d0() && item.d1() <= ground.d1() && ground.z0() <= item.z0() && item.z1() <= ground.z1(), item + " is off " + ground);
                assertEquals(place.ground(item).low().getX(), place.origin(item.tag()).getX() + item.foot().x0(), item.tag());
                for (var other : held) if (other != item) assertTrue(apart(place.ground(item), place.ground(other)) >= rule(item, other), item.tag() + " by " + other.tag());
            }
            // The condensate runs down to the drum: the condenser stands behind it.
            var drum = plan.item("D-406");
            var condenser = plan.item("A-402");
            assertTrue(condenser.z1() < drum.z0() && condenser.d0() <= drum.d1() && drum.d0() <= condenser.d1(), condenser + " and " + drum);
        }
    }

    private static java.util.function.IntFunction<List<Lot>> piece(int more) {
        return main -> grown(more, main);
    }

    /** Each piece of a unit's sizes stands, but those the ground of a column holds and U-500's that its one loop has no more. */
    @Test
    void everySizedPieceStands() {
        assertEquals(List.of(), missing("U-300", HydroUnit.SIZED));
        assertEquals(List.of(), missing("U-400", HydroResidueUnit.SIZED));
        assertEquals(List.of(), missing("U-600", TreatingUnit.SIZED));
        assertEquals(List.of(), missing("U-700", SourWaterUnit.SIZED));
        assertEquals(List.of(), missing("U-800", HydrogenUnit.SIZED));
    }

    private List<String> missing(String unit, HydroUnit.Sized sized) {
        var placed = new HashSet<String>();
        var plan = plot.place(unit).lot.plan();
        plan.items().forEach(i -> placed.add(i.tag()));
        plan.held().forEach(i -> placed.add(i.tag()));
        // A column's members go by its tag and their own name; a valve lies in its line.
        return sized.units().keySet().stream().filter(tag -> tag.matches("[A-Z]-\\d+") && !tag.startsWith("V-") && !placed.contains(tag)).sorted().toList();
    }

    // ---- the plot ------------------------------------------------------------------------------------------------------------

    @Test
    void theUnitsStandOnBothSidesOfTheMainRack() {
        assertEquals(List.of("U-500", "U-400", "U-300", "U-800", "U-600", "U-700"), plot.places().stream().map(p -> p.lot.name()).toList());
        var units = ReactionTestWorld.UNITS.stream().map(ReactionTestWorld.Unit::name).toList();
        assertTrue(units.containsAll(plot.places().stream().map(p -> p.lot.name()).toList()) && units.size() == plot.places().size(), "the world's units");
        for (var a : plot.places()) {
            var ground = a.ground();
            assertTrue(ground.x1() - ground.x0() < 200 && ground.z1() - ground.z0() < 200, a.lot.name() + " is over 200 on a side: " + ground);
            for (var b : plot.places()) if (a != b) assertTrue(apart(ground, b.ground()) >= (a.lot.side() == b.lot.side() ? 20 : 36), a.lot.name() + " and " + b.lot.name());
        }
        assertEquals(30, plot.controlRoom().z0() - plot.places().stream().mapToInt(p -> p.ground().z1()).max().orElseThrow() - 1);
    }

    /** A road carries no equipment, no unit's ground, no leg of a rack and no Control station. */
    @Test
    void theRoadsAreFree() {
        var legs = new ArrayList<BlockPos>();
        var racks = new ArrayList<PipeRack>(List.of(plot.mainRack()));
        racks.add(plot.cableBridge());
        plot.places().forEach(p -> racks.add(p.rack()));
        for (var rack : racks) for (var at : rack.bays()) if (at.getY() == SPAWN.getY()) legs.add(at);
        for (var road : plot.roads()) {
            assertTrue(Math.min(road.x1() - road.x0(), road.z1() - road.z0()) == 5, "six wide: " + road);
            for (var at : legs) assertFalse(road.contains(at), "a leg on the road at " + at);
            for (var place : plot.places()) {
                assertFalse(road.intersects(place.ground()), "a road over " + place.lot.name());
            }
            assertFalse(road.intersects(plot.controlRoom()), "a road through the control room: " + road);
        }
        // Over a road nothing is lower than five blocks: the lowest tier.
        for (var rack : racks) assertTrue(rack.tiers().getFirst() - SPAWN.getY() >= RefineryPlot.ROOM);
    }

    /** A unit's rack ends one block beside the main rack, a block lower at each tier, so each is a frame of its own and a line steps up by one between them. */
    @Test
    void aUnitsRackComesToTheMainRack() {
        var main = plot.mainRack();
        for (var place : plot.places()) {
            var rack = place.rack();
            int gap = place.lot.side() == Side.WEST ? main.side - rack.last : rack.first - (main.side + main.width - 1);
            assertEquals(2, gap, place.lot.name());
            assertTrue(main.first <= rack.side && rack.side + rack.width - 1 <= main.last, place.lot.name() + " is past the main rack's end");
            for (int k = 0; k < Math.min(main.tiers().size(), rack.tiers().size()); k++) assertEquals(1, main.tiers().get(k) - rack.tiers().get(k));
        }
    }

    /**
     * The racks are narrow and their lines pile up on them (owner, 2026-12-29): each three bays wide, tiers two apart from the first level over the clear room, the main rack's a block higher; liquids under gases, a
     * fifth of every tier free at its fullest place, no tier empty. The corridor and its roads keep their places whatever the rack's width is.
     */
    @Test
    void theLinesPileUpOnNarrowRacks() {
        var main = plot.mainRack();
        assertEquals(3, main.width);
        assertEquals(List.of(6, 8), main.tiers().stream().map(y -> y - SPAWN.getY()).toList());
        piled("the main rack", main, 6, RackLines.loads(plot));
        for (var place : plot.places()) {
            var rack = place.rack();
            assertEquals(3, rack.width, place.lot.name());
            piled(place.lot.name(), rack, 5, place.lot.plan().loads(RefineryPlot.first(place.lot.side(), plot.width), lines(place.lot.name())));
        }
        // U-400's and U-500's follow from sizes that are to come.
        assertEquals(List.of(2, 2, 2, 1), List.of("U-300", "U-600", "U-700", "U-800").stream().map(unit -> plot.place(unit).rack().tiers().size()).toList());
        var wide = new RefineryPlot(UnitPlans.lots(10), SPAWN, 10);
        assertEquals(wide.places().getFirst().limit().getX(), plot.places().getFirst().limit().getX());
        assertEquals(wide.controlRoom(), plot.controlRoom());
    }

    private static List<UnitPlan.Carried> lines(String unit) {
        return switch (unit) {
            case "U-300" -> UnitPlans.dieselLines();
            case "U-400" -> UnitPlans.residueLines();
            case "U-500" -> UnitPlans.crackerLines();
            case "U-600" -> UnitPlans.treatingLines();
            case "U-700" -> UnitPlans.sourWaterLines();
            default -> UnitPlans.hydrogenLines();
        };
    }

    private static void piled(String what, PipeRack rack, int first, List<RackTiers.Load> loads) {
        assertTrue(rack.tiers().size() <= 6, what);
        for (int k = 0; k < rack.tiers().size(); k++) {
            int height = rack.tiers().get(k);
            assertEquals(SPAWN.getY() + first + 2 * k, height, what);
            assertTrue(loads.stream().anyMatch(load -> rack.tier(load.line()) == height), what + " has an empty tier at " + height);
        }
        for (var a : loads) for (var b : loads) {
            if (a.kind() < b.kind()) assertTrue(rack.tier(a.line()) < rack.tier(b.line()), what + ": " + a.line() + " lies over the gas " + b.line());
        }
        for (var tier : rack.tiers()) {
            var on = loads.stream().filter(load -> rack.tier(load.line()) == tier).toList();
            assertEquals(1, on.stream().map(RackTiers.Load::kind).distinct().count(), what + ": liquid and gas on one tier");
        }
    }

    /** Lines of two positions, twelve to a tier of three bays: four to a tier, the fifth starts a second, on which half of them then lie; past six tiers the rack is a bay wider and what stands beside it moves out. */
    @Test
    void aLaterLinePilesARackHigher() {
        assertEquals(List.of(3, 1), shape(carrying(4)));
        assertEquals(List.of(3, 2), shape(carrying(5)));
        var on = new ArrayList<>(carrying(8).tiers().values());
        assertEquals(4, on.stream().filter(seat -> seat.tier() == 0).count(), "spread evenly");
        var six = carrying(24);
        var more = carrying(25);
        assertEquals(List.of(3, 6), shape(six));
        assertEquals(4, more.width);
        assertEquals(1, (more.south() - more.north()) - (six.south() - six.north()));
        assertEquals(5 + 2 * 5, six.top());
    }

    private static List<Integer> shape(UnitPlan plan) {
        return List.of(plan.width, RackTiers.count(plan.tiers()));
    }

    private static UnitPlan carrying(int lines) {
        var out = new ArrayList<UnitPlan.Carried>();
        for (int i = 0; i < lines; i++) out.add(new UnitPlan.Carried("line " + i, RackTiers.LIQUIDS, .25, UnitPlan.LIMIT_END, "P-1"));
        return UnitPlan.piled(-15, out, width -> new UnitPlan(width).next(UnitPlan.Row.NORTH, "P-1", Kind.PUMP, Foot.plot(3, 5), 80).next(UnitPlan.Row.SOUTH, "P-2", Kind.PUMP, Foot.plot(3, 5), 80).rack(2));
    }

    /**
     * The clear room under the racks (owner, 2026-12-29): a pipe comes no lower beside or under a unit's rack than 4 over the ground, one block higher at the main rack, never over a road; and from there to the ground
     * every cell under it, between the legs, is among those no line may take.
     */
    @Test
    void theRoomUnderTheRacksIsClear() {
        var main = plot.mainRack();
        for (var place : plot.places()) {
            var rack = place.rack();
            // The unit's own lines too, each from its end at the limit and its piece.
            for (var load : place.lot.plan().loads(RefineryPlot.first(place.lot.side(), plot.width), lines(place.lot.name()))) for (var leg : load.legs())
                clear(rack, rack.ride(load.line(), load.bore(), place.at(leg.from().getX(), 0), place.at(leg.to().getX(), 0)), 4, load.line());
        }
        for (var load : RackLines.loads(plot)) for (var leg : load.legs()) clear(main, main.ride(load.line(), load.bore(), leg.from(), leg.to()), 5, load.line());
    }

    private void clear(PipeRack rack, PipeRack.Run run, int lowest, String line) {
        var under = new HashSet<>(rack.under());
        var below = new ArrayList<>(List.of(run.before(), run.after()));
        for (var at : run.cells()) if (at.getY() < rack.tiers().getFirst()) below.add(at);
        for (var at : below) {
            int height = at.getY() - SPAWN.getY();
            assertTrue(height >= lowest, line + " meets the rack at " + height);
            if (height > lowest || !under.contains(at.atY(SPAWN.getY() + 1))) continue;
            for (int y = 0; y < lowest; y++) assertTrue(under.contains(at.atY(SPAWN.getY() + y)), line + " has a cell under it that is not kept free at " + y);
            for (var road : plot.roads()) assertFalse(road.contains(at.atY(SPAWN.getY())), line + " comes on over a road at " + at);
        }
    }

    /** Legs every six blocks, and twelve at the most over a road. */
    @Test
    void noRackSpansTooFar() {
        var racks = new ArrayList<PipeRack>(List.of(plot.mainRack()));
        racks.add(plot.cableBridge());
        plot.places().forEach(p -> racks.add(p.rack()));
        for (var rack : racks) {
            int last = rack.first;
            assertTrue(rack.leg(rack.first) && rack.leg(rack.last), "a leg at each end");
            for (int s = rack.first; s <= rack.last; s++) if (rack.leg(s)) {
                assertTrue(s - last <= 12, "no leg from " + last + " to " + s);
                last = s;
            }
        }
    }

    /** The central control room: three big screens the mod can form, before each its unit's station, the other three beside those, the six simulators behind the operators; a clear strip round it all, a road to it. */
    @Test
    void theControlRoomHoldsTheScreensAndTheStations() {
        var room = plot.controlRoom();
        assertTrue(room.x1() - room.x0() == 35 && room.z1() - room.z0() == 19, "36 by 20: " + room);
        assertTrue(RefineryPlot.SCREEN_COLUMNS <= WallShapes.MAX_COLS && RefineryPlot.SCREEN_ROWS <= WallShapes.MAX_ROWS);
        var taken = new HashSet<BlockPos>();
        for (int k = 0; k < 3; k++) for (int c = 0; c < RefineryPlot.SCREEN_COLUMNS; c++) {
            var at = plot.screen(k).east(c);
            assertTrue(taken.add(at) && taken.add(at.above()), "two screens on one cell");
            assertTrue(at.getX() >= room.x0() && at.getX() <= room.x1());
        }
        for (int k = 1; k < 3; k++) assertTrue(plot.screen(k).getX() - plot.screen(k - 1).getX() > RefineryPlot.SCREEN_COLUMNS, "two screens that touch would form one");
        for (var place : plot.places()) {
            var stand = place.station();
            for (var at : List.of(stand.at(), stand.board())) {
                assertTrue(taken.add(at), "two things at " + at);
                assertTrue(room.contains(at), place.lot.name());
            }
            int k = RefineryPlot.SCREENS.indexOf(place.lot.name());
            if (k >= 0) assertTrue(Math.abs(stand.at().getX() - plot.screen(k).getX() - RefineryPlot.SCREEN_COLUMNS / 2) <= 1, place.lot.name() + " stands before its screen");
        }
        for (int i = 0; i < 6; i++) assertTrue(taken.add(plot.simulator(i)) && room.contains(plot.simulator(i)) && plot.simulator(i).getZ() > plot.places().getFirst().station().at().getZ() + 2, "room for an operator");
        for (var at : taken) assertTrue(at.getZ() - room.z0() >= 3 && room.z1() - at.getZ() >= 3, "a clear strip north and south of " + at);
        assertTrue(plot.roads().stream().anyMatch(road -> road.z1() == room.z0() - 1), "a road reaches it");
        assertFalse(room.contains(SPAWN));
        var ground = plot.ground(44);
        assertTrue(ground.contains(SPAWN) && ground.contains(room.low()) && ground.contains(room.high()));
        for (var road : plot.roads()) assertTrue(ground.contains(road.low()) && ground.contains(road.high()));
    }

    /** Each unit's signal cable goes from its own ground to the control room, a cell at a time, on the racks and through none, and meets no other's; the station's own search has only the room to go through. */
    @Test
    void everyUnitsSignalsReachTheControlRoom() {
        var bays = new HashSet<BlockPos>(plot.mainRack().bays());
        bays.addAll(plot.cableBridge().bays());
        plot.places().forEach(p -> bays.addAll(p.rack().bays()));
        var taken = new HashSet<BlockPos>();
        for (var place : plot.places()) {
            var trunk = place.trunk();
            for (int i = 0; i < trunk.size(); i++) {
                assertTrue(taken.add(trunk.get(i)), place.lot.name() + "'s cable meets another at " + trunk.get(i));
                assertFalse(bays.contains(trunk.get(i)), place.lot.name() + "'s cable is in a rack's bay at " + trunk.get(i));
                if (i > 0) assertEquals(1, trunk.get(i).distManhattan(trunk.get(i - 1)));
            }
            var ground = place.ground();
            assertTrue(ground.contains(trunk.getFirst().atY(SPAWN.getY())), place.lot.name() + "'s cable begins on its ground");
            assertTrue(plot.controlRoom().contains(trunk.getLast()));
            // It lies on steel, or on the cable of the row under it, but for the step from its unit's rack to the main one, the block from that to the bridge, and the way down at the room.
            int step = place.at(RefineryPlot.first(place.lot.side(), plot.width) - 1, 0).getX();
            for (var at : trunk) assertTrue(at.getX() == step || at.getZ() == plot.mainRack().last + 1 || at.getZ() >= plot.room || rests(at, bays), place.lot.name() + "'s cable hangs free at " + at);
        }
    }

    /** {@code rack} with no place kept for the lines of its plan. */
    private static PipeRack unplanned(PipeRack rack) {
        var bare = rack.mark();
        rack.back(new PipeRack.Mark(bare.lanes(), bare.turns(), bare.ends(), Map.of()));
        return rack;
    }

    /** Whether a bay stands under {@code at}, or under the row of cables a cable there lies on. */
    private static boolean rests(BlockPos at, HashSet<BlockPos> bays) {
        return bays.contains(at.below()) || bays.contains(at.below(2));
    }

    /** From each unit to each other a line rides the three racks in turn: off one it finds the next. */
    @Test
    void aLineGoesFromUnitToUnitByTheRacks() {
        for (var a : plot.places()) for (var b : plot.places()) {
            if (a == b) continue;
            for (int k = 0; k < Math.min(plot.mainRack().tiers().size(), Math.min(a.rack().tiers().size(), b.rack().tiers().size())); k++) {
                var main = unplanned(plot.mainRack());
                PipeRack from = unplanned(a.rack()), to = unplanned(b.rack());
                var off = from.ride(from.tiers().get(k), .15, a.at(3, 6), main.nearest(a.at(3, 6)));
                assertTrue(main.first <= main.station(off.after()) && main.station(off.after()) <= main.last);
                assertEquals(a.lot.side() == Side.WEST ? -1 : main.width, main.column(off.after()), "it ends in the gap beside the main rack");
                var along = main.ride(main.tiers().get(k), .15, off.after(), to.nearest(off.after()));
                assertEquals(main.tiers().get(k) - 1, along.before().getY());
                assertEquals(off.after().getY(), along.before().getY(), "it goes over on its height");
                var on = to.ride(to.tiers().get(k), .15, along.after(), b.at(3, 6));
                assertEquals(along.after().getY(), on.before().getY());
                assertEquals(b.lot.side() == Side.WEST ? -1 : main.width, main.column(on.before()));
            }
        }
    }
}
