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
 *
 * <p>The door may set the coils' outlet pressure ({@link #PRESSURE}; batch 2026-12-11-crude-heater-outlet), as a crude heater's
 * coil outlet stands just over its column's flash zone: the pass valves at the heater's inlet let the stream down at constant
 * enthalpy to where the coils leave it at that pressure, and take what the inlet holds over it. They stand before the pair in
 * series, before the convection coil where a direct crossover joins it to the radiant coil, and at the radiant coil's inlet
 * where the coils carry two streams. A heater with no set loses its coils' drop from the inlet.
 */
public final class FiredHeaterUnit implements UnitModel {
    private static final String CONVECTION_IN = "convection_in", CONVECTION_OUT = "convection_out", RADIANT_IN = "radiant_in", RADIANT_OUT = "radiant_out";
    /** The passages, by the door's drops: both coils in series, or each set apart. */
    public static final String COILS = "coils", CONVECTION_DROP = "convection_drop", RADIANT_DROP = "radiant_drop";
    /** The coils' outlet pressure, Pa; absent: the coils lose their drop from the inlet. */
    public static final String PRESSURE = "pressure";
    /** The pass valves' search: it stops within this of the set outlet (Pa), or after this many rounds. */
    private static final double SAME_OUTLET = 100;
    private static final int MOST_ROUNDS = 40;
    /** Under this share of the set outlet the pass valves' search counts the coils as unable to pass the stream. */
    private static final double FLOOR_SHARE = 0.5;

