package com.wormzjl.icheme.science.flowsheet;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.TagKind;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A sheet's streams carry tags (batch 2026-11-16-solute-reaction-system, WP8a, plan section 11 and 5.4): a crude that enters
 * with its contents leaves with them, each tag conserved over every unit and the sheet, a bound tag with its carrier's moles,
 * a dissolved tag with the liquid; a factor scales its tag and moves nothing else; a tear closes on its tags with its moles.
 */
final class SheetTagsTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String NETWORK = CATALOG.presets().network().packageId();
    private static final List<String> AXIS = FluidThermodynamics.forNetwork(CATALOG, NETWORK).components();
    private static final TagModel TAGS = FluidThermodynamics.forNetwork(CATALOG, NETWORK).tagModel();
    /** The network's default crude, the medium crude preset. */
    private static final V3ColumnInput BASE = com.wormzjl.icheme.science.column.v3.V3ColumnPresets.input(CATALOG.presets().column(CATALOG.presets().network().defaultColumnPreset()), CATALOG);
    private static final double FEED_TRAY = BASE.topPressurePascal() + (BASE.feedStageNumber() - 1) * BASE.stagePressureDropPascal();
    private static final double CLOSE = 1e-12;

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

    /** The medium crude at {@code temperature} and {@code pressure}, with {@code crude} (null: none). */
    private static Flowsheet.Feed crude(double temperature, double pressure, Flowsheet.Crude crude) {
        return crude(temperature, pressure, crude, 1);
    }

    /** {@link #crude(double, double, Flowsheet.Crude)} with {@code water} mol/s of water. */
    private static Flowsheet.Feed crude(double temperature, double pressure, Flowsheet.Crude crude, double water) {
        var ids = BASE.componentBasis().componentIds();
        var amounts = new LinkedHashMap<String, Double>();
        double[] flows = BASE.feedComponentMolarFlowsMolPerSecond();
        for (int i = 0; i < flows.length; i++) if (flows[i] > 0) amounts.put(ids.get(i), flows[i]);
        amounts.merge("Water", water, Double::sum);
        return new Flowsheet.Feed(temperature, pressure, amounts, List.of(), new com.google.gson.JsonObject(), crude);
    }

    private static final Flowsheet.Crude PLAIN = new Flowsheet.Crude("medium_crude", Map.of());
    private static final Flowsheet.Crude SOUR = new Flowsheet.Crude("medium_crude", Map.of("sulfur", 2.0));

    /** Feed, fired heater, drum with its three outlets, its oil through a mixer and a splitter whose back outlet returns (a tear). */
    private static Sheet train(Flowsheet.Crude crude) {
        return new Sheet().unit("H", "fired_heater", "{\"temperature\":560}").unit("D", "drum", "{}").unit("M", "mixer", "{}")
                .unit("S", "splitter", "{\"outlets\":[{\"id\":\"back\",\"share\":0.4},{\"id\":\"on\"}]}")
                .feed("feed", "H", "a", crude(400, 12e5, crude)).line("hot", "H", "b", "D", "in")
                .product("gas", "D", "gas").product("water", "D", "water").line("oil", "D", "oil", "M", "in/1")
                .line("mixed", "M", "out", "S", "in").line("back", "S", "out/back", "M", "in/2").product("on", "S", "out/on");
    }

    private static FlowsheetRun steady(FlowsheetRun run) {
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        return run;
    }

    private static TagSet tags(FlowsheetRun run, String stream) {
        var tags = run.streams().get(stream).tags();
        assertNotNull(tags, stream + " carries tags");
        return tags;
    }

    private static double total(FlowsheetRun run, int t, String... streams) {
        double sum = 0;
        for (var id : streams) if (!run.streams().get(id).empty()) sum += tags(run, id).total(t);
        return sum;
    }

    /** Every tag of {@code in} equals the sum over {@code out}, per carrier, to {@link #CLOSE} of the tag's flow. */
    private static void conserved(FlowsheetRun run, List<String> in, List<String> out, String where) {
        for (int t = 0; t < TAGS.tagCount(); t++) {
            double flow = Math.max(Math.abs(total(run, t, in.toArray(String[]::new))), Double.MIN_NORMAL);
            for (int c = 0; c < AXIS.size(); c++) {
                double a = 0, b = 0;
                for (var id : in) if (!run.streams().get(id).empty()) a += tags(run, id).get(t, c);
                for (var id : out) if (!run.streams().get(id).empty()) b += tags(run, id).get(t, c);
                assertEquals(a, b, CLOSE * flow, where + ": " + TAGS.tags().get(t).id() + " on " + AXIS.get(c));
            }
        }
    }

    private static boolean dissolved(int t) {
        return TAGS.tags().get(t).tagClass() == TagKind.TagClass.DISSOLVED && !TAGS.accountAt(t);
    }

    private static boolean bound(int t) {
        return TAGS.tags().get(t).tagClass() == TagKind.TagClass.BOUND && !TAGS.accountAt(t);
    }

    @Test void aCrudeLeavesTheSheetWithItsContents() {
        var run = steady(train(PLAIN).run());
        conserved(run, List.of("feed"), List.of("hot"), "the heater");
        conserved(run, List.of("hot"), List.of("gas", "oil", "water"), "the drum");
        conserved(run, List.of("oil", "back"), List.of("mixed"), "the mixer");
        conserved(run, List.of("mixed"), List.of("back", "on"), "the splitter");
        conserved(run, List.of("feed"), List.of("gas", "water", "on"), "the sheet");
        // The splitter's outlets hold the share of its inlet.
        var mixed = tags(run, "mixed");
        var back = tags(run, "back");
        for (int t = 0; t < TAGS.tagCount(); t++)
            for (int c = 0; c < AXIS.size(); c++) assertEquals(.4 * mixed.get(t, c), back.get(t, c), CLOSE * Math.abs(mixed.total(t)), "the share");
        // The drum's vapour: each bound tag in the share of its carrier's vapour moles; no dissolved tag, but a STAY tag on a
        // carrier that leaves wholly as vapour, which has no stock to stay in and leaves with it (its kilograms printed).
        var hot = run.streams().get("hot");
        var gas = run.streams().get("gas");
        assertTrue(!gas.empty(), "the drum makes vapour");
        var liquid = sum(run, "oil", "water");
        double stayed = 0;
        for (int t = 0; t < TAGS.tagCount(); t++)
            for (int c = 0; c < AXIS.size(); c++) {
                double in = hot.tags().get(t, c), moles = hot.amountsView()[c];
                boolean stay = TAGS.tags().get(t).stranded() == TagKind.Stranded.STAY;
                if (dissolved(t) && stay && liquid[c] == 0 && in != 0) {
                    assertEquals(in, gas.tags().get(t, c), "a STAY tag leaves with its vapour carrier");
                    stayed += in;
                } else if (dissolved(t)) assertEquals(0, gas.tags().get(t, c), "no dissolved tag in the vapour: " + TAGS.tags().get(t).id() + " on " + AXIS.get(c));
                else if (bound(t) && moles > 0) assertEquals(in * gas.amountsView()[c] / moles, gas.tags().get(t, c), CLOSE * Math.abs(hot.tags().total(t)), TAGS.tags().get(t).id());
            }
        System.out.printf(java.util.Locale.ROOT, "WP8a hot drum %.1f K: STAY tags on carriers wholly vapour %.6g kg/s (of %.6g kg/s of STAY tags fed)%n", gas.temperature(), stayed, stayTotal(hot.tags()));
        // At 560 K the water leaves as vapour: the salt on it strands to the heaviest cut that holds liquid, and leaves with the oil.
        int salt = tag("salt"), water = AXIS.size() - 1;
        if (liquid[water] == 0 && hot.tags().get(salt, water) > 0)
            assertEquals(hot.tags().total(salt), tags(run, "oil").total(salt), CLOSE * hot.tags().total(salt), "the water's salt strands onto the oil");
    }

    /**
     * The vessel's rule ({@code PhaseSplit}, the network's per carrier) on hand amounts, outlets gas, oil, water: the salt on the
     * water carrier leaves with the water's liquid moles (all but the share dissolved in the oil by the water outlet), the salt
     * on a cut by the oil outlet, none in the vapour; a water that leaves wholly as vapour strands its salt onto the heaviest cut
     * that holds liquid; a STAY tag on a carrier wholly vapour leaves with it; a bound tag goes with its carrier's moles. (No
     * crude by factors holds salt: the tag is spread evenly over the cuts by its target, with no default profile.)
     */
    @Test void aVesselSendsEachTagByTheNetworksRule() {
        int salt = tag("salt"), sulfur = tag("sulfur"), asphaltenes = tag("asphaltenes"), w = AXIS.size() - 1;
        int heavy = -1, light = -1;
        for (int c = 0; c < w; c++)
            if (!Double.isNaN(TAGS.cutLowerKelvinAt(c)) && TAGS.carriesAt(salt, c) && TAGS.carriesAt(asphaltenes, c) && TAGS.carriesAt(sulfur, c)) {
                if (light < 0) light = c;
                heavy = c;
            }
        assertTrue(light >= 0 && heavy > light, "two cuts that carry the tags");
        var moles = new double[3][AXIS.size()];
        moles[0][w] = 1; moles[1][w] = .5; moles[2][w] = 98.5;
        moles[0][heavy] = 2; moles[1][heavy] = 98;
        moles[0][light] = 7;
        var kg = new double[TAGS.tagCount()][AXIS.size()];
        kg[salt][w] = 1; kg[salt][heavy] = 2; kg[sulfur][heavy] = 3; kg[asphaltenes][light] = .25;
        var liquid = new boolean[]{false, true, true};
        var split = com.wormzjl.icheme.science.solute.PhaseSplit.split(TAGS, kg, moles, liquid);
        var out = split.outlets();
        assertEquals(0, out[0][salt][w] + out[0][salt][heavy], "no salt in the vapour");
        assertEquals(98.5 / 99, out[2][salt][w], CLOSE, "the water's salt by the water's liquid moles");
        assertEquals(.5 / 99, out[1][salt][w], CLOSE, "the share dissolved in the oil goes with the oil");
        assertEquals(2, out[1][salt][heavy], 0, "a cut's salt by the oil outlet");
        assertEquals(3 * 2 / 100., out[0][sulfur][heavy], CLOSE, "a bound tag with its carrier's vapour moles");
        assertEquals(.25, out[0][asphaltenes][light], 0, "a STAY tag on a carrier wholly vapour leaves with it");
        // The water wholly vapour: its salt strands onto the heaviest cut that holds liquid.
        moles[0][w] = 100; moles[1][w] = 0; moles[2][w] = 0;
        var dry = com.wormzjl.icheme.science.solute.PhaseSplit.split(TAGS, kg, moles, liquid).outlets();
        assertEquals(0, dry[0][salt][w], "nothing on the water vapour");
        assertEquals(1 + 2, dry[1][salt][heavy], CLOSE, "the water's salt joins the heaviest cut's, in the oil");
        for (int t = 0; t < TAGS.tagCount(); t++)
            for (int c = 0; c < AXIS.size(); c++) {
                double sum = split.kept()[t][c];
                for (var o : out) sum += o[t][c];
                assertEquals(kg[t][c], sum, CLOSE, "conserved");
            }
    }

    private static double stayTotal(TagSet tags) {
        double sum = 0;
        for (int t = 0; t < TAGS.tagCount(); t++) if (dissolved(t) && TAGS.tags().get(t).stranded() == TagKind.Stranded.STAY) sum += tags.total(t);
        return sum;
    }

    private static double[] sum(FlowsheetRun run, String... streams) {
        double[] total = new double[AXIS.size()];
        for (var id : streams) {
            var amounts = run.streams().get(id).amountsView();
            for (int i = 0; i < total.length; i++) total[i] += amounts[i];
        }
        return total;
    }

    @Test void aTearClosesOnItsTagsInThePassesOfItsMoles() {
        var plain = steady(train(null).run());
        var tagged = steady(train(PLAIN).run());
        assertEquals(1, tagged.loops().size());
        assertTrue(tagged.loops().getFirst().closed());
        System.out.println("WP8a tear passes: untagged " + plain.loops().getFirst().passes() + ", tagged " + tagged.loops().getFirst().passes());
        assertEquals(plain.loops().getFirst().passes(), tagged.loops().getFirst().passes(), "the tags close with the moles");
        for (var id : plain.streams().keySet()) {
            assertNull(plain.streams().get(id).tags(), "no crude, no tags: " + id);
            assertArrayEquals(plain.streams().get(id).amounts(), tagged.streams().get(id).amounts(), id + ": the moles do not move");
            assertEquals(plain.streams().get(id).temperature(), tagged.streams().get(id).temperature(), id);
        }
    }

    @Test void aFactorScalesItsTagAndNothingElse() {
        var plain = steady(train(PLAIN).run());
        var sour = steady(train(SOUR).run());
        int sulfur = tag("sulfur");
        // Each carrier's sulfur takes the factor up to the tag's cap per kg of carrier (ContentProfile.contents): the heaviest
        // cuts reach it, so every stream holds the feed's own ratio per carrier, 2 where the cap does not bind.
        var feedA = tags(plain, "feed");
        var feedB = tags(sour, "feed");
        double cap = TAGS.tags().get(sulfur).maximumPerKgCarrier();
        int capped = 0;
        for (int c = 0; c < AXIS.size(); c++) {
            double profile = TAGS.profileAt(sulfur, c);
            if (2 * profile <= cap) assertEquals(2 * feedA.get(sulfur, c), feedB.get(sulfur, c), CLOSE * feedB.total(sulfur), "factor 2 on " + AXIS.get(c));
            else capped++;
        }
        System.out.println("WP8a sulfur factor 2: " + capped + " carriers at the cap of " + cap + " kg/kg");
        for (var id : plain.streams().keySet()) {
            var a = plain.streams().get(id);
            var b = sour.streams().get(id);
            assertArrayEquals(a.amounts(), b.amounts(), id + ": no mole moves");
            assertEquals(a.temperature(), b.temperature(), id);
            if (a.empty()) continue;
            for (int c = 0; c < AXIS.size(); c++) {
                double ratio = feedA.get(sulfur, c) == 0 ? 0 : feedB.get(sulfur, c) / feedA.get(sulfur, c);
                assertEquals(ratio * a.tags().get(sulfur, c), b.tags().get(sulfur, c), CLOSE * Math.abs(b.tags().total(sulfur)), id + " sulfur on " + AXIS.get(c));
            }
            for (int t = 0; t < TAGS.tagCount(); t++) if (t != sulfur) assertEquals(a.tags().total(t), b.tags().total(t), id + " " + TAGS.tags().get(t).id());
        }
        for (var id : List.of("H", "D")) assertEquals(plain.reports().get(id).readings(), sour.reports().get(id).readings(), id + ": no duty moves");
    }

    @Test void theColumnSendsEveryDissolvedTagToItsBottoms() {
        var sheet = new Sheet().unit("T", "column", ColumnDoor.from(BASE, ColumnComponents.Condenser.AIR_COOLER)).feed("feed", "T", "feed", crude(BASE.feedTemperatureKelvin(), FEED_TRAY, PLAIN))
                .product("overhead", "T", "overhead").product("distillate", "T", "distillate").product("water", "T", "water").product("bottoms", "T", "bottoms");
        var products = new ArrayList<>(List.of("overhead", "distillate", "water", "bottoms"));
        for (int row = 1; row <= BASE.sideDraws().size(); row++) {
            sheet.product("draw " + row, "T", "draw/" + row);
            products.add("draw " + row);
        }
        var run = steady(sheet.run());
        conserved(run, List.of("feed"), products, "the column");
        var others = new ArrayList<>(products);
        others.remove("bottoms");
        for (int t = 0; t < TAGS.tagCount(); t++)
            if (dissolved(t)) {
                assertEquals(0, total(run, t, others.toArray(String[]::new)), TAGS.tags().get(t).id() + " leaves by the bottoms alone");
                assertEquals(total(run, t, "feed"), total(run, t, "bottoms"), CLOSE * Math.abs(total(run, t, "feed")), TAGS.tags().get(t).id());
            }
    }

    @Test void aStreamWithoutContentsMixesAsItsDefaultContents() {
        var run = steady(new Sheet().unit("M", "mixer", "{}").feed("a", "M", "in/1", crude(400, 5e5, SOUR)).feed("b", "M", "in/2", crude(400, 5e5, null)).product("out", "M", "out").run());
        int sulfur = tag("sulfur");
        var b = run.streams().get("b");
        assertNull(b.tags());
        double expected = tags(run, "a").total(sulfur) + TAGS.defaults(b.amountsView()).total(sulfur);
        assertEquals(expected, tags(run, "out").total(sulfur), CLOSE * expected, "the mass-weighted mean of the stated and the default contents");
        double perKg = tags(run, "out").total(sulfur) / run.streams().get("out").mass();
        double a = tags(run, "a").total(sulfur) / run.streams().get("a").mass(), d = TAGS.defaults(b.amountsView()).total(sulfur) / b.mass();
        assertTrue(perKg > Math.min(a, d) && perKg < Math.max(a, d), "between the two");
    }

    @Test void aFactorForATagWithNoRecordRefusesTheFeedByName() {
        var run = new Sheet().unit("V", "valve", "{\"pressure\":2e5}").feed("in", "V", "a", crude(400, 5e5, new Flowsheet.Crude("mine", Map.of("no_such_tag", 1.0)))).product("out", "V", "b").run();
        assertEquals(FlowsheetRun.Status.FAILED, run.status());
        var refusal = run.reports().values().stream().flatMap(report -> report.notes().stream()).filter(note -> note.key().equals("crude.tag")).findFirst()
                .or(() -> run.log().stream().filter(note -> note.key().equals("crude.tag")).findFirst());
        assertTrue(refusal.isPresent(), () -> "log " + run.log());
        assertEquals(List.of("no_such_tag"), refusal.get().arguments());
    }

    /**
     * Paste A: a crude's stated carriers are checked against the data. A tag on a compound that does not carry it refuses the
     * feed with the tag's and the compound's names; a content above the tag's cap stands exactly (the cap bounds the profile's
     * placement, not a copied stream's tags); a compound the model has no record of adds nothing.
     */
    @Test void aStatedContentTheDataCannotHoldRefusesTheFeedByName() {
        var moles = new double[TAGS.carrierCount()];
        int cut = -1, gas = -1;
        int salt = tag("salt"), sulfur = tag("sulfur");
        for (int c = 0; c < moles.length; c++) {
            if (cut < 0 && TAGS.carriesAt(sulfur, c) && TAGS.carriesAt(salt, c)) cut = c;
            if (gas < 0 && c != TAGS.water() && !TAGS.carriesAt(salt, c)) gas = c;
        }
        assertTrue(cut >= 0 && gas >= 0, "a cut that carries both, a compound that carries no salt");
        moles[cut] = 1;
        moles[gas] = 1;
        String cutId = AXIS.get(cut), gasId = AXIS.get(gas);
        var carried = new Flowsheet.Crude("mine", Map.of(), new com.google.gson.JsonObject(), Map.of(), Map.of("sulfur", Map.of(cutId, .01, "no_such_compound", .5)));
        var kg = SheetTags.crude(TAGS, AXIS, carried, moles);
        assertEquals(.01 * TAGS.molarMassAt(cut), kg.get(sulfur, cut), 1e-15, "the stated content, exactly");
        var notCarried = new Flowsheet.Crude("mine", Map.of(), new com.google.gson.JsonObject(), Map.of(), Map.of("salt", Map.of(gasId, 1e-5)));
        var refused = org.junit.jupiter.api.Assertions.assertThrows(FlowsheetFailure.class, () -> SheetTags.crude(TAGS, AXIS, notCarried, moles));
        assertEquals("crude.content.carrier", refused.key());
        assertEquals(List.of("salt", gasId), refused.arguments());
        double cap = TAGS.tags().get(sulfur).maximumPerKgCarrier();
        var above = new Flowsheet.Crude("mine", Map.of(), new com.google.gson.JsonObject(), Map.of(), Map.of("sulfur", Map.of(cutId, 2 * cap)));
        assertEquals(2 * cap * TAGS.molarMassAt(cut), SheetTags.crude(TAGS, AXIS, above, moles).get(sulfur, cut), 1e-15, "above the cap: exactly as stated");
    }

    private static int tag(String id) {
        for (int t = 0; t < TAGS.tagCount(); t++) if (TAGS.tags().get(t).id().equals(id)) return t;
        throw new AssertionError("no tag " + id);
    }
}
