package com.wormzjl.icheme.science.flowsheet.sizing;

import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit;
import com.wormzjl.icheme.science.flowsheet.unit.CoolerUnit;
import com.wormzjl.icheme.science.flowsheet.unit.FiredHeaterUnit;
import com.wormzjl.icheme.science.fluid.network.PassiveStepSolver;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing.*;
import static com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing.Sizing.*;

/** One sizing's pressure paths ({@link SheetSizing}; {@code SIZING_PLAN.md} section 3.6): from each stream that starts one, through the sizes it holds. */
final class PathWalk {
    private final Sizing sizing;
    private final Flowsheet sheet;
    private final FlowsheetRun run;
    private final FlowThermo thermo;
    private final DesignBasis basis;
    private final Map<String, SizedLine> lines;
    private final Map<String, Flowsheet.Stream> streams;
    private final Map<String, Flowsheet.Unit> byId;
    private final Map<String, Map<String, String>> wires;
    private final Map<String, Block> blocks;

    PathWalk(Sizing sizing) {
        this.sizing = sizing;
        sheet = sizing.sheet;
        run = sizing.run;
        thermo = sizing.thermo;
        basis = sizing.basis;
        lines = sizing.lines;
        streams = sizing.streams;
        byId = sizing.byId;
        wires = sizing.wires;
        blocks = sizing.blocks;
    }

    /** Every path, from each stream that starts one, through the sizes {@code sized} holds. */
    List<PressurePath> paths(Map<String, SizedUnit> sized) {
        var paths = new ArrayList<PressurePath>();
        for (var stream : sheet.streams()) {
            thermo.checkpoint().run();
            var flow = run.streams().get(stream.id());
            String start = flow == null || flow.empty() ? null : start(stream);
            if (start == null) continue;
            var level = stream.from() == null || stream.from().port().equals(ColumnUnit.OVERHEAD) ? null : sizing.level(stream.from());
            double head = level == null ? 0 : flow.mass() / flow.state().volume() * PassiveStepSolver.GRAVITY * level / 1e5;
            walk(new Walk(start, flow.pressure() / 1e5, head), stream.id(), new ArrayList<>(), new java.util.HashSet<>(), sized, paths);
        }
        return paths;
    }

    /** Where a path starts. */
    record Walk(String start, double from, double head) {
    }

    /** What a path on {@code stream} starts from, null where the stream only passes on from a unit's side. */
    @Nullable String start(Flowsheet.Stream stream) {
        var from = stream.from();
        if (from == null) return stream.id();
        var unit = byId.get(from.unit());
        if (unit == null) return null;
        String port = from.port();
        return switch (unit.type()) {
            // A boiler drum's steam and blowdown (a shell boiler's, a steam kettle's shell) start at the run's outlet streams'
            // pressure: the drum's outlet, its set less the outlet's loss (batch 2026-12-11-boiler-one-pressure).
            case "pump", "compressor", "steam_turbine", "drum", "desalter", com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit.TYPE, com.wormzjl.icheme.science.flowsheet.unit.PurifierUnit.TYPE, "storage_tank", "shell_boiler" -> unit.id();
            // A trickle bed holds its outlet at its set (batch 2026-12-11-catalyst-trickle-bed, S1.4): its effluent starts a path.
            case com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.TYPE -> unit.id();
            case "kettle" -> port.equals("tube_out") ? null : unit.id();
            case COLUMN -> port.equals(ColumnUnit.CONDENSER_OUT) || port.equals(ColumnUnit.REBOILER_OUT) || port.startsWith(ColumnUnit.PUMPAROUND) ? null : unit.id();
            case "valve" -> set(unit) ? unit.id() : null;
            // A heater whose door sets its coils' outlet (batch 2026-12-11-crude-heater-outlet) holds it there.
            case "fired_heater" -> held(unit) && stream.id().equals(wires.getOrDefault(unit.id(), Map.of()).get(heldOutlet(unit))) ? unit.id() : null;
            default -> null;
        };
    }

