package com.wormzjl.icheme.science.integrity;

import com.wormzjl.icheme.science.math.DeterministicMath;

/**
 * The corrosion rates of a wall, mm/y (batch 2026-11-16-fouling-corrosion, plan section 6.2): game-level fits to API RP
 * 571, API RP 581 Annex B, API RP 939-C (modified McConomy), API RP 932-B, de Waard–Milliams 1975, API Std 530, ISO 9223,
 * API RP 941 and EIGA Doc 13. Carbon steel rates, each a pressure term times a temperature term:
 * <ul>
 * <li><b>M1 sulfidation</b>, from 503 K with sulfur oil or H2S: {@code 1.3 exp(−8698 (1/T − 1/643)) (S_e/0.6)^0.4},
 * {@code S_e = clamp(max(S, 60 p_H2S), 0, 5)}. At 0.6 wt%: 0.08 at 260 °C, 0.18 at 288 °C, 1.3 at 370 °C, 2.4 at 400 °C.</li>
 * <li><b>M2 naphthenic acid</b>, oil with acid number at least 0.5, 493 to 673 K: {@code 0.5 min(A, 6) clamp((T − 493)/130, 0, 1)};
 * acid number 3 at 350 °C: 1.5.</li>
 * <li><b>M3 sour water</b>, wet with H2S below 423 K: {@code min(1.5, 0.3 p_H2S^0.5)}; 1 bar: 0.3.</li>
 * <li><b>M4 wet CO2</b>: {@code min(5, 0.3 · 10^(5.8 − 1710/min(T, 353) + 0.67 log10 p_CO2))}; 1 bar at 60 °C: 1.39.</li>
 * <li><b>M5 ammonium bisulfide</b>, wet with NH3 and H2S: {@code min(5, 2 min(p_NH3, p_H2S)^0.5)}.</li>
 * <li><b>M6 acid condensate</b>, wet with SO2: {@code min(5, (p_SO2/0.001)^0.5)}.</li>
 * <li><b>M7 aerated water</b>, wet with O2: {@code 0.25 min(2, p_O2/0.21) 2^((min(T, 353) − 298)/30)}; air-saturated at
 * 35 °C: 0.32.</li>
 * <li><b>M12 acid chloride</b> (batch 2026-11-16-solute-reaction-system, WP5), wet at {@code pH ≤ 5.5}:
 * {@code min(25, 2.5 · 10^(−0.35 (pH − 2.25))) · 2^((min(T, 366) − 311)/55)}; pH 2.25: 2.5 at 38 °C, 5 at 93 °C. Only where the water holds strong acid after its caustic and base
 * ({@link CorrosionDigest#strongAcid}, batch 2026-12-04-steam-generation, Q7 B): hot neutral water draws none.</li>
 * <li><b>M13 under the salt</b> ({@link #underSalt}): 2.5 on a heat side whose wall holds salt and whose colder end's
 * vapour holds water.</li>
 * <li><b>M14 loaded amine</b> (batch 2026-12-25-amine-absorption, {@code LOSS_CORROSION_SOURCES.md}, law 4): see {@link #loadedAmine}. In a
 * solvent it takes the place of M3 and M4 by the share of the acid its amine holds; M12 reads the pH, which counts the amine.</li>
 * </ul>
 * The material's own laws, no factor: <b>M8 overheating</b> {@code 0.25 · 2^((T − T_limit)/25)} above
 * {@link Metallurgy#limit}; <b>M10 hydrogen attack</b> {@code 0.5 · 2^((T − T_H)/25)} above
 * {@link Metallurgy#hydrogenLimit} (carbon steel at 30 bar: 0.83 at 250 °C, 3.3 at 300 °C; at 100 bar and 250 °C 1.6);
 * <b>M11 oxygen fire</b> {@code 50 p_O2 / p_limit} above {@link Metallurgy#oxygenLimit}. M10 and M11 are cracking and
 * ignition booked as an equivalent wall loss. The inside rate is the largest (the governing mechanism, as API 581 takes
 * it); <b>M9 corrosive air</b> {@code 0.5 min(I, 5)} adds from outside. Every rate is finite, at most {@link #MAX_RATE},
 * and 0 for NaN or negative inputs. Pure; no state.
 */
public final class CorrosionLaw {
    private CorrosionLaw() {}

