package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.FluidFacts.held;
import static com.wormzjl.icheme.runtime.fluid.FluidFacts.valid;

import com.wormzjl.icheme.runtime.fluid.FluidFacts.Fields;
import com.wormzjl.icheme.runtime.fluid.FluidFacts.Record;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystJson;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import java.util.*;

/**
 * The trickle-bed reactor units' facts section (appended to {@link FactsSection#ALL} inside facts schema 37, as {@link TowerFacts} was: a record that ends before it reads no reactor
 * units). One field, the reactor units by identity, each its identity, its four accounts in {@link ReactorCut.Nozzle} order
 * (the account, its inert solids and its tags by id) and its zones top first: the catalyst's mass, kg; its design as its JSON
 * ({@link CatalystJson#write}; empty text: none), read back as the shared instance ({@link CatalystDesigns}); its state's
 * eight values (a list of none or one).
 */
final class ReactorFacts implements FactsSection {
    @Override public void write(Fields f, WorldTopologyLedger.Snapshot s) {
        f.list(new TreeMap<>(s.reactors()).values(), ReactorFacts::unit);
    }

    @Override public void read(Record f, FluidFacts.World.Builder world) {
        // Appended after the baseline: a record written before it ends here and reads no reactor units.
        world.reactors(f.optional().list(List.<ReactorUnit>of(), ReactorFacts::unit));
    }

    private static void unit(Fields f, ReactorUnit u) {
        f.count(u.id()).list(u.accounts(), FluidFacts::held).list(u.zones(), ReactorFacts::zone);
    }

    static void zone(Fields q, ReactorUnit.Zone z) {
        q.f64(z.catalystKilograms()).text(z.design() == null ? "" : CatalystJson.write(z.design()).toString())
                .list(z.state() == null ? List.<CatalystState>of() : List.of(z.state()), ReactorFacts::state);
    }

    static void state(Fields q, CatalystState s) {
        q.f64(s.coke()).f64(s.nickel()).f64(s.vanadium()).f64(s.mouthMetal()).f64(s.mouthShare()).f64(s.sintered()).f64(s.sulfided()).f64(s.processHours());
        // Appended after the first eight values, each written only when it or one after it holds something.
        if (s.reduced() != 0 || s.hardened() != 0) q.f64(s.reduced());
        if (s.hardened() != 0) q.f64(s.hardened());
    }

    static CatalystState state(Record q) {
        double coke = q.f64(0), nickel = q.f64(0), vanadium = q.f64(0), mouth = q.f64(0), share = q.f64(0), sintered = q.f64(0), sulfided = q.f64(0), hours = q.f64(0);
        double reduced = q.optional().f64(0), hardened = q.f64(0);
        return valid(q, "catalyst state", () -> new CatalystState(coke, nickel, vanadium, mouth, share, sintered, sulfided, hours, reduced, hardened));
    }

    static CatalystDesign design(Record q, String text) {
        if (text == null || text.isEmpty()) return null;
        try {
            return CatalystDesigns.intern(CatalystJson.design(com.google.gson.JsonParser.parseString(text).getAsJsonObject(), false));
        } catch (RuntimeException invalid) {
            throw q.invalid("catalyst design: " + invalid.getMessage());
        }
    }

    static ReactorUnit.Zone zone(Record q) {
        double kilograms = q.f64(0);
        var design = design(q, q.text(""));
        var states = q.list(List.<CatalystState>of(), ReactorFacts::state);
        if (states.size() > 1) throw q.invalid("reactor zone states " + states.size());
        return valid(q, "reactor zone", () -> new ReactorUnit.Zone(kilograms, design, states.isEmpty() ? null : states.getFirst()));
    }

    private static ReactorUnit unit(Record f) {
        long id = f.count(0);
        var accounts = f.list(List.<DesalterUnit.Held>of(), q -> held(q, "reactor account"));
        var zones = f.list(List.<ReactorUnit.Zone>of(), ReactorFacts::zone);
        return valid(f, "reactor unit " + id, () -> new ReactorUnit(id, accounts, zones, null));
    }
}
