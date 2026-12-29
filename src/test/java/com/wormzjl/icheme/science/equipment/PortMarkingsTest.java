package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.ExchangerBypass;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ExchangerBypassRoute.Face;
import com.wormzjl.icheme.science.equipment.PortMarkings.Flow;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer.Cell;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/** Which way a stream passes each nozzle (batch 2026-10-26-multi-machine-framework, plan section 9). */
class PortMarkingsTest {
    @Test
    void aPassThroughUnitsPartnersPairOneInletWithOneOutlet() {
        for (var kind : Kind.values())
            for (var role : Role.values()) {
                var partner = PortMarkings.partner(kind, role);
                if (partner.isEmpty()) continue;
                assertEquals(Optional.of(role), PortMarkings.partner(kind, partner.get()), () -> kind + " " + role);
                assertNotEquals(PortMarkings.flow(kind, role), PortMarkings.flow(kind, partner.get()), () -> kind + " " + role);
                assertNotEquals(Flow.NONE, PortMarkings.flow(kind, role), () -> kind + " " + role);
            }
    }

    @Test
    void theColumnsFeedsAndReturnsComeInAndItsProductsGoOut() {
        for (var role : new Role[]{Role.FEED, Role.REFLUX, Role.RETURN, Role.STEAM, Role.VAPOUR_RETURN})
            assertEquals(Flow.IN, PortMarkings.flow(Kind.COLUMN, role), role::name);
        for (var role : new Role[]{Role.VAPOUR_OUTLET, Role.DRAW, Role.PUMPAROUND_DRAW, Role.BOTTOMS})
            assertEquals(Flow.OUT, PortMarkings.flow(Kind.COLUMN, role), role::name);
    }

    @Test
    void aDrumsSideConnectionsTakeItsFeedATanksNozzlesFillOrDrawAndASpheresServeEitherWay() {
        assertEquals(Flow.IN, PortMarkings.flow(Kind.DRUM, Role.SIDE));
        assertEquals(Flow.OUT, PortMarkings.flow(Kind.DRUM, Role.BOOT_DRAIN));
        assertEquals(Flow.IN, PortMarkings.flow(Kind.TANK, Role.FEED));
        assertEquals(Flow.OUT, PortMarkings.flow(Kind.TANK, Role.LIQUID_OUTLET));
        assertEquals(Flow.NONE, PortMarkings.flow(Kind.TANK, Role.OVERFLOW));
        for (var role : Role.values()) assertEquals(Flow.NONE, PortMarkings.flow(Kind.SPHERE, role));
    }

