package com.wormzjl.icheme.science.equipment;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.model.ReflectionMesh;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
import org.junit.jupiter.api.Test;

/**
 * The larger air cooler bays (batch 2026-11-15-equipment-visual-design, AIR_COOLER_BAY_PLAN.md, owner: "make max size
 * single AC model larger (as well as their duty) and correspond to realistic scale"): the table of section 4.1 as built,
 * every bay of the range before (to 3 by 6 m) as it was, and every listed bay buildable.
 */
class AirCoolerBayTest {
    private static final UnitDesign DESIGN = UnitDesign.of(Kind.AIR_COOLER);

    @Test
    void connectedNecksKeepTheirFullSeatInsideTheHeader() {
        for (var bank : new ProcessUnit.Bank[]{ProcessUnit.Bank.ONE, new ProcessUnit.Bank(2, 2)}) {
            var shape = EquipmentShape.designed(Kind.AIR_COOLER, 3, 4, Heading.EAST, 4, bank, 0);
            double bottom = shape.support() - .05, top = bottom + ProcessUnit.HEADER_HEIGHT;
            double stub = .1 + .04 * 3;
            for (int k = 0; k < shape.nozzles().size(); k++) {
                var nozzle = shape.nozzles().get(k);
                boolean inlet = nozzle.role() == EquipmentShape.Role.PROCESS_INLET;
                double radius = nozzle.defaultOd() / 2;
                // One column's outlet turns down in an elbow twice the header stub's width deep.
                double seat = inlet ? (bank.parallel() == 1 ? top - .03 : top + .1 + radius) : bottom + .05 + stub / 2 - (bank.parallel() == 1 ? 2 * stub : 0);
                var centre = shape.transform().point(nozzle.base());
                for (double outside : new double[]{0, .125, PipeSizes.MAX_OUTSIDE}) {
                    var sizes = new double[shape.nozzles().size()];
                    sizes[k] = outside;
                    double first = Double.POSITIVE_INFINITY, seatRadius = 0;
                    for (var cell : ShapeRasterizer.nozzleCells(shape, k)) {
                        long codes = ShapeRasterizer.cellCodes(shape, cell, sizes);
                        var key = ShapeRasterizer.key(shape, cell.x(), cell.y(), cell.z(), codes);
                        // LOW keeps just the nozzle in the chunk mesh, separate from the fixed header.
                        for (var polygon : ShapeRasterizer.chunkSurface(key, RenderDetail.LOW)) {
                            if (polygon.material() != Mesh.Material.PIPE) continue;
                            var points = polygon.positions();
                            for (int i = 0; i < points.length; i += 3) {
                                double y = cell.y() + points[i + 1];
                                first = Math.min(first, nozzle.sign() * y);
                                if (Math.abs(y - seat) < 1e-7)
                                    seatRadius = Math.max(seatRadius, Math.hypot(cell.x() + points[i] - centre[0],
                                            cell.z() + points[i + 2] - centre[2]));
                            }
                        }
                    }
                    String port = bank + " " + nozzle.role() + " connected OD " + outside;
                    assertEquals(nozzle.sign() * seat, first, 1e-7, port);
                    assertEquals(radius, seatRadius, 1e-7, port);
                }
            }
        }
    }

    @Test
    void fixedProcessPipesAndFlangeHardwareReflectAtBothDetailLevels() {
        var shape = EquipmentShape.designed(Kind.AIR_COOLER, 3, 4, Heading.NORTH, 4, new ProcessUnit.Bank(2, 2), 0);
        for (var detail : RenderDetail.values()) {
            var all = ShapeRasterizer.renderBody(shape, detail);
            var bodyWithoutRuns = ShapeRasterizer.renderBody(shape, detail, false);
            var reflected = ReflectionMesh.polygons(shape, detail);
            assertTrue(reflected.stream().anyMatch(p -> p.material() == Mesh.Material.AC_HEADER));
            var nut = detail == RenderDetail.LOW ? Mesh.Material.BOLT_FACE : Mesh.Material.BOLT;
            for (var material : new Mesh.Material[]{Mesh.Material.PIPE, Mesh.Material.FLANGE, nut}) {
                long count = all.stream().filter(p -> p.material() == material).count();
                assertTrue(count > bodyWithoutRuns.stream().filter(p -> p.material() == material).count(), material.toString());
                assertEquals(count, reflected.stream().filter(p -> p.material() == material).count(), material.toString());
            }
        }
    }

