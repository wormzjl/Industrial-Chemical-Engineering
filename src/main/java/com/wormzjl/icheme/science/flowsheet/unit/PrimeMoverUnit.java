package com.wormzjl.icheme.science.flowsheet.unit;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.TurbineExhaustLayout;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.flowsheet.Calculation;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFailure;
import com.wormzjl.icheme.science.flowsheet.Note;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.Port;
import com.wormzjl.icheme.science.flowsheet.UnitModel;
import com.wormzjl.icheme.science.flowsheet.WiredUnit;
import com.wormzjl.icheme.science.fluid.network.Burners;
import com.wormzjl.icheme.science.fluid.network.ExhaustCoil;
import com.wormzjl.icheme.science.machine.Motor;
import com.wormzjl.icheme.science.machine.PrimeMover;

import java.util.ArrayList;
import java.util.List;

/**
 * A combustion engine or a gas turbine (batch 2026-11-10-prime-movers, PRIME_MOVERS_PLAN.md section 11, owner P14 A): the world's
 * law. The admitted fuel leaves the sheet through the combustor, as a flare's gas does ({@link FlareUnit}); its heat gives the
 * shaft power on the model's Willans line ({@link PrimeMover}). The model ({@code model}: 0 for the smallest whose rated fuel
 * covers the offered fuel with the 20 % spare, or the model's number) is the world's. A gas turbine returns the fuel it
 * cannot admit at its supply pressure through a separate material outlet. Its optional steam coil uses the world's
 * {@link ExhaustCoil} on the feedwater's heat curve.
 */
public final class PrimeMoverUnit implements UnitModel {
    public static final String FUEL = "fuel", FEEDWATER = "feedwater", STEAM = "steam", REJECTED_FUEL = "rejected_fuel";
    /** A vapour share under this is a liquid; over one less this, a gas. */
    private static final double TRACE = 1e-6;
    /** The spare the automatic model holds over the fuel. */
    public static final double SPARE = Motor.SPARE;

    private final PrimeMover.Family family;

    public PrimeMoverUnit(PrimeMover.Family family) {
        this.family = family;
    }

    @Override public List<Port> ports(Params params) {
        return family == PrimeMover.Family.ENGINE ? List.of(Port.in(FUEL))
                : List.of(Port.in(FUEL), Port.optionalIn(FEEDWATER), Port.out(STEAM), Port.out(REJECTED_FUEL));
    }

    /** The kind the family builds. */
    public static EquipmentShape.Kind kind(PrimeMover.Family family) {
        return family == PrimeMover.Family.ENGINE ? EquipmentShape.Kind.COMBUSTION_ENGINE : EquipmentShape.Kind.GAS_TURBINE;
    }

    /** The shape of model {@code model}, with a direct stack or heat recovery for a gas turbine. */
    public static EquipmentShape shape(PrimeMover.Family family, int model, boolean coil) {
        int length = 1;
        if (family == PrimeMover.Family.GAS_TURBINE)
            length = coil ? TurbineExhaustLayout.PACKAGE_RECOVERY : TurbineExhaustLayout.PACKAGE_STACK;
        return EquipmentShape.unit(kind(family), model, length, EquipmentShape.Heading.NORTH, 0);
    }

    /** The family's models, by number. */
    public static int models(PrimeMover.Family family) {
        return PrimeMover.models(family).size();
    }

    /** The smallest model whose rated fuel holds {@code fired} W with the spare; 0 where none does. */
    public static int smallest(PrimeMover.Family family, double fired) {
        var list = PrimeMover.models(family);
        for (int i = 0; i < list.size(); i++) if (list.get(i).ratedFuel() >= SPARE * fired * (1 - 1e-12)) return i + 1;
        return 0;
    }

