package com.wormzjl.icheme.science.flowsheet.unit;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.flowsheet.Board;
import com.wormzjl.icheme.science.flowsheet.Calculation;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFailure;
import com.wormzjl.icheme.science.flowsheet.Note;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.Port;
import com.wormzjl.icheme.science.flowsheet.Report;
import com.wormzjl.icheme.science.flowsheet.SheetTags;
import com.wormzjl.icheme.science.flowsheet.UnitModel;
import com.wormzjl.icheme.science.flowsheet.WiredUnit;
import com.wormzjl.icheme.science.fluid.network.DesalterField;
import com.wormzjl.icheme.science.fluid.network.Separation;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.solute.Desalting;

import java.util.List;

/**
 * An electric desalter on a sheet (batch 2026-11-16-solute-reaction-system, WP6 P5a): crude in through {@link #IN} and its
 * wash water through {@link #WASH} (batch 2026-11-24-test-world-desalter, owner "S1 two ports": the world's desalter has
 * the two inlets, each through its valve; a crude that already carries its wash water leaves the second unwired), desalted
 * oil and brine out. The two inlets join at the vessel's pressure, each valve throttling its own stream to it; a wash water
 * below that pressure is noted, as its valve cannot pass it. A liquid-full lying vessel ({@code diameter} by {@code length}, the constructor's 3.5 by 16 m by
 * default) at its inlet's pressure less a drop, or at a set pressure. Its field ({@code field} "on", the default) draws
 * {@link DesalterField#power} over its plan area at the vessel's temperature, and that power enters the liquid; the drops
 * settle as {@link DesalterField#field} gives them at the oil's carrier viscosity. With the field off, or a gas phase in the vessel (gas shorts the grids, the world's
 * rule, with a notice), there is no power and the drops are {@link Separation#NO_FIELD}. The oil outlet carries the water
 * the oil layer does not settle and the brine the oil its water layer does not (the world's {@link Separation#carried}, on
 * {@link DesalterField#numbers}); a gas leaves with the oil. The water's ions leave with the brine.
 */
public final class DesalterUnit implements UnitModel {
    public static final String IN = "in", WASH = "wash", OIL = "oil", BRINE = "brine";
    /** The design's defaults: the constructor's desalter, m. */
    public static final double DIAMETER = 3.5, LENGTH = 16;
    /** The field's power is settled at the vessel's temperature to this share, in at most {@link #PASSES} flashes. */
    private static final double SETTLED = 1e-9;
    private static final int PASSES = 6;

    @Override public List<Port> ports(Params params) {
        return List.of(Port.in(IN), Port.optionalIn(WASH), Port.out(OIL), Port.out(BRINE));
    }

    /**
     * What enters the vessel: the crude {@code crude} and the wash water {@code wash} (empty when unwired), their amounts,
     * enthalpies, solids and tags added, at the crude's pressure (the vessel flashes it at its own).
     */
    public static FlowStream feed(FlowThermo thermo, FlowStream crude, FlowStream wash) {
        if (wash.empty()) return crude;
        if (crude.empty()) return wash;
        return sum(thermo, crude.pressure(), crude, wash);
    }

    /** The desalter a sheet unit's door describes; a size the constructor cannot build is refused. */
    public static EquipmentShape shape(Params params) {
        double diameter = params.number("diameter", DIAMETER), length = params.number("length", LENGTH);
        var design = UnitDesign.of(EquipmentShape.Kind.DESALTER);
        if (!(diameter >= design.minSize() && diameter <= design.maxSize())) throw new FlowsheetFailure("unit.setting", "diameter");
        if (!(length >= design.minLength(diameter) && length <= design.maxLength(diameter) && length == Math.rint(length))) throw new FlowsheetFailure("unit.setting", "length");
        return EquipmentShape.unit(EquipmentShape.Kind.DESALTER, diameter, length, EquipmentShape.Heading.NORTH, 0);
    }

    /** The vessel's pressure: its inlet's less the door's drop, or the door's set pressure, Pa. */
    public static double pressure(Params params, FlowStream in) {
        return params.text("pressure_mode", "inlet").equals("set") ? params.number("pressure") : in.pressure() - params.number("drop", 0);
    }

    /** Whether the door's field is on. */
    public static boolean field(Params params) {
        return switch (params.text("field", "on")) {
            case "on" -> true;
            case "off" -> false;
            default -> throw new FlowsheetFailure("unit.setting", "field");
        };
    }

