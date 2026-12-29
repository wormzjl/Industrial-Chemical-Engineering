package com.wormzjl.icheme.science.plant.column;

import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * One cycle of a running column (batch 2026-10-28-column-operation, plan sections 5 and 7): take from the inlet accounts at
 * most the set rates, split what was taken by the table, and close the energy on the condenser. Minecraft-free and pure:
 * the runtime gives it the accounts and books what it returns.
 *
 * <p>Conservation holds by construction: every component taken goes, split by rows that sum to one, into the products;
 * the energy taken plus the reboiler and pumparound duties plus the condenser duty equals the products' energy, because
 * the condenser duty is that difference. An account is never drawn below empty.
 *
 * <p>Short inputs (owner Q1, decided after C1): rule B takes the feed and each steam as available up to its rate (a short
 * steam is a new intensive state, which the drift bands send to a solve); rule A, where a solve on the new ratios failed,
 * takes every input at one throughput {@code alpha}. A full product buffer cuts the throughput under both rules.
 *
 * <p>A column whose trays hold water ({@link SplitTable.Solvent}) differs in three places. A condenser that condenses nothing closes nothing: its duty
 * is 0 and the bottoms' energy is what the balance leaves. Live steam condenses into the sump of a passing cycle ({@link #pass}). And
 * the trip weighs the condenser's departure on the reboiler's duty, the column's heat: a regenerator's condenser takes only the
 * small remainder its feed and reboiler leave, so a share of that one says nothing about the split.
 */
public final class ColumnCycle {
    /** Trip when the closed condenser duty departs from the solved one by more than this share (plan section 6). */
    public static final double TRIP_DEPARTURE = .5;
    /**
     * The share of the table's condenser duty the pumparounds may take over past the duties the table was solved at
     * (package 6 of batch 2026-11-17-column-cold-feed): the rest still condenses the reflux.
     */
    public static final double PUMPAROUND_TAKEOVER = .9;

    private ColumnCycle() {
    }

    /** The energy of a product's moles at its solved temperature and port pressure, J, in the network's own model. */
    @FunctionalInterface
    public interface ProductEnergy {
        double energy(int product, double[] moles);
    }

    /** An account's contents: moles on the axis and their energy, J. */
    public record Account(double[] moles, double energy) {
        public Account {
            moles = moles.clone();
            for (double n : moles) if (!(n >= 0) || !Double.isFinite(n)) throw new IllegalArgumentException("An account's moles are finite and not negative");
            if (!Double.isFinite(energy)) throw new IllegalArgumentException("An account's energy is finite");
        }

        public static Account empty(int components) {
            return new Account(new double[components], 0);
        }

        @Override
        public double[] moles() {
            return moles.clone();
        }

        public double total() {
            double t = 0;
            for (double n : moles) t += n;
            return t;
        }

        /** The share {@code fraction} (0 to 1) of this well-mixed account: its moles and its energy alike. */
        public Account part(double fraction) {
            if (fraction >= 1) return this;
            if (!(fraction > 0)) return empty(moles.length);
            double[] out = new double[moles.length];
            for (int i = 0; i < out.length; i++) out[i] = moles[i] * fraction;
            return new Account(out, energy * fraction);
        }

        /** This account less {@code taken} (which came from it), never below empty. */
        public Account less(Account taken) {
            if (taken == this) return empty(moles.length);
            double[] out = new double[moles.length];
            for (int i = 0; i < out.length; i++) out[i] = Math.max(0, moles[i] - taken.moles[i]);
            return new Account(out, energy - taken.energy);
        }

        /** This account with {@code added}. */
        public Account plus(Account added) {
            double[] out = moles.clone();
            for (int i = 0; i < out.length; i++) out[i] += added.moles[i];
            return new Account(out, energy + added.energy);
        }
    }

    /**
     * A cycle's outcome.
     *
     * @param alpha            the feed taken over its set demand, 0 to 1
     * @param feed             taken from the feed account
     * @param steam            taken from each steam account
     * @param products         to each product's account, in the table's order
     * @param reboiler         J into the column
     * @param pumparounds      J into the column per pumparound (negative: removed)
     * @param condenser        J into the column (negative: removed), closing the balance
     * @param solvedCondenser  the table's condenser duty at the feed taken, J
     * @param conditions       what held (W1): each LIMIT with the share of the set feed it allows, in the order the cycle
     *                         weighs them (feed, outlets, condenser water, air face, reboiler, flooding, steam), a short pumparound's NOTICE, or the TRIP (the closure would
     *                         heat, or departs too far) with its departure
     * @param motive           the ejector's motive steam taken ({@link Motive}), in the products and in the condenser's duties
     * @param motiveDuty       J into the column that steam gave the condenser (negative: removed), in both duties
     * @param solvent          an absorber's solvent taken; its {@code feed} is the gas. Empty for every other column
     * @param caught           what the cycle took of an absorber's gas: its gas goes by in the network, and the cycle takes what the solvent
     *                         caught of it ({@link #contact}). Null for every other column, which takes its feed
     * @param stays            what of an absorber's takings waits on its trays for the gas to strip it, in no product: it goes back to the gas inlet's account
     */
    public record Step(double alpha, Account feed, List<Account> steam, List<Account> products, double reboiler, double[] pumparounds,
                       double condenser, double solvedCondenser, List<Condition.Active> conditions, Account motive, double motiveDuty, Account solvent,
                       @org.jetbrains.annotations.Nullable Account caught, Account stays) {
        /** A column with one feed. */
        public Step(double alpha, Account feed, List<Account> steam, List<Account> products, double reboiler, double[] pumparounds,
                    double condenser, double solvedCondenser, List<Condition.Active> conditions, Account motive, double motiveDuty) {
            this(alpha, feed, steam, products, reboiler, pumparounds, condenser, solvedCondenser, conditions, motive, motiveDuty, Account.empty(feed.moles.length), null, Account.empty(feed.moles.length));
        }

        /** An absorber's cycle: the {@code gas} that went by, what was {@code caught} of it, the {@code solvent} taken, what of both {@code stays} on the trays. It has no duty and no steam. */
        public static Step absorber(double alpha, Account gas, Account caught, Account solvent, Account stays, List<Account> products, List<Condition.Active> conditions) {
            return new Step(alpha, gas, List.of(), products, 0, new double[0], 0, 0, conditions, Account.empty(gas.moles.length), 0, solvent, caught, stays);
        }

        /** Without an ejector. */
        public Step(double alpha, Account feed, List<Account> steam, List<Account> products, double reboiler, double[] pumparounds,
                    double condenser, double solvedCondenser, List<Condition.Active> conditions) {
            this(alpha, feed, steam, products, reboiler, pumparounds, condenser, solvedCondenser, conditions, Account.empty(feed.moles.length), 0);
        }

        /** This step under other conditions. */
        public Step withConditions(List<Condition.Active> value) {
            return new Step(alpha, feed, steam, products, reboiler, pumparounds, condenser, solvedCondenser, value, motive, motiveDuty, solvent, caught, stays);
        }

        public Step {
            steam = List.copyOf(steam);
            products = List.copyOf(products);
            pumparounds = pumparounds.clone();
            conditions = List.copyOf(conditions);
        }

        /** What the cycle took from the feed's account: the feed, or what an absorber's solvent caught of its gas. */
        public Account fromFeed() {
            return caught == null ? feed : caught;
        }

        /** The condition that binds: the TRIP, else the LIMIT with the lowest share; null where the cycle took its set feed. */
        public Condition.Active binding() {
            return Condition.binding(conditions);
        }

        /** Whether the cycle tripped and took nothing. */
        public boolean tripped() {
            var b = binding();
            return b != null && b.condition().rank == Condition.Rank.TRIP;
        }

        /** Whether the cycle passed its feed through one stage ({@link Condition#PASSING}): no tray split it. */
        public boolean passing() {
            return Condition.find(conditions, Condition.PASSING) != null;
        }

        /** The closed condenser duty's departure from the solved one, a share of the solved; 0 when nothing ran. */
        public double departure() {
            return solvedCondenser == 0 ? 0 : (condenser - solvedCondenser) / Math.abs(solvedCondenser);
        }

        public double feedMoles() {
            return feed.total();
        }

        /** Everything the step took, from every inlet. */
        public Account taken() {
            var in = fromFeed().plus(motive).plus(solvent);
            for (var a : steam) in = in.plus(a);
            return in;
        }
    }

