package com.wormzjl.icheme.science.aqueous;

import com.wormzjl.icheme.science.solute.TagKind;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.stream.IntStream;

/**
 * What a system's water can hold, worked out once from its compounds (batch 2026-12-25-amine-absorption,
 * UNIFIED_AQUEOUS_MODEL_PLAN.md section 2.3): the masters its list names, in the list's order, every species made of them
 * alone, their pair terms, and where each master's ions are kept.
 *
 * <p>A list names compounds a water holds none of, so a solve reads a {@link Part sub-plan} for the masters it holds: the
 * species of those alone, split into parts that no species couples, each with the cheapest algebra that is exact for it
 * ({@link Algebra}). A sub-plan is built when its set of masters is first met and kept. A plan is immutable but for that, and
 * may be read by several threads.</p>
 */
public final class AqueousPlan {
    /** The compound the chemistry stands in. */
    public static final String WATER = "Water";
    /** A cap on the masters of one plan: a sub-plan stands under the bits of its masters. */
    static final int MOST_MASTERS = 16;
    /** The constant of a master's first ion in pure water, mol/kg at 298.15 K, above which it ionises alone by a share that counts: at 1e-4, 1 % of 1 mol/kg. */
    static final double IONISES_ALONE = 1e-4;
    private static final int[] NONE = {};

    /** How a part's balances are solved at a given hydrogen ion. */
    public enum Algebra {
        /** One master: its balance is linear. */
        ALONE,
        /** Two masters and species of one of each: a quadratic. */
        PAIR,
        /** Every coupling species holds one hub with one other master: one equation in the hub, which rises. */
        STAR,
        /** Anything else: Newton on all of the part's balances. */
        GENERAL
    }

    /** The masters of the plan, their compounds' places in the list, and their ion tags' places on the tag axis (-1 for none). */
    final List<AqueousRecords.Master> masters;
    private final int[] compound, tag;
    /** The masters with a tag; by master: the mass a mole of its ions counts on its tag, kg, whether it is a base, whether its molecule stands in no water, and whether it ionises without another beside it. */
    private final int[] tagged;
    private final double[] molarMass;
    private final boolean[] base, strong, ionises;
    private final int water;
    /** {@code bound[gas][amine]}: the place in the list of the compound of the two masters, or -1. */
    private final int[][] bound;
    /**
     * {@code binding[gas][amine]}: whether the records name such a compound. By master, from all the records and not from the
     * list's: whether it is an amine some gas binds, or a gas with one.
     */
    private final boolean[][] binding;
    final boolean[] binder, shares;
    final List<AqueousRecords.Species> species;
    /** The constants the plan reads. */
    final AqueousRecords.Constant[] constants;
    /** Each master's Henry constant among them, or -1. */
    final int[] henry;
    /** By species: the constants of its product and their powers; its masters and their counts. */
    final int[][] constant, power, member, count;
    final int[] protons, waters;
    /** By place, the masters first and then the species: the charge and the ion size, 0 for a master. */
    final int[] charge;
    final double[] size;
    /** The place of the hydrogen ion. */
    final int hydrogen;
    /** The pair terms: two places, twice the coefficient in kg/mol, and the masters whose caps scale it (-1 for none). */
    private final int[] first, second, firstCap, secondCap;
    private final double[] twiceBeta;
    /** The sets of pair terms the plan reads: those with a term, or a model, of its masters. */
    private final List<AqueousRecords.PairSet> sets;
    /** The strong ions' tags: places on the tag axis, and charges. */
    private final int[] strongTag, strongCharge;
    private final double[] strongMolarMass;
    private final String revision;
    private final AtomicReferenceArray<Active> active;

    /** The plan for one set of masters present: what a solve loops over. Places as in the plan. */
    static final class Active {
        final int[] masters, species;
        final int[] first, second, firstCap, secondCap;
        final double[] twiceBeta;
        final Part[] parts;
        /** The temperatures that every model of these masters states. */
        final double minimumKelvin, maximumKelvin;