    /** The coils' set outlet pressure (Pa), NaN where the door sets none; a set that is not above zero is refused. */
    public static double outletPressure(Params params) {
        double set = params.number(PRESSURE, Double.NaN);
        if (!Double.isNaN(set) && !(set > 0)) throw new FlowsheetFailure("unit.setting", PRESSURE);
        return set;
    }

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
        double limit = p.number("limit", Double.POSITIVE_INFINITY), set = outletPressure(p);
        if (!separateCoils(p)) {
            return List.of(u.through("in", "out", (board, report) -> radiant(u, board, report, "in", "out", limit, COILS, p.number(RADIANT_DROP, 0) + p.number(CONVECTION_DROP, 0), 0, set, Double.NaN)));
        }
        // The radiant inlet is a required port, which FlowsheetCompiler holds: only the convection coil may stand unwired.
        outletTarget(p, "convection_target");
        if (u.wire(CONVECTION_IN) == null) {
            if (u.wire(CONVECTION_OUT) != null) throw new FlowsheetFailure("unit.free_inlet", CONVECTION_IN);
            return List.of(u.through(RADIANT_IN, RADIANT_OUT, (board, report) -> radiant(u, board, report, RADIANT_IN, RADIANT_OUT, limit, RADIANT_DROP, p.number(RADIANT_DROP, 0), 0, set, Double.NaN)));
        }
        String taken = u.part("taken");
        // Through a direct crossover the pass valves stand before the convection coil, as a heater's pass valves stand at its
        // inlet; with the coils on two streams they stand at the radiant coil's inlet.
        boolean crossover = !Double.isNaN(set) && u.out(CONVECTION_OUT).equals(u.wire(RADIANT_IN));
        var convection = new Calculation(u.part("convection"), u.id(), List.of(u.wire(CONVECTION_IN)), List.of(u.out(CONVECTION_OUT)), List.of(), List.of(taken), Calculation.Kind.STEP,
                (board, report) -> board.link(taken, convection(u, board, report, limit, set, crossover)));
        var radiant = new Calculation(u.part("radiant"), u.id(), List.of(u.wire(RADIANT_IN)), List.of(u.out(RADIANT_OUT)), List.of(taken), List.of(), Calculation.Kind.STEP, (board, report) -> {
            var in = board.stream(u.wire(RADIANT_IN));
            if (in.empty()) board.stream(u.out(RADIANT_OUT), in);
            else radiant(u, board, report, RADIANT_IN, RADIANT_OUT, limit - board.link(taken), RADIANT_DROP, p.number(RADIANT_DROP, 0), board.link(taken), crossover ? Double.NaN : set,
                    crossover ? set : Double.NaN);
        });
        return List.of(convection, radiant);
    }

    /**
     * Fires the convection coil and returns the heat it absorbed from the shared firing budget; {@code set} the radiant coil's set
     * outlet, NaN for none, which the pass valves at this coil's inlet hold through a direct {@code crossover}.
     */
    private static double convection(WiredUnit u, Board board, Report report, double limit, double set, boolean crossover) {
        var in = board.stream(u.wire(CONVECTION_IN));
        if (in.empty()) {
            u.write(board, report, CONVECTION_OUT, in);
            report.reading("duty", 0);
            return 0;
        }
        var p = u.params();
        double typed = p.number(CONVECTION_DROP, 0), radiantTyped = p.number(RADIANT_DROP, 0);
        var coil = in;
        if (crossover) {
            boolean laws = u.passages().passage(CONVECTION_DROP) != null || u.passages().passage(RADIANT_DROP) != null;
            // The search's trials read their drops on a scratch report, so only the coils' fired drops stand on the heater's.
            var trial = new Report();
            coil = passValves(u, report, in, set, laws ? Double.NaN : typed + radiantTyped, pressure -> orNone(() -> {
                var convected = coilOut(u, trial, down(u, in, pressure), "convection_temperature", limit, CONVECTION_DROP, typed, set);
                return coilOut(u, trial, convected, "temperature", limit - (convected.enthalpy() - in.enthalpy()), RADIANT_DROP, radiantTyped, set).pressure();
            }));
        }
        // Past the valves a coil's law climbs from no drop, as the valves' search did.
        var out = fire(u, report, coil, "convection_temperature", limit, CONVECTION_DROP, coil == in || u.passages().passage(CONVECTION_DROP) == null ? typed : 0);
        // The heat side's records (WP8c) size the whole Auto heater on its whole duty: the inlet fired to the radiant coil's set
        // outlet at the radiant coil's outlet: its set, else this coil's outlet less the unsized radiant coil's typed drop. Through a
        // direct crossover that is the heat both coils take, its flash included.
        var fired = out;
        var into = coil;
        out = react(u, report, coil, out, CONVECTION_DROP, () -> Math.max(fired(u, into, "temperature",
                Double.isNaN(set) ? WiredUnit.after(fired, radiantTyped) : set).enthalpy(), fired.enthalpy()) - in.enthalpy());
        double absorbed = out.enthalpy() - in.enthalpy();
        u.write(board, report, CONVECTION_OUT, out);
        report.reading("duty", absorbed);
        return absorbed;
    }

    /**
     * The last coil, or both in series, fired to the door's outlet temperature within {@code limit}; {@code before} the heat a convection
     * coil set apart took first (W), which an unsized heater's Auto size counts with this pair's. {@code set} is the coils' set outlet
     * pressure (Pa), which the pass valves at this coil's inlet hold, NaN for none; {@code upstream} the set that the valves before a
     * direct crossover's convection coil hold instead, NaN for none: this coil's law then climbs from the drop they left it.
     */
    private static void radiant(WiredUnit u, Board board, Report report, String inlet, String outlet, double limit, String passage, double typed, double before, double set,
                                double upstream) {
        var in = board.stream(u.wire(inlet));
        boolean law = u.passages().passage(passage) != null;
        var trial = new Report();
        var coils = Double.isNaN(set) ? in : passValves(u, report, in, set, law ? Double.NaN : typed, pressure -> orNone(() ->
                coilOut(u, trial, down(u, in, pressure), "temperature", limit, passage, typed, set).pressure()));
        // Past the valves the coils' law starts from the drop their search found, the let-down pressure over the set.
        double start = !law ? typed : coils != in ? coils.pressure() - set : !Double.isNaN(upstream) && in.pressure() > upstream ? in.pressure() - upstream : typed;
        var out = fire(u, report, coils, "temperature", limit, passage, start);
        var fired = out;
        out = react(u, report, coils, out, passage, () -> before + fired.enthalpy() - in.enthalpy());
        u.write(board, report, outlet, out);
        report.reading("duty", out.enthalpy() - in.enthalpy());
        report.reading("vapour", u.thermo().vapourShare(out));
    }

    /**
     * The stream into the coils past the pass valves: {@code in} let down at constant enthalpy to the pressure from which the coils
     * leave it at {@code set} (Pa), within {@link #SAME_OUTLET} over it. {@code leaves} gives where the coils leave it from an inlet
     * pressure (NaN where they cannot pass it); {@code exact} is the coils' typed drop where none has a law, which needs no search,
     * else NaN, and the search brackets. An inlet that cannot reach the set passes the valves wide open: the coils run from it, and
     * the heater says so. The valves' drop reads as {@code valves}. The let-down stream carries the inlet's enthalpy exactly.
     */
    private static FlowStream passValves(WiredUnit u, Report report, FlowStream in, double set, double exact, java.util.function.DoubleUnaryOperator leaves) {
        if (in.empty()) return in;
        double top = in.pressure(), reached = leaves.applyAsDouble(top);
        if (!(reached >= set)) {
            report.note(Note.warning(u.id(), "heater.outlet_short", String.valueOf(set), String.valueOf(Double.isNaN(reached) ? 0 : reached)));
            report.reading("valves", 0);
            return in;
        }
        double high = top;
        if (!Double.isNaN(exact)) high = Math.min(top, set + exact);
        else if (reached - set > SAME_OUTLET) {
            // Bracketed: from high the coils leave at or over the set, from low (the set itself, as the coils lose something, or
            // where they cannot pass the stream) under it. A secant step inside the bracket, a halving where it would stall.
            double low = set, lowGap = Double.NaN, highGap = reached - set;
            for (int round = 0; round < MOST_ROUNDS && highGap > SAME_OUTLET; round++) {
                double middle = Double.isNaN(lowGap) || round % 3 == 2 ? 0.5 * (low + high) : high - highGap * (high - low) / (highGap - lowGap);
                if (!(middle > low && middle < high)) middle = 0.5 * (low + high);
                double gap = leaves.applyAsDouble(middle) - set;
                if (gap >= 0) {
                    high = middle;
                    highGap = gap;
                } else {
                    low = middle;
                    lowGap = gap;
                }
            }
        }
        report.reading("valves", top - high);
        return high >= top ? in : down(u, in, high);
    }

    /** {@code in} let down at constant enthalpy to {@code pressure}, carrying its enthalpy exactly; {@code in} itself at or over its own. */
    private static FlowStream down(WiredUnit u, FlowStream in, double pressure) {
        if (pressure >= in.pressure()) return in;
        var down = u.thermo().heated(in, 0, pressure);
        return new FlowStream(down.temperature(), down.pressure(), down.amountsView(), in.enthalpy(), down.mass(), down.state(), down.tags());
    }

    /**
     * One coil's outlet from {@code at}, fired to the outlet temperature {@code temperature} names within {@code limit}, past its typed
     * drop, or its law climbing from no drop, so it never passes the floor on its way; a search below {@link #FLOOR_SHARE} of {@code set}
     * cannot pass the stream. Books no duty and says nothing: the pass valves' search reads it.
     */
    private static FlowStream coilOut(WiredUnit u, Report report, FlowStream at, String temperature, double limit, String passage, double typed, double set) {
        if (u.passages().passage(passage) == null) return held(u, at, limit, fired(u, at, temperature, WiredUnit.after(at, typed)));
        return u.leaving(passage, at, 0, q -> {
            if (q < FLOOR_SHARE * set) throw new FlowsheetFailure("unit.pressure");
            return held(u, at, limit, fired(u, at, temperature, q));
        }, report);
    }

    /** {@code pressure}'s value, NaN where the coils cannot pass the stream: no pressure left, or a state the thermodynamics refuse. */
    private static double orNone(java.util.function.DoubleSupplier pressure) {
        try {
            return pressure.getAsDouble();
        } catch (com.wormzjl.icheme.science.thermo.ThermoRefusal refused) {
            return Double.NaN;
        } catch (FlowsheetFailure refused) {
            if (refused.key().equals("unit.pressure") || refused.key().equals("thermo.no_state")) return Double.NaN;
            throw refused;
        }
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
