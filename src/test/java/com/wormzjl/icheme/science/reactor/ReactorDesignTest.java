package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** {@link ReactorDesign#checked} refuses each value outside its range naming the field (K3.1); a zone's item capacity (plan T8). */
class ReactorDesignTest {
    private static final CatalystDesign CATALYST = new CatalystDesign("trilobe", CatalystDesign.Form.TRILOBE, 1.3e-3, 3, Optional.of("gamma_alumina"), .52e-3,
            7.6e-9, 0, List.of(new CatalystDesign.Loading("molybdenum", .149), new CatalystDesign.Loading("nickel", .031)), CatalystDesign.Additives.NONE,
            CatalystDesign.Preparation.STANDARD, Optional.empty(), CatalystDesign.Delivery.OXIDE);

    private static ReactorDesign valid() {
        return new ReactorDesign(2, List.of(new ReactorDesign.Zone(4, Optional.of(CATALYST), 80), new ReactorDesign.Zone(5, Optional.of(CATALYST), 100), new ReactorDesign.Zone(1, Optional.empty(), 0)),
                List.of(new ReactorDesign.Distributor(true, 3), new ReactorDesign.Distributor(false, 0)), List.of(new ReactorDesign.Thermowell(0, 0), new ReactorDesign.Thermowell(0, 2), new ReactorDesign.Thermowell(1, 5), new ReactorDesign.Thermowell(2, 1)),
                new ReactorDesign.Sets(6e6, List.of(1.5, 0.0)));
    }

    private static void refused(String field, UnaryOperator<ReactorDesign> change) {
        var e = assertThrows(IllegalArgumentException.class, () -> ReactorDesign.checked(change.apply(valid())));
        assertTrue(e.getMessage().startsWith(field), "expected " + field + ", got " + e.getMessage());
    }

    private static ReactorDesign zones(ReactorDesign d, List<ReactorDesign.Zone> zones, List<ReactorDesign.Distributor> distributors, List<Double> quench) {
        return new ReactorDesign(d.diameterMetres(), zones, distributors, d.thermowells(), new ReactorDesign.Sets(d.sets().outletPascal(), quench));
    }

    @Test void aValidDesignStandsAndEachRefusalNamesItsField() {
        assertEquals(valid(), ReactorDesign.checked(valid()));
        assertEquals(10, valid().height(), 1e-12);
        refused("diameter_metres", d -> new ReactorDesign(.3, d.zones(), d.distributors(), d.thermowells(), d.sets()));
        refused("diameter_metres", d -> new ReactorDesign(5.5, d.zones(), d.distributors(), d.thermowells(), d.sets()));
        refused("zones", d -> zones(d, List.of(), List.of(), List.of()));
        var five = new ArrayList<ReactorDesign.Zone>(); var four = new ArrayList<ReactorDesign.Distributor>(); var sets = new ArrayList<Double>();
        for (int i = 0; i < 5; i++) five.add(new ReactorDesign.Zone(1, Optional.empty(), 0));
        for (int i = 0; i < 4; i++) { four.add(new ReactorDesign.Distributor(false, 0)); sets.add(0.0); }
        refused("zones", d -> zones(d, five, four, sets));
        refused("zones[1].height_metres", d -> zones(d, List.of(d.zones().get(0), new ReactorDesign.Zone(.4, Optional.empty(), 0), d.zones().get(2)), d.distributors(), d.sets().quenchKilogramsPerSecond()));
        refused("zones[0].height_metres", d -> zones(d, List.of(new ReactorDesign.Zone(7.5, Optional.empty(), 0), d.zones().get(1), d.zones().get(2)), d.distributors(), d.sets().quenchKilogramsPerSecond()));
        refused("zones[2].items", d -> zones(d, List.of(d.zones().get(0), d.zones().get(1), new ReactorDesign.Zone(1, Optional.empty(), 3)), d.distributors(), d.sets().quenchKilogramsPerSecond()));
        refused("zones[0].items", d -> zones(d, List.of(new ReactorDesign.Zone(4, Optional.of(CATALYST), -1), d.zones().get(1), d.zones().get(2)), d.distributors(), d.sets().quenchKilogramsPerSecond()));
        var wide = new CatalystDesign("wide", CatalystDesign.Form.TRILOBE, 1.3e-3, 3, Optional.of("gamma_alumina"), .52e-3, 80e-9, 0, CATALYST.loadings(),
                CatalystDesign.Additives.NONE, CatalystDesign.Preparation.STANDARD, Optional.empty(), CatalystDesign.Delivery.OXIDE);
        refused("zones[1].catalyst.pore_diameter_metres", d -> zones(d, List.of(d.zones().get(0), new ReactorDesign.Zone(5, Optional.of(wide), 10), d.zones().get(2)), d.distributors(), d.sets().quenchKilogramsPerSecond()));
        refused("distributors", d -> zones(d, d.zones(), List.of(d.distributors().get(0)), List.of(1.5)));
        refused("distributors[0].valve_capacity_kilograms_per_second", d -> zones(d, d.zones(), List.of(new ReactorDesign.Distributor(true, 0), d.distributors().get(1)), d.sets().quenchKilogramsPerSecond()));
        refused("distributors[1].valve_capacity_kilograms_per_second", d -> zones(d, d.zones(), List.of(d.distributors().get(0), new ReactorDesign.Distributor(false, 2)), d.sets().quenchKilogramsPerSecond()));
        refused("thermowells[1].depth_metres", d -> new ReactorDesign(d.diameterMetres(), d.zones(), d.distributors(), List.of(new ReactorDesign.Thermowell(0, 1), new ReactorDesign.Thermowell(1, 5.5)), d.sets()));
        refused("thermowells[0].zone", d -> new ReactorDesign(d.diameterMetres(), d.zones(), d.distributors(), List.of(new ReactorDesign.Thermowell(3, 0)), d.sets()));
        var thirteen = new ArrayList<ReactorDesign.Thermowell>(); for (int i = 0; i < 13; i++) thirteen.add(new ReactorDesign.Thermowell(0, .25 * i));
        refused("thermowells", d -> new ReactorDesign(d.diameterMetres(), d.zones(), d.distributors(), thirteen, d.sets()));
        refused("sets.outlet_pascal", d -> new ReactorDesign(d.diameterMetres(), d.zones(), d.distributors(), d.thermowells(), new ReactorDesign.Sets(3e7, d.sets().quenchKilogramsPerSecond())));
        refused("sets.outlet_pascal", d -> new ReactorDesign(d.diameterMetres(), d.zones(), d.distributors(), d.thermowells(), new ReactorDesign.Sets(0, d.sets().quenchKilogramsPerSecond())));
        refused("sets.quench_kilograms_per_second", d -> zones(d, d.zones(), d.distributors(), List.of(1.5)));
        refused("sets.quench_kilograms_per_second[0]", d -> zones(d, d.zones(), d.distributors(), List.of(-1.0, 0.0)));
        refused("sets.quench_kilograms_per_second[1]", d -> zones(d, d.zones(), d.distributors(), List.of(1.5, 0.5)));
    }

    @Test void aFlowSetAboveItsValvesCapacityStands() {
        var d = valid();
        var above = zones(d, d.zones(), d.distributors(), List.of(9.0, 0.0));
        assertSame(above, ReactorDesign.checked(above), "the cycle passes what the valve allows and names QUENCH_SHORT");
    }

    @Test void aZoneHoldsWholeItemsAndTheBedIsTheHeightTheyFill() {
        // Plan T8's example, a 0.4 m pilot zone of 1 m holding one item, needs a bulk density of 796 kg/m3 or more: the
        // reference pellet's 685 kg/m3 fills 0.126 m3 with 86 kg, no whole item (reported to the main thread).
        assertEquals(0, ReactorDesign.itemCapacity(1, .4, 685));
        assertEquals(1, ReactorDesign.itemCapacity(1, .4, 800));
        int items = ReactorDesign.itemCapacity(4, 2, 685);
        assertEquals((int) Math.floor(Math.PI * 4 * 685 / 100), items);
        double filled = ReactorDesign.filledHeight(items, 2, 685);
        assertTrue(filled <= 4 && filled > 4 - 100 / (685 * Math.PI), "the whole items fill " + filled + " m of the 4 m zone");
    }
}
