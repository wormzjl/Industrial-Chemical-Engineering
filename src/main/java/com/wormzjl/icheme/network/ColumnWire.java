package com.wormzjl.icheme.network;

import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.column.v3.V3ColumnDisplayResult;
import com.wormzjl.icheme.science.column.v3.V3ColumnDutyLedger;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3PumparoundSpec;
import com.wormzjl.icheme.science.column.v3.V3SideDrawSpec;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.column.v3.V3FeedSpec;
import com.wormzjl.icheme.science.column.v3.V3Foaming;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification.ControlledQuantity;
import com.wormzjl.icheme.science.column.v3.V3ColumnStreamProperties;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;

/**
 * A column's input, component choices and display result on the wire (batch 2026-11-02-process-simulator): what a constructor's template, a Save design and a run's stored
 * results send. Each decoder bounds what it reads. Wire formats need no compatibility work.
 */
public final class ColumnWire {
    private static final int MAX_IDENTIFIER_LENGTH = 128;
    private static final int MAX_COMPONENT_IDENTIFIER_LENGTH = 64;
    private static final int MAX_REVISION_LENGTH = 128;
    private static final int MAX_STREAM_LABEL_LENGTH = 48;
    private static final int MAX_PHASE_LENGTH = 16;
    // Smallest encoding every declared element of a bounded list can occupy: a VarInt is at least one byte and a
    // double is exactly eight. A declared count that cannot fit in the remaining bytes is a forged length, not a
    // short read, so the decoder rejects it before allocating the list.
    private static final int SIDE_DRAW_MINIMUM_BYTES = 9;
    private static final int STEAM_FEED_MINIMUM_BYTES = 17;
    private static final int PUMPAROUND_MINIMUM_BYTES = 11;

    private ColumnWire() {}

    /** The components a Save design names. */
    static void writeChoices(RegistryFriendlyByteBuf buffer, ColumnComponents.Choices choices) {
        buffer.writeEnum(choices.condenser());
        buffer.writeEnum(choices.refluxPump());
        writePumps(buffer, choices.pumparoundPumps());
        // The member counts (S3b): the condenser's, the kettle's, each pumparound cooler's, then the water trim's.
        var units = choices.units();
        buffer.writeVarInt(units.condenser());
        buffer.writeVarInt(units.kettle());
        buffer.writeVarInt(units.coolers().size());
        for (int count : units.coolers()) buffer.writeVarInt(count);
        buffer.writeVarInt(units.trim());
        var types=choices.exchangers();
        buffer.writeEnum(types.condenser());buffer.writeEnum(types.trim());buffer.writeVarInt(types.coolers().size());
        for(var type:types.coolers())buffer.writeEnum(type);
        buffer.writeEnum(choices.vacuum());
        // Each pumparound's cooler kind (steam generation WP6), by its enum.
        buffer.writeVarInt(choices.coolerKinds().size());
        for(var kind:choices.coolerKinds())buffer.writeEnum(kind);
        // What the column runs on (batch 2026-12-25-amine-absorption), by its enum.
        buffer.writeEnum(choices.service());
    }

    static ColumnComponents.Choices readChoices(RegistryFriendlyByteBuf buffer) {
        var condenser = readKind(buffer, ColumnComponents.Condenser.class);
        var reflux = readKind(buffer, ColumnComponents.Pump.class);
        var pumps = readPumps(buffer);
        int condenserUnits = buffer.readVarInt(), kettleUnits = buffer.readVarInt();
        int coolers = readCount(buffer, ColumnTrays.MAX_PUMPAROUNDS, "pumparound cooler", 1);
        var counts = new ArrayList<Integer>(coolers);
        for (int i = 0; i < coolers; i++) counts.add(buffer.readVarInt());
        int trimUnits = buffer.readVarInt();
        var condenserType=readKind(buffer,com.wormzjl.icheme.science.equipment.ExchangerType.class);
        var trimType=readKind(buffer,com.wormzjl.icheme.science.equipment.ExchangerType.class);
        int typeCount=readCount(buffer,ColumnTrays.MAX_PUMPAROUNDS,"pumparound exchanger type",1);
        var types=new ArrayList<com.wormzjl.icheme.science.equipment.ExchangerType>(typeCount);
        for(int i=0;i<typeCount;i++)types.add(readKind(buffer,com.wormzjl.icheme.science.equipment.ExchangerType.class));
        var vacuum=readKind(buffer,ColumnComponents.Vacuum.class);
        int kindCount=readCount(buffer,ColumnTrays.MAX_PUMPAROUNDS,"pumparound cooler kind",1);
        var kinds=new ArrayList<ColumnComponents.CoolerKind>(kindCount);
        for(int i=0;i<kindCount;i++)kinds.add(readKind(buffer,ColumnComponents.CoolerKind.class));
        var service=readKind(buffer,com.wormzjl.icheme.science.equipment.ColumnService.class);
        try {
            return new ColumnComponents.Choices(condenser, reflux, pumps, new ColumnComponents.Units(condenserUnits, kettleUnits, counts, trimUnits),
                    new ColumnComponents.Exchangers(condenserType,trimType,types),vacuum,kinds,service);
        } catch (IllegalArgumentException invalid) {
            throw new DecoderException(invalid.getMessage());
        }
    }

