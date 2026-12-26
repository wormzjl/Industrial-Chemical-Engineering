package com.wormzjl.icheme.science.flowsheet.unit;

import com.wormzjl.icheme.science.flowsheet.Board;
import com.wormzjl.icheme.science.flowsheet.Calculation;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFailure;
import com.wormzjl.icheme.science.flowsheet.Note;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.Passage;
import com.wormzjl.icheme.science.flowsheet.Port;
import com.wormzjl.icheme.science.flowsheet.Report;
import com.wormzjl.icheme.science.flowsheet.UnitModel;
import com.wormzjl.icheme.science.flowsheet.WiredUnit;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;

import java.util.ArrayList;
import java.util.List;

/**
 * A heat exchanger or a kettle reboiler (batch 2026-11-02-process-simulator, plan section 3.2): target Outlet or Area; a saved
 * sheet that names any other target is refused. An outlet names a {@code side}, and that side solves alone, so the graph splits
 * and a loop through the other side is no loop of this unit's. The duty reaches the other side as a link. A free pair's inlet
 * leaves the heat to a utility: one that cools is tower water at 25 °C, so it stops the set side there ({@link CoolerUnit#coolant},
 * C2). Area needs
 * both inlets, so it is one calculation. A rating reads both inlets afterwards, and says the surface the duty needs and whether
 * the heat crosses. A kettle's shell boils its feed and has a gas and a liquid outlet. The drops are typed until the unit has a
 * size; then each side's comes from its law at the run's flow (sizing plan section 3.11, D19). A kettle's pool has no law.
 *
 * <p>Sign: the link is the heat into the named side.
 */
public final class ExchangerUnit implements UnitModel {
    private static final String TUBE_IN = "tube_in", TUBE_OUT = "tube_out", TUBE = "tube", SHELL = "shell";
    private final boolean kettle;

    public ExchangerUnit(boolean kettle) {
        this.kettle = kettle;
    }

    private String shellIn() {
        return kettle ? "feed" : "shell_in";
    }

    private List<String> shellOutlets() {
        return kettle ? List.of("gas", "liquid") : List.of("shell_out");
    }

    @Override public List<Port> ports(Params params) {
        var ports = new ArrayList<Port>();
        ports.add(Port.optionalIn(TUBE_IN));
        ports.add(Port.out(TUBE_OUT));
        // In steam service the shell is a drum whose level law sets a feed of water alone from the sheet's edge (WP9).
        ports.add(kettle ? steam(params) ? new Port(shellIn(), Port.Direction.IN, true, true) : Port.in(shellIn()) : Port.optionalIn(shellIn()));
        for (var port : shellOutlets()) ports.add(Port.out(port));
        return ports;
    }

    /** The tubes either way; a plain exchanger's shell too, but a kettle's shell boils its feed and its gas leaves at the top. */
    @Override public List<Passage> passages(Params params) {
        return kettle ? List.of(Passage.named(TUBE)) : List.of(Passage.named(TUBE), Passage.named(SHELL));
    }

    @Override public List<Calculation> calculations(WiredUnit u) {
        String tube = u.wire(TUBE_IN), shell = u.wire(shellIn());
        if (tube == null && u.wire(TUBE_OUT) != null) throw new FlowsheetFailure("unit.free_inlet", TUBE_IN);
        if (shell == null) for (var port : shellOutlets()) if (u.wire(port) != null) throw new FlowsheetFailure("unit.free_inlet", shellIn());
        if (tube == null && shell == null) throw new FlowsheetFailure("unit.free_inlet", shellIn());
        String target = u.params().text("target", "outlet");
        if (kettle && steam(u.params())) return steam(u, tube, shell, target);
        if (target.equals("area")) {
            if (tube == null || shell == null) throw new FlowsheetFailure("exchanger.area_pair");
            return List.of(area(u, tube, shell));
        }
        if (!target.equals("outlet")) throw new FlowsheetFailure("unit.setting", "target");
        boolean onTube = u.params().text("side", SHELL).equals(TUBE);
        if ((onTube ? tube : shell) == null) throw new FlowsheetFailure("exchanger.set_side");
        String link = u.part("heat");
        var calculations = new ArrayList<Calculation>();
        boolean both = tube != null && shell != null;
        calculations.add(new Calculation(u.part(onTube ? TUBE : SHELL), u.id(), List.of(onTube ? tube : shell), outlets(u, onTube), List.of(), both ? List.of(link) : List.of(), Calculation.Kind.STEP, (board, report) -> {
            var in = board.stream(onTube ? tube : shell);
            var out = set(u, onTube, in, !both, report);
            write(u, board, report, onTube, in, out, Double.NaN);
            double heat = in.empty() ? 0 : out.enthalpy() - in.enthalpy();
            if (both) board.link(link, heat);
            else report.duty(heat);
            report.reading("duty", Math.abs(heat));
        }));
        if (both) {
            calculations.add(new Calculation(u.part(onTube ? SHELL : TUBE), u.id(), List.of(onTube ? shell : tube), outlets(u, !onTube), List.of(link), List.of(), Calculation.Kind.STEP, (board, report) -> {
                var in = board.stream(onTube ? shell : tube);
                write(u, board, report, !onTube, in, in.empty() ? in : u.thermo().heated(in, -board.link(link), pressure(u, !onTube, in, report)), Double.NaN);
            }));
            calculations.add(rating(u, tube, shell, onTube, link));
        }
        return calculations;
    }

