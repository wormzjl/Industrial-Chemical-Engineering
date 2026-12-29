package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.column.v3.V3ColumnDutyLedger;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnResult;
import com.wormzjl.icheme.science.column.v3.V3SideDrawSpec;
import com.wormzjl.icheme.science.equipment.HeatSides;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * A running column's split table (batch 2026-10-28-column-operation, plan section 5): from the last accepted V3 solve,
 * for each product the share of each component taken that leaves in it (its recovery), the product's temperature and
 * pressure; the duties per mole of feed taken; and the reference state the table was solved at. State, not a fact: the
 * engine rebuilds it by a solve.
 *
 * <p>Recoveries are on the fluid network's axis (the package's components, water last) and every component's row sums to
 * one exactly, so a cycle conserves each component by construction, whatever the feed. A component the solve had no feed
 * of takes the row of the solved component nearest in normal boiling point (plan section 11), except water, which with
 * no solved water condenses with the distillate (a dry column has no free-water outlet of its own).
 *
 * @param axis              the network's component ids, water last
 * @param products          one per product port with a stream in the solve
 * @param reboilerPerFeed   J per mole of feed taken (the reboiler duty over the solved feed rate)
 * @param pumparoundPerFeed J per mole of feed taken, per pumparound, negative for a cooler
 * @param condenserPerFeed  J per mole of feed taken, the solved condenser duty (column sign: negative, removed)
 * @param reference         the intensive state the table was solved at
 * @param held              components the solve had a feed of; the others borrowed a row
 * @param condenserWaterPerFeed J per mole of feed taken, the share of the condenser duty its cooling water takes (column sign;
 *                          batch 2026-11-02-process-simulator, {@code COOLER_MODEL_PLAN.md} section 6): the whole duty for a
 *                          water-cooled condenser, none for an air cooler, the trim's for an air-then-water condenser
 * @param waterBelow        K: an outlet's booking difference goes to the condenser's cooling water where the port offered its product
 *                          below this temperature, to the air otherwise ({@code COOLER_MODEL_PLAN.md} section 6, the owner's "divide
 *                          by temperature"): {@link #WATER_ALWAYS} for a water-cooled condenser, {@link #WATER_NEVER} for an air cooler,
 *                          the split for an air-then-water condenser
 * @param airArea           m² of an air condenser's bare tube per mol/s of feed that cools the overhead from the top tray to the air's
 *                          outlet (the receiver, or an air-then-water condenser's split) against 25 °C air, with the fans at each
 *                          {@link #FAN_STEPS}th of full speed from natural draught (0) to full (1): the law of the world's air
 *                          coolers ({@code HeatSides.airFilms}; U2, {@code COOLER_MODEL_PLAN.md} section 8). Empty where the
 *                          condenser has no air; {@link Double#MAX_VALUE} where the air cannot reach that outlet
 * @param flood             the solve's tray hydraulics reduced to the cycle's arithmetic (batch 2026-11-10-column-failure-modes, W3):
 *                          {@link Flood#NONE} where the solve had none (a prescribed drop)
 * @param pumparoundDraw    K, each pumparound's draw tray as solved (W4: its cooler's utility leaves at least the approach below
 *                          it); empty where the table has none known (a table built without the inspection)
 * @param sump              the sump's volume and the bottoms' molar volume (WP7d), {@link Sump#NONE} where the table has no
 *                          bottoms or was built without a diameter
 * @param solvent           a column whose trays hold water: what its solve says of the bound gas, the condenser and the sump; null for every
 *                          other column, whose table is as it was
 * @param untreated         an absorber before its first solve: its gas and its solvent pass each other ({@link #untreated(List, Reference, double, double)})
 */
public record SplitTable(List<String> axis, List<Product> products, double reboilerPerFeed, double[] pumparoundPerFeed, double condenserPerFeed,
                         Reference reference, boolean[] held, double condenserWaterPerFeed, double waterBelow, double[] airArea, Flood flood,
                         double[] pumparoundDraw, Sump sump, @org.jetbrains.annotations.Nullable Solvent solvent, boolean untreated) {
    /** The fan speeds {@link #airArea} is given at: natural draught, then each eighth of full speed. */
    public static final int FAN_STEPS = 8;
    /** The water's id on the network axis. */
    public static final String WATER = "Water";
    /** {@link #waterBelow} of a water-cooled condenser, whose water takes every difference, and of an air cooler, whose water takes none. */
    public static final double WATER_ALWAYS = Double.MAX_VALUE, WATER_NEVER = 0;

    /** A product: its port, its index among draws (0 for the others), its recovery row, temperature (K) and pressure (Pa). */
    public record Product(Port port, int index, double[] recovery, double temperature, double pressure) {
        public Product {
            Objects.requireNonNull(port, "port");
            recovery = recovery.clone();
            if (!(temperature > 0) || !(pressure > 0)) throw new IllegalArgumentException("A product has a temperature and a pressure");
        }

        @Override
        public double[] recovery() {
            return recovery.clone();
        }

        double share(int component) {
            return recovery[component];
        }
    }

    /**
     * The intensive state of the solve: the feed's mole fractions on the axis, its specific enthalpy (J/mol, network basis)
     * and its slope (J/mol K) for the enthalpy band, the steam taken per mole of feed per steam inlet, the throughput
     * relative to the design rate, the setpoints it solved, and the feed's and each steam's temperature there (K, NaN
     * unknown; the Operation tab's, C7), and each pumparound's duty per mole of feed in the state (J, column sign; batch
     * 2026-11-17-column-cold-feed, L4): a table's the duty it was solved at, which follows its cooler and need not be the
     * set point; a refused state's the duty its cycle booked. Empty where none is known (no pumparound band). {@code solvent}: what
     * an absorber's other inlet brought, its feed the gas; null for every other column.
     */
    public record Reference(double[] feedFractions, double feedEnthalpy, double enthalpySlope, double[] steamRatios, double alpha, Setpoints setpoints,
                            double feedTemperature, double[] steamTemperatures, double[] pumparounds, @org.jetbrains.annotations.Nullable Entering solvent) {
        /**
         * An absorber's solvent as it entered: its moles per mole of gas, its mole fractions on the axis, its specific enthalpy (J/mol,
         * network basis) with its slope (J/mol K), its temperature (K, NaN unknown), what the trays read of it, null for
         * an oil, and the most acid gas per amine it takes from that gas ({@link #CONTACT_MARGIN} short of {@link WaterTrays#limit} in the sump),
         * at least what it left with; 0 where none is known.
         */
        public record Entering(double ratio, double[] fractions, double enthalpy, double slope, double temperature, @org.jetbrains.annotations.Nullable WaterTrays trays, double limit) {
            /** A solvent whose limit is not known. */
            public Entering(double ratio, double[] fractions, double enthalpy, double slope, double temperature, @org.jetbrains.annotations.Nullable WaterTrays trays) {
                this(ratio, fractions, enthalpy, slope, temperature, trays, 0);
            }

            public Entering {
                fractions = fractions.clone();
                if (!(ratio >= 0) || !Double.isFinite(ratio) || !Double.isFinite(enthalpy) || !Double.isFinite(slope) || !(limit >= 0) || !Double.isFinite(limit)) throw new IllegalArgumentException("Invalid solvent reference");
            }

            @Override
            public double[] fractions() {
                return fractions.clone();
            }

            /** The solvent's temperature at specific enthalpy {@code h}, J/mol, as {@link Reference#feedTemperature} reads the feed's. */
            public double temperature(double h) {
                return slope > 0 && Double.isFinite(h) ? temperature + (h - enthalpy) / slope : temperature;
            }
        }

        /** The state of a column with one feed. */
        public Reference(double[] feedFractions, double feedEnthalpy, double enthalpySlope, double[] steamRatios, double alpha, Setpoints setpoints,
                         double feedTemperature, double[] steamTemperatures, double[] pumparounds) {
            this(feedFractions, feedEnthalpy, enthalpySlope, steamRatios, alpha, setpoints, feedTemperature, steamTemperatures, pumparounds, null);
        }

        /** This state with {@code value} as an absorber's solvent. */
        public Reference withSolvent(Entering value) {
            return new Reference(feedFractions, feedEnthalpy, enthalpySlope, steamRatios, alpha, setpoints, feedTemperature, steamTemperatures, pumparounds, value);
        }

        public Reference {
            feedFractions = feedFractions.clone();
            steamRatios = steamRatios.clone();
            steamTemperatures = steamTemperatures.clone();
            pumparounds = pumparounds.clone();
            Objects.requireNonNull(setpoints, "setpoints");
            if (steamTemperatures.length != steamRatios.length) throw new IllegalArgumentException("One temperature per steam inlet");
            for (double q : pumparounds) if (!Double.isFinite(q)) throw new IllegalArgumentException("Invalid pumparound duty " + q);
        }

        /** A state solved at its set points' pumparound duties, as every solve was before L4. */
        public Reference(double[] feedFractions, double feedEnthalpy, double enthalpySlope, double[] steamRatios, double alpha, Setpoints setpoints,
                         double feedTemperature, double[] steamTemperatures) {
            this(feedFractions, feedEnthalpy, enthalpySlope, steamRatios, alpha, setpoints, feedTemperature, steamTemperatures, setpoints.pumparoundsPerFeed());
        }

        @Override
        public double[] pumparounds() {
            return pumparounds.clone();
        }

        @Override
        public double[] feedFractions() {
            return feedFractions.clone();
        }

        @Override
        public double[] steamRatios() {
            return steamRatios.clone();
        }

        @Override
        public double[] steamTemperatures() {
            return steamTemperatures.clone();
        }

        /** The feed's temperature at specific enthalpy {@code h}, J/mol: the solved one moved along the slope (NaN unknown). */
        public double feedTemperature(double h) {
            return enthalpySlope > 0 && Double.isFinite(h) ? feedTemperature + (h - feedEnthalpy) / enthalpySlope : feedTemperature;
        }
    }

    /**
     * The solve's hydraulics as the cycle reads them (W3.1, W3.3): the worst tray's flood fraction per mol/s of feed at the
     * table's own throughput, that tray and whether its vapour (not its liquid) limits it, and the column's solved total
     * dry drop and liquid head, Pa. Fair's flood fraction is vapour velocity over a capacity that depends only on intensive
     * quantities, so at one table it is proportional to the feed taken; the dry drop goes with the square of the vapour's
     * speed, the liquid head stands as solved.
     *
     * @param perFeed       flood fraction per mol/s of feed, 0 where unknown: no limit
     * @param tray          the worst tray, V3's node (the player reads it as node + 1, as V3's flooding warning does), 0 where unknown
     * @param vapourLimited whether the worst tray's vapour, not its liquid, limits it
     * @param dryPascal     the solved total dry drop over the trays, Pa
     * @param liquidPascal  the solved total liquid head and bubble residual over the trays, Pa
     */
    public record Flood(double perFeed, int tray, boolean vapourLimited, double dryPascal, double liquidPascal) {
        /** A table with no hydraulics. */
        public static final Flood NONE = new Flood(0, 0, true, 0, 0);

        public Flood {
            if (!(perFeed >= 0) || !Double.isFinite(perFeed) || tray < 0 || !(dryPascal >= 0) || !Double.isFinite(dryPascal) || !(liquidPascal >= 0)
                    || !Double.isFinite(liquidPascal)) throw new IllegalArgumentException("Invalid flood record");
        }

        /** Whether the solve gave hydraulics. */
        public boolean known() {
            return perFeed > 0;
        }

        /** The worst tray's flood fraction at {@code feedRate} mol/s of feed (0 where unknown). */
        public double fraction(double feedRate) {
            return perFeed * Math.max(0, feedRate);
        }

        /** The column's pressure drop where the feed taken is {@code ratio} times the table's, Pa (W3.3): the dry part by the square, the liquid head as solved. */
        public double drop(double ratio) {
            double r = Math.max(0, ratio);
            return dryPascal * r * r + (r > 0 ? liquidPascal : 0);
        }
    }

    /**
     * The column's sump as the bottom's reaction site sees it (WP7d, plan 7.2; the owner's "Level and diameter"):
     * {@code volume} the normal level's liquid, m³ ({@code ColumnTrays}' low level plus half its span, times the solve's
     * cross-section), and {@code molarVolume} the bottoms' liquid volume per mole at the bottoms product's temperature and
     * pressure, m³/mol, from the solve's own flash of that product. {@link #NONE}: no site.
     */
    public record Sump(double volume, double molarVolume) {
        public static final Sump NONE = new Sump(0, 0);
        public Sump {
            if (!(volume >= 0) || !Double.isFinite(volume) || !(molarVolume >= 0) || !Double.isFinite(molarVolume)) throw new IllegalArgumentException("Invalid sump " + volume + " m3, " + molarVolume + " m3/mol");
        }
        /** Whether the sump is a site: a volume and a molar volume above 0. */
        public boolean known() { return volume > 0 && molarVolume > 0; }
        /** The residence time of {@code moles} bottoms over {@code seconds}, s; 0 where unknown or no bottoms. */
        public double residence(double moles, double seconds) {
            return known() && moles > 0 && seconds > 0 ? volume / (moles * molarVolume / seconds) : 0;
        }
    }

    /**
     * The table of a column whose trays hold water. The rows are on apparent moles ({@link WaterTrays#apparent}): {@link #split} takes the bound
     * compounds apart, splits, and binds in each product the shares of its gases the network's law gave at its solved state. The shares are
     * fixed until the next solve, so a split stays in proportion to the feed. Ions have no moles: the caller takes them out of a product
     * by {@code ionised}, which the split counts as their gas.
     *
     * @param trays     what the splits read of this table's axis
     * @param bound     per product and bond ({@link WaterTrays#bonds}), the share of the product's gas in it
     * @param ionised   per product and ion ({@link WaterTrays#ions}), the share of the product's gas that is an ion there
     * @param arriving  per ion, J/mol: its molecule's enthalpy dissolved in the solved feed, at which an ion that arrives becomes its gas
     * @param leaving   per product and ion, the same in the product, at which what is an ion there leaves the fluid
     * @param strong    the feed's strong ions, which the solve read
     * @param oil       kg of liquid hydrocarbon the feed, or an absorber's two streams, brought per kg of its water and amine, which went round the trays to the bottoms
     * @param idle      whether the condenser condenses nothing: its duty is 0 and the bottoms close the balance
     * @param boiling   J per mole of feed taken, network basis: the solved feed's enthalpy and the heat that brings it to its boiling
     *                  point in the sump, the column's own ({@link SolventFeed#boiling}); the most a reboiler gives a water it
     *                  cannot boil. NaN unknown
     * @param unboiled  a column whose sump's heat does not boil its water: no tray splits anything, all of the feed is the bottoms'
     * @param foaming   what foamed the liquid the solve read (package F1b), null where its trays were not rated
     */
    public record Solvent(WaterTrays trays, double[][] bound, double[][] ionised, double[] arriving, double[][] leaving, V3Chemistry strong, double oil, boolean idle, double boiling, boolean unboiled,
                          @org.jetbrains.annotations.Nullable SolventFoaming foaming) {
        public Solvent {
            Objects.requireNonNull(trays, "trays");
            Objects.requireNonNull(strong, "strong");
            int bonds = trays.bonds().size(), ions = trays.ions().length;
            if (bound.length != ionised.length || bound.length != leaving.length || arriving.length != ions) throw new IllegalArgumentException("Shares per product");
            bound = copy(bound, bonds, true);
            ionised = copy(ionised, ions, true);
            leaving = copy(leaving, ions, false);
            arriving = copy(new double[][] {arriving}, ions, false)[0];
            if (!(oil >= 0) || !Double.isFinite(oil) || Double.isInfinite(boiling)) throw new IllegalArgumentException("Invalid solvent record");
        }

        private static double[][] copy(double[][] rows, int size, boolean share) {
            double[][] out = new double[rows.length][];
            for (int k = 0; k < rows.length; k++) {
                out[k] = rows[k].clone();
                if (out[k].length != size) throw new IllegalArgumentException("Shares of what the trays' list holds");
                for (double v : out[k]) if (share ? !(v >= 0 && v <= 1) : !Double.isFinite(v)) throw new IllegalArgumentException(share ? "A share is 0 to 1" : "Invalid dissolved enthalpy");
            }
            return out;
        }

        /** The ionised share of the gas at {@code i} of the axis in product {@code product}; 0 of one that does not ionise, as for the two below. */
        public double ionised(int product, int i) {
            int k = trays.ion(i);
            return k < 0 ? 0 : ionised[product][k];
        }

        public double arriving(int i) {
            int k = trays.ion(i);
            return k < 0 ? 0 : arriving[k];
        }

        public double leaving(int product, int i) {
            int k = trays.ion(i);
            return k < 0 ? 0 : leaving[product][k];
        }

        /**
         * Mol of each compound of the list that is an ion in product {@code product} of {@code moles}, as the network carries them: its share of all of that
         * gas, bound too, and never more than what is free.
         */
        public double[] ions(int product, double[] moles) {
            double[] out = new double[moles.length], whole = trays.apparent(moles);
            int[] at = trays.ions();
            for (int k = 0; k < at.length; k++) out[at[k]] = Math.min(moles[at[k]], ionised[product][k] * whole[at[k]]);
            return out;
        }

        /** This record with what foamed its liquid. */
        Solvent withFoaming(@org.jetbrains.annotations.Nullable SolventFoaming value) {
            return new Solvent(trays, bound, ionised, arriving, leaving, strong, oil, idle, boiling, unboiled, value);
        }

        Solvent withIdle(boolean value) {
            return new Solvent(trays, bound, ionised, arriving, leaving, strong, oil, value, boiling, unboiled, foaming);
        }
    }

    /** Whether the condenser of the solved column condenses nothing and takes no duty: the column has no reflux and no distillate, and its heat closes at the bottoms. */
    public boolean idle() {
        return solvent != null ? solvent.idle() : !absorber() && condenserPerFeed == 0 && product(Port.DISTILLATE, 0) < 0;
    }

    /** Whether this is an absorber's: it splits a gas and a solvent together ({@link #meet}), per mole of the gas. */
    public boolean absorber() {
        return reference.solvent != null;
    }

    /** The share of the solved ratio of solvent to gas a cycle may stand off it before part of a stream finds no partner (Q7). */
    public static final double CONTACT_MARGIN = .05;

    /**
     * An absorber's gas and solvent on this table: {@code phi} the share of the gas that meets solvent, {@code psi} the share of the
     * solvent that meets gas, {@code treated} what the trays give to the top of those two shares, and {@code top} and {@code bottom}
     * what leaves, mol: the shares that met nobody join them as they came. Every mole taken is in one of the two.
     */
    public record Meeting(double phi, double psi, double[] treated, double[] top, double[] bottom) {
    }

    /**
     * {@code gas} and {@code solvent}, mol on the axis, over the trays. Mass passes between them only where both are there: short of
     * solvent, part of the gas finds none; short of gas, the solvent runs down as it came. Both shares are continuous in the ratio.
     * A compound the solve did not hold stays in the stream that brought it.
     *
     * <p>An oil's gas finds no solvent from {@link #CONTACT_MARGIN} short of the solved ratio. An amine takes all the acid gas it meets up to
     * its limit ({@link Reference.Entering#limit}), so there gas goes by only past what the solvent there is can hold.</p>
     */
    public Meeting meet(double[] gas, double[] solvent) {
        double g = Arrays.stream(gas).sum(), s = Arrays.stream(solvent).sum(), solved = reference.solvent == null ? 0 : reference.solvent.ratio;
        double phi = 0, psi = 0;
        if (!untreated && g > 0 && s > 0 && solved > 0) {
            double x = s / g / solved;
            psi = Math.min(1, 1 / ((1 - CONTACT_MARGIN) * x));
            phi = reference.solvent.limit > 0 ? contact(gas, solvent, psi) : Math.min(1, x / (1 - CONTACT_MARGIN));
        }
        double[] pooled = new double[gas.length];
        for (int i = 0; i < pooled.length; i++) if (held[i]) pooled[i] = phi * gas[i] + psi * solvent[i];
        double[][] split = split(pooled);
        double[] treated = split[product(Port.OFF_GAS, 0)], top = treated.clone(), bottom = split[product(Port.BOTTOMS, 0)];
        for (int i = 0; i < pooled.length; i++) {
            top[i] += held[i] ? gas[i] - phi * gas[i] : gas[i];
            bottom[i] += held[i] ? solvent[i] - psi * solvent[i] : solvent[i];
            if (!held[i]) treated[i] = phi * gas[i];
        }
        return new Meeting(phi, psi, treated, top, bottom);
    }

    /** What the share {@code psi} of {@code solvent} holds with what it {@code caught} of the gas, mol, bound compounds taken apart: what a gas can strip of it. */
    public double[] pool(double[] caught, double[] solvent, double psi) {
        double[] out = caught.clone();
        for (int i = 0; i < out.length; i++) out[i] += psi * solvent[i];
        return binds(psi) ? reference.solvent.trays.apparent(out) : out;
    }

    private boolean binds(double psi) {
        return psi > 0 && !untreated && reference.solvent != null && reference.solvent.trays != null && this.solvent != null && !this.solvent.unboiled;
    }

    /**
     * What leaves at the bottom, mol, of {@code caught} from the gas and of {@code solvent} whose share {@code psi} met it, less what of their {@link #pool} {@code stays} on the
     * trays: those bound as this table's bottoms are, the rest as it came.
     */
    public double[] rich(double[] caught, double[] solvent, double psi, double[] stays) {
        double[] out = pool(caught, solvent, psi);
        for (int i = 0; i < out.length; i++) out[i] = Math.max(0, out[i] - stays[i]);
        if (binds(psi)) reference.solvent.trays.bind(out, this.solvent.bound[product(Port.BOTTOMS, 0)]);
        for (int i = 0; i < out.length; i++) out[i] += (1 - psi) * solvent[i];
        return out;
    }

    /** The share of {@code gas} the share {@code psi} of an amine {@code solvent} can take the acid gas of. */
    private double contact(double[] gas, double[] solvent, double psi) {
        double all = rich(gas, solvent, 1, psi), none = rich(gas, solvent, 0, psi), most = reference.solvent.limit * (1 + LIMIT_ROUNDING) * psi * reference.solvent.trays.amines(solvent);
        return all <= most || !(all > none) ? 1 : Math.max(0, (most - none) / (all - none));
    }

    /** The acid gas that leaves at the bottom of the shares {@code phi} and {@code psi}, mol. */
    private double rich(double[] gas, double[] solvent, double phi, double psi) {
        double[] pooled = new double[gas.length];
        for (int i = 0; i < pooled.length; i++) if (held[i]) pooled[i] = phi * gas[i] + psi * solvent[i];
        return reference.solvent.trays.acidGas(split(pooled)[product(Port.BOTTOMS, 0)]);
    }

    /** What a table solved at its own limit may stand over it by rounding. */
    private static final double LIMIT_ROUNDING = 1e-9;

    /** The table of a column with one feed. */
    public SplitTable(List<String> axis, List<Product> products, double reboilerPerFeed, double[] pumparoundPerFeed, double condenserPerFeed,
                      Reference reference, boolean[] held, double condenserWaterPerFeed, double waterBelow, double[] airArea, Flood flood,
                      double[] pumparoundDraw, Sump sump, @org.jetbrains.annotations.Nullable Solvent solvent) {
        this(axis, products, reboilerPerFeed, pumparoundPerFeed, condenserPerFeed, reference, held, condenserWaterPerFeed, waterBelow, airArea, flood, pumparoundDraw, sump, solvent, false);
    }

    /**
     * The table an absorber stands on before its first solve: the gas leaves at the top at {@code pressure} Pa and the solvent at the
     * bottom at {@code bottoms} Pa, each as it came.
     */
    public static SplitTable untreated(List<String> axis, Reference reference, double pressure, double bottoms) {
        double[] all = new double[axis.size()];
        Arrays.fill(all, 1);
        boolean[] held = new boolean[axis.size()];
        for (int i = 0; i < held.length; i++) held[i] = reference.feedFractions[i] > 0 || reference.solvent != null && reference.solvent.fractions[i] > 0;
        return new SplitTable(axis, List.of(new Product(Port.OFF_GAS, 0, new double[axis.size()], reference.feedTemperature, pressure),
                new Product(Port.BOTTOMS, 0, all, reference.solvent == null ? reference.feedTemperature : reference.solvent.temperature, bottoms)),
                0, new double[0], 0, reference, held, 0, WATER_ALWAYS, new double[0], Flood.NONE, new double[0], Sump.NONE, null, true);
    }

    /** The number a player reads for tray node {@code node}: the condenser is tray 1, and an absorber counts from its top tray ({@code V3ColumnInput.trayNumber}). */
    public int trayNumber(int node) {
        return absorber() ? Math.max(1, node) : node + 1;
    }

    /** This absorber's table with the compound at {@code i}, which its solve left out, leaving at the top by the share {@code up} its gas brought. */
    SplitTable bypassed(int i, double up) {
        boolean[] known = held.clone();
        known[i] = true;
        var own = new ArrayList<Product>();
        for (var p : products) {
            double[] row = p.recovery();
            row[i] = p.port() == Port.OFF_GAS ? up : 1 - up;
            own.add(new Product(p.port(), p.index(), row, p.temperature(), p.pressure()));
        }
        return new SplitTable(axis, own, reboilerPerFeed, pumparoundPerFeed, condenserPerFeed, reference, known, condenserWaterPerFeed, waterBelow, airArea, flood, pumparoundDraw, sump, solvent, untreated);
    }

    /** Whether no solve stands behind this table: an absorber's streams pass each other, or a solvent goes round trays its reboiler does not boil. */
    public boolean unsolved() {
        return unboiled() || untreated;
    }

    /** This table as an absorber's that nothing was solved for yet, or not. */
    public SplitTable withUntreated(boolean value) {
        return new SplitTable(axis, products, reboilerPerFeed, pumparoundPerFeed, condenserPerFeed, reference, held, condenserWaterPerFeed, waterBelow, airArea, flood, pumparoundDraw, sump, solvent, value);
    }

    /** The table of a column whose trays hold oil. */
    public SplitTable(List<String> axis, List<Product> products, double reboilerPerFeed, double[] pumparoundPerFeed, double condenserPerFeed,
                      Reference reference, boolean[] held, double condenserWaterPerFeed, double waterBelow, double[] airArea, Flood flood,
                      double[] pumparoundDraw, Sump sump) {
        this(axis, products, reboilerPerFeed, pumparoundPerFeed, condenserPerFeed, reference, held, condenserWaterPerFeed, waterBelow, airArea, flood, pumparoundDraw, sump, null);
    }

    /**
     * The table of a column whose sump does not boil its water and that has no solved one: every compound to the bottoms at
     * {@code temperature} K and {@code pressure} Pa, and an outlet at {@code top} Pa for the gas that a passing cycle finds in the feed ({@link ColumnCycle.Stage}), the reboiler's heat in it, no condenser duty. {@code arriving}, J/mol per ion, is what its ions are worth as gases.
     */
    static SplitTable unboiled(List<String> axis, Reference reference, double reboilerPerFeed, WaterTrays trays, V3Chemistry strong, double[] arriving, double boiling, double temperature, double top, double pressure) {
        double[] all = new double[axis.size()];
        Arrays.fill(all, 1);
        boolean[] held = new boolean[axis.size()];
        for (int i = 0; i < held.length; i++) held[i] = reference.feedFractions[i] > 0;
        return new SplitTable(axis, List.of(new Product(Port.BOTTOMS, 0, all, temperature, pressure), new Product(Port.OFF_GAS, 0, new double[axis.size()], reference.feedTemperature, top)), reboilerPerFeed, new double[0], 0, reference, held, 0,
                WATER_ALWAYS, new double[0], Flood.NONE, new double[0], Sump.NONE,
                new Solvent(trays, new double[2][trays.bonds().size()], new double[2][arriving.length], arriving, new double[][] {arriving, arriving}, strong, 0, true, boiling, true, null));
    }

    /** Whether no tray of this table splits anything ({@link Solvent#unboiled}). */
    public boolean unboiled() {
        return solvent != null && solvent.unboiled;
    }

    /** Whether the reboiler boils a solvent taken at {@code enthalpy} J per mole of feed: brings it to its boiling point in the sump ({@link Solvent#boiling}). Live steam's heat over that point stands in {@code enthalpy} ({@link ColumnCycle#boils}). */
    public boolean boils(double enthalpy) {
        return !(enthalpy + reboilerPerFeed < solvent.boiling);
    }

    /** This table with {@code value} as its solvent record. */
    public SplitTable withSolvent(@org.jetbrains.annotations.Nullable Solvent value) {
        return new SplitTable(axis, products, reboilerPerFeed, pumparoundPerFeed, condenserPerFeed, reference, held, condenserWaterPerFeed, waterBelow, airArea, flood, pumparoundDraw, sump, value, untreated);
    }

    /** A table without a sump ({@link Sump#NONE}). */
    public SplitTable(List<String> axis, List<Product> products, double reboilerPerFeed, double[] pumparoundPerFeed, double condenserPerFeed,
                      Reference reference, boolean[] held, double condenserWaterPerFeed, double waterBelow, double[] airArea, Flood flood,
                      double[] pumparoundDraw) {
        this(axis, products, reboilerPerFeed, pumparoundPerFeed, condenserPerFeed, reference, held, condenserWaterPerFeed, waterBelow, airArea, flood, pumparoundDraw, Sump.NONE);
    }

    public SplitTable {
        Objects.requireNonNull(flood, "flood");
        Objects.requireNonNull(sump, "sump");
        if (solvent != null && solvent.bound.length != products.size()) throw new IllegalArgumentException("A bound share per product");
        if ((untreated || reference.solvent != null) && (products.stream().noneMatch(p -> p.port() == Port.OFF_GAS) || products.stream().noneMatch(p -> p.port() == Port.BOTTOMS)
                || products.size() != 2 || reference.solvent == null || reference.solvent.fractions.length != axis.size()))
            throw new IllegalArgumentException("An absorber's table has its treated gas, its rich solvent and the solvent that entered");
        axis = List.copyOf(axis);
        products = List.copyOf(products);
        pumparoundPerFeed = pumparoundPerFeed.clone();
        held = held.clone();
        Objects.requireNonNull(reference, "reference");
        if (products.isEmpty() || held.length != axis.size()) throw new IllegalArgumentException("A split table has products on its axis");
        for (int i = 0; i < axis.size(); i++) {
            double sum = 0;
            for (var p : products) {
                if (p.recovery.length != axis.size()) throw new IllegalArgumentException("A recovery row per axis component");
                double r = p.recovery[i];
                if (!(r >= 0) || r > 1) throw new IllegalArgumentException("A recovery is 0 to 1");
                sum += r;
            }
            if (Math.abs(sum - 1) > 1e-12) throw new IllegalArgumentException("Component " + axis.get(i) + "'s recoveries sum to " + sum);
        }
        if (!Double.isFinite(condenserWaterPerFeed) || condenserWaterPerFeed * condenserPerFeed < 0 || Math.abs(condenserWaterPerFeed) > Math.abs(condenserPerFeed))
            throw new IllegalArgumentException("The condenser's water takes a share of its duty, not " + condenserWaterPerFeed + " of " + condenserPerFeed);
        if (!(waterBelow >= 0) || !Double.isFinite(waterBelow)) throw new IllegalArgumentException("Invalid water temperature " + waterBelow);
        airArea = airArea.clone();
        if (airArea.length != 0 && airArea.length != FAN_STEPS + 1) throw new IllegalArgumentException("An air area per fan step");
        for (double a : airArea) if (!(a >= 0) || !Double.isFinite(a)) throw new IllegalArgumentException("Invalid air area " + a);
        pumparoundDraw = pumparoundDraw.clone();
        if (pumparoundDraw.length != 0 && pumparoundDraw.length != pumparoundPerFeed.length) throw new IllegalArgumentException("A draw temperature per pumparound");
        for (double t : pumparoundDraw) if (!(t > 0) || !Double.isFinite(t)) throw new IllegalArgumentException("Invalid draw temperature " + t);
    }

    /** A table without its pumparounds' draw temperatures. */
    public SplitTable(List<String> axis, List<Product> products, double reboilerPerFeed, double[] pumparoundPerFeed, double condenserPerFeed,
                      Reference reference, boolean[] held, double condenserWaterPerFeed, double waterBelow, double[] airArea, Flood flood) {
        this(axis, products, reboilerPerFeed, pumparoundPerFeed, condenserPerFeed, reference, held, condenserWaterPerFeed, waterBelow, airArea, flood, new double[0]);
    }

    /** A table without hydraulics (a prescribed drop). */
    public SplitTable(List<String> axis, List<Product> products, double reboilerPerFeed, double[] pumparoundPerFeed, double condenserPerFeed,
                      Reference reference, boolean[] held, double condenserWaterPerFeed, double waterBelow, double[] airArea) {
        this(axis, products, reboilerPerFeed, pumparoundPerFeed, condenserPerFeed, reference, held, condenserWaterPerFeed, waterBelow, airArea, Flood.NONE);
    }

    /** This table with {@code value} as its hydraulics. */
    public SplitTable withFlood(Flood value) {
        return new SplitTable(axis, products, reboilerPerFeed, pumparoundPerFeed, condenserPerFeed, reference, held, condenserWaterPerFeed, waterBelow, airArea, value, pumparoundDraw, sump, solvent, untreated);
    }

    /** This table with {@code value} as its pumparounds' draw temperatures, K. */
    public SplitTable withPumparoundDraw(double[] value) {
        return new SplitTable(axis, products, reboilerPerFeed, pumparoundPerFeed, condenserPerFeed, reference, held, condenserWaterPerFeed, waterBelow, airArea, flood, value, sump, solvent, untreated);
    }

    /** An amine absorber's table with {@code value} as its solvent's limit ({@link Reference.Entering}). */
    SplitTable withLimit(double value) {
        var at = reference.solvent;
        var limited = reference.withSolvent(new Reference.Entering(at.ratio, at.fractions, at.enthalpy, at.slope, at.temperature, at.trays, value));
        return new SplitTable(axis, products, reboilerPerFeed, pumparoundPerFeed, condenserPerFeed, limited, held, condenserWaterPerFeed, waterBelow, airArea, flood, pumparoundDraw, sump, solvent, untreated);
    }

    /** This table with {@code value} as its sump (WP7d). */
    public SplitTable withSump(Sump value) {
        return new SplitTable(axis, products, reboilerPerFeed, pumparoundPerFeed, condenserPerFeed, reference, held, condenserWaterPerFeed, waterBelow, airArea, flood, pumparoundDraw, value, solvent, untreated);
    }

    @Override
    public double[] pumparoundDraw() {
        return pumparoundDraw.clone();
    }

    /** The hottest product's temperature, K: the bottoms' where it has one. */
    private double hottest() {
        double t = 0;
        for (var p : products) t = Math.max(t, p.temperature());
        return t;
    }

    /**
     * Pumparound {@code j}'s draw tray temperature, K (W4): as solved, or, in a table without them, the hottest product's,
     * which bounds the column's every tray.
     */
    public double drawTemperature(int j) {
        return j >= 0 && j < pumparoundDraw.length ? pumparoundDraw[j] : hottest();
    }

    /** The bottoms' temperature, K, where the reboiler's utility gives its heat (W4); the hottest product's in a table without a bottoms. */
    public double bottomsTemperature() {
        int k = product(Port.BOTTOMS, 0);
        return k >= 0 ? products.get(k).temperature() : hottest();
    }

    /** A table whose condenser has no air the world models (a water-cooled one, or one solved before U2). */
    public SplitTable(List<String> axis, List<Product> products, double reboilerPerFeed, double[] pumparoundPerFeed, double condenserPerFeed,
                      Reference reference, boolean[] held, double condenserWaterPerFeed, double waterBelow) {
        this(axis, products, reboilerPerFeed, pumparoundPerFeed, condenserPerFeed, reference, held, condenserWaterPerFeed, waterBelow, new double[0]);
    }

    /**
     * A table whose booking differences follow its water's share: all to the water where it takes the whole duty, none where it
     * takes none, else below the split (a table before {@link #waterBelow} existed).
     */
    public SplitTable(List<String> axis, List<Product> products, double reboilerPerFeed, double[] pumparoundPerFeed, double condenserPerFeed,
                      Reference reference, boolean[] held, double condenserWaterPerFeed) {
        this(axis, products, reboilerPerFeed, pumparoundPerFeed, condenserPerFeed, reference, held, condenserWaterPerFeed,
                condenserWaterPerFeed == condenserPerFeed ? WATER_ALWAYS : condenserWaterPerFeed == 0 ? WATER_NEVER : HeatSides.AIR_SPLIT_TEMPERATURE);
    }

    /** A table whose condenser's water takes the whole duty: a water-cooled condenser's, the table before the share existed. */
    public SplitTable(List<String> axis, List<Product> products, double reboilerPerFeed, double[] pumparoundPerFeed, double condenserPerFeed,
                      Reference reference, boolean[] held) {
        this(axis, products, reboilerPerFeed, pumparoundPerFeed, condenserPerFeed, reference, held, condenserPerFeed);
    }

    /** The share of the condenser duty its cooling water takes, 0 to 1; 0 where the duty is 0. */
    public double waterShare() {
        return condenserPerFeed == 0 ? 0 : condenserWaterPerFeed / condenserPerFeed;
    }

    @Override
    public double[] airArea() {
        return airArea.clone();
    }

    /**
     * The most feed, mol/s, an air condenser of {@code surface} m² of bare tube holds with its fans at full speed (U2): infinite
     * where the table has no air, the air has no duty, or the surface is not known (0).
     */
    public double airFeed(double surface) {
        if (airArea.length == 0 || !(surface > 0)) return Double.POSITIVE_INFINITY;
        double full = airArea[FAN_STEPS];
        return full > 0 ? surface / full : Double.POSITIVE_INFINITY;
    }

    /**
     * The most feed an air condenser holds, mol/s, with {@code powered} m² of bare tube at full fans and {@code natural} m²
     * whose fans have no power, at natural draught (W5 of batch 2026-11-10-column-failure-modes): the table's tube per feed
     * is linear in the surface, so the two add. With no unpowered surface, {@link #airFeed(double)}.
     */
    public double airFeed(double powered, double natural) {
        if (!(natural > 0)) return airFeed(powered);
        if (airArea.length == 0) return Double.POSITIVE_INFINITY;
        return held(powered, airArea[FAN_STEPS]) + held(natural, airArea[0]);
    }

    private static double held(double surface, double perFeed) {
        return !(surface > 0) ? 0 : perFeed > 0 ? surface / perFeed : Double.POSITIVE_INFINITY;
    }

    /**
     * The least fan speed, 0 to 1, at which an air condenser of {@code surface} m² of bare tube holds {@code feed} mol/s (U2): 0
     * where natural draught holds it (the louvers throttle, the fans stand still), 1 where full speed does not, between the
     * steps linear in the surface needed; NaN where the table has no air or the surface is not known.
     */
    public double fans(double surface, double feed) {
        if (airArea.length == 0 || !(surface > 0)) return Double.NaN;
        if (!(feed > 0)) return 0;
        double per = surface / feed;
        if (airArea[0] <= per) return 0;
        for (int k = 1; k <= FAN_STEPS; k++)
            if (airArea[k] <= per) {
                double slow = airArea[k - 1], fast = airArea[k];
                return (k - 1 + (slow - per) / (slow - fast)) / FAN_STEPS;
            }
        return 1;
    }

    /** Whether the cooling water takes the booking difference of an outlet that offered its product at {@code temperature} K (NaN unknown: a water-cooled condenser's water only). */
    public boolean waterTakes(double temperature) {
        return waterBelow == WATER_ALWAYS || temperature < waterBelow;
    }

    @Override
    public double[] pumparoundPerFeed() {
        return pumparoundPerFeed.clone();
    }

    @Override
    public boolean[] held() {
        return held.clone();
    }

    /**
     * The product moles of {@code taken} (pooled inlet moles on the axis): each component split by its row; on water trays the
     * apparent components, bound again in each product ({@link Solvent}).
     */
    public double[][] split(double[] taken) {
        if (taken.length != axis.size()) throw new IllegalArgumentException("Taken moles on the table's axis");
        if (solvent == null || solvent.unboiled) return rows(taken);
        double[][] out = rows(solvent.trays.apparent(taken));
        for (int k = 0; k < out.length; k++) solvent.trays.bind(out[k], solvent.bound[k]);
        return out;
    }

    /**
     * The product moles of an ejector's motive steam {@code taken}, which meets no tray. The rows of oil trays send its water where all water leaves, at the
     * receiver; those of water trays are the trays' own liquid's, so there it joins the distillate whole.
     */
    public double[][] motive(double[] taken) {
        int distillate = solvent == null ? -1 : product(Port.DISTILLATE, 0);
        if (distillate < 0) return split(taken);
        double[][] out = new double[products.size()][axis.size()];
        out[distillate] = taken.clone();
        return out;
    }

    private double[][] rows(double[] taken) {
        double[][] out = new double[products.size()][axis.size()];
        for (int i = 0; i < taken.length; i++) {
            double rest = taken[i];
            // The last product with a share takes the remainder, so the split adds up to the taken moles exactly.
            int last = -1;
            for (int k = 0; k < products.size(); k++) if (products.get(k).share(i) > 0) last = k;
            for (int k = 0; k < products.size(); k++) {
                if (k == last) {
                    out[k][i] = Math.max(0, rest);
                    break;
                }
                double n = taken[i] * products.get(k).share(i);
                out[k][i] = n;
                rest -= n;
            }
        }
        return out;
    }

    /**
     * The table of an accepted solve.
     *
     * @param axis          the network's component ids, water last
     * @param boilingPoints the axis components' normal boiling points, K, for the rows of components the solve had no feed of
     * @param input         the solved input (its feed, steam and duties)
     * @param result        the accepted result
     * @param reference     the intensive state the input stood for
     */
    public static SplitTable of(List<String> axis, double[] boilingPoints, V3ColumnInput input, V3ColumnResult result, Reference reference) {
        int m = axis.size();
        int water = axis.indexOf(WATER);
        var streams = result.streams();
        var rows = new ArrayList<double[]>();
        var products = new ArrayList<Product>();
        for (var s : streams) {
            var port = port(s.streamId(), input);
            double[] flows = new double[m];
            for (var f : s.moleFractions()) {
                int i = axis.indexOf(f.componentId());
                if (i >= 0) flows[i] += s.molarFlowMolPerSecond() * f.moleFraction();
            }
            // Two streams to one port (none today) add up.
            int existing = -1;
            for (int k = 0; k < products.size(); k++) if (products.get(k).port() == port.port() && products.get(k).index() == port.index()) existing = k;
            if (existing >= 0) {
                for (int i = 0; i < m; i++) rows.get(existing)[i] += flows[i];
                continue;
            }
            rows.add(flows);
            products.add(new Product(port.port(), port.index(), new double[m], s.temperatureKelvin(), s.pressurePascal()));
        }
        double[] total = new double[m];
        for (double[] row : rows) for (int i = 0; i < m; i++) total[i] += row[i];
        boolean[] held = new boolean[m];
        double largest = Arrays.stream(total).max().orElse(0);
        for (int i = 0; i < m; i++) held[i] = total[i] > largest * 1e-14;
        double[][] recovery = new double[products.size()][m];
        for (int i = 0; i < m; i++) {
            if (held[i]) {
                for (int k = 0; k < products.size(); k++) recovery[k][i] = rows.get(k)[i] / total[i];
                continue;
            }
            int distillate = indexOf(products, Port.DISTILLATE);
            if (i == water && distillate >= 0) {
                recovery[distillate][i] = 1;
                continue;
            }
            int nearest = -1;
            for (int j = 0; j < m; j++)
                if (held[j] && j != water && (nearest < 0 || Math.abs(boilingPoints[j] - boilingPoints[i]) < Math.abs(boilingPoints[nearest] - boilingPoints[i]))) nearest = j;
            if (nearest < 0) throw new IllegalArgumentException("The solve holds no hydrocarbon");
            for (int k = 0; k < products.size(); k++) recovery[k][i] = recovery[k][nearest];
        }
        close(recovery);
        var finished = new ArrayList<Product>();
        for (int k = 0; k < products.size(); k++) {
            var p = products.get(k);
            finished.add(new Product(p.port(), p.index(), recovery[k], p.temperature(), p.pressure()));
        }
        double feed = Arrays.stream(input.feedComponentMolarFlowsMolPerSecond()).sum();
        V3ColumnDutyLedger ledger = result.dutyLedger().orElseThrow(() -> new IllegalArgumentException("An accepted result has its duties"));
        double[] pa = new double[input.pumparounds().size()];
        for (int j = 0; j < pa.length; j++) pa[j] = input.pumparounds().get(j).dutyWatts() / feed;
        return new SplitTable(axis, finished, ledger.reboilerWatts() / feed, pa, ledger.condenserWatts() / feed, reference, held);
    }

    /** Each component's row to a sum of one exactly: the largest share takes the rounding. */
    static void close(double[][] recovery) {
        for (int i = 0; i < recovery[0].length; i++) {
            int big = 0;
            double sum = 0;
            for (int k = 0; k < recovery.length; k++) {
                sum += recovery[k][i];
                if (recovery[k][i] > recovery[big][i]) big = k;
            }
            recovery[big][i] += 1 - sum;
            if (recovery[big][i] > 1) recovery[big][i] = 1;
        }
    }

    /** A product port and its index among the draws. */
    public record PortIndex(Port port, int index) {
    }

    /** The product port of a V3 stream id. */
    public static PortIndex port(String streamId, V3ColumnInput input) {
        return switch (streamId) {
            case "overhead_vapor" -> new PortIndex(Port.OFF_GAS, 0);
            case "distillate_liquid" -> new PortIndex(Port.DISTILLATE, 0);
            case "free_water" -> new PortIndex(Port.SOUR_WATER, 0);
            case "bottoms_liquid" -> new PortIndex(Port.BOTTOMS, 0);
            default -> {
                if (!streamId.startsWith("side_liquid_tray_")) throw new IllegalArgumentException("Unknown column stream " + streamId);
                int tray = Integer.parseInt(streamId.substring("side_liquid_tray_".length()));
                List<V3SideDrawSpec> draws = input.sideDraws();
                for (int j = 0; j < draws.size(); j++) if (draws.get(j).trayNumber() == tray) yield new PortIndex(Port.DRAW, j);
                throw new IllegalArgumentException("No side draw on tray " + tray);
            }
        };
    }

    /** The product on {@code port} (and draw {@code index}), or -1. */
    public int product(Port port, int index) {
        for (int k = 0; k < products.size(); k++) if (products.get(k).port() == port && products.get(k).index() == index) return k;
        return -1;
    }

    /**
     * Product {@code k}'s moles per mole of feed at the reference: its recovery of the feed's components and of the steam
     * taken with it, which is water (the sour water is mostly condensed stripping steam).
     */
    public double perFeed(int k) {
        if (absorber()) {
            double[] solvent = reference.solvent.fractions.clone();
            for (int i = 0; i < solvent.length; i++) solvent[i] *= reference.solvent.ratio;
            var meeting = meet(reference.feedFractions, solvent);
            return Arrays.stream(products.get(k).port() == Port.OFF_GAS ? meeting.top : meeting.bottom).sum();
        }
        // The moles of a product are those it leaves with, its gas bound; live steam is water beside the feed's.
        if (solvent != null) {
            double[] taken = reference.feedFractions();
            for (double steam : reference.steamRatios) taken[solvent.trays.water] += steam;
            return Arrays.stream(split(taken)[k]).sum();
        }
        var p = products.get(k);
        var z = reference.feedFractions();
        double share = 0;
        for (int c = 0; c < z.length; c++) share += p.share(c) * z[c];
        int water = axis.indexOf(WATER);
        if (water >= 0) for (double steam : reference.steamRatios()) share += p.share(water) * steam;
        return share;
    }

    private static int indexOf(List<Product> products, Port port) {
        for (int k = 0; k < products.size(); k++) if (products.get(k).port() == port) return k;
        return -1;
    }
}