    /**
     * One cycle.
     *
     * @param seconds the cycle's online time, s
     * @param room    each product account's free room, mol, in the table's order (a full buffer has none)
     * @param ruleA   take every input at one throughput (rule A); otherwise as available (rule B)
     */
    public static Step step(SplitTable table, Setpoints setpoints, double seconds, Account feed, List<Account> steam, double[] room,
                            ProductEnergy energy, boolean ruleA) {
        return step(table, setpoints, seconds, feed, steam, room, Double.POSITIVE_INFINITY, energy, ruleA);
    }

    /**
     * One cycle whose condenser can reject at most {@code condenserRoom} J into its cooling water (C6b: what its water has not
     * yet taken leaves less): a short condenser cuts the throughput as a full outlet does, by the table's solved water duty
     * per feed (the whole duty of a water-cooled condenser, an air-then-water condenser's trim share).
     */
    public static Step step(SplitTable table, Setpoints setpoints, double seconds, Account feed, List<Account> steam, double[] room,
                            double condenserRoom, ProductEnergy energy, boolean ruleA) {
        return step(table, setpoints, seconds, feed, steam, room, condenserRoom, Double.POSITIVE_INFINITY, energy, ruleA);
    }

    /**
     * One cycle whose air condenser holds at most {@code airFeed} mol/s of feed with its fans at full speed (U2,
     * {@code COOLER_MODEL_PLAN.md} section 8; {@link SplitTable#airFeed}): a duty past full fans cuts the throughput as a
     * cooling water shortage does.
     */
    public static Step step(SplitTable table, Setpoints setpoints, double seconds, Account feed, List<Account> steam, double[] room,
                            double condenserRoom, double airFeed, ProductEnergy energy, boolean ruleA) {
        return step(table, setpoints, seconds, feed, steam, room, Rooms.free(airFeed).withCondenser(condenserRoom), energy, ruleA);
    }

    /**
     * What each of a cycle's duties can still pass to its utility, J, and the air's most feed, mol/s (W4): the condenser's
     * cooling water, the reboiler's heating, each pumparound cooler's cooling (in the pumparounds' order; one past the array
     * has none). {@link Double#POSITIVE_INFINITY} where a duty has no utility side: it is free, as every duty but the
     * condenser's was before W4.
     */
    public record Rooms(double condenser, double reboiler, double[] pumparounds, double airFeed, boolean airUnpowered, int[] unpowered, double trays, Motive motive) {
        /** Every duty free. */
        public static final Rooms NONE = free(Double.POSITIVE_INFINITY);

        /**
         * @param airUnpowered whether some of the air condenser's banks have no power (W5): {@code airFeed} then holds them at
         *                     natural draught, and the air's limit is {@code NO_POWER} of the condenser (member 0)
         * @param unpowered    the members that have no power for the cycle and stop it (W5: a pump's share is 0), by index
         * @param trays        the trays' capacity left, 0 to 1 (plan section 13.1, WP8: {@code ColumnWear.capacity}): the flood
         *                     fraction the cycle reads is divided by it; 1 for clean trays, which leaves the cycle as before
         * @param motive       the ejector's motive steam, whose share limits the feed; {@link Motive#NONE} without an ejector
         */
        public Rooms {
            pumparounds = pumparounds.clone();
            unpowered = unpowered.clone();
            if (Double.isNaN(condenser) || Double.isNaN(reboiler) || Double.isNaN(airFeed)) throw new IllegalArgumentException("Invalid duty room");
            for (double r : pumparounds) if (Double.isNaN(r)) throw new IllegalArgumentException("Invalid duty room");
            for (int i : unpowered) if (i < 0) throw new IllegalArgumentException("Invalid member index");
            if (!(trays > 0 && trays <= 1)) throw new IllegalArgumentException("Invalid tray capacity " + trays);
        }

        /** Clean trays, no ejector. */
        public Rooms(double condenser, double reboiler, double[] pumparounds, double airFeed, boolean airUnpowered, int[] unpowered) {
            this(condenser, reboiler, pumparounds, airFeed, airUnpowered, unpowered, 1, Motive.NONE);
        }

        /** Every member powered. */
        public Rooms(double condenser, double reboiler, double[] pumparounds, double airFeed) {
            this(condenser, reboiler, pumparounds, airFeed, false, new int[0]);
        }