    private static void writePumps(RegistryFriendlyByteBuf buffer, List<ColumnComponents.Pump> pumps) {
        buffer.writeVarInt(pumps.size());
        for (var pump : pumps) buffer.writeEnum(pump);
    }

    private static List<ColumnComponents.Pump> readPumps(RegistryFriendlyByteBuf buffer) {
        int count = readCount(buffer, ColumnTrays.MAX_PUMPAROUNDS, "pumparound pump", 1);
        var pumps = new ArrayList<ColumnComponents.Pump>(count);
        for (int i = 0; i < count; i++) pumps.add(readKind(buffer, ColumnComponents.Pump.class));
        return pumps;
    }

    private static <E extends Enum<E>> E readKind(RegistryFriendlyByteBuf buffer, Class<E> type) {
        int ordinal = buffer.readVarInt();
        E[] kinds = type.getEnumConstants();
        if (ordinal < 0 || ordinal >= kinds.length) throw new DecoderException("Unknown V3 " + type.getSimpleName());
        return kinds[ordinal];
    }

    /** A saved design: the trays, the diameter and the components. */
    static void writeInput(RegistryFriendlyByteBuf buffer, V3ColumnInput input) {
        var amine = input.chemistry() != null && input.chemistry().kind() == V3Chemistry.Kind.AMINE_SOLVENT ? input.chemistry() : null;
        var sour = input.chemistry() == null ? null : input.chemistry().sourWater();
        String beyond = input.trayEfficiencies() != null ? "tray efficiency" : null;
        if (beyond != null) throw new EncoderException("The column's wire form has no " + beyond);
        buffer.writeVarInt(input.schemaVersion());
        buffer.writeUtf(input.packageId(), MAX_IDENTIFIER_LENGTH);
        buffer.writeUtf(input.assayId(), MAX_IDENTIFIER_LENGTH);
        buffer.writeVarInt(input.componentBasis().componentCount());
        for (String componentId : input.componentBasis().componentIds()) {
            buffer.writeUtf(componentId, MAX_COMPONENT_IDENTIFIER_LENGTH);
        }
        double[] flows = input.feedComponentMolarFlowsMolPerSecond();
        buffer.writeVarInt(flows.length);
        for (double flow : flows) buffer.writeDouble(flow);
        buffer.writeDouble(input.feedTemperatureKelvin());
        buffer.writeVarInt(input.stageCount());
        buffer.writeVarInt(input.feedStageNumber());
        buffer.writeDouble(input.topPressurePascal());
        buffer.writeDouble(input.stagePressureDropPascal());
        buffer.writeDouble(input.columnDiameterMetres());
        buffer.writeVarInt(input.specifications().size());
        for (V3ColumnSpecification specification : input.specifications()) {
            buffer.writeUtf(specification instanceof V3ColumnSpecification.TotalReflux ? TOTAL_REFLUX : specification instanceof V3ColumnSpecification.Absorber ? ABSORBER : specification.controlledQuantity().name(), MAX_COMPONENT_IDENTIFIER_LENGTH);
            buffer.writeDouble(specificationValue(specification));
        }
        buffer.writeVarInt(input.sideDraws().size());
        for (V3SideDrawSpec draw : input.sideDraws()) {
            buffer.writeVarInt(draw.trayNumber());
            buffer.writeDouble(draw.molarFlowMolPerSecond());
        }
        buffer.writeVarInt(input.steamFeeds().size());
        for (V3SteamFeedSpec steam : input.steamFeeds()) {
            buffer.writeVarInt(steam.stageNumber());
            buffer.writeDouble(steam.molarFlowMolPerSecond());
            buffer.writeDouble(steam.temperatureKelvin());
        }
        buffer.writeVarInt(input.pumparounds().size());
        for (V3PumparoundSpec pumparound : input.pumparounds()) {
            buffer.writeVarInt(pumparound.returnTray());
            buffer.writeVarInt(pumparound.drawTray());
            // The signed duty crosses the wire exactly as authored; a cooling pumparound stays negative.
            buffer.writeDouble(pumparound.dutyWatts());
            buffer.writeVarInt(pumparound.split().ordinal());
        }
        // What few columns have, named by one byte of flags (batch 2026-12-25-amine-absorption), so that a column without them ends in a 0:
        // an amine solvent's chemistry, the amine and its strong acid's anion; an absorber's gas beside its solvent; what foams a solvent as its run worked it out; a sour water's two strong ions.
        var foaming = input.foaming();
        buffer.writeByte((amine != null ? HAS_AMINE : 0) | (input.furtherFeeds().isEmpty() ? 0 : HAS_FURTHER_FEEDS) | (foaming != null ? HAS_FOAMING : 0) | (sour != null ? HAS_SOUR_WATER : 0));
        if (amine != null) {
            buffer.writeUtf(amine.amineId(), MAX_COMPONENT_IDENTIFIER_LENGTH);
            buffer.writeDouble(amine.strongAnionPerAmine());
        }
        if (!input.furtherFeeds().isEmpty()) buffer.writeVarInt(input.furtherFeeds().size());
        for (V3FeedSpec feed : input.furtherFeeds()) {
            buffer.writeVarInt(feed.stageNumber());
            buffer.writeDouble(feed.temperatureKelvin());
            for (double flow : feed.componentMolarFlowsMolPerSecond()) buffer.writeDouble(flow);
        }
        if (foaming != null) {
            for (double value : new double[] {foaming.oil(), foaming.salts(), foaming.degradedAmine(), foaming.solids(), foaming.cleanFactor(), foaming.carriedOverMolPerSecond()}) buffer.writeDouble(value);
            buffer.writeBoolean(foaming.mistPad());
            buffer.writeVarInt(foaming.condensingOil().size());
            for (double load : foaming.condensingOil()) buffer.writeDouble(load);
        }
        if (sour != null) {
            buffer.writeDouble(sour.strongAnion());
            buffer.writeDouble(sour.strongCation());
        }
    }

