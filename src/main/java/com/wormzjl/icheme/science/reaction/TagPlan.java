package com.wormzjl.icheme.science.reaction;

import java.util.*;

/**
 * The coefficients the tag pass applies over one interval (batch 2026-11-16-solute-reaction-system, plan 7.3, WP4a):
 * immutable. Per node id the first-order records acting there, each with its rate constant {@code k} in 1/s (a loss term
 * {@code k * dt * N_i} of the node's implicit row, decision D-r1); per pipe id the first-order records acting on what it
 * carries, each with the converted share {@code X} in [0, 1] (decision D-r2), in both directions; per node id the at-once
 * records settled on its end amounts after the solve (decision D-r6), in the listed order. A record is named by its index
 * in {@link #reactions}. The pass reads numbers only: windows and limits are folded into the coefficients by whoever builds
 * the plan (decision D-r5). Per pipe id (WP4d-2) the salt terms of the {@code equilibrium} records at a dry heat side: the
 * constant {@code K} (bar²) and the pressure (bar) of the stream at its colder end, which the pass applies to what passed.
 * Per pipe id (CK-2) a burn: the decoking term of a coked heat side, kg of each of six account tags per kg that passes.
 */
public final class TagPlan {
    /**
     * A record by its index in {@link #reactions} and its coefficient: {@code k} (1/s) at a node, {@code X} on a pipe; and,
     * for a pipe's threshold record (WP4s), the part {@code deposit} in [0, 1] of what it converts that leaves for the wall
     * instead of becoming its products. 0 for every other term.
     */
    public record Term(int reaction, double coefficient, double deposit) {
        /** A term without a deposit part. */
        public Term(int reaction, double coefficient) { this(reaction, coefficient, 0); }
    }

    /**
     * A salt term on a pipe (WP4d-2): an {@code equilibrium} record by its index, its constant {@code K} at the stream's
     * colder end, bar² (above 0 and finite), and that end's pressure, bar (above 0 and finite).
     */
    public record Salt(int reaction, double constant, double pressureBar) {}

    /**
     * A wash on a pipe (WP4d-3): an {@code equilibrium} record by its index, the salt {@code kg} a wet heat side's wall offers
     * at the slice's dispatch (above 0 and finite), and its solubility, kg per kg of liquid water (not negative and finite).
     * Read from the wall at the dispatch: a certificate's plan never holds one ({@link #steady}).
     */
    public record Wash(int reaction, double kg, double solubility) {}

    /**
     * A burn on a pipe (CK-2): account tags by their index on the axis ({@code tags}, each once, at or above 0) and per tag the
     * kg it gains (above 0) or loses (below 0) per kg of what passes the pipe, either direction (finite). Read from the wall
     * at the slice's dispatch: a certificate's plan never holds one ({@link #steady}). Equal by value.
     */
    public record Burn(int[] tags, double[] kgPerKg) {
        public Burn {
            tags = tags.clone(); kgPerKg = kgPerKg.clone();
            if (tags.length != kgPerKg.length) throw new IllegalArgumentException("burn: one kg per kg for each tag");
            var seen = new HashSet<Integer>();
            for (int k = 0; k < tags.length; k++) {
                if (tags[k] < 0) throw new IllegalArgumentException("burn: tag " + tags[k] + " is not on an axis");
                if (!seen.add(tags[k])) throw new IllegalArgumentException("burn: tag " + tags[k] + " twice");
                if (!Double.isFinite(kgPerKg[k])) throw new IllegalArgumentException("burn: tag " + tags[k] + " at " + kgPerKg[k] + " kg/kg, not finite");
            }
        }
        @Override public int[] tags() { return tags.clone(); }
        @Override public double[] kgPerKg() { return kgPerKg.clone(); }
        @Override public boolean equals(Object other) { return other instanceof Burn b && Arrays.equals(tags, b.tags) && Arrays.equals(kgPerKg, b.kgPerKg); }
        @Override public int hashCode() { return 31 * Arrays.hashCode(tags) + Arrays.hashCode(kgPerKg); }
        @Override public String toString() { return "Burn[tags " + Arrays.toString(tags) + ", kg/kg " + Arrays.toString(kgPerKg) + "]"; }
    }

