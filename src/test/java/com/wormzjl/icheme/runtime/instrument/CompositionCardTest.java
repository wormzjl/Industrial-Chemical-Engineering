package com.wormzjl.icheme.runtime.instrument;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.network.NetworkProtocol;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

/**
 * A composition sensor's Analyser card (batch 2026-12-01-control-system, brief 12): its every cell is the reading of the
 * channel that cell names, on brief 6's flashed state, with no more partial volume evaluations than the channels make;
 * the card on the live payload and the {@code sensor_channels} edit round-trip; a stale, invalid or reader's edit is refused.
 */
class CompositionCardTest {
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final List<String> AXIS = MODEL.components();
    private static final UUID INSTANCE = new UUID(0x5e, 12);
    private static final Sensor.Channel TOLUENE_OIL = new Sensor.Channel(Sensor.Subject.COMPOUND, Sensor.Phase.OIL, Sensor.Basis.VOLUME, "Toluene");
    private static final Sensor.Channel GAS = new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.GAS, Sensor.Basis.MASS, "");
    private static final Sensor.Channel CUT = new Sensor.Channel(Sensor.Subject.WATER_CUT, Sensor.Phase.LIQUIDS, Sensor.Basis.VOLUME, "");

    /** Brief 6's state: methane 2, n-hexane 3, toluene 1 and water 4 mol at 320 K and 5 bar. */
    private static FluidView vessel(long tick) {
        double[] feed = new double[AXIS.size()];
        String[] ids = {"Methane", "N-hexane", "Toluene", "Water"};
        double[] amounts = {2, 3, 1, 4};
        for (int k = 0; k < ids.length; k++) feed[AXIS.indexOf(ids[k])] = amounts[k];
        var s = MODEL.flashTP(320, 5e5, feed, () -> {});
        double[][] rows = {s.labelAmountsView(FluidThermodynamics.OIL).clone(), s.labelAmountsView(FluidThermodynamics.AQUEOUS).clone(), s.vaporAmounts()};
        double[] volumes = {s.labelVolume(FluidThermodynamics.OIL), s.labelVolume(FluidThermodynamics.AQUEOUS), s.vaporVolume()};
        var state = new FluidView.State(s.pressure(), s.temperature(), s.volume(), s.mass(), volumes, rows, SolidInventory.EMPTY, 1);
        return new FluidView(5, 0, tick, tick, "READY", state, 0, List.of());
    }

    private static Sensor.Installed sensor(List<Sensor.Channel> channels) {
        return new Sensor.Installed(new Instrument.Key(5, Sensor.SAMPLE_TAP), INSTANCE, 2, Sensor.Kind.COMPOSITION, channels);
    }

    private static List<List<String>> none(int n) {
        var out = new ArrayList<List<String>>();
        for (int i = 0; i < n; i++) out.add(List.of());
        return out;
    }

    private static CompositionCard card(Sensor.Installed s, FluidView view, PartialVolumes.Cache cache, CompositionCard last) {
        int n = s.channels().size();
        return CompositionCard.of(s, 9, "AT-0003", none(n), none(n), view, null, MODEL, AXIS, cache, last);
    }

    /** Every cell the card shows, with the channel that reads it. */
    private record Cell(Sensor.Channel channel, Double value) {}

    private static List<Cell> cells(CompositionCard card) {
        var out = new ArrayList<Cell>();
        for (var basis : Sensor.Basis.values()) {
            var table = card.bases().get(basis.ordinal());
            for (int c = 0; c < card.compounds().size(); c++)
                for (int p = 0; p < 3; p++)
                    out.add(new Cell(new Sensor.Channel(Sensor.Subject.COMPOUND, CompositionCard.PHASES.get(p), basis, card.compounds().get(c)), table.cells().get(c).get(p)));
            for (int p = 0; p < 3; p++)
                out.add(new Cell(new Sensor.Channel(Sensor.Subject.PHASE, CompositionCard.PHASES.get(p), basis, ""), table.shares().get(p)));
            out.add(new Cell(new Sensor.Channel(Sensor.Subject.WATER_CUT, Sensor.Phase.LIQUIDS, basis, ""), table.waterCut()));
        }
        return out;
    }

    @Test
    void everyCellIsItsChannelsReadingAndOneCommittedStateIsEvaluatedOnceARow() {
        var view = vessel(100);
        var cache = new PartialVolumes.Cache();
        PartialVolumes.resetEvaluations();
        var card = card(sensor(List.of(TOLUENE_OIL, GAS, CUT)), view, cache, null);
        assertEquals("AVAILABLE", card.availability());
        assertEquals(List.of("Methane", "N-hexane", "Toluene", "Water").stream().sorted(java.util.Comparator.comparingInt(AXIS::indexOf)).toList(), card.compounds());
        assertEquals(3, card.bases().size());
        var cells = cells(card);
        assertEquals(3 * (4 * 3 + 3 + 1), cells.size());
        // The channels read through the same cache, four at a time, as a sensor holds them.
        for (int from = 0; from < cells.size(); from += Sensor.CHANNELS) {
            var group = cells.subList(from, Math.min(cells.size(), from + Sensor.CHANNELS));
            var readings = Sensor.readComposition(sensor(group.stream().map(Cell::channel).toList()), view, null, new HashMap<>(), MODEL, AXIS, cache);
            for (int i = 0; i < group.size(); i++) {
                var cell = group.get(i);
                var reading = readings.get(i);
                if (cell.value() == null) assertEquals(Instrument.Availability.UNAVAILABLE, reading.availability(), cell.channel().words());
                else {
                    assertEquals(Instrument.Availability.AVAILABLE, reading.availability(), cell.channel().words());
                    assertEquals(reading.value(), cell.value(), 0, cell.channel().words());
                }
            }
        }
        assertTrue(PartialVolumes.evaluations() <= 3, "at most one evaluation a phase, the card and the channels together: " + PartialVolumes.evaluations());
        // The figures the brief's state gives: three phases, so a share each and a water cut on every basis.
        for (var table : card.bases()) {
            assertEquals(1, table.shares().stream().mapToDouble(Double::doubleValue).sum(), 1e-12);
            assertNotNull(table.waterCut());
        }
        PartialVolumes.resetEvaluations();
        assertSame(card.bases(), card(sensor(List.of(TOLUENE_OIL, GAS, CUT)), view, cache, card).bases(), "the same tick keeps the card's numbers");
        assertEquals(0, PartialVolumes.evaluations());
    }

    @Test
    void aPipeWithoutFlowShowsItsLastCardMarkedNoFlow() {
        var tap = new Sensor.Installed(new Instrument.Key(5, "pipe_sample"), INSTANCE, 2, Sensor.Kind.COMPOSITION, List.of(CUT));
        var first = CompositionCard.of(tap, 3, "AT-0003", none(1), none(1), vessel(100), null, MODEL, AXIS, new PartialVolumes.Cache(), null);
        assertEquals("UNAVAILABLE", first.availability(), "no pipe reading and no card before: nothing to show");
        var shown = card(sensor(List.of(CUT)), vessel(100), new PartialVolumes.Cache(), null);
        var stopped = CompositionCard.of(tap, 4, "AT-0003", none(1), none(1), vessel(200), null, MODEL, AXIS, new PartialVolumes.Cache(), shown);
        assertEquals("NO_FLOW", stopped.availability());
        assertEquals(shown.bases(), stopped.bases());
        assertEquals(100, stopped.tick(), "the numbers' own tick");
        assertEquals(4, stopped.revision());
    }

    @Test
    void theCardTravelsOnTheLivePayloadAndAHostWithoutOneCarriesNothing() {
        var card = new CompositionCard(INSTANCE, Sensor.SAMPLE_TAP, 9, "AT-0003", List.of(TOLUENE_OIL, CUT), List.of(List.of("FIC-0001"), List.of()),
                List.of(List.of(), List.of("Control room")), "AVAILABLE", 100, List.of("Toluene", "Water"),
                List.of(table(), table(), table()));
        var view = vessel(100);
        double[] composition = new double[AXIS.size()];
        composition[AXIS.indexOf("Water")] = 1;
        var controls = new FluidNetwork.Controls(320, 5e5, .05, .000045, .01, 500000, composition);
        var live = new FluidNetwork.LiveData(view, controls, "", List.of(), null, null, List.of(card));
        var decoded = FluidNetwork.decodeLive(new Gson().toJson(live));
        assertEquals(List.of(card), decoded.analysers());
        var without = new FluidNetwork.LiveData(view, controls, "", List.of(), null, null);
        String json = new Gson().toJson(without);
        assertFalse(json.contains("analysers"), "no field at all on a host without a composition sensor");
        assertNull(FluidNetwork.decodeLive(json).analysers());
    }

    private static CompositionCard.Table table() {
        var unavailable = new ArrayList<Double>();
        unavailable.add(.5);
        unavailable.add(null);
        unavailable.add(0.);
        return new CompositionCard.Table(List.of(List.of(.25, .5, 0.), unavailable), List.of(.6, .4, 0.), null);
    }

    @Test
    void theChannelsEditRoundTripsAndNoFifthChannelTravels() {
        assertEquals("icheme-31", NetworkProtocol.VERSION);
        var edit = new FluidNetwork.SensorChannels(3, new BlockPos(1, 64, -2), 5, Sensor.SAMPLE_TAP, INSTANCE, 9, 17, List.of(TOLUENE_OIL, GAS, CUT));
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            FluidNetwork.SensorChannels.STREAM_CODEC.encode(buffer, edit);
            assertEquals(edit, FluidNetwork.SensorChannels.STREAM_CODEC.decode(buffer));
            assertEquals(0, buffer.readableBytes());
            buffer.clear();
            buffer.writeVarInt(3);
            buffer.writeBlockPos(BlockPos.ZERO);
            buffer.writeLong(5);
            buffer.writeUtf(Sensor.SAMPLE_TAP);
            buffer.writeUUID(INSTANCE);
            buffer.writeLong(9);
            buffer.writeVarLong(17);
            buffer.writeVarInt(5);
            assertThrows(RuntimeException.class, () -> FluidNetwork.SensorChannels.STREAM_CODEC.decode(buffer), "a fifth channel never decodes");
        } finally {
            buffer.release();
        }
        var five = List.of(TOLUENE_OIL, GAS, CUT, new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.OIL, Sensor.Basis.MOLE, ""),
                new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.AQUEOUS, Sensor.Basis.MOLE, ""));
        assertThrows(IllegalArgumentException.class, () -> new FluidNetwork.SensorChannels(3, BlockPos.ZERO, 5, Sensor.SAMPLE_TAP, INSTANCE, 9, 17, five));
    }

    @Test
    void aStaleAnInvalidOrAReadersEditIsRefusedWithItsReason() {
        var installed = sensor(List.of(CUT));
        var two = List.of(TOLUENE_OIL, GAS);
        assertNull(InstrumentService.channelsRefusal(true, installed, INSTANCE, 9, 9, two));
        assertEquals("message.icheme.sensor.channels.reader", InstrumentService.channelsRefusal(false, installed, INSTANCE, 9, 9, two));
        assertEquals("message.icheme.sensor.channels.changed", InstrumentService.channelsRefusal(true, installed, INSTANCE, 8, 9, two), "a stale revision");
        assertEquals("message.icheme.sensor.channels.changed", InstrumentService.channelsRefusal(true, installed, new UUID(1, 1), 9, 9, two), "another sensor now");
        assertEquals("message.icheme.sensor.channels.changed", InstrumentService.channelsRefusal(true, null, INSTANCE, 9, 9, two), "the sensor gone");
        assertEquals("message.icheme.sensor.channels.invalid", InstrumentService.channelsRefusal(true, installed, INSTANCE, 9, 9, List.of(GAS, CUT, GAS)), "one twice");
        var five = List.of(TOLUENE_OIL, GAS, CUT, new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.OIL, Sensor.Basis.MOLE, ""),
                new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.AQUEOUS, Sensor.Basis.MOLE, ""));
        assertEquals("message.icheme.sensor.channels.invalid", InstrumentService.channelsRefusal(true, installed, INSTANCE, 9, 9, five), "a fifth");
        var speed = new Sensor.Installed(new Instrument.Key(5, Sensor.SPEED_PICKUP), INSTANCE, 2, Sensor.Kind.SPEED, List.of());
        assertEquals("message.icheme.sensor.channels.changed", InstrumentService.channelsRefusal(true, speed, INSTANCE, 9, 9, two), "not a composition sensor");
    }
}
