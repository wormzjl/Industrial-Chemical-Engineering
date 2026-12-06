package com.wormzjl.icheme.science.flowsheet.sizing;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.TowerBank;
import com.wormzjl.icheme.science.fluid.network.CoolingTower;

/**
 * A water cooling tower: an induced-draft bank of fan cells or a natural-draft shell. The tile's parameters already are the
 * tower's geometry, and the run cooled on that tower ({@code CoolingTowerUnit.geometry}), so the size is the tile's own: it is
 * neither proposed nor kept as a sizing fact ({@link UnitSize#fact}), and Send to block stores the tower the run ran. A size
 * from the duty would rate a tower other than the one the run cooled on.
 */
public final class CoolingTowerSizing {
    private CoolingTowerSizing() {
    }

    /**
     * A tower as the constructor builds it.
     *
     * @param kind   {@code INDUCED_DRAFT_COOLING_TOWER} or {@code NATURAL_DRAFT_COOLING_TOWER}
     * @param size   an induced cell's width or a natural shell's base diameter, m
     * @param length an induced cell's fill depth or a natural shell's height, m
     * @param bank   an induced tower's cell columns and rows; a natural tower's one shell
     */
    public record Size(EquipmentShape.Kind kind, double size, int length, TowerBank bank) implements UnitSize {
        public Size {
            if (kind == null || !kind.coolingTower() || !(size > 0) || !Double.isFinite(size) || bank == null) throw new IllegalArgumentException("Invalid cooling tower size");
        }

        /** The size of {@code tower}, the world's own record of its geometry. */
        public static Size of(CoolingTower tower) {
            return tower.draft() == CoolingTower.Draft.INDUCED
                    ? new Size(EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER, tower.width(), (int) tower.fillDepth(), new TowerBank(tower.columns(), tower.rows()))
                    : new Size(EquipmentShape.Kind.NATURAL_DRAFT_COOLING_TOWER, tower.width(), (int) tower.height(), TowerBank.ONE);
        }

        /** The shape the constructor builds, as its tower page does; throws for a geometry it refuses. */
        @Override public EquipmentShape shape() {
            return UnitSize.unit(kind, size, length, ProcessUnit.Bank.ONE).withTowerBank(bank);
        }

        /** The size follows from the tile's parameters. */
        @Override public boolean fact() {
            return false;
        }
    }

    /** What the constructor's records say of {@code size}: the tower is built as the run cooled on it. */
    public static Rating rate(Size size) {
        return new Rating(UnitSize.readings(UnitSize.built(size)));
    }
}
