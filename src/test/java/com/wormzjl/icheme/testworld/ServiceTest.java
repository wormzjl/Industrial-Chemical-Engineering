package com.wormzjl.icheme.testworld;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.Paint;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The test worlds' colour code (owner, 2026-12-25: equipment and lines coloured by their function). */
class ServiceTest {
    @Test
    void eachServiceHasItsOwnSwatchAndBareFlanges() {
        var seen = new HashSet<Integer>();
        for (var service : Service.values()) {
            assertNotNull(Paint.swatch(service.paint().primary()), service + " is a colour a player can pick");
            assertTrue(seen.add(service.paint().primary()), service + " shares its colour");
            assertEquals(Paint.BARE, service.paint().secondary());
        }
    }

    @Test
    void equipmentIsColouredByWhatItDoes() {
        for (var kind : Kind.values()) assertEquals(Service.equipment(Kind.COLUMN).structure(), Service.equipment(kind).structure(), kind + "'s steel");
        for (var kinds : List.of(List.of(Kind.PUMP, Kind.COMPRESSOR, Kind.MOTOR), List.of(Kind.VERTICAL_HEATER, Kind.CABIN_HEATER, Kind.SHELL_BOILER),
                List.of(Kind.EXCHANGER, Kind.AIR_COOLER, Kind.INDUCED_DRAFT_COOLING_TOWER), List.of(Kind.TRICKLE_BED_REACTOR, Kind.ADSORBER), List.of(Kind.COLUMN, Kind.DRUM, Kind.DESALTER)))
            assertEquals(1, kinds.stream().map(k -> Service.equipment(k).body()).distinct().count(), kinds.toString());
        assertEquals(6, List.of(Kind.PUMP, Kind.VERTICAL_HEATER, Kind.EXCHANGER, Kind.TRICKLE_BED_REACTOR, Kind.COLUMN, Kind.TANK).stream()
                .map(k -> Service.equipment(k).body()).distinct().count());
    }

    @Test
    void aLineTakesTheServiceOfWhatItCarriesInItsOwnUnit() {
        assertEquals(Service.FEED_OIL, Service.crude(CrudeUnitPlant.preheat(3)));
        // The same names carry something else in another unit.
        assertEquals(Service.FEED_OIL, Service.crude(CrudeUnitPlant.CHARGE));
        assertEquals(Service.HEAVY_OIL, Service.vacuum(CrudeUnitPlant.CHARGE));
        assertEquals(Service.HEAVY_OIL, Service.crude(CrudeUnitPlant.BOTTOMS));
        assertEquals(Service.OIL, Service.diesel(CrudeUnitPlant.BOTTOMS));
        // A column's own lines, wherever it stands, and a vacuum unit's to its pumps.
        for (var name : List.of("overhead", "reflux", "draw2", "pa1 return")) assertEquals(Service.OIL, Service.cracker(name), name);
        assertEquals(Service.STEAM, Service.crude(CrudeUnitPlant.STEAM_HEADER));
        assertEquals(Service.WATER, Service.crude("boiler2 feedwater"));
        assertEquals(Service.WASTE_WATER, Service.crude("tower blowdown"));
        assertEquals(Service.FUEL_GAS, Service.crude("boiler1 fuel"));
        assertEquals(Service.WASTE_WATER, Service.vacuum("water suction"));
        assertEquals(Service.HEAVY_OIL, Service.vacuum("bottoms suction"));
        // A reactor's four sides.
        assertEquals(Service.FEED_OIL, Service.diesel(HydroUnit.CHARGE));
        assertEquals(Service.HYDROGEN, Service.diesel(HydroUnit.QUENCH));
        assertEquals(Service.EFFLUENT, Service.residue(HydroResidueUnit.EFFLUENT));
        assertEquals(Service.OIL, Service.cracker(HydroCrackerUnit.RECYCLE_CHARGE));
        // The absorber's gas and its solvent, by the same names in all three units.
        for (java.util.function.Function<String, Service> unit : List.<java.util.function.Function<String, Service>>of(Service::diesel, Service::residue, Service::cracker)) {
            assertEquals(Service.HYDROGEN, unit.apply(LoopAbsorber.GAS));
            assertEquals(Service.SOLVENT, unit.apply(LoopAbsorber.LEAN));
            assertEquals(Service.SOLVENT, unit.apply(LoopAbsorber.RICH));
        }
        // The treating unit's solvent, lean and rich, and its column's own lines, which carry no oil.
        for (var pump : TreatingUnit.LEAN_PUMPS) for (var name : List.of(pump.suction(), pump.lean(), pump.rich(), pump.spillback())) assertEquals(Service.SOLVENT, Service.treating(name), name);
        for (var name : List.of(TreatingUnit.RICH, TreatingUnit.COLUMN_FEED, "feed", CrudeUnitPlant.BOTTOMS, TreatingUnit.LEAN)) assertEquals(Service.SOLVENT, Service.treating(name), name);
        assertEquals(Service.FUEL_GAS, Service.treating("overhead"));
        assertEquals(Service.WASTE_WATER, Service.treating("reflux"));
        assertEquals(Service.WATER, Service.treating(CrudeUnitPlant.CONDENSER_WATER));
        assertEquals(Service.NITROGEN, Service.treating(TreatingUnit.VENT));
        // The stripper's water, sour up to the column and clean behind it.
        for (var name : List.of(SourWaterUnit.FEED, SourWaterUnit.COLUMN_FEED, "feed", "reflux")) assertEquals(Service.WASTE_WATER, Service.sourWater(name), name);
        for (var name : List.of(CrudeUnitPlant.BOTTOMS, SourWaterUnit.STRIPPED, SourWaterUnit.WASH, CrudeUnitPlant.CONDENSER_WATER)) assertEquals(Service.WATER, Service.sourWater(name), name);
        for (var water : SourWaterUnit.WATERS) assertEquals(Service.WASTE_WATER, Service.sourWater(water.line()), water.line());
        for (var wash : SourWaterUnit.WASHES) assertEquals(Service.WATER, Service.sourWater(wash.line()), wash.line());
        assertEquals(Service.NITROGEN, Service.sourWater(SourWaterUnit.VENT));
        assertEquals(Service.FUEL_GAS, Service.sourWater("offgas"));
        assertNull(Service.crude("no such line"));
    }
}
