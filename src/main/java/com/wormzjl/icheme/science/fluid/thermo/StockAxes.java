package com.wormzjl.icheme.science.fluid.thermo;

import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.StockContents;
import java.util.List;

/**
 * The network package's columns a stock's readings stand on, in a model's conserved order, by component name (moved from
 * {@code FluidWorldAuthority} by batch 2026-11-16-solute-reaction-system, WP8e, so the process simulator's pages read a
 * stream's contents as a vessel's page does; the code is as it was). Minecraft-free.
 */
public final class StockAxes {
    private StockAxes() {
    }

    /** The network package's formulas (atoms of C, H, N, O, S) in {@code model}'s conserved order, by component name. */
    public static double[][] formulas(MaterialCatalog catalog, FluidThermodynamics model) {
        String id = FluidMaterialCatalog.networkPackage(catalog);
        var values = catalog.formulas(id);
        var names = catalog.conservedComponents(id);
        var out = new double[model.componentCount()][];
        var components = model.components();
        for (int c = 0; c < out.length; c++) {
            int i = names.indexOf(components.get(c));
            out[c] = i < 0 ? new double[MaterialCatalog.FORMULA_ELEMENTS.size()] : values[i];
        }
        return out;
    }

    /**
     * Package {@code packageId}'s standard liquid densities, kg/m³, in its conserved order: each property record's
     * {@code standard_liquid_density_kg_per_m3} (at its standard temperature, 60 °F for the cuts), NaN for the water.
     */
    public static double[] standardLiquidDensities(MaterialCatalog catalog, String packageId) {
        var p = catalog.requirePackage(packageId);
        var names = catalog.conservedComponents(packageId);
        var out = new double[names.size()];
        for (int k = 0; k < names.size() - 1; k++) out[k] = p.properties().get(p.components().indexOf(names.get(k))).density();
        out[out.length - 1] = Double.NaN;
        return out;
    }

    /**
     * The stock readings' axis of {@code model} (WP9 P1): its tag model, the package's formulas and standard liquid densities
     * in its conserved order, by component name. Throws where the catalog cannot give them.
     */
    public static StockContents.Axis contents(MaterialCatalog catalog, FluidThermodynamics model) {
        String id = FluidMaterialCatalog.networkPackage(catalog);
        var names = catalog.conservedComponents(id);
        var components = model.components();
        var densities = onModel(standardLiquidDensities(catalog, id), names, components, Double.NaN);
        return StockContents.Axis.of(model.tagModel(), formulas(catalog, model), densities);
    }

    private static double[] onModel(double[] values, List<String> names, List<String> components, double missing) {
        var out = new double[components.size()];
        for (int c = 0; c < out.length; c++) {
            int i = names.indexOf(components.get(c));
            out[c] = i < 0 ? missing : values[i];
        }
        return out;
    }
}