    @Override public List<Calculation> calculations(WiredUnit u) {
        boolean turbine = family == PrimeMover.Family.GAS_TURBINE;
        String fuel = u.wire(FUEL), water = turbine ? u.wire(FEEDWATER) : null;
        if (turbine && water == null && u.wire(STEAM) != null) throw new FlowsheetFailure("unit.free_inlet", FEEDWATER);
        var reads = new ArrayList<String>();
        reads.add(fuel);
        if (water != null) reads.add(water);
        var writes = new ArrayList<String>();
        if (water != null) writes.add(u.out(STEAM));
        if (turbine) writes.add(u.out(REJECTED_FUEL));
        return List.of(u.calculation(reads, writes, (board, report) -> {
            var thermo = u.thermo();
            var in = board.stream(fuel);
            double perKilogram = in.empty() ? 0 : Burners.perKilogram(in.amountsView(), thermo.model().molecularWeights(), FlareUnit.heatingValues(thermo));
            double fuelMass = turbine ? in.mass() - in.solids().massKg() : in.mass();
            double offered = fuelMass * perKilogram;
            int asked = (int) Math.round(u.params().number("model", 0));
            int model = asked >= 1 && asked <= models(family) ? asked : smallest(family, offered);
            if (model == 0) {
                model = models(family);
                report.note(Note.warning(u.id(), "prime_mover.capacity"));
            }
            var m = PrimeMover.models(family).get(model - 1);
            var law = new PrimeMover(m);
            double fired = offered;
            if (!in.empty()) {
                double vapour = thermo.vapourShare(in);
                boolean wrong = turbine ? 1 - vapour > Burners.GAS_TRACE || !in.solids().empty() : vapour > TRACE;
                if (wrong) {
                    report.note(Note.warning(u.id(), "prime_mover.wrong_fuel"));
                    fired = 0;
                } else if (!(perKilogram > 0)) report.note(Note.warning(u.id(), "prime_mover.not_combustible"));
                else {
                    if (asked >= 1 && offered > m.ratedFuel() * (1 + 1e-9)) report.note(Note.warning(u.id(), "prime_mover.capacity"));
                    if (law.supplyShare(in.pressure()) < 1) report.note(Note.warning(u.id(), "prime_mover.pressure"));
                }
            }
            double burnt = turbine ? law.admissibleFuelHeat(fired, in.pressure()) : Math.min(fired, m.ratedFuel());
            if (turbine) {
                double admitted = offered > 0 ? burnt / offered : 0;
                var rejected = rejectedFuel(thermo, in, 1 - admitted);
                double fuelFlow = in.mass() - rejected.mass();
                report.leaves(fuelFlow, in.enthalpy() - rejected.enthalpy());
                report.reading("fuel_flow", fuelFlow);
                report.reading("rejected_fuel_flow", rejected.mass());
                u.write(board, report, REJECTED_FUEL, rejected);
            } else report.leaves(in.mass(), in.enthalpy());
            double gross = law.gross(burnt), net = law.net(burnt), exhaust = law.exhaustHeat(burnt, gross), flue = law.flue(exhaust);
            double exhaustTemperature = turbine && flue == 0 ? PrimeMover.AIR : m.exhaust();
            report.reading("power", net);
            report.reading("fired", burnt);
            report.reading("efficiency", burnt > 0 ? net / burnt : 0);
            report.reading("model", model);
            report.reading("exhaust", exhaustTemperature);
            report.reading("exhaust_flow", law.exhaustFlow(exhaust));
            report.reading("exhaust_heat", exhaust);
            report.reading("required", m.required());
            report.reading("per_kilogram", perKilogram);
            if (!turbine) report.reading("radiator", law.cooling(burnt, gross));
            if (water != null) {
                var w = board.stream(water);
                double heat = Math.min(exhaust, coil(thermo, w, exhaustTemperature, flue));
                u.write(board, report, STEAM, heat == 0 ? w : thermo.heated(w, heat, w.pressure()));
                report.duty(heat);
                report.reading("coil", heat);
                report.reading("stack", ExhaustCoil.stack(exhaustTemperature, flue, heat));
            } else report.reading("stack", exhaustTemperature);
        }));
    }

    /** The unaccepted share of a fuel stream retains its composition and state. */
    private static FlowStream rejectedFuel(FlowThermo thermo, FlowStream offered, double share) {
        if (share == 1) return offered;
        if (share == 0) return FlowStream.empty(offered.amountsView().length);
        double[] amounts = offered.amounts();
        for (int i = 0; i < amounts.length; i++) amounts[i] *= share;
        return thermo.atEnthalpy(offered.pressure(), offered.enthalpy() * share, amounts, offered.temperature(), offered.solids().scale(share));
    }

    /** The runtime coil's heat law on the feedwater's curve, W. */
    static double coil(FlowThermo thermo, FlowStream water, double gas, double flue) {
        if (water.empty() || !(flue > 0)) return 0;
        double inlet = water.temperature(), top = gas - ExhaustCoil.APPROACH;
        if (inlet > top) return 0;
        var side = ExchangerRating.side(thermo, water, inlet, top);
        return new ExhaustCoil(gas, flue).heat(side.curve(), side.inlet(), side.massFlow());
    }

    /** The model's name a reading {@code model} gives ({@code IND-30}). */
    public static String name(PrimeMover.Family family, int model) {
        return model < 1 ? "" : UnitDesign.primeMoverModel(shape(family, Math.min(model, models(family)), false)).name();
    }
}
