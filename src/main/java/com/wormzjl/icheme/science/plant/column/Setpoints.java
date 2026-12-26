package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint;
import com.wormzjl.icheme.science.equipment.ColumnService;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import java.util.Arrays;

/**
 * A running column's setpoints (plan sections 7 and 13; owner Q2: per unit feed, ratio control). The feed rate is set
 * in mol/s and capped at the design rate (owner Q8, no turndown floor); every other extensive value is held per mole of
 * feed taken, so a feed shortage scales them all. A fact of the column unit.
 *
 * @param designFeedRate  the operating point's feed rate, mol/s: the cap
 * @param feedRate        the set feed rate, mol/s, 0 to the design rate
 * @param steamPerFeed    mol of steam per mol of feed, per steam inlet
 * @param drawsPerFeed    mol drawn per mol of feed, per side draw
 * @param reboilerPerFeed J per mol of feed
 * @param pumparoundsPerFeed J per mol of feed, per pumparound (negative: cooling)
 * @param solventFlow     kg/s of solvent an absorber asks, whatever gas it takes (batch 2026-12-25-amine-absorption); 0 for every other
 *                        column. An absorber has no condenser temperature (0) and no gas set: its feed rate is its design's, which
 *                        scales its buffers and its throughput band and limits nothing
 */
