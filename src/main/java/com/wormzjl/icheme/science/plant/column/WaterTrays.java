package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.aqueous.AqueousLaw;
import com.wormzjl.icheme.science.aqueous.AqueousPlan;
import com.wormzjl.icheme.science.aqueous.AqueousRecords;
import com.wormzjl.icheme.science.aqueous.AqueousState;
import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.fluid.network.SoluteExchange;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.masstransfer.FoamingLaw;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.solute.TagKind;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntToDoubleFunction;
import java.util.stream.IntStream;
import org.jetbrains.annotations.Nullable;

/**
 * What stands between the network's streams and a column whose trays hold water (batch 2026-12-25-amine-absorption, UNIFIED_AQUEOUS_A3_DESIGN.md
 * section 5): an amine solution, a sour water, both at once, or water alone. The network keeps what a liquid holds of a gas in three
 * homes: its molecule, a compound bound to an amine, and ions, which are tags without moles. A column's axis counts all of it as the gas
 * ({@link #freed}, {@link #apparent}). At each liquid product the network's own law gives the homes again ({@link #homes}), at that product's
 * temperature and pressure, so a drum behind the column finds nothing to change.
 *
 * <p>What reacts is worked out from the list alone ({@link AqueousPlan}); a trace of an amine or a column of several is no other case. A
 * bound compound's molar mass is the sum of its parts', so every conversion keeps the mass and each element. The heat of absorption
 * stands in the bound compounds' own enthalpies; an ion carries none.</p>
 *
 * <p>Strong ions, a strong acid's and caustic's, do not distil: they stand in the bottoms, and the trays read them by {@link V3Chemistry}.</p>
 */
public class WaterTrays {
    /** Kg per mole of water. */
    static final double WATER_KILOGRAMS = .0180153;

    /** What water trays do not take, and what they need, as a player reads it. */
    public static final String NO_DRAWS = "a column whose trays hold water takes no side draws, for its liquid leaves at the bottoms: remove them",
            NO_STEAM = "a column whose trays hold water takes no steam onto a tray, for the trays below would stay unstripped: set the steam to the sump, below its last tray",
            NO_HEAT = "without heat in its sump a column whose trays hold water strips nothing: set a reboiler duty, or add live steam into the sump",
            NO_GAS = "the water in this column holds no gas to strip, so nothing would leave at its top",
            NO_EJECTOR = "a column that returns all of its condensate has no water outlet for a steam ejector's condensed steam: choose a vacuum pump";
    /** What oil trays do not take under a condenser that returns all of its condensate. */
    public static final String NO_OUTLET = "all of the condensate goes back to the column, so the water that comes with the feed or the steam has no way out: part the condensate by a reflux ratio, or take the water out";
    /** What a column on oil trays says of a solvent's worth of amine in its feed. */
    public static final String CARRIED = "Warning: the feed holds amine, but its oil outweighs its water, so the trays hold oil and release no bound gas: settle the oil out ahead of the column";
    /** What a sump says that does not boil, and the heat a condenser's departure is a share of. */
    static final String CLEAN = "the water holds no gas to strip", UNBOILED = "the heat in the sump does not boil the water", HEAT = "the sump's heat";

    /** How many times as heavy the other liquid has to be before the trays' liquid in force gives way to it. */
    static final double TURNS = 2;

    /** The compound at {@code compound} of the gas at {@code gas} bound to the amine at {@code amine}. */
    record Bond(int compound, int gas, int amine) {
    }

    private final List<String> list;
    final int size, water;
    /** Null for a list that names nothing the water chemistry reads. */
    private final @Nullable AqueousPlan plan;
    private final AqueousRecords records;
    /** What its gases can fall out as; none without a chemistry. */
    private final List<AqueousRecords.Solid> solids;
    private final Bond[] bonds;
    /** By place: an amine; a gas the law reads; a gas an amine binds. */
    private final boolean[] amine, gas, acid;
    /** The masters whose ions the network counts as a tag and the column as their gas, and the places of those gases. */
    private final int[] weak, ions;

