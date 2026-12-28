package com.wormzjl.icheme.network;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.assembly.AssemblyPresentation;
import com.wormzjl.icheme.runtime.assembly.AssemblyService;
import com.wormzjl.icheme.runtime.assembly.AssemblyWatch;
import com.wormzjl.icheme.runtime.fluid.ColumnOperatorQueue;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.science.assembly.AssemblyReport;
import com.wormzjl.icheme.science.assembly.AssemblyReport.PortReport;
import com.wormzjl.icheme.science.assembly.AssemblyReport.PortState;
import com.wormzjl.icheme.science.assembly.AssemblyReport.SlotReport;
import com.wormzjl.icheme.science.assembly.AssemblyReport.State;
import com.wormzjl.icheme.science.assembly.AssemblyView;
import com.wormzjl.icheme.science.assembly.Blueprint.Slot;
import com.wormzjl.icheme.science.material.MaterialAxis;
import com.wormzjl.icheme.science.plant.column.Condition;
import com.wormzjl.icheme.science.plant.column.DriftBands;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.science.plant.column.SplitTable.PortIndex;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.world.inventory.AssemblyMenu;
import com.wormzjl.icheme.world.level.block.EquipmentShellBlock;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.world.SimpleMenuProvider;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.HandlerThread;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * The assembly payloads, on the mod's protocol {@link NetworkProtocol#VERSION} (before it: assembly-6; batch 2026-10-26-multi-machine-framework, plan sections 6, 8 and 10). The server
 * decides what a click on a structure opens: a column's GUI; for a unit that a column's report holds, that column's GUI
 * with the unit selected; otherwise the structure's own screen ({@link #datasheet} for a unit with no fluid screen).
 * An open GUI is a session of the engine's presentation: it gets the stored view at once, a press of "Validate
 * structure" queues one command that the next bucket runs, and the answer comes with that bucket. Holding the laying
 * tool is a watch of the columns around the player ({@link AssemblyWatch}, plan section 9): taking it up sends
 * {@link WatchPayload}, which replays their stored views, and their changes come with the buckets ({@link WatchedPayload}).
 */
public final class AssemblyNetwork {
    /** Bounds a view's read checks: slots, ports, members, characters of a slot's name or detail. */
    static final int MAX_SLOTS = 256, MAX_PORTS = 1024, MAX_MEMBERS = 256, MAX_TEXT = 1024;

    private static final Map<MinecraftServer, AssemblyPresentation<AssemblyMenu>> SERVERS = new IdentityHashMap<>();
    private static final Map<MinecraftServer, AssemblyWatch<ServerPlayer>> WATCHES = new IdentityHashMap<>();

    private AssemblyNetwork() {
    }

    /** A view on the wire: its report without the footprint, which no client reads. The operation goes after it (C7). */
    public static final StreamCodec<RegistryFriendlyByteBuf, AssemblyView> VIEW = StreamCodec.of(AssemblyNetwork::writeView, AssemblyNetwork::readView);

    private static void write(RegistryFriendlyByteBuf b, AssemblyView view) {
        b.writeEnum(view.status());
        b.writeLong(view.changedAt());
        var report = view.report();
        if (report == null) return;
        b.writeVarInt(report.slots().size());
        for (var s : report.slots()) {
            b.writeUtf(s.slot().part(), MAX_TEXT);
            b.writeVarInt(s.slot().index());
            b.writeEnum(s.state());
            b.writeLong(s.member());
            b.writeLong(s.at());
            b.writeUtf(s.detail(), MAX_TEXT);
            b.writeVarInt(s.parallel().size());
            for (long unit : s.parallel()) b.writeLong(unit);
        }
        b.writeVarInt(report.ports().size());
        for (var p : report.ports()) {
            b.writeLong(p.unit());
            b.writeEnum(p.role());
            b.writeVarInt(p.ordinal());
            b.writeEnum(p.state());
        }
        b.writeVarInt(report.members().size());
        for (long m : report.members()) b.writeLong(m);
    }

    private static void writeView(RegistryFriendlyByteBuf b, AssemblyView view) {
        write(b, view);
        writeOperation(b, view.operation());
    }

    private static AssemblyView readView(RegistryFriendlyByteBuf b) {
        var view = read(b);
        return view.withOperation(readOperation(b));
    }

    /** Bounds an operation's read checks: ports, duties, the values of a set point list. */
    static final int MAX_STREAMS = 32, MAX_VALUES = 64;
    /** Stable component ids in MaterialCatalog are at most 128 characters. */
    private static final int MAX_COMPONENT_ID = 128;