    /** The largest rate any law gives, mm/y: a 3 mm wall in 540 process seconds at the default 500 h year. Keeps every rate finite. */
    public static final double MAX_RATE = 1e4;
    /** M1: its onset, K; its reference temperature, K, and rate, mm/y, at 0.6 wt%; its activation, K; the sulfur cap, wt%; H2S as sulfur, wt% per bar. */
    static final double SULFIDATION_ONSET = 503, SULFIDATION_REFERENCE = 643, SULFIDATION_RATE = 1.3, SULFIDATION_ACTIVATION = 8698,
            SULFUR_CAP = 5, SULFUR_REFERENCE = .6, H2S_AS_SULFUR = 60;
    /** M1's onset, K: below it hot oil's sulfur does not attack steel (the tutorial card {@code contents} names it, WP9 P6). */
    public static double sulfidationOnset() {
        return SULFIDATION_ONSET;
    }
    /** M2: the acid number onset and cap; the temperature window, K. */
    static final double ACID_ONSET = .5, ACID_CAP = 6, ACID_FROM = 493, ACID_RAMP = 130, ACID_TO = 673;
    /** M3: the top temperature, K. */
    static final double SOUR_WATER_TOP = 423;
    /** M4 and M7: the temperature cap, K. */
    static final double WATER_TEMPERATURE_CAP = 353;
    /** M7: the partial pressure of oxygen in air, bar. */
    static final double AIR_OXYGEN = .21;
    /**
     * M12: the pH from which it acts; the reference pH and rate, mm/y; the decade per pH; the cap before the temperature
     * term, mm/y; the reference and top temperatures and the doubling, K. Anchors: 100 mils a year (2.54 mm/y) at pH 2.25 and
     * 20 at pH 4.25 at 100 °F, recalled from the hydrochloric acid table of API RP 581 Part 2 Annex B (owner, O5).
     */
    static final double CHLORIDE_ONSET_PH = 5.5, CHLORIDE_PH = 2.25, CHLORIDE_RATE = 2.5, CHLORIDE_DECADE = .35, CHLORIDE_CAP = 25,
            CHLORIDE_REFERENCE = 311, CHLORIDE_TOP = 366, CHLORIDE_DOUBLING = 55;
    /** M13: the carbon steel rate under the salt, mm/y (the plan's recalled order; no temperature or amount term). */
    public static final double UNDER_SALT_RATE = 2.5;
    /**
     * M14: monoethanolamine's rate, mm/y, at 30 wt%, a carbon dioxide loading of 0.4 and 60 °C, its strength's exponent, its
     * activation, K; methyldiethanolamine's one rate and the loading up to which it grows (the lowest measured); the rate under
     * a sulfide film and the loading up to which that grows; the hydrogen sulfide per carbon dioxide from which the film
     * holds, coming on from half of it; the loading past its limit over which the film goes; the salts' terms, per wt%, and the
     * wt% a film bears; the rate of stainless steel and nickel alloy.
     */
    static final double AMINE_RATE = .225, AMINE_STRENGTH = 30, AMINE_EXPONENT = 2.33, AMINE_LOADING = .4, AMINE_REFERENCE = 333.15, AMINE_ACTIVATION = 3190,
            TERTIARY_RATE = .14, TERTIARY_LOADING = .05, FILM_RATE = .04, FILM_LOADING = .01, FILM_SHARE = .05, FILM_LOSS = .05,
            SALT_TERM = .95, FILM_SALT_TERM = 1.4, FILM_SALT_ONSET = 1.4, ALLOY_AMINE_RATE = .005;
    /** M9: the corrosive index from which the outside corrodes, and its cap. */
    public static final double AIR_ONSET = .01, AIR_CAP = 5;

    /** A wall's inside rate: the governing mechanism (null when nothing acts) and its rate, mm/y. */
    public record Inside(Mechanism mechanism, double rate) {
        public static final Inside NONE = new Inside(null, 0);
    }

