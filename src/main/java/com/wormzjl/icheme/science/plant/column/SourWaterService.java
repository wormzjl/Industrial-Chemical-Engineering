package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.aqueous.AqueousLaw;
import com.wormzjl.icheme.science.aqueous.AqueousPlan;
import com.wormzjl.icheme.science.aqueous.AqueousState;
import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.fluid.network.SoluteExchange;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.masstransfer.FoamingLaw;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Sour water between the network and a stripper (batch 2026-12-25-amine-absorption, {@code SOUR_WATER_SERVICE_PLAN.md}). The network holds
 * what is ionised of a gas as a tag on the water, which has no moles; the column's axis counts it with its gas. So the ions of a feed become
 * their gas before the trays ({@link #freed}), and a share of what the bottoms hold becomes ions again ({@link #ionised}).
 *
 * <p>It names no ion: which gas has which is the water chemistry's ({@link AqueousPlan}). A strong acid's ion and caustic
 * stay tags and stand in the chemistry as charge per kg of water. The bottoms are split by the network's own law, not by the one of the
 * trays: a drum behind the column then changes nothing at the same temperature.</p>
 */
public final class SourWaterService extends AqueousService {
    public static final String AMMONIA = "Ammonia", HYDROGEN_SULFIDE = SolventService.HYDROGEN_SULFIDE;

    /** Why a stripper takes no side draw, and why its feed is refused. */
    public static final String NO_DRAWS = "a column in sour water service takes no side draws, for its water leaves at the bottoms: remove them",
            NO_WATER = "The column is set to sour water; its feed holds no water: add some, or set another service",
            NO_GAS = "The column is set to sour water; its feed holds no ammonia and no hydrogen sulfide: bring it sour water, or set another service",
            AMINE = "The column is set to sour water; its feed holds amine solvent: set the column to amine solvent";
    /** Why it needs heat at its sump, and a vacuum pump under vacuum. */
    public static final String NO_DUTY = "without heat in its sump a column in sour water service strips nothing: set a reboiler duty, or add live steam into the sump",
            NO_EJECTOR = "a column in sour water service under vacuum has no water outlet for a steam ejector's condensed steam: choose a vacuum pump";
    /** Why it takes no steam on its trays: what enters above the sump leaves the trays under it unstripped. */
    public static final String NO_STEAM = "a column in sour water service takes no steam onto its trays: set the steam to the sump, below its last tray";

    /**
     * Solid ammonium bisulfide, or hydrosulfide, over its gases, NH4HS(s) = NH3 + H2S: log10 of the product of the two partial pressures, atm², is
     * {@code 14.82 - 4705 K / T}. J. S. Lewis, The clouds of Jupiter and the NH3-H2O and NH3-H2S systems, Icarus 10 (1969), as printed in
     * equation 30 of Li, Ingersoll and Oyafuso (arXiv:1801.05529). It is stated for 180 to 300 K; the reference stripper's off gas meets it at
     * 312 K, 12 K past that.
     */
    static final double SALT_INTERCEPT = 14.82, SALT_SLOPE = 4705;
    private static final double ATMOSPHERE = 101_325;

    /** Ammonium bisulfide's ({@link #SALT_SLOPE}); a gas that lacks either of the two drops none. */
    @Override
    double salt(List<String> axis, double[] moles, double pascal) {
        double total = Arrays.stream(moles).sum(), ammonia = amount(axis, moles, AMMONIA), sulfide = amount(axis, moles, HYDROGEN_SULFIDE);
        if (!(ammonia > 0) || !(sulfide > 0)) return 0;
        double each = pascal / ATMOSPHERE / total;
        return SALT_SLOPE / (SALT_INTERCEPT - DeterministicMath.log10(ammonia * each * (sulfide * each)));
    }

    /** The least share of a feed's moles that is its water. */
    private static final double LEAST_WATER = 1e-3;

    public SourWaterService(List<String> axis) {
        super(axis.size(), place(axis, SplitTable.WATER));
    }

    /** @throws IllegalArgumentException the refusal a player reads: a {@code feed}, apparent moles on {@code axis}, that is no sour water */
    public static void require(List<String> axis, double[] feed) {
        double total = Arrays.stream(feed).sum();
        if (!(amount(axis, feed, SplitTable.WATER) > LEAST_WATER * total)) throw new IllegalArgumentException(NO_WATER);
        if (SolventService.holdsAmine(axis, feed)) throw new IllegalArgumentException(AMINE);
        // One of them has to stand on the column's axis.
        double least = DriftBands.NEW_COMPONENT * total;
        if (!(amount(axis, feed, AMMONIA) > least) && !(amount(axis, feed, HYDROGEN_SULFIDE) > least)) throw new IllegalArgumentException(NO_GAS);
    }

    private static double amount(List<String> axis, double[] feed, String id) {
        int i = axis.indexOf(id);
        return i < 0 ? 0 : feed[i];
    }

    /** What a column of this service is asked to solve for a feed of apparent {@code moles}, mol/s on {@code axis}. @throws IllegalArgumentException {@link #require} */
    public static SolventService.Request request(List<String> axis, double[] moles) {
        require(axis, moles);
        boolean[] others = new SourWaterService(axis).others(axis);
        double total = Arrays.stream(moles).sum();
        var ids = new ArrayList<String>();
        var flows = new ArrayList<Double>();
        for (int i = 0; i < moles.length; i++) if (moles[i] > DriftBands.NEW_COMPONENT * total && !others[i]) {
            ids.add(axis.get(i));
            flows.add(moles[i]);
        }
        return new SolventService.Request(new V3ComponentBasis(ids), flows.stream().mapToDouble(Double::doubleValue).toArray(), V3Chemistry.sourWater(0, 0));
    }

    /**
     * The ions a feed holds as their gases: {@code moles} on the list, and {@code kg} of tag they were, {@code [tag][carrier]}. An ion whose
     * account stands under 0 is a debt (D15), not a gas, and stays.
     */
    public record Freed(double[] moles, double[][] kg) {
        /** Whether there is none. */
        public boolean none() {
            return Arrays.stream(moles).noneMatch(n -> n > 0);
        }

        /** J of these gases at {@code each}, J/mol of the compound at a place of the list. */
        public double energy(java.util.function.IntToDoubleFunction each) {
            double sum = 0;
            for (int i = 0; i < moles.length; i++) if (moles[i] > 0) sum += moles[i] * each.applyAsDouble(i);
            return sum;
        }
    }

    /** The weak acids' and bases' ions of {@code held} as their gases, on a list of {@code size} compounds. */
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

    @Override
    boolean ionises() {
        return true;
    }

    /**
     * The share of each compound of {@code liquid}, mol of all of its forms on {@code model}'s list, that the network's law ionises in it at
     * {@code kelvin} and {@code pascal} beside {@code anion} and {@code cation} mol of strong charge; 0 where no record ionises it or there is no water.
     */
    static double[] ionised(FluidThermodynamics model, double[] liquid, double anion, double cation, double kelvin, double pascal) {
        double[] out = new double[liquid.length];
        var plan = model.tagModel().aqueous();
        double kilograms = liquid[liquid.length - 1] * WATER_KILOGRAMS;
        if (plan == null || !(kilograms > 0)) return out;
        int n = plan.size();
        double[] totals = new double[n], capacities = new double[n];
        boolean any = false;
        for (int m : plan.tagged()) {
            // The strong acid's ions are there already, and are the caller's anion.
            double total = plan.strong(m) ? 0 : liquid[plan.compound(m)];
            if (!(total > 0)) continue;
            any = true;
            totals[m] = total / kilograms;
            capacities[m] = plan.capacity(m, SoluteExchange.fugacityPerMole(model, kelvin, pascal, plan.compound(m), new double[][] {liquid}, new boolean[1]), kilograms, kelvin);
        }
        if (!any) return out;
        var law = new AqueousState();
        AqueousLaw.solve(plan, kelvin, totals, capacities, anion / kilograms, cation / kilograms, law);
        if (law.converged) for (int m : plan.tagged()) if (totals[m] > 0) out[plan.compound(m)] = Math.clamp(law.tagged(m) / totals[m], 0, 1);
        return out;
    }

    /**
     * Per compound of {@code model}'s list, J/mol: what a little of its molecule adds to the enthalpy of {@code liquid}, a sour water at
     * {@code kelvin} and {@code pascal}. An ion that becomes this molecule leaves the water's temperature as it was. 0 where no record ionises it.
     */
    public static double[] dissolved(FluidThermodynamics model, double[] liquid, double kelvin, double pascal) {
        double[] out = new double[liquid.length], none = new double[liquid.length];
        var plan = model.tagModel().aqueous();
        double little = LITTLE * Arrays.stream(liquid).sum();
        if (plan == null || !(little > 0)) return out;
        double before = model.state(kelvin, pascal, none, none, liquid.clone()).enthalpy();
        for (int m : plan.tagged()) {
            double[] more = liquid.clone();
            more[plan.compound(m)] += little;
            out[plan.compound(m)] = (model.state(kelvin, pascal, none, none, more).enthalpy() - before) / little;
        }
        return out;
    }

    /** The share of the water a molecule's dissolved enthalpy is read with. */
    private static final double LITTLE = 1e-4;

    /** The share by which the ammonia and the hydrogen sulfide of {@code feed}, moles, stand off those of the solved {@code fractions}. */
    public static double drift(List<String> axis, double[] feed, double[] fractions) {
        double total = Arrays.stream(feed).sum(), off = 0, solved = 0;
        if (!(total > 0)) return 0;
        for (String id : List.of(AMMONIA, HYDROGEN_SULFIDE)) {
            double was = amount(axis, fractions, id);
            off += Math.abs(amount(axis, feed, id) / total - was);
            solved += was;
        }
        return solved > 0 ? off / solved : 0;
    }

    @Override
    public @Nullable String amineId() {
        return null;
    }

    @Override
    V3Chemistry chemistry(double anion, double cation) {
        return V3Chemistry.sourWater(anion, cation);
    }

    @Override
    public double basis(double[] moles) {
        return moles[water] * WATER_KILOGRAMS;
    }

    @Override
    public double strongCation(@Nullable AqueousPlan plan, double[] moles, @Nullable TagSet held) {
        double kilograms = basis(moles);
        if (plan == null || held == null || !(kilograms > 0)) return 0;
        double cations = 0;
        for (int i = 0; i < plan.strongIons(); i++) if (plan.strongCharge(i) > 0) cations += Math.max(0, held.total(plan.strongTag(i))) / plan.strongMolarMass(i);
        return cations / kilograms;
    }

    @Override
    String noDraws() {
        return NO_DRAWS;
    }

    /** Its heat is a reboiler's, live steam's, or both. */
    @Override
    String unboiled() {
        return "the heat in the sump does not boil the water";
    }

    @Override
    String heat() {
        return "the sump's heat";
    }

    @Override
    boolean takesSteam() {
        return true;
    }

    @Override
    double cleanFactor() {
        return FoamingLaw.SOUR_WATER_STRIPPER;
    }

    @Override
    boolean foamsByDirt() {
        return false;
    }

    @Override
    public double[] apparent(double[] moles) {
        return moles.clone();
    }

    @Override
    double[] network(double[] apparent, double kelvin, double anion, double[] otherwise) {
        return apparent.clone();
    }

    @Override
    double[] shares(double[] apparent, double kelvin, double anion) {
        return new double[2];
    }

    @Override
    double[] arrived(double[] moles) {
        return new double[2];
    }

    @Override
    void bind(double[] moles, double c, double s) {
    }

    @Override
    boolean solvent(int c) {
        return c == water;
    }

    @Override
    boolean partsHeld(int c, boolean[] held) {
        return false;
    }

    /** Every amine and its bound compounds. */
    @Override
    public boolean[] others(List<String> axis) {
        boolean[] out = new boolean[axis.size()];
        for (String id : V3Chemistry.AMINES)
            for (String held : List.of(id, V3Chemistry.boundCarbonDioxide(id), V3Chemistry.boundHydrogenSulfide(id))) if (axis.contains(held)) out[axis.indexOf(held)] = true;
        return out;
    }

    @Override
    int follows() {
        return water;
    }

    @Override
    List<String> carried(List<String> axis, double[] feed) {
        return carried(List.of(), axis, feed);
    }
}
