package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.Cracking;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link BedCycle} closes every component, tag and the energy: over a thousand cycles with a
 * fixed seed, a feed, a hydrogen rate, a quench and an inlet enthalpy that drift, and a table drawn anew every 50 cycles on
 * every bundled record a bed runs (the catalytic ones and thermal cracking), each cycle's mass in equals the mass out plus the deposit, the sulfur and nitrogen in equal
 * what leaves in the oil plus the hydrogen sulfide and ammonia made, the acids in equal those out plus half the water made, the metals in equal those out plus the deposit, the gas
 * hydrogen consumed equals its four terms, and the energy in plus the heat equals the energy out (1e-12 relative).
 */
class BedCycleConservationTest {
    static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    static final String PACKAGE = "icheme:refinery";

    /** The bed's axis: the light compounds and the twelve cuts, the catalog's tags. */
    static BedTable.Axis axis() {
        var species = CATALOG.crackingSpecies(PACKAGE);
        var names = new ArrayList<String>();
        for (int i = 1; i <= 12; i++) names.add(String.format("crude_pc%02d", i));
        names.addAll(BedTable.COMPOUNDS);
        var mass = new double[names.size()];
        var cut = new boolean[names.size()];
        for (int i = 0; i < names.size(); i++) {
            String id = names.get(i);
            var s = species.stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow(() -> new AssertionError("no species " + id));
            mass[i] = s.molarMass();
            cut[i] = s.cut();
        }
        return BedTable.Axis.of(names, mass, cut, CATALOG.tags());
    }

    static List<Reaction> records() {
        return CATALOG.bedReactions();
    }

    static double hydrogenShare(Cracking.Species s) {
        double h = s.hydrogen() * 1.008, c = s.carbon() * 12.011;
        return h / (c + h);
    }

    /**
     * A table drawn from {@code random}: every record on every cut in two zones, both crackings on the heavier cuts, a quench
     * above the second zone; each zone at one solve temperature and one kernel, the metals at one extent a record, as the solve
     * writes them (the columns of 2026-12-12).
     */
    static BedTable table(BedTable.Axis axis, List<Reaction> records, Random random, double feedFlow, double inletEnthalpy) {
        var species = CATALOG.crackingSpecies(PACKAGE);
        double[] boiling = new double[12]; Double[] lower = new Double[12], upper = new Double[12];
        var pack = CATALOG.requirePackage(PACKAGE);
        double[] share = new double[axis.components().size()];
        for (int i = 0; i < axis.components().size(); i++) {
            String id = axis.components().get(i);
            share[i] = hydrogenShare(species.stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow());
        }
        for (int i = 0; i < 12; i++) {
            String id = axis.components().get(i);
            boiling[i] = pack.properties().stream().filter(p -> p.component().equals(id)).findFirst().orElseThrow().normalBoilingPoint();
            lower[i] = CATALOG.name(id).lowerKelvin(); upper[i] = CATALOG.name(id).upperKelvin();
        }
        var cuts = StangelandKernel.cuts(boiling, lower, upper);
        int[] light = {axis.components().indexOf("N-butane"), axis.components().indexOf("N-pentane")};
        var thermal = BedSolve.Cuts.of(CATALOG, PACKAGE, axis).thermal();
        var zones = new ArrayList<BedTable.Zone>();
        int n = axis.components().size(), words = BedTable.words(n);
        int[] metals = BedTable.metalRecords(records);
        for (int z = 0; z < 2; z++) {
            // a zone in the table's columns (BedTable.Entries): one solve temperature, one kernel, the entries in the cycle's order
            double kelvin = 600 + 80 * random.nextDouble(), b = -.5 + random.nextDouble(), cKernel = .3 + random.nextDouble();
            var rows = new CrackRow[12];
            double[] g = new double[12];
            for (int c = 6; c < 12; c++) {
                rows[c] = StangelandKernel.row(cuts, c, b, cKernel, StangelandKernel.Form.STANGELAND).orElse(null);
                g[c] = rows[c] == null ? Double.NaN : rows[c].hydrogenPerKilogram(share[c], new double[]{share[light[0]], share[light[1]]}, java.util.Arrays.copyOf(share, 12));
            }
            long[] mask = new long[records.size() * words];
            var values = new ArrayList<Double>();
            for (int pass = 0; pass < 2; pass++) {
                for (int r = 0; r < records.size(); r++) {
                    if (!(records.get(r).law() instanceof Reaction.Catalytic law)) continue;
                    boolean classes = law.family().freesCompound();
                    if (pass == 0 ? !classes : law.family() != Reaction.Catalytic.Family.SATURATION) continue;
                    for (int c = 0; c < 12; c++) {
                        BedTable.set(mask, r, words, c);
                        if (pass == 0) {
                            values.add(3 * random.nextDouble());
                            values.add(law.hydrogenPerUnit() > 0 ? law.hydrogenPerUnit() : law.hydrogenDirect() + (law.hydrogenHydrogenation() - law.hydrogenDirect()) * random.nextDouble());
                        } else values.add(.02 * random.nextDouble());
                    }
                }
            }
            for (int r : metals) {
                if (r < 0) continue;
                values.add(3 * random.nextDouble());
                for (int c = 0; c < 12; c++) BedTable.set(mask, r, words, c);
            }
            for (int r = 0; r < records.size(); r++) {
                boolean heat = records.get(r).law() instanceof Reaction.Cracking;
                if (!heat && ((Reaction.Catalytic) records.get(r).law()).family() != Reaction.Catalytic.Family.HYDROCRACKING) continue;
                for (int c = 6; c < 12; c++) {
                    if ((heat ? thermal.rows().row(c) : rows[c]) == null) continue;
                    BedTable.set(mask, r, words, c);
                    values.add(.6 * random.nextDouble());
                }
            }
            var entries = new BedTable.Entries(mask, values.stream().mapToDouble(Double::doubleValue).toArray(), kelvin, new BedTable.CrackRows(rows, g, new double[12], light), thermal.rows());
            // the draw that priced a quench before the quench entered with its own energy: kept, so the stream of draws is unchanged
            if (z > 0) random.nextDouble();
            zones.add(new BedTable.Zone(entries, 620 + 10 * z, 631 + 10 * z, 640 + 10 * z, 631 + 10 * z,
                    5e4, new double[]{625 + 10 * z, 635 + 10 * z}, 2e4, .9, inletEnthalpy, Double.NaN, Double.NaN, 2600, null));
        }
        long[] all = new long[words];
        for (int i = 0; i < n; i++) BedTable.set(all, 0, words, i);
        var reference = new BedTable.Reference(feedFlow, 50, 620, 6e6, new double[n], new double[]{1},
                new double[]{1, 1}, axis.components(), all);
        return new BedTable(axis, records, reference, zones, Set.of());
    }