        /** These rooms with the members' power (W5). */
        public Rooms withPower(double airFeed, boolean airUnpowered, int[] unpowered) {
            return new Rooms(condenser, reboiler, pumparounds, airFeed, airUnpowered, unpowered, trays, motive);
        }

        /** What the ejector's motive steam leaves the cycle of the condenser's water and air, and the share it holds the feed to. */
        private Rooms withMotive(double condenser, double airFeed, Motive value) {
            return new Rooms(condenser, reboiler, pumparounds, airFeed, airUnpowered, unpowered, trays, value);
        }

        /** These rooms with the trays' capacity left {@code value} (WP8). */
        public Rooms withTrays(double value) {
            return new Rooms(condenser, reboiler, pumparounds, airFeed, airUnpowered, unpowered, value, motive);
        }

        @Override
        public int[] unpowered() {
            return unpowered.clone();
        }

        /** Every utility free, the air holding at most {@code airFeed} mol/s of feed. */
        public static Rooms free(double airFeed) {
            return new Rooms(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, new double[0], airFeed);
        }

        public Rooms withCondenser(double value) {
            return new Rooms(value, reboiler, pumparounds, airFeed, airUnpowered, unpowered, trays, motive);
        }

        public Rooms withReboiler(double value) {
            return new Rooms(condenser, value, pumparounds, airFeed, airUnpowered, unpowered, trays, motive);
        }

        public Rooms withPumparounds(double[] value) {
            return new Rooms(condenser, reboiler, value, airFeed, airUnpowered, unpowered, trays, motive);
        }

        @Override
        public double[] pumparounds() {
            return pumparounds.clone();
        }

        /** Pumparound {@code j}'s room, J: unbounded where it has none. */
        public double pumparound(int j) {
            return j >= 0 && j < pumparounds.length ? pumparounds[j] : Double.POSITIVE_INFINITY;
        }
    }

    /**
     * The motive steam of a vacuum column's steam ejector over one cycle (batch 2026-12-22-test-world-vacuum-unit). The ejector
     * draws its steam whatever the column feeds, and short of steam it holds that share of its vacuum, so the column takes that
     * share of its feed ({@link Condition#MOTIVE_SHORT}). The steam meets no tray: it joins the overhead before the condenser,
     * which takes its heat, and leaves with the products by the table's rows, its water where the column's water leaves (the
     * sour water; the distillate of a column without water, or with water on its trays: {@link SplitTable#motive}).
     *
     * @param steam what the motive port's account gives, at most what the ejector draws; null without an ejector
     * @param share the share of the steam it draws that this is, 0 to 1
     * @param need  what it needs, for the status line
     * @param condensed J/mol of its water where it joins a distillate that is water already, whose own price is not water's; NaN for the table's price
     */
    public record Motive(@org.jetbrains.annotations.Nullable Account steam, double share, String need, double condensed) {
        /** No ejector. */
        public static final Motive NONE = new Motive(null, 1, "");

        /** The same at the table's price. */
        public Motive(@org.jetbrains.annotations.Nullable Account steam, double share, String need) {
            this(steam, share, need, Double.NaN);
        }

        public Motive {
            if (!(share >= 0 && share <= 1)) throw new IllegalArgumentException("Invalid motive share " + share);
        }
    }

    /**
     * One cycle of a column whose steam ejector takes {@code motive}: the steam condenses first, as far as the receiver and the
     * condenser have room for it, and the cycle runs in the room it leaves. Its heat stands in the closed and in the solved
     * condenser duty alike, so it never trips the closure.
     */
    public static Step step(SplitTable table, Setpoints setpoints, double seconds, Account feed, List<Account> steam, double[] room,
                            Rooms rooms, Motive motive, ProductEnergy energy, boolean ruleA) {
        return step(table, setpoints, seconds, feed, steam, room, rooms, motive, energy, Pass.LIQUID, ruleA);
    }

    /** The same, a passing cycle by {@code pass}. */
    public static Step step(SplitTable table, Setpoints setpoints, double seconds, Account feed, List<Account> steam, double[] room,
                            Rooms rooms, Motive motive, ProductEnergy energy, Pass pass, boolean ruleA) {
        if (motive.steam() == null) return step(table, setpoints, seconds, feed, steam, room, rooms, energy, pass, ruleA);
        var taken = motive.steam();
        double[][] made = table.motive(taken.moles());
        double[] each = new double[made.length], joules = new double[made.length];
        double duty = -taken.energy(), fit = 1;
        for (int k = 0; k < made.length; k++) {
            each[k] = Arrays.stream(made[k]).sum();
            if (!(each[k] > 0)) continue;
            duty += joules[k] = Double.isNaN(motive.condensed()) ? energy.energy(k, made[k]) : motive.condensed() * each[k];
            fit = Math.min(fit, Math.max(0, room[k]) / each[k]);
        }
        double water = Math.max(0, -duty * table.waterShare());
        if (water > 0 && rooms.condenser() < Double.POSITIVE_INFINITY) fit = Math.min(fit, Math.max(0, rooms.condenser()) / water);
        double[] left = room.clone();
        for (int k = 0; k < left.length; k++) left[k] -= fit * each[k];
        // An air condenser's surface holds as much less feed as this heat is worth.
        double worth = table.condenserPerFeed() < 0 ? Math.max(0, fit * duty / table.condenserPerFeed()) / seconds : 0;
        var step = step(table, setpoints, seconds, feed, steam, left, rooms.withMotive(rooms.condenser() - fit * water, rooms.airFeed() - worth, motive), energy, pass.with(each, fit), ruleA);
        if (step.tripped()) return step;
        taken = taken.part(fit);
        duty *= fit;
        var products = new java.util.ArrayList<Account>();
        for (int k = 0; k < made.length; k++) {
            double[] n = made[k];
            double joule = fit * joules[k];
            for (int i = 0; i < n.length; i++) n[i] *= fit;
            products.add(each[k] > 0 ? step.products().get(k).plus(new Account(n, joule)) : step.products().get(k));
        }
        return new Step(step.alpha(), step.feed(), step.steam(), products, step.reboiler(), step.pumparounds(), step.condenser() + duty, step.solvedCondenser() + duty,
                step.conditions(), taken, duty);
    }