    WaterTrays(MaterialCatalog catalog, List<String> list) {
        this.list = List.copyOf(list);
        size = list.size();
        water = list.indexOf(SplitTable.WATER);
        if (water < 0) throw new IllegalArgumentException("Water trays need " + SplitTable.WATER + " among the compounds");
        plan = catalog.aqueousPlan(list);
        records = catalog.aqueous();
        solids = plan == null ? List.of() : List.copyOf(records.solids().values());
        amine = new boolean[size];
        gas = new boolean[size];
        acid = new boolean[size];
        var bound = new ArrayList<Bond>();
        int n = plan == null ? 0 : plan.size();
        for (int m = 0; m < n; m++) {
            amine[plan.compound(m)] = plan.stays(m);
            gas[plan.compound(m)] = !plan.stays(m);
        }
        for (int g = 0; g < n; g++) for (int a = 0; a < n; a++) if (plan.bound(g, a) >= 0) {
            bound.add(new Bond(plan.bound(g, a), plan.compound(g), plan.compound(a)));
            acid[plan.compound(g)] = true;
        }
        bonds = bound.toArray(Bond[]::new);
        weak = plan == null ? new int[0] : Arrays.stream(plan.tagged()).filter(m -> !plan.strong(m)).toArray();
        ions = Arrays.stream(weak).map(m -> plan.compound(m)).toArray();
    }

    /** What water trays read of {@code list}, which names water, on the catalog in force. */
    public static WaterTrays on(List<String> list) {
        return on(MaterialRuntime.current(), list);
    }

    public static WaterTrays on(MaterialCatalog catalog, List<String> list) {
        return new WaterTrays(catalog, list);
    }

    /**
     * Why a column with a condenser whose trays hold water does not take what a player gave it, in words; null where it takes all of it.
     *
     * @param draws whether it has side draws, {@code trays} stripping steam on a tray, {@code heated} a reboiler's duty or live steam in its sump
     */
    public static @Nullable String refuses(boolean draws, boolean trays, boolean heated) {
        return draws ? NO_DRAWS : trays ? NO_STEAM : heated ? null : NO_HEAT;
    }

    // ---------------- which liquid the trays hold ----------------

    /**
     * Whether the trays of a sheet's column hold water where {@code moles} on {@code model}'s list come to it at {@code state}, an absorber's solvent or any other
     * column's feed: the running column's question ({@link ColumnSolve}). With no choice {@code standing} the heavier liquid says it; a feed that is a gas whole is
     * asked again at {@code condenser}, K, NaN for a column without one.
     */
    public static boolean hold(FluidThermodynamics model, String packageId, double[] moles, FluidThermodynamics.State state, double condenser, @Nullable Boolean standing, Runnable checkpoint) {
        if (!may(model.whole().catalog(), packageId, model.components(), moles)) return false;
        double[] liquids = liquids(model, state);
        if (standing == null && !(liquids[0] + liquids[1] > 0) && condenser < state.temperature()) liquids = liquids(model, model.flashTP(condenser, state.pressure(), moles.clone(), checkpoint));
        return heavier(liquids[0], liquids[1], standing);
    }

    /** Whether {@code moles}, as the network carries them, hold water and no gas over a trace that a column could strip out of it. */
    boolean gasless(double[] moles) {
        double least = DriftBands.NEW_COMPONENT * Arrays.stream(moles).sum();
        double[] whole = apparent(moles);
        for (int i = 0; i < whole.length; i++) if (!solvent(i) && whole[i] > least) return false;
        return moles[water] > 0;
    }

    /** The amines, then the gases, that the water chemistry reads of {@code moles} on {@code list}, which names water: what a player is told the water holds. */
    public static List<String> solutes(List<String> list, double[] moles) {
        var trays = on(list);
        double least = DriftBands.NEW_COMPONENT * Arrays.stream(moles).sum();
        double[] whole = trays.apparent(moles);
        var out = new ArrayList<String>();
        for (var kind : new boolean[][] {trays.amine, trays.gas}) for (int i = 0; i < whole.length; i++) if (kind[i] && whole[i] > least) out.add(list.get(i));
        return List.copyOf(out);
    }