    /**
     * The carbon steel rate of {@code mechanism} M1 to M7, M12 or M14 on {@code d}, mm/y; 0 for any other mechanism. In an amine
     * solvent M3 and M4, a gas's own, act by the share of the acid its amine does not hold
     * ({@link CorrosionDigest.Solvent#unheld}) and M14 by the rest; a water without amine has its own whole. M12 needs no share: the
     * water's pH and what its bases leave of the acid already count the amine.
     */
    public static double rate(Mechanism mechanism, CorrosionDigest d) {
        double t = d.temperature();
        if (!(t > 0) || !Double.isFinite(t)) return 0;
        double r = switch (mechanism) {
            case SULFIDATION -> {
                double s = Math.max(d.oil() ? positive(d.sulfur()) : 0, H2S_AS_SULFUR * positive(d.h2s()));
                if (!(t >= SULFIDATION_ONSET) || !(s > 0)) yield 0;
                s = Math.min(s, SULFUR_CAP);
                yield SULFIDATION_RATE * DeterministicMath.exp(-SULFIDATION_ACTIVATION * (1 / t - 1 / SULFIDATION_REFERENCE))
                        * DeterministicMath.pow(s / SULFUR_REFERENCE, .4);
            }
            case NAPHTHENIC_ACID -> {
                double a = positive(d.acid());
                if (!d.oil() || !(a >= ACID_ONSET) || t < ACID_FROM || t > ACID_TO) yield 0;
                yield .5 * Math.min(a, ACID_CAP) * Math.min(1, (t - ACID_FROM) / ACID_RAMP);
            }
            case SOUR_WATER -> {
                double p = positive(d.h2s());
                if (!d.wet() || !(p > 0) || !(t < SOUR_WATER_TOP)) yield 0;
                yield water(d, Math.min(1.5, .3 * Math.sqrt(p)));
            }
            case WET_CO2 -> {
                double p = positive(d.co2());
                if (!d.wet() || !(p > 0)) yield 0;
                double exponent = 5.8 - 1710 / Math.min(t, WATER_TEMPERATURE_CAP) + .67 * DeterministicMath.log10(Math.min(p, MAX_RATE));
                yield water(d, Math.min(5, .3 * DeterministicMath.pow(10, exponent)));
            }
            case AMMONIUM_BISULFIDE -> {
                double p = Math.min(positive(d.nh3()), positive(d.h2s()));
                if (!d.wet() || !(p > 0)) yield 0;
                yield Math.min(5, 2 * Math.sqrt(p));
            }
            case ACID_CONDENSATE -> {
                double p = positive(d.so2());
                if (!d.wet() || !(p > 0)) yield 0;
                yield Math.min(5, Math.sqrt(p / .001));
            }
            case AERATED_WATER -> {
                double p = positive(d.o2());
                if (!d.wet() || !(p > 0)) yield 0;
                yield .25 * Math.min(2, p / AIR_OXYGEN) * DeterministicMath.pow(2, (Math.min(t, WATER_TEMPERATURE_CAP) - 298) / 30);
            }
            case ACID_CHLORIDE -> {
                double ph = d.ph();
                if (!d.wet() || !d.strongAcid() || !(ph <= CHLORIDE_ONSET_PH)) yield 0;
                double r0 = Math.min(CHLORIDE_CAP, CHLORIDE_RATE * DeterministicMath.pow(10, -CHLORIDE_DECADE * (ph - CHLORIDE_PH)));
                yield r0 * DeterministicMath.pow(2, (Math.min(t, CHLORIDE_TOP) - CHLORIDE_REFERENCE) / CHLORIDE_DOUBLING);
            }
            case LOADED_AMINE -> loadedAmine(d, Double.POSITIVE_INFINITY);
            default -> 0;
        };
        return bounded(r);
    }

    /** {@code rate} of a gas's own mechanism by the share of the acid no amine holds. */
    private static double water(CorrosionDigest d, double rate) {
        return d.solvent() == null ? rate : rate * d.solvent().unheld();
    }

    /** M14 on {@code d}, at most {@code cap} mm/y of its own, by the share of the acid the amine holds. */
    private static double loadedAmine(CorrosionDigest d, double cap) {
        var s = d.solvent();
        return d.wet() && s != null ? (1 - s.unheld()) * Math.min(cap, loadedAmine(s, d.temperature())) : 0;
    }

