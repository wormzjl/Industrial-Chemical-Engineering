package com.wormzjl.icheme.science.adsorption;

import com.wormzjl.icheme.science.adsorption.SwingCycle.Feed;

import static com.wormzjl.icheme.science.adsorption.SwingBed.sum;
import static com.wormzjl.icheme.science.adsorption.SwingSolid.GAS_CONSTANT;

/**
 * What a cycle's result means for the set (the law check's {@code readings}).
 *
 * @param purity the light gas's share of the product; NaN without product
 * @param recovery the light gas in the product per light gas fed; NaN without any fed
 * @param product all product, mol/s
 * @param tail all tail gas, mol/s
 * @param feed all feed, mol/s
 * @param closure feed less product and tail by compound, mol/s: what the beds gained in the cycle
 * @param speed the gas's speed in the empty bed's cross section on feed, m/s
 * @param drop the pressure drop over the bed on feed (Ergun), Pa
 * @param lift the speed that lifts the pellets (Wen and Yu's minimum fluidization speed), m/s
 * @param volumes the bed volumes of feed a bed takes in its adsorption, at the high pressure
 */
public record SwingReadings(double purity, double recovery, double product, double tail, double feed, double[] closure, double speed, double drop, double lift, double volumes) {
    /** Standard gravity, m/s2. */
    static final double GRAVITY = 9.80665;

    /** The readings of a cycle. {@code light} is the light gas's index; molar masses (kg/mol) and viscosities (Pa s) are by compound. */
    public static SwingReadings of(SwingBed bed, SwingSolid solid, SwingSettings set, Feed feed, SwingCycle.Result r, int light, double[] molarMass, double[] viscosity) {
        double p = sum(r.product()), f = sum(r.fed()), t = sum(r.tail()), high = set.high();
        double u = r.perBed() * GAS_CONSTANT * feed.kelvin() / (high * bed.area);
        double mw = 0, mu = 0;
        double[] closure = new double[bed.compounds];
        for (int i = 0; i < bed.compounds; i++) {
            mw += feed.shares()[i] * molarMass[i];
            mu += feed.shares()[i] * viscosity[i];
            closure[i] = r.fed()[i] - r.product()[i] - r.tail()[i];
        }
        double rho = high * mw / (GAS_CONSTANT * feed.kelvin()), e = solid.bedVoid, d = solid.pelletDiameter;
        double drop = bed.height * (150 * mu * ((1 - e) * (1 - e)) * u / (e * e * e * (d * d)) + 1.75 * rho * (1 - e) * u * u / (e * e * e * d));
        double archimedes = d * d * d * rho * (solid.pelletDensity - rho) * GRAVITY / (mu * mu);
        double lift = (Math.sqrt(33.7 * 33.7 + .0408 * archimedes) - 33.7) * mu / (rho * d);
        return new SwingReadings(p > 0 ? r.product()[light] / p : Double.NaN, r.fed()[light] > 0 ? r.product()[light] / r.fed()[light] : Double.NaN, p, t, f, closure, u, drop, lift,
                r.perBed() * set.adsorptionSeconds() * GAS_CONSTANT * feed.kelvin() / (high * bed.area * bed.height));
    }
}