    /**
     * One cycle whose duties pass at most {@code rooms} to their utilities (W4): a duty whose utility is short cuts the
     * throughput as a full outlet does, each share the room over that duty of a full take at the set feed (decision D1: a
     * short reboiler or pumparound utility cuts the feed, no solve).
     *
     * <p>A cycle that trips passes its feed through one stage ({@link #pass}; L1 of batch 2026-11-17-column-cold-feed): the table
     * no longer splits this feed, and a real column still takes it. Every CLOSURE trip passes, whether the condenser would
     * heat the overhead or depart from its solved duty, and whether or not a solve of the state stands refused (owner,
     * 2026-12-04, batch 2026-12-04-test-world-pump-control: before, a departing trip on a state not refused took nothing, so
     * the inlets shut while its solve ran). Only a table without a bottoms holds.</p>
     */
    public static Step step(SplitTable table, Setpoints setpoints, double seconds, Account feed, List<Account> steam, double[] room,
                            Rooms rooms, ProductEnergy energy, boolean ruleA) {
        return step(table, setpoints, seconds, feed, steam, room, rooms, energy, Pass.LIQUID, ruleA);
    }

    private static Step step(SplitTable table, Setpoints setpoints, double seconds, Account feed, List<Account> steam, double[] room,
                             Rooms rooms, ProductEnergy energy, Pass pass, boolean ruleA) {
        Objects.requireNonNull(table, "table");
        Objects.requireNonNull(rooms, "rooms");
        double condenserRoom = rooms.condenser(), airFeed = rooms.airFeed();
        int m = table.axis().size();
        double[] steamPerFeed = setpoints.steamPerFeed();
        if (steam.size() != steamPerFeed.length) throw new IllegalArgumentException("One steam account per steam setpoint");
        if (room.length != table.products().size()) throw new IllegalArgumentException("One room per product");
        double demand = setpoints.feedRate() * seconds;
        if (!(demand > 0)) return idle(table, steam.size(), List.of());
        if (table.unboiled()) return pass(table, seconds, steam, steamPerFeed, feed, room, rooms, demand, pass, table.solvent().trays().gasless(feed.moles()) ? WaterTrays.CLEAN : WaterTrays.UNBOILED);
        // The throughput the outlets allow, from the products of a full take at the set demand: the feed at its composition and
        // each steam at its ratio, whatever the accounts hold, so every share is a share of the set feed (a short feed with a
        // tight outlet weighs the outlet against the whole demand, and the cut never overfills its buffer).
        double feedTotal = feed.total();
        double[] full = new double[m];
        if (feedTotal > 0) {
            double[] n = feed.moles();
            for (int i = 0; i < m; i++) full[i] = n[i] * demand / feedTotal;
        }
        for (int j = 0; j < steam.size(); j++) {
            double s = steam.get(j).total();
            if (s > 0) {
                double[] n = steam.get(j).moles();
                for (int i = 0; i < m; i++) full[i] += n[i] * steamPerFeed[j] * demand / s;
            }
        }
        double[][] fullProducts = table.split(full);
        // Every LIMIT that holds, with the share of the set feed it allows, in the order they are weighed: the binding one is
        // the lowest, the first of equal ones (Condition.binding).
        var conditions = new java.util.ArrayList<Condition.Active>();
        if (feedTotal < demand) conditions.add(new Condition.Active(Condition.FEED_SHORT, Math.max(0, feedTotal / demand)));
        double alphaRoom = 1;
        int fullest = -1;
        for (int k = 0; k < room.length; k++) {
            double made = Arrays.stream(fullProducts[k]).sum();
            if (made > 0 && Math.max(0, room[k]) / made < alphaRoom) {
                alphaRoom = Math.max(0, room[k]) / made;
                fullest = k;
            }
        }
        if (alphaRoom < 1) conditions.add(fullOutlet(table, fullest, alphaRoom));
        double duty = -table.condenserWaterPerFeed() * demand;
        if (duty > 0 && condenserRoom < Double.POSITIVE_INFINITY) {
            double alphaCondenser = Math.max(0, condenserRoom) / duty;
            if (alphaCondenser < 1) conditions.add(new Condition.Active(Condition.COOLING_SHORT, alphaCondenser));
        }
        double alphaAir = Math.max(0, airFeed) * seconds / demand;
        // Banks without power hold their surface at natural draught (W5): where that limits, the cause is the power.
        if (alphaAir < 1) conditions.add(rooms.airUnpowered() ? new Condition.Active(Condition.NO_POWER, alphaAir, 0, "") : new Condition.Active(Condition.COOLING_SHORT, alphaAir));
        // A pump without power stops the cycle (W5): its share is 0.
        for (int member : rooms.unpowered()) conditions.add(new Condition.Active(Condition.NO_POWER, 0, member, ""));
        // The ejector holds the vacuum with the steam it gets: its share is the feed's.
        if (rooms.motive().share() < 1) conditions.add(new Condition.Active(Condition.MOTIVE_SHORT, rooms.motive().share(), -1, rooms.motive().need()));
        // The reboiler's heating and each pumparound cooler's cooling (W4): each share is its room over its duty of a full take.
        double heating = table.reboilerPerFeed() * demand;
        if (heating > 0 && rooms.reboiler() < Double.POSITIVE_INFINITY) {
            double alphaHeating = Math.max(0, rooms.reboiler()) / heating;
            if (alphaHeating < 1) conditions.add(new Condition.Active(Condition.HEATING_SHORT, alphaHeating));
        }
        // A pumparound cooler's room no longer cuts the feed (L2 of batch 2026-11-17-column-cold-feed): it caps the duty booked.
        // Flooding (W3.1, decision D2): at one table the worst tray's flood fraction is proportional to the feed taken, so the
        // share that keeps it at its limit is the inverse of its fraction at the set feed. Fouled trays (WP8) flood at their
        // capacity left: the fraction is divided by it (1 for clean trays, so the cycle is as before bit for bit).
        var flood = table.flood();
        double trays = rooms.trays();
        double atSet = flood.fraction(setpoints.feedRate()) / trays;
        if (atSet > 1) conditions.add(new Condition.Active(Condition.FLOODING, 1 / atSet, flood.tray(), ""));
        if (ruleA)
            for (int j = 0; j < steam.size(); j++) {
                double want = steamPerFeed[j] * demand;
                if (want > 0 && steam.get(j).total() / want < 1)
                    conditions.add(new Condition.Active(Condition.STEAM_SHORT, steam.get(j).total() / want, j, Condition.RULE_A));
            }
        var binding = Condition.binding(conditions);
        double alpha = Math.max(0, binding == null ? 1 : binding.value());
        double feedTaken = alpha * demand;
        Account takenFeed = feedTotal > 0 ? feed.part(feedTaken / feedTotal) : Account.empty(m);
        var takenSteam = new java.util.ArrayList<Account>();
        double[] pooled = takenFeed.moles();
        double energyIn = takenFeed.energy();
        for (int j = 0; j < steam.size(); j++) {
            double have = steam.get(j).total();
            double want = steamPerFeed[j] * feedTaken;
            // Rule B: a short steam is taken as it is and cuts nothing, so it binds only where nothing else does.
            if (!ruleA && want > have) conditions.add(new Condition.Active(Condition.STEAM_SHORT, 1, j, ""));
            var t = have > 0 ? steam.get(j).part(Math.min(want, have) / have) : Account.empty(m);
            takenSteam.add(t);
            double[] n = t.moles();
            for (int i = 0; i < m; i++) pooled[i] += n[i];
            energyIn += t.energy();
        }
        double[][] split = table.split(pooled);
        var products = new java.util.ArrayList<Account>();
        double out = 0;
        for (int k = 0; k < split.length; k++) {
            double e = Arrays.stream(split[k]).sum() > 0 ? energy.energy(k, split[k]) : 0;
            products.add(new Account(split[k], e));
            out += e;
        }
        double fed = takenFeed.total();
        double reboiler = table.reboilerPerFeed() * fed;
        // Each pumparound books the duty its set point asks of the feed taken, as far as its cooler's sides can still take it
        // (L2 of batch 2026-11-17-column-cold-feed): a short cooler books what it takes, a NOTICE with the share taken, and the
        // feed goes on. The table's own duty (the one it was solved at) is what the solved condenser closed with.
        double[] pa = table.pumparoundPerFeed(), asked = setpoints.pumparoundsPerFeed();
        double[] solvedDuty = new double[pa.length], want = new double[pa.length];
        boolean[] cooler = new boolean[pa.length];
        double extra = 0;
        for (int j = 0; j < pa.length; j++) {
            solvedDuty[j] = pa[j] * fed;
            want[j] = j < asked.length ? asked[j] * fed : solvedDuty[j];
            double r = rooms.pumparound(j);
            pa[j] = want[j] < 0 && r < Double.POSITIVE_INFINITY ? Math.max(want[j], -Math.max(0, r)) : want[j];
            cooler[j] = pa[j] != want[j];
            extra += Math.max(0, solvedDuty[j] - pa[j]);
        }
        // The column's side (package 6): the pumparounds take over the condenser's duty, never more, and the overhead keeps
        // 1 - PUMPAROUND_TAKEOVER of its solved duty for its reflux. Cooling past the table's own duties beyond that is cut
        // evenly; at a design point (the table solved at the set points) there is none.
        double allowed = PUMPAROUND_TAKEOVER * Math.max(0, -table.condenserPerFeed() * fed), cut = extra > allowed ? allowed / extra : 1;
        double paTotal = 0, left = 0;
        for (int j = 0; j < pa.length; j++) {
            double over = Math.max(0, solvedDuty[j] - pa[j]);
            if (cut < 1 && over > 0) pa[j] = solvedDuty[j] - cut * over;
            if (pa[j] != want[j]) conditions.add(new Condition.Active(Condition.PUMPAROUND_SHORT, pa[j] / want[j], j, cooler[j] && !(cut < 1 && over > 0)
                    ? String.format(java.util.Locale.ROOT, "pumparound %d's cooler takes %.0f %% of its duty, the condenser the rest", j + 1, 100 * pa[j] / want[j])
                    : String.format(java.util.Locale.ROOT, "pumparound %d takes %.0f %% of its duty: the column's heat", j + 1, 100 * pa[j] / want[j])));
            paTotal += pa[j];
            left += solvedDuty[j] - pa[j];
        }
        var solvent = table.solvent();
        if (table.idle()) {
            int bottoms = table.product(Port.BOTTOMS, 0);
            var held = products.get(bottoms);
            products.set(bottoms, new Account(held.moles(), held.energy() + (energyIn + reboiler + paTotal - out)));
            out = energyIn + reboiler + paTotal;
        }
        double condenser = table.idle() ? 0 : out - energyIn - reboiler - paTotal;
        // The condenser closes the balance; the trip compares it with the solved duty plus what the pumparounds left (L3), so a
        // short pumparound alone never trips.
        double solved = table.condenserPerFeed() * fed + left;
        double departure = solved == 0 ? 0 : (condenser - solved) / Math.abs(solved);
        // Live steam is a solvent column's heat as its reboiler's duty is: what it brings over the boiling water it becomes.
        double lively = solvent == null ? 0 : live(solvent.boiling(), takenSteam);
        double scale = solvent == null ? Math.abs(solved) : Math.max(Math.abs(solved), Math.abs(reboiler) + lively);
        Condition.Active trip = null;
        boolean heats = fed > 0 && condenser > 0;
        // An idle condenser closes nothing, so the heat says it: under the boiling point no vapour rises to strip the solvent.
        if (fed > 0 && solvent != null && solvent.idle() && !boils(table, takenFeed, takenSteam, fed))
            trip = new Condition.Active(Condition.CLOSURE, 0, -1, WaterTrays.UNBOILED);
        else if (heats) trip = new Condition.Active(Condition.CLOSURE, departure, -1, "the condenser would heat the overhead");
        else if (fed > 0 && solved != 0 && Math.abs(condenser - solved) > TRIP_DEPARTURE * scale)
            trip = new Condition.Active(Condition.CLOSURE, departure, -1,
                    String.format(java.util.Locale.ROOT, solvent == null ? "the condenser duty departs %.0f %% from the solved one" : "the condenser duty departs from the solved one by %.0f %% of " + WaterTrays.HEAT,
                            100 * Math.abs(condenser - solved) / scale));
        if (trip != null) {
            var passed = pass(table, seconds, steam, steamPerFeed, feed, room, rooms, demand, pass, trip.text());
            if (passed != null) return passed;
            // Rule B's short steam stands beside the trip (it binds), so rule A and the steam's solve see what moved.
            var tripped = new java.util.ArrayList<Condition.Active>(List.of(trip));
            for (var c : conditions) if (c.condition() == Condition.STEAM_SHORT) tripped.add(c);
            return idle(table, steam.size(), tripped);
        }
        // A sign before the limit binds (W3.2): the worst tray near its flood at the feed taken.
        double loaded = flood.fraction(fed / seconds) / trays;
        if (loaded >= Condition.HIGH_LOAD_FRACTION)
            conditions.add(new Condition.Active(Condition.HIGH_LOAD, loaded, flood.tray(),
                    String.format(java.util.Locale.ROOT, "tray %d at %.0f %% of flood", table.trayNumber(flood.tray()), 100 * Math.min(loaded, 1))));
        return new Step(alpha, takenFeed, takenSteam, products, reboiler, pa, condenser, solved, conditions);
    }

