package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.reactor.ReactorDesign;
import java.util.ArrayList;
import java.util.List;

/**
 * The trickle bed a reactor design builds (batch 2026-12-11-catalyst-trickle-bed, S1.6): the one conversion from a
 * {@link ReactorDesign}, as the player set it up, to the stated fields of its shape (shape fields 21). The sheet's sizing
 * builds a sent design's shape here, the constructor builds its draft's here, and a sent design is checked against it, so
 * the shape and its payload never disagree.
 */
public final class ReactorLayout {
    private ReactorLayout() {
    }

    /** The zones' set heights, m, top first: the shape's stated zones. */
    public static List<Double> zones(ReactorDesign design) {
        var out = new ArrayList<Double>(design.zones().size());
        for (var zone : design.zones()) out.add(zone.heightMetres());
        return List.copyOf(out);
    }

    /** The quench mask: bit {@code i} set when the distributor under zone {@code i + 1} injects, every bit past the last distributor set. */
    public static int quenchMask(ReactorDesign design) {
        int n = design.distributors().size();
        int mask = EquipmentShape.ALL_QUENCH & ~((1 << n) - 1);
        for (int i = 0; i < n; i++) if (design.distributors().get(i).quench()) mask |= 1 << i;
        return mask;
    }

    /**
     * The thermowells' heights, m above the bottom tangent line, in the design's order: each its zone's top less its depth,
     * the zones laid as the shape lays them ({@link TrickleBedReactorDesign.Zones}). No thermowell is the shape's three a bed.
     */
    public static List<Double> thermowells(ReactorDesign design) {
        var zones = TrickleBedReactorDesign.Zones.of(design.diameterMetres(), design.zones().size(), zones(design), List.of(), quenchMask(design));
        var out = new ArrayList<Double>(design.thermowells().size());
        // A point at the last zone's bottom is the bottom tangent line, and one at the first zone's top under the top line: the
        // sums down the zones round by an ulp or so, which must not carry a point past either line.
        for (var well : design.thermowells())
            out.add(Math.min(zones.tangent(), Math.max(0, zones.zoneTop(zones.tangent(), well.zone() + 1) - well.depthMetres())));
        return List.copyOf(out);
    }

    /** The least skirt, m, its zones and quench need ({@link ProcessUnit#minSupport(Kind, double, double, List, int)}). */
    public static int leastSupport(ReactorDesign design) {
        return ProcessUnit.minSupport(Kind.TRICKLE_BED_REACTOR, design.diameterMetres(), design.zones().size(), zones(design), quenchMask(design));
    }

    /**
     * The trickle bed {@code design} builds, heading {@code front} on a skirt {@code support} m high with its effluent
     * turned {@code outlet} quarter turns: its diameter and a bed a zone, the zones, quench mask and thermowells stated.
     * The skirt may be lower than the computed beds' least where the zones allow it. Throws {@link IllegalArgumentException}
     * where the shape refuses it (a diameter that is no size of the kind, a skirt under the zones' least).
     */
    public static EquipmentShape shape(ReactorDesign design, Heading front, int support, int outlet) {
        var kind = Kind.TRICKLE_BED_REACTOR;
        double d = design.diameterMetres();
        int beds = design.zones().size();
        UnitDesign.requireCatalogLength(kind, d, beds);
        int computed = ProcessUnit.minSupport(kind, d, beds);
        return EquipmentShape.designed(kind, d, beds, front, Math.max(support, computed), ProcessUnit.Bank.ONE, outlet)
                .withStated(support, zones(design), quenchMask(design)).withThermowells(thermowells(design));
    }

    /** Whether {@code shape} is the trickle bed {@code design} builds: its diameter, beds, zones, quench mask and thermowells (the skirt, heading, outlet and material are the shape's own). */
    public static boolean builds(ReactorDesign design, EquipmentShape shape) {
        return shape.kind() == Kind.TRICKLE_BED_REACTOR && shape.diameter() == design.diameterMetres() && shape.tangentLength() == design.zones().size()
                && shape.zoneHeights().equals(zones(design)) && shape.quenchMask() == quenchMask(design) && shape.thermowells().equals(thermowells(design));
    }
}