    /** The flags of what a column's input ends with. */
    private static final int HAS_AMINE = 1, HAS_FURTHER_FEEDS = 2, HAS_FOAMING = 4, HAS_SOUR_WATER = 8;
    /** What stands for the reflux ratio's quantity in a column that returns all of its condensate; its value is 0. */
    private static final String TOTAL_REFLUX = "TOTAL_REFLUX";
    /** The one specification of a column without a condenser; its value is 0. */
    private static final String ABSORBER = "ABSORBER";

    static V3ColumnInput readInput(RegistryFriendlyByteBuf buffer) {
        try {
            int schemaVersion = buffer.readVarInt();
            if (schemaVersion != V3ColumnInput.SCHEMA_VERSION) throw new DecoderException("Unsupported V3 input schema");
            String packageId = buffer.readUtf(MAX_IDENTIFIER_LENGTH);
            String assayId = buffer.readUtf(MAX_IDENTIFIER_LENGTH);
            int componentCount = readCount(buffer, V3ComponentBasis.MAX_COMPONENTS, "component");
            if (componentCount < 1) throw new DecoderException("V3 component axis is empty");
            List<String> componentIds = new ArrayList<>(componentCount);
            for (int index = 0; index < componentCount; index++) {
                componentIds.add(buffer.readUtf(MAX_COMPONENT_IDENTIFIER_LENGTH));
            }
            int flowCount = readCount(buffer, V3ComponentBasis.MAX_COMPONENTS, "feed flow");
            if (flowCount != componentCount) throw new DecoderException("V3 feed-flow axis disagrees with components");
            double[] flows = new double[flowCount];
            for (int index = 0; index < flowCount; index++) flows[index] = finite(buffer.readDouble(), "feed flow");
            double feedTemperature = finite(buffer.readDouble(), "feed temperature");
            int stages = buffer.readVarInt();
            int feedStage = buffer.readVarInt();
            double topPressure = finite(buffer.readDouble(), "top pressure");
            double pressureDrop = finite(buffer.readDouble(), "pressure drop");
            double columnDiameter = finite(buffer.readDouble(), "column diameter");
            int specificationCount = readCount(buffer, 3, "specification");
            if (specificationCount != 3 && specificationCount != 1) throw new DecoderException("V3 specification count must be three, or an absorber's one");
            List<V3ColumnSpecification> specifications = new ArrayList<>(specificationCount);
            for (int index = 0; index < specificationCount; index++) {
                String quantity = buffer.readUtf(MAX_COMPONENT_IDENTIFIER_LENGTH);
                double value = finite(buffer.readDouble(), "specification");
                specifications.add(quantity.equals(TOTAL_REFLUX) ? new V3ColumnSpecification.TotalReflux() : quantity.equals(ABSORBER) ? new V3ColumnSpecification.Absorber() : specification(ControlledQuantity.valueOf(quantity), value));
            }
            int drawCount = readCount(buffer, V3ColumnInput.MAX_SIDE_DRAWS, "side draw", SIDE_DRAW_MINIMUM_BYTES);
            List<V3SideDrawSpec> draws = new ArrayList<>(drawCount);
            for (int index = 0; index < drawCount; index++) {
                draws.add(new V3SideDrawSpec(buffer.readVarInt(), finite(buffer.readDouble(), "side draw rate")));
            }
            int steamCount = readCount(buffer, V3ColumnInput.MAX_STEAM_FEEDS, "steam feed", STEAM_FEED_MINIMUM_BYTES);
            List<V3SteamFeedSpec> steam = new ArrayList<>(steamCount);
            for (int index = 0; index < steamCount; index++) {
                steam.add(new V3SteamFeedSpec(buffer.readVarInt(), finite(buffer.readDouble(), "steam rate"),
                        finite(buffer.readDouble(), "steam temperature")));
            }
            int pumparoundCount =
                    readCount(buffer, V3ColumnInput.MAX_PUMPAROUNDS, "pumparound", PUMPAROUND_MINIMUM_BYTES);
            List<V3PumparoundSpec> pumparounds = new ArrayList<>(pumparoundCount);
            for (int index = 0; index < pumparoundCount; index++) {
                int returnTray = buffer.readVarInt();
                int drawTray = buffer.readVarInt();
                double duty = finite(buffer.readDouble(), "pumparound duty");
                pumparounds.add(new V3PumparoundSpec(returnTray, drawTray, duty, splitOrdinal(buffer.readVarInt())));
            }
            int flags = buffer.readUnsignedByte();
            if ((flags & ~(HAS_AMINE | HAS_FURTHER_FEEDS | HAS_FOAMING | HAS_SOUR_WATER)) != 0 || (flags & HAS_AMINE) != 0 && (flags & HAS_SOUR_WATER) != 0) throw new DecoderException("Unknown V3 input flags " + flags);
            var chemistry = (flags & HAS_AMINE) != 0 ? new V3Chemistry(buffer.readUtf(MAX_COMPONENT_IDENTIFIER_LENGTH), finite(buffer.readDouble(), "strong anion")) : null;
            int feedCount = (flags & HAS_FURTHER_FEEDS) == 0 ? 0 : readCount(buffer, V3ColumnInput.MAX_FURTHER_FEEDS, "further feed", 9 + 8 * componentCount);
            List<V3FeedSpec> feeds = new ArrayList<>(feedCount);
            for (int index = 0; index < feedCount; index++) {
                int stage = buffer.readVarInt();
                double temperature = finite(buffer.readDouble(), "further feed temperature");
                double[] moles = new double[componentCount];
                for (int c = 0; c < componentCount; c++) moles[c] = finite(buffer.readDouble(), "further feed flow");
                feeds.add(new V3FeedSpec(stage, temperature, moles));
            }
            var foaming = (flags & HAS_FOAMING) != 0 ? readFoaming(buffer) : null;
            if ((flags & HAS_SOUR_WATER) != 0) chemistry = V3Chemistry.sourWater(finite(buffer.readDouble(), "strong anion"), finite(buffer.readDouble(), "strong cation"));
            return new V3ColumnInput(schemaVersion, packageId, assayId, new V3ComponentBasis(componentIds), flows,
                    feedTemperature, stages, feedStage, topPressure, pressureDrop, specifications, draws, steam,
                    pumparounds, columnDiameter, 0, chemistry, feeds, null, foaming);
        } catch (DecoderException invalidWire) {
            throw invalidWire;
        } catch (IllegalArgumentException | NullPointerException | IndexOutOfBoundsException invalid) {
            // A packet that runs short mid-decode is malformed client input, not a server fault: report it on the
            // decoder contract so the connection is dropped rather than the read escaping as a raw runtime failure.
            throw new DecoderException("Invalid V3 input", invalid);
        }
    }

