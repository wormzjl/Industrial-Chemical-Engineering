package com.wormzjl.icheme.science.reaction;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.Reaction.Catalytic;
import com.wormzjl.icheme.science.reaction.Reaction.Catalytic.Family;
import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The catalytic records (batch 2026-12-12-catalyst-records, K1): every bundled record loads with the law check's constants
 * (the fixture {@code tools/catalyst-law/catalyst-law.json}, read here from its byte-equal copy in the catalyst tests' resource
 * folder, its {@code constants} block converted to SI) to 1e-12; no fixture constant is copied by hand into this test;
 * each invalid field is refused naming it; a catalytic record on another site, and a law on {@code catalyst_bed} that is neither catalytic nor cracking, are
 * refused; no island, plan or site reads a catalytic record.
 */
class CatalyticRecordTest {
    private static final String ROOT = "data/icheme/materials/";
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();

    /** The law check's fixture, the copy {@code CatalystLawFixtureTest} keeps byte-equal to the tool's (K2). */
    static final String FIXTURE = "com/wormzjl/icheme/science/catalyst/catalyst-law.json";
    private static final JsonObject LAW;
    static {
        try (var in = Objects.requireNonNull(CatalyticRecordTest.class.getClassLoader().getResourceAsStream(FIXTURE), FIXTURE)) {
            LAW = JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("constants");
        } catch (java.io.IOException e) { throw new ExceptionInInitializerError(e); }
    }
    private static double c(String... keys) {
        com.google.gson.JsonElement e = LAW;
        for (var k : keys) e = k.matches("[0-9]+") ? e.getAsJsonArray().get(Integer.parseInt(k)) : e.getAsJsonObject().get(k);
        return e.getAsDouble();
    }
    // The fixture's constants block (law check, K0 of 2026-12-12 and its reference runs since), read from the fixture.
    private static final double ORDER_H2 = c("ORDER_H2"), RATIO_POWER = c("RATIO_POWER"), E_S = c("E_S"), KH2S_370C = c("KH2S_370C"), KH2S_HEAT = c("KH2S_heat");
    private static final double LUMP_EASY = c("lumps", "easy"), HINDERED = c("classConstants360C", "2"), REFRACTORY = c("classConstants360C", "3"), K_BOUND = c("K_BOUND");
    private static final double MA_CH2 = c("maReference", "cH2"), MA_T = c("maReference", "T"), BOUND_CARRIER_NM = c("boundCarrier_nm"), BOUND_CAP = c("BOUND_CAP");
    private static final double FREE_VANADIUM = c("freeVanadium"), NICKEL_FACTOR = c("nickelFactor"), ASPHALTENE = c("asphalteneConversion");
    private static final double K_NF = c("K_NF"), K_NB = c("K_NB"), N_CAP = c("N_CAP"), E_N = c("E_N"), ORDER_N = c("ORDER_N");
    private static final double E_M = c("E_M"), T_M = c("T_M"), E_A = c("E_A"), R = c("R"), D_FREE = c("D_FREE"), D_ASPH = c("D_ASPH"), KERNEL_NITROGEN = c("kernelNitrogen");
    private static final double H2_EASY = c("H2_PER_S", "easy"), H2_DIRECT = c("H2_PER_S", "direct"), H2_HYDROGENATION = c("H2_PER_S", "hyd");
    /** (cm³/(g s))(cm³/mol)^0.45 to (m³/(kg s))(m³/mol)^0.45; cm³/(g s) to m³/(kg s). */
    private static final double S_UNIT = 1e-3 * Math.pow(1e-6, ORDER_H2), CM3G = 1e-3;

