package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.BoilerHeater;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Service;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer.Cell;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer.ItemPort;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Every shell boiler and every steam kettle the constructor builds takes a safety valve, and every solid fired boiler and
 * still has an item inlet and an ash outlet whose outer face opens on a free cell (batch 2026-12-09-boiler-revision, D4
 * and D7; the owner: "Can't install PSV on them", "a appropriate solid/item port that supports automation").
 */
class BoilerPortPlacesTest {

    @Test
    void everyShellBoilerAndSteamKettleTakesASafetyValve() {
        var missing = new ArrayList<String>();
        for (var shape : boilers()) if (ReliefValveGeometry.of(shape) == null) missing.add(describe(shape));
        for (var shape : steamKettles()) if (ReliefValveGeometry.of(shape) == null) missing.add(describe(shape));
        assertEquals(List.of(), missing, "shapes that take no safety valve");
    }

    @Test
    void aReboilerKettleTakesNoSafetyValve() {
        var design = UnitDesign.of(Kind.KETTLE);
        double bundle = design.sizes().getFirst();
        int length = design.minLength(bundle);
        assertNull(ReliefValveGeometry.of(EquipmentShape.unit(Kind.KETTLE, bundle, length, Heading.NORTH, design.minSupport(bundle, length))));
    }

    @Test
    void solidFiresHaveItemPortsOpeningOnFreeCells() {
        var solid = new ArrayList<EquipmentShape>();
        for (var shape : boilers()) if (shape.boilerHeater() == BoilerHeater.SOLID) solid.add(shape);
        solid.addAll(solidStills());
        var faults = new ArrayList<String>();
        for (var shape : solid) {
            var taken = taken(shape);
            var structure = structure(shape);
            for (var entry : Map.of("item inlet", Optional.ofNullable(ShapeRasterizer.itemInlet(shape)),
                    "ash outlet", Optional.ofNullable(ShapeRasterizer.ashOutlet(shape))).entrySet()) {
                if (entry.getValue().isEmpty()) {
                    faults.add(describe(shape) + ": no " + entry.getKey());
                    continue;
                }
                ItemPort port = entry.getValue().get();
                var cell = port.cell();
                var outer = new Cell(cell.x() + port.dx(), cell.y() + port.dy(), cell.z() + port.dz());
                if (Math.abs(port.dx()) + Math.abs(port.dy()) + Math.abs(port.dz()) != 1) faults.add(describe(shape) + ": " + entry.getKey() + " faces no axis");
                if (!structure.contains(cell)) faults.add(describe(shape) + ": " + entry.getKey() + " cell " + cell + " is not the structure's");
                if (structure.contains(outer) || taken.contains(outer)) faults.add(describe(shape) + ": " + entry.getKey() + " opens on taken cell " + outer);
                if (outer.y() < 0) faults.add(describe(shape) + ": " + entry.getKey() + " opens into the ground");
            }
        }
        assertEquals(List.of(), faults);
    }

    @Test
    void onlySolidFiresHaveItemPorts() {
        for (var shape : boilers()) {
            boolean solid = shape.boilerHeater() == BoilerHeater.SOLID;
            assertEquals(solid, ShapeRasterizer.itemInlet(shape) != null, describe(shape));
            assertEquals(solid, ShapeRasterizer.ashOutlet(shape) != null, describe(shape));
        }
        var still = EquipmentShape.unit(Kind.BATCH_STILL, 500, 1, Heading.NORTH, 0);
        for (var heater : List.of(BatchStillOptions.Heater.LIQUID, BatchStillOptions.Heater.ELECTRIC)) {
            var shape = still.withStill(new BatchStillOptions(heater, BatchStillOptions.Condenser.BUILT_IN, 0));
            assertNull(ShapeRasterizer.itemInlet(shape), heater.name());
            assertNull(ShapeRasterizer.ashOutlet(shape), heater.name());
        }
    }

    private static List<EquipmentShape> boilers() {
        var design = UnitDesign.of(Kind.SHELL_BOILER);
        var out = new ArrayList<EquipmentShape>();
        for (double d : design.sizes())
            for (var heading : Heading.values())
                for (var heater : BoilerHeater.values())
                    out.add(EquipmentShape.unit(Kind.SHELL_BOILER, d, design.defaultLength(d), heading, 0).withBoilerHeater(heater));
        return out;
    }

    private static List<EquipmentShape> steamKettles() {
        var design = UnitDesign.of(Kind.KETTLE);
        var out = new ArrayList<EquipmentShape>();
        for (double bundle : design.sizes())
            for (int length = design.minLength(bundle); length <= design.maxLength(bundle); length++)
                for (var heading : Heading.values())
                    out.add(EquipmentShape.unit(Kind.KETTLE, bundle, length, heading, design.minSupport(bundle, length)).withService(Service.STEAM_GENERATOR));
        return out;
    }

    private static List<EquipmentShape> solidStills() {
        var out = new ArrayList<EquipmentShape>();
        for (double litres : UnitDesign.of(Kind.BATCH_STILL).sizes())
            for (var heading : Heading.values())
                for (var condenser : BatchStillOptions.Condenser.values())
                    for (int stages : condenser == BatchStillOptions.Condenser.BUILT_IN ? new int[]{0, 8} : new int[]{0})
                        out.add(EquipmentShape.unit(Kind.BATCH_STILL, litres, 1, heading, 0).withStill(new BatchStillOptions(BatchStillOptions.Heater.SOLID, condenser, stages)));
        return out;
    }

    private static Set<Cell> structure(EquipmentShape shape) {
        var layout = ShapeRasterizer.layout(shape);
        var out = new HashSet<Cell>(layout.shell());
        out.addAll(layout.interior());
        return out;
    }

    /** The nozzles' pipe cells and the safety valve's cell and outlet cell. */
    private static Set<Cell> taken(EquipmentShape shape) {
        var out = new HashSet<Cell>();
        for (var port : ShapeRasterizer.ports(shape))
            out.add(new Cell(port.cell().x() + port.dx(), port.cell().y() + port.dy(), port.cell().z() + port.dz()));
        var valve = ReliefValveGeometry.of(shape);
        if (valve != null) {
            int[] c = valve.cell(), f = valve.face();
            out.add(new Cell(c[0], c[1], c[2]));
            out.add(new Cell(c[0] + f[0], c[1] + f[1], c[2] + f[2]));
        }
        return out;
    }

    private static String describe(EquipmentShape shape) {
        return shape.kind() + " " + shape.diameter() + " x " + shape.tangentLength() + " " + shape.front()
                + (shape.kind() == Kind.SHELL_BOILER ? " " + shape.boilerHeater() : "")
                + (shape.kind() == Kind.BATCH_STILL ? " " + shape.still() : "");
    }
}
