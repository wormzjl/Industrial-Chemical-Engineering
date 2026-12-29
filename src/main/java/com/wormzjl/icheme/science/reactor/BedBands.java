package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.reaction.Reaction;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * When a running bed asks a new solve (K3.10; plan 5.4): a band left against the table's {@link BedTable.Reference}. Each band
 * trips at its bound and not inside it. A steady reactor asks none. The caller spaces solves that are not urgent 600 ticks
 * apart and lets one pend; that timing is not this class's.
 */
public final class BedBands {
    private BedBands() {
    }

    /**
     * The bands: the composition's summed share moves (the feed's by mass, the hydrogen stream's by moles), the hydrogen per kg
     * of oil's, the inlet temperature's (K), the oil flow's, a quench's and a zone's activity's. The hydrogen stream's 1 % is half a
     * per cent of hydrogen sulfide for hydrogen: at 60 bar it takes about 9 % of the sulfur's rate, as 3 K of the inlet do. The
     * nitrogen's is on what it leaves of the sites ({@link #sites}): no other band sees a few ppm of it.
     * The sulfur's is on the oil's own per kg of it ({@link #sulfur}): its removal makes most of a treater's heat, and an old table puts that heat in the wrong bed. A move under
     * {@link #SULFUR_FLOOR} kg per kg of oil, about 0.01 K of a residue's rise, asks nothing.
     */
    public static final double COMPOSITION = .01, HYDROGEN = .03, INLET_KELVIN = 3, FLOW = .2, QUENCH = .05, ACTIVITY = .02, NITROGEN = .05, SULFUR = .05, SULFUR_FLOOR = 1e-5;

    /**
     * The bed now: the components it holds, the feed's mass shares, the hydrogen stream's mole shares, the hydrogen that both
     * bring per kg of oil (mol/kg), the mixed inlet's temperature (K), the oil's flow (kg/s, {@link BedCycle#oil}), each quench
     * valve's flow (kg/s), each zone's activity, what the nitrogen leaves of the sites ({@link #sites}), the oil's sulfur
     * ({@link #sulfur}), and whether a set point changed since the table.
     */
    public record Now(Set<String> components, double[] feedShares, double[] gasShares, double hydrogenPerKilogram, double inletKelvin, double feedKilogramsPerSecond,
                      List<Double> quenchKilogramsPerSecond, double[] zoneActivity, double[] sites, double sulfur, boolean setChanged) {
    }

    /**
     * The organic sulfur that {@code feed} and {@code hydrogen} bring per kg of oil, kg/kg; NaN where no zone of {@code table} treats: none
     * holds wetted catalyst (an entry of any record), or {@code records} has no desulfurisation. A table solved on an oil with no sulfur counts as treating, so that the
     * first sulfur asks another. Hydrogen sulfide is a compound, the compositions' band's.
     */
    public static double sulfur(BedTable table, List<Reaction> records, BedStream feed, BedStream hydrogen) {
        var axis = table.axis();
        int tag = axis.tag("sulfur");
        double oil = BedCycle.oil(axis.molarMass(), axis.cutIndices(), feed, hydrogen);
        boolean treats = records.stream().anyMatch(r -> r.law() instanceof Reaction.Catalytic law && law.family() == Reaction.Catalytic.Family.DESULFURISATION)
                && table.zones().stream().anyMatch(zone -> Arrays.stream(zone.entries().mask()).anyMatch(bits -> bits != 0));
        return treats && tag >= 0 && oil > 0 ? (feed.tag(tag) + hydrogen.tag(tag)) / oil : Double.NaN;
    }