    private static V3Foaming readFoaming(RegistryFriendlyByteBuf buffer) {
        double[] value = new double[6];
        for (int i = 0; i < value.length; i++) value[i] = finite(buffer.readDouble(), "foaming");
        boolean mistPad = buffer.readBoolean();
        int trays = readCount(buffer, V3ColumnInput.MAX_STAGE_COUNT, "foaming tray", 8);
        List<Double> loads = new ArrayList<>(trays);
        for (int i = 0; i < trays; i++) loads.add(finite(buffer.readDouble(), "condensing oil"));
        return new V3Foaming(value[0], value[1], value[2], value[3], value[4], mistPad, loads, value[5]);
    }

    static void writeDisplayResult(RegistryFriendlyByteBuf buffer, V3ColumnDisplayResult result) {
        buffer.writeByteArray(V3InspectionCodec.encode(result.inspection()));
        buffer.writeUtf(result.inputDigest(), 64);
        buffer.writeUtf(result.formulationRevision(), MAX_REVISION_LENGTH);
        buffer.writeUtf(result.assumptionsRevision(), MAX_REVISION_LENGTH);
        buffer.writeUtf(result.datasetRevision(), com.wormzjl.icheme.science.material.MaterialCatalog.MAX_IDENTITY);
        buffer.writeVarInt(result.newtonIterations());
        buffer.writeDouble(result.maximumScaledResidual());
        buffer.writeVarInt(result.acceptanceCheckCount());
        buffer.writeVarInt(result.streams().size());
        for (V3ColumnStreamProperties stream : result.streams()) {
            buffer.writeUtf(stream.streamId(), MAX_COMPONENT_IDENTIFIER_LENGTH);
            buffer.writeUtf(stream.displayName(), MAX_STREAM_LABEL_LENGTH);
            buffer.writeUtf(stream.phase(), MAX_PHASE_LENGTH);
            buffer.writeDouble(stream.molarFlowMolPerSecond());
            buffer.writeDouble(stream.massFlowKgPerSecond());
            buffer.writeDouble(stream.temperatureKelvin());
            buffer.writeDouble(stream.pressurePascal());
            buffer.writeDouble(stream.vaporMoleFraction());
            buffer.writeVarInt(stream.moleFractions().size());
            for (V3ColumnStreamProperties.ComponentFraction fraction : stream.moleFractions()) {
                buffer.writeUtf(fraction.componentId(), MAX_COMPONENT_IDENTIFIER_LENGTH);
                buffer.writeDouble(fraction.moleFraction());
                buffer.writeDouble(fraction.massFraction());
            }
        }
        // The optional duty ledger and tray hydraulics stay the trailing blocks of this record.
        buffer.writeDouble(result.closureTolerance());
        buffer.writeBoolean(result.dutyLedger().isPresent());
        result.dutyLedger().ifPresent(ledger -> writeDutyLedger(buffer, ledger));
        buffer.writeBoolean(result.trayHydraulics().isPresent());
        result.trayHydraulics().ifPresent(hydraulics -> {
            buffer.writeDouble(hydraulics.columnDiameterMetres());
            buffer.writeDouble(hydraulics.totalPressureDropPascal());
            buffer.writeDouble(hydraulics.meanTrayPressureDropPascal());
            buffer.writeDouble(hydraulics.maximumFloodFraction());
            buffer.writeVarInt(hydraulics.maximumFloodTray());
            buffer.writeBoolean(hydraulics.correctionApplied());
            buffer.writeDouble(hydraulics.residualMismatchFraction());
            buffer.writeDouble(hydraulics.worstTrayDryPascal());
            buffer.writeDouble(hydraulics.worstTrayLiquidPascal());
            buffer.writeDouble(hydraulics.totalDryPascal());
        });
    }