    /**
     * Whether trays hold water where their feeds bring {@code aqueous} and {@code oil} kg of the two liquids: the heavier one's. The lighter goes round the
     * trays into the bottoms. The choice {@code standing} holds until the other is {@link #TURNS} times as heavy, and where there is no liquid at all; null: none stands.
     */
    public static boolean heavier(double aqueous, double oil, @Nullable Boolean standing) {
        return standing == null ? aqueous > oil : standing ? !(oil > TURNS * aqueous) : aqueous > TURNS * oil;
    }

    /**
     * Whether {@code moles} on {@code list} may stand on water trays at all: water with anything but an alcohol beside it that nothing ionises, which the cubic
     * describes with water on its axis ({@link ColumnWater#onAxis}).
     */
    public static boolean may(MaterialCatalog catalog, String packageId, List<String> list, double[] moles) {
        int w = list.indexOf(SplitTable.WATER);
        if (w < 0 || !(moles[w] > 0)) return false;
        if (!ColumnWater.onAxis(catalog, packageId, list, moles)) return true;
        var trays = on(catalog, list);
        double least = DriftBands.NEW_COMPONENT * Arrays.stream(moles).sum();
        double[] whole = trays.apparent(moles);
        for (int i = 0; i < whole.length; i++) if ((trays.gas[i] || trays.amine[i]) && whole[i] > least) return true;
        return false;
    }

    /** The mass, kg, of the aqueous liquid and of the oil of {@code state}. */
    public static double[] liquids(FluidThermodynamics model, FluidThermodynamics.State state) {
        double[] out = new double[2];
        int[] labels = {FluidThermodynamics.AQUEOUS, FluidThermodynamics.OIL};
        for (int k = 0; k < 2; k++) if (FluidThermodynamics.holdsPhase(state, labels[k])) out[k] = SolventFoaming.mass(state.labelAmountsView(labels[k]).clone(), model.molecularWeights());
        return out;
    }

    // ---------------- the network's streams as the axis counts them ----------------

    /**
     * The ions a stream holds as their gases: {@code moles} on the list, and {@code kg} of tag they were, {@code [tag][carrier]}. An ion whose
     * account stands under 0 is a debt (D15), not a gas, and stays.
     */
    public record Freed(double[] moles, double[][] kg) {
        /** Whether there is none. */
        public boolean none() {
            return Arrays.stream(moles).noneMatch(n -> n > 0);
        }

        /** J of these gases at {@code each}, J/mol of the compound at a place of the list. */
        public double energy(IntToDoubleFunction each) {
            double sum = 0;
            for (int i = 0; i < moles.length; i++) if (moles[i] > 0) sum += moles[i] * each.applyAsDouble(i);
            return sum;
        }
    }

    /** The weak acids' and bases' ions of {@code held} as their gases, on a list of {@code size} compounds; {@code plan} is the network's on that list. */
    public static Freed freed(@Nullable AqueousPlan plan, @Nullable TagSet held, int size) {
        double[] moles = new double[size];
        if (plan == null || held == null) return new Freed(moles, new double[0][]);
        double[][] whole = held.kg(), kg = new double[whole.length][held.carriers()];
        for (int m : plan.tagged()) {
            double sum = held.total(plan.tag(m));
            if (plan.strong(m) || !(sum > 0)) continue;
            moles[plan.compound(m)] += sum / plan.molarMass(m);
            kg[plan.tag(m)] = whole[plan.tag(m)];
        }
        return new Freed(moles, kg);
    }

    /** {@code moles} with each bound compound as one amine and one gas. */
    public double[] apparent(double[] moles) {
        if (moles.length != size) throw new IllegalArgumentException("Moles on the trays' list");
        double[] out = moles.clone();
        for (var b : bonds) {
            double n = out[b.compound];
            out[b.amine] += n;
            out[b.gas] += n;
            out[b.compound] = 0;
        }
        return out;
    }

    /** Takes up to {@code asked} mol of compound {@code c} out of {@code moles}, in place: what is free of it, then what its bonds let go, whose amines stay. Returns what it took. */
    public double strip(double[] moles, int c, double asked) {
        double took = Math.min(moles[c], asked);
        moles[c] -= took;
        for (var b : bonds) if (b.gas == c && took < asked) {
            double n = Math.min(moles[b.compound], asked - took);
            moles[b.compound] -= n;
            moles[b.amine] += n;
            took += n;
        }
        return took;
    }

