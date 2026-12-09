package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.BoilerHeater;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Service;
import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A shell boiler and a steam kettle come with their drum's pressure and level transmitters (batch 2026-12-09-boiler-revision,
 * D4): built in, each with its head, wired and drawn with the unit. The pressure head stands on the shell's top clear of the
 * safety valve's place; the level tap stands on the shell's side at the drum's normal level. A reboiler kettle has none.
 * Each probe's lead joins the drum's baseline; a steam kettle's baseline reaches its service case. A shell boiler's last leg,
 * from its drum to the case on its saddle, waits on the case's place (reported to the main thread with the package).
 */
class BoilerInstrumentsTest {

    @Test
    void everyBoilerAndSteamKettleIsBuiltWithItsPressureAndLevelTransmitters() {
        assertTrue(EquipmentInstruments.automatic(Kind.SHELL_BOILER));
        var faults = new ArrayList<String>();
        int checked = 0;
        for (var shape : shapes()) {
            var label = describe(shape);
            var plan = EquipmentInstruments.of(shape);
            var probes = plan.probes();
            if (!List.of("pressure_top", "level_body").equals(probes.stream().map(EquipmentInstruments.Probe::id).toList())) {
                faults.add(label + ": probes " + probes.stream().map(EquipmentInstruments.Probe::id).toList());
                continue;
            }
            if (probes.stream().anyMatch(EquipmentInstruments.Probe::manual)) faults.add(label + ": a probe the wrench fits");
            if (!probes.stream().allMatch(EquipmentInstruments.Probe::display)) faults.add(label + ": a probe with no head");
            var pt = probes.get(0);
            var lt = probes.get(1);
            if (pt.quantity() != EquipmentInstruments.Quantity.PRESSURE || !pt.top()) faults.add(label + ": the pressure probe is no top probe");
            if (lt.quantity() != EquipmentInstruments.Quantity.LEVEL || lt.top()) faults.add(label + ": the level probe is no side probe");
            // The level tap at the drum's normal level.
            var geometry = shape.fluidGeometry();
            double bottom = shape.kind() == Kind.SHELL_BOILER ? ShellBoilerDesign.SADDLE : shape.support();
            double level = bottom + geometry.heightAt(BoilerLaws.level(geometry));
            if (Math.abs(lt.tap()[1] - level) > 1e-6) faults.add(label + ": level tap at y " + lt.tap()[1] + ", level " + level);
            // The pressure tap on the shell's top half, clear of the safety valve's cell and its outlet.
            if (pt.tap()[1] < bottom + geometry.height() / 2) faults.add(label + ": pressure tap low, y " + pt.tap()[1]);
            var valve = ReliefValveGeometry.of(shape);
            if (valve != null) {
                int[] c = valve.cell();
                double dx = Math.max(0, Math.max(c[0] - pt.tap()[0], pt.tap()[0] - (c[0] + 1)));
                double dz = Math.max(0, Math.max(c[2] - pt.tap()[2], pt.tap()[2] - (c[2] + 1)));
                if (dx + dz < .2) faults.add(label + ": pressure tap in the safety valve's cell " + List.of(c[0], c[1], c[2]));
            }
            var foot = KettleDesign.reliefFoot(shape);
            if (foot != null && Math.abs(foot[0] - pt.tap()[0]) + Math.abs(foot[2] - pt.tap()[2]) < .5) faults.add(label + ": pressure tap on the valve's foot");
            // Wired and drawn with the unit.
            var wiring = ShapeRasterizer.instrumentWiring(shape, Set.of(), RenderDetail.NORMAL);
            var open = wiring.unresolved().stream()
                    .filter(u -> shape.kind() == Kind.KETTLE || !u.startsWith("shared baseline: No joined native surface route")).toList();
            if (!open.isEmpty()) faults.add(label + ": unresolved " + open);
            if (wiring.polygons().isEmpty()) faults.add(label + ": no cable drawn");
            if (ShapeRasterizer.renderPreview(shape, RenderDetail.NORMAL).stream().noneMatch(p -> p.material() == Mesh.Material.INSTRUMENT_STEEL)) faults.add(label + ": no head drawn");
            checked++;
        }
        assertEquals(List.of(), faults);
        assertTrue(checked >= 20, "boilers checked: " + checked);
    }

    @Test
    void aReboilerKettleHasNoBoilerInstruments() {
        var design = UnitDesign.of(Kind.KETTLE);
        for (double bundle : design.sizes()) {
            int length = design.minLength(bundle);
            var shape = EquipmentShape.unit(Kind.KETTLE, bundle, length, Heading.NORTH, design.minSupport(bundle, length));
            assertEquals(List.of(), EquipmentInstruments.of(shape).probes(), describe(shape));
        }
    }

    private static List<EquipmentShape> shapes() {
        var out = new ArrayList<EquipmentShape>();
        var boiler = UnitDesign.of(Kind.SHELL_BOILER);
        for (double d : boiler.sizes())
            for (var heading : Heading.values())
                for (var heater : BoilerHeater.values())
                    out.add(EquipmentShape.unit(Kind.SHELL_BOILER, d, boiler.defaultLength(d), heading, 0).withBoilerHeater(heater));
        var kettle = UnitDesign.of(Kind.KETTLE);
        for (double bundle : kettle.sizes())
            for (int length = kettle.minLength(bundle); length <= kettle.maxLength(bundle); length++)
                for (var heading : List.of(Heading.NORTH, Heading.EAST))
                    out.add(EquipmentShape.unit(Kind.KETTLE, bundle, length, heading, kettle.minSupport(bundle, length)).withService(Service.STEAM_GENERATOR));
        return out;
    }

    private static String describe(EquipmentShape shape) {
        return shape.kind() + " " + shape.diameter() + " x " + shape.tangentLength() + " " + shape.front()
                + (shape.kind() == Kind.SHELL_BOILER ? " " + shape.boilerHeater() : "");
    }
}
