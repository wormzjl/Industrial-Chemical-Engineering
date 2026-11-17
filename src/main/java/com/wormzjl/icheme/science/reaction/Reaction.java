package com.wormzjl.icheme.science.reaction;

import java.util.*;

/**
 * A transformation record (kind {@code reactions}, batch 2026-11-16-solute-reaction-system, plan 7.1, WP4a): what it uses
 * and makes, by tag id with mass ratios in kg per kg of the first used tag, its rate law, the window it acts in and the
 * sites it acts at. Pure: no Minecraft type, no catalog; the catalog checks the tag ids against its tag axis.
 *
 * <p>No enthalpy is booked (plan 8.6, decision D-r8): the record's {@code enthalpy} is {@code none}.</p>
 */
public record Reaction(String id, String revision, String source, List<Use> uses, List<Make> makes, Law law, Window window, Set<Site> sites) {
    public static final String ID_PATTERN = "[a-z][a-z0-9_]{0,63}";

    public Reaction {
        Objects.requireNonNull(id); Objects.requireNonNull(revision); Objects.requireNonNull(source); Objects.requireNonNull(law); Objects.requireNonNull(window);
        if (!id.matches(ID_PATTERN)) throw new IllegalArgumentException("id: expected " + ID_PATTERN + ", got " + id);
        uses = List.copyOf(uses); makes = List.copyOf(makes); sites = Set.copyOf(sites);
        int expected = law instanceof Transfer transfer && transfer.limit().isEmpty() ? 2 : 1;
        if (uses.size() != expected) throw new IllegalArgumentException("uses: a " + law.name() + " law uses " + expected + " tag" + (expected == 1 ? "" : "s") + ", got " + uses.size());
        if (uses.getFirst().ratio() != 1) throw new IllegalArgumentException("uses: the first used tag's ratio is 1 (ratios are kg per kg of it), got " + uses.getFirst().ratio());
        var seen = new HashSet<String>();
        for (var use : uses) if (!seen.add(use.tag())) throw new IllegalArgumentException("uses: tag " + use.tag() + " twice");
        for (var make : makes) if (!seen.add(make.tag())) throw new IllegalArgumentException("makes: tag " + make.tag() + " is used or made twice");
        if (sites.isEmpty()) throw new IllegalArgumentException("sites: at least one site");
    }

    /** A used tag and its ratio, kg per kg of the first used tag. */
    public record Use(String tag, double ratio) {
        public Use {
            Objects.requireNonNull(tag);
            if (!(ratio > 0) || Double.isInfinite(ratio)) throw new IllegalArgumentException("ratio: must be finite and above 0, got " + ratio);
        }
    }

    /** Where a made tag sits (decision D-r7). */
    public enum Placement {
        /** On the carrier the first used tag sat on. */
        SAME,
        /** On the node's water if its scope holds any, else on its lightest cut that holds liquid (plan 8.2). */
        WATER_ELSE_LIGHTEST_CUT
    }

    /** A made tag, its ratio in kg per kg of the first used tag, and its placement. */
    public record Make(String tag, double ratio, Placement placement) {
        public Make {
            Objects.requireNonNull(tag); Objects.requireNonNull(placement);
            if (!(ratio > 0) || Double.isInfinite(ratio)) throw new IllegalArgumentException("ratio: must be finite and above 0, got " + ratio);
        }
    }

    /** The equipment classes a transformation acts at (plan 7.2). */
    public enum Site { VESSEL, HEAT_SIDE, COLUMN_BOTTOM }

    /**
     * The window (decision D-r5): the temperature at or above {@code minimumKelvin} (0: none) and the phases that must be
     * present. {@code Reactions} (WP4b) evaluates it on a site's last committed state; the tag pass never reads it.
     */
    public record Window(double minimumKelvin, boolean oil, boolean freeWater, boolean gas) {
        public Window {
            if (!(minimumKelvin >= 0) || Double.isInfinite(minimumKelvin)) throw new IllegalArgumentException("minimum_kelvin: must be finite and not negative, got " + minimumKelvin);
        }
    }