    /**
     * M14 on carbon steel, mm/y: an amine alone does not attack steel, the acid gas it holds does.
     * <ul>
     * <li>Carbon dioxide, a primary amine (monoethanolamine): {@code 0.225 (w/30)^2.33 (a/0.4) exp(-3190 (1/T - 1/333.15))}, {@code w} the strength,
     * wt%, {@code a} the loading; a tertiary one (methyldiethanolamine) 0.14 at any strength and temperature, less below a loading of 0.05;
     * one between them, and a mixture, the first to the power {@link CorrosionDigest.Solvent#primary} times the second to the rest. Times {@code 1 + 0.95 S}, {@code S} the salts' wt%.</li>
     * <li>Hydrogen sulfide of a twentieth of the carbon dioxide or more: a sulfide film holds the rate at 0.04 up to the loading
     * limit ({@link CorrosionDigest.Solvent#limit}), times {@code 1 + 1.4 (S - 1.4)} above 1.4 wt% of salts. Past the limit the
     * film goes, over 0.05 of loading, and the rate is the carbon dioxide's at the whole loading.</li>
     * <li>From a fortieth of the carbon dioxide to a twentieth the two rates are blended in line.</li>
     * </ul>
     */
    static double loadedAmine(CorrosionDigest.Solvent s, double kelvin) {
        double carbon = positive(s.carbon()), sulfur = positive(s.sulfur()), salts = positive(s.salts());
        double least = .5 * FILM_SHARE * carbon, sulfide = sulfur > least ? least > 0 ? Math.min(1, (sulfur - least) / least) : 1 : 0;
        double free = sulfide < 1 ? bare(s, carbon, kelvin) * (1 + SALT_TERM * salts) : 0;
        if (!(sulfide > 0)) return free;
        double loading = carbon + sulfur, limit = s.limit();
        double film = FILM_RATE * Math.min(1, loading / FILM_LOADING) * (1 + FILM_SALT_TERM * Math.max(0, salts - FILM_SALT_ONSET));
        double gone = Math.min(1, Math.max(0, loading - limit) / FILM_LOSS);
        double under = gone > 0 ? film + gone * (Math.max(film, bare(s, loading, kelvin) * (1 + SALT_TERM * salts)) - film) : film;
        return sulfide < 1 ? free + sulfide * (under - free) : under;
    }

    /** M14 without a film at {@code loading} mol of gas per mol of amine, before the salts. */
    private static double bare(CorrosionDigest.Solvent s, double loading, double kelvin) {
        double primary = AMINE_RATE * DeterministicMath.pow(positive(s.strength()) / AMINE_STRENGTH, AMINE_EXPONENT) * loading / AMINE_LOADING
                * DeterministicMath.exp(-AMINE_ACTIVATION * (1 / kelvin - 1 / AMINE_REFERENCE));
        double tertiary = TERTIARY_RATE * Math.min(1, loading / TERTIARY_LOADING);
        return s.primary() >= 1 ? primary : s.primary() <= 0 ? tertiary : DeterministicMath.pow(primary, s.primary()) * DeterministicMath.pow(tertiary, 1 - s.primary());
    }

    /** M14 on {@code material}: the carbon steel rate on carbon and chrome steel, at most 0.005 on stainless steel and nickel alloy. */
    private static double loadedAmine(Metallurgy material, CorrosionDigest d) {
        if (!(d.temperature() > 0) || !Double.isFinite(d.temperature())) return 0;
        return bounded(loadedAmine(d, material == Metallurgy.STAINLESS_STEEL || material == Metallurgy.NICKEL_ALLOY ? ALLOY_AMINE_RATE : Double.POSITIVE_INFINITY));
    }

    /** M8 on {@code material} at {@code temperature}, K: {@code 0.25 · 2^((T − T_limit)/25)} above its limit. */
    public static double overheating(Metallurgy material, double temperature) {
        double over = temperature - material.limit();
        return over > 0 ? doubling(.25, over) : 0;
    }

    /** M10 on {@code material}: {@code 0.5 · 2^((T − T_H)/25)} above its hydrogen limit at {@code h2Bar}. */
    public static double hydrogenAttack(Metallurgy material, double temperature, double h2Bar) {
        double over = temperature - material.hydrogenLimit(h2Bar);
        return over > 0 ? doubling(.5, over) : 0;
    }

    /** M11 on {@code material}: {@code 50 p_O2 / p_limit} above its oxygen limit at {@code temperature}. */
    public static double oxygenFire(Metallurgy material, double temperature, double o2Bar) {
        double limit = material.oxygenLimit(temperature);
        return o2Bar > limit ? bounded(50 * o2Bar / limit) : 0;
    }

