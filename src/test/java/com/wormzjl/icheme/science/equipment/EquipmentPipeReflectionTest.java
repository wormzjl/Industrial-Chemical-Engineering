package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.client.model.PipeSurface;
import com.wormzjl.icheme.client.model.ReflectionClass;
import com.wormzjl.icheme.client.model.ReflectionMesh;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.*;

class EquipmentPipeReflectionTest {
    @ParameterizedTest(name = "{0} {1}")
    @CsvFileSource(resources = "pipe-reflections.csv", numLinesToSkip = 1)
    void reviewedBuiltInPipesAndFittingsShareTheBodySatinPass(Kind kind, RenderDetail detail, int pipes, int fittings,
            int cladding, int other, int bodyWithoutPipework) {
        var shapes = new LinkedHashSet<>(EquipmentLayoutGoldenTest.shapes());
        if (kind == Kind.CYCLONE)
            shapes.add(EquipmentShape.unit(kind, 2, 3, Heading.NORTH, UnitDesign.of(kind).defaultSupport(2, 3)));
        if (kind == Kind.PUMP) shapes.add(EquipmentShape.unit(kind, .15, 1, Heading.NORTH, 0));
        var pipework = new int[4];
        int millPipes = 0;
        int body = 0;
        for (var shape : shapes) {
            if (shape.kind() != kind) continue;
            for (var polygon : checkReflectiveBody(shape, detail)) {
                pipework[group(polygon.material())]++;
                if (polygon.material() == Material.PIPE && polygon.pipework()) millPipes++;
            }
            for (var polygon : ShapeRasterizer.renderBody(shape, detail, false)) {
                if (ReflectionClass.of(polygon.material()) == null) continue;
                pipework[group(polygon.material())]--;
                body++;
            }
        }
        String counts = java.util.Arrays.toString(pipework) + ", body " + body;
        assertArrayEquals(new int[]{pipes, fittings, cladding, other}, pipework, counts);
        assertEquals(pipes, millPipes, "the pipework mark survives texture tiling");
        assertEquals(bodyWithoutPipework, body);
    }

    @ParameterizedTest
    @EnumSource(RenderDetail.class)
    void ordinaryNozzleNecksArePipeworkButManwaysAndFlangeHardwareAreNot(RenderDetail detail) {
        var drum = EquipmentShape.drum(2, 3, EquipmentShape.Orientation.VERTICAL, Heading.NORTH, 4);
        var body = ShapeRasterizer.renderBody(drum, detail);
        assertTrue(body.stream().anyMatch(polygon -> polygon.material() == Material.PIPE && !polygon.pipework()),
                "the manway neck keeps its steel finish");

        var nozzles = ShapeRasterizer.layout(drum).shell().stream()
                .map(cell -> ShapeRasterizer.key(drum, cell.x(), cell.y(), cell.z()))
                .filter(ShapeRasterizer::hasNozzles)
                .flatMap(key -> ShapeRasterizer.nozzleSurface(key, detail).stream())
                .toList();
        assertTrue(nozzles.stream().anyMatch(polygon -> polygon.material() == Material.PIPE));
        assertTrue(nozzles.stream().anyMatch(polygon -> polygon.material() == Material.FLANGE));
        for (var polygon : nozzles)
            assertEquals(polygon.material() == Material.PIPE, polygon.pipework(),
                    "only the steel pipe pieces are marked after clipping, not " + polygon.material());
    }

    private static int group(Material material) {
        return switch (material) {
            case PIPE -> 0;
            case FLANGE, BOLT, BOLT_FACE, PUMP_JOINT -> 1;
            case CLADDING -> 2;
            default -> 3;
        };
    }

    /**
     * The whole body's reflective polygons, after checking that the two passes that draw them reflect each one: the placed
     * pass packs the body without its connected-finish pipework ({@link ShapeRasterizer#renderPlacedBody}), and each nozzle
     * cell's layer ({@link PipeSurface.Nozzle}) packs every reflective polygon of the pipework it draws.
     */
    private static List<Mesh.Polygon> checkReflectiveBody(EquipmentShape shape, RenderDetail detail) {
        var placed = ShapeRasterizer.renderPlacedBody(shape, detail).stream().filter(EquipmentPipeReflectionTest::reflective).toList();
        var actual = ReflectionMesh.polygons(shape, detail);
        String name = shape.kind() + " " + shape.diameter() + " " + detail;
        assertEquals(placed.size(), actual.size(), name + " reflective polygons");
        assertEquals(ReflectionMesh.triangles(placed), ReflectionMesh.triangles(actual), name + " triangles by material");
        assertEquals(triangles(placed), ReflectionMesh.of(shape, detail).triangles(), name + " packed triangles");
        for (var cell : ShapeRasterizer.layout(shape).shell()) {
            var key = ShapeRasterizer.key(shape, cell.x(), cell.y(), cell.z());
            if (!ShapeRasterizer.hasNozzles(key)) continue;
            var drawn = ShapeRasterizer.nozzleSurface(key, detail).stream().filter(EquipmentPipeReflectionTest::reflective).toList();
            assertEquals(triangles(drawn), new PipeSurface.Nozzle(key).mesh(detail).triangles(), name + " nozzle layer at " + cell);
        }
        return ShapeRasterizer.renderBody(shape, detail).stream().filter(EquipmentPipeReflectionTest::reflective).toList();
    }

