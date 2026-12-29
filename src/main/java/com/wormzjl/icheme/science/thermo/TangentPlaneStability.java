package com.wormzjl.icheme.science.thermo;

import com.wormzjl.icheme.science.math.SmallDenseSolve;
import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.Arrays;
import java.util.Objects;

/**
 * Michelsen's (1982a) tangent-plane test of whether one phase of a feed is stable, on the PR78 kernel's own fugacity
 * coefficients and its analytic composition derivatives. The feed {@code z} is evaluated on its physical root with the
 * lower Gibbs energy, which fixes the tangent plane {@code d_i = ln z_i + ln phi_i(z)}. A trial phase of mole numbers
 * {@code W} is measured by the modified tangent-plane distance {@code tm(W) = 1 + sum_i W_i (ln W_i + ln phi_i(W) - d_i - 1)},
 * whose minimum over the amount scale is {@code 1 - exp(-D(w))}, so {@code tm(W) < 0} at any {@code W} proves the feed
 * unstable; every trial phase is evaluated on its own lower-Gibbs root. Trials run in a fixed order: Wilson vapour-like
 * {@code W = z K}, Wilson liquid-like {@code W = z / K} (on a list with water and another present component, water at
 * {@link #SEED_TRACE} of its Wilson value: the oil-rich liquid, W3b), and, when at most
 * {@link Settings#pureComponentTrialLimit()} components are present, each pure present component in basis order, else
 * the water-rich trial. A trial iterates {@code ln W_i = d_i - ln phi_i(W)}
 * by successive substitution with a fixed-cycle dominant-eigenvalue extrapolation, then Newton on
 * {@code alpha_i = 2 sqrt(W_i)} with the Hessian {@code delta_ij (1 + g_i / 2) + sqrt(w_i w_j) d ln phi_i/d n_j}, a
 * decrease test on {@code tm} and step halving; it ends converged, at the trivial solution {@code W = z}, or out of
 * iterations. Components absent from the feed stay absent from every trial; a feed with one present component is
 * decided by comparing its two roots' fugacities directly. Deterministic: a fixed trial order and one caller-owned
 * {@link Workspace} whose only carried state is the kernel's prepared temperature, recomputed bit-identically.
 */
public final class TangentPlaneStability {
    /** How far one extrapolation may move any {@code ln W_i}. */
    private static final double MAXIMUM_EXTRAPOLATION = SubstitutionAcceleration.MAXIMUM_EXTRAPOLATION;
    /** Keeps {@code exp(ln W)} a finite, positive normal double. */
    private static final double LOG_AMOUNT_BOUND = 700.0;
    /** A Newton step may shrink any {@code alpha_i} by at most this factor, i.e. {@code W_i} by its square. */
    private static final double MINIMUM_ALPHA_RATIO = 0.1;
    private static final int LINE_SEARCH_HALVINGS = 4;
    /** The products of a split beside the tested one: three fluid phases at most. */
    private static final int MOST_SIBLINGS = 2;
    /** Roundoff allowance on the decrease test of a Newton step, relative to {@code 1 + |tm|}. */
    private static final double DECREASE_ALLOWANCE = 1.0e-12;
    /** The first shift of an indefinite Hessian's diagonal, whose entries are near 1, and the factor to the next. */
    private static final double FIRST_SHIFT = 1.0e-6, SHIFT_FACTOR = 4.0;

    public enum Verdict { STABLE, UNSTABLE, UNRESOLVED }

    /**
     * @param instabilityTolerance a trial below {@code -instabilityTolerance} proves instability
     * @param convergenceTolerance a trial is converged when {@code max |ln W_i + ln phi_i - d_i|} is below this,
     *        or when an accepted Newton step moved no {@code ln W_i} by more than this
     * @param newtonSwitch successive substitution hands over to Newton below this gradient
     * @param maximumSuccessiveSubstitutions and in any case after this many substitution steps
     * @param accelerationCycle substitution steps between two dominant-eigenvalue extrapolations
     * @param maximumIterations accepted points per trial before it is declared unresolved
     * @param trivialDistance a trial with {@code sum_i (ln W_i - ln z_i)^2} below this is at the trivial solution,
     *        once the feed itself is known to be locally stable
     * @param pureComponentTrialLimit pure-component trials run only up to this many present components
     * @param exhaustive run every trial; otherwise stop at the first that proves instability
     */
    public record Settings(double instabilityTolerance, double convergenceTolerance, double newtonSwitch,
                           int maximumSuccessiveSubstitutions, int accelerationCycle, int maximumIterations,
                           double trivialDistance, int pureComponentTrialLimit, boolean exhaustive) {
        public static final Settings DEFAULT = new Settings(1.0e-8, 1.0e-10, 1.0e-2, 30, 5, 100, 1.0e-4, 8, false);

        public Settings {
            if (!(instabilityTolerance >= 0.0) || !Double.isFinite(instabilityTolerance)
                    || !(convergenceTolerance > 0.0) || !Double.isFinite(convergenceTolerance)
                    || !(newtonSwitch > 0.0) || !Double.isFinite(newtonSwitch)
                    || !(trivialDistance > 0.0) || !Double.isFinite(trivialDistance)
                    || maximumSuccessiveSubstitutions < 1 || accelerationCycle < 2 || maximumIterations < 1
                    || pureComponentTrialLimit < 0) {
                throw new IllegalArgumentException("Invalid stability-test settings");
            }
        }
    }