    /** Whether a fired heater's door sets its coils' outlet pressure, which its pass valves hold. */
    private static boolean held(Flowsheet.Unit heater) {
        return !Double.isNaN(FiredHeaterUnit.outletPressure(heater.params()));
    }

    /** Whether a heater's convection coil feeds its radiant coil straight through a drawn crossover. */
    private boolean crossover(Flowsheet.Unit heater) {
        var wired = wires.getOrDefault(heater.id(), Map.of());
        return FiredHeaterUnit.separateCoils(heater.params()) && wired.get("convection_out") != null && wired.get("convection_out").equals(wired.get("radiant_in"));
    }

    /** The outlet whose pressure a heater's door sets: the radiant coil's, the pair's in series. */
    private static String heldOutlet(Flowsheet.Unit heater) {
        return FiredHeaterUnit.separateCoils(heater.params()) ? "radiant_out" : "out";
    }

    /** Whether a valve holds its outlet, which ends a path and starts the next; one set to a drop is a step. */
    private static boolean set(Flowsheet.Unit valve) {
        return valve.params().text("target", "outlet").equals("outlet");
    }

    /** Walks on along {@code streamId}, its line one step, to the end of each path it reaches. */
    void walk(Walk walk, String streamId, List<PressurePath.Step> steps, java.util.Set<String> seen, Map<String, SizedUnit> sized, List<PressurePath> paths) {
        if (!seen.add(streamId)) return;
        var line = lines.get(streamId);
        steps.add(new PressurePath.Step(streamId, PressurePath.Step.LINE, line == null ? 0 : drop(line), 0));
        var stream = streams.get(streamId);
        var to = stream == null ? null : stream.to();
        var unit = to == null ? null : byId.get(to.unit());
        if (unit == null) {
            end(walk, streamId, null, steps, null, paths);
            return;
        }
        String id = unit.id(), port = to.port();
        var params = unit.params();
        switch (unit.type()) {
            // A boiler drum's feedwater (batch 2026-12-04-steam-generation WP9) must reach P_high, its feedwater port's pressure.
            case "shell_boiler" -> end(walk, id, high(params), steps, null, paths);
            case "exchanger", "kettle" -> {
                if (port.equals("feed") && SheetSizing.Sizing.steamService(params)) end(walk, id, high(params), steps, null, paths);
                else if (port.equals("tube_in")) through(walk, id, id, "tube_drop", params.number("tube_drop", 0), streamId, "tube_out", steps, seen, sized, paths);
                else if (port.equals("shell_in")) through(walk, id, id, "shell_drop", params.number("shell_drop", 0), streamId, "shell_out", steps, seen, sized, paths);
                else end(walk, id, null, steps, null, paths);
            }
            case "cooler" -> through(walk, id, id, CoolerUnit.DROP, params.number(CoolerUnit.DROP, 0), streamId, "out", steps, seen, sized, paths);
            case "fired_heater" -> {
                switch (port) {
                    case "in" -> coils(walk, unit, FiredHeaterUnit.COILS, params.number(FiredHeaterUnit.RADIANT_DROP, 0) + params.number(FiredHeaterUnit.CONVECTION_DROP, 0), streamId, "out", steps, seen, sized, paths);
                    case "convection_in" -> {
                        if (held(unit) && crossover(unit)) pair(walk, unit, streamId, steps, seen, sized, paths);
                        else through(walk, id, id, FiredHeaterUnit.CONVECTION_DROP, params.number(FiredHeaterUnit.CONVECTION_DROP, 0), streamId, "convection_out", steps, seen, sized, paths);
                    }
                    default -> coils(walk, unit, FiredHeaterUnit.RADIANT_DROP, params.number(FiredHeaterUnit.RADIANT_DROP, 0), streamId, "radiant_out", steps, seen, sized, paths);
                }
            }
            case COLUMN -> column(walk, unit, port, streamId, steps, seen, sized, paths);
            case "valve" -> {
                if (set(unit)) end(walk, id, params.number("pressure") / 1e5, steps, id, paths);
                else {
                    double typed = params.number("drop", 0);
                    steps.add(new PressurePath.Step(id, "drop", typed / 1e5, typed / 1e5));
                    onward(walk, id, "out", steps, seen, sized, paths);
                }
            }
            case "mixer", "filter" -> onward(walk, id, "out", steps, seen, sized, paths);
            case "splitter" -> {
                for (var outlet : wires.getOrDefault(id, Map.of()).entrySet())
                    if (!outlet.getKey().equals("in")) walk(walk, outlet.getValue(), new ArrayList<>(steps), new java.util.HashSet<>(seen), sized, paths);
            }
            case "drum", "desalter" -> end(walk, id, params.text("pressure_mode", "inlet").equals("set") ? params.number("pressure") / 1e5 : null, steps, null, paths);
            // A purifier's feed must reach the product's set pressure and its drop; with none set it takes what comes.
            case com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit.TYPE -> end(walk, id, params.text("pressure_mode", "inlet").equals("set")
                    ? (params.number("pressure") + com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit.PRESSURE_DROP) / 1e5 : null, steps, null, paths);
            case com.wormzjl.icheme.science.flowsheet.unit.PurifierUnit.TYPE -> end(walk, id, params.text("pressure_mode", "inlet").equals("set")
                    ? (params.number("pressure") + com.wormzjl.icheme.science.purifier.GasPurifier.PRESSURE_DROP) / 1e5 : null, steps, null, paths);
            // A trickle bed's inlets end their paths (S1.4): each must reach the outlet's set and the bed's drop below the point it
            // enters, the run's; the feed and the hydrogen enter at the top, a quench at its distributor.
            case com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.TYPE -> end(walk, id, reactorInlet(unit, port), steps, null, paths);
            case "storage_tank" -> {
                var report = run.reports().get(id);
                var held = report == null ? null : report.readings().get("pressure");
                end(walk, id, held == null ? null : held / 1e5, steps, null, paths);
            }
            default -> end(walk, id, null, steps, null, paths);
        }
    }

