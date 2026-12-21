package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.ReactorColumnTest;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.TrickleBedReactorDesign;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A built trickle-bed reactor's Overview data (batch 2026-12-11-catalyst-trickle-bed, W4.6) on a hand-made page: the vessel as
 * its shape lays it out (zones, the distributors that inject, the thermowells' depths from the bed's top); the thermowells' tags
 * from the top down and each one's reading found where the bed's solve lists it (zone by zone); the right glass's Bed page first,
 * then the nozzles' streams in the stream's order; every count from the shape, so the overview stands before the first view.
 * No number of a solve is pinned: the page is made up.
 */
class ReactorOverviewDataTest {
    private static final java.util.Map<String, String> ENGLISH = english();
    private static final Set<String> MISSING = new java.util.TreeSet<>();
    private static final HeatControlColumn.Texts TEXTS = texts("gui.icheme.fluid."), NAMES = texts("gui.icheme.");

    private static java.util.Map<String, String> english() {
        try (var reader = java.nio.file.Files.newBufferedReader(java.nio.file.Path.of("src/main/resources/assets/icheme/lang/en_us.json"))) {
            var out = new java.util.HashMap<String, String>();
            for (var entry : com.google.gson.JsonParser.parseReader(reader).getAsJsonObject().entrySet())
                out.put(entry.getKey(), entry.getValue().getAsString());
            return out;
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static HeatControlColumn.Texts texts(String prefix) {
        return (key, args) -> {
            String line = ENGLISH.get(prefix + key);
            if (line == null) {
                MISSING.add(prefix + key);
                return key;
            }
            return args.length == 0 ? line : String.format(Locale.ROOT, line, args);
        };
    }

    /** A 3 m trickle bed of zones 3.5, 4.5 and 6 m, its distributor under the top zone not injecting, seven thermowells listed from the bottom up. */
    static EquipmentShape reactor() {
        int skirt = UnitDesign.of(Kind.TRICKLE_BED_REACTOR).defaultSupport(3, 3);
        return EquipmentShape.unit(Kind.TRICKLE_BED_REACTOR, 3, 3, Heading.NORTH, skirt).withZones(List.of(3.5, 4.5, 6.0)).withQuench(0b110)
                .withThermowells(List.of(1.0, 3.0, 5.5, 8.0, 10.5, 13.0, 15.5));
    }

    @Test
    void onlyATrickleBedDrawsTheReactorsOverview() {
        assertTrue(ReactorOverviewData.supports(reactor()));
        assertFalse(ReactorOverviewData.supports(EquipmentShape.unit(Kind.SHELL_BOILER, 2.4, UnitDesign.of(Kind.SHELL_BOILER).defaultLength(2.4), Heading.NORTH, 0)));
        assertFalse(ReactorOverviewData.supports(null));
    }

    @Test
    void theVesselIsTheShapesLayoutItsTagsFromTheTopDown() {
        var shape = reactor();
        var data = new ReactorOverviewData(shape, 0, 0, 0);
        var spec = data.spec();
        assertArrayEquals(new double[]{3.5, 4.5, 6.0}, spec.zones());
        assertArrayEquals(new boolean[]{false, true}, spec.quench(), "only the lower distributor injects");
        int wells = spec.wells().length;
        assertEquals(7, wells);
        var layout = TrickleBedReactorDesign.layout(shape);
        var tags = new HashSet<String>();
        var readings = new HashSet<Integer>();
        for (int j = 0; j < wells; j++) {
            double depth = spec.wells()[j];
            assertTrue(depth >= 0 && depth <= spec.bed() + 1e-9, "well " + j + " inside the bed: " + depth);
            int z = layout.wellZones()[j];
            assertTrue(depth >= spec.top(z) - 1e-9 && depth <= spec.top(z + 1) + 1e-9, "well " + j + " inside its zone " + z);
            tags.add(data.tag(j));
            readings.add(data.reading(j));
            for (int k = 0; k < wells; k++) {
                if (spec.wells()[j] < spec.wells()[k])
                    assertTrue(Integer.parseInt(data.tag(j).substring(3)) < Integer.parseInt(data.tag(k).substring(3)), "TI numbers count down the bed");
                if (layout.wellZones()[j] < layout.wellZones()[k]) assertTrue(data.reading(j) < data.reading(k), "the solve lists the wells zone by zone");
            }
        }
        assertEquals(wells, tags.size(), "one tag a thermowell");
        assertEquals(wells, readings.size(), "one reading a thermowell");
        assertEquals("TI-1", data.tag(wells - 1), "the shape lists from the bottom up: its last is the highest");
    }

    @Test
    void beforeTheFirstViewEveryRowStandsFromTheShape() {
        MISSING.clear();
        var data = new ReactorOverviewData(reactor(), 0, 0, 0);
        var overview = data.view(null, ReactorColumnTest.UNITS, TEXTS, NAMES);
        assertEquals(ReactorOverviewData.BED, overview.sources().getFirst().key(), "the Bed page leads the right glass");
        assertFalse(overview.sources().getFirst().sampled());
        assertEquals(3, overview.column().zones().size());
        assertArrayEquals(new boolean[]{false, true}, overview.column().injects());
        assertFalse(overview.figure().read(), "no reading before the first view");
        for (var zone : overview.column().zones()) assertEquals(-1, zone.colour(), "no catalyst published yet");
        for (var zone : overview.bed().zones()) {
            assertEquals(TEXTS.get("reactor.empty"), zone.catalyst());
            assertEquals("—", zone.rise());
            assertNull(zone.activity());
        }
        assertTrue(MISSING.isEmpty(), MISSING.toString());
    }

    @Test
    void aPublishedPageFillsTheProfileTheBedAndTheColumn() {
        MISSING.clear();
        var data = new ReactorOverviewData(reactor(), 0, 0, 0);
        var page = ReactorColumnTest.page(new boolean[]{false, true}, true, 7, List.of());
        var view = new FluidView(1, 0, 0, 0, "RUNNING", null, 0, List.of()).withReactor(page);
        var overview = data.view(view, ReactorColumnTest.UNITS, TEXTS, NAMES);
        assertTrue(overview.figure().read());
        for (int j = 0; j < 7; j++)
            assertEquals(page.wellKelvin()[data.reading(j)] - 273.15, overview.figure().wells()[j], 1e-9, "well " + j + " shows its own reading");
        assertSame(page, overview.column().page());
        for (int z = 0; z < 3; z++) {
            assertEquals(page.catalystKilograms()[z], overview.column().zones().get(z).kilograms());
            assertEquals(0, overview.column().zones().get(z).colour(), "a filled zone whose design the view does not name: the first colour");
            assertEquals(ReactorColumnTest.UNITS.number(page.zoneRise()[z]) + " K", overview.bed().zones().get(z).rise());
            assertEquals("—", overview.bed().zones().get(z).catalyst(), "the view names no design yet");
        }
        // The streams in the stream's order after the Bed page: feed, hydrogen, quench, effluent.
        var order = List.of(NAMES.get("vessel.role.feed"), NAMES.get("vessel.role.hydrogen"), NAMES.get("vessel.role.quench"), NAMES.get("vessel.role.effluent"));
        var seen = new ArrayList<Integer>();
        for (var source : overview.sources()) if (order.contains(source.label())) seen.add(order.indexOf(source.label()));
        assertFalse(seen.isEmpty(), "the nozzles' streams follow the Bed page");
        for (int i = 1; i < seen.size(); i++) assertTrue(seen.get(i - 1) <= seen.get(i), "in the stream's order: " + seen);
        assertTrue(MISSING.isEmpty(), MISSING.toString());
    }
}
