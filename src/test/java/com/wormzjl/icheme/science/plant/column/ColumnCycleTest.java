package com.wormzjl.icheme.science.plant.column;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.equipment.HeatSides;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The column cycle's conservation and short-input rules (batch 2026-10-28-column-operation, C4 and C6): every component
 * and the energy balance close exactly over a long run of drifting feed, an account is never drawn below empty, rule B
 * takes a short steam as it is, rule A cuts every input together, a full buffer cuts the throughput, and a closure that
 * would heat the overhead trips the column.
 */
class ColumnCycleTest {
    /** A light, a middle and a heavy component and water; products: off-gas, sour water, distillate, a draw, bottoms. */
    static final List<String> AXIS = List.of("Light", "Middle", "Heavy", SplitTable.WATER);

    static SplitTable table() {
        var products = List.of(
                new SplitTable.Product(Port.OFF_GAS, 0, new double[] {.6, .01, 0, .05}, 332, 250_000),
                new SplitTable.Product(Port.SOUR_WATER, 0, new double[] {0, 0, 0, .94}, 332, 260_000),
                new SplitTable.Product(Port.DISTILLATE, 0, new double[] {.39, .3, .001, .01}, 332, 400_000),
                new SplitTable.Product(Port.DRAW, 0, new double[] {.01, .6, .099, 0}, 480, 270_000),
                new SplitTable.Product(Port.BOTTOMS, 0, new double[] {0, .09, .9, 0}, 600, 280_000));
        var reference = new SplitTable.Reference(new double[] {.3, .4, .3, 0}, -1.4e5, 300, new double[] {.4}, 1, setpoints(), 330, new double[] {400});
        var provisional = new SplitTable(AXIS, products, 0, new double[] {-20_000}, -1, reference, new boolean[] {true, true, true, true});
        // The solved condenser duty: the one that closes the reference state's balance, as the solve's own does.
        double[][] split = provisional.split(new double[] {150, 200, 150, 200});
        double out = 0;
        for (int k = 0; k < split.length; k++) out += energy(provisional, k, split[k]);
        double condenser = (out - (-1.4e5 * 500 - 2.3e5 * 200) - (-20_000 * 500.0)) / 500;
        assertTrue(condenser < 0, "the test's condenser removes heat: " + condenser);
        return new SplitTable(AXIS, products, 0, new double[] {-20_000}, condenser, reference, new boolean[] {true, true, true, true});
    }

    static Setpoints setpoints() {
        return new Setpoints(100, 100, 332, 4, 0, new double[] {.4}, new double[] {.1}, new double[] {-20_000});
    }

    /** A product's energy: a linear model of its temperature, the same in every cycle. */
    static double energy(SplitTable table, int k, double[] moles) {
        double t = table.products().get(k).temperature();
        double e = 0;
        double[] cp = {60, 150, 400, 75};
        double[] h0 = {-1e5, -2e5, -4e5, -2.4e5};
        for (int i = 0; i < moles.length; i++) e += moles[i] * (h0[i] + cp[i] * (t - 298));
        return e;
    }

    @Test
    void everyComponentAndTheEnergyCloseOverAThousandCyclesOfDriftingFeed() {
        var table = table();
        var random = new Random(20261029);
        var feed = Account.empty(4);
        var steam = Account.empty(4);
        double[] in = new double[4], out = new double[4];
        double energyIn = 0, energyOut = 0, duties = 0;
        for (int cycle = 0; cycle < 1000; cycle++) {
            // What the inlet islands delivered since the last cycle: a feed of drifting composition and enthalpy, and steam.
            double[] arrived = new double[4];
            for (int i = 0; i < 3; i++) arrived[i] = 500 * (.35 + .05 * random.nextDouble());
            arrived[3] = random.nextDouble() < .1 ? 5 : 0;
            double arrivedEnergy = 0;
            for (double n : arrived) arrivedEnergy += n * (-1.4e5 + 1e3 * random.nextGaussian());
            feed = feed.plus(new Account(arrived, arrivedEnergy));
            double s = 150 + 100 * random.nextDouble();
            steam = steam.plus(new Account(new double[] {0, 0, 0, s}, -2.3e5 * s));
            double[] room = new double[table.products().size()];
            java.util.Arrays.fill(room, cycle % 97 == 0 ? 50 : 1e9);
            var step = ColumnCycle.step(table, setpoints(), 5, feed, List.of(steam), room, (k, n) -> energy(table, k, n), cycle % 3 == 0);
            assertFalse(step.tripped(), "cycle " + cycle);
            for (int i = 0; i < 4; i++) in[i] += step.feed().moles()[i] + step.steam().getFirst().moles()[i];
            energyIn += step.feed().energy() + step.steam().getFirst().energy();
            for (var p : step.products()) {
                for (int i = 0; i < 4; i++) out[i] += p.moles()[i];
                energyOut += p.energy();
            }
            duties += step.reboiler() + step.condenser() + java.util.Arrays.stream(step.pumparounds()).sum();
            for (int k = 0; k < room.length; k++) assertTrue(step.products().get(k).total() <= room[k] * (1 + 1e-12), "a full buffer is not overfilled");
            feed = feed.less(step.feed());
            steam = steam.less(step.steam().getFirst());
            for (double n : feed.moles()) assertTrue(n >= 0);
        }
        for (int i = 0; i < 4; i++) assertEquals(in[i], out[i], Math.max(in[i], 1) * 1e-12, AXIS.get(i) + " is conserved");
        assertEquals(energyIn + duties, energyOut, Math.abs(energyOut) * 1e-12, "the energy closes on the condenser");
    }

    @Test
    void ruleBTakesAShortSteamAsItIsAndRuleACutsEveryInputTogether() {
        var table = table();
        var feed = new Account(new double[] {300, 400, 300, 0}, -1.4e8);
        var steam = new Account(new double[] {0, 0, 0, 100}, -2.3e7); // 100 of the 200 the full rate wants
        double[] room = {1e9, 1e9, 1e9, 1e9, 1e9};
        var b = ColumnCycle.step(table, setpoints(), 5, feed, List.of(steam), room, (k, n) -> energy(table, k, n), false);
        assertEquals(500, b.feedMoles(), 1e-9, "rule B keeps the crude rate");
        assertEquals(100, b.steam().getFirst().total(), 1e-9, "and strips with what steam there is");
        assertEquals(Condition.STEAM_SHORT, bound(b));
        assertEquals("", b.binding().text(), "rule B: no rule A on the line");
        var a = ColumnCycle.step(table, setpoints(), 5, feed, List.of(steam), room, (k, n) -> energy(table, k, n), true);
        assertEquals(.5, a.alpha(), 1e-12, "rule A runs everything at the steam's share");
        assertEquals(Condition.STEAM_SHORT, bound(a));
        assertEquals(.5, a.binding().value(), 1e-12);
        assertEquals(Condition.RULE_A, a.binding().text(), "rule A on the line");
        assertEquals(250, a.feedMoles(), 1e-9);
        assertEquals(100, a.steam().getFirst().total(), 1e-9);
    }

    /** The condition that binds {@code step}, or null. */
    static Condition bound(ColumnCycle.Step step) {
        var b = step.binding();
        return b == null ? null : b.condition();
    }

    /**
     * The list holds every LIMIT that holds with the share of the set feed it allows, in the order the cycle weighs them;
     * the lowest binds, and alpha is its share (W1). A rule B steam shortage is listed and binds only where nothing else does.
     */
    @Test
    void theListHoldsEveryLimitAndTheLowestBinds() {
        var table = table();
        // Half the set feed; the bottoms with room for 0.8 of what that feed makes, so 0.4 of what the set feed makes (every
        // share is of the set demand, a finding of stage 1); the steam short of its ratio.
        var feed = new Account(new double[] {75, 100, 75, 0}, -.35e8);
        var steam = new Account(new double[] {0, 0, 0, 40}, -.92e7);
        double[] open = {1e9, 1e9, 1e9, 1e9, 1e9};
        double bottoms = ColumnCycle.step(table, setpoints(), 5, feed, List.of(steam), open, (k, n) -> energy(table, k, n), false).products().get(4).total();
        var full = ColumnCycle.step(table, setpoints(), 5, new Account(new double[] {300, 400, 300, 0}, -1.4e8), List.of(new Account(new double[] {0, 0, 0, 1000}, -2.3e8)),
                open, (k, n) -> energy(table, k, n), false);
        double[] room = {1e9, 1e9, 1e9, 1e9, .8 * bottoms};
        var step = ColumnCycle.step(table, setpoints(), 5, feed, List.of(steam), room, (k, n) -> energy(table, k, n), false);
        var kinds = step.conditions().stream().map(Condition.Active::condition).toList();
        assertEquals(List.of(Condition.FEED_SHORT, Condition.PRODUCT_FULL, Condition.STEAM_SHORT), kinds, step.conditions().toString());
        assertEquals(.5, step.conditions().get(0).value(), 1e-12, "the feed allows half");
        assertEquals(.4, step.conditions().get(1).value(), 1e-9, "the bottoms allows 0.4 of the set feed");
        assertEquals(4, step.conditions().get(1).index());
        assertEquals(1, step.conditions().get(2).value(), "rule B: the short steam cuts nothing");
        assertEquals(0, step.conditions().get(2).index());
        assertEquals(Condition.PRODUCT_FULL, bound(step), "the lowest binds");
        assertEquals(.4, step.alpha(), 1e-9);
        assertTrue(step.products().get(4).total() <= room[4] * (1 + 1e-12), "the bottoms is filled no further than its room");
        assertFalse(step.tripped());
        // A full take with nothing short lists nothing.
        assertEquals(List.of(), full.conditions());
        assertNull(full.binding());
    }