    /** Signed duties, positive into the column, cross the wire exactly as calculated. */
    private static void writeDutyLedger(RegistryFriendlyByteBuf buffer, V3ColumnDutyLedger ledger) {
        buffer.writeDouble(ledger.condenserWatts());
        buffer.writeDouble(ledger.reboilerWatts());
        buffer.writeDouble(ledger.stageHeatTotalWatts());
        buffer.writeDouble(ledger.feedEnthalpyWatts());
        buffer.writeDouble(ledger.steamEnthalpyWatts());
        buffer.writeVarInt(ledger.stageDuties().size());
        for (V3ColumnDutyLedger.StageDuty duty : ledger.stageDuties()) {
            buffer.writeVarInt(duty.trayNumber());
            buffer.writeDouble(duty.dutyWatts());
        }
    }

    private static V3ColumnDutyLedger readDutyLedger(RegistryFriendlyByteBuf buffer) {
        double condenser = finite(buffer.readDouble(), "condenser duty");
        double reboiler = finite(buffer.readDouble(), "reboiler duty");
        double stageHeatTotal = finite(buffer.readDouble(), "stage heat total");
        double feedEnthalpy = finite(buffer.readDouble(), "feed enthalpy");
        double steamEnthalpy = finite(buffer.readDouble(), "steam enthalpy");
        int dutyCount = readCount(buffer, V3ColumnDutyLedger.MAX_STAGE_DUTIES, "stage duty");
        List<V3ColumnDutyLedger.StageDuty> duties = new ArrayList<>(dutyCount);
        for (int index = 0; index < dutyCount; index++) {
            duties.add(new V3ColumnDutyLedger.StageDuty(
                    buffer.readVarInt(), finite(buffer.readDouble(), "stage duty")));
        }
        return new V3ColumnDutyLedger(condenser, reboiler, stageHeatTotal, duties, feedEnthalpy, steamEnthalpy);
    }

