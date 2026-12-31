package com.wormzjl.icheme.science.thermo.phase;

import static com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.ARMIJO;
import static com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.FAILED;
import static com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.FRACTION_TO_BOUNDARY;
import static com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.FUGACITY_TOLERANCE;
import static com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.GIBBS_ROUNDOFF;
import static com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.MERGED;
import static com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.NEWTON_HALVINGS;
import static com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.SHIFTS_FROM_1E13;
import static com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.SHIFTS_FROM_1E8;
import static com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.SINGLE;
import static com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.SLOW_EIGENVALUE;
import static com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.SLOW_SUBSTITUTION_STEPS;
import static com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.SPLIT;
import static com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.THREE;

import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.math.SmallDenseSolve;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import com.wormzjl.icheme.science.thermo.PhaseIdentification;
import com.wormzjl.icheme.science.thermo.SubstitutionAcceleration;
import com.wormzjl.icheme.science.thermo.TangentPlaneStability;
import com.wormzjl.icheme.science.thermo.ThermoRefusal;
import com.wormzjl.icheme.science.thermo.phase.EquilibriumResult.FailureKind;
import com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.Feed;
import com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.Settings;
import com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.Workspace;
import java.util.Arrays;

/**
 * The three-slot system of {@link FluidTpEquilibrium} (W3a D3, S01): three fluid phases as one system, for an unstable
 * feed of a derived list holding a polar compound with water in the equation of state. The dry core hands it the feed
 * and the workspace ({@link DryCore#threeSlotFeed} decides); it answers the core's outcome (SINGLE, SPLIT,
 * MERGED, THREE or FAILED) and leaves the products in the workspace as the two-slot path does. It reads the engine's
 * kernel, evaluator and settings, given once at construction, and calls back into the dry core only for
 * the counted stability test of a product ({@code productStability}); the lower-Gibbs root of a composition is the two-phase flash's
 * ({@link TwoPhaseFlash#lowerGibbsRoot}, {@link TwoPhaseFlash#differentiatePhase}). Immutable; one instance per engine.
 */
final class ThreeSlotFlash {
    // The three-slot system (W3a D3).
    private static final int SLOT_COUNT = 3;
    /**
     * A watched slot absent this many steps in a row with {@code sum x <} {@link #WATCH_SUM} is dropped: below one its
     * phase is absent (the tangent plane lies under it), and the audit still reseeds a phase it missed (W3b step 1c: at
     * 0.9 an absent hexane-rich slot at 0.95 was evaluated on both roots at every step, 366 kernel evaluations instead of
     * 282 for ethanol, water and n-hexane at 58 C).
     */
    private static final int WATCH_STEPS = 3;
    private static final double WATCH_SUM = 1.0;
    /** Halvings of a refused trial composition toward the slot's last accepted one. */
    private static final int REFUSED_HALVINGS = 8;
    /** Halvings of a descent start's amount ({@link #descendFrom}): with the last the new phase holds 2^-21 of what the product allows. */
    private static final int DESCENT_HALVINGS = 20;
    /**
     * The least magnitude a descent's Armijo search takes {@link FluidTpEquilibrium#GIBBS_ROUNDOFF} of: the Gibbs sum runs over one mole of feed, so
     * it rounds at that share of at least 1, whatever the size of the new phase. The terms' own magnitude can be 0.02 (steam near ideal), and
     * a phase of 1e-6 to 1e-12 of the feed then had good Newton steps refused on rounding (23 of 401 steam states, H1).
     */
    private static final double DESCENT_GIBBS_SCALE = 1.0;
    /** Newton steps of the slots' Rachford-Rice, and its tolerance on the gradient {@code 1 - sum_i x_ik}. */
    private static final int RACHFORD_RICE_SLOTS_ITERATIONS = 100;
    private static final double SLOT_FRACTION_TOLERANCE = 1.0e-13;
    /** The most any entry may still move by where the entries are weighed by their phase: rounding, not an unsettled composition. */
    private static final double SETTLED_LN_PHI = 1.0e-6;

    private final DryCore dryCore;
    private final TwoPhaseFlash twoPhase;
    private final PengRobinsonKernel kernel;
    private final CubicPhaseEvaluator evaluator;
    private final Settings settings;
    private final int count;
    /** Per component, polar by its group counts (the engine's list). */
    private final boolean[] polar;
    /** The cubic's water component, -1 without one. */
    private final int cubicWater;

    ThreeSlotFlash(DryCore dryCore, TwoPhaseFlash twoPhase, PengRobinsonKernel kernel, CubicPhaseEvaluator evaluator,
                   Settings settings, int count, boolean[] polar, int cubicWater) {
        this.dryCore = dryCore;
        this.twoPhase = twoPhase;
        this.kernel = kernel;
        this.evaluator = evaluator;
        this.settings = settings;
        this.count = count;
        this.polar = polar;
        this.cubicWater = cubicWater;
    }