    @Test
    void theLargerBaysRateAsThePlanSays() {
        // width, length, face m², fans, fan diameter m, least and default support m
        double[][] table = {{3, 6, 12.232, 2, 1.9, 3, 4}, {3, 12, 28.912, 3, 2.35, 3, 4}, {6, 6, 24.904, 1, 3.8, 5, 5}, {6, 12, 58.864, 2, 4.55, 6, 6}};
        for (var row : table) {
            double w = row[0];
            int l = (int) row[1];
            String bay = w + " by " + l;
            assertEquals(row[2], UnitRatings.bundleFace(w, l), 1e-9, bay);
            var fans = UnitRatings.fans(w, l);
            assertEquals((int) row[3], fans.count(), bay);
            assertEquals(row[4], fans.diameter(), 1e-9, bay);
            assertEquals((int) row[5], DESIGN.minSupport(w, l), bay);
            assertEquals((int) row[6], DESIGN.defaultSupport(w, l), bay);
            assertEquals(HeatSides.BARE_PER_FACE * row[2], HeatSides.airCoolerSurface(w, l, ProcessUnit.Bank.ONE), 1e-9, bay);
            assertTrue(UnitRatings.coverage(w, l) >= ProcessUnit.FAN_COVERAGE, bay);
        }
    }

    @Test
    void everyBayOfTheRangeBeforeKeepsItsRatingsSupportAndFanSpeed() {
        int before = 0;
        for (var bay : ProcessUnit.bays()) {
            double w = bay[0];
            int l = (int) bay[1];
            if (w > 3 + 1e-9 || l > 6) continue;
            before++;
            String name = w + " by " + l;
            assertEquals(1, UnitRatings.bundles(w), name);
            assertEquals((w - .22) * (l - 1 - ProcessUnit.header(l)), UnitRatings.bundleFace(w, l), 0, name);
            assertEquals(3, DESIGN.minSupport(w, l), name);
            assertEquals(4, DESIGN.defaultSupport(w, l), name);
            assertTrue(UnitRatings.fans(w, l).diameter() <= AirCoolerDesign.SPEED_FAN + 1e-9, name);
            assertEquals(ProcessUnit.FAN_SPEED, AirCoolerDesign.fanSpeed(UnitRatings.fans(w, l).diameter()), 0, name);
        }
        assertTrue(before > 10, "the bays before 2026-11-15 are still listed");
    }

    @Test
    void everyListedBayIsBuildableAndItsFansMakeWholeTurns() {
        for (double w = DESIGN.minSize(); w <= DESIGN.maxSize() + 1e-9; w += DESIGN.sizeStep()) {
            int least = DESIGN.minLength(w);
            assertTrue(UnitRatings.coverage(w, least) >= ProcessUnit.FAN_COVERAGE, "no least length at " + w + " m");
        }
        for (var bay : ProcessUnit.bays()) {
            double w = bay[0];
            int l = (int) bay[1];
            var shape = EquipmentShape.designed(Kind.AIR_COOLER, w, l, Heading.NORTH, DESIGN.minSupport(w, l), ProcessUnit.Bank.ONE, 0);
            assertNotNull(ProcessUnit.of(shape), w + " by " + l);
            double turns = AirCoolerDesign.fanSpeed(UnitRatings.fans(w, l).diameter()) * ProcessUnit.MOTION_PERIOD / 20;
            assertEquals(Math.rint(turns), turns, 1e-9, w + " by " + l + ": whole turns in the motion period");
        }
        assertTrue(ProcessUnit.bays().stream().anyMatch(b -> b[0] == 6 && b[1] == 12), "6 by 12 m is listed");
    }

    @Test
    void aTwoBundleBayHasTwoBundlesUnderOnePlenum() {
        var unit = ProcessUnit.of(EquipmentShape.designed(Kind.AIR_COOLER, 6, 12, Heading.NORTH, 6, ProcessUnit.Bank.ONE, 0));
        long fins = unit.mesh().facets().stream().filter(f -> f.material() == Mesh.Material.AC_FINS && f.normal()[1] > .9).count();
        assertEquals(2, fins, "two bundles' tops");
        long rotors = unit.motions.size();
        assertEquals(2, rotors, "two fans");
        assertEquals(UnitRatings.finWidth(6), 6 - .34, 1e-12);
    }
}