    /** The rate law: one of three (plan 7.1). */
    public sealed interface Law permits FirstOrder, Transfer, ThresholdDeposit {
        /** The law's JSON name. */
        String name();
    }

    /** The limit of an at-once transfer with one used tag (decision D-r9): {@code factor} kg of the used tag per kg of {@code tag} stay. */
    public record Limit(String tag, double factor) {
        public Limit {
            Objects.requireNonNull(tag);
            if (!(factor > 0) || Double.isInfinite(factor)) throw new IllegalArgumentException("factor: must be finite and above 0, got " + factor);
        }
    }

    /** {@code first_order}: {@code k(T) = rate * exp(-activation * (1/T - 1/reference))} in 1/s. */
    public record FirstOrder(double ratePerSecond, double referenceKelvin, double activationKelvin) implements Law {
        public FirstOrder {
            if (!(ratePerSecond > 0) || Double.isInfinite(ratePerSecond)) throw new IllegalArgumentException("rate_per_second: must be finite and above 0, got " + ratePerSecond);
            if (!(referenceKelvin > 0) || Double.isInfinite(referenceKelvin)) throw new IllegalArgumentException("reference_kelvin: must be finite and above 0, got " + referenceKelvin);
            if (!(activationKelvin >= 0) || Double.isInfinite(activationKelvin)) throw new IllegalArgumentException("activation_kelvin: must be finite and not negative, got " + activationKelvin);
        }
        @Override public String name() { return "first_order"; }
        /** The rate constant at {@code kelvin}, 1/s. */
        public double k(double kelvin) {
            if (!(kelvin > 0)) throw new IllegalArgumentException("temperature: must be above 0 K, got " + kelvin);
            return ratePerSecond * Math.exp(-activationKelvin * (1 / kelvin - 1 / referenceKelvin));
        }
        /** The rate constant of a passage over its inlet, middle and outlet temperature: the Simpson mean of the three (plan 7.2). */
        public double k(double inlet, double middle, double outlet) { return (k(inlet) + 4 * k(middle) + k(outlet)) / 6; }
    }

    /**
     * What an at-once transfer with a limit takes (decision D-r9): the used tag's amount above {@code factor} times the limit
     * tag's, {@code max(0, used - factor * limitTag)}.
     */
    public static double excess(double used, double limitTag, double factor) {
        return Math.max(0, used - factor * limitTag);
    }

    /** What a passage converts of what it carries (plan 7.2, decision D-r2): {@code 1 - exp(-k * tau)}. */
    public static double passage(double k, double tau) {
        if (!(k >= 0) || !(tau >= 0) || Double.isInfinite(k) || Double.isInfinite(tau)) throw new IllegalArgumentException("passage: k and tau must be finite and not negative, got " + k + ", " + tau);
        return -Math.expm1(-k * tau);
    }

    /**
     * {@code transfer}, at once: with two used tags (decision D-r6) the smaller by the ratio becomes the product where both
     * meet; with one used tag and a {@code limit} (decision D-r9) its excess over the limit does.
     */
    public record Transfer(boolean atOnce, Optional<Limit> limit) implements Law {
        public Transfer {
            Objects.requireNonNull(limit);
            if (!atOnce) throw new IllegalArgumentException("at_once: a transfer acts at once in this batch");
        }
        /** An at-once transfer of two used tags. */
        public Transfer(boolean atOnce) { this(atOnce, Optional.empty()); }
        @Override public String name() { return "transfer"; }
    }