    /**
     * One cycle of an absorber (batch 2026-12-25-amine-absorption, {@code ABSORBER_GAS_SIDE_PLAN.md}). Its gas goes by in the network, whose contact
     * ({@link ContactLaw}) takes from it as it arrives; the cycle makes the bottoms of what was {@code caught}, all of it, and of at most
     * {@code demand} mol of the {@code solvent}.
     *
     * <p>What the gas will strip of the liquid until the next cycle, dissolved gas and water above all, stays on the trays: once in the bottoms it is the rich solvent's line's to take.
     * The gas takes it from there as it goes by; what it left joins the next cycle's bottoms.</p>
     *
     * <p>The bottoms' room cuts the solvent and nothing the gas: a blocked bottoms line stops the solvent, and the gas goes by untreated. Trays that flood cut
     * neither: their load says so.</p>
     *
     * @param gas     what arrived in the cycle, for its load and for what the table is asked at
     * @param treated what of it left at the top
     * @param caught  what the solvent took of the gas, net of what it gave, and what fell to the sump, waiting for the cycle
     * @param room    the bottoms account's free room, mol
     * @param trays   the trays' capacity left, 0 to 1 ({@link Rooms#trays})
     */
    public static Step contact(SplitTable table, double seconds, Account gas, Account treated, Account caught, Account solvent, double demand, double room, double trays) {
        if (!table.absorber()) throw new IllegalArgumentException("The table of a column that is no absorber");
        int top = table.product(Port.OFF_GAS, 0), bottoms = table.product(Port.BOTTOMS, 0);
        double lean = solvent.total(), waits = caught.total(), set = lean > 0 ? Math.min(lean, Math.max(0, demand)) : 0, space = Math.max(0, room);
        var took = caught.part(waits > space ? space / waits : 1);
        double left = Math.max(0, space - took.total()), cut = set > left ? left / set : 1;
        var runs = solvent.part(set > 0 ? set * cut / lean : 0);
        var conditions = new java.util.ArrayList<Condition.Active>();
        if (cut < 1) conditions.add(fullOutlet(table, bottoms, cut));
        double there = demand > 0 ? lean / demand : 1;
        // What is there, not what was taken: a full outlet holds the solvent back and says so itself.
        boolean noGas = !(gas.total() > 0), noSolvent = !(lean > 0) || !(demand > 0);
        if (noGas) conditions.add(new Condition.Active(Condition.IDLE, noSolvent ? "waiting for its gas and its solvent" : "no gas: the solvent passes"));
        else if (noSolvent || table.untreated())
            conditions.add(new Condition.Active(Condition.UNTREATED, noSolvent ? "no solvent: the gas passes untreated" : "waiting for the first solve: the gas passes untreated"));
        if (there < ALL_THERE && !noSolvent) conditions.add(new Condition.Active(Condition.SOLVENT_SHORT, there, -1, String.format(java.util.Locale.ROOT, "%.0f %% of the set solvent is there", 100 * there)));
        var flood = table.flood();
        double loaded = flood.fraction(gas.total() / seconds) / trays;
        if (loaded >= Condition.HIGH_LOAD_FRACTION)
            conditions.add(new Condition.Active(Condition.HIGH_LOAD, loaded, flood.tray(),
                    String.format(java.util.Locale.ROOT, loaded > 1 ? "tray %d floods, at %.0f %% of its limit" : "tray %d at %.0f %% of flood", table.trayNumber(flood.tray()), 100 * loaded)));
        // The solvent that met the gas is bound as the solve found it; the rest runs down as it came. What waited from a gas that has stopped finds all of it.
        double[] came = ContactLaw.met(table, gas.moles(), seconds);
        var meeting = table.meet(came, runs.moles());
        double met = noGas ? took.total() > 0 ? 1 : 0 : meeting.psi(), all = Arrays.stream(came).sum();
        double[] strips = new double[table.axis().size()], leaves = meeting.top(), pool = table.pool(took.moles(), runs.moles(), met);
        double cycles = all > 0 ? STRIP_CYCLES * Math.max(1, table.reference().setpoints().designFeedRate() * seconds / all) : 0;
        for (int i = 0; i < strips.length; i++) strips[i] = Math.min(pool[i], cycles * Math.max(0, leaves[i] - came[i]));
        double stays = Arrays.stream(strips).sum(), energy = took.energy() + runs.energy();
        // At the liquid's own heat a mole: what leaves it as a gas takes the rest from what stays behind.
        var waiting = new Account(strips, stays > 0 ? energy * stays / (took.total() + runs.total()) : 0);
        var products = new Account[2];
        products[top] = treated;
        products[bottoms] = new Account(table.rich(took.moles(), runs.moles(), met, strips), energy - waiting.energy());
        var binding = Condition.binding(conditions);
        return Step.absorber(binding != null ? binding.value() : 1, gas, took, runs, waiting, List.of(products), conditions);
    }