    /** The share of each bond's gas that {@code moles}, as the network carries them, hold in it. */
    double[] arrived(double[] moles) {
        double[] whole = apparent(moles), out = new double[bonds.length];
        for (int b = 0; b < out.length; b++) out[b] = whole[bonds[b].gas] > 0 ? moles[bonds[b].compound] / whole[bonds[b].gas] : 0;
        return out;
    }

    /** Binds the {@code shares} of {@code moles}' gases, one per bond, to their amines, in place, never more than the amine there is. */
    void bind(double[] moles, double[] shares) {
        double[] made = new double[bonds.length], asked = new double[size];
        for (int b = 0; b < made.length; b++) asked[bonds[b].amine] += made[b] = shares[b] * moles[bonds[b].gas];
        for (int b = 0; b < made.length; b++) if (asked[bonds[b].amine] > moles[bonds[b].amine]) made[b] *= moles[bonds[b].amine] / asked[bonds[b].amine];
        for (int b = 0; b < made.length; b++) if (made[b] > 0) {
            moles[bonds[b].compound] += made[b];
            moles[bonds[b].gas] = Math.max(0, moles[bonds[b].gas] - made[b]);
            moles[bonds[b].amine] = Math.max(0, moles[bonds[b].amine] - made[b]);
        }
    }

    /** The least water the law reads, a share of the liquid's moles, and so much that nothing is over this molality, mol/kg: the trays' own guard. */
    private static final double LEAST_WATER = 1e-6, MOST_MOLALITY = 400;

    /** Asks the law for a liquid of apparent {@code moles} with {@code anion} and {@code cation} mol of strong charge; null where it does not settle. {@code perMole}: each gas's fugacity, Pa a mole; null where the liquid has no gas over it. */
    private @Nullable AqueousState solve(double[] moles, double kelvin, double anion, double cation, @Nullable IntToDoubleFunction perMole, double[] kilograms) {
        int n = plan.size();
        double greatest = 0;
        for (int m = 0; m < n; m++) greatest = Math.max(greatest, moles[plan.compound(m)]);
        double kg = kilograms[0] = Math.max(Math.max(moles[water], LEAST_WATER * Arrays.stream(moles).sum()) * WATER_KILOGRAMS, greatest / MOST_MOLALITY);
        double[] totals = new double[n], capacities = perMole == null ? null : new double[n];
        for (int m = 0; m < n; m++) {
            totals[m] = Math.max(0, moles[plan.compound(m)]) / kg;
            if (capacities != null) capacities[m] = totals[m] > 0 && !plan.stays(m) ? plan.capacity(m, perMole.applyAsDouble(plan.compound(m)), kg, kelvin) : AqueousLaw.IN_WATER;
        }
        var law = new AqueousState();
        AqueousLaw.solve(plan, kelvin, totals, capacities, anion / kg, cation / kg, law);
        return law.converged ? law : null;
    }

    private boolean reads(double[] moles) {
        if (plan == null || !(moles[water] > 0)) return false;
        for (int m = 0; m < plan.size(); m++) if (moles[plan.compound(m)] > 0) return true;
        return false;
    }

    private double[] bound(AqueousState law, double[] moles, double kilograms) {
        double[] out = new double[bonds.length];
        for (int b = 0; b < out.length; b++) {
            double whole = moles[bonds[b].gas];
            if (whole > 0) out[b] = Math.clamp(law.bound(plan.masterOf(list.get(bonds[b].gas)), plan.masterOf(list.get(bonds[b].amine))) * kilograms / whole, 0, 1);
        }
        return out;
    }

    /** The shares of a liquid's gases its amines bind, one per bond, as the trays read them: all of each gas in the liquid. Null where the law does not settle. */
    double @Nullable [] shares(double[] apparent, double kelvin, V3Chemistry strong) {
        if (!(amines(apparent) > 0) || !reads(apparent)) return new double[bonds.length];
        double per = per(apparent);
        double[] kg = new double[1];
        var law = solve(apparent, kelvin, strong.strongAnion() * per, strong.strongCation() * per, null, kg);
        return law == null ? null : bound(law, apparent, kg[0]);
    }

