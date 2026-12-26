package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.science.adsorption.AdsorbentTrial;
import com.wormzjl.icheme.science.adsorption.AdsorptionProcess;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The shop's adsorbent test runner (batch 2026-12-25-pressure-swing-adsorption, C) on a gated engine: a run tests the three
 * adsorption times in turn off the caller's thread and publishes each outcome as it comes; a cancel (another process) stops the
 * run at its next checkpoint and drops its results; a new run stops the one in hand; a closed runner starts nothing.
 */
class AdsorbentTestRunnerTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final AdsorptionProcess PROCESS = CATALOG.adsorbents().processes().get("oxygen_from_air");

    /** An engine whose every test waits for a permit, then checks its checkpoint and gives a fixed outcome. */
    private static final class Gate implements AdsorbentTestRunner.Engine {
        final Semaphore permits = new Semaphore(0);
        final AtomicInteger tests = new AtomicInteger();
        final CountDownLatch entered = new CountDownLatch(1);

        final List<Double> scales = new CopyOnWriteArrayList<>();

        @Override public AdsorbentTrial.Properties properties(MaterialCatalog catalog, String packageId, Runnable checkpoint) {
            return (compounds, shares, kelvin, pascal) -> null;
        }

        @Override public AdsorbentTrial.Outcome test(AdsorptionProcess process, double scale, MaterialCatalog catalog, AdsorbentTrial.Properties properties, Runnable checkpoint) {
            entered.countDown();
            try {
                while (!permits.tryAcquire(5, TimeUnit.MILLISECONDS)) checkpoint.run();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            checkpoint.run();
            tests.incrementAndGet();
            scales.add(scale);
            return new AdsorbentTrial.Outcome(30 * scale, .95, .5, .1, new double[]{1}, .05, .2, 300, 90, true);
        }
    }

    private static void await(java.util.function.BooleanSupplier done) throws InterruptedException {
        long end = System.nanoTime() + 10_000_000_000L;
        while (!done.getAsBoolean()) {
            assertTrue(System.nanoTime() < end, "timed out");
            Thread.sleep(2);
        }
    }

    @Test
    void aRunTestsTheThreeTimesInTurnOffTheCallersThread() throws InterruptedException {
        var gate = new Gate();
        var runner = new AdsorbentTestRunner(() -> CATALOG, gate);
        runner.run(PROCESS);
        assertTrue(runner.results().running() && runner.results().outcomes().stream().allMatch(o -> o == null), "waiting rows at once");
        gate.permits.release();
        await(() -> runner.results().outcomes().get(0) != null);
        assertTrue(runner.results().running(), "two times to go");
        assertNull(runner.results().outcomes().get(1));
        gate.permits.release(2);
        await(() -> !runner.results().running());
        assertTrue(runner.results().outcomes().stream().allMatch(o -> o != null));
        assertEquals(AdsorbentTrial.STEP_SCALES, gate.scales);
        assertEquals("", runner.results().broken());
        assertEquals(PROCESS, runner.results().process());
        assertFalse(runner.running());
        runner.close();
    }

    @Test
    void anotherProcessStopsTheRunAndDropsItsResults() throws InterruptedException {
        var gate = new Gate();
        var runner = new AdsorbentTestRunner(() -> CATALOG, gate);
        runner.run(PROCESS);
        assertTrue(gate.entered.await(10, TimeUnit.SECONDS));
        runner.cancel();
        assertNull(runner.results());
        assertFalse(runner.running());
        gate.permits.release(3);
        Thread.sleep(50);
        assertNull(runner.results(), "a stopped run publishes nothing");
        assertEquals(0, gate.tests.get(), "the run stopped at its checkpoint");
        gate.permits.release(3);
        runner.run(PROCESS);
        await(() -> !runner.results().running());
        runner.close();
        runner.run(PROCESS);
        assertNull(runner.results(), "a closed runner starts nothing");
    }
}