    /**
     * The verdict and the trial endpoint with the most negative {@code tm}. A trial that ended at the trivial
     * solution reports {@code tm = 0} with the feed composition and root.
     *
     * <p>A root is the kernel's {@link PengRobinsonKernel.Root}: {@code LIQUID} and {@code VAPOR} name the smallest
     * and the largest physical root of the cubic. Where it has one physical root both name that root and the
     * result reports {@code VAPOR}, whether the fluid is dense or not; the label is not a phase classification.</p>
     *
     * @param trialComposition normalised over the kernel's basis; zero for every component the feed lacks
     * @param trials trial phases run
     * @param iterations accepted trial points over all trials
     * @param kernelEvaluations every kernel call, value and derivative, including the feed's
     * @param derivativeEvaluations the {@code evaluateDerivatives} calls among them
     * @param nearestStationaryDistance the smallest {@code sum_i (ln W_i - ln z_i)^2} of a trial that converged to a
     *        stationary point other than the feed without proving instability (an incipient phase that does not
     *        lower the Gibbs energy); positive infinity when no trial did. Near a critical point such a point lies
     *        next to the feed; the equilibrium engine reads it to grade the critical band (P3).
     */
    public record Result(Verdict verdict, double minimumTangentPlaneDistance, double[] trialComposition,
                         PengRobinsonKernel.Root trialRoot, PengRobinsonKernel.Root feedRoot,
                         int trials, int iterations, int kernelEvaluations, int derivativeEvaluations,
                         double nearestStationaryDistance) {
        public Result {
            Objects.requireNonNull(verdict, "verdict");
            Objects.requireNonNull(trialRoot, "trialRoot");
            Objects.requireNonNull(feedRoot, "feedRoot");
            trialComposition = trialComposition.clone();
        }

        @Override public double[] trialComposition() { return trialComposition.clone(); }
    }

    /**
     * A caller's statement that a stationary trial is no phase of the fluid it tests. An excluded trial proves nothing and
     * seeds nothing, and the test goes on to its next trial. Arrays are read-only and valid during the call.
     */
    @FunctionalInterface
    public interface TrialFilter {
        /**
         * @param feed the tested phase's shares over the kernel's basis
         * @param feedRoot its root
         * @param trial the trial's shares at its stationary point
         * @param trialRoot its root
         */
        boolean excludes(double[] feed, PengRobinsonKernel.Root feedRoot, double[] trial, PengRobinsonKernel.Root trialRoot);
    }

    private enum Outcome { TRIVIAL, SIBLING, CONVERGED, PROVEN, UNRESOLVED }

    private static final int NOT_COMPUTED = 0;
    private static final int LOCALLY_STABLE = 1;
    private static final int LOCALLY_UNSTABLE = 2;
    private static final int UNDETERMINED = 3;

    /**
     * The share a seed gives a compound it means to leave out, relative to its own value: water in Wilson's liquid trial and
     * in the three-slot split's first liquid, every other compound in its water-rich liquid (W3b). Wilson's liquid of a
     * steam-laden gas holds a third or more of water; its substitution ran to the aqueous side, which above water's dew point
     * proves nothing, so a gas that would condense its oil was called stable (naphtha with 23 % steam at 2.5 bar stayed all
     * gas from water's dew point at 358 K up to 384 K, where without the steam it is 9 to 66 % liquid).
     */
    public static final double SEED_TRACE = 1.0e-6;

    private final PengRobinsonKernel kernel;
    private final Settings settings;
    /** The component of the water-rich trial (W3a D3), -1 for none. */
    private final int waterRichTrial;

    public TangentPlaneStability(PengRobinsonKernel kernel, Settings settings) {
        this(kernel, settings, -1);
    }

    /**
     * The test with one added trial for a list with water (batch 2026-11-11-aqueous-solvents, W3a D3): where the
     * pure-component trials do not run (more than {@link Settings#pureComponentTrialLimit()} components present) and
     * component {@code waterRichTrial} is present, a last trial starts from it pure, as a pure-component trial does. With
     * {@code -1} this is the two-argument test bit for bit.
     */
    public TangentPlaneStability(PengRobinsonKernel kernel, Settings settings, int waterRichTrial) {
        this.kernel = Objects.requireNonNull(kernel, "kernel");
        this.settings = Objects.requireNonNull(settings, "settings");
        if (waterRichTrial < -1 || waterRichTrial >= kernel.componentCount()) throw new IllegalArgumentException("Invalid water-rich trial component");
        this.waterRichTrial = waterRichTrial;
    }

    public PengRobinsonKernel kernel() { return kernel; }
    public Settings settings() { return settings; }

    /** Scratch for one calling thread; reusing it makes a call allocate only its {@link Result}. */
    public Workspace newWorkspace() { return new Workspace(kernel); }

    public Result test(double temperatureKelvin, double pressurePascal, double[] feed) {
        return test(temperatureKelvin, pressurePascal, feed, newWorkspace());
    }

