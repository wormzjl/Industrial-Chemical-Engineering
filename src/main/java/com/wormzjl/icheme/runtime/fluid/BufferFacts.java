package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.FluidFacts.position;
import static com.wormzjl.icheme.runtime.fluid.FluidFacts.required;
import static com.wormzjl.icheme.runtime.fluid.FluidFacts.valid;

import com.wormzjl.icheme.runtime.fluid.FluidFacts.Fields;
import com.wormzjl.icheme.runtime.fluid.FluidFacts.Record;
import java.util.*;

/**
 * The substations' facts section (batch 2026-12-01-control-system, brief 18; appended to {@link FactsSection#ALL} inside
 * facts schema 37, as {@link DesalterFacts} was: a record that ends before it reads no buffer units). One field, the buffer
 * units by identity, each its identity, its position and its rated power (W). Its content is its electric store's fact
 * ({@link MachineFacts}).
 */
final class BufferFacts implements FactsSection {
    @Override public void write(Fields f,WorldTopologyLedger.Snapshot s) {
        f.list(new TreeMap<>(s.buffers()).values(),BufferFacts::unit);
    }
    @Override public void read(Record f,FluidFacts.World.Builder world) {
        // Appended after the baseline: a record written before it ends here and reads no buffer units.
        world.buffers(f.optional().list(List.<BufferUnit>of(),BufferFacts::unit));
    }
    private static void unit(Fields f,BufferUnit u) {
        f.count(u.id());position(f,u.position());f.f64(u.ratedPower());
    }
    private static BufferUnit unit(Record f) {
        long id=f.count(0);var position=position(f);double rated=f.f64(0);
        required(position,f,"buffer unit position");
        return valid(f,"buffer unit "+id,()->new BufferUnit(id,position,rated));
    }
}