        private Active(int[] masters, int[] species, AqueousPlan plan, int[] pairs, Part[] parts) {
            this.masters = masters; this.species = species; this.parts = parts;
            first = pick(plan.first, pairs); second = pick(plan.second, pairs);
            firstCap = pick(plan.firstCap, pairs); secondCap = pick(plan.secondCap, pairs);
            twiceBeta = Arrays.stream(pairs).mapToDouble(k -> plan.twiceBeta[k]).toArray();
            var present = Arrays.stream(masters).mapToObj(plan::master).toList();
            var models = plan.sets.stream().filter(set -> !set.masters().isEmpty() && present.containsAll(set.masters())).toList();
            minimumKelvin = models.stream().mapToDouble(AqueousRecords.PairSet::minimumKelvin).max().orElse(0);
            maximumKelvin = models.stream().mapToDouble(AqueousRecords.PairSet::maximumKelvin).min().orElse(Double.POSITIVE_INFINITY);
        }
    }

    /**
     * Masters that species couple, and those species.
     *
     * @param masters the part's masters; the hub first where there is one
     * @param species the species that hold them, by place in the plan's list
     * @param own by master of {@code masters}: the species that hold it alone
     * @param links by master of {@code masters}: the species that hold it with the hub; the hub's own entry is empty
     */
    public record Part(Algebra algebra, int[] masters, int[] species, int[][] own, int[][] links) {}

