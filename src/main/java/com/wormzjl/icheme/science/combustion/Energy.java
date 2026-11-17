package com.wormzjl.icheme.science.combustion;

/** A reactor's energy (CK-1): adiabatic (the temperature from the enthalpy balance) or isothermal at {@code kelvin}. */
public record Energy(boolean isAdiabatic, double kelvin) {
    public Energy {
        if (!isAdiabatic && (!(kelvin > 0) || Double.isInfinite(kelvin))) throw new IllegalArgumentException("temperature: above 0 and finite, got " + kelvin);
    }

    public static Energy adiabatic() { return new Energy(true, Double.NaN); }

    public static Energy isothermal(double kelvin) { return new Energy(false, kelvin); }
}