    /**
     * The three-slot system (W3a D3): slots vapour, liquid and second liquid; for fixed {@code ln phi} of each slot the phase
     * fractions minimise Michelsen's convex {@code Q(beta) = sum_k beta_k - sum_i z_i ln(sum_k beta_k / phi_ik)} over
     * {@code beta >= 0} ({@link #slotFractions}), whose optimality conditions are the presence rows: {@code beta_k >= 0},
     * {@code 1 - sum_i x_ik >= 0}, their product zero, {@code x_ik = z_i / (phi_ik E_i)}. Successive substitution on the
     * stacked {@code ln phi} with the dominant-eigenvalue extrapolation, then the Newton finish on the Gibbs energy over the
     * mole numbers of the phases present ({@link #slotNewton}). Seeds: Wilson's vapour, Wilson's liquid of the non-polar
     * compounds (of the whole feed without one), and the water-rich (else the largest polar compound's) liquid. An absent slot is watched (one evaluation per step) until it has been
     * absent with {@code sum x <} {@link #WATCH_SUM} for {@link #WATCH_STEPS} steps; two present slots that coincide are one.
     * The products are audited by the stability test; a failed audit reseeds an absent slot from its stationary trial,
     * each slot once (batch 2026-12-23-test-world-hydroprocessing: water with 1e-4 of hydrogen and 2e-34 of a residue cut spent the one reseed
     * on the cut, and the hydrogen's gas was refused as a fourth phase); a failure with no slot left is {@link EquilibriumResult#UNSTABLE_PRODUCT}.
     * A reseed can gain no phase: where the feed's main compound is at ease in the new one, the substitution's step at fixed {@code ln phi}
     * gives the slot a whole old phase, and with its composition the slot is that phase again (batch 2026-12-25-amine-absorption, H1: steam with a
     * trace of an involatile compound that takes up water). The phase then starts once more by descent ({@link #descendFrom}). Returns SINGLE, SPLIT, MERGED, THREE or FAILED.
     * A slot takes the root of lower Gibbs energy, so near a boiling line the vapour's slot can fall on the liquid root and no
     * slot is left for the vapour: where the system failed and its audit's trial stands on the vapour root, it is solved once
     * more from the seeds with the first slot held on that root (fault 19 of batch 2026-12-23-test-world-hydroprocessing: steam
     * with 1e-9 of oil at its dew point). Both flags are set anew here, whatever the call before left.
     */
    int threeSlot(double t, TangentPlaneStability.Result feed, Feed material, Workspace w) {
        w.slots.vapourHeld = false;
        w.slots.vapourLost = false;
        int answer = slotSystem(t, feed, material, w);
        if (answer != FAILED || !w.slots.vapourLost) return answer;
        w.slots.vapourHeld = true;
        answer = slotSystem(t, feed, material, w);
        w.slots.vapourHeld = false;
        return answer;
    }
    private int slotSystem(double t, TangentPlaneStability.Result feed, Feed material, Workspace w) {
        Slots s = w.slots;
        int n = count;
        kernel.wilsonK(t, w.pressure, w.k);
        int seedPolar = cubicWater >= 0 && material.amounts[cubicWater] > 0.0 ? cubicWater : -1;
        if (seedPolar < 0) {
            for (int a = 0; a < material.presentCount; a++) {
                int i = material.present[a];
                if (polar[i] && (seedPolar < 0 || material.z[i] > material.z[seedPolar])) seedPolar = i;
            }
        }
        boolean nonPolar = false;
        for (int a = 0; a < material.presentCount; a++) nonPolar |= !polar[material.present[a]];
        for (int k = 0; k < SLOT_COUNT; k++) {
            Arrays.fill(s.composition[k], 0.0);
            double sum = 0.0;
            for (int a = 0; a < material.presentCount; a++) {
                int i = material.present[a];
                // The first liquid is Wilson's liquid of the non-polar compounds, the polar ones at a trace, by the rule the
                // stability test's liquid trial follows for water (TangentPlaneStability.SEED_TRACE; W3b step 1c: Wilson's
                // liquid of the whole feed was water-rich like the second seed, so the oil-rich liquid was never seeded and the
                // ternary at its bubble point converged to a vapour and the aqueous liquid first, then failed its audit, 783
                // kernel evaluations instead of 515). Without a non-polar compound, Wilson's liquid of the whole feed.
                double liquid = material.z[i] / w.k[i];
                if (k == 1 && nonPolar && polar[i]) liquid *= TangentPlaneStability.SEED_TRACE;
                double value = k == 0 ? material.z[i] * w.k[i] : k == 1 ? liquid : i == seedPolar ? 1.0 : TangentPlaneStability.SEED_TRACE * material.z[i];
                s.composition[k][i] = value;
                sum += value;
            }
            for (int a = 0; a < material.presentCount; a++) s.composition[k][material.present[a]] /= sum;
            System.arraycopy(s.composition[k], 0, s.accepted[k], 0, n);
            s.watched[k] = true;
            s.absentSteps[k] = 0;
            s.beta[k] = 1.0 / SLOT_COUNT;
            evaluateSlot(t, k, s.composition[k], w);
        }
        Arrays.fill(s.reseeded, false);
        w.tieLine = Double.NaN;
        w.seedDistance = Double.NaN;
        // d_i of the feed on its stability root: the Newton finish's reference.
        kernel.evaluate(t, w.pressure, material.z, feed.feedRoot(), w.mixture, w.valueFirst);
        w.kernelEvaluations++;
        for (int a = 0; a < material.presentCount; a++) {
            int i = material.present[a];
            w.reference[i] = DeterministicMath.log(material.z[i]) + w.valueFirst.logFugacityCoefficient(i);
        }
        // The phases present at the last reseed, -1 once its gain is judged.
        int phasesBefore = -1;
        boolean descended = false;
        while (true) {
            if (!descended && !slotSubstitution(t, material, w)) return FAILED;
            descended = false;
            if (slotsPresent(s) == SLOT_COUNT) joinDuplicate(material, w);
            int present = slotsPresent(s);
            // The audit: every present product against the stability test.
            int reseed = -1, unstable = -1;
            double[] trial = null;
            Root trialRoot = null;
            TangentPlaneStability.Verdict worst = TangentPlaneStability.Verdict.STABLE;
            w.productDistance = Double.POSITIVE_INFINITY;
            boolean first = true;
            // A product proved unstable gives the trial to start again from: the others would add nothing to it.
            for (int k = 0; k < SLOT_COUNT && worst != TangentPlaneStability.Verdict.UNSTABLE; k++) {
                if (!s.present[k]) continue;
                int others = 0;
                for (int o = 0; o < SLOT_COUNT; o++) if (o != k && s.present[o]) s.sisters[others++] = s.moles[o];
                TangentPlaneStability.Result check = dryCore.productStability(t, s.moles[k], s.sisters, others, first, material, w);
                first = false;
                w.productDistance = Math.min(w.productDistance, check.minimumTangentPlaneDistance());
                if (check.verdict() != TangentPlaneStability.Verdict.STABLE) {
                    if (worst != TangentPlaneStability.Verdict.UNSTABLE) worst = check.verdict();
                    if (trial == null && check.verdict() == TangentPlaneStability.Verdict.UNSTABLE) {
                        trial = check.trialComposition();
                        trialRoot = check.trialRoot();
                        unstable = k;
                    }
                }
            }
            if (worst == TangentPlaneStability.Verdict.STABLE) return slotOutcome(t, present, material, w);
            s.vapourLost |= trialRoot == Root.VAPOR;
            // The audit asked for a phase and its reseed gained none.
            boolean gainedNone = present <= phasesBefore;
            phasesBefore = -1;
            if (gainedNone && trial != null && descendFrom(t, unstable, trial, trialRoot, material, w)) {
                descended = true;
                continue;
            }
            if (trial != null) {
                for (int k = trialRoot == Root.VAPOR ? 0 : 1; k < SLOT_COUNT && reseed < 0; k++) if (!s.present[k] && !s.reseeded[k]) reseed = k;
                for (int k = 0; k < SLOT_COUNT && reseed < 0; k++) if (!s.present[k] && !s.reseeded[k]) reseed = k;
            }
            if (reseed < 0) {
                w.failure = (worst == TangentPlaneStability.Verdict.UNSTABLE ? EquilibriumResult.UNSTABLE_PRODUCT
                        : EquilibriumResult.UNRESOLVED_PRODUCT) + ": a product of the three-slot system is not stable ("
                        + present + " phases present" + (s.reseeded[0] || s.reseeded[1] || s.reseeded[2] ? ", after a reseed" : "") + ")";
                w.failureKind = worst == TangentPlaneStability.Verdict.UNSTABLE ? FailureKind.UNSTABLE_PRODUCT : FailureKind.UNRESOLVED_PRODUCT;
                return FAILED;
            }
            s.reseeded[reseed] = true;
            phasesBefore = present;
            System.arraycopy(trial, 0, s.composition[reseed], 0, n);
            System.arraycopy(trial, 0, s.accepted[reseed], 0, n);
            s.watched[reseed] = true;
            s.absentSteps[reseed] = 0;
            s.beta[reseed] = 0.0;
            evaluateSlot(t, reseed, s.composition[reseed], w);
        }
    }

