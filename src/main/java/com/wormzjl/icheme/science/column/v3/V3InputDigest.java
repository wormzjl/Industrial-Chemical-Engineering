package com.wormzjl.icheme.science.column.v3;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import com.wormzjl.icheme.science.column.v3.thermo.V3WaterProperties;
import com.wormzjl.icheme.science.masstransfer.FoamingLaw;

/** SHA-256 digest of the resolved scientific input and explicitly supplied revision identifiers. */
public record V3InputDigest(String hexadecimalSha256) {
    public V3InputDigest {
        hexadecimalSha256 = Objects.requireNonNull(hexadecimalSha256, "hexadecimalSha256");
        if (!hexadecimalSha256.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("V3 input digest must be a lowercase SHA-256 hex value");
        }
    }

    public static V3InputDigest of(
            V3ColumnProblem problem, String formulationRevision, String propertyDataRevision,
            String assumptionsRevision) {
        return of(problem, formulationRevision, propertyDataRevision, assumptionsRevision, 0.0);
    }

    /**
     * Identifies an authored cutoff request, including when its attempt ultimately retries untruncated.
     * Zero preserves the existing digest byte stream; a positive cutoff is hashed as a named field.
     */
    public static V3InputDigest of(
            V3ColumnProblem problem, String formulationRevision, String propertyDataRevision,
            String assumptionsRevision, double stageTraceCutoffMoleFraction) {
        return of(problem, formulationRevision, propertyDataRevision, assumptionsRevision,
                stageTraceCutoffMoleFraction, V3ConvergenceEvidence.MAXIMUM_LOG_FLOW_CHANGE);
    }

