package com.wormzjl.icheme.science.flowsheet.sizing;

import com.wormzjl.icheme.client.gui.flowsheet.SizingCoverageTest;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.equipment.ReactorLayout;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reactor.ReactorDesign;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A trickle bed's rating (batch 2026-12-11-catalyst-trickle-bed, S1.5): each row on the run's readings, on its bound and just past
 * it; the size is the door's, never a fact, and builds the reactor it states.
 */
final class ReactorSizingTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    /** Two 4 m zones of the reference catalyst, 1.5 m across, a 2 kg/s quench valve between them. */
    private static final ReactorSizing.Size SIZE = SizingCoverageTest.reactor();
    private static final ReactorDesign FILLED = TrickleBedUnit.filled(SIZE.design(), CATALOG.catalysts());
    private static final Pellet PELLET = Pellet.of(SIZE.design().zones().getFirst().catalyst().orElseThrow(), CATALOG.catalysts());

    /** A run every row meets: 10 kPa a zone, 15 K rise, outlets 50 K under the limit, wet, two phases, the quench at half its valve. */
    private static Map<String, Double> calm() {
        var r = new HashMap<String, Double>();
        for (int z = 0; z < 2; z++) {
            r.put(TrickleBedUnit.zone(z, TrickleBedUnit.DROP), 1e4);
            r.put(TrickleBedUnit.zone(z, TrickleBedUnit.RISE), 15.);
            r.put(TrickleBedUnit.zone(z, TrickleBedUnit.OUTLET), PELLET.limitKelvin() - 50);
            r.put(TrickleBedUnit.zone(z, TrickleBedUnit.WETTING), .9);
        }
        r.put(TrickleBedUnit.PRESSURE_DROP, 2e4);
        r.put(TrickleBedUnit.LEAST_WETTING, .9);
        r.put(TrickleBedUnit.LIQUID_FLUX, 5.);
        r.put(TrickleBedUnit.GAS_FLUX, .5);
        r.put(TrickleBedUnit.quenchFlow(0), 1.);
        r.put(TrickleBedUnit.HYDROGEN_INLET, 5e6);
        r.put(TrickleBedUnit.HYDROGEN_OUTLET, 4.5e6);
        return r;
    }

    private static Rating rate(Consumer<Map<String, Double>> change) {
        var r = calm();
        change.accept(r);
        return ReactorSizing.rate(ReactorSizing.Load.of(FILLED, CATALOG.catalysts(), r), SIZE);
    }

    private static Reading row(Rating rating, Limit limit) {
        for (var reading : rating.readings()) if (reading.limit() == limit) return reading;
        throw new AssertionError("no row " + limit + " in " + rating.readings());
    }

    private static final List<Limit> ROWS = List.of(Limit.REACTOR_CRUSH, Limit.REACTOR_LIMIT, Limit.REACTOR_TRICKLE, Limit.REACTOR_WETTING, Limit.REACTOR_RISE,
            Limit.REACTOR_QUENCH);

    /** Only {@code tripped} is off green, with {@code lamp}. */
    private static void only(Rating rating, Limit tripped, Lamp lamp) {
        for (var limit : ROWS) assertEquals(limit == tripped ? lamp : Lamp.GREEN, row(rating, limit).lamp(), limit + " where " + tripped + " trips");
    }

    @Test void aCalmRunMeetsEveryRow() {
        var rating = rate(r -> {
        });
        for (var limit : ROWS) assertEquals(Lamp.GREEN, row(rating, limit).lamp(), limit.name());
        assertEquals(Lamp.GREEN, row(rating, Limit.UNIT_SHAPE).lamp(), "1.5 m is a size the constructor builds");
    }

    @Test void eachRowTripsPastItsBound() {
        // The drop at the bottom zone, both zones', on the crush strength: on it meets, 1 % past is red.
        double half = PELLET.crushStrength() / 2;
        var on = rate(r -> {
            r.put(TrickleBedUnit.zone(0, TrickleBedUnit.DROP), half);
            r.put(TrickleBedUnit.zone(1, TrickleBedUnit.DROP), half);
        });
        assertTrue(row(on, Limit.REACTOR_CRUSH).met(), "on the crush strength");
        only(rate(r -> {
            r.put(TrickleBedUnit.zone(0, TrickleBedUnit.DROP), half);
            r.put(TrickleBedUnit.zone(1, TrickleBedUnit.DROP), half * 1.02);
        }), Limit.REACTOR_CRUSH, Lamp.RED);
        only(rate(r -> r.put(TrickleBedUnit.zone(1, TrickleBedUnit.OUTLET), PELLET.limitKelvin() + 1)), Limit.REACTOR_LIMIT, Lamp.RED);
        only(rate(r -> r.put(TrickleBedUnit.GAS_FLUX, 0.)), Limit.REACTOR_TRICKLE, Lamp.RED);
        // A zone the liquid does not reach, or no gas left at the outlet: not a liquid and a gas in every zone.
        only(rate(r -> r.put(TrickleBedUnit.zone(1, TrickleBedUnit.WETTING), 0.)), Limit.REACTOR_TRICKLE, Lamp.RED);
        only(rate(r -> r.remove(TrickleBedUnit.HYDROGEN_OUTLET)), Limit.REACTOR_TRICKLE, Lamp.RED);
        only(rate(r -> r.put(TrickleBedUnit.LEAST_WETTING, .79)), Limit.REACTOR_WETTING, Lamp.YELLOW);
        assertTrue(row(rate(r -> r.put(TrickleBedUnit.LEAST_WETTING, .8)), Limit.REACTOR_WETTING).met(), "0.8 meets");
        // The reference catalyst's alumina has no cracking kernel: 30 K a zone.
        assertTrue(row(rate(r -> r.put(TrickleBedUnit.zone(0, TrickleBedUnit.RISE), 30.)), Limit.REACTOR_RISE).met(), "30 K meets");
        only(rate(r -> r.put(TrickleBedUnit.zone(0, TrickleBedUnit.RISE), 31.)), Limit.REACTOR_RISE, Lamp.YELLOW);
        only(rate(r -> r.put(TrickleBedUnit.quenchFlow(0), 2.1)), Limit.REACTOR_QUENCH, Lamp.YELLOW);
        assertTrue(row(rate(r -> r.put(TrickleBedUnit.quenchFlow(0), 2.)), Limit.REACTOR_QUENCH).met(), "the valve's capacity meets");
    }

    @Test void theSizeIsTheDoorsNeverAFactAndBuildsItsReactor() {
        assertFalse(SIZE.fact(), "the sheet never sizes a reactor: Size all leaves it");
        for (var zone : SIZE.design().zones()) assertEquals(0, zone.catalystKilograms(), 0, "Send to block carries the zones at 0 kg");
        assertEquals(SIZE.design().zones().getFirst().catalyst(), FILLED.zones().getFirst().catalyst());
        assertTrue(FILLED.zones().getFirst().catalystKilograms() > 0, "the run fills each zone");
        assertTrue(ReactorLayout.builds(SIZE.design(), SIZE.shape()));
        assertEquals(List.of(4., 4.), SIZE.zoneHeights());
        // A filled design's size is the same setup.
        assertEquals(SIZE.design().zones(), new ReactorSizing.Size(FILLED).design().zones());
        assertSame(Rating.NONE, ReactorSizing.rate(ReactorSizing.Load.NONE, SIZE), "a run that read nothing rates nothing");
    }
}
