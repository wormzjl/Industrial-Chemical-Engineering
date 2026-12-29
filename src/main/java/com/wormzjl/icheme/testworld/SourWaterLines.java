package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.testworld.HydroUnitRig.End;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The water's lines between U-700 and the three hydroprocessing units (batch 2026-12-25-amine-absorption, N5): their five sour waters to its drum, and the stripped water back to their four wash pumps. The sour
 * water runs lowest, under the solvent's ({@link TreatingLines}), so its line stays full of water; the wash water runs under its pump's pressure over the hydrogen's ({@link HydrogenLines}). Of each kind the
 * largest goes through and the others end on it.
 */
final class SourWaterLines {
    private SourWaterLines() {}

    /** The heights the sour and the wash waters run at, blocks over the ground; their lanes' way north of U-700's box, clear of the solvent's and the hydrogen's. */
    static final int SOUR_RACK = 2, WASH_RACK = 12, LANE = 6;

    /** One water's line {@code line}, {@code flow} kg/s, by its two ends: the unit's and U-700's. */
    record Join(String line, double flow, End unit, End home) {
    }

    /**
     * The lines of {@code sours} and {@code washes} to U-700, whose box has the corner {@code low}, {@code raised} blocks over their racks; {@code east} is the x beside the row's last box, where a unit that opens
     * to the east has its line run down.
     */
    static List<UnitLines.Run> runs(List<Join> sours, List<Join> washes, BlockPos low, int east, int raised) {
        int lane = low.getZ() - LANE;
        var out = new ArrayList<UnitLines.Run>();
        if (!sours.isEmpty()) out.addAll(UnitLines.collected(ends(sours), sours.getFirst().home(), lane, east, low.getY() + SOUR_RACK + raised));
        // Laid from the header, the way the water goes.
        if (!washes.isEmpty()) for (var run : UnitLines.collected(ends(washes), washes.getFirst().home(), lane, east, low.getY() + WASH_RACK + raised))
            out.add(new UnitLines.Run(run.name(), run.cells().reversed(), run.after(), run.before()));
        return out;
    }

    private static Map<String, End> ends(List<Join> joins) {
        var out = new LinkedHashMap<String, End>();
        joins.stream().sorted(Comparator.comparingDouble(j -> -j.flow())).forEach(j -> out.put(j.line(), j.unit()));
        return out;
    }

    /** Lays the lines between {@code water} and {@code units}, by their names, which stand with their ends open; {@code east} is the row's last box's east edge. */
    static UnitLines join(SourWaterRig water, Map<String, HydroUnitRig> units, int east) {
        var sours = new ArrayList<Join>();
        for (var w : SourWaterUnit.WATERS) if (units.containsKey(w.unit())) sours.add(new Join(w.line(), w.mass(), units.get(w.unit()).joins.get(w.stream()), water.joins.get(SourWaterUnit.FEED)));
        var washes = new ArrayList<Join>();
        for (var w : SourWaterUnit.WASHES) if (units.containsKey(w.unit())) washes.add(new Join(w.line(), w.mass(), units.get(w.unit()).joins.get(w.stream()), water.joins.get(SourWaterUnit.WASH)));
        var bores = new LinkedHashMap<String, Double>();
        var ends = new ArrayList<End>();
        for (var kind : List.of(sours, washes)) {
            for (var j : kind) {
                bores.put(j.line(), SourWaterUnit.branch(j.flow()));
                ends.addAll(List.of(j.unit(), j.home()));
            }
            // What goes through carries all.
            kind.stream().max(Comparator.comparingDouble(Join::flow)).ifPresent(j -> bores.put(j.line(), SourWaterUnit.TRUNK));
        }
        return UnitLines.lay(water, List.copyOf(units.values()), ends, raised -> runs(sours, washes, water.plant.low, east + 2, raised), bores, Service::sourWater);
    }
}