public record Setpoints(double designFeedRate, double feedRate, double condenserTemperature, double refluxRatio, double reboilerPerFeed,
                        double[] steamPerFeed, double[] drawsPerFeed, double[] pumparoundsPerFeed, double solventFlow) {
    /** The set points of a column with a condenser. */
    public Setpoints(double designFeedRate, double feedRate, double condenserTemperature, double refluxRatio, double reboilerPerFeed,
                     double[] steamPerFeed, double[] drawsPerFeed, double[] pumparoundsPerFeed) {
        this(designFeedRate, feedRate, condenserTemperature, refluxRatio, reboilerPerFeed, steamPerFeed, drawsPerFeed, pumparoundsPerFeed, 0);
    }

    /** An absorber's set points: the design's gas, mol/s, and the solvent's flow, kg/s. */
    public static Setpoints absorber(double designFeedRate, double solventFlow) {
        return new Setpoints(designFeedRate, designFeedRate, 0, 0, 0, new double[0], new double[0], new double[0], solventFlow);
    }

    public Setpoints {
        steamPerFeed = steamPerFeed.clone();
        drawsPerFeed = drawsPerFeed.clone();
        pumparoundsPerFeed = pumparoundsPerFeed.clone();
        if (!(designFeedRate > 0) || !Double.isFinite(designFeedRate)) throw new IllegalArgumentException("A design feed rate above 0");
        if (!(feedRate >= 0) || feedRate > designFeedRate * (1 + 1e-12)) throw new IllegalArgumentException("A feed rate of 0 to the design rate");
        // No condenser: an absorber, with nothing else to set but its solvent.
        if (condenserTemperature == 0 ? refluxRatio != 0 || reboilerPerFeed != 0 || steamPerFeed.length + drawsPerFeed.length + pumparoundsPerFeed.length > 0 : solventFlow != 0)
            throw new IllegalArgumentException("A solvent's flow is an absorber's, and its only set point");
        if (!(solventFlow >= 0) || solventFlow > EquipmentShape.MAX_FEED_RATE) throw new IllegalArgumentException("A solvent flow of 0 to " + (int) EquipmentShape.MAX_FEED_RATE + " kg/s");
        if (!(condenserTemperature >= 0) || !Double.isFinite(condenserTemperature) || !(refluxRatio >= 0) || !Double.isFinite(refluxRatio) || !Double.isFinite(reboilerPerFeed))
            throw new IllegalArgumentException("A condenser temperature above 0, a reflux of 0 or more, a finite reboiler duty");
        for (double s : steamPerFeed) if (!(s >= 0) || !Double.isFinite(s)) throw new IllegalArgumentException("A steam ratio of 0 or more");
        for (double d : drawsPerFeed) if (!(d > 0) || !Double.isFinite(d)) throw new IllegalArgumentException("A draw ratio above 0");
        for (double q : pumparoundsPerFeed) if (!Double.isFinite(q) || q == 0) throw new IllegalArgumentException("A pumparound duty other than 0");
    }

    /** The setpoints of the operating point of a design in hydrocarbon service. */
    public static Setpoints of(ColumnOperatingPoint point) {
        return of(point, ColumnService.HYDROCARBON);
    }

    /**
     * The setpoints of the operating point of a design in {@code service}: its rate, and its values per mole of its feed. A solvent
     * counts as the network carries it, its gas bound to its amine, so the same feed has fewer moles there than on the design's axis.
     */
    public static Setpoints of(ColumnOperatingPoint point, ColumnService service) {
        if (point.solvent() != null) return absorber(point.feedRate(), point.massFlow(point.solvent().flows()));
        double f = service == ColumnService.AMINE ? SolventService.networkMoles(point.components(), point.feed().stream().mapToDouble(Double::doubleValue).toArray(), point.feedTemperature()) : point.feedRate();
        return new Setpoints(f, f, point.condenserTemperature(), point.refluxRatio(), point.reboilerDuty() / f,
                point.steam().stream().mapToDouble(s -> s.flow() / f).toArray(), point.draws().stream().mapToDouble(d -> d / f).toArray(),
                point.pumparounds().stream().mapToDouble(p -> p.duty() / f).toArray());
    }

    /** Whether these are an absorber's: no condenser, a solvent of its own. */
    public boolean absorber() {
        return condenserTemperature == 0;
    }

    /** These setpoints with a solvent flow of {@code flow}, kg/s. */
    public Setpoints withSolventFlow(double flow) {
        return new Setpoints(designFeedRate, feedRate, condenserTemperature, refluxRatio, reboilerPerFeed, steamPerFeed, drawsPerFeed, pumparoundsPerFeed, flow);
    }

    /** These setpoints with the feed rate {@code rate}, mol/s, clamped to 0 and the design rate. */
    public Setpoints withFeedRate(double rate) {
        return new Setpoints(designFeedRate, Math.max(0, Math.min(designFeedRate, rate)), condenserTemperature, refluxRatio, reboilerPerFeed,
                steamPerFeed, drawsPerFeed, pumparoundsPerFeed, solventFlow);
    }

    /** These setpoints with the condenser temperature {@code kelvin}, K (control system brief 17: a planned set point). */
    public Setpoints withCondenserTemperature(double kelvin) {
        return new Setpoints(designFeedRate, feedRate, kelvin, refluxRatio, reboilerPerFeed, steamPerFeed, drawsPerFeed, pumparoundsPerFeed);
    }

    /** These setpoints with the reflux ratio {@code ratio}. */
    public Setpoints withRefluxRatio(double ratio) {
        return new Setpoints(designFeedRate, feedRate, condenserTemperature, ratio, reboilerPerFeed, steamPerFeed, drawsPerFeed, pumparoundsPerFeed);
    }

    /** These setpoints with the reboiler duty {@code perFeed}, J per mol of feed. */
    public Setpoints withReboilerPerFeed(double perFeed) {
        return new Setpoints(designFeedRate, feedRate, condenserTemperature, refluxRatio, perFeed, steamPerFeed, drawsPerFeed, pumparoundsPerFeed);
    }

    /** These setpoints with steam inlet {@code j}'s ratio {@code ratio} (0-based); an inlet they do not hold is refused. */
    public Setpoints withSteamPerFeed(int j, double ratio) {
        return new Setpoints(designFeedRate, feedRate, condenserTemperature, refluxRatio, reboilerPerFeed, replaced(steamPerFeed, j, ratio), drawsPerFeed, pumparoundsPerFeed);
    }

    /** These setpoints with side draw {@code j}'s ratio {@code ratio} (0-based); a draw they do not hold is refused. */
    public Setpoints withDrawPerFeed(int j, double ratio) {
        return new Setpoints(designFeedRate, feedRate, condenserTemperature, refluxRatio, reboilerPerFeed, steamPerFeed, replaced(drawsPerFeed, j, ratio), pumparoundsPerFeed);
    }

    /** These setpoints with pumparound {@code j}'s duty {@code perFeed}, J per mol of feed (0-based); one they do not hold is refused. */
    public Setpoints withPumparoundPerFeed(int j, double perFeed) {
        return new Setpoints(designFeedRate, feedRate, condenserTemperature, refluxRatio, reboilerPerFeed, steamPerFeed, drawsPerFeed, replaced(pumparoundsPerFeed, j, perFeed));
    }

    private static double[] replaced(double[] values, int j, double value) {
        if (j < 0 || j >= values.length) throw new IllegalArgumentException("No set point " + (j + 1) + " of " + values.length);
        var out = values.clone();
        out[j] = value;
        return out;
    }

    @Override
    public double[] steamPerFeed() {
        return steamPerFeed.clone();
    }

    @Override
    public double[] drawsPerFeed() {
        return drawsPerFeed.clone();
    }

    @Override
    public double[] pumparoundsPerFeed() {
        return pumparoundsPerFeed.clone();
    }

    /**
     * Whether another solve is needed for {@code other}: any value but the feed rate differs (a throughput alone never solves). An
     * absorber's solvent is none of them: what its cycle takes is, and the band of its ratio to the gas asks ({@link DriftBands}).
     */
    public boolean intensivelyDiffers(Setpoints other) {
        return condenserTemperature != other.condenserTemperature || refluxRatio != other.refluxRatio || reboilerPerFeed != other.reboilerPerFeed
                || !Arrays.equals(steamPerFeed, other.steamPerFeed) || !Arrays.equals(drawsPerFeed, other.drawsPerFeed)
                || !Arrays.equals(pumparoundsPerFeed, other.pumparoundsPerFeed);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Setpoints s && designFeedRate == s.designFeedRate && feedRate == s.feedRate && solventFlow == s.solventFlow && !intensivelyDiffers(s);
    }

    @Override
    public int hashCode() {
        return Double.hashCode(feedRate) * 31 + Double.hashCode(condenserTemperature);
    }
}
