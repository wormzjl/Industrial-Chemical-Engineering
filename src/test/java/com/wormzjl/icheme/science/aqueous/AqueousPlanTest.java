package com.wormzjl.icheme.science.aqueous;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.aqueous.AqueousPlan.Algebra;
import com.wormzjl.icheme.science.material.DerivedPairs;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.TagKind;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The water chemistry's records and the plan a system's compounds take from them (batch 2026-12-25-amine-absorption, A1). */
final class AqueousPlanTest {
    static final List<String> TAGS = List.of("ammonium", "bicarbonate", "bisulfide", "acid_chloride", "caustic");
    private static final String FOLDER = "data/icheme/materials/aqueous/";
    private static final Map<String, String> FILES = files();
    static final AqueousRecords RECORDS = AqueousRecords.parse(FILES);

    /** Every file of the records' folder, by its path. */
    private static Map<String, String> files() {
        try (var list = Files.list(Path.of(AqueousPlanTest.class.getClassLoader().getResource(FOLDER).toURI()))) {
            var files = new HashMap<String, String>();
            for (var file : list.toList()) files.put(FOLDER + file.getFileName(), Files.readString(file));
            return files;
        } catch (IOException | URISyntaxException e) { throw new IllegalStateException(e); }
    }

    private static AqueousPlan plan(String... compounds) {
        return AqueousPlan.of(RECORDS, List.of(compounds), TAGS);
    }

    /** The script's {@code plan MDEA NH3 CO2 H2S}, its species in the order of their ids. */
    @Test void theMatrixIsTheScripts() {
        assertEquals("""
                species methyldiethanolamine ammonia carbon_dioxide hydrogen_sulfide p w z
                ammonia_carbamate 0 1 1 0 1 0 -1
                ammonium 0 1 0 0 -1 0 1
                bicarbonate 0 0 1 0 1 1 -1
                bisulfide 0 0 0 1 1 0 -1
                carbonate 0 0 1 0 2 1 -2
                hydrogen_ion 0 0 0 0 -1 0 1
                hydroxide 0 0 0 0 1 1 -1
                methyldiethanolamine_protonated 1 0 0 0 -1 0 1
                """, plan("Water", "Methyldiethanolamine", "Ammonia", "CarbonDioxide", "HydrogenSulfide").matrix());
    }

    @Test void theCompoundsPresentPickTheAlgebra() {
        var plan = plan("Methane", "Monoethanolamine", "Methyldiethanolamine", "Ammonia", "CarbonDioxide", "HydrogenSulfide", "Diethanolamine", "Water");
        int mea = 1, mdea = 2, ammonia = 4, carbon = 8, sulfide = 16, dea = 32;
        assertEquals("", structure(plan, 0));
        assertEquals("ALONE[2] ALONE[4]", structure(plan, ammonia | sulfide));
        assertEquals("ALONE[1] ALONE[3] ALONE[4]", structure(plan, mdea | carbon | sulfide), "an amine without a carbamate couples nothing");
        assertEquals("PAIR[3, 0] ALONE[4]", structure(plan, mea | carbon | sulfide));
        assertEquals("ALONE[1] PAIR[3, 2] ALONE[4]", structure(plan, mdea | ammonia | carbon | sulfide));
        assertEquals("STAR[3, 0, 2, 5]", structure(plan, mea | ammonia | carbon | dea));
        assertEquals("ALONE[0] ALONE[2] ALONE[5]", structure(plan, mea | ammonia | dea));
        assertSame(plan.active(mea | carbon), plan.active(mea | carbon), "a set of compounds is worked out once");
        assertArrayEquals(new int[] {0, 3}, plan.active(mea | carbon).masters);
        assertEquals(6, plan.active(mea | carbon).species.length, "two forms of the amine, two of carbon dioxide, and water's two");
    }

    private static String structure(AqueousPlan plan, int mask) {
        return String.join(" ", plan.parts(mask).stream().map(p -> p.algebra() + java.util.Arrays.toString(p.masters())).toList());
    }

    /** A species of three masters, and one that holds a master twice: neither has a closed form. */
    @Test void anythingElseIsGeneral() {
        var plan = AqueousPlan.of(madeUp(), List.of("Water", "Monoethanolamine", "Ammonia", "CarbonDioxide", "HydrogenSulfide"), TAGS);
        assertEquals("GENERAL[0, 1, 2]", structure(plan, 0b0111));
        assertEquals("GENERAL[3]", structure(plan, 0b1000));
        assertEquals(Algebra.PAIR, plan.parts(0b0101).getFirst().algebra());
    }