    /**
     * A cracking term at a node (T2, THERMAL_CRACKING_PLAN.md 7.1): the {@code cracking} record by its index in
     * {@link #reactions}, a carrier by its index on the island's conserved list and its rate {@code k} in 1/s (not negative
     * and finite). The tag pass moves {@code k dt} of the carrier's reacting mass (its mass less its spent tags and its
     * {@code cracked}) into {@code cracked} on it; it is no reaction of a tag: no record uses or makes one.
     */
    public record Crack(int reaction, int carrier, double coefficient) {}

    /**
     * The salt law at entry at a vessel (WP6 P3b, plan 8.1): the shares {@code salt} and {@code hydrolysable} (in [0, 1]) of
     * the two tags on the oil cuts that each link into the vessel moved which leave the oil and land on the vessel's water,
     * with the law's inputs, its settling number {@code number} (at or above 0, infinite with no oil flow) and the wash water
     * ratio {@code wash} (kg/kg). Equal by value.
     */
    public record Entry(double salt, double hydrolysable, double number, double wash) {
        public Entry {
            if (!(salt >= 0 && salt <= 1) || !(hydrolysable >= 0 && hydrolysable <= 1) || !(number >= 0) || !(wash >= 0) || Double.isInfinite(wash))
                throw new IllegalArgumentException("salt entry: shares " + salt + ", " + hydrolysable + " outside [0, 1], or N " + number + ", W " + wash);
        }
    }

    /** The plan with no term: the tag pass is the one of WP2, bit for bit. */
    public static final TagPlan EMPTY = new TagPlan(List.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Set.of(), Map.of(), Map.of());

    private final List<Reaction> reactions;
    private final Map<Long, List<Term>> nodes, pipes;
    private final Map<Long, List<Integer>> atOnce;
    private final Map<Long, List<Salt>> salts;
    private final Map<Long, List<Wash>> washes;
    private final Map<Long, Burn> burns;
    private final Map<Long, List<Crack>> cracks;
    /** T3: the cracking terms of a passage by pipe id, each a {@link Crack} whose coefficient is the share {@code X} in [0, 1]. */
    private final Map<Long, List<Crack>> passages;
    /**
     * T3 stage 2, read at a dispatch and never saved: the pipes whose passage is hot (the server's switch,
     * {@code Reactions}), for the job's plug; and what the job's plug cracked on each, a {@link Crack} per carrier whose
     * coefficient is kg cracked per kg of the stream, posted as {@code cracked_paid} in place of the passage's warm terms.
     */
    private final Set<Long> hot;
    private final Map<Long, List<Crack>> paid;
    /** WP6 P3b: the salt law at entry by vessel id. */
    private final Map<Long, Entry> entries;
    private final double largestNodeCoefficient;

    private TagPlan(List<Reaction> reactions, Map<Long, List<Term>> nodes, Map<Long, List<Term>> pipes, Map<Long, List<Integer>> atOnce, Map<Long, List<Salt>> salts, Map<Long, List<Wash>> washes, Map<Long, Burn> burns,
                    Map<Long, List<Crack>> cracks, Map<Long, List<Crack>> passages, Set<Long> hot, Map<Long, List<Crack>> paid, Map<Long, Entry> entries) {
        this.entries = entries;
        this.reactions = reactions; this.nodes = nodes; this.pipes = pipes; this.atOnce = atOnce; this.salts = salts; this.washes = washes; this.burns = burns; this.cracks = cracks;
        this.passages = passages; this.hot = hot; this.paid = paid;
        double k = 0;
        for (var terms : nodes.values()) for (var term : terms) k = Math.max(k, term.coefficient());
        // T2: a cracking term is a node's first-order loss too (of the reacting mass into cracked): it counts in a span's parts.
        for (var terms : cracks.values()) for (var term : terms) k = Math.max(k, term.coefficient());
        largestNodeCoefficient = k;
    }