    /** A kettle's service: {@code reboiler} (the default) or {@code steam}, a steam generator (batch 2026-12-04-steam-generation WP9, plan 3.4). */
    public static boolean steam(Params params) {
        return switch (params.text("service", "reboiler")) {
            case "reboiler" -> false;
            case "steam" -> true;
            default -> throw new FlowsheetFailure("unit.setting", "service");
        };
    }

    /**
     * A kettle in steam service (WP9, plan 3.4): the tubes set to their outlet temperature give the heat, and the shell is a boiler
     * drum ({@link SteamDrum#heated}) whose gas outlet is its steam and whose liquid outlet, past the weir, its blowdown. A feed of
     * water alone from the sheet's edge is set by the blowdown law to carry the heat ({@link SteamDrum#feedForHeat}), as the
     * drum's level law sets the world's feed. The door adds {@code pressure} (the drum's set; the steam and blowdown leave at
     * its outlet, {@link com.wormzjl.icheme.science.fluid.network.BoilerLaws#outlet}) and {@code tds}.
     * Only the tubes' outlet target: the duty a surface passes to a drum is the world's bath read, which the sheet leaves to sizing.
     * The run's check reads the tubes against that bath, the drum's water boiling at its set through the clean boiling film.
     */
    private List<Calculation> steam(WiredUnit u, @org.jetbrains.annotations.Nullable String tube, String shell, String target) {
        if (!target.equals("outlet") || !u.params().text("side", SHELL).equals(TUBE)) throw new FlowsheetFailure("unit.setting", "service");
        if (tube == null) throw new FlowsheetFailure("unit.free_inlet", TUBE_IN);
        String link = u.part("heat");
        var calculations = new ArrayList<Calculation>();
        calculations.add(new Calculation(u.part(TUBE), u.id(), List.of(tube), outlets(u, true), List.of(), List.of(link), Calculation.Kind.STEP, (board, report) -> {
            var in = board.stream(tube);
            var out = set(u, true, in, false, report);
            write(u, board, report, true, in, out, Double.NaN);
            double heat = in.empty() ? 0 : out.enthalpy() - in.enthalpy();
            board.link(link, heat);
            report.reading("duty", Math.abs(heat));
        }));
        if (u.utilities().feeds().containsKey(shellIn()))
            calculations.add(ColumnSides.utility(u, "feed", shellIn(), shellIn(), 0, List.of(), List.of(link), board -> -board.link(link), (board, report, typed, watts, pressure) -> {
                double water = typed.amountsView()[u.thermo().water()];
                if (typed.empty() || !(water > 0)) return Double.NaN;
                double set = SteamDrum.set(u.params());
                var feed = SteamDrum.water(u.thermo(), typed, u.utilities().waterHardness());
                double moles = SteamDrum.feedForHeat(SteamDrum.saturation(u.thermo().model(), set), typed.enthalpy() / typed.total(), watts, feed.salts(), SteamDrum.target(u.params()));
                return moles / water;
            }));
        calculations.add(new Calculation(u.part(SHELL), u.id(), List.of(shell), outlets(u, false), List.of(link), List.of(), Calculation.Kind.STEP, (board, report) -> {
            var in = board.stream(shell);
            if (in.empty()) {
                for (var port : shellOutlets()) u.write(board, report, port, in);
                return;
            }
            double set = SteamDrum.set(u.params());
            var state = SteamDrum.heated(u.thermo(), in, -board.link(link), set, SteamDrum.target(u.params()), u.utilities().waterHardness(), u.id(), report);
            SteamDrum.read(report, state, set);
            u.write(board, report, "gas", state.steam());
            u.write(board, report, "liquid", state.blowdown());
        }));
        calculations.add(bath(u, tube, shell, link));
        return calculations;
    }