    /** The records with an ion of three masters and a double sulfide, no chemistry of the game. */
    static AqueousRecords madeUp() {
        var files = new HashMap<>(FILES);
        add(files, "made_up_product", "{\"type\":\"constant\",\"c\":-14,\"scale\":1}");
        add(files, "made_up_triple", "{\"type\":\"species\",\"masters\":{\"monoethanolamine\":1,\"ammonia\":1,\"carbon_dioxide\":1},\"protons\":1,\"water\":0,\"charge\":-1,\"ion_size_angstrom\":5,\"constants\":{\"made_up_product\":1}}");
        add(files, "made_up_double", "{\"type\":\"species\",\"masters\":{\"hydrogen_sulfide\":2},\"protons\":1,\"water\":0,\"charge\":-1,\"ion_size_angstrom\":5,\"constants\":{\"made_up_product\":1}}");
        return AqueousRecords.parse(files);
    }

    private static void add(Map<String, String> files, String id, String body) {
        files.put(FOLDER + id + ".json", body.replaceFirst("\\{", "{\"schema_version\":1,\"id\":\"" + id + "\",\"revision\":\"r1\",\"source\":\"A test's.\","));
    }

    @Test void aListWithoutAMasterOrWithoutWaterHasNoPlan() {
        assertNull(plan("Methane", "Hydrogen", "Water"));
        assertNull(plan("Ammonia", "HydrogenSulfide"));
        assertNull(AqueousPlan.of(AqueousRecords.NONE, List.of("Ammonia", "Water"), TAGS));
        assertNotNull(plan("Ammonia", "Water"));
    }

    @Test void theHomesAreFoundOnTheListsOfTheSystem() {
        var plan = plan("Methane", "Monoethanolamine", "CarbonDioxide", "MonoethanolamineCarbonDioxide", "HydrogenChloride", "Water");
        int amine = plan.masterOf("Monoethanolamine"), carbon = plan.masterOf("CarbonDioxide"), acid = plan.masterOf("HydrogenChloride");
        assertEquals(1, plan.compound(amine));
        assertEquals(3, plan.bound(carbon, amine));
        assertEquals(TAGS.indexOf("bicarbonate"), plan.tag(carbon));
        assertEquals(TAGS.indexOf("acid_chloride"), plan.tag(acid));
        assertEquals(-1, plan.tag(amine));
        assertEquals(-1, plan.bound(acid, amine));
        assertEquals(-1, plan.masterOf("Ammonia"));
        assertEquals(1, plan.strongIons());
        assertEquals(TAGS.indexOf("caustic"), plan.strongTag(0));
        assertEquals(1, plan.strongCharge(0));
        assertEquals(-1, plan("CarbonDioxide", "Monoethanolamine", "Water").bound(0, 1), "a list without the bound compound");
    }

    /** The revisions of what a plan reads, from the records alone: a pair set's among them, one of another amine's not. */
    @Test void aPlanStatesWhatItRestsOn() {
        String revision = plan("Monoethanolamine", "CarbonDioxide", "Water").revision();
        var stated = List.of(revision.split(","));
        assertTrue(stated.containsAll(List.of("carbonic@carbonic-r1", "monoethanolamine@monoethanolamine-r2", "monoethanolamine_pairs@monoethanolamine_pairs-r1", "bicarbonate@bicarbonate-r1", "caustic@caustic-r1")), revision);
        assertTrue(stated.stream().noneMatch(s -> s.startsWith("diethanolamine") || s.startsWith("ammoni") || s.startsWith("hydrochloric")), revision);
        assertEquals(stated.stream().sorted().distinct().toList(), stated);
        assertEquals(revision, plan("CarbonDioxide", "Water", "Methane", "Monoethanolamine").revision());
        var files = new HashMap<>(FILES);
        files.computeIfPresent(FOLDER + "monoethanolamine_pairs.json", (path, text) -> text.replace("monoethanolamine_pairs-r1", "monoethanolamine_pairs-r2"));
        assertEquals(revision.replace("monoethanolamine_pairs-r1", "monoethanolamine_pairs-r2"),
                AqueousPlan.of(AqueousRecords.parse(files), List.of("Monoethanolamine", "CarbonDioxide", "Water"), TAGS).revision());
    }