    @Override public List<Calculation> calculations(WiredUnit u) {
        String washed = u.wire(WASH);
        return List.of(u.calculation(washed == null ? List.of(u.wire(IN)) : List.of(u.wire(IN), washed), List.of(u.out(OIL), u.out(BRINE)), (board, report) -> {
            var crude = board.stream(u.wire(IN));
            var wash = washed == null ? FlowStream.empty(crude.amountsView().length) : board.stream(washed);
            var thermo = u.thermo();
            var in = feed(thermo, crude, wash);
            if (in.empty()) {
                u.write(board, report, OIL, in);
                u.write(board, report, BRINE, in);
                return;
            }
            var shape = shape(u.params());
            boolean on = field(u.params());
            double pressure = pressure(u.params(), crude.empty() ? in : crude);
            if (!(pressure > 0)) throw new FlowsheetFailure("unit.pressure");
            if (!wash.empty() && !crude.empty() && wash.pressure() < pressure) report.note(Note.warning(u.id(), "desalter.wash"));
            double area = shape.gridArea(), power = 0;
            var held = thermo.heated(in, 0, pressure);
            if (on && DesalterField.holds(held.state())) {
                // The law at the vessel's own temperature: the heat raises it by a few hundredths of a kelvin and the law by
                // 1.7 % per kelvin, so each pass shrinks the change about a hundred thousand times; two or three settle it.
                var heated = held;
                for (int pass = 0; pass < PASSES; pass++) {
                    double next = DesalterField.power(area, heated.temperature());
                    if (pass > 0 && Math.abs(next - power) <= SETTLED * next) break;
                    power = next;
                    heated = thermo.heated(in, power, pressure);
                }
                if (DesalterField.holds(heated.state())) held = heated;
                else power = 0;
            }
            if (on && power == 0) report.note(Note.warning(u.id(), "desalter.gas"));
            report.duty(held.enthalpy() - in.enthalpy());
            report.reading("power", power);
            report.reading("temperature", held.temperature());
            report.reading("pressure", held.pressure());
            report.reading("wash", wash(thermo, held));
            held = SheetTags.speciate(thermo, held, report);
            var outlets = SheetTags.phases(thermo, held, List.of(thermo.phase(held, FluidThermodynamics.GAS), thermo.phase(held, FluidThermodynamics.OIL), thermo.phase(held, FluidThermodynamics.AQUEOUS)),
                    new boolean[]{false, true, true}, new boolean[]{false, false, true});
            var oil = outlets.get(0).empty() ? outlets.get(1) : sum(thermo, pressure, outlets.get(0), outlets.get(1));
            var water = outlets.get(2);
            double qOil = oil.empty() ? 0 : oil.state().volume(), qWater = water.empty() ? 0 : water.state().volume();
            double[] numbers = DesalterField.numbers(thermo.model(), held.state(), shape.fluidGeometry(), power > 0, qOil, qWater,
                    thermo.model().particles(held.tags(), held.amountsView()));
            report.reading("settling_water", numbers[0]);
            report.reading("settling_oil", numbers[1]);
            // WP6 P5b: the salt law at entry on the oil that entered, at the unit's own N. A desalter's brine drop is its water
            // drop (the field's and NO_FIELD), and the law's area and flow are the oil layer's as Separation.numbers takes them, so
            // the law's v_s A / Q is numbers[0].
            var removal = Double.isFinite(numbers[0]) ? Desalting.removal(numbers[0], washRatio(thermo, held)) : Desalting.Removal.NONE;
            var landed = land(thermo, oil, water, removal);
            oil = landed.oil();
            water = landed.brine();
            report.reading("chloride_in", landed.in());
            report.reading("chloride_removed", landed.removed());
            // The share of the chloride that entered on the oil which left with the brine; none where no salt entered (the door's empty Removed).
            if (landed.in() > 0) report.reading("salt_removed", landed.removed() / landed.in());
            double waterInOil = Separation.carried(numbers[0], qWater, qOil), oilInWater = Separation.carried(numbers[1], qOil, qWater);
            report.reading("water_in_oil", waterInOil);
            report.reading("oil_in_water", oilInWater);
            // The volumes each outlet carries of the other's liquid, as shares of what that liquid's own layer gave.
            double toOil = qWater > 0 ? Math.min(1, waterInOil * qOil / qWater) : 0, toBrine = qOil > 0 ? Math.min(1, oilInWater * qWater / qOil) : 0;
            var oilOut = carry(thermo, pressure, oil, toBrine, water, toOil);
            var brineOut = carry(thermo, pressure, water, toOil, oil, toBrine);
            u.write(board, report, OIL, oilOut);
            u.write(board, report, BRINE, brineOut);
        }));
    }

    /** The wash water's share of the oil, %: {@link #washRatio} in per cent. */
    static double wash(FlowThermo thermo, FlowStream held) {
        return 100 * washRatio(thermo, held);
    }

