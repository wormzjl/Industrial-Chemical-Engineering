package com.wormzjl.icheme.science.catalyst;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Objects;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code science/catalyst} against the law check's fixture: every pellet field of
 * every fixture design, the reference design record through {@link Pellet#of}, the effectiveness case, the coke levels and
 * the wear case's steps of the bed's one state and the law check's constants, at a relative 1e-9 (the fixture is JavaScript's {@code Math}; this code is
 * {@code DeterministicMath}). The fixture is a byte-for-byte copy of {@code tools/catalyst-law/catalyst-law.json}.
 */
public final class CatalystLawFixtureTest {
    /** The copy of the law check's fixture in this class's resource folder. */
    static final String FIXTURE = "catalyst-law.json";
    private static final JsonObject LAW = read();
    private static final JsonObject CONSTANTS = LAW.getAsJsonObject("constants"), CASES = LAW.getAsJsonObject("cases");
    private static final CatalystCatalog CATALOG = MaterialCatalog.bundled().catalysts();

    private static JsonObject read() {
        try (InputStream in = CatalystLawFixtureTest.class.getResourceAsStream(FIXTURE)) {
            return JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in, FIXTURE), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) { throw new AssertionError(e); }
    }
    private static void near(double expected, double actual, String what) {
        assertEquals(expected, actual, 1e-9 * Math.abs(expected) + 1e-300, what);
    }
    private static double d(JsonObject o, String key) { return o.get(key).getAsDouble(); }

    /** A fixture design (law units: mm, cm³/g, nm, oxide mass shares) as a finished-texture design. */
    static CatalystDesign design(String name, JsonObject d) {
        var loadings = new ArrayList<CatalystDesign.Loading>();
        loadings.add(new CatalystDesign.Loading("molybdenum", d(d, "MoO3")));
        if (d(d, "prom") > 0) loadings.add(new CatalystDesign.Loading(d.has("pair") && d.get("pair").getAsString().equals("Co") ? "cobalt" : "nickel", d(d, "prom")));
        var form = CatalystDesign.Form.valueOf(d.get("shape").getAsString().toUpperCase(java.util.Locale.ROOT));
        return CatalystDesign.checked(new CatalystDesign(name, form, d(d, "dp") * 1e-3, 3, Optional.of("gamma_alumina"), d(d, "Vp") * 1e-3,
                d(d, "dpore") * 1e-9, d(d, "macro"), loadings, CatalystDesign.Additives.NONE,
                d.has("typeII") ? CatalystDesign.Preparation.CHELATED : CatalystDesign.Preparation.STANDARD, Optional.empty(),
                CatalystDesign.Delivery.OXIDE, CatalystDesign.Texture.FINISHED));
    }
    public static Pellet pellet(String name) { return Pellet.of(design(name, CASES.getAsJsonObject("pellets").getAsJsonObject(name).getAsJsonObject("design")), CATALOG); }

    private static void samePellet(JsonObject out, Pellet p, String name) {
        near(d(out, "S"), p.surface() / 1000, name + " S");
        near(d(out, "Vp"), p.poreVolume() * 1e3, name + " Vp");
        near(d(out, "dpore"), p.poreDiameter() * 1e9, name + " dpore");
        assertEquals(d(out, "macro"), p.macroporeShare(), name + " macro");
        near(d(out, "epsP"), p.porosity(), name + " epsP");
        near(d(out, "rhoP"), p.pelletDensity(), name + " rhoP");
        near(d(out, "bulk"), p.bulkDensity(), name + " bulk");
        near(d(out, "void"), p.bedVoid(), name + " void");
        near(d(out, "L"), p.length(), name + " L");
        near(d(out, "theta"), p.cover(), name + " theta");
        near(d(out, "promoterRatio"), p.promoterRatio(), name + " promoterRatio");
        near(d(out, "sites"), p.sites(), name + " sites");
        near(d(out, "direct"), p.direct(), name + " direct");
        near(d(out, "hydrogenation"), p.hydrogenation(), name + " hydrogenation");
        near(d(out, "kH2S"), p.hydrogenSulfide(), name + " kH2S");
    }

    @Test void theFixtureIsTheLawChecksOwn() throws IOException {
        byte[] tool = Files.readAllBytes(Path.of("tools/catalyst-law/catalyst-law.json"));
        try (InputStream in = CatalystLawFixtureTest.class.getResourceAsStream(FIXTURE)) {
            assertArrayEquals(tool, Objects.requireNonNull(in).readAllBytes(), "copy tools/catalyst-law/catalyst-law.json here byte for byte");
        }
    }

    @Test void everyFixturePelletIsReproduced() {
        for (var e : CASES.getAsJsonObject("pellets").entrySet()) samePellet(e.getValue().getAsJsonObject().getAsJsonObject("out"), pellet(e.getKey()), e.getKey());
    }

    @Test void theReferenceRecordIsTheFixturesReferencePellet() {
        var record = CATALOG.designs().get("nickel_molybdenum_1994");
        assertEquals(CatalystDesign.Texture.FINISHED, record.design().texture());
        samePellet(CASES.getAsJsonObject("pellets").getAsJsonObject("reference").getAsJsonObject("out"), Pellet.of(record.design(), CATALOG), "nickel_molybdenum_1994");
    }

    @Test void effectivenessMatches() {
        var a = pellet("A");
        for (var e : CASES.getAsJsonArray("effectiveness")) {
            var c = e.getAsJsonObject();
            String what = "size " + d(c, "size") + " nm at " + d(c, "T");
            double size = d(c, "size") * 1e-9;
            double bulk = PoreDiffusion.bulk(d(c, "T"), d(c, "muL"), size);
            near(d(c, "bulkDiffusivity"), bulk, what + " bulk");
            double effective = PoreDiffusion.effective(bulk, a, size, a.poreDiameter());
            near(d(c, "effectiveDiffusivity"), effective, what + " effective");
            near(d(c, "effectiveness"), PoreDiffusion.effectiveness(a, d(c, "k") * 1e-3, effective), what + " effectiveness");
        }
    }

    @Test void cokeLevelsMatch() {
        double referenceSites = d(CASES.getAsJsonObject("pellets").getAsJsonObject("reference").getAsJsonObject("out"), "sites");
        for (var e : CASES.getAsJsonArray("cokeLevels")) {
            var c = e.getAsJsonObject();
            String what = c.get("name").getAsString();
            var level = CokeLaw.level(d(c, "S") * 1000, d(c, "sites") / referenceSites, d(c, "asphaltenes"), d(c, "resins"), d(c, "hydrogenAgainstReference"), d(c, "T"));
            near(d(c, "level"), level.level(), what + " level");
            near(d(c, "aging"), level.hardening(), what + " hardening");
            near(d(c, "covered"), CokeLaw.covered(d(c, "S") * 1000), what + " covering coke");
        }
    }

    /**
     * The wear case: pellet A on the residue at its stated properties, the fixture's {@code slices} (1: one state for the
     * bed, as a zone has), the trace's steps of {@code stepHours}, a fresh state at {@link CokeLaw#FAST} of the level. The
     * loop is the law check's {@code life} without its hold (here it is the test's, so
     * that {@link Wear#pass} and {@link Wear#lay} are checked as the bed solve and the life call them).
     */
    @Test void theWearCasesStepsMatch() {
        var wear = CASES.getAsJsonObject("wear");
        var feed = wear.getAsJsonObject("feed");
        double metalIn = 0;
        JsonArray w = feed.getAsJsonArray("w");
        for (int i = 0; i < w.size(); i++) {
            double x = w.get(i).getAsDouble();
            metalIn += x * (feed.getAsJsonArray("nickel").get(i).getAsDouble() + feed.getAsJsonArray("vanadium").get(i).getAsDouble());
        }
        var classes = new ArrayList<Wear.MetalClass>();
        for (var e : wear.getAsJsonArray("classes")) {
            var c = e.getAsJsonObject();
            classes.add(new Wear.MetalClass(c.get("metal").getAsString().equals("V") ? Wear.Metal.VANADIUM : Wear.Metal.NICKEL, d(c, "share"), d(c, "d") * 1e-9,
                    c.has("asph") && c.get("asph").getAsBoolean()));
        }
        double tM = d(CONSTANTS, "T_M"), eM = d(CONSTANTS, "E_M"), v = d(CONSTANTS, "freeVanadium") * 1e-3;
        var op = wear.getAsJsonObject("op");
        assertFalse(op.has("wet"));
        var properties = wear.getAsJsonObject("properties");
        var pellet = pellet(wear.get("pellet").getAsString());
        int n = wear.get("slices").getAsInt();
        double kelvin = d(op, "T"), hours = d(wear, "stepHours"), sg = d(properties, "sg"), lhsv = d(op, "lhsv");
        double level = d(wear, "cokeLevel"), hardening = d(wear, "cokeAging");
        double oil = lhsv * 999 * sg / pellet.bulkDensity() * n * hours; // kg of oil per kg of a state's catalyst over a step
        double residence = pellet.bulkDensity() * 3600 / (lhsv * 999 * sg / d(properties, "rhoL")) / n; // kg s/m3 per state
        var c = new Wear.Conditions(kelvin, d(properties, "muL"), 1, residence, oil, hours, level, hardening, new Wear.Rate(v, eM, tM),
                new Wear.Rate(v * d(CONSTANTS, "nickelFactor"), eM, tM), new Wear.Rate(d(CONSTANTS, "asphalteneConversion") * 1e-3, d(CONSTANTS, "E_A"), tM),
                d(CONSTANTS, "D_ASPH") * 1e-9);
        var fresh = CatalystState.fresh(1);
        var states = new ArrayList<CatalystState>();
        for (int s = 0; s < n; s++) states.add(new CatalystState(CokeLaw.FAST * level, 0, 0, 0, 0, 0, 1, 0));
        assertEquals(0, fresh.coke());
        var trace = wear.getAsJsonArray("firstSlice");
        assertTrue(trace.size() > 0);
        for (int k = 0; k < trace.size(); k++) {
            double[] metal = new double[classes.size()];
            for (int q = 0; q < metal.length; q++) metal[q] = metalIn * classes.get(q).share();
            Wear.Pass first = null;
            for (int s = 0; s < n; s++) {
                var pass = Wear.pass(pellet, states.get(s), classes, metal, c);
                states.set(s, Wear.lay(pellet, states.get(s), classes, pass, c));
                // what the bed section did not remove goes on to the next
                for (int q = 0; q < metal.length; q++) metal[q] -= pass.removed()[q];
                if (s == 0) first = pass;
            }
            var t = trace.get(k).getAsJsonObject();
            var st = states.get(0);
            var a = first.activity();
            String what = "step " + k;
            near(d(t, "hours"), st.processHours(), what + " hours");
            near(d(t, "metal"), st.metal(), what + " metal");
            near(d(t, "coke"), st.coke(), what + " coke");
            near(d(t, "aged"), st.hardened(), what + " hardened");
            near(d(t, "mouthMetal"), st.mouthMetal(), what + " mouth metal");
            near(d(t, "mouthShare"), st.mouthShare(), what + " mouth share");
            near(d(t, "mouthFill") + 1, a.mouthFill() + 1, what + " mouth fill");
            near(d(t, "mouthPore"), a.mouthPore() * 1e9, what + " mouth pore");
            near(d(t, "sitesLeft"), a.sites(), what + " sites left");
            for (int q = 0; q < 4; q++) {
                near(t.getAsJsonArray("removed").get(q).getAsDouble(), first.removed()[q], what + " removed " + q);
                near(t.getAsJsonArray("effectiveness").get(q).getAsDouble(), first.effectiveness()[q], what + " effectiveness " + q);
            }
        }
    }

    @Test void theConstantsAreTheLawChecks() {
        near(d(CONSTANTS, "COKE_LAYER"), CokeLaw.LAYER, "COKE_LAYER");
        near(d(CONSTANTS, "COKE_DH"), CokeLaw.ENERGY, "COKE_DH");
        near(d(CONSTANTS, "COKE_H0"), CokeLaw.HALF_CLEAR, "COKE_H0");
        near(d(CONSTANTS, "COKE_F0"), CokeLaw.NO_PRECURSORS, "COKE_F0");
        near(d(CONSTANTS, "COKE_RESIN"), CokeLaw.RESIN, "COKE_RESIN");
        near(d(CONSTANTS, "COKE_AHALF"), CokeLaw.PRECURSOR_HALF, "COKE_AHALF");
        near(d(CONSTANTS, "COKE_SURFACE"), CokeLaw.SURFACE_POWER, "COKE_SURFACE");
        near(d(CONSTANTS, "COKE_COVERED"), CokeLaw.COVERED, "COKE_COVERED");
        near(d(CONSTANTS, "COKE_AGE"), CokeLaw.HARDENING, "COKE_AGE");
        near(d(CONSTANTS, "COKE_AGE_R0"), CokeLaw.HARDENING_FLOOR, "COKE_AGE_R0");
        near(d(CONSTANTS, "VM") * 1e-3, Wear.SULFIDE_VOLUME, "VM");
        near(d(CONSTANTS, "RHOC") * 1e3, Wear.COKE_DENSITY, "RHOC");
        near(d(CONSTANTS, "TAU"), PoreDiffusion.TORTUOSITY, "TAU");
        near(d(CONSTANTS, "COVER"), Activity.COVER, "COVER");
        near(d(CONSTANTS, "COVER_CAP"), Activity.COVER_CAP, "COVER_CAP");
        near(d(CONSTANTS, "DEPOSIT_LOSS"), Activity.DEPOSIT_LOSS, "DEPOSIT_LOSS");
        near(d(CONSTANTS, "SHELL_FLOOR"), Wear.SHELL_FLOOR, "SHELL_FLOOR");
        near(d(CONSTANTS, "FAST"), CokeLaw.FAST, "FAST");
        near(d(CONSTANTS, "TAUSLOW"), CokeLaw.SLOW_HOURS, "TAUSLOW");
        near(d(CONSTANTS, "R"), CokeLaw.GAS_CONSTANT, "R");
        near(d(CONSTANTS, "KB"), PoreDiffusion.BOLTZMANN, "KB");
        near(d(CONSTANTS, "NA"), Pellet.AVOGADRO, "NA");
        near(d(CONSTANTS, "PROM_D0"), Pellet.UNPROMOTED_DIRECT, "PROM_D0");
        near(d(CONSTANTS, "PROM_H0"), Pellet.UNPROMOTED_HYDROGENATION, "PROM_H0");
        var chelated = CONSTANTS.getAsJsonObject("CHELATED");
        near(d(chelated, "dds"), Pellet.CHELATED_DIRECT, "CHELATED.dds");
        near(d(chelated, "hyd"), Pellet.CHELATED_HYDROGENATION, "CHELATED.hyd");
        near(d(chelated, "layers"), Pellet.CHELATED_LAYERS, "CHELATED.layers");
        near(d(CONSTANTS.getAsJsonObject("RHO_OXIDE"), "P2O5") * 1e3, Pellet.PHOSPHORUS_PENTOXIDE_DENSITY, "RHO_OXIDE.P2O5");
        // The promoters' oxides by their own formula masses (the phase records), as the law check's PROM_M.
        var promoters = CONSTANTS.getAsJsonObject("promoterMolarMass");
        near(d(promoters, "Ni") * 1e-3, CATALOG.phases().get("nickel").molarMass(), "NiO");
        near(d(promoters, "Co") * 1e-3, CATALOG.phases().get("cobalt").molarMass(), "CoO");
        for (var form : CatalystDesign.Form.values()) {
            var s = CONSTANTS.getAsJsonObject("SHAPES").getAsJsonObject(CatalystJson.name(form));
            near(d(s, "L"), Pellet.shape(form).lengthOverSize(), form + " L");
            near(d(s, "void"), Pellet.shape(form).bedVoid(), form + " void");
        }
    }
}
