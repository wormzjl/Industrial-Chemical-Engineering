package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.FluidFacts.held;
import static com.wormzjl.icheme.runtime.fluid.FluidFacts.valid;

import com.wormzjl.icheme.runtime.fluid.FluidFacts.Fields;
import com.wormzjl.icheme.runtime.fluid.FluidFacts.Record;
import java.util.*;

/**
 * The cooling towers' makeup and blowdown facts section (steam generation batch, WP7; appended to {@link FactsSection#ALL}
 * after {@link BoilerFacts}, inside facts schema 37: a record that ends before it reads no tower units). One field, the tower
 * units by identity, each its identity, its four ports' identities (makeup in, makeup give, blowdown take, blowdown out) and its
 * four accounts in {@link TowerUnit.Account} order (the account, its inert solids and its tags by id).
 */
final class TowerFacts implements FactsSection {
    @Override public void write(Fields f,WorldTopologyLedger.Snapshot s) {
        f.list(new TreeMap<>(s.towers()).values(),TowerFacts::unit);
    }
    @Override public void read(Record f,FluidFacts.World.Builder world) {
        // Appended after the baseline: a record written before it ends here and reads no tower units.
        world.towers(f.optional().list(List.<TowerUnit>of(),TowerFacts::unit));
    }
    private static void unit(Fields f,TowerUnit u) {
        f.count(u.id()).count(u.makeupIn()).count(u.makeupGive()).count(u.blowdownTake()).count(u.blowdownOut()).list(u.accounts(),FluidFacts::held);
    }
    private static TowerUnit unit(Record f) {
        long id=f.count(0),makeupIn=f.count(0),makeupGive=f.count(0),blowdownTake=f.count(0),blowdownOut=f.count(0);
        var accounts=f.list(List.<DesalterUnit.Held>of(),q->held(q,"tower account"));
        return valid(f,"tower unit "+id,()->new TowerUnit(id,makeupIn,makeupGive,blowdownTake,blowdownOut,accounts));
    }
}
