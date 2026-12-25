package com.wormzjl.icheme.science.solute;

/**
 * The acid gas an amine's water holds bound where the gas around it stands at the law's fugacity (batch
 * 2026-12-25-amine-absorption, N1), at one temperature: per gas g, {@code f_g(x) = F_g n_g} with {@code n_g = G_g - b_g(x)},
 * {@code x} the gas the liquid holds in the law (bound and molecular), {@code G_g} the holdup's whole amount and {@code F_g}
 * the fugacity per molecular mole. The residual {@code b(x) + f(x)/F - G} rises with {@code x} from {@code -G} at 0, so a
 * bracketed secant finds its root, and the two gases are solved in turn, each at the other's last amount, until neither moves.
 * Where most of the gas is bound, the molecular gas is read as {@code f/F}, not as a difference of two large amounts. Pure; one use at a time.
 */
public final class BoundGasBalance {
    /** The law solves an answer may take; past them it is not settled. */
    public static final int MOST_SOLVES = 400;
    /** The relative move of a liquid total below which the pair of gases has settled. */
    private static final double SETTLED = 1e-10;
    /** The share of a gas's amount a root's bracket is closed to. */
    private static final double BRACKET = 1e-13;

    private final AmineLaw.Amine amine;
    private final double waterKilograms, amineMoles, strongAnionMoles;
    private final double[] amounts, perMole;
    private final AmineLaw.State state = new AmineLaw.State();
    /** The liquid's totals, kept from answer to answer as the next one's start. */
    private final double[] liquid = new double[2];
    /** The bound moles of the last settled answer. */
    private final double[] bound = new double[2];
    private double kelvin;
    private int solves, limit;

    /** {@code amounts}: G per gas, mol; {@code perMole}: F per gas, Pa/mol; {@code start}: the gas bound now, mol. Carbon dioxide first. */
    public BoundGasBalance(AmineLaw.Amine amine, double waterKilograms, double amineMoles, double strongAnionMoles, double[] amounts, double[] perMole, double[] start) {
        this.amine = amine; this.waterKilograms = waterKilograms; this.amineMoles = amineMoles; this.strongAnionMoles = strongAnionMoles;
        this.amounts = amounts.clone(); this.perMole = perMole.clone();
        for (int g = 0; g < 2; g++) liquid[g] = amounts[g] > 0 ? Math.max(start[g], 1e-3 * amounts[g]) : 0;
    }

    /** The bound gas of the last settled answer, mol. */
    public double bound(int g) { return bound[g]; }
    /** The law solves of every answer so far. */
    public int solves() { return solves; }
    /** Whether the last law solve stood outside the law's range. */
    public boolean outsideRange() { return state.outsideRange; }

    /** The balance at {@code kelvin}; false where the law or the two gases do not settle, which leaves no answer. */
    public boolean settle(double kelvin) {
        this.kelvin = kelvin; limit = solves + MOST_SOLVES;
        double[] start = liquid.clone(), molecular = new double[2], held = new double[2];
        boolean pair = amounts[0] > 0 && amounts[1] > 0;
        double last = Double.NaN;
        while (true) {
            double moved = 0, step = 0;
            for (int g = 0; g < 2; g++) {
                if (!(amounts[g] > 0)) continue;
                double before = liquid[g];
                if (!root(g)) { liquid[0] = start[0]; liquid[1] = start[1]; return false; }
                molecular[g] = fugacity(g) / perMole[g]; held[g] = liquid[g] * boundShare(g);
                step = liquid[g] - before;
                moved = Math.max(moved, Math.abs(liquid[g] - before) / liquid[g]);
            }
            if (!pair || moved < SETTLED) break;
            // The turns are one fixed point on the sulfide's total: two steps of it give the limit of their series (Steffensen),
            // which gases that compete for the last free amine need, whose steps shrink by a part in a thousand a turn.
            double ratio = step / last;
            if (Math.abs(ratio) < 1) { liquid[1] = Math.max(liquid[1] + step * ratio / (1 - ratio), .1 * liquid[1]); last = Double.NaN; }
            else last = step;
        }
        // The two are equal at the root; each is read from the smaller of its parts, which keeps its digits.
        for (int g = 0; g < 2; g++) bound[g] = !(amounts[g] > 0) ? 0 : molecular[g] < .5 * amounts[g] ? amounts[g] - molecular[g] : Math.min(held[g], amounts[g]);
        return true;
    }

