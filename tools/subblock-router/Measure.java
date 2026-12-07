package com.wormzjl.icheme.science.equipment;

import java.util.*;

/** Measures the prototype router over every equipment gland, every way out of its cell and every next turn. See README.md. */
public final class Measure {
    record Stat(int cells, double degrees, double least, int mitres, int tight, int unfit) {}

    public static void main(String[] args) {
        double od = ConduitGeometry.OUTSIDE;
        totality();
        // Distinct glands: the face the cable's first cell meets the gland on, and the gland's point on it.
        var glands = new LinkedHashMap<String, int[]>();
        var count = new HashMap<String, Integer>();
        for (var heading : EquipmentShape.Heading.values())
            for (var kind : EquipmentShape.Kind.values()) {
                if (!kind.designed()) continue;
                var d = UnitDesign.of(kind);
                for (double size : new double[] {d.minSize(), d.maxSize()}) {
                    EquipmentShape shape;
                    try {
                        int length = d.defaultLength(size);
                        shape = EquipmentShape.designed(kind, size, length, heading, d.defaultSupport(size, length), ProcessUnit.Bank.ONE);
                    } catch (RuntimeException e) {
                        continue;
                    }
                    for (var medium : CableMedium.values()) {
                        var s = SocketGeometry.of(shape, medium);
                        if (s == null) continue;
                        double[] c = {s.x(), s.y(), s.z()};
                        int axis = SubBlockRouter.axis(s.face());
                        int u = (int) Math.clamp(Math.round((c[(axis + 1) % 3] - Math.floor(c[(axis + 1) % 3]) - .5) * 32), -14, 14);
                        int v = (int) Math.clamp(Math.round((c[(axis + 2) % 3] - Math.floor(c[(axis + 2) % 3]) - .5) * 32), -14, 14);
                        String key = (s.face() ^ 1) + " " + u + " " + v;
                        glands.put(key, new int[] {s.face() ^ 1, (u & 31) | (v & 31) << 5});
                        count.merge(key, 1, Integer::sum);
                    }
                }
            }
        int total = count.values().stream().mapToInt(Integer::intValue).sum();
        System.out.println(total + " glands, " + glands.size() + " distinct (face, point)");
        var router = new SubBlockRouter(od);
        String[] names = {"centred joints (main)", "carry rule (branch)", "solved"};
        var sums = new double[3][8];
        long worstLookups = 0, runs = 0;
        var free = new double[4];
        long[] cause = new long[2];
        long reverseCost = 0, reversePoints = 0;
        int near = 0;
        for (var g : glands.entrySet()) {
            int p = g.getValue()[1];
            if (Math.max(Math.abs(SubBlockRouter.signed(p)), Math.abs(SubBlockRouter.signed(p >> 5))) == 14) near += count.get(g.getKey());
        }
        System.out.println(near + " glands 14 steps from their face centre");
        double boxGap = 0;
        int boxDiffer = 0;
        for (var g : glands.entrySet()) {
            int weight = count.get(g.getKey()), face = g.getValue()[0], first = g.getValue()[1];
            for (int a = 0; a < 6; a++) {
                if (a == face) continue;
                for (int b = 0; b < 6; b++) {
                    if (b == (a ^ 1)) continue;
                    // Three cells: the gland's, one that turns or runs on, one that runs straight on to a centred joint.
                    int[] in = {face, a ^ 1, b ^ 1}, out = {a, b, b};
                    long before = router.lookups;
                    var solved = router.solve(in, out, first, 0);
                    worstLookups = Math.max(worstLookups, router.lookups - before);
                    double boxed = router.total;
                    if ("true".equals(System.getProperty("full"))) {
                        router.box = false;
                        router.solve(in, out, first, 0);
                        router.box = true;
                        if (router.total < boxed - 1e-9) {
                            boxDiffer += weight;
                            boxGap = Math.max(boxGap, boxed - router.total);
                        }
                    }
                    int[][] forms = {new int[2], ConduitGeometry.carried(in, out, first, 0), solved};
                    for (int f = 0; f < 3; f++) {
                        var s = stat(in, out, first, 0, forms[f], od);
                        sums[f][0] += weight * s.degrees();
                        sums[f][1] += weight * s.mitres();
                        sums[f][2] += weight * s.tight();
                        sums[f][3] += weight * s.unfit();
                        sums[f][4] = sums[f][4] == 0 ? s.least() : Math.min(sums[f][4], s.least());
                        sums[f][5] += weight * router.evaluate(in, out, first, 0, forms[f]);
                        sums[f][6] += weight * (s.degrees() > 181 ? 1 : 0);
                        sums[f][7] += weight * (s.least() < SubBlockRouter.standard(od) - 1e-6 ? 1 : 0);
                    }
                    // The same run with a far end that takes the cable at any point of its face.
                    var open = router.solve(new int[] {face, a ^ 1, b ^ 1, b ^ 1}, new int[] {a, b, b, -1}, first, 0);
                    for (int i = 0; i < 3; i++) {
                        var c = SubBlockRouter.cell(in[i], i == 0 ? first : open[i - 1], out[i], open[i], od, 0, 0);
                        free[0] += weight * c.degrees();
                        if (c.degrees() > 0 && c.radius() < SubBlockRouter.standard(od) - 1e-6) free[1] += weight;
                        if (c.mitre()) {
                            free[2] += weight;
                            cause[i == 0 ? 0 : 1] += weight;
                        }
                        if (c.degrees() > 0) free[3] = free[3] == 0 ? c.radius() : Math.min(free[3], c.radius());
                    }
                    // The same run laid from its other end: the same cost, the same points in reverse.
                    int[] rin = {b, b, a}, rout = {b ^ 1, a ^ 1, face};
                    var back = router.solve(rin, rout, 0, first);
                    if (Math.abs(router.total - boxed) > 1e-9) reverseCost += weight;
                    else if (back[0] != solved[1] || back[1] != solved[0]) reversePoints += weight;
                    runs += weight;
                }
            }
        }
        System.out.println(runs + " runs (gland x way out x next turn), cable " + od + " m, standard radius " + SubBlockRouter.standard(od));
        System.out.println("form | mean degrees | runs with a bend under the standard radius | cells under it | cells no bend fits (mitre) | cells ConduitBend does not fit | least radius | mean cost");
        for (int f = 0; f < 3; f++)
            System.out.printf(Locale.ROOT, "%s | %.1f | %.0f | %.0f | %.0f | %.0f | %.3f | %.3f%n", names[f], sums[f][0] / runs, sums[f][7], sums[f][2], sums[f][1],
                    sums[f][3], sums[f][4], sums[f][5] / runs);
        System.out.printf(Locale.ROOT, "solved, far end free | %.1f | cells under the standard radius %.0f | mitre %.0f | least radius %.3f%n", free[0] / runs, free[1], free[2], free[3]);
        System.out.println("far end free, ball corners: in the gland's block " + cause[0] + ", later " + cause[1]);
        System.out.println("laid from the other end: another cost in " + reverseCost + " runs, the same cost and other points in " + reversePoints);
        System.out.println("search: " + router.connects + " connector solutions kept; most cost lookups in one run " + worstLookups
                + ("true".equals(System.getProperty("full")) ? "; every-point search cheaper in " + boxDiffer + " runs, by at most " + boxGap : ""));
        corridors(router, glands, count);
    }

