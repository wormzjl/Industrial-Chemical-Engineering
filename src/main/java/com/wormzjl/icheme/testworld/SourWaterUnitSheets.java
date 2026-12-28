package com.wormzjl.icheme.testworld;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.sizing.DrumSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit;
import com.wormzjl.icheme.science.material.MaterialCatalog;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The process simulator's sheet of U-700, the reaction test world's sour water stripper (batch 2026-12-25-amine-absorption, T1.8b): its tags, streams and
 * set points in {@link SourWaterUnit}. The three hydroprocessing units' sour waters come as one feed.
 */
public final class SourWaterUnitSheets {
    private SourWaterUnitSheets() {}

    /** kg/mol of water; kg of nitrogen and of sulfur an ion's tag counts per mole of it. */
    static final double WATER_MASS = .0180153, NITROGEN = .014007, SULFUR = .032065;

    /**
     * U-700: the sour waters let their hydrogen go in D-701 and are pumped through E-701, where the stripped water warms them, onto T-701's second tray. The
     * kettle's steam carries the ammonia and the hydrogen sulfide out of its top; the condenser returns all of its water.
     */
    public static Flowsheet stripping(MaterialCatalog catalog) {
        var s = new HydroUnitSheets.Sheet();
        s.feed(SourWaterUnit.FEED, SourWaterUnit.DRUM, "in", sour());
        s.unit(SourWaterUnit.DRUM, "drum", 60, 60, HydroUnitSheets.drum(SourWaterUnit.DRUM_PRESSURE));
        s.stream(SourWaterUnit.DRUM_GAS, SourWaterUnit.DRUM, "gas", null, null);
        s.unit(SourWaterUnit.FEED_PUMP, "pump", 130, 140, HydroUnitSheets.outlet(SourWaterUnit.PUMP_PRESSURE));
        s.stream("sour 1", SourWaterUnit.DRUM, "water", SourWaterUnit.FEED_PUMP, "in");
        s.unit(SourWaterUnit.EXCHANGER, "exchanger", 220, 140, HydroUnitSheets.exchanger(SourWaterUnit.FEED_PREHEAT, .2e5, .3e5));
        s.stream("sour 2", SourWaterUnit.FEED_PUMP, "out", SourWaterUnit.EXCHANGER, "tube_a");
        s.unit(SourWaterUnit.STRIPPER, "column", 370, 40, column(1));
        s.stream(SourWaterUnit.COLUMN_FEED, SourWaterUnit.EXCHANGER, "tube_b", SourWaterUnit.STRIPPER, ColumnUnit.FEED);
        s.stream(SourWaterUnit.SOUR_GAS, SourWaterUnit.STRIPPER, ColumnUnit.OVERHEAD, null, null);
        s.feed(SourWaterUnit.STEAM, SourWaterUnit.STRIPPER, "reboiler_a", water(TreatingUnit.STEAM_TEMPERATURE, TreatingUnit.STEAM_PRESSURE, SourWaterUnit.STEAM_FLOW));
        s.stream(SourWaterUnit.CONDENSATE, SourWaterUnit.STRIPPER, "reboiler_b", null, null);
        s.guess("stripped 1", SourWaterUnit.STRIPPER, ColumnUnit.BOTTOMS, SourWaterUnit.EXCHANGER, "shell_a",
                water(SourWaterUnit.WATER_BOILS, SourWaterUnit.COLUMN_PRESSURE + SourWaterUnit.TRAYS * HydroUnit.TRAY_DROP, SourWaterUnit.water() * WATER_MASS));
        s.stream(SourWaterUnit.STRIPPED, SourWaterUnit.EXCHANGER, "shell_b", null, null);
        // Size all proposes a standing receiver: the rig's lies.
        return s.build(catalog, List.of(), FlowsheetSolver.Settings.DEFAULT, SizingFacts.NONE.with(SourWaterUnit.RECEIVER, chosen(SourWaterUnit.RECEIVER_SIZE)));
    }

    private static SizingFacts.UnitFacts chosen(DrumSizing.Size size) {
        return new SizingFacts.UnitFacts(SizingFacts.Mode.FIXED, size.type(), size, null, new JsonObject(), new JsonObject());
    }

    /** T-701's settings at {@code share} of the sheet's reboiler duty, which a running column holds per mole of its feed; its diameter still to size. */
    static String column(double share) {
        return "{\"assay\":\"\",\"condensate\":\"RETURNED\",\"stages\":" + SourWaterUnit.TRAYS + ",\"feed_stage\":" + SourWaterUnit.FEED_TRAY + ",\"top_pressure\":" + SourWaterUnit.COLUMN_PRESSURE + ",\"stage_drop\":"
                + HydroUnit.TRAY_DROP + ",\"diameter\":1.5,\"condenser\":\"EXCHANGER\",\"condenser_temperature\":" + SourWaterUnit.CONDENSER_TEMPERATURE + ",\"reboiler_duty\":" + share * SourWaterUnit.REBOILER_DUTY
                + ",\"reboiler_drop\":0.1e5,\"draws\":[],\"steam\":[],\"pumparounds\":[]}";
    }

    /** The five waters as one stream, as they leave their valves: what is dissolved as molecules by the mole, their salt as the ions on their water. */
    static Flowsheet.Feed sour() {
        var amounts = new LinkedHashMap<String, Double>();
        amounts.put("Hydrogen", SourWaterUnit.HYDROGEN);
        amounts.put(SourWaterUnit.SULFIDE, SourWaterUnit.sum(SourWaterUnit.Water::sulfide));
        amounts.put(SourWaterUnit.AMMONIA, SourWaterUnit.sum(SourWaterUnit.Water::ammonia));
        amounts.put("Water", SourWaterUnit.water());
        return new Flowsheet.Feed(SourWaterUnit.FEED_TEMPERATURE, SourWaterUnit.LINE_PRESSURE, amounts, List.of(), new JsonObject(), new Flowsheet.Crude("sour water", Map.of(), new JsonObject(), Map.of(), ions()));
    }

    /** The ions of {@link #sour}, kg of the atom that names each per kg of water. */
    static Map<String, Map<String, Double>> ions() {
        double salt = SourWaterUnit.sum(SourWaterUnit.Water::salt) / (SourWaterUnit.water() * WATER_MASS);
        // In one order in every run: the stored case is this sheet byte for byte.
        var ions = new LinkedHashMap<String, Map<String, Double>>();
        ions.put("ammonium", Map.of("Water", salt * NITROGEN));
        ions.put("bisulfide", Map.of("Water", salt * SULFUR));
        return ions;
    }

    /** {@code flow} kg/s of water. */
    private static Flowsheet.Feed water(double temperature, double pressure, double flow) {
        return new Flowsheet.Feed(temperature, pressure, Map.of("Water", flow / WATER_MASS), List.of());
    }
}