    @Test
    void aFullBufferCutsTheFeedAndAnEmptyFeedTakesNothing() {
        var table = table();
        var feed = new Account(new double[] {300, 400, 300, 0}, -1.4e8);
        var steam = new Account(new double[] {0, 0, 0, 1000}, -2.3e8);
        double[] room = {1e9, 1e9, 1e9, 1e9, 10};
        var step = ColumnCycle.step(table, setpoints(), 5, feed, List.of(steam), room, (k, n) -> energy(table, k, n), false);
        assertEquals(Condition.PRODUCT_FULL, bound(step));
        assertEquals(4, step.binding().index(), "the bottoms is the full product");
        assertEquals(new SplitTable.PortIndex(Port.BOTTOMS, 0), step.binding().outlet());
        assertEquals(10, step.products().get(4).total(), 1e-9, "the bottoms buffer is filled to its room");
        var none = ColumnCycle.step(table, setpoints(), 5, Account.empty(4), List.of(steam), room, (k, n) -> energy(table, k, n), false);
        assertEquals(0, none.feedMoles());
        assertEquals(0, none.steam().getFirst().total(), "no feed, no steam: steam is held per mole of feed");
    }

    /**
     * The condenser's room is its cooling water's (C6b): a water-cooled condenser's room bounds its whole duty, an air-then-water
     * condenser's only its trim's share (COOLER_MODEL_PLAN.md section 6), and an air cooler's water takes nothing to bound.
     */
    @Test
    void theCondensersRoomBoundsItsWatersShareOfTheDuty() {
        var whole = table();
        var trimmed = new SplitTable(whole.axis(), whole.products(), whole.reboilerPerFeed(), whole.pumparoundPerFeed(), whole.condenserPerFeed(), whole.reference(),
                whole.held(), .4 * whole.condenserPerFeed());
        var air = new SplitTable(whole.axis(), whole.products(), whole.reboilerPerFeed(), whole.pumparoundPerFeed(), whole.condenserPerFeed(), whole.reference(),
                whole.held(), 0);
        assertEquals(.4, trimmed.waterShare(), 1e-12);
        var feed = new Account(new double[] {300, 400, 300, 0}, -1.4e8);
        var steam = new Account(new double[] {0, 0, 0, 1000}, -2.3e8);
        double[] room = {1e9, 1e9, 1e9, 1e9, 1e9};
        // Room for a fifth of the cycle's whole duty.
        double condenserRoom = -.2 * whole.condenserPerFeed() * 500;
        var a = ColumnCycle.step(whole, setpoints(), 5, feed, List.of(steam), room, condenserRoom, (k, n) -> energy(whole, k, n), false);
        assertEquals(Condition.COOLING_SHORT, bound(a));
        assertEquals(.2, a.alpha(), 1e-12, "the whole duty in the water: a fifth of the feed");
        var b = ColumnCycle.step(trimmed, setpoints(), 5, feed, List.of(steam), room, condenserRoom, (k, n) -> energy(trimmed, k, n), false);
        assertEquals(Condition.COOLING_SHORT, bound(b));
        assertEquals(.5, b.alpha(), 1e-12, "the trim's 40 %: half the feed");
        var c = ColumnCycle.step(air, setpoints(), 5, feed, List.of(steam), room, condenserRoom, (k, n) -> energy(air, k, n), false);
        assertNull(bound(c));
        assertEquals(1, c.alpha(), 1e-12);
        assertThrows(IllegalArgumentException.class, () -> new SplitTable(whole.axis(), whole.products(), 0, whole.pumparoundPerFeed(), whole.condenserPerFeed(),
                whole.reference(), whole.held(), 2 * whole.condenserPerFeed()), "the water takes no more than the whole duty");
    }

    /**
     * W4, decision D1: each duty's utility room bounds that duty alone. The reboiler's heating room cuts the feed to its share
     * (HEATING_SHORT), a pumparound cooler's room to its share (PUMPAROUND_SHORT, with its index), the lowest share binds, and a
     * duty with no utility side (an unbounded room) takes the cycle exactly as before W4.
     */
    @Test
    void eachUtilitysRoomBoundsItsOwnDuty() {
        var whole = table();
        double reboiler = 30_000;
        // The same closure with a reboiler: the solved condenser removes the reboiler's heat too.
        var heated = new SplitTable(AXIS, whole.products(), reboiler, whole.pumparoundPerFeed(), whole.condenserPerFeed() - reboiler, whole.reference(), whole.held());
        var feed = new Account(new double[] {300, 400, 300, 0}, -1.4e8);
        var steam = new Account(new double[] {0, 0, 0, 1000}, -2.3e8);
        double[] room = {1e9, 1e9, 1e9, 1e9, 1e9};
        double demand = 100 * 5;
        ColumnCycle.ProductEnergy energy = (k, n) -> energy(heated, k, n);
        var a = ColumnCycle.step(heated, setpoints(), 5, feed, List.of(steam), room, ColumnCycle.Rooms.NONE.withReboiler(.25 * reboiler * demand), energy, false);
        assertEquals(Condition.HEATING_SHORT, bound(a));
        assertEquals(.25, a.alpha(), 1e-12, "a quarter of the reboiler's duty: a quarter of the feed");
        // L2 of batch 2026-11-17-column-cold-feed: a pumparound cooler's room caps its duty and cuts no feed (before L2 this
        // case was PUMPAROUND_SHORT binding at 0.4 of the feed; now the whole feed, 0.4 of the duty, a notice).
        var b = ColumnCycle.step(heated, setpoints(), 5, feed, List.of(steam), room, ColumnCycle.Rooms.NONE.withPumparounds(new double[] {.4 * 20_000 * demand}), energy, false);
        assertNull(bound(b), b.conditions().toString());
        assertEquals(1, b.alpha());
        var notice = Condition.find(b.conditions(), Condition.PUMPAROUND_SHORT);
        assertEquals(Condition.Rank.NOTICE, notice.condition().rank);
        assertEquals(0, notice.index(), "the first pumparound");
        assertEquals(.4, notice.value(), 1e-12, "the share of its duty taken");
        assertEquals(-.4 * 20_000 * demand, b.pumparounds()[0], 1e-6, "it books what its cooler takes");
        assertFalse(b.tripped());
        assertEquals(0, b.departure(), 1e-9, "the condenser takes what the pumparound left, as the trip expects");
        var both = ColumnCycle.Rooms.NONE.withReboiler(.6 * reboiler * demand).withPumparounds(new double[] {.4 * 20_000 * demand}).withCondenser(-.7 * heated.condenserPerFeed() * demand);
        var c = ColumnCycle.step(heated, setpoints(), 5, feed, List.of(steam), room, both, energy, false);
        assertEquals(Condition.HEATING_SHORT, bound(c), "the lowest share binds (before L2: the pumparound's 0.4)");
        assertEquals(.6, c.alpha(), 1e-12);
        assertEquals(2, c.conditions().stream().filter(x -> x.condition().rank == Condition.Rank.LIMIT).count(), "each short utility is listed: " + c.conditions());
        assertNotNull(Condition.find(c.conditions(), Condition.PUMPAROUND_SHORT), "the pumparound's notice beside them");
        var free = ColumnCycle.step(heated, setpoints(), 5, feed, List.of(steam), room, ColumnCycle.Rooms.NONE, energy, false);
        var before = ColumnCycle.step(heated, setpoints(), 5, feed, List.of(steam), room, energy, false);
        assertEquals(1, free.alpha());
        assertEquals(before.conditions(), free.conditions());
        assertArrayEquals(before.feed().moles(), free.feed().moles(), 0);
        assertEquals(before.condenser(), free.condenser(), 0, "no utility side: the cycle as before");
        // A table with no reboiler duty and no pumparounds: their rooms bound nothing.
        var plain = new SplitTable(AXIS, whole.products(), 0, new double[0], whole.condenserPerFeed() - 20_000, whole.reference(), whole.held());
        var d = ColumnCycle.step(plain, new Setpoints(100, 100, 332, 4, 0, new double[] {.4}, new double[] {.1}, new double[0]), 5, feed, List.of(steam), room,
                ColumnCycle.Rooms.NONE.withReboiler(0).withPumparounds(new double[] {0}), (k, n) -> energy(plain, k, n), false);
        assertNull(bound(d), "no duty, no limit: " + d.conditions());
    }

