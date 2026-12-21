package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.reactor.CatalystTrial;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

/**
 * The catalyst shop's Test run (batch 2026-12-12-catalyst-item-shop, C1.6), in the form of the simulator's runner: one
 * low-priority daemon thread and one run at a time, a design tested on the three standard feeds one after the other
 * ({@link CatalystTrial}). A client tool outside the engine's schedule: it reads and writes no process state and sends no
 * packet ({@code rules/engine-schedule.md}). The caller takes no part in a run: {@link #run} returns before the test starts,
 * and all it reads back is {@link #results}. A new run, {@link #cancel} or {@link #close} stops the one in hand at its next
 * checkpoint and drops what it had. Minecraft-free.
 */
public final class CatalystTestRunner {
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

    private final Supplier<MaterialCatalog> catalogs;
    private final Engine engine;
    private final AtomicReference<@Nullable Job> job = new AtomicReference<>();
    private volatile @Nullable Results results;
    private volatile boolean closed;

    /** @param catalogs the catalog of the moment, which each run takes at its start and keeps */
    public CatalystTestRunner(Supplier<MaterialCatalog> catalogs) {
        this(catalogs, Engine.REAL);
    }

    CatalystTestRunner(Supplier<MaterialCatalog> catalogs, Engine engine) {
        this.catalogs = catalogs;
        this.engine = engine;
    }

    /** Starts a test of {@code design} on the three feeds, stopping any run in hand. */
    public void run(CatalystDesign design) {
        if (closed) return;
        var next = new Job(design, catalogs.get());
        var held = job.getAndSet(next);
        if (held != null) held.stopped = true;
        results = next.now();
        var thread = new Thread(next, THREAD);
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    /** Stops the run in hand and drops its results: the design it tests was edited. */
    public void cancel() {
        var held = job.getAndSet(null);
        if (held != null) held.stopped = true;
        results = null;
    }

    /** Stops the run in hand and starts no other: the screen is gone. */
    public void close() {
        closed = true;
        cancel();
    }

    /** The last run's results, or null before the first and after a cancel. */
    public @Nullable Results results() {
        return results;
    }

    /** Whether a run is in hand. */
    public boolean running() {
        return job.get() != null;
    }

    private final class Job implements Runnable {
        private final CatalystDesign design;
        private final MaterialCatalog catalog;
        private final CatalystTrial.@Nullable Outcome[] outcomes = new CatalystTrial.Outcome[CatalystTrial.Feed.values().length];
        private volatile boolean stopped;

        Job(CatalystDesign design, MaterialCatalog catalog) {
            this.design = design;
            this.catalog = catalog;
        }

        Results now() {
            return new Results(design, Arrays.asList(outcomes.clone()), !stopped && job.get() == this, "");
        }

        private void checkpoint() {
            if (stopped || closed) throw new CancellationException();
        }

        @Override public void run() {
            String broken = "";
            try {
                String network = FluidMaterialCatalog.networkPackage(catalog);
                MaterialRuntime.with(catalog, network, () -> {
                    var bed = engine.bed(catalog, network);
                    for (var feed : CatalystTrial.Feed.values()) {
                        checkpoint();
                        outcomes[feed.ordinal()] = engine.test(design, feed, bed, this::checkpoint);
                        publish("");
                    }
                    return null;
                });
            } catch (CancellationException stop) {
                return;
            } catch (Throwable failure) {
                // Whatever broke, the run ends and the page says so: a tool's run does not take the game with it.
                broken = String.valueOf(failure);
            }
            if (job.compareAndSet(this, null) && !stopped && !closed) results = new Results(design, Arrays.asList(outcomes.clone()), false, broken);
        }

        private void publish(String broken) {
            if (job.get() == this && !stopped && !closed) results = new Results(design, Arrays.asList(outcomes.clone()), true, broken);
        }
    }
}