    /** What the gas strips in a cycle that an absorber's trays keep for it, times: at the gas that comes or the design's, whichever is more, and as much again for a gas that comes faster. */
    static final double STRIP_CYCLES = 2;

    /** The share of its set solvent that is there from which an absorber says nothing: what stands at just that much is a hair under it. */
    private static final double ALL_THERE = .99;

    /** What {@code steam} brings over water at its boiling point, whose enthalpy per mole is the sump's own, {@code boiling}, J; 0 without steam. */
    private static double live(double boiling, List<Account> steam) {
        double heat = 0;
        for (var s : steam) if (s.total() > 0 && !Double.isNaN(boiling)) heat += s.energy() - s.total() * boiling;
        return heat;
    }

    /** Whether {@code table}'s sump boils {@code feed} with its reboiler and the {@code steam} taken for {@code fed} mol of it ({@link SplitTable#boils}). */
    public static boolean boils(SplitTable table, Account feed, List<Account> steam, double fed) {
        double heat = live(table.solvent().boiling(), steam), own = feed.energy() / feed.total();
        return table.boils(heat == 0 ? own : own + heat / fed);
    }

    /**
     * What one stage makes of a feed that no table splits: its flash at the top's pressure with its own heat, and that vapour cooled in the condenser. What is
     * not named here is the stage's liquid.
     *
     * @param gas    the gas the condenser leaves, or, without one, the vapour as it is
     * @param water  the water that condensed beside an oil
     * @param liquid the rest that condensed
     * @param cooled J the condenser took of the vapour, 0 or more
     */
    public record Stage(Account gas, Account water, Account liquid, double cooled) {
        public Stage {
            if (!(cooled >= 0) || !Double.isFinite(cooled)) throw new IllegalArgumentException("A condenser that heats");
        }

