package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;

import java.util.Locale;

/**
 * A control signal's value in the client's units (batch 2026-12-01-control-system, brief 5; panel rule 7): a block's entries
 * are typed in them and cross the wire in SI, the wires' values are shown in them. Pressure in the client's pressure unit
 * (absolute), temperature in its temperature unit, a flow per its time basis, a power in kW; the rest as SI. No Minecraft class.
 */
public record ProgramUnits(TemperatureUnit temperature, PressureUnit pressure, FlowRateUnit time) {
    /** The SI units: what the tests and a default view use. */
    public static final ProgramUnits SI = new ProgramUnits(TemperatureUnit.KELVIN, PressureUnit.PASCAL, FlowRateUnit.PER_SECOND);

    /** The unit's symbol for {@code d}; empty for a fraction, a state and a plain number. */
    public String symbol(Dimension d) {
        return switch (d) {
            case PRESSURE -> pressure.symbol();
            case TEMPERATURE -> temperature.symbol();
            case MASS_FLOW -> time.unit("kg");
            case VOLUME_FLOW -> time.unit("m³");
            case LEVEL -> "m";
            case LEVEL_SHARE -> "%";
            case SPEED -> "rpm";
            case POWER -> "kW";
            case FRACTION, STATE, NUMBER -> "";
        };
    }

    /** {@code si} in the unit of {@code d}. */
    public double display(double si, Dimension d) {
        return switch (d) {
            case PRESSURE -> pressure.display(si);
            case TEMPERATURE -> temperature.display(si);
            case MASS_FLOW, VOLUME_FLOW -> time.display(si);
            case POWER -> si / 1000;
            default -> si;
        };
    }

    /** {@code shown}, typed in the unit of {@code d}, in SI. */
    public double si(double shown, Dimension d) {
        return switch (d) {
            case PRESSURE -> pressure.si(shown);
            case TEMPERATURE -> temperature.si(shown);
            case MASS_FLOW, VOLUME_FLOW -> time.si(shown);
            case POWER -> shown * 1000;
            default -> shown;
        };
    }

    /**
     * A number as an entry and a wire show it: three or four significant figures from 1 up (all of a whole number from 1000),
     * four below 1 ({@code 0.001230}, {@code 1.230e-05}); infinite limits as {@code ∞}. An entry shown so and not edited keeps its
     * block's own value ({@link ProgramPanel#entered}).
     */
    public static String number(double v) {
        if (Double.isNaN(v)) return "—";
        if (Double.isInfinite(v)) return v > 0 ? "∞" : "-∞";
        if (v == 0) return "0";
        double a = Math.abs(v);
        String s = a >= 1000 ? String.format(Locale.ROOT, "%.0f", v)
                : a >= 100 ? String.format(Locale.ROOT, "%.1f", v)
                : a >= 1 ? String.format(Locale.ROOT, "%.2f", v)
                : a >= .1 ? String.format(Locale.ROOT, "%.4f", v)
                : a >= .01 ? String.format(Locale.ROOT, "%.5f", v)
                : a >= .001 ? String.format(Locale.ROOT, "%.6f", v)
                : String.format(Locale.ROOT, "%.3e", v);
        return s;
    }

    /** {@code si} of {@code d} as text in the client's units, its unit after it ({@code 64.6 °C}); a state as on or off. */
    public String format(double si, Dimension d, String on, String off) {
        if (d == Dimension.STATE) return si != 0 ? on : off;
        var unit = symbol(d);
        var value = number(display(si, d));
        return unit.isEmpty() ? value : value + " " + unit;
    }

    /** A typed entry of {@code d} in SI, or NaN where it is no number. {@code ∞} and {@code inf} are infinite. */
    public double parse(String typed, Dimension d) {
        var t = typed.strip().replace(",", "");
        if (t.isEmpty()) return Double.NaN;
        if (t.equals("∞") || t.equalsIgnoreCase("inf")) return Double.POSITIVE_INFINITY;
        if (t.equals("-∞") || t.equalsIgnoreCase("-inf")) return Double.NEGATIVE_INFINITY;
        try {
            return si(Double.parseDouble(t), d);
        } catch (NumberFormatException no) {
            return Double.NaN;
        }
    }
}