    /** A feed of the twelve cuts with sulfur and its parts, nitrogen, metals and their asphaltene parts, asphaltenes, resins and a little hydrogen given. */
    static BedStream feed(BedTable.Axis axis, Random random, double drift, double seconds) {
        int n = axis.components().size();
        var stream = BedStream.empty(n, axis.tags().size());
        for (int c = 0; c < 12; c++) {
            double kg = (2 + random.nextDouble()) * drift * seconds / 12;
            stream.moles()[c] = kg / axis.molarMass()[c];
            double heavy = c / 11.0;
            set(axis, stream, "sulfur", c, kg * (.005 + .03 * heavy) * random.nextDouble());
            set(axis, stream, "hindered_sulfur", c, value(axis, stream, "sulfur", c) * .26 * heavy);
            set(axis, stream, "refractory_sulfur", c, value(axis, stream, "sulfur", c) * .15 * heavy);
            set(axis, stream, "nitrogen", c, kg * .003 * heavy * random.nextDouble());
            set(axis, stream, "acid", c, kg * .003 * heavy);
            set(axis, stream, "nickel", c, kg * 2e-5 * heavy * heavy);
            set(axis, stream, "vanadium", c, kg * 6e-5 * heavy * heavy);
            set(axis, stream, "asphaltene_nickel", c, value(axis, stream, "nickel", c) * .5);
            set(axis, stream, "asphaltene_vanadium", c, value(axis, stream, "vanadium", c) * .5);
            set(axis, stream, "asphaltenes", c, kg * .08 * heavy * heavy);
            set(axis, stream, "resins", c, kg * .1 * heavy);
            set(axis, stream, "hydrogen_given", c, kg * 2e-4 * random.nextDouble());
        }
        return new BedStream(stream.moles(), stream.tags(), -3e5 * drift * seconds * (1 + .1 * random.nextDouble()));
    }

    static void set(BedTable.Axis axis, BedStream s, String tag, int c, double kg) {
        int t = axis.tag(tag);
        assertTrue(t >= 0, "the catalog has tag " + tag);
        s.tags()[t][c] = kg;
    }

