package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.catalyst.CatalystCatalog;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** {@link ReactorDesign#checked} refuses each value outside its range naming the field (K3.1); a zone's capacity and bed by mass (plan T8; the owner, 2026-12-12). */
class ReactorDesignTest {
    private static final CatalystCatalog CATALYSTS = MaterialCatalog.bundled().catalysts();
    private static final CatalystDesign CATALYST = new CatalystDesign("trilobe", CatalystDesign.Form.TRILOBE, 1.3e-3, 3, Optional.of("gamma_alumina"), .52e-3,
            7.6e-9, 0, List.of(new CatalystDesign.Loading("molybdenum", .149), new CatalystDesign.Loading("nickel", .031)), CatalystDesign.Additives.NONE,
            CatalystDesign.Preparation.STANDARD, Optional.empty(), CatalystDesign.Delivery.OXIDE);

    private static ReactorDesign valid() {
        return new ReactorDesign(2, List.of(new ReactorDesign.Zone(4, Optional.of(CATALYST), 8000), new ReactorDesign.Zone(5, Optional.of(CATALYST), 10000), new ReactorDesign.Zone(1, Optional.empty(), 0)),
                List.of(new ReactorDesign.Distributor(true, 3), new ReactorDesign.Distributor(false, 0)), List.of(new ReactorDesign.Thermowell(0, 0), new ReactorDesign.Thermowell(0, 2), new ReactorDesign.Thermowell(1, 5), new ReactorDesign.Thermowell(2, 1)),
                new ReactorDesign.Sets(6e6, new double[]{1.5, 0.0}));
    }

    private static void refused(String field, UnaryOperator<ReactorDesign> change) {
        var e = assertThrows(IllegalArgumentException.class, () -> ReactorDesign.checked(change.apply(valid()), CATALYSTS));
        assertTrue(e.getMessage().startsWith(field), "expected " + field + ", got " + e.getMessage());
    }

    private static ReactorDesign zones(ReactorDesign d, List<ReactorDesign.Zone> zones, List<ReactorDesign.Distributor> distributors, double[] quench) {
        return new ReactorDesign(d.diameterMetres(), zones, distributors, d.thermowells(), new ReactorDesign.Sets(d.sets().outletPascal(), quench));
    }

    @Test void aValidDesignStandsAndEachRefusalNamesItsField() {
        assertEquals(valid(), ReactorDesign.checked(valid(), CATALYSTS));
        assertEquals(10, valid().height(), 1e-12);
        refused("diameter_metres", d -> new ReactorDesign(.3, d.zones(), d.distributors(), d.thermowells(), d.sets()));
        refused("diameter_metres", d -> new ReactorDesign(5.5, d.zones(), d.distributors(), d.thermowells(), d.sets()));
        refused("zones", d -> zones(d, List.of(), List.of(), new double[0]));
        var five = new ArrayList<ReactorDesign.Zone>(); var four = new ArrayList<ReactorDesign.Distributor>(); var sets = new double[4];
        for (int i = 0; i < 5; i++) five.add(new ReactorDesign.Zone(1, Optional.empty(), 0));
        for (int i = 0; i < 4; i++) { four.add(new ReactorDesign.Distributor(false, 0)); }
        refused("zones", d -> zones(d, five, four, sets));
        refused("zones[1].height_metres", d -> zones(d, List.of(d.zones().get(0), new ReactorDesign.Zone(.4, Optional.empty(), 0), d.zones().get(2)), d.distributors(), d.sets().quenchKilogramsPerSecond()));
        refused("zones[0].height_metres", d -> zones(d, List.of(new ReactorDesign.Zone(7.5, Optional.empty(), 0), d.zones().get(1), d.zones().get(2)), d.distributors(), d.sets().quenchKilogramsPerSecond()));
        refused("zones[2].catalyst_kilograms", d -> zones(d, List.of(d.zones().get(0), d.zones().get(1), new ReactorDesign.Zone(1, Optional.empty(), 300)), d.distributors(), d.sets().quenchKilogramsPerSecond()));
        refused("zones[0].catalyst_kilograms", d -> zones(d, List.of(new ReactorDesign.Zone(4, Optional.of(CATALYST), -100), d.zones().get(1), d.zones().get(2)), d.distributors(), d.sets().quenchKilogramsPerSecond()));
        var wide = new CatalystDesign("wide", CatalystDesign.Form.TRILOBE, 1.3e-3, 3, Optional.of("gamma_alumina"), .52e-3, 80e-9, 0, CATALYST.loadings(),
                CatalystDesign.Additives.NONE, CatalystDesign.Preparation.STANDARD, Optional.empty(), CatalystDesign.Delivery.OXIDE);
        refused("zones[1].catalyst.pore_diameter_metres", d -> zones(d, List.of(d.zones().get(0), new ReactorDesign.Zone(5, Optional.of(wide), 1000), d.zones().get(2)), d.distributors(), d.sets().quenchKilogramsPerSecond()));
        refused("distributors", d -> zones(d, d.zones(), List.of(d.distributors().get(0)), new double[]{1.5}));
        refused("distributors[0].valve_capacity_kilograms_per_second", d -> zones(d, d.zones(), List.of(new ReactorDesign.Distributor(true, 0), d.distributors().get(1)), d.sets().quenchKilogramsPerSecond()));
        refused("distributors[1].valve_capacity_kilograms_per_second", d -> zones(d, d.zones(), List.of(d.distributors().get(0), new ReactorDesign.Distributor(false, 2)), d.sets().quenchKilogramsPerSecond()));
        refused("thermowells[1].depth_metres", d -> new ReactorDesign(d.diameterMetres(), d.zones(), d.distributors(), List.of(new ReactorDesign.Thermowell(0, 1), new ReactorDesign.Thermowell(1, 5.5)), d.sets()));
        refused("thermowells[0].zone", d -> new ReactorDesign(d.diameterMetres(), d.zones(), d.distributors(), List.of(new ReactorDesign.Thermowell(3, 0)), d.sets()));
        var thirteen = new ArrayList<ReactorDesign.Thermowell>(); for (int i = 0; i < 13; i++) thirteen.add(new ReactorDesign.Thermowell(0, .25 * i));
        refused("thermowells", d -> new ReactorDesign(d.diameterMetres(), d.zones(), d.distributors(), thirteen, d.sets()));
        refused("sets.outlet_pascal", d -> new ReactorDesign(d.diameterMetres(), d.zones(), d.distributors(), d.thermowells(), new ReactorDesign.Sets(3e7, d.sets().quenchKilogramsPerSecond())));
        refused("sets.outlet_pascal", d -> new ReactorDesign(d.diameterMetres(), d.zones(), d.distributors(), d.thermowells(), new ReactorDesign.Sets(0, d.sets().quenchKilogramsPerSecond())));
        refused("sets.quench_kilograms_per_second", d -> zones(d, d.zones(), d.distributors(), new double[]{1.5}));
        refused("sets.quench_kilograms_per_second[0]", d -> zones(d, d.zones(), d.distributors(), new double[]{-1.0, 0.0}));
        refused("sets.quench_kilograms_per_second[1]", d -> zones(d, d.zones(), d.distributors(), new double[]{1.5, 0.5}));
    }

    @Test void aFlowSetAboveItsValvesCapacityStands() {
        var d = valid();
        var above = zones(d, d.zones(), d.distributors(), new double[]{9.0, 0.0});
        assertSame(above, ReactorDesign.checked(above, CATALYSTS), "the cycle passes what the valve allows and names QUENCH_SHORT");
    }

    @Test void aZoneHoldsItsVolumeOfCatalystAndTheBedIsTheHeightItFills() {
        // Plan T8's example: a 0.4 m pilot zone of 1 m holding 86 kg of the reference catalyst has a bed 1 m high.
        double bulk = com.wormzjl.icheme.science.catalyst.Pellet.of(FixedPlug.design("reference"), CATALYSTS).bulkDensity();
        double capacity = ReactorDesign.capacityKilograms(1, .4, bulk);
        assertEquals(86, capacity, .5, "the zone's volume at the reference pellet's " + bulk + " kg/m3");
        assertEquals(1, ReactorDesign.filledHeight(capacity, .4, bulk), 1e-12, "full: the bed is the zone");
        assertEquals(86 / capacity, ReactorDesign.filledHeight(86, .4, bulk), 1e-12);
        assertEquals(1, ReactorDesign.filledHeight(86, .4, bulk), .01, "86 kg fill the 1 m zone");
        double zone8 = ReactorDesign.capacityKilograms(4, 2, Pellet().bulkDensity());
        assertTrue(zone8 >= 8000, "the valid design's 8000 kg fit its 4 m zone: " + zone8);
    }

    @Test void aStandardQuenchValveGoesByTheCrossSection() {
        assertEquals(2.26, ReactorDesign.standardValveCapacity(2.4), .005, "2.4 m");
        assertEquals(.063, ReactorDesign.standardValveCapacity(.4), .0005, "0.4 m");
    }

    @Test void aMassAboveTheZonesCapacityIsRefused() {
        double capacity = ReactorDesign.capacityKilograms(4, 2, Pellet().bulkDensity());
        refused("zones[0].catalyst_kilograms", d -> zones(d, List.of(new ReactorDesign.Zone(4, Optional.of(CATALYST), capacity * (1 + 1e-6)), d.zones().get(1), d.zones().get(2)),
                d.distributors(), d.sets().quenchKilogramsPerSecond()));
        var full = zones(valid(), List.of(new ReactorDesign.Zone(4, Optional.of(CATALYST), capacity), valid().zones().get(1), valid().zones().get(2)), valid().distributors(),
                valid().sets().quenchKilogramsPerSecond());
        assertSame(full, ReactorDesign.checked(full, CATALYSTS), "a zone filled to its volume stands");
        refused("zones[0].catalyst_kilograms", d -> zones(d, List.of(new ReactorDesign.Zone(4, Optional.of(CATALYST), Double.NaN), d.zones().get(1), d.zones().get(2)),
                d.distributors(), d.sets().quenchKilogramsPerSecond()));
    }

    private static com.wormzjl.icheme.science.catalyst.Pellet Pellet() {
        return com.wormzjl.icheme.science.catalyst.Pellet.of(CATALYST, CATALYSTS);
    }
}
