package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

/**
 * A Test page's run, in the form of the simulator's runner: one low-priority daemon thread and one run at a time, a subject
 * {@code S} put through a fixed number of trials one after the other, each with an outcome {@code O}. A client tool outside the
 * engine's schedule: it reads and writes no process state and sends no packet ({@code rules/engine-schedule.md}). The caller
 * takes no part in a run: {@link #run} returns before the test starts, and all it reads back is {@link #results}. A new run,
 * {@link #cancel} or {@link #close} stops the one in hand at its next checkpoint and drops what it had. Minecraft-free. The
 * catalyst shop's two runners are {@link CatalystTestRunner} and {@link AdsorbentTestRunner}.
 *
 * @param <R> the results as the page reads them
 */
abstract class TrialRunner<S, O, R> {
    private final String thread;
    private final int trials;
    private final Supplier<MaterialCatalog> catalogs;
    private final AtomicReference<@Nullable Job> job = new AtomicReference<>();
    private volatile @Nullable R results;
    private volatile boolean closed;

    /** @param catalogs the catalog of the moment, which each run takes at its start and keeps */
    TrialRunner(String thread, int trials, Supplier<MaterialCatalog> catalogs) {
        this.thread = thread;
        this.trials = trials;
        this.catalogs = catalogs;
    }

    /** What every trial of a run shares, made once inside the catalog. */
    abstract Object prepare(MaterialCatalog catalog, String packageId, Runnable checkpoint);

    /** Trial {@code index} of {@code subject}. */
    abstract O trial(S subject, int index, Object prepared, Runnable checkpoint);

    /** The results as the page reads them: an outcome a trial, null while it waits or runs; whether the run goes on; why it broke (empty where it did not). */
    abstract R results(S subject, List<@Nullable O> outcomes, boolean running, String broken);

    /** Starts the trials of {@code subject}, stopping any run in hand. */
    public final void run(S subject) {
        if (closed) return;
        var next = new Job(subject, catalogs.get());
        var held = job.getAndSet(next);
        if (held != null) held.stopped = true;
        results = next.now(true, "");
        var runs = new Thread(next, thread);
        runs.setDaemon(true);
        runs.setPriority(Thread.MIN_PRIORITY);
        runs.start();
    }

    /** Stops the run in hand and drops its results: its subject changed. */
    public final void cancel() {
        var held = job.getAndSet(null);
        if (held != null) held.stopped = true;
        results = null;
    }

    /** Stops the run in hand and starts no other: the screen is gone. */
    public final void close() {
        closed = true;
        cancel();
    }

    /** The last run's results, or null before the first and after a cancel. */
    public final @Nullable R results() {
        return results;
    }

    /** Whether a run is in hand. */
    public final boolean running() {
        return job.get() != null;
    }

    private final class Job implements Runnable {
        private final S subject;
        private final MaterialCatalog catalog;
        private final List<@Nullable O> outcomes = new ArrayList<>(Collections.nCopies(trials, null));
        private volatile boolean stopped;

        Job(S subject, MaterialCatalog catalog) {
            this.subject = subject;
            this.catalog = catalog;
        }

        R now(boolean running, String broken) {
            return results(subject, Collections.unmodifiableList(new ArrayList<>(outcomes)), running, broken);
        }

        private void checkpoint() {
            if (stopped || closed) throw new CancellationException();
        }

        @Override public void run() {
            String broken = "";
            try {
                String network = FluidMaterialCatalog.networkPackage(catalog);
                MaterialRuntime.with(catalog, network, () -> {
                    var prepared = prepare(catalog, network, this::checkpoint);
                    for (int i = 0; i < trials; i++) {
                        checkpoint();
                        outcomes.set(i, trial(subject, i, prepared, this::checkpoint));
                        if (job.get() == this && !stopped && !closed) results = now(true, "");
                    }
                    return null;
                });
            } catch (CancellationException stop) {
                return;
            } catch (Throwable failure) {
                // Whatever broke, the run ends and the page says so: a tool's run does not take the game with it.
                broken = String.valueOf(failure);
            }
            if (job.compareAndSet(this, null) && !stopped && !closed) results = now(false, broken);
        }
    }
}
