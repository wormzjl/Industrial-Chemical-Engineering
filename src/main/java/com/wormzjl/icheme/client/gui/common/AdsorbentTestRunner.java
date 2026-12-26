package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.science.adsorption.AdsorbentTrial;
import com.wormzjl.icheme.science.adsorption.AdsorptionProcess;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

/**
 * The catalyst shop's Test run of an adsorbent (batch 2026-12-25-pressure-swing-adsorption, C): a process's pilot trial at its
 * three adsorption times, one after the other ({@link AdsorbentTrial#STEP_SCALES}). How it runs is {@link TrialRunner}'s.
 */
public final class AdsorbentTestRunner extends TrialRunner<AdsorptionProcess, AdsorbentTrial.Outcome, AdsorbentTestRunner.Results> {
    /** The run thread's name. */
    public static final String THREAD = "IChemE adsorbent test";

    /** What a run calls: the gas's properties on a catalog, and one trial. A gate stands in for it in the tests. */
    interface Engine {
        Engine REAL = new Engine() {
            @Override public AdsorbentTrial.Properties properties(MaterialCatalog catalog, String packageId, Runnable checkpoint) {
                return AdsorbentTrial.Properties.of(FluidThermodynamics.forNetwork(catalog, packageId), checkpoint);
            }

            @Override public AdsorbentTrial.Outcome test(AdsorptionProcess process, double scale, MaterialCatalog catalog, AdsorbentTrial.Properties properties, Runnable checkpoint) {
                return AdsorbentTrial.run(process, catalog.adsorbents().adsorbents().get(process.adsorbent()), scale, properties, checkpoint);
            }
        };

        AdsorbentTrial.Properties properties(MaterialCatalog catalog, String packageId, Runnable checkpoint);

        AdsorbentTrial.Outcome test(AdsorptionProcess process, double scale, MaterialCatalog catalog, AdsorbentTrial.Properties properties, Runnable checkpoint);
    }

    /**
     * What a run has: the process it tests, each adsorption time's outcome (null while it waits or runs), whether it still
     * runs, and why it broke where it did (empty where it did not).
     */
    public record Results(AdsorptionProcess process, List<AdsorbentTrial.@Nullable Outcome> outcomes, boolean running, String broken) {
    }

    private record Prepared(MaterialCatalog catalog, AdsorbentTrial.Properties properties) {
    }

    private final Engine engine;

    /** @param catalogs the catalog of the moment, which each run takes at its start and keeps */
    public AdsorbentTestRunner(Supplier<MaterialCatalog> catalogs) {
        this(catalogs, Engine.REAL);
    }

    AdsorbentTestRunner(Supplier<MaterialCatalog> catalogs, Engine engine) {
        super(THREAD, AdsorbentTrial.STEP_SCALES.size(), catalogs);
        this.engine = engine;
    }

    @Override Object prepare(MaterialCatalog catalog, String packageId, Runnable checkpoint) {
        return new Prepared(catalog, engine.properties(catalog, packageId, checkpoint));
    }

    @Override AdsorbentTrial.Outcome trial(AdsorptionProcess process, int index, Object prepared, Runnable checkpoint) {
        var on = (Prepared) prepared;
        return engine.test(process, AdsorbentTrial.STEP_SCALES.get(index), on.catalog(), on.properties(), checkpoint);
    }

    @Override Results results(AdsorptionProcess process, List<AdsorbentTrial.@Nullable Outcome> outcomes, boolean running, String broken) {
        return new Results(process, outcomes, running, broken);
    }
}
