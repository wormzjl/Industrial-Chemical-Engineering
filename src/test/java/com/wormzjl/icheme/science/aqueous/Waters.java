package com.wormzjl.icheme.science.aqueous;

import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The bundled records' reader of a water on a hand-made list, and its ions by name. */
public final class Waters {
    private static final AqueousRecords RECORDS = MaterialCatalog.bundled().aqueous();

    private Waters() {}

    public static WaterReader reader(String... compounds) { return WaterReader.of(RECORDS, List.of(compounds)); }

    /** {@code acid} mol of chloride, {@code base} of ammonium, {@code caustic} of sodium and {@code hardness} of calcium carbonate. */
    public static WaterReader.Ions ions(double acid, double base, double caustic, double hardness) {
        return ions(Map.of("hydrogen_chloride", acid, "ammonia", base), caustic, hardness);
    }

    /** Mol of each master's ions, by its id. */
    public static WaterReader.Ions ions(Map<String, Double> held, double caustic, double hardness) {
        var masters = new ArrayList<>(RECORDS.masters().keySet());
        var out = new double[masters.size()];
        held.forEach((id, mol) -> out[masters.indexOf(id)] = mol);
        return new WaterReader.Ions(out, 0, caustic, hardness);
    }
}
