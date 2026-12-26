package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.masstransfer.FoamingLaw;
import com.wormzjl.icheme.science.solute.AmineLaw;
import com.wormzjl.icheme.science.solute.BoundGas;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * Amine solvent between the network and a column (package C6 of batch 2026-12-25-amine-absorption): the network's streams carry
 * the acid gas an amine holds as two bound compounds of that amine, a column's axis carries apparent components only (water, the
 * amine, all of the carbon dioxide, all of the hydrogen sulfide). One instance reads one amine on one list of compounds.
 *
 * <p>{@link #apparent} takes each bound compound apart into one amine and one gas; {@link #network} puts a liquid together again
 * by the law ({@link BoundGas}); {@link #bind} does it with shares a solved table holds. A bound compound's molar mass is the sum
 * of its parts', so every conversion keeps the mass, the amine, the carbon dioxide and the hydrogen sulfide. The heat of absorption
 * stands in the bound compounds' own enthalpies.</p>
 *
 * <p>One amine: a solvent that holds a second one above {@link #SECOND_AMINE} of the first is refused, since the law reads no blend.</p>
 */
public non-sealed class SolventService extends AqueousService {
    /** The gases an amine binds, by their ids. */
    public static final String CARBON_DIOXIDE = "CarbonDioxide", HYDROGEN_SULFIDE = "HydrogenSulfide";
    /** The least share of a feed's moles that is a solvent's amine, or its water. */
    public static final double LEAST_AMINE = 1e-3;
    /** The most a second amine may be of the first, mole per mole. */
    public static final double SECOND_AMINE = 1e-3;

    /** Why a column in amine service takes no side draw, no stripping steam and no steam ejector, and needs a duty under its condenser. */
    public static final String NO_DRAWS = "a column in amine service takes no side draws, for its solvent leaves at the bottoms: remove them",
            NO_STEAM = "a column in amine service takes no stripping steam, for its reboiler boils its own water: remove it",
            NO_EJECTOR = "a column in amine service under vacuum has no water outlet for a steam ejector's condensed steam: choose a vacuum pump",
            NO_DUTY = "without reboiler duty a column in amine service boils no gas out of its solvent: set a reboiler duty";

    private final String amineId;
    private final AmineLaw.Amine law;
    private final int amine, carbon, sulfur, boundCarbon, boundSulfur;

    /** @throws IllegalArgumentException where {@code axis} lacks water, the amine, a gas or a bound compound */
    public SolventService(String amineId, List<String> axis) {
        super(axis.size(), place(axis, SplitTable.WATER));
        this.amineId = Objects.requireNonNull(amineId, "amineId");
        law = BoundGas.amine(amineId);
        if (law == null) throw new IllegalArgumentException("Amine service knows no amine " + amineId);
        amine = place(axis, amineId);
        carbon = place(axis, CARBON_DIOXIDE);
        sulfur = place(axis, HYDROGEN_SULFIDE);
        boundCarbon = place(axis, V3Chemistry.boundCarbonDioxide(amineId));
        boundSulfur = place(axis, V3Chemistry.boundHydrogenSulfide(amineId));
    }

    /** The compounds of amine {@code amineId}'s service, water left out: the amine, the two gases and the two bound compounds. */
    public static List<String> compounds(String amineId) {
        return List.of(amineId, CARBON_DIOXIDE, HYDROGEN_SULFIDE, V3Chemistry.boundCarbonDioxide(amineId), V3Chemistry.boundHydrogenSulfide(amineId));
    }

    /**
     * The amine of a feed, free and bound: the largest.
     *
     * @throws IllegalArgumentException the refusal a column shows: a feed without amine or water, or with a second amine
     */
    public static String amineOf(List<String> axis, double[] feed) {
        return amineOf(axis, feed, "feed");
    }

    /** The same of the stream a player knows as {@code stream}: a column's feed, or an absorber's solvent, whose gas holds no amine. */
    public static String amineOf(List<String> axis, double[] feed, String stream) {
        double total = 0, first = 0, second = 0;
        for (double n : feed) total += n;
        String found = null, other = null;
        for (String id : V3Chemistry.AMINES) {
            double n = 0;
            for (String held : List.of(id, V3Chemistry.boundCarbonDioxide(id), V3Chemistry.boundHydrogenSulfide(id))) {
                int i = axis.indexOf(held);
                if (i >= 0) n += feed[i];
            }
            if (n > first) {
                second = first;
                other = found;
                first = n;
                found = id;
            } else if (n > second) {
                second = n;
                other = id;
            }
        }
        if (!(first > LEAST_AMINE * total)) throw new IllegalArgumentException("The column is set to amine solvent; its " + stream + " holds no amine: add one, or set another service");
        int water = axis.indexOf(SplitTable.WATER);
        if (water < 0 || !(feed[water] > LEAST_AMINE * total)) throw new IllegalArgumentException("The column is set to amine solvent; its " + stream + " holds no water: add some");
        if (second > SECOND_AMINE * first)
            throw new IllegalArgumentException("The column's solvent holds two amines, " + found + " and " + other + "; it runs on one: take the other out");
        return found;
    }

    /** The note of a column in hydrocarbon service whose feed holds more than {@link #LEAST_AMINE} of an amine: its solve releases no bound gas. */
    public static final String UNSERVED = "Warning: the feed holds amine solvent; a column in hydrocarbon service releases no bound gas: set the column to amine service";

    /** Whether {@code feed} holds a solvent's worth of any amine, free or bound. */
    public static boolean holdsAmine(List<String> axis, double[] feed) {
        double total = 0, amine = 0;
        for (double n : feed) total += n;
        for (String id : V3Chemistry.AMINES)
            for (String held : List.of(id, V3Chemistry.boundCarbonDioxide(id), V3Chemistry.boundHydrogenSulfide(id))) {
                int i = axis.indexOf(held);
                if (i >= 0) amine += feed[i];
            }
        return amine > LEAST_AMINE * total;
    }

    /**
     * Mol of a solvent of apparent {@code flows} on {@code components} at {@code kelvin} as the network carries it, its gas bound
     * by the law: what a running column's set points are per mole of.
     *
     * @throws IllegalArgumentException for a feed that is no solvent ({@link #amineOf})
     */
    public static double networkMoles(List<String> components, double[] flows, double kelvin) {
        String amine = amineOf(components, flows);
        var axis = new ArrayList<>(components);
        for (String id : compounds(amine)) if (!axis.contains(id)) axis.add(id);
        double total = 0;
        for (double n : new SolventService(amine, axis).network(Arrays.copyOf(flows, axis.size()), kelvin, 0)) total += n;
        return total;
    }

    /** {@link #loading(double[])} of a solvent of {@code moles} on {@code compounds}, whichever its amine; NaN of a stream that is no solvent. */
    public static double loading(List<String> compounds, double[] moles) {
        if (!holdsAmine(compounds, moles) || !compounds.contains(SplitTable.WATER)) return Double.NaN;
        double gas = 0, amine = 0;
        for (String id : List.of(CARBON_DIOXIDE, HYDROGEN_SULFIDE)) gas += amount(compounds, moles, id);
        for (String id : V3Chemistry.AMINES) {
            double bound = amount(compounds, moles, V3Chemistry.boundCarbonDioxide(id)) + amount(compounds, moles, V3Chemistry.boundHydrogenSulfide(id));
            gas += bound;
            amine += amount(compounds, moles, id) + bound;
        }
        return gas / amine;
    }

    private static double amount(List<String> compounds, double[] moles, String id) {
        int i = compounds.indexOf(id);
        return i < 0 ? 0 : moles[i];
    }

    /** What a column of this service is asked to solve: apparent flows, mol/s, on its own compounds. */
    public record Request(com.wormzjl.icheme.science.column.v3.V3ComponentBasis basis, double[] flows, V3Chemistry chemistry) {
    }

    /**
     * The request of a feed of {@code moles}, mol/s on {@code axis}, water among them: its apparent compounds above
     * {@link DriftBands#NEW_COMPONENT} of it, in the axis' order, without another amine's traces.
     *
     * @throws IllegalArgumentException for a feed that is no solvent ({@link #amineOf})
     */
    public static Request request(List<String> axis, double[] moles) {
        String id = amineOf(axis, moles);
        var list = new ArrayList<>(axis);
        for (String compound : compounds(id)) if (!list.contains(compound)) list.add(compound);
        var service = new SolventService(id, list);
        double[] apparent = service.apparent(Arrays.copyOf(moles, list.size()));
        boolean[] others = service.others(list);
        double total = Arrays.stream(moles).sum();
        var ids = new ArrayList<String>();
        var flows = new ArrayList<Double>();
        for (int i = 0; i < apparent.length; i++) if (apparent[i] > DriftBands.NEW_COMPONENT * total && !others[i]) {
            ids.add(list.get(i));
            flows.add(apparent[i]);
        }
        return new Request(new com.wormzjl.icheme.science.column.v3.V3ComponentBasis(ids), flows.stream().mapToDouble(Double::doubleValue).toArray(), new V3Chemistry(id, 0));
    }

    /** Mol of carbon dioxide and hydrogen sulfide, free and bound, per mole of this service's amine in {@code moles}; 0 without the amine. */
    public double loading(double[] moles) {
        double[] apparent = apparent(moles);
        return apparent[amine] > 0 ? (apparent[carbon] + apparent[sulfur]) / apparent[amine] : 0;
    }

    /**
     * The most acid gas {@code lean} can hold per mole of amine under {@code gas} at {@code kelvin} and {@code pascal}: where the acid gases it
     * took up, in the gas's own proportion, stand over it at their pressure in that gas. What the trays do short of it is their own; past
     * it no tray takes any more. Its own loading where the gas brings none; 0 without amine or water.
     *
     * @param anionPerAmine mol of a strong acid's anion per mol of amine
     */
    public double limit(double[] lean, double[] gas, double kelvin, double pascal, double anionPerAmine) {
        double[] held = apparent(lean);
        double a = held[amine], kilograms = held[water] * WATER_KILOGRAMS, c = gas[carbon], s = gas[sulfur], total = java.util.Arrays.stream(gas).sum();
        if (!(a > 0) || !(kilograms > 0)) return 0;
        double own = (held[carbon] + held[sulfur]) / a;
        if (!(c + s > 0)) return own;
        double over = (c + s) / total * pascal, m = a / kilograms;
        var state = new AmineLaw.State();
        double low = 0, high = LIMIT_LOADING;
        for (int i = 0; i < 40; i++) {
            double added = .5 * (low + high) * m / (c + s);
            AmineLaw.solve(law, kelvin, m, held[carbon] / kilograms + added * c, held[sulfur] / kilograms + added * s, Math.max(0, anionPerAmine) * m, state);
            if (state.converged && state.carbonDioxidePascal + state.hydrogenSulfidePascal < over) low = .5 * (low + high);
            else high = .5 * (low + high);
        }
        return own + low;
    }

    /** The most acid gas per amine {@link #limit} looks for. */
    private static final double LIMIT_LOADING = 2;

    /** The amine this service reads. */
    @Override
    public String amineId() {
        return amineId;
    }

    @Override
    V3Chemistry chemistry(double anion, double cation) {
        return new V3Chemistry(amineId, anion);
    }

    /** The moles of the amine, free or bound. */
    @Override
    public double basis(double[] moles) {
        return apparent(moles)[amine];
    }

    @Override
    String noDraws() {
        return NO_DRAWS;
    }

    @Override
    String unboiled() {
        return "the reboiler does not boil the solvent";
    }

    @Override
    String heat() {
        return "the reboiler's";
    }

    @Override
    boolean takesSteam() {
        return false;
    }

    @Override
    double cleanFactor() {
        return FoamingLaw.REGENERATOR;
    }

    @Override
    boolean foamsByDirt() {
        return true;
    }

    @Override
    int follows() {
        return amine;
    }

    /** The other amines and their bound compounds: a trace of one is carried as the solvent's own amine, down the column. */
    @Override
    public boolean[] others(List<String> axis) {
        boolean[] out = new boolean[axis.size()];
        for (String id : V3Chemistry.AMINES) {
            if (id.equals(amineId)) continue;
            for (String held : List.of(id, V3Chemistry.boundCarbonDioxide(id), V3Chemistry.boundHydrogenSulfide(id))) if (axis.contains(held)) out[axis.indexOf(held)] = true;
        }
        return out;
    }

    /** The place of the amine. */
    public int amine() {
        return amine;
    }

    /** Whether {@code c} is the solvent itself: water, the amine or a bound compound. */
    @Override
    boolean solvent(int c) {
        return c == water || c == amine || c == boundCarbon || c == boundSulfur;
    }

    /** Whether {@code held} holds the parts of the bound compound at {@code c}; false for any other compound. */
    @Override
    boolean partsHeld(int c, boolean[] held) {
        return held[amine] && (c == boundCarbon && held[carbon] || c == boundSulfur && held[sulfur]);
    }

    /** The shares of the carbon dioxide and of the hydrogen sulfide of {@code moles}, as the network carries them, that are bound. */
    @Override
    double[] arrived(double[] moles) {
        double c = moles[boundCarbon] + moles[carbon], s = moles[boundSulfur] + moles[sulfur];
        return new double[] {c > 0 ? moles[boundCarbon] / c : 0, s > 0 ? moles[boundSulfur] / s : 0};
    }

    /** {@code moles} with each bound compound as one amine and one gas. */
    @Override
    public double[] apparent(double[] moles) {
        if (moles.length != size) throw new IllegalArgumentException("Moles on the service's list");
        double[] out = moles.clone();
        double c = out[boundCarbon], s = out[boundSulfur];
        out[amine] += c + s;
        out[carbon] += c;
        out[sulfur] += s;
        out[boundCarbon] = 0;
        out[boundSulfur] = 0;
        return out;
    }

    @Override
    double[] network(double[] apparent, double kelvin, double anionPerAmine, double[] otherwise) {
        double[] share = shares(apparent, kelvin, anionPerAmine), out = apparent.clone();
        if (share == null) share = otherwise;
        bind(out, share[0], share[1]);
        return out;
    }

    /** The shares of the carbon dioxide and of the hydrogen sulfide of a liquid of apparent amounts {@code apparent} that its amine binds; null where the law does not settle. */
    @Override
    double @Nullable [] shares(double[] apparent, double kelvin, double anionPerAmine) {
        double a = apparent[amine], c = apparent[carbon], s = apparent[sulfur];
        if (!(a > 0) || !(apparent[water] > 0) || !(c > 0 || s > 0)) return new double[2];
        var split = BoundGas.split(law, kelvin, apparent[water], a, c, s, anionPerAmine * a);
        if (!split.settled()) return null;
        return new double[] {c > 0 ? Math.min(1, split.boundCarbonDioxide() / c) : 0, s > 0 ? Math.min(1, split.boundHydrogenSulfide() / s) : 0};
    }

    /** Binds the shares {@code c} and {@code s} of {@code moles}' gases to its amine, in place, never more than the amine there is. */
    @Override
    void bind(double[] moles, double c, double s) {
        double nc = c * moles[carbon], ns = s * moles[sulfur], both = nc + ns;
        if (!(both > 0)) return;
        if (both > moles[amine]) {
            double fit = moles[amine] / both;
            nc *= fit;
            ns *= fit;
        }
        moles[boundCarbon] += nc;
        moles[boundSulfur] += ns;
        moles[carbon] = Math.max(0, moles[carbon] - nc);
        moles[sulfur] = Math.max(0, moles[sulfur] - ns);
        moles[amine] = Math.max(0, moles[amine] - nc - ns);
    }

    @Override
    List<String> carried(List<String> axis, double[] feed) {
        return carried(compounds(amineId), axis, feed);
    }
}
