package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import com.wormzjl.icheme.runtime.fluid.CheckCut;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.testworld.HydroUnitRig.End;
import com.wormzjl.icheme.testworld.RefineryPlot.Place;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * The lines between the units of the reaction test world laid out as a refinery (batch 2026-12-25-amine-absorption, {@code TEST_WORLD_LAYOUT_PLAN.md}, L4): the make-up hydrogen, the purges, the lean and the rich
 * solvent, the sour waters and the wash water, along the main rack.
 *
 * <p>At a unit's battery limit each has its station on the ground ({@link #STUB}): the check valve that parts the unit from the line, then its meter. From there it goes by the unit's own rack to the main one. A
 * line that many units give to or take from is one line from the unit farthest from its {@link Header#home}, which gives or takes for all: beside each unit on its way it comes down to the ground beside the main
 * rack, where that unit's line ends on it with a tee, as a lane takes none, and goes up again. Where units lie on both sides of the home, the second side's line ends on the first's beside the home.
 *
 * <p>The ground under every rack stays clear. The lines meet in the narrow ground between the racks, so all their ways are found before any is laid: one that finds none goes first the next time.
 */
final class RackLines {
    /** Pipes of a station, from the unit's end to the edge of its road: on its first the check valve, on its third the meter, on its fifth the tee of a second stream of the same unit. */
    static final int STUB = 6, CHECK = 0, METER = 2, SECOND = 4;
    /** Pipes of the run on the ground beside the main rack where another line ends on this one, on its middle one. */
    static final int RUN = 5;

    /**
     * What one line, or a line for each unit, carries between the unit {@code home} and the others.
     *
     * @param supplies whether it goes from the home to the units
     * @param kind     what it carries, {@link RackTiers#LIQUIDS} or {@link RackTiers#GASES}
     * @param off      how many blocks beside the main rack its tees stand, on their unit's side, and {@code beside} how far south of the unit's centre line: no two headers' stand together, and none on a road, which
     *                 passes no nearer to a unit's centre line than {@link RefineryPlot#TEES}
     */
    enum Header {
        SOUR("U-700", SourWaterUnit.FEED, false, RackTiers.LIQUIDS, 2, 6), WASH("U-700", SourWaterUnit.WASH, true, RackTiers.LIQUIDS, 4, 6), RICH("U-600", TreatingUnit.RICH, false, RackTiers.LIQUIDS, 2, 12),
        HYDROGEN("U-800", HydrogenUnit.HEADER, true, RackTiers.GASES, 2, -6), PURGES("U-800", HydrogenUnit.PURGES, false, RackTiers.GASES, 4, -6);

        final String home, stream;
        final boolean supplies;
        final int kind, off, beside;

        Header(String home, String stream, boolean supplies, int kind, int off, int beside) {
            this.home = home;
            this.stream = stream;
            this.supplies = supplies;
            this.kind = kind;
            this.off = off;
            this.beside = beside;
        }
    }

    /** A unit's end of a line: the line's name, the unit, its end there and the line's bore, m, where it carries that unit's alone. */
    record Branch(String line, String unit, End end, double bore) {
    }

    /**
     * A line from a unit on its way to its header's home, whichever way its stream goes.
     *
     * @param stub  its station's pipes, the first beside the unit's own last
     * @param own   the unit's rack; null: a second stream of a unit, which ends on the first's station
     * @param runs  the runs on the ground beside the main rack where others end on it, in their order
     * @param along whether it goes along the main rack
     * @param home  the home's rack; null where it ends on another line
     * @param last  its last pipe, and {@code after} the pipe that one meets
     * @param onUnits its name on the units' racks ({@link UnitPlan#over}); on the main rack it has its own
     */
    record Route(Header header, String line, String unit, End end, double bore, List<BlockPos> stub, @Nullable PipeRack own, List<List<BlockPos>> runs, boolean along, @Nullable PipeRack home, BlockPos last, BlockPos after,
                 boolean supplies, String onUnits) {
        /** The racks it takes between two places on the ground: to its first run or its end, from run to run, and to its end. */
        List<PipeRack> racks(PipeRack main, boolean first, boolean ends) {
            var out = new ArrayList<PipeRack>();
            if (first && own != null) out.add(own);
            // From a run on the ground beside the home its rack is the next: the way along the main one would be no way.
            if (along && !(ends && home != null && !first && besideHome())) out.add(main);
            if (ends && home != null) out.add(home);
            return out;
        }

        /** Its name on {@code rack}. */
        String on(PipeRack rack, PipeRack main) {
            return rack == main ? line : onUnits;
        }

        /** Its ways along the main rack, each counted from the centre line of the unit it comes from or goes to. */
        List<RackTiers.Leg> legs(RefineryPlot plot) {
            var out = new ArrayList<RackTiers.Leg>();
            if (!along) return out;
            var from = plot.place(unit).limit();
            for (var run : runs) {
                out.add(new RackTiers.Leg(from, run.getFirst()));
                from = run.getLast();
            }
            if (home == null) out.add(new RackTiers.Leg(from, last));
            else if (runs.isEmpty() || !besideHome()) out.add(new RackTiers.Leg(from, plot.place(header.home).limit()));
            return out;
        }

        /** Its lanes on the racks, one leg after the other, as {@link PlantBuilder#ride} takes them; the runs. */
        List<PipeRack.Run> ride(PipeRack main) {
            var out = new ArrayList<PipeRack.Run>();
            var from = stub.getLast();
            for (int k = 0; k <= runs.size(); k++) {
                boolean ends = k == runs.size();
                var to = ends ? last : runs.get(k).getFirst();
                var by = racks(main, k == 0, ends);
                var at = from;
                for (int i = 0; i < by.size(); i++) {
                    var run = by.get(i).ride(on(by.get(i), main), bore, at, i + 1 < by.size() ? by.get(i + 1).nearest(at) : to);
                    out.add(run);
                    at = run.after();
                }
                if (!ends) from = runs.get(k).getLast();
            }
            return out;
        }

        /** Whether its last run lies beside its home. */
        private boolean besideHome() {
            return Math.abs(runs.getLast().get(RUN / 2).getZ() - (home.side + home.width / 2)) <= UnitPlan.DIRECT;
        }
    }

    // ---- the routes, places only ---------------------------------------------------------------------------------------------

    /** The pipes of the station of the line that a unit left open at {@code end}. */
    static List<BlockPos> stub(End end) {
        var out = new ArrayList<BlockPos>();
        for (int k = 0; k < STUB; k++) out.add(end.at().relative(end.out(), k));
        return List.copyOf(out);
    }

    /** The run of {@code header} beside the main rack at {@code place}, from the north where {@code south} is the way it goes. */
    static List<BlockPos> run(RefineryPlot plot, Header header, Place place, boolean south) {
        int low = plot.spawn.getX() - plot.width / 2, x = place.lot.side() == RefineryPlot.Side.WEST ? low - header.off : low + plot.width - 1 + header.off;
        var out = new ArrayList<BlockPos>();
        for (int k = 0; k < RUN; k++) out.add(new BlockPos(x, plot.spawn.getY(), place.z + header.beside + (south ? k - RUN / 2 : RUN / 2 - k)));
        return List.copyOf(out);
    }

    /**
     * The routes of {@code header} between {@code branches} and its home's end {@code home}, in the order they are laid: one that another ends on comes first. {@code trunk}: the bore, m, of what carries more than
     * one unit's.
     */
    static List<Route> routes(RefineryPlot plot, Function<String, PipeRack> racks, Header header, List<Branch> branches, End home, double trunk) {
        var at = plot.place(header.home);
        var firsts = new LinkedHashMap<String, Branch>();
        var seconds = new ArrayList<Branch>();
        for (var branch : branches) if (firsts.putIfAbsent(branch.unit(), branch) != null) seconds.add(branch);
        // Each side of the home from the farthest unit on; the side with more units goes through to it.
        var sides = new ArrayList<List<Branch>>();
        for (boolean north : new boolean[]{true, false}) {
            var side = firsts.values().stream().filter(b -> plot.place(b.unit()).z < at.z == north).sorted(Comparator.comparingInt(b -> -Math.abs(plot.place(b.unit()).z - at.z))).toList();
            if (!side.isEmpty()) sides.add(side);
        }
        sides.sort(Comparator.comparingInt(side -> -side.size()));
        var out = new ArrayList<Route>();
        List<BlockPos> joint = null;
        for (int s = 0; s < sides.size(); s++) {
            var side = sides.get(s);
            boolean south = plot.place(side.getFirst().unit()).z < at.z;
            var runs = new ArrayList<List<BlockPos>>();
            for (var on : side.subList(1, side.size())) runs.add(run(plot, header, plot.place(on.unit()), south));
            if (s == 0 && sides.size() > 1) runs.add(joint = run(plot, header, at, south));
            var far = side.getFirst();
            double bore = firsts.size() + seconds.size() > 1 ? trunk : far.bore();
            var onto = s == 0 ? null : joint.get(RUN / 2);
            out.add(new Route(header, far.line(), far.unit(), far.end(), bore, stub(far.end()), racks.apply(far.unit()), runs, true, s == 0 ? racks.apply(header.home) : null, s == 0 ? home.at() : onto.above(),
                    s == 0 ? home.pipe() : onto, header.supplies, UnitPlan.over(header.stream)));
            for (int k = 1; k < side.size(); k++) {
                var on = side.get(k);
                var tee = runs.get(k - 1).get(RUN / 2);
                out.add(new Route(header, on.line(), on.unit(), on.end(), on.bore(), stub(on.end()), racks.apply(on.unit()), List.of(), false, null, tee.above(), tee, header.supplies, UnitPlan.over(header.stream)));
            }
        }
        // A unit's second stream ends on its first one's station.
        for (var second : seconds) {
            var tee = stub(firsts.get(second.unit()).end()).get(SECOND);
            out.add(new Route(header, second.line(), second.unit(), second.end(), second.bore(), stub(second.end()), null, List.of(), false, null, tee.above(), tee, header.supplies, UnitPlan.over(header.stream)));
        }
        return out;
    }

    /** The lean solvent's routes: each unit has a line of its own from its pump, whose end in U-600 is {@code pumps}' by the line's name. */
    static List<Route> leans(RefineryPlot plot, Function<String, PipeRack> racks, List<Branch> branches, Map<String, End> pumps) {
        var out = new ArrayList<Route>();
        for (var b : branches) out.add(new Route(Header.RICH, b.line(), b.unit(), b.end(), b.bore(), stub(b.end()), racks.apply(b.unit()), List.of(), true, racks.apply(Header.RICH.home), pumps.get(b.line()).at(),
                pumps.get(b.line()).pipe(), true, UnitPlan.over(b.line())));
        return out;
    }

    // ---- the lines -----------------------------------------------------------------------------------------------------------

    /** A place where a check valve parts one unit from the lines between the units: the valve's name, its pipe and the way it lets the stream through. */
    record Boundary(String name, BlockPos at, Direction outlet) {
    }

    private final PlantBuilder plant;
    private final Map<String, HydroUnitRig> units;
    private final Map<String, List<BlockPos>> lines = new LinkedHashMap<>();
    private final Map<String, Double> bores = new LinkedHashMap<>();
    private final Map<String, Route> routes = new LinkedHashMap<>();
    /** The check valves at the battery limits: each is marked a unit boundary, so that the units are solved apart. */
    final List<Boundary> boundaries = new ArrayList<>();
    /** Each line's meter at its unit's battery limit, by the line's name. */
    final Map<String, UUID> meters = new LinkedHashMap<>();

    /**
     * Sets the main rack and lays the lines between {@code units}, by their names, which stand on {@code plot} with their ends open, each beside the rack its place gave it ({@link HydroUnitRig#rack}).
     *
     * @throws IllegalStateException where a line finds no way
     */
    static RackLines lay(ServerLevel level, RefineryPlot plot, Map<String, HydroUnitRig> units) {
        var lines = new RackLines(level, plot, units);
        var main = plot.mainRack();
        Function<String, PipeRack> racks = unit -> units.get(unit).rack;
        var all = new ArrayList<Route>();
        var amine = units.get(Header.RICH.home);
        if (amine != null) all.addAll(leans(plot, racks, leansTo(lines::end), amine.joins));
        for (var header : Header.values()) {
            var branches = branches(header, lines::end);
            var home = units.get(header.home);
            if (!branches.isEmpty() && home != null) all.addAll(routes(plot, racks, header, branches, home.joins.get(header.stream), trunk(header)));
        }
        lines.plant.rack(main);
        lines.plant.rack(plot.cableBridge());
        lines.keep(plot, all);
        var ways = lines.ways(all, main);
        for (var route : all) lines.lay(route, ways.get(route));
        lines.fittings(all);
        return lines;
    }

    /** What a header has to carry all of its units' at. */
    static double trunk(Header header) {
        return switch (header) {
            case SOUR, WASH -> SourWaterUnit.TRUNK;
            case HYDROGEN -> HydrogenUnit.SIZED.bore(HydrogenUnit.HEADER);
            case PURGES -> HydrogenRig.PURGES_BORE;
            case RICH -> TreatingUnit.SIZED.bore(TreatingUnit.RICH);
        };
    }

    /** The routes of all the lines between {@code plot}'s units before a unit stands, each beside its rack of {@code racks}: a line's end is put on its unit's centre line at the battery limit. */
    private static List<Route> planned(RefineryPlot plot, Map<String, PipeRack> racks) {
        return planned(plot, racks, (unit, stream) -> new End(plot.place(unit).at(1, 0), plot.place(unit).lot.side() == RefineryPlot.Side.WEST ? Direction.EAST : Direction.WEST));
    }

    /** The same with the ends {@code ends} gives each unit's streams. */
    static List<Route> planned(RefineryPlot plot, Map<String, PipeRack> racks, BiFunction<String, String, @Nullable End> ends) {
        var all = new ArrayList<Route>();
        for (var header : Header.values()) all.addAll(routes(plot, racks::get, header, branches(header, ends), ends.apply(header.home, header.stream), trunk(header)));
        var pumps = new HashMap<String, End>();
        for (var pump : TreatingUnit.LEAN_PUMPS) pumps.put(pump.lean(), ends.apply(Header.RICH.home, pump.lean()));
        all.addAll(0, leans(plot, racks::get, leansTo(ends), pumps));
        return all;
    }

    static Map<String, PipeRack> racks(RefineryPlot plot) {
        var out = new HashMap<String, PipeRack>();
        for (var place : plot.places()) out.put(place.lot.name(), place.rack());
        return out;
    }

    /** What the main rack of {@code plot} carries: the lines that go along it, by their names. */
    static List<RackTiers.Load> loads(RefineryPlot plot) {
        return planned(plot, racks(plot)).stream().filter(Route::along).map(route -> new RackTiers.Load(route.line(), route.header().kind, route.bore(), route.legs(plot), false)).toList();
    }

    /** Whether every line between {@code plot}'s units finds its lanes on the racks it takes, one after the other, and a fifth of each tier of the main rack stays empty. */
    static boolean fits(RefineryPlot plot) {
        var main = plot.mainRack();
        try {
            for (var route : planned(plot, racks(plot))) route.ride(main);
        } catch (IllegalStateException full) {
            return false;
        }
        return main.tiers().stream().allMatch(tier -> main.spare(tier) >= RackTiers.SPARE - 1e-9);
    }

    private RackLines(ServerLevel level, RefineryPlot plot, Map<String, HydroUnitRig> units) {
        this.units = units;
        var box = plot.corridor(plot.high());
        plant = ColumnTestWorld.refineryBuilder(level, plot.spawn, box.low().subtract(plot.spawn), box.high().subtract(plot.spawn));
        plant.bendCost = CrudeUnitPlant.BEND_COST;
        plant.hold();
    }

    /** What {@code header} joins: each unit's end of it, where the unit stands and has one. */
    static List<Branch> branches(Header header, BiFunction<String, String, @Nullable End> ends) {
        var out = new ArrayList<Branch>();
        switch (header) {
            case HYDROGEN -> HydrogenUnit.LOOPS.forEach(loop -> branch(out, ends, HydrogenUnit.makeup(loop.unit()), loop.unit(), HydroUnit.MAKEUP, HydrogenUnit.SIZED.bore(HydrogenUnit.makeup(loop.unit()))));
            case PURGES -> HydrogenUnit.LOOPS.forEach(loop -> branch(out, ends, HydrogenUnit.purge(loop.unit()), loop.unit(), LoopAbsorber.PURGE, HydrogenUnit.SIZED.bore(HydrogenUnit.purge(loop.unit()))));
            case RICH -> TreatingUnit.LEAN_PUMPS.forEach(pump -> branch(out, ends, pump.rich(), pump.unit(), LoopAbsorber.RICH, UnitPlans.sized(pump.unit()).bore(LoopAbsorber.RICH)));
            case SOUR -> SourWaterUnit.WATERS.forEach(w -> branch(out, ends, w.line(), w.unit(), w.stream(), SourWaterUnit.branch(w.mass())));
            case WASH -> SourWaterUnit.WASHES.forEach(w -> branch(out, ends, w.line(), w.unit(), w.stream(), SourWaterUnit.branch(w.mass())));
        }
        return out;
    }

    /** The lean solvent's: each unit's own line, and its end there. */
    static List<Branch> leansTo(BiFunction<String, String, @Nullable End> ends) {
        var out = new ArrayList<Branch>();
        for (var pump : TreatingUnit.LEAN_PUMPS) branch(out, ends, pump.lean(), pump.unit(), LoopAbsorber.LEAN, TreatingUnit.SIZED.bore(pump.lean()));
        return out;
    }

    /** The stream that {@code unit}'s {@code stream} is on its rack beyond the limit, which is planned by that name ({@link UnitPlans#between}). */
    static String carriedAs(String unit, String stream) {
        if (stream.equals(LoopAbsorber.LEAN)) for (var pump : TreatingUnit.LEAN_PUMPS) if (pump.unit().equals(unit)) return pump.lean();
        for (var header : Header.values()) for (var branch : branches(header, (name, of) -> name.equals(unit) && of.equals(stream) ? new End(BlockPos.ZERO, Direction.EAST) : null)) return header.stream;
        return stream;
    }

    /** The end that {@code unit} left open for {@code stream}; null where it does not stand or has none. */
    private @Nullable End end(String unit, String stream) {
        return units.containsKey(unit) ? units.get(unit).joins.get(stream) : null;
    }

    private static void branch(List<Branch> out, BiFunction<String, String, @Nullable End> ends, String line, String unit, String stream, double bore) {
        var end = ends.apply(unit, stream);
        if (end != null) out.add(new Branch(line, unit, end, bore));
    }

    /** Keeps what stands, and what is to come: the units' own pipes at their battery limits, the ground over the roads and under the racks, the signal cables on the main rack, every station and every run on the ground. */
    private void keep(RefineryPlot plot, List<Route> all) {
        for (var unit : units.values()) {
            for (Collection<BlockPos> cells : List.of(unit.plant.devices, unit.plant.reserved)) for (var at : cells) if (plant.inside(at)) plant.reserved.add(at);
            for (var at : unit.plant.kept) if (plant.inside(at)) plant.kept.add(at);
            for (var stream : unit.joins.keySet()) plant.kept.removeAll(unit.doors(stream));
            // The unit kept the block before each open end free for the line that comes to it here.
            for (var end : unit.joins.values()) plant.reserved.remove(end.at().relative(end.out()));
        }
        for (var road : plot.roads()) {
            int x0 = Math.max(road.x0(), plant.low.getX()), x1 = Math.min(road.x1(), plant.high.getX()), z0 = Math.max(road.z0(), plant.low.getZ()), z1 = Math.min(road.z1(), plant.high.getZ());
            if (x0 <= x1 && z0 <= z1) plant.keep(new BlockPos(x0, road.y0(), z0), new BlockPos(x1, road.y0() + RefineryPlot.ROOM - 1, z1));
        }
        plant.kept.addAll(plot.mainRack().under());
        for (var place : plot.places()) {
            for (var at : place.rack().under()) if (plant.inside(at)) plant.kept.add(at);
            plant.reserved.addAll(place.trunk());
        }
        for (var route : all) {
            plant.reserved.addAll(route.stub());
            for (var run : route.runs()) plant.reserved.addAll(run);
        }
    }

    /** How many orders are tried before a line that finds no way stops the build. */
    private static final int TURNS = 12;

    /** The way of each of {@code all}, none laid: found in their order, those that find none first in the next turn. */
    private Map<Route, PlantBuilder.Way> ways(List<Route> all, PipeRack main) {
        var racks = new LinkedHashMap<PipeRack, PipeRack.Mark>();
        racks.put(main, main.mark());
        units.values().forEach(unit -> racks.put(unit.rack, unit.rack.mark()));
        int crossings = plant.crossings();
        List<Route> order = all;
        for (int turn = 1; ; turn++) {
            var ways = new HashMap<Route, PlantBuilder.Way>();
            var none = new LinkedHashMap<Route, IllegalStateException>();
            var taken = new ArrayList<BlockPos>();
            for (var route : order) {
                try {
                    var way = way(route, main);
                    ways.put(route, way);
                    // The next keeps off it as off a line that lies there.
                    for (int i = 0; i < way.cells().size(); i++) if (way.options().get(i) < 0 && plant.devices.add(way.cells().get(i))) taken.add(way.cells().get(i));
                } catch (IllegalStateException refused) {
                    none.put(route, refused);
                }
            }
            taken.forEach(plant.devices::remove);
            if (none.isEmpty()) {
                IChemE.LOGGER.info("rack_lines ways={} found in turn {}", ways.size(), turn);
                return ways;
            }
            for (var refused : none.values()) IChemE.LOGGER.info("rack_lines turn={} no way: {}{}", turn, refused.getMessage(), refused.getCause() == null ? "" : java.util.Arrays.stream(refused.getCause().getSuppressed()).map(Throwable::getMessage).toList());
            if (turn == TURNS) throw new IllegalStateException("No way in " + TURNS + " orders for " + String.join("; ", none.values().stream().map(Throwable::getMessage).toList()), none.values().iterator().next());
            plant.uncross(crossings);
            racks.forEach(PipeRack::back);
            var next = new ArrayList<>(none.keySet());
            for (var route : order) if (!none.containsKey(route)) next.add(route);
            order = next;
        }
    }

    /** The way of {@code route} from its unit to its end, whichever way its stream goes. */
    private PlantBuilder.Way way(Route route, PipeRack main) {
        var cells = new ArrayList<BlockPos>(route.stub().subList(0, STUB - 1));
        var options = new ArrayList<>(Collections.nCopies(cells.size(), -1));
        var joins = Set.of(route.end().pipe(), route.after());
        // A leg keeps off the legs before it.
        var own = new ArrayList<BlockPos>();
        try {
            var from = route.stub().getLast();
            for (int k = 0; k <= route.runs().size(); k++) {
                boolean ends = k == route.runs().size();
                var to = ends ? route.last() : route.runs().get(k).getFirst();
                var racks = route.racks(main, k == 0, ends);
                var way = racks.isEmpty() ? PlantBuilder.Way.of(plant.path(from, to, joins, true)) : plant.ride(from, to, joins, route.bore(), racks, racks.stream().map(rack -> route.on(rack, main)).toList());
                cells.addAll(way.cells());
                options.addAll(way.options());
                for (int i = 0; i < way.cells().size(); i++) if (way.options().get(i) < 0 && plant.kept.add(way.cells().get(i))) own.add(way.cells().get(i));
                if (ends) break;
                var run = route.runs().get(k);
                cells.addAll(run.subList(1, RUN - 1));
                options.addAll(Collections.nCopies(RUN - 2, -1));
                from = run.getLast();
            }
        } catch (IllegalStateException none) {
            throw new IllegalStateException(route.line() + ": " + none.getMessage(), none);
        } finally {
            own.forEach(plant.kept::remove);
        }
        if (new HashSet<>(cells).size() != cells.size()) throw new IllegalStateException(route.line() + " crosses its own run");
        return new PlantBuilder.Way(cells, options);
    }

    private void lay(Route route, PlantBuilder.Way way) {
        var cells = new ArrayList<>(way.cells());
        var options = new ArrayList<>(way.options());
        BlockPos before = route.end().pipe(), after = route.after();
        if (route.supplies()) {
            Collections.reverse(cells);
            Collections.reverse(options);
            before = route.after();
            after = route.end().pipe();
        }
        plant.services = switch (route.header()) {
            case HYDROGEN, PURGES -> Service::hydrogen;
            case RICH -> Service::treating;
            case SOUR, WASH -> Service::sourWater;
        };
        plant.lay(route.line(), new PlantBuilder.Way(cells, options), before, after, route.bore());
        lines.put(route.line(), List.copyOf(cells));
        bores.put(route.line(), route.bore());
        routes.put(route.line(), route);
        IChemE.LOGGER.info("rack_lines line=\"{}\" bore={} pipes={} on_racks={} from {} to {}", route.line(), route.bore(), cells.size(), options.stream().filter(option -> option >= 0).count(), before.toShortString(), after.toShortString());
    }

    /** The check valve and the meter of each station; and with the check valves in the units themselves, the list of the units' boundaries. */
    private void fittings(List<Route> all) {
        for (var route : all) {
            var at = route.stub().get(CHECK);
            var outlet = route.supplies() ? route.end().out().getOpposite() : route.end().out();
            plant.installCheck(at, outlet);
            long id = boundary(new Boundary(route.line() + " CHECK", at, outlet));
            // Each side's page names the end it sees there: the unit's by its own stream, the home's by the line.
            var unit = units.get(route.unit());
            var home = units.get(route.header().home);
            unit.parted.put(PlantSheet.boundaryKey(CheckCut.port(id, !route.supplies())), unit.stream(route.end()));
            home.parted.put(PlantSheet.boundaryKey(CheckCut.port(id, route.supplies())), route.line());
            if (route.home() == null) home.joints.put(route.line(), route.after());
            var meter = YardKit.fit(plant, route.stub().get(METER), Sensor.Kind.FLOW, route.line());
            if (meter == null) throw new IllegalStateException("No flowmeter for " + route.line());
            meters.put(route.line(), meter);
        }
        units.forEach((name, unit) -> unit.unitBoundaries().forEach((check, end) -> {
            long id = boundary(new Boundary(name + " " + check, end.at(), end.out()));
            unit.parted.put(PlantSheet.boundaryKey(CheckCut.port(id, false)), unit.line(end.at()));
        }));
    }

    /** Marks the check valve {@code valve} a unit boundary: the engine parts the unit from the line there. Its device. */
    private long boundary(Boundary valve) {
        long id = plant.world.at(plant.position(valve.at())).orElseThrow(() -> new IllegalStateException("No pipe for " + valve.name() + " at " + valve.at().toShortString())).device().id();
        if (plant.world.unitBoundary(id, true) == null) throw new IllegalStateException(valve.name() + " takes no unit boundary mark");
        boundaries.add(valve);
        IChemE.LOGGER.info("rack_lines boundary \"{}\" at {} outlet={}", valve.name(), valve.at().toShortString(), valve.outlet());
        return id;
    }

    /** The chunks the lines are laid in. */
    /** Each of {@link #boundaries} by its name, and whether the network that stands takes it for a unit's boundary. */
    Map<String, Boolean> marked() {
        var out = new LinkedHashMap<String, Boolean>();
        for (var valve : boundaries) out.put(valve.name(), plant.world.at(plant.position(valve.at())).flatMap(r -> plant.world.committedDevice(r.device().id())).filter(d -> d.unitBoundary() == PhysicalFluidTopology.UnitBoundary.MARKED).isPresent());
        return out;
    }

    List<ChunkPos> chunks() {
        return plant.chunks();
    }

    /** Lets the lines' chunks go. */
    void release() {
        plant.release();
    }

    /** What is wrong with the lines as they stand, or null: each pipe at its bore and joined to the next, each end taken by the pipe it meets. */
    @Nullable String unjoined() {
        var wrong = new ArrayList<String>();
        HydroUnitRig.unlaid(plant, lines, bores, wrong);
        routes.forEach((name, route) -> {
            meets(name, route.end().pipe(), route.stub().getFirst(), wrong);
            meets(name, route.after(), route.last(), wrong);
        });
        return wrong.isEmpty() ? null : String.join("; ", wrong);
    }

    private void meets(String name, BlockPos pipe, BlockPos end, List<String> wrong) {
        var r = plant.world.at(plant.position(pipe)).orElse(null);
        if (r == null || (r.device().joints() & 1 << PlantBuilder.toward(pipe, end).ordinal()) == 0) wrong.add(name + " does not meet the pipe at " + pipe.toShortString());
    }
}