    /**
     * An air condenser (U2, COOLER_MODEL_PLAN.md section 8): the table's surface per feed at each fan step gives the least fan
     * speed a built face needs, still fans where natural draught holds, and the most feed full fans hold; a duty past full fans
     * limits the cycle as a cooling water shortage does. A table with no air, or a face not known, limits nothing.
     */
    @Test
    void anAirCondensersFaceBoundsItsFeedAndSetsItsFans() {
        var whole = table();
        double[] area = {100, 93.75, 87.5, 81.25, 75, 68.75, 62.5, 56.25, 50};
        var air = new SplitTable(whole.axis(), whole.products(), whole.reboilerPerFeed(), whole.pumparoundPerFeed(), whole.condenserPerFeed(), whole.reference(),
                whole.held(), 0, SplitTable.WATER_NEVER, area);
        assertEquals(0, air.fans(60, .5), "natural draught holds 120 m² per mol/s");
        assertEquals(.4, air.fans(40, .5), 1e-12);
        assertEquals(.45, air.fans(38.75, .5), 1e-12, "between the steps, linear in the surface");
        assertEquals(1, air.fans(20, .5), "short at full fans");
        assertEquals(.5, air.airFeed(25), 1e-12, "25 m² hold 0.5 mol/s at full fans");
        assertTrue(Double.isNaN(whole.fans(40, .5)) && whole.airFeed(40) == Double.POSITIVE_INFINITY, "no air, no fans and no bound");
        assertTrue(Double.isNaN(air.fans(0, .5)) && air.airFeed(0) == Double.POSITIVE_INFINITY, "a face not known bounds nothing");
        var feed = new Account(new double[] {300, 400, 300, 0}, -1.4e8);
        var steam = new Account(new double[] {0, 0, 0, 1000}, -2.3e8);
        double[] room = {1e9, 1e9, 1e9, 1e9, 1e9};
        // 100 mol/s set; a face of 2500 m² holds 50 mol/s at full fans.
        var step = ColumnCycle.step(air, setpoints(), 5, feed, List.of(steam), room, Double.POSITIVE_INFINITY, air.airFeed(2500), (k, n) -> energy(air, k, n), false);
        assertEquals(Condition.COOLING_SHORT, bound(step));
        assertEquals(.5, step.alpha(), 1e-12, "half the feed");
        var free = ColumnCycle.step(air, setpoints(), 5, feed, List.of(steam), room, Double.POSITIVE_INFINITY, air.airFeed(6000), (k, n) -> energy(air, k, n), false);
        assertNull(bound(free));
        assertEquals(1, free.alpha(), 1e-12);
        assertThrows(IllegalArgumentException.class, () -> new SplitTable(whole.axis(), whole.products(), 0, whole.pumparoundPerFeed(), whole.condenserPerFeed(),
                whole.reference(), whole.held(), 0, SplitTable.WATER_NEVER, new double[] {1, 2}), "one area a fan step");
        assertEquals(HeatSides.fanPower(40, 1) * .064, HeatSides.fanPower(40, .4), 1e-9, "the power by the cube of the speed");
    }

    /**
     * The motive steam of a steam ejector (batch 2026-12-22-test-world-vacuum-unit): it splits as the table's water does and
     * closes on the condenser, both duties alike; the feed takes the share the ejector has of its steam; a full sour water
     * account and a condenser short of water leave the feed what the steam leaves them, and no more steam than they hold.
     */
    @Test
    void anEjectorsSteamLeavesWithTheSourWaterAndItsShortageCutsTheFeed() {
        var table = table();
        var feed = new Account(new double[] {300, 400, 300, 0}, -1.4e8);
        var steam = List.of(new Account(new double[] {0, 0, 0, 1000}, -2.3e8));
        double[] room = {1e9, 1e9, 1e9, 1e9, 1e9};
        ColumnCycle.ProductEnergy energy = (k, n) -> energy(table, k, n);
        var motive = new Account(new double[] {0, 0, 0, 50}, -2.25e5 * 50);
        var plain = ColumnCycle.step(table, setpoints(), 5, feed, steam, room, ColumnCycle.Rooms.NONE, energy, false);
        var step = ColumnCycle.step(table, setpoints(), 5, feed, steam, room, ColumnCycle.Rooms.NONE, new ColumnCycle.Motive(motive, 1, ""), energy, false);
        assertNull(bound(step));
        assertEquals(plain.feedMoles(), step.feedMoles(), 0, "the steam costs the feed nothing");
        double made = 0, out = 0;
        for (int k = 0; k < step.products().size(); k++) {
            made += step.products().get(k).moles()[3] - plain.products().get(k).moles()[3];
            out += step.products().get(k).energy() - plain.products().get(k).energy();
        }
        assertEquals(50, made, 1e-9, "every mole leaves");
        assertEquals(47, step.products().get(1).moles()[3] - plain.products().get(1).moles()[3], 1e-9, "94 % of it with the sour water, as the table's water");
        assertEquals(out - motive.energy(), step.motiveDuty(), 1e-6);
        assertEquals(plain.condenser() + step.motiveDuty(), step.condenser(), 1e-6);
        assertEquals(plain.solvedCondenser() + step.motiveDuty(), step.solvedCondenser(), 1e-6);
        // Three tenths of its steam: three tenths of the feed, and every mole of the steam it has.
        var few = ColumnCycle.step(table, setpoints(), 5, feed, steam, room, ColumnCycle.Rooms.NONE, new ColumnCycle.Motive(motive.part(.3), .3, "need"), energy, false);
        assertEquals(Condition.MOTIVE_SHORT, bound(few));
        assertEquals(.3, few.alpha(), 1e-12);
        assertEquals(15, few.motive().total(), 1e-12);
        // Room for 23.5 mol of sour water: half the steam's, and no feed.
        var full = ColumnCycle.step(table, setpoints(), 5, feed, steam, new double[] {1e9, 23.5, 1e9, 1e9, 1e9}, ColumnCycle.Rooms.NONE, new ColumnCycle.Motive(motive, 1, ""), energy, false);
        assertEquals(Condition.PRODUCT_FULL, bound(full));
        assertEquals(0, full.feedMoles(), 1e-9);
        assertEquals(25, full.motive().total(), 1e-9);
        // A condenser with room for the steam and half the feed's duty.
        double half = -step.motiveDuty() - .5 * table.condenserPerFeed() * 500;
        var short_ = ColumnCycle.step(table, setpoints(), 5, feed, steam, room, ColumnCycle.Rooms.free(Double.POSITIVE_INFINITY).withCondenser(half), new ColumnCycle.Motive(motive, 1, ""), energy, false);
        assertEquals(Condition.COOLING_SHORT, bound(short_));
        assertEquals(.5, short_.alpha(), 1e-9);
    }

    /**
     * Where an outlet's booking difference goes (C1b, the owner's "divide by temperature"): a water-cooled condenser's water
     * takes every one, an air cooler's none, an air-then-water condenser's trim those offered below the 40 °C split.
     */
    @Test
    void aBookingDifferenceGoesToTheWaterBelowTheSplit() {
        var whole = table();
        var trimmed = new SplitTable(whole.axis(), whole.products(), whole.reboilerPerFeed(), whole.pumparoundPerFeed(), whole.condenserPerFeed(), whole.reference(),
                whole.held(), .4 * whole.condenserPerFeed(), HeatSides.AIR_SPLIT_TEMPERATURE);
        var air = new SplitTable(whole.axis(), whole.products(), whole.reboilerPerFeed(), whole.pumparoundPerFeed(), whole.condenserPerFeed(), whole.reference(),
                whole.held(), 0);
        double split = HeatSides.AIR_SPLIT_TEMPERATURE;
        for (double t : new double[] {280, split - .01, split, 573.15, Double.NaN}) {
            assertTrue(whole.waterTakes(t), "a water-cooled condenser's water takes every difference: " + t);
            assertFalse(air.waterTakes(t), "an air cooler's takes none: " + t);
            assertEquals(t < split, trimmed.waterTakes(t), "the trim takes those below the split: " + t);
        }
        assertEquals(SplitTable.WATER_ALWAYS, whole.waterBelow());
        assertEquals(SplitTable.WATER_NEVER, air.waterBelow());
        assertEquals(HeatSides.AIR_SPLIT_TEMPERATURE, new SplitTable(whole.axis(), whole.products(), 0, whole.pumparoundPerFeed(), whole.condenserPerFeed(),
                whole.reference(), whole.held(), .4 * whole.condenserPerFeed()).waterBelow(), "a share's table, before the temperature: the split");
        assertThrows(IllegalArgumentException.class, () -> new SplitTable(whole.axis(), whole.products(), 0, whole.pumparoundPerFeed(), whole.condenserPerFeed(),
                whole.reference(), whole.held(), whole.condenserPerFeed(), Double.POSITIVE_INFINITY));
    }

    /**
     * L1 of batch 2026-11-17-column-cold-feed: a feed far colder than the table's (the products would carry more energy than
     * the feed brings and the duties add: the condenser would heat the overhead) passes to the bottoms at its own moles and
     * energy, exactly; nothing else moves, no steam is taken, no duty owed. Before L1 the cycle tripped and took nothing.
     */
    @Test
    void aClosureThatWouldHeatTheOverheadPassesTheFeedToTheBottoms() {
        var table = table();
        var feed = new Account(new double[] {300, 400, 300, 0}, -1e10);
        var steam = new Account(new double[] {0, 0, 0, 1000}, -2.3e8);
        var step = ColumnCycle.step(table, setpoints(), 5, feed, List.of(steam), OPEN, (k, n) -> energy(table, k, n), false);
        assertFalse(step.tripped(), step.conditions().toString());
        assertTrue(step.passing());
        assertEquals(List.of(new Condition.Active(Condition.PASSING, "the condenser would heat the overhead")), step.conditions());
        assertNull(step.binding(), "nothing bounds the set feed");
        assertEquals(1, step.alpha());
        assertEquals(500, step.feedMoles(), 1e-12, "the set demand, 100 mol/s over 5 s");
        var bottoms = step.products().get(4);
        assertArrayEquals(step.feed().moles(), bottoms.moles(), 0, "every taken mole to the bottoms");
        assertEquals(step.feed().energy(), bottoms.energy(), 0, "at the feed's own energy");
        assertEquals(-1e10 / 2, bottoms.energy(), 0);
        for (int k = 0; k < 4; k++) assertEquals(0, step.products().get(k).total(), 0, "product " + k + " makes nothing");
        assertEquals(0, step.steam().getFirst().total(), 0, "no steam is taken");
        assertEquals(0, step.reboiler(), 0);
        assertEquals(0, step.condenser(), 0);
        assertEquals(0, step.solvedCondenser(), 0);
        assertArrayEquals(new double[] {0}, step.pumparounds(), 0);
        assertEquals(0, step.departure(), 0);
    }

