package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.client.model.ReflectionClass;
import com.wormzjl.icheme.client.model.ReflectionMesh;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import java.util.LinkedHashSet;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;

import static org.junit.jupiter.api.Assertions.*;

class EquipmentPipeReflectionTest {
    record Coverage(int plainPipes, int plainFittings, int plainCladding, int plainOther, int reflected) {}

    /** Compare the ordinary body draw with the polygons actually submitted to the reflection shader. */
    static Coverage coverage(Kind kind, RenderDetail detail) {
        var shapes = new LinkedHashSet<>(EquipmentLayoutGoldenTest.shapes());
        if (kind == Kind.CYCLONE)
            shapes.add(EquipmentShape.unit(kind, 2, 3, Heading.NORTH, UnitDesign.of(kind).defaultSupport(2, 3)));
        if (kind == Kind.PUMP) shapes.add(EquipmentShape.unit(kind, .15, 1, Heading.NORTH, 0));
        var plain = new int[4];
        int reflected = 0;
        for (var shape : shapes) {
            if (shape.kind() != kind) continue;
            for (var p : ShapeRasterizer.renderBody(shape, detail))
                if (ReflectionClass.of(p.material()) != null) plain[group(p.material())]++;
            var pass = ReflectionMesh.polygons(shape, detail);
            assertFalse(pass.isEmpty(), () -> kind + " lost all equipment reflections at " + detail);
            reflected += pass.size();
            for (var p : pass) plain[group(p.material())]--;
        }
        return new Coverage(plain[0], plain[1], plain[2], plain[3], reflected);
    }

    private static int group(Mesh.Material material) {
        return switch (material) {
            case PIPE -> 0;
            case FLANGE, BOLT, BOLT_FACE, PUMP_JOINT -> 1;
            case CLADDING -> 2;
            default -> 3;
        };
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvFileSource(resources = "pipe-reflections.csv", numLinesToSkip = 1)
    void onlyTheReviewedPipeworkLeavesThePass(Kind kind, RenderDetail detail, int pipes, int fittings,
            int cladding, int other, int reflected) {
        assertEquals(new Coverage(pipes, fittings, cladding, other, reflected), coverage(kind, detail));
    }
}
