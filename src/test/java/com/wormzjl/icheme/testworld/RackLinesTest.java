package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.testworld.HydroUnitRig.End;
import com.wormzjl.icheme.testworld.RackLines.Branch;
import com.wormzjl.icheme.testworld.RackLines.Header;
import com.wormzjl.icheme.testworld.RackLines.Route;
import com.wormzjl.icheme.testworld.RefineryPlot.Side;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.BeforeEach;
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
    private final RefineryPlot plot = new RefineryPlot(UnitPlans.lots(), SPAWN);
    private final PipeRack main = plot.mainRack();
    private final Map<String, PipeRack> racks = new HashMap<>();
    private final Map<Header, List<Route>> routes = new HashMap<>();
    private List<Route> leans;

    /** A unit's end at its battery limit, {@code across} from its rack's centre line. */
    private End end(String unit, int across) {
        var place = plot.place(unit);
        return new End(place.at(1, across), place.lot.side() == Side.WEST ? Direction.EAST : Direction.WEST);
    }

    private Branch branch(String line, String unit, int across) {
        return new Branch(line, unit, end(unit, across), .05);
    }

    @BeforeEach
    void route() {
        for (var place : plot.places()) racks.put(place.lot.name(), place.rack());
        var units = List.of("U-300", "U-400", "U-500");
        // Each unit's ends lie as U-300's do; U-400 has a second sour water.
        Map<Header, Integer> across = Map.of(Header.HYDROGEN, 18, Header.PURGES, 21, Header.RICH, -7, Header.SOUR, 9, Header.WASH, 6);
        Map<Header, Integer> home = Map.of(Header.HYDROGEN, 6, Header.PURGES, -8, Header.RICH, -7, Header.SOUR, -7, Header.WASH, 6);
        for (var header : Header.values()) {
            var branches = new ArrayList<Branch>();
            for (var unit : units) branches.add(branch(header + " " + unit, unit, across.get(header)));
            if (header == Header.SOUR) branches.add(branch("SOUR 2 U-400", "U-400", 30));
            routes.put(header, RackLines.routes(plot, main, racks::get, header, branches, end(header.home, home.get(header)), .1));
        }
        var pumps = Map.of("LEAN U-300", end("U-600", 6), "LEAN U-400", end("U-600", 9), "LEAN U-500", end("U-600", 12));
        leans = RackLines.leans(plot, racks::get, units.stream().map(unit -> branch("LEAN " + unit, unit, -10)).toList(), pumps);
    }

    private Route route(Header header, String line) {
        return routes.get(header).stream().filter(r -> r.line().equals(line)).findFirst().orElseThrow();
    }

    /** One line of a header goes through to its home, at the header's bore; it is laid first, and each of the others ends on a line laid before it. */
    @Test
    void oneLineGoesThroughAndTheOthersEndOnIt() {
        routes.forEach((header, all) -> {
            assertEquals(1, all.stream().filter(r -> r.home() != null).count(), header + "");
            assertNotNull(all.getFirst().home());
            assertEquals(.1, all.getFirst().bore());
            var laid = new HashSet<BlockPos>();
            for (var r : all) {
                if (r.home() == null) assertTrue(laid.contains(r.after()), r.line() + " ends on no line at " + r.after());
                assertEquals(1, r.last().distManhattan(r.after()));
                laid.addAll(r.stub());
                r.runs().forEach(laid::addAll);
            }
        });
        // U-800 stands north of the three; the amine and the water units between them.
        assertEquals("HYDROGEN U-300", routes.get(Header.HYDROGEN).getFirst().line());
        assertEquals(2, routes.get(Header.HYDROGEN).getFirst().runs().size(), "beside U-400 and U-500");
        assertEquals("RICH U-300", routes.get(Header.RICH).getFirst().line());
        assertEquals(2, routes.get(Header.RICH).getFirst().runs().size(), "beside U-400, and beside U-600 for U-500's");
        assertEquals("SOUR U-500", routes.get(Header.SOUR).getFirst().line());
        assertEquals(route(Header.SOUR, "SOUR U-400").stub().get(RackLines.SECOND), route(Header.SOUR, "SOUR 2 U-400").after(), "a unit's second stream ends on its first one's station");
        for (var lean : leans) assertTrue(lean.runs().isEmpty() && lean.home() != null && lean.supplies(), lean.line());
    }

    /** A station stands on the ground between its unit and the road; a run lies on the ground under the main rack, on no road; none takes another's place, nor lies beside it. */
    @Test
    void theStationsAndTheRunsAreFree() {
        var taken = new HashMap<BlockPos, String>();
        var every = new ArrayList<List<BlockPos>>();
        var all = new ArrayList<>(leans);
        routes.values().forEach(all::addAll);
        for (var r : all) {
            every.add(r.stub());
            assertEquals(RackLines.STUB, r.stub().size());
            every.addAll(r.runs());
            for (var run : r.runs()) for (var at : run) assertTrue(main.column(at) > 0 && main.column(at) < main.width - 1, r.line() + " is not under the main rack");
        }
        for (int i = 0; i < every.size(); i++) for (var at : every.get(i)) {
            assertEquals(SPAWN.getY(), at.getY());
            for (var road : plot.roads()) assertFalse(road.contains(at), "on a road at " + at);
            for (var side : Direction.values()) assertFalse(taken.containsKey(at.relative(side)) && !taken.get(at.relative(side)).equals("" + i), "two lines side by side at " + at);
            assertNull(taken.put(at, "" + i), "two lines at " + at);
        }
    }

    /** Every line rides its racks one after the other on fresh ones, as {@link PlantBuilder#ride} takes them: no tier is full, and none comes down over a road. */
    @Test
    void everyLineFindsItsLanes() {
        var all = new ArrayList<Route>();
        for (var header : Header.values()) all.addAll(routes.get(header));
        all.addAll(leans);
        for (var r : all) {
            var from = r.stub().getLast();
            for (int k = 0; k <= r.runs().size(); k++) {
                boolean ends = k == r.runs().size();
                var to = ends ? r.last() : r.runs().get(k).getFirst();
                var by = r.racks(main, k == 0, ends);
                var at = from;
                for (int i = 0; i < by.size(); i++) {
                    var run = by.get(i).ride(by.get(i).tiers().get(r.tier()), r.bore(), at, i + 1 < by.size() ? by.get(i + 1).nearest(at) : to);
                    for (var pipe : List.of(run.before(), run.after())) for (var road : plot.roads()) assertFalse(road.contains(pipe.atY(SPAWN.getY())), r.line() + " comes down over a road at " + pipe);
                    at = run.after();
                }
                if (!ends) from = r.runs().get(k).getLast();
            }
        }
        for (int tier : main.tiers()) assertTrue(main.spare(tier) >= .2, "a fifth of the main rack's width stays empty: " + main.spare(tier));
    }
}
