package com.wormzjl.icheme.science.reactor;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.catalyst.CokeLaw;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.List;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.science.reactor.FixedPlug.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The law check's plug cases through {@link FixedPlug} on the production laws, at a relative 1e-9 (batch 2026-12-11-catalyst-
 * trickle-bed, K3 part 2): {@code sulfurPlug} with its classes, {@code nitrogenPlug}, {@code bedCut}, {@code residueZone} at hour 0
 * (the fast coke in), every {@code standingRun} column at its seven marks through {@link BedLife#run}, and {@code saturation}'s
 * plugs' reference hydrogen and rate. {@code heldRun} is never read.
 */
class FixedPlugTest {
    private static void near(double expected, double actual, String what) {
        assertEquals(expected, actual, 1e-9 * Math.abs(expected) + 1e-300, what);
    }

    private static Feed feed(JsonObject c) { return Feed.of(c.getAsJsonObject("feed")); }

    private static Op op(JsonObject c) { return Op.of(c.getAsJsonObject("op")); }

    private static Properties properties(JsonObject c) { return Properties.of(c.getAsJsonObject("properties")); }

    @Test void theDieselsSulfurClassesAreTheFixturesRows() {
        var c = CASES.getAsJsonObject("sulfurPlug");
        var f = feed(c);
        var rows = c.getAsJsonObject("classes");
        int cuts = 0;
        for (int i = 0; i < f.w().length; i++) {
            if (f.w()[i] <= 0) continue;
            String id = String.format(java.util.Locale.ROOT, "crude_pc%02d", i + 1);
            var expected = rows.getAsJsonArray(id);
            var classes = sulfurClasses(f, i, "four");
            assertEquals(expected.size(), classes.size(), id);
            for (int k = 0; k < classes.size(); k++) {
                var e = expected.get(k).getAsJsonObject();
                var row = classes.get(k).row();
                String at = id + " class " + k;
                near(d(e, "share") + 1, classes.get(k).share() + 1, at + " share");
                near(d(e, "k360"), row.constant() / CUBIC_CENTIMETRE_PER_GRAM / DeterministicMath.pow(1 / PER_CUBIC_CENTIMETRE, ORDER_H2), at + " constant");
                near(d(e, "size"), classes.get(k).diameter() / NANOMETRE, at + " size, nm");
                near(d(e, "direct"), row.directShare(), at + " direct share");
            }
            cuts++;
        }
        assertEquals(3, cuts);
    }

    @Test void theSulfurPlugIsTheLawChecks() {
        var c = CASES.getAsJsonObject("sulfurPlug");
        assertEquals(STEPS, c.get("steps").getAsInt());
        var f = feed(c);
        var o = op(c);
        var pellet = pellet(c.get("pellet").getAsString());
        var s = sulfur(f, pellet, o, properties(c), i -> sulfurClasses(f, i, o.mode()), fresh(pellet), false);
        var out = c.getAsJsonObject("out");
        near(d(out, "s0"), s.in(), "sulfur in");
        near(d(out, "out"), s.out(), "sulfur out");
        near(d(out, "x"), s.removed(), "removed");
        near(d(out, "eta"), s.effectiveness(), "mean effectiveness");
        near(d(out, "h2"), s.hydrogen(), "hydrogen taken, mol/kg");
    }

    @Test void theNitrogenPlugsAreTheLawChecks() {
        for (String k : List.of("diesel", "residue")) {
            var c = CASES.getAsJsonObject("nitrogenPlug").getAsJsonObject(k);
            var pellet = pellet(c.get("pellet").getAsString());
            var n = nitrogen(feed(c), pellet, op(c), properties(c), fresh(pellet));
            var out = c.getAsJsonObject("out");
            near(d(out, "n0"), n.in(), k + " nitrogen in");
            near(d(out, "out"), n.out(), k + " nitrogen out");
            near(d(out, "x"), n.removed(), k + " removed");
        }
    }

    @Test void theAcidPlugIsTheLawChecks() {
        var c = CASES.getAsJsonObject("acidPlug");
        var pellet = pellet(c.get("pellet").getAsString());
        var a = acids(feed(c), array(c.getAsJsonObject("feed").getAsJsonArray("acid")), pellet, op(c), properties(c), fresh(pellet));
        var out = c.getAsJsonObject("out");
        near(d(out, "a0"), a.in(), "acids in");
        near(d(out, "out"), a.out(), "acids out");
    }

    @Test void theBedCutsTwoFormsAreTheLawChecks() {
        var c = CASES.getAsJsonObject("bedCut");
        var f = feed(c);
        var o = op(c);
        var pellet = pellet(c.get("pellet").getAsString());
        near(d(c, "onePiece"), sulfur(f, pellet, o, properties(c), i -> sulfurClasses(f, i, o.mode()), fresh(pellet), false).out(), "one piece");
        near(d(c, "cutInTwoCapacityFirst"), sulfur(f, pellet, o, properties(c), i -> sulfurClasses(f, i, o.mode()), fresh(pellet), true).out(), "cut in two, the capacity first");
    }

    @Test void theResidueZoneAtHourZeroIsTheLawChecks() {
        var c = CASES.getAsJsonObject("residueZone");
        var run = CASES.getAsJsonObject("standingRun");
        var f = feed(c);
        var classes = metalClasses(run.getAsJsonArray("classes"));
        var life = FixedPlug.life(f, pellet(c.get("pellet").getAsString()), op(c), properties(c), Properties.of(run.getAsJsonObject("cokeReferenceProperties")),
                classes, run.get("slices").getAsInt(), d(run, "stepHours"), 0, new double[]{0});
        assertEquals(1, life.rows().size());
        var r = life.rows().get(0).readings();
        var start = c.getAsJsonObject("start");
        near(d(start, "sulfur"), r.sulfur(), "sulfur");
        near(d(start, "metals"), r.metals(), "metals");
        near(d(start, "nickel"), r.nickel(), "nickel");
        near(d(start, "vanadium"), r.vanadium(), "vanadium");
        near(d(start, "asphaltenes"), r.asphaltenes(), "asphaltenes");
        double[] shares = array(start.getAsJsonArray("classShares"));
        for (int q = 0; q < shares.length; q++) near(shares[q], classes.get(q).share(), "class share " + q);
    }

    @Test void theStandingRunIsTheLawChecksAtEveryMark() {
        var c = CASES.getAsJsonObject("standingRun");
        var f = feed(c);
        var o = op(c);
        var pellet = pellet(c.get("pellet").getAsString());
        var cokeReference = Properties.of(c.getAsJsonObject("cokeReferenceProperties"));
        CokeLaw.Level level = cokeLevel(f, pellet, o, properties(c), cokeReference);
        near(d(c, "cokeLevel"), level.level(), "the coke level");
        near(d(c, "cokeAging"), level.hardening(), "the hardening");
        var course = c.getAsJsonArray("course");
        double[] marks = new double[course.size()];
        for (int k = 0; k < marks.length; k++) marks[k] = d(course.get(k).getAsJsonObject(), "hours");
        var life = FixedPlug.life(f, pellet, o, properties(c), cokeReference, metalClasses(c.getAsJsonArray("classes")), c.get("slices").getAsInt(),
                d(c, "stepHours"), marks[marks.length - 1], marks);
        assertEquals(marks.length, life.rows().size());
        for (int k = 0; k < marks.length; k++) {
            var e = course.get(k).getAsJsonObject();
            var row = life.rows().get(k);
            var r = row.readings();
            String at = "hour " + marks[k];
            near(d(e, "hours"), row.hours(), at);
            near(d(e, "sulfur"), r.sulfur(), at + " sulfur");
            near(d(e, "nitrogen"), r.nitrogen(), at + " nitrogen");
            near(d(e, "metals"), r.metals(), at + " metals");
            near(d(e, "nickel"), r.nickel(), at + " nickel");
            near(d(e, "vanadium"), r.vanadium(), at + " vanadium");
            near(d(e, "asphaltenes"), r.asphaltenes(), at + " asphaltenes");
            near(d(e, "meanSiteActivity"), row.meanSiteActivity(), at + " mean site activity");
            near(d(e, "metalAverage"), row.metalAverage(), at + " metal, mean");
            near(d(e, "metalTop"), row.metalTopZone(), at + " metal, top");
            near(d(e, "cokeAverage"), row.cokeAverage(), at + " coke, mean");
            // the life's states are after the last mark's own step
            if (k == marks.length - 1) near(CokeLaw.harden(d(e, "aged"), level.hardening(), d(c, "stepHours")), life.states().getFirst().hardened(), at + " hardened");
            near(d(e, "mouthPoreTop"), row.mouthPoreTopZone() / NANOMETRE, at + " mouth pore, top, nm");
        }
    }

    /**
     * Saturation's plugs: the reference dissolved hydrogen from {@link Solubility#referenceHydrogen} (the law's reference state),
     * the hydrogen against it, the rate on the record's constant and free sites, the sites the oil leaves and each cut's share down the bed
     * ({@link BedKinetics#saturation}, the nitrogen leaving beside it), at 1e-9; the hydrogen taken against the
     * records' {@code saturable_hydrogen} at their six digits (1e-5).
     */
    @Test void saturationsPlugsAreTheLawChecks() {
        var law = (Reaction.Catalytic) CATALOG.reaction("saturation").orElseThrow().law();
        var saturation = law.saturation().orElseThrow();
        double[] saturable = CATALOG.saturableHydrogen(PACKAGE);
        var names = CATALOG.conservedComponents(PACKAGE);
        for (String k : List.of("plug", "plugOffReference")) {
            var c = CASES.getAsJsonObject("saturation").getAsJsonObject(k);
            var f = feed(c);
            var o = op(c);
            var p = properties(c);
            var pellet = pellet(c.get("pellet").getAsString());
            double standard = p.gravity() * Solubility.WATER_STANDARD_DENSITY;
            double reference = Solubility.referenceHydrogen(saturation.referenceHydrogenPascal(), law.referenceKelvin(), standard);
            if (c.has("referenceProperties"))
                near(saturation.referenceHydrogenPascal() / d(c.getAsJsonObject("referenceProperties"), "henryH2"), reference, k + " reference hydrogen, mol/m3");
            double relative = (o.hydrogenPascal() / p.hydrogenHenry()) / reference;
            var out = c.getAsJsonObject("out");
            near(d(out, "cRel"), relative, k + " hydrogen against the reference");
            double rate = law.constant() * RateTerms.arrhenius(law.activationJoulePerMole(), law.referenceKelvin(), o.kelvin()) * relative
                    * pellet.sites() / REFERENCE.sites() * pellet.hydrogenation();
            near(d(out, "k"), rate * 3600, k + " rate, 1/h");
            double equilibrium = RateTerms.saturationShare(saturation, o.kelvin(), o.hydrogenPascal());
            near(d(out, "eq"), equilibrium, k + " equilibrium share");
            double carried = d(out, "cap"), in = nitrogen(f, pellet, o, p, fresh(pellet)).in(), atom = .014007;
            // the nitrogen left a share s down the bed is the plug's at s of its time; the oil's aromatics hold sites by the whole feed's capacity
            java.util.function.DoubleUnaryOperator free = s -> {
                double left = s > 0 ? nitrogen(f, pellet, new Op(o.kelvin(), o.pascal(), o.hydrogenPascal(), o.lhsv() / s, o.gasToOil(), o.mode(), o.wet()), p, fresh(pellet)).out() : in;
                return RateTerms.nitrogenInhibition(law.nitrogenConstant(), RateTerms.ammoniaWeight(law), left, (in - left) / atom, atom, 1, saturation.aromaticsConstant() * carried * .002016);
            };
            double[] sites = new double[STEPS];
            for (int st = 0; st < STEPS; st++) sites[st] = free.applyAsDouble((st + .5) / STEPS);
            near(out.getAsJsonArray("free").get(0).getAsDouble(), free.applyAsDouble(0), k + " sites free at the top");
            near(out.getAsJsonArray("free").get(1).getAsDouble(), sites[STEPS - 1], k + " sites free in the last step");
            near(d(out, "nitrogenLeft"), nitrogen(f, pellet, o, p, fresh(pellet)).out(), k + " nitrogen left");
            var liquid = new BedKinetics.Liquid(o.kelvin(), p.viscosity(), 1, 0, o.wet());
            double volume = 999 * p.gravity() / (pellet.bulkDensity() * p.density()), step = 3600 / (o.lhsv() * STEPS), y = 0;
            for (int i = 0; i < f.w().length; i++) {
                double held = 0, size = ownDiameter(i);
                var effective = fresh(pellet).effective(size);
                if (f.w()[i] > 0) for (double s : sites) {
                    double half = held + step / 2 * BedKinetics.saturation(saturation, rate * s, volume, equilibrium, held, pellet, effective, liquid, size);
                    held += step * BedKinetics.saturation(saturation, rate * s, volume, equilibrium, half, pellet, effective, liquid, size);
                }
                near(out.getAsJsonArray("shares").get(i).getAsDouble(), held, k + " share of cut " + i);
                y += f.w()[i] * held * saturable[names.indexOf(String.format(java.util.Locale.ROOT, "crude_pc%02d", i + 1))] / .002016 / carried;
            }
            assertEquals(d(out, "y"), y, 1e-5 * d(out, "y"), k + " share reached, on the records' capacities");
            double capacity = 0;
            for (int i = 0; i < f.w().length; i++) {
                String id = String.format(java.util.Locale.ROOT, "crude_pc%02d", i + 1);
                capacity += f.w()[i] * saturable[names.indexOf(id)] / .002016;
            }
            assertEquals(d(out, "cap"), capacity, 1e-5 * d(out, "cap"), k + " capacity from the records, mol/kg");
            assertEquals(d(out, "h2"), y * capacity, 1e-5 * d(out, "h2"), k + " hydrogen taken, mol/kg");
        }
    }
}
