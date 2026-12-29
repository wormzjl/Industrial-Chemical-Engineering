package com.wormzjl.icheme.science.column.v3;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The drum is never a reason to refuse a column (owner, 2026-12-29). A calculation, with all the requests its caller falls back
 * on, runs first with the drum's phase checked and a liquid in the drum. Only where all of that is refused does it run once
 * more, and each request is then answered by what stood in its way:
 * <ul>
 * <li>its condenser condenses nothing: the column without reflux ({@link V3IdleCondenser});</li>
 * <li>a pass converged and only the check of the drum's phase failed, and the other branch does not solve either: that pass as it
 * was solved, the failed check as a notice ({@link V3AttemptLoop#asSolved}). The column without reflux stands in its place where
 * its condenser would condense a little and its drum is the nearer to its flash.</li>
 * </ul>
 * So a column that is accepted without it keeps its answer. The outermost scope of a thread decides ({@link #within}): the
 * calculator opens one for each request, and a caller with a ladder of requests opens it round the ladder.
 */
public final class V3DrumAsSolved {
    private static final ThreadLocal<V3DrumAsSolved> OPEN = new ThreadLocal<>();

    /** Whether a pass may stand on its drum, and whether this is the second run. */
    private boolean stands, second;
    /** Whether a column without reflux stands though its condenser would condense some of its overhead. */
    private boolean uncondensed;
    /** Whether a converged pass was refused for its drum's phase alone. */
    private boolean refused;
    /** The first run's failure of each request. */
    private final Map<V3ColumnInput, V3ColumnOutcome.Failure> failures = new HashMap<>();

    private V3DrumAsSolved() {}

    /**
     * What {@code body} answers, or its second run where the first is refused and the second is not. {@code outcome} reads an answer's
     * outcome, null for none. Where the drum of {@code warm}, the column's last result, stood as solved, that is allowed from the
     * start: its warm pass still tries the other branch first. A deadline that ends the second run leaves the first answer,
     * with {@code late} given its failure in words that say so.
     */
    public static <T> T within(V3NeuralSeed warm, Supplier<T> body, Function<T, V3ColumnOutcome> outcome,
            BiFunction<T, V3ColumnOutcome.Failure, T> late) {
        if (OPEN.get() != null) return body.get();
        V3DrumAsSolved scope = new V3DrumAsSolved();
        scope.stands = warm != null && warm.drumAsSolved();
        OPEN.set(scope);
        try {
            T first = body.get();
            if (scope.stands && !(outcome.apply(first) instanceof V3ColumnOutcome.Success)) {
                scope.stands = false;
                first = body.get();
            }
            if (!(outcome.apply(first) instanceof V3ColumnOutcome.Failure failure)
                    || !scope.refused && scope.failures.values().stream().noneMatch(V3ColumnCalculator::unsolved)) return first;
            scope.stands = true;
            scope.second = true;
            try {
                T again = body.get();
                return outcome.apply(again) instanceof V3ColumnOutcome.Success ? again : first;
            } catch (CancellationException expired) {
                return late.apply(first, V3ColumnCalculator.outOfTime(failure));
            }
        } finally {
            OPEN.remove();
        }
    }

    /** {@link #within} of one request. */
    static V3ColumnOutcome within(V3NeuralSeed warm, Supplier<V3ColumnOutcome> body) {
        return within(warm, body, outcome -> outcome, (first, late) -> late);
    }

    /** Whether a pass that only its drum's phase refuses is published as solved. */
    static boolean stands() {
        V3DrumAsSolved scope = OPEN.get();
        return scope != null && scope.stands;
    }

    /** Whether the calculation was refused and runs for the second time. */
    static boolean second() {
        V3DrumAsSolved scope = OPEN.get();
        return scope != null && scope.second;
    }

    /** {@code body} with a column without reflux standing whatever its condenser would condense. */
    static V3ColumnOutcome uncondensed(Supplier<V3ColumnOutcome> body) {
        V3DrumAsSolved scope = OPEN.get();
        scope.uncondensed = true;
        try {
            return body.get();
        } finally {
            scope.uncondensed = false;
        }
    }

    static boolean standsUncondensed() {
        V3DrumAsSolved scope = OPEN.get();
        return scope != null && scope.uncondensed;
    }

    /** A converged pass is refused for its drum's phase alone. */
    static void refuse() {
        V3DrumAsSolved scope = OPEN.get();
        if (scope != null) scope.refused = true;
    }

    /** Whether one was ({@link #refuse}). */
    static boolean refused() {
        V3DrumAsSolved scope = OPEN.get();
        return scope != null && scope.refused;
    }

    /** {@code outcome} of {@code input}, whose failure is kept for the second run. */
    static V3ColumnOutcome kept(V3ColumnInput input, V3ColumnOutcome outcome) {
        V3DrumAsSolved scope = OPEN.get();
        if (scope != null && !scope.second && outcome instanceof V3ColumnOutcome.Failure failure) scope.failures.put(input, failure);
        return outcome;
    }

    /** The first run's failure of {@code input}; null where it did not ask it. */
    static V3ColumnOutcome.Failure failure(V3ColumnInput input) {
        V3DrumAsSolved scope = OPEN.get();
        return scope == null ? null : scope.failures.get(input);
    }
}