    private static Catalytic law(String id) {
        var r = CATALOG.reaction(id).orElseThrow(() -> new AssertionError(id));
        assertEquals(Set.of(Reaction.Site.CATALYST_BED), r.sites(), id);
        assertTrue(r.uses().isEmpty() && r.makes().isEmpty(), id + ": no tag of the tag pass");
        assertEquals(id + switch (id) {
            case "denitrogenation_bound", "desulfurisation_bound", "demetallation_vanadium", "demetallation_nickel" -> "-r3";
            case "denitrogenation", "deoxygenation", "hydrocracking", "saturation" -> "-r2";
            default -> "-r1";
        }, r.revision(), id + ": a revision each time a value moved: each promoter by its own molar mass (K2: the free nitrogen's constant, the bound"
                + " carrier), the bed's wear as one state (the metals' constants), then the coke law's revision (batch 2026-12-25-catalyst-life: r3, and"
                + " deoxygenation's r2) and hydrocracking's light end (batch 2026-12-25-hydroprocessing-light-gas), and"
                + " saturation's sites, steps and pores (batch 2026-12-25-amine-absorption)");
        assertTrue(r.source().contains("batch 2026-12-12-catalyst-records".replace("batch ", "Batch ")), id);
        return (Catalytic) r.law();
    }
    private static void near(double expected, double actual, String what) { assertEquals(expected, actual, 1e-12 * Math.abs(expected), what); }