    /** The master whose compound the list lacks, and whose ions its tag counts as a charge, is among what the plan rests on. */
    @Test void aPlanStatesTheAcidItCountsAsACharge() {
        assertTrue(TAGS.contains("acid_chloride"));
        for (var list : List.of(List.of("Ammonia", "Water"), List.of("Ammonia", "HydrogenChloride", "Water"))) {
            String revision = plan(list.toArray(String[]::new)).revision();
            assertTrue(revision.contains("hydrogen_chloride@hydrogen_chloride-r"), revision);
        }
    }

    /** A 17th master is refused where the records are read, by its file. */
    @Test void tooManyMastersNameTheirFile() {
        var files = new HashMap<>(FILES);
        for (int i = 0; i < 17; i++) files.put(FOLDER + "zz_" + (char) ('a' + i) + ".json",
                "{\"schema_version\": 1, \"id\": \"zz_" + (char) ('a' + i) + "\", \"revision\": \"r1\", \"type\": \"master\", \"source\": \"made up\", \"compound\": \"Made" + i + "\"}");
        var refusal = assertThrows(IllegalArgumentException.class, () -> AqueousRecords.parse(files));
        assertTrue(refusal.getMessage().contains("/zz_") && refusal.getMessage().contains("at most 16 masters"), refusal.getMessage());
    }

    /** Every compound a record names is one of the game's, and every tag but bicarbonate, which stage A2 adds. */
    @Test void theRecordsNameCompoundsAndTagsOfTheGame() {
        var catalog = MaterialCatalog.bundled();
        var components = catalog.requirePackage("icheme:refinery").components();
        RECORDS.checkComponents(java.util.Set.copyOf(components));
        for (var master : RECORDS.masters().values())
            if (master.ionTag() != null && !master.ionTag().equals("bicarbonate")) assertTrue(catalog.tag(master.ionTag()).isPresent(), master.ionTag());
        assertThrows(IllegalArgumentException.class, () -> RECORDS.checkComponents(java.util.Set.of("Ammonia")));
        assertEquals(TagKind.Ion.CATION, catalog.tag(RECORDS.strongIons().get("caustic").tag()).orElseThrow().ion());
        assertEquals(64, FILES.size());
    }