    /** L1: a pass is bounded by the feed held and by the bottoms' room, as any cycle, and names them. */
    @Test
    void aPassIsBoundByTheFeedHeldAndTheBottomsRoom() {
        var table = table();
        double[] room = {1e9, 1e9, 1e9, 1e9, 200};
        var full = ColumnCycle.step(table, setpoints(), 5, new Account(new double[] {300, 400, 300, 0}, -1e10), List.of(STEAM), room, (k, n) -> energy(table, k, n), false);
        assertTrue(full.passing());
        assertEquals(Condition.PRODUCT_FULL, bound(full));
        assertEquals(4, full.binding().index());
        assertEquals(new SplitTable.PortIndex(Port.BOTTOMS, 0), full.binding().outlet());
        assertEquals(.4, full.alpha(), 1e-12);
        assertEquals(200, full.products().get(4).total(), 1e-9, "the bottoms filled to its room");
        assertEquals(full.feed().energy(), full.products().get(4).energy(), 0);
        var short40 = ColumnCycle.step(table, setpoints(), 5, new Account(new double[] {60, 80, 60, 0}, -2e9), List.of(STEAM), OPEN, (k, n) -> energy(table, k, n), false);
        assertTrue(short40.passing());
        assertEquals(Condition.FEED_SHORT, bound(short40));
        assertEquals(.4, short40.alpha(), 1e-12);
        assertEquals(200, short40.feedMoles(), 1e-9, "all the feed held");
        assertEquals(-2e9, short40.products().get(4).energy(), 0);
    }

    /**
     * A trip whose condenser would not heat (the closure departs from the solved one) passes the feed to the bottoms as a
     * heating trip does, refused state or not (owner, 2026-12-04, batch 2026-12-04-test-world-pump-control; it supersedes
     * L1's rule of 2026-11-17 that only a refused state passed such a trip and any other held, so the inlets shut while its
     * solve ran). A state that runs inside its table runs as before.
     */
    @Test
    void aTripThatWouldNotHeatPassesTheFeedToTheBottoms() {
        var table = table();
        var at = ColumnCycle.step(table, setpoints(), 5, FEED, List.of(STEAM), OPEN, (k, n) -> energy(table, k, n), false);
        double solved = at.solvedCondenser();
        // The half of the account the cycle takes colder by 0.7 of the solved duty than one that closes on it: the condenser
        // stands 70 % under the solved duty, still removing heat.
        assertEquals(1, at.alpha());
        double colder = FEED.energy() + 2 * (at.condenser() - solved) - 1.4 * Math.abs(solved);
        var feed = new Account(FEED.moles(), colder);
        var passes = ColumnCycle.step(table, setpoints(), 5, feed, List.of(STEAM), OPEN, ColumnCycle.Rooms.NONE, (k, n) -> energy(table, k, n), false);
        assertFalse(passes.tripped(), passes.conditions().toString());
        assertTrue(passes.passing(), passes.conditions().toString());
        assertTrue(Condition.find(passes.conditions(), Condition.PASSING).text().startsWith("the condenser duty departs"), passes.conditions().toString());
        assertEquals(500, passes.feedMoles(), 1e-12, "the set demand, 100 mol/s over 5 s");
        assertArrayEquals(passes.feed().moles(), passes.products().get(4).moles(), 0, "every taken mole to the bottoms");
        assertEquals(passes.feed().energy(), passes.products().get(4).energy(), 0, "at the feed's own energy");
        assertEquals(0, passes.steam().getFirst().total(), 0, "no steam is taken");
        assertEquals(0, passes.condenser(), 0);
        // A state that runs inside its table runs as before.
        var runs = ColumnCycle.step(table, setpoints(), 5, FEED, List.of(STEAM), OPEN, ColumnCycle.Rooms.NONE, (k, n) -> energy(table, k, n), false);
        assertFalse(runs.passing());
        assertEquals(at.condenser(), runs.condenser(), 0);
        assertEquals(at.conditions(), runs.conditions());
    }

    /** L1: a thousand cycles of a feed turning cold and hot close every component and the energy, passing and running. */
    @Test
    void aThousandCyclesOfAFeedTurningColdAndHotClose() {
        var table = table();
        var random = new Random(20261117);
        var feed = Account.empty(4);
        var steam = Account.empty(4);
        double[] in = new double[4], out = new double[4];
        double energyIn = 0, energyOut = 0, duties = 0;
        int passed = 0, ran = 0;
        for (int cycle = 0; cycle < 1000; cycle++) {
            double[] arrived = new double[4];
            // Less than the set demand: the account drains each cycle, so a hot spell runs from its second cycle.
            for (int i = 0; i < 3; i++) arrived[i] = 500 * (.3 + .02 * random.nextDouble());
            boolean cold = cycle / 50 % 2 == 1;
            double arrivedEnergy = 0;
            for (double n : arrived) arrivedEnergy += n * (cold ? -1e6 : -1.4e5 + 1e3 * random.nextGaussian());
            feed = feed.plus(new Account(arrived, arrivedEnergy));
            double s = 200;
            steam = steam.plus(new Account(new double[] {0, 0, 0, s}, -2.3e5 * s));
            double[] room = new double[table.products().size()];
            java.util.Arrays.fill(room, cycle % 89 == 0 ? 50 : 1e9);
            var step = ColumnCycle.step(table, setpoints(), 5, feed, List.of(steam), room, ColumnCycle.Rooms.NONE, (k, n) -> energy(table, k, n), cycle % 7 == 0);
            if (step.passing()) passed++;
            else if (!step.tripped() && step.feedMoles() > 0) ran++;
            for (int i = 0; i < 4; i++) in[i] += step.feed().moles()[i] + step.steam().getFirst().moles()[i];
            energyIn += step.feed().energy() + step.steam().getFirst().energy();
            for (var p : step.products()) {
                for (int i = 0; i < 4; i++) out[i] += p.moles()[i];
                energyOut += p.energy();
            }
            duties += step.reboiler() + step.condenser() + java.util.Arrays.stream(step.pumparounds()).sum();
            for (int k = 0; k < room.length; k++) assertTrue(step.products().get(k).total() <= room[k] * (1 + 1e-12), "a full buffer is not overfilled");
            feed = feed.less(step.feed());
            steam = steam.less(step.steam().getFirst());
            for (double n : feed.moles()) assertTrue(n >= 0);
        }
        assertTrue(passed > 100 && ran > 100, "the feed passed and the column ran: " + passed + ", " + ran);
        for (int i = 0; i < 4; i++) assertEquals(in[i], out[i], Math.max(in[i], 1) * 1e-12, AXIS.get(i) + " is conserved");
        assertEquals(energyIn + duties, energyOut, Math.abs(energyOut) * 1e-12, "the energy closes");
    }

    /**
     * L2 and L3 of batch 2026-11-17-column-cold-feed: a cooler with room for half its pumparound's duty books half and takes
     * the whole feed, the energy closing on the condenser; a cooler with no room books nothing and the trip does not fire
     * (the condenser takes what the pumparound left); with room for all of it the cycle is the one before L2, bit for bit;
     * and the booked duty leaving the table's by more than 5 % asks a PUMPAROUND solve.
     */
    @Test
    void aShortPumparoundBooksWhatItsCoolerTakesAndKeepsTheFeed() {
        var table = table();
        double demand = 500;
        ColumnCycle.ProductEnergy energy = (k, n) -> energy(table, k, n);
        var half = ColumnCycle.step(table, setpoints(), 5, FEED, List.of(STEAM), OPEN, ColumnCycle.Rooms.NONE.withPumparounds(new double[] {.5 * 20_000 * demand}), energy, false);
        assertEquals(1, half.alpha());
        assertEquals(500, half.feedMoles(), 1e-12);
        assertEquals(-.5 * 20_000 * demand, half.pumparounds()[0], 0, "half the duty");
        double in = half.feed().energy() + half.steam().getFirst().energy(), out = 0;
        for (var p : half.products()) out += p.energy();
        assertEquals(out, in + half.reboiler() + half.condenser() + half.pumparounds()[0], Math.abs(out) * 1e-12, "the energy closes on the condenser");
        assertEquals(table.condenserPerFeed() * demand - .5 * 20_000 * demand, half.solvedCondenser(), 1e-6, "the solved duty plus what the pumparound left");
        assertEquals(DriftBands.Trigger.PUMPAROUND, DriftBands.check(table, half, 500).orElseThrow().trigger(), "half the duty leaves the band");
        var none = ColumnCycle.step(table, setpoints(), 5, FEED, List.of(STEAM), OPEN, ColumnCycle.Rooms.NONE.withPumparounds(new double[] {0}), energy, false);
        assertFalse(none.tripped(), none.conditions().toString());
        assertEquals(0, none.pumparounds()[0], 0);
        assertEquals(0, Condition.find(none.conditions(), Condition.PUMPAROUND_SHORT).value(), 0);
        assertEquals(500, none.feedMoles(), 1e-12, "a pumparound with no cooling cuts no feed");
        assertTrue(Math.abs(none.condenser() - table.condenserPerFeed() * demand) > TRIP_DEPARTURE() * Math.abs(table.condenserPerFeed() * demand),
                "against the solved duty alone it would have tripped: " + none.condenser() + " J against " + table.condenserPerFeed() * demand + " J");
        // Room for all of it, or no cooler side at all: the cycle before L2, bit for bit.
        var before = ColumnCycle.step(table, setpoints(), 5, FEED, List.of(STEAM), OPEN, energy, false);
        for (var rooms : List.of(ColumnCycle.Rooms.NONE, ColumnCycle.Rooms.NONE.withPumparounds(new double[] {20_000 * demand}))) {
            var at = ColumnCycle.step(table, setpoints(), 5, FEED, List.of(STEAM), OPEN, rooms, energy, false);
            assertEquals(-20_000 * demand, at.pumparounds()[0], 0);
            assertEquals(before.pumparounds()[0], at.pumparounds()[0], 0);
            assertEquals(table.condenserPerFeed() * demand, at.solvedCondenser(), 0, "the table's solved duty, exactly");
            assertEquals(before.condenser(), at.condenser(), 0);
            assertEquals(List.of(), at.conditions());
            assertTrue(DriftBands.check(table.reference(), table.held(), at, 500).isEmpty(), "inside every band");
        }
    }