    /**
     * {@code threshold_deposit} (plan 8.4): {@code dRf/dt = p * [deposition * Re^reynolds * Pr^prandtl * exp(-activation / T_f)
     * - removal * tau_w]} in m2K/W per second, not below 0.
     */
    public record ThresholdDeposit(double deposition, double reynoldsExponent, double prandtlExponent, double activationKelvin, double removalPerPascal) implements Law {
        public ThresholdDeposit {
            if (!(deposition > 0) || Double.isInfinite(deposition)) throw new IllegalArgumentException("deposition: must be finite and above 0, got " + deposition);
            if (!Double.isFinite(reynoldsExponent)) throw new IllegalArgumentException("reynolds_exponent: must be finite");
            if (!Double.isFinite(prandtlExponent)) throw new IllegalArgumentException("prandtl_exponent: must be finite");
            if (!(activationKelvin >= 0) || Double.isInfinite(activationKelvin)) throw new IllegalArgumentException("activation_kelvin: must be finite and not negative, got " + activationKelvin);
            if (!(removalPerPascal >= 0) || Double.isInfinite(removalPerPascal)) throw new IllegalArgumentException("removal_per_pascal: must be finite and not negative, got " + removalPerPascal);
        }
        @Override public String name() { return "threshold_deposit"; }
        /** The formation term alone, {@code p * deposition * Re^a * Pr^b * exp(-activation / T_f)}, m2K/W per second. */
        public double formation(double p, double reynolds, double prandtl, double filmKelvin) {
            if (!(p >= 0) || !(reynolds > 0) || !(prandtl > 0) || !(filmKelvin > 0)) throw new IllegalArgumentException("threshold deposit: p not negative, Re, Pr and T_f above 0");
            return p * deposition * Math.pow(reynolds, reynoldsExponent) * Math.pow(prandtl, prandtlExponent) * Math.exp(-activationKelvin / filmKelvin);
        }
        /** The net rate, formation minus {@code p * removal * tau_w}, not below 0; m2K/W per second. */
        public double rate(double p, double reynolds, double prandtl, double filmKelvin, double wallShearPascal) {
            if (!(wallShearPascal >= 0)) throw new IllegalArgumentException("wall shear: must not be negative, got " + wallShearPascal);
            return Math.max(0, formation(p, reynolds, prandtl, filmKelvin) - p * removalPerPascal * wallShearPascal);
        }
    }

    /**
     * The order in which the tag pass solves the tags of {@code tagIds} (decision D-r3): every tag after each tag it is made
     * from by one of {@code reactions}, ties in the order of {@code tagIds}. A record naming a tag outside {@code tagIds}, or a
     * cycle (a tag made, through the records, from itself) is refused.
     */
    public static int[] order(List<Reaction> reactions, List<String> tagIds) {
        int n = tagIds.size();
        var index = new HashMap<String, Integer>();
        for (int t = 0; t < n; t++) index.put(tagIds.get(t), t);
        var after = new ArrayList<List<Integer>>();
        for (int t = 0; t < n; t++) after.add(new ArrayList<>());
        var before = new int[n];
        for (var reaction : reactions) for (var use : reaction.uses()) for (var make : reaction.makes()) {
            int u = require(index, use.tag(), reaction), m = require(index, make.tag(), reaction);
            after.get(u).add(m); before[m]++;
        }
        for (var reaction : reactions) for (var use : reaction.uses()) require(index, use.tag(), reaction);
        var ready = new PriorityQueue<Integer>();
        for (int t = 0; t < n; t++) if (before[t] == 0) ready.add(t);
        var out = new int[n]; int next = 0;
        while (!ready.isEmpty()) {
            int t = ready.poll(); out[next++] = t;
            for (int m : after.get(t)) if (--before[m] == 0) ready.add(m);
        }
        if (next != n) {
            var cycle = new TreeSet<String>();
            for (int t = 0; t < n; t++) if (before[t] > 0) cycle.add(tagIds.get(t));
            throw new IllegalArgumentException("reactions: a cycle among the records through the tags " + cycle);
        }
        return out;
    }

    private static int require(Map<String, Integer> index, String tag, Reaction reaction) {
        Integer t = index.get(tag);
        if (t == null) throw new IllegalArgumentException(reaction.id() + ": unknown tag " + tag);
        return t;
    }
}