    /**
     * What a trickle bed's {@code port} must reach, bar: the outlet's set and the run's drop of the zones below where it enters
     * (the whole bed at the top; below the first injecting distributor for the quench); null for a door that does not read.
     */
    private @Nullable Double reactorInlet(Flowsheet.Unit unit, String port) {
        double set;
        try {
            set = unit.params().number("pressure");
        } catch (com.wormzjl.icheme.science.flowsheet.FlowsheetFailure refused) {
            return null;
        }
        var report = run.reports().get(unit.id());
        if (report == null) return set / 1e5;
        var readings = report.readings();
        double drop = 0;
        if (!port.equals(com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.QUENCH)) drop = readings.getOrDefault(com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.PRESSURE_DROP, 0.);
        else {
            int first = -1;
            for (int d = 0; first < 0 && readings.containsKey(com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.quenchFlow(d)); d++)
                if (readings.get(com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.quenchFlow(d)) > 0) first = d;
            for (int z = first + 1; first >= 0 && readings.containsKey(com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.zone(z, com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.DROP)); z++)
                drop += readings.get(com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.zone(z, com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.DROP));
        }
        return (set + drop) / 1e5;
    }

    /** A boiler drum's {@code P_high}, bar: 1.1 times its set ({@code BoilerLaws.high}); null for a door the run refuses. */
    private static @Nullable Double high(com.wormzjl.icheme.science.flowsheet.Params params) {
        try {
            return com.wormzjl.icheme.science.fluid.network.BoilerLaws.high(com.wormzjl.icheme.science.flowsheet.unit.SteamDrum.set(params)) / 1e5;
        } catch (com.wormzjl.icheme.science.flowsheet.FlowsheetFailure refused) {
            return null;
        }
    }

