package com.wormzjl.icheme.science.solute;

import com.wormzjl.icheme.science.combustion.Mechanism;
import com.wormzjl.icheme.science.material.IdealGasThermo;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.reaction.CrackingPlug;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.List;

/**
 * The light compounds' thermal cracking steps on a model (batch 2026-11-16-solute-reaction-system, T4;
 * THERMAL_CRACKING_PLAN.md section 5.4): the catalog's {@code kinetic} records of the set {@code cracking} (ethane, propane,
 * the butanes: Sundaram and Froment's primary steps), their species on this model's list, each species' account tag and the
 * standard heat of each step. Pure and immutable; it rides on the model's {@link CrackingPlan} ({@link CrackingPlan#light}).
 *
 * <p>A hot coil's plug marches the steps beside the cuts' cracking ({@code science.reaction.CrackingPlug}); the moles they make
 * leave the coil as the species' accounts (gains and debts) that the receiver settles into the compounds at an interval's
 * start, at 0 J, so the coil takes the standard heat {@code sum nu_i Hf_i} (Hess on the records' formation enthalpies, the
 * decoking burn's datum) per mole of each step.</p>
 */
public final class LightCrackingPlan implements CrackingPlug.Rates {
    private final Mechanism mechanism;
    private final int[] component, account, reactant;
    private final double[] accountMolarMass, heat;
    private final double[][] nu;

    private LightCrackingPlan(Mechanism mechanism, int[] component, int[] account, double[] accountMolarMass, int[] reactant, double[] heat, double[][] nu) {
        this.mechanism = mechanism; this.component = component; this.account = account; this.accountMolarMass = accountMolarMass; this.reactant = reactant; this.heat = heat; this.nu = nu;
    }

    /**
     * The plan of the cracking set {@code mechanism} on a model's list {@code components} and tag axis {@code tags} under the
     * catalog's records {@code reactions}: each species' account tag is the used tag of the {@code account} record of its
     * compound. Null without the set, or where a species has no account on the axis (the coil could not book its moles).
     */
    public static LightCrackingPlan of(Mechanism mechanism, List<String> components, List<TagKind> tags, List<Reaction> reactions) {
        if (mechanism == null) return null;
        int m = mechanism.species().size(), steps = mechanism.steps().size();
        var component = new int[m]; var account = new int[m]; var molar = new double[m];
        for (int i = 0; i < m; i++) {
            String id = mechanism.species().get(i);
            component[i] = components.indexOf(id);
            account[i] = -1;
            for (var record : reactions) {
                if (!(record.law() instanceof Reaction.Account law) || !law.compound().equals(id)) continue;
                String tag = record.uses().getFirst().tag();
                for (int t = 0; t < tags.size(); t++) if (tags.get(t).id().equals(tag)) { account[i] = t; molar[i] = tags.get(t).molarMass(); }
            }
            if (account[i] < 0) return null;
        }
        var nu = new double[steps][]; var reactant = new int[steps]; var heat = new double[steps];
        for (int j = 0; j < steps; j++) {
            var step = mechanism.steps().get(j);
            nu[j] = step.coefficients();
            reactant[j] = mechanism.index(step.law().orders().getFirst().compound());
            for (int i = 0; i < m; i++) heat[j] += nu[j][i] * mechanism.thermo(i).formationEnthalpy();
        }
        return new LightCrackingPlan(mechanism, component, account, molar, reactant, heat, nu);
    }

