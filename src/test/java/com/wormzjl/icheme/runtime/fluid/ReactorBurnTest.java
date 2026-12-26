package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.reactor.BedCycle;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.ReactorWorldClosureTest.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Oxygen in the reactor. Alone in nitrogen it burns the zones' coke and sulfide, the top zone first, at the oxygen's rate; carbon
 * dioxide and monoxide, water and sulfur dioxide made and the heat booked with the cycle. With hydrogen or oil in the intake it
 * burns those first, on the catalyst, and the bed works on at the heat that gave: nothing stops it. The unit closes in each.
 */
class ReactorBurnTest {
    /** Every supply of the rig recharged at {@code kelvin}, {@code oxygen} mole share in nitrogen ({@code hydrogen} share of hydrogen on the hydrogen supply). */
    private static void regenerationGas(Rig rig, double kelvin, double oxygen, double hydrogen) {
        var w = rig.w();
        int o2 = w.model.components().indexOf("Oxygen"), n2 = w.model.components().indexOf("Nitrogen"), h2 = w.model.components().indexOf("Hydrogen");
        assertTrue(o2 >= 0 && n2 >= 0, "the world's list has oxygen and nitrogen");
        for (var e : List.copyOf(w.registry.registrations().entrySet())) {
            var r = e.getValue();
            if (r.device().kind() != TopologyCompiler.Kind.GENERATOR) continue;
            var gas = new double[w.model.components().size()];
            gas[o2] = oxygen;
            boolean supply = r.device().position().x() == 4;
            gas[h2] = supply ? hydrogen : 0;
            gas[n2] = 1 - oxygen - gas[h2];
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(e.getKey(), new WorldTopologyLedger.Registration(r.device(),
                    r.spec().withCharge(kelvin, r.spec().pressure(), gas).withContents(java.util.Map.of()), r.revision() + 1))), w.ledger.nextIdentity(), null);
        }
    }

    private static Rig coked(double coke) {
        return coked(coke, coke);
    }

    /** The rig with its top zone at {@code top} coke and the others at {@code below}, every zone sulfided. */
    private static Rig coked(double top, double below) {
        var rig = rig(true, 150);
        var w = rig.w();
        var u = w.ledger.reactor(rig.id());
        var zones = new java.util.ArrayList<ReactorUnit.Zone>();
        for (int z = 0; z < u.zones().size(); z++)
            zones.add(new ReactorUnit.Zone(150, design(), new CatalystState(z == 0 ? top : below, 0, 0, 0, 0, 0, 1, 2000)));
        w.ledger.reactor(u.withZones(zones));
        return rig;
    }

    /** 1 mol % oxygen in nitrogen at 700 K: the top zone's coke burns first, the unit closes, the heat is released. */
    @Test
    void oxygenInNitrogenBurnsTheCokeDownTheBed() {
        var rig = coked(.12);
        var w = rig.w();
        regenerationGas(rig, 700, .01, 0);
        w.runTo(2000);
        var op = rig.cuts().operation();
        var shown = op.shown(rig.id());
        assertTrue(shown.conditions().contains(BedCycle.Condition.BURNING), "the bed burns: " + shown.notices());
        assertFalse(shown.conditions().contains(BedCycle.Condition.NOT_SULFIDED), "an oxidized bed asks no sulfiding: " + shown.conditions());
        // the burn's temperature is the gas arriving, as the inlet islands planned it
        assertEquals(700, rig.cuts().inletKelvin(rig.id(), ReactorCut.Nozzle.FEED), 5, "the feed nozzle's gas");
        assertEquals(700, rig.cuts().inletKelvin(rig.id(), ReactorCut.Nozzle.HYDROGEN), 5, "the hydrogen nozzle's gas");
        // its zones read their own temperatures: the first one's over the gas's by its burn, the second's inlet the first's outlet
        var read = shown.readings();
        System.out.println("REACTOR_BURN temperatures inlet " + java.util.Arrays.toString(read.zoneInletKelvin()) + " mean " + java.util.Arrays.toString(read.zoneMeanKelvin()) + " wells "
                + java.util.Arrays.toString(read.wellKelvin()) + " rise " + java.util.Arrays.toString(read.zoneRise()));
        assertEquals(700, read.zoneInletKelvin()[0], 5, "the first zone's inlet");
        assertTrue(read.zoneRise()[0] > 1, "it heats");
        assertEquals(read.zoneInletKelvin()[0] + read.zoneRise()[0], read.zoneInletKelvin()[1], 1e-9, "the second zone's inlet");
        assertEquals(read.zoneMeanKelvin()[0], read.wellKelvin()[0], 0, "a thermowell reads its zone");
        var before = w.ledger.reactor(rig.id()).zones();
        close(rig, 20, "burn");
        var after = w.ledger.reactor(rig.id()).zones();
        for (int z = 0; z < after.size(); z++)
            System.out.println("REACTOR_BURN zone " + (z + 1) + " coke " + before.get(z).state().coke() + " -> " + after.get(z).state().coke()
                    + " sulfided " + before.get(z).state().sulfided() + " -> " + after.get(z).state().sulfided() + " kg " + before.get(z).catalystKilograms() + " -> "
                    + after.get(z).catalystKilograms() + " sintered " + after.get(z).state().sintered());
        assertTrue(after.get(0).state().coke() < before.get(0).state().coke(), "the top zone's coke burns");
        // the mass is the oxide's: the coke, the sulfur and the oxygen are the state's
        assertEquals(150, after.get(0).catalystKilograms(), 0, "its mass does not move");
        assertTrue(after.get(1).state().coke() >= after.get(0).state().coke() - 1e-15, "the front moves down: the lower zone holds at least as much coke");
        int co2 = w.model.components().indexOf("CarbonDioxide"), so2 = w.model.components().indexOf("SulfurDioxide");
        assertTrue(totals(op).made()[co2] > 0, "the coke's carbon dioxide is made of the coke, which the oil laid");
        assertTrue(totals(op).made()[so2] > 0, "sulfur dioxide made");
        assertTrue(totals(op).heat() > 0, "the burn releases heat");
        // As the burn starts, the oxygen the effluent's account held empties: its line's planned share of it overshoots by
        // rounding once, booked as a mint (the totals above close). Bounded, not 0 as on a steady composition.
        assertTrue(w.held.isEmpty(), "no hold: " + w.held);
        assertEquals(0, rig.cuts().overdrawn(), "no account overdrawn");
        assertEquals(0, rig.cuts().ahead(), "no composition read ahead of a booking");
        assertTrue(rig.cuts().clamped() <= 1e-9 * rig.booked().grossMoles, "the clamp is rounding: " + rig.cuts().clamped() + " mol of " + rig.booked().grossMoles);
    }

    /** 3 mol % oxygen burns the coke past the catalyst's limit: the excursion is named, as a table's is, and the zone sinters. */
    @Test
    void aBurnPastTheCatalystsLimitIsAnExcursion() {
        var rig = coked(.12);
        var w = rig.w();
        regenerationGas(rig, 700, .03, 0);
        w.runTo(2000);
        var shown = rig.cuts().operation().shown(rig.id());
        double limit = com.wormzjl.icheme.science.catalyst.Pellet.of(design(), EventPathWorld.CATALOG.catalysts()).limitKelvin();
        double hottest = 0;
        for (double k : shown.readings().zoneMeanKelvin()) hottest = Math.max(hottest, k);
        System.out.println("REACTOR_BURN excursion: the hottest zone at " + hottest + " K over a limit of " + limit + " K " + shown.notices());
        assertTrue(hottest > limit, "the burn runs hot: " + hottest);
        assertTrue(shown.table().contains(com.wormzjl.icheme.science.reactor.BedTable.Notice.EXCURSION), "named: " + shown.table());
        assertTrue(w.ledger.reactor(rig.id()).zones().stream().anyMatch(z -> z.state().sintered() > 0), "and a zone sinters");
    }

    /** A bed that converted and then burns is another catalyst: the table solved on it goes, and oil that comes back waits for one. */
    @Test
    void aBurnDropsTheTable() {
        var rig = rig(true, 150);
        var w = rig.w();
        var op = rig.cuts().operation();
        w.runTo(3000);
        assertNotNull(op.table(rig.id()));
        // the oil's line is shut: what it holds would meet the oxygen for as long as it washes out
        ReactorWorldClosureTest.shut(rig, -2);
        regenerationGas(rig, 700, .01, 0);
        for (int k = 0; k < 60 && !op.shown(rig.id()).conditions().contains(BedCycle.Condition.BURNING); k++) w.runTo(w.ledger.onlineTick() + ReactorOperation.CYCLE_TICKS);
        assertTrue(op.shown(rig.id()).conditions().contains(BedCycle.Condition.BURNING), "it burns: " + op.shown(rig.id()).notices());
        assertNull(op.table(rig.id()), "the table is gone");
        assertEquals(0, op.pending(rig.id()), "and none is in flight");
        assertNull(w.ledger.reactor(rig.id()).state().inForce(), "and from the saved state");
    }

    /** A cold bed does not light off: at 450 K the carbon's surface steps are 1e-13 of their rate at 700 K, and the coke stays. */
    @Test
    void aColdBedDoesNotLightOff() {
        var rig = coked(.12);
        var w = rig.w();
        regenerationGas(rig, 450, .01, 0);
        w.runTo(2000);
        long from = w.ledger.onlineTick();
        w.runTo(from + 10L * ReactorOperation.CYCLE_TICKS);
        var zones = w.ledger.reactor(rig.id()).zones();
        // the surface steps' tail: 4.6e-18 of their prefactor at 450 K, a few micromoles of carbon of the zone's 1,275 mol
        for (var z : zones) assertEquals(.12, z.state().coke(), 1e-7, "no coke burns cold");
        assertFalse(rig.cuts().operation().shown(rig.id()).conditions().contains(BedCycle.Condition.BURNING), "nothing burns");
    }

    /**
     * A sulfided zone holding no coke above a coked one: its sulfide takes the oxygen first (a sulfide burns at once, as
     * spent sulfided catalyst self-heats in air), the share the oxygen reaches, and the zone below waits for what is left.
     */
    @Test
    void aSulfideWithNoCokeTakesTheOxygenFirst() {
        var rig = coked(0, .12);
        var w = rig.w();
        regenerationGas(rig, 700, .01, 0);
        w.runTo(2000);
        var before = w.ledger.reactor(rig.id()).zones();
        close(rig, 10, "sulfide burn");
        var after = w.ledger.reactor(rig.id()).zones();
        System.out.println("REACTOR_BURN sulfide top " + before.get(0).state().sulfided() + " -> " + after.get(0).state().sulfided()
                + " below coke " + before.get(1).state().coke() + " -> " + after.get(1).state().coke());
        assertTrue(after.get(0).state().sulfided() < before.get(0).state().sulfided(), "the top zone's sulfide burns");
        assertTrue(after.get(0).state().sulfided() > 0 || after.get(1).state().coke() <= before.get(1).state().coke(), "the zone below gets what is left");
        int so2 = w.model.components().indexOf("SulfurDioxide");
        assertTrue(totals(rig.cuts().operation()).made()[so2] > 0, "sulfur dioxide made");
    }

    /**
     * A top zone burnt to its end (a trace of coke and sulfide) over a coked one: the top zone reaches coke 0 and sulfided 0
     * and is the burnt catalyst (its chelated preparation standard again), the interned design; the oxygen it
     * leaves burns the zone below; no effluent component is clamped (the cycle that ends a zone's coke takes no more oxygen than the gas holds).
     */
    @Test
    void aZoneBurnsToItsEnd() {
        var rig = rig(true, 150);
        var w = rig.w();
        var u = w.ledger.reactor(rig.id());
        var zones = new java.util.ArrayList<ReactorUnit.Zone>();
        var d = design();
        var chelated = CatalystDesigns.intern(new CatalystDesign(d.name(), d.form(), d.sizeMetres(), d.lengthRatio(), d.support(), d.poreVolume(), d.poreDiameterMetres(),
                d.macroporeShare(), d.loadings(), d.additives(), CatalystDesign.Preparation.CHELATED, d.zeolite(), d.delivery(), d.texture()));
        for (int z = 0; z < u.zones().size(); z++)
            zones.add(new ReactorUnit.Zone(150, z == 0 ? chelated : design(), z == 0 ? new CatalystState(5e-5, 0, 0, 0, 0, 0, 1e-3, 2000) : new CatalystState(.12, 0, 0, 0, 0, 0, 1, 2000)));
        w.ledger.reactor(u.withZones(zones));
        regenerationGas(rig, 700, .01, 0);
        w.runTo(2000);
        var before = w.ledger.reactor(rig.id()).zones();
        close(rig, 20, "to its end");
        var after = w.ledger.reactor(rig.id()).zones();
        System.out.println("REACTOR_BURN end top coke " + after.get(0).state().coke() + " sulfided " + after.get(0).state().sulfided() + " preparation "
                + after.get(0).design().preparation() + " below coke " + before.get(1).state().coke() + " -> " + after.get(1).state().coke());
        assertEquals(0, after.get(0).state().coke(), "the top zone's coke is gone");
        assertEquals(0, after.get(0).state().sulfided(), "its sulfide is gone");
        assertEquals(com.wormzjl.icheme.science.catalyst.CatalystDesign.Preparation.STANDARD, after.get(0).design().preparation(), "the burnt catalyst is standard");
        assertSame(CatalystDesigns.intern(after.get(0).design()), after.get(0).design(), "the shared design");
        assertTrue(after.get(1).state().coke() < before.get(1).state().coke(), "the oxygen left burns the zone below");
        assertEquals(0, totals(rig.cuts().operation()).negative(), "no effluent component clamped at 0");
    }

    /** {@code kg} of compound {@code id} added to the quench account, whose distributor takes nothing (its set 0). */
    private static void inQuenchAccount(Rig rig, String id, double kg) {
        var w = rig.w();
        var u = w.ledger.reactor(rig.id());
        var h = u.held(ReactorCut.Nozzle.QUENCH);
        var moles = h.account().moles();
        int i = w.model.components().indexOf(id);
        moles[i] += kg / w.model.molecularWeights()[i];
        w.ledger.reactor(u.with(ReactorCut.Nozzle.QUENCH, new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(moles, h.account().energy()), h.solids(), h.tags())));
    }

    /** The rig's facts with the quench set at 0. */
    private static FluidDeviceSpec.Reactor noQuench() {
        var x = facts(true, 150);
        return x.withSets(x.outletSet(), new double[]{0});
    }

    /**
     * What stays in the quench account with its sets at 0 is not in the intake: hydrogen left there does not refuse
     * a burn, and oxygen left there does not stop the conversion.
     */
    @Test
    void whatTheQuenchAccountKeepsIsNoIntake() {
        var burn = rig(noQuench(), 150);
        var w = burn.w();
        w.ledger.reactor(w.ledger.reactor(burn.id()).withZones(Collections.nCopies(2, new ReactorUnit.Zone(150, design(), new CatalystState(.12, 0, 0, 0, 0, 0, 1, 2000)))));
        inQuenchAccount(burn, "Hydrogen", .01);
        regenerationGas(burn, 700, .01, 0);
        w.runTo(2000);
        var shown = burn.cuts().operation().shown(burn.id());
        assertTrue(shown.conditions().contains(BedCycle.Condition.BURNING), "the bed burns beside hydrogen that stays in the quench account: " + shown.notices());

        var oil = rig(noQuench(), 150);
        inQuenchAccount(oil, "Oxygen", .01);
        oil.w().runTo(3000);
        shown = oil.cuts().operation().shown(oil.id());
        assertTrue(shown.converting(), "the bed converts beside oxygen that stays in the quench account: " + shown.notices());
        assertEquals(0, shown.quenchKilogramsPerSecond()[0], 0, "the quench is shut");
    }

    /**
     * A bed whose metals stand reduced (a strip's), with no coke and no sulfide, in burn gas: it takes the oxygen its
     * oxides hold (Mo + 1.5 O2, Co + 0.5 O2) and nothing else is made.
     */
    @Test
    void aReducedZoneTakesItsOxygen() {
        var rig = rig(facts(true, 2), 2);
        var w = rig.w();
        w.ledger.reactor(w.ledger.reactor(rig.id()).withZones(Collections.nCopies(2, new ReactorUnit.Zone(2, design(), CatalystState.fresh(0).withMetals(0, 1)))));
        regenerationGas(rig, 700, .01, 0);
        close(rig, 60, "reduced burn");
        var op = rig.cuts().operation();
        for (var zone : w.ledger.reactor(rig.id()).zones()) assertEquals(0, zone.state().reduced(), 0, "the oxide again: " + op.shown(rig.id()).notices());
        var held = com.wormzjl.icheme.science.catalyst.Wear.sulfurByRole(design(), EventPathWorld.CATALOG.catalysts());
        double oxygen = 4 * (.75 * held.base() + .5 * held.promoter()) / com.wormzjl.icheme.science.catalyst.Wear.SULFUR;
        var made = totals(op).made();
        int o2 = w.model.components().indexOf("Oxygen"), so2 = w.model.components().indexOf("SulfurDioxide");
        System.out.println("REACTOR_BURN reduced: oxygen taken " + -made[o2] + " mol of " + oxygen + ", heat " + totals(op).heat() + " J");
        assertEquals(oxygen, -made[o2], 1e-9 * oxygen, "the oxides' oxygen");
        assertEquals(0, made[so2], 0, "no sulfur");
        assertTrue(totals(op).heat() > 0, "heat released");
    }

    /** The oxygen's burn in a recycled burn gas: its carbon monoxide first, then the coke. */
    @Test
    void carbonMonoxideBurnsBeforeTheCoke() {
        var rig = coked(.12);
        var w = rig.w();
        for (int[] at : new int[][]{{-4, 0}, {4, 0}, {0, 2}}) supply(rig, at[0], at[1], 700, java.util.Map.of("Oxygen", .01, "CarbonMonoxide", .01));
        w.runTo(2000);
        double before = w.ledger.reactor(rig.id()).zones().get(0).state().coke();
        close(rig, 10, "carbon monoxide");
        var shown = rig.cuts().operation().shown(rig.id());
        assertTrue(shown.conditions().contains(BedCycle.Condition.BURNING), "the bed burns in a gas that carries carbon monoxide: " + shown.notices());
        assertTrue(w.ledger.reactor(rig.id()).zones().get(0).state().coke() < before, "its coke burns in what oxygen is left");
    }

    /** A trace of oxygen in the hydrogen turns to water on the catalyst while the bed converts: nobody notices. */
    @Test
    void aTraceOfOxygenTurnsToWater() {
        var rig = rig(true, 150);
        supply(rig, 4, 0, 623.15, java.util.Map.of("Hydrogen", 1 - 1.5e-4, "Oxygen", 1.5e-4));
        rig.w().runTo(3000);
        close(rig, 10, "a trace of oxygen");
        var op = rig.cuts().operation();
        var ids = rig.w().model.components();
        double[] made = totals(op).made();
        assertTrue(op.shown(rig.id()).converting(), "the bed converts: " + op.shown(rig.id()).notices());
        assertFalse(op.shown(rig.id()).conditions().contains(BedCycle.Condition.OXYGEN_BURNS), "a trace heats it by under 1 K");
        assertTrue(made[ids.indexOf("Oxygen")] < 0, "the oxygen is taken");
        double groups = totals(op).consumed().get("acid") / rig.w().model.tagModel().tags().stream().filter(t -> t.id().equals("acid")).findFirst().orElseThrow().molarMass();
        // the acids counted as taken include the trace the bed's coke keeps with its oil (6e-8 of the water measured)
        assertEquals(-2 * made[ids.indexOf("Oxygen")] + 2 * groups, made[ids.indexOf("Water")], 1e-6 * made[ids.indexOf("Water")], "two waters each, and two of each acid group");
        assertTrue(rig.w().ledger.reactor(rig.id()).held(ReactorCut.Nozzle.EFFLUENT).account().moles()[ids.indexOf("Oxygen")] < 1e-9, "none leaves");
        sound(rig, "a trace of oxygen");
    }

    /** 1 % by volume of oxygen in the hydrogen: the bed goes on converting, its inlet hotter by the hydrogen it burns (about 15 K under this oil), and says so. */
    @Test
    void oxygenInTheHydrogenHeatsTheInletAndTheBedConverts() {
        var clean = rig(true, 150);
        clean.w().runTo(3000);
        var rig = rig(true, 150);
        supply(rig, 4, 0, 623.15, java.util.Map.of("Hydrogen", .99, "Oxygen", .01));
        rig.w().runTo(3000);
        close(rig, 10, "oxygen in the hydrogen");
        var shown = rig.cuts().operation().shown(rig.id());
        double cold = clean.cuts().operation().shown(clean.id()).readings().zoneInletKelvin()[0], hot = shown.readings().zoneInletKelvin()[0];
        System.out.println("REACTOR_OXYGEN 1 % in the hydrogen: inlet " + cold + " -> " + hot + " K, " + shown.notices());
        assertTrue(shown.converting(), "the bed converts: " + shown.notices());
        assertTrue(shown.conditions().contains(BedCycle.Condition.OXYGEN_BURNS), "and says what heats it: " + shown.conditions());
        assertEquals(15, hot - cold, 5, "the hydrogen's heat of combustion");
        sound(rig, "oxygen in the hydrogen");
    }

    /** Hydrogen enough beside the oxygen on a coked bed: the hydrogen burns, the coke stays, and the thermowells read the heat. */
    @Test
    void theHydrogenBurnsBeforeTheCoke() {
        var rig = coked(.12);
        var w = rig.w();
        regenerationGas(rig, 700, .01, .9);
        w.runTo(2000);
        close(rig, 10, "hydrogen before coke");
        var shown = rig.cuts().operation().shown(rig.id());
        System.out.println("REACTOR_OXYGEN beside hydrogen on coke: " + java.util.Arrays.toString(shown.readings().zoneInletKelvin()) + " " + shown.notices());
        assertFalse(shown.conditions().contains(BedCycle.Condition.BURNING), "the coke does not burn: " + shown.notices());
        assertTrue(shown.conditions().contains(BedCycle.Condition.OXYGEN_BURNS), "the hydrogen does: " + shown.conditions());
        assertEquals(.12, w.ledger.reactor(rig.id()).zones().get(0).state().coke(), 1e-15, "the coke stays");
        assertTrue(shown.readings().zoneInletKelvin()[0] > 800, "1 % of oxygen heats the gas by about 160 K");
    }

    /**
     * Air where the hydrogen should come (0.1 kg/s beside 0.2 kg/s of oil): the oil burns as far as the oxygen goes, to carbon
     * dioxide, water and sulfur dioxide, the unit closes and no island holds.
     */
    @Test
    void airInTheHydrogenLineBurnsTheOil() {
        var rig = rig(true, 150);
        supply(rig, 4, 0, 623.15, java.util.Map.of("Oxygen", .21));
        flow(rig, 2, .1);
        rig.w().runTo(3000);
        close(rig, 20, "air for hydrogen");
        var op = rig.cuts().operation();
        var ids = rig.w().model.components();
        double[] made = totals(op).made();
        var shown = op.shown(rig.id());
        System.out.println("REACTOR_OXYGEN air for hydrogen: " + (shown.readings() == null ? "no readings" : java.util.Arrays.toString(shown.readings().zoneInletKelvin())) + " " + shown.notices() + " " + shown.conditions());
        for (String id : List.of("CarbonDioxide", "Water", "SulfurDioxide")) assertTrue(made[ids.indexOf(id)] > 0, id + " made");
        assertTrue(made[ids.indexOf(rig.cut())] < 0, "of the oil");
        assertTrue(rig.w().held.isEmpty(), "no hold: " + rig.w().held);
    }

    /** Air in the quench line: it burns the bed's hydrogen at the bed's foot. */
    @Test
    void airInTheQuenchLineBurnsTheHydrogen() {
        var rig = rig(true, 150);
        supply(rig, 0, 2, 323.15, java.util.Map.of("Oxygen", .21));
        rig.w().runTo(3000);
        close(rig, 10, "air for quench");
        var op = rig.cuts().operation();
        var ids = rig.w().model.components();
        double[] made = totals(op).made();
        assertTrue(op.shown(rig.id()).converting(), "the bed converts: " + op.shown(rig.id()).notices());
        assertTrue(made[ids.indexOf("Oxygen")] < 0 && made[ids.indexOf("Water")] > 0, "the oxygen burns hydrogen");
        assertTrue(rig.w().held.isEmpty(), "no hold: " + rig.w().held);
    }
}
