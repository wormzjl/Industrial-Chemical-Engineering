package com.wormzjl.icheme.science.thermo;

import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.ViscosityCorrelation;
import com.wormzjl.icheme.science.thermo.water.DiluteSteamViscosity;
import java.util.ArrayList;
import java.util.List;

/** A dilute vapour's viscosity on a package's compounds, water last: each compound's correlation, mixed by Wilke's rule. The network and the column read it. */
public final class DiluteVaporViscosity {
    private final List<String> axis;
    private final ViscosityCorrelation[] correlations;
    private final double[][] massQuarter, denominator;

    public DiluteVaporViscosity(MaterialCatalog catalog, String packageId) {
        var properties = catalog.requirePackage(packageId);
        axis = axis(properties);
        int count = axis.size() - 1;
        correlations = new ViscosityCorrelation[count];
        double[] mw = new double[count + 1];
        for (int i = 0; i < count; i++) {
            correlations[i] = catalog.viscosity(packageId, axis.get(i), ViscosityCorrelation.Phase.VAPOR).orElse(null);
            mw[i] = properties.properties().get(properties.components().indexOf(axis.get(i))).molecularWeight();
        }
        mw[count] = properties.water().molarMass();
        massQuarter = new double[count + 1][count + 1];
        denominator = new double[count + 1][count + 1];
        for (int i = 0; i <= count; i++) for (int j = 0; j <= count; j++) {
            massQuarter[i][j] = Math.sqrt(Math.sqrt(mw[j] / mw[i]));
            denominator[i][j] = 1 / Math.sqrt(8 * (1 + mw[i] / mw[j]));
        }
    }

    /** The compounds of {@code properties} in its order, water last. */
    private static List<String> axis(MaterialCatalog.Package properties) {
        var out = new ArrayList<>(properties.components());
        out.remove("Water");
        out.add("Water");
        return List.copyOf(out);
    }

    /** The compounds the amounts are of, water last. */
    public List<String> axis() {
        return axis;
    }

    /** A compound's correlation, or null without one; water's is not among them. */
    public ViscosityCorrelation data(int component) {
        return correlations[component];
    }

    /** The viscosity of the pure compound, Pa s. */
    public double pure(double kelvin, int component) {
        if (component == correlations.length) return DiluteSteamViscosity.viscosity(kelvin);
        var correlation = correlations[component];
        if (correlation == null) throw new IllegalArgumentException("PROPERTY_UNAVAILABLE: vapor viscosity");
        return correlation.dynamicViscosityPascalSeconds(kelvin, ViscosityCorrelation.Phase.VAPOR);
    }

    /** The viscosity of {@code moles}, Pa s. */
    public double of(double kelvin, double[] moles) {
        for (double n : moles) if (!Double.isFinite(n) || n < 0) throw new IllegalArgumentException("Invalid transport amount");
        double[] pure = new double[moles.length], root = new double[moles.length];
        for (int i = 0; i < moles.length; i++) if (moles[i] > 0) root[i] = Math.sqrt(pure[i] = pure(kelvin, i));
        double mixed = mixed(moles, pure, root);
        if (!Double.isFinite(mixed) || mixed <= 0) throw new IllegalArgumentException("Invalid mixture viscosity");
        return mixed;
    }

    /** Wilke's rule over {@code pure}, whose square roots are {@code root}. */
    public double mixed(double[] moles, double[] pure, double[] root) {
        double result = 0;
        for (int i = 0; i < moles.length; i++) {
            if (moles[i] == 0) continue;
            double sum = 0;
            for (int j = 0; j < moles.length; j++) if (moles[j] > 0) {
                double factor = 1 + root[i] / root[j] * massQuarter[i][j];
                sum += moles[j] * factor * factor * denominator[i][j];
            }
            result += moles[i] * pure[i] / sum;
        }
        return result;
    }
}
