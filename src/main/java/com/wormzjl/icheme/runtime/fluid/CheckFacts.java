package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.FluidFacts.held;
import static com.wormzjl.icheme.runtime.fluid.FluidFacts.valid;

import com.wormzjl.icheme.runtime.fluid.FluidFacts.Fields;
import com.wormzjl.icheme.runtime.fluid.FluidFacts.Record;
import java.util.List;
import java.util.TreeMap;

/**
 * The check valves' facts section (batch 2026-12-25-amine-absorption; appended to {@link FactsSection#ALL} inside facts schema 37). One field, the valves
 * something stands in, by their pipes' identities, each its identity and its stock. A record that ends before it is of a world whose check valves held
 * nothing.
 */
final class CheckFacts implements FactsSection {
    @Override public void write(Fields f, WorldTopologyLedger.Snapshot s) {
        f.list(new TreeMap<>(s.checks()).values().stream().filter(u -> !u.stock().empty()).toList(), (q, u) -> held(q.count(u.id()), u.stock()));
    }

    @Override public void read(Record f, FluidFacts.World.Builder world) {
        world.checks(f.optional().list(List.<CheckUnit>of(), CheckFacts::unit));
    }

    private static CheckUnit unit(Record f) {
        long id = f.count(0);
        var stock = held(f, "check valve stock");
        return valid(f, "check valve " + id, () -> new CheckUnit(id, stock, null));
    }
}
