package com.wormzjl.icheme.science.solute;

import com.wormzjl.icheme.science.math.DeterministicMath;

/**
 * The salt law at entry (batch 2026-11-16-solute-reaction-system, WP6 P3b; plan 8.1, the owner's form of 2026-11-18): crude
 * carries its salt as fine brine drops; wash water mixed into the feed meets a share {@code E} of them, and in the vessel the
 * merged drops settle to the water. The removal happens as the feed enters the vessel, on what entered; nothing settles later
 * in a standing vessel. Pure: no Minecraft type, no network type.
 *
 * <ul>
 * <li>{@code N = v_s A / Q}: {@code v_s} the brine drop's settling speed in the vessel's oil (the caller's, Stokes with
 * Schiller and Naumann's drag, the separator's own function, {@code Separation.settling}, with the brine drop), {@code A} the
 * oil layer's plan area, {@code Q} the oil's volume flow through the vessel.</li>
 * <li>{@code E = 1 - exp(-W / 0.0125)}: {@code W} the free water's mass over the oil's in what entered over the interval.</li>
 * <li>{@code X_salt = E N / (1 + N)} of the {@code salt} on the oil cuts that entered; {@code X_hyd = E n / (1 + n)},
 * {@code n = 0.2 N}, of the {@code hydrolysable_chloride}. Each lands on the vessel's water as the same tag, kg for kg.</li>
 * </ul>
 */
public final class Desalting {
    private Desalting() {
    }

    /**
     * The wash water ratio at which {@code E} reaches {@code 1 - 1/e}: 1.25 % by mass (owner, 2026-11-22: nearer to practice;
     * plan 8.1 had 2 %). 3, 5 and 8 % wash water meet 91, 98 and 99.8 % of the brine.
     */
    public static final double WASH_SCALE = 0.0125;
    /**
     * The hydrolysable chloride's settling number over the salt's: {@code n = 0.2 N} (owner, 2026-11-22: nearer to practice;
     * the brief had 0.1). A stage at N 17.6 removes 76 % of the chlorides other than sodium's against 93 % of the salt: a
     * desalter takes the sodium chloride more readily than the magnesium and calcium chlorides.
     */
    public static final double HYDROLYSABLE = 0.2;

    /**
     * A vessel's removal at entry: its settling number {@code N}, the wash water ratio {@code W} and the brine's share that
     * met it {@code E}, and the shares {@code X} of the {@code salt} and the {@code hydrolysable_chloride} on the oil that
     * entered, each in [0, 1].
     */
    public record Removal(double number, double wash, double meeting, double salt, double hydrolysable) {
        public static final Removal NONE = new Removal(0, 0, 0, 0, 0);
        public Removal {
            if (!(number >= 0) || !(wash >= 0) || !(meeting >= 0) || !(meeting <= 1) || !(salt >= 0) || !(salt <= 1) || !(hydrolysable >= 0) || !(hydrolysable <= 1)
                    || Double.isNaN(number + wash + meeting + salt + hydrolysable)) throw new IllegalArgumentException("Invalid salt removal");
        }
    }

    /** What a landing took ({@link #land}): the kg of the two tags on the oil carriers before, the kg taken in all, and the kg taken of each tag, by tag index. */
    public record Landing(double in, double removed, double[] moved) {
    }

    /**
     * A removal's landing: the share {@code salt} of tag {@code saltTag} and the share {@code hydrolysable} of tag
     * {@code hydrolysableTag} (an index below 0: no such tag) leave every oil carrier, the carriers below {@code water}
     * (the water carrier, last), of each of {@code tables} (kg by tag and carrier, changed in place). The caller lands each
     * tag's taken kg on the brine's water carrier, kg for kg. The tag pass's entry terms do this arithmetic in the world
     * ({@code TagTransport}); the sheet's desalter ({@code DesalterUnit.land}) and the desalter unit's cycle (batch
     * 2026-11-26-desalter-unit) call it.
     */
    public static Landing land(int saltTag, int hydrolysableTag, int water, double salt, double hydrolysable, double[][]... tables) {
        double in = 0, removed = 0;
        double[] moved = new double[tables.length == 0 ? 0 : tables[0].length];
        for (int t : new int[]{saltTag, hydrolysableTag}) {
            if (t < 0) continue;
            double share = t == saltTag ? salt : hydrolysable;
            for (var rows : tables)
                for (int c = 0; c < water; c++) {
                    in += rows[t][c];
                    double gone = share * rows[t][c];
                    rows[t][c] -= gone;
                    moved[t] += gone;
                }
            removed += moved[t];
        }
        return new Landing(in, removed, moved);
    }

    /** {@code E = 1 - exp(-W / 0.0125)}, 0 for {@code W} at or below 0. */
    public static double meeting(double wash) {
        if (!(wash > 0)) return 0;
        return 1 - DeterministicMath.exp(-wash / WASH_SCALE);
    }

    /**
     * The removal of a vessel whose brine drop settles at {@code speed} m/s through its oil, its oil layer's plan area
     * {@code area} m², the oil's volume flow {@code oilFlow} m³/s and the wash water ratio {@code wash} (kg/kg). No oil flow:
     * {@code N} is infinite and {@code X = E}.
     */
    public static Removal removal(double speed, double area, double oilFlow, double wash) {
        if (!(speed >= 0) || !(area >= 0) || !(oilFlow >= 0) || !(wash >= 0) || !Double.isFinite(speed + area + wash)) throw new IllegalArgumentException("Invalid salt removal input");
        if (!(oilFlow > 0)) return removal(Double.POSITIVE_INFINITY, wash);
        return removal(speed * area / oilFlow, wash);
    }

    /**
     * The removal at a given settling number {@code number} (a caller that has {@code N} already, the process simulator's
     * desalter, WP6 P5c) and wash water ratio {@code wash} (kg/kg). An infinite {@code number}: {@code X = E}.
     */
    public static Removal removal(double number, double wash) {
        if (!(number >= 0) || !(wash >= 0) || Double.isNaN(number) || !Double.isFinite(wash)) throw new IllegalArgumentException("Invalid salt removal input");
        double e = meeting(wash);
        if (number == Double.POSITIVE_INFINITY) return new Removal(number, wash, e, e, e);
        double h = HYDROLYSABLE * number;
        return new Removal(number, wash, e, e * number / (1 + number), e * h / (1 + h));
    }
}