    @Test void theBundledCatalyticRecordsCarryTheFixturesConstants() {
        var ids = CATALOG.reactions().stream().filter(r -> r.law() instanceof Catalytic).map(Reaction::id).toList();
        assertEquals(List.of("asphaltene_conversion", "demetallation_nickel", "demetallation_vanadium", "denitrogenation", "denitrogenation_bound", "deoxygenation", "desulfurisation_bound", "desulfurisation_easy",
                "desulfurisation_hindered", "desulfurisation_refractory", "hydrocracking", "saturation"), ids);
        record Sulfur(String id, Optional<String> part, double constant, double direct) {}
        for (var s : List.of(new Sulfur("desulfurisation_easy", Optional.empty(), LUMP_EASY, c("DIRECT", "easy")), new Sulfur("desulfurisation_hindered", Optional.of("hindered_sulfur"), HINDERED, c("DIRECT", "hindered")),
                new Sulfur("desulfurisation_refractory", Optional.of("refractory_sulfur"), REFRACTORY, c("DIRECT", "refractory")), new Sulfur("desulfurisation_bound", Optional.empty(), K_BOUND, c("DIRECT", "bound")))) {
            var l = law(s.id());
            assertEquals(Family.DESULFURISATION, l.family(), s.id());
            assertEquals(Optional.of("sulfur"), l.consumes(), s.id()); assertEquals(s.part(), l.part(), s.id()); assertEquals(Optional.of("HydrogenSulfide"), l.makes(), s.id());
            near(s.constant() * S_UNIT, l.constant(), s.id() + " constant");
            assertEquals(MA_T, l.referenceKelvin(), s.id()); assertEquals(E_S, l.activationJoulePerMole(), s.id());
            assertEquals(ORDER_H2, l.hydrogenOrder(), s.id()); assertEquals(RATIO_POWER, l.ratioPower(), s.id());
            near(MA_CH2 * 1e6, l.hydrogenReferenceConcentration(), s.id() + " Ma's hydrogen");
            near(KH2S_370C * 1e-6, l.hydrogenSulfideConstant(), s.id() + " K_H2S"); assertEquals(643.15, l.hydrogenSulfideReferenceKelvin(), s.id()); assertEquals(KH2S_HEAT, l.hydrogenSulfideHeat(), s.id());
            assertEquals(0, l.nitrogenConstant(), s.id() + ": no nitrogen term on the sulfur (K0)");
            assertEquals(s.direct(), l.directShare(), s.id()); assertEquals(60400, l.heatJoulePerMoleHydrogen(), s.id());
            boolean easy = s.id().equals("desulfurisation_easy");
            assertEquals(easy ? H2_EASY : 0, l.hydrogenPerUnit(), s.id()); assertEquals(easy ? 0 : H2_DIRECT, l.hydrogenDirect(), s.id()); assertEquals(easy ? 0 : H2_HYDROGENATION, l.hydrogenHydrogenation(), s.id());
            assertEquals("nickel_molybdenum_1994", l.referenceCatalyst(), s.id());
        }
        var bound = law("desulfurisation_bound");
        assertEquals(new Catalytic.Bound(BOUND_CAP, List.of("resins", "asphaltenes")), bound.bound().orElseThrow());
        near(BOUND_CARRIER_NM * 1e-9, bound.size().diameterMetres(), "the bound class's carrier");
        assertTrue(law("desulfurisation_easy").size().ownMolecule() && law("desulfurisation_easy").bound().isEmpty());
        // Nitrogen (K0 addendum): law.mjs writes K (C_H2 / C_H2 of Ma); the record's constant is K over Ma's hydrogen, absolute, power 1.
        for (var id : List.of("denitrogenation", "denitrogenation_bound")) {
            var l = law(id); boolean held = id.endsWith("bound");
            assertEquals(Family.DENITROGENATION, l.family(), id); assertEquals(Optional.of("nitrogen"), l.consumes(), id); assertTrue(l.part().isEmpty(), id);
            assertEquals(Optional.of("Ammonia"), l.makes(), id); assertEquals(0, l.directShare(), id);
            near((held ? K_NB : K_NF) / MA_CH2 * 1e-3 * 1e-6, l.constant(), id + " constant");
            assertEquals(MA_T, l.referenceKelvin(), id); assertEquals(E_N, l.activationJoulePerMole(), id); assertEquals(ORDER_N, l.hydrogenOrder(), id);
            assertEquals(0, l.hydrogenReferenceConcentration(), id); assertEquals(0, l.ratioPower(), id); assertEquals(0, l.hydrogenSulfideConstant(), id); assertEquals(0, l.nitrogenConstant(), id);
            assertEquals(6, l.hydrogenPerUnit(), id); assertEquals(64900, l.heatJoulePerMoleHydrogen(), id); assertEquals("nickel_molybdenum_1994", l.referenceCatalyst(), id);
            assertEquals(held ? Optional.of(new Catalytic.Bound(N_CAP, List.of("resins", "asphaltenes"))) : Optional.empty(), l.bound(), id);
            if (held) near(BOUND_CARRIER_NM * 1e-9, l.size().diameterMetres(), id); else assertTrue(l.size().ownMolecule(), id);
        }
        // Acids (batch 2026-12-25-acid-removal): on the hydrogenation function, two waters and three hydrogens a group.
        var acids = CATALOG.reaction("deoxygenation").orElseThrow();
        assertEquals("deoxygenation-r2", acids.revision());
        assertEquals(Set.of(Reaction.Site.CATALYST_BED), acids.sites());
        var acid = (Catalytic) acids.law();
        assertEquals(Family.DEOXYGENATION, acid.family()); assertEquals(Optional.of("acid"), acid.consumes()); assertEquals(Optional.of("Water"), acid.makes());
        assertEquals(2, acid.family().products); assertEquals(3, acid.hydrogenPerUnit()); assertEquals(45000, acid.heatJoulePerMoleHydrogen());
        near(c("K_ACID") * 1e-3 / Math.pow(MA_CH2 * 1e6, c("ORDER_ACID")), acid.constant(), "acids");
        assertEquals(MA_T, acid.referenceKelvin()); assertEquals(c("E_ACID"), acid.activationJoulePerMole()); assertEquals(c("ORDER_ACID"), acid.hydrogenOrder());
        assertEquals(0, acid.directShare()); assertEquals(0, acid.hydrogenSulfideConstant()); assertTrue(acid.size().ownMolecule() && acid.bound().isEmpty() && acid.part().isEmpty());
        assertEquals("nickel_molybdenum_1994", acid.referenceCatalyst());
        for (var metal : List.of("vanadium", "nickel")) {
            var l = law("demetallation_" + metal);
            assertEquals(Family.DEMETALLATION, l.family()); assertEquals(Optional.of(metal), l.consumes()); assertTrue(l.part().isEmpty() && l.makes().isEmpty());
            near(FREE_VANADIUM * (metal.equals("nickel") ? NICKEL_FACTOR : 1) * CM3G, l.constant(), metal);
            assertEquals(T_M, l.referenceKelvin()); assertEquals(E_M, l.activationJoulePerMole()); assertEquals(0, l.hydrogenOrder());
            near(D_FREE * 1e-9, l.size().diameterMetres(), metal); assertEquals(0, l.hydrogenSulfideConstant());
        }
        var asphaltene = law("asphaltene_conversion");
        assertEquals(Optional.of("asphaltenes"), asphaltene.consumes()); assertEquals(Optional.of("resins"), asphaltene.becomes());
        assertEquals(List.of("asphaltene_nickel", "asphaltene_vanadium"), asphaltene.carried());
        near(ASPHALTENE * CM3G, asphaltene.constant(), "asphaltene"); assertEquals(E_A, asphaltene.activationJoulePerMole()); near(D_ASPH * 1e-9, asphaltene.size().diameterMetres(), "clusters");
        var saturation = law("saturation");
        near(c("SAT", "k") / 3600, saturation.constant(), "saturation: 13 % of the way at 1.67 per hour, the sites and the pores in");
        near(c("SAT", "KN") * c("SAT_RHO") / .014007, saturation.nitrogenConstant(), "1000 L/mol of nitrogen (Girgis and Gates 1991, p. 2046)");
        assertEquals(c("SAT", "T0"), saturation.referenceKelvin()); assertEquals(c("SAT", "E"), saturation.activationJoulePerMole()); assertEquals(1, saturation.hydrogenOrder());
        assertEquals(c("SAT", "dH"), saturation.heatJoulePerMoleHydrogen());
        assertEquals(new Catalytic.Saturation(c("SAT", "n"), c("SAT", "dH"), c("SAT", "Thalf"), c("SAT", "pHalf") * 1e6, c("SAT", "p0") * 1e6, "hydrogen_taken",
                c("SAT", "first"), c("SAT", "later"), c("SAT", "KNH3") / c("SAT", "KN"), c("SAT", "KHC") * c("SAT_RHO") / 5 / .002016), saturation.saturation().orElseThrow(), "the reference hydrogen 5 MPa (law.mjs SAT.p0)");
        assertEquals(Optional.of("hydrogen_given"), saturation.consumes());
        var cracking = law("hydrocracking");
        assertTrue(cracking.consumes().isEmpty());
        near(0.9906e7 * Math.exp(-10620 / 653.15) / 3600, cracking.constant(), "Mohanty's rate at 380 C");
        near(10620 * R, cracking.activationJoulePerMole(), "88 kJ/mol"); near(KERNEL_NITROGEN * 1e6, cracking.nitrogenConstant(), "0.6 per mg/kg");
        assertEquals(new Catalytic.Kernel(638, .1, List.of(new Reaction.Cracking.Gas("Propane", .137), new Reaction.Cracking.Gas("Isobutane", .640),
                new Reaction.Cracking.Gas("N-butane", .223))), cracking.kernel().orElseThrow()); assertEquals(42000, cracking.heatJoulePerMoleHydrogen());
    }