        /** All of a feed of {@code components} is liquid. */
        static Stage liquid(int components) {
            var none = Account.empty(components);
            return new Stage(none, none, none, 0);
        }
    }

    /** The flashes a passing cycle asks ({@link #pass}). */
    public interface Flash {
        /** A feed of liquid alone, which boils nowhere. */
        Flash LIQUID = new Flash() {
            @Override
            public Stage stage(Account feed) {
                return Stage.liquid(feed.moles().length);
            }

            @Override
            public Stage rises(Account store) {
                return Stage.liquid(store.moles().length);
            }

            @Override
            public double boiling(double[] liquid) {
                return Double.NaN;
            }
        };

        /** What one stage makes of {@code feed}. */
        Stage stage(Account feed);

        /** What leaves the sump's {@code store}, with its own heat at the bottoms' pressure, as vapour, and that vapour cooled in the condenser. */
        Stage rises(Account store);

        /** The energy, J, of {@code liquid} at its boiling point at the bottoms' pressure; NaN where it is not known. */
        double boiling(double[] liquid);
    }

    /**
     * A sump's store as a cycle leaves it.
     *
     * @param store     what stays: the liquid
     * @param rose      what left it, by the table's products; the bottoms' own is empty
     * @param condenser J into the column (0 or less) that condensed it
     */
    public record Settled(Account store, List<Account> rose, double condenser) {
        public Settled {
            rose = List.copyOf(rose);
        }
    }

    /**
     * The sump's {@code store} once a cycle's bottoms joined it: what a flash of its contents leaves as liquid. The trays judge what comes in, and the store it
     * joins can boil on it: water that a cold start left there under oil that comes at 588 K later stayed as steam in the bottoms, and the pump on them never took
     * its suction (batch 2026-12-25-amine-absorption). What boils off goes with the cycle's overhead to the condenser and passes no tray; what has no outlet there
     * stays. Moles and energy close by difference. Null where nothing rises, and for an absorber, whose sump stands under its own gas.
     */
    public static @Nullable Settled settle(SplitTable table, Account store, Flash flash) {
        int bottoms = table.product(Port.BOTTOMS, 0);
        if (bottoms < 0 || table.absorber() || !(store.total() > 0)) return null;
        var stage = flash.rises(store);
        var rose = new Account[table.products().size()];
        Arrays.fill(rose, Account.empty(table.axis().size()));
        overhead(table, stage, rose);
        double[] stays = store.moles();
        double energy = store.energy() - stage.cooled();
        boolean any = stage.cooled() > 0;
        for (var p : rose) {
            double[] n = p.moles();
            for (int i = 0; i < n.length; i++) stays[i] = Math.max(0, stays[i] - n[i]);
            energy -= p.energy();
            any |= p.total() > 0;
        }
        return any ? new Settled(new Account(stays, energy), List.of(rose), -stage.cooled()) : null;
    }

    /** Puts what {@code stage} sends over the top into {@code makes}, by the outlets the table names; whether condensed liquid goes back down for want of one. */
    private static boolean overhead(SplitTable table, Stage stage, Account[] makes) {
        int gas = table.product(Port.OFF_GAS, 0), distillate = table.product(Port.DISTILLATE, 0), boot = table.product(Port.SOUR_WATER, 0);
        var condensed = stage.liquid();
        if (boot >= 0) makes[boot] = stage.water();
        else condensed = condensed.plus(stage.water());
        if (gas >= 0) makes[gas] = stage.gas();
        if (distillate >= 0) makes[distillate] = condensed;
        return distillate < 0 && condensed.total() > 0;
    }

    /**
     * What a passing cycle needs beside a table that does not split its feed.
     *
     * @param held  mol each product's outlet holds; null: the rooms a cycle is given are all there is
     * @param whole mol of feed whose make fills an outlet's buffer. A table that splits nothing gives the gas no buffer, and one that splits another feed gives an
     *              outlet a buffer of that make, so a pass has the buffers of its own
     */
    public record Pass(Flash flash, @Nullable double[] held, double whole) {
        static final Pass LIQUID = new Pass(Flash.LIQUID, null, 0);

        /** The same with {@code share} of {@code each} product more in the outlets. */
        Pass with(double[] each, double share) {
            if (held == null) return this;
            double[] more = held.clone();
            for (int k = 0; k < more.length; k++) more[k] += share * each[k];
            return new Pass(flash, more, whole);
        }

        /** Mol the outlet {@code k} still takes, where a mol of feed gives it {@code made}: its {@code room} by the table, or by this pass where that is more. */
        double room(int k, double made, double room) {
            return Math.max(0, held == null ? room : Math.max(room, whole * made - held[k]));
        }
    }

