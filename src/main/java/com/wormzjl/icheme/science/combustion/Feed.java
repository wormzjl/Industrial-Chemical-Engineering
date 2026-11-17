package com.wormzjl.icheme.science.combustion;

import com.wormzjl.icheme.science.material.IdealGasThermo;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A reactor's feed (CK-1): the mechanism species' amounts in its order, mol/s; the inert gases, each with its
 * thermochemistry and mol/s; a constant heat capacity flow for whatever else passes, W/K; and the inlet temperature, K.
 */
public record Feed(double[] amounts, List<Inert> inerts, double heatCapacityFlow, double kelvin) {
    /** An inert gas and its flow, mol/s. */
    public record Inert(IdealGasThermo thermo, double moles) {
        public Inert {
            Objects.requireNonNull(thermo);
            if (!(moles >= 0) || Double.isInfinite(moles)) throw new IllegalArgumentException("inert: moles at or above 0 and finite, got " + moles);
        }
    }

    public Feed {
        amounts = amounts.clone(); inerts = List.copyOf(inerts);
        for (double n : amounts) if (!(n >= 0) || Double.isInfinite(n)) throw new IllegalArgumentException("amounts: at or above 0 and finite, got " + n);
        if (!(heatCapacityFlow >= 0) || Double.isInfinite(heatCapacityFlow)) throw new IllegalArgumentException("heat capacity flow: at or above 0 and finite, got " + heatCapacityFlow);
        if (!(kelvin > 0) || Double.isInfinite(kelvin)) throw new IllegalArgumentException("temperature: above 0 and finite, got " + kelvin);
    }

    /** A feed of {@code mechanism}'s species by component id ({@code amounts}, mol/s; a species left out is 0); an id that is no species is refused. */
    public static Feed of(Mechanism mechanism, Map<String, Double> amounts, List<Inert> inerts, double heatCapacityFlow, double kelvin) {
        var n = new double[mechanism.species().size()];
        for (var e : amounts.entrySet()) {
            int i = mechanism.index(e.getKey());
            if (i < 0) throw new IllegalArgumentException(e.getKey() + " is no species of the mechanism; an inert is passed as an inert");
            n[i] = e.getValue();
        }
        return new Feed(n, inerts, heatCapacityFlow, kelvin);
    }

    @Override public double[] amounts() { return amounts.clone(); }

    /** The inert gases' moles. */
    public double inertMoles() { double s = 0; for (var inert : inerts) s += inert.moles(); return s; }

    /** The total moles, the species' and the inerts'. */
    public double totalMoles() { double s = inertMoles(); for (double n : amounts) s += n; return s; }
}