    static double value(BedTable.Axis axis, BedStream s, String tag, int c) {
        return s.tags()[axis.tag(tag)][c];
    }

    static BedStream gas(BedTable.Axis axis, double hydrogenMoles, double sulfideMoles, double energy) {
        var s = BedStream.empty(axis.components().size(), axis.tags().size());
        s.moles()[axis.hydrogen()] = hydrogenMoles;
        s.moles()[axis.hydrogenSulfide()] = sulfideMoles;
        return new BedStream(s.moles(), s.tags(), energy);
    }

    static ReactorDesign design(double quenchSet) {
        return new ReactorDesign(2, List.of(new ReactorDesign.Zone(4, Optional.empty(), 0), new ReactorDesign.Zone(5, Optional.empty(), 0)),
                List.of(new ReactorDesign.Distributor(true, 2)), List.of(), new ReactorDesign.Sets(6e6, new double[]{quenchSet}));
    }

    static void close(double expected, double actual, double scale, String what) {
        assertEquals(expected, actual, 1e-12 * Math.max(Math.abs(expected), scale), what);
    }

    /** Every closure of one cycle. */
    static void closes(BedTable.Axis axis, BedCycle.CycleResult r, String at) {
        double[] m = axis.molarMass();
        double in = r.intake().mass(m) + r.quench().mass(m), out = r.effluent().mass(m), deposit = 0;
        for (var zone : r.deposits()) for (double d : zone) deposit += d;
        close(in, out + deposit, in, at + ": mass in = mass out + deposit");
        int sulfur = axis.tag("sulfur"), nitrogen = axis.tag("nitrogen"), nickel = axis.tag("nickel"), vanadium = axis.tag("vanadium");
        double sIn = r.intake().tag(sulfur) + r.quench().tag(sulfur);
        close(sIn, r.effluent().tag(sulfur) + r.made()[axis.hydrogenSulfide()] * axis.tagMolarMass()[sulfur], sIn, at + ": sulfur");
        double nIn = r.intake().tag(nitrogen) + r.quench().tag(nitrogen);
        close(nIn, r.effluent().tag(nitrogen) + r.made()[axis.ammonia()] * axis.tagMolarMass()[nitrogen], nIn, at + ": nitrogen");
        // two waters an acid group, each of them the bed's: the intakes here bring none
        int acid = axis.tag("acid"), water = axis.components().indexOf("Water");
        double aIn = r.intake().tag(acid) + r.quench().tag(acid);
        close(aIn, r.effluent().tag(acid) + r.made()[water] / 2 * axis.tagMolarMass()[acid], aIn, at + ": acids");
        double niDeposit = 0, vDeposit = 0;
        for (var zone : r.deposits()) { vDeposit += zone[0] + zone[2]; niDeposit += zone[1] + zone[3]; }
        double niIn = r.intake().tag(nickel), vIn = r.intake().tag(vanadium);
        close(niIn, r.effluent().tag(nickel) + niDeposit, niIn, at + ": nickel");
        close(vIn, r.effluent().tag(vanadium) + vDeposit, vIn, at + ": vanadium");
        var h = r.hydrogen();
        double hMass = m[axis.hydrogen()];
        // every conversion's take rounds at the last bit of the hydrogen the stream holds, up to 100 takes a cycle
        double hydrogenIn = r.intake().moles()[axis.hydrogen()] + r.quench().moles()[axis.hydrogen()];
        assertEquals(h.consumed(), -r.made()[axis.hydrogen()], 1e-12 * h.consumed() + 1e-14 * hydrogenIn, at + ": the gas hydrogen made is the hydrogen consumed");
        close(h.consumed(), h.inProducts() + (h.takenGained() + h.givenRepaid() + h.cracked()) / hMass, h.consumed(), at + ": hydrogen's four terms");
        double eIn = r.intake().enthalpy() + r.quench().enthalpy();
        close(eIn + r.heat(), r.effluent().enthalpy(), Math.abs(eIn) + Math.abs(r.heat()), at + ": energy in + heat = energy out");
        for (int i = 0; i < m.length; i++) assertTrue(r.effluent().moles()[i] >= 0, at + ": component " + i + " below 0: " + r.effluent().moles()[i]);
        for (int t = 0; t < axis.tags().size(); t++) for (int i = 0; i < m.length; i++)
            assertTrue(r.effluent().tags()[t][i] >= 0, at + ": " + axis.tags().get(t) + " on component " + i + " below 0: " + r.effluent().tags()[t][i]);
    }