    /** The liquid of apparent amounts {@code apparent} at {@code kelvin} in the network's compounds, its gas bound as the trays read it; gas stays molecular where the law does not settle. */
    public double[] network(double[] apparent, double kelvin, V3Chemistry strong) {
        return network(apparent, kelvin, strong, new double[bonds.length]);
    }

    /** The same, with the shares {@code otherwise} where the law does not settle. */
    double[] network(double[] apparent, double kelvin, V3Chemistry strong, double[] otherwise) {
        double[] out = apparent.clone(), share = shares(apparent, kelvin, strong);
        bind(out, share == null ? otherwise : share);
        return out;
    }

    /** Where a liquid's gases stand, as shares of all of each: bound, one per bond, and as ions, one per {@link #ions}. */
    record Homes(double[] bound, double[] ionised) {
    }

    /**
     * The homes of {@code liquid}, apparent moles on {@code model}'s list, which is this one, at {@code kelvin} and {@code pascal} beside {@code anion} and
     * {@code cation} mol of strong charge, by the law a vessel asks: each molecule at its fugacity in that liquid. Null where the law does not settle.
     */
    @Nullable Homes homes(FluidThermodynamics model, double[] liquid, double anion, double cation, double kelvin, double pascal) {
        if (!reads(liquid)) return new Homes(new double[bonds.length], new double[ions.length]);
        double[] held = liquid.clone(), kg = new double[1];
        if (amines(liquid) > 0) {
            var first = solve(liquid, kelvin, anion, cation, null, kg);
            if (first == null) return null;
            bind(held, bound(first, liquid, kg[0]));
        }
        double[][] phases = {held};
        var law = solve(liquid, kelvin, anion, cation, c -> SoluteExchange.fugacityPerMole(model, kelvin, pascal, c, phases, new boolean[1]), kg);
        if (law == null) return null;
        double[] ionised = new double[ions.length];
        for (int i = 0; i < ionised.length; i++) if (liquid[ions[i]] > 0) ionised[i] = Math.clamp(law.tagged(weak[i]) * kg[0] / liquid[ions[i]], 0, 1);
        return new Homes(bound(law, liquid, kg[0]), ionised);
    }

    /** The share of the water a molecule's dissolved enthalpy is read with. */
    private static final double LITTLE = 1e-4;

    /**
     * Per ion, J/mol: what a little of its molecule adds to the enthalpy of {@code liquid}, on {@code model}'s list and this one, at {@code kelvin} and
     * {@code pascal}. An ion that becomes this molecule leaves the water's temperature as it was.
     */
    double[] dissolved(FluidThermodynamics model, double[] liquid, double kelvin, double pascal) {
        double[] out = new double[ions.length], none = new double[liquid.length];
        double little = LITTLE * Arrays.stream(liquid).sum();
        if (out.length == 0 || !(little > 0)) return out;
        double before = model.state(kelvin, pascal, none, none, liquid.clone()).enthalpy();
        for (int i = 0; i < out.length; i++) {
            double[] more = liquid.clone();
            more[ions[i]] += little;
            out[i] = (model.state(kelvin, pascal, none, none, more).enthalpy() - before) / little;
        }
        return out;
    }

    /** J of {@code freed}, a stream's ions as gases, dissolved in its liquid {@code moles} at {@code kelvin} and {@code pascal}: what they bring as molecules. */
    public double dissolved(FluidThermodynamics model, Freed freed, double[] moles, double kelvin, double pascal) {
        double[] each = dissolved(model, moles, kelvin, pascal);
        return freed.energy(i -> each[ion(i)]);
    }

    // ---------------- what a liquid holds ----------------

    /** The bound compounds, and the places of the gases with ions; the order a table's shares stand in. */
    List<Bond> bonds() {
        return List.of(bonds);
    }

    int[] ions() {
        return ions.clone();
    }

    /** The places of what the bonds join and make: a split changes their moles. */
    public int[] reacting() {
        return Arrays.stream(bonds).flatMapToInt(b -> IntStream.of(b.compound, b.gas, b.amine)).distinct().sorted().toArray();
    }