    /**
     * The salt law's {@code W} on what entered ({@code SaltEntry.plan}'s form): the free (aqueous) water's mass over the oil
     * phase's, its water left out, kg/kg. 0 with no oil.
     */
    static double washRatio(FlowThermo thermo, FlowStream held) {
        var state = held.state();
        if (state == null) return 0;
        var mw = thermo.model().molecularWeights();
        int water = mw.length - 1, oilSlot = state.slot(FluidThermodynamics.OIL), aqueous = state.slot(FluidThermodynamics.AQUEOUS);
        double oil = 0, free = aqueous < 0 ? 0 : state.amountsView(aqueous)[water] * mw[water];
        if (oilSlot >= 0) for (int c = 0; c < water; c++) oil += state.amountsView(oilSlot)[c] * mw[c];
        return oil > 0 ? free / oil : 0;
    }

    /**
     * The oil and the brine after the salt law, with the chlorine-bearing tags' kg/s that entered on the oil and that left it:
     * {@code salt} and {@code hydrolysable_chloride} on each oil carrier lose {@code removal}'s shares and the brine's water
     * gains them, kg for kg, as the world lands them ({@code TagTransport}'s entry terms take the share off every oil carrier,
     * {@code SaltEntry.reading} counts every oil carrier's liquid). An oil carrier's salt counts wherever its liquid went: a
     * cut dissolved in the brine carries its share of the tag there (the phase split's rule), so the brine's oil carriers
     * enter and lose the shares too; they stay in the brine either way, so the outlets' totals are the same.
     */
    record Landed(FlowStream oil, FlowStream brine, double in, double removed) {
    }

    static Landed land(FlowThermo thermo, FlowStream oil, FlowStream brine, Desalting.Removal removal) {
        var axis = thermo.tagModel();
        int water = axis.water(), salt = axis.indexOf("salt"), hydrolysable = axis.indexOf("hydrolysable_chloride");
        if (oil.empty() || oil.tags() == null) return new Landed(oil, brine, 0, 0);
        double[][] kg = oil.tags().kg();
        double[][] gained = brine.empty() || brine.tags() == null ? null : brine.tags().kg();
        double in = 0, removed = 0;
        double[] moved = new double[kg.length];
        for (int t : new int[]{salt, hydrolysable}) {
            if (t < 0) continue;
            double share = t == salt ? removal.salt() : removal.hydrolysable();
            for (var rows : gained == null ? new double[][][]{kg} : new double[][][]{kg, gained})
                for (int c = 0; c < water; c++) {
                    in += rows[t][c];
                    double gone = share * rows[t][c];
                    rows[t][c] -= gone;
                    moved[t] += gone;
                }
            removed += moved[t];
        }
        if (!(removed > 0) || brine.empty()) return new Landed(oil, brine, in, 0);
        if (gained == null) gained = new double[kg.length][axis.carrierCount()];
        for (int t = 0; t < kg.length; t++) gained[t][water] += moved[t];
        return new Landed(oil.withTags(axis.set(kg)), brine.withTags(axis.set(gained)), in, removed);
    }

    /** {@code own} less its share {@code lost}, with {@code gained} of {@code other}: one outlet's stream. Amounts, enthalpy, solids and tags each add. */
    private static FlowStream carry(FlowThermo thermo, double pressure, FlowStream own, double lost, FlowStream other, double gained) {
        if (lost == 0 && gained == 0) return own;
        var kept = share(thermo, pressure, own, 1 - lost);
        var taken = share(thermo, pressure, other, gained);
        if (taken.empty()) return kept;
        if (kept.empty()) return taken;
        return sum(thermo, pressure, kept, taken);
    }

    private static FlowStream share(FlowThermo thermo, double pressure, FlowStream stream, double share) {
        if (share == 1 || stream.empty()) return stream;
        if (share == 0) return FlowStream.empty(stream.amountsView().length);
        double[] amounts = stream.amounts();
        for (int k = 0; k < amounts.length; k++) amounts[k] *= share;
        return thermo.atEnthalpy(pressure, stream.enthalpy() * share, amounts, stream.temperature(), stream.solids().scale(share), SheetTags.share(thermo, stream.tags(), share));
    }

    private static FlowStream sum(FlowThermo thermo, double pressure, FlowStream a, FlowStream b) {
        double[] amounts = a.amounts();
        for (int k = 0; k < amounts.length; k++) amounts[k] += b.amountsView()[k];
        return thermo.atEnthalpy(pressure, a.enthalpy() + b.enthalpy(), amounts, a.temperature(), a.solids().plus(b.solids()), SheetTags.mix(thermo, List.of(a, b)));
    }
}
