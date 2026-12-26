package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.masstransfer.FoamingLaw;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * What foams the solvent of a column with chemistry (plan D10 of batch 2026-12-25-amine-absorption), read by
 * {@link FoamingLaw}. The caller states the solvent: its weighted liquid oil and its solids in mg/kg, its salt anions and its
 * degraded amine in percent by mass, the system factor of the column when it is clean, and whether a mist pad stands over the
 * top tray. A sour water stripper's factor is {@code cleanFactor} whatever its liquid holds.
 *
 * <p>The last two are the solve's own, as tray efficiencies are, taken from a state worked out before
 * ({@link V3FoamingProfile}): {@code condensingOil}, the weighted oil in mg/kg that each tray's gas would drop, one value a tray
 * from the top, none where it is empty; and {@code carriedOverMolPerSecond}, the solvent the top tray's gas takes along, a draw
 * of the top tray's liquid that leaves with the treated gas of an absorber. A column with a condenser returns it as reflux.</p>
 *
 * <p>It acts through the trays' hydraulics, so a column without a diameter does not foam.</p>
 */
public record V3Foaming(double oil, double salts, double degradedAmine, double solids, double cleanFactor, boolean mistPad,
        List<Double> condensingOil, double carriedOverMolPerSecond) {
    public V3Foaming {
        for (double amount : new double[] {oil, salts, degradedAmine, solids, carriedOverMolPerSecond}) {
            if (!Double.isFinite(amount) || amount < 0.0) throw new IllegalArgumentException("V3 foaming amounts must be finite and nonnegative");
        }
        if (!(cleanFactor >= FoamingLaw.LEAST && cleanFactor <= 1.0)) {
            throw new IllegalArgumentException("V3 clean system factor must be within " + FoamingLaw.LEAST + " and 1");
        }
        condensingOil = List.copyOf(Objects.requireNonNull(condensingOil, "condensingOil"));
        for (double load : condensingOil) {
            if (!Double.isFinite(load) || load < 0.0) throw new IllegalArgumentException("V3 foaming amounts must be finite and nonnegative");
        }
    }

    /** A solvent of this make, before any state of its column is known. */
    public V3Foaming(double oil, double salts, double degradedAmine, double solids, double cleanFactor, boolean mistPad) {
        this(oil, salts, degradedAmine, solids, cleanFactor, mistPad, List.of(), 0.0);
    }

    /** How much each of {@code components} foams a solvent as liquid oil, per kg ({@link FoamingLaw#oilWeight}); 0 for what is no hydrocarbon. */
    public static double[] oilWeights(com.wormzjl.icheme.science.material.MaterialCatalog catalog, String packageId, List<String> components) {
        return V3FoamingProfile.weights(catalog, packageId, components);
    }

    V3Foaming with(List<Double> condensingOil, double carriedOverMolPerSecond) {
        return new V3Foaming(oil, salts, degradedAmine, solids, cleanFactor, mistPad, condensingOil, carriedOverMolPerSecond);
    }

    /** The weighted oil on a tray, 1 the top one, mg per kg of its liquid. */
    double oilOn(int tray) {
        return condensingOil.isEmpty() ? oil : oil + condensingOil.get(tray - 1);
    }

    /** The system factor of a tray, 1 the top one, in a column of this chemistry. */
    double systemFactor(V3Chemistry chemistry, int tray) {
        return chemistry.kind() == V3Chemistry.Kind.SOUR_WATER ? cleanFactor
                : FoamingLaw.systemFactor(cleanFactor, FoamingLaw.foam(oilOn(tray), salts, degradedAmine, solids));
    }

    /** This on a column of {@code count} trays: each takes the oil of the tray at its own height. */
    V3Foaming onTrays(int count) {
        int held = condensingOil.size();
        if (held == 0 || held == count) return this;
        List<Double> scaled = new ArrayList<>(count);
        for (int tray = 1; tray <= count; tray++) {
            scaled.add(condensingOil.get(Math.clamp((int) Math.round(held * tray / (double) count), 1, held) - 1));
        }
        return with(scaled, carriedOverMolPerSecond);
    }
}