    /**
     * Package 6 of batch 2026-11-17-column-cold-feed: a table solved with its pumparound at a quarter of its set point (a
     * cold feed's capped solve) books past that duty at most 0.9 of its condenser duty, a NOTICE naming the column's heat;
     * the condenser keeps a tenth of its solved duty, nothing trips or passes, and the energy closes.
     */
    @Test
    void aPumparoundTakesOverAtMostNineTenthsOfTheCondenser() {
        var whole = table();
        // A pumparound set at 100 kJ/mol of feed, the table solved at a quarter of it: the condenser that closes the reference
        // state takes the rest.
        double demand = 500, set = -100_000, quarter = set / 4;
        var setpoints = new Setpoints(100, 100, 332, 4, 0, new double[] {.4}, new double[] {.1}, new double[] {set});
        double condenser = whole.condenserPerFeed() + (-20_000 - quarter);
        var capped = new SplitTable(AXIS, whole.products(), 0, new double[] {quarter}, condenser, whole.reference(), whole.held());
        ColumnCycle.ProductEnergy energy = (k, n) -> energy(capped, k, n);
        var step = ColumnCycle.step(capped, setpoints, 5, FEED, List.of(STEAM), OPEN, ColumnCycle.Rooms.NONE, energy, false);
        double allowed = ColumnCycle.PUMPAROUND_TAKEOVER * -condenser * demand, wanted = (quarter - set) * demand;
        assertTrue(allowed < wanted, "the take-over binds in this case: " + allowed + " J against " + wanted + " J");
        assertFalse(step.tripped(), step.conditions().toString());
        assertFalse(step.passing(), step.conditions().toString());
        assertEquals(500, step.feedMoles(), 1e-12, "the feed is kept");
        assertEquals(quarter * demand - allowed, step.pumparounds()[0], 1e-6, "the table's duty plus 0.9 of its condenser");
        assertEquals(.1 * condenser * demand, step.condenser(), Math.abs(condenser * demand) * 1e-9, "the overhead keeps a tenth");
        var notice = Condition.find(step.conditions(), Condition.PUMPAROUND_SHORT);
        assertNotNull(notice, step.conditions().toString());
        assertTrue(notice.text().contains("the column's heat"), notice.text());
        double in = step.feed().energy() + step.steam().getFirst().energy(), out = 0;
        for (var p : step.products()) out += p.energy();
        assertEquals(out, in + step.reboiler() + step.condenser() + step.pumparounds()[0], Math.abs(out) * 1e-12, "the energy closes on the condenser");
        assertEquals(DriftBands.Trigger.PUMPAROUND, DriftBands.check(capped, step, 500).orElseThrow().trigger(), "the booked duty asks a solve");
    }

    private static double TRIP_DEPARTURE() {
        return ColumnCycle.TRIP_DEPARTURE;
    }

    @Test
    void theDriftBandsAskForASolveOnlyOutsideThem() {
        var table = table();
        var ref = table.reference();
        double[] room = {1e9, 1e9, 1e9, 1e9, 1e9};
        var steam = new Account(new double[] {0, 0, 0, 1000}, -2.3e8);
        // At the reference: inside every band.
        var inside = ColumnCycle.step(table, setpoints(), 5, new Account(new double[] {150, 200, 150, 0}, ref.feedEnthalpy() * 500), List.of(steam), room,
                (k, n) -> energy(table, k, n), false);
        var crossing = DriftBands.check(table, inside, 500);
        assertTrue(crossing.isEmpty() || crossing.get().trigger() == DriftBands.Trigger.CLOSURE, String.valueOf(crossing));
        // 2 K of feed enthalpy at 300 J/mol K.
        var warm = ColumnCycle.step(table, setpoints(), 5, new Account(new double[] {150, 200, 150, 0}, (ref.feedEnthalpy() + 600) * 500), List.of(steam), room,
                (k, n) -> energy(table, k, n), false);
        assertEquals(DriftBands.Trigger.ENTHALPY, DriftBands.check(table, warm, 500).orElseThrow().trigger());
        var lighter = ColumnCycle.step(table, setpoints(), 5, new Account(new double[] {160, 200, 140, 0}, ref.feedEnthalpy() * 500), List.of(steam), room,
                (k, n) -> energy(table, k, n), false);
        assertEquals(DriftBands.Trigger.COMPOSITION, DriftBands.check(table, lighter, 500).orElseThrow().trigger());
    }

    /** The test table with its worst tray at {@code fraction} of flood at the design feed (100 mol/s), a liquid-limited tray 12. */
    static SplitTable flooding(double fraction) {
        return table().withFlood(new SplitTable.Flood(fraction / 100, 12, false, 2_000, 6_000));
    }

    static final Account FEED = new Account(new double[] {300, 400, 300, 0}, -1.4e8);
    static final Account STEAM = new Account(new double[] {0, 0, 0, 1000}, -2.3e8);
    static final double[] OPEN = {1e9, 1e9, 1e9, 1e9, 1e9};

    /** T1 (batch 2026-11-10-column-failure-modes, W3.1): a table at 80 % of flood at the design feed takes all of it and raises nothing. */
    @Test
    void aTableBelowFloodTakesItsSetFeed() {
        var table = flooding(.8);
        var step = ColumnCycle.step(table, setpoints(), 5, FEED, List.of(STEAM), OPEN, (k, n) -> energy(table, k, n), false);
        assertEquals(1, step.alpha(), 1e-12);
        assertEquals(List.of(), step.conditions(), "below 85 % of flood nothing is said");
    }

    /**
     * T2 (W3.1): the table's flood per feed raised by 1.34 (reflux 2 to 3) puts the worst tray at 107 % at the set feed: the
     * cycle takes 1/1.072 of it, FLOODING binds with its tray, the worst tray stands at its limit (HIGH_LOAD at 100 %), and
     * components and energy close. T9: this test fails with the flood cap removed.
     */
    @Test
    void aTablePastFloodCutsTheFeedToTheLimitAndCloses() {
        var table = flooding(.8 * 1.34);
        var step = ColumnCycle.step(table, setpoints(), 5, FEED, List.of(STEAM), OPEN, (k, n) -> energy(table, k, n), false);
        assertEquals(Condition.FLOODING, bound(step));
        assertEquals(1 / 1.072, step.alpha(), 1e-12);
        assertEquals(12, step.binding().index(), "the worst tray");
        assertEquals(1, table.flood().fraction(step.feedMoles() / 5), 1e-12, "the worst tray at its limit");
        var high = Condition.find(step.conditions(), Condition.HIGH_LOAD);
        assertNotNull(high, step.conditions().toString());
        assertEquals("tray 13 at 100 % of flood", high.text());
        double[] in = new double[4], out = new double[4];
        double energyOut = 0;
        for (int i = 0; i < 4; i++) in[i] = step.feed().moles()[i] + step.steam().getFirst().moles()[i];
        for (var p : step.products()) {
            for (int i = 0; i < 4; i++) out[i] += p.moles()[i];
            energyOut += p.energy();
        }
        for (int i = 0; i < 4; i++) assertEquals(in[i], out[i], Math.max(in[i], 1) * 1e-12, AXIS.get(i) + " is conserved");
        double energyIn = step.feed().energy() + step.steam().getFirst().energy() + step.reboiler() + step.condenser() + java.util.Arrays.stream(step.pumparounds()).sum();
        assertEquals(energyIn, energyOut, Math.abs(energyOut) * 1e-12, "the energy closes on the condenser");
    }