    /**
     * The pass: a column whose table does not split what it is given runs as one stage, with its feed as available up to the set {@code demand}. The feed flashes
     * at the top's pressure with its own heat. Its liquid goes down; its vapour goes to the condenser, whose gas leaves by the gas outlet, its water by the
     * boot's, and what else condensed as the distillate. Side draws and pumparounds give nothing. So no gas goes down into a sump: before, all of the feed did,
     * and a start's water and hydrogen boiled in the bottoms pump's suction for as long as its store took to turn over (batch 2026-12-25-amine-absorption).
     *
     * <p>An outlet the table does not name hands its stream on: water without a boot joins the condensed liquid, condensed liquid without a distillate goes
     * down, and gas without an outlet goes down too. Condensate that goes down brings the light end back, so the bottoms then stand at no more than their boiling
     * point ({@link Flash#boiling}) and the condenser takes the rest.</p>
     *
     * <p>The reboiler goes on heating: the bottoms take its duty, as far as its utility has room, up to their boiling point. A sump that does not boil is a liquid
     * in a heater; its hot bottoms warm the feed through the plant's exchanger until the reboiler boils it. Live steam condenses into a sump of water and does the
     * same, before the reboiler; a sump of oil takes none.</p>
     *
     * <p>The feed is bounded by what is there, by the room of each outlet it makes something for, and by the condenser's water and air. Conditions:
     * {@link Condition#PASSING} with the trip's {@code text}, then FEED_SHORT, PRODUCT_FULL and COOLING_SHORT where they bound, and STEAM_SHORT, by rule B, of each set
     * steam that did not come. Moles and energy close by construction. Null where the table has no bottoms: the cycle holds.</p>
     */
    private static Step pass(SplitTable table, double seconds, List<Account> steam, double[] steamPerFeed, Account feed, double[] room, Rooms rooms, double demand, Pass pass, String text) {
        int bottoms = table.product(Port.BOTTOMS, 0);
        if (bottoms < 0) return null;
        int m = table.axis().size();
        var empty = Account.empty(m);
        double held = feed.total(), own = table.solvent() == null ? Double.NaN : table.solvent().boiling(), ratio = 0;
        if (!Double.isNaN(own)) for (int j = 0; j < steam.size(); j++) if (steam.get(j).total() > 0) ratio += steamPerFeed[j];
        // What all of the feed there is would give, by product; the bottoms last, by difference.
        var stage = held > 0 ? pass.flash.stage(feed) : Stage.liquid(m);
        var makes = new Account[table.products().size()];
        Arrays.fill(makes, empty);
        double cooled = stage.cooled();
        boolean returns = overhead(table, stage, makes);
        double[] down = feed.moles();
        double heat = feed.energy() - cooled, over = 0;
        for (var p : makes) {
            over += p.energy();
            double[] n = p.moles();
            for (int i = 0; i < m; i++) down[i] = Math.max(0, down[i] - n[i]);
            heat -= p.energy();
        }
        double sump = Arrays.stream(down).sum();
        if (returns) {
            double most = Double.isNaN(own) ? pass.flash.boiling(down) : own * held - over;
            if (heat > most) {
                cooled += heat - most;
                heat = most;
            }
        }
        // The share of the set feed each room lets through.
        double space = Double.POSITIVE_INFINITY;
        int fullest = -1;
        for (int k = 0; k < makes.length; k++) {
            double made = k == bottoms ? (held > 0 ? sump / held : 1) + ratio : held > 0 ? makes[k].total() / held : 0;
            double free = pass.room(k, made, room[k]);
            if (made > 0 && free / made < space) {
                space = free / made;
                fullest = k;
            }
        }
        double duty = held > 0 ? cooled * demand / held : 0, water = duty * table.waterShare(), solved = -table.condenserPerFeed();
        double wet = water > 0 ? Math.max(0, rooms.condenser()) / water : 1, air = duty > 0 && solved > 0 ? Math.max(0, rooms.airFeed()) * seconds * solved / duty : 1;
        double alpha = Math.min(Math.min(1, Math.min(wet, air)), Math.min(held, space) / demand);
        var conditions = new java.util.ArrayList<Condition.Active>(List.of(new Condition.Active(Condition.PASSING, text)));
        if (held < demand) conditions.add(new Condition.Active(Condition.FEED_SHORT, held / demand));
        if (space < demand && space < held) conditions.add(fullOutlet(table, fullest, space / demand));
        if (wet < 1) conditions.add(new Condition.Active(Condition.COOLING_SHORT, wet));
        if (air < 1) conditions.add(rooms.airUnpowered() ? new Condition.Active(Condition.NO_POWER, air, 0, "") : new Condition.Active(Condition.COOLING_SHORT, air));
        double share = held > 0 ? alpha * demand / held : 0;
        var taken = held > 0 ? feed.part(share) : empty;
        var products = new java.util.ArrayList<Account>();
        double[] rest = taken.moles();
        double out = 0;
        for (var p : makes) {
            var part = p.total() > 0 ? p.part(share) : empty;
            double[] n = part.moles();
            for (int i = 0; i < m; i++) rest[i] = Math.max(0, rest[i] - n[i]);
            out += part.energy();
            products.add(part);
        }
        double fed = taken.total(), condenser = -cooled * share;
        for (int j = 0; j < steam.size(); j++) if (steamPerFeed[j] * fed > steam.get(j).total()) conditions.add(new Condition.Active(Condition.STEAM_SHORT, 1, j, ""));
        var into = new java.util.ArrayList<Account>(java.util.Collections.nCopies(steam.size(), empty));
        var liquid = new Account(rest, taken.energy() + condenser - out);
        if (ratio > 0 && fed > 0) {
            for (int j = 0; j < into.size(); j++) if (steam.get(j).total() > 0) into.set(j, steam.get(j).part(Math.min(1, steamPerFeed[j] * fed / steam.get(j).total())));
            // As much of it as brings the sump to its boiling point: more would rise as vapour.
            double brings = live(own, into), wants = Math.max(0, own * fed - out - liquid.energy()), part = brings > wants ? wants / brings : 1;
            for (int j = 0; j < into.size(); j++) {
                if (part < 1) into.set(j, into.get(j).part(part));
                liquid = liquid.plus(into.get(j));
            }
        }
        double asked = Math.min(table.reboilerPerFeed() * fed, rooms.reboiler()), reboiler = 0;
        if (asked > 0 && liquid.total() > 0) {
            double most = Double.isNaN(own) ? pass.flash.boiling(liquid.moles()) : own * (fed + into.stream().mapToDouble(Account::total).sum()) - out;
            if (most > liquid.energy()) reboiler = Math.min(asked, most - liquid.energy());
        }
        products.set(bottoms, new Account(liquid.moles(), liquid.energy() + reboiler));
        return new Step(alpha, taken, into, products, reboiler, new double[table.pumparoundPerFeed().length], condenser, 0, conditions);
    }

    private static Condition.Active fullOutlet(SplitTable table, int index, double share) {
        var product = table.products().get(index);
        return new Condition.Active(Condition.PRODUCT_FULL, share, index, "", new SplitTable.PortIndex(product.port(), product.index()));
    }

    private static Step idle(SplitTable table, int steams, List<Condition.Active> conditions) {
        int m = table.axis().size();
        var empty = Account.empty(m);
        return new Step(0, empty, java.util.Collections.nCopies(steams, empty), java.util.Collections.nCopies(table.products().size(), empty), 0,
                new double[table.pumparoundPerFeed().length], 0, 0, conditions);
    }
}
