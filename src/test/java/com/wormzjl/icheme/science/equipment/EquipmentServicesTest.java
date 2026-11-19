package com.wormzjl.icheme.science.equipment;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.util.*;

class EquipmentServicesTest {
    @Test
    void supportedSizeExtremesHaveNativeServiceCarriersAndUnchangedDetailDatums() {
        var failures = new ArrayList<String>();
        for (var shape : EquipmentLayoutGoldenTest.shapes()) {
            try {
                var services = ShapeRasterizer.services(shape);
                if (services.data() == null) continue;
                assertFalse(services.enclosures().isEmpty(), shape.toString());
                for (var heading : EquipmentShape.Heading.values()) {
                    var s = shape.withFront(heading);
                    var current = ShapeRasterizer.services(s);
                    assertNotNull(current.data(), s.toString());
                    var normal = ShapeRasterizer.renderBody(s, RenderDetail.NORMAL);
                    var low = ShapeRasterizer.renderBody(s, RenderDetail.LOW);
                    assertFalse(normal.isEmpty());
                    assertFalse(low.isEmpty());
                    for (var socket :
                            current.power() == null
                                    ? List.of(current.data())
                                    : List.of(current.data(), current.power())) {
                        var point = new double[] {socket.x(), socket.y(), socket.z()};
                        for (double v : point) assertTrue(Double.isFinite(v), s.toString());
                        var n = LineGeometry.step(socket.face());
                        var inside =
                                new double[] {
                                    point[0] - n[0] * .06, point[1], point[2] - n[2] * .06
                                };
                        assertTrue(
                                current.inside(inside), "Gland has no enclosure behind it: " + s);
                    }
                    if (current.power() != null)
                        assertEquals(
                                current.data().face() ^ 1,
                                current.power().face(),
                                "FE and DATA use opposite service faces");
                }
            } catch (Throwable e) {
                failures.add(
                        shape.kind()
                                + " d="
                                + shape.diameter()
                                + " l="
                                + shape.tangentLength()
                                + ": "
                                + e.getMessage());
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void airCoolerCablesReachOppositeLegsAtTheSameHeight() {
        var kind = EquipmentShape.Kind.AIR_COOLER;
        for (double width : new double[]{1.5, 2, 2.5, 3, 3.5, 6})
            for (var bank : List.of(ProcessUnit.Bank.ONE, new ProcessUnit.Bank(2, 2)))
                for (var heading : EquipmentShape.Heading.values()) {
                    var design = UnitDesign.of(kind);
                    int length = design.minLength(width);
                    var shape = EquipmentShape.designed(kind, width, length, heading, design.defaultSupport(width, length), bank);
                    var services = ShapeRasterizer.services(shape);
                    var layout = ShapeRasterizer.layout(shape);
                    assertEquals(services.power().y(), services.data().y(), 1e-9);
                    for (var socket : List.of(services.power(), services.data())) {
                        boolean power = socket.equals(services.power());
                        var n = LineGeometry.step(socket.face());
                        assertArrayEquals(shape.transform().direction(new double[]{power ? -1 : 1, 0, 0}), n, 1e-9);
                        assertEquals(.5, socket.y(), 1e-9);
                        var host = new ShapeRasterizer.Cell((int) Math.floor(socket.x()), 0, (int) Math.floor(socket.z()));
                        assertEquals(power, ShapeRasterizer.terminal(shape).equals(host), shape.toString());
                        var entry = new ShapeRasterizer.Cell(host.x() + (int) n[0], 0, host.z() + (int) n[2]);
                        assertTrue(layout.shell().contains(host));
                        assertFalse(layout.shell().contains(entry) || layout.interior().contains(entry), shape.toString());
                        assertTrue(services.inside(new double[]{socket.x() - .06 * n[0], socket.y(), socket.z() - .06 * n[2]}));
                    }
                }
    }

    /**
     * A flare's data gland sits low on its plinth (owner 2026-11-09: on the bottom, blended with the model): on the centre of
     * the bottom block's face it opens to, inside the frame, its junction box inside the frame too, at every tip and heading.
     */
    @Test
    void aFlaresDataGlandSitsCentredOnTheBottomBlock() {
        var kind = EquipmentShape.Kind.FLARE_STACK;
        for (double tip = UnitDesign.of(kind).minSize(); tip <= UnitDesign.of(kind).maxSize() + 1e-9; tip += com.wormzjl.icheme.science.fluid.network.Flare.TIP_STEP)
            for (var heading : EquipmentShape.Heading.values()) {
                var shape = EquipmentShape.designed(kind, tip, 1, heading, 0, ProcessUnit.Bank.ONE);
                var services = ShapeRasterizer.services(shape);
                var data = services.data();
                assertNotNull(data, shape.toString());
                double[] at = {data.x(), data.y(), data.z()}, size = {shape.sizeX(), shape.sizeY(), shape.sizeZ()};
                int axis = LineGeometry.step(data.face())[0] != 0 ? 0 : 2, across = 2 - axis;
                assertEquals(.5, at[1], 1e-9, shape + ": on the bottom block");
                assertEquals(Math.floor(at[across]) + .5, at[across], 1e-9, shape + ": centred on its block");
                assertTrue(at[axis] > 0 && at[axis] < size[axis], shape + ": the gland inside the frame");
                for (var c : services.enclosures())
                    for (int a = 0; a < 3; a++)
                        assertTrue(c.low()[a] >= 0 && c.high()[a] <= size[a], shape + ": its box inside the frame");
            }
    }

    /**
     * A chimney's data gland sits in its foot's side (batch 2026-11-10-chimney, as the flare's): on the centre of the bottom
     * block's face it opens to, inside the frame, its junction box inside the frame too, for both forms at their smallest,
     * middle and largest exit and every heading.
     */
    @Test
    void aChimneysDataGlandSitsCentredOnTheBottomBlock() {
        for (var kind : List.of(EquipmentShape.Kind.STEEL_STACK, EquipmentShape.Kind.BRICK_CHIMNEY)) {
            double low = UnitDesign.of(kind).minSize(), high = UnitDesign.of(kind).maxSize();
            for (double d : new double[] {low, UnitDesign.of(kind).snap((low + high) / 2), high})
                for (var heading : EquipmentShape.Heading.values()) {
                    var shape = EquipmentShape.designed(kind, d, UnitDesign.of(kind).defaultLength(d), heading, 0, ProcessUnit.Bank.ONE);
                    var services = ShapeRasterizer.services(shape);
                    var data = services.data();
                    assertNotNull(data, shape.toString());
                    double[] at = {data.x(), data.y(), data.z()}, size = {shape.sizeX(), shape.sizeY(), shape.sizeZ()};
                    int axis = LineGeometry.step(data.face())[0] != 0 ? 0 : 2, across = 2 - axis;
                    assertEquals(.5, at[1], 1e-9, shape + ": on the bottom block");
                    assertEquals(Math.floor(at[across]) + .5, at[across], 1e-9, shape + ": centred on its block");
                    assertTrue(at[axis] > 0 && at[axis] < size[axis], shape + ": the gland inside the frame");
                    for (var c : services.enclosures())
                        for (int a = 0; a < 3; a++)
                            assertTrue(c.low()[a] >= 0 && c.high()[a] <= size[a], shape + ": its box inside the frame");
                }
        }
    }

    /**
     * A batch still's data gland sits on its terminal box (batch 2026-11-09-batch-distiller, W2), on the centre of the
     * bottom block's face it opens to, inside the frame, its box behind it and inside the frame, at every pot, option and
     * heading; only the electric still has one. Its data and FE sockets each face a cell outside the shell, where a cable
     * can reach them (owner, 2026-11-10: the FE socket faced the skirt).
     */
    @Test
    void aStillsDataGlandSitsCentredOnItsBox() {
        var kind = EquipmentShape.Kind.BATCH_STILL;
        var stills = new ArrayList<EquipmentShape>();
        for (double litres : UnitDesign.of(kind).sizes()) stills.add(EquipmentShape.unit(kind, litres, 1, EquipmentShape.Heading.NORTH, 0));
        stills.addAll(ProcessUnitTest.stillOptions());
        for (var still : stills)
            for (var heading : EquipmentShape.Heading.values()) {
                var shape = still.withFront(heading);
                var services = ShapeRasterizer.services(shape);
                var data = services.data();
                // Only the electric still has a data port and takes a controller (owner, 2026-11-09).
                if (!EquipmentServices.electricStill(shape)) {
                    assertNull(data, shape + ": no data port on a fired still");
                    assertNull(services.power(), shape + ": no FE socket on a fired still");
                    continue;
                }
                assertNotNull(data, shape.toString());
                assertNotNull(services.power(), shape + ": the electric still's FE socket (W6)");
                double[] at = {data.x(), data.y(), data.z()}, size = {shape.sizeX(), shape.sizeY(), shape.sizeZ()};
                var n = LineGeometry.step(data.face());
                int axis = n[0] != 0 ? 0 : 2, across = 2 - axis;
                assertEquals(0, n[1], shape + ": a side face");
                assertEquals(.5, at[1], 1e-9, shape + ": on the bottom block");
                assertEquals(Math.floor(at[across]) + .5, at[across], 1e-9, shape + ": centred on its block");
                assertTrue(at[axis] > 0 && at[axis] < size[axis], shape + ": the gland inside the frame");
                assertTrue(services.inside(new double[]{at[0] - n[0] * .06, at[1], at[2] - n[2] * .06}), shape + ": its box behind it");
                for (var c : services.enclosures())
                    for (int a = 0; a < 3; a++)
                        assertTrue(c.low()[a] >= 0 && c.high()[a] <= size[a], shape + ": its box inside the frame");
                var shell = new HashSet<>(ShapeRasterizer.layout(shape).shell());
                for (var socket : List.of(data, services.power())) {
                    var m = LineGeometry.step(socket.face());
                    var cell = new ShapeRasterizer.Cell((int) Math.floor(socket.x() - .01 * m[0]) + (int) m[0],
                            (int) Math.floor(socket.y() - .01 * m[1]) + (int) m[1], (int) Math.floor(socket.z() - .01 * m[2]) + (int) m[2]);
                    assertFalse(shell.contains(cell), shape + ": a cable reaches its socket on face " + socket.face());
                }
            }
    }

    @Test
    void passiveVesselsKeepManualTopInstrumentsAndAutomaticUnitsHaveNone() {
        for (var shape : EquipmentLayoutGoldenTest.shapes()) {
            var probes = EquipmentInstruments.of(shape).probes();
            if (EquipmentInstruments.automatic(shape.kind()))
                assertTrue(
                        probes.stream().noneMatch(EquipmentInstruments.Probe::manual),
                        shape.toString());
            if (shape.kind() == EquipmentShape.Kind.DRUM) {
                assertEquals(
                        Set.of("pressure_top", "temperature_top", "level_body"),
                        probes.stream()
                                .map(EquipmentInstruments.Probe::id)
                                .collect(java.util.stream.Collectors.toSet()));
                assertTrue(probes.stream().allMatch(EquipmentInstruments.Probe::top));
                if (!shape.orientation().horizontal())
                    assertEquals(2, EquipmentInstruments.of(shape).reserved().size());
            }
            if (shape.kind() == EquipmentShape.Kind.SPHERE) {
                assertEquals(3, probes.size());
                for (var p : probes)
                    assertTrue(
                            p.centre()[1] > shape.support() + shape.diameter(),
                            "Head is not at the top platform");
            }
        }
    }

    @Test
    void fittedProbeRoutesQualifyAtConstructorSizeExtremesAndBothDetails() {
        var failures = new ArrayList<String>();
        for (var shape : EquipmentLayoutGoldenTest.shapes()) {
            var probes = EquipmentInstruments.of(shape).probes();
            if (probes.isEmpty()) continue;
            var ids =
                    probes.stream()
                            .map(EquipmentInstruments.Probe::id)
                            .collect(java.util.stream.Collectors.toSet());
            for (var detail : RenderDetail.values()) {
                try {
                    var drawing = ShapeRasterizer.instrumentWiring(shape, ids, detail);
                    if (!drawing.unresolved().isEmpty())
                        failures.add(
                                shape.kind()
                                        + " "
                                        + shape.diameter()
                                        + " "
                                        + shape.tangentLength()
                                        + " "
                                        + detail
                                        + " "
                                        + drawing.unresolved());
                } catch (RuntimeException e) {
                    failures.add(
                            shape.kind()
                                    + " "
                                    + shape.diameter()
                                    + " "
                                    + detail
                                    + " "
                                    + e.getMessage());
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void orthogonalSurfaceRunsStayContinuousOnBothMeshDetails() {
        var shapes =
                List.of(
                        EquipmentShape.drum(
                                4,
                                8,
                                EquipmentShape.Orientation.VERTICAL,
                                EquipmentShape.Heading.NORTH,
                                3),
                        EquipmentShape.drum(
                                4,
                                8,
                                EquipmentShape.Orientation.HORIZONTAL,
                                EquipmentShape.Heading.NORTH,
                                3),
                        EquipmentShape.storage(
                                EquipmentShape.Kind.SPHERE, 6, 1, EquipmentShape.Heading.NORTH, 2),
                        EquipmentShape.unit(
                                EquipmentShape.Kind.EXCHANGER,
                                1.5,
                                8,
                                EquipmentShape.Heading.NORTH,
                                2));
        for (var shape : shapes)
            for (var detail : RenderDetail.values()) {
                var all =
                        EquipmentInstruments.of(shape).probes().stream()
                                .map(EquipmentInstruments.Probe::id)
                                .collect(java.util.stream.Collectors.toSet());
                var drawing = ShapeRasterizer.instrumentWiring(shape, all, detail);
                assertTrue(
                        drawing.unresolved().isEmpty(),
                        shape + " " + detail + " " + drawing.unresolved());
                assertFalse(drawing.runs().isEmpty());
                assertEquals(
                        1,
                        drawing.runs().stream().filter(r -> r.source().equals("baseline")).count());
                assertTrue(
                        drawing.polygons().stream()
                                .anyMatch(p -> p.material() == Mesh.Material.INSTRUMENT_CONDUIT));
                for (var p : InstrumentWiring.atlas(drawing.polygons())) {
                    for (double v : p.positions()) assertTrue(Double.isFinite(v));
                    for (double v : p.uvs())
                        assertTrue(
                                v >= -1e-8 && v <= 1 + 1e-8,
                                "Instrument finish escapes its atlas sprite");
                }
            }
    }

    @Test
    void surfaceFinishCoversTheRibbonWidthAtCurvedFacetJoints() {
        var shape =
                EquipmentShape.drum(
                        4, 8, EquipmentShape.Orientation.VERTICAL, EquipmentShape.Heading.NORTH, 3);
        var all =
                EquipmentInstruments.of(shape).probes().stream()
                        .map(EquipmentInstruments.Probe::id)
                        .collect(java.util.stream.Collectors.toSet());
        for (var detail : RenderDetail.values()) {
            var drawing = ShapeRasterizer.instrumentWiring(shape, all, detail);
            var finish = new ServiceSurface(drawing.polygons());
            var baseline =
                    drawing.runs().stream()
                            .filter(r -> r.source().equals("baseline"))
                            .findFirst()
                            .orElseThrow();
            int checked = 0;
            for (int i = 1; i + 1 < baseline.points().size(); i++)
                for (double dx : new double[] {-.0001, .0001})
                    for (double dz : new double[] {-.3, .3}) {
                        var point = baseline.points().get(i).clone();
                        point[0] += dx;
                        point[2] += dz * baseline.width();
                        assertDoesNotThrow(
                                () ->
                                        finish.ray(
                                                1,
                                                point,
                                                1,
                                                Set.of(Mesh.Material.INSTRUMENT_CONDUIT)),
                                detail + " has a ribbon-width gap at " + Arrays.toString(point));
                        checked++;
                    }
            assertTrue(checked >= 4, "The test must sample real native facet joints");
        }
    }

    @Test
    void constructorPreviewIncludesTheFactoryProbeCapsAndLevelDisplays() {
        var shapes =
                List.of(
                        EquipmentShape.unit(
                                EquipmentShape.Kind.EXCHANGER,
                                1.5,
                                8,
                                EquipmentShape.Heading.NORTH,
                                2),
                        EquipmentShape.unit(
                                EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER,
                                8,
                                2,
                                EquipmentShape.Heading.NORTH,
                                0));
        for (var shape : shapes)
            for (var detail : RenderDetail.values()) {
                var preview = new ServiceSurface(ShapeRasterizer.renderPreview(shape, detail));
                for (var probe : EquipmentInstruments.of(shape).probes())
                    if (!probe.manual()) {
                        var n = probe.top() ? new double[] {0, 1, 0} : probe.normal();
                        int axis = Math.abs(n[0]) > .5 ? 0 : Math.abs(n[1]) > .5 ? 1 : 2;
                        int sign = n[axis] > 0 ? 1 : -1;
                        var face =
                                preview.ray(
                                        axis,
                                        probe.centre(),
                                        sign,
                                        Set.of(
                                                probe.display()
                                                        ? Mesh.Material.OPENING
                                                        : Mesh.Material.INSTRUMENT_STEEL));
                        assertEquals(
                                probe.centre()[axis] + n[axis] * (probe.display() ? .072 : .045),
                                face[axis],
                                1e-6,
                                shape.kind()
                                        + " "
                                        + detail
                                        + " "
                                        + probe.id()
                                        + " is missing from the constructor preview");
                    }
            }
    }
}
