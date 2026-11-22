package com.wormzjl.icheme.science.flowsheet.sizing;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.fluid.network.DesalterField;
import com.wormzjl.icheme.science.fluid.network.Separation;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * An electric desalter (batch 2026-11-16-solute-reaction-system, WP6 P5a; the WP6 survey's rows): its diameter and tangent
 * length on the constructor's grid. At design flow the oil layer's settling number, on the world's law
 * ({@link DesalterField#numbers}) with the field's drops, is at least {@link Limit#DESALTER_SETTLE}'s 15 (94 % of the water
 * settled); the vessel stands at 110 to 150 °C and its feed carries 3 to 8 % wash water; the field's power at the vessel's
 * temperature is read against the transformer's rating. Auto takes the least plan area that meets every limit.
 */
public final class DesalterSizing {
    private DesalterSizing() {
    }

    /** @param diameter m; {@code length} the tangent length, m */
    public record Size(double diameter, int length) implements UnitSize {
        public Size {
            if (!(diameter > 0) || !Double.isFinite(diameter) || length <= 0) throw new IllegalArgumentException("Invalid desalter size");
        }

        public double area() {
            return diameter * length;
        }

        @Override public EquipmentShape shape() {
            return UnitSize.unit(EquipmentShape.Kind.DESALTER, diameter, length, ProcessUnit.Bank.ONE);
        }
    }

    /**
     * A desalter at design flow.
     *
     * @param held      what the vessel holds, at its temperature and pressure; null with no flow
     * @param oil       its oil layer's outflow at design flow, m³/s
     * @param water     its water layer's outflow at design flow, m³/s
     * @param field     whether its field is on and holds (no gas)
     * @param wash      the free water over the oil, by mass, %
     * @param particles the held stream's particles, for its layers' viscosity
     */
    public record Load(@Nullable FluidThermodynamics model, FluidThermodynamics.@Nullable State held, double oil, double water, boolean field, double wash, double[] particles) {
        public static final Load NONE = new Load(null, null, 0, 0, false, 0, new double[0]);

        /** The desalter whose run held {@code held} and gave {@code oil} and {@code brine}, its door's field {@code on}. */
        public static Load of(FlowStream held, FlowStream oil, FlowStream brine, boolean on, double wash, DesignBasis basis, FlowThermo thermo) {
            if (held.empty() || held.state() == null || oil.empty() && brine.empty()) return NONE;
            double flow = basis.designFlow();
            return new Load(thermo.model(), held.state(), oil.empty() ? 0 : oil.state().volume() * flow, brine.empty() ? 0 : brine.state().volume() * flow,
                    on && DesalterField.holds(held.state()), wash, thermo.model().particles(held.tags(), held.amountsView()));
        }

        boolean flows() {
            return held != null && oil + water > 0;
        }
    }

    /** Every limit of {@code load} read at {@code size}. */
    public static Rating rate(Load load, Size size) {
        if (!load.flows()) return Rating.NONE;
        var shape = UnitSize.built(size);
        var readings = UnitSize.readings(shape);
        if (shape != null) {
            double[] numbers = DesalterField.numbers(load.model(), load.held(), shape.fluidGeometry(), load.field() ? Separation.FIELD : Separation.NO_FIELD, load.oil(), load.water(), load.particles());
            if (Double.isFinite(numbers[0])) readings.add(Limit.DESALTER_SETTLE.read(numbers[0]));
        }
        double celsius = load.held().temperature() - 273.15;
        readings.add(Limit.DESALTER_COLD.read(celsius));
        readings.add(Limit.DESALTER_HOT.read(celsius));
        readings.add(Limit.DESALTER_WASH_LOW.read(load.wash()));
        readings.add(Limit.DESALTER_WASH_HIGH.read(load.wash()));
        double power = load.field() ? DesalterField.power(size.area(), load.held().temperature()) : 0;
        readings.add(Limit.DESALTER_POWER.against(power / 1e3, DesalterField.rated(size.area()) / 1e3));
        return new Rating(readings);
    }

    /** Every size the constructor offers, least plan area first. */
    static List<Size> sizes() {
        var design = UnitDesign.of(EquipmentShape.Kind.DESALTER);
        var out = new ArrayList<Size>();
        for (double d : UnitSize.grid(EquipmentShape.Kind.DESALTER))
            for (int l = design.minLength(d); l <= design.maxLength(d); l++) out.add(new Size(d, l));
        out.sort(Comparator.comparingDouble(Size::area).thenComparingDouble(Size::diameter));
        return out;
    }

    /** The least desalter that meets every limit. No load, no size. */
    public static Selection.Choice<Size> auto(Load load) {
        if (!load.flows()) return Selection.Choice.none();
        return Selection.smallest(sizes(), size -> rate(load, size));
    }
}
