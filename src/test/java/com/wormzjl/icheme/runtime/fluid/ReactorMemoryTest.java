package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.reactor.BedTable;
import com.wormzjl.icheme.science.solute.TagModel;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A loaded reactor's memory in the engine (batch 2026-12-11-catalyst-trickle-bed, W2; plan T17: about 1,000 loaded reactors in
 * one world). A four-zone pilot reactor runs to a steady cycle on the test world; what it keeps between two cycles is counted
 * by walking its objects: its facts and state ({@link ReactorUnit}: four accounts, its zones, its cycle state), its run (the
 * table in force, the tables in flight, its last readings) and its accounts' mass logs. What every reactor shares is counted
 * nowhere: the interned catalyst designs, the table's axis and kernel, the models, the tag model, strings and enums. An object
 * counts 16 bytes and 8 per field; an array 16 and its elements; a collection 16, 8 per element and its elements.
 */
class ReactorMemoryTest {
    /** Classes every reactor shares, or that only point back at the engine. */
    private static final List<Class<?>> SHARED = List.of(CatalystDesign.class, BedTable.Axis.class, com.wormzjl.icheme.science.reactor.BedCycle.Laws.class, FluidThermodynamics.class, TagModel.class, String.class,
            Enum.class, Class.class, com.wormzjl.icheme.science.reaction.Reaction.class, ReactorCut.class, ReactorOperation.class, WorldTopologyLedger.class, IslandCoordinator.class);
    /** Fields that reference what every reactor's table shares (BedMemoryTest's). */
    private static final Set<String> SHARED_FIELDS = Set.of("kernel", "thermal", "names");

    static long bytes(Object root) {
        return walk(root, Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    private static boolean shared(Object o) {
        for (var c : SHARED) if (c.isInstance(o)) return true;
        return false;
    }

    private static long walk(Object o, Set<Object> seen) {
        if (o == null || shared(o) || !seen.add(o)) return 0;
        var t = o.getClass();
        if (t.isArray()) {
            int n = Array.getLength(o);
            if (t.getComponentType().isPrimitive()) return 16 + 8L * n;
            long sum = 16 + 8L * n;
            for (int i = 0; i < n; i++) sum += walk(Array.get(o, i), seen);
            return sum;
        }
        if (o instanceof Collection<?> c) {
            long sum = 16 + 8L * c.size();
            for (var e : c) sum += walk(e, seen);
            return sum;
        }
        if (o instanceof Map<?, ?> m) {
            long sum = 16 + 32L * m.size();
            for (var e : m.entrySet()) sum += walk(e.getKey(), seen) + walk(e.getValue(), seen);
            return sum;
        }
        if (o instanceof Number || o instanceof Boolean || o instanceof Character) return 16;
        if (!t.getName().startsWith("com.wormzjl.")) fail("a reactor keeps a " + t.getName() + ", which the count does not know");
        long sum = 16;
        for (var c = t; c != null && c != Object.class; c = c.getSuperclass())
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                sum += 8;
                if (f.getType().isPrimitive() || SHARED_FIELDS.contains(f.getName())) continue;
                f.setAccessible(true);
                try {
                    sum += walk(f.get(o), seen);
                } catch (IllegalAccessException e) {
                    throw new AssertionError(e);
                }
            }
        return sum;
    }

    /**
     * Gate: a loaded four-zone reactor with catalyst in each zone and a quench valve under each of the top three keeps at most
     * 35 kB between two cycles once its table is in force (34,920 bytes measured: 35 MB for 1,000 loaded reactors): facts, state, run and logs. The feed is one cut; heat cracks it
     * in the first zone, so the zones under it keep entries for nine, as on a crude's oil (32 kB until the light gas batch, 2026-12-25). The bound was 34 kB, 33,120 bytes
     * measured, until the amines (batch 2026-12-25-amine-absorption): nine more compounds in each of the reactor's 25 arrays by compound, 1,800 bytes. The count is printed apart for each
     * part (REACTOR_MEMORY), the figure the batch reports.
     */
    @Test
    void aLoadedFourZoneReactorKeepsItsFactsItsStateAndOneTable() {
        var x = new FluidDeviceSpec.Reactor(.6, new double[]{.5, .5, .5, .5}, 0b111, new double[]{.02, .02, .02},
                new int[]{0, 1, 2, 3}, new double[]{.25, .25, .25, .25}, true, ReactorWorldClosureTest.SET, new double[]{.001, .001, .001}, 0, 0);
        long clean = kept(ReactorWorldClosureTest.rig(x, 75), "no metals"), metals = kept(ReactorWorldClosureTest.rig(x, 75, 20e-6, 60e-6), "nickel and vanadium");
        assertTrue(clean <= 35 * 1024, "a loaded four-zone reactor within 35 kB, got " + clean);
        assertTrue(metals <= 35 * 1024, "a loaded four-zone reactor on a feed with two metals within 35 kB (review FR-26), got " + metals);
    }

    /** What {@code rig}'s reactor keeps between two cycles once its table is in force, printed by part. */
    private static long kept(ReactorWorldClosureTest.Rig rig, String label) {
        rig.w().runTo(3000);
        var op = rig.cuts().operation();
        assertNotNull(op.table(rig.id()), "the table is in force: " + op.shown(rig.id()));
        var unit = rig.w().ledger.reactor(rig.id());
        // Each part alone, then all of them once (the state's logs are the cut's own entries, so counted once in all).
        long facts = bytes(unit.withState(null)), state = bytes(unit.state()), run = bytes(op.kept(rig.id())), logs = bytes(rig.cuts().kept(rig.id()));
        long table = bytes(op.table(rig.id()));
        var seen = Collections.newSetFromMap(new IdentityHashMap<>());
        long all = walk(unit, seen) + walk(op.kept(rig.id()), seen) + walk(rig.cuts().kept(rig.id()), seen);
        System.out.println("REACTOR_MEMORY " + label + " facts=" + facts + " state=" + state + " run=" + run + " (table " + table + ") logs=" + logs + " all=" + all
                + " components=" + rig.w().model.components().size() + " tags=" + rig.w().model.tagModel().tagCount());
        return all;
    }
}
