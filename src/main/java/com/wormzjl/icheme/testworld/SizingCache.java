package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.material.MaterialCatalog;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * The review plant's sizes ({@link CrudeUnitPlant#sized}), and the vacuum unit's on its residue ({@link VacuumUnitPlant#sized}), kept for the game's run, by the material catalog's sources
 * ({@link MaterialCatalog#resources}): equal sources parse to an equal catalog, so the sizes are equal. The client starts them
 * on a background thread once the Create World screen has the column test world type ({@link #prepare}), as the process
 * simulator runs its sheets on its own thread ({@code SimulatorRunner}); the world's build waits for them or makes them
 * ({@link #plant}). State only: nothing is saved, and a game started again sizes again.
 */
public final class SizingCache {
    private SizingCache() {}

    /** The background thread's name. */
    public static final String THREAD = "IChemE column test sizing";

    /** The vacuum unit's sizes stand apart: their fault leaves the crude unit's. */
    private record Entry(Map<String, String> resources, CompletableFuture<CrudeUnitPlant.SizedPlant> plant, CompletableFuture<VacuumUnitPlant.Sized> vacuum) {
        Entry(Map<String, String> resources) {
            this(resources, new CompletableFuture<>(), new CompletableFuture<>());
        }

        boolean holds(MaterialCatalog catalog) {
            return !plant.isCompletedExceptionally() && !plant.isCancelled() && resources.equals(catalog.resources());
        }
    }

    private static Entry entry;

    /**
     * Starts {@code catalog}'s sizes on a background thread, unless they are made, being made, or failed on these sources
     * (the build makes them again, and reports the failure).
     */
    public static void prepare(MaterialCatalog catalog) {
        Entry made;
        synchronized (SizingCache.class) {
            if (entry != null && entry.resources().equals(catalog.resources())) return;
            made = entry = new Entry(catalog.resources());
        }
        var thread = new Thread(() -> make(catalog, made), THREAD);
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
        IChemE.LOGGER.info("column_test_world sizing=started");
    }

    /** {@code catalog}'s sizes: the ones made, the ones being made once they are, or made now on this thread. */
    public static CrudeUnitPlant.SizedPlant plant(MaterialCatalog catalog) {
        return joined(entry(catalog).plant());
    }

    /** {@code catalog}'s vacuum unit's sizes, on the crude unit's residue: as {@link #plant}. */
    public static VacuumUnitPlant.Sized vacuum(MaterialCatalog catalog) {
        return joined(entry(catalog).vacuum());
    }

    /** {@code catalog}'s entry, made now on this thread where there is none. */
    private static Entry entry(MaterialCatalog catalog) {
        Entry kept;
        boolean make = false;
        synchronized (SizingCache.class) {
            if (entry == null || !entry.holds(catalog)) {
                entry = new Entry(catalog.resources());
                make = true;
            }
            kept = entry;
        }
        IChemE.LOGGER.info("column_test_world sizing={}", make ? "made" : kept.vacuum().isDone() ? "kept" : "waited");
        if (make) make(catalog, kept);
        return kept;
    }

    private static <T> T joined(CompletableFuture<T> sizes) {
        try {
            return sizes.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException r) throw r;
            if (e.getCause() instanceof Error r) throw r;
            throw e;
        }
    }

    private static void make(MaterialCatalog catalog, Entry entry) {
        try {
            entry.plant().complete(CrudeUnitPlant.sized(catalog));
            entry.vacuum().complete(VacuumUnitPlant.sized(catalog, entry.plant().join().residue()));
        } catch (RuntimeException | Error e) {
            // The crude unit's fault leaves neither; the vacuum unit's leaves the crude unit's sizes made.
            entry.plant().completeExceptionally(e);
            entry.vacuum().completeExceptionally(e);
        }
    }
}