    /**
     * @param feed mole numbers or fractions over the kernel's basis: finite, nonnegative, not all zero
     * @throws IllegalArgumentException for such a feed, or a state outside the kernel's domain
     */
    public Result test(double temperatureKelvin, double pressurePascal, double[] feed, Workspace workspace) {
        return run(temperatureKelvin, pressurePascal, feed, null, false, workspace);
    }

    /**
     * {@link #test(double, double, double[], Workspace)} with {@code filter} (may be {@code null}) judging each trial that
     * proved instability or ran out of its budget. With a filter and no surviving trial the result reports distance 0 and
     * the feed, as a trivial trial does.
     *
     * @throws ThermoRefusal for a pressure that is not positive and finite, and as the unfiltered test
     */
    public Result test(double temperatureKelvin, double pressurePascal, double[] feed, TrialFilter filter, Workspace workspace) {
        if (!(pressurePascal > 0.0) || !Double.isFinite(pressurePascal)) {
            throw new ThermoRefusal("The pressure must be positive and finite");
        }
        Objects.requireNonNull(workspace, "workspace");
        return run(temperatureKelvin, pressurePascal, feed, filter, false, workspace);
    }

    /**
     * {@link #test(double, double, double[], TrialFilter, Workspace)} of one product of a split. The products of a converged
     * split have one tangent plane, so each asks the same question from other starts: a trial that comes to another product
     * ({@code others}, the first {@code otherCount}) has found nothing new and ends there, as one at the trivial solution does,
     * and the trials that start from a pure compound, which are the same for every product, run where {@code first}. With a
     * {@code filter} they run for every product: it judges what a trial comes to by the product it started from.
     *
     * @param filter may be {@code null}
     * @param others mole amounts of the split's other products over the kernel's basis, read during the call only
     */
    public Result product(double temperatureKelvin, double pressurePascal, double[] product, double[][] others, int otherCount,
                          boolean first, TrialFilter filter, Workspace workspace) {
        Objects.requireNonNull(workspace, "workspace");
        workspace.siblings(others, otherCount);
        workspace.pureTrials = first || filter != null;
        try {
            return run(temperatureKelvin, pressurePascal, product, filter, false, workspace);
        } finally {
            workspace.siblingCount = 0;
            workspace.pureTrials = true;
        }
    }

    /**
     * {@link #test(double, double, double[], Workspace)} for a caller that reads the verdict and the feed's root alone: a
     * trial ends at its first point below {@code -instabilityTolerance}, which proves the instability, instead of
     * converging. The verdict and the feed's root are the full test's, since such a trial can only end proven; the
     * distance, the trial phase and the counts of an unstable feed are those of the point it stopped at.
     */
    public Result verdict(double temperatureKelvin, double pressurePascal, double[] feed, Workspace workspace) {
        return run(temperatureKelvin, pressurePascal, feed, null, true, workspace);
    }

