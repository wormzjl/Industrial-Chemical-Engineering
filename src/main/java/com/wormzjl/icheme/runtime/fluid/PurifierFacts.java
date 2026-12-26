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
 * accounts in {@link PurifierCut.Nozzle} order, then its charge (the adsorbent's id, kg) and its holdup (moles on the world list, J),
 * appended by batch 2026-12-25-pressure-swing-adsorption, W1: a unit that ends before them has neither.
 */
final class PurifierFacts implements FactsSection {
    @Override public void write(Fields f, WorldTopologyLedger.Snapshot s) {
        f.list(new TreeMap<>(s.purifiers()).values(), (q, u) -> q.count(u.id()).list(u.accounts(), FluidFacts::held)
                .text(u.charge().adsorbent()).f64(u.charge().kilograms()).doubles(u.holdup().moles()).f64(u.holdup().energy()));
    }

    @Override public void read(Record f, FluidFacts.World.Builder world) {
        world.purifiers(f.optional().list(List.<PurifierUnit>of(), PurifierFacts::unit));
    }

    private static PurifierUnit unit(Record f) {
        long id = f.count(0);
        var accounts = f.list(List.<DesalterUnit.Held>of(), q -> held(q, "purifier account"));
        String adsorbent = f.optional().text("");
        double kilograms = f.f64(0);
        double[] moles = f.doubles(new double[0]);
        double energy = f.f64(0);
        return valid(f, "purifier unit " + id, () -> new PurifierUnit(id, accounts, new PurifierUnit.Charge(adsorbent, kilograms), new PurifierUnit.Holdup(moles, energy), null));
    }
}