    /** {@code o} in this codec's bytes, for the control publication's column page (W6.2): one encoding of the view. */
    public static byte[] encodeOperation(OperationView o) {
        var b = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), net.minecraft.core.RegistryAccess.EMPTY);
        try {
            writeOperation(b, o);
            var out = new byte[b.readableBytes()];
            b.readBytes(out);
            return out;
        } finally {
            b.release();
        }
    }

    /** The view {@link #encodeOperation} wrote, or null where {@code bytes} do not read as one. */
    public static @Nullable OperationView decodeOperation(byte[] bytes) {
        var b = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.wrappedBuffer(bytes), net.minecraft.core.RegistryAccess.EMPTY);
        try {
            var o = readOperation(b);
            return b.readableBytes() == 0 ? o : null;
        } catch (RuntimeException invalid) {
            return null;
        } finally {
            b.release();
        }
    }

    private static void writeOperation(RegistryFriendlyByteBuf b, @Nullable OperationView o) {
        b.writeBoolean(o != null);
        if (o == null) return;
        b.writeEnum(o.phase());
        int conditions = Math.min(o.conditions().size(), MAX_STREAMS);
        b.writeVarInt(conditions);
        for (var c : o.conditions().subList(0, conditions)) {
            b.writeEnum(c.condition());
            b.writeDouble(c.value());
            b.writeVarInt(c.index() + 1);
            b.writeUtf(c.text(), Condition.MAX_TEXT);
            if (c.condition() == Condition.PRODUCT_FULL) {
                var outlet = c.outlet();
                b.writeBoolean(outlet != null);
                if (outlet != null) {
                    b.writeEnum(outlet.port());
                    b.writeVarInt(outlet.index());
                }
            }
        }
        b.writeDouble(o.alpha());
        b.writeBoolean(o.resolving() != null);
        if (o.resolving() != null) b.writeEnum(o.resolving());
        b.writeUtf(o.engine().length() > MAX_TEXT ? o.engine().substring(0, MAX_TEXT) : o.engine(), MAX_TEXT);
        b.writeBoolean(o.running());
        b.writeBoolean(o.editable());
        writeSetpoints(b, o.setpoints());
        b.writeBoolean(o.accepted() != null);
        if (o.accepted() != null) writeSetpoints(b, o.accepted());
        b.writeVarInt(o.streams().size());
        for (var s : o.streams()) {
            b.writeEnum(s.port());
            b.writeVarInt(s.index());
            b.writeDouble(s.rate());
            b.writeDouble(s.massRate());
            b.writeDouble(s.targetRate());
            b.writeDouble(s.targetMassRate());
            b.writeDouble(s.temperature());
            b.writeDouble(s.pressure());
            b.writeDouble(s.held());
        }
        b.writeVarInt(o.duties().size());
        for (var d : o.duties()) {
            b.writeEnum(d.kind());
            b.writeVarInt(d.index());
            b.writeDouble(d.booked());
            b.writeDouble(d.solved());
        }
        b.writeDouble(o.trays().drop());
        b.writeDouble(o.trays().flood());
        b.writeDouble(o.trays().designDrop());
        b.writeDouble(o.trays().designFlood());
        b.writeVarInt(o.trays().tray());
        b.writeVarInt(o.trays().designTray());
        // The trays' fouling and the wall (WP8 of batch 2026-11-16-fouling-corrosion), where the column has a unit.
        b.writeBoolean(o.wear() != null);
        if (o.wear() != null) {
            b.writeDouble(o.wear().fouling());
            b.writeDouble(o.wear().wallLeft());
            b.writeDouble(o.wear().rate());
            b.writeEnum(o.wear().material());
            // The wall's attack (WP7g of batch 2026-11-16-solute-reaction-system, one wall): its worst spot's mechanism (a flag,
            // then the enum), wet flag and pH.
            b.writeBoolean(o.wear().mechanism() != null);
            if (o.wear().mechanism() != null) b.writeEnum(o.wear().mechanism());
            b.writeBoolean(o.wear().wet());
            b.writeDouble(o.wear().ph());
        }
        var solve = o.solve();
        b.writeBoolean(solve != null);
        if (solve != null) {
            b.writeBoolean(solve.trigger() != null);
            if (solve.trigger() != null) b.writeEnum(solve.trigger());
            b.writeEnum(solve.route());
            b.writeDouble(solve.age());
        }
        b.writeVarInt(o.compositions().size());
        for (var stream : o.compositions()) {
            b.writeEnum(stream.kind());
            b.writeVarInt(stream.index());
            writeFractions(b, stream.fractions());
            var state = stream.state();
            b.writeBoolean(state != null);
            if (state != null) {
                b.writeDouble(state.temperature());
                b.writeDouble(state.pressure());
                b.writeEnum(state.source());
                b.writeVarInt(state.phases().size());
                for (var share : state.phases()) {
                    b.writeEnum(share.phase());
                    b.writeDouble(share.moleFraction());
                    b.writeDouble(share.massFraction());
                    writeFractions(b, share.fractions());
                }
                b.writeDouble(state.molarFlow());
                b.writeDouble(state.massFlow());
            }
        }
        b.writeBoolean(o.airCondenser() != null);
        if (o.airCondenser() != null) b.writeDouble(o.airCondenser().dutyWatts());
        var ejector = o.ejector();
        b.writeBoolean(ejector != null);
        if (ejector != null) {
            b.writeDouble(ejector.suctionPressure());
            b.writeDouble(ejector.dischargePressure());
            b.writeDouble(ejector.motivePressure());
            b.writeDouble(ejector.motiveMassRate());
            b.writeDouble(ejector.motiveMolarRate());
        }
        // The reactions (WP9 P3 of batch 2026-11-16-solute-reaction-system), display only, after main's fields: the sour water's pH, then the
        // bottom's site (a flag, its residence time, a count, each record's id and share).
        b.writeDouble(o.sourPh());
        b.writeBoolean(o.bottom() != null);
        if (o.bottom() != null) {
            b.writeDouble(o.bottom().residence());
            b.writeVarInt(o.bottom().conversions().size());
            for (var c : o.bottom().conversions()) {
                b.writeUtf(c.id(), MAX_TEXT);
                b.writeDouble(c.share());
            }
        }
        // The streams' contents (the contents display of batch 2026-11-16-solute-reaction-system), display only, after the
        // reactions: a count, then per stream its kind, index, the fifteen readings (the eleven, then the free water's salt,
        // acid, base and caustic: batch 2026-12-07-contents-readings, display only, no protocol number), the stated flag, the free
        // water's hardness, dissolved salts, total dissolved solids and conductivity (batch 2026-12-04-steam-generation, WP1,
        // display only), the oil's nitrogen and H/C ratio (display only), and its carriers (a count; each its id, density, water flag and a count of tag ids and kg per kg).
        b.writeVarInt(o.contents().size());
        for (var c : o.contents()) {
            b.writeEnum(c.kind());
            b.writeVarInt(c.index());
            var r = c.reading();
            for (double v : new double[]{r.sulfur(), r.nickel(), r.vanadium(), r.asphaltenes(), r.resins(), r.cracked(), r.hydrolysableChloride(),
                    r.cokeFines(), r.acidNumber(), r.salt(), r.ph(), r.waterSalt(), r.waterAcid(), r.waterBase(), r.waterCaustic()}) b.writeDouble(v);
            b.writeBoolean(r.stated());
            for (double v : new double[]{r.waterHardness(), r.waterDissolvedSalts(), r.waterTds(), r.waterConductivity(), r.nitrogen(), r.hydrogenCarbon()}) b.writeDouble(v);
            b.writeVarInt(c.carriers().size());
            for (var carrier : c.carriers()) {
                b.writeUtf(carrier.component(), MAX_TEXT);
                b.writeBoolean(carrier.water());
                b.writeVarInt(carrier.tags().size());
                for (var tag : carrier.tags()) {
                    b.writeUtf(tag.id(), MAX_TEXT);
                    b.writeDouble(tag.kgPerKg());
                }
            }
        }
        // The set points a controller holds (control system brief 17, icheme-32): each entry's key and its plan in force, SI.
        b.writeVarInt(o.held().size());
        for (var e : new java.util.TreeMap<>(o.held()).entrySet()) {
            b.writeUtf(e.getKey(), MAX_TEXT);
            b.writeDouble(e.getValue());
        }
        // Where the column's condensate goes, and whether its trays hold water now (batch 2026-12-25-amine-absorption, icheme-51).
        b.writeEnum(o.condensate());
        b.writeBoolean(o.water());
    }

    private static @Nullable OperationView readOperation(RegistryFriendlyByteBuf b) {
        if (!b.readBoolean()) return null;
        try {
            var phase = b.readEnum(OperationView.Phase.class);
            var conditions = new ArrayList<Condition.Active>();
            for (int i = 0, n = Wire.count(b, MAX_STREAMS, 11, "assembly condition"); i < n; i++) {
                var condition = b.readEnum(Condition.class);
                double value = b.readDouble();
                int index = b.readVarInt() - 1;
                String text = b.readUtf(Condition.MAX_TEXT);
                var outlet = condition == Condition.PRODUCT_FULL && b.readBoolean() ? new PortIndex(b.readEnum(Port.class), b.readVarInt()) : null;
                conditions.add(new Condition.Active(condition, value, index, text, outlet));
            }
            double alpha = b.readDouble();
            var resolving = b.readBoolean() ? b.readEnum(DriftBands.Trigger.class) : null;
            String engine = b.readUtf(MAX_TEXT);
            boolean running = b.readBoolean(), editable = b.readBoolean();
            var setpoints = readSetpoints(b);
            var accepted = b.readBoolean() ? readSetpoints(b) : null;
            var streams = new ArrayList<OperationView.Stream>();
            for (int i = 0, n = Wire.count(b, MAX_STREAMS, 58, "assembly stream"); i < n; i++) {
                var port = b.readEnum(Port.class);
                int index = b.readVarInt();
                double rate = b.readDouble(), massRate = b.readDouble(), targetRate = b.readDouble(), targetMassRate = b.readDouble();
                streams.add(new OperationView.Stream(port, index, rate, massRate, targetRate, targetMassRate,
                        b.readDouble(), b.readDouble(), b.readDouble()));
            }
            var duties = new ArrayList<OperationView.Duty>();
            for (int i = 0, n = Wire.count(b, MAX_STREAMS, 18, "assembly duty"); i < n; i++)
                duties.add(new OperationView.Duty(b.readEnum(OperationView.DutyKind.class), b.readVarInt(), b.readDouble(), b.readDouble()));
            var trays = new OperationView.Trays(b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readVarInt(), b.readVarInt());
            OperationView.Wear wear = null;
            if (b.readBoolean()) {
                double fouling = b.readDouble(), left = b.readDouble(), rate = b.readDouble();
                var material = b.readEnum(com.wormzjl.icheme.science.integrity.Metallurgy.class);
                var mechanism = b.readBoolean() ? b.readEnum(com.wormzjl.icheme.science.integrity.Mechanism.class) : null;
                boolean wet = b.readBoolean();
                double ph = b.readDouble();
                wear = new OperationView.Wear(fouling, left, rate, material, mechanism, wet, ph);
            }
            OperationView.Solve solve = null;
            if (b.readBoolean()) {
                var trigger = b.readBoolean() ? b.readEnum(DriftBands.Trigger.class) : null;
                solve = new OperationView.Solve(trigger, b.readEnum(OperationView.Solve.Route.class), b.readDouble());
            }
            var compositions = new ArrayList<OperationView.Composition>();
            for (int i = 0, n = Wire.count(b, MAX_STREAMS, 4, "assembly composition"); i < n; i++) {
                var kind = b.readEnum(OperationView.CompositionKind.class);
                int index = b.readVarInt();
                var fractions = readFractions(b);
                OperationView.StreamState state = null;
                if (b.readBoolean()) {
                    double temperature = b.readDouble(), pressure = b.readDouble();
                    var source = b.readEnum(OperationView.ReadingSource.class);
                    var phases = new ArrayList<OperationView.PhaseShare>();
                    int maximum = OperationView.FluidPhase.values().length;
                    for (int j = 0, count = Wire.count(b, maximum, 2 + 2 * Double.BYTES, "assembly phase share"); j < count; j++)
                        phases.add(new OperationView.PhaseShare(b.readEnum(OperationView.FluidPhase.class), b.readDouble(), b.readDouble(),
                                readFractions(b)));
                    state = new OperationView.StreamState(temperature, pressure, source, phases, b.readDouble(), b.readDouble());
                }
                compositions.add(new OperationView.Composition(kind, index, fractions, state));
            }
            var air = b.readBoolean() ? new OperationView.AirCondenser(b.readDouble()) : null;
            var ejector = b.readBoolean() ? new OperationView.Ejector(b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble()) : null;
            // The reactions (batch 2026-11-16-solute-reaction-system), after main's fields.
            double sourPh = b.readDouble();
            OperationView.Bottom bottom = null;
            if (b.readBoolean()) {
                double residence = b.readDouble();
                var conversions = new ArrayList<OperationView.Conversion>();
                for (int i = 0, n = Wire.count(b, OperationView.Bottom.MAX_RECORDS, 9, "bottom record"); i < n; i++)
                    conversions.add(new OperationView.Conversion(b.readUtf(MAX_TEXT), b.readDouble()));
                bottom = new OperationView.Bottom(residence, conversions);
            }
            var contents = new ArrayList<OperationView.Tagged>();
            for (int i = 0, n = Wire.count(b, OperationView.MAX_TAGGED, 2 + 21 * Double.BYTES + 2, "stream contents"); i < n; i++) {
                var kind = b.readEnum(OperationView.CompositionKind.class);
                int index = b.readVarInt();
                var reading = new com.wormzjl.icheme.science.solute.StockContents.Reading(b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(),
                        b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(),
                        b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readBoolean(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble());
                var carriers = new ArrayList<OperationView.Carrier>();
                for (int j = 0, m = Wire.count(b, OperationView.MAX_CARRIERS, 2 + 2, "contents carrier"); j < m; j++) {
                    String component = b.readUtf(MAX_TEXT);
                    boolean water = b.readBoolean();
                    var shares = new ArrayList<OperationView.Share>();
                    for (int k = 0, q = Wire.count(b, OperationView.MAX_TAGS, 1 + Double.BYTES, "contents tag"); k < q; k++)
                        shares.add(new OperationView.Share(b.readUtf(MAX_TEXT), b.readDouble()));
                    carriers.add(new OperationView.Carrier(component, shares, water));
                }
                contents.add(new OperationView.Tagged(kind, index, reading, carriers));
            }
            var held = new java.util.HashMap<String, Double>();
            for (int i = 0, n = Wire.count(b, OperationView.MAX_HELD, 1 + Double.BYTES, "held set point"); i < n; i++)
                held.put(b.readUtf(MAX_TEXT), b.readDouble());
            return new OperationView(phase, conditions, alpha, resolving, engine, running, editable, setpoints, accepted, streams, duties, solve, trays, wear,
                    compositions, air, ejector, sourPh, bottom, contents, held, b.readEnum(com.wormzjl.icheme.science.equipment.Condensate.class), b.readBoolean());
        } catch (IllegalArgumentException invalid) {
            throw new DecoderException(invalid.getMessage());
        }
    }

    private static void writeFractions(RegistryFriendlyByteBuf b, List<OperationView.Fraction> fractions) {
        b.writeVarInt(fractions.size());
        for (var fraction : fractions) {
            b.writeUtf(fraction.component(), MAX_COMPONENT_ID);
            b.writeDouble(fraction.moleFraction());
            b.writeDouble(fraction.massFraction());
        }
    }

    private static List<OperationView.Fraction> readFractions(RegistryFriendlyByteBuf b) {
        int count = Wire.count(b, MaterialAxis.MAX_CONSERVED_COMPONENTS, 1 + 2 * Double.BYTES, "assembly component fraction");
        var fractions = new ArrayList<OperationView.Fraction>(count);
        for (int i = 0; i < count; i++)
            fractions.add(new OperationView.Fraction(b.readUtf(MAX_COMPONENT_ID), b.readDouble(), b.readDouble()));
        return fractions;
    }

    private static void writeSetpoints(RegistryFriendlyByteBuf b, Setpoints s) {
        b.writeDouble(s.designFeedRate());
        b.writeDouble(s.feedRate());
        b.writeDouble(s.condenserTemperature());
        b.writeDouble(s.refluxRatio());
        b.writeDouble(s.reboilerPerFeed());
        for (double[] values : List.of(s.steamPerFeed(), s.drawsPerFeed(), s.pumparoundsPerFeed())) Wire.doubles(b, values);
        b.writeDouble(s.solventFlow());
    }

    private static Setpoints readSetpoints(RegistryFriendlyByteBuf b) {
        double design = b.readDouble(), feed = b.readDouble(), condenser = b.readDouble(), reflux = b.readDouble(), reboiler = b.readDouble();
        return new Setpoints(design, feed, condenser, reflux, reboiler, Wire.doubles(b, MAX_VALUES, "set point"), Wire.doubles(b, MAX_VALUES, "set point"),
                Wire.doubles(b, MAX_VALUES, "set point"), b.readDouble());
    }

    private static AssemblyView read(RegistryFriendlyByteBuf b) {
        var status = b.readEnum(AssemblyView.Status.class);
        long changedAt = b.readLong();
        if (status != AssemblyView.Status.CHECKED && status != AssemblyView.Status.COMPLETE) return new AssemblyView(status, null, changedAt);
        var slots = new ArrayList<SlotReport>();
        for (int i = 0, n = Wire.count(b, MAX_SLOTS, 21, "assembly slot"); i < n; i++) {
            String part = b.readUtf(MAX_TEXT);
            int index = b.readVarInt();
            var state = b.readEnum(State.class);
            long member = b.readLong(), at = b.readLong();
            var detail = b.readUtf(MAX_TEXT);
            var parallel = new ArrayList<Long>();
            for (int k = 0, m = Wire.count(b, com.wormzjl.icheme.science.equipment.ColumnComponents.MAX_UNITS - 1, Long.BYTES, "parallel member"); k < m; k++) parallel.add(b.readLong());
            slots.add(new SlotReport(new Slot(part, index), state, member, at, detail, parallel));
        }
        var ports = new ArrayList<PortReport>();
        for (int i = 0, n = Wire.count(b, MAX_PORTS, 11, "assembly port"); i < n; i++) {
            long unit = b.readLong();
            var role = b.readEnum(Role.class);
            int ordinal = b.readVarInt();
            if (ordinal < 0) throw new DecoderException("negative port ordinal");
            ports.add(new PortReport(unit, role, ordinal, b.readEnum(PortState.class)));
        }
        var members = new ArrayList<Long>();
        for (int i = 0, n = Wire.count(b, MAX_MEMBERS, Long.BYTES, "assembly member"); i < n; i++) members.add(b.readLong());
        try {
            return new AssemblyView(status, new AssemblyReport(slots, ports, Set.of(), members), changedAt);
        } catch (IllegalArgumentException invalid) {
            throw new DecoderException(invalid.getMessage());
        }
    }

    public record Reply(int sequence, String refusal) {
        public static final int MAX_PER_VIEW = 256;

        public Reply {
            if (sequence <= 0) throw new IllegalArgumentException("An Assembly answer needs a positive sequence");
            if (refusal.length() > MAX_TEXT) refusal = refusal.substring(0, MAX_TEXT);
        }
    }

    /** Server to client: the published column view and the commands answered for this GUI in this bucket. */
    public record StatePayload(int container, AssemblyView view, List<Reply> replies) implements CustomPacketPayload {
        public static final Type<StatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "assembly_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StatePayload> STREAM_CODEC = StreamCodec.of((b, p) -> {
            b.writeVarInt(p.container());
            VIEW.encode(b, p.view());
            b.writeVarInt(p.replies().size());
            for (var reply : p.replies()) {
                b.writeVarInt(reply.sequence());
                b.writeUtf(reply.refusal(), MAX_TEXT);
            }
        }, b -> {
            int container = b.readVarInt();
            var view = VIEW.decode(b);
            int count = Wire.count(b, Reply.MAX_PER_VIEW, 2, "Assembly answers");
            var replies = new ArrayList<Reply>(count);
            for (int i = 0; i < count; i++) replies.add(new Reply(b.readVarInt(), b.readUtf(MAX_TEXT)));
            return new StatePayload(container, view, replies);
        });

        public StatePayload {
            replies = List.copyOf(replies);
            if (replies.size() > Reply.MAX_PER_VIEW) throw new IllegalArgumentException("Too many Assembly answers");
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: "Validate structure" in the GUI of container {@code container}. */
    public record ValidatePayload(int container, int sequence) implements CustomPacketPayload {
        public static final Type<ValidatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "assembly_validate"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ValidatePayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, ValidatePayload::container,
                ByteBufCodecs.VAR_INT, ValidatePayload::sequence, ValidatePayload::new);

        public ValidatePayload {
            if (sequence <= 0) throw new IllegalArgumentException("An Assembly command needs a positive sequence");
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** An Operation tab command (C7). */
    public enum Action {
        START, STOP, APPLY
    }

    /**
     * Client to server: an Operation tab command numbered within the GUI of container {@code container}; for Apply, the set points in SI:
     * the feed rate (mol/s), the condenser temperature (K), the reflux ratio, the reboiler duty per feed (J/mol), then each
     * steam ratio, draw ratio and pumparound duty per feed (J/mol), as many as the column's set points hold.
     */
    public record OperationPayload(int container, int sequence, Action action, List<Double> values) implements CustomPacketPayload {
        public static final Type<OperationPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "assembly_operation"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OperationPayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, OperationPayload::container,
                ByteBufCodecs.VAR_INT, OperationPayload::sequence,
                ByteBufCodecs.idMapper(i -> Action.values()[Math.floorMod(i, Action.values().length)], Action::ordinal), OperationPayload::action,
                ByteBufCodecs.DOUBLE.apply(ByteBufCodecs.list(MAX_VALUES)), OperationPayload::values, OperationPayload::new);

        public OperationPayload {
            if (sequence <= 0) throw new IllegalArgumentException("An Assembly command needs a positive sequence");
            values = List.copyOf(values);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: open the own screen of the unit at {@code member} (the column, or a unit its report holds). */
    public record OpenUnitPayload(int container, long member) implements CustomPacketPayload {
        public static final Type<OpenUnitPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "assembly_open_unit"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenUnitPayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, OpenUnitPayload::container,
                ByteBufCodecs.VAR_LONG, OpenUnitPayload::member, OpenUnitPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: the player took the laying tool up ({@code true}) or put it away. */
    public record WatchPayload(boolean on) implements CustomPacketPayload {
        public static final Type<WatchPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "assembly_watch"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WatchPayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, WatchPayload::on, WatchPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server to client: the view of the watched column at {@code master}, or its end (empty): out of range or gone. */
    public record WatchedPayload(long master, Optional<AssemblyView> view) implements CustomPacketPayload {
        public static final Type<WatchedPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "assembly_watched"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WatchedPayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, WatchedPayload::master,
                ByteBufCodecs.optional(VIEW), WatchedPayload::view, WatchedPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server to client: open the datasheet of the structure holding {@code cell}. */
    public record DatasheetPayload(BlockPos cell) implements CustomPacketPayload {
        public static final Type<DatasheetPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "assembly_datasheet"));
        public static final StreamCodec<RegistryFriendlyByteBuf, DatasheetPayload> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, DatasheetPayload::cell,
                DatasheetPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(NetworkProtocol.VERSION).executesOn(HandlerThread.MAIN);
        registrar.playToServer(ValidatePayload.TYPE, ValidatePayload.STREAM_CODEC, AssemblyNetwork::validate);
        registrar.playToServer(OpenUnitPayload.TYPE, OpenUnitPayload.STREAM_CODEC, AssemblyNetwork::openUnit);
        registrar.playToServer(OperationPayload.TYPE, OperationPayload.STREAM_CODEC, AssemblyNetwork::operate);
        registrar.playToServer(WatchPayload.TYPE, WatchPayload.STREAM_CODEC, AssemblyNetwork::watch);
        registrar.playToClient(WatchedPayload.TYPE, WatchedPayload.STREAM_CODEC,
                (payload, context) -> com.wormzjl.icheme.client.AssemblyToolClient.received(payload.master(), payload.view().orElse(null)));
        registrar.playToClient(StatePayload.TYPE, StatePayload.STREAM_CODEC, (payload, context) -> {
            if (context.player().containerMenu instanceof AssemblyMenu menu && menu.containerId == payload.container())
                menu.accept(payload.view(), payload.replies());
        });
        registrar.playToClient(DatasheetPayload.TYPE, DatasheetPayload.STREAM_CODEC,
                (payload, context) -> com.wormzjl.icheme.client.EquipmentClient.openVessel(payload.cell()));
    }

    /** The sessions of the open column GUIs, on the server thread. */
    private record AssemblyTarget(PhysicalFluidTopology.Position position, long instance) {}

    private static AssemblyTarget target(ServerLevel level, BlockPos origin, @Nullable FluidWorldAuthority world) {
        var position = new PhysicalFluidTopology.Position(level.dimension().location().toString(),
                origin.getX(), origin.getY(), origin.getZ());
        return new AssemblyTarget(position, world == null ? 0 : world.structureInstance(position));
    }

    private static final AssemblyPresentation.Host<AssemblyMenu> HOST = new AssemblyPresentation.Host<>() {
        @Override
        public boolean valid(AssemblyMenu menu) {
            var player = menu.serverPlayer();
            return player != null && !player.hasDisconnected() && player.containerMenu == menu && menu.stillValid(player);
        }

        @Override
        public Object master(AssemblyMenu menu) {
            var player = Objects.requireNonNull(menu.serverPlayer());
            return target(player.serverLevel(), menu.origin(), FluidWorldAuthority.find(player.server).orElse(null));
        }

        @Override
        public @Nullable AssemblyView view(AssemblyMenu menu) {
            var player = Objects.requireNonNull(menu.serverPlayer());
            var view = AssemblyService.view(player.serverLevel(), menu.cell());
            if (view == null || view.status() == AssemblyView.Status.NO_DESIGN) return view;
            var world = FluidWorldAuthority.find(player.server).orElse(null);
            if (world == null) return view;
            // The Operation tab's snapshot (C7): the engine's cached cycle and the design's published reference.
            String refusal = refusals(player.server).get(target(player.serverLevel(), menu.origin(), world));
            return view.withOperation(AssemblyService.operation(player.serverLevel(), menu.origin(), refusal));
        }

        @Override
        public void send(AssemblyMenu menu, AssemblyView view) {
            PacketDistributor.sendToPlayer(Objects.requireNonNull(menu.serverPlayer()), new StatePayload(menu.containerId, view, menu.takeReplies()));
            // The field guide's build and start steps (batch 2026-11-12-tutorial-system, P5 stage B): what this player was shown, a read.
            com.wormzjl.icheme.runtime.tutorial.TutorialTriggers.assemblyShown(menu.serverPlayer(), view);
        }
    };

    /** The laying tool's watches, on the server thread. */
    private static final AssemblyWatch.Host<ServerPlayer> WATCH = new AssemblyWatch.Host<>() {
        @Override
        public boolean present(ServerPlayer player) {
            return !player.hasDisconnected() && !player.isRemoved();
        }

        @Override
        public Map<Long, AssemblyView> inRange(ServerPlayer player) {
            return AssemblyService.watched(player.serverLevel(), player.getX(), player.getY(), player.getZ(), AssemblyWatch.RANGE);
        }

        @Override
        public void send(ServerPlayer player, long master, @Nullable AssemblyView view) {
            PacketDistributor.sendToPlayer(player, new WatchedPayload(master, Optional.ofNullable(view)));
        }
    };

    private static AssemblyWatch<ServerPlayer> watches(MinecraftServer server) {
        return WATCHES.computeIfAbsent(server, s -> new AssemblyWatch<>(WATCH));
    }

    /** The laying tool taken up or put away, as the client judges it ({@link AssemblyWatch}). A deployer's fake player watches nothing. */
    private static void watch(WatchPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        if (!payload.on()) {
            var watches = WATCHES.get(player.server);
            if (watches != null) watches.stop(player);
            return;
        }
        FluidWorldAuthority.find(player.server).ifPresent(engine -> watches(player.server).start(player, engine.onlineTick()));
    }

    private static AssemblyPresentation<AssemblyMenu> presentation(MinecraftServer server) {
        return SERVERS.computeIfAbsent(server, s -> new AssemblyPresentation<>(HOST));
    }

    /**
     * A click on {@code cell} of {@code vessel}: opens a column's GUI, or the GUI of the column whose report holds the
     * unit, with the unit selected. False when the structure is neither.
     */
    public static boolean open(ServerPlayer player, Vessel vessel, BlockPos cell) {
        var target = target(player.serverLevel(), vessel);
        if (target == null) return false;
        // A deployer's fake player opens nothing.
        if (!(player instanceof FakePlayer)) open(player, target.origin(), target.column(), cell, vessel.shape(), target.selected());
        return true;
    }

    /** The column GUI a click opens: the column's origin, a shell cell of it, and the member selected ({@link AssemblyReport#NONE} for none). */
    public record Target(BlockPos origin, BlockPos column, long selected) {
    }

    /** The column GUI a click on {@code vessel} opens: its own if it is a column, else its holder's; null for neither. */
    public static @Nullable Target target(net.minecraft.server.level.ServerLevel level, Vessel vessel) {
        if (vessel.shape().kind() == EquipmentShape.Kind.COLUMN) {
            // The session finds its column through the controller, a shell cell; an interior cell would need a walk.
            var controller = ShapeRasterizer.layout(vessel.shape()).controller();
            return new Target(vessel.origin(), vessel.origin().offset(controller.x(), controller.y(), controller.z()), AssemblyReport.NONE);
        }
        var master = AssemblyService.holder(level, vessel.origin());
        var column = master == null ? null : AssemblyService.cellOf(level, master, master);
        return column == null ? null : new Target(BlockPos.of(master), column, vessel.origin().asLong());
    }

    private static void open(ServerPlayer player, BlockPos origin, BlockPos column, BlockPos anchor, EquipmentShape clicked, long selected) {
        var opened = com.wormzjl.icheme.world.level.block.EquipmentStructure.find(player.serverLevel(), column);
        boolean absorber = opened != null && opened.shape().trays() != null && opened.shape().trays().absorber();
        double reach = AssemblyMenu.REACH + Math.max(clicked.sizeX(), Math.max(clicked.sizeY(), clicked.sizeZ()));
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new AssemblyMenu(id, inventory, origin, column, anchor, reach, selected),
                Component.translatable(absorber ? "gui.icheme.assembly.title_absorber" : "gui.icheme.assembly.title")), buffer -> {
            buffer.writeBlockPos(origin);
            buffer.writeBlockPos(column);
            buffer.writeBlockPos(anchor);
            buffer.writeDouble(reach);
            buffer.writeLong(selected);
        });
        // Subscribe after the opening packet, so the replay follows it.
        var engine = FluidWorldAuthority.find(player.server);
        if (player.containerMenu instanceof AssemblyMenu menu && menu.origin().equals(origin) && engine.isPresent())
            presentation(player.server).open(menu, engine.get().onlineTick());
    }

    /** A column GUI closed: its session ends. */
    public static void closed(AssemblyMenu menu) {
        var player = menu.serverPlayer();
        var presentation = player == null ? null : SERVERS.get(player.server);
        if (presentation != null) presentation.close(menu);
    }

    /**
     * Server: opens the datasheet of the structure holding {@code cell} on the player's client. An open menu (the column's
     * GUI) closes first, so its session ends with it.
     */
    public static void datasheet(ServerPlayer player, BlockPos cell) {
        if (player instanceof FakePlayer) return;
        if (player.containerMenu != player.inventoryMenu) player.closeContainer();
        PacketDistributor.sendToPlayer(player, new DatasheetPayload(cell));
    }

    private static @Nullable AssemblyMenu menu(IPayloadContext context, int container) {
        return context.player() instanceof ServerPlayer player && player.containerMenu instanceof AssemblyMenu menu && menu.containerId == container
                && menu.stillValid(player) ? menu : null;
    }

    private static void validate(ValidatePayload payload, IPayloadContext context) {
        var menu = menu(context, payload.container());
        queue(menu, payload.sequence(), ColumnOperatorQueue.Action.CHECK, (level, answer) ->
                answer.accept(AssemblyService.validate(level, menu.cell()) == null ? "The column structure is unavailable" : null));
    }

    /** A command admitted here keeps its dimension and runs even if the menu closes. */
    private static void queue(@Nullable AssemblyMenu menu, int sequence, ColumnOperatorQueue.Action action,
                              BiConsumer<ServerLevel, Consumer<String>> run) {
        queue(menu, sequence, (world, target, level, answer) -> world.queueColumnAction(target.position(), action, done -> {
            Consumer<String> finish = reason -> {
                answer.accept(reason);
                done.run();
            };
            if (target.instance() != world.structureInstance(target.position())) finish.accept("The column structure was replaced");
            else run.accept(level, finish);
        }));
    }

    @FunctionalInterface
    private interface Admission {
        boolean queue(FluidWorldAuthority world, AssemblyTarget target, ServerLevel level, Consumer<String> answer);
    }

    private static void queue(@Nullable AssemblyMenu menu, int sequence, Admission admission) {
        if (menu == null || !menu.receiveCommand(sequence)) return;
        var player = Objects.requireNonNull(menu.serverPlayer());
        var level = player.serverLevel();
        var presenter = presentation(player.server);
        var world = FluidWorldAuthority.find(player.server).orElse(null);
        var target = target(level, menu.origin(), world);
        Consumer<String> answer = reason -> {
            if (player.containerMenu == menu) {
                menu.answer(sequence, reason);
                presenter.changed(menu);
            } else if (world != null && reason != null) {
                world.publishOperatorReply(() -> {
                    if (!player.hasDisconnected()) player.displayClientMessage(Component.translatable(reason), false);
                });
            }
        };
        if (!player.mayBuild() || player.isSpectator()) answer.accept("You cannot change this column");
        else if (world == null) answer.accept("The fluid world is unavailable");
        else if (!admission.queue(world, target, level, answer)) answer.accept("Column command queue is busy. Try again.");
    }

    /** The last refused Start of each column, by master, until the next press: the Operation tab's NOT READY reason. */
    private static final Map<MinecraftServer, Map<AssemblyTarget, String>> REFUSALS = new IdentityHashMap<>();

    private static Map<AssemblyTarget, String> refusals(MinecraftServer server) {
        return REFUSALS.computeIfAbsent(server, s -> new HashMap<>());
    }

    /**
     * An Operation tab command (C7, plan section 13): queued for the next bucket, which runs it and answers every open GUI
     * of the column. Start builds the column's request from its complete report; Apply sets the column's set points, the
     * feed rate held to the design rate (owner Q8).
     */
    private static void operate(OperationPayload payload, IPayloadContext context) {
        var menu = menu(context, payload.container());
        if (menu == null) return;
        var kind = switch (payload.action()) {
            case START -> ColumnOperatorQueue.Action.START;
            case STOP -> ColumnOperatorQueue.Action.STOP;
            case APPLY -> ColumnOperatorQueue.Action.APPLY;
        };
        if (kind == ColumnOperatorQueue.Action.START || kind == ColumnOperatorQueue.Action.STOP) {
            boolean start = kind == ColumnOperatorQueue.Action.START;
            queue(menu, payload.sequence(), (world, target, level, answer) -> world.queueColumnSwitch(target.position(), kind,
                    new ColumnOperatorQueue.RunSwitch(() -> switchRun(world, target, level, menu.origin(), start), answer,
                            done -> world.afterColumnTransition(target.position(), () -> {
                                answer.accept(null);
                                done.run();
                            }))));
            return;
        }
        queue(menu, payload.sequence(), (world, target, level, answer) -> AssemblyService.queueSetpoints(world,
                target.position(), menu, payload.values(),
                () -> target.instance() == world.structureInstance(target.position()) ? null : "The column structure was replaced",
                answer));
    }

    private static @Nullable String switchRun(FluidWorldAuthority world, AssemblyTarget target, ServerLevel level,
                                              BlockPos origin, boolean start) {
        if (target.instance() != world.structureInstance(target.position())) return "The column structure was replaced";
        if (start) {
            var column = world.column(target.position());
            String refusal = column != null && column.running() ? null : AssemblyService.start(level, origin);
            var refusals = refusals(level.getServer());
            if (refusal == null) refusals.remove(target);
            else refusals.put(target, refusal);
            return refusal;
        }
        try {
            AssemblyService.stop(level, origin);
            return null;
        } catch (IllegalArgumentException | IllegalStateException refused) {
            return refused.getMessage() == null ? "The column could not stop" : refused.getMessage();
        }
    }

    /** Opens a member's own screen, which replaces the column's GUI. */
    private static void openUnit(OpenUnitPayload payload, IPayloadContext context) {
        var menu = menu(context, payload.container());
        if (menu == null) return;
        var player = Objects.requireNonNull(menu.serverPlayer());
        var level = player.serverLevel();
        long master = menu.origin().asLong();
        BlockPos cell;
        if (payload.member() == master) cell = menu.cell();
        else {
            var entry = AssemblyService.entry(level, menu.origin());
            cell = entry == null || !entry.holds(payload.member()) ? null : AssemblyService.cellOf(level, master, payload.member());
        }
        var vessel = cell == null ? null : EquipmentStructure.find(level, cell);
        if (vessel != null) EquipmentShellBlock.openOwn(player, vessel, cell, false);
    }

    /** The engine's tick: the column GUIs' and the laying tool's watches' buckets, when one is due. */
    public static void presentationTick(MinecraftServer server, long onlineTick) {
        var presentation = SERVERS.get(server);
        if (presentation != null) presentation.tick(onlineTick);
        var watches = WATCHES.get(server);
        if (watches != null) watches.tick(onlineTick);
    }

    public static void forget(MinecraftServer server) {
        SERVERS.remove(server);
        REFUSALS.remove(server);
        WATCHES.remove(server);
    }
}