    /**
     * What the nitrogen of {@code feed} and {@code hydrogen} leaves of the rate of each hydrocracking and saturation record at the bed's inlet
     * ({@link RateTerms#nitrogenInhibition}, the aromatics left out: they come with the composition), in the order of {@code records}; the cracking records' only where a zone
     * of {@code table} cracks, the others' where one holds wetted catalyst. Organic nitrogen comes with the oil, ammonia with either stream.
     */
    public static double[] sites(BedTable table, List<Reaction> records, BedStream feed, BedStream hydrogen) {
        boolean treats = table.zones().stream().anyMatch(zone -> Arrays.stream(zone.entries().mask()).anyMatch(bits -> bits != 0));
        boolean cracks = table.zones().stream().anyMatch(zone -> zone.entries().kernel() != null);
        var axis = table.axis();
        int tag = axis.tag("nitrogen"), ammonia = axis.ammonia();
        double oil = BedCycle.oil(axis.molarMass(), axis.cutIndices(), feed, hydrogen), organic = tag < 0 ? 0 : feed.tag(tag) + hydrogen.tag(tag),
                basic = ammonia < 0 ? 0 : feed.moles()[ammonia] + hydrogen.moles()[ammonia], atom = tag < 0 ? .014007 : axis.tagMolarMass(tag);
        return records.stream().map(Reaction::law).filter(Reaction.Catalytic.class::isInstance).map(Reaction.Catalytic.class::cast)
                .filter(law -> law.family() == Reaction.Catalytic.Family.HYDROCRACKING ? cracks : treats && law.family() == Reaction.Catalytic.Family.SATURATION)
                .mapToDouble(law -> RateTerms.nitrogenInhibition(law.nitrogenConstant(), RateTerms.ammoniaWeight(law), organic, basic, atom, oil, 0)).toArray();
    }

    /**
     * The first band {@code now} leaves against {@code reference}, {@code gasShares}, the mole shares of the hydrogen stream the
     * table was solved on, {@code sites}, what the nitrogen of its inlet left of the sites, and {@code sulfur}, its oil's, as a reason; empty inside every band.
     */
    public static Optional<String> check(BedTable.Reference reference, double[] gasShares, double[] sites, double sulfur, Now now) {
        if (now.setChanged) return Optional.of("a set point changed");
        for (String c : now.components) if (!reference.holds(c)) return Optional.of("a new component: " + c);
        double feed = moved(now.feedShares, reference.feedShares()), gas = moved(now.gasShares, gasShares);
        if (feed >= COMPOSITION) return Optional.of("the composition moved " + feed);
        if (gas >= COMPOSITION) return Optional.of("the hydrogen stream's composition moved " + gas);
        double per = reference.feedKilogramsPerSecond() > 0 ? reference.hydrogenMolesPerSecond() / reference.feedKilogramsPerSecond() : 0;
        if (relative(now.hydrogenPerKilogram, per, HYDROGEN)) return Optional.of("the hydrogen moved to " + now.hydrogenPerKilogram + " mol/kg of oil");
        if (Math.abs(now.inletKelvin - reference.inletKelvin()) >= INLET_KELVIN) return Optional.of("the inlet temperature moved to " + now.inletKelvin + " K");
        if (relative(now.feedKilogramsPerSecond, reference.feedKilogramsPerSecond(), FLOW)) return Optional.of("the flow moved to " + now.feedKilogramsPerSecond + " kg/s");
        var quench = reference.quenchKilogramsPerSecond();
        for (int d = 0; d < now.quenchKilogramsPerSecond.size(); d++) {
            double was = d < quench.length ? quench[d] : 0;
            if (relative(now.quenchKilogramsPerSecond.get(d), was, QUENCH)) return Optional.of("quench " + (d + 1) + " moved to " + now.quenchKilogramsPerSecond.get(d) + " kg/s");
        }
        var activity = reference.zoneActivity();
        for (int z = 0; z < now.zoneActivity.length; z++) {
            double was = z < activity.length ? activity[z] : 0;
            if (relative(now.zoneActivity[z], was, ACTIVITY)) return Optional.of("zone " + (z + 1) + "'s activity moved to " + now.zoneActivity[z]);
        }
        for (int k = 0; k < now.sites.length; k++)
            if (relative(now.sites[k], k < sites.length ? sites[k] : 0, NITROGEN)) return Optional.of("the nitrogen leaves " + now.sites[k] + " of the sites");
        if (Math.abs(now.sulfur - sulfur) >= SULFUR_FLOOR && relative(now.sulfur, sulfur, SULFUR)) return Optional.of("the sulfur moved to " + now.sulfur + " kg/kg of oil");
        return Optional.empty();
    }

    /** The shares' moves, summed. */
    private static double moved(double[] now, double[] was) {
        double sum = 0;
        for (int i = 0; i < now.length; i++) sum += Math.abs(now[i] - (i < was.length ? was[i] : 0));
        return sum;
    }

    /** Whether {@code now} is {@code band} or more of {@code reference} away from it; from 0, any amount. */
    private static boolean relative(double now, double reference, double band) {
        return reference == 0 ? now != 0 : Math.abs(now - reference) >= band * Math.abs(reference);
    }
}
