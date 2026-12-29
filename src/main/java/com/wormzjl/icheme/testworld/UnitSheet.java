package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.runtime.control.ControlFacts;
import net.minecraft.core.BlockPos;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;

/**
 * Where a unit's pieces stand on a screen, by their tags: one arrangement for its Control station's Flowsheet and its process simulator's, so the two read alike (batch 2026-12-25-amine-absorption,
 * {@code TEST_WORLD_LAYOUT_PLAN.md}, L7). It is the unit's process flow diagram, not its plot: the flow runs from left to right, the high-pressure train in one row, the gas loop back over it, the low pressure
 * under it, a machine's motor in the cell below the machine.
 *
 * @param cells each tag's cell, columns from the left and rows from the top
 */
record UnitSheet(Map<String, Cell> cells) {
    /** The most columns and rows a unit takes: a station shows all of it at full size in a window of 960 by 540 GUI px, and at half size in one of 480 by 270. */
    static final int COLUMNS = 10, ROWS = 5;

    record Cell(int column, int row) {
        Cell {
            if (column < 0 || column >= COLUMNS || row < 0 || row >= ROWS) throw new IllegalArgumentException("No cell " + column + ", " + row);
        }

        /** Its corner on the sheet, design px. */
        ControlFacts.Place place() {
            return new ControlFacts.Place(column * YardKit.GRID_X, row * YardKit.GRID_Y);
        }
    }

    UnitSheet {
        cells = Collections.unmodifiableMap(new LinkedHashMap<>(cells));
        if (new LinkedHashSet<>(cells.values()).size() != cells.size()) throw new IllegalArgumentException("Two pieces in one cell: " + cells);
    }

    /** A machine's motor's tag. */
    static String motor(String machine) {
        return machine + " motor";
    }

    Cell cell(String tag) {
        var cell = cells.get(tag);
        if (cell == null) throw new IllegalArgumentException("No cell for " + tag + ": " + cells.keySet());
        return cell;
    }

    /** The places of a Control station's tiles, each piece's by its origin's key ({@link YardKit#key}): those of {@code units} and of the motors of the machines {@code motors} that have a cell. */
    Map<String, ControlFacts.Place> places(Map<String, BlockPos> units, Map<String, BlockPos> motors) {
        var out = new LinkedHashMap<String, ControlFacts.Place>();
        units.forEach((tag, origin) -> {
            if (cells.containsKey(tag)) out.put(YardKit.key(origin), cell(tag).place());
        });
        motors.forEach((machine, origin) -> {
            if (cells.containsKey(motor(machine))) out.put(YardKit.key(origin), cell(motor(machine)).place());
        });
        return out;
    }

    /** U-300: the make-up comes in at the top left and meets the recycle gas, which runs back from D-301 over the train; the stripper stands at the right edge, where its products leave. */
    static UnitSheet diesel() {
        var s = new Rows();
        s.right(0, 1, "K-302", "A-302", "K-303", "A-303", HydroUnit.MAKEUP_MIXER);
        s.right(0, 7, HydroUnit.COMPRESSOR, HydroUnit.PURGE_SPLIT, HydroUnit.ABSORBER.tag());
        s.right(1, 4, HydroUnit.QUENCH_SPLIT);
        s.right(2, 0, HydroUnit.CHARGE_PUMP, HydroUnit.FEED_EXCHANGER, HydroUnit.HEATER, HydroUnit.REACTOR, HydroUnit.HYDROGEN_EXCHANGER, HydroUnit.STRIPPER_EXCHANGER, HydroUnit.WASH_MIXER, HydroUnit.EFFLUENT_COOLER,
                HydroUnit.HP_SEPARATOR);
        s.right(3, 6, HydroUnit.WASH_PUMP);
        s.right(3, 8, HydroUnit.LETDOWN, HydroUnit.STRIPPER);
        s.right(4, 8, HydroUnit.LP_SEPARATOR);
        return s.driven("K-302", "K-303", HydroUnit.COMPRESSOR, HydroUnit.CHARGE_PUMP, HydroUnit.WASH_PUMP);
    }

    /** U-600: the rich solvent runs to the regenerator; the lean one comes back under it, from E-601's other side through its cooler and its drum to the pumps, a pump for each absorber. */
    static UnitSheet treating() {
        var s = new Rows();
        s.right(0, 0, TreatingUnit.FLASH_DRUM);
        s.right(0, 2, TreatingUnit.EXCHANGER);
        s.right(0, 4, TreatingUnit.REGENERATOR);
        s.right(2, 2, TreatingUnit.LEAN_COOLER, TreatingUnit.MAKEUP_MIXER, TreatingUnit.SURGE_DRUM, TreatingUnit.LEAN_SPLIT);
        var pumps = TreatingUnit.LEAN_PUMPS.stream().map(TreatingUnit.LeanPump::tag).toArray(String[]::new);
        s.right(2, 6, pumps);
        return s.driven(pumps);
    }

    /** U-700, as U-600: the sour water to the stripper, the stripped water back under it to the wash pump. */
    static UnitSheet sourWater() {
        var s = new Rows();
        s.right(0, 0, SourWaterUnit.DRUM, SourWaterUnit.FEED_PUMP, SourWaterUnit.EXCHANGER);
        s.right(0, 4, SourWaterUnit.STRIPPER);
        s.right(2, 2, SourWaterUnit.WASH_COOLER, SourWaterUnit.WASH_DRUM, SourWaterUnit.WASH_SPLIT, SourWaterUnit.WASH_PUMP);
        return s.driven(SourWaterUnit.FEED_PUMP, SourWaterUnit.WASH_PUMP);
    }

    /** U-800: one row; the adsorbers have a cell free beside them. */
    static UnitSheet hydrogen() {
        var s = new Rows();
        s.right(0, 0, HydrogenUnit.FEED_MIXER, HydrogenUnit.ADSORBERS);
        s.right(0, 3, HydrogenUnit.HEADER_SPLIT);
        return s.driven();
    }

    private static final class Rows {
        private final Map<String, Cell> cells = new LinkedHashMap<>();

        /** {@code tags} from left to right in {@code row}, the first in {@code column}. */
        void right(int row, int column, String... tags) {
            for (var tag : tags) if (cells.put(tag, new Cell(column++, row)) != null) throw new IllegalArgumentException(tag + " stands twice");
        }

        /** The sheet, with a motor below each of {@code machines}. */
        UnitSheet driven(String... machines) {
            for (var machine : machines) {
                var cell = cells.get(machine);
                right(cell.row() + 1, cell.column(), motor(machine));
            }
            return new UnitSheet(cells);
        }
    }
}