    /**
     * Beds that take a tag to nothing (batch 2026-12-23, fault 5): the extents of random tables raised 1, 10 and 1000 times by the
     * feed's rate. Each take is bounded by what is left, so no tag and no cut ends below 0 by a rounding (before: -8.6e-22 kg of vanadium
     * at once the extents, -1.8e-18 kg of sulfur at ten times), and every book closes with the amount taken.
     */
    @Test void whatABedTakesNeverPassesWhatArrives() {
        var axis = axis();
        var records = records();
        for (double factor : new double[]{1, 10, 1000}) {
            var random = new Random(5);
            BedTable table = null;
            for (int cycle = 0; cycle < 300; cycle++) {
                if (cycle % 20 == 0) table = table(axis, records, random, 2.5 * factor, -3e5);
                var taken = new BedCycle.Taken(feed(axis, random, 1, 5), gas(axis, 1e5, .05, 5e3), gas(axis, 15, 0, 2.5e3), 5);
                closes(axis, BedCycle.step(table, taken, 1e9, design(.3)), "extents x" + factor + ", cycle " + cycle);
            }
        }
    }

    /**
     * On the acid sites a cut's resins crack with it: the products hold none, as a naphtha is no resin. The asphaltenes and their metals stay on the cut that cracked; its sulfur,
     * nitrogen and free metals follow the products, and nothing of them is lost.
     */
    @Test void aCrackedCutsResinsAreGoneAndItsAsphaltenesStay() {
        var axis = axis();
        var records = records().stream().filter(r -> r.law() instanceof Reaction.Catalytic l && l.family() == Reaction.Catalytic.Family.HYDROCRACKING).toList();
        assertEquals(1, records.size());
        var random = new Random(9);
        var whole = feed(axis, random, 1, 5);
        // the heaviest cut alone
        var feed = BedStream.empty(axis.components().size(), axis.tags().size());
        feed.moles()[11] = whole.moles()[11];
        for (int t = 0; t < axis.tags().size(); t++) feed.tags()[t][11] = whole.tags()[t][11];
        double kg = feed.moles()[11] * axis.molarMass()[11];
        set(axis, feed, "resins", 11, .6 * kg);
        set(axis, feed, "asphaltenes", 11, .3 * kg);
        var r = BedCycle.step(table(axis, records, random, 10, -3e5), new BedCycle.Taken(new BedStream(feed.moles(), feed.tags(), -1.5e6), gas(axis, 1e5, .05, 5e3), gas(axis, 15, 0, 2.5e3), 5), 1e9, design(.3));
        closes(axis, r, "a cut of resins cracked");
        var out = r.effluent();
        double left = out.moles()[11] * axis.molarMass()[11];
        assertTrue(left < .9 * kg, () -> "too little cracked: " + left / kg);
        for (int c = 0; c < 11; c++) for (String tag : List.of("resins", "asphaltenes", "asphaltene_nickel", "asphaltene_vanadium")) assertEquals(0, value(axis, out, tag, c), tag + " on cut " + (c + 1));
        for (String tag : List.of("asphaltenes", "asphaltene_nickel", "asphaltene_vanadium")) assertEquals(value(axis, feed, tag, 11), value(axis, out, tag, 11), 1e-15, tag + " stays");
        // what does not crack is the asphaltenes: of the rest the same share is left as of the resins
        double asphaltenes = value(axis, feed, "asphaltenes", 11);
        assertEquals((left - asphaltenes) / (kg - asphaltenes), value(axis, out, "resins", 11) / value(axis, feed, "resins", 11), .02, "the resins crack as the rest of their cut");
        assertTrue(value(axis, out, "vanadium", 5) > 0 && value(axis, out, "sulfur", 5) > 0, "the free metals and the sulfur follow the products");
        assertTrue(value(axis, out, "vanadium", 11) >= value(axis, out, "asphaltene_vanadium", 11), "a part never passes its whole");
    }

