package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit;
import com.wormzjl.icheme.science.material.MaterialCatalog;

import java.util.LinkedHashMap;
import java.util.List;

/** The process simulator's sheet of U-800, the reaction test world's hydrogen unit (batch 2026-12-25-amine-absorption): its tags, streams and set points in {@link HydrogenUnit}. */
public final class HydrogenUnitSheets {
    private HydrogenUnitSheets() {}

    /** U-800: the raw gas and the loops' purges through X-801; its product through three stages, each cooled behind it, to the header, which gives two units their set flow and the third what is left. */
    public static Flowsheet hydrogen(MaterialCatalog catalog) {
        var s = new HydroUnitSheets.Sheet();
        s.unit(HydrogenUnit.FEED_MIXER, "mixer", 60, 60, "{\"inlets\":" + (1 + HydrogenUnit.LOOPS.size()) + "}");
        var raw = new LinkedHashMap<String, Double>();
        HydrogenUnit.RAW_GAS.forEach((id, share) -> raw.put(id, share * HydrogenUnit.RAW_FLOW));
        s.feed(HydrogenUnit.RAW, HydrogenUnit.FEED_MIXER, "in/1", new Flowsheet.Feed(HydrogenUnit.RAW_TEMPERATURE, HydrogenUnit.RAW_PRESSURE, raw, List.of()));
        // Behind the loops' purge valves: at the header's pressure.
        int inlet = 2;
        for (var loop : HydrogenUnit.LOOPS)
            s.feed(HydrogenUnit.purge(loop.unit()), HydrogenUnit.FEED_MIXER, "in/" + inlet++, new Flowsheet.Feed(TreatingUnit.LEAN_TEMPERATURE, HydrogenUnit.RAW_PRESSURE, loop.purge(), List.of()));
        s.unit(HydrogenUnit.ADSORBERS, AdsorberUnit.TYPE, 170, 50, "{\"adsorbent\":\"" + HydrogenUnit.ADSORBENT + "\",\"beds\":" + HydrogenUnit.BEDS + ",\"diameter\":" + HydrogenUnit.DIAMETER
                + ",\"charge\":1,\"pressure_mode\":\"set\",\"pressure\":" + HydrogenUnit.PRODUCT_PRESSURE + ",\"tail_pressure\":" + HydrogenUnit.TAIL_PRESSURE + ",\"step_mode\":\"feed\",\"feed_volumes\":"
                + HydrogenUnit.STEP_VOLUMES + ",\"purge\":" + HydrogenUnit.PURGE_RATIO + ",\"equalizations\":" + HydrogenUnit.EQUALIZATIONS + "}");
        s.stream(HydrogenUnit.FEED, HydrogenUnit.FEED_MIXER, "out", HydrogenUnit.ADSORBERS, AdsorberUnit.IN);
        s.stream(HydrogenUnit.TAIL, HydrogenUnit.ADSORBERS, AdsorberUnit.OFF_GAS, null, null);
        String from = HydrogenUnit.ADSORBERS, port = AdsorberUnit.PRODUCT;
        for (int k = 0; k < HydrogenUnit.STAGES.size(); k++) {
            String frame = HydrogenUnit.COMPRESSORS.get(k), cooler = HydrogenUnit.COOLERS.get(k);
            // Over the cooler's tubes: the next frame's suction stands at the stage's pressure.
            s.unit(frame, "compressor", 280 + 160 * k, 50, HydroUnitSheets.outlet(HydrogenUnit.STAGES.get(k) + HydrogenUnit.COOLER_DROP));
            s.unit(cooler, "cooler", 360 + 160 * k, 50, HydroUnitSheets.cooler(HydrogenUnit.COOLED, HydrogenUnit.COOLER_DROP));
            s.stream("hydrogen " + (2 * k + 1), from, port, frame, "in");
            s.stream("hydrogen " + (2 * k + 2), frame, "out", cooler, "a");
            from = cooler;
            port = "b";
        }
        var loops = HydrogenUnit.LOOPS;
        s.unit(HydrogenUnit.HEADER_SPLIT, "splitter", 780, 60, "{\"mode\":\"flows\",\"outlets\":[{\"id\":\"1\",\"flow\":" + loops.get(0).takes() + "},{\"id\":\"2\",\"flow\":" + loops.get(1).takes() + "},{\"id\":\"3\"}]}");
        s.stream(HydrogenUnit.HEADER, from, port, HydrogenUnit.HEADER_SPLIT, "in");
        for (int k = 0; k < loops.size(); k++) s.stream(HydrogenUnit.makeup(loops.get(k).unit()), HydrogenUnit.HEADER_SPLIT, "out/" + (k + 1), null, null);
        return s.build(catalog, List.of());
    }
}
