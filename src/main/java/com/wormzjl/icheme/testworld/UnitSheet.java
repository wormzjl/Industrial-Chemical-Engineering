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
    /** The most columns and rows a unit takes: a big screen of 11 by 6 panels shows all of it at full size. A column takes three columns and five rows of them (six over a kettle), an absorber two and five. */
    static final int COLUMNS = 15, ROWS = 10;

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

    /**
     * U-300: the make-up comes in at the top left and meets the recycle gas, which runs back from D-301 over the train; the absorber stands behind D-301, and the stripper at the right edge, where its products
     * leave.
     */
    static UnitSheet diesel() {
        var s = new Rows();
        s.train(0, HydroUnit.TRAIN);
        s.right(0, 4, HydroUnit.MAKEUP_MIXER);
        s.right(0, 6, HydroUnit.COMPRESSOR, HydroUnit.PURGE_SPLIT);
        s.right(0, 9, HydroUnit.ABSORBER.tag());
        s.right(0, 12, HydroUnit.STRIPPER);
        s.right(1, 3, HydroUnit.QUENCH_SPLIT);
        s.right(2, 0, HydroUnit.CHARGE_PUMP, HydroUnit.FEED_EXCHANGER, HydroUnit.HEATER, HydroUnit.REACTOR, HydroUnit.HYDROGEN_EXCHANGER, HydroUnit.WASH_MIXER, HydroUnit.EFFLUENT_COOLER, HydroUnit.HP_SEPARATOR);
        s.right(3, 4, HydroUnit.WASH_PUMP);
        s.right(3, 7, HydroUnit.LETDOWN);
        s.right(4, 7, HydroUnit.LP_SEPARATOR);
        s.right(5, 4, HydroUnit.STRIPPER_EXCHANGER);
        return s.sheet();
    }

    /**
     * U-400: the make-up and the recycle gas meet over the train, whose two reactors stand in series; the effluent goes back to E-401 round its bypass under them; the product section runs under the train from left
     * to right, its two columns in it.
     */
    static UnitSheet residue() {
        var s = new Rows();
        s.train(0, HydroResidueUnit.TRAIN);
        s.right(0, 6, HydroResidueUnit.MAKEUP_MIXER);
        s.right(0, 8, HydroResidueUnit.COMPRESSOR, HydroResidueUnit.PURGE_SPLIT);
        s.right(0, 12, HydroResidueUnit.ABSORBER.tag());
        s.right(1, 4, HydroResidueUnit.QUENCH_SPLIT);
        s.right(1, 7, HydroResidueUnit.WASH_PUMP);
        s.right(2, 0, HydroResidueUnit.CHARGE_PUMP, HydroResidueUnit.FEED_EXCHANGER, HydroResidueUnit.HEATER, HydroResidueUnit.REACTOR, HydroResidueUnit.SECOND_REACTOR, HydroResidueUnit.HYDROGEN_EXCHANGER,
                HydroResidueUnit.HOT_SEPARATOR, HydroResidueUnit.WASH_MIXER, HydroResidueUnit.GAS_COOLER, HydroResidueUnit.COLD_SEPARATOR, HydroResidueUnit.COLD_LETDOWN);
        s.right(4, 1, HydroResidueUnit.BYPASS_MIXER);
        s.right(4, 3, HydroResidueUnit.BYPASS_SPLIT);
        s.right(3, 6, HydroResidueUnit.HOT_LETDOWN);
        s.right(4, 6, HydroResidueUnit.HOT_FLASH);
        s.right(4, 10, HydroResidueUnit.COLD_FLASH);
        s.down(0, 5, HydroResidueUnit.HOT_OIL_VALVE, HydroResidueUnit.COLD_OIL_VALVE, HydroResidueUnit.FLASH_GAS_VALVE);
        s.right(6, 1, HydroResidueUnit.FEED_MIXER);
        s.right(5, 2, HydroResidueUnit.STRIPPER);
        s.right(8, 5, HydroResidueUnit.SURGE_DRUM, HydroResidueUnit.OIL_PUMP, HydroResidueUnit.COLUMN_HEATER);
        s.right(5, 8, HydroResidueUnit.FRACTIONATOR);
        return s.sheet();
    }

    /**
     * U-500 on its one gas loop: the treating stage over the cracking stage, both effluents to one cooler and one separator, whose gas goes back over them; its oil goes round under the absorber to T-501 at the
     * right edge, whose bottoms go back to the cracking stage.
     */
    static UnitSheet cracker() {
        var s = new Rows();
        s.train(0, HydroCrackerUnit.TRAIN);
        s.right(0, 6, HydroCrackerUnit.SUCTION_MIXER, HydroCrackerUnit.PURGE_SPLIT);
        s.right(0, 9, HydroCrackerUnit.ABSORBER.tag());
        s.right(1, 3, HydroCrackerUnit.GAS_SPLIT);
        s.right(1, 5, HydroCrackerUnit.WASH_PUMP, HydroCrackerUnit.TREATER_COMPRESSOR);
        s.right(1, 12, HydroCrackerUnit.COLUMN);
        s.right(2, 0, HydroCrackerUnit.CHARGE_PUMP, HydroCrackerUnit.FEED_EXCHANGER, HydroCrackerUnit.HEATER, HydroCrackerUnit.TREATER, HydroCrackerUnit.TREAT_GAS_EXCHANGER, HydroCrackerUnit.EFFLUENT_MIXER,
                HydroCrackerUnit.TREATER_COOLER, HydroCrackerUnit.TREATER_SEPARATOR);
        s.right(3, 4, HydroCrackerUnit.CRACKER_GAS_VALVE);
        s.right(3, 7, HydroCrackerUnit.TREATER_LETDOWN);
        s.right(4, 0, HydroCrackerUnit.OIL_PUMP, HydroCrackerUnit.GAS_HEATER);
        s.right(4, 3, HydroCrackerUnit.CRACKER, HydroCrackerUnit.CRACKER_GAS_EXCHANGER);
        s.right(4, 7, HydroCrackerUnit.FLASH_DRUM);
        s.right(5, 5, HydroCrackerUnit.PRODUCT_EXCHANGER);
        s.right(6, 8, HydroCrackerUnit.BOTTOMS_SPLIT);
        s.right(6, 11, HydroCrackerUnit.COLUMN_HEATER);
        return s.sheet();
    }

    /** U-600: the rich solvent runs to the regenerator at the right edge; the lean one comes back under it, from E-601's other side through its cooler and its drum to the pumps, a pump for each absorber. */
    static UnitSheet treating() {
        var s = new Rows();
        s.right(1, 0, TreatingUnit.FLASH_DRUM);
        s.right(1, 4, TreatingUnit.EXCHANGER);
        s.right(0, 9, TreatingUnit.REGENERATOR);
        s.right(3, 0, TreatingUnit.LEAN_COOLER);
        s.right(3, 3, TreatingUnit.MAKEUP_MIXER, TreatingUnit.SURGE_DRUM, TreatingUnit.LEAN_SPLIT);
        s.down(6, 2, TreatingUnit.LEAN_PUMPS.stream().map(TreatingUnit.LeanPump::tag).toArray(String[]::new));
        return s.sheet();
    }

    /** U-700, as U-600: the sour water to the stripper, the stripped water back under it to the wash pump. */
    static UnitSheet sourWater() {
        var s = new Rows();
        s.right(1, 0, SourWaterUnit.DRUM, SourWaterUnit.FEED_PUMP);
        s.right(1, 3, SourWaterUnit.EXCHANGER);
        s.right(0, 6, SourWaterUnit.STRIPPER);
        s.right(3, 0, SourWaterUnit.WASH_COOLER, SourWaterUnit.WASH_DRUM, SourWaterUnit.WASH_SPLIT);
        s.right(3, 4, SourWaterUnit.WASH_PUMP);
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

        /** {@code tags} from the top down in {@code column}, the first in {@code row}. */
        void down(int column, int row, String... tags) {
            for (var tag : tags) right(row++, column, tag);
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
