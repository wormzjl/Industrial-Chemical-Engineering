package com.wormzjl.icheme.network;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.fluid.ColumnOperatorQueue;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.Integrity;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.world.level.block.EquipmentDeconstruction;
import com.wormzjl.icheme.world.level.block.EquipmentRepair;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.equipment.MachineDuty;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.ExchangerBypass;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.SentDesign;
import com.wormzjl.icheme.science.equipment.VesselPlacement;
import com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity.Design;
import com.wormzjl.icheme.world.level.block.entity.ProcessSimulatorBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.SentDesignTags;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.HandlerThread;

import java.util.List;
import java.util.Optional;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The equipment payloads, on the mod's protocol {@link NetworkProtocol#VERSION} (before it: equipment-23; the protocol
 * numbers below are those strings' history): the constructor screen sends its design with what to do with it: keep it (the
 * screen closes) or build it (Build). Placing a vessel is a world edit, like placing blocks; it involves no process state,
 * so the server answers at once in chat. Import (protocol 16, batch 2026-11-02-process-simulator S5) lists the designs the
 * nearest process simulator holds ({@link ImportList}, answered by {@link ImportListAnswer}), then lands the chosen one on
 * the draft ({@link ImportChoice}); both read what the block stores (nothing is solved) and always answer the requesting
 * player, the choice with {@link ImportAnswer}, as a column template does ({@link TemplatePayload}, protocol 14). A cooling
 * tower's cell bank rides on the form (protocol 15). A device's name (protocol 17, N1): {@link Rename} names a placed
 * structure or one-block device, and {@link ImportChoice} carries the name the Import page listed, which the built
 * structure takes. A machine's design point rides on the constructor's design too (protocol 18, batch
 * 2026-11-03-rotating-machinery), and a batch still's heater, condenser and stages (protocol 22, batch 2026-11-09-batch-distiller, W6).
 * The far silhouettes' subscription ({@link SilhouetteWatch}) and the registry's records it answers with ({@link SilhouetteBatch};
 * protocol 23, batch 2026-11-10-custom-shader-system, W10). The structure's material of construction rides on the design
 * by name (protocol {@code icheme-5}, batch 2026-11-16-fouling-corrosion, WP3); a name the server does not have reads carbon steel.
 * A drum's demister rides after it (protocol {@code icheme-7}, batch 2026-11-17-three-phase-separator). A desalter's
 * operating pressure, Pa, rides after it (protocol {@code icheme-28}, batch 2026-11-24-test-world-desalter, D0; 0: the start value).
 * A kettle's service rides last, by its ordinal (protocol {@code icheme-41}, batch 2026-12-04-steam-generation, plan 3.10).
 */
public final class EquipmentNetwork {
    /** A player edits or builds only within this distance of the constructor, blocks. */
    private static final double REACH = 8;
    /** A process simulator's designs are imported from within this many blocks of the constructor. */
    public static final int IMPORT_REACH = 16;

    private EquipmentNetwork() {
    }

    /** What the server does with the design the screen sends: keep it, or build it. */
    public enum Action {
        KEEP, BUILD
    }