    /** A catalytic record gives no term to an island, a vessel, a heat side, a column bottom or a plan. */
    @Test void noSiteOrPlanReadsACatalyticRecord() {
        var catalytic = CATALOG.reactions().stream().filter(r -> r.law() instanceof Catalytic).toList();
        for (var r : catalytic) for (var site : List.of(Reaction.Site.VESSEL, Reaction.Site.HEAT_SIDE, Reaction.Site.COLUMN_BOTTOM)) assertFalse(r.sites().contains(site), r.id());
        // The tag order and the bundled models with every record: no catalytic record is a step of the tag pass.
        Reaction.order(CATALOG.reactions(), CATALOG.tags().stream().map(com.wormzjl.icheme.science.solute.TagKind::id).toList());
        var model = com.wormzjl.icheme.fluid.support.FluidTestSupport.networkModel();
        for (var tag : List.of("hindered_sulfur", "refractory_sulfur", "asphaltene_nickel", "asphaltene_vanadium", "hydrogen_taken"))
            assertTrue(model.tagModel().tags().stream().anyMatch(t -> t.id().equals(tag)), tag + " on the network model's tag axis");
    }

    private static Map<String, String> changed(String path, Consumer<JsonObject> edit) {
        var resources = new HashMap<>(CATALOG.resources());
        var json = JsonParser.parseString(resources.get(ROOT + path)).getAsJsonObject(); edit.accept(json);
        resources.put(ROOT + path, json.toString()); return resources;
    }
    private static void refused(Map<String, String> resources, String path, String field) {
        var failure = assertThrows(IllegalArgumentException.class, () -> MaterialCatalog.parse(resources));
        assertTrue(failure.getMessage().startsWith(ROOT + path + ": " + field), failure.getMessage());
    }
    private static Consumer<JsonObject> law(Consumer<JsonObject> edit) { return o -> edit.accept(o.getAsJsonObject("law")); }

