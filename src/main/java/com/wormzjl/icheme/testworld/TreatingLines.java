package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.testworld.HydroUnitRig.End;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * The solvent's lines between U-600 and the absorbers of the three hydroprocessing units (batch 2026-12-25-amine-absorption, T1.7): the first lines between units of a test world. Each begins
 * and ends at a pipe its unit left open at its edge ({@link HydroUnitRig#joins}).
 *
 * <pre>
 *  plan view, north up
 *   +-- U-300 --+   +-- U-400 --+   +-- U-500 --+==+
 *         ||              ||        |           |  ||
 *         ||              ||        +-----------+  ||
 *         ||              ||                       ||
 *         ++==============++=========================   the lanes, in the gap north of U-600
 *                                       | | | |
 *                                 +-------- U-600 --------+
 * </pre>
 * They run on racks a player walks under, the rich ones two blocks over the lean ones, so no two meet where they cross. Each unit has a lean line of its own from its pump. The rich ones run into one: the
 * largest unit's goes through to U-600, and the others end on it. A rich line is let down at its absorber, so it stands at the flash drum's pressure and carries the gas that comes out.
 */
final class TreatingLines {
    private TreatingLines() {}

    /** The heights the lean and the rich lines run at, blocks over the ground. */
    static final int LEAN_RACK = 4, RICH_RACK = 6;

    /** One unit's four ends: where its lean solvent leaves U-600 and reaches the unit, and where its rich solvent leaves the unit and returns to U-600, the same for every unit. */
    record Join(TreatingUnit.LeanPump pump, End leaves, End reaches, End rich, End returns) {
    }

    /**
     * The lines of {@code joins} to the unit whose box has the corners {@code low} and {@code high}, {@code raised} blocks over their racks: each up from its unit's edge, straight to its lane north of that box, along
     * it, and in from the north. A unit that opens to the east has the box's east edge in line with its own, and its lines run down beside both. The lean lanes lie in the order of {@code joins}, whose pumps
     * stand from west to east, the first nearest the box: so none crosses another.
     */
    static List<UnitLines.Run> runs(List<Join> joins, BlockPos low, BlockPos high, int raised) {
        var out = new ArrayList<UnitLines.Run>();
        for (int i = 0; i < joins.size(); i++) {
            var j = joins.get(i);
            var cells = UnitLines.cells(j.reaches(), j.leaves(), low.getZ() - 1 - 2 * i, high.getX() + 2, low.getY() + LEAN_RACK + raised);
            out.add(new UnitLines.Run(j.pump().lean(), cells.reversed(), j.leaves().pipe(), j.reaches().pipe()));
        }
        var rich = new LinkedHashMap<String, End>();
        joins.stream().sorted(Comparator.comparingDouble(join -> -join.pump().flow())).forEach(j -> rich.put(j.pump().rich(), j.rich()));
        if (!joins.isEmpty()) out.addAll(UnitLines.collected(rich, joins.getFirst().returns(), low.getZ() - 1 - 2 * joins.size(), high.getX() + 4, low.getY() + RICH_RACK + raised));
        return out;
    }

    /** Lays the lines between {@code treating} and {@code units}, each of which stands with its ends open. */
    static UnitLines join(TreatingRig treating, List<HydroUnitRig> units) {
        var joins = new ArrayList<Join>();
        var bores = new LinkedHashMap<String, Double>();
        for (var pump : TreatingUnit.LEAN_PUMPS) for (var unit : units) {
            if (unit.absorber == null || !unit.absorber.pump().equals(pump)) continue;
            joins.add(new Join(pump, treating.joins.get(pump.lean()), unit.joins.get(LoopAbsorber.LEAN), unit.joins.get(LoopAbsorber.RICH), treating.joins.get(TreatingUnit.RICH)));
            bores.put(pump.lean(), treating.bores.get(pump.lean()));
            bores.put(pump.rich(), unit.bores.get(LoopAbsorber.RICH));
        }
        var ends = new ArrayList<End>();
        for (var j : joins) ends.addAll(List.of(j.leaves(), j.reaches(), j.rich(), j.returns()));
        return UnitLines.lay(treating, units, ends, raised -> runs(joins, treating.plant.low, treating.plant.high, raised), bores, Service::treating);
    }
}