    private Result run(double temperatureKelvin, double pressurePascal, double[] feed, TrialFilter filter, boolean verdictOnly,
                       Workspace workspace) {
        Objects.requireNonNull(workspace, "workspace");
        if (workspace.owner != kernel) throw new IllegalArgumentException("Workspace belongs to another kernel");
        Workspace w = workspace;
        w.normaliseFeed(feed);
        w.temperature = temperatureKelvin;
        w.pressure = pressurePascal;
        w.nearestStationary = Double.POSITIVE_INFINITY;
        w.evaluations = 0;
        w.derivativeEvaluations = 0;
        w.iterations = 0;
        w.localStability = NOT_COMPUTED;
        // Only present entries are written below; the others must be the zeros the kernel is handed.
        Arrays.fill(w.current.amounts, 0.0);
        Arrays.fill(w.candidate.amounts, 0.0);
        // The kernel carries the present components only: every trial lives on them.
        w.mixture.carry(w.feed);
        kernel.prepareTemperature(temperatureKelvin, w.mixture);

        // The feed on its lower-Gibbs physical root; a tie keeps the vapour root.
        kernel.evaluate(temperatureKelvin, pressurePascal, w.feed, PengRobinsonKernel.Root.VAPOR, w.mixture, w.feedVapor);
        w.evaluations++;
        PengRobinsonKernel.Evaluation feedEvaluation = w.feedVapor;
        w.feedRoot = PengRobinsonKernel.Root.VAPOR;
        boolean twoRoots = w.feedVapor.physicalRootCount() > 1;
        if (twoRoots) {
            kernel.evaluate(temperatureKelvin, pressurePascal, w.feed, PengRobinsonKernel.Root.LIQUID, w.mixture, w.feedLiquid);
            w.evaluations++;
            if (w.residualGibbs(w.feedLiquid, w.feed, 1.0) < w.residualGibbs(w.feedVapor, w.feed, 1.0)) {
                feedEvaluation = w.feedLiquid;
                w.feedRoot = PengRobinsonKernel.Root.LIQUID;
            }
        }
        if (w.presentCount == 1) return pureComponent(w, feedEvaluation, twoRoots);

        double[] feedLogPhi = feedEvaluation.logFugacityCoefficientsView();
        for (int a = 0; a < w.presentCount; a++) {
            int i = w.present[a];
            w.reference[i] = w.logFeed[i] + feedLogPhi[i];
        }
        // Raoult: y_i P = x_i p_sat,i for both Wilson trials.
        kernel.wilsonK(temperatureKelvin, pressurePascal, w.wilson);

        double bestDistance = Double.POSITIVE_INFINITY;
        PengRobinsonKernel.Root bestRoot = w.feedRoot;
        System.arraycopy(w.feed, 0, w.best, 0, w.count);
        boolean proven = false;
        boolean unresolved = false;
        boolean pureTrials = w.presentCount <= settings.pureComponentTrialLimit();
        int trialCount = !w.pureTrials ? 2 : 2 + (pureTrials ? w.presentCount : 0)
                + (!pureTrials && waterRichTrial >= 0 && w.feed[waterRichTrial] > 0.0 ? 1 : 0);
        int trials = 0;
        // The vapour trial (0) that ends on a liquid root duplicates the liquid trial and tells nothing; it is repeated
        // with every iterate held on the vapour root (W3b). A water-rich feed seeds it water-rich, where below 373 K the
        // lower-Gibbs root is the liquid, so the substitution never left the liquid basin: a cut with 30 mol of water
        // per mol at 369 K and 1 bar, above its three-phase point, answered two liquids. The repeat decides only where it
        // proves a phase or converges: where a composition has one root, a dense one, it takes that, and far above the first
        // bubble it goes round between such compositions and gases for ever, which says no more than the trial it repeats
        // (oil and water at 420 K and 40 bar, first bubble under 12 bar; fault 10 of batch 2026-12-23-test-world-hydroprocessing).
        boolean held = false;
        for (int trial = 0; trial < trialCount; trial++) {
            w.heldRoot = held;
            Outcome outcome = runTrial(w, trial, verdictOnly);
            trials++;
            Point end = w.current;
            held = trial == 0 && !held && outcome != Outcome.PROVEN && end.root == PengRobinsonKernel.Root.LIQUID;
            if (held) trial--;
            if (w.heldRoot && outcome == Outcome.UNRESOLVED) continue;
            if (filter != null && (outcome == Outcome.PROVEN || outcome == Outcome.UNRESOLVED)) {
                // runTrial ends such a trial at its stationary point or its budget, so the current point is the trial's.
                for (int i = 0; i < w.count; i++) w.shares[i] = end.amounts[i] / end.total;
                if (filter.excludes(w.feed, w.feedRoot, w.shares, end.root)) continue;
            }
            if (outcome == Outcome.TRIVIAL || outcome == Outcome.SIBLING) {
                if (0.0 < bestDistance) {
                    bestDistance = 0.0;
                    bestRoot = w.feedRoot;
                    System.arraycopy(w.feed, 0, w.best, 0, w.count);
                }
            } else if (end.distance < bestDistance) {
                bestDistance = end.distance;
                bestRoot = end.root;
                for (int i = 0; i < w.count; i++) w.best[i] = end.amounts[i] / end.total;
            }
            if (outcome == Outcome.PROVEN) {
                proven = true;
                if (!settings.exhaustive()) break;
            } else if (outcome == Outcome.UNRESOLVED) {
                unresolved = true;
            } else if (outcome == Outcome.CONVERGED) {
                w.nearestStationary = Math.min(w.nearestStationary, end.trivial);
            }
        }
        w.heldRoot = false;
        Verdict verdict;
        if (proven || w.localStability == LOCALLY_UNSTABLE) verdict = Verdict.UNSTABLE;
        else if (unresolved) verdict = Verdict.UNRESOLVED;
        else verdict = Verdict.STABLE;
        if (filter != null && bestDistance == Double.POSITIVE_INFINITY) bestDistance = 0.0;
        return new Result(verdict, bestDistance, w.best, bestRoot, w.feedRoot, trials, w.iterations,
                w.evaluations, w.derivativeEvaluations, w.nearestStationary);
    }

    /** One present component: the only other phase is the other root at the same composition. */
    private static Result pureComponent(Workspace w, PengRobinsonKernel.Evaluation feedEvaluation, boolean twoRoots) {
        if (!twoRoots) {
            return new Result(Verdict.STABLE, 0.0, w.feed, w.feedRoot, w.feedRoot, 0, 0,
                    w.evaluations, w.derivativeEvaluations, Double.POSITIVE_INFINITY);
        }
        int k = w.present[0];
        PengRobinsonKernel.Evaluation other = feedEvaluation == w.feedVapor ? w.feedLiquid : w.feedVapor;
        // The other root's stationary amount is exp(-gap), so its tm is 1 - exp(-gap) with gap >= 0.
        double gap = other.logFugacityCoefficient(k) - feedEvaluation.logFugacityCoefficient(k);
        return new Result(Verdict.STABLE, -DeterministicMath.expm1(-gap), w.feed, opposite(w.feedRoot), w.feedRoot, 1, 0,
                w.evaluations, w.derivativeEvaluations, Double.POSITIVE_INFINITY);
    }