    public Mechanism mechanism() { return mechanism; }
    /** The species, component ids (the mechanism's order). */
    public List<String> species() { return mechanism.species(); }
    /** Species {@code i}'s index on the model's list, -1 where the list lacks it. */
    public int component(int i) { return component[i]; }
    /** Species {@code i}'s account tag on the axis. */
    public int account(int i) { return account[i]; }
    /** Species {@code i}'s account tag's molar mass, kg/mol. */
    public double accountMolarMass(int i) { return accountMolarMass[i]; }
    /** The steps, one per record (sorted by id). */
    public int steps() { return nu.length; }
    /** Step {@code j}'s change of the species per mole of the step. */
    public double[] nu(int j) { return nu[j].clone(); }
    /** The steps' changes {@code [step][species]}, a copy. */
    public double[][] nu() { var out = new double[nu.length][]; for (int j = 0; j < nu.length; j++) out[j] = nu[j].clone(); return out; }
    /** Step {@code j}'s reactant, a species index. */
    public int reactant(int j) { return reactant[j]; }
    /** Step {@code j}'s standard heat, J per mole of the step ({@code sum nu_i Hf_i}, above 0: taken from the stream). */
    public double heat(int j) { return heat[j]; }
    /** The standard heats, J/mol, a copy. */
    public double[] heats() { return heat.clone(); }
    /** Which steps run back (the records' {@code reversible}). */
    public boolean[] reversible() {
        var out = new boolean[nu.length];
        for (int j = 0; j < out.length; j++) out[j] = mechanism.steps().get(j).law().reversible();
        return out;
    }
    /** Each species' atoms by element {@code [species][element]}, the elements sorted by symbol (the records' formulas). */
    public double[][] atoms() {
        var elements = new java.util.TreeSet<String>();
        for (int i = 0; i < component.length; i++) elements.addAll(mechanism.formula(i).keySet());
        var order = List.copyOf(elements);
        var out = new double[component.length][order.size()];
        for (int i = 0; i < component.length; i++) for (int e = 0; e < order.size(); e++) out[i][e] = mechanism.formula(i).getOrDefault(order.get(e), 0.0);
        return out;
    }

    /** Step {@code j}'s forward constant at {@code kelvin}, 1/s (a first-order step): {@code A T^b exp(-E/RT)}. */
    public double forward(int j, double kelvin) {
        var law = mechanism.steps().get(j).law();
        double scale = law.temperatureExponent() == 0 ? 1 : DeterministicMath.pow(kelvin, law.temperatureExponent());
        return law.constant() * scale * DeterministicMath.exp(-law.activationKelvin() / kelvin);
    }

    /**
     * The step rates, mol/s, of the species' gas amounts {@code amounts} (mol, the mechanism's order) beside {@code inert} mol of
     * other gas at {@code kelvin} and {@code pascal}, in their own ideal-gas volume {@code N R T / P}: per mole of the gas,
     * a first-order step's rate is {@code k (n_reactant - n_products / (K_c V))} ({@link Mechanism#rates}).
     */
    public void rates(double[] amounts, double inert, double kelvin, double pascal, double[] out) {
        // A march's trial state may round an amount to just below 0: the gas holds none of it.
        double total = inert;
        var held = new double[component.length];
        for (int i = 0; i < component.length; i++) { held[i] = Math.max(0, amounts[i]); total += held[i]; }
        if (!(total > 0)) { java.util.Arrays.fill(out, 0); return; }
        double volume = total * IdealGasThermo.R * kelvin / pascal;
        mechanism.rates(held, inert, kelvin, pascal, volume, 0, out, new Mechanism.Tally());
    }

    /** The plug's rates: {@link #rates}. */
    @Override public void apply(double[] amounts, double inert, double kelvin, double pascal, double[] out) { rates(amounts, inert, kelvin, pascal, out); }

    /**
     * The step rates into {@code rates}, as {@link #rates} gives them, and their slopes by the amounts
     * {@code slopes[j][i] = d r_j / d n_i} (1/s; {@link Mechanism#slopes}). The volume follows the amounts,
     * {@code V = N R T / P} with {@code N} the inert and the amounts held: a rate is proportional to {@code V} and
     * {@code d V / d n_i = V / N}, so each slope gains {@code r_j / N}.
     */
    @Override public void slopes(double[] amounts, double inert, double kelvin, double pascal, double[] rates, double[][] slopes) {
        double total = inert;
        var held = new double[component.length];
        for (int i = 0; i < component.length; i++) { held[i] = Math.max(0, amounts[i]); total += held[i]; }
        if (!(total > 0)) { java.util.Arrays.fill(rates, 0); for (var row : slopes) java.util.Arrays.fill(row, 0); return; }
        double volume = total * IdealGasThermo.R * kelvin / pascal;
        mechanism.slopes(held, inert, kelvin, pascal, volume, rates, slopes);
        for (int j = 0; j < nu.length; j++) for (int i = 0; i < component.length; i++) slopes[j][i] += rates[j] / total;
    }
}