    /**
     * WP8 of batch 2026-11-16-fouling-corrosion (plan section 13.1): clean trays (capacity 1) leave the cycle as it was, bit for
     * bit, on a table past flood; trays at 80 % of their capacity flood at 80 % of the clean feed.
     */
    @Test
    void cleanTraysLeaveTheCycleExactlyAndFouledTraysFloodAt80PercentOfTheCleanFeed() {
        var past = flooding(.8 * 1.34);
        var before = ColumnCycle.step(past, setpoints(), 5, FEED, List.of(STEAM), OPEN, ColumnCycle.Rooms.NONE, (k, n) -> energy(past, k, n), false);
        var clean = ColumnCycle.step(past, setpoints(), 5, FEED, List.of(STEAM), OPEN, ColumnCycle.Rooms.NONE.withTrays(1), (k, n) -> energy(past, k, n), false);
        assertEquals(before.alpha(), clean.alpha(), 0);
        assertArrayEquals(before.feed().moles(), clean.feed().moles(), 0);
        assertEquals(before.feed().energy(), clean.feed().energy(), 0);
        for (int k = 0; k < before.products().size(); k++) {
            assertArrayEquals(before.products().get(k).moles(), clean.products().get(k).moles(), 0);
            assertEquals(before.products().get(k).energy(), clean.products().get(k).energy(), 0);
        }
        assertEquals(before.condenser(), clean.condenser(), 0);
        assertEquals(before.conditions(), clean.conditions());
        // At 90 % of flood the clean trays take the whole set feed; at 80 % of their capacity they flood: 0.8/0.9 of it.
        var table = flooding(.9);
        var whole = ColumnCycle.step(table, setpoints(), 5, FEED, List.of(STEAM), OPEN, ColumnCycle.Rooms.NONE, (k, n) -> energy(table, k, n), false);
        assertEquals(1, whole.alpha(), 0);
        assertNull(Condition.find(whole.conditions(), Condition.FLOODING));
        var fouled = ColumnCycle.step(table, setpoints(), 5, FEED, List.of(STEAM), OPEN, ColumnCycle.Rooms.NONE.withTrays(.8), (k, n) -> energy(table, k, n), false);
        assertEquals(Condition.FLOODING, bound(fouled));
        assertEquals(.8 / .9, fouled.alpha(), 1e-12, "the fouled trays' limit is 80 % of the clean one");
        assertEquals(.8, table.flood().fraction(fouled.feedMoles() / 5), 1e-12, "the worst tray at 80 % of its clean flood fraction");
        assertEquals(1, Condition.find(fouled.conditions(), Condition.HIGH_LOAD).value(), 1e-12, "and at its fouled limit");
    }

    /** T3 (W3.1): flooding and a short feed together: the lower share binds and names its condition; both are listed. */
    @Test
    void floodingAndAShortFeedTheLowerBinds() {
        var table = flooding(.8 * 1.34);
        // 90 % of the set feed: the feed's 0.9 is below the flood's 0.933.
        var short90 = ColumnCycle.step(table, setpoints(), 5, FEED.part(.9 * 500 / 1000), List.of(STEAM), OPEN, (k, n) -> energy(table, k, n), false);
        assertEquals(Condition.FEED_SHORT, bound(short90));
        assertEquals(.9, short90.alpha(), 1e-12);
        assertNotNull(Condition.find(short90.conditions(), Condition.FLOODING), "the flood is listed though it does not bind");
        // 97 %: the flood binds.
        var short97 = ColumnCycle.step(table, setpoints(), 5, FEED.part(.97 * 500 / 1000), List.of(STEAM), OPEN, (k, n) -> energy(table, k, n), false);
        assertEquals(Condition.FLOODING, bound(short97));
        assertEquals(1 / 1.072, short97.alpha(), 1e-12);
    }

    /**
     * A finding of stage 1 (W3 step 7a): an outlet's room is weighed against a full take at the set demand, not against the
     * feed the accounts hold. A short feed with a tight outlet cut by the outlet fills its buffer to its room and no further.
     */
    @Test
    void aShortFeedWithATightOutletFillsTheBufferToItsRoom() {
        var table = table();
        var half = FEED.part(.25);
        double made = ColumnCycle.step(table, setpoints(), 5, FEED, List.of(STEAM), OPEN, (k, n) -> energy(table, k, n), false).products().get(4).total();
        // The feed holds half the demand; the bottoms has room for 0.3 of what the set feed makes: the outlet binds...
        double[] room = {1e9, 1e9, 1e9, 1e9, .3 * made};
        var step = ColumnCycle.step(table, setpoints(), 5, half, List.of(STEAM), room, (k, n) -> energy(table, k, n), false);
        assertEquals(Condition.PRODUCT_FULL, bound(step), step.conditions().toString());
        assertEquals(.3, step.alpha(), 1e-9);
        assertEquals(room[4], step.products().get(4).total(), 1e-9 * room[4], "filled to its room");
        // ...and with room for 0.6, the feed's half binds and the buffer keeps its spare.
        room[4] = .6 * made;
        var fed = ColumnCycle.step(table, setpoints(), 5, half, List.of(STEAM), room, (k, n) -> energy(table, k, n), false);
        assertEquals(Condition.FEED_SHORT, bound(fed));
        assertTrue(fed.products().get(4).total() < room[4]);
    }

    @Test
    void theSplitAddsUpToTheTakenMolesExactly() {
        var table = table();
        var random = new Random(7);
        var rows = new ArrayList<double[]>();
        for (int n = 0; n < 200; n++) {
            double[] taken = new double[4];
            for (int i = 0; i < 4; i++) taken[i] = Math.exp(20 * random.nextDouble() - 10);
            double[][] split = table.split(taken);
            for (int i = 0; i < 4; i++) {
                double sum = 0;
                for (double[] p : split) sum += p[i];
                assertEquals(taken[i], sum, Math.ulp(taken[i]) * 8);
            }
            rows.add(taken);
        }
        assertEquals(200, rows.size());
    }

    // ---------------- an amine on the trays (package C6 of batch 2026-12-25-amine-absorption) ----------------

    private static final List<String> SOLVENT_AXIS = List.of("CarbonDioxide", "HydrogenSulfide", "Monoethanolamine", "MonoethanolamineCarbonDioxide",
            "MonoethanolamineHydrogenSulfide", SplitTable.WATER);
    private static final double BOILING = -40_000, FED = 500;

    /** A regenerator of a rich solvent at -45 kJ/mol, whose sump boils at {@link #BOILING}, with an idle condenser. */
    private static SplitTable regenerator(double reboiler) {
        var set = new Setpoints(100, 100, 390, 1, reboiler, new double[0], new double[0], new double[0]);
        var reference = new SplitTable.Reference(new double[] {0, 0, .06, .05, 0, .89}, -45_000, 80, new double[0], 1, set, 350, new double[0]);
        var products = List.of(new SplitTable.Product(Port.OFF_GAS, 0, new double[] {.6, .7, 0, 0, 0, .02}, 380, 2e5),
                new SplitTable.Product(Port.BOTTOMS, 0, new double[] {.4, .3, 1, 1, 1, .98}, 395, 2.1e5));
        boolean[] held = {true, false, true, true, false, true};
        return new SplitTable(SOLVENT_AXIS, products, reboiler, new double[0], 0, reference, held)
                .withSolvent(regenerated());
    }

    /** What the solve says of {@link #regenerator}'s water: 0.99 of the bottoms' carbon dioxide and 0.9 of its hydrogen sulfide bound, none of it an ion. */
    private static SplitTable.Solvent regenerated() {
        var trays = WaterTrays.on(SOLVENT_AXIS);
        double[] bound = trays.bonds().stream().mapToDouble(b -> SOLVENT_AXIS.get(b.gas()).equals("CarbonDioxide") ? .99 : .9).toArray();
        int ions = trays.ions().length;
        return new SplitTable.Solvent(trays, new double[][] {new double[2], bound}, new double[2][ions], new double[ions], new double[2][ions], com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER, 0, true, BOILING, false, null);
    }

    /** A product's moles per mole of feed are its make: a sour water's live steam is part of its bottoms, and an amine, which takes none, has the split of its feed to the bit. */
    @Test
    void theMakePerFeedCountsTheLiveSteam() {
        var amine = regenerator(6000);
        for (int k = 0; k < 2; k++) assertEquals(java.util.Arrays.stream(amine.split(amine.reference().feedFractions())[k]).sum(), amine.perFeed(k), 0);
        var axis = List.of("Ammonia", "HydrogenSulfide", SplitTable.WATER);
        var set = new Setpoints(560, 560, 358, 0, 0, new double[] {.1375}, new double[0], new double[0]);
        var reference = new SplitTable.Reference(new double[] {.005, .004, .991}, -280_000, 76, new double[] {.1375}, 1, set, 368, new double[] {407});
        var sour = new SplitTable(axis, List.of(new SplitTable.Product(Port.OFF_GAS, 0, new double[] {.98, .99, .004}, 358, 1.6e5), new SplitTable.Product(Port.BOTTOMS, 0, new double[] {.02, .01, .996}, 387, 1.7e5)),
                0, new double[0], -5000, reference, new boolean[] {true, true, true})
                .withSolvent(new SplitTable.Solvent(WaterTrays.on(axis), new double[2][0], new double[2][2], new double[2], new double[2][2], com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER, 0, false, -277_000, false, null));
        assertEquals(.02 * .005 + .01 * .004 + .996 * (.991 + .1375), sour.perFeed(1), 1e-12);
        assertEquals(1.1375, sour.perFeed(0) + sour.perFeed(1), 1e-12);
    }

    /** A stage that turns a tenth of the feed's light compound to gas, all of its water to water and a tenth of its middle one to condensate, taking {@code COOLED} J per mol of feed. */
    private static final double COOLED = 3000;