    /** @param verdictOnly end the trial at its first point that proves instability ({@link #verdict}) */
    private Outcome runTrial(Workspace w, int trial, boolean verdictOnly) {
        Point seed = w.current;
        PengRobinsonKernel.Root preferred;
        if (trial < 2) {
            preferred = trial == 0 ? PengRobinsonKernel.Root.VAPOR : PengRobinsonKernel.Root.LIQUID;
            double sign = trial == 0 ? 1.0 : -1.0;
            // The liquid trial is the oil-rich liquid: water at a trace where anything else is present (SEED_TRACE); the
            // aqueous side stays the pure-component or water-rich trial's.
            int traced = trial == 1 && waterRichTrial >= 0 && w.feed[waterRichTrial] > 0.0 && w.presentCount > 1 ? waterRichTrial : -1;
            for (int a = 0; a < w.presentCount; a++) {
                int i = w.present[a];
                seed.logAmounts[i] = bounded(w.logFeed[i] + sign * DeterministicMath.log(w.wilson[i])
                        + (i == traced ? DeterministicMath.log(SEED_TRACE) : 0.0));
            }
            evaluate(w, seed, preferred, false, true);
        } else {
            preferred = opposite(w.feedRoot);
            int pure = trial - 2 < w.presentCount && w.presentCount <= settings.pureComponentTrialLimit()
                    ? w.present[trial - 2] : waterRichTrial;
            Arrays.fill(seed.amounts, 0.0);
            seed.amounts[pure] = 1.0;
            for (int a = 0; a < w.presentCount; a++) {
                int i = w.present[a];
                seed.logAmounts[i] = i == pure ? 0.0 : Double.NEGATIVE_INFINITY;
            }
            evaluate(w, seed, preferred, false, false);
        }
        double threshold = -settings.instabilityTolerance();
        boolean proven = seed.distance < threshold;
        if (proven && verdictOnly) return Outcome.PROVEN;

        // The first substitution step leaves the seed, whose absent entries have no finite logarithm.
        Point next = w.candidate;
        for (int a = 0; a < w.presentCount; a++) {
            int i = w.present[a];
            next.logAmounts[i] = bounded(w.reference[i] - seed.logPhi[i]);
        }
        evaluate(w, next, seed.root, false, true);
        w.accept();
        int iterations = 1;
        w.iterations++;
        int substitutions = 1;
        boolean newton = false;
        boolean hasPrevious = false;
        int sinceAcceleration = 0;
        boolean swings = false;
        boolean newtonConverged = false;
        while (true) {
            Point p = w.current;
            if (p.distance < threshold) proven = true;
            if (proven && verdictOnly) return Outcome.PROVEN;
            if (p.error < settings.convergenceTolerance() || newtonConverged) {
                if (!proven && p.trivial < settings.trivialDistance()) {
                    // A converged trivial trial proves nothing by itself; the feed's own curvature decides.
                    feedLocallyStable(w);
                    return Outcome.TRIVIAL;
                }
                return proven ? Outcome.PROVEN : Outcome.CONVERGED;
            }
            if (!proven && p.trivial < settings.trivialDistance() && p.distance >= threshold && feedLocallyStable(w)) {
                return Outcome.TRIVIAL;
            }
            if (!proven && w.siblingCount > 0 && w.atSibling(settings.trivialDistance())) return Outcome.SIBLING;
            if (iterations >= settings.maximumIterations()) return proven ? Outcome.PROVEN : Outcome.UNRESOLVED;
            if (!newton && (p.error < settings.newtonSwitch() || substitutions >= settings.maximumSuccessiveSubstitutions())) {
                newton = true;
            }
            boolean advanced = false;
            if (newton && p.differentiable) {
                double moved = newtonStep(w, iterations >= Settings.DEFAULT.maximumIterations());
                advanced = moved >= 0.0;
                // Only an undamped step measures the distance to the solution.
                newtonConverged = advanced && w.fullStep && moved < settings.convergenceTolerance();
                if (advanced) {
                    hasPrevious = false;
                    sinceAcceleration = 0;
                }
            }
            if (!advanced) {
                // Substitution, extrapolated every cycle of consecutive substitution steps. Newton mode keeps
                // the cycle: where the trial's own Hessian is indefinite (next to a critical point) Newton is
                // refused at every point and the extrapolation is what still makes progress.
                Point c = w.candidate;
                double[] step = w.step;
                double largest = 0.0;
                for (int a = 0; a < w.presentCount; a++) {
                    step[a] = -p.gradient[w.present[a]];
                    largest = Math.max(largest, Math.abs(step[a]));
                }
                boolean accelerated = false;
                if (hasPrevious && (++sinceAcceleration >= settings.accelerationCycle() || swings)) {
                    sinceAcceleration = 0;
                    double numerator = 0.0;
                    double denominator = 0.0;
                    for (int a = 0; a < w.presentCount; a++) {
                        numerator += step[a] * step[a];
                        denominator += w.previousStep[a] * step[a];
                    }
                    double eigenvalue = numerator / denominator;
                    swings |= SubstitutionAcceleration.undoes(eigenvalue);
                    if (denominator > 0.0 && numerator < denominator || SubstitutionAcceleration.undoes(eigenvalue)) {
                        double extra = SubstitutionAcceleration.factor(eigenvalue);
                        if (largest * extra > MAXIMUM_EXTRAPOLATION) extra = MAXIMUM_EXTRAPOLATION / largest;
                        for (int a = 0; a < w.presentCount; a++) {
                            int i = w.present[a];
                            c.logAmounts[i] = bounded(p.logAmounts[i] + (1.0 + extra) * step[a]);
                        }
                        evaluate(w, c, p.root, newton, true);
                        if (c.distance < p.distance) {
                            w.accept();
                            hasPrevious = false;
                            accelerated = true;
                        }
                    }
                }
                if (!accelerated) {
                    for (int a = 0; a < w.presentCount; a++) {
                        int i = w.present[a];
                        c.logAmounts[i] = bounded(p.logAmounts[i] + step[a]);
                    }
                    evaluate(w, c, p.root, newton, true);
                    w.accept();
                    System.arraycopy(step, 0, w.previousStep, 0, w.presentCount);
                    hasPrevious = true;
                }
                substitutions++;
            }
            iterations++;
            w.iterations++;
        }
    }

