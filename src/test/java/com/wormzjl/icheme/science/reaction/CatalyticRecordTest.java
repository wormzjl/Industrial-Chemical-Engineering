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
 * (tools/catalyst-law/catalyst-law.json, its {@code constants} block, copied here at 17 digits and converted to SI) to 1e-12;
 * each invalid field is refused naming it; a catalytic record on another site, and another law on {@code catalyst_bed}, are
 * refused; no island, plan or site reads a catalytic record.
 */
class CatalyticRecordTest {
    private static final String ROOT = "data/icheme/materials/";
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();

    // The fixture's constants block (law check, K0 of 2026-12-12), at 17 digits.
    private static final double ORDER_H2 = 0.45, RATIO_POWER = 0.2, E_S = 95000, KH2S_370C = 48097.5, KH2S_HEAT = 2761;
    private static final double LUMP_EASY = 1.9412782895621978, HINDERED = 0.3355487703110469, REFRACTORY = 0.11512218865205388, K_BOUND = 0.03302995599096492;
    private static final double MA_CH2 = 0.00014821699300748118, BOUND_CARRIER_NM = 2.6222387329421397, BOUND_CAP = 0.2;
    private static final double FREE_VANADIUM = 0.034269479193250414, NICKEL_FACTOR = 0.06467270065773574, ASPHALTENE = 0.00298095798704173;
    private static final double K_NF = 0.0015644539896948197, K_NB = 6.922865780363948e-05, N_CAP = 0.02, E_N = 105000, ORDER_N = 1;
    private static final double E_M = 125520, T_M = 653.15, E_A = 160000, R = 8.314462;
    /** (cm³/(g s))(cm³/mol)^0.45 to (m³/(kg s))(m³/mol)^0.45; cm³/(g s) to m³/(kg s). */
    private static final double S_UNIT = 1e-3 * Math.pow(1e-6, ORDER_H2), CM3G = 1e-3;

    private static Catalytic law(String id) {
        var r = CATALOG.reaction(id).orElseThrow(() -> new AssertionError(id));
        assertEquals(Set.of(Reaction.Site.CATALYST_BED), r.sites(), id);
        assertTrue(r.uses().isEmpty() && r.makes().isEmpty(), id + ": no tag of the tag pass");
        assertEquals(id + (id.equals("denitrogenation") ? "-r2" : "-r1"), r.revision(), id + ": denitrogenation at r2 since the law check counted each promoter by its own molar mass (K2)");
        assertTrue(r.source().contains("batch 2026-12-12-catalyst-records".replace("batch ", "Batch ")), id);
        return (Catalytic) r.law();
    }
    private static void near(double expected, double actual, String what) { assertEquals(expected, actual, 1e-12 * Math.abs(expected), what); }