    /**
     * Starts the phase {@code trial} beside the product of slot {@code from}, which the audit proved unstable, in an absent slot, by
     * descent: an amount of the trial leaves the product, half of the largest it can give and halved until the Gibbs energy lies below the audited
     * products', and the Newton finish goes on from there. Every step of it lowers the Gibbs energy, so it cannot return to the refused products. False where no
     * amount of {@link #DESCENT_HALVINGS} halvings lies below or the finish does not converge: the slots' compositions and fractions are then as the substitution
     * left them, and the mole numbers the finish may have moved are read by nothing before {@link #slotMoles} sets them anew from the feed.
     */
    private boolean descendFrom(double t, int from, double[] trial, Root trialRoot, Feed material, Workspace w) {
        Slots s = w.slots;
        int slot = -1;
        for (int k = trialRoot == Root.VAPOR ? 0 : 1; k < SLOT_COUNT && slot < 0; k++) if (!s.present[k]) slot = k;
        if (slot < 0 && !s.present[0]) slot = 0;
        if (slot < 0) return false;
        double most = Double.POSITIVE_INFINITY;
        for (int a = 0; a < material.presentCount; a++) {
            int i = material.present[a];
            if (trial[i] > 0.0) most = Math.min(most, s.moles[from][i] / trial[i]);
        }
        double audited = slotGibbs(t, s.moles, material, w);
        s.present[slot] = true;
        boolean below = false;
        double amount = 0.5 * most;
        for (int halving = 0; halving <= DESCENT_HALVINGS && !below; halving++, amount *= 0.5) {
            for (int k = 0; k < SLOT_COUNT; k++) System.arraycopy(s.moles[k], 0, s.trialMoles[k], 0, count);
            for (int a = 0; a < material.presentCount; a++) {
                int i = material.present[a];
                s.trialMoles[slot][i] = amount * trial[i];
                s.trialMoles[from][i] -= amount * trial[i];
            }
            try {
                below = slotGibbs(t, s.trialMoles, material, w) < audited;
            } catch (IllegalArgumentException | IllegalStateException refused) {
                // A rejected trial amount, as in the Newton finish.
            }
        }
        if (below) {
            for (int k = 0; k < SLOT_COUNT; k++) System.arraycopy(s.trialMoles[k], 0, s.moles[k], 0, count);
            if (slotNewton(t, material, DESCENT_GIBBS_SCALE, w)) {
                s.watched[slot] = true;
                s.absentSteps[slot] = 0;
                return true;
            }
        }
        s.present[slot] = false;
        return false;
    }

    /** ln phi of slot {@code k} at {@code composition} on its lower-Gibbs root; a refused trial is halved toward the last accepted one. */
    private void evaluateSlot(double t, int k, double[] composition, Workspace w) {
        Slots s = w.slots;
        Root preferred = k == 0 ? Root.VAPOR : Root.LIQUID;
        for (int halving = 0; ; halving++) {
            try {
                if (k == 0 && s.vapourHeld) {
                    kernel.evaluate(t, w.pressure, composition, Root.VAPOR, w.mixture, w.valueFirst);
                    w.kernelEvaluations++;
                    for (int i = 0; i < count; i++) s.logPhi[k][i] = w.valueFirst.logFugacityCoefficient(i);
                    s.root[k] = Root.VAPOR;
                    s.compressibility[k] = w.valueFirst.compressibility();
                    System.arraycopy(composition, 0, s.accepted[k], 0, count);
                    return;
                }
                s.root[k] = twoPhase.lowerGibbsRoot(t, composition, preferred, s.logPhi[k], w);
                s.compressibility[k] = w.chosen.compressibility();
                System.arraycopy(composition, 0, s.accepted[k], 0, count);
                return;
            } catch (IllegalArgumentException | IllegalStateException refused) {
                // D3: the Huron-Vidal attraction can turn negative for a trial composition: a rejected trial, never a hold.
                if (halving >= REFUSED_HALVINGS) throw refused;
                for (int i = 0; i < count; i++) composition[i] = 0.5 * (composition[i] + s.accepted[k][i]);
            }
        }
    }

