package com.wormzjl.icheme.science.purifier;

import java.util.function.ToDoubleFunction;

/**
 * The placeholder gas purifier's law (batch 2026-12-23-test-world-hydroprocessing, PG; owner: "PSA and amine absorber will be necessary
 * to get the recycle working. Maybe just put a placeholder purifier for now"). One adsorber set stands for an amine absorber and the
 * pressure swing unit after it: fixed shares of the feed leave as product, whatever its size, its load and its age. It holds no
 * fluid, takes no steam and gives no heat.
 *
 * <p>The off gas is the feed less the product, compound by compound and in energy, so mass and energy close by construction. The feed's
 * solids and what its liquids carry (sulfur, metals, salts) leave with the off gas.
 */
public final class GasPurifier {
    /** The share of the hydrogen that leaves as product: what an amine wash of the whole gas and a pressure swing unit on its purge lose together (RECALLED). */
    public static final double HYDROGEN_RECOVERY = .99;
    /** The share of every other compound that leaves as product: it keeps about 100 ppm of hydrogen sulfide in a sour recycle, as an amine wash does. */
    public static final double SLIP = .001;
    /** What the gas loses from the feed to the product, Pa; the off gas's pressure, Pa absolute. */
    public static final double PRESSURE_DROP = 5e4, OFF_GAS_PRESSURE = 5e5;

    private GasPurifier() {
    }

    /** What leaves: amounts in the feed's order and unit, and the energy that goes with each. */
    public record Split(double[] product, double productEnergy, double[] offGas, double offGasEnergy) {
    }

    /**
     * @param feed          the feed's amounts, mol or mol/s
     * @param energy        what they carry, J or W
     * @param hydrogen      hydrogen's place in {@code feed}, negative where the feed's compounds have none
     * @param productEnergy the energy of a product of these amounts at the feed's temperature and the product's pressure
     */
    public static Split split(double[] feed, double energy, int hydrogen, ToDoubleFunction<double[]> productEnergy) {
        double[] product = new double[feed.length], offGas = new double[feed.length];
        for (int i = 0; i < feed.length; i++) {
            product[i] = (i == hydrogen ? HYDROGEN_RECOVERY : SLIP) * feed[i];
            offGas[i] = feed[i] - product[i];
        }
        double taken = productEnergy.applyAsDouble(product);
        return new Split(product, taken, offGas, energy - taken);
    }
}