    private static V3PumparoundSpec.Split splitOrdinal(int ordinal) {
        V3PumparoundSpec.Split[] splits = V3PumparoundSpec.Split.values();
        if (ordinal < 0 || ordinal >= splits.length) throw new DecoderException("Unknown V3 pumparound split");
        return splits[ordinal];
    }

    static V3ColumnDisplayResult readDisplayResult(RegistryFriendlyByteBuf buffer) {
        try {
            var inspection = V3InspectionCodec.decode(buffer.readByteArray(V3InspectionCodec.MAX_BYTES));
            String digest = buffer.readUtf(64);
            String formulation = buffer.readUtf(MAX_REVISION_LENGTH);
            String assumptions = buffer.readUtf(MAX_REVISION_LENGTH);
            String dataset = buffer.readUtf(com.wormzjl.icheme.science.material.MaterialCatalog.MAX_IDENTITY);
            int iterations = buffer.readVarInt();
            double residual = finite(buffer.readDouble(), "maximum residual");
            int acceptanceChecks = buffer.readVarInt();
            int streamCount = readCount(buffer, V3ColumnStreamProperties.MAX_STREAMS, "stream");
            List<V3ColumnStreamProperties> streams = new ArrayList<>(streamCount);
            for (int streamIndex = 0; streamIndex < streamCount; streamIndex++) {
                String streamId = buffer.readUtf(MAX_COMPONENT_IDENTIFIER_LENGTH);
                String displayName = buffer.readUtf(MAX_STREAM_LABEL_LENGTH);
                String phase = buffer.readUtf(MAX_PHASE_LENGTH);
                double flow = finite(buffer.readDouble(), "stream flow");
                double massFlow = finite(buffer.readDouble(), "stream mass flow");
                double temperature = finite(buffer.readDouble(), "stream temperature");
                double pressure = finite(buffer.readDouble(), "stream pressure");
                double vaporMoleFraction = finite(buffer.readDouble(), "stream vapor fraction");
                int fractionCount = readCount(buffer, V3ColumnStreamProperties.MAX_COMPONENTS, "stream component");
                if (fractionCount < 1) throw new DecoderException("V3 stream composition is empty");
                List<V3ColumnStreamProperties.ComponentFraction> fractions = new ArrayList<>(fractionCount);
                for (int fractionIndex = 0; fractionIndex < fractionCount; fractionIndex++) {
                    fractions.add(new V3ColumnStreamProperties.ComponentFraction(
                            buffer.readUtf(MAX_COMPONENT_IDENTIFIER_LENGTH),
                            finite(buffer.readDouble(), "stream component mole fraction"),
                            finite(buffer.readDouble(), "stream component mass fraction")));
                }
                streams.add(new V3ColumnStreamProperties(
                        streamId, displayName, phase, flow, massFlow, temperature, pressure, vaporMoleFraction, fractions));
            }
            double closure = finite(buffer.readDouble(), "closure tolerance");
            Optional<V3ColumnDutyLedger> ledger = buffer.readBoolean()
                    ? Optional.of(readDutyLedger(buffer)) : Optional.empty();
            Optional<com.wormzjl.icheme.science.column.v3.V3TrayHydraulicsSummary> hydraulics =
                    buffer.readBoolean()
                            ? Optional.of(new com.wormzjl.icheme.science.column.v3.V3TrayHydraulicsSummary(
                                    finite(buffer.readDouble(), "column diameter"),
                                    finite(buffer.readDouble(), "total tray pressure drop"),
                                    finite(buffer.readDouble(), "mean tray pressure drop"),
                                    finite(buffer.readDouble(), "maximum flood fraction"),
                                    buffer.readVarInt(), buffer.readBoolean(),
                                    finite(buffer.readDouble(), "hydraulic residual mismatch"),
                                    finite(buffer.readDouble(), "worst tray dry drop"),
                                    finite(buffer.readDouble(), "worst tray liquid drop"),
                                    finite(buffer.readDouble(), "total dry drop")))
                            : Optional.empty();
            return new V3ColumnDisplayResult(
                    digest, formulation, assumptions, dataset, iterations, residual, acceptanceChecks, streams, ledger,
                    closure, hydraulics, inspection);
        } catch (IllegalArgumentException invalid) {
            throw new DecoderException("Invalid V3 display result", invalid);
        }
    }