    /** A column's inlet: a heat pair's sheet side passes through its member's tubes; a feed or a steam row ends on its tray. */
    void column(Walk walk, Flowsheet.Unit unit, String port, String streamId, List<PressurePath.Step> steps, java.util.Set<String> seen, Map<String, SizedUnit> sized, List<PressurePath> paths) {
        String id = unit.id();
        var door = ColumnDoor.of(unit.params());
        if (port.equals(ColumnUnit.CONDENSER_IN)) {
            // An air-then-water condenser's water passes through its trim's tubes.
            var member = member(id, door.condenser() == ColumnComponents.Condenser.AIR_THEN_WATER ? TRIM : "condenser");
            through(walk, id, member, ColumnUnit.CONDENSER_DROP, door.condenserDrop(), streamId, ColumnUnit.CONDENSER_OUT, steps, seen, sized, paths);
            return;
        }
        if (port.equals(ColumnUnit.REBOILER_IN)) {
            through(walk, id, member(id, "reboiler"), ColumnUnit.REBOILER_DROP, door.reboilerDrop(), streamId, ColumnUnit.REBOILER_OUT, steps, seen, sized, paths);
            return;
        }
        for (var pumparound : door.pumparounds()) {
            if (port.equals(ColumnUnit.pumparoundIn(pumparound))) {
                through(walk, id, member(id, PumparoundMember.name(pumparound.id(), PumparoundMember.COOLER)), ColumnUnit.pumparoundDrop(pumparound), pumparound.drop(), streamId, ColumnUnit.pumparoundOut(pumparound), steps, seen, sized, paths);
                return;
            }
        }
        var block = blocks.get(id);
        Integer stage = port.equals(ColumnUnit.FEED) ? (Integer) door.feedStage() : port.equals(ColumnUnit.SOLVENT) ? (Integer) 1 : null;
        for (var row : door.steam()) if (port.equals(ColumnUnit.steamPort(row))) stage = row.stage();
        Double tray = block == null || stage == null ? null : block.inspection().nodes().get(stage).pressurePascal() / 1e5;
        end(walk, id, tray, steps, null, paths);
    }

    /**
     * A fired heater's last coil, or its pair in series: a side as {@link #through}; where the door sets the coils' outlet, the path
     * ends there, its pass valves the taker of what is left, and the next starts at the outlet ({@link #start}).
     */
    void coils(Walk walk, Flowsheet.Unit heater, String passage, double typed, String streamId, String outlet, List<PressurePath.Step> steps, java.util.Set<String> seen, Map<String, SizedUnit> sized, List<PressurePath> paths) {
        if (!held(heater)) {
            through(walk, heater.id(), heater.id(), passage, typed, streamId, outlet, steps, seen, sized, paths);
            return;
        }
        double set = FiredHeaterUnit.outletPressure(heater.params());
        var in = run.streams().get(streamId);
        var out = sizing.stream(heater.id(), outlet);
        var size = sized.get(heater.id()) == null ? null : sized.get(heater.id()).size();
        Double lost = in == null || in.empty() || out.empty() ? null : heldLoss(size, passage, in, out, set);
        steps.add(new PressurePath.Step(heater.id(), passage, (lost != null ? lost : typed) / 1e5, typed / 1e5));
        end(walk, heater.id(), set / 1e5, steps, heater.id(), paths);
    }