    /** Gas {@code g}'s root into its liquid total, the other gas's kept; false where the law fails or the solves are spent. */
    private boolean root(int g) {
        double whole = amounts[g], a = liquid[g], fa = residual(g, a);
        if (Double.isNaN(fa)) return false;
        if (Math.abs(fa) <= BRACKET * whole) return true;
        // The residual rises by about one per mole or faster, so a step of its own size reaches the root or passes it.
        double b, fb, low = 0, flow = -whole;
        for (double step = Math.abs(fa); ; step *= 4) {
            b = fa > 0 ? a - step : a + step;
            if (!(b > low)) { b = low; fb = flow; break; }
            fb = residual(g, b);
            if (Double.isNaN(fb)) return false;
            if (fb == 0) { liquid[g] = b; return true; }
            if (fa > 0 != fb > 0) break;
            a = b; fa = fb;
        }
        // The secant between the bracket's ends, an end kept twice at half its residual (Illinois), a halving where it is slow.
        int kept = 0;
        while (Math.abs(b - a) > BRACKET * whole) {
            double x = kept > 3 ? .5 * (a + b) : b - fb * (b - a) / (fb - fa);
            if (!(x > Math.min(a, b) && x < Math.max(a, b))) x = .5 * (a + b);
            if (x == a || x == b) break;
            double fx = residual(g, x);
            if (Double.isNaN(fx)) return false;
            liquid[g] = x;
            if (Math.abs(fx) <= BRACKET * whole) return true;
            if (fx > 0 != fb > 0) { a = b; fa = fb; kept = 0; }
            else { fa *= .5; kept = kept > 3 ? 0 : kept + 1; }
            b = x; fb = fx;
        }
        return !Double.isNaN(residual(g, liquid[g] = b > 0 ? b : a));
    }

    /** {@code b(x) + f(x)/F - G} of gas {@code g} at the liquid total {@code x}; NaN where the law does not settle. */
    private double residual(int g, double x) {
        if (solves >= limit || !(perMole[g] > 0)) return Double.NaN;
        solves++;
        double carbon = (g == 0 ? x : liquid[0]) / waterKilograms, sulfur = (g == 1 ? x : liquid[1]) / waterKilograms;
        AmineLaw.solve(amine, kelvin, amineMoles / waterKilograms, carbon, sulfur, strongAnionMoles / waterKilograms, state);
        double f = fugacity(g);
        if (!state.converged || !Double.isFinite(f)) return Double.NaN;
        return x * boundShare(g) + f / perMole[g] - amounts[g];
    }

    private double fugacity(int g) { return g == 0 ? state.carbonDioxidePascal : state.hydrogenSulfidePascal; }

    /** The share of the liquid's gas {@code g} its amine holds (the split of {@code V3AmineProperties}): never more than there is amine. */
    private double boundShare(int g) {
        double paired = state.molality(AmineLaw.Species.PROTONATED_AMINE) + state.molality(AmineLaw.Species.CARBAMATE);
        double s = paired / (paired + state.molality(AmineLaw.Species.HYDROGEN_ION));
        double free = state.molality(g == 0 ? AmineLaw.Species.CARBON_DIOXIDE : AmineLaw.Species.HYDROGEN_SULFIDE);
        double ions = g == 0 ? state.molality(AmineLaw.Species.BICARBONATE) + state.molality(AmineLaw.Species.CARBONATE) + state.molality(AmineLaw.Species.CARBAMATE)
                : state.molality(AmineLaw.Species.BISULFIDE);
        return ions > 0 ? s * ions / (ions + free) : 0;
    }
}