    /**
     * One damped Newton step on {@code alpha = 2 sqrt(W)} from the current point, whose composition derivatives are formed
     * here: only the points a step starts from need them (its mixing sums are mostly still in the kernel's workspace).
     *
     * <p>{@code shifted}: a trial past the ordinary budget adds to an indefinite Hessian's diagonal the least of a row of
     * shifts that makes it positive definite. Such a trial stands at a saddle of {@code tm}: the gradient is almost zero
     * there, so substitution leaves it by 1e-13 of {@code tm} a step, and 1,000 steps ended nowhere (batch
     * 2026-12-25-amine-absorption: the water-rich trial of U-400's cooled hydrogen, {@code tm} 0.887, at one temperature
     * and not 0.01 K beside it). The shifted step still descends, and is largest along the negative curvature.</p>
     *
     * @return the largest change of any {@code ln W_i} when a step was accepted, or {@code -1} when the Hessian
     *         is not positive definite or no halving decreased {@code tm}
     */
    private double newtonStep(Workspace w, boolean shifted) {
        Point p = w.current;
        PengRobinsonKernel.Derivatives derivatives = w.derivatives;
        kernel.evaluateDerivatives(w.temperature, w.pressure, p.amounts, p.root, w.mixture, derivatives);
        int m = w.presentCount;
        double[] h = w.hessian;
        double[] roots = w.roots;
        double scale = Math.sqrt(p.total);
        for (int a = 0; a < m; a++) {
            int i = w.present[a];
            double root = Math.sqrt(p.amounts[i]);
            roots[a] = root / scale;
            w.alpha[a] = 2.0 * root;
            w.step[a] = -root * p.gradient[i];
        }
        for (int a = 0; a < m; a++) {
            int i = w.present[a];
            double[] rowI = derivatives.dLogPhiDnRowView(i);
            for (int b = 0; b <= a; b++) {
                int j = w.present[b];
                double coupling = 0.5 * (rowI[j] + derivatives.dLogPhiDnRowView(j)[i]) * roots[a] * roots[b];
                h[a * m + b] = a == b ? 1.0 + 0.5 * p.gradient[i] + coupling : coupling;
            }
        }
        if (shifted) System.arraycopy(h, 0, w.unshifted, 0, m * m);
        boolean definite = SmallDenseSolve.cholesky(h, m);
        boolean newton = definite;
        for (double shift = FIRST_SHIFT; shifted && !definite && shift < 1.0e3; shift *= SHIFT_FACTOR) {
            System.arraycopy(w.unshifted, 0, h, 0, m * m);
            for (int a = 0; a < m; a++) h[a * m + a] += shift;
            definite = SmallDenseSolve.cholesky(h, m);
        }
        if (!definite) return -1.0;
        SmallDenseSolve.solveCholesky(h, m, w.step);
        double length = 1.0;
        for (int attempt = 0; attempt <= LINE_SEARCH_HALVINGS; attempt++, length *= 0.5) {
            Point c = w.candidate;
            for (int a = 0; a < m; a++) {
                int i = w.present[a];
                double next = Math.max(w.alpha[a] + length * w.step[a], MINIMUM_ALPHA_RATIO * w.alpha[a]);
                c.logAmounts[i] = next > 0.0
                        ? bounded(2.0 * DeterministicMath.log(0.5 * next))
                        : bounded(w.reference[i] - p.logPhi[i]);
            }
            evaluate(w, c, p.root, true, true);
            if (c.distance <= p.distance + DECREASE_ALLOWANCE * (1.0 + Math.abs(p.distance))) {
                double moved = 0.0;
                for (int a = 0; a < m; a++) {
                    int i = w.present[a];
                    moved = Math.max(moved, Math.abs(c.logAmounts[i] - p.logAmounts[i]));
                }
                w.fullStep = attempt == 0 && newton;
                w.accept();
                return moved;
            }
        }
        return -1.0;
    }

