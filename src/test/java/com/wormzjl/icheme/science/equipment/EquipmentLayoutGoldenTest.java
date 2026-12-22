package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.ExchangerBypass;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ExchangerBypassRoute.Face;
import com.wormzjl.icheme.science.equipment.ExchangerBypassRoute.Pipe;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer.Cell;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Gate: every layout's world cost is recorded (batch 2026-10-26-backward-compat, plan section 5.3). Per kind at its
 * smallest, middle and largest size, a checked-in table holds the box, the cell counts, a digest of the cells, box and
 * nozzles (the {@code stamp} column, {@link ShapeRasterizer#legacyStamp}), each nozzle's pipe block and the layout
 * revision. A layout change fails this test until the table is updated with it, so the review sees what a placed
 * vessel's refresh does: cells added and dropped, and nozzles moved (a pipe that can part; a moved nozzle needs the
 * owner's approval). A change of the digest at a recorded shape whose design's layout revision did not move fails
 * first, with no table to copy (batch 2026-11-13-codebase-review, E20): the placed structures of that design would keep
 * their old cells.
 */
class EquipmentLayoutGoldenTest {
    private static final Path TABLE = Path.of("src/test/resources/compat/layouts/layouts.txt");
    /**
     * A line's last column, the layout revision ({@link ShapeRasterizer#layoutRevision}), written only where it is not 1:
     * a line without it reads 1, the revision of every layout when revisions were declared, so the table recorded before
     * them stands as it was.
     */
    private static final String REVISION = " | revision ";

    @Test void gasTurbinePackagesHaveTheirOwnFuelShaftAndOptionalWaterConnections() {
        for (double model : UnitDesign.of(Kind.GAS_TURBINE).sizes()) {
            for (var heading : Heading.values()) {
                for (int route : List.of(TurbineExhaustLayout.PACKAGE_STACK, TurbineExhaustLayout.PACKAGE_RECOVERY)) {
                    var turbine = EquipmentShape.unit(Kind.GAS_TURBINE, model, route, heading, 0);
                    boolean recovery = TurbineExhaustLayout.recoveryPackage(turbine);
                    var roles = turbine.nozzles().stream().map(EquipmentShape.Nozzle::role).collect(java.util.stream.Collectors.toSet());
                    assertEquals(recovery ? Set.of(Role.FUEL, Role.FEEDWATER, Role.STEAM) : Set.of(Role.FUEL), roles);
                    assertEquals(1, ShapeRasterizer.shafts(turbine).size());
                    assertEquals(recovery ? 2 : 1, ShapeRasterizer.fluidCells(turbine).size());
                }
            }
        }
    }

    @Test
    void pairedStationsFitTheGridWithoutMovingNozzlesOrBlockingPlantConnections() {
        var design = UnitDesign.of(Kind.EXCHANGER);
        for (var type : ExchangerType.CATALOG)
            for (var heading : Heading.values())
                for (double diameter : design.sizes())
                    for (int length : new int[]{design.minLength(diameter), design.maxLength(diameter)})
                        for (int height : new int[]{design.minSupport(diameter, length), design.maxSupport()}) {
                            var legacy = EquipmentShape.unit(Kind.EXCHANGER, diameter, length, heading, height).withExchangerType(type);
                            for (var side : List.of(ExchangerBypass.TUBE_PAIRED, ExchangerBypass.SHELL_PAIRED))
                                assertPairedStation(legacy, side);
                        }
    }

    private static void assertPairedStation(EquipmentShape original, ExchangerBypass side) {
        var shape = original.withExchangerBypass(side);
        var label = shape.toString();
        var route = ExchangerBypassRoute.of(shape);
        var layout = ShapeRasterizer.layout(shape);
        var ports = ShapeRasterizer.ports(shape);
        assertEquals(ShapeRasterizer.ports(original), ports, label);
        var reserved = route.reservedCells();
        var plant = route.externalPipeCells(shape);
        assertEquals(reserved.size(), new HashSet<>(reserved).size(), label);
        assertEquals(4, new HashSet<>(plant).size(), label);
        assertTrue(Collections.disjoint(reserved, plant), label);
        for (var cells : List.of(reserved, plant)) {
            assertTrue(Collections.disjoint(layout.shell(), cells), label);
            assertTrue(Collections.disjoint(layout.interior(), cells), label);
            assertTrue(cells.stream().allMatch(cell -> cell.y() >= 0), label);
        }
        var byCell = new HashMap<Cell, Pipe>();
        for (var pipe : route.pipes()) byCell.put(pipe.cell(), pipe);
        assertEquals(2, Integer.bitCount(byCell.get(route.feed()).joints()), label);
        assertEquals(2, Integer.bitCount(byCell.get(route.product()).joints()), label);
        assertEquals(3, Integer.bitCount(byCell.get(route.split()).joints()), label);
        assertEquals(3, Integer.bitCount(byCell.get(route.mixer()).joints()), label);
        for (var valve : List.of(byCell.get(route.valve()), byCell.get(route.exchangerValve()))) {
            assertEquals(0, valve.cell().y(), label);
            assertNotEquals(Face.UP, valve.facing(), label);
            assertNotEquals(Face.DOWN, valve.facing(), label);
            assertEquals(valve.facing().bit() | valve.facing().opposite().bit(), valve.joints(), label);
            assertTrue(byCell.containsKey(valve.facing().from(valve.cell())), label);
            assertTrue(byCell.containsKey(valve.facing().opposite().from(valve.cell())), label);
        }

        // The only open joints belong to the two fitted nozzle tie-ins and the two station flanges.
        var external = new HashSet<Cell>();
        for (var pipe : route.pipes()) {
            for (var face : Face.values()) {
                if ((pipe.joints() & face.bit()) == 0) continue;
                var neighbour = face.from(pipe.cell());
                if (byCell.containsKey(neighbour))
                    assertNotEquals(0, byCell.get(neighbour).joints() & face.opposite().bit(), label);
                else
                    external.add(neighbour);
            }
        }
        var expected = new HashSet<>(plant.subList(0, 2));
        var od = route.nozzleOutside(shape);
        for (var port : ports) {
            var role = shape.nozzles().get(port.nozzle()).role();
            boolean fitted = side.tube() ? role == EquipmentShape.Role.TUBE_INLET || role == EquipmentShape.Role.TUBE_OUTLET
                    : role == EquipmentShape.Role.SHELL_INLET || role == EquipmentShape.Role.SHELL_OUTLET;
            if (fitted) {
                var at = NozzlePorts.front(port);
                assertTrue(byCell.containsKey(at), label);
                expected.add(port.cell());
                assertTrue(od[port.nozzle()] > 0, label);
            } else {
                assertTrue(plant.contains(NozzlePorts.front(port)), label);
                assertEquals(0, od[port.nozzle()], label);
            }
        }
        assertEquals(expected, external, label);
    }

    @Test
    void northFacingReferenceStationsMatchTheApprovedPlantPipeCells() {
        var standard = EquipmentShape.unit(Kind.EXCHANGER, 1.5, 9, Heading.NORTH, 2);
        var crossflow = standard.withExchangerType(ExchangerType.CROSSFLOW);
        var tubeStation = ExchangerBypassRoute.of(standard.withExchangerBypass(ExchangerBypass.TUBE_PAIRED));
        var shellStation = ExchangerBypassRoute.of(standard.withExchangerBypass(ExchangerBypass.SHELL_PAIRED));
        var crossflowStation = ExchangerBypassRoute.of(crossflow.withExchangerBypass(ExchangerBypass.SHELL_PAIRED));
        assertEquals(List.of(new Cell(4, 0, -1), new Cell(4, 0, 8), new Cell(3, 0, 1), new Cell(4, 0, 4)),
                stationCells(tubeStation));
        assertEquals(List.of(new Cell(-3, 0, 11), new Cell(-3, 0, 1), new Cell(-2, 0, 9), new Cell(-3, 0, 6)),
                stationCells(shellStation));
        assertEquals(List.of(new Cell(-3, 0, 8), new Cell(-3, 0, -1), new Cell(-2, 0, 6), new Cell(-3, 0, 3)),
                stationCells(crossflowStation));
    }

    @Test
    void foldedStationEnvelopesScaleWithTubeLength() {
        int[] lengths = {3, 5, 9, 12};
        int[] spans = {2, 3, 5, 7};
        for (int i = 0; i < lengths.length; i++) {
            var standard = EquipmentShape.unit(Kind.EXCHANGER, .75, lengths[i], Heading.NORTH, 2);
            var crossflow = standard.withExchangerType(ExchangerType.CROSSFLOW);
            var tubeStation = ExchangerBypassRoute.of(standard.withExchangerBypass(ExchangerBypass.TUBE_PAIRED));
            var crossflowStation = ExchangerBypassRoute.of(crossflow.withExchangerBypass(ExchangerBypass.SHELL_PAIRED));
            assertStationSpan(tubeStation, spans[i]);
            assertStationSpan(crossflowStation, spans[i]);
            int returnSupportRow = tubeStation.split().z() + spans[i] / 2;
            assertFalse(tubeStation.supports().isEmpty());
            assertTrue(tubeStation.supports().stream().allMatch(cell -> cell.z() == returnSupportRow));
        }
        var shortStandard = EquipmentShape.unit(Kind.EXCHANGER, .75, 3, Heading.NORTH, 2)
                .withExchangerBypass(ExchangerBypass.SHELL_PAIRED);
        assertStationSpan(ExchangerBypassRoute.of(shortStandard), 2);
    }

    private static void assertStationSpan(ExchangerBypassRoute route, int span) {
        assertEquals(span, Math.abs(route.split().z() - route.mixer().z()));
        assertEquals(span + 2, Math.abs(route.feed().z() - route.product().z()));
        assertEquals(span + 4, Math.abs(route.feedFace().from(route.feed()).z() - route.productFace().from(route.product()).z()));
    }

    private static List<Cell> stationCells(ExchangerBypassRoute route) {
        return List.of(route.feedFace().from(route.feed()), route.productFace().from(route.product()),
                route.exchangerValve(), route.valve());
    }

    @Test
    void minimumBypassPreviewConnectsTheValveToBothPipeFacesAtBothDetailLevels() {
        var shape = EquipmentShape.unit(Kind.EXCHANGER, .75, 3, Heading.NORTH, 2);
        for (var side : List.of(ExchangerBypass.TUBE_PAIRED, ExchangerBypass.SHELL_PAIRED)) {
            var route = ExchangerBypassRoute.of(shape.withExchangerBypass(side));
            var valve = route.valve();
            for (var detail : RenderDetail.values()) {
                var preview = route.preview(detail);
                for (var adjacent : List.of(route.valveInlet(), route.valveOutlet())) {
                    int axis = valve.x() != adjacent.x() ? 0 : 2;
                    double centre = (axis == 0 ? valve.x() : valve.z()) + .5;
                    double direction = (axis == 0 ? adjacent.x() : adjacent.z()) > centre ? 1 : -1;
                    double joint = centre + direction * .5;
                    assertTrue(preview.stream().filter(polygon -> polygon.material() == Mesh.Material.OPENING)
                            .anyMatch(polygon -> crossesValveFlangeSeam(polygon, axis, joint, direction)),
                            side + " " + detail + " " + adjacent);
                }
            }
        }
    }

    private static boolean crossesValveFlangeSeam(Mesh.Polygon polygon, int axis, double joint, double direction) {
        boolean atJoint = false;
        boolean insideValve = false;
        var positions = polygon.positions();
        for (int vertex = axis; vertex < positions.length; vertex += 3) {
            double distanceIn = (joint - positions[vertex]) * direction;
            if (distanceIn < -1e-8 || distanceIn > PipeSizes.FLANGE_SEAM) return false;
            atJoint |= Math.abs(distanceIn) < 1e-8;
            insideValve |= distanceIn > 1e-8;
        }
        return atJoint && insideValve;
    }

    /** Each kind at its smallest, middle and largest size, facing north. */
    static List<EquipmentShape> shapes() {
        var shapes = new ArrayList<EquipmentShape>();
        for (var orientation : List.of(Orientation.VERTICAL, Orientation.HORIZONTAL))
            for (double diameter : sizes(EquipmentShape.minDiameter(Kind.DRUM, orientation), EquipmentShape.MAX_DIAMETER)) {
                double length = Math.min(EquipmentShape.MAX_TANGENT_LENGTH, Math.rint(2 * diameter));
                shapes.add(EquipmentShape.drum(diameter, length, orientation, Heading.NORTH, EquipmentShape.defaultSupport(diameter, orientation)));
            }
        for (double diameter : sizes(EquipmentShape.MIN_DIAMETER, EquipmentShape.MAX_COLUMN_DIAMETER))
            shapes.add(EquipmentShape.column(diameter, ColumnTrays.simple(20, 10), Heading.NORTH, EquipmentShape.minimumSkirt(diameter)));
        // The low-feed tower consolidates its two lowest manway landings without moving a process port.
        shapes.add(EquipmentShape.column(7.5, ColumnTrays.simple(40, 37), Heading.NORTH, 4));
        for (var kind : Kind.values()) {
            if (!kind.designed()) continue;
            if (kind == Kind.AIR_COOLER) {
                // Air cooler bays (batch 2026-11-15-equipment-visual-design, AIR_COOLER_BAY_PLAN.md): the three the table
                // held before their range grew to 6 by 12 m (their layouts stand), then the largest, the longest
                // single-bundle and the widest short bay.
                for (double[] bay : new double[][]{{1.5, 3}, {2.5, 4}, {3, 4}, {6, 12}, {3, 12}, {6, 6}})
                    shapes.add(EquipmentShape.designed(kind, bay[0], bay[1], Heading.NORTH, ProcessUnit.defaultSupport(kind, bay[0], bay[1]), ProcessUnit.Bank.ONE, 0));
                continue;
            }
            double low = UnitDesign.of(kind).minSize(), high = UnitDesign.of(kind).maxSize();
            for (double diameter : new double[]{low, UnitDesign.of(kind).snap((low + high) / 2), high}) {
                int length = UnitDesign.of(kind).defaultLength(diameter);
                shapes.add(EquipmentShape.designed(kind, diameter, length, Heading.NORTH, ProcessUnit.defaultSupport(kind, diameter, length), ProcessUnit.Bank.ONE, 0));
            }
        }
        for (double diameter : new double[]{.75, 1.5, 2.5}) {
            int length = UnitDesign.of(Kind.EXCHANGER).defaultLength(diameter);
            shapes.add(EquipmentShape.unit(Kind.EXCHANGER, diameter, length, Heading.NORTH, ProcessUnit.defaultSupport(Kind.EXCHANGER, diameter, length))
                    .withExchangerType(ExchangerType.CROSSFLOW));
        }
        // A batch still's other layouts (batch 2026-11-09-batch-distiller, W2), at its middle pot: a burner with the
        // tallest column, an electric still without a condenser, and a fired one with the shortest column.
        for (var options : List.of(new BatchStillOptions(BatchStillOptions.Heater.LIQUID, BatchStillOptions.Condenser.BUILT_IN, BatchStillOptions.MAX_STAGES),
                new BatchStillOptions(BatchStillOptions.Heater.ELECTRIC, BatchStillOptions.Condenser.NONE, 0),
                new BatchStillOptions(BatchStillOptions.Heater.SOLID, BatchStillOptions.Condenser.BUILT_IN, BatchStillOptions.MIN_STAGES)))
            shapes.add(EquipmentShape.unit(Kind.BATCH_STILL, 500, 1, Heading.NORTH, 0).withStill(options));
        // A two-stage liquid ring (batch 2026-11-10-vacuum-pump): its smallest and largest two-stage models.
        for (double model : new double[]{1, 3}) shapes.add(EquipmentShape.unit(Kind.LIQUID_RING_PUMP, model, 2, Heading.NORTH, 0));
        // A plunger pump's second model (batch 2026-11-15-supercritical-fluids, S8): the loop above takes 1, 3 and 4.
        shapes.add(EquipmentShape.unit(Kind.PLUNGER_PUMP, 2, 1, Heading.NORTH, 0));
        // A multistage pump's BB5 barrel (WP7 step 2 of batch 2026-11-27-port-lines-and-desalter-unit): the smallest bore at two
        // stages, the hydrotreater's charge at nine, the largest at ten.
        shapes.addAll(ProcessUnitTest.barrels(2));
        // The 50 mm OH2 with its shaft at 0.5 m on a thin foundation (batch 2026-12-01-equipment-visual-refinements, owner
        // "A: only the 50 mm OH2 drops"): its lowest head and the highest head step that still drops.
        for (double head : new double[]{5, 80})
            shapes.add(EquipmentShape.unit(Kind.PUMP, .05, 1, Heading.NORTH, 0).withDuty(MachineDuty.pump(com.wormzjl.icheme.science.equipment.design.UnitRatings.pumpFlow(.05), head, 2)));
        // The 65, 80 and 125 mm discharges (batch 2026-12-04-test-world-pump-control, owner P2 and D2) and the 100 and 150 mm round them, at
        // their rated flow and 100 m, and the 65 mm at its lowest head, on the deep baseplate (only the 50 mm drops onto the
        // thin foundation).
        for (double d : new double[]{.065, .08, .1, .125, .15})
            shapes.add(EquipmentShape.unit(Kind.PUMP, d, 1, Heading.NORTH, 0));
        shapes.add(EquipmentShape.unit(Kind.PUMP, .065, 1, Heading.NORTH, 0).withDuty(MachineDuty.pump(com.wormzjl.icheme.science.equipment.design.UnitRatings.pumpFlow(.065), 5, 2)));
        // A desalter's default size and one long enough for its second transformer (batch 2026-11-16-solute-reaction-system, WP6).
        for (int length : new int[]{16, 24}) shapes.add(EquipmentShape.unit(Kind.DESALTER, 3.5, length, Heading.NORTH, 0));
        var turbineDesign = UnitDesign.of(Kind.GAS_TURBINE);
        for (double model : new double[]{turbineDesign.minSize(), turbineDesign.maxSize()})
            shapes.add(EquipmentShape.unit(Kind.GAS_TURBINE, model, TurbineExhaustLayout.PACKAGE_RECOVERY, Heading.NORTH, 0));
        // Steam turbines above one casing (owner P12): HP to vacuum at 300 MW (HP, MP, double-flow LP), HP to the MP header at
        // 150 MW (HP, MP), MP to vacuum at 80 MW (MP, LP), VHP into the LP header at 60 MW (HP, MP).
        for (var duty : List.of(MachineDuty.turbine(300000, MachineDuty.Steam.HP, 10), MachineDuty.turbine(150000, MachineDuty.Steam.HP, 1000),
                MachineDuty.turbine(80000, MachineDuty.Steam.MP, 10), MachineDuty.turbine(63000, MachineDuty.Steam.VHP, 450),
                // The LP class above one casing (batch 2026-11-15-equipment-visual-design, W6): a single and a double flow.
                MachineDuty.turbine(63000, MachineDuty.Steam.LP, 10), MachineDuty.turbine(150000, MachineDuty.Steam.LP, 10)))
            shapes.add(EquipmentShape.unit(Kind.STEAM_TURBINE, 3, 1, Heading.NORTH, 0).withDuty(duty));
        // The generators the table held before their range grew to 400 MW: their layouts stand.
        for (double kilowatts : new double[]{10000, 20000}) {
            int length = UnitDesign.of(Kind.GENERATOR).defaultLength(kilowatts);
            shapes.add(EquipmentShape.designed(Kind.GENERATOR, kilowatts, length, Heading.NORTH, ProcessUnit.defaultSupport(Kind.GENERATOR, kilowatts, length), ProcessUnit.Bank.ONE, 0));
        }
        // The service's and the heater's variants (batch 2026-12-09-boiler-revision, final review item 11): a steam kettle at its
        // smallest and largest, a liquid fuel and an electric boiler at one size. Their lines name the service and the heater
        // (the printing drops them only at a reboiler's and a grate's defaults).
        var kettle = UnitDesign.of(Kind.KETTLE);
        var steam = EquipmentShape.Service.STEAM_GENERATOR;
        for (double shell : new double[]{kettle.minSize(steam), kettle.maxSize()}) {
            int length = kettle.defaultLength(shell, steam);
            shapes.add(EquipmentShape.unit(Kind.KETTLE, shell, length, Heading.NORTH, kettle.defaultSupport(shell, length)).withService(steam));
        }
        var boiler = UnitDesign.of(Kind.SHELL_BOILER);
        double size = boiler.snap((boiler.minSize() + boiler.maxSize()) / 2);
        for (var heater : List.of(EquipmentShape.BoilerHeater.FUEL, EquipmentShape.BoilerHeater.ELECTRIC))
            shapes.add(EquipmentShape.unit(Kind.SHELL_BOILER, size, boiler.defaultLength(size), Heading.NORTH, 0).withBoilerHeater(heater));
        // The liquid fuel boiler at its largest (batch 2026-12-10-test-world-utilities, D12): its fuel pipe block out of the head
        // ring's cells.
        shapes.add(EquipmentShape.unit(Kind.SHELL_BOILER, boiler.maxSize(), boiler.defaultLength(boiler.maxSize()), Heading.NORTH, 0)
                .withBoilerHeater(EquipmentShape.BoilerHeater.FUEL));
        // Shape fields 21 (batch 2026-12-12-reactor-shape-fields, W1.8): a 3 m trickle bed of three stated zones whose top
        // distributor only redistributes.
        int skirt = UnitDesign.of(Kind.TRICKLE_BED_REACTOR).defaultSupport(3, 3);
        shapes.add(EquipmentShape.unit(Kind.TRICKLE_BED_REACTOR, 3, 3, Heading.NORTH, skirt).withZones(List.of(3.5, 4.5, 6.0)).withQuench(0b110));
        // The pilot sizes (plan T11, PilotReactorLook; the owner approved the look on its renders, 2026-12-12), each at its
        // default bed count and support.
        for (double d : TrickleBedReactorDesign.PILOT_SIZES) {
            int beds = UnitDesign.of(Kind.TRICKLE_BED_REACTOR).defaultLength(d);
            shapes.add(EquipmentShape.unit(Kind.TRICKLE_BED_REACTOR, d, beds, Heading.NORTH, ProcessUnit.defaultSupport(Kind.TRICKLE_BED_REACTOR, d, beds)));
        }
        return shapes;
    }

    private static double[] sizes(double low, double high) {
        return new double[]{low, Math.rint((low + high)) / 2, high};
    }

    /** One table line: the shape, then what its layout places. */
    static String line(EquipmentShape shape) {
        var layout = ShapeRasterizer.layout(shape);
        // Shape fields 13: a carbon steel shape prints as it did before the material (which places no cell).
        // Shape fields 14: a shape without a demister prints as it did before the field (a pad places no cell).
        // Shape fields 19: a shape without an operating pressure prints as it did before the field (it places no cell).
        // Shape fields 20: a reboiler kettle (every shape without a steam service) prints as it did before the field.
        // Shape fields 21: a shape with no stated zones, thermowells or quench mask prints as it did before them, each stripped on its own.
        var printed = shape.toString().replace(", quenchMask=7]", "]").replace(", thermowells=[]]", "]").replace(", zoneHeights=[]]", "]").replace(", boilerHeater=SOLID]", "]").replace(", service=REBOILER]", "]").replace(", feedRate=0.0, washRatio=0.0]", "]").replace(", operatingPressure=0.0]", "]").replace(", exchangerBypass=LEGACY]", "]").replace(", demister=false]", "]")
                .replace(", material=CARBON_STEEL]", "]").replace(", baseSpeed=0.0]","]");
        // Shape fields 11: a shape with the default still options prints as it did before they existed.
        if (shape.still().equals(BatchStillOptions.DEFAULT)) printed = printed.replace(", still=" + BatchStillOptions.DEFAULT + "]", "]");
        if (shape.exchangerType() == ExchangerType.STANDARD) printed = printed.replace(", exchangerType=STANDARD]", "]").replaceAll(", exchangers=Exchangers\\[condenser=STANDARD, trim=STANDARD, coolers=\\[[A-Z, ]*\\]\\]", "");
        var b = new StringBuilder(printed).append(" | box ").append(shape.sizeX()).append(' ').append(shape.sizeY()).append(' ').append(shape.sizeZ())
                .append(" | shell ").append(layout.shell().size()).append(" interior ").append(layout.interior().size())
                .append(" | stamp ").append(Long.toHexString(ShapeRasterizer.legacyStamp(shape))).append(" | pipes");
        for (var nozzle : ShapeRasterizer.ports(shape))
            b.append(' ').append(nozzle.cell().x() + nozzle.dx()).append(',').append(nozzle.cell().y() + nozzle.dy()).append(',').append(nozzle.cell().z() + nozzle.dz());
        // An electric machine's or fan unit's terminal box, its FE port (W5): an existing cell, recorded where there is one.
        var terminal = ShapeRasterizer.terminal(shape);
        if (terminal != null) b.append(" | terminal ").append(terminal.x()).append(',').append(terminal.y()).append(',').append(terminal.z());
        int revision = ShapeRasterizer.layoutRevision(shape);
        if (revision != 1) b.append(REVISION).append(revision);
        return b.toString();
    }

    /** The shape a table line records: the line before its box. */
    static String shapeOf(String line) {
        int at = line.indexOf(" | box ");
        return at < 0 ? line : line.substring(0, at);
    }

    /** A table line's digest of the cells, box and nozzles (its {@code stamp} column); empty where it has none. */
    static String digestOf(String line) {
        int at = line.indexOf(" | stamp "), end = line.indexOf(" | pipes", Math.max(at, 0));
        return at < 0 || end < 0 ? "" : line.substring(at + " | stamp ".length(), end);
    }

    /** A table line's layout revision: 1 where the line names none. */
    static int revisionOf(String line) {
        int at = line.indexOf(REVISION);
        return at < 0 ? 1 : Integer.parseInt(line.substring(at + REVISION.length()).trim());
    }

    /**
     * The recorded shapes whose cells, box or nozzles changed while their layout revision stayed, or whose revision went
     * back: each named with its kind, the revisions and the old and new lines.
     */
    static List<String> unbumped(List<String> recorded, List<EquipmentShape> shapes, List<String> lines) {
        var before = new HashMap<String, String>();
        for (var line : recorded) before.put(shapeOf(line), line);
        var out = new ArrayList<String>();
        for (int k = 0; k < lines.size(); k++) {
            var line = lines.get(k);var old = before.get(shapeOf(line));
            if (old == null) continue;
            int was = revisionOf(old), now = revisionOf(line);
            if (now < was || now == was && !digestOf(old).equals(digestOf(line)))
                out.add(shapes.get(k).kind() + " at layout revision " + now + " (recorded " + was + "):\n- " + old + "\n+ " + line);
        }
        return out;
    }

    /**
     * Every nozzle of every designed kind, at every size and every boiler heater, faces a cell outside its unit's own cells
     * (batch 2026-12-10-test-world-utilities, D12): the pipe block a player joins to it can stand there. A liquid fuel shell
     * boiler from 3.2 m had its fuel pipe block inside its front head ring.
     */
    @Test
    void everyNozzleFacesACellOutsideItsUnit() {
        var inside = new ArrayList<String>();
        for (var kind : Kind.values()) {
            if (!kind.designed()) continue;
            var design = UnitDesign.of(kind);
            for (double size : design.sizes()) {
                int length = design.defaultLength(size);
                var shape = EquipmentShape.designed(kind, size, length, Heading.NORTH, ProcessUnit.defaultSupport(kind, size, length), ProcessUnit.Bank.ONE, 0);
                var variants = new ArrayList<>(List.of(shape));
                if (kind == Kind.SHELL_BOILER)
                    for (var heater : EquipmentShape.BoilerHeater.values()) if (heater != shape.boilerHeater()) variants.add(shape.withBoilerHeater(heater));
                for (var s : variants) {
                    var layout = ShapeRasterizer.layout(s);
                    var cells = new HashSet<Cell>(layout.shell());
                    cells.addAll(layout.interior());
                    for (var port : ShapeRasterizer.ports(s))
                        if (cells.contains(NozzlePorts.front(port)))
                            inside.add(kind + " " + size + " " + s.boilerHeater() + " " + s.nozzles().get(port.nozzle()).role() + " at " + NozzlePorts.front(port));
                }
            }
        }
        assertEquals(List.of(), inside, "nozzles facing their own unit's cells");
    }

    @Test
    void everyLayoutIsTheRecordedOne() throws IOException {
        var shapes = shapes();
        var lines = shapes.stream().map(EquipmentLayoutGoldenTest::line).toList();
        assertEquals(lines.size(), new HashSet<>(lines).size(), "two recorded shapes are one");
        var written = Path.of("build/compat/layouts/layouts.txt");
        if (!Files.exists(TABLE)) {
            Files.createDirectories(written.getParent());Files.write(written, lines, StandardCharsets.UTF_8);
            fail("No layout table: copy " + written.toAbsolutePath() + " to " + TABLE);
        }
        var recorded = Files.readAllLines(TABLE, StandardCharsets.UTF_8).stream().filter(l -> !l.isBlank()).toList();
        if (recorded.equals(lines)) return;
        var unbumped = unbumped(recorded, shapes, lines);
        if (!unbumped.isEmpty()) {
            // No table is offered to copy: with the old revision, every structure of the design placed by the old layout
            // would read as current and keep its old cells.
            Files.deleteIfExists(written);
            fail("Layouts changed while their layout revision did not rise (raise the design's layoutRevision in its Sizes, or "
                    + "ShapeRasterizer.DRUM_LAYOUT_REVISION or COLUMN_LAYOUT_REVISION, so its placed structures refresh; a revision "
                    + "never goes back; then run again for the new table):\n" + String.join("\n", unbumped.subList(0, Math.min(10, unbumped.size()))));
        }
        Files.createDirectories(written.getParent());Files.write(written, lines, StandardCharsets.UTF_8);
        var changes = new ArrayList<String>();
        var before = new LinkedHashSet<>(recorded);var after = new LinkedHashSet<>(lines);
        for (var line : recorded) if (!after.contains(line)) changes.add("- " + line);
        for (var line : lines) if (!before.contains(line)) changes.add("+ " + line);
        fail("Layouts changed (a placed vessel of each refreshes; review the cells and pipes, then copy " + written.toAbsolutePath() + " to " + TABLE + "):\n"
                + String.join("\n", changes.subList(0, Math.min(40, changes.size()))));
    }
}