    /** What a table's shares stand for, in their order: the bound compounds, then the gases with ions. A saved table fits only the same. */
    public List<String> names() {
        return IntStream.concat(Arrays.stream(bonds).mapToInt(Bond::compound), Arrays.stream(ions)).mapToObj(list::get).toList();
    }

    /** An amine a liquid holds: its place, its moles free and bound, and mol of carbon dioxide per mol of all the liquid's amines. */
    public record Amine(int place, String id, double moles, double carbonated) {
    }

    /** The amines of {@code moles}. */
    public List<Amine> held(double[] moles) {
        double[] whole = apparent(moles);
        double all = amines(moles);
        // The gas a base takes at its rate (its record's): what a solution is corroded and fouled by counts it apart.
        double slow = plan == null ? 0 : IntStream.range(0, plan.size()).filter(m -> plan.absorption(m) != null && !plan.absorption(m).atOnce()).mapToDouble(m -> whole[plan.compound(m)]).sum();
        return IntStream.range(0, size).filter(i -> amine[i] && whole[i] > 0).mapToObj(i -> new Amine(i, list.get(i), whole[i], slow / all)).toList();
    }

    /** The place among {@link #ions} of the gas at {@code i} of the list, or -1. */
    int ion(int i) {
        for (int k = 0; k < ions.length; k++) if (ions[k] == i) return k;
        return -1;
    }

    /** Moles of all amines of {@code moles}, free or bound. */
    public double amines(double[] moles) {
        double sum = 0;
        for (int i = 0; i < size; i++) if (amine[i]) sum += moles[i];
        for (var b : bonds) sum += moles[b.compound];
        return sum;
    }

    /** Moles of the gases amines bind in {@code moles}, free or bound. */
    double acidGas(double[] moles) {
        double sum = 0;
        for (int i = 0; i < size; i++) if (acid[i]) sum += moles[i];
        for (var b : bonds) sum += moles[b.compound];
        return sum;
    }

    /** Mol of the gases amines bind per mole of amine in {@code moles}, free and bound; 0 without amine. */
    public double loading(double[] moles) {
        double amines = amines(moles);
        return amines > 0 ? acidGas(moles) / amines : 0;
    }

    /** {@link #loading(double[])} of a stream of {@code moles} on {@code compounds}; NaN of one that is no solvent. */
    public static double loading(List<String> compounds, double[] moles) {
        return holdsAmine(compounds, moles) ? on(compounds).loading(moles) : Double.NaN;
    }

    /** Whether {@code moles} are an amine solvent: a water with a solvent's worth of amine in it, free or bound ({@link FoamingLaw#SOLVENT}). */
    public boolean holdsAmine(double[] moles) {
        return moles[water] > 0 && amines(moles) > FoamingLaw.SOLVENT * Arrays.stream(apparent(moles)).sum();
    }

    /** {@link #holdsAmine(double[])} of {@code moles} on {@code list}. */
    public static boolean holdsAmine(List<String> list, double[] moles) {
        return list.contains(SplitTable.WATER) && on(list).holdsAmine(moles);
    }

    /** Mol of each gas that ionises in the water of {@code moles} on {@code list}, in all its forms but what an amine binds; none that is not there. */
    public static java.util.SequencedMap<String, Double> ionising(List<String> list, double[] moles) {
        var out = new java.util.LinkedHashMap<String, Double>();
        for (int i : on(list).ions) if (moles[i] > 0) out.put(list.get(i), moles[i]);
        return out;
    }

    /** Kg of water. */
    double kilograms(double[] moles) {
        return moles[water] * WATER_KILOGRAMS;
    }

    /** Mol of strong charge in {@code held}, tags of the network's {@code plan}: the anions of strong acids and neutral salts, then the cations of strong bases and those that do not react. */
    public static double[] charges(@Nullable AqueousPlan plan, @Nullable TagSet held) {
        double anion = 0, cation = 0;
        if (plan != null && held != null) {
            for (int m : plan.tagged()) {
                if (!plan.strong(m)) continue;
                double ions = held.total(plan.tag(m)) / plan.molarMass(m);
                if (plan.base(m)) cation += ions;
                else anion += ions;
            }
            for (int i = 0; i < plan.strongIons(); i++) {
                double moles1 = held.total(plan.strongTag(i)) / plan.strongMolarMass(i);
                if (plan.strongCharge(i) < 0) anion += moles1;
                else cation += moles1;
            }
        }
        return new double[] {Math.max(0, anion), Math.max(0, cation)};
    }