    /**
     * Identifies an authored cutoff request and an authored convergence closure.
     *
     * <p>The frozen default closure preserves the existing digest byte stream exactly; a looser one is hashed
     * as a named field, because the accepted state it admits is a different state.</p>
     */
    public static V3InputDigest of(
            V3ColumnProblem problem, String formulationRevision, String propertyDataRevision,
            String assumptionsRevision, double stageTraceCutoffMoleFraction, double closureTolerance) {
        V3TruncationSupport.requireCutoff(stageTraceCutoffMoleFraction);
        V3ConvergenceEvidence.requireClosure(closureTolerance);
        problem = Objects.requireNonNull(problem, "problem");
        MessageDigest digest = sha256();
        put(digest, "v3-input-digest-schema", V3ColumnInput.SCHEMA_VERSION);
        put(digest, "formulation-revision", revision(formulationRevision, "formulationRevision", 128));
        put(digest, "property-data-revision", revision(propertyDataRevision, "propertyDataRevision",
                com.wormzjl.icheme.science.material.MaterialCatalog.MAX_IDENTITY));
        put(digest, "assumptions-revision", revision(assumptionsRevision, "assumptionsRevision", 128));
        if (stageTraceCutoffMoleFraction > 0.0) {
            put(digest, "stage-trace-cutoff-mole-fraction-bits", canonicalBits(stageTraceCutoffMoleFraction));
        }
        if (closureTolerance > V3ConvergenceEvidence.MAXIMUM_LOG_FLOW_CHANGE) {
            put(digest, "convergence-closure-bits", canonicalBits(closureTolerance));
        }
        V3ColumnInput input = problem.input();
        put(digest, "input-schema", input.schemaVersion());
        put(digest, "package-id", input.packageId());
        put(digest, "assay-id", input.assayId());
        put(digest, "component-count", input.componentBasis().componentCount());
        for (String componentId : input.componentBasis().componentIds()) put(digest, "component-id", componentId);
        for (double flow : input.feedComponentMolarFlowsMolPerSecond()) put(digest, "feed-flow-bits", canonicalBits(flow));
        put(digest, "feed-temperature-bits", canonicalBits(input.feedTemperatureKelvin()));
        put(digest, "tray-count", input.stageCount());
        put(digest, "feed-tray", input.feedStageNumber());
        for (V3SideDrawSpec draw : input.sideDraws()) {
            put(digest, "side-draw-tray", draw.trayNumber());
            put(digest, "side-draw-rate-bits", canonicalBits(draw.molarFlowMolPerSecond()));
        }
        // Empty-list placement is intentional: dry digests retain their historical byte stream.
        if (!input.steamFeeds().isEmpty()) {
            put(digest, "water-data-revision", V3WaterProperties.revision());
            for (V3SteamFeedSpec steam : input.steamFeeds()) {
                put(digest, "steam-stage", steam.stageNumber());
                put(digest, "steam-rate-bits", canonicalBits(steam.molarFlowMolPerSecond()));
                put(digest, "steam-temperature-bits", canonicalBits(steam.temperatureKelvin()));
            }
            // Only a column that returns water with its reflux adds it, so every other digest keeps its bytes.
            if (input.returnsRefluxFreeWater()) {
                put(digest, "reflux-free-water-bits", canonicalBits(input.refluxFreeWaterMolPerSecond()));
            }
        }
        // Empty-list placement is intentional: heat-free digests retain their historical byte stream.
        if (!input.pumparounds().isEmpty()) {
            put(digest, "pumparound-split-rule-revision", V3PumparoundSpec.SPLIT_RULE_REVISION);
            for (V3PumparoundSpec pumparound : input.pumparounds()) {
                put(digest, "pumparound-return", pumparound.returnTray());
                put(digest, "pumparound-draw", pumparound.drawTray());
                put(digest, "pumparound-duty-bits", canonicalBits(pumparound.dutyWatts()));
                put(digest, "pumparound-split", pumparound.split().name());
            }
        }
        // Only a column with chemistry adds it, so every other digest keeps its bytes.
        if (input.chemistry() != null && input.chemistry().kind() == V3Chemistry.Kind.SOUR_WATER) {
            put(digest, "chemistry-sour-water-revision", V3Chemistry.REVISION);
            put(digest, "chemistry-strong-anion-bits", canonicalBits(input.chemistry().sourWater().strongAnion()));
            put(digest, "chemistry-strong-cation-bits", canonicalBits(input.chemistry().sourWater().strongCation()));
        } else if (input.chemistry() != null) {
            put(digest, "chemistry-revision", V3Chemistry.REVISION);
            put(digest, "chemistry-amine", input.chemistry().amineId());
            put(digest, "chemistry-strong-anion-bits", canonicalBits(input.chemistry().strongAnionPerAmine()));
        }
        for (V3FeedSpec feed : input.furtherFeeds()) {
            put(digest, "further-feed-stage", feed.stageNumber());
            put(digest, "further-feed-temperature-bits", canonicalBits(feed.temperatureKelvin()));
            for (double flow : feed.componentMolarFlowsMolPerSecond()) put(digest, "further-feed-flow-bits", canonicalBits(flow));
        }
        if (input.trayEfficiencies() != null) {
            for (String component : input.trayEfficiencies().componentIds()) put(digest, "tray-efficiency-component", component);
            for (List<Double> tray : input.trayEfficiencies().trays()) {
                for (double value : tray) put(digest, "tray-efficiency-bits", canonicalBits(value));
            }
        }
        if (input.foaming() != null) {
            V3Foaming foaming = input.foaming();
            put(digest, "foaming-law-revision", FoamingLaw.REVISION);
            for (double value : new double[] {foaming.oil(), foaming.salts(), foaming.degradedAmine(), foaming.solids(), foaming.cleanFactor(),
                    foaming.carriedOverMolPerSecond()}) put(digest, "foaming-bits", canonicalBits(value));
            put(digest, "foaming-mist-pad", foaming.mistPad() ? 1 : 0);
            for (double load : foaming.condensingOil()) put(digest, "foaming-condensing-oil-bits", canonicalBits(load));
        }
        put(digest, "top-pressure-bits", canonicalBits(input.topPressurePascal()));
        put(digest, "stage-drop-bits", canonicalBits(input.stagePressureDropPascal()));
        // Placement and the positive guard are intentional: a prescribed-drop request keeps its historical byte
        // stream, while a hydraulics request is identified by its diameter and by the correlation that marched
        // the profile, because the same diameter under a revised correlation is a different accepted state.
        if (input.usesTrayHydraulics()) {
            put(digest, "column-diameter-bits", canonicalBits(input.columnDiameterMetres()));
            put(digest, "tray-hydraulics-revision", V3TrayHydraulics.CORRELATION_REVISION);
        }
        put(digest, "condenser-branch", problem.topology().condenserPhaseBranch().name());
        for (V3ColumnSpecification specification : input.specifications()) {
            put(digest, "control", specification.controlledQuantity().name());
            switch (specification) {
                case V3ColumnSpecification.CondenserOutletTemperature temperature ->
                        put(digest, "control-bits", canonicalBits(temperature.kelvin()));
                case V3ColumnSpecification.OrganicRefluxRatio reflux ->
                        put(digest, "control-bits", canonicalBits(reflux.ratio()));
                case V3ColumnSpecification.TotalReflux total -> put(digest, "control-form", "TOTAL_REFLUX");
                case V3ColumnSpecification.Absorber absorber -> put(digest, "control-form", "ABSORBER");
                case V3ColumnSpecification.ReboilerDuty duty -> put(digest, "control-bits", canonicalBits(duty.watts()));
            }
        }
        for (double pressure : problem.nodePressuresPascal()) put(digest, "node-pressure-bits", canonicalBits(pressure));
        return new V3InputDigest(HexFormat.of().formatHex(digest.digest()));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("A Java runtime without SHA-256 is unsupported", exception);
        }
    }

    /** A revision tag of the formulation or the assumptions, or the property data's identity, a package's composed revisions. */
    private static String revision(String value, String name, int maximumLength) {
        value = Objects.requireNonNull(value, name);
        if (value.isBlank() || value.length() > maximumLength) throw new IllegalArgumentException(name + " is outside the bounded contract");
        return value;
    }

    private static long canonicalBits(double value) {
        return Double.doubleToLongBits(value == 0.0 ? 0.0 : value);
    }

    private static void put(MessageDigest digest, String name, String value) {
        put(digest, name, value.getBytes(StandardCharsets.UTF_8));
    }

    private static void put(MessageDigest digest, String name, int value) {
        put(digest, name, Integer.toString(value));
    }

    private static void put(MessageDigest digest, String name, long value) {
        put(digest, name, Long.toUnsignedString(value));
    }

    private static void put(MessageDigest digest, String name, byte[] value) {
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        digest.update((byte) nameBytes.length);
        digest.update(nameBytes);
        digest.update((byte) (value.length >>> 24));
        digest.update((byte) (value.length >>> 16));
        digest.update((byte) (value.length >>> 8));
        digest.update((byte) value.length);
        digest.update(value);
    }
}