    private AqueousPlan(AqueousRecords records, List<String> compounds, List<String> tags, double[] molarMasses, List<AqueousRecords.Master> masters) {
        this.masters = List.copyOf(masters);
        int n = masters.size();
        compound = masters.stream().mapToInt(m -> compounds.indexOf(m.compound())).toArray();
        tag = masters.stream().mapToInt(m -> m.ionTag() == null ? -1 : tags.indexOf(m.ionTag())).toArray();
        tagged = IntStream.range(0, n).filter(m -> tag[m] >= 0).toArray();
        molarMass = Arrays.stream(tag).mapToDouble(t -> t < 0 ? Double.NaN : molarMasses[t]).toArray();
        base = new boolean[n]; strong = new boolean[n]; ionises = new boolean[n];
        for (int m = 0; m < n; m++) {
            base[m] = records.base(masters.get(m)); strong[m] = !masters.get(m).dissolves();
            ionises[m] = records.ionisesAlone(masters.get(m));
        }
        water = compounds.indexOf(WATER);
        bound = new int[n][n]; binding = new boolean[n][n]; binder = new boolean[n]; shares = new boolean[n];
        for (int g = 0; g < n; g++) for (int a = 0; a < n; a++) {
            String held = masters.get(g).bound().get(masters.get(a).compound());
            bound[g][a] = held == null ? -1 : compounds.indexOf(held);
            binding[g][a] = held != null;
        }
        for (int m = 0; m < n; m++) {
            String own = masters.get(m).compound();
            binder[m] = records.masters().values().stream().anyMatch(gas -> gas.bound().containsKey(own));
            shares[m] = !masters.get(m).bound().isEmpty();
        }
        var ids = masters.stream().map(AqueousRecords.Master::id).toList();
        species = records.species().values().stream().filter(s -> ids.containsAll(s.masters().keySet())).toList();

        var used = new ArrayList<String>();
        constant = new int[species.size()][]; power = new int[species.size()][]; member = new int[species.size()][]; count = new int[species.size()][];
        for (int i = 0; i < species.size(); i++) {
            var s = species.get(i);
            var product = s.constants().entrySet().stream().sorted(Map.Entry.comparingByKey()).toList();
            constant[i] = product.stream().mapToInt(e -> place(used, e.getKey())).toArray();
            power[i] = product.stream().mapToInt(Map.Entry::getValue).toArray();
            member[i] = s.masters().keySet().stream().mapToInt(ids::indexOf).sorted().toArray();
            count[i] = Arrays.stream(member[i]).map(j -> s.masters().get(ids.get(j))).toArray();
        }
        henry = masters.stream().mapToInt(m -> m.henry() == null ? -1 : place(used, m.henry())).toArray();
        constants = used.stream().map(records.constants()::get).toArray(AqueousRecords.Constant[]::new);
        protons = species.stream().mapToInt(AqueousRecords.Species::protons).toArray();
        waters = species.stream().mapToInt(AqueousRecords.Species::water).toArray();
        charge = IntStream.concat(IntStream.generate(() -> 0).limit(n), species.stream().mapToInt(AqueousRecords.Species::charge)).toArray();
        size = java.util.stream.DoubleStream.concat(java.util.stream.DoubleStream.generate(() -> 0).limit(n),
                species.stream().mapToDouble(AqueousRecords.Species::size)).toArray();

        var places = new ArrayList<>(ids);
        for (var s : species) places.add(s.id());
        hydrogen = places.indexOf(AqueousRecords.HYDROGEN_ION);
        var sets = new ArrayList<AqueousRecords.PairSet>();
        var terms = new ArrayList<AqueousRecords.PairTerm>();
        for (var set : records.pairs().values()) {
            var held = set.terms().stream().filter(p -> places.contains(p.first()) && places.contains(p.second())).toList();
            if (!held.isEmpty() || !set.masters().isEmpty() && ids.containsAll(set.masters())) { sets.add(set); terms.addAll(held); }
        }
        this.sets = List.copyOf(sets);
        first = terms.stream().mapToInt(p -> places.indexOf(p.first())).toArray();
        second = terms.stream().mapToInt(p -> places.indexOf(p.second())).toArray();
        firstCap = Arrays.stream(first).map(this::capped).toArray();
        secondCap = Arrays.stream(second).map(this::capped).toArray();
        twiceBeta = terms.stream().mapToDouble(p -> 2 * p.beta()).toArray();

        var ions = records.strongIons().values().stream().filter(s -> s.tag() != null && tags.contains(s.tag())).toList();
        // The ions of a strong acid or base that the system does not list have no molecule to return to: they do not react either.
        var alone = records.masters().values().stream().filter(m -> !m.dissolves() && m.ionTag() != null && tags.contains(m.ionTag()) && !compounds.contains(m.compound())).toList();
        strongTag = IntStream.concat(ions.stream().mapToInt(s -> tags.indexOf(s.tag())), alone.stream().mapToInt(m -> tags.indexOf(m.ionTag()))).toArray();
        strongCharge = IntStream.concat(ions.stream().mapToInt(AqueousRecords.StrongIon::charge), alone.stream().mapToInt(m -> records.base(m) ? 1 : -1)).toArray();
        strongMolarMass = Arrays.stream(strongTag).mapToDouble(t -> molarMasses[t]).toArray();
        active = new AtomicReferenceArray<>(1 << n);

        var stated = new TreeSet<String>();
        for (var m : masters) stated.add(m.id() + "@" + m.revision());
        for (var s : species) stated.add(s.id() + "@" + s.revision());
        for (var k : constants) stated.add(k.id() + "@" + k.revision());
        for (var set : sets) stated.add(set.id() + "@" + set.revision());
        for (var s : ions) stated.add(s.id() + "@" + s.revision());
        for (var m : alone) stated.add(m.id() + "@" + m.revision());
        revision = String.join(",", stated);
    }

    /**
     * The plan of a system that lists {@code compounds} and the solute tags {@code tags}, by id; null where it lists no water
     * or no compound that is a master, so that such a system costs one null test.
     */
    public static AqueousPlan of(AqueousRecords records, List<String> compounds, List<String> tags) {
        double[] none = new double[tags.size()];
        Arrays.fill(none, Double.NaN);
        return of(records, compounds, tags, none);
    }

    /** The same on a tag axis, whose tags have molar masses. */
    public static AqueousPlan on(AqueousRecords records, List<String> compounds, List<TagKind> tags) {
        return of(records, compounds, tags.stream().map(TagKind::id).toList(), tags.stream().mapToDouble(TagKind::molarMass).toArray());
    }