    @Test void eachInvalidFieldIsRefusedNamingIt() {
        String h = "reactions/desulfurisation_hindered.json", s = "reactions/saturation.json", a = "reactions/asphaltene_conversion.json", c = "reactions/hydrocracking.json";
        refused(changed(h, law(l -> l.addProperty("speed", 1))), h, "law.speed: unknown field");
        refused(changed(h, law(l -> l.addProperty("family", "cracking"))), h, "law.family: ");
        refused(changed(h, law(l -> l.addProperty("consumes", "no_such_tag"))), h, "law.consumes.tag: unknown tag");
        refused(changed(h, law(l -> l.addProperty("part", "asphaltene_nickel"))), h, "law.part: asphaltene_nickel is no part of sulfur");
        refused(changed(h, law(l -> l.addProperty("consumes", "hindered_sulfur"))), h, "law.part: ");
        refused(changed(h, law(l -> l.addProperty("makes", "Hydrogen sulfide gas"))), h, "law.makes: unknown compound");
        refused(changed(h, law(l -> l.addProperty("reference_catalyst", "no_such_design"))), h, "law.reference_catalyst: unknown catalyst design");
        refused(changed(h, law(l -> l.addProperty("constant", 0))), h, "law.constant: ");
        refused(changed(h, law(l -> l.addProperty("direct_share", 1.5))), h, "law.direct_share: ");
        refused(changed(h, law(l -> l.addProperty("activation_joule_per_mole", -1))), h, "law.activation_joule_per_mole: ");
        refused(changed(h, law(l -> l.remove("hydrogen_sulfide_reference_kelvin"))), h, "law.hydrogen_sulfide_reference_kelvin: ");
        refused(changed(h, law(l -> l.addProperty("hydrogen_per_unit", 3))), h, "law.hydrogen_per_unit: either one value or one per route");
        refused(changed(h, law(l -> l.remove("hydrogen_direct"))), h, "law.hydrogen_direct, hydrogen_hydrogenation: both or neither");
        refused(changed(h, law(l -> l.addProperty("size", "small"))), h, "law.size: ");
        refused(changed(h, law(l -> l.add("size", JsonParser.parseString("{\"diameter_metres\":0}")))), h, "law.size: ");
        refused(changed(h, law(l -> l.remove("reference_catalyst"))), h, "law.reference_catalyst: ");
        refused(changed(h, law(l -> l.add("bound", JsonParser.parseString("{\"capacity\":0.2,\"holders\":[\"resins\"]}")))), h, "law.bound: only a desulfurisation or denitrogenation record of no part");
        refused(changed("reactions/desulfurisation_bound.json", law(l -> l.getAsJsonObject("bound").addProperty("capacity", 0))), "reactions/desulfurisation_bound.json", "law.bound.capacity: ");
        refused(changed(s, law(l -> l.remove("saturation"))), s, "law.saturation: exactly for saturation");
        refused(changed(s, law(l -> l.getAsJsonObject("saturation").addProperty("taken", "no_such_tag"))), s, "law.saturation.tag: unknown tag");
        refused(changed(s, law(l -> l.getAsJsonObject("saturation").addProperty("first_step_share", 0))), s, "law.saturation.first_step_share: ");
        refused(changed(s, law(l -> l.getAsJsonObject("saturation").addProperty("later_steps_rate", 1.1))), s, "law.saturation.later_steps_rate: ");
        refused(changed(s, law(l -> l.getAsJsonObject("saturation").addProperty("ammonia_weight", 2))), s, "law.saturation.ammonia_weight: ");
        refused(changed(s, law(l -> l.getAsJsonObject("saturation").addProperty("aromatics_constant", -1))), s, "law.saturation.aromatics_constant: ");
        refused(changed(a, law(l -> l.remove("becomes"))), a, "law.becomes: exactly for asphaltene_conversion");
        refused(changed(a, law(l -> l.add("carried", JsonParser.parseString("[\"nickel\"]")))), a, "law.carried: nickel is no part tag");
        refused(changed(c, law(l -> l.getAsJsonObject("kernel").getAsJsonArray("light_end").get(0).getAsJsonObject().addProperty("share", .2))), c, "law.kernel.light_end: the shares sum to 1");
        refused(changed(c, law(l -> l.getAsJsonObject("kernel").getAsJsonArray("light_end").get(0).getAsJsonObject().addProperty("compound", "Nothing"))), c, "law.kernel.light_end: unknown compound Nothing");
        String t = "reactions/thermal_cracking.json";
        refused(changed(t, law(l -> l.remove("heat_joule_per_mole_hydrogen"))), t, "sites: a cracking law acts at catalyst_bed exactly where");
        refused(changed(t, law(l -> l.getAsJsonArray("gas").get(1).getAsJsonObject().addProperty("saturated", "Nothing"))), t, "law.gas[1].saturated: unknown compound Nothing");
        refused(changed(c, law(l -> l.addProperty("consumes", "sulfur"))), c, "law.consumes: a tag for every family but hydrocracking");
        refused(changed(c, law(l -> l.getAsJsonObject("kernel").addProperty("ammonia_weight", 2))), c, "law.kernel.ammonia_weight: ");
        // A catalytic record uses and makes no tag of the tag pass.
        refused(changed(h, o -> o.add("uses", JsonParser.parseString("[{\"tag\":\"sulfur\",\"ratio\":1}]"))), h, "uses: a catalytic record uses no tags");
    }