    /**
     * Whether the feed is a local minimum of {@code tm}: the trivial solution's Hessian
     * {@code delta_ij + sqrt(z_i z_j) d ln phi_i/d n_j} is positive definite. Computed once per call, and only
     * when a trial approaches the trivial solution.
     */
    private boolean feedLocallyStable(Workspace w) {
        if (w.localStability == NOT_COMPUTED) {
            try {
                kernel.evaluateDerivatives(w.temperature, w.pressure, w.feed, w.feedRoot, w.mixture,
                        w.derivatives);
                w.evaluations++;
                w.derivativeEvaluations++;
                int m = w.presentCount;
                for (int a = 0; a < m; a++) w.roots[a] = Math.sqrt(w.feed[w.present[a]]);
                for (int a = 0; a < m; a++) {
                    int i = w.present[a];
                    double[] rowI = w.derivatives.dLogPhiDnRowView(i);
                    for (int b = 0; b <= a; b++) {
                        int j = w.present[b];
                        double coupling = 0.5 * (rowI[j] + w.derivatives.dLogPhiDnRowView(j)[i])
                                * w.roots[a] * w.roots[b];
                        w.hessian[a * m + b] = a == b ? 1.0 + coupling : coupling;
                    }
                }
                w.localStability = SmallDenseSolve.cholesky(w.hessian, m) ? LOCALLY_STABLE : LOCALLY_UNSTABLE;
            } catch (IllegalStateException coalescing) {
                w.evaluations++;
                w.derivativeEvaluations++;
                w.localStability = UNDETERMINED;
            }
        }
        return w.localStability == LOCALLY_STABLE;
    }

    /**
     * Evaluates a trial point on its lower-Gibbs root (a held trial: on its preferred root) and fills its gradient {@code g_i = ln W_i + ln phi_i - d_i},
     * {@code tm}, the largest {@code |g_i|} and the squared log distance from the feed.
     *
     * @param differentiate a Newton step may start from the point: note whether its root can be differentiated. The
     *        derivatives themselves are formed by the step that reads them; the counts are of what was asked for here, a
     *        derivative evaluation on each root the point stood on and, where the root was refused, the value evaluation
     * @param fromLogarithms take the amounts from {@code logAmounts}; otherwise they are already set
     */
    private void evaluate(Workspace w, Point c, PengRobinsonKernel.Root preferred, boolean differentiate,
                          boolean fromLogarithms) {
        double total = 0.0;
        if (fromLogarithms) {
            for (int a = 0; a < w.presentCount; a++) {
                int i = w.present[a];
                double amount = DeterministicMath.exp(c.logAmounts[i]);
                c.amounts[i] = amount;
                total += amount;
            }
        } else {
            for (int a = 0; a < w.presentCount; a++) total += c.amounts[w.present[a]];
        }
        c.total = total;
        double t = w.temperature;
        double pressure = w.pressure;
        PengRobinsonKernel.Evaluation chosen = c.first;
        kernel.evaluate(t, pressure, c.amounts, preferred, w.mixture, chosen);
        w.evaluations++;
        boolean differentiable = differentiate;
        if (differentiate) {
            w.derivativeEvaluations++;
            differentiable = PengRobinsonKernel.differentiable(t, pressure, chosen);
            if (!differentiable) w.evaluations++;
        }
        PengRobinsonKernel.Root root = preferred;
        if (!w.heldRoot && chosen.physicalRootCount() > 1) {
            PengRobinsonKernel.Root other = opposite(preferred);
            kernel.evaluate(t, pressure, c.amounts, other, w.mixture, c.second);
            w.evaluations++;
            if (w.residualGibbs(c.second, c.amounts, total) < w.residualGibbs(chosen, c.amounts, total)) {
                root = other;
                chosen = c.second;
                if (differentiable) {
                    w.evaluations++;
                    w.derivativeEvaluations++;
                    differentiable = PengRobinsonKernel.differentiable(t, pressure, chosen);
                }
            }
        }
        c.differentiable = differentiable;
        c.root = root;
        c.logPhi = chosen.logFugacityCoefficientsView();
        double distance = 1.0 - total;
        double error = 0.0;
        double trivial = 0.0;
        for (int a = 0; a < w.presentCount; a++) {
            int i = w.present[a];
            double g = c.logAmounts[i] + c.logPhi[i] - w.reference[i];
            c.gradient[i] = g;
            if (c.amounts[i] > 0.0) distance += c.amounts[i] * g;
            error = Math.max(error, Math.abs(g));
            double shift = c.logAmounts[i] - w.logFeed[i];
            trivial += shift * shift;
        }
        c.distance = distance;
        c.error = error;
        c.trivial = trivial;
    }

    private static double bounded(double logAmount) {
        return Math.clamp(logAmount, -LOG_AMOUNT_BOUND, LOG_AMOUNT_BOUND);
    }

    private static PengRobinsonKernel.Root opposite(PengRobinsonKernel.Root root) {
        return root == PengRobinsonKernel.Root.VAPOR ? PengRobinsonKernel.Root.LIQUID : PengRobinsonKernel.Root.VAPOR;
    }

    /** One trial point: its amounts, the root it was evaluated on and the kernel storage that evaluated it. */
    private static final class Point {
        final double[] logAmounts;
        final double[] amounts;
        final double[] gradient;
        final PengRobinsonKernel.Evaluation first;
        final PengRobinsonKernel.Evaluation second;
        double[] logPhi;
        double total;
        double distance;
        double error;
        double trivial;
        PengRobinsonKernel.Root root;
        /** Whether a Newton step may start here: asked for, and the root far enough from coalescence. */
        boolean differentiable;

        Point(PengRobinsonKernel kernel, int count) {
            logAmounts = new double[count];
            amounts = new double[count];
            gradient = new double[count];
            first = kernel.newEvaluationWithoutTemperatureTerms();
            second = kernel.newEvaluationWithoutTemperatureTerms();
        }
    }

