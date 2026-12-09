package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.FluidFacts.account;
import static com.wormzjl.icheme.runtime.fluid.FluidFacts.inventory;
import static com.wormzjl.icheme.runtime.fluid.FluidFacts.required;
import static com.wormzjl.icheme.runtime.fluid.FluidFacts.solids;
import static com.wormzjl.icheme.runtime.fluid.FluidFacts.valid;

import com.wormzjl.icheme.runtime.fluid.FluidFacts.Fields;
import com.wormzjl.icheme.runtime.fluid.FluidFacts.Record;
import com.wormzjl.icheme.runtime.fluid.FluidFacts.Solid;
import com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial;
import java.util.*;

/**
 * The boiler units' facts section (steam generation batch, plan sections 3.10 and 8a WP3 step 2; appended to
 * {@link FactsSection#ALL} inside facts schema 37, as {@link BufferFacts} was: a record that ends before it reads no boiler
 * units). One field, the boiler units by identity, each its identity, its accounts in {@link BoilerCut.Nozzle} order
 * (the account, its inert solids and its tags by id; four, and (batch 2026-12-09-boiler-revision, D4, appended) a fifth, the
 * safety valve's RELIEF account: a list of four, written before it, reads RELIEF empty), its drum's contents in the same form, its scale (kg of
 * {@code hardness}) and its solid heater's heat left in its item (J); then (WP4, appended) its solid heater's slot, the item stack
 * as text, written only where the engine owns one (a record that ends before it reads none), and after it (batch
 * 2026-12-09-boiler-revision D7, appended) the other fuel slots, the ash slots and the pit's ash ({@link StillFacts#slots}).
 */
final class BoilerFacts implements FactsSection {
    @Override public void write(Fields f,WorldTopologyLedger.Snapshot s) {
        f.list(new TreeMap<>(s.boilers()).values(),BoilerFacts::unit);
    }
    @Override public void read(Record f,FluidFacts.World.Builder world) {
        // Appended after the baseline: a record written before it ends here and reads no boiler units.
        world.boilers(f.optional().list(List.<BoilerUnit>of(),BoilerFacts::unit));
    }
    private static void unit(Fields f,BoilerUnit u) {
        f.count(u.id()).list(u.accounts(),BoilerFacts::held).record(q->held(q,u.contents())).f64(u.scaleKg()).f64(u.heatLeft());
        StillFacts.slots(f,u.slots());
    }
    private static void held(Fields q,DesalterUnit.Held h){q.record(a->account(a,h.account()));solids(q,Solid.of(h.solids()));FluidFacts.tags(q,h.tags()==null?null:h.tags().byId());}
    private static DesalterUnit.Held held(Record q,String what) {
        var account=q.record(null,FluidFacts::account);required(account,q,what);var held=solids(q);var tags=FluidFacts.tags(q);
        return valid(q,what,()->new DesalterUnit.Held(account,inventory(held,s->new SolidMaterial(s.id(),s.revision(),s.density(),s.heatCapacity(),null)),tags==null?null:new AccountTags(new TreeMap<>(tags))));
    }
    private static BoilerUnit unit(Record f) {
        long id=f.count(0);
        var accounts=new ArrayList<>(f.list(List.<DesalterUnit.Held>of(),q->held(q,"boiler account")));
        // A unit written before its RELIEF account (D4) holds four: its fifth reads empty, on its accounts' axis.
        if(accounts.size()==BoilerCut.Nozzle.RELIEF.ordinal())accounts.add(DesalterUnit.Held.empty(accounts.getFirst().account().moles().length));
        var contents=f.record(null,q->held(q,"boiler contents"));required(contents,f,"boiler contents");
        double scale=f.f64(0),heat=f.f64(0);
        // The solid heater's slots (WP4, D7) are written only once the engine owns them.
        var slots=StillFacts.slots(f,"boiler unit "+id);
        return valid(f,"boiler unit "+id,()->new BoilerUnit(id,accounts,contents,scale,heat,slots,null));
    }
}