    private static V3ColumnSpecification specification(ControlledQuantity quantity, double value) {
        return switch (quantity) {
            case CONDENSER_OUTLET_TEMPERATURE -> new V3ColumnSpecification.CondenserOutletTemperature(value);
            case ORGANIC_REFLUX_RATIO -> new V3ColumnSpecification.OrganicRefluxRatio(value);
            case REBOILER_DUTY -> new V3ColumnSpecification.ReboilerDuty(value);
        };
    }

    private static double specificationValue(V3ColumnSpecification specification) {
        return switch (specification) {
            case V3ColumnSpecification.CondenserOutletTemperature temperature -> temperature.kelvin();
            case V3ColumnSpecification.OrganicRefluxRatio reflux -> reflux.ratio();
            case V3ColumnSpecification.TotalReflux total -> 0;
            case V3ColumnSpecification.Absorber absorber -> 0;
            case V3ColumnSpecification.ReboilerDuty duty -> duty.watts();
        };
    }

    private static int readCount(RegistryFriendlyByteBuf buffer, int maximum, String description) {
        return readCount(buffer, maximum, description, 0);
    }

    /**
     * Reads a declared list length and rejects it before the caller allocates. The count must fit its bound and the
     * buffer must still hold the minimum bytes the declared elements need, so a forged length on a short packet is
     * reported as a {@link DecoderException} instead of letting an {@link IndexOutOfBoundsException} escape mid-decode.
     */
    private static int readCount(
            RegistryFriendlyByteBuf buffer, int maximum, String description, int minimumBytesPerElement) {
        return Wire.count(buffer, maximum, minimumBytesPerElement, description);
    }

    private static double finite(double value, String description) {
        return Wire.finite(value, description);
    }

}
