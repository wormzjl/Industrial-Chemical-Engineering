package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.testworld.HydroUnitRig.End;
import com.wormzjl.icheme.testworld.RackLines.Header;
import com.wormzjl.icheme.testworld.RackLines.Route;
import com.wormzjl.icheme.testworld.RefineryPlot.Side;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The lines between the units on the refinery's racks, places only: which line goes through and which end on it, and that every one of them finds its lanes. */
final class RackLinesTest {
    private static final BlockPos SPAWN = new BlockPos(13, -59, -7);
    /** Where the units' ends lie across their racks' centre lines: U-300's as its rig has them, and U-400's and U-500's like them; U-400 has a second sour water, U-500 one gas loop. */
    private static final Map<String, Integer> UNITS = Map.of(HydroUnit.MAKEUP, 18, LoopAbsorber.PURGE, 21, LoopAbsorber.RICH, -7, LoopAbsorber.LEAN, -10, HydroUnit.SOUR_WATER, 9, HydroUnit.WASH_WATER, 6, HydroResidueUnit.OVERHEAD_WATER, 30,
            HydroCrackerUnit.SOUR_WATER, 9, HydroCrackerUnit.WASH_WATER, 6);
    private static final Map<Header, Integer> HOMES = Map.of(Header.HYDROGEN, -12, Header.PURGES, -8, Header.RICH, -7, Header.SOUR, -7, Header.WASH, 6);

    private final RefineryPlot plot = RefineryPlot.of(SPAWN);
    private final PipeRack main = plot.mainRack();
    private final Map<String, PipeRack> racks = RackLines.racks(plot);
    private final List<Route> all = RackLines.planned(plot, racks, this::end);

    /** {@code unit}'s end of {@code stream} at its battery limit; null where it has none. */
    private @Nullable End end(String unit, String stream) {
        Integer across = List.of("U-300", "U-400", "U-500").contains(unit) ? UNITS.get(stream) : null;
        for (var header : Header.values()) if (header.home.equals(unit) && header.stream.equals(stream)) across = HOMES.get(header);
        if (unit.equals("U-600")) for (int k = 0; k < TreatingUnit.LEAN_PUMPS.size(); k++) if (TreatingUnit.LEAN_PUMPS.get(k).lean().equals(stream)) across = 6 + 3 * k;
        if (across == null) return null;
        var place = plot.place(unit);
        return new End(place.at(1, across), place.lot.side() == Side.WEST ? Direction.EAST : Direction.WEST);
    }

    private boolean lean(Route route) {
        return TreatingUnit.LEAN_PUMPS.stream().anyMatch(pump -> pump.lean().equals(route.line()));
    }

    private List<Route> of(Header header) {
        return all.stream().filter(route -> route.header() == header && !lean(route)).toList();
    }

    /** One line of a header goes through to its home, at the header's bore; it is laid first, and each of the others ends on a line laid before it. */
    @Test
    void oneLineGoesThroughAndTheOthersEndOnIt() {
        for (var header : Header.values()) {
            var routes = of(header);
            assertEquals(header == Header.SOUR ? 4 : 3, routes.size(), header + "");
            assertEquals(1, routes.stream().filter(r -> r.home() != null).count(), header + "");
            assertNotNull(routes.getFirst().home());
            assertEquals(RackLines.trunk(header), routes.getFirst().bore());
            var laid = new HashSet<BlockPos>();
            for (var r : routes) {
                if (r.home() == null) assertTrue(laid.contains(r.after()), r.line() + " ends on no line at " + r.after());
                assertEquals(1, r.last().distManhattan(r.after()));
                laid.addAll(r.stub());
                r.runs().forEach(laid::addAll);
            }
        }
        // U-800 stands north of the three; the amine and the water units between them.
        assertEquals("U-300", of(Header.HYDROGEN).getFirst().unit());
        assertEquals(2, of(Header.HYDROGEN).getFirst().runs().size(), "beside U-400 and U-500");
        assertEquals("U-300", of(Header.RICH).getFirst().unit());
        assertEquals(2, of(Header.RICH).getFirst().runs().size(), "beside U-400, and beside U-600 for U-500's");
        assertEquals("U-500", of(Header.SOUR).getFirst().unit());
        var waters = of(Header.SOUR).stream().filter(r -> r.unit().equals("U-400")).toList();
        assertEquals(waters.getFirst().stub().get(RackLines.SECOND), waters.getLast().after(), "a unit's second stream ends on its first one's station");
        var leans = all.stream().filter(this::lean).toList();
        assertEquals(3, leans.size());
        for (var lean : leans) assertTrue(lean.runs().isEmpty() && lean.home() != null && lean.supplies(), lean.line());
    }

    /** A station stands on the ground between its unit and the road; a tee's run lies on the ground beside the main rack, 2 or 4 blocks off it, on no road; none takes another's place, nor lies beside it. */
    @Test
    void theStationsAndTheRunsAreFree() {
        var taken = new HashMap<BlockPos, String>();
        var every = new ArrayList<List<BlockPos>>();
        for (var r : all) {
            every.add(r.stub());
            assertEquals(RackLines.STUB, r.stub().size());
            every.addAll(r.runs());
            for (var run : r.runs()) for (var at : run) {
                int off = main.column(at) < 0 ? -main.column(at) : main.column(at) - main.width + 1;
                assertTrue(off == 2 || off == 4, r.line() + " is " + off + " beside the main rack");
            }
        }
        for (int i = 0; i < every.size(); i++) for (var at : every.get(i)) {
            assertEquals(SPAWN.getY(), at.getY());
            for (var road : plot.roads()) assertFalse(road.contains(at), "on a road at " + at);
            for (var side : Direction.values()) assertFalse(taken.containsKey(at.relative(side)) && !taken.get(at.relative(side)).equals("" + i), "two lines side by side at " + at);
            assertNull(taken.put(at, "" + i), "two lines at " + at);
        }
    }

    /** Every line rides its racks one after the other, as {@link PlantBuilder#ride} takes them, each on the tier it was given: no tier is full, and none comes down over a road. */
    @Test
    void everyLineFindsItsLanes() {
        for (var r : all) for (var run : r.ride(main)) for (var pipe : List.of(run.before(), run.after())) for (var road : plot.roads())
            assertFalse(road.contains(pipe.atY(SPAWN.getY())), r.line() + " comes down over a road at " + pipe);
        // A line that leaves its unit's rack for the main one comes off past the road, not before it.
        for (var place : plot.places()) {
            var rack = racks.get(place.lot.name());
            for (int tier : rack.tiers()) for (var lane : rack.lanes(tier)) {
                int near = place.lot.side() == Side.WEST ? lane.to() : lane.from();
                assertTrue(Math.abs(near - SPAWN.getX()) < RefineryPlot.CORRIDOR / 2 - RefineryPlot.CLEAR - RefineryPlot.ROAD + 1, place.lot.name() + " has a line off at " + near);
            }
        }
        for (int tier : main.tiers()) assertTrue(main.spare(tier) >= .2, "a fifth of the main rack's width stays empty: " + main.spare(tier));
    }
}