    static Stat stat(int[] in, int[] out, int first, int last, int[] between, double od) {
        double degrees = 0, least = 9;
        int mitres = 0, tight = 0, unfit = 0;
        for (int i = 0; i < in.length; i++) {
            int pin = i == 0 ? first : between[i - 1], pout = i == in.length - 1 ? last : between[i];
            var c = SubBlockRouter.cell(in[i], pin, out[i], pout, od, 0, 0);
            degrees += c.degrees();
            if (c.degrees() > 1e-6) {
                least = Math.min(least, c.radius());
                if (c.mitre()) mitres++;
                if (c.radius() < SubBlockRouter.standard(od) - 1e-6) tight++;
            }
            if ((pin != 0 || pout != 0) && ConduitBend.fit(1 << in[i] | 1 << out[i],
                    LineGeometry.Key.offsets(in[i], SubBlockRouter.signed(pin), SubBlockRouter.signed(pin >> 5))
                            | LineGeometry.Key.offsets(out[i], SubBlockRouter.signed(pout), SubBlockRouter.signed(pout >> 5)), od) == null) unfit++;
        }
        return new Stat(in.length, degrees, least, mitres, tight, unfit);
    }

    /** Every pair of face poses of one block, by line size: how many have no bend of the least radius. */
    static void totality() {
        System.out.println("one block, every pair of points (29 x 29 on each face): pairs | no solution | corner tighter than the least radius | under the standard radius");
        for (double od : new double[] {.125, .25, .375, .5}) {
            long pairs = 0, none = 0, mitre = 0, tight = 0;
            for (int du = 0; du <= 28; du++)
                for (int dv = 0; dv <= 28; dv++) {
                    var c = SubBlockRouter.connect(new double[] {0, .5, .5}, new double[] {1, 0, 0}, new double[] {1, .5 + du / 32.0, .5 + dv / 32.0},
                            new double[] {1, 0, 0}, od, 0, 0);
                    long weight = (29 - du) * (29 - dv) * (du == 0 ? 1 : 2) * (dv == 0 ? 1 : 2);
                    pairs += weight;
                    if (c == null) none += weight;
                    else if (c.mitre()) mitre += weight;
                    else if (c.degrees() > 1e-6 && c.radius() < SubBlockRouter.standard(od) - 1e-6) tight += weight;
                }
            long straight = pairs, sn = none, sm = mitre, st = tight;
            pairs = none = mitre = tight = 0;
            for (int toward = -14; toward <= 14; toward++)
                for (int along = -14; along <= 14; along++)
                    for (int across = 0; across <= 28; across++) {
                        var c = SubBlockRouter.connect(new double[] {0, .5 + toward / 32.0, .5}, new double[] {1, 0, 0},
                                new double[] {.5 + along / 32.0, 1, .5 + across / 32.0}, new double[] {0, 1, 0}, od, 0, 0);
                        long weight = (29 - across) * (across == 0 ? 1 : 2);
                        pairs += weight;
                        if (c == null) none += weight;
                        else if (c.mitre()) mitre += weight;
                        else if (c.radius() < SubBlockRouter.standard(od) - 1e-6) tight += weight;
                    }
            System.out.printf(Locale.ROOT, "od %.3f straight-through: %d | %d | %d | %d; turn: %d | %d | %d | %d%n", od, straight, sn, sm, st, pairs, none, mitre, tight);
        }
    }

