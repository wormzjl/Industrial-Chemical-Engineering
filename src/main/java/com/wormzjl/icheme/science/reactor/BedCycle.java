package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * One cycle of a running bed (K3.9; plan 5.3): arithmetic on a {@link BedTable}, no property call. The order:
 * <ol>
 * <li>each distributor's quench at its valve's flow set, bounded by the valve's capacity and by what the quench account holds
 * (top first; {@code QUENCH_SHORT}): the cycle never looks for a flow that meets a temperature (the owner, 2026-12-12);</li>
 * <li>the intake (feed, hydrogen and the quench taken) scaled by the effluent's room ({@code EFFLUENT_FULL});</li>
 * <li>each extent rescaled to the cycle's feed flow ({@code k τ} with 1 / flow) and inlet temperature (its Arrhenius factor on
 * the shift of the mixed inlet's enthalpy over the table's heat capacity), conversions {@code 1 - exp(-k τ)};</li>
 * <li>zone by zone, the quench mixed in at the table's prices, then the heteroatoms, metals, asphaltenes and saturation,
 * then cracking, every conversion scaled by the share of the hydrogen needed that the zone holds ({@code HYDROGEN_SHORT});</li>
 * <li>the effluent: the worked stream (moles, tags), which the shortages keep at or above 0, and the energy taken plus the
 * heat; what was made is its difference from everything taken.</li>
 * </ol>
 *
 * <p>Closure (plan 4.3): a sulfur or nitrogen atom leaves its cut as hydrogen sulfide or ammonia with the hydrogen of that
 * compound; the hydrogen a record's route takes beyond it stays on the oil, repaying {@code hydrogen_given} before
 * {@code hydrogen_taken} grows, and adds its mass to the cut. Metals leave the oil to the slices' deposit. Asphaltenes become
 * resins, mass for mass, and their metals go to the deposit. A cracked kilogram becomes {@code 1 + g} kilograms of products,
 * {@code g} the hydrogen it takes; its tags follow the product cuts by mass. The cut's mass change is the balance of the
 * compounds' molar masses, so the mass closes to rounding; the hydrogen consumed is the sum of its four terms.
 */
public final class BedCycle {
    private BedCycle() {
    }