    /**
     * The inside rate of a {@code material} wall on {@code d}: the largest of M1 to M7 times the material's factor
     * (sulfidation's at the hydrogen flag {@code p_H2} ≥ 7 bar), M8, M10 and M11. Ties go to the earlier mechanism.
     */
    public static Inside inside(Metallurgy material, CorrosionDigest d) {
        return inside(material, d, d);
    }

    /**
     * The inside rate of a heat side's {@code material} wall with two ends (batch 2026-11-16-solute-reaction-system, WP5):
     * each wet mechanism ({@link Mechanism#wet}) on {@code cold}, its colder end, where water condenses and the acid
     * attacks; every other one (the dry mechanisms, M8, M10, M11) on {@code hot}, its hotter end, with the hydrogen flag from
     * {@code hot}. The largest governs; ties go to the earlier mechanism. In an amine solvent too weak for its acid the
     * amine's rate and the largest of the water's own act together, on the two shares of the acid. {@code inside(material, d, d)} is
     * {@link #inside(Metallurgy, CorrosionDigest)}.
     */
    public static Inside inside(Metallurgy material, CorrosionDigest hot, CorrosionDigest cold) {
        double t = hot.temperature();
        boolean hotValid = t > 0 && Double.isFinite(t), coldValid = cold.temperature() > 0 && Double.isFinite(cold.temperature());
        if (!hotValid && !coldValid) return Inside.NONE;
        boolean hydrogen = hot.h2() >= Metallurgy.HYDROGEN_ONSET_BAR;
        Mechanism governing = null;
        double best = 0, amine = 0, water = 0;
        Mechanism own = null;
        for (var m : Mechanism.values()) {
            double r = switch (m) {
                case OVERHEATING -> hotValid ? overheating(material, t) : 0;
                case HYDROGEN_ATTACK -> hotValid ? hydrogenAttack(material, t, hot.h2()) : 0;
                case OXYGEN_FIRE -> hotValid ? oxygenFire(material, t, hot.o2()) : 0;
                case CORROSIVE_AIR, EROSION, SALT_DEPOSIT -> 0;
                // A liquid at both ends, faster where hotter: the end it attacks more.
                case LOADED_AMINE -> Math.max(loadedAmine(material, hot), loadedAmine(material, cold));
                default -> rate(m, m.wet() ? cold : hot) * material.factor(m, hydrogen);
            };
            if (r > best) {
                best = r;
                governing = m;
            }
            if (m == Mechanism.LOADED_AMINE) amine = r;
            else if (r > water && (m == Mechanism.SOUR_WATER || m == Mechanism.WET_CO2 || m == Mechanism.ACID_CHLORIDE)) {
                water = r;
                own = m;
            }
        }
        if (amine > 0 && water > 0 && amine + water > best) {
            best = Math.min(MAX_RATE, amine + water);
            governing = amine > water ? Mechanism.LOADED_AMINE : own;
        }
        return governing == null ? Inside.NONE : new Inside(governing, best);
    }

    /**
     * M13 (WP5): a {@code material} heat side's rate under the salt its wall holds, {@code saltLoad} kg/m², with
     * {@code cold} its colder end's digest: {@link #UNDER_SALT_RATE} times the material's factor where the load is above 0 and
     * the colder end's vapour holds water ({@link CorrosionDigest#steam}); else 0.
     */
    public static double underSalt(Metallurgy material, CorrosionDigest cold, double saltLoad) {
        if (!(saltLoad > 0) || !cold.steam()) return 0;
        return UNDER_SALT_RATE * material.factor(Mechanism.SALT_DEPOSIT, false);
    }

    /** M9: a {@code material} wall's outside rate in a cube of corrosive index {@code index}: {@code 0.5 min(I, 5)} times its factor from 0.01. */
    public static double outside(Metallurgy material, double index) {
        if (!(index >= AIR_ONSET)) return 0;
        return .5 * Math.min(index, AIR_CAP) * material.factor(Mechanism.CORROSIVE_AIR, false);
    }

    private static double doubling(double base, double over) {
        // 2^((T - limit)/25) is above the cap from about 400 K over the limit: cap the exponent, not the result.
        return bounded(base * DeterministicMath.pow(2, Math.min(over / 25, 20)));
    }

    private static double positive(double x) {
        return x > 0 ? x : 0;
    }

    private static double bounded(double r) {
        return r > 0 ? Math.min(r, MAX_RATE) : 0;
    }
}