    /**
     * A kettle in steam service's check (WP9): the surface the tubes' heat needs against the drum as a bath, saturated water at
     * its set taking any heat through the boiling film ({@link com.wormzjl.icheme.science.fluid.network.BoilerLaws#BOILING_FILM},
     * clean), as the world reads it; not against the subcooled feed, whose sensible heat the drum's pool gives.
     */
    private static Calculation bath(WiredUnit u, String tube, String shell, String link) {
        return new Calculation(u.part("rating"), u.id(), List.of(tube, shell), List.of(), List.of(link), List.of(), Calculation.Kind.CHECK, (board, report) -> {
            var t = board.stream(tube);
            double heat = -board.link(link);
            if (t.empty() || board.stream(shell).empty() || !(heat > 0)) return;
            double drum = SteamDrum.saturation(u.thermo().model(), SteamDrum.set(u.params())).temperature();
            if (!(t.temperature() > drum)) {
                report.note(Note.warning(u.id(), "exchanger.heat_cross"));
                return;
            }
            var result = ExchangerRating.rate(ExchangerRating.side(u.thermo(), t, drum, t.temperature()),
                    ExchangerRating.Side.bath(drum, com.wormzjl.icheme.science.fluid.network.BoilerLaws.BOILING_FILM), heat);
            report.reading("approach", result.approach());
            if (Double.isFinite(result.area())) report.reading("area_needed", result.area());
            else report.note(Note.warning(u.id(), "exchanger.heat_cross"));
        });
    }

    private List<String> outlets(WiredUnit u, boolean tube) {
        return tube ? List.of(u.out(TUBE_OUT)) : shellOutlets().stream().map(u::out).toList();
    }

    /** What a side keeps: its inlet's pressure less the door's drop, or its sized law's at the run's flow, read at the inlet. */
    private static double pressure(WiredUnit u, boolean tube, FlowStream in, Report report) {
        String drop = tube ? "tube_drop" : "shell_drop";
        return WiredUnit.after(in, u.drop(drop, in, u.params().number(drop, 0), report));
    }

    /**
     * The set side's outlet at its outlet temperature. Against a free side that cools it, tower water at 25 °C, an outlet past the
     * water stops there and says so (C2); a free side that heats is out of this model's scope and gives what is asked.
     */
    private static FlowStream set(WiredUnit u, boolean tube, FlowStream in, boolean free, Report report) {
        if (in.empty()) return in;
        double pressure = pressure(u, tube, in, report);
        var thermo = u.thermo();
        var out = thermo.atTemperature(in, u.params().number("temperature"), pressure);
        if (!free) return out;
        var cooled = CoolerUnit.coolant(thermo, in, out);
        if (cooled.capped()) report.note(Note.warning(u.id(), "cooler.coolant"));
        return cooled.stream();
    }

    /**
     * A side's outlet from {@code in}, with the heat side's records over it (WP8c): its sized passage's volume, else
     * {@code auto} (an Auto size where both sides are solved in one calculation), else none, which its readings say. A
     * kettle's shell is its pool, with no law: no record there.
     */
    private void write(WiredUnit u, Board board, Report report, boolean tube, FlowStream in, FlowStream out, double auto) {
        if (!in.empty() && out.tags() != null && (tube || !kettle)) {
            double volume = u.passages().volume(tube ? "tube_drop" : "shell_drop");
            out = com.wormzjl.icheme.science.flowsheet.SheetReactions.side(u.thermo(), in, out, () -> volume > 0 ? volume : auto, report, tube ? "tube/" : "shell/");
        }
        if (tube) u.write(board, report, TUBE_OUT, out);
        else if (!kettle) u.write(board, report, "shell_out", out);
        else if (out.empty()) {
            u.write(board, report, "gas", out);
            u.write(board, report, "liquid", out);
        } else {
            // The pool's free-water speciation (WP8b), then the tags (WP8a) into the vapour and the liquid over the weir by the
            // network's rule per carrier (PhaseSplit).
            out = com.wormzjl.icheme.science.flowsheet.SheetTags.speciate(u.thermo(), u.id(), out, report);
            var outlets = com.wormzjl.icheme.science.flowsheet.SheetTags.phases(u.thermo(), out, List.of(u.thermo().phase(out, FluidThermodynamics.GAS), u.thermo().liquid(out)), new boolean[]{false, true});
            u.write(board, report, "gas", outlets.get(0));
            u.write(board, report, "liquid", outlets.get(1));
        }
    }

