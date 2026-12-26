package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reactor.CatalystTrial;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

/**
 * The catalyst shop's Test run (batch 2026-12-12-catalyst-item-shop, C1.6): a design tested on the three standard feeds one
 * after the other ({@link CatalystTrial}). How it runs is {@link TrialRunner}'s.
 */
public final class CatalystTestRunner extends TrialRunner<CatalystDesign, CatalystTrial.Outcome, CatalystTestRunner.Results> {
    /** The run thread's name. */
    public static final String THREAD = "IChemE catalyst test";

    /** What a run calls: the bed on a catalog, and one feed's test. A gate stands in for it in the tests. */
    interface Engine {
        Engine REAL = new Engine() {
            @Override public Object bed(MaterialCatalog catalog, String packageId) {
                return CatalystTrial.bed(catalog, packageId);
            }

            @Override public CatalystTrial.Outcome test(CatalystDesign design, CatalystTrial.Feed feed, Object bed, Runnable checkpoint) {
                return CatalystTrial.test(design, feed, (CatalystTrial.Bed) bed, checkpoint);
            }
        };

        Object bed(MaterialCatalog catalog, String packageId);

        CatalystTrial.Outcome test(CatalystDesign design, CatalystTrial.Feed feed, Object bed, Runnable checkpoint);
    }

    /**
     * What a run has: the design it tests, each feed's outcome in {@link CatalystTrial.Feed} order (null while it waits or
     * runs), whether it still runs, and why it broke where it did (empty where it did not).
     */
    public record Results(CatalystDesign design, List<CatalystTrial.@Nullable Outcome> outcomes, boolean running, String broken) {
        public Results {
            outcomes = java.util.Collections.unmodifiableList(new ArrayList<>(outcomes));
        }
    }

    private final Engine engine;

    /** @param catalogs the catalog of the moment, which each run takes at its start and keeps */
    public CatalystTestRunner(Supplier<MaterialCatalog> catalogs) {
        this(catalogs, Engine.REAL);
    }

    CatalystTestRunner(Supplier<MaterialCatalog> catalogs, Engine engine) {
        super(THREAD, CatalystTrial.Feed.values().length, catalogs);
        this.engine = engine;
    }

    @Override Object prepare(MaterialCatalog catalog, String packageId, Runnable checkpoint) {
        return engine.bed(catalog, packageId);
    }

    @Override CatalystTrial.Outcome trial(CatalystDesign design, int index, Object bed, Runnable checkpoint) {
        return engine.test(design, CatalystTrial.Feed.values()[index], bed, checkpoint);
    }

    @Override Results results(CatalystDesign design, List<CatalystTrial.@Nullable Outcome> outcomes, boolean running, String broken) {
        return new Results(design, outcomes, running, broken);
    }
}
