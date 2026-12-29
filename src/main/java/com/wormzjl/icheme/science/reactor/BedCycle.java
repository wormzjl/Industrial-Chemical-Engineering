package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.solute.CrackingPlan;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * One cycle of a running bed (K3.9; plan 5.3): arithmetic on a {@link BedTable}, no property call. The order:
 * <ol>
 * <li>each distributor's quench at its valve's flow set, bounded by the valve's capacity and by what the quench account holds
 * (top first; {@code QUENCH_SHORT}): the cycle never looks for a flow that meets a temperature (the owner, 2026-12-12);</li>
 * <li>the intake (feed, hydrogen and the quench taken) scaled by the effluent's room ({@code EFFLUENT_FULL});</li>
 * <li>each extent rescaled to the cycle's feed flow ({@code k τ} with 1 / flow) and each zone's inlet temperature (its
 * Arrhenius factor on the zone's shift: the energy of the stream reaching it, the quench in at the
 * energy its account gave, against what the table zone's inlet would hold for this cycle's feed at the table's temperature,
 * its hydrogen that differs from the table's counted at pure hydrogen's molar enthalpy there, over the heat capacity of what
 * is in the zone: the table's per kg of oil times this cycle's oil, and that of the hydrogen that differs; so more or less
 * hydrogen at one temperature moves no rate, and a quench that differs warms or cools the zones below by its own heat),
 * conversions {@code 1 - exp(-k τ)}. The shift is bounded at {@link #SHIFT_BOUND} ({@code SHIFT_BOUNDED}: a new table is
 * asked), for the rates and the readings alike; the energy booked is the streams' and takes no shift;</li>
 * <li>zone by zone, the quench mixed in with its own energy, then the heteroatoms, metals, asphaltenes and saturation,
 * then cracking, every conversion scaled by the share of the hydrogen needed that the zone holds ({@code HYDROGEN_SHORT});</li>
 * <li>the effluent: the worked stream (moles, tags), which the shortages keep at or above 0, and the energy taken plus the
 * heat; what was made is its difference from everything taken.</li>
 * </ol>
 *
 * <p>Closure (plan 4.3): a sulfur or nitrogen atom leaves its cut as hydrogen sulfide or ammonia with the hydrogen of that
 * compound; the hydrogen a record's route takes beyond it stays on the oil, repaying {@code hydrogen_given} before
 * {@code hydrogen_taken} grows, and adds its mass to the cut. Metals leave the oil to the zone's deposit. Asphaltenes become
 * resins, mass for mass, and their metals go to the deposit. A cracked kilogram, on the acid sites or by heat alone, becomes
 * {@code 1 + g} kilograms of products, {@code g} the hydrogen it takes; its tags follow the product cuts by mass (by heat, those
 * bound in its molecules, and what the products' formulas hold beyond the hydrogen taken is {@code hydrogen_given} on the cut).
 * On the acid sites the resins crack with their cut and are resins no more; its asphaltenes do not crack there and stay on it
 * with their metals. By heat both stay, as the drums' law has them. The cut's mass change is the balance of the
 * compounds' molar masses, so the mass closes to rounding; the hydrogen consumed is the sum of its four terms.
 */
public final class BedCycle {
    private BedCycle() {
    }

    /**
     * A cycle's conditions; {@code SHIFT_BOUNDED}: a zone's inlet left the table's by more than {@link #SHIFT_BOUND}, and its rates
     * took the bound. The unit's own, which no table's arithmetic raises: {@code NO_SET_PRESSURE} (no outlet set: it takes
     * nothing), {@code NO_CATALYST}, {@code TABLE_WAITING} (oil flows and no table is in force yet), {@code TABLE_REFUSED} (the last
     * table asked was refused), {@code CYCLE_FAILED} (the cycle's arithmetic failed: the intake passed unconverted).
     */
    public enum Condition { HYDROGEN_SHORT, EFFLUENT_FULL, QUENCH_SHORT, SHIFT_BOUNDED, CATALYST_PLUGGED, BURNING, OXYGEN_BURNS, NOT_SULFIDED,
        NO_SET_PRESSURE, NO_CATALYST, TABLE_WAITING, TABLE_REFUSED, CYCLE_FAILED }

    /** The largest shift of a zone's inlet temperature its rates take from the table's, K. */
    public static final double SHIFT_BOUND = 100;
    /** Hydrogen's molar heat capacity in a bed, J/(mol K): the ideal gas's at 600 K (29.2 at 400 K, 29.6 at 800 K). */
    public static final double HYDROGEN_CAPACITY = 29.3;
    /** The share of its set a quench may fall under it with no {@code QUENCH_SHORT}: the lines' valves settle within it, so what is less is no shortage. */
    public static final double QUENCH_TOLERANCE = com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.VALVE_DEADBAND;

    /** What the three inlet accounts hold this cycle, and the cycle's process seconds. */
    public record Taken(BedStream feed, BedStream hydrogen, BedStream quench, double seconds) {
    }

    /**
     * The hydrogen a cycle consumed, mol of gas hydrogen, and its four terms: the hydrogen bound in the hydrogen sulfide and
     * ammonia made (mol), the {@code hydrogen_taken} gained and the {@code hydrogen_given} repaid (kg), the hydrogen of the
     * cracked products' formulas (kg).
     */
    public record Hydrogen(double consumed, double inProducts, double takenGained, double givenRepaid, double cracked) {
    }

    /**
     * What the cycle shows: the thermowells' temperatures (K, zone by zone), each zone's rise (K), the bed's mean temperature
     * (K, its zones' means weighted by their catalyst), the pressure drop (Pa), each quench valve's flow (kg/s), the shares of
     * the sulfur and nitrogen removed, and each zone's inlet and mean temperature (K). A value a cycle does not know is NaN.
     */
    public record Readings(double[] wellKelvin, double[] zoneRise, double averageKelvin, double pressureDrop, double[] quenchKilogramsPerSecond,
                           double sulfurRemoved, double nitrogenRemoved, double[] zoneInletKelvin, double[] zoneMeanKelvin) {
        /** The bed with nothing let in at its top: its temperatures stand as they were, only {@code quench} (kg/s, by valve) passes, and no share is removed. */
        public Readings still(double[] quench) {
            return new Readings(wellKelvin, zoneRise, averageKelvin, 0, quench, Double.NaN, Double.NaN, zoneInletKelvin, zoneMeanKelvin);
        }

        /** The same with the pressure drop {@code pascal}, Pa. */
        public Readings withPressureDrop(double pascal) {
            return new Readings(wellKelvin, zoneRise, averageKelvin, pascal, quenchKilogramsPerSecond, sulfurRemoved, nitrogenRemoved, zoneInletKelvin, zoneMeanKelvin);
        }
    }

    /**
     * The oil a bed's rates, heats and capacities are counted per, kg: the feed whole, and the cuts ({@code cuts}, their indices)
     * the hydrogen stream carries with it.
     */
    public static double oil(double[] molarMass, int[] cuts, BedStream feed, BedStream hydrogen) {
        double carried = 0;
        for (int i : cuts) carried += hydrogen.moles()[i] * molarMass[i];
        return feed.mass(molarMass) + carried;
    }

    /**
     * A cycle's result: the share of the intake the effluent's room allowed; the intake (feed and hydrogen) and the quench
     * taken; the moles made by component (signed) and the tags made by carrier (signed, kg); the hydrogen; the heat (J); the
     * effluent; the metals laid in each zone ({@code deposits[zone][class]}, kg, the classes of
     * {@link BedTable#METAL_CLASSES}); the readings; the conditions and the table's notices.
     */
    public record CycleResult(double scale, BedStream intake, BedStream quench, double[] made, double[][] tagsMade, Hydrogen hydrogen, double heat,
                              BedStream effluent, double[][] deposits, Readings readings, Set<Condition> conditions, Set<BedTable.Notice> notices) {
    }

    /** The hydrogen a mole of each compound a catalytic record can free holds, mol (their formulas). */
    private static final java.util.Map<String, Double> PRODUCT_HYDROGEN = java.util.Map.of("HydrogenSulfide", 1.0, "Ammonia", 1.5, "Water", 1.0);

    /** The hydrogen one unit of what {@code law} consumes keeps in the compound it leaves as, mol: an atom of sulfur 1, of nitrogen 1.5, an acid group 2 (two waters). */
    static double productHydrogen(Reaction.Catalytic law) {
        return law.family().products * PRODUCT_HYDROGEN.get(law.makes().orElseThrow());
    }

    /**
     * What a zone's arithmetic reads, found once for an axis and its records and shared by every table on them
     * ({@link BedShared#laws}): the axis's arrays (its own copies) and every index the cycle reads by name (the tags it names,
     * each record's tags and compound, the parts of each tag, each cut's kernel index), so a cycle compares no string. Built
     * where the table is born ({@link BedSolve}): {@link #refusal} names what a record needs that the axis lacks (a compound it
     * makes, a tag it consumes, keeps a part of, becomes or takes hydrogen into, a metal that is neither vanadium nor nickel,
     * the light compounds a crack makes, the hydrogen itself), and a solve on such laws is refused instead of a cycle
     * reading index -1. Read only.
     */
    public static final class Laws {
        final BedTable.Axis axis;
        final List<Reaction> records;
        final double[] mass, tagMass;
        final boolean[] cut;
        final int[] partOf, kernelIndex, cutIndices;
        /** The tags whose mass is not the oil that heat cracks ({@link CrackingPlan#SPENT}, and what a coil cracked already), and which tags follow what cracks by heat. */
        final int[] spent;
        final boolean[] follows;
        /** The resins (-1: none), the tags whose mass the acid sites do not crack ({@link #spent} without the resins), and which tags stay on a cut that cracks there: those, and the metals bound in the asphaltenes. */
        final int resins;
        final int[] uncracked;
        final boolean[] stays;
        /** Each tag's parts, rising. */
        final int[][] parts;
        final int sulfur, nitrogen, given, taken;
        /** Each record's catalytic law (null: none) and its tag and compound indices (-1: none). */
        final Reaction.Catalytic[] law;
        /** Whether each record is thermal cracking; each record's activation energy (J/mol) and the heat of a mole of hydrogen it takes (J). */
        final boolean[] thermal;
        final double[] activation, heat;
        final int[] consumes, part, becomes, makes, saturationTaken, demetallationClass;
        /** The first bound record on each record's consumed tag (-1: none), its holders' tags, each carried tag and its deposit class. */
        final int[] bound;
        final int[][] holders, carried, carriedClass;
        /** The vanadium, nickel and asphaltene records ({@link BedTable#metalRecords}). */
        final int[] metals;
        private final String refusal;

        private Laws(BedTable.Axis axis, List<Reaction> records) {
            this.axis = axis;
            this.records = List.copyOf(records);
            mass = axis.molarMass();
            tagMass = axis.tagMolarMass();
            cut = axis.cut();
            partOf = axis.partOf();
            int n = mass.length, nt = tagMass.length, nr = this.records.size();
            kernelIndex = new int[n];
            for (int i = 0; i < n; i++) kernelIndex[i] = axis.kernelIndex(i);
            cutIndices = axis.cutIndices();
            parts = new int[nt][];
            for (int t = 0; t < nt; t++) {
                int count = 0;
                for (int u = 0; u < nt; u++) if (partOf[u] == t) count++;
                parts[t] = new int[count];
                for (int u = 0, k = 0; u < nt; u++) if (partOf[u] == t) parts[t][k++] = u;
            }
            sulfur = axis.tag("sulfur");
            nitrogen = axis.tag("nitrogen");
            given = axis.tag("hydrogen_given");
            taken = axis.tag("hydrogen_taken");
            law = new Reaction.Catalytic[nr];
            consumes = new int[nr];
            part = new int[nr];
            becomes = new int[nr];
            makes = new int[nr];
            saturationTaken = new int[nr];
            demetallationClass = new int[nr];
            bound = new int[nr];
            holders = new int[nr][];
            carried = new int[nr][];
            carriedClass = new int[nr][];
            var spentTags = new ArrayList<Integer>();
            follows = axis.bound();
            for (String id : java.util.stream.Stream.concat(CrackingPlan.SPENT.stream(), java.util.stream.Stream.of("cracked", CrackingPlan.PAID)).toList()) {
                int t = axis.tag(id);
                if (t < 0) continue;
                spentTags.add(t);
                follows[t] = false;
            }
            spent = spentTags.stream().mapToInt(Integer::intValue).toArray();
            resins = axis.tag("resins");
            uncracked = java.util.Arrays.stream(spent).filter(t -> t != resins).toArray();
            stays = new boolean[nt];
            for (int t : uncracked) stays[t] = true;
            for (int t = 0; t < nt; t++) if (partOf[t] >= 0 && axis.tags().get(t).equals("asphaltene_" + axis.tags().get(partOf[t]))) stays[t] = true;
            thermal = new boolean[nr];
            activation = new double[nr];
            heat = new double[nr];
            var missing = new ArrayList<String>();
            if (axis.hydrogen() < 0) missing.add("the axis has no Hydrogen");
            for (int r = 0; r < nr; r++) {
                consumes[r] = part[r] = becomes[r] = makes[r] = saturationTaken[r] = demetallationClass[r] = bound[r] = -1;
                holders[r] = carried[r] = carriedClass[r] = new int[0];
                String id = this.records.get(r).id();
                if (this.records.get(r).law() instanceof Reaction.Cracking c) {
                    thermal[r] = true;
                    activation[r] = c.activationKelvin() * RateTerms.GAS_CONSTANT;
                    heat[r] = c.heatJoulePerMoleHydrogen();
                    for (var g : c.gas()) lands(missing, id, g.saturated());
                    lands(missing, id, c.lightestLiquid());
                }
                if (!(this.records.get(r).law() instanceof Reaction.Catalytic c)) continue;
                law[r] = c;
                activation[r] = c.activationJoulePerMole();
                heat[r] = c.heatJoulePerMoleHydrogen();
                consumes[r] = c.consumes().map(axis::tag).orElse(-1);
                part[r] = c.part().map(axis::tag).orElse(-1);
                becomes[r] = c.becomes().map(axis::tag).orElse(-1);
                makes[r] = c.makes().map(axis.components()::indexOf).orElse(-1);
                saturationTaken[r] = c.saturation().map(s -> axis.tag(s.taken())).orElse(-1);
                switch (c.family()) {
                    case DESULFURISATION, DENITROGENATION, DEOXYGENATION -> {
                        need(missing, id, "tag", c.consumes(), consumes[r]);
                        need(missing, id, "tag", c.part(), part[r]);
                        need(missing, id, "compound", c.makes(), makes[r]);
                        c.makes().ifPresent(m -> {
                            if (!PRODUCT_HYDROGEN.containsKey(m)) missing.add(id + " makes " + m + ": only HydrogenSulfide, Ammonia and Water");
                        });
                    }
                    case SATURATION -> need(missing, id, "tag", c.saturation().map(Reaction.Catalytic.Saturation::taken), saturationTaken[r]);
                    case DEMETALLATION -> {
                        String metal = c.consumes().orElse("");
                        if (!metal.equals("vanadium") && !metal.equals("nickel")) missing.add(id + " lays " + metal + ": only vanadium and nickel");
                        else demetallationClass[r] = metalClass(metal, false);
                    }
                    case ASPHALTENE_CONVERSION -> {
                        need(missing, id, "tag", c.becomes(), becomes[r]);
                        var tags = new ArrayList<Integer>();
                        var classes = new ArrayList<Integer>();
                        for (String t : c.carried()) {
                            int k = axis.tag(t);
                            if (k < 0) continue;
                            String metal = partOf[k] >= 0 ? axis.tags().get(partOf[k]) : t;
                            if (!metal.equals("vanadium") && !metal.equals("nickel")) {
                                missing.add(id + " carries " + t + " of " + metal + ": only vanadium and nickel");
                                continue;
                            }
                            tags.add(k);
                            classes.add(metalClass(metal, true));
                        }
                        carried[r] = tags.stream().mapToInt(Integer::intValue).toArray();
                        carriedClass[r] = classes.stream().mapToInt(Integer::intValue).toArray();
                    }
                    case HYDROCRACKING -> {
                        for (var g : c.kernel().orElseThrow().lightEnd()) lands(missing, id, g.compound());
                        lands(missing, id, StangelandKernel.PENTANES);
                    }
                }
            }
            for (int r = 0; r < nr; r++) {
                if (law[r] == null) continue;
                for (int o = 0; o < nr; o++) {
                    if (law[o] != null && law[o].bound().isPresent() && law[o].consumes().equals(law[r].consumes())) {
                        bound[r] = o;
                        break;
                    }
                }
                if (law[r].bound().isPresent()) {
                    var held = new ArrayList<Integer>();
                    for (String h : law[r].bound().get().holders()) {
                        int t = axis.tag(h);
                        if (t >= 0) held.add(t);
                    }
                    holders[r] = held.stream().mapToInt(Integer::intValue).toArray();
                }
            }
            metals = BedTable.metalRecords(this.records);
            refusal = missing.isEmpty() ? null : String.join("; ", missing);
        }

        private void lands(List<String> missing, String id, String compound) {
            if (!axis.components().contains(compound)) missing.add(id + " cracks to " + compound + ", which the axis lacks");
        }

        /** Whether record {@code r} cracks cuts into lighter ones: hydrocracking, or thermal cracking. */
        boolean cracks(int r) {
            return thermal[r] || law[r] != null && law[r].family() == Reaction.Catalytic.Family.HYDROCRACKING;
        }

        private static void need(List<String> missing, String id, String what, java.util.Optional<String> name, int index) {
            if (name.isPresent() && index < 0) missing.add(id + " needs " + what + " " + name.get() + ", which the axis lacks");
        }

        /** The shared laws of {@code axis} and {@code records}. */
        public static Laws of(BedTable.Axis axis, List<Reaction> records) {
            return BedShared.laws(axis, records, () -> new Laws(axis, records));
        }

        /** The axis. */
        public BedTable.Axis axis() {
            return axis;
        }

        /** The records, in the table's order. */
        public List<Reaction> records() {
            return records;
        }

        /** What a record needs that the axis lacks; null when nothing. */
        public String refusal() {
            return refusal;
        }
    }

    /** A zone's arithmetic on a stream: the stream after it (its energy the stream's plus the heat), the heat (J), the metals removed by class (kg) and the hydrogen consumed (mol). */
    record Applied(BedStream outlet, double heat, double[] removed, double consumed) {
    }

    /**
     * {@code entries} applied to {@code inlet} at their own extents (no flow or inlet shift), by the cycle's own arithmetic: the
     * bed solve's half-way and outlet compositions, so that the solve and the cycle balance alike.
     */
    static Applied apply(Laws laws, BedTable.Entries entries, BedStream inlet) {
        var work = new Work(inlet);
        double[] removed = zone(laws, entries, work, 1, 0, EnumSet.noneOf(Condition.class));
        var tags = new double[work.tags.length][];
        for (int t = 0; t < tags.length; t++) tags[t] = work.tags[t].clone();
        return new Applied(new BedStream(work.moles.clone(), tags, inlet.enthalpy() + work.heat), work.heat, removed, work.consumed);
    }

    /** A working stream: amounts that the zones change, and the cycle's hydrogen and heat counts. */
    private static final class Work {
        final double[] moles;
        final double[][] tags;
        double heat, consumed, inProducts, takenGained, givenRepaid, cracked;

        Work(BedStream intake) {
            moles = intake.moles().clone();
            tags = new double[intake.tags().length][];
            for (int t = 0; t < tags.length; t++) tags[t] = intake.tags()[t].clone();
        }

        void mole(int i, double delta) {
            moles[i] += delta;
        }

        void tag(int t, int i, double delta) {
            tags[t][i] += delta;
        }

        void add(BedStream s) {
            for (int i = 0; i < moles.length; i++) moles[i] += s.moles()[i];
            for (int t = 0; t < tags.length; t++) for (int i = 0; i < moles.length; i++) tags[t][i] += s.tags()[t][i];
        }
    }

    /**
     * One cycle of {@code table} on {@code taken}, with {@code room} kg of room in the effluent account and the valves and sets
     * of {@code design}. A table whose laws are refused ({@link Laws#refusal}) is not applied: the solve that made it was refused.
     */
    public static CycleResult step(BedTable table, Taken taken, double room, ReactorDesign design) {
        var laws = table.laws();
        if (laws.refusal() != null) throw new IllegalArgumentException("a table on refused laws: " + laws.refusal());
        if (SolverDiagnostics.ENABLED) SolverDiagnostics.bedCycles.increment();
        double[] mass = laws.mass;
        var conditions = EnumSet.noneOf(Condition.class);
        int distributors = design.distributors().size();
        double seconds = taken.seconds();

        // 1. the quench each valve takes, top first, from what the account holds
        double quenchHeld = taken.quench().mass(mass), left = quenchHeld;
        double[] take = new double[distributors];
        for (int d = 0; d < distributors; d++) {
            var valve = design.distributors().get(d);
            double set = design.sets().quenchKilogramsPerSecond()[d] * seconds;
            if (!valve.quench() || !(set > 0)) continue;
            take[d] = Math.min(Math.min(set, valve.valveCapacityKilogramsPerSecond() * seconds), left);
            left -= take[d];
            if (take[d] < set * (1 - QUENCH_TOLERANCE)) conditions.add(Condition.QUENCH_SHORT);
        }

        // 2. the intake scaled by the effluent's room
        BedStream inlet = taken.feed().plus(taken.hydrogen());
        double total = inlet.mass(mass);
        for (double q : take) total += q;
        double scale = total > 0 && room < total ? Math.max(0, room) / total : 1;
        if (scale < 1) conditions.add(Condition.EFFLUENT_FULL);
        BedStream intake = inlet.times(scale);
        for (int d = 0; d < distributors; d++) take[d] *= scale;

        // 3. the cycle's flow against the table's
        var ref = table.reference();
        double feedMass = oil(mass, laws.cutIndices, taken.feed(), taken.hydrogen()) * scale, feedFlow = feedMass / seconds;
        double flowRatio = feedFlow > 0 && ref.feedKilogramsPerSecond() > 0 ? ref.feedKilogramsPerSecond() / feedFlow : 1;

        var work = new Work(intake);
        var quench = BedStream.empty(mass.length, tagMass(laws));
        double quenchEnergy = 0;
        int zones = table.zones().size();
        double[][] deposits = new double[zones][];
        double[] zoneInlet = new double[zones], zoneProfile = new double[zones];
        for (int z = 0; z < zones; z++) {
            var zone = table.zones().get(z);
            if (z > 0 && take[z - 1] > 0 && quenchHeld > 0) {
                var q = taken.quench().times(take[z - 1] / quenchHeld);
                // the quench enters with the energy its account gave (its share of what the account holds), so the account's
                // debit and the effluent's credit are one amount (W2: the engine's books close to the joule)
                double energy = q.enthalpy();
                quench = quench.plus(q);
                quenchEnergy += energy;
                work.add(q);
            }
            // the zone's own shift: the stream reaching it against the table zone's inlet scaled to this cycle's oil, its
            // hydrogen beyond the table's at pure hydrogen's molar enthalpy at the zone's temperature, over the heat capacity of
            // the two (hydrogen alone with no oil); none where the table knows no heat capacity of its zone
            double known = feedMass * zone.inletCapacityPerFeed(), capacity = known, shift = 0;
            if (feedMass == 0 || known > 0) {
                double expected = feedMass > 0 ? feedMass * zone.inletEnthalpyPerFeed() : 0;
                if (Double.isFinite(zone.hydrogenMolarEnthalpy())) {
                    double more = work.moles[laws.axis.hydrogen()] - (feedMass > 0 ? feedMass * zone.inletHydrogenPerFeed() : 0);
                    expected += more * zone.hydrogenMolarEnthalpy();
                    capacity += more * HYDROGEN_CAPACITY;
                }
                if (capacity > 0) shift = (intake.enthalpy() + quenchEnergy + work.heat - expected) / capacity;
            }
            double rated = Math.max(-SHIFT_BOUND, Math.min(SHIFT_BOUND, shift));
            if (rated != shift) conditions.add(Condition.SHIFT_BOUNDED);
            double heatBefore = work.heat;
            deposits[z] = zone(laws, zone.entries(), work, flowRatio, rated, conditions);
            zoneInlet[z] = zone.inletKelvin() + rated;
            // the table zone's temperature profile over its inlet, times this cycle's heat over the table's and the table's
            // heat capacity over this cycle's
            double perKilogram = feedMass > 0 ? (work.heat - heatBefore) / feedMass : 0;
            zoneProfile[z] = (zone.heatPerKilogram() > 0 ? perKilogram / zone.heatPerKilogram() : 1) * (known > 0 && capacity > 0 ? known / capacity : 1);
        }

        // 5. the effluent: the worked stream itself (the shortages bound it, so nothing in it is below 0), and what was made its
        // difference from everything taken, in one fixed order
        int n = mass.length, tags = tagMass(laws);
        var moles = work.moles.clone();
        var made = new double[n];
        for (int i = 0; i < n; i++) made[i] = moles[i] - intake.moles()[i] - quench.moles()[i];
        var tagged = new double[tags][];
        var tagsMade = new double[tags][n];
        for (int t = 0; t < tags; t++) {
            tagged[t] = work.tags[t].clone();
            for (int i = 0; i < n; i++) tagsMade[t][i] = tagged[t][i] - intake.tags()[t][i] - quench.tags()[t][i];
        }
        var effluent = new BedStream(moles, tagged, intake.enthalpy() + quenchEnergy + work.heat);

        var readings = readings(table, laws, design, take, seconds, zoneInlet, zoneProfile, intake, quench, effluent);
        var hydrogen = new Hydrogen(work.consumed, work.inProducts, work.takenGained, work.givenRepaid, work.cracked);
        return new CycleResult(scale, intake, quench, made, tagsMade, hydrogen, work.heat, effluent, deposits, readings, conditions, table.notices());
    }

    private static int tagMass(Laws laws) {
        return laws.tagMass.length;
    }

    /** A conversion's extent at the cycle's flow and inlet shift; an extent of 0 stays 0 (no Arrhenius factor read). */
    private static double extent(double extent, double kelvin, double activation, double flowRatio, double shift) {
        if (extent == 0) return 0;
        return extent * flowRatio * RateTerms.arrhenius(activation, kelvin, kelvin + shift);
    }

    /** Whether {@code mask} has no bit. */
    private static boolean none(long[] mask) {
        for (long m : mask) if (m != 0) return false;
        return true;
    }

    /**
     * Zone {@code zone} on the working stream: the heteroatoms, metals, asphaltenes and saturation from the zone's inlet, then
     * cracking on what they leave, all scaled to the hydrogen held. Returns the metals removed by class (kg). The planned
     * conversions are kept in primitive columns, at most one a value (a record on a carrier).
     */
    private static double[] zone(Laws laws, BedTable.Entries entries, Work work, double flowRatio, double shift, Set<Condition> conditions) {
        double[] mass = laws.mass;
        int H = laws.axis.hydrogen();
        double hydrogenMass = mass[H];
        var records = laws.records;
        int nr = records.size(), n = mass.length, words = BedTable.words(n);
        long[] mask = entries.mask();
        double[] values = entries.values();
        // no entry (a table solved with no oil, a zone with no catalyst: BedTable.Entries.none, no bit and no value): the zone
        // converts nothing. Bits with no values are a broken table, and fail the cycle.
        if (values.length == 0 && none(mask)) return new double[BedTable.METAL_CLASSES];
        double kelvin = entries.kelvin();
        int capacity = values.length + n * laws.metals.length;
        int[] planCarrier = new int[capacity], planRecord = new int[capacity];
        double[] planPerAtom = new double[capacity], planAmount = new double[capacity];
        int plans = 0;
        double needA = 0;
        int at = 0;
        // the sulfur, nitrogen and acid classes, then saturation, then the metals and asphaltenes carrier by carrier (the table's order)
        for (int pass = 0; pass < 2; pass++) {
            for (int r = 0; r < nr; r++) {
                var law = laws.law[r];
                if (law == null) continue;
                var family = law.family();
                boolean classes = family.freesCompound();
                if (pass == 0 ? !classes : family != Reaction.Catalytic.Family.SATURATION) continue;
                for (int c = 0; c < n; c++) {
                    if (!BedTable.bit(mask, r, words, c)) continue;
                    double extent = pass == 0 ? values[at++] : 1, perAtom = pass == 0 ? values[at++] : 0, target = pass == 0 ? 0 : values[at++];
                    double x = -DeterministicMath.expm1(-extent(extent, kelvin, law.activationJoulePerMole(), flowRatio, shift));
                    double amount, hydrogen = 0;
                    if (pass == 1) {
                        int taken = laws.saturationTaken[r], given = laws.consumes[r];
                        double held = (taken < 0 ? 0 : work.tags[taken][c]) - (given < 0 ? 0 : work.tags[given][c]);
                        double cut = work.moles[c] * mass[c];
                        amount = Math.max(0, target * cut - held) * x;
                        hydrogen = amount / hydrogenMass;
                    } else {
                        amount = classAmount(laws, r, c, work.tags) * x;
                        if (laws.makes[r] >= 0) hydrogen = amount / laws.tagMass[laws.consumes[r]] * perAtom;
                    }
                    planCarrier[plans] = c;
                    planRecord[plans] = r;
                    planPerAtom[plans] = perAtom;
                    planAmount[plans++] = amount;
                    needA += hydrogen;
                }
            }
        }
        int[] metals = laws.metals;
        double[] metalExtent = new double[metals.length];
        for (int q = 0; q < metals.length; q++) if (metals[q] >= 0) metalExtent[q] = values[at++];
        for (int c = 0; c < n; c++) {
            for (int q = 0; q < metals.length; q++) {
                int r = metals[q];
                if (r < 0 || !BedTable.bit(mask, r, words, c)) continue;
                double x = -DeterministicMath.expm1(-extent(metalExtent[q], kelvin, laws.law[r].activationJoulePerMole(), flowRatio, shift));
                planCarrier[plans] = c;
                planRecord[plans] = r;
                planPerAtom[plans] = 0;
                planAmount[plans++] = classAmount(laws, r, c, work.tags) * x;
                // demetallation and the asphaltenes' conversion take no hydrogen
            }
        }
        // the cracks, record by record and cut by cut
        var crackRecord = new int[n * Math.max(1, nr)];
        var crackCut = new int[crackRecord.length];
        var crackExtent = new double[crackRecord.length];
        int nc = 0;
        for (int r = 0; r < nr; r++) {
            if (!laws.cracks(r)) continue;
            for (int c = 0; c < n; c++) {
                if (!BedTable.bit(mask, r, words, c)) continue;
                crackRecord[nc] = r;
                crackCut[nc] = c;
                crackExtent[nc++] = values[at++];
            }
        }
        if (at != values.length) throw new IllegalStateException("a zone's entries read " + at + " of " + values.length + " values");
        int[] kernelIndex = laws.kernelIndex;
        // cracking's need at the full share, on the stream the heteroatoms would leave: an estimate for the common share
        double needB = 0;
        for (int k = 0; k < nc; k++) {
            int r = crackRecord[k];
            double x = -DeterministicMath.expm1(-extent(crackExtent[k], kelvin, laws.activation[r], flowRatio, shift));
            needB += cracking(laws, r, crackCut[k], work) * x * rows(laws, entries, r).hydrogenPerKilogram(kernelIndex[crackCut[k]]) / hydrogenMass;
        }
        double held = Math.max(0, work.moles[H]);
        double share = 1;
        if (needA + needB > held) {
            share = held / (needA + needB) * (1 - 1e-12);
            conditions.add(Condition.HYDROGEN_SHORT);
        }
        double[] removed = new double[BedTable.METAL_CLASSES];
        for (int p = 0; p < plans; p++) apply(laws, planCarrier[p], planRecord[p], planPerAtom[p], planAmount[p], share, work, removed);
        // cracking on what the heteroatoms left, at the common share or what hydrogen is left
        // the heaviest cut first: a lighter cut's extent acts on what reached it, its own and what the heavier cuts made of it
        // (series cracking, as the solve marches it). The hydrogen needed is counted on a dry run of the same order.
        // need: at the full share; most: what a smaller share takes per unit of it at the most, as a second crack of one cut then finds more left of it
        double left = Math.max(0, work.moles[H]), need = 0, most = 0;
        // the cracks by kernel index falling, ties in their order (a stable insertion sort)
        int[] order = new int[nc];
        for (int k = 0; k < nc; k++) {
            int o = k;
            while (o > 0 && kernelIndex[crackCut[order[o - 1]]] < kernelIndex[crackCut[k]]) {
                order[o] = order[o - 1];
                o--;
            }
            order[o] = k;
        }
        double[] x = new double[nc], extra = new double[mass.length], gone = new double[mass.length];
        int[] cuts = laws.cutIndices;
        for (int o = 0; o < nc; o++) {
            int k = order[o], j = crackCut[k], own = kernelIndex[j], r = crackRecord[k];
            var rows = rows(laws, entries, r);
            double g = rows.hydrogenPerKilogram(own);
            x[k] = -DeterministicMath.expm1(-extent(crackExtent[k], kelvin, laws.activation[r], flowRatio, shift)) * share;
            double reached = cracking(laws, r, j, work) + extra[j], cracked = Math.max(0, reached - gone[j]) * x[k];
            need += cracked * g / hydrogenMass;
            most += reached * x[k] * g / hydrogenMass;
            gone[j] += cracked;
            var row = rows.row(own);
            double rowShare = 1 - row.kept();
            if (!(rowShare > 0)) continue;
            int first = row.lights();
            for (int e = first; e < row.entries() - 1; e++) if (e - first != own) extra[cuts[e - first]] += cracked * (1 + g) * row.entry(e) / rowShare;
        }
        double cut = 1;
        if (need > left) {
            cut = left / most * (1 - 1e-12);
            conditions.add(Condition.HYDROGEN_SHORT);
        }
        for (int o = 0; o < nc; o++) {
            int k = order[o], j = crackCut[k], r = crackRecord[k];
            crack(laws, r, j, rows(laws, entries, r), cracking(laws, r, j, work) * x[k] * cut, work);
        }
        return removed;
    }

    /** The rows record {@code r}, a cracking one, cracks by. */
    private static BedTable.CrackRows rows(Laws laws, BedTable.Entries entries, int r) {
        return laws.thermal[r] ? entries.thermal() : entries.kernel();
    }

    /** The kilograms of cut {@code j} that record {@code r} acts on: the cut without the tags whose mass it does not crack ({@link Laws#spent} by heat, {@link Laws#uncracked} on the acid sites). */
    private static double cracking(Laws laws, int r, int j, Work work) {
        return crackable(laws, r, j, work.moles[j] * laws.mass[j], work.tags);
    }

    /** {@link #cracking} of {@code cutMass} kilograms of cut {@code j} that hold {@code tags}. */
    static double crackable(Laws laws, int r, int j, double cutMass, double[][] tags) {
        for (int t : laws.thermal[r] ? laws.spent : laws.uncracked) cutMass -= Math.max(0, tags[t][j]);
        return Math.max(0, cutMass);
    }

    /**
     * The kilograms of record {@code record}'s class on {@code carrier}: a part tag's share (parts scaled down to their parent
     * where they exceed it, K1's decision); the bound class, {@code capacity × holders}, at most what the parts leave; the free
     * class, what the parts and the bound class leave; the asphaltenes.
     */
    static double classAmount(Laws laws, int record, int carrier, double[][] tags) {
        var law = laws.law[record];
        int parent = laws.consumes[record];
        if (parent < 0) return 0;
        double whole = Math.max(0, tags[parent][carrier]);
        if (law.family() == Reaction.Catalytic.Family.ASPHALTENE_CONVERSION) return whole;
        double parts = 0;
        for (int t : laws.parts[parent]) parts += Math.max(0, tags[t][carrier]);
        double partScale = parts > whole ? whole / parts : 1;
        if (law.part().isPresent()) {
            int part = laws.part[record];
            return part < 0 ? 0 : Math.max(0, tags[part][carrier]) * partScale;
        }
        double free = Math.max(0, whole - parts * partScale);
        double bound = 0;
        int b = laws.bound[record];
        if (b >= 0) {
            double holders = 0;
            for (int t : laws.holders[b]) holders += Math.max(0, tags[t][carrier]);
            bound = Math.min(free, laws.law[b].bound().get().capacity() * holders);
        }
        return law.bound().isPresent() ? bound : free - bound;
    }

    /** Applies one planned conversion, record {@code r} on carrier {@code c} of {@code planned} at the full share, at {@code share}. */
    private static void apply(Laws laws, int c, int r, double perAtom, double planned, double share, Work work, double[] removed) {
        double[] mass = laws.mass;
        int H = laws.axis.hydrogen();
        double amount = planned * share;
        if (!(amount > 0)) return;
        var law = laws.law[r];
        if (law.family() != Reaction.Catalytic.Family.SATURATION) {
            // A tag's classes are planned as shares of what came in: together they can pass it by a rounding, so each takes at most what is left.
            amount = Math.min(amount, work.tags[laws.consumes[r]][c]);
            if (!(amount > 0)) return;
        }
        switch (law.family()) {
            case DESULFURISATION, DENITROGENATION, DEOXYGENATION -> {
                int parent = laws.consumes[r];
                work.tag(parent, c, -amount);
                if (law.part().isPresent()) {
                    int part = laws.part[r];
                    work.tag(part, c, -Math.min(amount, Math.max(0, work.tags[part][c])));
                }
                int product = laws.makes[r];
                double atoms = amount / laws.tagMass[parent], made = atoms * law.family().products, kept = productHydrogen(law);
                double hydrogen = atoms * perAtom;
                double stays = (hydrogen - atoms * kept) * mass[H];
                work.mole(product, made);
                work.mole(H, -hydrogen);
                work.inProducts += atoms * kept;
                work.consumed += hydrogen;
                double cutChange = -(made * mass[product] - atoms * kept * mass[H]) + stays;
                work.mole(c, cutChange / mass[c]);
                hold(laws, work, c, stays);
                work.heat += hydrogen * law.heatJoulePerMoleHydrogen();
            }
            case DEMETALLATION -> {
                int parent = laws.consumes[r];
                work.tag(parent, c, -amount);
                work.mole(c, -amount / mass[c]);
                removed[laws.demetallationClass[r]] += amount;
            }
            case ASPHALTENE_CONVERSION -> {
                int asphaltenes = laws.consumes[r];
                double x = amount / Math.max(Double.MIN_NORMAL, work.tags[asphaltenes][c]);
                work.tag(asphaltenes, c, -amount);
                if (laws.becomes[r] >= 0) work.tag(laws.becomes[r], c, amount);
                int[] carried = laws.carried[r];
                for (int k = 0; k < carried.length; k++) {
                    int part = carried[k], whole = laws.partOf[part];
                    double metal = Math.max(0, work.tags[part][c]) * Math.min(1, x);
                    if (whole >= 0) metal = Math.min(metal, Math.max(0, work.tags[whole][c]));
                    work.tag(part, c, -metal);
                    if (whole >= 0) work.tag(whole, c, -metal);
                    work.mole(c, -metal / mass[c]);
                    removed[laws.carriedClass[r][k]] += metal;
                }
            }
            case SATURATION -> {
                double moles = amount / mass[H];
                work.mole(H, -moles);
                work.consumed += moles;
                work.mole(c, amount / mass[c]);
                hold(laws, work, c, amount);
                work.heat += moles * law.heatJoulePerMoleHydrogen();
            }
            case HYDROCRACKING -> throw new IllegalStateException("hydrocracking is a crack, not a conversion");
        }
    }

    /** The hydrogen {@code kilograms} that stays on carrier {@code c}: {@code hydrogen_given} repaid first, then {@code hydrogen_taken}. */
    private static void hold(Laws laws, Work work, int c, double kilograms) {
        int given = laws.given, taken = laws.taken;
        double repaid = given < 0 ? 0 : Math.min(kilograms, Math.max(0, work.tags[given][c]));
        if (repaid > 0) work.tag(given, c, -repaid);
        if (taken >= 0) work.tag(taken, c, kilograms - repaid);
        work.givenRepaid += repaid;
        work.takenGained += kilograms - repaid;
    }

    /** The deposit class of a metal tag: free or in asphaltenes, vanadium or nickel. */
    static int metalClass(String metal, boolean asphaltene) {
        int base = switch (metal) {
            case "vanadium" -> 0;
            case "nickel" -> 1;
            default -> throw new IllegalArgumentException("a deposit of " + metal + ": only nickel and vanadium");
        };
        return asphaltene ? base + 2 : base;
    }

    /** Cracks {@code cracked} kg of a cut: products by the cut's row over its cracked share, the hydrogen they take, the tags following the product cuts by mass ({@link Laws#follows} by heat; on the acid sites all but {@link Laws#stays}, and the resins crack too). */
    private static void crack(Laws laws, int record, int j, BedTable.CrackRows rows, double cracked, Work work) {
        if (!(cracked > 0)) return;
        var axis = laws.axis;
        double[] mass = laws.mass;
        int H = axis.hydrogen();
        var row = rows.row(laws.kernelIndex[j]);
        int first = row.lights(), own = laws.kernelIndex[j] + first;
        int[] cuts = laws.cutIndices;
        double cutMass = work.moles[j] * mass[j], reacting = cracking(laws, record, j, work);
        double hydrogen = cracked * rows.hydrogenPerKilogram(laws.kernelIndex[j]), products = cracked + hydrogen, share = 1 - row.kept();
        int entries = row.entries(), keptEntry = entries - 1, largest = -1;
        for (int k = 0; k < keptEntry; k++) if (k != own && (largest < 0 || row.entry(k) > row.entry(largest))) largest = k;
        double[] made = new double[keptEntry];
        double others = 0;
        for (int k = 0; k < keptEntry; k++) {
            if (k == largest || k == own) continue;
            made[k] = products * row.entry(k) / share;
            others += made[k];
        }
        made[largest] = products - others;
        double toCuts = 0;
        for (int k = 0; k < keptEntry; k++) {
            if (made[k] == 0) continue;
            int target = k < first ? rows.light(k) : cuts[k - first];
            work.mole(target, made[k] / mass[target]);
            if (k >= first) toCuts += made[k];
        }
        // the whole cut, where a rounding would take more than it holds: its tags then follow whole too
        boolean whole = cracked / mass[j] >= work.moles[j];
        work.mole(j, whole ? -work.moles[j] : -cracked / mass[j]);
        double moles = hydrogen / mass[H];
        work.mole(H, -moles);
        work.consumed += moles;
        work.heat += moles * laws.heat[record];
        // what the products' formulas hold beyond the hydrogen taken stays missing on the cut; what is taken beyond them stays on it
        double given = cracked * rows.givenPerKilogram(laws.kernelIndex[j]);
        work.cracked += hydrogen + Math.min(0, given);
        if (given < 0) hold(laws, work, j, -given);
        else if (given > 0 && laws.given >= 0) work.tag(laws.given, j, given);
        boolean heat = laws.thermal[record];
        if (!heat && laws.resins >= 0) work.tag(laws.resins, j, -work.tags[laws.resins][j] * (whole ? 1 : Math.min(1, cracked / reacting)));
        if (!(toCuts > 0) || !(cutMass > 0)) return;
        double moved = whole ? 1 : Math.min(1, cracked / cutMass);
        int lastCut = -1;
        for (int k = first; k < keptEntry; k++) if (made[k] > 0) lastCut = k;
        for (int t = 0; t < work.tags.length; t++) {
            double carried = work.tags[t][j];
            if (heat ? !laws.follows[t] : t == laws.resins || laws.stays[t] && !whole) continue;
            // a metal's part in the asphaltenes stays, so the free metal alone follows
            if (!heat && !whole) for (int part : laws.parts[t]) if (laws.stays[part]) carried = Math.max(0, carried - Math.max(0, work.tags[part][j]));
            carried *= moved;
            if (carried == 0) continue;
            work.tag(t, j, -carried);
            double rest = carried;
            for (int k = first; k < keptEntry; k++) {
                if (!(made[k] > 0)) continue;
                double part = k == lastCut ? rest : Math.min(carried * made[k] / toCuts, rest);
                work.tag(t, cuts[k - first], part);
                rest -= part;
            }
        }
    }

    /**
     * The readings: each zone's wells, mean and rise from its own inlet temperature ({@code inlet}), the table zone's profile
     * over its inlet times {@code profile}; the bed's mean the zones' means weighted by each zone's catalyst (by zone where the
     * design holds none).
     */
    private static Readings readings(BedTable table, Laws laws, ReactorDesign design, double[] take, double seconds, double[] inlet, double[] profile,
                                     BedStream intake, BedStream quench, BedStream effluent) {
        int zones = table.zones().size();
        double[] rise = new double[zones], means = new double[zones];
        int count = 0;
        for (var zone : table.zones()) count += zone.wellKelvin().length;
        var wells = new double[count];
        int w = 0;
        double sum = 0, weights = 0, plain = 0;
        double drop = 0;
        for (int z = 0; z < zones; z++) {
            var zone = table.zones().get(z);
            rise[z] = (zone.outletKelvin() - zone.inletKelvin()) * profile[z];
            for (double well : zone.wellKelvin()) wells[w++] = inlet[z] + (well - zone.inletKelvin()) * profile[z];
            means[z] = inlet[z] + (zone.meanKelvin() - zone.inletKelvin()) * profile[z];
            double kg = z < design.zones().size() ? Math.max(0, design.zones().get(z).catalystKilograms()) : 0;
            sum += kg * means[z];
            weights += kg;
            plain += means[z];
            drop += zone.pressureDrop();
        }
        var flows = new double[take.length];
        for (int d = 0; d < take.length; d++) flows[d] = take[d] / seconds;
        double average = weights > 0 ? sum / weights : plain / zones;
        return new Readings(wells, rise, average, drop, flows, removed(laws.sulfur, intake, quench, effluent), removed(laws.nitrogen, intake, quench, effluent), inlet, means);
    }

    private static double removed(int tag, BedStream intake, BedStream quench, BedStream effluent) {
        if (tag < 0) return 0;
        double in = intake.tag(tag) + quench.tag(tag);
        return in > 0 ? 1 - effluent.tag(tag) / in : 0;
    }
}
