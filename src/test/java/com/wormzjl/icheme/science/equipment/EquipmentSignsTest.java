package com.wormzjl.icheme.science.equipment;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * The safety sign plates of S-A (batch 2026-12-01-equipment-visual-refinements, SIGNS_AND_SOCKETS_PLAN.md, package S): every
 * kind of the coverage table carries its pictograms; every plate is read from a standing surface of its equipment, its
 * centre 1.0 to 2.0 m over it, within 4.5 m of an eye 1.62 m over it and in sight; none stands in front of a socket or in
 * a nozzle's pipe block, and all stay in the placement frame.
 */
class EquipmentSignsTest {
    /** The motors whose plate stands on the terminal box at its own height, kW: the ones whose frame was one block high. */
    private static final Set<Double> SMALL_MOTORS = Set.of(.75, 1.1, 1.5, 2.2, 3.0, 4.0, 5.5, 7.5, 11.0);

    /** The layout table's shapes, and each of them turned east (the plan is built in the unit's frame and turned with it). */
    private static List<EquipmentShape> shapes() {
        var out = new ArrayList<EquipmentShape>();
        for (var shape : EquipmentLayoutGoldenTest.shapes()) {
            if (EquipmentSigns.signs(shape).isEmpty()) continue;
            out.add(shape);
            out.add(shape.withFront(EquipmentShape.Heading.EAST));
        }
        return out;
    }

    @Test
    void everyKindOfTheCoverageTableCarriesItsPictograms() {
        var failures = new ArrayList<String>();
        var kinds = EnumSet.noneOf(EquipmentShape.Kind.class);
        for (var shape : shapes()) {
            kinds.add(shape.kind());
            var carried = EnumSet.noneOf(EquipmentSigns.Sign.class);
            for (var p : ShapeRasterizer.signs(shape).plates()) carried.add(p.sign());
            if (!carried.equals(EquipmentSigns.signs(shape))) failures.add(shape.kind() + " " + shape.diameter() + " " + shape.front() + ": " + carried + " of " + EquipmentSigns.signs(shape));
        }
        assertEquals(List.of(), failures);
        // The coverage table's families (the plan's): each has a kind in the layout table.
        for (var kind : List.of(EquipmentShape.Kind.DESALTER, EquipmentShape.Kind.MOTOR, EquipmentShape.Kind.GENERATOR, EquipmentShape.Kind.BATCH_STILL,
                EquipmentShape.Kind.CABIN_HEATER, EquipmentShape.Kind.VERTICAL_HEATER, EquipmentShape.Kind.GRATE_BOILER, EquipmentShape.Kind.FLUIDIZED_BED_BOILER,
                EquipmentShape.Kind.STEAM_TURBINE, EquipmentShape.Kind.GAS_TURBINE, EquipmentShape.Kind.COMBUSTION_ENGINE, EquipmentShape.Kind.PUMP,
                EquipmentShape.Kind.COMPRESSOR, EquipmentShape.Kind.CENTRIFUGAL_COMPRESSOR, EquipmentShape.Kind.GEARBOX, EquipmentShape.Kind.AIR_COOLER,
                EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER, EquipmentShape.Kind.TANK, EquipmentShape.Kind.SPHERE, EquipmentShape.Kind.FLARE_STACK))
            assertTrue(kinds.contains(kind), kind + " has no shape with signs");
    }

    @Test
    void everyPlateIsReadFromAStandingSurfaceInReachAndInSight() {
        var failures = new ArrayList<String>();
        for (var shape : shapes()) {
            var plan = ShapeRasterizer.signs(shape);
            if (plan.plates().isEmpty()) continue;
            var body = ShapeRasterizer.renderBody(shape, RenderDetail.NORMAL);
            var unit = ProcessUnit.of(shape);
            var t = shape.transform();
            double ground = t.point(new double[] {0, unit.box()[1], 0})[1];
            for (var p : plan.plates()) {
                String at = shape.kind() + " " + shape.diameter() + " " + shape.front() + " " + p.sign() + " " + Arrays.toString(p.centre());
                var c = p.centre();
                var eye = p.eye();
                double over = c[1] - p.surface();
                // The small motors (owner, 2026-12-01, option A): the automatic start-up plate on the terminal box, at its own height.
                double lowest = SMALL_MOTORS.contains(shape.duty().power()) && shape.kind() == EquipmentShape.Kind.MOTOR ? EquipmentSigns.OWN : EquipmentSigns.LOW;
                if (over < lowest - 1e-6 || over > EquipmentSigns.HIGH + 1e-6) failures.add(at + ": " + over + " m over its surface");
                if (Math.abs(eye[1] - p.surface() - EquipmentSigns.EYE) > 1e-6) failures.add(at + ": eye not 1.62 m over its surface");
                double d = Math.sqrt(Mesh.dot(Mesh.sub(eye, c), Mesh.sub(eye, c)));
                if (d > EquipmentSigns.REACH + 1e-6) failures.add(at + ": eye " + d + " m away");
                var foot = t.local(new double[] {eye[0], p.surface(), eye[2]});
                boolean onGround = Math.abs(p.surface() - ground) < 1e-6;
                boolean onDeck = unit.inside(new double[] {foot[0], foot[1] - .03, foot[2]});
                if (!onGround && !onDeck) failures.add(at + ": its reader stands on nothing");
                for (double dy : new double[] {.1, .9, 1.7})
                    if (unit.inside(new double[] {foot[0], foot[1] + dy, foot[2]})) failures.add(at + ": its reader stands inside a part");
                var n = LineGeometry.step(p.face());
                var front = new double[] {c[0] + .01 * n[0], c[1], c[2] + .01 * n[2]};
                if (Mesh.dot(Mesh.sub(eye, c), n) <= 0) failures.add(at + ": read from behind");
                if (!EquipmentSigns.clear(body, eye, front)) failures.add(at + ": out of sight");
                // The click card finds the plate its reader looks at (the same plan).
                var look = Mesh.sub(c, eye);
                double l = Math.sqrt(Mesh.dot(look, look));
                var hit = plan.hit(eye, new double[] {look[0] / l, look[1] / l, look[2] / l}, EquipmentSigns.REACH + 1);
                if (hit == null || hit.sign() != p.sign() || Math.abs(hit.centre()[0] - c[0]) + Math.abs(hit.centre()[2] - c[2]) > 1e-9)
                    failures.add(at + ": the card finds another plate");
            }
        }
        assertEquals(List.of(), failures);
    }

