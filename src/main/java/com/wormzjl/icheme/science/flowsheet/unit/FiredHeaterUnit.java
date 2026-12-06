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
import com.wormzjl.icheme.science.flowsheet.SheetReactions;
import com.wormzjl.icheme.science.flowsheet.UnitModel;
import com.wormzjl.icheme.science.flowsheet.WiredUnit;

import java.util.List;

/**
 * A fired heater fires its coils to outlet temperatures within its firing limit. Set apart, the convection and radiant coils have
 * their own stream connections and outlet temperatures: the radiant coil runs alone or after the convection coil, whose heat
 * counts toward the shared limit first; a convection coil without a radiant coil is refused. In series ({@code coils} absent or
 * {@code series}) both coils are one pair with one outlet temperature. A coil at the limit falls short of its outlet, and one set
 * below its inlet passes the stream; each says so. For every passage the pressure drop is typed until the heater has a size, after
 * which the passage law sets it at the run's flow (sizing plan section 3.11, D19).
 */
public final class FiredHeaterUnit implements UnitModel {
    private static final String CONVECTION_IN = "convection_in", CONVECTION_OUT = "convection_out", RADIANT_IN = "radiant_in", RADIANT_OUT = "radiant_out";
    /** The passages, by the door's drops: both coils in series, or each set apart. */
    public static final String COILS = "coils", CONVECTION_DROP = "convection_drop", RADIANT_DROP = "radiant_drop";

    /** Whether the sheet draws each coil's ends; otherwise both coils are one passage in series. */
    public static boolean separateCoils(Params params) {
        return params.text(COILS, "series").equals("apart");
    }

    @Override public List<Port> ports(Params params) {
        if (separateCoils(params)) return List.of(Port.optionalIn(CONVECTION_IN), Port.out(CONVECTION_OUT), Port.in(RADIANT_IN), Port.out(RADIANT_OUT));
        return List.of(Port.in("in"), Port.out("out"));
    }

    @Override public List<Passage> passages(Params params) {
        return separateCoils(params) ? List.of(Passage.named("convection"), Passage.named("radiant")) : List.of(Passage.THROUGH);
    }

    @Override public List<Calculation> calculations(WiredUnit u) {
        var p = u.params();
        outletTarget(p, "target");
        double limit = p.number("limit", Double.POSITIVE_INFINITY);
        if (!separateCoils(p)) {
            return List.of(u.through("in", "out", (board, report) -> radiant(u, board, report, "in", "out", limit, COILS, p.number(RADIANT_DROP, 0) + p.number(CONVECTION_DROP, 0), 0)));
        }
        // The radiant inlet is a required port, which FlowsheetCompiler holds: only the convection coil may stand unwired.
        outletTarget(p, "convection_target");
        if (u.wire(CONVECTION_IN) == null) {
            if (u.wire(CONVECTION_OUT) != null) throw new FlowsheetFailure("unit.free_inlet", CONVECTION_IN);
            return List.of(u.through(RADIANT_IN, RADIANT_OUT, (board, report) -> radiant(u, board, report, RADIANT_IN, RADIANT_OUT, limit, RADIANT_DROP, p.number(RADIANT_DROP, 0), 0)));
        }
        String taken = u.part("taken");
        var convection = new Calculation(u.part("convection"), u.id(), List.of(u.wire(CONVECTION_IN)), List.of(u.out(CONVECTION_OUT)), List.of(), List.of(taken), Calculation.Kind.STEP,
                (board, report) -> board.link(taken, convection(u, board, report, limit)));
        var radiant = new Calculation(u.part("radiant"), u.id(), List.of(u.wire(RADIANT_IN)), List.of(u.out(RADIANT_OUT)), List.of(taken), List.of(), Calculation.Kind.STEP, (board, report) -> {
            var in = board.stream(u.wire(RADIANT_IN));
            if (in.empty()) board.stream(u.out(RADIANT_OUT), in);
            else radiant(u, board, report, RADIANT_IN, RADIANT_OUT, limit - board.link(taken), RADIANT_DROP, p.number(RADIANT_DROP, 0), board.link(taken));
        });
        return List.of(convection, radiant);
    }