    /**
     * A held heater's coils through a direct crossover: the convection coil, the crossover's line and the radiant coil, each a step
     * at design flow from the inlet at which the pair leaves the stream at the set, as the pass valves before the convection coil let
     * it down; the path ends there, the valves the taker.
     */
    void pair(Walk walk, Flowsheet.Unit heater, String streamId, List<PressurePath.Step> steps, java.util.Set<String> seen, Map<String, SizedUnit> sized, List<PressurePath> paths) {
        String id = heater.id(), cross = wires.get(id).get("convection_out");
        seen.add(cross);
        var params = heater.params();
        double set = FiredHeaterUnit.outletPressure(params), convectionTyped = params.number(FiredHeaterUnit.CONVECTION_DROP, 0), radiantTyped = params.number(FiredHeaterUnit.RADIANT_DROP, 0);
        var line = lines.get(cross);
        double lineLoss = line == null ? 0 : drop(line) * 1e5;
        var in = run.streams().get(streamId);
        var convected = sizing.stream(id, "convection_out");
        var out = sizing.stream(id, "radiant_out");
        var size = sized.get(id) == null ? null : sized.get(id).size();
        double convection = convectionTyped, radiant = radiantTyped;
        if (size instanceof HeaterSizing.Size coils && UnitSize.built(coils) != null && in != null && !in.empty() && !convected.empty() && !out.empty()) {
            java.util.function.DoubleUnaryOperator first = inlet -> SizedPassages.coils(coils, FiredHeaterUnit.CONVECTION_DROP, at(in, inlet), convected, basis.designFlow(), thermo);
            java.util.function.DoubleUnaryOperator second = inlet -> SizedPassages.coils(coils, FiredHeaterUnit.RADIANT_DROP, at(convected, inlet), out, basis.designFlow(), thermo);
            // A crossover under half the set leaves the radiant coil under it too: counted so without reading a state there.
            var found = inlet(set, in.pressure(), at -> {
                double lost = first.applyAsDouble(at), cross0 = at - lost - lineLoss;
                if (cross0 < set / 2) return new Held(at, lost, Double.NaN, cross0 - set);
                double after = second.applyAsDouble(cross0);
                return new Held(at, lost, after, cross0 - after - set);
            });
            convection = found.first();
            radiant = Double.isNaN(found.second()) ? second.applyAsDouble(found.inlet() - convection - lineLoss) : found.second();
        }
        steps.add(new PressurePath.Step(id, FiredHeaterUnit.CONVECTION_DROP, convection / 1e5, convectionTyped / 1e5));
        steps.add(new PressurePath.Step(cross, PressurePath.Step.LINE, lineLoss / 1e5, 0));
        steps.add(new PressurePath.Step(id, FiredHeaterUnit.RADIANT_DROP, radiant / 1e5, radiantTyped / 1e5));
        end(walk, id, set / 1e5, steps, id, paths);
    }

    /** {@code stream} at {@code pressure} with its enthalpy: as a valve lets it down, or as it would stand there. */
    private com.wormzjl.icheme.science.flowsheet.FlowStream at(com.wormzjl.icheme.science.flowsheet.FlowStream stream, double pressure) {
        return pressure == stream.pressure() ? stream : thermo.heated(stream, 0, pressure);
    }

    /**
     * What a held heater's coils lose at design flow (Pa): from the inlet at which their law leaves {@code in} at {@code set}, as its
     * pass valves let it down; above {@code in}'s own pressure where the valves would need more than it holds. Null where the size
     * has no law (the door's typed drop then stands), as in {@link SizedPassages#drop}.
     */
    private @Nullable Double heldLoss(@Nullable UnitSize size, String passage, com.wormzjl.icheme.science.flowsheet.FlowStream in, com.wormzjl.icheme.science.flowsheet.FlowStream out, double set) {
        if (!(size instanceof HeaterSizing.Size heater) || UnitSize.built(heater) == null) return null;
        java.util.function.DoubleUnaryOperator loss = inlet -> SizedPassages.coils(heater, passage, at(in, inlet), out, basis.designFlow(), thermo);
        return inlet(set, in.pressure(), inlet -> {
            double lost = loss.applyAsDouble(inlet);
            return new Held(inlet, lost, Double.NaN, inlet - lost - set);
        }).first();
    }

    /**
     * What a held heater's coils do from one inlet pressure: what the first loses, what the second loses (NaN where there is none or
     * it was not read) and what they leave over the set, Pa. The search hands back the one it ends on, whose coils it has marched.
     */
    private record Held(double inlet, double first, double second, double gap) {
    }

