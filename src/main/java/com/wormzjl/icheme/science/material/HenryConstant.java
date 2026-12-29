package com.wormzjl.icheme.science.material;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.thermo.water.WagnerPruss;

import java.util.List;
import java.util.Objects;

/**
 * A gas's Henry constant in water, a dataset's optional {@code henry_in_water} sub-record (batch
 * 2026-11-11-aqueous-solvents, plan M3/M4, W2a): the IAPWS G7-04 form (Fernandez-Prini, Alvarez and Harvey 2003)
 * <pre>
 *   ln(k_H / p*) = A / T_r + B tau^0.355 / T_r + C T_r^-0.41 exp(tau),   T_r = T / 647.096 K,   tau = 1 - T_r
 * </pre>
 * <p>with p* the saturation pressure of water, here the water model's Wagner-Pruss line ({@link WagnerPruss#pressure});
 * k_H is on the mole-fraction basis (x_gas = f_gas / k_H at infinite dilution). Record:
 * {@code {"type": "iapws_g7_04", "coefficients": [A, B, C], "source", "revision"}}. The derivation of a gas-water pair
 * reads it ({@code DerivedPairs}), and its revision is in the derivation's identity.</p>
 *
 * <p>Or the form of Edwards et al. (1978), on the molality (batch 2026-12-25-amine-absorption, S38), as the aqueous law's
 * constants have it, with the {@code scale} that takes the printed unit to Pa kg/mol:
 * <pre>
 *   ln(H / scale) = A / T + B ln T + C + D T,   k_H = H / M_w
 * </pre>
 * {@code {"type": "molal_series", "coefficients": [A, B, C, D], "scale", "source", "revision"}}; at infinite dilution a
 * molality m is the mole fraction {@code m M_w}.</p>
 */
public record HenryConstant(Form form, List<Double> coefficients, double scale, String source, String revision) {
    /** The record's {@code type} and its count of coefficients. */
    public enum Form {
        IAPWS_G7_04("iapws_g7_04", 3), MOLAL_SERIES("molal_series", 4);

        final String type;
        final int count;

        Form(String type, int count) { this.type = type; this.count = count; }
    }
    /** The critical temperature of water that IAPWS G7-04 reduces with, K. */
    public static final double CRITICAL_TEMPERATURE = 647.096;

    public HenryConstant {
        Objects.requireNonNull(form); Objects.requireNonNull(source); Objects.requireNonNull(revision);
        coefficients = List.copyOf(coefficients);
        if (coefficients.size() != form.count) throw new IllegalArgumentException("coefficients: expected " + form.count + " numbers, got " + coefficients.size());
        for (double k : coefficients) if (!Double.isFinite(k)) throw new IllegalArgumentException("coefficients: nonfinite");
        if (!(scale > 0) || Double.isInfinite(scale)) throw new IllegalArgumentException("scale: must be finite and above 0");
    }

    /** ln(k_H / p*) of the IAPWS form at {@code temperature} K. */
    private double lnRatio(double temperature) {
        double a = coefficients.get(0), b = coefficients.get(1), c = coefficients.get(2);
        double tr = temperature / CRITICAL_TEMPERATURE, tau = 1.0 - tr;
        return a / tr + b * DeterministicMath.pow(tau, 0.355) / tr + c * DeterministicMath.pow(tr, -0.41) * DeterministicMath.exp(tau);
    }

    /** k_H in Pa (mole-fraction basis) at {@code temperature} K, from 0 K exclusive to the critical temperature, with {@code water}'s saturation pressure. */
    public double pascal(MaterialCatalog.Water water, double temperature) {
        if (!(temperature > 0) || !(temperature <= CRITICAL_TEMPERATURE))
            throw new IllegalArgumentException("Henry constant: temperature must lie in (0, " + CRITICAL_TEMPERATURE + "] K, got " + temperature);
        if (form == Form.MOLAL_SERIES) return molal(temperature) / water.molarMass();
        return WagnerPruss.pressure(WaterRecords.constants(water), temperature) * DeterministicMath.exp(lnRatio(temperature));
    }

    /** H of the series in Pa kg/mol (molality basis), as the aqueous law's constant has it. */
    double molal(double temperature) {
        return DeterministicMath.exp(coefficients.get(0) / temperature + coefficients.get(1) * DeterministicMath.log(temperature)
                + (coefficients.get(2) + DeterministicMath.log(scale)) + coefficients.get(3) * temperature);
    }

    /** Reads a {@code henry_in_water} sub-record; a refusal names the field. */
    static HenryConstant read(JsonObject o) {
        try {
            String type = JsonFields.text(o, "type");
            Form form = null;
            for (Form f : Form.values()) if (f.type.equals(type)) form = f;
            if (form == null) throw new IllegalArgumentException("type: expected iapws_g7_04 or molal_series, got " + type);
            double scale = form == Form.MOLAL_SERIES ? JsonFields.positive(o, "scale") : 1;
            return new HenryConstant(form, JsonFields.numbers(o, "coefficients"), scale, JsonFields.text(o, "source"), JsonFields.revision(o, "revision"));
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("henry_in_water." + invalid.getMessage(), invalid); }
    }
}
