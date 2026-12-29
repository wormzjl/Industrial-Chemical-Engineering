package com.wormzjl.icheme.science.column.v3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Immutable SI input for the dry V3 baseline.
 *
 * <p>The feed vector is always returned as a defensive copy. Liquid side draws specify total
 * molar product rates; water/steam feeds are outside this dry contract.</p>
 *
 * <p>{@code columnDiameterMetres} selects how the pressure profile is generated. Zero is the prescribed-drop
 * mode this contract has always had: every tray interval drops {@code stagePressureDropPascal}. A positive
 * diameter asks for sieve-tray hydraulics ({@link V3TrayHydraulics}), where the authored drop becomes the
 * nominal guess the first solve runs on and the published profile is marched from that solve's own traffic.</p>
 *
 * <p>{@code refluxFreeWaterMolPerSecond} is free water the drum sends back with the reflux, as liquid at the drum's
 * temperature, onto tray one (trial of batch 2026-11-17-three-phase-separator, {@code REFLUX_WATER_REVIEW.md}). Zero, the
 * default of every shorter constructor, is the column as it was: the drum decants every mole that is not vapour slip.
 * A positive value needs steam and a drum that decants (the {@code FREE_WATER} regime). It is an input of the solve
 * only: no wire or saved format carries it.</p>
 *
 * <p>{@code chemistry} asks for water trays, with these strong ions ({@link V3Chemistry}); null, the default of every shorter
 * constructor, is a column on its package's own model. No wire or saved format carries it.</p>
 *
 * <p>{@code furtherFeeds} are the process feeds beside the first, which the feed fields state ({@link V3FeedSpec}); none is
 * the default of every shorter constructor. No wire or saved format carries them.</p>
 *
 * <p>{@code trayEfficiencies} give some components a Murphree vapour efficiency on every tray ({@link V3TrayEfficiencies});
 * null, the default of every shorter constructor, is a column of equilibrium trays. No wire or saved format carries them.</p>
 *
 * <p>{@code foaming} states what foams the solvent of a column with chemistry ({@link V3Foaming}); null, the default of every
 * shorter constructor, is a column whose trays are not asked. No wire or saved format carries it.</p>
 */