    public static final class Workspace {
        private final PengRobinsonKernel owner;
        private final int count;
        private final PengRobinsonKernel.Workspace mixture;
        private final PengRobinsonKernel.Evaluation feedVapor;
        private final PengRobinsonKernel.Evaluation feedLiquid;
        /** The composition derivatives of the point whose Hessian is being built, a trial's or the feed's. */
        private final PengRobinsonKernel.Derivatives derivatives;
        private final double[] feed;
        private final double[] logFeed;
        private final double[] reference;
        private final double[] wilson;
        private final double[] best;
        /** A trial's shares, as a {@link TrialFilter} reads them. */
        private final double[] shares;
        private final double[] step;
        private final double[] previousStep;
        private final double[] alpha;
        /** {@code sqrt} of each present component's mole fraction in the point a Hessian is built at. */
        private final double[] roots;
        private final double[] hessian;
        /** The Hessian before a shift, which its factor overwrites. */
        private final double[] unshifted;
        private final int[] present;
        private int presentCount;
        private Point current;
        private Point candidate;
        private double temperature;
        private double pressure;
        private double nearestStationary;
        private PengRobinsonKernel.Root feedRoot;
        private int localStability;
        private boolean fullStep;
        /** Whether the current trial keeps every iterate on its preferred root (the repeated vapour trial). */
        private boolean heldRoot;
        private int evaluations;
        private int derivativeEvaluations;
        private int iterations;
        /** The shares of the tested product's sisters ({@link #product}), none for a feed; and whether the pure compounds' trials run. */
        private final double[][] sisters;
        private int siblingCount;
        private boolean pureTrials = true;

        private Workspace(PengRobinsonKernel kernel) {
            owner = kernel;
            count = kernel.componentCount();
            mixture = kernel.newWorkspace();
            feedVapor = kernel.newEvaluationWithoutTemperatureTerms();
            feedLiquid = kernel.newEvaluationWithoutTemperatureTerms();
            derivatives = kernel.newDerivativesWithoutTemperatureTerms();
            feed = new double[count];
            logFeed = new double[count];
            reference = new double[count];
            wilson = new double[count];
            best = new double[count];
            shares = new double[count];
            step = new double[count];
            previousStep = new double[count];
            alpha = new double[count];
            roots = new double[count];
            hessian = new double[count * count];
            unshifted = new double[count * count];
            present = new int[count];
            current = new Point(kernel, count);
            candidate = new Point(kernel, count);
            sisters = new double[MOST_SIBLINGS][count];
        }

        private void siblings(double[][] others, int otherCount) {
            if (otherCount > MOST_SIBLINGS) throw new IllegalArgumentException("A split has at most " + (MOST_SIBLINGS + 1) + " products");
            for (int k = 0; k < otherCount; k++) {
                double total = 0.0;
                for (int i = 0; i < count; i++) total += others[k][i];
                for (int i = 0; i < count; i++) sisters[k][i] = others[k][i] / total;
            }
            siblingCount = otherCount;
        }

        /** Whether the current point is one of the split's other products: {@code sum_i (W_i / x_i - 1)^2} below {@code distance}, the squared log distance to first order. */
        private boolean atSibling(double distance) {
            for (int k = 0; k < siblingCount; k++) {
                double[] shares = sisters[k];
                double sum = 0.0;
                for (int a = 0; a < presentCount && sum < distance; a++) {
                    int i = present[a];
                    double shift = current.amounts[i] / shares[i] - 1.0;
                    sum += shift * shift;
                }
                // A share of zero gives an infinity or a NaN, which is no meeting.
                if (sum < distance) return true;
            }
            return false;
        }

        private void accept() {
            Point swap = current;
            current = candidate;
            candidate = swap;
        }

        private void normaliseFeed(double[] amounts) {
            Objects.requireNonNull(amounts, "feed");
            if (amounts.length != count) throw new IllegalArgumentException("Feed has invalid length");
            double total = 0.0;
            for (double amount : amounts) {
                if (!Double.isFinite(amount) || amount < 0.0) throw new ThermoRefusal("Invalid feed amount");
                total += amount;
            }
            if (!(total > 0.0) || !Double.isFinite(total)) throw new ThermoRefusal("Feed has no material");
            presentCount = 0;
            for (int i = 0; i < count; i++) {
                feed[i] = amounts[i] / total;
                if (feed[i] > 0.0) {
                    present[presentCount++] = i;
                    logFeed[i] = DeterministicMath.log(feed[i]);
                } else {
                    logFeed[i] = Double.NEGATIVE_INFINITY;
                }
            }
            if (presentCount == 0) throw new ThermoRefusal("Feed has no material");
        }

        /** {@code sum_i x_i ln phi_i}: the part of the molar Gibbs energy that differs between two roots. */
        private double residualGibbs(PengRobinsonKernel.Evaluation evaluation, double[] amounts, double total) {
            double[] logPhi = evaluation.logFugacityCoefficientsView();
            double sum = 0.0;
            for (int a = 0; a < presentCount; a++) {
                int i = present[a];
                sum += amounts[i] / total * logPhi[i];
            }
            return sum;
        }
    }
}