    /**
     * A plan; refused: a record index outside {@code reactions}, a node term of a record whose law is not {@code first_order},
     * a pipe term of one that is neither {@code first_order} nor {@code threshold_deposit}, a deposit part outside [0, 1] or
     * on a record that is not a threshold one, a {@code k} that is negative or not finite, an {@code X} outside [0, 1], an at-once entry of a
     * record that is not an at-once {@code transfer}, or one record twice in one list. Empty lists are dropped; a plan with
     * no entry is {@link #EMPTY}.
     */
    public static TagPlan of(List<Reaction> reactions, Map<Long, List<Term>> nodes, Map<Long, List<Term>> pipes, Map<Long, List<Integer>> atOnce) {
        return of(reactions, nodes, pipes, atOnce, Map.of());
    }

    /**
     * A plan with salt terms {@code salts} by pipe id (WP4d-2); refused besides: a salt term of a record whose law is not
     * {@code equilibrium}, a constant or a pressure not above 0 or not finite, or one record twice on one pipe.
     */
    public static TagPlan of(List<Reaction> reactions, Map<Long, List<Term>> nodes, Map<Long, List<Term>> pipes, Map<Long, List<Integer>> atOnce, Map<Long, List<Salt>> salts) {
        return of(reactions, nodes, pipes, atOnce, salts, Map.of());
    }

    /**
     * A plan with washes {@code washes} by pipe id (WP4d-3); refused besides: a wash of a record whose law is not
     * {@code equilibrium}, an offer not above 0 or not finite, a solubility negative or not finite, one record twice on a pipe.
     */
    public static TagPlan of(List<Reaction> reactions, Map<Long, List<Term>> nodes, Map<Long, List<Term>> pipes, Map<Long, List<Integer>> atOnce, Map<Long, List<Salt>> salts, Map<Long, List<Wash>> washes) {
        return of(reactions, nodes, pipes, atOnce, salts, washes, Map.of());
    }

    /** A plan with burns {@code burns} by pipe id (CK-2); a burn is checked by {@link Burn}, its tags on the axis by the tag pass. */
    public static TagPlan of(List<Reaction> reactions, Map<Long, List<Term>> nodes, Map<Long, List<Term>> pipes, Map<Long, List<Integer>> atOnce, Map<Long, List<Salt>> salts, Map<Long, List<Wash>> washes, Map<Long, Burn> burns) {
        return of(reactions, nodes, pipes, atOnce, salts, washes, burns, Map.of());
    }

    /**
     * A plan with cracking terms {@code cracks} by node id (T2); refused besides: a term of a record whose law is not
     * {@code cracking}, a carrier below 0, a {@code k} negative or not finite, or one carrier twice at a node.
     */
    public static TagPlan of(List<Reaction> reactions, Map<Long, List<Term>> nodes, Map<Long, List<Term>> pipes, Map<Long, List<Integer>> atOnce, Map<Long, List<Salt>> salts, Map<Long, List<Wash>> washes, Map<Long, Burn> burns,
                             Map<Long, List<Crack>> cracks) {
        return of(reactions, nodes, pipes, atOnce, salts, washes, burns, cracks, Map.of());
    }

    /**
     * A plan with the cracking terms of passages {@code passages} by pipe id (T3, stage 1): each a {@link Crack} whose
     * coefficient is the passage share {@code X} of the carrier's reacting mass that flows through, in [0, 1]; refused as a
     * node's cracking term is, and besides for an {@code X} outside [0, 1].
     */
    public static TagPlan of(List<Reaction> reactions, Map<Long, List<Term>> nodes, Map<Long, List<Term>> pipes, Map<Long, List<Integer>> atOnce, Map<Long, List<Salt>> salts, Map<Long, List<Wash>> washes, Map<Long, Burn> burns,
                             Map<Long, List<Crack>> cracks, Map<Long, List<Crack>> passages) {
        return of(reactions, nodes, pipes, atOnce, salts, washes, burns, cracks, passages, Set.of(), Map.of());
    }

