package com.wormzjl.icheme.science.reaction;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * The thermal cracking law (batch 2026-11-16-solute-reaction-system, T1, THERMAL_CRACKING_PLAN.md sections 5 and 6): the
 * bundled record and its refusals, the table on the bundled package against the fixture of {@code tools/cracking-law/law.mjs
 * --json} ({@code cracking-cases.json}), the six cases of the plan's section 6 by a test-side integrator that is the tool's
 * {@code run} on the table, and the table's rules on lists without pentane, without ethylene, without gas and with a cut of
 * 5.2 carbons.
 */
class CrackingTest {
    private static final String ROOT = "data/icheme/materials/", PATH = "reactions/thermal_cracking.json", PACKAGE = "icheme:refinery";
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final JsonObject FIXTURE = fixture();

    private static JsonObject fixture() {
        try (var in = CrackingTest.class.getResourceAsStream("cracking-cases.json")) {
            return JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in, "cracking-cases.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    private static Reaction.Cracking law() { return (Reaction.Cracking) CATALOG.reaction("thermal_cracking").orElseThrow().law(); }
    private static Cracking.Table table() { return CATALOG.crackingTable(PACKAGE).orElseThrow(); }
    private static void relative(double expected, double actual, double bound, String what) { assertEquals(expected, actual, bound * Math.abs(expected), what); }

    @Test void theBundledRecordLoads() {
        var r = CATALOG.reaction("thermal_cracking").orElseThrow();
        assertEquals("thermal_cracking-r2", r.revision());
        assertTrue(r.source().contains("batch 2026-11-16-solute-reaction-system"));
        assertTrue(r.uses().isEmpty()); assertTrue(r.makes().isEmpty()); assertEquals(0, r.enthalpyJoulePerKg(), "the law holds its heat");
        assertEquals(new Reaction.Window(613, false, false, false), r.window());
        assertEquals(EnumSet.of(Reaction.Site.VESSEL, Reaction.Site.HEAT_SIDE, Reaction.Site.COLUMN_BOTTOM, Reaction.Site.CATALYST_BED), r.sites());
        assertEquals(new Reaction.Cracking(1.57e-5, -3.9e-5, 773.15, 25258, law().scale(), .07, 0,
                List.of(new Reaction.Cracking.Gas("Methane", .30), new Reaction.Cracking.Gas("Ethylene", .27, "Ethane"), new Reaction.Cracking.Gas("Propylene", .25, "Propane"),
                        new Reaction.Cracking.Gas("N-butane", .18)), "N-pentane", 85000, 42000), r.law());
        assertEquals("cracking", r.law().name());
    }

    private static Map<String, String> changed(Consumer<JsonObject> edit) {
        var resources = new HashMap<>(CATALOG.resources());
        var json = JsonParser.parseString(resources.get(ROOT + PATH)).getAsJsonObject(); edit.accept(json);
        resources.put(ROOT + PATH, json.toString()); return resources;
    }
    private static void refused(Consumer<JsonObject> edit, String field) {
        var failure = assertThrows(IllegalArgumentException.class, () -> MaterialCatalog.parse(changed(edit)));
        assertTrue(failure.getMessage().startsWith(ROOT + PATH + ": " + field), failure.getMessage());
    }
    private static JsonObject law(JsonObject o) { return o.getAsJsonObject("law"); }
    private static JsonObject gas(JsonObject o, int k) { return law(o).getAsJsonArray("gas").get(k).getAsJsonObject(); }

    @Test void eachInvalidFieldIsRefusedWithItsName() {
        refused(o -> law(o).getAsJsonObject("size_rate").addProperty("linear", "fast"), "law.size_rate.linear");
        refused(o -> law(o).getAsJsonObject("size_rate").remove("offset"), "law.size_rate.offset");
        refused(o -> law(o).getAsJsonObject("size_rate").addProperty("square", 1), "law.size_rate.square");
        refused(o -> law(o).addProperty("reference_kelvin", 0), "law.reference_kelvin");
        refused(o -> law(o).addProperty("activation_kelvin", -1), "law.activation_kelvin");
        refused(o -> law(o).addProperty("scale", 0), "law.scale");
        refused(o -> law(o).addProperty("gas_share", 1.5), "law.gas_share");
        refused(o -> law(o).addProperty("gas_share", -.1), "law.gas_share");
        refused(o -> law(o).addProperty("size_exponent", "one"), "law.size_exponent");
        refused(o -> law(o).addProperty("heat_joule_per_mole_made", "a lot"), "law.heat_joule_per_mole_made");
        refused(o -> gas(o, 0).addProperty("share", 0), "law.gas[0].share");
        refused(o -> gas(o, 0).addProperty("share", .31), "law.gas: the shares sum to 1");
        refused(o -> gas(o, 1).addProperty("compound", "Methane"), "law.gas: Methane twice");
        refused(o -> law(o).add("gas", new JsonArray()), "law.gas: at least one");
        refused(o -> gas(o, 2).addProperty("compound", "Unobtainium"), "law.gas[2].compound: unknown compound");
        refused(o -> law(o).addProperty("lightest_liquid", "Unobtainium"), "law.lightest_liquid: unknown compound");
        refused(o -> law(o).addProperty("lightest_liquid", "Methane"), "law.lightest_liquid: Methane is also a gas compound");
        refused(o -> law(o).addProperty("rate", 1), "law.rate: unknown field");
        refused(o -> { var use = new JsonObject(); use.addProperty("tag", "resins"); use.addProperty("ratio", 1); o.getAsJsonArray("uses").add(use); }, "uses: a cracking record uses no tags");
        // The constructor's own guards on what JSON cannot carry.
        var gas = List.of(new Reaction.Cracking.Gas("Methane", 1));
        assertThrows(IllegalArgumentException.class, () -> new Reaction.Cracking(Double.NaN, 0, 773.15, 25258, 1, .07, 0, gas, "N-pentane", 85000), "size_rate.linear");
        assertThrows(IllegalArgumentException.class, () -> new Reaction.Cracking(0, Double.POSITIVE_INFINITY, 773.15, 25258, 1, .07, 0, gas, "N-pentane", 85000), "size_rate.offset");
        assertThrows(IllegalArgumentException.class, () -> new Reaction.Cracking(0, 0, 773.15, 25258, 1, Double.NaN, 0, gas, "N-pentane", 85000), "gas_share");
    }

    @Test void theTableMeetsTheFixture() {
        var t = table(); var species = t.species();
        var cuts = FIXTURE.getAsJsonArray("cuts");
        assertEquals(12, t.reactantCount(), "the twelve cuts react, nothing else");
        for (var e : cuts) {
            var cut = e.getAsJsonObject(); String id = cut.get("id").getAsString(); int c = t.reactantOf(id);
            assertTrue(c >= 0, id);
            assertEquals(cut.get("carbon").getAsDouble(), species.get(t.reactant(c)).carbon(), 1e-14 * cut.get("carbon").getAsDouble(), id);
            relative(cut.get("k_ref").getAsDouble(), t.kRef(c), 1e-12, id + " k_ref");
            relative(cut.get("kept").getAsDouble(), t.kept(c), 1e-12, id + " kept");
            relative(cut.get("heat_joule_per_kg").getAsDouble(), t.heatPerKg(c), 1e-12, id + " heat per kg");
            relative(cut.get("hydrogen_given_per_kg").getAsDouble(), t.hydrogenGivenPerKg(c), 1e-9, id + " hydrogen given per kg");
            assertTrue(t.heatPerKg(c) > 0, id + ": endothermic");
        }
        // The brief's table (plan 5.2, 5.3), to its digits.
        assertEquals(2.39e-4, t.kRef(t.reactantOf("crude_pc01")), .005e-4); assertEquals(1.52e-3, t.kRef(t.reactantOf("crude_pc04")), .005e-3);
        assertEquals(9.35e-3, t.kRef(t.reactantOf("crude_pc08")), .005e-3); assertEquals(3.66e-2, t.kRef(t.reactantOf("crude_pc10")), .005e-2);
        assertEquals(1.85e-1, t.kRef(t.reactantOf("crude_pc12")), .005e-1);
        assertEquals(.910, t.kept(t.reactantOf("crude_pc08")), .0005); assertEquals(.854, t.kept(t.reactantOf("crude_pc10")), .0005); assertEquals(.826, t.kept(t.reactantOf("crude_pc12")), .0005);
        rules(t);
        // The residue's oil that is neither resins nor asphaltenes: its mass-mean rate at 400 C, per minute.
        double[][] content = CATALOG.contentProfile(PACKAGE); int resins = CATALOG.tagIndex("resins"), asphaltenes = CATALOG.tagIndex("asphaltenes");
        var feed = residue(); double num = 0, den = 0;
        for (int c = 0; c < t.reactantCount(); c++) {
            int s = t.reactant(c); if (feed[s] == 0) continue;
            double oil = feed[s] * (1 - content[resins][s] - content[asphaltenes][s]); num += oil * t.rate(c, 673.15); den += oil;
        }
        relative(FIXTURE.getAsJsonObject("residue_mean_rate_per_minute").get("scaled").getAsDouble(), 60 * num / den, 1e-12, "the residue's mean rate at 400 C");
        assertEquals(.0130, 60 * num / den, .00005, "Wiehe's 0.013 per minute, to 3 digits: the scale is fitted with the record's own kernel");
    }

    /** The table's rules: every row sums to 1 to the bit, holds nothing on the reactant or on a rung at or above it, and nothing off the ladder and the gas. */
    private static void rules(Cracking.Table t) {
        var species = t.species(); var law = t.law(); var ladder = new HashSet<Integer>(); for (int s : t.ladder()) ladder.add(s);
        var gas = new HashSet<Integer>();
        for (var g : law.gas()) for (int s = 0; s < species.size(); s++) if (species.get(s).id().equals(g.compound())) gas.add(s);
        for (int c = 0; c < t.reactantCount(); c++) {
            int self = t.reactant(c); var y = t.yield(c); String id = species.get(self).id();
            if (t.kept(c) == 0) { for (double v : y) assertEquals(0, v, id + ": no product"); continue; }
            int largest = 0; for (int s = 1; s < y.length; s++) if (y[s] > y[largest]) largest = s;
            double others = 0; for (int s = 0; s < y.length; s++) if (s != largest) others += y[s];
            assertEquals(1.0, others + y[largest], 0, id + ": the row sums to 1 to the bit");
            assertEquals(0, y[self], id + ": nothing on itself");
            for (int s = 0; s < y.length; s++) {
                assertTrue(y[s] >= 0, id + " on " + species.get(s).id());
                if (y[s] > 0) assertTrue(gas.contains(s) || ladder.contains(s) && species.get(s).carbon() < species.get(self).carbon(), id + " puts " + y[s] + " on " + species.get(s).id());
            }
        }
    }

    private static int index(List<Cracking.Species> species, String id) { for (int s = 0; s < species.size(); s++) if (species.get(s).id().equals(id)) return s; throw new AssertionError(id); }
    /** The medium crude's residue, crude_pc10 to crude_pc12, kg by the assay, on the package's list. */
    private static double[] residue() {
        var species = table().species(); var assay = CATALOG.requirePackage(PACKAGE).assays().get("icheme:medium_crude");
        var feed = new double[species.size()];
        for (String id : List.of("crude_pc10", "crude_pc11", "crude_pc12")) feed[index(species, id)] = assay.amounts().get(assay.components().indexOf(id));
        return feed;
    }

    /** The outcome of one case, per kg of feed. */
    private record Outcome(double[] yields, double coke, double heat, double hydrogenGiven, double massError) {}

    /**
     * The tool's {@code run} on the table: explicit steps of {@code dt}, the oil of each cut cracking at its rate through its
     * row, Wiehe's path (resins and asphaltenes to cores at their records' rates, the share that does not become cores
     * cracking through the reactant's row, cores above the limit times the resins to coke at the coking record's share, the
     * rest back to the oil) and the hydrogen given carried with its cut; the vapour of every species but the cuts from
     * {@code vapourFrom} up leaves after each step where {@code vapourFrom} is named.
     */
    private static Outcome run(Cracking.Table t, double[] feedKg, double kelvin, double seconds, double dt, String vapourFrom) {
        var species = t.species(); int n = species.size();
        double[][] content = CATALOG.contentProfile(PACKAGE); int resinTag = CATALOG.tagIndex("resins"), asphalteneTag = CATALOG.tagIndex("asphaltenes");
        var resin = CATALOG.reaction("resin_reaction").orElseThrow(); var asphaltene = CATALOG.reaction("asphaltene_reaction").orElseThrow(); var coking = CATALOG.reaction("core_coking").orElseThrow();
        double kr = ((Reaction.FirstOrder) resin.law()).k(kelvin), ka = ((Reaction.FirstOrder) asphaltene.law()).k(kelvin);
        double coresR = resin.makes().getFirst().ratio(), coresA = asphaltene.makes().getFirst().ratio(), cokeShare = coking.makes().getFirst().ratio();
        double limit = ((Reaction.Transfer) coking.law()).limit().orElseThrow().factor();
        double[] m = new double[n], r = new double[n], a = new double[n], cores = new double[n], over = new double[n], given = new double[n], w = new double[n];
        for (int s = 0; s < n; s++) w[s] = species.get(s).hydrogenShare();
        double feed = 0, coke = 0, molesIn = 0;
        for (int s = 0; s < n; s++) if (feedKg[s] > 0) {
            feed += feedKg[s]; molesIn += feedKg[s] / species.get(s).molarMass();
            r[s] = feedKg[s] * content[resinTag][s]; a[s] = feedKg[s] * content[asphalteneTag][s]; m[s] = feedKg[s] - r[s] - a[s];
        }
        var leaves = new boolean[n];
        if (vapourFrom != null) { double from = species.get(index(species, vapourFrom)).carbon(); for (int s = 0; s < n; s++) leaves[s] = !(species.get(s).cut() && species.get(s).carbon() >= from); }
        int count = t.reactantCount(); var k = new double[count];
        for (int c = 0; c < count; c++) k[c] = t.rate(c, kelvin);
        for (double time = 0; time < seconds; time += dt) {
            double[] add = new double[n], addGiven = new double[n];
            for (int c = 0; c < count; c++) {
                int s = t.reactant(c);
                double dM = m[s] * (1 - Math.exp(-k[c] * dt)), dR = r[s] * (1 - Math.exp(-kr * dt)), dA = a[s] * (1 - Math.exp(-ka * dt));
                double goes = m[s] > 0 ? given[s] * dM / m[s] : 0; given[s] -= goes; m[s] -= dM; r[s] -= dR; a[s] -= dA; cores[s] += coresR * dR + coresA * dA;
                double cracked = dM + (1 - coresR) * dR + (1 - coresA) * dA;
                for (int j = 0; j < n; j++) { double y = t.yield(c, j); if (y == 0) continue; add[j] += cracked * y; addGiven[j] += goes * y + cracked * y * (w[j] - w[s]); }
            }
            for (int j = 0; j < n; j++) { m[j] += add[j]; given[j] += addGiven[j]; }
            double allCores = 0, allResins = 0; for (int s = 0; s < n; s++) { allCores += cores[s]; allResins += r[s]; }
            double excess = allCores - limit * allResins;
            if (excess > 0) for (int s = 0; s < n; s++) { if (cores[s] == 0) continue; double part = cores[s] / allCores * excess; cores[s] -= part; m[s] += (1 - cokeShare) * part; coke += cokeShare * part; }
            for (int s = 0; s < n; s++) if (leaves[s]) { over[s] += m[s]; m[s] = 0; }
        }
        var yields = new double[n]; double total = coke, molesOut = 0, hydrogen = 0;
        for (int s = 0; s < n; s++) { double kg = m[s] + r[s] + a[s] + cores[s] + over[s]; yields[s] = kg / feed; total += kg; molesOut += kg / species.get(s).molarMass(); hydrogen += given[s]; }
        return new Outcome(yields, coke / feed, t.law().heatJoulePerMoleMade() * (molesOut - molesIn) / feed, hydrogen / feed, total / feed - 1);
    }

    @Test void theSixCasesMeetTheFixture() {
        var t = table(); var species = t.species(); var feed = residue();
        var cases = FIXTURE.getAsJsonArray("cases");
        assertEquals(6, cases.size());
        for (var e : cases) {
            var c = e.getAsJsonObject(); String label = c.get("label").getAsString();
            var o = run(t, feed, c.get("kelvin").getAsDouble(), c.get("seconds").getAsDouble(), c.get("step_seconds").getAsDouble(), c.get("vapour_below").isJsonNull() ? null : c.get("vapour_below").getAsString());
            var yields = c.getAsJsonObject("yields");
            for (int s = 0; s < species.size(); s++) {
                String id = species.get(s).id();
                double expected = yields.has(id) ? yields.get(id).getAsDouble() : 0;
                assertEquals(expected, o.yields()[s], 1e-9 * Math.abs(expected) + 1e-15, label + ": " + id);
            }
            assertEquals(c.get("coke").getAsDouble(), o.coke(), 1e-9 * c.get("coke").getAsDouble() + 1e-15, label + ": coke");
            relative(c.get("heat_joule_per_kg_feed").getAsDouble(), o.heat(), 1e-9, label + ": heat");
            relative(c.get("hydrogen_given_per_kg_feed").getAsDouble(), o.hydrogenGiven(), 1e-9, label + ": hydrogen given");
            assertEquals(0, o.massError(), 1e-13, label + ": mass closes");
        }
    }

    private static Cracking.Species species(String id, double carbon, double hydrogen, double molarMass, boolean cut) { return new Cracking.Species(id, carbon, hydrogen, molarMass, cut); }

    @Test void theRulesHoldOnOtherLists() {
        var law = law(); var bundled = table().species();
        var light = new ArrayList<Cracking.Species>(); for (var s : bundled) if (!s.id().equals("N-pentane")) light.add(s);
        var noPentane = Cracking.of(law, light); rules(noPentane);
        int pc01 = index(light, "crude_pc01");
        for (int c = 0; c < noPentane.reactantCount(); c++) {
            if (noPentane.reactant(c) == pc01) { assertEquals(0, noPentane.kept(c) == 0 ? 0 : sum(noPentane, c, light, false), 1e-15, "crude_pc01's one fragment lands on itself: all gas"); continue; }
            assertTrue(noPentane.yield(c, pc01) > 0, "the fragments of 5 carbons land on the lightest cut");
        }
        assertEquals(.07 / table().kept(table().reactantOf("crude_pc08")), sum(table(), table().reactantOf("crude_pc08"), bundled, true), 1e-14, "the gas share of the kept mass");

        var noEthylene = new ArrayList<Cracking.Species>(); for (var s : bundled) if (!s.id().equals("Ethylene")) noEthylene.add(s);
        var t = Cracking.of(law, noEthylene); rules(t);
        int c08 = t.reactantOf("crude_pc08"), methane = index(noEthylene, "Methane"), butane = index(noEthylene, "N-butane");
        assertEquals(.30 / .18, t.yield(c08, methane) / t.yield(c08, butane), 1e-12, "the other three keep their proportions");
        assertEquals(.07 / t.kept(c08), sum(t, c08, noEthylene, true), 1e-14, "ethylene's share goes to the other three");

        var noGas = new ArrayList<Cracking.Species>(); for (var s : bundled) if (law.gas().stream().noneMatch(g -> g.compound().equals(s.id()))) noGas.add(s);
        var none = Cracking.of(law, noGas); rules(none);
        for (int c = 0; c < none.reactantCount(); c++) assertEquals(0, sum(none, c, noGas, true), "gamma 0");

        var withShort = new ArrayList<>(bundled); withShort.add(species("short_cut", 5.2, 12, .0725, true));
        var shortTable = Cracking.of(law, withShort); rules(shortTable);
        int c = shortTable.reactantOf("short_cut");
        assertEquals(1, shortTable.kept(c), "nothing lands on a cut with no fragment");
        assertEquals(1, sum(shortTable, c, withShort, true), 1e-15, "a cut of 5.2 carbons is all gas");
        assertEquals(.30, shortTable.yield(c, index(withShort, "Methane")), 1e-15);
        // A datapack cut with no formula is no reactant and no rung.
        var withBlank = new ArrayList<>(bundled); withBlank.add(species("blank_cut", 0, 0, .3, true));
        var blank = Cracking.of(law, withBlank); assertEquals(-1, blank.reactantOf("blank_cut"));
        for (int s : blank.ladder()) assertNotEquals("blank_cut", withBlank.get(s).id());
        rules(blank);
    }
    /** The gas part ({@code gas}) or the liquid part of reactant {@code c}'s row. */
    private static double sum(Cracking.Table t, int c, List<Cracking.Species> species, boolean gas) {
        double out = 0;
        for (int s = 0; s < species.size(); s++) { String id = species.get(s).id(); boolean isGas = t.law().gas().stream().anyMatch(g -> g.compound().equals(id)); if (isGas == gas) out += t.yield(c, s); }
        return out;
    }
}