    /** A cycle's conditions. */
    public enum Condition { HYDROGEN_SHORT, EFFLUENT_FULL, QUENCH_SHORT }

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
     * (K, its slices'), the pressure drop (Pa), each quench valve's flow (kg/s), and the shares of the sulfur and nitrogen
     * removed.
     */
    public record Readings(double[] wellKelvin, double[] zoneRise, double averageKelvin, double pressureDrop, double[] quenchKilogramsPerSecond,
                           double sulfurRemoved, double nitrogenRemoved) {
    }

    /**
     * A cycle's result: the share of the intake the effluent's room allowed; the intake (feed and hydrogen) and the quench
     * taken; the moles made by component (signed) and the tags made by carrier (signed, kg); the hydrogen; the heat (J); the
     * effluent; the metals laid on each slice ({@code deposits[zone][slice][class]}, kg, the classes of
     * {@link BedTable#METAL_CLASSES}); the readings; the conditions and the table's notices.
     */
    public record CycleResult(double scale, BedStream intake, BedStream quench, double[] made, double[][] tagsMade, Hydrogen hydrogen, double heat,
                              BedStream effluent, double[][][] deposits, Readings readings, Set<Condition> conditions, Set<BedTable.Notice> notices) {
    }

    /** The hydrogen a mole of the atom keeps in the compound it leaves as: hydrogen sulfide 1, ammonia 1.5 (their formulas). */
    static double productHydrogen(String compound) {
        return switch (compound) {
            case "HydrogenSulfide" -> 1;
            case "Ammonia" -> 1.5;
            default -> throw new IllegalArgumentException("a catalytic record makes " + compound + ": only HydrogenSulfide and Ammonia");
        };
    }

    /** The bed's axis and its catalytic records: what a zone's arithmetic reads. */
    record Laws(BedTable.Axis axis, List<Reaction> records) {
    }

    /** A zone's arithmetic on a stream: the stream after it (its energy the stream's plus the heat), the heat (J), the metals removed by class (kg) and the hydrogen consumed (mol). */
    record Applied(BedStream outlet, double heat, double[] removed, double consumed) {
    }

    /**
     * {@code conversions} and {@code cracks} applied to {@code inlet} at their own extents (no flow or inlet shift), by the
     * cycle's own arithmetic: the bed solve's half-way and outlet compositions, so that the solve and the cycle balance alike.
     */
    static Applied apply(Laws laws, List<BedTable.Conversion> conversions, List<BedTable.Crack> cracks, BedStream inlet) {
        var work = new Work(inlet);
        double[] removed = zone(laws, conversions, cracks, work, 1, 0, EnumSet.noneOf(Condition.class));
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
     * of {@code design}.
     */
    public static CycleResult step(BedTable table, Taken taken, double room, ReactorDesign design) {
        var axis = table.axis();
        double[] mass = axis.molarMass();
        var conditions = EnumSet.noneOf(Condition.class);
        int distributors = design.distributors().size();
        double seconds = taken.seconds();

        // 1. the quench each valve takes, top first, from what the account holds
        double quenchHeld = taken.quench().mass(mass), left = quenchHeld;
        double[] take = new double[distributors];
        for (int d = 0; d < distributors; d++) {
            var valve = design.distributors().get(d);
            double set = design.sets().quenchKilogramsPerSecond().get(d) * seconds;
            if (!valve.quench() || !(set > 0)) continue;
            take[d] = Math.min(Math.min(set, valve.valveCapacityKilogramsPerSecond() * seconds), left);
            left -= take[d];
            if (take[d] < set) conditions.add(Condition.QUENCH_SHORT);
        }

        // 2. the intake scaled by the effluent's room
        BedStream inlet = taken.feed().plus(taken.hydrogen());
        double total = inlet.mass(mass);
        for (double q : take) total += q;
        double scale = total > 0 && room < total ? Math.max(0, room) / total : 1;
        if (scale < 1) conditions.add(Condition.EFFLUENT_FULL);
        BedStream intake = inlet.times(scale);
        for (int d = 0; d < distributors; d++) take[d] *= scale;

        // 3. the cycle's flow and inlet temperature against the table's
        var ref = table.reference();
        double feedFlow = taken.feed().mass(mass) * scale / seconds;
        double flowRatio = feedFlow > 0 && ref.feedKilogramsPerSecond() > 0 ? ref.feedKilogramsPerSecond() / feedFlow : 1;
        double intakeMass = intake.mass(mass);
        double shift = intakeMass > 0 && ref.inletHeatCapacity() > 0 ? (intake.enthalpy() / intakeMass - ref.inletEnthalpyPerKilogram()) / ref.inletHeatCapacity() : 0;

        var work = new Work(intake);
        var laws = new Laws(table.axis(), table.records());
        var quench = BedStream.empty(mass.length, axis.tags().size());
        double quenchEnergy = 0;
        int zones = table.zones().size();
        double[][][] deposits = new double[zones][][];
        double[] zoneHeat = new double[zones];
        for (int z = 0; z < zones; z++) {
            var zone = table.zones().get(z);
            if (z > 0 && take[z - 1] > 0 && quenchHeld > 0) {
                var q = taken.quench().times(take[z - 1] / quenchHeld);
                double energy;
                if (zone.quench().isPresent()) {
                    energy = 0;
                    for (int i = 0; i < mass.length; i++) energy += q.moles()[i] * zone.quench().get().price()[i];
                } else energy = q.enthalpy();
                quench = quench.plus(new BedStream(q.moles(), q.tags(), energy));
                quenchEnergy += energy;
                work.add(q);
            }
            double heatBefore = work.heat;
            double[] removed = zone(laws, zone.conversions(), zone.cracks(), work, flowRatio, shift, conditions);
            zoneHeat[z] = work.heat - heatBefore;
            int slices = zone.depositShares().length;
            deposits[z] = new double[slices][BedTable.METAL_CLASSES];
            for (int k = 0; k < BedTable.METAL_CLASSES; k++) {
                double rest = removed[k];
                for (int s = 0; s < slices; s++) {
                    double share = s == slices - 1 ? rest : removed[k] * zone.depositShares()[s][k];
                    deposits[z][s][k] = share;
                    rest -= share;
                }
            }
        }

        // 5. the effluent: the worked stream itself (the shortages bound it, so nothing in it is below 0), and what was made its
        // difference from everything taken, in one fixed order
        int n = mass.length, tags = axis.tags().size();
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

        var readings = readings(table, take, seconds, feedFlow, shift, zoneHeat, intake, quench, effluent);
        var hydrogen = new Hydrogen(work.consumed, work.inProducts, work.takenGained, work.givenRepaid, work.cracked);
        return new CycleResult(scale, intake, quench, made, tagsMade, hydrogen, work.heat, effluent, deposits, readings, conditions, table.notices());
    }

    /** A conversion's extent at the cycle's flow and inlet shift. */
    private static double extent(double extent, double kelvin, double activation, double flowRatio, double shift) {
        return extent * flowRatio * RateTerms.arrhenius(activation, kelvin, kelvin + shift);
    }

    /** One planned conversion: the amount it removes at the full share (kg of its tag, or kg of hydrogen for saturation) and the hydrogen it takes (mol). */
    private record Plan(BedTable.Conversion conversion, Reaction.Catalytic law, double amount, double hydrogen) {
    }

    /**
     * Zone {@code zone} on the working stream: the heteroatoms, metals, asphaltenes and saturation from the zone's inlet, then
     * cracking on what they leave, all scaled to the hydrogen held. Returns the metals removed by class (kg).
     */
    private static double[] zone(Laws table, List<BedTable.Conversion> conversions, List<BedTable.Crack> crackList, Work work, double flowRatio, double shift, Set<Condition> conditions) {
        var axis = table.axis();
        double[] mass = axis.molarMass();
        double hydrogenMass = mass[axis.hydrogen()];
        var plans = new java.util.ArrayList<Plan>();
        double needA = 0;
        for (var c : conversions) {
            var law = (Reaction.Catalytic) table.records().get(c.record()).law();
            double x = -DeterministicMath.expm1(-extent(c.extent(), c.kelvin(), c.activation(), flowRatio, shift));
            double amount, hydrogen = 0;
            if (law.family() == Reaction.Catalytic.Family.SATURATION) {
                int taken = axis.tag(law.saturation().orElseThrow().taken()), given = axis.tag(law.consumes().orElseThrow());
                double held = (taken < 0 ? 0 : work.tags[taken][c.carrier()]) - (given < 0 ? 0 : work.tags[given][c.carrier()]);
                double cut = work.moles[c.carrier()] * mass[c.carrier()];
                amount = Math.max(0, c.target() * cut - held) * x;
                hydrogen = amount / hydrogenMass;
            } else {
                amount = classAmount(table, law, c.carrier(), work.tags) * x;
                if (law.makes().isPresent()) hydrogen = amount / axis.tagMolarMass()[axis.tag(law.consumes().orElseThrow())] * c.hydrogen();
            }
            plans.add(new Plan(c, law, amount, hydrogen));
            needA += hydrogen;
        }
        // cracking's need at the full share, on the stream the heteroatoms would leave: an estimate for the common share
        double needB = 0;
        for (var k : crackList) {
            double x = -DeterministicMath.expm1(-extent(k.extent(), k.kelvin(), k.activation(), flowRatio, shift));
            needB += work.moles[k.cut()] * mass[k.cut()] * x * k.hydrogenPerKilogram() / hydrogenMass;
        }
        double held = Math.max(0, work.moles[axis.hydrogen()]);
        double share = 1;
        if (needA + needB > held) {
            share = held / (needA + needB) * (1 - 1e-12);
            conditions.add(Condition.HYDROGEN_SHORT);
        }
        double[] removed = new double[BedTable.METAL_CLASSES];
        for (var p : plans) apply(table, p, share, work, removed);
        // cracking on what the heteroatoms left, at the common share or what hydrogen is left
        // the heaviest cut first: a lighter cut's extent acts on what reached it, its own and what the heavier cuts made of it
        // (series cracking, as the solve marches it). The hydrogen needed is counted on a dry run of the same order.
        double left = Math.max(0, work.moles[axis.hydrogen()]), need = 0;
        int n = crackList.size();
        Integer[] order = new Integer[n];
        for (int k = 0; k < n; k++) order[k] = k;
        java.util.Arrays.sort(order, (p, q) -> Integer.compare(axis.kernelIndex(crackList.get(q).cut()), axis.kernelIndex(crackList.get(p).cut())));
        double[] x = new double[n], extra = new double[mass.length];
        int[] cuts = axis.cutIndices();
        for (int o = 0; o < n; o++) {
            int k = order[o];
            var crack = crackList.get(k);
            x[k] = -DeterministicMath.expm1(-extent(crack.extent(), crack.kelvin(), crack.activation(), flowRatio, shift)) * share;
            double cracked = (Math.max(0, work.moles[crack.cut()] * mass[crack.cut()]) + extra[crack.cut()]) * x[k];
            need += cracked * crack.hydrogenPerKilogram() / hydrogenMass;
            var row = crack.row();
            double rowShare = 1 - row.kept();
            if (!(rowShare > 0)) continue;
            int own = axis.kernelIndex(crack.cut());
            for (int e = 2; e < row.entries() - 1; e++) if (e - 2 != own) extra[cuts[e - 2]] += cracked * (1 + crack.hydrogenPerKilogram()) * row.entry(e) / rowShare;
        }
        double cut = 1;
        if (need > left) {
            cut = left / need * (1 - 1e-12);
            conditions.add(Condition.HYDROGEN_SHORT);
        }
        for (int o = 0; o < n; o++) {
            int k = order[o];
            var crack = crackList.get(k);
            crack(table, crack, Math.max(0, work.moles[crack.cut()] * mass[crack.cut()]) * x[k] * cut, work);
        }
        return removed;
    }

    /**
     * The kilograms of {@code law}'s class on {@code carrier}: a part tag's share (parts scaled down to their parent where they
     * exceed it, K1's decision); the bound class, {@code capacity × holders}, at most what the parts leave; the free class, what
     * the parts and the bound class leave; the asphaltenes.
     */
    static double classAmount(Laws table, Reaction.Catalytic law, int carrier, double[][] tags) {
        var axis = table.axis();
        int parent = axis.tag(law.consumes().orElseThrow());
        if (parent < 0) return 0;
        double whole = Math.max(0, tags[parent][carrier]);
        if (law.family() == Reaction.Catalytic.Family.ASPHALTENE_CONVERSION) return whole;
        double parts = 0;
        for (int t = 0; t < axis.tags().size(); t++) if (axis.partOf()[t] == parent) parts += Math.max(0, tags[t][carrier]);
        double partScale = parts > whole ? whole / parts : 1;
        if (law.part().isPresent()) {
            int part = axis.tag(law.part().get());
            return part < 0 ? 0 : Math.max(0, tags[part][carrier]) * partScale;
        }
        double free = Math.max(0, whole - parts * partScale);
        double bound = 0;
        for (var r : table.records()) {
            if (r.law() instanceof Reaction.Catalytic other && other.bound().isPresent() && other.consumes().equals(law.consumes())) {
                double holders = 0;
                for (String h : other.bound().get().holders()) {
                    int t = axis.tag(h);
                    if (t >= 0) holders += Math.max(0, tags[t][carrier]);
                }
                bound = Math.min(free, other.bound().get().capacity() * holders);
                break;
            }
        }
        return law.bound().isPresent() ? bound : free - bound;
    }

    /** Applies one planned conversion at {@code share}. */
    private static void apply(Laws table, Plan p, double share, Work work, double[] removed) {
        var axis = table.axis();
        double[] mass = axis.molarMass();
        int c = p.conversion().carrier();
        double amount = p.amount() * share;
        if (!(amount > 0)) return;
        var law = p.law();
        switch (law.family()) {
            case DESULFURISATION, DENITROGENATION -> {
                int parent = axis.tag(law.consumes().orElseThrow());
                work.tag(parent, c, -amount);
                if (law.part().isPresent()) {
                    int part = axis.tag(law.part().get());
                    work.tag(part, c, -Math.min(amount, Math.max(0, work.tags[part][c])));
                }
                int product = axis.components().indexOf(law.makes().orElseThrow());
                double atoms = amount / axis.tagMolarMass()[parent], kept = productHydrogen(law.makes().get());
                double hydrogen = atoms * p.conversion().hydrogen();
                double stays = (hydrogen - atoms * kept) * mass[axis.hydrogen()];
                work.mole(product, atoms);
                work.mole(axis.hydrogen(), -hydrogen);
                work.inProducts += atoms * kept;
                work.consumed += hydrogen;
                double cutChange = -(atoms * mass[product] - atoms * kept * mass[axis.hydrogen()]) + stays;
                work.mole(c, cutChange / mass[c]);
                hold(axis, work, c, stays);
                work.heat += hydrogen * law.heatJoulePerMoleHydrogen();
            }
            case DEMETALLATION -> {
                int parent = axis.tag(law.consumes().orElseThrow());
                work.tag(parent, c, -amount);
                work.mole(c, -amount / mass[c]);
                removed[metalClass(law.consumes().get(), false)] += amount;
            }
            case ASPHALTENE_CONVERSION -> {
                int asphaltenes = axis.tag(law.consumes().orElseThrow());
                double x = amount / Math.max(Double.MIN_NORMAL, work.tags[asphaltenes][c]);
                work.tag(asphaltenes, c, -amount);
                law.becomes().ifPresent(b -> {
                    int t = axis.tag(b);
                    if (t >= 0) work.tag(t, c, amount);
                });
                for (String carried : law.carried()) {
                    int part = axis.tag(carried);
                    if (part < 0) continue;
                    double metal = Math.max(0, work.tags[part][c]) * Math.min(1, x);
                    work.tag(part, c, -metal);
                    if (axis.partOf()[part] >= 0) work.tag(axis.partOf()[part], c, -metal);
                    work.mole(c, -metal / mass[c]);
                    removed[metalClass(axis.partOf()[part] >= 0 ? axis.tags().get(axis.partOf()[part]) : carried, true)] += metal;
                }
            }
            case SATURATION -> {
                double moles = amount / mass[axis.hydrogen()];
                work.mole(axis.hydrogen(), -moles);
                work.consumed += moles;
                work.mole(c, amount / mass[c]);
                hold(axis, work, c, amount);
                work.heat += moles * law.heatJoulePerMoleHydrogen();
            }
            case HYDROCRACKING -> throw new IllegalStateException("hydrocracking is a crack, not a conversion");
        }
    }

    /** The hydrogen {@code kilograms} that stays on carrier {@code c}: {@code hydrogen_given} repaid first, then {@code hydrogen_taken}. */
    private static void hold(BedTable.Axis axis, Work work, int c, double kilograms) {
        int given = axis.tag("hydrogen_given"), taken = axis.tag("hydrogen_taken");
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

    /** Cracks {@code cracked} kg of a cut: products by the kernel row over its cracked share, the hydrogen they take, the tags following the product cuts by mass. */
    private static void crack(Laws table, BedTable.Crack crack, double cracked, Work work) {
        if (!(cracked > 0)) return;
        var axis = table.axis();
        double[] mass = axis.molarMass();
        int j = crack.cut(), own = axis.kernelIndex(j) + 2;
        int[] cuts = axis.cutIndices();
        var row = crack.row();
        double cutMass = work.moles[j] * mass[j];
        double hydrogen = cracked * crack.hydrogenPerKilogram(), products = cracked + hydrogen, share = 1 - row.kept();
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
            int target = k == 0 ? axis.butanes() : k == 1 ? axis.pentanes() : cuts[k - 2];
            work.mole(target, made[k] / mass[target]);
            if (k >= 2) toCuts += made[k];
        }
        work.mole(j, -cracked / mass[j]);
        double moles = hydrogen / mass[axis.hydrogen()];
        work.mole(axis.hydrogen(), -moles);
        work.consumed += moles;
        work.cracked += hydrogen;
        work.heat += moles * ((Reaction.Catalytic) table.records().get(crack.record()).law()).heatJoulePerMoleHydrogen();
        if (!(toCuts > 0) || !(cutMass > 0)) return;
        double moved = Math.min(1, cracked / cutMass);
        int lastCut = -1;
        for (int k = 2; k < keptEntry; k++) if (made[k] > 0) lastCut = k;
        for (int t = 0; t < axis.tags().size(); t++) {
            double carried = work.tags[t][j] * moved;
            if (carried == 0) continue;
            work.tag(t, j, -carried);
            double rest = carried;
            for (int k = 2; k < keptEntry; k++) {
                if (!(made[k] > 0)) continue;
                double part = k == lastCut ? rest : carried * made[k] / toCuts;
                work.tag(t, cuts[k - 2], part);
                rest -= part;
            }
        }
    }

    private static Readings readings(BedTable table, double[] take, double seconds, double feedFlow, double shift, double[] zoneHeat,
                                     BedStream intake, BedStream quench, BedStream effluent) {
        int zones = table.zones().size();
        var rise = new double[zones];
        var wells = new java.util.ArrayList<Double>();
        double sum = 0;
        int count = 0;
        double inlet = table.reference().inletKelvin() + shift, drop = 0;
        for (int z = 0; z < zones; z++) {
            var zone = table.zones().get(z);
            double tableRise = zone.outletKelvin() - zone.inletKelvin();
            double perKg = feedFlow > 0 ? zoneHeat[z] / (feedFlow * seconds) : 0;
            double ratio = zone.heatPerKilogram() > 0 ? perKg / zone.heatPerKilogram() : 1;
            rise[z] = tableRise * ratio;
            double zoneShift = z == 0 ? shift : inlet - zone.inletKelvin();
            for (double w : zone.wellKelvin()) wells.add(zone.inletKelvin() + zoneShift + (w - zone.inletKelvin()) * ratio);
            for (double s : zone.sliceKelvin()) {
                sum += zone.inletKelvin() + zoneShift + (s - zone.inletKelvin()) * ratio;
                count++;
            }
            drop += zone.pressureDrop();
            if (z + 1 < zones) inlet = table.zones().get(z + 1).inletKelvin() + shift;
        }
        var flows = new double[take.length];
        for (int d = 0; d < take.length; d++) flows[d] = take[d] / seconds;
        var axis = table.axis();
        int sulfur = axis.tag("sulfur"), nitrogen = axis.tag("nitrogen");
        double[] wellArray = wells.stream().mapToDouble(Double::doubleValue).toArray();
        return new Readings(wellArray, rise, count > 0 ? sum / count : inlet, drop, flows, removed(sulfur, intake, quench, effluent), removed(nitrogen, intake, quench, effluent));
    }

    private static double removed(int tag, BedStream intake, BedStream quench, BedStream effluent) {
        if (tag < 0) return 0;
        double in = intake.tag(tag) + quench.tag(tag);
        return in > 0 ? 1 - effluent.tag(tag) / in : 0;
    }
}