    @Test void theCatalystBedIsACatalyticRecordsSiteAlone() {
        String h = "reactions/desulfurisation_hindered.json";
        refused(changed(h, o -> o.add("sites", JsonParser.parseString("[\"vessel\"]"))), h, "sites: a catalytic law acts at catalyst_bed alone");
        refused(changed(h, o -> o.add("sites", JsonParser.parseString("[\"catalyst_bed\",\"vessel\"]"))), h, "sites: a catalytic law acts at catalyst_bed alone");
        String other = "reactions/chloride_hydrolysis.json";
        refused(changed(other, o -> o.add("sites", JsonParser.parseString("[\"catalyst_bed\"]"))), other, "sites: a catalytic law acts at catalyst_bed alone, and of the others only a cracking law acts there");
        // The record itself refuses the same, whatever reads it.
        var l = law("desulfurisation_easy");
        assertThrows(IllegalArgumentException.class, () -> new Reaction("x", "x-r1", "s", List.of(), List.of(), l, new Reaction.Window(0, false, false, false), Set.of(Reaction.Site.VESSEL)));
        assertThrows(IllegalArgumentException.class, () -> new Reaction("x", "x-r1", "s", List.of(new Reaction.Use("sulfur", 1)), List.of(),
                new Reaction.FirstOrder(1, 300, 0), new Reaction.Window(0, false, false, false), Set.of(Reaction.Site.CATALYST_BED)));
    }
}
