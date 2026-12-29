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
 * under it. A motor has no tile on either screen.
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

    Cell cell(String tag) {
        var cell = cells.get(tag);
        if (cell == null) throw new IllegalArgumentException("No cell for " + tag + ": " + cells.keySet());
        return cell;
    }

    /** The places of a Control station's tiles, each piece's by its origin's key ({@link YardKit#key}): those of {@code units} that have a cell. */
    Map<String, ControlFacts.Place> places(Map<String, BlockPos> units) {
        var out = new LinkedHashMap<String, ControlFacts.Place>();
        units.forEach((tag, origin) -> {
            if (cells.containsKey(tag)) out.put(YardKit.key(origin), cell(tag).place());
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
        return s.sheet();
    }

    /**
     * U-400: the make-up and the recycle gas meet over the train, whose two reactors stand in series; the effluent goes back to E-401 round its bypass under them; the product section runs along the bottom to the
     * right edge, where its products leave.
     */
    static UnitSheet residue() {
        var s = new Rows();
        s.train(0, HydroResidueUnit.TRAIN);
        s.right(0, 6, HydroResidueUnit.MAKEUP_MIXER, HydroResidueUnit.COMPRESSOR, HydroResidueUnit.PURGE_SPLIT, HydroResidueUnit.ABSORBER.tag());
        s.right(1, 5, HydroResidueUnit.QUENCH_SPLIT);
        s.right(1, 7, HydroResidueUnit.WASH_PUMP);
        s.right(2, 0, HydroResidueUnit.CHARGE_PUMP, HydroResidueUnit.FEED_EXCHANGER, HydroResidueUnit.HEATER, HydroResidueUnit.REACTOR, HydroResidueUnit.SECOND_REACTOR, HydroResidueUnit.HYDROGEN_EXCHANGER,
                HydroResidueUnit.HOT_SEPARATOR, HydroResidueUnit.WASH_MIXER, HydroResidueUnit.GAS_COOLER, HydroResidueUnit.COLD_SEPARATOR);
        s.right(3, 4, HydroResidueUnit.BYPASS_SPLIT, HydroResidueUnit.BYPASS_MIXER, HydroResidueUnit.HOT_LETDOWN, HydroResidueUnit.HOT_FLASH, HydroResidueUnit.COLD_FLASH, HydroResidueUnit.COLD_LETDOWN);
        s.right(4, 0, HydroResidueUnit.HOT_OIL_VALVE, HydroResidueUnit.COLD_OIL_VALVE, HydroResidueUnit.STEAM_MIXER, HydroResidueUnit.STEAM_FLASH, HydroResidueUnit.FLASH_GAS_VALVE, HydroResidueUnit.OVERHEAD_MIXER,
                HydroResidueUnit.OVERHEAD_COOLER, HydroResidueUnit.OVERHEAD_DRUM, HydroResidueUnit.DISTILLATE_PUMP, HydroResidueUnit.WATER_PUMP);
        return s.sheet();
    }

    /**
     * U-500 on its one gas loop: the treating stage over the cracking stage, both effluents to one cooler and one separator, whose gas goes back over them; its oil goes to T-501 at the right edge, whose bottoms
     * go round to the cracking stage.
     */
    static UnitSheet cracker() {
        var s = new Rows();
        s.train(1, HydroCrackerUnit.TRAIN);
        s.right(0, 7, HydroCrackerUnit.SUCTION_MIXER, HydroCrackerUnit.PURGE_SPLIT, HydroCrackerUnit.ABSORBER.tag());
        s.right(1, 4, HydroCrackerUnit.GAS_SPLIT);
        s.right(1, 6, HydroCrackerUnit.WASH_PUMP, HydroCrackerUnit.TREATER_COMPRESSOR);
        s.right(2, 0, HydroCrackerUnit.CHARGE_PUMP, HydroCrackerUnit.FEED_EXCHANGER, HydroCrackerUnit.HEATER, HydroCrackerUnit.TREATER, HydroCrackerUnit.TREAT_GAS_EXCHANGER);
        s.right(2, 5, HydroCrackerUnit.CRACKER_GAS_VALVE);
        s.right(2, 6, HydroCrackerUnit.EFFLUENT_MIXER, HydroCrackerUnit.TREATER_COOLER, HydroCrackerUnit.TREATER_SEPARATOR);
        s.right(3, 0, HydroCrackerUnit.OIL_PUMP, HydroCrackerUnit.GAS_HEATER);
        s.right(3, 3, HydroCrackerUnit.CRACKER, HydroCrackerUnit.CRACKER_GAS_EXCHANGER, HydroCrackerUnit.PRODUCT_EXCHANGER, HydroCrackerUnit.FLASH_DRUM, HydroCrackerUnit.TREATER_LETDOWN, HydroCrackerUnit.COLUMN_HEATER,
                HydroCrackerUnit.COLUMN);
        s.right(4, 7, HydroCrackerUnit.BOTTOMS_SPLIT);
        return s.sheet();
    }

    /** U-600: the rich solvent runs to the regenerator; the lean one comes back under it, from E-601's other side through its cooler and its drum to the pumps, a pump for each absorber. */
    static UnitSheet treating() {
        var s = new Rows();
        s.right(0, 0, TreatingUnit.FLASH_DRUM);
        s.right(0, 2, TreatingUnit.EXCHANGER);
        s.right(0, 4, TreatingUnit.REGENERATOR);
        s.right(2, 2, TreatingUnit.LEAN_COOLER, TreatingUnit.MAKEUP_MIXER, TreatingUnit.SURGE_DRUM, TreatingUnit.LEAN_SPLIT);
        s.right(2, 6, TreatingUnit.LEAN_PUMPS.stream().map(TreatingUnit.LeanPump::tag).toArray(String[]::new));
        return s.sheet();
    }

    /** U-700, as U-600: the sour water to the stripper, the stripped water back under it to the wash pump. */
    static UnitSheet sourWater() {
        var s = new Rows();
        s.right(0, 0, SourWaterUnit.DRUM, SourWaterUnit.FEED_PUMP, SourWaterUnit.EXCHANGER);
        s.right(0, 4, SourWaterUnit.STRIPPER);
        s.right(2, 2, SourWaterUnit.WASH_COOLER, SourWaterUnit.WASH_DRUM, SourWaterUnit.WASH_SPLIT, SourWaterUnit.WASH_PUMP);
        return s.sheet();
    }

    /** U-800: one row; the adsorbers have a cell free beside them. */
    static UnitSheet hydrogen() {
        var s = new Rows();
        s.right(0, 0, HydrogenUnit.FEED_MIXER, HydrogenUnit.ADSORBERS);
        s.right(0, 3, HydrogenUnit.HEADER_SPLIT);
        return s.sheet();
    }

    private static final class Rows {
        private final Map<String, Cell> cells = new LinkedHashMap<>();

        /** {@code tags} from left to right in {@code row}, the first in {@code column}. */
        void right(int row, int column, String... tags) {
            for (var tag : tags) if (cells.put(tag, new Cell(column++, row)) != null) throw new IllegalArgumentException(tag + " stands twice");
        }

        /** The make-up's frames and coolers in the top row, the first in {@code column}. */
        void train(int column, MakeupTrain train) {
            for (int k = 0; k < train.frames().size(); k++) right(0, column + 2 * k, train.frames().get(k), train.coolers().get(k));
        }

        UnitSheet sheet() {
            return new UnitSheet(cells);
        }
    }
}