    /** Corridors of the same block cost (one turn down and one turn sideways, in either order): how far their solved costs lie apart. */
    static void corridors(SubBlockRouter router, Map<String, int[]> glands, Map<String, Integer> count) {
        int cases = 0, differ = 0;
        double worst = 0, sum = 0;
        for (var g : glands.entrySet()) {
            int face = g.getValue()[0], first = g.getValue()[1];
            if (face < 2) continue;
            int ahead = face ^ 1;
            for (int side = 2; side < 6; side++) {
                if (side == face || side == ahead) continue;
                for (int run = 1; run <= 3; run++) {
                    // The gland's cell, then `run` cells sideways and one down, in either order; the end runs on sideways or down, centred.
                    double[] totals = new double[2];
                    for (int order = 0; order < 2; order++) {
                        var in = new ArrayList<Integer>();
                        var out = new ArrayList<Integer>();
                        int a = order == 0 ? 0 : side, b = order == 0 ? side : 0;
                        int legA = order == 0 ? 1 : run, legB = order == 0 ? run : 1;
                        in.add(face);
                        out.add(a);
                        for (int k = 1; k < legA; k++) { in.add(a ^ 1); out.add(a); }
                        in.add(a ^ 1);
                        out.add(b);
                        for (int k = 1; k <= legB; k++) { in.add(b ^ 1); out.add(b); }
                        router.solve(in.stream().mapToInt(Integer::intValue).toArray(), out.stream().mapToInt(Integer::intValue).toArray(), first, 0);
                        totals[order] = router.total;
                    }
                    int weight = count.get(g.getKey());
                    cases += weight;
                    double gap = Math.abs(totals[0] - totals[1]);
                    if (gap > 1e-6) differ += weight;
                    worst = Math.max(worst, gap);
                    sum += weight * gap;
                }
            }
        }
        System.out.printf(Locale.ROOT, "corridors of equal block cost (down first or sideways first): %d cases, %d differ in solved cost, mean gap %.3f, worst %.3f%n", cases,
                differ, sum / Math.max(1, cases), worst);
    }
}