    /**
     * Client to server: a constructor's design ({@code form} is the ordinal of its {@link VesselPlacement.Form},
     * {@code trays} its column's {@link ColumnTrays#encode()},
     * {@code connections} its drum's {@link EquipmentShape.Connection#encode}, {@code paint} its {@link Paint#encode},
     * {@code bank} an air cooler's {@link ProcessUnit.Bank#encode}, {@code boot} whether a lying drum has one,
     * {@code outlet} its bottom outlet's quarter turns from the front, {@code turns} its column's turned nozzles
     * ({@link ColumnTrays#encodeTurns}), a machine's design point {@code duty}), and what to do with it.
     */
    public record ConstructorPayload(BlockPos position, double diameter, int tangentLength, int form, int support, int forward, int right, int up,
                                     int[] trays, int[] connections, int[] paint, int[] bank, boolean boot, int outlet, int[] turns, Action action, int[] towerBank, MachineDuty duty,com.wormzjl.icheme.science.equipment.ExchangerType exchangerType,com.wormzjl.icheme.science.equipment.BatchStillOptions still,
                                     com.wormzjl.icheme.science.integrity.Metallurgy material, boolean demister, long afterImport, int editedFields, ExchangerBypass exchangerBypass,
                                     double operatingPressure, EquipmentShape.Service service) implements CustomPacketPayload {
        public ConstructorPayload {
            java.util.Objects.requireNonNull(service, "service");
        }
        /** A design of a reboiler (protocol {@code icheme-41}). */
        public ConstructorPayload(BlockPos position, double diameter, int tangentLength, int form, int support, int forward, int right, int up,
                                  int[] trays, int[] connections, int[] paint, int[] bank, boolean boot, int outlet, int[] turns, Action action, int[] towerBank, MachineDuty duty,
                                  com.wormzjl.icheme.science.equipment.ExchangerType exchangerType, com.wormzjl.icheme.science.equipment.BatchStillOptions still,
                                  com.wormzjl.icheme.science.integrity.Metallurgy material, boolean demister, long afterImport, int editedFields, ExchangerBypass exchangerBypass,
                                  double operatingPressure) {
            this(position, diameter, tangentLength, form, support, forward, right, up, trays, connections, paint, bank, boot, outlet, turns, action, towerBank, duty,
                    exchangerType, still, material, demister, afterImport, editedFields, exchangerBypass, operatingPressure, EquipmentShape.Service.REBOILER);
        }
        /** A design with no operating pressure of its own (protocol {@code icheme-28}, D0). */
        public ConstructorPayload(BlockPos position, double diameter, int tangentLength, int form, int support, int forward, int right, int up,
                                  int[] trays, int[] connections, int[] paint, int[] bank, boolean boot, int outlet, int[] turns, Action action, int[] towerBank, MachineDuty duty,
                                  com.wormzjl.icheme.science.equipment.ExchangerType exchangerType, com.wormzjl.icheme.science.equipment.BatchStillOptions still,
                                  com.wormzjl.icheme.science.integrity.Metallurgy material, boolean demister, long afterImport, int editedFields, ExchangerBypass exchangerBypass) {
            this(position, diameter, tangentLength, form, support, forward, right, up, trays, connections, paint, bank, boot, outlet, turns, action, towerBank, duty,
                    exchangerType, still, material, demister, afterImport, editedFields, exchangerBypass, 0);
        }
        public ConstructorPayload(BlockPos position, double diameter, int tangentLength, int form, int support,
                                  int forward, int right, int up, int[] trays, int[] connections, int[] paint, int[] bank,
                                  boolean boot, int outlet, int[] turns, Action action, int[] towerBank, MachineDuty duty,
                                  com.wormzjl.icheme.science.equipment.ExchangerType exchangerType,
                                  com.wormzjl.icheme.science.equipment.BatchStillOptions still,
                                  com.wormzjl.icheme.science.integrity.Metallurgy material, boolean demister) {
            this(position, diameter, tangentLength, form, support, forward, right, up, trays, connections, paint, bank,
                    boot, outlet, turns, action, towerBank, duty, exchangerType, still, material, demister, 0, 0, ExchangerBypass.NONE);
        }

        /** A design without a demister (shape fields 14). */
        public ConstructorPayload(BlockPos position,double diameter,int tangentLength,int form,int support,int forward,int right,int up,int[] trays,int[] connections,int[] paint,int[] bank,boolean boot,int outlet,int[] turns,Action action,int[] towerBank,MachineDuty duty,com.wormzjl.icheme.science.equipment.ExchangerType exchangerType,com.wormzjl.icheme.science.equipment.BatchStillOptions still,com.wormzjl.icheme.science.integrity.Metallurgy material) {
            this(position,diameter,tangentLength,form,support,forward,right,up,trays,connections,paint,bank,boot,outlet,turns,action,towerBank,duty,exchangerType,still,material,false);
        }
        /** A design before the material of construction (protocol {@code icheme-5}): carbon steel. */
        public ConstructorPayload(BlockPos position,double diameter,int tangentLength,int form,int support,int forward,int right,int up,int[] trays,int[] connections,int[] paint,int[] bank,boolean boot,int outlet,int[] turns,Action action,int[] towerBank,MachineDuty duty,com.wormzjl.icheme.science.equipment.ExchangerType exchangerType,com.wormzjl.icheme.science.equipment.BatchStillOptions still) {
            this(position,diameter,tangentLength,form,support,forward,right,up,trays,connections,paint,bank,boot,outlet,turns,action,towerBank,duty,exchangerType,still,com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL);
        }
        public ConstructorPayload(BlockPos position,double diameter,int tangentLength,int form,int support,int forward,int right,int up,int[] trays,int[] connections,int[] paint,int[] bank,boolean boot,int outlet,int[] turns,Action action,int[] towerBank,MachineDuty duty,com.wormzjl.icheme.science.equipment.ExchangerType exchangerType) {
            this(position,diameter,tangentLength,form,support,forward,right,up,trays,connections,paint,bank,boot,outlet,turns,action,towerBank,duty,exchangerType,com.wormzjl.icheme.science.equipment.BatchStillOptions.DEFAULT);
        }
        public ConstructorPayload(BlockPos position,double diameter,int tangentLength,int form,int support,int forward,int right,int up,int[] trays,int[] connections,int[] paint,int[] bank,boolean boot,int outlet,int[] turns,Action action,int[] towerBank,MachineDuty duty) {
            this(position,diameter,tangentLength,form,support,forward,right,up,trays,connections,paint,bank,boot,outlet,turns,action,towerBank,duty,com.wormzjl.icheme.science.equipment.ExchangerType.STANDARD);
        }
        public static final Type<ConstructorPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "equipment_constructor"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ConstructorPayload> STREAM_CODEC = new StreamCodec<>() {
            public ConstructorPayload decode(RegistryFriendlyByteBuf b) {
                return new ConstructorPayload(b.readBlockPos(), b.readDouble(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                        b.readVarInt(), b.readVarIntArray(ColumnTrays.MAX_ENCODED), b.readVarIntArray(3 * EquipmentShape.MAX_CONNECTIONS), b.readVarIntArray(2), b.readVarIntArray(2), b.readBoolean(), b.readVarInt(),
                        b.readVarIntArray(3 * ColumnTrays.MAX_TURNS), b.readEnum(Action.class), b.readVarIntArray(2), readDuty(b),com.wormzjl.icheme.science.equipment.ExchangerType.valueOf(b.readUtf(64)),readStill(b),
                        com.wormzjl.icheme.science.integrity.Metallurgy.byName(b.readUtf(64)), b.readBoolean(), b.readVarLong(), b.readVarInt(), b.readEnum(ExchangerBypass.class), b.readDouble(),
                        b.readEnum(EquipmentShape.Service.class));
            }

            public void encode(RegistryFriendlyByteBuf b, ConstructorPayload p) {
                b.writeBlockPos(p.position);
                b.writeDouble(p.diameter);
                b.writeVarInt(p.tangentLength);
                b.writeVarInt(p.form);
                b.writeVarInt(p.support);
                b.writeVarInt(p.forward);
                b.writeVarInt(p.right);
                b.writeVarInt(p.up);
                b.writeVarIntArray(p.trays);
                b.writeVarIntArray(p.connections);
                b.writeVarIntArray(p.paint);
                b.writeVarIntArray(p.bank);
                b.writeBoolean(p.boot);
                b.writeVarInt(p.outlet);
                b.writeVarIntArray(p.turns);
                b.writeEnum(p.action);b.writeVarIntArray(p.towerBank);
                writeDuty(b, p.duty);
                b.writeUtf(p.exchangerType.name(),64);
                b.writeEnum(p.still.heater());b.writeEnum(p.still.condenser());b.writeVarInt(p.still.stages());
                b.writeUtf(p.material.name(), 64);
                b.writeBoolean(p.demister);
                b.writeVarLong(p.afterImport);
                b.writeVarInt(p.editedFields);
                b.writeEnum(p.exchangerBypass);
                b.writeDouble(p.operatingPressure);
                b.writeEnum(p.service);
            }
        };

        private enum Field {
            FORM(Design::form), DIAMETER(Design::diameter, true), LENGTH(Design::tangentLength, true), SUPPORT(Design::support, true),
            FORWARD(d -> d.placement().forward()), RIGHT(d -> d.placement().right()), UP(d -> d.placement().up()),
            TRAYS(Design::trays), CONNECTIONS(Design::connections, true), PAINT(Design::paint), BANK(Design::bank),
            BOOT(Design::boot, true), OUTLET(Design::outlet, true), TURNS(Design::turns), TOWER(Design::towerBank),
            DUTY(Design::duty, true), EXCHANGER(Design::exchangerType), STILL(Design::still),
            MATERIAL(Design::material), DEMISTER(Design::demister), BYPASS(Design::exchangerBypass), PRESSURE(Design::operatingPressure),
            SERVICE(Design::service);

            private final Function<Design, ?> value;
            private final boolean withForm;

            Field(Function<Design, ?> value) { this(value, false); }
            Field(Function<Design, ?> value, boolean withForm) {
                this.value = value;
                this.withForm = withForm;
            }

            int bit() { return 1 << ordinal(); }
        }

        public static ConstructorPayload of(BlockPos position, Design design, Action action) {
            return of(position, design, action, 0, design);
        }

        /** The guarded write identifies the accepted import and marks the fields edited since its preview. */
        public static ConstructorPayload of(BlockPos position, Design design, Action action, long afterImport, Design base) {
            int edited = 0;
            if (afterImport != 0) {
                boolean changedForm = base.form() != design.form();
                for (var field : Field.values())
                    if (changedForm && field.withForm || !Objects.equals(field.value.apply(base), field.value.apply(design)))
                        edited |= field.bit();
            }
            var p = design.placement();
            return new ConstructorPayload(position, design.diameter(), design.tangentLength(), design.form().ordinal(), design.support(), p.forward(), p.right(), p.up(),
                    design.trays().encode(), EquipmentShape.Connection.encode(design.connections()), design.paint().encode(), design.bank().encode(), design.boot(), design.outlet(),
                    ColumnTrays.encodeTurns(design.turns()), action, design.towerBank().encode(), design.duty(), design.exchangerType(), design.still(), design.material(), design.demister(),
                    afterImport, edited, design.exchangerBypass(), design.operatingPressure(), design.service());
        }

        /**
         * Applies the draft to {@code stored}. A guarded write applies only edits made after the selected import.
         * The imported column and name always come from the server.
         *
         * @throws IllegalArgumentException for a field out of range
         */
        public Design design(Design stored) {
            var forms = VesselPlacement.Form.values();
            if (form < 0 || form >= forms.length) throw new IllegalArgumentException("Unknown form " + form);
            var offsets = stored.placement();
            var placement = new VesselPlacement(value(Field.FORWARD, forward, offsets.forward()),
                    value(Field.RIGHT, right, offsets.right()), value(Field.UP, up, offsets.up()));
            return new Design(value(Field.DIAMETER, diameter, stored.diameter()), value(Field.LENGTH, tangentLength, stored.tangentLength()),
                    value(Field.FORM, forms[form], stored.form()), value(Field.SUPPORT, support, stored.support()), placement,
                    value(Field.TRAYS, ColumnTrays.decode(trays), stored.trays()),
                    value(Field.CONNECTIONS, EquipmentShape.Connection.decode(connections), stored.connections()),
                    value(Field.PAINT, Paint.decode(paint), stored.paint()), value(Field.BANK, ProcessUnit.Bank.decode(bank), stored.bank()),
                    value(Field.BOOT, boot, stored.boot()), value(Field.OUTLET, outlet, stored.outlet()), stored.column(),
                    value(Field.TURNS, ColumnTrays.decodeTurns(turns), stored.turns()),
                    value(Field.TOWER, com.wormzjl.icheme.science.equipment.TowerBank.decode(towerBank), stored.towerBank()), stored.name(),
                    value(Field.DUTY, duty, stored.duty()), value(Field.EXCHANGER, exchangerType, stored.exchangerType()),
                    value(Field.STILL, still, stored.still()), value(Field.MATERIAL, material, stored.material()), value(Field.DEMISTER, demister, stored.demister()),
                    value(Field.BYPASS, exchangerBypass, stored.exchangerBypass()),
                    value(Field.PRESSURE, operatingPressure, stored.operatingPressure()),
                    value(Field.SERVICE, service, stored.service()), stored.reactor());
        }

        private <T> T value(Field field, T sent, T stored) {
            return afterImport == 0 || (editedFields & field.bit()) != 0 ? sent : stored;
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Server to client: the matched request's outcome and the available authoritative draft after it.
     */
    public record ImportAnswer(BlockPos position, long request, boolean imported, Component message, Optional<CompoundTag> design) implements CustomPacketPayload {
        public static final Type<ImportAnswer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "equipment_import_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ImportAnswer> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, ImportAnswer::position,
                ByteBufCodecs.VAR_LONG, ImportAnswer::request, ByteBufCodecs.BOOL, ImportAnswer::imported, ComponentSerialization.TRUSTED_STREAM_CODEC, ImportAnswer::message, ByteBufCodecs.OPTIONAL_COMPOUND_TAG, ImportAnswer::design, ImportAnswer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: requests the designs the nearest process simulator holds. */
    public record ImportList(BlockPos position, long request) implements CustomPacketPayload {
        public static final Type<ImportList> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "equipment_import_list"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ImportList> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, ImportList::position, ByteBufCodecs.VAR_LONG, ImportList::request, ImportList::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Server to client, the answer to every {@link ImportList}: the designs as {@link SentDesignTags} writes them under {@code Designs}, the
     * calculator's saved design first; none, with why in {@code message}, when there is no simulator or it holds nothing.
     */
    public record ImportListAnswer(BlockPos position, long request, Component message, CompoundTag designs) implements CustomPacketPayload {
        public static final Type<ImportListAnswer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "equipment_import_list_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ImportListAnswer> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, ImportListAnswer::position,
                ByteBufCodecs.VAR_LONG, ImportListAnswer::request, ComponentSerialization.TRUSTED_STREAM_CODEC, ImportListAnswer::message, ByteBufCodecs.COMPOUND_TAG, ImportListAnswer::designs, ImportListAnswer::new);

        /** The designs it carries; a design this build cannot read is left out. */
        public List<SentDesign> listed() {
            return SentDesignTags.read(SentDesignTags.unwrap(designs)).designs();
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Client to server, sent after the screen's draft ({@link Action#KEEP}): land design {@code index} of the list the screen showed on the
     * draft. The server checks the whole selected design against its own current list. Answered by {@link ImportAnswer}.
     */
    public record ImportChoice(BlockPos position, long request, int index, CompoundTag expected, String name) implements CustomPacketPayload {
        public static final Type<ImportChoice> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "equipment_import_choice"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ImportChoice> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, ImportChoice::position,
                ByteBufCodecs.VAR_LONG, ImportChoice::request, ByteBufCodecs.VAR_INT, ImportChoice::index,
                ByteBufCodecs.COMPOUND_TAG, ImportChoice::expected, ByteBufCodecs.stringUtf8(Rename.MAX_TEXT), ImportChoice::name, ImportChoice::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, VesselPlacement> PLACEMENT = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, VesselPlacement::forward, ByteBufCodecs.VAR_INT, VesselPlacement::right,
            ByteBufCodecs.VAR_INT, VesselPlacement::up, EquipmentNetwork::boundedPlacement);

    private static VesselPlacement boundedPlacement(int forward, int right, int up) {
        return new VesselPlacement(Math.clamp(forward, 1, VesselPlacement.MAX_FORWARD), Math.clamp(right, -VesselPlacement.MAX_SHIFT, VesselPlacement.MAX_SHIFT),
                Math.clamp(up, -VesselPlacement.MAX_SHIFT, VesselPlacement.MAX_SHIFT));
    }

    private interface Maintenance {
        BlockPos position();
        BlockPos origin();
        int shape();
        long request();
        VesselPlacement placement();
    }

    public record Deconstruct(BlockPos position, BlockPos origin, int shape, long request, VesselPlacement placement)
            implements CustomPacketPayload, Maintenance {
        public static final Type<Deconstruct> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "equipment_deconstruct"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Deconstruct> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Deconstruct::position, BlockPos.STREAM_CODEC, Deconstruct::origin,
                ByteBufCodecs.INT, Deconstruct::shape, ByteBufCodecs.VAR_LONG, Deconstruct::request, PLACEMENT, Deconstruct::placement, Deconstruct::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record DeconstructAnswer(BlockPos position, long request, boolean done, Component message) implements CustomPacketPayload {
        public static final Type<DeconstructAnswer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "equipment_deconstruct_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, DeconstructAnswer> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, DeconstructAnswer::position, ByteBufCodecs.VAR_LONG, DeconstructAnswer::request,
                ByteBufCodecs.BOOL, DeconstructAnswer::done, ComponentSerialization.TRUSTED_STREAM_CODEC, DeconstructAnswer::message, DeconstructAnswer::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Client to server (protocol {@code icheme-5}, batch 2026-11-16-fouling-corrosion, WP4): repair the structure the
     * constructor's removal group shows, as {@link Deconstruct} names it. The server checks it again and queues one engine
     * event; {@link RepairAnswer} comes from that event's reply.
     */
    public record Repair(BlockPos position, BlockPos origin, int shape, long request, VesselPlacement placement)
            implements CustomPacketPayload, Maintenance {
        public static final Type<Repair> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "equipment_repair"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Repair> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Repair::position, BlockPos.STREAM_CODEC, Repair::origin,
                ByteBufCodecs.INT, Repair::shape, ByteBufCodecs.VAR_LONG, Repair::request, PLACEMENT, Repair::placement, Repair::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record RepairAnswer(BlockPos position, long request, boolean done, Component message) implements CustomPacketPayload {
        public static final Type<RepairAnswer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "equipment_repair_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RepairAnswer> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, RepairAnswer::position, ByteBufCodecs.VAR_LONG, RepairAnswer::request,
                ByteBufCodecs.BOOL, RepairAnswer::done, ComponentSerialization.TRUSTED_STREAM_CODEC, RepairAnswer::message, RepairAnswer::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Client to server (WP4): the state of the structure the removal group shows, answered at once from cached values. It
     * carries the screen's placement line ({@code forward}, {@code right}, {@code up}), which the server bounds and looks
     * along, so that asking needs no save of the draft.
     */
    public record StructureState(BlockPos position, BlockPos origin, int shape, int forward, int right, int up, long request) implements CustomPacketPayload {
        public static final Type<StructureState> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "equipment_structure_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StructureState> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeBlockPos(p.position);
                    b.writeBlockPos(p.origin);
                    b.writeInt(p.shape);
                    b.writeVarInt(p.forward);
                    b.writeVarInt(p.right);
                    b.writeVarInt(p.up);
                    b.writeVarLong(p.request);
                },
                b -> new StructureState(b.readBlockPos(), b.readBlockPos(), b.readInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarLong()));
        /** The placement line, bounded as the constructor's steppers bound it. */
        public VesselPlacement placement() {
            return boundedPlacement(forward, right, up);
        }
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** The most characters of a structure's state words. */
    public static final int MAX_WORDS = 64;

    /**
     * Server to client (WP4): structure {@code origin}'s worst used wall allowance, 0 to 1 ({@code EquipmentRepair.NO_WALL}
     * for no booked wall), and its words ({@code THIN WALL}, {@code WEEPING}, {@code LEAKING}, {@code FAILED}, {@code WRECKED}).
     */
    public record StructureStateAnswer(BlockPos position, BlockPos origin, float used, String words, long request) implements CustomPacketPayload {
        public static final Type<StructureStateAnswer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "equipment_structure_state_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StructureStateAnswer> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, StructureStateAnswer::position, BlockPos.STREAM_CODEC, StructureStateAnswer::origin,
                ByteBufCodecs.FLOAT, StructureStateAnswer::used, ByteBufCodecs.stringUtf8(MAX_WORDS), StructureStateAnswer::words, ByteBufCodecs.VAR_LONG, StructureStateAnswer::request, StructureStateAnswer::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Client to server: a column template for a constructor (owner request 2026-10-28), sent after the screen's draft
     * ({@link Action#KEEP}): its name as shown, and its input, the calculator's default input with the template's column
     * settings. The server makes the design from it ({@link ColumnDesign#of}, an air cooler and standard pumps), as a
     * calculator's Save design does, and answers as an import does ({@link ImportAnswer}).
     */
    public record TemplatePayload(BlockPos position, long request, String name, V3ColumnInput input) implements CustomPacketPayload {
        public static final int MAX_NAME = 128;
        public static final Type<TemplatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "equipment_template"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TemplatePayload> STREAM_CODEC = new StreamCodec<>() {
            public TemplatePayload decode(RegistryFriendlyByteBuf b) {
                return new TemplatePayload(b.readBlockPos(), b.readVarLong(), b.readUtf(MAX_NAME), ColumnWire.readInput(b));
            }

            public void encode(RegistryFriendlyByteBuf b, TemplatePayload p) {
                b.writeBlockPos(p.position);
                b.writeVarLong(p.request);
                b.writeUtf(p.name, MAX_NAME);
                ColumnWire.writeInput(b, p.input);
            }
        };

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Client to server: name the device at {@code position} (N1), a placed structure's cell or a one-block device that
     * opens a screen; empty clears it. The server cleans the text ({@link com.wormzjl.icheme.science.equipment.DeviceName})
     * and writes it on the device's block entities, which send it to the clients as they send paint. No engine event: a
     * name is a drawing fact, not process state.
     */
    public record Rename(BlockPos position, String name, long request) implements CustomPacketPayload {
        /** The longest text the wire takes; the name is cut to {@link com.wormzjl.icheme.science.equipment.DeviceName#MAX} after. */
        public static final int MAX_TEXT = 128;
        public static final Type<Rename> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "device_rename"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Rename> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Rename::position,
                ByteBufCodecs.stringUtf8(MAX_TEXT), Rename::name, ByteBufCodecs.VAR_LONG, Rename::request, Rename::new);

        public Rename(BlockPos position, String name) {
            this(position, name, 0);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record RenameAnswer(long request, boolean applied) implements CustomPacketPayload {
        public static final Type<RenameAnswer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "device_rename_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RenameAnswer> STREAM_CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_LONG, RenameAnswer::request, ByteBufCodecs.BOOL, RenameAnswer::applied, RenameAnswer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client: name the device at {@code position}. */
    public static void rename(BlockPos position, String name) {
        rename(position, name, 0);
    }

    public static void rename(BlockPos position, String name, long request) {
        PacketDistributor.sendToServer(new Rename(position, name, request));
    }

    /**
     * Names the device the player may reach and use: a one-block device that opens a screen within its screen's reach, or
     * a structure within its screen's reach (the reach plus its largest size), every one of its cells loaded. Anything
     * else changes nothing; a structure with an unloaded cell answers in chat.
     */
    private static void rename(Rename rename, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        boolean applied = rename(player, rename);
        if (rename.request() != 0) PacketDistributor.sendToPlayer(player, new RenameAnswer(rename.request(), applied));
    }

    private static boolean rename(ServerPlayer player, Rename rename) {
        var level = player.serverLevel();
        var at = rename.position();
        if (!level.isLoaded(at) || !player.mayBuild() || player.isSpectator() || !level.mayInteract(player, at)) return false;
        double reach = com.wormzjl.icheme.world.inventory.FluidDeviceMenu.REACH;
        if (level.getBlockEntity(at) instanceof com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity device) {
            if (!device.nameable() || player.distanceToSqr(at.getCenter()) > reach * reach) return false;
            device.rename(rename.name());
            return true;
        }
        var vessel = EquipmentStructure.find(level, at);
        if (vessel == null) return false;
        var shape = vessel.shape();
        reach += Math.max(shape.sizeX(), Math.max(shape.sizeY(), shape.sizeZ()));
        if (player.distanceToSqr(at.getCenter()) > reach * reach) return false;
        if (EquipmentStructure.rename(level, vessel, rename.name())) return true;
        player.displayClientMessage(Component.translatable("message.icheme.device.rename_unloaded"), true);
        return false;
    }

    /** A design point on the wire: its numbers, its drive, its steam class (0 for none, else its ordinal plus one). */
    private static void writeDuty(RegistryFriendlyByteBuf b, MachineDuty d) {
        b.writeDouble(d.flow());
        b.writeDouble(d.head());
        b.writeDouble(d.polytropicHead());
        b.writeDouble(d.power());
        b.writeVarInt(d.poles());
        b.writeEnum(d.drive());
        b.writeVarInt(d.steam() == null ? 0 : d.steam().ordinal() + 1);
        b.writeDouble(d.exhaust());
        b.writeDouble(d.baseSpeed());
    }

    /** A batch still's options on the wire (protocol 22): its heater, condenser and stages, checked as the options check them. */
    private static com.wormzjl.icheme.science.equipment.BatchStillOptions readStill(RegistryFriendlyByteBuf b) {
        try {
            return new com.wormzjl.icheme.science.equipment.BatchStillOptions(b.readEnum(com.wormzjl.icheme.science.equipment.BatchStillOptions.Heater.class), b.readEnum(com.wormzjl.icheme.science.equipment.BatchStillOptions.Condenser.class), b.readVarInt());
        } catch (IllegalArgumentException invalid) {
            throw new io.netty.handler.codec.DecoderException(invalid.getMessage());
        }
    }

    private static MachineDuty readDuty(RegistryFriendlyByteBuf b) {
        double flow = b.readDouble(), head = b.readDouble(), polytropicHead = b.readDouble(), power = b.readDouble();
        int poles = b.readVarInt();
        var drive = b.readEnum(MachineDuty.Drive.class);
        int steam = b.readVarInt();
        if (steam < 0 || steam > MachineDuty.Steam.values().length) throw new IllegalArgumentException("Unknown steam class " + steam);
        return new MachineDuty(flow, head, polytropicHead, power, poles, drive, steam == 0 ? null : MachineDuty.Steam.values()[steam - 1], b.readDouble(),b.readDouble());
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(NetworkProtocol.VERSION).executesOn(HandlerThread.MAIN);
        registrar.playToServer(ConstructorPayload.TYPE, ConstructorPayload.STREAM_CODEC, EquipmentNetwork::constructor);
        registrar.playToServer(TemplatePayload.TYPE, TemplatePayload.STREAM_CODEC, EquipmentNetwork::template);
        registrar.playToServer(ImportList.TYPE, ImportList.STREAM_CODEC, EquipmentNetwork::importList);
        registrar.playToServer(ImportChoice.TYPE, ImportChoice.STREAM_CODEC, EquipmentNetwork::importChoice);
        registrar.playToServer(Rename.TYPE, Rename.STREAM_CODEC, EquipmentNetwork::rename);
        registrar.playToClient(RenameAnswer.TYPE, RenameAnswer.STREAM_CODEC, (answer, context) ->
                com.wormzjl.icheme.client.gui.common.NameEntry.answered(answer.request(), answer.applied()));
        registrar.playToServer(Deconstruct.TYPE, Deconstruct.STREAM_CODEC, EquipmentNetwork::deconstruct);
        registrar.playToServer(Repair.TYPE, Repair.STREAM_CODEC, EquipmentNetwork::repair);
        registrar.playToServer(StructureState.TYPE, StructureState.STREAM_CODEC, EquipmentNetwork::structureState);
        registrar.playToClient(RepairAnswer.TYPE, RepairAnswer.STREAM_CODEC, (reply, context) ->
                com.wormzjl.icheme.client.gui.screens.EquipmentConstructorScreen.repaired(reply));
        registrar.playToClient(StructureStateAnswer.TYPE, StructureStateAnswer.STREAM_CODEC, (state, context) ->
                com.wormzjl.icheme.client.gui.screens.EquipmentConstructorScreen.structureState(state));
        // Protocol 23 (batch 2026-11-10-custom-shader-system, W10): the far silhouettes' subscription and the registry's records.
        registrar.playToServer(SilhouetteWatch.TYPE, SilhouetteWatch.STREAM_CODEC, (request, context) -> {
            if (context.player() instanceof ServerPlayer player)
                com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.find(player.server).ifPresent(world -> world.watchSilhouettes(player, request.radius(), request.on()));
        });
        registrar.playToClient(SilhouetteBatch.TYPE, SilhouetteBatch.STREAM_CODEC, (batch, context) -> com.wormzjl.icheme.client.fx.state.SilhouetteStore.accept(batch));
        registrar.playToClient(DeconstructAnswer.TYPE, DeconstructAnswer.STREAM_CODEC, (reply, context) ->
                com.wormzjl.icheme.client.gui.screens.EquipmentConstructorScreen.deconstructed(reply));
        registrar.playToClient(ImportListAnswer.TYPE, ImportListAnswer.STREAM_CODEC, (answer, context) -> com.wormzjl.icheme.client.gui.screens.EquipmentConstructorScreen.listed(
                answer.position(), answer.request(), answer.message(), answer.listed()));
        registrar.playToClient(ImportAnswer.TYPE, ImportAnswer.STREAM_CODEC, (answer, context) -> com.wormzjl.icheme.client.gui.screens.EquipmentConstructorScreen.answered(
                answer.position(), answer.request(), answer.imported(), answer.message(), answer.design().map(tag -> EquipmentConstructorBlockEntity.readDesign(tag, EquipmentConstructorBlockEntity.Design.fresh(), repair -> {
                }))));
    }

    /** Client: send a constructor's design, and what to do with it. */
    public static void send(BlockPos position, Design design, Action action, long afterImport, Design base) {
        PacketDistributor.sendToServer(ConstructorPayload.of(position, design, action, afterImport, base));
    }

    /** The constructor a player may edit at {@code position}, or null. */
    private static EquipmentConstructorBlockEntity editable(ServerPlayer player, BlockPos position) {
        var level = player.serverLevel();
        if (!level.isLoaded(position) || !(level.getBlockEntity(position) instanceof EquipmentConstructorBlockEntity constructor)
                || player.distanceToSqr(position.getCenter()) > REACH * REACH || !player.mayBuild() || player.isSpectator() || !level.mayInteract(player, position))
            return null;
        return constructor;
    }

    private static void deconstruct(Deconstruct request, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) maintenance(player, request);
    }

    public static void sendDeconstruct(Deconstruct request) { PacketDistributor.sendToServer(request); }

    private static void repair(Repair request, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) maintenance(player, request);
    }

    private static void maintenance(ServerPlayer player, Maintenance request) {
        var constructor = editable(player, request.position());
        var server = player.server;
        var world = FluidWorldAuthority.find(server).orElse(null);
        if (constructor == null || world == null) {
            answerMaintenance(player, request, false, maintenanceMessage(request, "not_editable"));
            return;
        }
        EquipmentStructure.Vessel vessel;
        try {
            vessel = EquipmentDeconstruction.checked(player, constructor, request.placement(), request.origin(), request.shape(), false).vessel();
        } catch (IllegalStateException refused) {
            answerMaintenance(player, request, false, maintenanceMessage(request, refusalReason(refused)));
            return;
        }
        var level = player.serverLevel();
        var at = vessel.origin();
        var key = new PhysicalFluidTopology.Position(level.dimension().location().toString(), at.getX(), at.getY(), at.getZ());
        long instance = world.structureInstance(key);
        var uuid = player.getUUID();
        boolean repair = request instanceof Repair;
        var action = repair ? ColumnOperatorQueue.Action.REPAIR : ColumnOperatorQueue.Action.REMOVE;
        boolean queued = world.queueColumnAction(key, action, complete -> {
            Consumer<Component> refused = message -> {
                world.publishOperatorReply(() -> answerMaintenance(server.getPlayerList().getPlayer(uuid), request, false, message));
                complete.run();
            };
            if (world.structureInstance(key) != instance) {
                refused.accept(maintenanceMessage(request, "changed"));
                return;
            }
            try {
                if (repair) {
                    EquipmentDeconstruction.checked(player, level, vessel, false);
                    EquipmentRepair.repair(world, level, vessel, outcome -> {
                        boolean done = outcome == Integrity.Outcome.REPAIRED;
                        if (done) {
                            var shape = vessel.shape();
                            var centre = at.getCenter().add((shape.sizeX() - 1) / 2.0, (shape.sizeY() - 1) / 2.0, (shape.sizeZ() - 1) / 2.0);
                            level.playSound(null, centre.x, centre.y, centre.z, net.minecraft.sounds.SoundEvents.SMITHING_TABLE_USE, net.minecraft.sounds.SoundSource.BLOCKS, 1, 1);
                        }
                        var message = Component.translatable(EquipmentRepair.key(outcome));
                        world.publishOperatorReply(() -> answerMaintenance(server.getPlayerList().getPlayer(uuid), request, done, message));
                        complete.run();
                    });
                } else {
                    int cells = EquipmentDeconstruction.remove(player, level, vessel);
                    var message = maintenanceMessage(request, "done", at.toShortString(), cells);
                    world.publishOperatorReply(() -> answerMaintenance(server.getPlayerList().getPlayer(uuid), request, true, message));
                    complete.run();
                }
            } catch (IllegalStateException invalid) {
                refused.accept(maintenanceMessage(request, refusalReason(invalid)));
            }
        });
        if (!queued) answerMaintenance(player, request, false, maintenanceMessage(request, "queue_full"));
    }

    private static String refusalReason(IllegalStateException refused) {
        String reason = refused.getMessage();
        return "not_editable".equals(reason) || "unloaded".equals(reason) || "protected".equals(reason) ? reason : "changed";
    }

    private static Component maintenanceMessage(Maintenance request, String key, Object... args) {
        return Component.translatable("message.icheme.equipment." + (request instanceof Repair ? "repair." : "deconstruct.") + key, args);
    }

    private static void answerMaintenance(ServerPlayer player, Maintenance request, boolean done, Component message) {
        if (player == null || player.isRemoved() || player.hasDisconnected() || player.connection == null) return;
        if (request instanceof Repair)
            PacketDistributor.sendToPlayer(player, new RepairAnswer(request.position(), request.request(), done, message));
        else
            PacketDistributor.sendToPlayer(player, new DeconstructAnswer(request.position(), request.request(), done, message));
    }

    /**
     * The removal group's structure state (WP4): a replay of cached values ({@code EquipmentRepair.state}), answered at once.
     * It runs no solver and creates no state. A structure that is no longer the one on the line answers nothing.
     */
    private static void structureState(StructureState request, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        var constructor = editable(player, request.position());
        var world = com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.find(player.server).orElse(null);
        if (constructor == null || world == null) return;
        var level = player.serverLevel();
        var vessel = com.wormzjl.icheme.world.level.block.EquipmentDeconstruction.target(level, constructor.getBlockPos(), constructor.facing(), request.placement());
        if (vessel == null || !vessel.origin().equals(request.origin()) || com.wormzjl.icheme.world.level.block.EquipmentDeconstruction.stamp(vessel) != request.shape()) return;
        var state = com.wormzjl.icheme.world.level.block.EquipmentRepair.state(world, level, vessel);
        String words = state.words().length() > MAX_WORDS ? state.words().substring(0, MAX_WORDS) : state.words();
        PacketDistributor.sendToPlayer(player, new StructureStateAnswer(request.position(), request.origin(), state.used(), words, request.request()));
    }

    public static void sendRepair(Repair request) { PacketDistributor.sendToServer(request); }

    public static void sendStructureState(StructureState request) { PacketDistributor.sendToServer(request); }

    /**
     * Client to server (protocol 23, batch 2026-11-10-custom-shader-system, W10): subscribe ({@code on}) to the far
     * silhouettes of the placed structures within {@code radius} blocks (at most {@code Silhouettes.MAXIMUM_RADIUS}), or end
     * the subscription. The server answers from the structure registry ({@link SilhouetteBatch}).
     */
    public record SilhouetteWatch(int radius, boolean on) implements CustomPacketPayload {
        public SilhouetteWatch {
            if (radius < 0 || radius > com.wormzjl.icheme.runtime.fluid.Silhouettes.MAXIMUM_RADIUS) throw new IllegalArgumentException("Invalid silhouette radius");
        }
        public static final Type<SilhouetteWatch> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "silhouette_watch"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SilhouetteWatch> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SilhouetteWatch::radius, ByteBufCodecs.BOOL, SilhouetteWatch::on, SilhouetteWatch::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** The most placements one silhouette batch carries: a full set crosses in several ({@link #sendSilhouettes}). */
    public static final int SILHOUETTES_PER_BATCH = 32;

    /**
     * Server to client (protocol 23, W10): the registry's records of placed structures for the far silhouettes, as stored:
     * each one's origin, shape (the shell's shape tag, {@code EquipmentShellBlockEntity.writeShape}) and paint
     * ({@link Paint#encode}); then the origins of those that left the subscription (removed, or now out of reach). A
     * {@code reset} batch starts a full set: the client drops what it held first.
     */
    public record SilhouetteBatch(boolean reset, List<com.wormzjl.icheme.runtime.fluid.Silhouettes.Placement> placed, List<BlockPos> removed) implements CustomPacketPayload {
        public SilhouetteBatch {
            placed = List.copyOf(placed);
            removed = removed.stream().map(BlockPos::immutable).toList();
            if (placed.size() > SILHOUETTES_PER_BATCH || removed.size() > com.wormzjl.icheme.runtime.fluid.Silhouettes.MAXIMUM_STRUCTURES)
                throw new IllegalArgumentException("Too many silhouettes in one batch");
        }
        public static final Type<SilhouetteBatch> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "silhouette_batch"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SilhouetteBatch> STREAM_CODEC = new StreamCodec<>() {
            public SilhouetteBatch decode(RegistryFriendlyByteBuf b) {
                boolean reset = b.readBoolean();
                // A placement: its origin (8 bytes), its shape tag (a type byte at least) and its paint (a VarInt length at least).
                int n = Wire.count(b, SILHOUETTES_PER_BATCH, Long.BYTES + 2, "silhouette");
                var placed = new java.util.ArrayList<com.wormzjl.icheme.runtime.fluid.Silhouettes.Placement>(n);
                for (int i = 0; i < n; i++) {
                    var origin = b.readBlockPos();
                    var tag = b.readNbt();
                    var read = tag == null ? null : com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity.readShape(tag);
                    if (read == null || read.shape() == null) throw new IllegalArgumentException("A silhouette needs a current shape");
                    placed.add(new com.wormzjl.icheme.runtime.fluid.Silhouettes.Placement(origin, read.shape(), Paint.decode(b.readVarIntArray(2))));
                }
                var removed = Wire.positions(b, com.wormzjl.icheme.runtime.fluid.Silhouettes.MAXIMUM_STRUCTURES, "silhouette removal");
                return new SilhouetteBatch(reset, placed, removed);
            }

            public void encode(RegistryFriendlyByteBuf b, SilhouetteBatch p) {
                b.writeBoolean(p.reset);
                b.writeVarInt(p.placed.size());
                for (var s : p.placed) {
                    b.writeBlockPos(s.origin());
                    var tag = new CompoundTag();
                    com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity.writeShape(tag, s.shape());
                    b.writeNbt(tag);
                    b.writeVarIntArray(s.paint().encode());
                }
                Wire.positions(b, p.removed);
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server: sends {@code batch} to {@code player} in batches of at most {@link #SILHOUETTES_PER_BATCH} placements, the reset
     * (if any) on the first, the removals on the last.
     */
    public static void sendSilhouettes(ServerPlayer player, com.wormzjl.icheme.runtime.fluid.Silhouettes.Batch batch) {
        for (var part : split(batch)) PacketDistributor.sendToPlayer(player, part);
    }

    /** {@code batch} as its wire batches ({@link #sendSilhouettes}): at least one for a reset or for removals. */
    public static List<SilhouetteBatch> split(com.wormzjl.icheme.runtime.fluid.Silhouettes.Batch batch) {
        var out = new java.util.ArrayList<SilhouetteBatch>();
        var placed = batch.placed();
        int parts = Math.max(1, (placed.size() + SILHOUETTES_PER_BATCH - 1) / SILHOUETTES_PER_BATCH);
        for (int k = 0; k < parts; k++) {
            var slice = placed.subList(Math.min(placed.size(), k * SILHOUETTES_PER_BATCH), Math.min(placed.size(), (k + 1) * SILHOUETTES_PER_BATCH));
            out.add(new SilhouetteBatch(batch.reset() && k == 0, slice, k == parts - 1 ? batch.removed() : List.of()));
        }
        return out;
    }

    /** Client: subscribe to the far silhouettes within {@code radius} blocks, or ({@code on} false) end the subscription. */
    public static void watchSilhouettes(int radius, boolean on) {
        PacketDistributor.sendToServer(new SilhouetteWatch(Math.clamp(radius, 0, com.wormzjl.icheme.runtime.fluid.Silhouettes.MAXIMUM_RADIUS), on));
    }

    /** Applies the screen's design, then keeps it or builds it. */
    private static void constructor(ConstructorPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        var constructor = editable(player, payload.position());
        if (constructor == null) return;
        if (payload.afterImport() != 0 && !constructor.acceptedImport(player.getUUID(), payload.afterImport())) {
            if (payload.action() == Action.BUILD)
                player.sendSystemMessage(Component.translatable("message.icheme.equipment.import_changed").withStyle(ChatFormatting.RED));
            return;
        }
        EquipmentConstructorBlockEntity.Design design;
        try {
            design = payload.design(constructor.design());
        } catch (IllegalArgumentException invalid) {
            player.sendSystemMessage(Component.translatable("message.icheme.equipment.invalid", invalid.getMessage()).withStyle(ChatFormatting.RED));
            return;
        }
        constructor.apply(design, payload.afterImport() != 0);
        if (payload.action() == Action.BUILD) build(player, constructor, design);
    }

    private static void build(ServerPlayer player, EquipmentConstructorBlockEntity constructor, EquipmentConstructorBlockEntity.Design design) {
        if (!design.buildable()) {
            player.sendSystemMessage(Component.translatable("message.icheme.equipment.import_first", IMPORT_REACH).withStyle(ChatFormatting.RED));
            return;
        }
        var vessel = constructor.vessel(design);
        // Overlapping side connections are a design the screen shows but the server does not build.
        if (!vessel.shape().clashes().isEmpty()) {
            player.sendSystemMessage(Component.translatable("message.icheme.equipment.clash").withStyle(ChatFormatting.RED));
            return;
        }
        // The calculator checked the nozzles on the least skirt; this column stands on the constructor's.
        var misfit = design.form().column() ? ColumnDesign.misfit(vessel.shape()) : java.util.Optional.<String>empty();
        if (misfit.isPresent()) {
            player.sendSystemMessage(Component.translatable("message.icheme.equipment.misfit", misfit.get()).withStyle(ChatFormatting.RED));
            return;
        }
        // A draft from before its service's sizes (a 0.42.0 steam kettle under 1.25 m, a boiler off its fixed length).
        if (!com.wormzjl.icheme.science.equipment.UnitDesign.keepsServiceSizes(vessel.shape())) {
            player.sendSystemMessage(Component.translatable("message.icheme.equipment.service_sizes").withStyle(ChatFormatting.RED));
            return;
        }
        try {
            // An imported trickle bed's design (S1.6) stays with what it built: its registration cell keeps it.
            var reactor = vessel.shape().kind() == com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.TRICKLE_BED_REACTOR ? design.reactor() : null;
            int placed = EquipmentStructure.place(player.serverLevel(), vessel.origin(), vessel.shape(), design.paint(), design.name(), Integer.MAX_VALUE, player, reactor);
            com.wormzjl.icheme.runtime.tutorial.TutorialTriggers.EQUIPMENT_BUILT.get().trigger(player, vessel.shape());
            var at = vessel.origin().toShortString();
            var kind = Component.translatable("gui.icheme.vessel.title." + vessel.shape().kind().name().toLowerCase(java.util.Locale.ROOT));
            // An unnamed design was built with its plant tag (EquipmentStructure.place): the message names what was built.
            var name = EquipmentStructure.name(player.serverLevel(), vessel);
            player.sendSystemMessage(!name.isEmpty() ? Component.translatable("message.icheme.equipment.built_named", name, kind, placed, at)
                    : design.form().column()
                    ? Component.translatable("message.icheme.equipment.built_column", vessel.shape().diameter(), vessel.shape().trays().count(), placed, at)
                    : vessel.shape().designed() ? Component.translatable("message.icheme.equipment.built_unit",
                    kind, placed, at)
                    : Component.translatable("message.icheme.equipment.built", design.diameter(), design.tangentLength(), placed, at));
        } catch (IllegalStateException blocked) {
            player.sendSystemMessage(Component.translatable("message.icheme.equipment.blocked", blocked.getMessage()).withStyle(ChatFormatting.RED));
        }
    }

    /** Lists the designs of the process simulator nearest the constructor; always answered. */
    private static void importList(ImportList request, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        var at = request.position();
        var constructor = editable(player, at);
        if (constructor == null) {
            PacketDistributor.sendToPlayer(player, new ImportListAnswer(at, request.request(), Component.translatable("message.icheme.equipment.not_editable"), new CompoundTag()));
            return;
        }
        var simulator = constructor.simulator(IMPORT_REACH);
        var designs = simulator.map(ProcessSimulatorBlockEntity::listed).orElse(List.of());
        var listed = SentDesignTags.wrap(designs);
        var message = simulator.isEmpty() ? Component.translatable("message.icheme.equipment.no_calculator", IMPORT_REACH)
                : designs.isEmpty() ? Component.translatable("message.icheme.equipment.no_design") : Component.empty();
        PacketDistributor.sendToPlayer(player, new ImportListAnswer(at, request.request(), message, listed));
    }

    /** Lands a choice only if it still matches the item the screen listed and previewed. */
    private static void importChoice(ImportChoice choice, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        var at = choice.position();
        var constructor = editable(player, at);
        if (constructor == null) {
            answer(player, at, choice.request(), false, Component.translatable("message.icheme.equipment.not_editable"), null);
            return;
        }
        var simulator = constructor.simulator(IMPORT_REACH);
        if (simulator.isEmpty()) {
            answer(player, at, choice.request(), false, Component.translatable("message.icheme.equipment.no_calculator", IMPORT_REACH), constructor.design());
            return;
        }
        var designs = simulator.get().listed();
        int i = choice.index();
        if (i < 0 || i >= designs.size() || !selected(designs.get(i)).equals(choice.expected())) {
            answer(player, at, choice.request(), false, Component.translatable("message.icheme.equipment.import_changed"), constructor.design());
            return;
        }
        var sent = designs.get(i);
        EquipmentConstructorBlockEntity.Design design;
        try {
            design = importDesign(constructor.design(), sent, choice.name());
        } catch (IllegalArgumentException refused) {
            answer(player, at, choice.request(), false, Component.translatable("message.icheme.equipment.invalid", refused.getMessage()), constructor.design());
            return;
        }
        constructor.applyImport(design, player.getUUID(), choice.request());
        answer(player, at, choice.request(), true, imported(sent), design);
    }

    private static CompoundTag selected(SentDesign sent) {
        return SentDesignTags.wrap(List.of(sent));
    }

    /** The same landing operation projects the client draft and applies the checked server design. */
    public static EquipmentConstructorBlockEntity.Design importDesign(EquipmentConstructorBlockEntity.Design draft, SentDesign sent, String name) {
        return draft.landed(sent).withName(sent.tag().isEmpty() ? com.wormzjl.icheme.science.equipment.DeviceName.NONE : name).repaintedFrom(draft.form());
    }

    /** Constructs a column template on both the client draft and the server's own design. */
    public static EquipmentConstructorBlockEntity.Design templateDesign(EquipmentConstructorBlockEntity.Design draft, V3ColumnInput input) {
        return draft.imported(ColumnDesign.of(input, ColumnComponents.Choices.DEFAULT.fit(input.pumparounds().size()))).repaintedFrom(draft.form());
    }

    /** What an import says: a column as the calculator counts it (its trays with the condenser and reboiler), a unit by its name, its kind and how many to build. */
    static Component imported(SentDesign sent) {
        var column = sent.column();
        if (column != null && sent.tag().isEmpty())
            return column.trays().absorber() ? Component.translatable("message.icheme.equipment.imported_absorber", column.trays().count(), column.diameter())
                    : Component.translatable("message.icheme.equipment.imported", column.trays().count(), column.trays().feed() + 1, column.diameter());
        if (column != null && column.trays().absorber())
            return Component.translatable("message.icheme.equipment.imported_absorber_named", name(sent), column.trays().count(), column.diameter());
        if (column != null)
            return Component.translatable("message.icheme.equipment.imported_column", name(sent), column.trays().count(), column.trays().feed() + 1, column.diameter());
        return Component.translatable("message.icheme.equipment.imported_unit", name(sent), kind(sent.shape()), sent.count());
    }

    /** A sent design's name, as the Import page's ({@code ConstructorColumn.listed}) in the reader's language: its tag, a member's own name after it; the calculator's untagged design by what it is. */
    static Component name(SentDesign sent) {
        if (sent.tag().isEmpty()) return Component.translatable("gui.icheme.equipment_constructor.import.saved");
        if (sent.member().isEmpty()) return Component.literal(sent.tag());
        String member = sent.member();
        var pa = SheetSizing.PumparoundMember.of(member);
        var own = pa != null ? Component.translatable("gui.icheme.flowsheet.sizing.member." + pa.key(), pa.pumparound())
                : Component.translatable("gui.icheme.flowsheet.sizing.member." + member.replace(' ', '_'));
        return Component.translatable("gui.icheme.equipment_constructor.import.member", sent.tag(), own);
    }

    /** What a shape builds, as the constructor names it: a drum standing or lying. */
    static Component kind(EquipmentShape shape) {
        if (shape.kind() == EquipmentShape.Kind.DRUM)
            return Component.translatable("gui.icheme.equipment_constructor.equipment." + (shape.orientation() == EquipmentShape.Orientation.VERTICAL ? "vertical_drum" : "horizontal_drum"));
        return Component.translatable("gui.icheme.vessel.title." + shape.kind().name().toLowerCase(java.util.Locale.ROOT));
    }

    /** Client: ask for the designs of the process simulator nearest the constructor at {@code position}. */
    public static void sendImportList(BlockPos position, long request) {
        PacketDistributor.sendToServer(new ImportList(position, request));
    }

    /** Client: land {@code sent}, design {@code index} of the list, on the constructor at {@code position}, after its draft. */
    public static void sendImportChoice(BlockPos position, long request, int index, SentDesign sent, String name) {
        String shown = name.length() > Rename.MAX_TEXT ? name.substring(0, Rename.MAX_TEXT) : name;
        PacketDistributor.sendToServer(new ImportChoice(position, request, index, selected(sent), shown));
    }

    /** Client: send a column template for the constructor at {@code position}, after its draft. */
    public static void sendTemplate(BlockPos position, long request, String name, V3ColumnInput input) {
        String shown = name.length() > TemplatePayload.MAX_NAME ? name.substring(0, TemplatePayload.MAX_NAME) : name;
        PacketDistributor.sendToServer(new TemplatePayload(position, request, shown, input));
    }

    /** Makes the template's column design and sets it on the constructor's design, as an import does; always answered. */
    private static void template(TemplatePayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        var at = payload.position();
        var constructor = editable(player, at);
        if (constructor == null) {
            answer(player, at, payload.request(), false, Component.translatable("message.icheme.equipment.not_editable"), null);
            return;
        }
        EquipmentConstructorBlockEntity.Design design;
        try {
            design = templateDesign(constructor.design(), payload.input());
        } catch (IllegalArgumentException refused) {
            answer(player, at, payload.request(), false, Component.translatable("message.icheme.equipment.template_refused", payload.name(), refused.getMessage()), constructor.design());
            return;
        }
        constructor.applyImport(design, player.getUUID(), payload.request());
        var column = design.column();
        // The calculator's numbering: its trays and the condenser and reboiler.
        answer(player, at, payload.request(), true, Component.translatable("message.icheme.equipment.template", payload.name(), column.trays().trays() + 2, column.trays().feed() + 1, column.diameter()), design);
    }

    /** The outcome and the current draft, where the player was permitted to read it. */
    private static void answer(ServerPlayer player, BlockPos at, long request, boolean imported, Component message,
                               EquipmentConstructorBlockEntity.@org.jetbrains.annotations.Nullable Design design) {
        Optional<CompoundTag> tags = Optional.empty();
        if (design != null) {
            var tag = new CompoundTag();
            EquipmentConstructorBlockEntity.writeDesign(tag, design);
            tags = Optional.of(tag);
        }
        PacketDistributor.sendToPlayer(player, new ImportAnswer(at, request, imported, message, tags));
    }
}