    /**
     * A plan with the hot passages {@code hot} by pipe id (T3 stage 2, the server's switch) and the paid cracking
     * {@code paid} by pipe id (the job's plug: per carrier kg cracked per kg of the stream, in [0, 1]).
     */
    public static TagPlan of(List<Reaction> reactions, Map<Long, List<Term>> nodes, Map<Long, List<Term>> pipes, Map<Long, List<Integer>> atOnce, Map<Long, List<Salt>> salts, Map<Long, List<Wash>> washes, Map<Long, Burn> burns,
                             Map<Long, List<Crack>> cracks, Map<Long, List<Crack>> passages, Set<Long> hot, Map<Long, List<Crack>> paid) {
        return of(reactions, nodes, pipes, atOnce, salts, washes, burns, cracks, passages, hot, paid, Map.of());
    }

    /** A plan with the salt law at entry {@code entries} by vessel id (WP6 P3b); an entry is checked by {@link Entry}. */
    public static TagPlan of(List<Reaction> reactions, Map<Long, List<Term>> nodes, Map<Long, List<Term>> pipes, Map<Long, List<Integer>> atOnce, Map<Long, List<Salt>> salts, Map<Long, List<Wash>> washes, Map<Long, Burn> burns,
                             Map<Long, List<Crack>> cracks, Map<Long, List<Crack>> passages, Set<Long> hot, Map<Long, List<Crack>> paid, Map<Long, Entry> entries) {
        var records = List.copyOf(reactions);
        var n = terms(records, nodes, false); var p = terms(records, pipes, true);
        var a = new TreeMap<Long, List<Integer>>();
        for (var entry : atOnce.entrySet()) {
            var list = List.copyOf(entry.getValue());
            var seen = new HashSet<Integer>();
            for (int r : list) {
                if (r < 0 || r >= records.size()) throw new IllegalArgumentException("at once at " + entry.getKey() + ": no record " + r);
                if (!(records.get(r).law() instanceof Reaction.Transfer)) throw new IllegalArgumentException("at once at " + entry.getKey() + ": " + records.get(r).id() + " is no at-once transfer");
                if (!seen.add(r)) throw new IllegalArgumentException("at once at " + entry.getKey() + ": " + records.get(r).id() + " twice");
            }
            if (!list.isEmpty()) a.put(entry.getKey(), list);
        }
        var s = new TreeMap<Long, List<Salt>>();
        for (var entry : salts.entrySet()) {
            var list = List.copyOf(entry.getValue());
            var seen = new HashSet<Integer>();
            for (var salt : list) {
                String where = "salt on pipe " + entry.getKey();
                if (salt.reaction() < 0 || salt.reaction() >= records.size()) throw new IllegalArgumentException(where + ": no record " + salt.reaction());
                var record = records.get(salt.reaction());
                if (!(record.law() instanceof Reaction.Equilibrium)) throw new IllegalArgumentException(where + ": " + record.id() + " is no equilibrium record");
                if (!(salt.constant() > 0) || Double.isInfinite(salt.constant())) throw new IllegalArgumentException(where + ": " + record.id() + " has K " + salt.constant() + ", not above 0 or not finite");
                if (!(salt.pressureBar() > 0) || Double.isInfinite(salt.pressureBar())) throw new IllegalArgumentException(where + ": " + record.id() + " at " + salt.pressureBar() + " bar, not above 0 or not finite");
                if (!seen.add(salt.reaction())) throw new IllegalArgumentException(where + ": " + record.id() + " twice");
            }
            if (!list.isEmpty()) s.put(entry.getKey(), list);
        }
        var w = new TreeMap<Long, List<Wash>>();
        for (var entry : washes.entrySet()) {
            var list = List.copyOf(entry.getValue());
            var seen = new HashSet<Integer>();
            for (var wash : list) {
                String where = "wash on pipe " + entry.getKey();
                if (wash.reaction() < 0 || wash.reaction() >= records.size()) throw new IllegalArgumentException(where + ": no record " + wash.reaction());
                var record = records.get(wash.reaction());
                if (!(record.law() instanceof Reaction.Equilibrium)) throw new IllegalArgumentException(where + ": " + record.id() + " is no equilibrium record");
                if (!(wash.kg() > 0) || Double.isInfinite(wash.kg())) throw new IllegalArgumentException(where + ": " + record.id() + " offers " + wash.kg() + " kg, not above 0 or not finite");
                if (!(wash.solubility() >= 0) || Double.isInfinite(wash.solubility())) throw new IllegalArgumentException(where + ": " + record.id() + " dissolves " + wash.solubility() + " kg/kg, negative or not finite");
                if (!seen.add(wash.reaction())) throw new IllegalArgumentException(where + ": " + record.id() + " twice");
            }
            if (!list.isEmpty()) w.put(entry.getKey(), list);
        }
        var u = new TreeMap<Long, Burn>();
        for (var entry : burns.entrySet()) u.put(entry.getKey(), Objects.requireNonNull(entry.getValue(), "burn on pipe " + entry.getKey()));
        var x = cracks(records, cracks, false); var y = cracks(records, passages, true); var z = cracks(records, paid, true);
        var h = new TreeSet<Long>(hot);
        var v = new TreeMap<Long, Entry>();
        for (var entry : entries.entrySet()) v.put(entry.getKey(), Objects.requireNonNull(entry.getValue(), "salt entry at " + entry.getKey()));
        if (n.isEmpty() && p.isEmpty() && a.isEmpty() && s.isEmpty() && w.isEmpty() && u.isEmpty() && x.isEmpty() && y.isEmpty() && h.isEmpty() && z.isEmpty() && v.isEmpty()) return EMPTY;
        return new TagPlan(records, Collections.unmodifiableMap(n), Collections.unmodifiableMap(p), Collections.unmodifiableMap(a), Collections.unmodifiableMap(s), Collections.unmodifiableMap(w),
                Collections.unmodifiableMap(u), Collections.unmodifiableMap(x), Collections.unmodifiableMap(y), Collections.unmodifiableSet(h), Collections.unmodifiableMap(z), Collections.unmodifiableMap(v));
    }

