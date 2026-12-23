package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.FluidFacts.held;
import static com.wormzjl.icheme.runtime.fluid.FluidFacts.valid;

import com.wormzjl.icheme.runtime.fluid.FluidFacts.Fields;
import com.wormzjl.icheme.runtime.fluid.FluidFacts.Record;
import java.util.List;
import java.util.TreeMap;

/**
 * The gas purifier units' facts section (batch 2026-12-23-test-world-hydroprocessing, PG; appended to {@link FactsSection#ALL} inside
 * facts schema 37: a record that ends before it reads no purifier units). One field, the units by identity, each its identity and its
 * accounts in {@link PurifierCut.Nozzle} order.
 */
final class PurifierFacts implements FactsSection {
    @Override public void write(Fields f, WorldTopologyLedger.Snapshot s) {
        f.list(new TreeMap<>(s.purifiers()).values(), (q, u) -> q.count(u.id()).list(u.accounts(), FluidFacts::held));
    }

    @Override public void read(Record f, FluidFacts.World.Builder world) {
        world.purifiers(f.optional().list(List.<PurifierUnit>of(), PurifierFacts::unit));
    }

    private static PurifierUnit unit(Record f) {
        long id = f.count(0);
        var accounts = f.list(List.<DesalterUnit.Held>of(), q -> held(q, "purifier account"));
        return valid(f, "purifier unit " + id, () -> new PurifierUnit(id, accounts, null));
    }
}
