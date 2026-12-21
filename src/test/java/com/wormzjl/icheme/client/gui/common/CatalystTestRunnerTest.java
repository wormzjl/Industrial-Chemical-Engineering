package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reactor.CatalystTrial;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The shop's test runner (batch 2026-12-12-catalyst-item-shop, C1.6) on a gated engine: a run tests the three feeds in turn
 * off the caller's thread and publishes each outcome as it comes; a cancel (an edit) stops the run at its next checkpoint and
 * drops its results; a new run stops the one in hand; a closed runner starts nothing.
 */
class CatalystTestRunnerTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final CatalystDesign DESIGN = CATALOG.catalysts().designs().get("nickel_molybdenum_1994").design();

    /** An engine whose every test waits for a permit, then checks its checkpoint and gives a fixed outcome. */
    private static final class Gate implements CatalystTestRunner.Engine {
        final Semaphore permits = new Semaphore(0);
        final AtomicInteger tests = new AtomicInteger();
        final CountDownLatch entered = new CountDownLatch(1);

        @Override public Object bed(MaterialCatalog catalog, String packageId) {
            return "bed";
        }

        @Override public CatalystTrial.Outcome test(CatalystDesign design, CatalystTrial.Feed feed, Object bed, Runnable checkpoint) {
            entered.countDown();
            try {
                while (!permits.tryAcquire(5, TimeUnit.MILLISECONDS)) checkpoint.run();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            checkpoint.run();
            tests.incrementAndGet();
            return new CatalystTrial.Tested(.9, .5, Double.NaN, .6, .8, Double.NaN, Double.NaN, "");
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
    void aRunTestsTheThreeFeedsInTurnOffTheCallersThread() throws InterruptedException {
        var gate = new Gate();
        var runner = new CatalystTestRunner(() -> CATALOG, gate);
        runner.run(DESIGN);
        assertTrue(runner.results().running() && runner.results().outcomes().stream().allMatch(o -> o == null), "waiting rows at once");
        gate.permits.release();
        await(() -> runner.results().outcomes().get(0) != null);
        assertTrue(runner.results().running(), "two feeds to go");
        assertNull(runner.results().outcomes().get(1));
        gate.permits.release(2);
        await(() -> !runner.results().running());
        assertTrue(runner.results().outcomes().stream().allMatch(o -> o instanceof CatalystTrial.Tested));
        assertEquals("", runner.results().broken());
        assertEquals(DESIGN, runner.results().design());
        assertFalse(runner.running());
        runner.close();
    }

    @Test
    void anEditStopsTheRunAndDropsItsResults() throws InterruptedException {
        var gate = new Gate();
        var runner = new CatalystTestRunner(() -> CATALOG, gate);
        runner.run(DESIGN);
        assertTrue(gate.entered.await(10, TimeUnit.SECONDS));
        runner.cancel();
        assertNull(runner.results());
        assertFalse(runner.running());
        gate.permits.release(3);
        Thread.sleep(50);
        assertNull(runner.results(), "a stopped run publishes nothing");
        assertEquals(0, gate.tests.get(), "the run stopped at its checkpoint");
        gate.permits.release(3);
        runner.run(DESIGN);
        await(() -> !runner.results().running());
        runner.close();
        runner.run(DESIGN);
        assertNull(runner.results(), "a closed runner starts nothing");
    }
}
