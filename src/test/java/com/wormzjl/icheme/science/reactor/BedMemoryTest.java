package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.science.reactor.FixedPlug.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The reactor's memory (the owner, 2026-12-12: "there will be a lot of reactors in a single world"): what a four-zone reactor
 * keeps between two engine updates is counted from its records' components, and every kept number is a primitive scalar, a
 * primitive array sized by the zone's own entries, or a reference to a shared object. A later change that adds a per-lump
 * array, a boxed list or an object per entry fails here.
 */
class BedMemoryTest {
    /** Components that reference what every reactor shares (counted nowhere per reactor). */
    private static final Set<String> SHARED = Set.of("kernel", "names");

    /** The words (8 bytes) and arrays a record keeps, by its components; a type outside the rule fails. */
    private static long[] count(Record r) {
        long words = 0, arrays = 0, objects = 1;
        for (RecordComponent c : r.getClass().getRecordComponents()) {
            Object v;
            try {
                v = c.getAccessor().invoke(r);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
            if (SHARED.contains(c.getName())) continue;
            Class<?> t = c.getType();
            if (t == double.class || t == long.class) words++;
            else if (t == int.class || t == boolean.class) words++;
            else if (t == double[].class) { words += ((double[]) v).length; arrays++; }
            else if (t == long[].class) { words += ((long[]) v).length; arrays++; }
            else if (v instanceof BedTable.Entries e) { long[] k = count(e); words += k[0]; arrays += k[1]; objects += k[2]; }
            else fail(r.getClass().getSimpleName() + "." + c.getName() + " is a " + t.getSimpleName() + ": a kept result holds primitives, primitive arrays or shared references");
        }
        return new long[]{words, arrays, objects};
    }

    @Test void aFourZoneReactorKeepsPrimitivesSizedByItsEntries() {
        var c = BedSolvePlugTest.JsonCase.of(CASES.getAsJsonObject("bedCut"));
        var o = c.op();
        List<Reaction> records = CATALOG.reactions().stream().filter(r -> r.law() instanceof Reaction.Catalytic).toList();
        var zones = new ArrayList<ReactorDesign.Zone>();
        var distributors = new ArrayList<ReactorDesign.Distributor>();
        for (int z = 0; z < 4; z++) {
            zones.add(new ReactorDesign.Zone(2, Optional.of(design(c.pellet())), 500));
            if (z > 0) distributors.add(new ReactorDesign.Distributor(false, 0));
        }
        var design = new ReactorDesign(1, zones, distributors, List.of(new ReactorDesign.Thermowell(0, .5), new ReactorDesign.Thermowell(2, 1)),
                new ReactorDesign.Sets(o.pascal(), new double[3]));
        var catalysts = BedSolve.Catalysts.of(design, CATALYSTS);
        var pellet = catalysts.pellets().get(0).orElseThrow();
        double oil = o.lhsv() * 999 * c.properties().gravity() * (2000 / pellet.bulkDensity()) / 3600;
        var axis = BedSolvePlugTest.AXIS;
        var streams = BedSolvePlugTest.streams(c.feed(), o, c.properties(), oil, null);
        var thermo = new IsothermalBedThermo(axis, o.kelvin(), c.properties().density(), c.properties().viscosity(), 30, 1.6e-5, BedSolvePlugTest.cutDensity());
        var states = Collections.nCopies(4, CatalystState.fresh(1));
        var inputs = new BedSolve.Inputs(design, catalysts, records, axis, BedSolve.Cuts.of(CATALOG, PACKAGE, axis), states, streams[0], streams[1], List.of(), 20);
        var outcome = BedSolve.solve(inputs, thermo, () -> { });
        if (outcome instanceof BedSolve.Refused r) fail("refused: " + r.reason());
        var table = ((BedSolve.Solved) outcome).table();

        int n = axis.components().size(), cuts = axis.cutIndices().length, words = BedTable.words(n);
        int classes = 0, saturations = 0, cracking = 0;
        for (var r : records) {
            var family = ((Reaction.Catalytic) r.law()).family();
            if (family == Reaction.Catalytic.Family.DESULFURISATION || family == Reaction.Catalytic.Family.DENITROGENATION) classes++;
            else if (family == Reaction.Catalytic.Family.SATURATION) saturations++;
            else if (family == Reaction.Catalytic.Family.HYDROCRACKING) cracking++;
        }
        long total = 0, arrays = 0, objects = 0;
        for (var zone : table.zones()) {
            long[] k = count(zone);
            var e = zone.entries();
            // the zone's numbers: its 11 scalars (the quench's price left with W2: the quench enters at its own energy; its inlet's
            // enthalpy, hydrogen, hydrogen's molar enthalpy and heat capacity per kg of feed came with review K3R-04), its wells and
            // deposits, and its entries (the mask, the values, the solve temperature)
            assertEquals(11 + zone.wellKelvin().length + zone.depositPerKilogram().length + e.mask().length + e.values().length + 1, k[0], "a zone keeps its scalars and its entries only");
            assertEquals(records.size() * words, e.mask().length, "a bit per record and component");
            assertTrue(e.values().length <= 2 * classes * cuts + saturations * cuts + 3 + cracking * cuts, "at most an entry per record and cut, got " + e.values().length);
            assertEquals(BedTable.METAL_CLASSES, zone.depositPerKilogram().length);
            total += k[0]; arrays += k[1]; objects += k[2];
        }
        long[] reference = count(table.reference());
        assertEquals(6 + n + table.reference().quenchKilogramsPerSecond().length + 4 + words, reference[0], "the reference keeps its scalars, the feed's shares, the quench flows, the zones' activities and a component mask");
        total += reference[0]; arrays += reference[1]; objects += reference[2];
        for (var s : states) { long[] k = count(s); total += k[0]; objects += k[2]; }
        long bytes = 8 * total + 16 * arrays + 16 * objects;
        System.out.printf("BAND memory: a four-zone reactor on %d components (%d cuts) and %d records keeps %d numbers in %d arrays and %d objects, about %d bytes beside its outlet stream%n",
                n, cuts, records.size(), total, arrays, objects, bytes);
        assertTrue(bytes <= 8 * 1024, "a four-zone reactor within 8 kB beside its outlet stream, got " + bytes);
    }
}
