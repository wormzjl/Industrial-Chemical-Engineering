package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.thermo.StockAxes;
import com.wormzjl.icheme.science.material.IdealGasThermo;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.solute.TagKind;
import java.util.Arrays;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Oxygen in a reactor's intake. On a hydrotreating catalyst it burns: hydrogen first (O2 + 2 H2 to 2 H2O, which the catalyst
 * runs from about 120 °C), then whatever else burns, each compound in proportion to the oxygen it needs, whole, to carbon
 * dioxide, water, sulfur dioxide and nitrogen. A petroleum cut burns with the sulfur and nitrogen its tags hold; its other tags
 * go with it. What oxygen is left when nothing burns any more meets the catalyst's coke and sulfide (the burn of
 * {@code ReactorOperation}). A trace so passes unnoticed, 1 % by volume in hydrogen heats it by about 165 K, and nothing stops
 * the bed.
 *
 * <p>The conversion is first order in the oxygen over the bed's catalyst ({@link #conversion}): {@link #RATE} is READ from
 * Fraunhofer UMSICHT's coke oven gas runs (Suh, Watermann, Zeidler-Fandrich, c2c conference 2022, figure 5: a sulfided
 * cobalt-molybdenum catalyst converts 75 % at 250 °C, 5 bar, 22 500 volumes of gas an hour a volume of catalyst);
 * {@link #ENERGY} is ASSUMED. Pure and shared: the sheet's reactor and the built one call the same law.
 */
public final class Oxidation {
    /** The first-order rate at {@link #RATE_KELVIN}, normal m³ of gas a second a m³ of catalyst: ln 4 at 22 500 an hour. */
    public static final double RATE = 1.3862943611198906 * 22500 / 3600, RATE_KELVIN = 523.15;
    /** Its activation energy, J/mol: ASSUMED, the middle of the 50 to 70 kJ/mol usual for hydrogen's oxidation on oxides and sulfides. */
    public static final double ENERGY = 60e3;
    /** An ideal gas's volume at 0 °C and 1 atm, m³/mol. */
    public static final double NORMAL_VOLUME = .022414;
    private static final double SULFUR = .03206, NITROGEN = .014007;
    /** The formulas' columns ({@code MaterialCatalog.FORMULA_ELEMENTS}). */
    private static final int C = 0, H = 1, N = 2, O = 3, S = 4, CL = 5;

    private final double[] weights, demand, formation;
    private final double[][] atoms;
    private final boolean[] cut;
    private final int oxygen, hydrogen, water, dioxide, sulfurDioxide, nitrogen, sulfurTag, nitrogenTag;

    /**
     * On {@code components} with their molar masses (kg/mol), which are petroleum cuts, their formulas (atoms a molecule, all 0
     * for none) and their {@code formation} enthalpies (J/mol; NaN for none known), and the tags' ids. A compound with no formula or
     * enthalpy, one with chlorine, and one whose products the list lacks do not burn.
     */
    public Oxidation(List<String> components, double[] weights, boolean[] cut, double[][] formulas, ToDoubleFunction<String> formation, List<String> tags) {
        int n = components.size();
        this.weights = weights.clone();
        this.cut = cut.clone();
        atoms = formulas;
        oxygen = components.indexOf("Oxygen");
        hydrogen = components.indexOf("Hydrogen");
        water = components.indexOf("Water");
        dioxide = components.indexOf("CarbonDioxide");
        sulfurDioxide = components.indexOf("SulfurDioxide");
        nitrogen = components.indexOf("Nitrogen");
        sulfurTag = tags.indexOf("sulfur");
        nitrogenTag = tags.indexOf("nitrogen");
        demand = new double[n];
        this.formation = new double[n];
        for (int i = 0; i < n; i++) {
            this.formation[i] = formation.applyAsDouble(components.get(i));
            var a = atoms[i];
            boolean made = (a[C] == 0 || dioxide >= 0) && (a[H] == 0 || water >= 0) && (a[S] == 0 || sulfurDioxide >= 0) && (a[N] == 0 || nitrogen >= 0);
            double need = a[C] + a[H] / 4 + a[S] - a[O] / 2;
            demand[i] = made && a[CL] == 0 && need > 0 && Double.isFinite(this.formation[i]) ? need : 0;
        }
    }

    /** The law on {@code model}'s list: its catalog's formulas and formation enthalpies (the network package's, else the ideal gas's). */
    public static Oxidation of(FluidThermodynamics model) {
        var catalog = model.catalog();
        var ids = model.components();
        String network = FluidMaterialCatalog.networkPackage(catalog);
        var names = catalog.conservedComponents(network);
        var values = catalog.formationEnthalpies(network);
        var cut = new boolean[ids.size()];
        for (int i = 0; i < cut.length; i++) cut[i] = !ids.get(i).equals("Water") && "petroleum_fraction".equals(catalog.name(ids.get(i)).kind());
        return new Oxidation(ids, model.molecularWeights(), cut, StockAxes.formulas(catalog, model), id -> {
            int k = names.indexOf(id);
            return k >= 0 && Double.isFinite(values[k]) ? values[k] : catalog.idealGasThermo(id).map(IdealGasThermo::formationEnthalpy).orElse(Double.NaN);
        }, model.tagModel().tags().stream().map(TagKind::id).toList());
    }

    /** Oxygen's index on the list; -1 where it lacks it. */
    public int oxygen() {
        return oxygen;
    }

    /** The share of the oxygen (or of what burns, where that is less) that reacts in {@code gasMolesPerSecond} over {@code catalystCubicMetres} at {@code kelvin}; 0 where the temperature is not known. */
    public double conversion(double kelvin, double catalystCubicMetres, double gasMolesPerSecond) {
        if (!(kelvin > 0) || !Double.isFinite(kelvin) || !(catalystCubicMetres > 0) || !(gasMolesPerSecond > 0)) return 0;
        return -DeterministicMath.expm1(-RATE * RateTerms.arrhenius(ENERGY, RATE_KELVIN, kelvin) * catalystCubicMetres / (gasMolesPerSecond * NORMAL_VOLUME));
    }

    /** The gas in {@code moles}: all but the petroleum cuts, mol. */
    public double gas(double[] moles) {
        double sum = 0;
        for (int i = 0; i < moles.length; i++) if (!cut[i]) sum += moles[i];
        return sum;
    }

    /** The oxygen {@code moles} hold beyond what everything in them that burns needs, mol; below 0 where there is too little. */
    public double spare(double[] moles, double[][] tags) {
        if (oxygen < 0) return 0;
        double need = 0;
        for (int i = 0; i < moles.length; i++) need += need(i, moles, tags);
        return moles[oxygen] - need;
    }

    /** The oxygen component {@code i} of {@code moles} needs to burn whole, mol. */
    private double need(int i, double[] moles, double[][] tags) {
        if (!(demand[i] > 0) || !(moles[i] > 0)) return 0;
        return moles[i] * demand[i] * (1 - bound(i, moles, tags)) + held(i, tags, sulfurTag) / SULFUR;
    }

    /** The share of cut {@code i}'s mass that is the sulfur and nitrogen its tags hold, which its formula does not count. */
    private double bound(int i, double[] moles, double[][] tags) {
        return cut[i] ? Math.min(1, (held(i, tags, sulfurTag) + held(i, tags, nitrogenTag)) / (moles[i] * weights[i])) : 0;
    }

    private double held(int i, double[][] tags, int tag) {
        return cut[i] && tags != null && tag >= 0 && tag < tags.length && (tag != sulfurTag || sulfurDioxide >= 0) && (tag != nitrogenTag || nitrogen >= 0) ? Math.max(0, tags[tag][i]) : 0;
    }

    /**
     * What a burn leaves: the share {@code keep} of each component (and of the tags it carries), the moles {@code made} and the
     * {@code heat}, J at 298.15 K, released above 0.
     */
    record Burnt(double[] keep, double[] made, double heat) {
        /** {@code stream} after the burn, with {@code share} of what it made and of its heat. */
        BedStream of(BedStream stream, double share) {
            var moles = new double[stream.moles().length];
            for (int i = 0; i < moles.length; i++) moles[i] = stream.moles()[i] * keep[i] + share * made[i];
            var tags = new double[stream.tags().length][];
            for (int t = 0; t < tags.length; t++) {
                tags[t] = stream.tags()[t].clone();
                for (int i = 0; i < tags[t].length; i++) tags[t][i] *= keep[i];
            }
            return new BedStream(moles, tags, stream.enthalpy() + share * heat);
        }
    }

    /**
     * An intake after its oxygen burnt: the feed, the hydrogen (which carries what the two made, and its heat) and the quench, with
     * the two heats, J, and whether the quench brings more oxygen than its own fuel takes ({@link #foot}).
     */
    public record Intake(BedStream feed, BedStream hydrogen, BedStream quench, double topHeat, double quenchHeat, boolean spare) {
    }

    /**
     * The oxygen of an intake burnt to the share {@code conversion}: the feed's and the hydrogen's together at the bed's top, the
     * quench's on its own fuel where it comes in. Null where nothing burns and the quench has none to spare.
     */
    public Intake fire(BedStream feed, BedStream hydrogen, BedStream quench, double conversion) {
        var top = feed.plus(hydrogen);
        var hot = burn(top.moles(), top.tags(), conversion);
        var cold = burn(quench.moles(), quench.tags(), conversion);
        boolean spare = oxygen >= 0 && quench.moles()[oxygen] > 0 && spare(quench.moles(), quench.tags()) > 0;
        if (hot == null && cold == null && !spare) return null;
        return new Intake(hot == null ? feed : hot.of(feed, 0), hot == null ? hydrogen : hot.of(hydrogen, 1), cold == null ? quench : cold.of(quench, 1),
                hot == null ? 0 : hot.heat(), cold == null ? 0 : cold.heat(), spare);
    }

    /** The bed's {@code effluent} after the oxygen a quench had to spare burnt in it, at the bed's foot; itself where none does. */
    public BedStream foot(BedStream effluent, double conversion) {
        var burnt = burn(effluent.moles(), effluent.tags(), conversion);
        return burnt == null ? effluent : burnt.of(effluent, 1);
    }

    /**
     * {@code moles} with their {@code tags} (kg by tag and carrier; null for none) burnt to the share {@code conversion}: hydrogen
     * first, then the rest. Null where nothing burns.
     */
    Burnt burn(double[] moles, double[][] tags, double conversion) {
        if (oxygen < 0 || !(moles[oxygen] > 0) || !(conversion > 0)) return null;
        int n = moles.length;
        double held = moles[oxygen], free = hydrogen < 0 || !(demand[hydrogen] > 0) ? 0 : Math.max(0, moles[hydrogen]) / 2, rest = 0;
        var need = new double[n];
        for (int i = 0; i < n; i++) if (i != hydrogen) rest += need[i] = need(i, moles, tags);
        double all = free + rest;
        if (!(all > 0)) return null;
        double taken = conversion * Math.min(held, all);
        boolean whole = taken >= all;
        double byHydrogen = Math.min(free, taken), share = whole ? 1 : rest > 0 ? Math.min(1, (taken - byHydrogen) / rest) : 0;
        var keep = new double[n];
        Arrays.fill(keep, 1);
        var made = new double[n];
        double heat = 0;
        keep[oxygen] = taken >= held ? 0 : 1 - taken / held;
        if (free > 0) {
            double burnt = whole ? 1 : byHydrogen / free, moved = moles[hydrogen] * burnt;
            keep[hydrogen] = 1 - burnt;
            made[water] += moved;
            heat += moved * formation[hydrogen];
        }
        if (share > 0) for (int i = 0; i < n; i++) {
            if (!(need[i] > 0)) continue;
            double moved = moles[i] * share, organic = moved * (1 - bound(i, moles, tags));
            var a = atoms[i];
            keep[i] = 1 - share;
            if (a[C] > 0) made[dioxide] += organic * a[C];
            if (a[H] > 0) made[water] += organic * a[H] / 2;
            double sulfur = organic * a[S] + share * held(i, tags, sulfurTag) / SULFUR, freed = organic * a[N] / 2 + share * held(i, tags, nitrogenTag) / NITROGEN / 2;
            if (sulfur > 0) made[sulfurDioxide] += sulfur;
            if (freed > 0) made[nitrogen] += freed;
            heat += moved * formation[i];
        }
        for (int i = 0; i < n; i++) if (made[i] > 0) heat -= made[i] * formation[i];
        return new Burnt(keep, made, heat);
    }
}