    /** A list of tags with a hardness needs the record that says whose alkalinity it is; without one the waters would lose it with no word. */
    @Test void aHardnessNeedsItsRecord() {
        var catalog = MaterialCatalog.bundled();
        var tags = new HashMap<String, TagKind>();
        for (var tag : MaterialCatalog.bundled().tags()) tags.put(tag.id(), tag);
        var compounds = java.util.Set.copyOf(catalog.requirePackage("icheme:refinery").components());
        RECORDS.check(compounds, tags);
        var files = new HashMap<>(FILES);
        files.remove(FOLDER + "hardness.json");
        var refusal = assertThrows(IllegalArgumentException.class, () -> AqueousRecords.parse(files).check(compounds, tags));
        assertTrue(refusal.getMessage().contains("the tag hardness needs a record of type hardness"), refusal.getMessage());
        tags.remove("hardness");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> RECORDS.check(compounds, tags)).getMessage().contains("hardness: tag: unknown tag hardness"));
    }

    /** Solid ammonium bisulfide: 0.331 atm of each gas at 25 °C (Lewis 1969); a gas without one of the two drops none, and more pressure drops it warmer. */
    @Test void aSolidFallsOutOfItsGases() {
        var solid = RECORDS.solids().get("ammonium_bisulfide");
        java.util.function.DoubleUnaryOperator both = pascal -> solid.point(m -> pascal);
        assertEquals(298.15, both.applyAsDouble(.331 * 101325), .05);
        assertTrue(both.applyAsDouble(1e5) > both.applyAsDouble(5e4));
        assertEquals(0, solid.point(m -> m.equals("ammonia") ? 1e5 : 0));
    }

    @Test void aRecordThatSaysNoChemistryIsRefusedByFileAndField() {
        refused("bisulfide", "\"charge\": -1", "\"charge\": -2", "charge: masters and water are neutral, so it is -1, got -2");
        refused("bisulfide", "\"sulfide_acid\"", "\"sulfid\"", "bisulfide: constants: unknown sulfid");
        refused("bisulfide", "\"hydrogen_sulfide\": 1", "\"hydrogen_sulfide\": 0", "masters: hydrogen_sulfide needs a count of 1 or more");
        refused("bisulfide", "\"water\"", "\"waters\"", "waters: unknown field");
        refused("ammonia", "\"id\": \"ammonia\"", "\"id\": \"bisulfide\"", "id: duplicate bisulfide");
        refused("ammonia", "\"Ammonia\"", "\"CarbonDioxide\"", "compound: CarbonDioxide has two masters");
        refused("monoethanolamine_pairs", "\"bisulfide\"", "\"monoethanolamine\"", "stated twice");
        refused("carbonic", "\"scale\": 1000", "\"scale\": 0", "scale: must be positive");
        refused("carbonic", "\"source_minimum_kelvin\": 298.15", "\"source_minimum_kelvin\": 598.15", "source_minimum_kelvin: must be below source_maximum_kelvin");
        refused("ammonia_set", "\"minimum_kelvin\": 273.15", "\"minimum_kelvin\": 473.15", "minimum_kelvin: must be below maximum_kelvin");
        refused("ammonia_set", "[\"ammonia\"]", "[\"amonia\"]", "ammonia_set: masters: unknown amonia");
        refused("chloride", "\"pair_range_mol_per_kg\": 3", "\"pair_range_mol_per_kg\": 0", "pair_range_mol_per_kg: must be positive");
        refused("diethanolamine_attack", "\"master\": \"diethanolamine\"", "\"master\": \"ammonia\"", "ammonia is no amine");
        refused("hardness", "\"carbon_dioxide\"", "\"carbonic_acid\"", "hardness: master: unknown carbonic_acid");
        refused("hydrogen_ion", "\"constants\": {}", "\"constants\": {\"carbonic\": 1}", "a chemistry needs the species hydrogen_ion");
    }

    /**
     * Ammonia's record holds the law's own Henry constant (S38), so a vessel's cubic and a tray hold the molecule by one
     * constant: the pair with water meets it at infinite dilution, and no other pair of ammonia is another for it.
     */
    @Test void theCubicHoldsAmmoniaByTheLawsConstant() {
        String refinery = "icheme:refinery";
        var catalog = MaterialCatalog.bundled().withWater(refinery);
        var water = catalog.requirePackage(refinery).water();
        var henry = catalog.henryInWater(refinery, "Ammonia").orElseThrow();
        var law = RECORDS.constants().get(RECORDS.masters().get("ammonia").henry());
        for (double kelvin : new double[]{273.15, 313.15, 383.15, 423.15})
            assertEquals(1, henry.pascal(water, kelvin) * water.molarMass() / law.at(kelvin), 1e-15, kelvin + " K");
        var kernel = DerivedPairs.derive(catalog, refinery, List.of("Ammonia", "Water")).kernel(200, 900, 1, 1e8);
        for (double kelvin : new double[]{313.15, 383.15}) {
            var phase = kernel.newEvaluation();
            kernel.evaluate(kelvin, 3e5, new double[]{1e-9, 1 - 1e-9}, PengRobinsonKernel.Root.LIQUID, kernel.newWorkspace(), phase);
            double cubic = Math.exp(phase.logFugacityCoefficient(0)) * 3e5 * water.molarMass();
            System.out.printf(Locale.ROOT, "ammonia over water at %.2f K, dilute: the cubic's constant over Edwards' %.4f%n", kelvin, cubic / law.at(kelvin));
            assertEquals(1, cubic / law.at(kelvin), .05, kelvin + " K");
        }
        var sources = new HashMap<String, DerivedPairs.Source>();
        for (var pair : DerivedPairs.derive(catalog, refinery, List.of("Ammonia", "HydrogenSulfide", "CarbonDioxide", "Monoethanolamine",
                "Hydrogen", "Methane", "Propane", "crude_pc05", "Water")).pairs())
            if (pair.first().equals("Ammonia")) sources.put(pair.second(), pair.source());
        assertEquals(Map.of("HydrogenSulfide", DerivedPairs.Source.MISSING, "CarbonDioxide", DerivedPairs.Source.MISSING,
                "Monoethanolamine", DerivedPairs.Source.MISSING, "Hydrogen", DerivedPairs.Source.HYDROGEN, "Methane", DerivedPairs.Source.EPPR78,
                "Propane", DerivedPairs.Source.NONPOLAR, "crude_pc05", DerivedPairs.Source.NONPOLAR, "Water", DerivedPairs.Source.HENRY), sources);
    }

    private static void refused(String id, String text, String by, String why) {
        String path = FOLDER + id + ".json";
        assertTrue(FILES.get(path).contains(text), path + " holds " + text);
        var files = new HashMap<>(FILES);
        files.put(path, FILES.get(path).replace(text, by));
        var refusal = assertThrows(IllegalArgumentException.class, () -> AqueousRecords.parse(files));
        assertTrue(refusal.getMessage().contains("aqueous") && refusal.getMessage().contains(why), refusal.getMessage());
    }

    /**
     * S40: what is solved alone in water, by its own constant: a weak one keeps its molecule, sulfur dioxide does not. The bound stands
     * between the strongest of them (monoethanolamine, 3.1e-5 mol/kg) and it (0.013).
     */
    @Test void onlyAStrongEnoughAcidIsSolvedAlone() {
        for (var m : RECORDS.masters().values()) {
            double constant = RECORDS.firstIon(m);
            var alone = plan(m.compound(), "Water");
            assertEquals(m.id().equals("sulfur_dioxide") || m.id().equals("hydrogen_chloride"), alone.ionises(0), m.id() + " " + constant);
            if (alone.ionises(0)) assertTrue(constant > 1e-2, m.id() + " " + constant);
            else assertTrue(constant > 0 && constant < 3.5e-5, m.id() + " " + constant);
        }
    }

    /** Sulfur dioxide as ammonia (S38): the vessel's cubic holds its molecule by the law's own constant, and its other pairs are what they were. */
    @Test void theCubicHoldsSulfurDioxideByTheLawsConstant() {
        String refinery = "icheme:refinery";
        var catalog = MaterialCatalog.bundled().withWater(refinery);
        var water = catalog.requirePackage(refinery).water();
        var law = RECORDS.constants().get(RECORDS.masters().get("sulfur_dioxide").henry());
        var kernel = DerivedPairs.derive(catalog, refinery, List.of("SulfurDioxide", "Water")).kernel(200, 900, 1, 1e8);
        for (double kelvin : new double[] {298.15, 333.15, 373.15}) {
            var phase = kernel.newEvaluation();
            kernel.evaluate(kelvin, 1e5, new double[] {1e-9, 1 - 1e-9}, PengRobinsonKernel.Root.LIQUID, kernel.newWorkspace(), phase);
            assertEquals(1, Math.exp(phase.logFugacityCoefficient(0)) * 1e5 * water.molarMass() / law.at(kelvin), .02, kelvin + " K");
        }
        var sources = new HashMap<String, DerivedPairs.Source>();
        for (var pair : DerivedPairs.derive(catalog, refinery, List.of("SulfurDioxide", "Nitrogen", "Hydrogen", "CarbonDioxide", "HydrogenSulfide",
                "Ammonia", "Propane", "crude_pc05", "Methyldiethanolamine", "Water")).pairs())
            if (pair.first().equals("SulfurDioxide")) sources.put(pair.second(), pair.source());
        assertEquals(Map.of("Nitrogen", DerivedPairs.Source.LIBRARY, "Hydrogen", DerivedPairs.Source.HYDROGEN, "CarbonDioxide", DerivedPairs.Source.EPPR78,
                "HydrogenSulfide", DerivedPairs.Source.MISSING, "Ammonia", DerivedPairs.Source.NONPOLAR, "Propane", DerivedPairs.Source.NONPOLAR,
                "crude_pc05", DerivedPairs.Source.NONPOLAR, "Methyldiethanolamine", DerivedPairs.Source.HOMOMORPH, "Water", DerivedPairs.Source.HENRY), sources);
    }

    /** So with the mercaptans: exact where the pair is fitted, at 25 and 100 C, and within a seventh between, less than their measured values spread. */
    @Test void theCubicHoldsTheMercaptansByTheLawsConstant() {
        String refinery = "icheme:refinery";
        var catalog = MaterialCatalog.bundled().withWater(refinery);
        var water = catalog.requirePackage(refinery).water();
        for (String id : List.of("methyl_mercaptan", "ethyl_mercaptan")) {
            var master = RECORDS.masters().get(id);
            var law = RECORDS.constants().get(master.henry());
            var henry = catalog.henryInWater(refinery, master.compound()).orElseThrow();
            var kernel = DerivedPairs.derive(catalog, refinery, List.of(master.compound(), "Water")).kernel(200, 900, 1, 1e8);
            for (double[] at : new double[][] {{298.15, .001}, {333.15, .15}, {373.15, .001}}) {
                assertEquals(1, henry.pascal(water, at[0]) * water.molarMass() / law.at(at[0]), 1e-8, id + " " + at[0] + " K");
                var phase = kernel.newEvaluation();
                kernel.evaluate(at[0], 1e5, new double[] {1e-9, 1 - 1e-9}, PengRobinsonKernel.Root.LIQUID, kernel.newWorkspace(), phase);
                assertEquals(1, Math.exp(phase.logFugacityCoefficient(0)) * 1e5 * water.molarMass() / law.at(at[0]), at[1], id + " " + at[0] + " K");
            }
        }
    }
}
