package com.wormzjl.icheme.fluid.gametest;

import net.minecraft.gametest.framework.GameTestHelper;

/**
 * The review server's batch filter ({@code ./gradlew runReviewWorldServer -PreviewBatch=<batch>[,<batch>...]}): those batches alone run
 * and its plants alone stand in the world; unset, every review batch runs as before. NeoForge's GameTest server filters by
 * namespace only ({@code neoforge.enabledGameTestNamespaces}), so each review test asks here first.
 */
final class ReviewBatch {
    static final String PROPERTY = "icheme.review.batch";
    /**
     * The review's hold ({@code -PreviewHold=<ticks>}, batch 2026-12-10-test-world-utilities): paced ticks a review plant is
     * held for after its start, reporting all along; 0, unset, keeps each test's own end.
     */
    static final String HOLD = "icheme.review.hold";

    private ReviewBatch() {}

    /**
     * Whether {@code batch} is filtered out of this run; its test then succeeds at once and places nothing. Either way the
     * test's start controls leave the world ({@link AssemblyGameTests#clearStartControls}): a review world is opened by hand.
     */
    static boolean skipped(GameTestHelper helper, String batch) {
        AssemblyGameTests.clearStartControls(helper);
        if (System.getProperty(PROPERTY, "").isBlank() || named(batch)) return false;
        helper.succeed();
        return true;
    }

    /** This run's hold, paced ticks ({@link #HOLD}); 0 where none is set. */
    static int hold() {
        return Math.max(0, Integer.getInteger(HOLD, 0));
    }

    /** Whether {@code batch} is named in this run's filter: the property, or one of its comma-separated batches. */
    static boolean named(String batch) {
        for (var b : System.getProperty(PROPERTY, "").split(",")) if (b.strip().equals(batch)) return true;
        return false;
    }
}