    /** Resins and asphaltenes are shares of a cut's own mass, so no cut holds more of them than itself, however much of it cracks: heavy cuts of up to 95 % of both, both crackings alone, extents to a thousandfold. */
    @Test void noCutHoldsMoreResinsAndAsphaltenesThanItself() {
        var axis = axis();
        // without the conversions: sulfur that leaves a cut takes its mass and no resins, up to 1 % of a cut that is nearly all resins
        var records = records().stream().filter(r -> r.law() instanceof Reaction.Cracking || r.law() instanceof Reaction.Catalytic l && l.family() == Reaction.Catalytic.Family.HYDROCRACKING).toList();
        for (double factor : new double[]{1, 10, 1000}) {
            var random = new Random(17);
            BedTable table = null;
            for (int cycle = 0; cycle < 300; cycle++) {
                if (cycle % 20 == 0) table = table(axis, records, random, 2.5 * factor, -3e5);
                var feed = feed(axis, random, 1, 5);
                for (int c = 6; c < 12; c++) {
                    double kg = feed.moles()[c] * axis.molarMass()[c], both = .95 * random.nextDouble(), part = random.nextDouble();
                    set(axis, feed, "resins", c, kg * both * part);
                    set(axis, feed, "asphaltenes", c, kg * both * (1 - part));
                }
                var r = BedCycle.step(table, new BedCycle.Taken(feed, gas(axis, 1e5, .05, 5e3), gas(axis, 15, 0, 2.5e3), 5), 1e9, design(.3));
                String at = "extents x" + factor + ", cycle " + cycle;
                closes(axis, r, at);
                for (int c = 0; c < 12; c++) {
                    double kg = r.effluent().moles()[c] * axis.molarMass()[c], held = value(axis, r.effluent(), "resins", c) + value(axis, r.effluent(), "asphaltenes", c);
                    assertTrue(held <= kg * (1 + 1e-9) + 1e-12, at + ": cut " + (c + 1) + " of " + kg + " kg holds " + held + " kg");
                }
            }
        }
    }

    @Test void aBedThatRemovesAMetalWholeHoldsExactlyWhatCame() {
        var axis = axis();
        var random = new Random(3);
        var feed = feed(axis, random, 1, 5);
        for (String tag : List.of("vanadium", "asphaltene_vanadium")) java.util.Arrays.fill(feed.tags()[axis.tag(tag)], 0);
        set(axis, feed, "vanadium", 11, 1.7e-4);
        var r = BedCycle.step(table(axis, records(), random, 2500, -3e5), new BedCycle.Taken(feed, gas(axis, 1e5, .05, 5e3), gas(axis, 15, 0, 2.5e3), 5), 1e9, design(.3));
        assertEquals(0, r.effluent().tag(axis.tag("vanadium")), "nothing leaves");
        double held = 0;
        for (var zone : r.deposits()) held += zone[0] + zone[2];
        assertEquals(1.7e-4, held, 0, "the deposit is what came");
        closes(axis, r, "vanadium removed whole");
    }

    @Test void everyComponentTagAndTheEnergyCloseOverAThousandDriftingCycles() {
        var axis = axis();
        var records = records();
        var random = new Random(20261212);
        double seconds = 5;
        BedTable table = null;
        int shortCycles = 0, fullCycles = 0;
        for (int cycle = 0; cycle < 1000; cycle++) {
            double drift = 1 + .3 * Math.sin(cycle / 37.0) + .1 * random.nextDouble();
            if (cycle % 50 == 0) table = table(axis, records, random, 2.5 * drift, -3e5);
            var feed = feed(axis, random, drift, seconds);
            double hydrogen = (cycle % 7 == 3 ? .05 : 4) * drift * seconds;
            var taken = new BedCycle.Taken(feed, gas(axis, hydrogen, .01 * seconds, 1e3 * seconds), gas(axis, 3 * seconds, 0, 5e2 * seconds), seconds);
            double room = cycle % 11 == 5 ? 4 : 1e9;
            var r = BedCycle.step(table, taken, room, design(.2 + .2 * random.nextDouble()));
            closes(axis, r, "cycle " + cycle);
            // the quench's energy is the account's own share of what it holds, not a price of the table's
            double[] m = axis.molarMass();
            double held = taken.quench().mass(m), share = held > 0 ? r.quench().mass(m) / held : 0;
            close(taken.quench().enthalpy() * share, r.quench().enthalpy(), Math.abs(taken.quench().enthalpy()), "cycle " + cycle + ": the quench's energy is the account's share");
            if (r.conditions().contains(BedCycle.Condition.HYDROGEN_SHORT)) shortCycles++;
            if (r.conditions().contains(BedCycle.Condition.EFFLUENT_FULL)) fullCycles++;
        }
        assertTrue(shortCycles > 50 && fullCycles > 50, shortCycles + " cycles short of hydrogen, " + fullCycles + " with the effluent full");
    }
}
