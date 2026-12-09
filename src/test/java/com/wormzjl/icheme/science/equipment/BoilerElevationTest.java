package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.BoilerElevation.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.BoilerHeater;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Overview figure's elevation stands where the 3D model puts its parts (batch 2026-12-09-boiler-revision, D5). */
class BoilerElevationTest {
    private static final double EPS = 1e-9;

    private static List<EquipmentShape> boilers() {
        var design = UnitDesign.of(EquipmentShape.Kind.SHELL_BOILER);
        var out = new ArrayList<EquipmentShape>();
        for (var heater : BoilerHeater.values())
            for (double d : new double[]{1.2, 2.4, 3.8})
                out.add(EquipmentShape.unit(EquipmentShape.Kind.SHELL_BOILER, d, design.defaultLength(d), Heading.NORTH, 0).withBoilerHeater(heater));
        return out;
    }

    private static List<EquipmentShape> kettles() {
        var design = UnitDesign.of(EquipmentShape.Kind.KETTLE);
        var out = new ArrayList<EquipmentShape>();
        for (double db : new double[]{.75, 1.0, 2.0}) {
            int length = design.defaultLength(db, EquipmentShape.Service.STEAM_GENERATOR);
            out.add(EquipmentShape.unit(EquipmentShape.Kind.KETTLE, db, length, Heading.NORTH, design.defaultSupport(db, length))
                    .withService(EquipmentShape.Service.STEAM_GENERATOR));
        }
        return out;
    }

    @Test
    void aShellBoilersFeederStackAndSafetyValveStandWhereTheModelPutsThem() {
        for (var shape : boilers()) {
            var e = BoilerElevation.of(shape);
            var unit = ProcessUnit.of(shape);
            var shell = e.piece(Kind.SHELL);
            assertEquals(shape.diameter(), shell.y1() - shell.y0(), EPS);
            assertEquals(shape.tangentLength() + .12, shell.z1() - shell.z0(), 1e-6, "the shell between its plates");
            var heater = shape.boilerHeater();
            var stack = e.piece(Kind.STACK);
            var mouth = unit.marks.get("stack_top_0");
            if (heater.fired()) {
                assertNotNull(mouth);
                assertEquals((mouth[2] + mouth[5]) / 2, (stack.z0() + stack.z1()) / 2, 1e-6, "the stack over its mouth");
                assertEquals(mouth[4], stack.y1(), 1e-6, "the stack's top");
                assertNotNull(e.piece(Kind.SMOKE_BOX));
                assertNull(e.piece(Kind.ELEMENTS));
            } else {
                assertNull(stack);
                assertNotNull(e.piece(Kind.ELEMENTS));
            }
            var hopper = e.piece(Kind.HOPPER);
            var spout = e.piece(Kind.ASH_SPOUT);
            if (heater == BoilerHeater.SOLID) {
                assertEquals(unit.itemInlet[2], (hopper.z0() + hopper.z1()) / 2, EPS, "the hopper's open top over the item inlet");
                assertEquals(unit.itemInlet[1], hopper.y1(), EPS);
                assertEquals(unit.ashOutlet[2], (spout.z0() + spout.z1()) / 2, EPS, "the spout over the ash outlet");
                assertEquals(unit.ashOutlet[1], spout.y0(), EPS);
            } else {
                assertNull(hopper);
                assertNull(spout);
            }
            assertEquals(heater == BoilerHeater.FUEL, e.piece(Kind.BURNER) != null);
            var foot = ShellBoilerDesign.reliefFoot(shape);
            if (foot == null) assertTrue(Double.isNaN(e.relief()));
            else assertEquals(foot[2], shape.transform().point(new double[]{0, 0, e.relief()})[2], EPS, "the safety valve's row");
            // The instruments' station: the manway's row, between the feedwater and the steam (C's probes).
            double feed = Double.NaN, steam = Double.NaN;
            for (var nozzle : shape.nozzles()) {
                if (nozzle.role() == Role.FEEDWATER) feed = nozzle.base()[2];
                if (nozzle.role() == Role.VAPOUR_OUTLET) steam = nozzle.base()[2];
            }
            assertTrue(feed < e.station() && e.station() < steam);
        }
    }

    @Test
    void aSteamKettlesBundleLiesOnTheShellsBottomUnderItsWeir() {
        for (var shape : kettles()) {
            var e = BoilerElevation.of(shape);
            var shell = e.piece(Kind.SHELL);
            var bundle = e.piece(Kind.BUNDLE);
            var weir = e.piece(Kind.WEIR);
            double dk = shell.y1() - shell.y0();
            assertEquals(KettleDesign.BUNDLE_CLEARANCE * dk, bundle.y0() - shell.y0(), 1e-9, "the bundle on the shell's bottom");
            assertEquals(bundle.y1() + .08 * dk, weir.y1(), 1e-9, "the weir 0.08 shells over the top tubes");
            assertTrue(weir.z0() > bundle.z1() && weir.z1() < shell.z1() + shell.extra());
            var foot = KettleDesign.reliefFoot(shape);
            if (foot == null) assertTrue(Double.isNaN(e.relief()));
            else assertEquals(foot[2], shape.transform().point(new double[]{0, 0, e.relief()})[2], EPS);
            assertTrue(e.station() > shell.z0() && e.station() < shell.z1() && e.station() != e.relief());
        }
        var reboiler = EquipmentShape.unit(EquipmentShape.Kind.KETTLE, 1, 3, Heading.NORTH, 2);
        assertThrows(IllegalArgumentException.class, () -> BoilerElevation.of(reboiler));
    }
}
