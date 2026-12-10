package com.wormzjl.icheme.science.equipment;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The constructor's [−] and [+] in a service (batch 2026-12-09-boiler-revision, final review item 1): the service form
 * moves wherever the kind's own step moves to a size the service allows (a still's pot list, a substation's, a machine's
 * sizes), and holds at the service's least size from below.
 */
class ServiceStepTest {
    @Test
    void theServiceStepMovesWhereverTheKindsOwnStepMoves() {
        int kinds = 0;
        for (var kind : EquipmentShape.Kind.values()) {
            if (!kind.designed()) continue;
            var design = UnitDesign.of(kind);
            kinds++;
            for (var service : EquipmentShape.Service.values()) {
                double least = design.minSize(service);
                for (double size : walk(design)) {
                    for (int steps : new int[]{-1, 1}) {
                        double own = design.step(size, steps), served = design.step(size, steps, service);
                        String where = kind + " " + service + " at " + size + " by " + steps;
                        if (own >= least - 1e-9) assertEquals(own, served, 1e-9, where);
                        else assertEquals(least, served, 1e-9, where + ": held at the service's least size");
                    }
                }
            }
        }
        assertTrue(kinds > 10, "the designed kinds swept: " + kinds);
        var still = UnitDesign.of(EquipmentShape.Kind.BATCH_STILL);
        assertNotEquals(500, still.step(500, 1, EquipmentShape.Service.REBOILER), 1e-9, "a 500 L pot steps up");
    }

    /** A 0.42.0 draft off its service's sizes is refused: a steam kettle under 1.25 m, a shell boiler off its fixed length. */
    @Test
    void aShapeOffItsServicesSizesIsRefused() {
        var kettle = UnitDesign.of(EquipmentShape.Kind.KETTLE);
        var steam = EquipmentShape.Service.STEAM_GENERATOR;
        double least = kettle.minSize(steam);
        assertTrue(UnitDesign.keepsServiceSizes(kettleOf(least, kettle.defaultLength(least, steam), steam)), "the least steam kettle");
        assertFalse(UnitDesign.keepsServiceSizes(kettleOf(.75, kettle.defaultLength(.75), steam)), "a 0.75 m steam kettle");
        assertTrue(UnitDesign.keepsServiceSizes(kettleOf(.75, kettle.defaultLength(.75), EquipmentShape.Service.REBOILER)), "a 0.75 m reboiler");
        var boiler = UnitDesign.of(EquipmentShape.Kind.SHELL_BOILER);
        double d = boiler.minSize();
        int length = boiler.defaultLength(d);
        assertTrue(UnitDesign.keepsServiceSizes(EquipmentShape.unit(EquipmentShape.Kind.SHELL_BOILER, d, length, EquipmentShape.Heading.NORTH, 0)), "a boiler at its length");
        assertFalse(UnitDesign.keepsServiceSizes(EquipmentShape.unit(EquipmentShape.Kind.SHELL_BOILER, d, length == 3 ? 4 : 3, EquipmentShape.Heading.NORTH, 0)), "a boiler off its length");
    }

    private static EquipmentShape kettleOf(double shell, int length, EquipmentShape.Service service) {
        var design = UnitDesign.of(EquipmentShape.Kind.KETTLE);
        return EquipmentShape.unit(EquipmentShape.Kind.KETTLE, shell, length, EquipmentShape.Heading.NORTH, design.defaultSupport(shell, length)).withService(service);
    }

    /** Every size the kind's own step reaches from its least size up. */
    private static List<Double> walk(UnitDesign design) {
        var out = new ArrayList<Double>();
        double size = design.snap(design.minSize());
        for (int guard = 0; guard < 1000; guard++) {
            out.add(size);
            double next = design.step(size, 1);
            if (Math.abs(next - size) < 1e-9) break;
            size = next;
        }
        return out;
    }
}
