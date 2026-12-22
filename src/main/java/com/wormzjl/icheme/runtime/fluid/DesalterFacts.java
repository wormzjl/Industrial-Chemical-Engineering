package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.FluidFacts.held;
import static com.wormzjl.icheme.runtime.fluid.FluidFacts.valid;

import com.wormzjl.icheme.runtime.fluid.FluidFacts.Fields;
import com.wormzjl.icheme.runtime.fluid.FluidFacts.Record;
import java.util.*;

/**
 * The cut desalters' facts section (batch 2026-11-24-test-world-desalter, the island cut; appended to
 * {@link FactsSection#ALL} inside facts schema 37: a record that ends before it reads no accounts). One field, the desalter
 * units by identity, each its identity and its four accounts in {@link DesalterCut.Nozzle} order: the account, its inert
 * solids and its tags by id. Appended after them inside schema 37 (batch 2026-11-26-desalter-unit, option O-e (e1)): the
 * vessel's contents, one record of the same form (its moles, its internal energy, its inert solids, its tags by id); a unit
 * record that ends before it reads empty contents, a vessel that holds nothing.
 */
final class DesalterFacts implements FactsSection {
    @Override public void write(Fields f,WorldTopologyLedger.Snapshot s) {
        f.list(new TreeMap<>(s.desalters()).values(),DesalterFacts::unit);
    }
    @Override public void read(Record f,FluidFacts.World.Builder world) {
        world.desalters(f.list(List.<DesalterUnit>of(),DesalterFacts::unit));
    }
    private static void unit(Fields f,DesalterUnit u) {
        f.count(u.id()).list(u.accounts(),FluidFacts::held).record(q->held(q,u.contents()));
    }
    private static DesalterUnit unit(Record f) {
        long id=f.count(0);
        var accounts=f.list(List.<DesalterUnit.Held>of(),q->held(q,"desalter account"));
        // The contents (batch 2026-11-26-desalter-unit), appended inside schema 37: absent, a vessel that holds nothing.
        var contents=f.optional().record(null,q->held(q,"desalter contents"));
        return valid(f,"desalter unit "+id,()->contents==null?new DesalterUnit(id,accounts):new DesalterUnit(id,accounts,contents,null));
    }
}