    /** The cracking terms {@code terms} checked: at a node ({@code share} false) a {@code k}, on a pipe a share {@code X} in [0, 1]. */
    private static TreeMap<Long, List<Crack>> cracks(List<Reaction> records, Map<Long, List<Crack>> terms, boolean share) {
        var x = new TreeMap<Long, List<Crack>>();
        for (var entry : terms.entrySet()) {
            var list = List.copyOf(entry.getValue());
            var seen = new HashSet<Integer>();
            for (var crack : list) {
                String where = "cracking " + (share ? "on pipe " : "at node ") + entry.getKey();
                if (crack.reaction() < 0 || crack.reaction() >= records.size()) throw new IllegalArgumentException(where + ": no record " + crack.reaction());
                var record = records.get(crack.reaction());
                if (!(record.law() instanceof Reaction.Cracking)) throw new IllegalArgumentException(where + ": " + record.id() + " is no cracking record");
                if (crack.carrier() < 0) throw new IllegalArgumentException(where + ": carrier " + crack.carrier() + " is not on a list");
                double v = crack.coefficient();
                if (share ? !(v >= 0 && v <= 1) : !(v >= 0) || Double.isInfinite(v))
                    throw new IllegalArgumentException(where + ": carrier " + crack.carrier() + (share ? " converts " + v + ", outside [0, 1]" : " has k " + v + ", negative or not finite"));
                if (!seen.add(crack.carrier())) throw new IllegalArgumentException(where + ": carrier " + crack.carrier() + " twice");
            }
            if (!list.isEmpty()) x.put(entry.getKey(), list);
        }
        return x;
    }

    /** This plan with washes {@code washes} by pipe id in place of its own (WP4d-3), on its records; the empty plan has none to name them. */
    public TagPlan withWashes(Map<Long, List<Wash>> washes) {
        if (washes.isEmpty() && this.washes.isEmpty()) return this;
        if (this == EMPTY && !washes.isEmpty()) throw new IllegalArgumentException("the empty plan names no record: build the plan with its records");
        return of(reactions, nodes, pipes, atOnce, salts, washes, burns, cracks, passages, hot, paid, entries);
    }