    /** {@code anion} and {@code cation} mol of strong charge in {@code moles}, as the trays count them. */
    public V3Chemistry strong(double anion, double cation, double[] moles) {
        return V3Chemistry.of(anion, cation, amines(moles), kilograms(moles));
    }

    /** What the strong ions of {@code moles} are counted per. */
    private double per(double[] moles) {
        return V3Chemistry.holds(amines(moles), kilograms(moles));
    }

    /** How far the strong ions of {@code moles} may stand off the solved ones before a new solve is asked: what its amines may ({@link DriftBands#STRONG_ANION}) and what its water may ({@link DriftBands#STRONG_IONS}), in their own measure. */
    public double strongBand(double[] moles) {
        double per = per(moles);
        return per > 0 ? (DriftBands.STRONG_ANION * amines(moles) + DriftBands.STRONG_IONS * kilograms(moles)) / per : DriftBands.STRONG_IONS;
    }

    /** The share by which the gases of {@code feed}, moles, stand off those of the solved {@code fractions}, of these and of the amine that holds them; 1 where that held neither and this holds a gas. */
    public double drift(double[] feed, double[] fractions) {
        double total = Arrays.stream(feed).sum(), off = 0;
        if (!(total > 0)) return 0;
        double[] now = apparent(feed), was = apparent(fractions);
        double solved = amines(fractions);
        for (int i = 0; i < size; i++) if (gas[i]) {
            off += Math.abs(now[i] / total - was[i]);
            solved += was[i];
        }
        return solved > 0 ? off / solved : off > DriftBands.NEW_COMPONENT ? 1 : 0;
    }

    /** The most acid gas per amine {@link #limit} looks for. */
    private static final double LIMIT_LOADING = 2;

    /**
     * The most acid gas {@code lean} can hold per mole of amine under {@code gas} at {@code kelvin} and {@code pascal}: where the acid gases it
     * took up, in the gas's own proportion, stand over it at their pressure in that gas. What the trays do short of it is their own; past
     * it no tray takes any more. Its own loading where the gas brings none; 0 without amine or water.
     */
    double limit(double[] lean, double[] gas, double kelvin, double pascal, V3Chemistry strong) {
        double[] held = apparent(lean), brings = new double[size];
        double a = amines(held), over = 0, total = Arrays.stream(gas).sum();
        if (!(a > 0) || !(held[water] > 0)) return 0;
        for (int i = 0; i < size; i++) if (acid[i]) over += brings[i] = gas[i];
        double own = loading(lean);
        if (!(over > 0)) return own;
        double most = over / total * pascal, per = per(held), low = 0, high = LIMIT_LOADING;
        for (int k = 0; k < 40; k++) {
            double added = .5 * (low + high) * a / over, stands = 0;
            double[] rich = held.clone();
            for (int i = 0; i < size; i++) rich[i] += added * brings[i];
            var law = solve(rich, kelvin, strong.strongAnion() * per, strong.strongCation() * per, null, new double[1]);
            if (law != null) for (int m = 0; m < plan.size(); m++) if (acid[plan.compound(m)]) stands += law.pressure(m);
            if (law != null && stands < most) low = .5 * (low + high);
            else high = .5 * (low + high);
        }
        return own + low;
    }

    /** Whether {@code c} is the water itself with what never leaves it, which no flash calls an oil: an amine and what it binds. */
    boolean solvent(int c) {
        return c == water || amine[c] || binds(c);
    }

    /** Whether {@code c} is a bound compound, which stands on no column's axis. */
    boolean binds(int c) {
        for (var b : bonds) if (b.compound == c) return true;
        return false;
    }

    /** Whether {@code c} is an amine. */
    boolean amine(int c) {
        return amine[c];
    }

    /** Whether {@code held} holds the parts of the bound compound at {@code c}; false for any other compound. */
    boolean partsHeld(int c, boolean[] held) {
        for (var b : bonds) if (b.compound == c) return held[b.amine] && held[b.gas];
        return false;
    }

