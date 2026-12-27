package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.column.v3.V3FeedSpec;
import com.wormzjl.icheme.science.column.v3.V3PumparoundSpec;
import com.wormzjl.icheme.science.column.v3.V3SideDrawSpec;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.column.v3.V3TrayHydraulicsSummary;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * A column design's operating point (batch 2026-10-28-column-operation, plan section 12, decision D7 of the 2026-10-26
 * plan): the values the column calculator solved the design at, which a built column starts from. The feed (package,
 * components by id, molar flows, temperature), the top pressure and the tray drop, the three specifications, and the
 * steam, draw and pumparound values in the order of the trays' own lists ({@link ColumnTrays#steam()}, {@link
 * ColumnTrays#draws()}, {@link ColumnTrays#pumparounds()}). An equipment fact: saved by name beside the trays, append-only;
 * a column built before the field has none and cannot run, as before.
 *
 * @param feed          the feed's component molar flows, mol/s, on {@code components}
 * @param stageDrop     the prescribed tray pressure drop, Pa (the calculator's; with a diameter the hydraulics replace it)
 * @param reboilerDuty  W, positive into the column
 * @param hydraulics    the clean hydraulic reference of this design, when available
 * @param solvent       an absorber's solvent (batch 2026-12-25-amine-absorption, shape fields 22), {@code feed} its gas; the condenser
 *                      temperature, reflux ratio and reboiler duty are then 0. Null for a column with a condenser
 */
public record ColumnOperatingPoint(String packageId, String assayId, List<String> components, List<Double> feed, double feedTemperature,
                                   double topPressure, double stageDrop, double condenserTemperature, double refluxRatio, double reboilerDuty,
                                   List<Steam> steam, List<Double> draws, List<Pumparound> pumparounds, @Nullable DesignHydraulics hydraulics, @Nullable Solvent solvent) {
    /** An absorber's solvent: its molar flows, mol/s, on the point's components, and its temperature, K. */
    public record Solvent(List<Double> flows, double temperature) {
        public Solvent {
            flows = List.copyOf(flows);
            double total = 0;
            for (double f : flows) {
                if (!(f >= 0) || !Double.isFinite(f)) throw new IllegalArgumentException("A solvent rate is finite and not negative");
                total += f;
            }
            if (!(total > 0) || !(temperature > 0) || !Double.isFinite(temperature)) throw new IllegalArgumentException("A solvent has a rate and a temperature above 0");
        }

        /** The flows, mol/s. */
        public double[] rates() {
            return flows.stream().mapToDouble(Double::doubleValue).toArray();
        }
    }

    /** Longest package, assay and component id the point keeps. */
    public static final int MAX_ID = 128;

    /** An accepted clean tray stack. The limiting tray uses the display count, in which the condenser is tray 1; an absorber's top tray is. */
    public record DesignHydraulics(double diameter, double totalPressureDropPascal, double maximumFloodFraction, int maximumFloodTray) {
        public DesignHydraulics {
            if (!Double.isFinite(diameter) || diameter < EquipmentShape.MIN_DIAMETER || diameter > EquipmentShape.MAX_COLUMN_DIAMETER
                    || diameter * 2 != Math.rint(diameter * 2)
                    || !Double.isFinite(totalPressureDropPascal) || totalPressureDropPascal < 0
                    || !Double.isFinite(maximumFloodFraction) || maximumFloodFraction < 0
                    || maximumFloodTray < 1 || maximumFloodTray > ColumnTrays.MAX_TRAYS + 1)
                throw new IllegalArgumentException("Invalid clean design hydraulics");
        }

        /** The accepted summary when it matches the entire design input at the diameter the constructor will build. */
        public static @Nullable DesignHydraulics matching(V3ColumnInput design, V3ColumnInput accepted, @Nullable V3TrayHydraulicsSummary summary) {
            // The strong ions in the run's water are the feed's, not the design's.
            if (design.chemistry() != null && accepted.chemistry() != null) accepted = accepted.withChemistry(design.chemistry());
            // The run works out what foams the solvent, and an absorber's its efficiencies; a design states neither.
            if (design.foaming() == null && accepted.chemistry() != null) accepted = accepted.withFoaming(null);
            if (design.absorber() && accepted.absorber()) accepted = accepted.withTrayEfficiencies(null).withFoaming(null);
            double built = ColumnDesign.builtDiameter(design.columnDiameterMetres());
            if (summary == null || !design.usesTrayHydraulics() || summary.columnDiameterMetres() != built || summary.maximumFloodTray() > design.stageCount()
                    || design.returnsRefluxFreeWater() || !design.withSteamOnAxis().withColumnDiameter(built).equals(accepted.withSteamOnAxis()))
                return null;
            return new DesignHydraulics(built, summary.totalPressureDropPascal(), summary.maximumFloodFraction(), design.trayNumber(summary.maximumFloodTray()));
        }
    }

    /** An operating point with no accepted clean hydraulic reference. */
    public ColumnOperatingPoint(String packageId, String assayId, List<String> components, List<Double> feed, double feedTemperature,
                                double topPressure, double stageDrop, double condenserTemperature, double refluxRatio, double reboilerDuty,
                                List<Steam> steam, List<Double> draws, List<Pumparound> pumparounds) {
        this(packageId, assayId, components, feed, feedTemperature, topPressure, stageDrop, condenserTemperature, refluxRatio, reboilerDuty,
                steam, draws, pumparounds, null, null);
    }

    /** A steam feed's rate, mol/s, and temperature, K. */
    public record Steam(double flow, double temperature) {
        public Steam {
            if (!(flow > 0) || !Double.isFinite(flow) || !(temperature > 0) || !Double.isFinite(temperature))
                throw new IllegalArgumentException("A steam feed has a rate and a temperature above 0");
        }
    }

    /** A pumparound's duty, W (negative: cooling), and where it is placed in its zone. */
    public record Pumparound(double duty, V3PumparoundSpec.Split split) {
        public Pumparound {
            Objects.requireNonNull(split, "split");
            if (!Double.isFinite(duty) || duty == 0) throw new IllegalArgumentException("A pumparound has a finite duty other than 0");
        }
    }

    public ColumnOperatingPoint {
        Objects.requireNonNull(packageId, "packageId");
        Objects.requireNonNull(assayId, "assayId");
        components = List.copyOf(components);
        feed = List.copyOf(feed);
        steam = List.copyOf(steam);
        draws = List.copyOf(draws);
        pumparounds = List.copyOf(pumparounds);
        if (packageId.isEmpty() || packageId.length() > MAX_ID || assayId.length() > MAX_ID)
            throw new IllegalArgumentException("A package id of 1 to " + MAX_ID + " characters");
        if (components.isEmpty() || components.size() > V3ComponentBasis.MAX_COMPONENTS || components.size() != feed.size())
            throw new IllegalArgumentException("One feed rate per component, 1 to " + V3ComponentBasis.MAX_COMPONENTS);
        if (new java.util.HashSet<>(components).size() != components.size()) throw new IllegalArgumentException("A component named twice");
        double total = 0;
        for (var id : components) if (id.isEmpty() || id.length() > MAX_ID) throw new IllegalArgumentException("A component id of 1 to " + MAX_ID + " characters");
        for (double f : feed) {
            if (!(f >= 0) || !Double.isFinite(f)) throw new IllegalArgumentException("A feed rate is finite and not negative");
            total += f;
        }
        if (!(total > 0)) throw new IllegalArgumentException("The feed has a rate above 0");
        for (double d : draws) if (!(d > 0) || !Double.isFinite(d)) throw new IllegalArgumentException("A side draw has a rate above 0");
        for (double v : new double[] {feedTemperature, topPressure, solvent == null ? condenserTemperature : 1})
            if (!(v > 0) || !Double.isFinite(v)) throw new IllegalArgumentException("The feed temperature, top pressure and condenser temperature are above 0");
        if (solvent != null && (solvent.flows().size() != components.size() || condenserTemperature != 0 || refluxRatio != 0 || reboilerDuty != 0
                || !(steam.isEmpty() && draws.isEmpty() && pumparounds.isEmpty()))) throw new IllegalArgumentException("An absorber's point has a solvent rate per component and no condenser, reflux, reboiler, steam, draw or pumparound");
        if (!(stageDrop >= 0) || !Double.isFinite(stageDrop) || !(refluxRatio >= 0) || !Double.isFinite(refluxRatio) || !Double.isFinite(reboilerDuty))
            throw new IllegalArgumentException("A tray drop and a reflux ratio of 0 or more and a finite reboiler duty");
    }

    /**
     * The operating point of a calculator input. Its trays' liquid is not held: its components say it ({@link #water}). A
     * column that returns all of its condensate has no reflux ratio, held as 0. An absorber's first feed is its solvent, its second
     * the gas the point calls its feed.
     */
    public static ColumnOperatingPoint of(V3ColumnInput input) {
        if (beyond(input) != null) throw new IllegalArgumentException("A column with " + beyond(input) + " cannot be held as an operating point yet");
        var feed = new ArrayList<Double>();
        for (double f : input.feedComponentMolarFlowsMolPerSecond()) feed.add(f);
        if (input.absorber()) {
            var gas = input.furtherFeeds().getFirst();
            return new ColumnOperatingPoint(input.packageId(), input.assayId(), input.componentBasis().componentIds(), gas.componentMolarFlowsMolPerSecond(), gas.temperatureKelvin(),
                    input.topPressurePascal(), input.stagePressureDropPascal(), 0, 0, 0, List.of(), List.of(), List.of(), null, new Solvent(feed, input.feedTemperatureKelvin()));
        }
        return new ColumnOperatingPoint(input.packageId(), input.assayId(), input.componentBasis().componentIds(), feed, input.feedTemperatureKelvin(),
                input.topPressurePascal(), input.stagePressureDropPascal(), spec(input, V3ColumnSpecification.CondenserOutletTemperature.class),
                Condensate.of(input) == Condensate.RETURNED ? 0 : spec(input, V3ColumnSpecification.OrganicRefluxRatio.class), spec(input, V3ColumnSpecification.ReboilerDuty.class),
                input.steamFeeds().stream().map(s -> new Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin())).toList(),
                input.sideDraws().stream().map(V3SideDrawSpec::molarFlowMolPerSecond).toList(),
                input.pumparounds().stream().map(p -> new Pumparound(p.dutyWatts(), p.split())).toList());
    }

    /** The same operating point with its clean reference replaced. A null reference means no accepted comparison. */
    public ColumnOperatingPoint withHydraulics(@Nullable DesignHydraulics next) {
        if (Objects.equals(hydraulics, next)) return this;
        return new ColumnOperatingPoint(packageId, assayId, components, feed, feedTemperature, topPressure, stageDrop, condenserTemperature,
                refluxRatio, reboilerDuty, steam, draws, pumparounds, next, solvent);
    }

    /** A clean reference for this exact built diameter. */
    public @Nullable DesignHydraulics hydraulicsAt(double builtDiameter) {
        return hydraulics != null && hydraulics.diameter() == builtDiameter ? hydraulics : null;
    }

    /** Whether the setpoints and, when present, the limiting tray fit {@code trays}. */
    public boolean fits(ColumnTrays trays) {
        return steam.size() == trays.steam().size() && draws.size() == trays.draws().size() && pumparounds.size() == trays.pumparounds().size()
                && trays.feed() <= trays.trays() + 1 && (hydraulics == null || hydraulics.maximumFloodTray() <= trays.trays() + 1);
    }

    /**
     * What of {@code input} a player's column, its design and its sheet do not carry, in words; null for a request they carry
     * whole. Each of them refuses the others.
     */
    public static @Nullable String beyond(V3ColumnInput input) {
        if (input.foaming() != null) return "foaming";
        if (!input.absorber()) return input.withChemistry(null).beyondThePlantForm();
        if (input.trayEfficiencies() != null) return "tray efficiency";
        return input.feedStageNumber() == 1 && input.furtherFeeds().size() == 1 && input.furtherFeeds().getFirst().stageNumber() == input.stageCount() + 1 ? null
                : "feeds elsewhere than a solvent on the top tray and a gas under the last";
    }

    /** Whether the trays this point was solved on hold water: an oil's list names none but beside an alcohol, whose water is the package's own. */
    public boolean water() {
        return com.wormzjl.icheme.science.plant.column.WaterTrays.may(com.wormzjl.icheme.science.material.MaterialRuntime.current(), packageId, components,
                (solvent == null ? feed : solvent.flows()).stream().mapToDouble(Double::doubleValue).toArray());
    }

    /** Whether the network carries this point's feed in fewer moles than its axis counts: an amine in water binds its gas. */
    public boolean bindsGas() {
        return solvent == null && components.contains("Water") && com.wormzjl.icheme.science.column.v3.V3Chemistry.amineOf(components) != null;
    }

    /** The calculator input of this point on {@code trays} at {@code diameter}, m. */
    public V3ColumnInput input(ColumnTrays trays, double diameter) {
        if (!fits(trays)) throw new IllegalArgumentException("The operating point does not fit the trays");
        var steamFeeds = new ArrayList<V3SteamFeedSpec>();
        for (int i = 0; i < steam.size(); i++) steamFeeds.add(new V3SteamFeedSpec(trays.steam().get(i), steam.get(i).flow(), steam.get(i).temperature()));
        var sideDraws = new ArrayList<V3SideDrawSpec>();
        for (int i = 0; i < draws.size(); i++) sideDraws.add(new V3SideDrawSpec(trays.draws().get(i), draws.get(i)));
        var pas = new ArrayList<V3PumparoundSpec>();
        for (int i = 0; i < pumparounds.size(); i++)
            pas.add(new V3PumparoundSpec(trays.pumparounds().get(i).ret(), trays.pumparounds().get(i).draw(), pumparounds.get(i).duty(), pumparounds.get(i).split()));
        var condensate = trays.components() == null ? Condensate.PARTED : trays.components().condensate();
        var chemistry = water() ? com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER : null;
        double[] flows = feed.stream().mapToDouble(Double::doubleValue).toArray();
        if (solvent != null) return new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, packageId, assayId, new V3ComponentBasis(components), solvent.rates(), solvent.temperature(),
                trays.trays(), 1, topPressure, stageDrop, List.of(new V3ColumnSpecification.Absorber()), List.of(), List.of(), List.of(), diameter, 0,
                chemistry, List.of(new V3FeedSpec(trays.trays() + 1, feedTemperature, flows)));
        return new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, packageId, assayId, new V3ComponentBasis(components), flows, feedTemperature, trays.trays(), trays.feed(),
                topPressure, stageDrop, List.of(new V3ColumnSpecification.CondenserOutletTemperature(condenserTemperature),
                condensate.reflux(refluxRatio), new V3ColumnSpecification.ReboilerDuty(reboilerDuty)),
                sideDraws, steamFeeds, pas, diameter).withChemistry(chemistry);
    }

    /** The mass, kg/s, of {@code flows}, mol/s on the point's components, by the package's molar masses. */
    public double massFlow(List<Double> flows) {
        var held = com.wormzjl.icheme.science.material.MaterialRuntime.current().requirePackage(packageId);
        double mass = 0;
        for (int i = 0; i < flows.size(); i++) {
            String id = components.get(i);
            if (flows.get(i) > 0) mass += flows.get(i) * (id.equals("Water") ? held.water().molarMass() : held.properties().stream().filter(p -> p.component().equals(id)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(id + " is outside package " + packageId)).molecularWeight());
        }
        return mass;
    }

    /** The feed's total molar rate, mol/s. */
    public double feedRate() {
        return feed.stream().mapToDouble(Double::doubleValue).sum();
    }

    private static double spec(V3ColumnInput input, Class<? extends V3ColumnSpecification> type) {
        for (var s : input.specifications()) {
            if (!type.isInstance(s)) continue;
            if (s instanceof V3ColumnSpecification.CondenserOutletTemperature t) return t.kelvin();
            if (s instanceof V3ColumnSpecification.OrganicRefluxRatio r) return r.ratio();
            if (s instanceof V3ColumnSpecification.ReboilerDuty q) return q.watts();
        }
        throw new IllegalArgumentException("The input has no " + type.getSimpleName());
    }
}