    @Test void theBundledCatalyticRecordsCarryTheFixturesConstants() {
        var ids = CATALOG.reactions().stream().filter(r -> r.law() instanceof Catalytic).map(Reaction::id).toList();
        assertEquals(List.of("asphaltene_conversion", "demetallation_nickel", "demetallation_vanadium", "denitrogenation", "denitrogenation_bound", "desulfurisation_bound", "desulfurisation_easy",
                "desulfurisation_hindered", "desulfurisation_refractory", "hydrocracking", "saturation"), ids);
        record Sulfur(String id, Optional<String> part, double constant, double direct) {}
        for (var s : List.of(new Sulfur("desulfurisation_easy", Optional.empty(), LUMP_EASY, .85), new Sulfur("desulfurisation_hindered", Optional.of("hindered_sulfur"), HINDERED, .55),
                new Sulfur("desulfurisation_refractory", Optional.of("refractory_sulfur"), REFRACTORY, .3), new Sulfur("desulfurisation_bound", Optional.empty(), K_BOUND, .5))) {
            var l = law(s.id());
            assertEquals(Family.DESULFURISATION, l.family(), s.id());
            assertEquals(Optional.of("sulfur"), l.consumes(), s.id()); assertEquals(s.part(), l.part(), s.id()); assertEquals(Optional.of("HydrogenSulfide"), l.makes(), s.id());
            near(s.constant() * S_UNIT, l.constant(), s.id() + " constant");
            assertEquals(633.15, l.referenceKelvin(), s.id()); assertEquals(E_S, l.activationJoulePerMole(), s.id());
            assertEquals(ORDER_H2, l.hydrogenOrder(), s.id()); assertEquals(RATIO_POWER, l.ratioPower(), s.id());
            near(MA_CH2 * 1e6, l.hydrogenReferenceConcentration(), s.id() + " Ma's hydrogen");
            near(KH2S_370C * 1e-6, l.hydrogenSulfideConstant(), s.id() + " K_H2S"); assertEquals(643.15, l.hydrogenSulfideReferenceKelvin(), s.id()); assertEquals(KH2S_HEAT, l.hydrogenSulfideHeat(), s.id());
            assertEquals(0, l.nitrogenConstant(), s.id() + ": no nitrogen term on the sulfur (K0)");
            assertEquals(s.direct(), l.directShare(), s.id()); assertEquals(60400, l.heatJoulePerMoleHydrogen(), s.id());
            boolean easy = s.id().equals("desulfurisation_easy");
            assertEquals(easy ? 3 : 0, l.hydrogenPerUnit(), s.id()); assertEquals(easy ? 0 : 2, l.hydrogenDirect(), s.id()); assertEquals(easy ? 0 : 5, l.hydrogenHydrogenation(), s.id());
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
            assertEquals(633.15, l.referenceKelvin(), id); assertEquals(E_N, l.activationJoulePerMole(), id); assertEquals(ORDER_N, l.hydrogenOrder(), id);
            assertEquals(0, l.hydrogenReferenceConcentration(), id); assertEquals(0, l.ratioPower(), id); assertEquals(0, l.hydrogenSulfideConstant(), id); assertEquals(0, l.nitrogenConstant(), id);
            assertEquals(6, l.hydrogenPerUnit(), id); assertEquals(64900, l.heatJoulePerMoleHydrogen(), id); assertEquals("nickel_molybdenum_1994", l.referenceCatalyst(), id);
            assertEquals(held ? Optional.of(new Catalytic.Bound(N_CAP, List.of("resins", "asphaltenes"))) : Optional.empty(), l.bound(), id);
            if (held) near(BOUND_CARRIER_NM * 1e-9, l.size().diameterMetres(), id); else assertTrue(l.size().ownMolecule(), id);
        }
        for (var metal : List.of("vanadium", "nickel")) {
            var l = law("demetallation_" + metal);
            assertEquals(Family.DEMETALLATION, l.family()); assertEquals(Optional.of(metal), l.consumes()); assertTrue(l.part().isEmpty() && l.makes().isEmpty());
            near(FREE_VANADIUM * (metal.equals("nickel") ? NICKEL_FACTOR : 1) * CM3G, l.constant(), metal);
            assertEquals(T_M, l.referenceKelvin()); assertEquals(E_M, l.activationJoulePerMole()); assertEquals(0, l.hydrogenOrder());
            near(1.5e-9, l.size().diameterMetres(), metal); assertEquals(0, l.hydrogenSulfideConstant());
        }
        var asphaltene = law("asphaltene_conversion");
        assertEquals(Optional.of("asphaltenes"), asphaltene.consumes()); assertEquals(Optional.of("resins"), asphaltene.becomes());
        assertEquals(List.of("asphaltene_nickel", "asphaltene_vanadium"), asphaltene.carried());
        near(ASPHALTENE * CM3G, asphaltene.constant(), "asphaltene"); assertEquals(E_A, asphaltene.activationJoulePerMole()); near(5e-9, asphaltene.size().diameterMetres(), "clusters");
        var saturation = law("saturation");
        near(-Math.log(1 - .13) * 1.67 / 3600, saturation.constant(), "saturation: 13 % of the way at 1.67 per hour");
        assertEquals(618.15, saturation.referenceKelvin()); assertEquals(50500, saturation.activationJoulePerMole()); assertEquals(1, saturation.hydrogenOrder());
        assertEquals(new Catalytic.Saturation(2, 62000, 663.15, 4e6, 5e6, "hydrogen_taken"), saturation.saturation().orElseThrow(), "the reference hydrogen 5 MPa (law.mjs SAT.p0)");
        assertEquals(Optional.of("hydrogen_given"), saturation.consumes());
        var cracking = law("hydrocracking");
        assertTrue(cracking.consumes().isEmpty());
        near(0.9906e7 * Math.exp(-10620 / 653.15) / 3600, cracking.constant(), "Mohanty's rate at 380 C");
        near(10620 * R, cracking.activationJoulePerMole(), "88 kJ/mol"); near(.6e6, cracking.nitrogenConstant(), "0.6 per mg/kg");
        assertEquals(new Catalytic.Kernel(638, .1), cracking.kernel().orElseThrow()); assertEquals(42000, cracking.heatJoulePerMoleHydrogen());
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
        refused(changed(a, law(l -> l.remove("becomes"))), a, "law.becomes: exactly for asphaltene_conversion");
        refused(changed(a, law(l -> l.add("carried", JsonParser.parseString("[\"nickel\"]")))), a, "law.carried: nickel is no part tag");
        refused(changed(c, law(l -> l.addProperty("consumes", "sulfur"))), c, "law.consumes: a tag for every family but hydrocracking");
        refused(changed(c, law(l -> l.getAsJsonObject("kernel").addProperty("ammonia_weight", 2))), c, "law.kernel.ammonia_weight: ");
        // A catalytic record uses and makes no tag of the tag pass.
        refused(changed(h, o -> o.add("uses", JsonParser.parseString("[{\"tag\":\"sulfur\",\"ratio\":1}]"))), h, "uses: a catalytic record uses no tags");
    }

    @Test void theCatalystBedIsACatalyticRecordsSiteAlone() {
        String h = "reactions/desulfurisation_hindered.json";
        refused(changed(h, o -> o.add("sites", JsonParser.parseString("[\"vessel\"]"))), h, "sites: a catalytic record acts at catalyst_bed alone");
        refused(changed(h, o -> o.add("sites", JsonParser.parseString("[\"catalyst_bed\",\"vessel\"]"))), h, "sites: a catalytic record acts at catalyst_bed alone");
        String other = "reactions/chloride_hydrolysis.json";
        refused(changed(other, o -> o.add("sites", JsonParser.parseString("[\"catalyst_bed\"]"))), other, "sites: only a catalytic record acts at catalyst_bed");
        // The record itself refuses the same, whatever reads it.
        var l = law("desulfurisation_easy");
        assertThrows(IllegalArgumentException.class, () -> new Reaction("x", "x-r1", "s", List.of(), List.of(), l, new Reaction.Window(0, false, false, false), Set.of(Reaction.Site.VESSEL)));
        assertThrows(IllegalArgumentException.class, () -> new Reaction("x", "x-r1", "s", List.of(new Reaction.Use("sulfur", 1)), List.of(),
                new Reaction.FirstOrder(1, 300, 0), new Reaction.Window(0, false, false, false), Set.of(Reaction.Site.CATALYST_BED)));
    }
}
