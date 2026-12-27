package com.wormzjl.icheme.science.purifier;

/**
 * The placeholder gas purifier's law (batch 2026-12-23-test-world-hydroprocessing, PG; owner: "PSA and amine absorber will be necessary
 * to get the recycle working. Maybe just put a placeholder purifier for now"). One adsorber set stands for an amine absorber and the
 * pressure swing unit after it: fixed shares of the feed leave as product, whatever its size, its load and its age. It holds no
 * fluid, takes no steam and gives no heat.
 *
 * <p>Both outlets leave at one temperature, the one at which they carry the feed's energy at their own pressures: the gas warms or cools
 * as a whole when it is let down. The off gas is the feed less the product, compound by compound and in energy, so mass and energy close by
 * construction and what the search leaves of its root is in the off gas. The feed's solids and what its liquids carry (sulfur, metals,
 * salts) leave with the off gas.
 */
public final class GasPurifier {
    /** The share of the hydrogen that leaves as product: what an amine wash of the whole gas and a pressure swing unit on its purge lose together (RECALLED). */
    public static final double HYDROGEN_RECOVERY = .99;
    /** The share of every other compound that leaves as product: it keeps about 100 ppm of hydrogen sulfide in a sour recycle, as an amine wash does. */
    public static final double SLIP = .001;
    /** What the gas loses from the feed to the product, Pa; the off gas's pressure, Pa absolute. */
    public static final double PRESSURE_DROP = 5e4, OFF_GAS_PRESSURE = 5e5;

    /** The search ends at this share of the gas's n R T, about 1e-7 K times its temperature, or at this width, K. */
    private static final double CLOSE = 1e-7, WIDTH = 1e-7;
    /** A gas's heat capacity for the search's first step, J/(mol K); the longest step, K; the most steps. */
    private static final double FIRST_SLOPE = 30, LONGEST = 100;
    private static final int STEPS = 60;
    private static final double GAS_CONSTANT = 8.314462618;

    private GasPurifier() {
    }

    /** The energy of these amounts at this temperature and an outlet's pressure, in the feed's unit: J or W. */
    @FunctionalInterface
    public interface Energy {
        double at(double[] amounts, double kelvin);
    }

    /** What leaves: amounts in the feed's order and unit, the temperature of both, and the energy that goes with each. */
    public record Split(double[] product, double[] offGas, double temperature, double productEnergy, double offGasEnergy) {
    }

    /** The pressure the off gas leaves at beside a product at {@code pressure}, Pa: never over the feed's. */
    public static double offGasPressure(double pressure) {
        return Math.min(OFF_GAS_PRESSURE, pressure + PRESSURE_DROP);
    }

    /** The hydrogen's share {@link #HYDROGEN_RECOVERY} and the rest's {@link #SLIP} of {@code feed}. {@code hydrogen} is its place, negative where the compounds have none. */
    public static double[] product(double[] feed, int hydrogen) {
        double[] product = new double[feed.length];
        for (int i = 0; i < feed.length; i++) product[i] = (i == hydrogen ? HYDROGEN_RECOVERY : SLIP) * feed[i];
        return product;
    }

    /**
     * @param feed     the feed's amounts, mol or mol/s, some of them over zero
     * @param energy   what they carry with their solids, J or W
     * @param hydrogen hydrogen's place in {@code feed}, negative where the feed's compounds have none
     * @param kelvin   the feed's temperature, where the search starts
     * @param product  the product's energy
     * @param offGas   the off gas's, with the feed's solids
     */
    public static Split split(double[] feed, double energy, int hydrogen, double kelvin, Energy product, Energy offGas) {
        double[] out = product(feed, hydrogen), rest = new double[feed.length];
        double total = 0;
        for (int i = 0; i < feed.length; i++) {
            rest[i] = feed[i] - out[i];
            total += feed[i];
        }
        double temperature = temperature(kelvin, total, t -> product.at(out, t) + offGas.at(rest, t) - energy);
        double taken = product.at(out, temperature);
        return new Split(out, rest, temperature, taken, energy - taken);
    }

    /** Where {@code gap}, which rises with temperature, is nought: steps out from {@code start} until it changes sign, then the line and the middle by turns. */
    private static double temperature(double start, double moles, java.util.function.DoubleUnaryOperator gap) {
        double close = CLOSE * moles * GAS_CONSTANT * start, a = start, at = gap.applyAsDouble(a);
        if (Math.abs(at) <= close) return a;
        double step = Math.clamp(-at / (FIRST_SLOPE * moles), -LONGEST, LONGEST), b = a, over = at;
        for (int i = 0; i < STEPS && over * at > 0; i++) {
            a = b;
            at = over;
            b = a + step;
            over = gap.applyAsDouble(b);
            if (Math.abs(over) <= close) return b;
            step = Math.copySign(Math.min(LONGEST, 2 * Math.abs(step)), step);
        }
        if (over * at > 0) throw new IllegalStateException("no outlet temperature closes the purifier's energy");
        for (int i = 0; i < STEPS && Math.abs(b - a) > WIDTH; i++) {
            double middle = i % 3 == 2 ? (a + b) / 2 : a - at * (b - a) / (over - at), value = gap.applyAsDouble(middle);
            if (Math.abs(value) <= close) return middle;
            if (value * at > 0) {
                a = middle;
                at = value;
            } else {
                b = middle;
                over = value;
            }
        }
        return Math.min(a, b);
    }
}
