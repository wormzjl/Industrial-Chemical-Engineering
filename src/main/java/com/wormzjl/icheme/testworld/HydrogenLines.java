package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.testworld.HydroUnitRig.End;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The hydrogen's lines between U-800 and the three gas loops (batch 2026-12-25-amine-absorption, package T): the header's branches to their make-up valves, and their purges back to the adsorbers' feed. They run
 * over the solvent's ({@link TreatingLines}), the purges two blocks over the make-ups. Of each kind the largest unit's goes through to U-800 and the others end on it.
 */
final class HydrogenLines {
    private HydrogenLines() {}

    /** The heights the make-ups and the purges run at, blocks over the ground. */
    static final int MAKEUP_RACK = 8, PURGE_RACK = 10;

    /** One unit's four ends: where U-800's header leaves and the unit takes its make-up, and where the unit gives its purge and U-800 takes it. */
    record Join(HydrogenUnit.Loop loop, End leaves, End reaches, End gives, End returns) {
    }

    /**
     * The lines of {@code joins} to U-800, whose box has the corner {@code low}, {@code raised} blocks over their racks; {@code east} is the x beside the row's last box, where a unit that opens to the east has
     * its line run down.
     */
    static List<UnitLines.Run> runs(List<Join> joins, BlockPos low, int east, int raised) {
        var makeups = new LinkedHashMap<String, End>();
        var purges = new LinkedHashMap<String, End>();
        joins.stream().sorted(Comparator.comparingDouble(j -> -j.loop().takes())).forEach(j -> {
            makeups.put(HydrogenUnit.makeup(j.loop().unit()), j.reaches());
            purges.put(HydrogenUnit.purge(j.loop().unit()), j.gives());
        });
        var out = new ArrayList<UnitLines.Run>();
        if (joins.isEmpty()) return out;
        // Laid from the header, the way the hydrogen goes.
        for (var run : UnitLines.collected(makeups, joins.getFirst().leaves(), low.getZ() - 2, east, low.getY() + MAKEUP_RACK + raised)) out.add(new UnitLines.Run(run.name(), run.cells().reversed(), run.after(), run.before()));
        out.addAll(UnitLines.collected(purges, joins.getFirst().returns(), low.getZ() - 4, east, low.getY() + PURGE_RACK + raised));
        return out;
    }

    /** Lays the lines between {@code hydrogen} and {@code units}, which stand with their ends open; {@code east} is the row's last box's east edge. */
    static UnitLines join(HydrogenRig hydrogen, Map<String, HydroUnitRig> units, int east) {
        var joins = new ArrayList<Join>();
        var bores = new LinkedHashMap<String, Double>();
        for (var loop : HydrogenUnit.LOOPS) {
            var unit = units.get(loop.unit());
            if (unit == null) continue;
            joins.add(new Join(loop, hydrogen.joins.get(HydrogenUnit.HEADER), unit.joins.get(HydroUnit.MAKEUP), unit.joins.get(LoopAbsorber.PURGE), hydrogen.joins.get(HydrogenUnit.PURGES)));
            bores.put(HydrogenUnit.makeup(loop.unit()), HydrogenUnit.BRANCH_BORES.getOrDefault(loop.unit(), HydrogenUnit.HEADER_BORE));
            bores.put(HydrogenUnit.purge(loop.unit()), HydrogenUnit.SIZED.bore(HydrogenUnit.purge(loop.unit())));
        }
        // What goes through carries all.
        joins.stream().max(Comparator.comparingDouble(j -> j.loop().takes())).ifPresent(j -> {
            bores.put(HydrogenUnit.makeup(j.loop().unit()), hydrogen.bores.get(HydrogenUnit.HEADER));
            bores.put(HydrogenUnit.purge(j.loop().unit()), hydrogen.bores.get(HydrogenUnit.PURGES));
        });
        var ends = new ArrayList<End>();
        for (var j : joins) ends.addAll(List.of(j.leaves(), j.reaches(), j.gives(), j.returns()));
        return UnitLines.lay(hydrogen, List.copyOf(units.values()), ends, raised -> runs(joins, hydrogen.plant.low, east + 6, raised), bores, Service::hydrogen);
    }
}