    /** The temperature, K, under which an off gas of {@code moles} at {@code pascal} drops a solid of its gases ({@link AqueousRecords.Solid}); 0 for one that lacks one of them. */
    double salt(double[] moles, double pascal) {
        double total = Arrays.stream(moles).sum(), point = 0;
        for (var solid : solids) point = Math.max(point, solid.point(master -> {
            int at = plan.masterOf(records.masters().get(master).compound());
            return at < 0 ? 0 : moles[plan.compound(at)] / total * pascal;
        }));
        return point;
    }

    // ---------------- a request ----------------

    /** The compounds a column's own list takes from a feed of {@code moles} on {@code list}: what it holds, and all that its amines bind with the parts; water left out. */
    static List<String> carried(MaterialCatalog catalog, List<String> list, double[] moles) {
        var records = catalog.aqueous();
        var out = new ArrayList<String>();
        for (int i = 0; i < moles.length; i++) if (moles[i] > 0 && !list.get(i).equals(SplitTable.WATER)) out.add(list.get(i));
        for (String amine : records.amines()) {
            var bound = records.bound(amine);
            if (!out.contains(amine) && bound.stream().noneMatch(out::contains)) continue;
            out.add(amine);
            for (var gas : records.masters().values()) if (gas.bound().containsKey(amine)) {
                out.add(gas.compound());
                out.add(gas.bound().get(amine));
            }
        }
        return out.stream().distinct().filter(list::contains).toList();
    }

    /** What a column on water trays is asked to solve: apparent flows, mol/s, on its own compounds. */
    public record Request(V3ComponentBasis basis, double[] flows) {
    }

    /** The request of a feed of {@code moles}, mol/s on {@code list}, its ions as their gases: its apparent compounds above {@link DriftBands#NEW_COMPONENT} of it, in the list's order. */
    public static Request request(List<String> list, double[] moles) {
        double[] apparent = on(list).apparent(moles);
        double least = DriftBands.NEW_COMPONENT * Arrays.stream(moles).sum();
        int[] places = IntStream.range(0, apparent.length).filter(i -> apparent[i] > least).toArray();
        return new Request(new V3ComponentBasis(Arrays.stream(places).mapToObj(list::get).toList()), Arrays.stream(places).mapToDouble(i -> apparent[i]).toArray());
    }

    /**
     * Mol of a feed of apparent {@code flows} on {@code components} at {@code kelvin} as the network carries it, its gas bound: what a running column's set
     * points are per mole of. An ion counts as its gas.
     */
    public static double networkMoles(List<String> components, double[] flows, double kelvin) {
        double sum = Arrays.stream(flows).sum();
        var amines = MaterialRuntime.current().aqueous().amines();
        if (!components.contains(SplitTable.WATER) || components.stream().noneMatch(amines::contains)) return sum;
        var list = new ArrayList<>(components);
        for (String id : components) for (String bound : MaterialRuntime.current().aqueous().bound(id)) if (!list.contains(bound)) list.add(bound);
        return Arrays.stream(on(list).network(Arrays.copyOf(flows, list.size()), kelvin, V3Chemistry.WATER)).sum();
    }

    /**
     * What stays dissolved in the bottoms of a column on water trays, or of an absorber, kg per tag, taken out of {@code pooled} ({@code [tag][carrier]},
     * water last), whose ions are gases already ({@link #freed}): a strong acid whole, on whatever it came, and what else the water holds, degraded amine,
     * neutral salts, the debt of a weak ion.
     */
    public static double[] stays(TagModel tags, double[][] pooled) {
        double[] salts = new double[tags.tagCount()];
        var plan = tags.aqueous();
        if (plan != null) for (int m : plan.tagged()) {
            int tag = plan.tag(m);
            salts[tag] = Arrays.stream(pooled[tag]).sum();
            Arrays.fill(pooled[tag], 0);
        }
        for (int t = 0; t < salts.length; t++) {
            int water = pooled[t].length - 1;
            if (tags.tags().get(t).tagClass() != TagKind.TagClass.DISSOLVED || tags.accountAt(t)) continue;
            salts[t] += pooled[t][water];
            pooled[t][water] = 0;
        }
        return salts;
    }
}