    private static boolean reflective(Mesh.Polygon polygon) {
        return ReflectionClass.of(polygon.material()) != null;
    }

    private static int triangles(List<Mesh.Polygon> polygons) {
        return polygons.stream().mapToInt(polygon -> polygon.size() - 2).sum();
    }

    @ParameterizedTest
    @CsvSource({
            "PLUNGER_PUMP, MACHINE",
            "CABIN_HEATER, CLADDING",
            "VERTICAL_HEATER, PIPE"
    })
    void builtInLinesOnHeatersAndPlungerPumpsReflect(Kind kind, Material material) {
        var design = UnitDesign.of(kind);
        double size = design.minSize();
        int length = design.defaultLength(size);
        var shape = EquipmentShape.unit(kind, size, length, Heading.NORTH, design.defaultSupport(size, length));
        for (var detail : RenderDetail.values()) {
            long reflected = checkReflectiveBody(shape, detail).stream().filter(p -> p.material() == material).count();
            long body = ShapeRasterizer.renderBody(shape, detail, false).stream().filter(p -> p.material() == material).count();
            assertTrue(reflected > body, () -> kind + " " + detail + " " + material + " pipework");
        }
    }

    @ParameterizedTest
    @EnumSource(RenderDetail.class)
    void batchStillProcessTubesUseTheirMetalFinishAndTheGlassStaysTranslucent(RenderDetail detail) {
        for (var heater : BatchStillOptions.Heater.values()) {
            var shape = EquipmentShape.unit(Kind.BATCH_STILL, 500, 1, Heading.NORTH, 0)
                    .withStill(BatchStillOptions.DEFAULT.withHeater(heater));
            var tube = switch (heater) {
                case SOLID -> Material.COPPER_LINE;
                case LIQUID -> Material.CARBON_STEEL_LINE;
                case ELECTRIC -> Material.STAINLESS_LINE;
            };
            assertTrue(ProcessUnit.of(shape).mesh(detail).facets().stream().anyMatch(f -> f.material() == Material.GLASS));
            var reflections = checkReflectiveBody(shape, detail);
            assertTrue(reflections.stream().anyMatch(p -> p.material() == tube), tube.toString());
            assertFalse(reflections.stream().anyMatch(p -> p.material() == Material.GLASS));
        }
    }

    @ParameterizedTest
    @EnumSource(RenderDetail.class)
    void liquidRingPumpReflectsTheHousingSeparatorAndPaintedLines(RenderDetail detail) {
        var shape = EquipmentShape.unit(Kind.LIQUID_RING_PUMP, 1, 1, Heading.NORTH, 0);
        var model = VacuumPumpDesign.model(shape);
        var facets = ProcessUnit.of(shape).mesh(detail).facets();
        double od = VacuumPumpDesign.nozzle(model);
        int dischargeSides = detail.sides(ProcessUnit.sides(2 * Math.max(.04, .4 * od)));
        int separatorNeckSides = detail.sides(ProcessUnit.sides(od + .06));
        // The separator's gas neck in the machine's paint, a closed cylinder: one polygon per side and two caps.
        assertEquals(2L + separatorNeckSides, facets.stream().filter(f -> f.run() && f.material() == Material.MACHINE).count());
        // The seal line, closed, and the discharge between its flanges, steel.
        assertEquals(2L + 8 + dischargeSides, facets.stream().filter(f -> f.run() && f.material() == Material.PIPE).count());
        assertEquals(Paint.BODY, Material.MACHINE.channel());
        double sealFlangeFace = .5 - (.7 * model.width() + .1) - .22;
        assertTrue(facets.stream().anyMatch(f -> f.run() && Set.of(Material.PUMP_FLANGE_DISC, Material.PUMP_FLANGE_COVER).contains(f.material())
                && Math.abs(f.min()[0] - sealFlangeFace) < .005 && Math.abs(f.max()[0] - sealFlangeFace) < .005), "the seal line's flange pair");

        var reflections = checkReflectiveBody(shape, detail);
        assertTrue(reflections.stream().anyMatch(p -> p.material() == Material.PUMP_CASTING));
        assertTrue(reflections.stream().anyMatch(p -> p.material() == Material.SHELL));
        assertTrue(reflections.stream().anyMatch(p -> p.material() == Material.HEAD));
        assertTrue(reflections.stream().anyMatch(p -> p.material() == Material.MACHINE));
        assertTrue(reflections.stream().anyMatch(p -> p.material() == Material.PUMP_JOINT));
    }

    @ParameterizedTest
    @EnumSource(RenderDetail.class)
    void centrifugalPumpSealPotUsesThePaintedVesselFinish(RenderDetail detail) {
        var shape = EquipmentShape.unit(Kind.PUMP, .15, 1, Heading.NORTH, 0);
        var reflections = ReflectionMesh.polygons(shape, detail);
        assertTrue(reflections.stream().anyMatch(p -> p.material() == Material.PUMP_CASTING));
        assertTrue(reflections.stream().anyMatch(p -> p.material() == Material.SHELL));
        assertTrue(reflections.stream().anyMatch(p -> p.material() == Material.HEAD));
        assertEquals(Paint.BODY, Material.SHELL.channel());
        assertEquals(Paint.BODY, Material.HEAD.channel());
    }
}