    /** This plan with burns {@code burns} by pipe id in place of its own (CK-2), on its records. */
    public TagPlan withBurns(Map<Long, Burn> burns) {
        if (burns.isEmpty() && this.burns.isEmpty()) return this;
        return of(reactions, nodes, pipes, atOnce, salts, washes, burns, cracks, passages, hot, paid, entries);
    }

    /** This plan with the paid cracking {@code paid} by pipe id in place of its own (T3 stage 2, the job's plug), on its records. */
    public TagPlan withPaid(Map<Long, List<Crack>> paid) {
        if (paid.isEmpty() && this.paid.isEmpty()) return this;
        return of(reactions, nodes, pipes, atOnce, salts, washes, burns, cracks, passages, hot, paid, entries);
    }

    /**
     * This plan without washes (WP4d-3), burns (CK-2), hot passages and paid cracking (T3 stage 2): the plan a certificate
     * keeps and saves; the same instance when it has none.
     */
    public TagPlan steady() {
        return washes.isEmpty() && burns.isEmpty() && hot.isEmpty() && paid.isEmpty() ? this : of(reactions, nodes, pipes, atOnce, salts, Map.of(), Map.of(), cracks, passages, Set.of(), Map.of(), entries);
    }

    private static TreeMap<Long, List<Term>> terms(List<Reaction> records, Map<Long, List<Term>> terms, boolean share) {
        var out = new TreeMap<Long, List<Term>>();
        for (var entry : terms.entrySet()) {
            var list = List.copyOf(entry.getValue());
            var seen = new HashSet<Integer>();
            for (var term : list) {
                String where = (share ? "pipe " : "node ") + entry.getKey();
                if (term.reaction() < 0 || term.reaction() >= records.size()) throw new IllegalArgumentException(where + ": no record " + term.reaction());
                var record = records.get(term.reaction());
                boolean threshold = share && record.law() instanceof Reaction.ThresholdDeposit;
                if (!(record.law() instanceof Reaction.FirstOrder) && !threshold) throw new IllegalArgumentException(where + ": " + record.id() + (share ? " is neither a first-order nor a threshold record" : " is no first-order record"));
                if (!(term.deposit() >= 0 && term.deposit() <= 1) || term.deposit() > 0 && !threshold) throw new IllegalArgumentException(where + ": " + record.id() + " has a deposit part " + term.deposit());
                double v = term.coefficient();
                if (share ? !(v >= 0 && v <= 1) : !(v >= 0) || Double.isInfinite(v)) throw new IllegalArgumentException(where + ": " + record.id() + (share ? " converts " + v + ", outside [0, 1]" : " has k " + v + ", negative or not finite"));
                if (!seen.add(term.reaction())) throw new IllegalArgumentException(where + ": " + record.id() + " twice");
            }
            if (!list.isEmpty()) out.put(entry.getKey(), list);
        }
        return out;
    }

    /** This plan with the salt entries {@code entries} by vessel id in place of its own (WP6 P3b), on its records. */
    public TagPlan withEntries(Map<Long, Entry> entries) {
        if (entries.isEmpty() && this.entries.isEmpty()) return this;
        return of(reactions, nodes, pipes, atOnce, salts, washes, burns, cracks, passages, hot, paid, entries);
    }
    /** The salt law at entry at vessel {@code id} (WP6 P3b), null for none. */
    public Entry entry(long id) { return entries.get(id); }
    /** The vessels with a salt entry, in id order. */
    public Set<Long> entryIds() { return entries.keySet(); }