    /** Fires the convection coil and returns the heat it absorbed from the shared firing budget. */
    private static double convection(WiredUnit u, Board board, Report report, double limit) {
        var in = board.stream(u.wire(CONVECTION_IN));
        if (in.empty()) {
            u.write(board, report, CONVECTION_OUT, in);
            report.reading("duty", 0);
            return 0;
        }
        var p = u.params();
        var out = fire(u, report, in, "convection_temperature", limit, CONVECTION_DROP, p.number(CONVECTION_DROP, 0));
        // The heat side's records (WP8c) size the whole Auto heater on its whole duty: the inlet fired to the radiant coil's set
        // outlet at the radiant coil's outlet, this coil's outlet less the unsized radiant coil's typed drop. Through a direct
        // crossover that is the heat both coils take, its flash included.
        var fired = out;
        out = react(u, report, in, out, CONVECTION_DROP,
                () -> Math.max(fired(u, in, "temperature", WiredUnit.after(fired, p.number(RADIANT_DROP, 0))).enthalpy(), fired.enthalpy()) - in.enthalpy());
        double absorbed = out.enthalpy() - in.enthalpy();
        u.write(board, report, CONVECTION_OUT, out);
        report.reading("duty", absorbed);
        return absorbed;
    }

    /**
     * The last coil, or both in series, fired to the door's outlet temperature within {@code limit}; {@code before} the heat a convection
     * coil set apart took first (W), which an unsized heater's Auto size counts with this pair's.
     */
    private static void radiant(WiredUnit u, Board board, Report report, String inlet, String outlet, double limit, String passage, double typed, double before) {
        var in = board.stream(u.wire(inlet));
        var out = fire(u, report, in, "temperature", limit, passage, typed);
        var fired = out;
        out = react(u, report, in, out, passage, () -> before + fired.enthalpy() - in.enthalpy());
        u.write(board, report, outlet, out);
        report.reading("duty", out.enthalpy() - in.enthalpy());
        report.reading("vapour", u.thermo().vapourShare(out));
    }

    /** A coil's target, which is its outlet temperature: a saved sheet that names any other target is refused. */
    private static void outletTarget(Params params, String key) {
        if (!params.text(key, "outlet").equals("outlet")) throw new FlowsheetFailure("unit.setting", key);
    }

    /**
     * One pair fired to the outlet temperature that {@code temperature} names, within {@code limit}. Its coils lose the door's {@code typed} drop, or once the heater has a
     * size their law along the heat at the run's flow, which reads the outlet: the pressure is found first, then fired at.
     */
    private static FlowStream fire(WiredUnit u, Report report, FlowStream in, String temperature, double limit, String passage, double typed) {
        double pressure = u.passages().passage(passage) == null ? WiredUnit.after(in, typed)
                : u.leaving(passage, in, typed, at -> held(u, in, limit, fired(u, in, temperature, at)), report).pressure();
        var out = fired(u, in, temperature, pressure);
        double heat = out.enthalpy() - in.enthalpy();
        if (heat < 0 || heat > limit) {
            report.note(heat < 0 ? Note.warning(u.id(), "heater.cools") : Note.warning(u.id(), "heater.limit", String.valueOf(heat), String.valueOf(limit)));
            heat = heat < 0 ? 0 : limit;
            out = u.thermo().heated(in, heat, pressure);
            // The coils give what was fired, no more: the outlet carries the inlet's enthalpy and that heat exactly, not the
            // flash's closure across the coils' drop (a heater that is out gives no heat; WP6 of batch 2026-11-27).
            out = new FlowStream(out.temperature(), out.pressure(), out.amountsView(), in.enthalpy() + heat, out.mass(), out.state(), out.tags());
        }
        report.duty(heat);
        return out;
    }

    /**
     * {@code out} with the heat side's records over {@code passage} (WP8c, {@link SheetReactions#side}): its sized volume, or
     * the coils' of the Auto heater for {@code duty} W where it has no size. A stream without tags is untouched.
     */
    private static FlowStream react(WiredUnit u, Report report, FlowStream in, FlowStream out, String passage, java.util.function.DoubleSupplier duty) {
        if (out.tags() == null || out.empty()) return out;
        double sized = u.passages().volume(passage);
        return SheetReactions.side(u.thermo(), in, out, () -> sized > 0 ? sized : SheetReactions.autoCoils(duty.getAsDouble(), u.passages().designFlow(), passage), report, "");
    }

    private static FlowStream fired(WiredUnit u, FlowStream in, String temperature, double pressure) {
        return u.thermo().atTemperature(in, u.params().number(temperature), pressure);
    }

    /** {@code out} as the fire can give it: none below the inlet, at most {@code limit}. */
    private static FlowStream held(WiredUnit u, FlowStream in, double limit, FlowStream out) {
        double heat = out.enthalpy() - in.enthalpy();
        return heat < 0 || heat > limit ? u.thermo().heated(in, heat < 0 ? 0 : limit, out.pressure()) : out;
    }
}