    /**
     * Every flow-marked nozzle of every kind at three sizes (the layout table's shapes), at its design size and at the
     * largest line: its arrows lie on neck that no solid hides, out to just past the neck's round, and their heads point
     * into the vessel for an inlet and out of it for an outlet. Only a few necks show too little for a band (plan 14.3).
     */
    @Test
    void everyArrowShowsOnItsNeckAndPointsWithTheStream() {
        int marked = 0, drawn = 0;
        var missing = new java.util.ArrayList<String>();
        for (var shape : EquipmentLayoutGoldenTest.shapes()) {
            var nozzles = shape.nozzles();
            for (int k = 0; k < nozzles.size(); k++) {
                var nozzle = nozzles.get(k);
                var flow = PortMarkings.flow(shape.kind(), nozzle.role());
                if (flow == Flow.NONE) continue;
                marked++;
                for (int code : new int[]{0, PipeSizes.code(PipeSizes.MAX_OUTSIDE)}) {
                    var mesh = new Mesh();
                    PortMarkings.band(mesh, shape, k, code, flow);
                    if (mesh.facets().isEmpty()) {
                        if (code == 0) missing.add(shape.kind() + " " + shape.diameter() + " " + nozzle.role());
                        continue;
                    }
                    if (code == 0) drawn++;
                    int axis = nozzle.axis();
                    double[] base = nozzle.base();
                    double od = code == 0 ? nozzle.defaultOd() : PipeSizes.outsideOf(code);
                    var root = ShapeRasterizer.nozzleRoot(shape, k);
                    for (var facet : mesh.facets())
                        for (var p : facet.positions()) {
                            double s = (p[axis] - base[axis]) * nozzle.sign(), off = 0;
                            for (int a = 0; a < 3; a++) if (a != axis) off += (p[a] - base[a]) * (p[a] - base[a]);
                            var q = p.clone();
                            // Probe just outside the local neck radius, including a conical cast reducer.
                            double radius = od / 2;
                            if (root != null) radius = root.radiusAt(s, root.end(nozzle.length(), od), od);
                            for (int a = 0; a < 3; a++) if (a != axis) q[a] = base[a] + (p[a] - base[a]) * (radius + .01) / Math.sqrt(off);
                            assertFalse(ShapeRasterizer.hides(shape, k, code, q), () -> shape + " " + nozzle.role() + " size " + code + " at " + s);
                        }
                    // An arrowhead's two base corners share a station along the neck; its tip lies beyond them, the way it points.
                    int heads = 0;
                    for (var facet : mesh.facets()) {
                        if (facet.positions().size() != 3) continue;
                        double[] s = facet.positions().stream().mapToDouble(p -> (p[axis] - base[axis]) * nozzle.sign()).sorted().toArray();
                        double tip = s[1] - s[0] < 1e-9 ? s[2] : s[0];
                        assertEquals(flow == Flow.IN ? -1 : 1, Math.signum(tip - s[1]), () -> shape + " " + nozzle.role());
                        heads++;
                    }
                    assertTrue(heads > 0, () -> shape + " " + nozzle.role());
                }
            }
        }
        int all = marked, shown = drawn;
        assertTrue(shown >= .98 * all, () -> shown + " of " + all + " flow-marked nozzles carry arrows. Missing: " + missing);
    }

    @Test
    void aPumpKeepsItsArrowsAtEverySize() {
        for (var shape : EquipmentLayoutGoldenTest.shapes()) {
            if (shape.kind() != Kind.PUMP) continue;
            for (int k = 0; k < shape.nozzles().size(); k++) {
                var role = shape.nozzles().get(k).role();
                if (role != Role.SUCTION && role != Role.DISCHARGE) continue;
                var mesh = new Mesh();
                PortMarkings.band(mesh, shape, k, 0, PortMarkings.flow(Kind.PUMP, role));
                assertFalse(mesh.facets().isEmpty(), () -> shape + " " + role);
            }
        }
    }

    @Test
    void anExchangerMovesOnlyTheFittedPassMarkingsOffItsShell() {
        var direct = EquipmentShape.unit(Kind.EXCHANGER, 1.5, 9, Heading.NORTH, 2);
        for (var bypass : List.of(ExchangerBypass.TUBE_PAIRED, ExchangerBypass.SHELL_PAIRED)) {
            var fitted = direct.withExchangerBypass(bypass);
            double retained = 0;
            for (int k = 0; k < fitted.nozzles().size(); k++) {
                var role = fitted.nozzles().get(k).role();
                var selected = ExchangerPlantPorts.fitted(fitted, ExchangerPlantPorts.Id.of(role));
                var original = PortMarkings.nozzlePreview(direct, k, 0);
                var actual = PortMarkings.nozzlePreview(fitted, k, 0);
                assertEquals(selected ? 0 : original.size(), actual.size(), bypass + "/" + role);
                retained += actual.stream().filter(p -> p.material() == Mesh.Material.GUARD)
                        .mapToDouble(PortMarkingsTest::area).sum();
            }
            assertTrue(retained > 0, bypass::name);
            var shell = ShapeRasterizer.layout(fitted).shell();
            double placed = shell.stream().flatMap(at -> PortMarkings.surface(
                    ShapeRasterizer.key(fitted, at.x(), at.y(), at.z())).stream())
                    .filter(p -> p.material() == Mesh.Material.GUARD).mapToDouble(PortMarkingsTest::area).sum();
            assertEquals(retained, placed, 1e-9, bypass::name);
        }
    }