    private static AqueousPlan of(AqueousRecords records, List<String> compounds, List<String> tags, double[] molarMasses) {
        if (!compounds.contains(WATER)) return null;
        var masters = new ArrayList<AqueousRecords.Master>();
        for (String id : compounds) for (var m : records.masters().values()) if (m.compound().equals(id)) masters.add(m);
        if (masters.isEmpty()) return null;
        if (masters.size() > MOST_MASTERS) throw new IllegalArgumentException("A water chemistry of " + masters.size() + " masters");
        return new AqueousPlan(records, compounds, tags, molarMasses, masters);
    }

    /** The declared revision of every record the plan uses, by id: what its answers rest on. The same for any order of the list. */
    public String revision() { return revision; }

    /**
     * The capacity of master {@code m}'s molecule in a vessel, for {@link AqueousLaw#solve}: mol per kg of water at the activity 1.
     * A master with a Henry constant {@code H} has {@code H / (F W)}; one without a molecule in the water {@code 101325 / (F W)},
     * since its activity is its fugacity in atm; one that stays in the water {@link AqueousLaw#IN_WATER}.
     *
     * @param fugacityPerMole {@code F}, Pa a mole of the molecule in all the vessel's phases. A vessel without any may give 0:
     *        the capacity is then infinite, which a solve does not read where the total is 0
     * @param water {@code W}, kg
     */
    public double capacity(int m, double fugacityPerMole, double water, double kelvin) {
        if (!masters.get(m).dissolves()) return AqueousLaw.ATMOSPHERE / (fugacityPerMole * water);
        return henry[m] < 0 ? AqueousLaw.IN_WATER : constants[henry[m]].at(kelvin) / (fugacityPerMole * water);
    }

    /** The count of masters; a solve's totals and capacities stand in their order. */
    public int size() { return masters.size(); }
    /** All places: the masters and then the species. */
    int places() { return charge.length; }
    public String master(int m) { return masters.get(m).id(); }
    /** The place of the master of {@code compound}, or -1. */
    public int masterOf(String compound) {
        for (int m = 0; m < masters.size(); m++) if (masters.get(m).compound().equals(compound)) return m;
        return -1;
    }
    /** The place among {@link #speciesIds} of a species, or -1. */
    public int speciesOf(String id) { return speciesIds().indexOf(id); }
    public List<String> speciesIds() { return species.stream().map(AqueousRecords.Species::id).toList(); }
    /** The place in the system's list of master {@code m}'s compound. */
    public int compound(int m) { return compound[m]; }
    /** The place on the tag axis of the tag that counts master {@code m}'s ions, or -1. */
    public int tag(int m) { return tag[m]; }
    /** The masters whose ions a tag of the axis counts, not to be written to. */
    public int[] tagged() { return tagged; }
    /** The master whose ions tag {@code t} counts, or -1. */
    public int masterOfTag(int t) {
        for (int m : tagged) if (tag[m] == t) return m;
        return -1;
    }
    /** Kg on its tag per mole of master {@code m}'s ions; not a number without a tag. */
    public double molarMass(int m) { return molarMass[m]; }
    /** Whether master {@code m} is a base; any other is an acid. */
    public boolean base(int m) { return base[m]; }
    /** Whether master {@code m} is all ions in water. */
    public boolean strong(int m) { return strong[m]; }
    /** Whether master {@code m} alone in water is solved for its ions: a strong acid or base, or one whose own constant is above {@link #IONISES_ALONE}. Any other alone keeps its molecule. */
    public boolean ionises(int m) { return ionises[m]; }
    /** Whether master {@code m} is an amine that a gas binds to. */
    public boolean binder(int m) { return binder[m]; }
    /** How fast master {@code m} reacts with a gas on a tray, or null. */
    public AqueousRecords.Rate rate(int m) { return masters.get(m).rate(); }
    /** How a tray's water takes up master {@code m}; null for one that meets the gas film alone. */
    public AqueousRecords.Absorption absorption(int m) { return masters.get(m).absorption(); }
    /** The Henry constant of master {@code m}, Pa kg/mol; NaN for one without. */
    public double henry(int m, double kelvin) { return henry[m] < 0 ? Double.NaN : constants[henry[m]].at(kelvin); }
    /** The place of the ion that master {@code m} alone makes by taking up one proton, or -1. */
    public int protonated(int m) {
        for (int s = 0; s < species.size(); s++) {
            var ion = species.get(s);
            if (ion.charge() == 1 && ion.protons() == -1 && ion.masters().equals(java.util.Map.of(master(m), 1))) return s;
        }
        return -1;
    }
    /** The place of water's own anion, or -1. */
    public int waterAnion() {
        for (int s = 0; s < species.size(); s++) if (species.get(s).masters().isEmpty() && species.get(s).charge() < 0) return s;
        return -1;
    }
    /** Whether master {@code m} stands in the water alone: it has a molecule there and no Henry constant. */
    public boolean stays(int m) { return !strong[m] && henry[m] < 0; }
    /** The total of master {@code m}, mol/kg, to which its pair terms were fitted; infinite for none. */
    public double pairCap(int m) { return masters.get(m).pairCap(); }
    /** The temperatures, K, that the model of master {@code m} states. */
    public double minimumKelvin(int m) { return active(1 << m).minimumKelvin; }
    public double maximumKelvin(int m) { return active(1 << m).maximumKelvin; }
    /** The temperatures, K, that the models of all its masters state. */
    public double minimumKelvin() { return active((1 << size()) - 1).minimumKelvin; }
    public double maximumKelvin() { return active((1 << size()) - 1).maximumKelvin; }
    /** The place on the tag axis of a cation that does not react, or -1. */
    public int causticTag() {
        for (int i = 0; i < strongTag.length; i++) if (strongCharge[i] > 0) return strongTag[i];
        return -1;
    }
    /** The ion tag of the first strong acid of the list ({@code base} false), or of its first base with a tag, by its master; -1 for none. */
    public int firstOf(boolean base) {
        for (int m : tagged) if (this.base[m] == base && (base || strong[m])) return m;
        return -1;
    }
    /** The water's place in the system's list. */
    public int water() { return water; }