    @Test
    void noPlateStandsInFrontOfASocketInAPipeBlockOrOutsideTheFrame() {
        var failures = new ArrayList<String>();
        for (var shape : shapes()) {
            var plan = ShapeRasterizer.signs(shape);
            if (plan.plates().isEmpty()) continue;
            var keep = new ArrayList<double[]>();
            var services = ShapeRasterizer.services(shape);
            var sockets = new ArrayList<SocketGeometry.Socket>();
            if (services.power() != null) sockets.add(services.power());
            if (services.data() != null) sockets.add(services.data());
            for (var s : sockets) {
                var n = LineGeometry.step(s.face());
                double[] a = {s.x(), s.y(), s.z()}, b = {s.x() + EquipmentSigns.SOCKET_ROOM * n[0], s.y(), s.z() + EquipmentSigns.SOCKET_ROOM * n[2]};
                keep.add(new double[] {Math.min(a[0], b[0]) - (n[0] == 0 ? .12 : 0), a[1] - .12, Math.min(a[2], b[2]) - (n[2] == 0 ? .12 : 0),
                        Math.max(a[0], b[0]) + (n[0] == 0 ? .12 : 0), a[1] + .12, Math.max(a[2], b[2]) + (n[2] == 0 ? .12 : 0)});
            }
            for (var port : ShapeRasterizer.ports(shape)) {
                double x = port.cell().x() + port.dx(), y = port.cell().y() + port.dy(), z = port.cell().z() + port.dz();
                keep.add(new double[] {x, y, z, x + 1, y + 1, z + 1});
            }
            for (var p : plan.plates()) {
                String at = shape.kind() + " " + shape.diameter() + " " + shape.front() + " " + p.sign() + " " + Arrays.toString(p.centre());
                var lo = p.low();
                var hi = p.high();
                for (var k : keep)
                    if (lo[0] < k[3] && hi[0] > k[0] && lo[1] < k[4] && hi[1] > k[1] && lo[2] < k[5] && hi[2] > k[2])
                        failures.add(at + ": in a socket's room or a pipe block " + Arrays.toString(k));
                int[] size = {shape.sizeX(), shape.sizeY(), shape.sizeZ()};
                for (int a = 0; a < 3; a++)
                    if (lo[a] < -1e-6 || hi[a] > size[a] + 1e-6) failures.add(at + ": outside the frame");
            }
        }
        assertEquals(List.of(), failures);
    }

    @Test
    void theSmallMotorsCarryTheirPlateOnTheTerminalBox() {
        var d = UnitDesign.of(EquipmentShape.Kind.MOTOR);
        var small = new TreeSet<Double>();
        for (double kw : d.sizes()) {
            var shape = EquipmentShape.unit(EquipmentShape.Kind.MOTOR, kw, d.defaultLength(kw), EquipmentShape.Heading.NORTH, 0);
            if (EquipmentSigns.smallMotor(shape)) small.add(kw);
            var plates = ShapeRasterizer.signs(shape).plates();
            // One plate a pictogram: W018, and W012 above LOW_VOLTAGE.
            assertEquals(EquipmentSigns.signs(shape).size(), plates.size(), kw + " kW");
            if (EquipmentSigns.smallMotor(shape)) assertTrue(plates.getFirst().centre()[1] - plates.getFirst().surface() >= EquipmentSigns.OWN - 1e-6, kw + " kW");
        }
        assertEquals(new TreeSet<>(SMALL_MOTORS), small);
    }

    @Test
    void aSignsPlateCarriesItsPictogramOnItsFaceAndSteelElsewhere() {
        var shape = EquipmentShape.unit(EquipmentShape.Kind.PUMP, .4, 1, EquipmentShape.Heading.NORTH, 0);
        var plan = ShapeRasterizer.signs(shape);
        assertFalse(plan.plates().isEmpty());
        var materials = EnumSet.noneOf(Mesh.Material.class);
        for (var polygon : plan.polygons()) materials.add(polygon.material());
        assertTrue(materials.contains(Mesh.Material.SIGN_W018));
        assertTrue(materials.contains(Mesh.Material.STEELWORK));
        assertEquals(1, plan.polygons().stream().filter(p -> p.material() == Mesh.Material.SIGN_W018).count(), "one face a plate");
        for (var sign : EquipmentSigns.Sign.values()) {
            assertEquals(-1, sign.material.channel(), sign + " is never painted");
            assertEquals(1, sign.material.period());
        }
    }
}