    /** Whether the plan has no entry: the tag pass is then the one of WP2. */
    public boolean empty() { return this == EMPTY; }
    /** The records the terms name by index. */
    public List<Reaction> reactions() { return reactions; }
    /** The first-order terms at node {@code id} ({@code k} in 1/s), empty when none. */
    public List<Term> node(long id) { return nodes.getOrDefault(id, List.of()); }
    /** The first-order terms on pipe {@code id} ({@code X}), empty when none. */
    public List<Term> pipe(long id) { return pipes.getOrDefault(id, List.of()); }
    /** The at-once records of node {@code id} in their order, empty when none. */
    public List<Integer> atOnce(long id) { return atOnce.getOrDefault(id, List.of()); }
    /** Every node id with a term, ascending. */
    public Set<Long> nodeIds() { return nodes.keySet(); }
    /** Every pipe id with a term, ascending. */
    public Set<Long> pipeIds() { return pipes.keySet(); }
    /** Every node id with an at-once record, ascending. */
    public Set<Long> atOnceIds() { return atOnce.keySet(); }
    /** The salt terms on pipe {@code id} (WP4d-2), empty when none. */
    public List<Salt> salts(long id) { return salts.getOrDefault(id, List.of()); }
    /** Every pipe id with a salt term, ascending. */
    public Set<Long> saltIds() { return salts.keySet(); }
    /** The washes on pipe {@code id} (WP4d-3), empty when none. */
    public List<Wash> washes(long id) { return washes.getOrDefault(id, List.of()); }
    /** Every pipe id with a wash, ascending. */
    public Set<Long> washIds() { return washes.keySet(); }
    /** The burn on pipe {@code id} (CK-2), null when none. */
    public Burn burn(long id) { return burns.get(id); }
    /** Every pipe id with a burn, ascending. */
    public Set<Long> burnIds() { return burns.keySet(); }
    /** The cracking terms at node {@code id} (T2), empty when none. */
    public List<Crack> cracks(long id) { return cracks.getOrDefault(id, List.of()); }
    /** Every node id with a cracking term, ascending. */
    public Set<Long> crackIds() { return cracks.keySet(); }
    /** The cracking terms of the passage on pipe {@code id} (T3), each coefficient a share {@code X}; empty when none. */
    public List<Crack> passages(long id) { return passages.getOrDefault(id, List.of()); }
    /** Every pipe id with a passage's cracking term, ascending. */
    public Set<Long> passageIds() { return passages.keySet(); }
    /** The pipes whose passage is hot (T3 stage 2), ascending. */
    public Set<Long> hotIds() { return hot; }
    /** What the job's plug cracked on pipe {@code id} (T3 stage 2), per carrier kg per kg of the stream; empty when none. */
    public List<Crack> paid(long id) { return paid.getOrDefault(id, List.of()); }
    /** Every pipe id with paid cracking, ascending: its passage's warm terms are not applied. */
    public Set<Long> paidIds() { return paid.keySet(); }
    /** The largest {@code k} of the node terms and the cracking terms, 1/s; 0 for none (WP4r-2: a resting span's parts). */
    public double largestNodeCoefficient() { return largestNodeCoefficient; }

    /** Plans are equal by value: the same records and the same terms (WP4r: a changed plan ends a certificate's span). */
    @Override public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof TagPlan p)) return false;
        return reactions.equals(p.reactions) && nodes.equals(p.nodes) && pipes.equals(p.pipes) && atOnce.equals(p.atOnce) && salts.equals(p.salts) && washes.equals(p.washes) && burns.equals(p.burns)
                && cracks.equals(p.cracks) && passages.equals(p.passages) && hot.equals(p.hot) && paid.equals(p.paid) && entries.equals(p.entries);
    }
    @Override public int hashCode() { return Objects.hash(reactions, nodes, pipes, atOnce, salts, washes, burns, cracks, passages, hot, paid, entries); }
    @Override public String toString() { return "TagPlan" + (empty() ? "[empty]" : "[nodes " + nodes + ", pipes " + pipes + ", at once " + atOnce + (salts.isEmpty() ? "" : ", salts " + salts) + (washes.isEmpty() ? "" : ", washes " + washes) + (burns.isEmpty() ? "" : ", burns " + burns)
            + (cracks.isEmpty() ? "" : ", cracks " + cracks) + (passages.isEmpty() ? "" : ", passages " + passages) + (hot.isEmpty() ? "" : ", hot " + hot) + (paid.isEmpty() ? "" : ", paid " + paid) + "]"); }
}