    /** Whether {@code moles}, a change on the system's list, moves a bound compound. */
    public boolean binds(double[] moles) {
        for (int[] row : bound) for (int c : row) if (c >= 0 && moles[c] != 0) return true;
        return false;
    }

    /** Whether a water of {@code totals}, by master, holds a gas and an amine that bind. */
    public boolean binding(double[] totals) {
        for (int g = 0; g < bound.length; g++) if (totals[g] > 0)
            for (int a = 0; a < bound.length; a++) if (totals[a] > 0 && binding[g][a]) return true;
        return false;
    }
    /** Whether a water of {@code totals}, by master, holds master {@code amine} and a gas it binds in a compound the list lacks: the amine then takes no part. */
    public boolean lacks(double[] totals, int amine) {
        if (!(totals[amine] > 0)) return false;
        for (int g = 0; g < bound.length; g++) if (totals[g] > 0 && binding[g][amine] && bound[g][amine] < 0) return true;
        return false;
    }

    /** The place in the system's list of the compound of gas {@code gas} with amine {@code amine}, two masters, or -1. */
    public int bound(int gas, int amine) { return bound[gas][amine]; }
    /** Whether the records name a compound of the two masters, listed by the system or not. */
    boolean binds(int gas, int amine) { return binding[gas][amine]; }
    public int strongIons() { return strongTag.length; }
    public int strongTag(int i) { return strongTag[i]; }
    public int strongCharge(int i) { return strongCharge[i]; }
    /** Kg on its tag per mole of strong ion {@code i}. */
    public double strongMolarMass(int i) { return strongMolarMass[i]; }

    /** The parts of a water that holds the masters of {@code mask}, bit {@code m} for master {@code m}. */
    public List<Part> parts(int mask) { return List.of(active(mask).parts); }

    /** The matrix as text: a species a line with its count of each master, its protons, waters and charge. */
    public String matrix() {
        var text = new StringBuilder("species");
        for (var m : masters) text.append(' ').append(m.id());
        text.append(" p w z\n");
        for (int i = 0; i < species.size(); i++) {
            text.append(species.get(i).id());
            for (var m : masters) text.append(' ').append(species.get(i).masters().getOrDefault(m.id(), 0));
            text.append(' ').append(protons[i]).append(' ').append(waters[i]).append(' ').append(species.get(i).charge()).append('\n');
        }
        return text.toString();
    }