    /**
     * Substitution on the stacked {@code ln phi} of the watched slots until no entry moves by {@link Settings#lnKTolerance()},
     * then the mole numbers ({@code s.moles}) and presence; the Newton finish where substitution is slow. False with
     * {@code failure} when neither converges.
     */
    private boolean slotSubstitution(double t, Feed material, Workspace w) {
        Slots s = w.slots;
        boolean hasPrevious = false, newtonTried = false, swings = false;
        int plainSteps = 0, steps = 0;
        w.lambda = 0.0;
        while (true) {
            slotFractions(material, w);
            // Presence of the step: watched slots with a positive fraction; a duplicate of a lower slot is dropped.
            for (int k = 0; k < SLOT_COUNT; k++) s.present[k] = s.watched[k] && s.beta[k] > 0.0;
            if (dropDuplicates(material, w)) {
                hasPrevious = false;
                continue;
            }
            for (int k = 0; k < SLOT_COUNT; k++) {
                if (!s.watched[k] || s.present[k]) {
                    s.absentSteps[k] = 0;
                    continue;
                }
                s.absentSteps[k] = s.sums[k] < WATCH_SUM ? s.absentSteps[k] + 1 : 0;
                if (s.absentSteps[k] >= WATCH_STEPS) {
                    s.watched[k] = false;
                    hasPrevious = false;
                }
            }
            double change = 0.0;
            for (int k = 0; k < SLOT_COUNT; k++) {
                if (!s.watched[k]) continue;
                for (int a = 0; a < material.presentCount; a++) {
                    int i = material.present[a];
                    w.trial[i] = s.unnormalised[k][i] / s.sums[k];
                }
                for (int i = 0; i < count; i++) if (material.amounts[i] == 0.0) w.trial[i] = 0.0;
                System.arraycopy(w.trial, 0, s.composition[k], 0, count);
                double[] previous = s.newLogPhi[k];
                System.arraycopy(s.logPhi[k], 0, previous, 0, count);
                evaluateSlot(t, k, s.composition[k], w);
                for (int a = 0; a < material.presentCount; a++) {
                    int i = material.present[a];
                    double d = s.logPhi[k][i] - previous[i];
                    s.delta[k * count + i] = d;
                    change = Math.max(change, Math.abs(d));
                }
            }
            w.iterations++;
            steps++;
            w.lastChange = change;
            if (change < settings.lnKTolerance() && s.fractionsConverged) break;
            // After the Newton finish the largest entry can keep moving by rounding in a phase that holds next to nothing: the
            // entries count by the share of their phase.
            if (newtonTried && s.fractionsConverged) {
                double weighed = 0.0, largest = 0.0;
                for (int k = 0; k < SLOT_COUNT; k++) {
                    if (!s.present[k]) continue;
                    double most = 0.0;
                    for (int a = 0; a < material.presentCount; a++) most = Math.max(most, Math.abs(s.delta[k * count + material.present[a]]));
                    weighed += s.beta[k] * most;
                    largest = Math.max(largest, most);
                }
                if (weighed < settings.lnKTolerance() && largest <= SETTLED_LN_PHI) break;
            }
            if (!Double.isFinite(change)) {
                w.failure = "the three-slot substitution met a non-finite ln phi";
                w.failureKind = FailureKind.FLASH;
                return false;
            }
            if (steps >= settings.maximumIterations()) {
                w.failure = "no convergence of the three-slot system in " + steps + " substitution iterations (max |d ln phi| " + change + ")";
                w.failureKind = FailureKind.FLASH;
                return false;
            }
            plainSteps++;
            boolean extrapolated = false;
            if (hasPrevious && (plainSteps >= settings.accelerationCycle() || swings)) {
                double numerator = 0.0, denominator = 0.0;
                for (int k = 0; k < SLOT_COUNT; k++) {
                    if (!s.watched[k]) continue;
                    for (int a = 0; a < material.presentCount; a++) {
                        int v = k * count + material.present[a];
                        numerator += s.delta[v] * s.delta[v];
                        denominator += s.previousDelta[v] * s.delta[v];
                    }
                }
                double lambda = numerator / denominator;
                w.lambda = lambda;
                swings |= SubstitutionAcceleration.undoes(lambda);
                if (SubstitutionAcceleration.admissible(lambda) || SubstitutionAcceleration.undoes(lambda)) {
                    double factor = SubstitutionAcceleration.factor(lambda);
                    double scale = SubstitutionAcceleration.scale(change, factor);
                    for (int k = 0; k < SLOT_COUNT; k++) {
                        if (!s.watched[k]) continue;
                        for (int a = 0; a < material.presentCount; a++) {
                            int i = material.present[a];
                            s.logPhi[k][i] += s.delta[k * count + i] * factor * scale;
                        }
                    }
                    extrapolated = true;
                    w.extrapolations++;
                }
                plainSteps = 0;
            }
            if (extrapolated) {
                hasPrevious = false;
            } else {
                double[] swap = s.previousDelta;
                s.previousDelta = s.delta;
                s.delta = swap;
                hasPrevious = true;
            }
            if (!newtonTried && slotsPresent(s) >= 2 && (steps >= settings.substitutionLimit()
                    || steps >= SLOW_SUBSTITUTION_STEPS && w.lambda > SLOW_EIGENVALUE)) {
                newtonTried = true;
                slotMoles(material, w);
                if (slotNewton(t, material, 0.0, w)) return true;
                hasPrevious = false;
            }
        }
        slotFractions(material, w);
        for (int k = 0; k < SLOT_COUNT; k++) s.present[k] = s.watched[k] && s.beta[k] > 0.0;
        dropDuplicates(material, w);
        slotMoles(material, w);
        return true;
    }

    private static int slotsPresent(Slots s) {
        int present = 0;
        for (int k = 0; k < SLOT_COUNT; k++) if (s.present[k]) present++;
        return present;
    }

