package com.wormzjl.icheme.science.fluid.thermo;

import com.wormzjl.icheme.science.aqueous.WaterReader;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.StockContents;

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
     * The stock readings' axis of {@code model} (WP9 P1): its tag model and the package's formulas in its conserved order, by
     * component name. Throws where the catalog cannot give them.
     */
    public static StockContents.Axis contents(MaterialCatalog catalog, FluidThermodynamics model) {
        return StockContents.Axis.of(model.tagModel(), formulas(catalog, model), WaterReader.of(catalog.aqueous(), model.components()));
    }
}