    Active active(int mask) {
        var held = active.get(mask);
        if (held != null) return held;
        // Two threads that meet a new set together build it twice, equal; the first one's is kept.
        active.compareAndSet(mask, null, build(mask));
        return active.get(mask);
    }

    private Active build(int mask) {
        int[] present = IntStream.range(0, masters.size()).filter(m -> (mask >> m & 1) != 0).toArray();
        int[] exist = IntStream.range(0, species.size()).filter(i -> Arrays.stream(member[i]).allMatch(m -> (mask >> m & 1) != 0)).toArray();
        int n = masters.size();
        int[] pairs = IntStream.range(0, first.length).filter(k -> exists(first[k], n, mask, exist) && exists(second[k], n, mask, exist)).toArray();

        // The masters a species couples join one part, under its least master.
        int[] top = IntStream.range(0, n).toArray();
        for (int i : exist) for (int m : member[i]) {
            int from = top[m], to = top[member[i][0]], least = Math.min(from, to);
            for (int j = 0; j < n; j++) if (top[j] == from || top[j] == to) top[j] = least;
        }
        var parts = new ArrayList<Part>();
        for (int m : present) if (top[m] == m) parts.add(part(Arrays.stream(present).filter(j -> top[j] == m).toArray(), exist));
        return new Active(present, exist, this, pairs, parts.toArray(Part[]::new));
    }

    private static boolean exists(int place, int masters, int mask, int[] species) {
        return place < masters ? (mask >> place & 1) != 0 : Arrays.stream(species).anyMatch(i -> i == place - masters);
    }

    private Part part(int[] members, int[] exist) {
        int[] inside = Arrays.stream(exist).filter(i -> member[i].length > 0 && holds(members, member[i][0])).toArray();
        boolean simple = Arrays.stream(inside).allMatch(i -> member[i].length <= 2 && Arrays.stream(count[i]).allMatch(c -> c == 1));
        if (simple && members.length > 1) {
            int[] coupling = Arrays.stream(inside).filter(i -> member[i].length == 2).toArray();
            int[] hubs = Arrays.stream(members).filter(m -> Arrays.stream(coupling).allMatch(i -> holds(member[i], m))).toArray();
            if (hubs.length > 0) {
                // Of two masters the later one: either root of the quadratic is the same.
                int hub = hubs[hubs.length - 1];
                int[] ordered = IntStream.concat(IntStream.of(hub), Arrays.stream(members).filter(m -> m != hub)).toArray();
                return new Part(members.length == 2 ? Algebra.PAIR : Algebra.STAR, ordered, inside, own(ordered, inside),
                        Arrays.stream(ordered).mapToObj(m -> m == hub ? NONE : Arrays.stream(coupling).filter(i -> holds(member[i], m)).toArray()).toArray(int[][]::new));
            }
        }
        return new Part(simple && members.length == 1 ? Algebra.ALONE : Algebra.GENERAL, members, inside, own(members, inside), null);
    }

    private int[][] own(int[] members, int[] inside) {
        return Arrays.stream(members).mapToObj(m -> Arrays.stream(inside).filter(i -> member[i].length == 1 && member[i][0] == m).toArray()).toArray(int[][]::new);
    }

    /** The master whose cap scales the terms of a place: the capped one of its masters, the least cap where it has several; -1 for none. */
    private int capped(int place) {
        int[] held = place < masters.size() ? new int[] {place} : member[place - masters.size()];
        int least = -1;
        for (int m : held) if (Double.isFinite(masters.get(m).pairCap()) && (least < 0 || masters.get(m).pairCap() < masters.get(least).pairCap())) least = m;
        return least;
    }

    private static boolean holds(int[] list, int value) {
        for (int v : list) if (v == value) return true;
        return false;
    }

    private static int place(List<String> list, String id) {
        if (!list.contains(id)) list.add(id);
        return list.indexOf(id);
    }

    private static int[] pick(int[] from, int[] places) { return Arrays.stream(places).map(k -> from[k]).toArray(); }
}