    /**
     * Drops one of two watched slots that are one phase ({@link FluidTpEquilibrium#onePhase}): taken twice, it leaves Q's
     * Hessian singular. The present one (the lower where both are) stays and takes both fractions. One root is judged by the
     * compressibility factors the evaluations took, never by the requested label: where the
     * cubic has one root a vapour slot and a liquid slot evaluate the same phase (W3b step 1c: CO2 over water at 25 C with
     * an oil-rich seed kept the gas twice, a tie line of zero).
     */
    private boolean dropDuplicates(Feed material, Workspace w) {
        Slots s = w.slots;
        for (int k = 0; k < SLOT_COUNT; k++) {
            if (!s.watched[k]) continue;
            for (int l = k + 1; l < SLOT_COUNT; l++) {
                if (!s.watched[l]) continue;
                if (onePhase(k, l, material, s)) {
                    int kept = s.present[l] && !s.present[k] ? l : k, dropped = kept == k ? l : k;
                    s.watched[dropped] = false;
                    s.present[dropped] = false;
                    s.beta[kept] += s.beta[dropped];
                    s.beta[dropped] = 0.0;
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Of three final products two that are one phase are joined, their amounts added. The substitution drops such a pair as it goes, but the Newton
     * finish can start from two liquids apart and end with both on one composition; its equations hold there at any share of the two, so the share
     * it returned was arbitrary (batch 2026-12-25-amine-absorption, A1: 76 wt% methyldiethanolamine with gas, one liquid as 855 and 7 350 mol). Two
     * products that are one are {@link #slotOutcome}'s merged split.
     */
    private void joinDuplicate(Feed material, Workspace w) {
        Slots s = w.slots;
        for (int k = 0; k < SLOT_COUNT; k++) {
            for (int l = k + 1; l < SLOT_COUNT; l++) {
                if (!onePhase(k, l, material, s)) continue;
                for (int i = 0; i < count; i++) {
                    s.moles[k][i] += s.moles[l][i];
                    s.moles[l][i] = 0.0;
                }
                s.beta[k] += s.beta[l];
                s.beta[l] = 0.0;
                s.watched[l] = false;
                s.present[l] = false;
                return;
            }
        }
    }

    private static boolean onePhase(int k, int l, Feed material, Slots s) {
        return FluidTpEquilibrium.onePhase(s.composition[k], 1.0, s.compressibility[k], s.composition[l], 1.0, s.compressibility[l], material.z, 1.0);
    }

    /**
     * Michelsen's multiphase Rachford-Rice for the slots' current {@code ln phi}: the minimum of the convex {@code Q(beta)}
     * over the watched slots, {@code beta >= 0}, by Newton on the free set (a fraction above zero, or its gradient
     * negative), a fraction-to-zero cap and an Armijo search on Q. Fills {@code beta}, the unnormalised
     * {@code x_ik = z_i c_ik / E_i} ({@code c_ik = exp(m_i - ln phi_ik)}, {@code m_i} the smallest ln phi of component i) and
     * their sums.
     */
    private void slotFractions(Feed material, Workspace w) {
        Slots s = w.slots;
        for (int a = 0; a < material.presentCount; a++) {
            int i = material.present[a];
            double least = Double.POSITIVE_INFINITY;
            for (int k = 0; k < SLOT_COUNT; k++) if (s.watched[k]) least = Math.min(least, s.logPhi[k][i]);
            for (int k = 0; k < SLOT_COUNT; k++) s.c[k * count + i] = s.watched[k] ? DeterministicMath.exp(least - s.logPhi[k][i]) : 0.0;
        }
        double total = 0.0;
        for (int k = 0; k < SLOT_COUNT; k++) {
            if (!s.watched[k]) s.beta[k] = 0.0;
            total += s.beta[k];
        }
        if (!(total > 0.0)) for (int k = 0; k < SLOT_COUNT; k++) if (s.watched[k]) s.beta[k] = 1.0;
        double q = slotObjective(s.beta, material, w);
        s.fractionsConverged = false;
        for (int iteration = 0; iteration < RACHFORD_RICE_SLOTS_ITERATIONS; iteration++) {
            w.rachfordRiceSteps++;
            // E_i, the gradient 1 - sum_i z_i c_ik / E_i and the Hessian sum_i z_i c_ik c_il / E_i^2.
            Arrays.fill(s.rrGradient, 1.0);
            Arrays.fill(s.rrHessian, 0.0);
            for (int a = 0; a < material.presentCount; a++) {
                int i = material.present[a];
                double e = 0.0;
                for (int k = 0; k < SLOT_COUNT; k++) e += s.beta[k] * s.c[k * count + i];
                for (int k = 0; k < SLOT_COUNT; k++) {
                    if (!s.watched[k]) continue;
                    double ck = material.z[i] * s.c[k * count + i] / e;
                    s.rrGradient[k] -= ck;
                    for (int l = 0; l <= k; l++) if (s.watched[l]) s.rrHessian[k * SLOT_COUNT + l] += ck * s.c[l * count + i] / e;
                }
            }
            int free = 0;
            boolean done = true;
            for (int k = 0; k < SLOT_COUNT; k++) {
                if (!s.watched[k]) continue;
                boolean isFree = s.beta[k] > 0.0 || s.rrGradient[k] < 0.0;
                if (isFree) {
                    s.freeSlots[free++] = k;
                    if (Math.abs(s.rrGradient[k]) > SLOT_FRACTION_TOLERANCE) done = false;
                }
            }
            if (done) {
                s.fractionsConverged = true;
                break;
            }
            // The Newton step on the free set. A slot at zero whose own row of the step points below zero is absent for
            // this step (section 12 of the W3b plan): it leaves the free set and the step is solved again on the rest. A
            // zero-length step blocked by such a slot would leave every fraction where it is (the wet crude at 393 K, 5 bar
            // held 1000 substitution iterations so).
            boolean factored = false;
            while (true) {
                for (int a = 0; a < free; a++) {
                    for (int b = 0; b <= a; b++) {
                        int k = s.freeSlots[a], l = s.freeSlots[b];
                        s.rrMatrix[a * free + b] = k >= l ? s.rrHessian[k * SLOT_COUNT + l] : s.rrHessian[l * SLOT_COUNT + k];
                    }
                    s.rrStep[a] = -s.rrGradient[s.freeSlots[a]];
                }
                factored = false;
                for (int attempt = 0; attempt < 14 && !factored; attempt++) {
                    double mu = SHIFTS_FROM_1E13[attempt];
                    factored = SmallDenseSolve.factorShifted(s.rrMatrix, free, mu, s.rrFactor);
                }
                // A held vapour slot can stand beside a phase of next to nothing, the matrix' entries many orders apart: scaled to a unit diagonal.
                boolean scaled = !factored && s.vapourHeld;
                if (scaled) {
                    for (int a = 0; a < free; a++) s.rrScale[a] = 1.0 / Math.sqrt(s.rrMatrix[a * free + a]);
                    for (int a = 0; a < free; a++) {
                        for (int b = 0; b <= a; b++) s.rrMatrix[a * free + b] *= s.rrScale[a] * s.rrScale[b];
                        s.rrStep[a] *= s.rrScale[a];
                    }
                    for (int attempt = 0; attempt < 14 && !factored; attempt++) factored = SmallDenseSolve.factorShifted(s.rrMatrix, free, SHIFTS_FROM_1E13[attempt], s.rrFactor);
                }
                if (!factored) break;
                SmallDenseSolve.solveCholesky(s.rrFactor, free, s.rrStep);
                if (scaled) for (int a = 0; a < free; a++) s.rrStep[a] *= s.rrScale[a];
                int kept = 0;
                for (int a = 0; a < free; a++) if (s.beta[s.freeSlots[a]] > 0.0 || s.rrStep[a] >= 0.0) s.freeSlots[kept++] = s.freeSlots[a];
                if (kept == free || kept == 0) break;
                free = kept;
            }
            if (!factored) break;
            double length = 1.0, slope = 0.0;
            int blocking = -1;
            for (int a = 0; a < free; a++) {
                int k = s.freeSlots[a];
                slope += s.rrGradient[k] * s.rrStep[a];
                if (s.rrStep[a] < 0.0 && s.beta[k] + length * s.rrStep[a] < 0.0) {
                    length = s.beta[k] / -s.rrStep[a];
                    blocking = k;
                }
            }
            boolean accepted = false;
            for (int halving = 0; halving <= NEWTON_HALVINGS; halving++, length *= 0.5, blocking = -1) {
                Arrays.fill(s.trialBeta, 0.0);
                for (int k = 0; k < SLOT_COUNT; k++) s.trialBeta[k] = s.beta[k];
                for (int a = 0; a < free; a++) {
                    int k = s.freeSlots[a];
                    s.trialBeta[k] = k == blocking ? 0.0 : Math.max(0.0, s.beta[k] + length * s.rrStep[a]);
                }
                double next = slotObjective(s.trialBeta, material, w);
                if (next <= q + ARMIJO * length * slope + 1.0e-15 * Math.abs(q)) {
                    q = next;
                    System.arraycopy(s.trialBeta, 0, s.beta, 0, SLOT_COUNT);
                    accepted = true;
                    break;
                }
            }
            if (!accepted) break;
        }
        for (int k = 0; k < SLOT_COUNT; k++) {
            s.sums[k] = 0.0;
            Arrays.fill(s.unnormalised[k], 0.0);
        }
        for (int a = 0; a < material.presentCount; a++) {
            int i = material.present[a];
            double e = 0.0;
            for (int k = 0; k < SLOT_COUNT; k++) e += s.beta[k] * s.c[k * count + i];
            for (int k = 0; k < SLOT_COUNT; k++) {
                if (!s.watched[k]) continue;
                double x = material.z[i] * s.c[k * count + i] / e;
                s.unnormalised[k][i] = x;
                s.sums[k] += x;
            }
        }
    }

    /** {@code Q(beta) = sum_k beta_k - sum_i z_i ln E_i}; +infinity where an E_i is not positive. */
    private double slotObjective(double[] beta, Feed material, Workspace w) {
        Slots s = w.slots;
        double q = 0.0;
        for (int k = 0; k < SLOT_COUNT; k++) q += beta[k];
        for (int a = 0; a < material.presentCount; a++) {
            int i = material.present[a];
            double e = 0.0;
            for (int k = 0; k < SLOT_COUNT; k++) e += beta[k] * s.c[k * count + i];
            if (!(e > 0.0)) return Double.POSITIVE_INFINITY;
            q -= material.z[i] * DeterministicMath.log(e);
        }
        return q;
    }

    /** The present slots' mole numbers per mole of feed, {@code beta_k x_ik}, each component summing to its {@code z_i}. */
    private void slotMoles(Feed material, Workspace w) {
        Slots s = w.slots;
        for (int k = 0; k < SLOT_COUNT; k++) Arrays.fill(s.moles[k], 0.0);
        for (int a = 0; a < material.presentCount; a++) {
            int i = material.present[a];
            double e = 0.0;
            for (int k = 0; k < SLOT_COUNT; k++) if (s.present[k]) e += s.beta[k] * s.c[k * count + i];
            for (int k = 0; k < SLOT_COUNT; k++) if (s.present[k]) s.moles[k][i] = material.z[i] * s.beta[k] * s.c[k * count + i] / e;
        }
    }

    /**
     * The Newton finish over the present slots (two or three): the Gibbs energy over the mole numbers of every present
     * slot but the largest (the reference, by difference), gradient {@code mu_ik - mu_iR}, Hessian
     * {@code delta_kl M^k + M^R} with {@code M^k_ij = delta_ij/n_ik + (Phi^k_ij - 1)/N_k}, Jacobi-scaled and shifted until
     * Cholesky succeeds, the step cut so no amount shrinks below a tenth of itself, an Armijo search on {@code Delta G/RT}.
     * Converged at {@code max |g| <} {@link FluidTpEquilibrium#FUGACITY_TOLERANCE}; the slots' compositions and {@code ln phi} follow.
     *
     * @param leastGibbsScale the least magnitude the search's rounding allowance is taken of, 0 for the Gibbs sum's own
     */
    private boolean slotNewton(double t, Feed material, double leastGibbsScale, Workspace w) {
        Slots s = w.slots;
        int q = 0, reference = -1;
        double largest = -1.0;
        for (int k = 0; k < SLOT_COUNT; k++) {
            if (!s.present[k]) continue;
            double total = 0.0;
            for (int a = 0; a < material.presentCount; a++) total += s.moles[k][material.present[a]];
            if (total > largest) {
                largest = total;
                reference = k;
            }
        }
        for (int k = 0; k < SLOT_COUNT; k++) if (s.present[k] && k != reference) s.others[q++] = k;
        int m = material.presentCount, dimension = q * m;
        double gibbs = slotGibbs(t, s.moles, material, w);
        if (!Double.isFinite(gibbs)) return false;
        for (int iteration = 0; ; iteration++) {
            for (int k = 0; k < SLOT_COUNT; k++) {
                if (!s.present[k]) continue;
                try {
                    twoPhase.differentiatePhase(t, s.moles[k], k == 0, s.derivatives[k], w);
                } catch (IllegalStateException | IllegalArgumentException coalescing) {
                    return false;
                }
                s.totals[k] = 0.0;
                for (int a = 0; a < m; a++) s.totals[k] += s.moles[k][material.present[a]];
            }
            double worst = 0.0;
            for (int c = 0; c < q; c++) {
                int k = s.others[c];
                for (int a = 0; a < m; a++) {
                    int i = material.present[a];
                    double g = DeterministicMath.log(s.moles[k][i] / s.totals[k]) + s.derivatives[k].evaluation().logFugacityCoefficient(i)
                            - DeterministicMath.log(s.moles[reference][i] / s.totals[reference])
                            - s.derivatives[reference].evaluation().logFugacityCoefficient(i);
                    s.newtonGradient[c * m + a] = g;
                    worst = Math.max(worst, Math.abs(g));
                }
            }
            w.lastChange = worst;
            if (worst < FUGACITY_TOLERANCE) break;
            if (!Double.isFinite(worst) || iteration >= settings.maximumNewtonIterations()) return false;
            for (int c = 0; c < q; c++) {
                int k = s.others[c];
                for (int a = 0; a < m; a++) {
                    for (int d = 0; d <= c; d++) {
                        int l = s.others[d];
                        for (int b = 0; b < m && (d < c || b <= a); b++) {
                            double entry = slotCurvature(s, reference, a, b, material);
                            if (k == l) entry += slotCurvature(s, k, a, b, material);
                            s.newtonHessian[(c * m + a) * dimension + d * m + b] = entry;
                        }
                    }
                }
            }
            for (int v = 0; v < dimension; v++) s.newtonScale[v] = 1.0 / Math.sqrt(s.newtonHessian[v * dimension + v]);
            for (int v = 0; v < dimension; v++) {
                for (int u = 0; u <= v; u++) s.newtonHessian[v * dimension + u] *= s.newtonScale[v] * s.newtonScale[u];
                s.newtonStep[v] = -s.newtonScale[v] * s.newtonGradient[v];
            }
            boolean factored = false;
            for (int attempt = 0; attempt < 14 && !factored; attempt++) {
                double mu = SHIFTS_FROM_1E8[attempt];
                factored = SmallDenseSolve.factorShifted(s.newtonHessian, dimension, mu, s.newtonFactor);
            }
            if (!factored) return false;
            SmallDenseSolve.solveCholesky(s.newtonFactor, dimension, s.newtonStep);
            double slope = 0.0, length = 1.0;
            for (int v = 0; v < dimension; v++) {
                s.newtonStep[v] *= s.newtonScale[v];
                slope += s.newtonGradient[v] * s.newtonStep[v];
            }
            for (int a = 0; a < m; a++) {
                int i = material.present[a];
                double moved = 0.0;
                for (int c = 0; c < q; c++) {
                    double d = s.newtonStep[c * m + a];
                    moved += d;
                    if (d < 0.0) length = Math.min(length, FRACTION_TO_BOUNDARY * s.moles[s.others[c]][i] / -d);
                }
                if (moved > 0.0) length = Math.min(length, FRACTION_TO_BOUNDARY * s.moles[reference][i] / moved);
            }
            boolean accepted = false;
            for (int halving = 0; halving <= NEWTON_HALVINGS; halving++, length *= 0.5) {
                for (int k = 0; k < SLOT_COUNT; k++) System.arraycopy(s.moles[k], 0, s.trialMoles[k], 0, count);
                for (int a = 0; a < m; a++) {
                    int i = material.present[a];
                    for (int c = 0; c < q; c++) {
                        double d = length * s.newtonStep[c * m + a];
                        s.trialMoles[s.others[c]][i] += d;
                        s.trialMoles[reference][i] -= d;
                    }
                }
                double next;
                try {
                    next = slotGibbs(t, s.trialMoles, material, w);
                } catch (IllegalArgumentException | IllegalStateException refused) {
                    continue;
                }
                if (next <= gibbs + ARMIJO * length * slope + GIBBS_ROUNDOFF * Math.max(leastGibbsScale, w.gibbsScale)) {
                    gibbs = next;
                    accepted = true;
                    break;
                }
            }
            if (!accepted) return false;
            for (int k = 0; k < SLOT_COUNT; k++) System.arraycopy(s.trialMoles[k], 0, s.moles[k], 0, count);
            w.newtonIterations++;
        }
        // The slots follow the converged mole numbers.
        for (int k = 0; k < SLOT_COUNT; k++) {
            if (!s.present[k]) continue;
            for (int i = 0; i < count; i++) s.composition[k][i] = s.moles[k][i] / s.totals[k];
            s.beta[k] = s.totals[k];
            evaluateSlot(t, k, s.composition[k], w);
        }
        return true;
    }

    /** {@code M^k_ab = delta_ab / n_ak + (Phi^k_ab - 1) / N_k} of slot k, symmetrised, over present components a and b. */
    private static double slotCurvature(Slots s, int k, int a, int b, Feed material) {
        int i = material.present[a], j = material.present[b];
        double phi = 0.5 * (s.derivatives[k].dLogPhiDnRowView(i)[j] + s.derivatives[k].dLogPhiDnRowView(j)[i]);
        return (a == b ? 1.0 / s.moles[k][i] : 0.0) + (phi - 1.0) / s.totals[k];
    }

    /** {@code Delta G/RT} of the present slots' mole numbers against the feed's tangent plane; the magnitude in gibbsScale. */
    private double slotGibbs(double t, double[][] moles, Feed material, Workspace w) {
        Slots s = w.slots;
        double sum = 0.0, magnitude = 0.0;
        for (int k = 0; k < SLOT_COUNT; k++) {
            if (!s.present[k]) continue;
            double total = 0.0;
            for (int a = 0; a < material.presentCount; a++) total += moles[k][material.present[a]];
            Arrays.fill(w.x, 0.0);
            for (int a = 0; a < material.presentCount; a++) w.x[material.present[a]] = moles[k][material.present[a]] / total;
            twoPhase.lowerGibbsRoot(t, w.x, k == 0 ? Root.VAPOR : Root.LIQUID, w.liquidLogPhi, w);
            for (int a = 0; a < material.presentCount; a++) {
                int i = material.present[a];
                double term = DeterministicMath.log(w.x[i]) + w.liquidLogPhi[i];
                sum += moles[k][i] * (term - w.reference[i]);
                magnitude += moles[k][i] * (Math.abs(term) + Math.abs(w.reference[i]));
            }
        }
        w.gibbsScale = magnitude;
        if (!Double.isFinite(sum)) throw new ThermoRefusal("Non-finite Gibbs energy of a trial three-slot split");
        return sum;
    }

    /**
     * The converged slots as the core's outcome: one present slot is the feed (SINGLE on its root); two fill the two-slot
     * workspace (the denser the liquid) for {@link DryCore#twoPhaseResult}, merged where the split is below the model's
     * resolution; three are THREE for {@link DryCore#threePhaseResult}. Each component's amounts: every share but the largest by
     * its own mole number, the largest by difference, so each component conserves to rounding. A component too scarce for a
     * mole number in any slot is whole in the first.
     */
    private int slotOutcome(double t, int present, Feed material, Workspace w) {
        Slots s = w.slots;
        for (int k = 0; k < SLOT_COUNT; k++) Arrays.fill(s.amounts[k], 0.0);
        for (int a = 0; a < material.presentCount; a++) {
            int i = material.present[a];
            double sum = 0.0;
            int major = -1;
            for (int k = 0; k < SLOT_COUNT; k++) {
                if (!s.present[k]) continue;
                sum += s.moles[k][i];
                if (major < 0 || s.moles[k][i] > s.moles[major][i]) major = k;
            }
            double rest = material.amounts[i];
            for (int k = 0; k < SLOT_COUNT; k++) {
                if (!s.present[k] || k == major) continue;
                s.amounts[k][i] = Math.min(rest, material.amounts[i] * TwoPhaseFlash.share(s.moles[k][i], sum));
                rest -= s.amounts[k][i];
            }
            s.amounts[major][i] = rest;
        }
        if (present == 1) {
            for (int k = 0; k < SLOT_COUNT; k++) if (s.present[k]) w.singleRoot = s.root[k];
            return SINGLE;
        }
        // Tie lines between the present slots; the shortest decides the band.
        double shortest = Double.POSITIVE_INFINITY;
        for (int k = 0; k < SLOT_COUNT; k++) {
            for (int l = k + 1; l < SLOT_COUNT; l++) {
                if (!s.present[k] || !s.present[l]) continue;
                double tie = 0.0;
                for (int a = 0; a < material.presentCount; a++) {
                    int i = material.present[a];
                    if (s.composition[k][i] == 0.0 && s.composition[l][i] == 0.0) continue;
                    double d = DeterministicMath.log(s.composition[k][i]) - DeterministicMath.log(s.composition[l][i]);
                    tie += material.z[i] * d * d;
                }
                shortest = Math.min(shortest, tie);
            }
        }
        w.tieLine = shortest;
        for (int k = 0; k < SLOT_COUNT; k++) {
            if (!s.present[k]) continue;
            kernel.evaluate(t, w.pressure, s.amounts[k], s.root[k], w.mixture, w.first);
            w.kernelEvaluations++;
            s.dense[k] = PhaseIdentification.denseLiquidLike(w.first, t, w.pressure);
            evaluator.evaluate(t, w.pressure, s.amounts[k], s.root[k], w.phases, s.states[k]);
            w.kernelEvaluations++;
        }
        if (present == 3) return THREE;
        int first = -1, second = -1;
        for (int k = 0; k < SLOT_COUNT; k++) {
            if (!s.present[k]) continue;
            if (first < 0) first = k; else second = k;
        }
        boolean firstDenser = s.states[first].molarVolume() < s.states[second].molarVolume();
        int liquid = firstDenser ? first : second, vapour = firstDenser ? second : first;
        System.arraycopy(s.amounts[liquid], 0, w.liquidAmounts, 0, count);
        System.arraycopy(s.amounts[vapour], 0, w.vaporAmounts, 0, count);
        w.liquidProductDenseLiquidLike = s.dense[liquid];
        w.vapourProductDenseLiquidLike = s.dense[vapour];
        evaluator.evaluate(t, w.pressure, w.liquidAmounts, s.root[liquid], w.phases, w.liquidState);
        evaluator.evaluate(t, w.pressure, w.vaporAmounts, s.root[vapour], w.phases, w.vaporState);
        w.ownSplit = true;
        w.kernelEvaluations += 2;
        double gap = Math.abs(w.vaporState.molarVolume() - w.liquidState.molarVolume())
                / (0.5 * (w.vaporState.molarVolume() + w.liquidState.molarVolume()));
        if (w.tieLine < settings.mergeTieLine() && gap < settings.mergeVolumeGap()) return MERGED;
        double residual = 0.0;
        for (int a = 0; a < material.presentCount; a++) {
            int i = material.present[a];
            double difference = DeterministicMath.log(w.liquidState.moleFraction(i)) + w.liquidState.logFugacityCoefficient(i)
                    - DeterministicMath.log(w.vaporState.moleFraction(i)) - w.vaporState.logFugacityCoefficient(i);
            if (Double.isFinite(difference)) residual = Math.max(residual, Math.abs(difference));
        }
        w.residual = residual;
        return SPLIT;
    }

    /** The three-slot system's scratch (W3a D3), in the workspace of an engine with water in the equation of state. */
    static final class Slots {
        final double[][] logPhi, newLogPhi, composition, accepted, unnormalised, moles, trialMoles, amounts;
        final double[] beta = new double[SLOT_COUNT], sums = new double[SLOT_COUNT], totals = new double[SLOT_COUNT];
        final double[] trialBeta = new double[SLOT_COUNT], rrGradient = new double[SLOT_COUNT];
        final double[] rrHessian = new double[SLOT_COUNT * SLOT_COUNT], rrMatrix = new double[SLOT_COUNT * SLOT_COUNT];
        final double[] rrFactor = new double[SLOT_COUNT * SLOT_COUNT], rrStep = new double[SLOT_COUNT], rrScale = new double[SLOT_COUNT];
        final int[] freeSlots = new int[SLOT_COUNT], others = new int[SLOT_COUNT], absentSteps = new int[SLOT_COUNT];
        final boolean[] watched = new boolean[SLOT_COUNT], present = new boolean[SLOT_COUNT], dense = new boolean[SLOT_COUNT];
        final Root[] root = new Root[SLOT_COUNT];
        /** The compressibility factor of each slot's last evaluation, on the root it took. */
        final double[] compressibility = new double[SLOT_COUNT];
        final double[] c;
        double[] delta, previousDelta;
        final double[] newtonGradient, newtonHessian, newtonFactor, newtonStep, newtonScale;
        final PengRobinsonKernel.Derivatives[] derivatives = new PengRobinsonKernel.Derivatives[SLOT_COUNT];
        final PhaseState[] states = new PhaseState[SLOT_COUNT];
        /** The present slots' products beside the one the audit tests. */
        final double[][] sisters = new double[SLOT_COUNT - 1][];
        boolean fractionsConverged;
        /** The slots an audit of this system has reseeded. */
        final boolean[] reseeded = new boolean[SLOT_COUNT];
        /** The first slot is held on the vapour root; the audit of the products found a vapour that no slot holds. */
        boolean vapourHeld, vapourLost;
        final double[] threeU = new double[4], threeR = new double[4], threeTrial = new double[4], threeShifted = new double[4];
        final double[] threeJacobian = new double[16], threeStep = new double[4];

        Slots(ThreeSlotFlash owner) {
            int n = owner.count;
            logPhi = new double[SLOT_COUNT][n];
            newLogPhi = new double[SLOT_COUNT][n];
            composition = new double[SLOT_COUNT][n];
            accepted = new double[SLOT_COUNT][n];
            unnormalised = new double[SLOT_COUNT][n];
            moles = new double[SLOT_COUNT][n];
            trialMoles = new double[SLOT_COUNT][n];
            amounts = new double[SLOT_COUNT][n];
            c = new double[SLOT_COUNT * n];
            delta = new double[SLOT_COUNT * n];
            previousDelta = new double[SLOT_COUNT * n];
            int dimension = (SLOT_COUNT - 1) * n;
            newtonGradient = new double[dimension];
            newtonHessian = new double[dimension * dimension];
            newtonFactor = new double[dimension * dimension];
            newtonStep = new double[dimension];
            newtonScale = new double[dimension];
            for (int k = 0; k < SLOT_COUNT; k++) {
                derivatives[k] = owner.kernel.newDerivativesWithoutTemperatureTerms();
                states[k] = owner.evaluator.newState();
            }
        }
    }
}
