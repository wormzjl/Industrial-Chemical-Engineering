package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.FluidFacts.held;
import static com.wormzjl.icheme.runtime.fluid.FluidFacts.valid;

import com.wormzjl.icheme.runtime.fluid.FluidFacts.Fields;
import com.wormzjl.icheme.runtime.fluid.FluidFacts.Record;
import java.util.List;
import java.util.TreeMap;

/**
 * The storage tanks' facts section (batch 2026-12-25-amine-absorption; appended to {@link FactsSection#ALL} inside facts schema 37). One field, the units
 * by identity, each its identity and its contents. A record that ends before it is of a world whose tanks were vessels of their networks: the load
 * makes them units ({@code FluidFacts.World.tanks}, null there).
 */
final class StorageFacts implements FactsSection {
    @Override public void write(Fields f, WorldTopologyLedger.Snapshot s) {
        f.list(new TreeMap<>(s.storages()).values(), (q, u) -> held(q.count(u.id()), u.contents()));
    }

    @Override public void read(Record f, FluidFacts.World.Builder world) {
        world.storages(f.optional().list((List<StorageUnit>) null, StorageFacts::unit));
    }

    private static StorageUnit unit(Record f) {
        long id = f.count(0);
        var contents = held(f, "tank contents");
        return valid(f, "storage unit " + id, () -> new StorageUnit(id, contents, null));
    }
}