    /**
     * The coils at the inlet pressure at which their gap, what they leave over the set, comes within {@link #HELD_SAME} of zero: from
     * the set the coils lose something, so it is under zero there; the high end starts at {@code start} (at least twice the set) and
     * grows until the coils leave at or over the set. A secant step inside the bracket, a halving every third round.
     */
    private static Held inlet(double set, double start, java.util.function.DoubleFunction<Held> coils) {
        Held low = coils.apply(set), high = coils.apply(Math.max(start, 2 * set));
        for (int grow = 0; high.gap() < 0 && grow < HELD_ROUNDS; grow++) {
            low = high;
            high = coils.apply(set + 2 * (high.inlet() - set));
        }
        for (int round = 0; round < HELD_ROUNDS && high.gap() > HELD_SAME && high.gap() - low.gap() > 0; round++) {
            double from = low.inlet(), to = high.inlet();
            double middle = round % 3 == 2 ? 0.5 * (from + to) : to - high.gap() * (to - from) / (high.gap() - low.gap());
            if (!(middle > from && middle < to)) middle = 0.5 * (from + to);
            var at = coils.apply(middle);
            if (at.gap() >= 0) high = at;
            else low = at;
        }
        return high;
    }

    /** The held coils' search: within this of the set (Pa), at most this many rounds. */
    private static final double HELD_SAME = 100;
    private static final int HELD_ROUNDS = 40;

    /**
     * A unit's side: one step, at design flow by {@code item}'s size where it has one the constructor builds, else the door's
     * {@code typed} (Pa); then on along what leaves by {@code outlet}.
     */
    void through(Walk walk, String unit, String item, String passage, double typed, String streamId, String outlet, List<PressurePath.Step> steps, java.util.Set<String> seen, Map<String, SizedUnit> sized, List<PressurePath> paths) {
        step(unit, item, passage, typed, streamId, outlet, steps, sized);
        onward(walk, unit, outlet, steps, seen, sized, paths);
    }

    /** A unit's side as one step of {@code steps}: at design flow by {@code item}'s size where it has one the constructor builds, else the door's {@code typed} (Pa). */
    private void step(String unit, String item, String passage, double typed, String streamId, String outlet, List<PressurePath.Step> steps, Map<String, SizedUnit> sized) {
        var in = run.streams().get(streamId);
        var out = sizing.stream(unit, outlet);
        var size = sized.get(item) == null ? null : sized.get(item).size();
        var law = in == null || in.empty() ? null : SizedPassages.drop(size, passage, in, out.empty() ? null : out, basis.designFlow(), thermo);
        steps.add(new PressurePath.Step(item, passage, (law != null ? law : typed) / 1e5, typed / 1e5));
    }

    /** On along what leaves {@code unit} by {@code port}: a free outlet's own stream ends the path there. */
    void onward(Walk walk, String unit, String port, List<PressurePath.Step> steps, java.util.Set<String> seen, Map<String, SizedUnit> sized, List<PressurePath> paths) {
        var wired = wires.getOrDefault(unit, Map.of()).get(port);
        if (wired == null) end(walk, unit + ":" + port, null, steps, null, paths);
        else walk(walk, wired, steps, seen, sized, paths);
    }

    /**
     * The path's end: at {@code set} bar where the sheet sets it; else what the run delivers there on the doors' drops, which
     * reads no head, so a delivered path has its head and the doors' drops to spend.
     */
    private static void end(Walk walk, String end, @Nullable Double set, List<PressurePath.Step> steps, @Nullable String taker, List<PressurePath> paths) {
        double typed = 0;
        for (var step : steps) typed += step.typed();
        paths.add(new PressurePath(walk.start(), walk.from(), walk.head(), end, set != null ? set : walk.from() - typed, set != null, taker, steps));
    }
}
