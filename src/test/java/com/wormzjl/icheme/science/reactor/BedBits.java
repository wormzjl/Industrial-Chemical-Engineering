package com.wormzjl.icheme.science.reactor;

import java.util.Arrays;

/**
 * Hashes of a solve's and a cycle's numbers by their bits (K3, the column form of 2026-12-12): equal only where every number is
 * bit-equal, printed as {@code BITS} lines so that a change that only moves code shows it moved no result.
 */
final class BedBits {
    private BedBits() {
    }

    static int of(BedStream s) {
        return 31 * (31 * Arrays.hashCode(s.moles()) + Arrays.deepHashCode(s.tags())) + Double.hashCode(s.enthalpy());
    }

    static int of(BedSolve.Solved solved) {
        var r = solved.readings();
        int h = Arrays.hashCode(new double[]{r.sulfur(), r.nitrogen(), r.metals(), r.nickel(), r.vanadium(), r.asphaltenes(), r.pressureDrop()});
        for (var z : solved.table().zones()) {
            h = 31 * h + Arrays.hashCode(new double[]{z.inletKelvin(), z.halfKelvin(), z.outletKelvin(), z.meanKelvin(), z.heatPerKilogram(), z.pressureDrop(), z.wetting()});
            h = 31 * h + Arrays.hashCode(z.wellKelvin());
            h = 31 * h + Arrays.hashCode(z.depositPerKilogram());
        }
        for (var p : solved.passes()) h = 31 * h + Arrays.hashCode(p.removed());
        return h;
    }

    static int of(BedLife.Row row) {
        var r = row.readings();
        return Arrays.hashCode(new double[]{row.hours(), r.sulfur(), r.nitrogen(), r.metals(), r.nickel(), r.vanadium(), r.asphaltenes(), r.pressureDrop(),
                row.meanSiteActivity(), row.metalAverage(), row.metalTopZone(), row.cokeAverage(), row.mouthPoreTopZone()});
    }
}