    private Calculation area(WiredUnit u, String tube, String shell) {
        var writes = new ArrayList<>(outlets(u, true));
        writes.addAll(outlets(u, false));
        return u.calculation(List.of(tube, shell), writes, (board, report) -> {
            var t = board.stream(tube);
            var s = board.stream(shell);
            double into = t.empty() || s.empty() || t.temperature() == s.temperature() ? 0 : passed(u, t, s, u.params().number("area"), report);
            var tOut = t.empty() ? t : u.thermo().heated(t, into, pressure(u, true, t, report));
            var sOut = s.empty() ? s : u.thermo().heated(s, -into, pressure(u, false, s, report));
            // Both sides solved here: an unsized exchanger's Auto size gives its sides' volumes (WP8c), where a side has tags.
            double[] auto = null;
            if ((t.tags() != null || s.tags() != null) && !(u.passages().volume("tube_drop") > 0))
                auto = com.wormzjl.icheme.science.flowsheet.SheetReactions.autoExchanger(kettle, t, tOut, s, sOut, u.passages().designFlow(), u.thermo());
            write(u, board, report, true, t, tOut, auto == null ? Double.NaN : auto[0]);
            write(u, board, report, false, s, sOut, auto == null ? Double.NaN : auto[1]);
        });
    }

    /** The heat into the tube side that {@code area} m² passes between two inlets. */
    private static double passed(WiredUnit u, FlowStream tube, FlowStream shell, double area, Report report) {
        var hot = tube.temperature() > shell.temperature() ? tube : shell;
        var cold = hot == tube ? shell : tube;
        var hotSide = ExchangerRating.side(u.thermo(), hot, cold.temperature(), hot.temperature());
        var coldSide = ExchangerRating.side(u.thermo(), cold, cold.temperature(), hot.temperature());
        if(u.passages().exchangerType()==com.wormzjl.icheme.science.equipment.ExchangerType.CROSSFLOW) {
            var at=ExchangerRating.crossflow(hot==tube?hotSide:coldSide,hot==tube?coldSide:hotSide,area,null);
            if(!at.converged())throw new FlowsheetFailure("exchanger.heat_cross");
            report.reading("duty",Math.abs(at.intoTube()));report.reading("approach",at.approach());
            return at.intoTube();
        }
        double duty = ExchangerRating.duty(hotSide, coldSide, area, hot.temperature(), cold.temperature());
        report.reading("duty", duty);
        report.reading("approach", ExchangerRating.rate(hotSide, coldSide, duty).approach());
        return hot == tube ? -duty : duty;
    }


    /** What the duty asks of the surface. It runs after both sides, reads the inlets and changes nothing. */
    private static Calculation rating(WiredUnit u, String tube, String shell, boolean onTube, String link) {
        return new Calculation(u.part("rating"), u.id(), List.of(tube, shell), List.of(), List.of(link), List.of(), Calculation.Kind.CHECK, (board, report) -> {
            var t = board.stream(tube);
            var s = board.stream(shell);
            double into = onTube ? board.link(link) : -board.link(link);
            if (t.empty() || s.empty() || into == 0) return;
            var hot = into > 0 ? s : t;
            var cold = hot == s ? t : s;
            if (!(hot.temperature() > cold.temperature())) {
                report.note(Note.warning(u.id(), "exchanger.heat_cross"));
                return;
            }
            var hotCurve=ExchangerRating.side(u.thermo(), hot, cold.temperature(), hot.temperature());
            var coldCurve=ExchangerRating.side(u.thermo(), cold, cold.temperature(), hot.temperature());
            var result = ExchangerRating.required(u.passages().exchangerType(),hot==t?hotCurve:coldCurve,hot==t?coldCurve:hotCurve,Math.abs(into));
            report.reading("approach", result.approach());
            if (Double.isFinite(result.area())) report.reading("area_needed", result.area());
            else report.note(Note.warning(u.id(), "exchanger.heat_cross"));
        });
    }
}