    private static ColumnCycle.Flash flash(double boiling) {
        return new ColumnCycle.Flash() {
            @Override
            public ColumnCycle.Stage stage(Account feed) {
                double[] n = feed.moles();
                double each = feed.energy() / feed.total();
                return new ColumnCycle.Stage(new Account(new double[] {.1 * n[0], 0, 0, 0}, .1 * n[0] * each), new Account(new double[] {0, 0, 0, n[3]}, n[3] * each),
                        new Account(new double[] {0, .1 * n[1], 0, 0}, .1 * n[1] * each), COOLED * feed.total());
            }

            @Override
            public ColumnCycle.Stage rises(Account store) {
                return stage(store);
            }

            @Override
            public double boiling(double[] liquid) {
                return boiling * java.util.Arrays.stream(liquid).sum();
            }
        };
    }

    private static ColumnCycle.Step passes(SplitTable table, Account feed, double[] room, ColumnCycle.Rooms rooms, double boiling) {
        var step = ColumnCycle.step(table, setpoints(), 5, feed, List.of(STEAM), java.util.Arrays.copyOf(room, table.products().size()), rooms, ColumnCycle.Motive.NONE, (k, n) -> energy(table, k, n), new ColumnCycle.Pass(flash(boiling), null, 0), false);
        assertTrue(step.passing(), step.conditions()::toString);
        double[] out = new double[4];
        double joule = 0;
        for (var p : step.products()) {
            for (int i = 0; i < 4; i++) out[i] += p.moles()[i];
            joule += p.energy();
        }
        double[] in = step.feed().moles();
        for (int i = 0; i < 4; i++) assertEquals(in[i], out[i], 1e-12 * Math.max(1, in[i]), AXIS.get(i));
        assertEquals(step.feed().energy() + step.condenser() + step.reboiler(), joule, 1e-12 * Math.abs(joule), "the energy closes on the condenser and the reboiler");
        assertTrue(step.condenser() <= 0 && step.reboiler() >= 0, "the condenser never heats");
        return step;
    }

    /** {@code table} without the outlets {@code gone}, whose shares go down. */
    private static SplitTable without(SplitTable table, Port... gone) {
        var out = new java.util.ArrayList<SplitTable.Product>();
        double[] lost = new double[AXIS.size()];
        for (var p : table.products()) {
            if (!List.of(gone).contains(p.port())) out.add(p);
            else for (int i = 0; i < lost.length; i++) lost[i] += p.recovery()[i];
        }
        for (int k = 0; k < out.size(); k++) {
            var p = out.get(k);
            if (p.port() != Port.BOTTOMS) continue;
            double[] row = p.recovery();
            for (int i = 0; i < lost.length; i++) row[i] += lost[i];
            out.set(k, new SplitTable.Product(p.port(), p.index(), row, p.temperature(), p.pressure()));
        }
        return new SplitTable(AXIS, out, table.reboilerPerFeed(), table.pumparoundPerFeed(), table.condenserPerFeed(), table.reference(), table.held());
    }

    /** A pass is one stage: gas to the gas outlet, water to the boot, condensed oil to the distillate, the liquid down with the heat the condenser left it, a side draw nothing. */
    @Test
    void aPassPartsItsFeedAsOneStage() {
        var table = table();
        var feed = new Account(new double[] {300, 400, 300, 20}, -1e10);
        var step = passes(table, feed, OPEN, ColumnCycle.Rooms.NONE, Double.NaN);
        double part = 500. / 1020;
        java.util.function.Function<Port, Account> of = port -> step.products().get(table.product(port, 0));
        assertArrayEquals(new double[] {30 * part, 0, 0, 0}, of.apply(Port.OFF_GAS).moles(), 1e-12);
        assertArrayEquals(new double[] {0, 0, 0, 20 * part}, of.apply(Port.SOUR_WATER).moles(), 1e-12);
        assertArrayEquals(new double[] {0, 40 * part, 0, 0}, of.apply(Port.DISTILLATE).moles(), 1e-12);
        assertArrayEquals(new double[] {270 * part, 360 * part, 300 * part, 0}, of.apply(Port.BOTTOMS).moles(), 1e-12);
        assertEquals(0, of.apply(Port.DRAW).total(), 0, "a side draw gives nothing");
        assertEquals(-COOLED * 500, step.condenser(), 1e-6);
        assertEquals(0, step.reboiler(), 0);
    }

    /** What boils out of a store goes where a pass's vapour goes, what has no outlet stays, and moles and energy close; a liquid alone and an absorber's sump are left as they are. */
    @Test
    void aStoreGivesWhatBoilsToTheOverhead() {
        var store = new Account(new double[] {3, 40, 900, 57}, -1e9);
        for (var table : List.of(table(), without(table(), Port.SOUR_WATER), without(table(), Port.SOUR_WATER, Port.DISTILLATE), without(table(), Port.OFF_GAS))) {
            var settled = ColumnCycle.settle(table, store, flash(0));
            double[] all = settled.store().moles();
            double joule = settled.store().energy();
            for (var p : settled.rose()) {
                for (int i = 0; i < 4; i++) all[i] += p.moles()[i];
                joule += p.energy();
            }
            assertArrayEquals(store.moles(), all, 1e-12);
            assertEquals(store.energy() + settled.condenser(), joule, 1e-6, "the condenser takes what the condensate lost");
            assertEquals(-COOLED * 1000, settled.condenser(), 1e-6);
            assertEquals(0, settled.rose().get(table.product(Port.BOTTOMS, 0)).total(), 0);
            boolean gas = table.product(Port.OFF_GAS, 0) >= 0, boot = table.product(Port.SOUR_WATER, 0) >= 0, distillate = table.product(Port.DISTILLATE, 0) >= 0;
            assertEquals(gas ? 2.7 : 3, settled.store().moles()[0], 1e-12, "gas without an outlet stays");
            assertEquals(boot || distillate ? 0 : 57, settled.store().moles()[3], 1e-12, "the water leaves by the boot, or with the condensate");
        }
        assertEquals(null, ColumnCycle.settle(table(), store, ColumnCycle.Flash.LIQUID));
        assertEquals(null, ColumnCycle.settle(table(), Account.empty(4), flash(0)));
    }

    /** Without a boot the water goes with the condensate; without a distillate either both go down, and the bottoms stand at no more than their boiling point, the condenser taking the rest. */
    @Test
    void aPassHandsOnWhatHasNoOutlet() {
        var feed = new Account(new double[] {300, 400, 300, 20}, -1e10);
        var dry = without(table(), Port.SOUR_WATER);
        var step = passes(dry, feed, OPEN, ColumnCycle.Rooms.NONE, Double.NaN);
        assertEquals(60. * 500 / 1020, step.products().get(dry.product(Port.DISTILLATE, 0)).total(), 1e-9, "the water joins the condensed oil");
        var reflux = without(table(), Port.SOUR_WATER, Port.DISTILLATE);
        double cooler = -1e10 / 1020 - 10_000;
        var down = passes(reflux, feed, OPEN, ColumnCycle.Rooms.NONE, cooler);
        var bottoms = down.products().get(reflux.product(Port.BOTTOMS, 0));
        assertEquals(990. * 500 / 1020, bottoms.total(), 1e-9, "all but the gas goes down");
        assertEquals(cooler, bottoms.energy() / bottoms.total(), 1e-6 * Math.abs(cooler), "at its boiling point");
        assertTrue(down.condenser() < -COOLED * 500, "the condenser takes the rest");
        // A liquid under its boiling point keeps its heat.
        var under = passes(reflux, feed, OPEN, ColumnCycle.Rooms.NONE, 0);
        assertEquals(-COOLED * 500, under.condenser(), 1e-6);
    }

    /** The condenser's water, its air and a full outlet each bound a passing feed. */
    @Test
    void aPassIsBoundByItsCondenserAndItsOutlets() {
        var table = table();
        var feed = new Account(new double[] {300, 400, 300, 20}, -1e10);
        var wet = new SplitTable(table.axis(), table.products(), 0, table.pumparoundPerFeed(), table.condenserPerFeed(), table.reference(), table.held(), table.condenserPerFeed());
        var water = passes(wet, feed, OPEN, ColumnCycle.Rooms.NONE.withCondenser(COOLED * 100), Double.NaN);
        assertEquals(.2, water.alpha(), 1e-12);
        assertEquals(Condition.COOLING_SHORT, bound(water));
        var air = passes(table, feed, OPEN, ColumnCycle.Rooms.free(10), Double.NaN);
        assertEquals(10 * 5 * -table.condenserPerFeed() / COOLED / 500, air.alpha(), 1e-9, "as much feed as makes the duty the air held");
        double[] room = OPEN.clone();
        room[table.product(Port.OFF_GAS, 0)] = 3;
        var full = passes(table, feed, room, ColumnCycle.Rooms.NONE, Double.NaN);
        assertEquals(3, full.products().get(table.product(Port.OFF_GAS, 0)).total(), 1e-9);
        assertEquals(Condition.PRODUCT_FULL, bound(full));
        assertEquals(new SplitTable.PortIndex(Port.OFF_GAS, 0), full.binding().outlet());
    }

