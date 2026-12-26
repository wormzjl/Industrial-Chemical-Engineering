package com.wormzjl.icheme.science.flowsheet;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.fluid.network.SoluteExchange;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.plant.column.TopSplit;
import com.wormzjl.icheme.science.solute.SpeciationPlan;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A sheet speciates and a crude states its salt (batch 2026-11-16-solute-reaction-system, WP8b; plan 7.4, 8.3, D13, D15): a
 * crude's salt and hydrolysable chloride stand on its cuts by their holdup weights at their targets; a drum or a kettle with free water runs
 * the world's law ({@link SoluteExchange#speciate}) before its phases split; the column's top splits its acid and base gases
 * on the sour water ({@link TopSplit}); every entry, the mass and the energy close.
 */
final class SheetSpeciationTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String NETWORK = CATALOG.presets().network().packageId();
    private static final FluidThermodynamics MODEL = FluidThermodynamics.forNetwork(CATALOG, NETWORK);
    private static final List<String> AXIS = MODEL.components();
    private static final TagModel TAGS = MODEL.tagModel();
    private static final SpeciationPlan PLAN = TAGS.speciation();
    private static final FlowThermo THERMO = new FlowThermo(MODEL, CATALOG, NETWORK, () -> {
    });
    private static final V3ColumnInput BASE = com.wormzjl.icheme.science.column.v3.V3ColumnPresets.input(CATALOG.presets().column(CATALOG.presets().network().defaultColumnPreset()), CATALOG);
    private static final double FEED_TRAY = BASE.topPressurePascal() + (BASE.feedStageNumber() - 1) * BASE.stagePressureDropPascal();
    private static final double CLOSE = 1e-12;
    private static final int WATER = AXIS.size() - 1;
    private static final Flowsheet.Crude PLAIN = new Flowsheet.Crude("medium_crude", Map.of());
    /** A drum at 320 K and 3 bar: free water stands with the oil. */
    private static final String COLD_DRUM = "{\"pressure_mode\":\"set\",\"pressure\":3e5,\"heat\":\"temperature\",\"temperature\":320}";

    private static final class Sheet {
        private final List<Flowsheet.Unit> units = new ArrayList<>();
        private final List<Flowsheet.Stream> streams = new ArrayList<>();

        Sheet unit(String id, String type, Params params) {
            units.add(new Flowsheet.Unit(id, type, id, 0, 0, params));
            return this;
        }

        Sheet unit(String id, String type, String settings) {
            return unit(id, type, new Params(JsonParser.parseString(settings).getAsJsonObject()));
        }

        Sheet feed(String id, String unit, String port, Flowsheet.Feed feed) {
            streams.add(new Flowsheet.Stream(id, id, null, new Flowsheet.End(unit, port), feed));
            return this;
        }

        Sheet line(String id, String from, String fromPort, String to, String toPort) {
            streams.add(new Flowsheet.Stream(id, id, new Flowsheet.End(from, fromPort), new Flowsheet.End(to, toPort), null));
            return this;
        }

        Sheet product(String id, String from, String port) {
            streams.add(new Flowsheet.Stream(id, id, new Flowsheet.End(from, port), null, null));
            return this;
        }

        FlowsheetRun run() {
            return FlowsheetRuns.run(new Flowsheet(new Flowsheet.Basis(NETWORK, "test", AXIS), units, streams, FlowsheetSolver.Settings.DEFAULT), CATALOG, () -> {
            });
        }
    }

    /** The medium crude at {@code temperature} and {@code pressure} with {@code crude} (null: none) and {@code extra} mol/s by compound. */
    private static Flowsheet.Feed feed(double temperature, double pressure, Flowsheet.Crude crude, Map<String, Double> extra) {
        var ids = BASE.componentBasis().componentIds();
        var amounts = new LinkedHashMap<String, Double>();
        double[] flows = BASE.feedComponentMolarFlowsMolPerSecond();
        for (int i = 0; i < flows.length; i++) if (flows[i] > 0) amounts.put(ids.get(i), flows[i]);
        for (var e : extra.entrySet()) amounts.merge(e.getKey(), e.getValue(), Double::sum);
        return new Flowsheet.Feed(temperature, pressure, amounts, List.of(), new com.google.gson.JsonObject(), crude);
    }

    private static FlowsheetRun steady(FlowsheetRun run) {
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        return run;
    }

    private static int tag(String id) {
        for (int t = 0; t < TAGS.tagCount(); t++) if (TAGS.tags().get(t).id().equals(id)) return t;
        throw new AssertionError("no tag " + id);
    }

    private static int place(String id) {
        int c = AXIS.indexOf(id);
        assertTrue(c >= 0, id + " on the axis");
        return c;
    }

    private static int entry(String compound) {
        int k = place(compound);
        for (int e = 0; e < PLAN.entries().size(); e++) if (PLAN.entries().get(e).compound() == k) return e;
        throw new AssertionError("no speciation entry for " + compound);
    }

    private static double tagTotal(FlowStream stream, int t) {
        return stream.empty() || stream.tags() == null ? 0 : stream.tags().total(t);
    }

    /** Entry {@code e}'s total over {@code streams}, mol: its compound plus its tag over the tag's molar mass. */
    private static double entryTotal(FlowsheetRun run, int e, List<String> streams) {
        var entry = PLAN.entries().get(e);
        double sum = 0;
        for (var id : streams) {
            var s = run.streams().get(id);
            if (s.empty()) continue;
            sum += s.amountsView()[entry.compound()] + tagTotal(s, entry.tag()) / entry.molarMass();
        }
        return sum;
    }

    private static double oilMass(double[] moles) {
        double oil = 0;
        for (int c = 0; c < moles.length; c++) if (c != WATER) oil += moles[c] * TAGS.molarMassAt(c);
        return oil;
    }

    // ---- 1. a crude's targets --------------------------------------------------------------------------------------------

    /**
     * 10 PTB of salt (1.731e-3 kg of Cl per m³ per PTB, over the dry crude's density at 288.15 K and 1 atm) and 3 wppm of
     * hydrolysable chloride: both stand at one content on every cut the feed holds (none on the light ends or the water), the
     * whole feed's value per kg of oil is the target, and both leave the cold drum with the oil.
     */
    @Test void aCrudeStatesItsSaltAndHydrolysableChlorideOnItsCutsByTheirHoldupWeights() {
        var dry = feed(288.15, 101325, null, Map.of());
        var moles = new double[AXIS.size()];
        for (var e : dry.amounts().entrySet()) moles[place(e.getKey())] += e.getValue();
        var standard = THERMO.atTemperature(288.15, 101325, moles, SolidInventory.EMPTY).state();
        double density = MODEL.phaseMass(standard, FluidThermodynamics.OIL) / standard.slotVolume(standard.slot(FluidThermodynamics.OIL));
        double salt = 10 * 1.731e-3 / density, hydrolysable = 3e-6;
        System.out.printf(Locale.ROOT, "WP8b crude targets: dry crude %.2f kg/m3 at 288.15 K; 10 PTB = %.6g kg Cl per kg of oil; hydrolysable chloride %.3g kg/kg%n", density, salt, hydrolysable);
        var crude = new Flowsheet.Crude("medium_crude", Map.of(), new com.google.gson.JsonObject(), Map.of("salt", salt, "hydrolysable_chloride", hydrolysable));
        var run = steady(new Sheet().unit("D", "drum", COLD_DRUM).feed("feed", "D", "in", feed(320, 3e5, crude, Map.of("Water", 50.0)))
                .product("gas", "D", "gas").product("oil", "D", "oil").product("water", "D", "water").run());
        var in = run.streams().get("feed");
        double oil = oilMass(in.amountsView());
        for (var target : List.of(Map.entry("salt", salt), Map.entry("hydrolysable_chloride", hydrolysable))) {
            int t = tag(target.getKey());
            int carriers = 0, cuts = 0, at = -1;
            double content = Double.NaN;
            for (int c = 0; c < AXIS.size(); c++) {
                boolean cut = !Double.isNaN(TAGS.cutLowerKelvinAt(c)) && in.amountsView()[c] > 0;
                if (cut) cuts++;
                if (in.tags().get(t, c) == 0) continue;
                carriers++; at = c;
                assertTrue(cut, target.getKey() + " only on a cut, not on " + AXIS.get(c));
                // The holdup weight: the content per kg stands in the ratio of each cut's weight.
                double here = in.tags().get(t, c) / (in.amountsView()[c] * TAGS.molarMassAt(c) * TAGS.holdupAt(c));
                if (Double.isNaN(content)) content = here;
                assertEquals(content, here, 1e-12 * content, target.getKey() + ": one content per kg and weight on every cut, " + AXIS.get(c));
            }
            assertEquals(cuts, carriers, target.getKey() + " on every cut the feed holds");
            assertEquals(target.getValue(), in.tags().total(t) / oil, CLOSE * target.getValue(), target.getKey() + ": the whole feed's value is the target");
            // It leaves with the oil, but for what rides a light cut dissolved in the water (a dissolved tag goes with its
            // carrier's liquid, each liquid outlet by its moles): that counts with the water, and is under 1e-5 of the tag.
            double withOil = tagTotal(run.streams().get("oil"), t), onWaterCuts = 0;
            var water = run.streams().get("water");
            if (!water.empty() && water.tags() != null) for (int c = 0; c < WATER; c++) onWaterCuts += water.tags().get(t, c);
            assertEquals(in.tags().total(t), withOil + onWaterCuts, 1e-9 * in.tags().total(t), target.getKey() + " leaves with the oil and the cuts the water dissolved");
            assertTrue(onWaterCuts < 1e-5 * in.tags().total(t), target.getKey() + ": the share on the water's cuts is " + onWaterCuts / in.tags().total(t));
            System.out.printf(Locale.ROOT, "WP8b %s on %d cuts (%.6g kg/kg each, the heaviest %s): %.6g kg/s fed, %.6g by the oil, %.3g by the water (%.3g on its dissolved cuts, %.3g of the fed)%n", target.getKey(), carriers, content, AXIS.get(at), in.tags().total(t), withOil, tagTotal(water, t), onWaterCuts, onWaterCuts / in.tags().total(t));
        }
    }

    /** A target for a tag with a profile (sulfur takes a factor) refuses the feed by the tag's name. */
    @Test void aTargetForATagWithAProfileRefusesTheFeed() {
        var crude = new Flowsheet.Crude("mine", Map.of(), new com.google.gson.JsonObject(), Map.of("sulfur", .01));
        var run = drum(crude, COLD_DRUM, Map.of()).run();
        assertEquals(FlowsheetRun.Status.FAILED, run.status());
        var refusal = run.reports().values().stream().flatMap(report -> report.notes().stream()).filter(note -> note.key().equals("crude.tag")).findFirst()
                .or(() -> run.log().stream().filter(note -> note.key().equals("crude.tag")).findFirst());
        assertTrue(refusal.isPresent(), () -> "log " + run.log());
        assertEquals(List.of("sulfur"), refusal.get().arguments());
    }

    // ---- 2. a sheet's drum and kettle ----------------------------------------------------------------------------------------

    private static final List<String> DRUM_OUT = List.of("gas", "oil", "water");

    private static Sheet drum(Flowsheet.Crude crude, String settings, Map<String, Double> extra) {
        return new Sheet().unit("D", "drum", settings).feed("feed", "D", "in", feed(320, 3e5, crude, extra))
                .product("gas", "D", "gas").product("oil", "D", "oil").product("water", "D", "water");
    }

    /**
     * The unit's mass and energy over {@code in} and {@code out} with what its reports (its own and its parts', {@code unit/...})
     * book, printed; the mass to {@link #CLOSE}.
     */
    private static void balances(FlowsheetRun run, String unit, List<String> in, List<String> out, String where) {
        var report = new Report();
        for (var e : run.reports().entrySet())
            if (e.getKey().equals(unit) || e.getKey().startsWith(unit + "/")) {
                var r = e.getValue();
                report.enters(r.massIn(), r.enthalpyIn());
                report.leaves(r.massOut(), r.enthalpyOut());
                report.duty(r.duty());
            }
        double massIn = report.massIn(), massOut = report.massOut(), heatIn = report.enthalpyIn() + report.duty(), heatOut = report.enthalpyOut(), scale = 0;
        for (var id : in) { massIn += run.streams().get(id).mass(); heatIn += run.streams().get(id).enthalpy(); scale += Math.abs(run.streams().get(id).enthalpy()); }
        for (var id : out) { massOut += run.streams().get(id).mass(); heatOut += run.streams().get(id).enthalpy(); scale += Math.abs(run.streams().get(id).enthalpy()); }
        System.out.printf(Locale.ROOT, "WP8b %s: mass %.9g in, %.9g out (%.3g kg/s booked as ions); energy gap %.3g W of %.3g W (%.3g W booked)%n", where, massIn, massOut,
                report.massOut() - report.massIn(), heatIn - heatOut, scale, report.enthalpyOut() - report.enthalpyIn());
        assertEquals(massIn, massOut, CLOSE * massIn, where + ": mass");
        assertEquals(heatIn, heatOut, 1e-9 * scale, where + ": energy");
    }

    /**
     * Medium crude, 50 mol/s of water and 0.07 mol/s of hydrogen chloride as a compound in a drum at 320 K and 3 bar: the
     * chloride leaves as ions on the water outlet's water carrier, the molecular rest with the phases; the entry closes; the pH
     * is the world's law on the same held state; the drum's mass and energy close with what it books.
     */
    @Test void aDrumSpeciatesItsFreeWaterBeforeItsPhasesSplit() {
        var run = steady(drum(PLAIN, COLD_DRUM, Map.of("Water", 50.0, "HydrogenChloride", .07)).run());
        int hcl = entry("HydrogenChloride"), chloride = PLAN.entries().get(hcl).tag(), k = PLAN.entries().get(hcl).compound();
        double all = 0;
        for (var id : DRUM_OUT) all += tagTotal(run.streams().get(id), chloride);
        var water = run.streams().get("water");
        assertTrue(all > 0, "chloride made");
        System.out.printf(Locale.ROOT, "WP8b drum: chloride %.6g kg/s, %.6f by the water, %.3g by the oil's dissolved water; water mol/s gas %.4g, oil %.4g, water %.4g; HCl molecular gas %.4g, oil %.4g, water %.4g mol/s of %.4g fed%n",
                all, water.tags().get(chloride, WATER) / all, tagTotal(run.streams().get("oil"), chloride) / all,
                run.streams().get("gas").amountsView()[WATER], run.streams().get("oil").amountsView()[WATER], water.amountsView()[WATER], run.streams().get("gas").amountsView()[k],
                run.streams().get("oil").amountsView()[k], water.amountsView()[k], run.streams().get("feed").amountsView()[k]);
        assertEquals(water.tags().total(chloride), water.tags().get(chloride, WATER), 0, "the ions on the water carrier");
        // The network's rule (PhaseSplit, WP6 P3a): the ions ride the free water, so the water outlet takes all of them and the
        // water the oil phase holds dissolved none. Moved pin: before WP6 P3a they went with all the liquid water, and the
        // oil's dissolved water took its share (printed: the old rule's share with the oil).
        var oil = run.streams().get("oil");
        double share = water.amountsView()[WATER] / (water.amountsView()[WATER] + oil.amountsView()[WATER]);
        System.out.printf(Locale.ROOT, "WP6P3A sheet drum: chloride by the oil %.6f (the old rule's %.6f), by the water %.6f%n",
                tagTotal(oil, chloride) / all, 1 - share, water.tags().get(chloride, WATER) / all);
        assertEquals(0, tagTotal(oil, chloride), 0, "no chloride with the oil");
        assertEquals(all, water.tags().get(chloride, WATER), CLOSE * all, "the chloride all with the free water");
        assertEquals(0, tagTotal(run.streams().get("gas"), chloride), "no ion in the vapour");
        double fed = entryTotal(run, hcl, List.of("feed"));
        assertEquals(fed, entryTotal(run, hcl, DRUM_OUT), CLOSE * fed, "the entry closes");
        var held = THERMO.atTemperature(run.streams().get("feed"), 320, 3e5);
        var law = SoluteExchange.speciate(MODEL, TAGS, PLAN, held.amounts(), held.tags(), held.state(),
                a -> MODEL.flashTP(320, 3e5, a, () -> {
                }).withSolids(held.state().solids()));
        assertNotNull(law);
        assertEquals(law.solved().pH(), run.reports().get("D").readings().get(SheetTags.PH), 0, "the pH of the world's law");
        assertTrue(law.solved().pH() < 7, "an acid water");
        balances(run, "D", List.of("feed"), DRUM_OUT, "drum");
    }

    /** Ammonia at 2:1 over the acid: the water turns basic and the ammonium stands on it. */
    @Test void ammoniaOverTheAcidTurnsTheWaterBasic() {
        var run = steady(drum(PLAIN, COLD_DRUM, Map.of("Water", 50.0, "HydrogenChloride", .07, "Ammonia", .14)).run());
        double ph = run.reports().get("D").readings().get(SheetTags.PH);
        int nh3 = entry("Ammonia"), ammonium = PLAN.entries().get(nh3).tag();
        var water = run.streams().get("water");
        System.out.printf(Locale.ROOT, "WP8b drum with ammonia 2:1: pH %.3f, ammonium %.6g kg/s on the water%n", ph, water.tags().get(ammonium, WATER));
        assertTrue(ph > 7, "basic");
        assertTrue(water.tags().get(ammonium, WATER) > 0, "the ammonium on the water");
        double fed = entryTotal(run, nh3, List.of("feed"));
        assertEquals(fed, entryTotal(run, nh3, DRUM_OUT), CLOSE * fed, "the ammonia entry closes");
        balances(run, "D", List.of("feed"), DRUM_OUT, "drum with ammonia");
    }

    /** A drum at 600 K holds no free water: nothing moves, to the bit (the WP8a outlets of the same held stream). */
    @Test void aDryDrumMovesNothing() {
        String hot = "{\"pressure_mode\":\"set\",\"pressure\":3e5,\"heat\":\"temperature\",\"temperature\":600}";
        var run = steady(drum(PLAIN, hot, Map.of("Water", 5.0, "HydrogenChloride", .07)).run());
        var report = run.reports().get("D");
        assertTrue(Double.isNaN(report.readings().get(SheetTags.PH)), "nothing solved");
        assertEquals(0, report.massOut());
        assertEquals(0, report.enthalpyOut());
        var held = THERMO.atTemperature(run.streams().get("feed"), 600, 3e5);
        assertEquals(0, SoluteExchange.freeWater(MODEL, held.state()), "no free water");
        var outlets = SheetTags.phases(THERMO, held, List.of(THERMO.phase(held, FluidThermodynamics.GAS), THERMO.phase(held, FluidThermodynamics.OIL),
                THERMO.phase(held, FluidThermodynamics.AQUEOUS)), new boolean[]{false, true, true});
        for (int i = 0; i < 3; i++) {
            var a = outlets.get(i);
            var b = run.streams().get(DRUM_OUT.get(i));
            assertArrayEquals(a.amounts(), b.amounts(), DRUM_OUT.get(i));
            assertEquals(a.enthalpy(), b.enthalpy(), DRUM_OUT.get(i));
            if (!a.empty()) for (int t = 0; t < TAGS.tagCount(); t++) for (int c = 0; c < AXIS.size(); c++) assertEquals(a.tags().get(t, c), b.tags().get(t, c), DRUM_OUT.get(i));
        }
    }

    /** A kettle whose pool holds free water speciates it as a drum does: the chloride over the weir, the pH read. */
    @Test void aKettleSpeciatesItsPool() {
        var run = steady(new Sheet().unit("K", "kettle", "{\"target\":\"outlet\",\"side\":\"shell\",\"temperature\":420}")
                .feed("heating", "K", "tube_a", new Flowsheet.Feed(520, 30e5, Map.of("Water", 2000.0), List.of(), new com.google.gson.JsonObject(), null))
                .feed("feed", "K", "feed", feed(390, 10e5, PLAIN, Map.of("Water", 50.0, "HydrogenChloride", .07)))
                .product("heating out", "K", "tube_b").product("gas", "K", "gas").product("liquid", "K", "liquid").run());
        int hcl = entry("HydrogenChloride"), chloride = PLAN.entries().get(hcl).tag();
        double ph = run.reports().get("K/shell").readings().get(SheetTags.PH);
        var liquid = run.streams().get("liquid");
        System.out.printf(Locale.ROOT, "WP8b kettle at 420 K and 10 bar: pH %.3f, chloride %.6g kg/s over the weir%n", ph, tagTotal(liquid, chloride));
        assertTrue(ph < 7);
        assertTrue(liquid.tags().get(chloride, WATER) > 0);
        assertEquals(0, tagTotal(run.streams().get("gas"), chloride));
        double fed = entryTotal(run, hcl, List.of("feed"));
        assertEquals(fed, entryTotal(run, hcl, List.of("gas", "liquid")), CLOSE * fed, "the entry closes");
        balances(run, "K", List.of("feed", "heating"), List.of("gas", "liquid", "heating out"), "kettle");
    }

    // ---- 3. the column's top -------------------------------------------------------------------------------------------------

    /**
     * The column on the medium crude with 0.07 mol/s of hydrogen chloride, 0.05 of ammonia and 0.3 of hydrogen sulfide, its
     * stripping steam at the preset's rows: no entry compound in the bottoms or a draw, the chloride on the sour water, the
     * hydrogen sulfide as V3 places it (its shares printed), each entry closed, the run's mass closed with what the column books.
     */
    @Test void theColumnSplitsItsAcidAndBaseGasesOnTheSourWater() {
        var sheet = new Sheet().unit("T", "column", ColumnDoor.from(BASE, ColumnComponents.Condenser.AIR_COOLER))
                .feed("feed", "T", "feed", feed(BASE.feedTemperatureKelvin(), FEED_TRAY, PLAIN, Map.of("HydrogenChloride", .07, "Ammonia", .05, "HydrogenSulfide", .3)))
                .product("overhead", "T", "overhead").product("distillate", "T", "distillate").product("water", "T", "water").product("bottoms", "T", "bottoms");
        var products = new ArrayList<>(List.of("overhead", "distillate", "water", "bottoms"));
        for (int row = 1; row <= BASE.sideDraws().size(); row++) {
            sheet.product("draw " + row, "T", "draw/" + row);
            products.add("draw " + row);
        }
        var run = steady(sheet.run());
        var below = new ArrayList<>(products.subList(3, products.size()));
        for (var compound : List.of("HydrogenChloride", "Ammonia")) {
            int e = entry(compound), k = PLAN.entries().get(e).compound(), t = PLAN.entries().get(e).tag();
            for (var id : below) assertEquals(0, run.streams().get(id).amountsView()[k], compound + " in " + id);
            double fed = entryTotal(run, e, List.of("feed"));
            assertEquals(fed, entryTotal(run, e, products), CLOSE * fed, compound + ": the entry closes");
            System.out.printf(Locale.ROOT, "WP8b column %s: %.4g mol/s fed; ions on the sour water %.4g mol/s; molecular off gas %.4g, distillate %.4g, sour water %.4g mol/s%n", compound, fed,
                    tagTotal(run.streams().get("water"), t) / PLAN.entries().get(e).molarMass(), run.streams().get("overhead").amountsView()[k],
                    run.streams().get("distillate").amountsView()[k], run.streams().get("water").amountsView()[k]);
        }
        int chloride = PLAN.entries().get(entry("HydrogenChloride")).tag();
        assertTrue(run.streams().get("water").tags().get(chloride, WATER) > 0, "the chloride on the sour water");
        int h2s = place("HydrogenSulfide");
        double sulfide = 0;
        for (var id : products) sulfide += run.streams().get(id).amountsView()[h2s];
        var shares = new StringBuilder();
        for (var id : products) shares.append(String.format(Locale.ROOT, " %s %.4f", id, run.streams().get(id).amountsView()[h2s] / sulfide));
        System.out.println("WP8b column H2S shares:" + shares);
        // W1 of batch 2026-12-25-amine-absorption: the weak acid keeps the column's own split (0.8732 off gas, 0.1200 distillate before it ionised).
        assertEquals(.8732, run.streams().get("overhead").amountsView()[h2s] / sulfide, 5e-4, "the hydrogen sulfide mostly in the off gas");
        assertEquals(.1200, run.streams().get("distillate").amountsView()[h2s] / sulfide, 5e-4, "and dissolved in the distillate");
        int acid = entry("HydrogenSulfide");
        double fed = entryTotal(run, acid, List.of("feed"));
        assertEquals(fed, entryTotal(run, acid, products), CLOSE * fed, "HydrogenSulfide: the entry closes");
        assertTrue(tagTotal(run.streams().get("water"), PLAN.entries().get(acid).tag()) > 0, "a trace of bisulfide on the acid water");
        var report = run.reports().get("T");
        System.out.printf(Locale.ROOT, "WP8b column: sour water pH %.3f; the top booked %.4g kg/s and %.4g W; run mass %.9g in, %.9g out; heat %.6g in, %.6g out%n",
                report.readings().get(SheetTags.PH), report.massOut(), report.enthalpyOut(), run.massIn(), run.massOut(), run.heatIn(), run.heatOut());
        assertEquals(run.massIn(), run.massOut(), 1e-9 * run.massIn(), "the run's mass");
    }

    private static FlowStream at(double kelvin, double pascal, Map<String, Double> moles) {
        var amounts = new double[AXIS.size()];
        for (var e : moles.entrySet()) amounts[place(e.getKey())] = e.getValue();
        return THERMO.atTemperature(kelvin, pascal, amounts, SolidInventory.EMPTY);
    }

    private static String cut(boolean heaviest) {
        String found = null;
        for (int c = 0; c < WATER; c++) if (!Double.isNaN(TAGS.cutLowerKelvinAt(c)) && (found == null || heaviest)) found = AXIS.get(c);
        return found;
    }

    /** The top's products on hand amounts: off gas (or none), distillate, sour water (or none), bottoms. */
    private static List<FlowStream> top(boolean gas, boolean sour) {
        var empty = FlowStream.empty(AXIS.size());
        return List.of(gas ? at(320, 2e5, Map.of("Hydrogen", 1.0, "HydrogenChloride", .002, "Ammonia", .001, "Water", .05)) : empty,
                at(320, 2e5, Map.of(cut(false), 10.0, "HydrogenChloride", .0005, "Ammonia", .0002, "Water", .01)),
                sour ? at(320, 2e5, Map.of("Water", 20.0, "HydrogenChloride", .0001)) : empty, at(600, 3e5, Map.of(cut(true), 5.0)));
    }

    /**
     * {@link SheetTags#top} against {@link TopSplit#split} on the same arrays: the compounds, the sour water's ion rows (with
     * a kept debt) and the pH to the bit; each entry closes; the fluid mass turned to ions is what the report books.
     */
    private static TopSplit.Result same(List<FlowStream> products, double[][] kg, List<FlowStream> out, Report report) {
        int n = products.size();
        var moles = new double[n][];
        var pooled = new double[AXIS.size()];
        for (int k = 0; k < n; k++) {
            moles[k] = products.get(k).amounts();
            for (int c = 0; c < pooled.length; c++) pooled[c] += moles[k][c];
        }
        int gas = products.get(0).empty() ? -1 : 0, sour = products.get(2).empty() ? -1 : 2;
        var phases = new double[][]{gas < 0 ? null : moles[0], moles[1], sour < 0 ? null : moles[2]};
        var vapour = new boolean[]{true, false, false};
        var receiver = products.get(sour < 0 ? 1 : 2);
        var r = TopSplit.splitWith(PLAN, kg, pooled, moles, alone -> {
                    throw new AssertionError("an overhead product has flow");
                }, gas, 1, sour, receiver.temperature(),
                k -> SoluteExchange.fugacityPerMole(MODEL, receiver.temperature(), receiver.pressure(), k, phases, vapour), TAGS.molarMassAt(WATER));
        for (int e = 0; e < PLAN.entries().size(); e++) {
            int c = PLAN.entries().get(e).compound(), t = PLAN.entries().get(e).tag();
            for (int k = 0; k < n; k++) assertEquals(r.after()[k][e], out.get(k).empty() ? 0 : out.get(k).amountsView()[c], "product " + k + " compound " + AXIS.get(c));
            if (sour >= 0) assertEquals(r.tags()[sour][t][WATER] + kept(r, t), out.get(sour).tags().get(t, WATER), AXIS.get(c) + ": the ions and a kept debt on the sour water");
        }
        assertEquals(r.pH(), report.readings().get(SheetTags.PH), 0, "the pH");
        for (int e = 0; e < PLAN.entries().size(); e++) {
            var entry = PLAN.entries().get(e);
            double fed = pooled[entry.compound()], left = 0;
            for (int c = 0; c < pooled.length; c++) fed += kg[entry.tag()][c] / entry.molarMass();
            for (var s : out) if (!s.empty()) left += s.amountsView()[entry.compound()] + (s.tags() == null ? 0 : s.tags().total(entry.tag())) / entry.molarMass();
            assertEquals(fed, left, CLOSE * Math.max(Math.abs(fed), 1e-30), AXIS.get(entry.compound()) + ": the entry closes");
        }
        double mass = 0;
        for (int k = 0; k < n; k++) mass += products.get(k).mass() - out.get(k).mass();
        assertEquals(mass, report.massOut(), CLOSE * Math.abs(mass) + Double.MIN_NORMAL, "the fluid mass the top turned to ions is booked");
        return r;
    }

    /** What {@code r} keeps of tag {@code t}, kg. */
    private static double kept(TopSplit.Result r, int t) {
        double sum = 0;
        for (double v : r.kept()[t]) sum += v;
        return sum;
    }

    @Test void theSheetsTopIsTheWorldsSplit() {
        int e = entry("HydrogenChloride"), hcl = PLAN.entries().get(e).compound();
        var products = top(true, true);
        var kg = new double[TAGS.tagCount()][AXIS.size()];
        kg[PLAN.entries().get(e).tag()][WATER] = 3.5e-5;
        var report = new Report();
        var out = SheetTags.top(THERMO, TAGS.set(kg), products, report);
        var r = same(products, kg, out, report);
        assertTrue(r.ions()[e] > 0);
        assertEquals(0, out.get(1).amountsView()[hcl], "the molecular part to the off gas");
        // A total condenser: no off gas, the molecular part leaves dissolved in the distillate.
        var total = top(false, true);
        var totalReport = new Report();
        var totalOut = SheetTags.top(THERMO, TAGS.set(kg), total, totalReport);
        var t = same(total, kg, totalOut, totalReport);
        double whole = 3.5e-5 / PLAN.entries().get(e).molarMass();
        for (var s : total) if (!s.empty()) whole += s.amountsView()[hcl];
        assertEquals(whole - t.ions()[e], totalOut.get(1).amountsView()[hcl], CLOSE * whole, "the molecular part in the distillate");
        System.out.printf(Locale.ROOT, "WP8b hand top: pH %.3f with an off gas, %.3f with a total condenser%n", r.pH(), t.pH());
    }

    /** A debt larger than its compound: the compound is 0 everywhere and the debt leaves on the sour water's water, else the bottoms. */
    @Test void aDebtLargerThanItsCompoundLeavesInAProduct() {
        int e = entry("HydrogenChloride"), chloride = PLAN.entries().get(e).tag(), hcl = PLAN.entries().get(e).compound(), light = place(cut(false));
        double molar = PLAN.entries().get(e).molarMass();
        var products = top(true, true);
        double compound = 0;
        for (var s : products) if (!s.empty()) compound += s.amountsView()[hcl];
        var kg = new double[TAGS.tagCount()][AXIS.size()];
        kg[chloride][light] = -2 * compound * molar;
        var report = new Report();
        var out = SheetTags.top(THERMO, TAGS.set(kg), products, report);
        same(products, kg, out, report);
        for (var s : out) if (!s.empty()) assertEquals(0, s.amountsView()[hcl], "no compound");
        double debt = kg[chloride][light] + compound * molar;
        assertEquals(debt, out.get(2).tags().get(chloride, WATER), CLOSE * Math.abs(debt), "the debt on the sour water's water");
        var dry = top(true, false);
        var dryReport = new Report();
        var dryOut = SheetTags.top(THERMO, TAGS.set(kg), dry, dryReport);
        same(dry, kg, dryOut, dryReport);
        double dryCompound = 0;
        for (var s : dry) if (!s.empty()) dryCompound += s.amountsView()[hcl];
        double dryDebt = kg[chloride][light] + dryCompound * molar;
        for (var s : dryOut) if (!s.empty()) assertEquals(0, s.amountsView()[hcl], "no compound");
        assertEquals(dryDebt, dryOut.get(3).tags().total(chloride), CLOSE * Math.abs(dryDebt), "with no sour water, the debt on the bottoms");
        assertEquals(dryOut.get(3).tags().total(chloride), dryOut.get(3).tags().get(chloride, light), 0, "on its carrier as pooled");
    }

    // ---- 4. a recycle -----------------------------------------------------------------------------------------------------

    /** The drum's water back to its feed through a tear: it converges, with and without the speciation (passes printed). */
    @Test void aRecycleOfTheDrumsWaterConverges() {
        var plain = steady(recycle(null).run());
        var tagged = steady(recycle(PLAIN).run());
        int a = plain.loops().getFirst().passes(), b = tagged.loops().getFirst().passes();
        System.out.println("WP8b recycle of the drum's water: passes without speciation " + a + ", with " + b);
        assertTrue(tagged.loops().getFirst().closed());
        assertTrue(b <= a + 2, "at most 2 passes more");
        int hcl = entry("HydrogenChloride");
        double fed = entryTotal(tagged, hcl, List.of("feed"));
        double left = entryTotal(tagged, hcl, List.of("gas", "oil", "purge"));
        System.out.printf(Locale.ROOT, "WP8b recycle: HCl entry %.9g mol/s fed, %.9g leaves%n", fed, left);
        assertEquals(fed, left, 1e-6 * fed, "the entry closes over the sheet, to the tear's closure");
    }

    private static Sheet recycle(Flowsheet.Crude crude) {
        return new Sheet().unit("M", "mixer", "{}").unit("D", "drum", COLD_DRUM).unit("S", "splitter", "{\"outlets\":[{\"id\":\"back\",\"share\":0.5},{\"id\":\"purge\"}]}")
                .feed("feed", "M", "in/1", feed(320, 3e5, crude, Map.of("Water", 50.0, "HydrogenChloride", .07))).line("mixed", "M", "out", "D", "in")
                .product("gas", "D", "gas").product("oil", "D", "oil").line("water", "D", "water", "S", "in")
                .line("back", "S", "out/back", "M", "in/2").product("purge", "S", "out/purge");
    }
}
