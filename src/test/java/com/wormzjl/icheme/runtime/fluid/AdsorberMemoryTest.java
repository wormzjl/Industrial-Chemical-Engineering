package com.wormzjl.icheme.runtime.fluid;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.IdentityHashMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * An adsorber set's memory in the engine (batch 2026-12-25-pressure-swing-adsorption, W2), counted as a reactor's
 * ({@link ReactorMemoryTest}): its facts (the accounts, the charge, the holdup), its state (the bed cycle in force and the logs), its
 * run and its accounts' logs, with nothing of what every set shares. No bed, table of a solve or model bed stays between two bed
 * cycles but the model bed's profile: gas and loading by cell and held gas, and the cells' temperatures. The bound is of a world with
 * twelve compounds (the plan's figure); the accounts' logs, an array by compound an entry, are what grows with the world's list.
 */
class AdsorberMemoryTest {
    @Test void aRunningSetKeepsItsFactsTheModelBedAndOneTable() {
        var rig = PurifierWorldTest.alone();
        rig.cycles(70);
        var unit = rig.unit();
        var run = rig.operation().kept(rig.id);
        var logs = rig.w.purifiers.kept(rig.id);
        assertNotNull(unit.state().swing(), "a bed cycle is in force");
        var swing = unit.state().swing();
        long facts = ReactorMemoryTest.bytes(unit.withState(null)), profile = ReactorMemoryTest.bytes(swing.profile()), state = ReactorMemoryTest.bytes(swing), log = ReactorMemoryTest.bytes(logs);
        var seen = Collections.newSetFromMap(new IdentityHashMap<>());
        long all = ReactorMemoryTest.walk(unit, seen) + ReactorMemoryTest.walk(run, seen) + ReactorMemoryTest.walk(logs, seen);
        int n = rig.w.model.components().size();
        long arrays = seen.stream().filter(o -> o instanceof double[] x && x.length == n).count(), twelve = all - 8L * (n - 12) * arrays;
        System.out.println("ADSORBER_MEMORY facts=" + facts + " bed cycle=" + state + " (profile " + profile + ") run=" + ReactorMemoryTest.bytes(run) + " logs=" + log + " all=" + all + " components=" + n
                + " on twelve=" + twelve + " held=" + swing.basis().held().size());
        assertTrue(twelve <= 16 * 1024, "a running set within 16 kB on twelve compounds, got " + twelve);
        assertTrue(all <= 28 * 1024, "within 28 kB on every compound of the bundled data, got " + all);
    }
}