public record V3ColumnInput(
        int schemaVersion,
        String packageId,
        String assayId,
        V3ComponentBasis componentBasis,
        double[] feedComponentMolarFlowsMolPerSecond,
        double feedTemperatureKelvin,
        int stageCount,
        int feedStageNumber,
        double topPressurePascal,
        double stagePressureDropPascal,
        List<V3ColumnSpecification> specifications,
        List<V3SideDrawSpec> sideDraws,
        List<V3SteamFeedSpec> steamFeeds,
        List<V3PumparoundSpec> pumparounds,
        double columnDiameterMetres,
        double refluxFreeWaterMolPerSecond,
        V3Chemistry chemistry,
        List<V3FeedSpec> furtherFeeds,
        V3TrayEfficiencies trayEfficiencies,
        V3Foaming foaming) {
    public static final int SCHEMA_VERSION = 1;
    /** Internal interior-tray count. Public total tray count is stageCount + 2. */
    public static final int MIN_STAGE_COUNT = 0;
    public static final int MAX_STAGE_COUNT = 64;
    public static final int MAX_SIDE_DRAWS = 4;
    public static final int MAX_STEAM_FEEDS = 2;
    public static final int MAX_PUMPAROUNDS = 4;
    public static final int MAX_FURTHER_FEEDS = 4;
    /** Prescribed-drop mode: the historical uniform profile, bit-identical in every published field. */
    public static final double PRESCRIBED_DROP_DIAMETER = 0.0;
    /** Matches the shipped presets' ~100 kbpd throughput at about 69 % of flood on the default preset. */
    public static final double DEFAULT_COLUMN_DIAMETER_METRES = 8.0;
    public static final double MAX_COLUMN_DIAMETER_METRES = 15.0;

    /** Shorthand: side draws only; no steam, pumparounds or tray hydraulics. */
    public V3ColumnInput(
            int schemaVersion, String packageId, String assayId, V3ComponentBasis componentBasis,
            double[] feedComponentMolarFlowsMolPerSecond, double feedTemperatureKelvin, int stageCount,
            int feedStageNumber, double topPressurePascal, double stagePressureDropPascal,
            List<V3ColumnSpecification> specifications, List<V3SideDrawSpec> sideDraws) {
        this(schemaVersion, packageId, assayId, componentBasis, feedComponentMolarFlowsMolPerSecond,
                feedTemperatureKelvin, stageCount, feedStageNumber, topPressurePascal, stagePressureDropPascal,
                specifications, sideDraws, List.of(), List.of(), PRESCRIBED_DROP_DIAMETER);
    }

    /** Every input but the free water returned with the reflux, which is zero. */
    public V3ColumnInput(
            int schemaVersion, String packageId, String assayId, V3ComponentBasis componentBasis,
            double[] feedComponentMolarFlowsMolPerSecond, double feedTemperatureKelvin, int stageCount,
            int feedStageNumber, double topPressurePascal, double stagePressureDropPascal,
            List<V3ColumnSpecification> specifications, List<V3SideDrawSpec> sideDraws,
            List<V3SteamFeedSpec> steamFeeds, List<V3PumparoundSpec> pumparounds, double columnDiameterMetres) {
        this(schemaVersion, packageId, assayId, componentBasis, feedComponentMolarFlowsMolPerSecond,
                feedTemperatureKelvin, stageCount, feedStageNumber, topPressurePascal, stagePressureDropPascal,
                specifications, sideDraws, steamFeeds, pumparounds, columnDiameterMetres, 0.0);
    }

    /** Every input but the chemistry, which is none. */
    public V3ColumnInput(
            int schemaVersion, String packageId, String assayId, V3ComponentBasis componentBasis,
            double[] feedComponentMolarFlowsMolPerSecond, double feedTemperatureKelvin, int stageCount,
            int feedStageNumber, double topPressurePascal, double stagePressureDropPascal,
            List<V3ColumnSpecification> specifications, List<V3SideDrawSpec> sideDraws,
            List<V3SteamFeedSpec> steamFeeds, List<V3PumparoundSpec> pumparounds, double columnDiameterMetres,
            double refluxFreeWaterMolPerSecond) {
        this(schemaVersion, packageId, assayId, componentBasis, feedComponentMolarFlowsMolPerSecond,
                feedTemperatureKelvin, stageCount, feedStageNumber, topPressurePascal, stagePressureDropPascal,
                specifications, sideDraws, steamFeeds, pumparounds, columnDiameterMetres, refluxFreeWaterMolPerSecond, null);
    }

    /** Every input but the process feeds beside the first, which are none. */
    public V3ColumnInput(
            int schemaVersion, String packageId, String assayId, V3ComponentBasis componentBasis,
            double[] feedComponentMolarFlowsMolPerSecond, double feedTemperatureKelvin, int stageCount,
            int feedStageNumber, double topPressurePascal, double stagePressureDropPascal,
            List<V3ColumnSpecification> specifications, List<V3SideDrawSpec> sideDraws,
            List<V3SteamFeedSpec> steamFeeds, List<V3PumparoundSpec> pumparounds, double columnDiameterMetres,
            double refluxFreeWaterMolPerSecond, V3Chemistry chemistry) {
        this(schemaVersion, packageId, assayId, componentBasis, feedComponentMolarFlowsMolPerSecond,
                feedTemperatureKelvin, stageCount, feedStageNumber, topPressurePascal, stagePressureDropPascal,
                specifications, sideDraws, steamFeeds, pumparounds, columnDiameterMetres, refluxFreeWaterMolPerSecond,
                chemistry, List.of());
    }

    /** Every input but the tray efficiencies, which are none. */
    public V3ColumnInput(
            int schemaVersion, String packageId, String assayId, V3ComponentBasis componentBasis,
            double[] feedComponentMolarFlowsMolPerSecond, double feedTemperatureKelvin, int stageCount,
            int feedStageNumber, double topPressurePascal, double stagePressureDropPascal,
            List<V3ColumnSpecification> specifications, List<V3SideDrawSpec> sideDraws,
            List<V3SteamFeedSpec> steamFeeds, List<V3PumparoundSpec> pumparounds, double columnDiameterMetres,
            double refluxFreeWaterMolPerSecond, V3Chemistry chemistry, List<V3FeedSpec> furtherFeeds) {
        this(schemaVersion, packageId, assayId, componentBasis, feedComponentMolarFlowsMolPerSecond,
                feedTemperatureKelvin, stageCount, feedStageNumber, topPressurePascal, stagePressureDropPascal,
                specifications, sideDraws, steamFeeds, pumparounds, columnDiameterMetres, refluxFreeWaterMolPerSecond,
                chemistry, furtherFeeds, null);
    }

    /** Every input but the foaming, which is not asked. */
    public V3ColumnInput(
            int schemaVersion, String packageId, String assayId, V3ComponentBasis componentBasis,
            double[] feedComponentMolarFlowsMolPerSecond, double feedTemperatureKelvin, int stageCount,
            int feedStageNumber, double topPressurePascal, double stagePressureDropPascal,
            List<V3ColumnSpecification> specifications, List<V3SideDrawSpec> sideDraws,
            List<V3SteamFeedSpec> steamFeeds, List<V3PumparoundSpec> pumparounds, double columnDiameterMetres,
            double refluxFreeWaterMolPerSecond, V3Chemistry chemistry, List<V3FeedSpec> furtherFeeds,
            V3TrayEfficiencies trayEfficiencies) {
        this(schemaVersion, packageId, assayId, componentBasis, feedComponentMolarFlowsMolPerSecond,
                feedTemperatureKelvin, stageCount, feedStageNumber, topPressurePascal, stagePressureDropPascal,
                specifications, sideDraws, steamFeeds, pumparounds, columnDiameterMetres, refluxFreeWaterMolPerSecond,
                chemistry, furtherFeeds, trayEfficiencies, null);
    }

    public V3ColumnInput {
        packageId = requireIdentifier(packageId, "packageId");
        assayId = requireIdentifier(assayId, "assayId");
        componentBasis = Objects.requireNonNull(componentBasis, "componentBasis");
        feedComponentMolarFlowsMolPerSecond = copyAndValidateFeed(
                feedComponentMolarFlowsMolPerSecond, componentBasis.componentCount());
        if (!Double.isFinite(feedTemperatureKelvin) || feedTemperatureKelvin <= 0.0
                || !Double.isFinite(topPressurePascal) || topPressurePascal <= 0.0
                || !Double.isFinite(stagePressureDropPascal) || stagePressureDropPascal < 0.0) {
            throw new IllegalArgumentException("V3 feed temperature and pressure inputs must be finite and physically positive");
        }
        if (!Double.isFinite(columnDiameterMetres) || columnDiameterMetres < 0.0
                || columnDiameterMetres > MAX_COLUMN_DIAMETER_METRES) {
            throw new IllegalArgumentException("V3 column diameter must be finite and within 0.."
                    + MAX_COLUMN_DIAMETER_METRES + " m");
        }
        specifications = canonicalSpecifications(specifications);
        sideDraws = canonicalSideDraws(sideDraws);
        steamFeeds = canonicalSteamFeeds(steamFeeds);
        pumparounds = canonicalPumparounds(pumparounds);
        if (!Double.isFinite(refluxFreeWaterMolPerSecond) || refluxFreeWaterMolPerSecond < 0.0) {
            throw new IllegalArgumentException("V3 free water returned with the reflux must be finite and nonnegative");
        }
        if (refluxFreeWaterMolPerSecond != 0.0 && steamFeeds.isEmpty()) {
            throw new IllegalArgumentException("V3 free water returned with the reflux needs steam feeds");
        }
        // One zero: a -0.0 would read as zero everywhere but in the bits the record compares.
        if (refluxFreeWaterMolPerSecond == 0.0) refluxFreeWaterMolPerSecond = 0.0;
        furtherFeeds = canonicalFurtherFeeds(furtherFeeds, componentBasis.componentCount());
        if (trayEfficiencies != null) {
            if (trayEfficiencies.trays().size() != stageCount) throw new IllegalArgumentException("V3 tray efficiencies must hold every tray of the column");
            if (!componentBasis.componentIds().containsAll(trayEfficiencies.componentIds())) {
                throw new IllegalArgumentException("V3 tray efficiencies name a component the column does not have");
            }
            if (!steamFeeds.isEmpty()) throw new IllegalArgumentException("V3 tray efficiencies are not for a column with steam beside its axis");
        }
        if (specifications.stream().anyMatch(V3ColumnSpecification.Absorber.class::isInstance)
                && !(sideDraws.isEmpty() && steamFeeds.isEmpty() && pumparounds.isEmpty())) {
            throw new IllegalArgumentException("V3 absorbers take process feeds only: no side draw, steam beside the axis or stage heat");
        }
        if (foaming != null) {
            if (chemistry == null) throw new IllegalArgumentException("V3 foaming is for a column with chemistry");
            if (!foaming.condensingOil().isEmpty() && foaming.condensingOil().size() != stageCount) {
                throw new IllegalArgumentException("V3 foaming must hold every tray of the column");
            }
            if (foaming.carriedOverMolPerSecond() > 0.0
                    && !(stageCount > 0 && specifications.stream().anyMatch(V3ColumnSpecification.Absorber.class::isInstance))) {
                throw new IllegalArgumentException("V3 solvent is carried over from an absorber's top tray; a condenser returns it");
            }
        }
    }

    /** Whether this is a column without condenser and reboiler ({@link V3ColumnSpecification.Absorber}). */
    public boolean absorber() {
        return specifications.stream().anyMatch(V3ColumnSpecification.Absorber.class::isInstance);
    }

    /** The liquid that leaves the trays: the side draws, or an absorber's solvent carried over from its top tray ({@link V3Foaming}). */
    List<V3SideDrawSpec> liquidDraws() {
        return foaming == null || foaming.carriedOverMolPerSecond() == 0.0 ? sideDraws : List.of(new V3SideDrawSpec(1, foaming.carriedOverMolPerSecond()));
    }

    /**
     * Whether the foaming holds every part this column has: an absorber's condensing oil and carry-over come from a profile worked
     * out before, and a column with a condenser counts the caller's oil alone and returns what it throws up.
     */
    boolean foamingWorkedOut() {
        return foaming == null || !absorber() || !foaming.condensingOil().isEmpty();
    }

    /** The number a player reads for a node: the condenser is tray 1, and an absorber, which has none, counts from its top tray. */
    public int trayNumber(int node) {
        return absorber() ? Math.max(1, node) : node + 1;
    }

    /** The set temperature of the condenser; an absorber has none, and its overhead is at the top tray's temperature. */
    double overheadKelvin(double topTrayKelvin) {
        for (V3ColumnSpecification specification : specifications) {
            if (specification instanceof V3ColumnSpecification.CondenserOutletTemperature set) return set.kelvin();
            if (specification instanceof V3ColumnSpecification.Absorber) return topTrayKelvin;
        }
        throw new IllegalArgumentException("V3 request is missing a condenser-temperature specification");
    }

    /**
     * What of this request the column's wire form, its sizing, its operating point and its editor do not carry, in words; null
     * for a request they carry whole. Each of them refuses the others.
     */
    public String beyondThePlantForm() {
        return chemistry != null ? "chemistry" : absorber() ? "no condenser or reboiler" : !furtherFeeds.isEmpty() ? "second process feed" : trayEfficiencies != null ? "tray efficiency" : null;
    }

    /** The flow of every component over all process feeds. */
    double[] totalFeedFlowsMolPerSecond() {
        double[] total = feedComponentMolarFlowsMolPerSecond.clone();
        for (V3FeedSpec feed : furtherFeeds) {
            for (int c = 0; c < total.length; c++) total[c] += feed.componentMolarFlowsMolPerSecond().get(c);
        }
        return total;
    }

    /** The highest stage a process feed enters. */
    int topFeedStageNumber() {
        int top = feedStageNumber;
        for (V3FeedSpec feed : furtherFeeds) top = Math.min(top, feed.stageNumber());
        return top;
    }

    /** The first feed and the others as one list, in that order. */
    List<V3FeedSpec> feeds() {
        List<V3FeedSpec> feeds = new ArrayList<>(1 + furtherFeeds.size());
        feeds.add(new V3FeedSpec(feedStageNumber, feedTemperatureKelvin, feedComponentMolarFlowsMolPerSecond));
        feeds.addAll(furtherFeeds);
        return feeds;
    }

    /** This request with the changes made to the copy: what is not changed there stays as it is here. */
    Copy copy() {
        return new Copy(this);
    }

    /** A request under change ({@link #copy}). */
    static final class Copy {
        private final V3ColumnInput source;
        private double[] feedFlows;
        private double feedKelvin, topPascal, diameterMetres, refluxFreeWater;
        private int stages, feedStage;
        private List<V3ColumnSpecification> specifications;
        private List<V3SideDrawSpec> sideDraws;
        private List<V3SteamFeedSpec> steamFeeds;
        private List<V3PumparoundSpec> pumparounds;
        private V3Chemistry chemistry;
        private List<V3FeedSpec> furtherFeeds;
        private V3TrayEfficiencies trayEfficiencies;
        private V3Foaming foaming;

        private Copy(V3ColumnInput source) {
            this.source = source;
            feedFlows = source.feedComponentMolarFlowsMolPerSecond;
            feedKelvin = source.feedTemperatureKelvin;
            stages = source.stageCount;
            feedStage = source.feedStageNumber;
            topPascal = source.topPressurePascal;
            specifications = source.specifications;
            sideDraws = source.sideDraws;
            steamFeeds = source.steamFeeds;
            pumparounds = source.pumparounds;
            diameterMetres = source.columnDiameterMetres;
            refluxFreeWater = source.refluxFreeWaterMolPerSecond;
            chemistry = source.chemistry;
            furtherFeeds = source.furtherFeeds;
            trayEfficiencies = source.trayEfficiencies;
            foaming = source.foaming;
        }

        /** The first feed, in place of the source's. */
        Copy feed(double[] flows, double kelvin) { feedFlows = flows; feedKelvin = kelvin; return this; }
        /** The column on another number of trays; every feed keeps its place in it, a sump feed the sump. */
        Copy stages(int count) {
            stages = count;
            feedStage = scaledStage(source.feedStageNumber, source.stageCount, count);
            furtherFeeds = furtherFeeds.stream().map(feed -> feed.atStage(scaledStage(feed.stageNumber(), source.stageCount, count))).toList();
            if (trayEfficiencies != null) trayEfficiencies = trayEfficiencies.onTrays(count);
            if (foaming != null) foaming = foaming.onTrays(count);
            return this;
        }
        Copy topPressure(double pascal) { topPascal = pascal; return this; }
        Copy specifications(List<V3ColumnSpecification> set) { specifications = set; return this; }
        /** The specification of one quantity, in place of the source's; total reflux and a ratio are one quantity. An absorber sets none. */
        Copy specification(V3ColumnSpecification set) {
            if (specifications.stream().anyMatch(V3ColumnSpecification.Absorber.class::isInstance)) {
                throw new IllegalArgumentException("V3 absorber has no quantity to set");
            }
            specifications = new ArrayList<>(specifications);
            specifications.replaceAll(held -> held.controlledQuantity() == set.controlledQuantity() ? set : held);
            return this;
        }
        Copy sideDraws(List<V3SideDrawSpec> set) { sideDraws = set; return this; }
        Copy steamFeeds(List<V3SteamFeedSpec> set) { steamFeeds = set; return this; }
        Copy pumparounds(List<V3PumparoundSpec> set) { pumparounds = set; return this; }
        Copy diameter(double metres) { diameterMetres = metres; return this; }
        Copy refluxFreeWater(double molPerSecond) { refluxFreeWater = molPerSecond; return this; }
        Copy chemistry(V3Chemistry set) { chemistry = set; return this; }
        Copy furtherFeeds(List<V3FeedSpec> set) { furtherFeeds = set; return this; }
        Copy trayEfficiencies(V3TrayEfficiencies set) { trayEfficiencies = set; return this; }
        Copy foaming(V3Foaming set) { foaming = set; return this; }

        V3ColumnInput build() {
            return new V3ColumnInput(source.schemaVersion, source.packageId, source.assayId, source.componentBasis, feedFlows,
                    feedKelvin, stages, feedStage, topPascal, source.stagePressureDropPascal, specifications, sideDraws,
                    steamFeeds, pumparounds, diameterMetres, refluxFreeWater, chemistry, furtherFeeds, trayEfficiencies, foaming);
        }

        private static int scaledStage(int stage, int from, int to) {
            return stage == from + 1 ? to + 1 : Math.clamp((int) Math.round(to * stage / (double) from), 1, Math.max(1, to));
        }
    }

    /** Whether the drum returns free water with the reflux. */
    public boolean returnsRefluxFreeWater() {
        return refluxFreeWaterMolPerSecond > 0.0;
    }

    /** The same request with {@code molPerSecond} of free water returned with the reflux. */
    public V3ColumnInput withRefluxFreeWater(double molPerSecond) {
        return Double.doubleToLongBits(molPerSecond) == Double.doubleToLongBits(refluxFreeWaterMolPerSecond) ? this
                : copy().refluxFreeWater(molPerSecond).build();
    }

    /** The same request at {@code pascal} on its top. */
    public V3ColumnInput withTopPressure(double pascal) {
        return pascal == topPressurePascal ? this : copy().topPressure(pascal).build();
    }

    /** The same request on {@code chemistry}; null for its package's own model. */
    public V3ColumnInput withChemistry(V3Chemistry chemistry) {
        return Objects.equals(chemistry, this.chemistry) ? this : copy().chemistry(chemistry).build();
    }

    /** The same request with {@code feeds} beside its first process feed. */
    public V3ColumnInput withFurtherFeeds(List<V3FeedSpec> feeds) {
        return copy().furtherFeeds(feeds).build();
    }

    /**
     * The request a column on water trays solves: its steam rows as process feeds of water, since its water stands on the axis. A
     * request for oil trays as it is.
     */
    public V3ColumnInput withSteamOnAxis() {
        if (steamFeeds.isEmpty() || chemistry == null) return this;
        int water = componentBasis.componentIds().indexOf(V3ColumnProblemResolver.WATER);
        if (water < 0) throw new IllegalArgumentException("V3 steam on the axis needs " + V3ColumnProblemResolver.WATER + " among the components");
        List<V3FeedSpec> feeds = new ArrayList<>(furtherFeeds);
        for (V3SteamFeedSpec steam : steamFeeds) {
            double[] flows = new double[componentBasis.componentCount()];
            flows[water] = steam.molarFlowMolPerSecond();
            feeds.add(new V3FeedSpec(steam.stageNumber(), steam.temperatureKelvin(), flows));
        }
        return copy().steamFeeds(List.of()).furtherFeeds(feeds).build();
    }

    /** The same request with these efficiencies on its trays; null for equilibrium trays. */
    public V3ColumnInput withTrayEfficiencies(V3TrayEfficiencies efficiencies) {
        return copy().trayEfficiencies(efficiencies).build();
    }

    /** The same request with a solvent that foams like this; null for trays that are not asked. */
    public V3ColumnInput withFoaming(V3Foaming foaming) {
        return copy().foaming(foaming).build();
    }

    @Override
    public double[] feedComponentMolarFlowsMolPerSecond() {
        return feedComponentMolarFlowsMolPerSecond.clone();
    }

    /** Whether the pressure profile is marched from the solved traffic rather than prescribed uniformly. */
    public boolean usesTrayHydraulics() {
        return columnDiameterMetres > 0.0 && stageCount > 0;
    }

    /** The same request in prescribed-drop mode; the seam tests and legacy pins author their inputs through. */
    public V3ColumnInput withColumnDiameter(double diameterMetres) {
        return diameterMetres == columnDiameterMetres ? this : copy().diameter(diameterMetres).build();
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof V3ColumnInput input)) return false;
        return schemaVersion == input.schemaVersion
                && stageCount == input.stageCount
                && feedStageNumber == input.feedStageNumber
                && Double.doubleToLongBits(feedTemperatureKelvin) == Double.doubleToLongBits(input.feedTemperatureKelvin)
                && Double.doubleToLongBits(topPressurePascal) == Double.doubleToLongBits(input.topPressurePascal)
                && Double.doubleToLongBits(stagePressureDropPascal) == Double.doubleToLongBits(input.stagePressureDropPascal)
                && Double.doubleToLongBits(columnDiameterMetres) == Double.doubleToLongBits(input.columnDiameterMetres)
                && Double.doubleToLongBits(refluxFreeWaterMolPerSecond) == Double.doubleToLongBits(input.refluxFreeWaterMolPerSecond)
                && packageId.equals(input.packageId)
                && assayId.equals(input.assayId)
                && componentBasis.equals(input.componentBasis)
                && Arrays.equals(feedComponentMolarFlowsMolPerSecond, input.feedComponentMolarFlowsMolPerSecond)
                && specifications.equals(input.specifications)
                && sideDraws.equals(input.sideDraws)
                && steamFeeds.equals(input.steamFeeds)
                && pumparounds.equals(input.pumparounds)
                && Objects.equals(chemistry, input.chemistry)
                && furtherFeeds.equals(input.furtherFeeds)
                && Objects.equals(trayEfficiencies, input.trayEfficiencies)
                && Objects.equals(foaming, input.foaming);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(schemaVersion, packageId, assayId, componentBasis, feedTemperatureKelvin, stageCount,
                feedStageNumber, topPressurePascal, stagePressureDropPascal, specifications, sideDraws, steamFeeds,
                pumparounds, columnDiameterMetres);
        result = 31 * result + Arrays.hashCode(feedComponentMolarFlowsMolPerSecond);
        // Zero, null and none add nothing: every input without returned water, chemistry, further feeds, efficiencies or foaming keeps the hash it had.
        if (refluxFreeWaterMolPerSecond != 0.0) result = 31 * result + Double.hashCode(refluxFreeWaterMolPerSecond);
        if (chemistry != null) result = 31 * result + chemistry.hashCode();
        if (!furtherFeeds.isEmpty()) result = 31 * result + furtherFeeds.hashCode();
        if (trayEfficiencies != null) result = 31 * result + trayEfficiencies.hashCode();
        return foaming == null ? result : 31 * result + foaming.hashCode();
    }

    @Override
    public String toString() {
        return "V3ColumnInput[packageId=" + packageId + ", assayId=" + assayId + ", componentCount="
                + componentBasis.componentCount() + ", stageCount=" + stageCount + ", feedStageNumber="
                + feedStageNumber + ", sideDraws=" + sideDraws + ", steamFeeds=" + steamFeeds
                + ", pumparounds=" + pumparounds
                + (refluxFreeWaterMolPerSecond == 0.0 ? "" : ", refluxFreeWater=" + refluxFreeWaterMolPerSecond)
                + (chemistry == null ? "" : ", chemistry=" + chemistry)
                + (furtherFeeds.isEmpty() ? "" : ", furtherFeeds=" + furtherFeeds)
                + (trayEfficiencies == null ? "" : ", trayEfficiencies=" + trayEfficiencies)
                + (foaming == null ? "" : ", foaming=" + foaming) + "]";
    }

    private static double[] copyAndValidateFeed(double[] feed, int componentCount) {
        feed = Objects.requireNonNull(feed, "feedComponentMolarFlowsMolPerSecond").clone();
        if (feed.length != componentCount) {
            throw new IllegalArgumentException("V3 feed vector does not match the component basis");
        }
        double total = 0.0;
        for (double flow : feed) {
            if (!Double.isFinite(flow) || flow < 0.0) {
                throw new IllegalArgumentException("V3 component feed flows must be finite and nonnegative");
            }
            total += flow;
        }
        if (!Double.isFinite(total) || total <= 0.0) {
            throw new IllegalArgumentException("V3 feed must contain a positive total component flow");
        }
        return feed;
    }

    private static List<V3ColumnSpecification> canonicalSpecifications(List<V3ColumnSpecification> specifications) {
        List<V3ColumnSpecification> copy = new ArrayList<>(Objects.requireNonNull(specifications, "specifications"));
        if (copy.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("V3 specifications cannot contain null");
        }
        copy.sort(Comparator.comparing(V3ColumnSpecification::controlledQuantity)
                .thenComparing(specification -> specification.getClass().getName()));
        return List.copyOf(copy);
    }

    private static List<V3SideDrawSpec> canonicalSideDraws(List<V3SideDrawSpec> sideDraws) {
        if (sideDraws == null || sideDraws.size() > MAX_SIDE_DRAWS || sideDraws.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("V3 side draws must be a non-null list of at most " + MAX_SIDE_DRAWS);
        }
        List<V3SideDrawSpec> copy = new ArrayList<>(sideDraws);
        copy.sort(Comparator.comparingInt(V3SideDrawSpec::trayNumber));
        for (int i = 1; i < copy.size(); i++) {
            if (copy.get(i - 1).trayNumber() == copy.get(i).trayNumber()) {
                throw new IllegalArgumentException("V3 permits only one side draw per tray");
            }
        }
        return List.copyOf(copy);
    }

    private static List<V3FeedSpec> canonicalFurtherFeeds(List<V3FeedSpec> feeds, int componentCount) {
        if (feeds == null || feeds.size() > MAX_FURTHER_FEEDS || feeds.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("V3 further feeds must be a non-null list of at most " + MAX_FURTHER_FEEDS);
        }
        if (feeds.stream().anyMatch(feed -> feed.componentMolarFlowsMolPerSecond().size() != componentCount)) {
            throw new IllegalArgumentException("V3 feed vector does not match the component basis");
        }
        List<V3FeedSpec> copy = new ArrayList<>(feeds);
        copy.sort(Comparator.comparingInt(V3FeedSpec::stageNumber));
        return List.copyOf(copy);
    }

    private static List<V3SteamFeedSpec> canonicalSteamFeeds(List<V3SteamFeedSpec> steamFeeds) {
        if (steamFeeds == null || steamFeeds.size() > MAX_STEAM_FEEDS || steamFeeds.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("V3 steam feeds must be a non-null list of at most " + MAX_STEAM_FEEDS);
        }
        List<V3SteamFeedSpec> copy = new ArrayList<>(steamFeeds);
        copy.sort(Comparator.comparingInt(V3SteamFeedSpec::stageNumber));
        for (int i = 1; i < copy.size(); i++) {
            if (copy.get(i - 1).stageNumber() == copy.get(i).stageNumber()) {
                throw new IllegalArgumentException("V3 permits only one steam feed per stage");
            }
        }
        return List.copyOf(copy);
    }

    private static List<V3PumparoundSpec> canonicalPumparounds(List<V3PumparoundSpec> pumparounds) {
        if (pumparounds == null || pumparounds.size() > MAX_PUMPAROUNDS || pumparounds.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("V3 pumparounds must be a non-null list of at most " + MAX_PUMPAROUNDS);
        }
        List<V3PumparoundSpec> copy = new ArrayList<>(pumparounds);
        copy.sort(Comparator.comparingInt(V3PumparoundSpec::returnTray)
                .thenComparingInt(V3PumparoundSpec::drawTray));
        for (int i = 1; i < copy.size(); i++) {
            if (copy.get(i - 1).returnTray() == copy.get(i).returnTray()
                    && copy.get(i - 1).drawTray() == copy.get(i).drawTray()) {
                throw new IllegalArgumentException("V3 permits only one pumparound per return/draw tray pair");
            }
        }
        return List.copyOf(copy);
    }

    private static String requireIdentifier(String value, String name) {
        value = Objects.requireNonNull(value, name);
        if (!value.matches("[a-z][a-z0-9_.:-]{0,127}")) {
            throw new IllegalArgumentException(name + " must be a stable identifier");
        }
        return value;
    }
}
