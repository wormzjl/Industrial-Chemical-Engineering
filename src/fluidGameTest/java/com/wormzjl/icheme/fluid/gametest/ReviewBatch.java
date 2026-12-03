package com.wormzjl.icheme.fluid.gametest;

import net.minecraft.gametest.framework.GameTestHelper;

/**
 * The review server's batch filter ({@code ./gradlew runReviewWorldServer -PreviewBatch=<batch>[,<batch>...]}): those batches alone run
 * and its plants alone stand in the world; unset, every review batch runs as before. NeoForge's GameTest server filters by
 * namespace only ({@code neoforge.enabledGameTestNamespaces}), so each review test asks here first.
 */
final class ReviewBatch {
    static final String PROPERTY = "icheme.review.batch";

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

    /** Whether {@code batch} is named in this run's filter: the property, or one of its comma-separated batches. */
    static boolean named(String batch) {
        for (var b : System.getProperty(PROPERTY, "").split(",")) if (b.strip().equals(batch)) return true;
        return false;
    }
}