    /** An outlet's buffer is of what the pass makes, not of the table's split: one the table gives none still lets the feed through, less what it holds. */
    @Test
    void aPassHasBuffersOfItsOwn() {
        var table = table();
        var feed = new Account(new double[] {300, 400, 300, 20}, -1e10);
        double[] room = OPEN.clone(), held = new double[room.length];
        int gas = table.product(Port.OFF_GAS, 0);
        room[gas] = .1;
        double made = 30. / 1020, whole = 12_000;
        for (double holds : new double[] {0, whole * made - 6, whole * made + 6}) {
            held[gas] = holds;
            var step = ColumnCycle.step(table, setpoints(), 5, feed, List.of(STEAM), room, ColumnCycle.Rooms.NONE, ColumnCycle.Motive.NONE, (k, n) -> energy(table, k, n),
                    new ColumnCycle.Pass(flash(Double.NaN), held, whole), false);
            assertTrue(step.passing());
            assertEquals(Math.max(.1, Math.min(500 * made, whole * made - holds)), step.products().get(gas).total(), 1e-9, "holding " + holds);
        }
    }

    /** Every column's reboiler heats its passing sump, up to the boiling point and no further than its utility gives. */
    @Test
    void aPassingOilTakesTheReboilersHeat() {
        var plain = table();
        var table = new SplitTable(plain.axis(), plain.products(), 6000, plain.pumparoundPerFeed(), plain.condenserPerFeed(), plain.reference(), plain.held());
        var feed = new Account(new double[] {300, 400, 300, 20}, -1e10);
        assertEquals(6000 * 500, passes(table, feed, OPEN, ColumnCycle.Rooms.NONE, 0).reboiler(), 1e-6);
        assertEquals(1000 * 500, passes(table, feed, OPEN, ColumnCycle.Rooms.NONE.withReboiler(1000 * 500), 0).reboiler(), 1e-6);
        var step = passes(table, feed, OPEN, ColumnCycle.Rooms.NONE, -1e7);
        var bottoms = step.products().get(table.product(Port.BOTTOMS, 0));
        assertTrue(step.reboiler() == 0 || Math.abs(bottoms.energy() / bottoms.total() + 1e7) < 1, "not past its boiling point");
    }

    /** A set steam that does not come is named beside the pass, as the stripping cycle names it, in every service; one that does is not. */
    @Test
    void aPassSaysWhichSteamDidNotCome() {
        var table = table();
        var cold = new Account(FEED.moles(), -1e10);
        var none = ColumnCycle.step(table, setpoints(), 5, cold, List.of(Account.empty(4)), OPEN, (k, n) -> energy(table, k, n), false);
        assertTrue(none.passing(), () -> none.conditions().toString());
        assertEquals(new Condition.Active(Condition.STEAM_SHORT, 1, 0, ""), Condition.find(none.conditions(), Condition.STEAM_SHORT));
        var there = ColumnCycle.step(table, setpoints(), 5, cold, List.of(STEAM), OPEN, (k, n) -> energy(table, k, n), false);
        assertTrue(there.passing());
        assertNull(Condition.find(there.conditions(), Condition.STEAM_SHORT));
    }

    private static ColumnCycle.Step regenerate(SplitTable table, double enthalpy, ColumnCycle.Rooms rooms) {
        double[] z = table.reference().feedFractions();
        for (int i = 0; i < z.length; i++) z[i] *= FED;
        double[] room = new double[table.products().size()];
        java.util.Arrays.fill(room, Double.MAX_VALUE);
        return ColumnCycle.step(table, table.reference().setpoints(), 5, new Account(z, enthalpy * FED), List.of(), room, rooms, (k, n) -> -30_000 * java.util.Arrays.stream(n).sum(), false);
    }

    /** The pass heats a solvent the reboiler cannot boil, up to its boiling point and no further than the utility gives. */
    @Test
    void aPassingSolventTakesTheReboilersHeatUpToItsBoilingPoint() {
        var table = regenerator(6000);
        // 47 kJ/mol under: 6 kJ/mol leave it 1 kJ/mol short of boiling, so nothing is stripped and all of the heat is in the bottoms.
        var cold = regenerate(table, -47_000, ColumnCycle.Rooms.NONE);
        assertTrue(cold.passing());
        assertEquals(6000 * FED, cold.reboiler(), 1e-6);
        assertEquals(-41_000 * FED, cold.products().get(1).energy(), 1e-6);
        assertEquals(0, cold.products().get(0).total(), 0);
        assertArrayEquals(cold.feed().moles(), cold.products().get(1).moles());
        assertEquals(0, cold.condenser(), 0);
        // A utility with room for a third of it.
        var short3 = regenerate(table, -47_000, new ColumnCycle.Rooms(Double.POSITIVE_INFINITY, 2000 * FED, new double[0], Double.POSITIVE_INFINITY));
        assertEquals(2000 * FED, short3.reboiler(), 1e-6);
        // At the limit the two sides meet: just under it the bottoms leave at the boiling point, just over it the column strips.
        var under = regenerate(table, -46_000 - 1e-6, ColumnCycle.Rooms.NONE);
        assertTrue(under.passing());
        assertEquals(BOILING * FED, under.products().get(1).energy(), 1e-2);
        assertFalse(regenerate(table, -46_000 + 1e-6, ColumnCycle.Rooms.NONE).passing());
        // A column that has no solved table passes every cycle, never past the boiling point.
        var none = SplitTable.unboiled(SOLVENT_AXIS, table.reference(), 6000, WaterTrays.on(SOLVENT_AXIS), com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER, new double[WaterTrays.on(SOLVENT_AXIS).ions().length], BOILING, 390, 1.9e5, 2.1e5);
        assertEquals(-41_000 * FED, regenerate(none, -47_000, ColumnCycle.Rooms.NONE).products().getFirst().energy(), 1e-6);
        var hot = regenerate(none, -42_000, ColumnCycle.Rooms.NONE);
        assertEquals(2000 * FED, hot.reboiler(), 1e-6);
        assertEquals(BOILING * FED, hot.products().getFirst().energy(), 1e-6);
    }

    /** The trip of a solvent's column weighs the condenser's departure on the reboiler's duty; the same column without a solvent on the condenser's own. */
    @Test
    void aSolventsTripReadsTheReboilersDutyAndAHydrocarbonsTheCondensers() {
        // Products at -36 kJ per mole of feed as split: with the reboiler's 6 kJ and a feed at -40.5 the condenser takes 1.5.
        var idle = regenerator(6000);
        double solved = -1500;
        java.util.function.Function<SplitTable.Solvent, SplitTable> on = s -> new SplitTable(SOLVENT_AXIS, idle.products(), 6000, new double[0], solved, idle.reference(), idle.held()).withSolvent(s);
        var amine = on.apply(idle.solvent().withIdle(false));
        for (double[] c : new double[][] {{-700, 0, 0}, {-800, 0, 1}, {-2900, 0, 1}, {-3100, 1, 1}}) {
            // The condenser duty is c[0] J per mole of feed past the solved one.
            java.util.function.BiFunction<SplitTable, Double, ColumnCycle.Step> run = (table, over) -> {
                double[] z = table.reference().feedFractions();
                for (int i = 0; i < z.length; i++) z[i] *= FED;
                double products = -36_000, feed = products - 6000 - (solved + over);
                double[] room = {Double.MAX_VALUE, Double.MAX_VALUE};
                double[][] made = table.split(z);
                double all = java.util.Arrays.stream(made).flatMapToDouble(java.util.Arrays::stream).sum();
                return ColumnCycle.step(table, table.reference().setpoints(), 5, new Account(z, feed * FED), List.of(), room, ColumnCycle.Rooms.NONE,
                        (k, n) -> products * FED * java.util.Arrays.stream(n).sum() / all, false);
            };
            var solvent = run.apply(amine, c[0]);
            assertEquals(c[1] > 0, solvent.passing(), "the solvent's column at " + c[0]);
            if (!solvent.passing()) assertEquals((solved + c[0]) * FED, solvent.condenser(), 1e-6 * FED);
            else assertTrue(solvent.conditions().getFirst().text().contains("52 % of the sump's heat"), solvent.conditions()::toString);
            var other = run.apply(on.apply(null), c[0]);
            assertEquals(c[2] > 0, other.passing(), "the hydrocarbon's at " + c[0]);
            if (other.passing()) assertTrue(other.conditions().getFirst().text().contains(String.format(java.util.Locale.ROOT, "departs %.0f %% from the solved one", 100 * -c[0] / 1500)),
                    other.conditions()::toString);
        }
    }

    @Test
    void anIdleCondenserClosesTheBalanceOnTheBottomsAndBindsTheGasItsLiquidHolds() {
        var table = regenerator(6000);
        for (double enthalpy : new double[] {-45_500, -45_000, -44_000}) {
            var step = regenerate(table, enthalpy, ColumnCycle.Rooms.NONE);
            assertFalse(step.passing());
            assertEquals(0, step.condenser(), 0);
            assertEquals((enthalpy + 6000) * FED, step.products().get(0).energy() + step.products().get(1).energy(), 1e-6);
            double[] gas = step.products().get(0).moles(), bottoms = step.products().get(1).moles();
            // 25 mol of bound gas arrive: 15 leave as gas, 9.9 stay bound and 0.1 dissolved; the amine they held is free.
            assertEquals(15, gas[0], 1e-9);
            assertEquals(9.9, bottoms[3], 1e-9);
            assertEquals(.1, bottoms[0], 1e-9);
            assertEquals(55 - 9.9, bottoms[2], 1e-9);
        }
    }
}