    private static double area(Mesh.Polygon polygon) {
        var v = polygon.positions();
        var total = new double[3];
        for (int i = 0; i < v.length; i += 3) {
            int next = (i + 3) % v.length;
            var cross = Mesh.cross(new double[]{v[i], v[i + 1], v[i + 2]}, new double[]{v[next], v[next + 1], v[next + 2]});
            for (int a = 0; a < 3; a++) total[a] += cross[a];
        }
        return .5 * Math.sqrt(Mesh.dot(total, total));
    }

    @Test
    void stationPreviewArrowsFollowDesignFlowOnBothTerminalLegs() {
        for (var heading : Heading.values())
            for (var type : ExchangerType.CATALOG)
                for (var bypass : List.of(ExchangerBypass.TUBE_PAIRED, ExchangerBypass.SHELL_PAIRED)) {
                    var shape = EquipmentShape.unit(Kind.EXCHANGER, 1.5, 9, heading, 2)
                            .withExchangerType(type).withExchangerBypass(bypass);
                    var route = ExchangerBypassRoute.of(shape);
                    for (var detail : RenderDetail.values()) {
                        var preview = route.preview(detail);
                        var label = heading + "/" + type + "/" + bypass + "/" + detail;
                        assertTerminalArrow(preview, route.feed(), route.feedFace(), -1, label + "/feed");
                        assertTerminalArrow(preview, route.product(), route.productFace(), 1, label + "/product");
                    }
                }
    }

    private static void assertTerminalArrow(List<Mesh.Polygon> preview, Cell cell, Face face, int flow, String label) {
        var heads = preview.stream().filter(p -> p.material() == Mesh.Material.OPENING && p.size() == 3 && PortMarkings.isStencil(p))
                .filter(p -> inCell(p.positions(), cell)).toList();
        assertFalse(heads.isEmpty(), label);
        var normal = LineGeometry.STEPS[face.ordinal()];
        for (var head : heads) {
            var v = head.positions();
            double[] station = new double[3];
            for (int i = 0; i < station.length; i++) {
                station[i] = (v[3 * i] - cell.x() - .5) * normal[0]
                        + (v[3 * i + 1] - cell.y() - .5) * normal[1]
                        + (v[3 * i + 2] - cell.z() - .5) * normal[2];
                assertTrue(station[i] > 0, label);
            }
            Arrays.sort(station);
            double tip = station[1] - station[0] < 1e-9 ? station[2] : station[0];
            assertEquals(flow, Math.signum(tip - station[1]), label);
        }
    }

    private static boolean inCell(double[] v, Cell cell) {
        for (int i = 0; i < v.length; i += 3)
            if (v[i] < cell.x() || v[i] > cell.x() + 1 || v[i + 1] < cell.y() || v[i + 1] > cell.y() + 1
                    || v[i + 2] < cell.z() || v[i + 2] > cell.z() + 1) return false;
        return true;
    }

    @Test
    void anEjectorPassesItsSuctionToItsDischargeAndTakesItsMotiveSteamApart() {
        assertEquals(Optional.of(Role.DISCHARGE), PortMarkings.partner(Kind.EJECTOR, Role.SUCTION));
        assertEquals(Optional.empty(), PortMarkings.partner(Kind.EJECTOR, Role.MOTIVE));
        assertEquals(Flow.IN, PortMarkings.flow(Kind.EJECTOR, Role.MOTIVE));
        // A kettle's tube bundle passes through; its shell holds the boiling liquid and has no shell nozzles.
        assertEquals(Optional.of(Role.TUBE_OUTLET), PortMarkings.partner(Kind.KETTLE, Role.TUBE_INLET));
        assertEquals(Optional.empty(), PortMarkings.partner(Kind.KETTLE, Role.SHELL_INLET));
    }
}
