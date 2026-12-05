package com.wormzjl.icheme.network;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.control.ColumnCommands;
import com.wormzjl.icheme.runtime.control.ConsoleOpens;
import com.wormzjl.icheme.runtime.control.ConverterCommands;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.control.ControlSettings;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.world.inventory.AlarmBeaconMenu;
import com.wormzjl.icheme.world.inventory.ControlPanelMenu;

import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.HandlerThread;

import java.util.*;

/**
 * Structural cable actions are checked atomically. Loop edits are queued; readings only serve
 * subscribed menus.
 */
public final class ControlNetwork {
    private ControlNetwork() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String path) {
        return new CustomPacketPayload.Type<>(
                ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, path));
    }

    /**
     * A controller's settings edit; {@code holdOutput} (control system brief 15) means "keep the output": with no hand value sent,
     * a loop the edit leaves switched off keeps its output, from Auto where its last write put it, already off its held value
     * (none stays none; {@code ControlService.capture}). A client sends it on every edit of a loop in Hand but Release and an
     * edit that sets a hand value.
     */
    public record Edit(int menu, long sequence, UUID panel, long revision, ControlSettings settings, boolean holdOutput)
            implements CustomPacketPayload {
        public static final Type<Edit> TYPE = ControlNetwork.type("control_edit");
        public static final StreamCodec<RegistryFriendlyByteBuf, Edit> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeVarLong(p.sequence);
                            b.writeUUID(p.panel);
                            b.writeLong(p.revision);
                            b.writeNbt(p.settings.save());
                            b.writeBoolean(p.holdOutput);
                        },
                        b ->
                                new Edit(
                                        b.readVarInt(),
                                        b.readVarLong(),
                                        b.readUUID(),
                                        b.readLong(),
                                        ControlSettings.load(Objects.requireNonNull(b.readNbt())),
                                        b.readBoolean()));

        @Override
        public Type<Edit> type() {
            return TYPE;
        }
    }

    /**
     * A box's program edit from its Program page (control system brief 5): the program's saved form
     * ({@code ProgramFacts.save()}), absent to drop the program so the settings act again. Queued and answered as {@link Edit}.
     */
    public record ProgramEdit(int menu, long sequence, UUID panel, long revision, @org.jetbrains.annotations.Nullable CompoundTag program)
            implements CustomPacketPayload {
        public static final Type<ProgramEdit> TYPE = ControlNetwork.type("control_program_edit");
        public static final StreamCodec<RegistryFriendlyByteBuf, ProgramEdit> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeVarLong(p.sequence);
                            b.writeUUID(p.panel);
                            b.writeLong(p.revision);
                            b.writeBoolean(p.program != null);
                            if (p.program != null) b.writeNbt(p.program);
                        },
                        b -> {
                            int menu = b.readVarInt();
                            long sequence = b.readVarLong();
                            var panel = b.readUUID();
                            long revision = b.readLong();
                            var program = b.readBoolean() ? Objects.requireNonNull(b.readNbt()) : null;
                            return new ProgramEdit(menu, sequence, panel, revision, program);
                        });

        @Override
        public Type<ProgramEdit> type() {
            return TYPE;
        }
    }

    /** An operator's press of a push block of a box's running program (control system brief 5), by the block's id. */
    public record ProgramPress(int menu, long sequence, UUID panel, String block) implements CustomPacketPayload {
        /** The longest block id ({@code Block.checkId}). */
        public static final int MAX_BLOCK = 16;
        public static final Type<ProgramPress> TYPE = ControlNetwork.type("control_program_press");
        public static final StreamCodec<RegistryFriendlyByteBuf, ProgramPress> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeVarLong(p.sequence);
                            b.writeUUID(p.panel);
                            b.writeUtf(p.block, MAX_BLOCK);
                        },
                        b -> new ProgramPress(b.readVarInt(), b.readVarLong(), b.readUUID(), b.readUtf(MAX_BLOCK)));

        @Override
        public Type<ProgramPress> type() {
            return TYPE;
        }
    }

    /**
     * A console's chosen readings (control system brief 11): the menu, a request sequence, the console's revision and the
     * list in the order chosen. The decoder takes at most {@link #MAX_READINGS}; the server refuses more than a console plots.
     */
    /**
     * A display wall's own settings (control system brief 20, section 4.4, {@code icheme-33}): its layout, title, chosen
     * readings and framed part of the sheet ({@code view}, null for "Fit all"), queued as the wall's own edit
     * ({@code ControlService.wall}). The decoder takes at most {@link #MAX_READINGS} readings and a title of {@link #MAX_TITLE}
     * characters; the server answers past the facts' limits itself.
     */
    public record WallEdit(int menu, long sequence, long revision, com.wormzjl.icheme.runtime.control.WallFacts.Layout layout, String title,
                           List<UUID> readings, com.wormzjl.icheme.runtime.control.WallFacts.View view) implements CustomPacketPayload {
        public static final int MAX_READINGS = 16, MAX_TITLE = 64;
        public static final Type<WallEdit> TYPE = ControlNetwork.type("control_wall");
        public static final StreamCodec<RegistryFriendlyByteBuf, WallEdit> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeVarLong(p.sequence);
                            b.writeVarLong(p.revision);
                            b.writeVarInt(p.layout.ordinal());
                            b.writeUtf(p.title, MAX_TITLE);
                            b.writeVarInt(p.readings.size());
                            for (var reading : p.readings) b.writeUUID(reading);
                            b.writeBoolean(p.view != null);
                            if (p.view != null) {
                                b.writeVarInt(p.view.x());
                                b.writeVarInt(p.view.y());
                                b.writeVarInt(p.view.width());
                                b.writeVarInt(p.view.height());
                            }
                        },
                        b -> {
                            int menu = b.readVarInt();
                            long sequence = b.readVarLong(), revision = b.readVarLong();
                            int layout = b.readVarInt();
                            var layouts = com.wormzjl.icheme.runtime.control.WallFacts.Layout.values();
                            if (layout < 0 || layout >= layouts.length) throw new io.netty.handler.codec.DecoderException("Unknown wall layout: " + layout);
                            String title = b.readUtf(MAX_TITLE);
                            int count = b.readVarInt();
                            if (count < 0 || count > MAX_READINGS) throw new io.netty.handler.codec.DecoderException("Too many wall readings: " + count);
                            var readings = new java.util.ArrayList<UUID>(count);
                            for (int i = 0; i < count; i++) readings.add(b.readUUID());
                            com.wormzjl.icheme.runtime.control.WallFacts.View view = null;
                            if (b.readBoolean()) {
                                try {
                                    view = new com.wormzjl.icheme.runtime.control.WallFacts.View(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt());
                                } catch (IllegalArgumentException invalid) {
                                    throw new io.netty.handler.codec.DecoderException("Invalid wall view");
                                }
                            }
                            return new WallEdit(menu, sequence, revision, layouts[layout], title, readings, view);
                        });

        public WallEdit {
            java.util.Objects.requireNonNull(layout);
            java.util.Objects.requireNonNull(title);
            readings = List.copyOf(readings);
        }

        @Override
        public Type<WallEdit> type() {
            return TYPE;
        }
    }

    /** The source DCS chosen from a wall's menu. Unlink names the wall itself. */
    public record WallLink(int menu, long sequence, UUID source, long revision, boolean linked) implements CustomPacketPayload {
        public static final Type<WallLink> TYPE = ControlNetwork.type("control_wall_link");
        public static final StreamCodec<RegistryFriendlyByteBuf, WallLink> CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeVarInt(p.menu);
                    b.writeVarLong(p.sequence);
                    b.writeUUID(p.source);
                    b.writeVarLong(p.revision);
                    b.writeBoolean(p.linked);
                },
                b -> new WallLink(b.readVarInt(), b.readVarLong(), b.readUUID(), b.readVarLong(), b.readBoolean()));

        @Override
        public Type<WallLink> type() {
            return TYPE;
        }
    }

    public record DcsViewport(int menu, com.wormzjl.icheme.runtime.control.DcsDisplay display) implements CustomPacketPayload {
        public static final Type<DcsViewport> TYPE = ControlNetwork.type("control_dcs_viewport");
        public static final StreamCodec<RegistryFriendlyByteBuf, DcsViewport> CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeVarInt(p.menu);
                    p.display.write(b);
                },
                b -> new DcsViewport(b.readVarInt(), com.wormzjl.icheme.runtime.control.DcsDisplay.read(b)));

        @Override
        public Type<DcsViewport> type() {
            return TYPE;
        }
    }

    /**
     * The display walls a client watches (control system brief 20, section 4.3): the origins of the walls to watch, at most
     * {@link #MAX} (the nearest formed walls it sees), and those to drop. Display only: no protocol number.
     */
    public record WallWatch(List<BlockPos> watch, List<BlockPos> drop) implements CustomPacketPayload {
        public static final int MAX = com.wormzjl.icheme.runtime.control.ControlService.WALLS_WATCHED;
        public static final Type<WallWatch> TYPE = ControlNetwork.type("control_wall_watch");
        public static final StreamCodec<RegistryFriendlyByteBuf, WallWatch> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.watch.size());
                            for (var pos : p.watch) b.writeBlockPos(pos);
                            b.writeVarInt(p.drop.size());
                            for (var pos : p.drop) b.writeBlockPos(pos);
                        },
                        b -> new WallWatch(positions(b), positions(b)));

        private static List<BlockPos> positions(RegistryFriendlyByteBuf b) {
            int count = b.readVarInt();
            if (count < 0 || count > MAX) throw new io.netty.handler.codec.DecoderException("Too many walls: " + count);
            var out = new java.util.ArrayList<BlockPos>(count);
            for (int i = 0; i < count; i++) out.add(b.readBlockPos());
            return out;
        }

        public WallWatch {
            watch = List.copyOf(watch);
            drop = List.copyOf(drop);
            if (watch.size() > MAX || drop.size() > MAX) throw new IllegalArgumentException("Too many walls");
        }

        @Override
        public Type<WallWatch> type() {
            return TYPE;
        }
    }

    /**
     * A watched display wall's view (brief 20, section 4.3): its origin, what its painter reads of its station's snapshot
     * ({@code ControlPublication.wallView}) and the online tick it was published at. Display only: no protocol number.
     */
    public record WallDisplay(BlockPos origin, CompoundTag view, long tick) implements CustomPacketPayload {
        public static final Type<WallDisplay> TYPE = ControlNetwork.type("control_wall_display");
        public static final StreamCodec<RegistryFriendlyByteBuf, WallDisplay> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeBlockPos(p.origin);
                            b.writeNbt(p.view);
                            b.writeVarLong(p.tick);
                        },
                        b -> new WallDisplay(b.readBlockPos(), Objects.requireNonNull(b.readNbt()), b.readVarLong()));

        @Override
        public Type<WallDisplay> type() {
            return TYPE;
        }
    }

    /**
     * A right-click on a display wall: the origin and the hit kind and key, or {@code settings} for a sneak-right-click.
     * The server opens the wall's settings or the linked terminal ({@link ControlPanelMenu#openWall}).
     */
    public record WallOpen(BlockPos origin, String kind, String key) implements CustomPacketPayload {
        public static final int MAX_KIND = 16;
        public static final Type<WallOpen> TYPE = ControlNetwork.type("control_wall_open");
        public static final StreamCodec<RegistryFriendlyByteBuf, WallOpen> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeBlockPos(p.origin);
                            b.writeUtf(p.kind, MAX_KIND);
                            b.writeUtf(p.key, TilePlace.MAX_KEY);
                        },
                        b -> new WallOpen(b.readBlockPos(), b.readUtf(MAX_KIND), b.readUtf(TilePlace.MAX_KEY)));

        public WallOpen {
            Objects.requireNonNull(origin);
            kind = kind == null || kind.length() > MAX_KIND ? "" : kind;
            key = key == null || key.length() > TilePlace.MAX_KEY ? "" : key;
        }

        @Override
        public Type<WallOpen> type() {
            return TYPE;
        }
    }

    public record TrendEdit(int menu, long sequence, long revision, List<UUID> readings) implements CustomPacketPayload {
        /** The most readings the decoder takes: the server answers past {@code ControlFacts.Panel.TRENDS} itself. */
        public static final int MAX_READINGS = 16;
        public static final Type<TrendEdit> TYPE = ControlNetwork.type("control_trend");
        public static final StreamCodec<RegistryFriendlyByteBuf, TrendEdit> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeVarLong(p.sequence);
                            b.writeVarLong(p.revision);
                            b.writeVarInt(p.readings.size());
                            for (var reading : p.readings) b.writeUUID(reading);
                        },
                        b -> {
                            int menu = b.readVarInt();
                            long sequence = b.readVarLong(), revision = b.readVarLong();
                            int count = b.readVarInt();
                            if (count < 0 || count > MAX_READINGS) throw new io.netty.handler.codec.DecoderException("Too many trend readings: " + count);
                            var readings = new java.util.ArrayList<UUID>(count);
                            for (int i = 0; i < count; i++) readings.add(b.readUUID());
                            return new TrendEdit(menu, sequence, revision, readings);
                        });

        public TrendEdit {
            readings = List.copyOf(readings);
        }

        @Override
        public Type<TrendEdit> type() {
            return TYPE;
        }
    }

    /**
     * A tile's place on a console's plant sheet (control system brief 13): the menu, a request sequence, the console's revision,
     * the tile's key and its place in design px, or, with {@code reset}, the key alone to give it back to the default rule. The
     * decoder takes a key of at most {@link #MAX_KEY} characters.
     */
    public record TilePlace(int menu, long sequence, long revision, String key, boolean reset, int x, int y) implements CustomPacketPayload {
        public static final int MAX_KEY = 96;
        public static final Type<TilePlace> TYPE = ControlNetwork.type("control_place");
        public static final StreamCodec<RegistryFriendlyByteBuf, TilePlace> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeVarLong(p.sequence);
                            b.writeVarLong(p.revision);
                            b.writeUtf(p.key, MAX_KEY);
                            b.writeBoolean(p.reset);
                            b.writeVarInt(p.x);
                            b.writeVarInt(p.y);
                        },
                        b -> new TilePlace(b.readVarInt(), b.readVarLong(), b.readVarLong(), b.readUtf(MAX_KEY), b.readBoolean(), b.readVarInt(), b.readVarInt()));

        @Override
        public Type<TilePlace> type() {
            return TYPE;
        }
    }

    /** One stream label or canonical route edit. An empty value gives that part back to its default. */
    public record StreamEdit(int menu, long sequence, long revision, String key, String name, List<ControlFacts.Place> route,
                             List<ControlFacts.Place> expectedRoute)
            implements CustomPacketPayload {
        public static final Type<StreamEdit> TYPE = ControlNetwork.type("control_stream");
        public static final StreamCodec<RegistryFriendlyByteBuf, StreamEdit> CODEC =
                StreamCodec.of((b, p) -> {
                    b.writeVarInt(p.menu());
                    b.writeVarLong(p.sequence());
                    b.writeVarLong(p.revision());
                    b.writeUtf(p.key(), ControlFacts.Panel.KEY_LENGTH);
                    b.writeBoolean(p.name() != null);
                    if (p.name() != null) {
                        b.writeUtf(p.name(), ControlFacts.StreamStyle.MAX_NAME);
                    } else {
                        writeRoute(b, p.route());
                        b.writeBoolean(p.expectedRoute() != null);
                        if (p.expectedRoute() != null) writeRoute(b, p.expectedRoute());
                    }
                }, b -> {
                    int menu = b.readVarInt();
                    long sequence = b.readVarLong(), revision = b.readVarLong();
                    String key = b.readUtf(ControlFacts.Panel.KEY_LENGTH);
                    if (b.readBoolean()) {
                        return new StreamEdit(menu, sequence, revision, key, b.readUtf(ControlFacts.StreamStyle.MAX_NAME), null);
                    }
                    var route = readRoute(b);
                    var expectedRoute = b.readBoolean() ? readRoute(b) : null;
                    return new StreamEdit(menu, sequence, revision, key, null, route, expectedRoute);
                });

        private static void writeRoute(RegistryFriendlyByteBuf b, List<ControlFacts.Place> points) {
            b.writeVarInt(points.size());
            for (var point : points) {
                b.writeVarInt(point.x());
                b.writeVarInt(point.y());
            }
        }

        private static List<ControlFacts.Place> readRoute(RegistryFriendlyByteBuf b) {
            int count = Wire.count(b, ControlFacts.StreamStyle.MAX_ROUTE, 2, "stream route point");
            var route = new ArrayList<ControlFacts.Place>(count);
            for (int i = 0; i < count; i++) route.add(new ControlFacts.Place(b.readVarInt(), b.readVarInt()));
            return route;
        }

        public StreamEdit(int menu, long sequence, long revision, String key, String name, List<ControlFacts.Place> route) {
            this(menu, sequence, revision, key, name, route, null);
        }

        public StreamEdit {
            if ((name == null) == (route == null) || route != null && route.size() > ControlFacts.StreamStyle.MAX_ROUTE
                    || expectedRoute != null && (route == null || expectedRoute.size() > ControlFacts.StreamStyle.MAX_ROUTE)) {
                throw new IllegalArgumentException("Invalid stream edit");
            }
            if (route != null) route = List.copyOf(route);
            if (expectedRoute != null) expectedRoute = List.copyOf(expectedRoute);
        }

        @Override
        public Type<StreamEdit> type() {
            return TYPE;
        }
    }

    public record View(int menu, UUID panel, CompoundTag data) implements CustomPacketPayload {
        public static final Type<View> TYPE = ControlNetwork.type("control_view");
        public static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeUUID(p.panel);
                            b.writeNbt(p.data);
                        },
                        b ->
                                new View(
                                        b.readVarInt(),
                                        b.readUUID(),
                                        Objects.requireNonNull(b.readNbt())));

        @Override
        public Type<View> type() {
            return TYPE;
        }
    }

    /**
     * A menu's pages: its controllers' and devices' pages; a console's tab, and its Tags page's kind key, find text (at most
     * {@code DcsView.FIND_LIMIT} characters) and page (brief 10); the Trends page's span ({@code DcsView.Span} ordinal; anything
     * else reads as 5 minutes) and whether its reading picker is open (brief 11); the Flowsheet page's picked reading, and its
     * picked equipment: a tile's key (at most {@link TilePlace#MAX_KEY} characters) and a column part's slot (at most
     * {@link #MAX_SLOT}), or a stable stream key. Each pick is empty for none. A box's and the alarm beacon's menus read the first two.
     */
    public record Browse(int menu, int controllers, int devices, int tab, int kind, String find, int tagPage, int span, boolean picking, UUID pick,
                         String pickTile, String pickSlot, String pickStream)
            implements CustomPacketPayload {
        public static final int MAX_SLOT = 48;

        public Browse(int menu, int controllers, int devices) {
            this(menu, controllers, devices, 0, 0, "", 0, 0, false, null, "", "");
        }

        public Browse(int menu, int controllers, int devices, int tab, int kind, String find, int tagPage, int span, boolean picking) {
            this(menu, controllers, devices, tab, kind, find, tagPage, span, picking, null, "", "");
        }

        public Browse(int menu, int controllers, int devices, int tab, int kind, String find, int tagPage, int span, boolean picking,
                      UUID pick, String pickTile, String pickSlot) {
            this(menu, controllers, devices, tab, kind, find, tagPage, span, picking, pick, pickTile, pickSlot, "");
        }

        public Browse {
            find = com.wormzjl.icheme.runtime.control.DcsView.find(find);
            pickTile = pickTile == null || pickTile.length() > TilePlace.MAX_KEY ? "" : pickTile;
            pickSlot = pickSlot == null || pickSlot.length() > MAX_SLOT || pickTile.isEmpty() ? "" : pickSlot;
            pickStream = pickStream == null || pickStream.length() > TilePlace.MAX_KEY ? "" : pickStream;
        }

        public static final Type<Browse> TYPE = ControlNetwork.type("control_browse");
        public static final StreamCodec<RegistryFriendlyByteBuf, Browse> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeVarInt(p.controllers);
                            b.writeVarInt(p.devices);
                            b.writeVarInt(p.tab);
                            b.writeVarInt(p.kind);
                            b.writeUtf(p.find, com.wormzjl.icheme.runtime.control.DcsView.FIND_LIMIT * 4);
                            b.writeVarInt(p.tagPage);
                            b.writeVarInt(p.span);
                            b.writeBoolean(p.picking);
                            // The Flowsheet page's picked reading (brief 13): a flag, then its id.
                            b.writeBoolean(p.pick != null);
                            if (p.pick != null) b.writeUUID(p.pick);
                            // Its picked equipment (brief 13): a tile's key and a part's slot, empty for none.
                            b.writeUtf(p.pickTile, TilePlace.MAX_KEY);
                            b.writeUtf(p.pickSlot, MAX_SLOT);
                            b.writeUtf(p.pickStream, TilePlace.MAX_KEY);
                        },
                        b -> new Browse(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                                b.readUtf(com.wormzjl.icheme.runtime.control.DcsView.FIND_LIMIT * 4), b.readVarInt(), b.readVarInt(), b.readBoolean(),
                                b.readBoolean() ? b.readUUID() : null, b.readUtf(TilePlace.MAX_KEY), b.readUtf(MAX_SLOT),
                                b.readUtf(TilePlace.MAX_KEY)));

        @Override
        public Type<Browse> type() {
            return TYPE;
        }
    }

    /** A DCS menu's choice of column page (W6.2): the publication then carries that column's Operation view. */
    public record ColumnSelect(int menu, long host) implements CustomPacketPayload {
        public static final Type<ColumnSelect> TYPE = ControlNetwork.type("control_column_select");
        public static final StreamCodec<RegistryFriendlyByteBuf, ColumnSelect> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeVarLong(p.host);
                        },
                        b -> new ColumnSelect(b.readVarInt(), b.readVarLong()));

        @Override
        public Type<ColumnSelect> type() {
            return TYPE;
        }
    }

    /** A DCS menu's choice of box (brief 5 item 23): the view then carries that box's program and values. */
    public record BoxSelect(int menu, UUID box) implements CustomPacketPayload {
        public static final Type<BoxSelect> TYPE = ControlNetwork.type("control_select");
        public static final StreamCodec<RegistryFriendlyByteBuf, BoxSelect> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeUUID(p.box);
                        },
                        b -> new BoxSelect(b.readVarInt(), b.readUUID()));

        @Override
        public Type<BoxSelect> type() {
            return TYPE;
        }
    }

    /**
     * A console's Open page (control system brief 14, 6.2): from console menu {@code menu}, open the own page of tile {@code tile}
     * (its key) or of its part {@code part} (a column tile's slot, empty for none; {@code unit} the part's unit the panel shows) on
     * the plant sheet the console last published; a refusal is the answer to {@code sequence}.
     */
    public record ConsoleOpen(int menu, long sequence, String tile, String part, int unit) implements CustomPacketPayload {
        public static final int MAX_PART = 48;
        public static final Type<ConsoleOpen> TYPE = ControlNetwork.type("control_console_open");
        public static final StreamCodec<RegistryFriendlyByteBuf, ConsoleOpen> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeVarLong(p.sequence);
                            b.writeUtf(p.tile, TilePlace.MAX_KEY);
                            b.writeUtf(p.part, MAX_PART);
                            b.writeVarInt(p.unit);
                        },
                        b -> new ConsoleOpen(b.readVarInt(), b.readVarLong(), b.readUtf(TilePlace.MAX_KEY), b.readUtf(MAX_PART), b.readVarInt()));

        @Override
        public Type<ConsoleOpen> type() {
            return TYPE;
        }
    }

    /** A console's Add controller (control system brief 14, 6.4): drawn host {@code host}'s own controller; a refusal answers {@code sequence}. */
    public record ConsoleController(int menu, long sequence, long host) implements CustomPacketPayload {
        public static final Type<ConsoleController> TYPE = ControlNetwork.type("control_console_controller");
        public static final StreamCodec<RegistryFriendlyByteBuf, ConsoleController> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeVarLong(p.sequence);
                            b.writeVarLong(p.host);
                        },
                        b -> new ConsoleController(b.readVarInt(), b.readVarLong(), b.readVarLong()));

        @Override
        public Type<ConsoleController> type() {
            return TYPE;
        }
    }

    /**
     * A console's Acknowledge (control system brief 15, 7.6): alarm {@code alarm}, or with none every alarm the console lists;
     * answered on {@code sequence} at the cadence.
     */
    public record AlarmAcknowledge(int menu, long sequence, java.util.Optional<UUID> alarm) implements CustomPacketPayload {
        public static final Type<AlarmAcknowledge> TYPE = ControlNetwork.type("control_alarm_acknowledge");
        public static final StreamCodec<RegistryFriendlyByteBuf, AlarmAcknowledge> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeVarLong(p.sequence);
                            b.writeOptional(p.alarm, (o, id) -> o.writeUUID(id));
                        },
                        b -> new AlarmAcknowledge(b.readVarInt(), b.readVarLong(), b.readOptional(o -> o.readUUID())));

        @Override
        public Type<AlarmAcknowledge> type() {
            return TYPE;
        }
    }

    /** Back to the console at {@code console} from a page Open page opened (control system brief 14, 6.3). */
    public record ConsoleBack(BlockPos console) implements CustomPacketPayload {
        public static final Type<ConsoleBack> TYPE = ControlNetwork.type("control_console_back");
        public static final StreamCodec<RegistryFriendlyByteBuf, ConsoleBack> CODEC =
                StreamCodec.of((b, p) -> b.writeBlockPos(p.console), b -> new ConsoleBack(b.readBlockPos()));

        @Override
        public Type<ConsoleBack> type() {
            return TYPE;
        }
    }

    /**
     * A valve's Control or Program tab (brief 7): from device menu {@code menu} of device {@code host}, open the host's own
     * controller's menu; with {@code overview}, from that controller's menu {@code menu}, open the device's menu again.
     */
    public record HostOpen(int menu, long host, boolean overview) implements CustomPacketPayload {
        public static final Type<HostOpen> TYPE = ControlNetwork.type("control_host");
        public static final StreamCodec<RegistryFriendlyByteBuf, HostOpen> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeVarLong(p.host);
                            b.writeBoolean(p.overview);
                        },
                        b -> new HostOpen(b.readVarInt(), b.readVarLong(), b.readBoolean()));

        @Override
        public Type<HostOpen> type() {
            return TYPE;
        }
    }

    /** A DCS's column command and its request number within the menu. */
    public record ColumnCommand(int menu, long sequence, ColumnCommands.Command command) implements CustomPacketPayload {
        public static final Type<ColumnCommand> TYPE = ControlNetwork.type("control_column_command");
        public static final StreamCodec<RegistryFriendlyByteBuf, ColumnCommand> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeVarLong(p.sequence);
                            b.writeVarLong(p.command.host());
                            b.writeEnum(p.command.action());
                            b.writeVarInt(p.command.values().size());
                            for (double v : p.command.values()) b.writeDouble(v);
                        },
                        b -> {
                            int menu = b.readVarInt();
                            long sequence = b.readVarLong();
                            long host = b.readVarLong();
                            var action = b.readEnum(ColumnCommands.Action.class);
                            int n = Wire.count(b, ColumnCommands.Command.MAX_VALUES, Double.BYTES, "set point value");
                            var values = new ArrayList<Double>();
                            for (int i = 0; i < n; i++) values.add(b.readDouble());
                            return new ColumnCommand(menu, sequence, new ColumnCommands.Command(host, action, values));
                        });

        @Override
        public Type<ColumnCommand> type() {
            return TYPE;
        }
    }

    /** A DCS's converter command and its request number within the menu. */
    public record ConverterCommand(int menu, long sequence, ConverterCommands.Command command) implements CustomPacketPayload {
        public static final Type<ConverterCommand> TYPE = ControlNetwork.type("control_converter_command");
        public static final StreamCodec<RegistryFriendlyByteBuf, ConverterCommand> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeVarLong(p.sequence);
                            b.writeVarLong(p.command.host());
                            b.writeEnum(p.command.action());
                            b.writeEnum(p.command.mode() == null ? com.wormzjl.icheme.runtime.fluid.ConverterUnit.Mode.OFF : p.command.mode());
                            for (double v : p.command.values()) b.writeDouble(v);
                        },
                        b -> {
                            int menu = b.readVarInt();
                            long sequence = b.readVarLong();
                            long host = b.readVarLong();
                            var action = b.readEnum(ConverterCommands.Action.class);
                            var mode = b.readEnum(com.wormzjl.icheme.runtime.fluid.ConverterUnit.Mode.class);
                            var values = new ArrayList<Double>();
                            for (int i = 0; i < ConverterCommands.Command.count(action); i++) values.add(b.readDouble());
                            return new ConverterCommand(menu, sequence, new ConverterCommands.Command(host, action, mode, values));
                        });

        @Override
        public Type<ConverterCommand> type() {
            return TYPE;
        }
    }

    // The alarm beacon (batch 2026-11-15-fluid-interfaces, W9): its settings edit and its view.
    public record AlarmEdit(int menu, long sequence, UUID alarm, long revision, com.wormzjl.icheme.runtime.control.AlarmSettings settings)
            implements CustomPacketPayload {
        public static final Type<AlarmEdit> TYPE = ControlNetwork.type("alarm_edit");
        public static final StreamCodec<RegistryFriendlyByteBuf, AlarmEdit> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeVarLong(p.sequence);
                            b.writeUUID(p.alarm);
                            b.writeLong(p.revision);
                            b.writeNbt(p.settings.save());
                        },
                        b ->
                                new AlarmEdit(
                                        b.readVarInt(),
                                        b.readVarLong(),
                                        b.readUUID(),
                                        b.readLong(),
                                        com.wormzjl.icheme.runtime.control.AlarmSettings.load(Objects.requireNonNull(b.readNbt()))));

        @Override
        public Type<AlarmEdit> type() {
            return TYPE;
        }
    }

    public record AlarmView(int menu, UUID alarm, CompoundTag data) implements CustomPacketPayload {
        public static final Type<AlarmView> TYPE = ControlNetwork.type("alarm_view");
        public static final StreamCodec<RegistryFriendlyByteBuf, AlarmView> CODEC =
                StreamCodec.of(
                        (b, p) -> {
                            b.writeVarInt(p.menu);
                            b.writeUUID(p.alarm);
                            b.writeNbt(p.data);
                        },
                        b -> new AlarmView(b.readVarInt(), b.readUUID(), Objects.requireNonNull(b.readNbt())));

        @Override
        public Type<AlarmView> type() {
            return TYPE;
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        // control-5: the converter command (batch 2026-11-12-fluid-conversion, W4).
        var r = event.registrar(NetworkProtocol.VERSION).executesOn(HandlerThread.MAIN);
        r.playToServer(
                Edit.TYPE,
                Edit.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player
                            && player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu)
                        FluidWorldAuthority.find(player.server)
                                .ifPresent(
                                        w ->
                                                w.controls()
                                                        .edit(
                                                                menu,
                                                                p.sequence,
                                                                p.panel,
                                                                p.revision,
                                                                p.settings,
                                                                p.holdOutput));
                });
        // The Program page (control system brief 5, icheme-31): a program edit and a push block's press, queued as Edit is.
        r.playToServer(
                ProgramEdit.TYPE,
                ProgramEdit.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player
                            && player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu)
                        FluidWorldAuthority.find(player.server)
                                .ifPresent(w -> w.controls().programTag(menu, p.sequence, p.panel, p.revision, p.program));
                });
        r.playToServer(
                ProgramPress.TYPE,
                ProgramPress.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player
                            && player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu)
                        FluidWorldAuthority.find(player.server).ifPresent(w -> w.controls().press(menu, p.sequence, p.panel, p.block));
                });
        r.playToServer(
                TrendEdit.TYPE,
                TrendEdit.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player
                            && player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu)
                        FluidWorldAuthority.find(player.server).ifPresent(w -> w.controls().trends(menu, p.sequence, p.revision, p.readings));
                });
        r.playToServer(WallLink.TYPE, WallLink.CODEC, (p, c) -> {
            if (c.player() instanceof ServerPlayer player
                    && player.containerMenu instanceof ControlPanelMenu menu && menu.containerId == p.menu && menu.wallSettings())
                FluidWorldAuthority.find(player.server)
                        .ifPresent(w -> w.controls().linkWall(menu, p.sequence, p.source, p.revision, p.linked));
        });
        r.playToServer(DcsViewport.TYPE, DcsViewport.CODEC, (p, c) -> {
            if (c.player() instanceof ServerPlayer player
                    && player.containerMenu instanceof ControlPanelMenu menu && menu.containerId == p.menu)
                FluidWorldAuthority.find(player.server).ifPresent(w -> w.controls().display(menu, p.display));
        });
        // A console's Open page and Back (brief 14): checked at receipt; Open from the console's own menu, Back from any screen.
        r.playToServer(
                ConsoleOpen.TYPE,
                ConsoleOpen.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player
                            && player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu
                            && menu.dcs()
                            && !menu.wallSettings()
                            && menu.stillValid(player))
                        FluidWorldAuthority.find(player.server).ifPresent(w -> w.controls().consoleOpen(player, menu, p.sequence, p.tile, p.part, p.unit));
                });
        r.playToServer(
                ConsoleController.TYPE,
                ConsoleController.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player
                            && player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu
                            && menu.dcs()
                            && !menu.wallSettings()
                            && menu.stillValid(player))
                        FluidWorldAuthority.find(player.server).ifPresent(w -> w.controls().consoleController(menu, p.sequence, p.host));
                });
        r.playToServer(
                AlarmAcknowledge.TYPE,
                AlarmAcknowledge.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player
                            && player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu
                            && menu.dcs()
                            && !menu.wallSettings()
                            && menu.stillValid(player))
                        FluidWorldAuthority.find(player.server).ifPresent(w -> w.controls().acknowledge(menu, p.sequence, p.alarm.orElse(null), p.alarm.isEmpty()));
                });
        r.playToServer(
                ConsoleBack.TYPE,
                ConsoleBack.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player) back(player, p.console);
                });
        r.playToServer(
                TilePlace.TYPE,
                TilePlace.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player
                            && player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu)
                        FluidWorldAuthority.find(player.server).ifPresent(w -> w.controls().place(menu, p.sequence, p.revision, p.key, p.reset, p.x, p.y));
                });
        r.playToServer(
                StreamEdit.TYPE,
                StreamEdit.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player
                            && player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu())
                        FluidWorldAuthority.find(player.server).ifPresent(w ->
                                w.controls().stream(menu, p.sequence(), p.revision(), p.key(), p.name(), p.route(), p.expectedRoute()));
                });
        r.playToServer(
                Browse.TYPE,
                Browse.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player
                            && player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu
                            && menu.stillValid(player))
                        FluidWorldAuthority.find(player.server).ifPresent(w -> {
                            if (menu.dcs())
                                w.controls().browse(menu, p.controllers, p.devices, com.wormzjl.icheme.runtime.control.DcsView.Tab.of(p.tab),
                                        com.wormzjl.icheme.runtime.control.DcsView.TagKind.of(p.kind), p.find, p.tagPage,
                                        com.wormzjl.icheme.runtime.control.DcsView.Span.of(p.span), p.picking, p.pick, p.pickTile, p.pickSlot, p.pickStream);
                            else w.controls().browse(menu, p.controllers, p.devices);
                        });
                    else if (c.player() instanceof ServerPlayer player
                            && player.containerMenu instanceof AlarmBeaconMenu menu
                            && menu.containerId == p.menu
                            && menu.stillValid(player))
                        FluidWorldAuthority.find(player.server).ifPresent(w -> w.controls().browse(menu, p.devices));
                });
        r.playToServer(
                ColumnSelect.TYPE,
                ColumnSelect.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player
                            && player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu
                            && menu.dcs()
                            && !menu.wallSettings()
                            && menu.stillValid(player))
                        FluidWorldAuthority.find(player.server).ifPresent(w -> w.controls().selectColumn(menu, p.host));
                });
        r.playToServer(
                HostOpen.TYPE,
                HostOpen.CODEC,
                (p, c) -> {
                    if (!(c.player() instanceof ServerPlayer player)) return;
                    if (!p.overview
                            && player.containerMenu instanceof com.wormzjl.icheme.world.inventory.FluidDeviceMenu device
                            && device.containerId == p.menu
                            && device.identity() == p.host
                            && device.stillValid(player))
                        FluidWorldAuthority.find(player.server).ifPresent(w -> w.controls().openHosted(player, p.host, device.position()));
                    // A drive's or a generator's own controller from its machine page (brief 8): at the unit's cell.
                    else if (!p.overview
                            && player.containerMenu instanceof com.wormzjl.icheme.world.inventory.MachineMenu machine
                            && machine.containerId == p.menu
                            && machine.unit() == p.host
                            && machine.stillValid(player))
                        FluidWorldAuthority.find(player.server).ifPresent(w -> w.controls().openHosted(player, p.host, machine.origin()));
                    else if (p.overview
                            && player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu
                            && menu.host() == p.host
                            && menu.stillValid(player)
                            && FluidWorldAuthority.find(player.server).map(w -> w.shafts().unit(p.host) == null).orElse(true)
                            && player.level().getBlockEntity(menu.pos()) instanceof com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity block)
                        block.open(player, false);
                    // A heat side's own controller (brief 9): its equipment's page, on the side its cell is.
                    else if (p.overview
                            && player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu
                            && menu.host() == p.host
                            && menu.stillValid(player)
                            && player.level().getBlockEntity(menu.pos()) instanceof com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity shell
                            && shell.fluidIdentity() == p.host)
                        shell.open(player, false);
                    // Overview from a unit's own controller: its machine page again.
                    else if (p.overview
                            && player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu
                            && menu.host() == p.host
                            && menu.stillValid(player))
                        FluidWorldAuthority.find(player.server).map(w -> w.shafts().unit(p.host))
                                .ifPresent(unit -> com.wormzjl.icheme.network.MachineNetwork.openUnit(player, unit));
                });
        r.playToServer(
                BoxSelect.TYPE,
                BoxSelect.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player
                            && player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu
                            && menu.dcs()
                            && !menu.wallSettings()
                            && menu.stillValid(player))
                        FluidWorldAuthority.find(player.server).ifPresent(w -> w.controls().selectBox(menu, p.box));
                });
        r.playToServer(
                ColumnCommand.TYPE,
                ColumnCommand.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player
                            && player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu
                            && menu.stillValid(player))
                        FluidWorldAuthority.find(player.server).ifPresent(w -> w.controls().column(menu, p.sequence, p.command));
                });
        r.playToServer(
                ConverterCommand.TYPE,
                ConverterCommand.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player
                            && player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu)
                        FluidWorldAuthority.find(player.server).ifPresent(w -> w.controls().converter(menu, p.sequence, p.command));
                });
        // The alarm beacon (W9): its edit, its page of input choices (Browse: devices is the page) and its view.
        r.playToServer(
                AlarmEdit.TYPE,
                AlarmEdit.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player
                            && player.containerMenu instanceof AlarmBeaconMenu menu
                            && menu.containerId == p.menu)
                        FluidWorldAuthority.find(player.server).ifPresent(w -> w.controls().edit(menu, p.sequence, p.alarm, p.revision, p.settings));
                });
        r.playToClient(
                AlarmView.TYPE,
                AlarmView.CODEC,
                (p, c) -> {
                    if (c.player().containerMenu instanceof AlarmBeaconMenu menu
                            && menu.containerId == p.menu
                            && menu.alarm().equals(p.alarm)) menu.receive(p.data);
                });
        // The display walls (brief 20): a client's watch and a wall's view.
        r.playToServer(
                WallWatch.TYPE,
                WallWatch.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player)
                        FluidWorldAuthority.find(player.server).ifPresent(w -> w.controls().watchWalls(player, p.watch, p.drop));
                });
        r.playToClient(WallDisplay.TYPE, WallDisplay.CODEC, (p, c) -> com.wormzjl.icheme.client.DisplayWallViews.accept(p.origin, p.view, p.tick));
        r.playToServer(
                WallOpen.TYPE,
                WallOpen.CODEC,
                (p, c) -> {
                    if (c.player() instanceof ServerPlayer player) ControlPanelMenu.openWall(player, p.origin, p.kind, p.key);
                });
        r.playToClient(
                View.TYPE,
                View.CODEC,
                (p, c) -> {
                    var player = c.player();
                    if (player.containerMenu instanceof ControlPanelMenu menu
                            && menu.containerId == p.menu
                            && menu.panel().equals(p.panel)) menu.receive(p.data);
                });
    }

    public static void send(ServerPlayer p, int menu, UUID panel, CompoundTag data) {
        PacketDistributor.sendToPlayer(p, new View(menu, panel, data));
    }

    public static void edit(int menu, long sequence, UUID panel, long revision, ControlSettings settings) {
        edit(menu, sequence, panel, revision, settings, false);
    }

    /** A settings edit that, with {@code holdOutput}, keeps a loop's output where it stands as it switches to Hand (brief 15). */
    public static void edit(int menu, long sequence, UUID panel, long revision, ControlSettings settings, boolean holdOutput) {
        PacketDistributor.sendToServer(new Edit(menu, sequence, panel, revision, settings, holdOutput));
    }

    /** Sends a box's program edit: {@code program} its saved form, null to drop it. */
    public static void program(int menu, long sequence, UUID panel, long revision, @org.jetbrains.annotations.Nullable CompoundTag program) {
        PacketDistributor.sendToServer(new ProgramEdit(menu, sequence, panel, revision, program));
    }

    public static void press(int menu, long sequence, UUID panel, String block) {
        PacketDistributor.sendToServer(new ProgramPress(menu, sequence, panel, block));
    }

    /** A console's chosen readings (brief 11), in the order chosen. */
    public static void trends(int menu, long sequence, long revision, List<UUID> readings) {
        PacketDistributor.sendToServer(new TrendEdit(menu, sequence, revision, readings));
    }

    /** A display wall's own settings (brief 20): its layout, title, readings in order and framed part (null: "Fit all"). */
    public static void wall(int menu, long sequence, long revision, com.wormzjl.icheme.runtime.control.WallFacts.Layout layout, String title,
                            List<UUID> readings, com.wormzjl.icheme.runtime.control.WallFacts.View view) {
        PacketDistributor.sendToServer(new WallEdit(menu, sequence, revision, layout, title, readings, view));
    }

    public static void linkWall(int menu, long sequence, UUID source, long revision, boolean linked) {
        PacketDistributor.sendToServer(new WallLink(menu, sequence, source, revision, linked));
    }

    public static void display(int menu, com.wormzjl.icheme.runtime.control.DcsDisplay display) {
        PacketDistributor.sendToServer(new DcsViewport(menu, display));
    }

    /** The walls this client watches from now (brief 20): {@code watch} added, {@code drop} let go. */
    public static void watchWalls(List<BlockPos> watch, List<BlockPos> drop) {
        PacketDistributor.sendToServer(new WallWatch(watch, drop));
    }

    /** A right-click on display wall {@code origin} (brief 20): {@code kind} and {@code key} of the item under it, empty for none. */
    public static void openWall(BlockPos origin, String kind, String key) {
        PacketDistributor.sendToServer(new WallOpen(origin, kind, key));
    }

    /** A tile's place on a console's plant sheet (brief 13), sent when a drag ends; {@code reset} gives it back to the default rule. */
    public static void place(int menu, long sequence, long revision, String key, boolean reset, int x, int y) {
        PacketDistributor.sendToServer(new TilePlace(menu, sequence, revision, key, reset, x, y));
    }

    public static void renameStream(int menu, long sequence, long revision, String key, String name) {
        PacketDistributor.sendToServer(new StreamEdit(menu, sequence, revision, key, name.strip(), null));
    }

    /** Adds an optional prior route in canonical order for an undo, redo or reset. */
    public static void routeStream(int menu, long sequence, long revision, PlantSheet.Stream stream, List<Flowsheet.Point> route,
                                   List<Flowsheet.Point> expectedRoute) {
        var canonical = stream.routeReversed() ? route.reversed() : route;
        PacketDistributor.sendToServer(new StreamEdit(menu, sequence, revision, stream.key(), null,
                canonical.stream().map(p -> new ControlFacts.Place(p.x(), p.y())).toList(),
                expectedRoute == null ? null : expectedRoute.stream().map(p -> new ControlFacts.Place(p.x(), p.y())).toList()));
    }

    /**
     * Back to console on the server (brief 14, 6.3): the console at {@code console} opens again for {@code player} where its cell is
     * loaded and within the player's reach; else the player's action bar says it is too far. A display wall's origin (its station,
     * brief 20) opens the wall's menu again by the wall's own reach rule ({@code ControlPanelMenu.openWall}). A menu change: no
     * process update.
     */
    public static void back(ServerPlayer player, BlockPos console) {
        if (player.level().isLoaded(console)
                && player.level().getBlockEntity(console) instanceof com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity panel && panel.origin()) {
            ControlPanelMenu.openWall(player, console, "", "");
            return;
        }
        if (ConsoleOpens.back(player.level().isLoaded(console), player.canInteractWithBlock(console, 4))) ControlPanelMenu.open(player, console);
        else player.displayClientMessage(net.minecraft.network.chat.Component.translatable("gui.icheme.control.console.too_far"), true);
    }

    /** A console's Open page (brief 14): tile {@code tile}'s own page, or its part {@code part}'s unit {@code unit}. */
    public static void consoleOpen(int menu, long sequence, String tile, String part, int unit) {
        PacketDistributor.sendToServer(new ConsoleOpen(menu, sequence, tile, part, unit));
    }

    /** A console's Add controller (brief 14): drawn host {@code host}'s own controller. */
    public static void consoleController(int menu, long sequence, long host) {
        PacketDistributor.sendToServer(new ConsoleController(menu, sequence, host));
    }

    /** A console's Acknowledge (brief 15): alarm {@code alarm}, null for every alarm the console lists. */
    public static void acknowledge(int menu, long sequence, @org.jetbrains.annotations.Nullable UUID alarm) {
        PacketDistributor.sendToServer(new AlarmAcknowledge(menu, sequence, java.util.Optional.ofNullable(alarm)));
    }

    /** Back to the console at {@code console} (brief 14). */
    public static void consoleBack(BlockPos console) {
        PacketDistributor.sendToServer(new ConsoleBack(console));
    }

    public static void selectColumn(int menu, long host) {
        PacketDistributor.sendToServer(new ColumnSelect(menu, host));
    }

    /** Opens device {@code host}'s own controller from its device menu {@code menu}, or with {@code overview} the device again. */
    public static void openHost(int menu, long host, boolean overview) {
        PacketDistributor.sendToServer(new HostOpen(menu, host, overview));
    }

    public static void selectBox(int menu, UUID box) {
        PacketDistributor.sendToServer(new BoxSelect(menu, box));
    }

    public static void column(int menu, long sequence, ColumnCommands.Command command) {
        PacketDistributor.sendToServer(new ColumnCommand(menu, sequence, command));
    }

    public static void converter(int menu, long sequence, ConverterCommands.Command command) {
        PacketDistributor.sendToServer(new ConverterCommand(menu, sequence, command));
    }

    public static void browse(int menu, int controllers, int devices) {
        PacketDistributor.sendToServer(new Browse(menu, controllers, devices));
    }

    /** A console's browse (brief 10): its pages, tab, the Tags page's kind, find text and page; the Trends page's span and picker (brief 11). */
    public static void browse(int menu, int controllers, int devices, int tab, int kind, String find, int tagPage, int span, boolean picking) {
        browse(menu, controllers, devices, tab, kind, find, tagPage, span, picking, null);
    }

    /** As {@link #browse(int, int, int, int, int, String, int, int, boolean)}, with the Flowsheet page's picked reading (brief 13), null for none. */
    public static void browse(int menu, int controllers, int devices, int tab, int kind, String find, int tagPage, int span, boolean picking, UUID pick) {
        browse(menu, controllers, devices, tab, kind, find, tagPage, span, picking, pick, "", "");
    }

    /** As {@link #browse(int, int, int, int, int, String, int, int, boolean, UUID)}, with the picked equipment's tile key and part slot. */
    public static void browse(int menu, int controllers, int devices, int tab, int kind, String find, int tagPage, int span, boolean picking, UUID pick,
                              String pickTile, String pickSlot) {
        browse(menu, controllers, devices, tab, kind, find, tagPage, span, picking, pick, pickTile, pickSlot, "");
    }

    public static void browse(int menu, int controllers, int devices, int tab, int kind, String find, int tagPage, int span, boolean picking, UUID pick,
                              String pickTile, String pickSlot, String pickStream) {
        PacketDistributor.sendToServer(new Browse(menu, controllers, devices, tab, kind, find, tagPage, span, picking, pick, pickTile, pickSlot, pickStream));
    }

    public static void sendAlarm(ServerPlayer p, int menu, UUID alarm, CompoundTag data) {
        PacketDistributor.sendToPlayer(p, new AlarmView(menu, alarm, data));
    }

    public static void editAlarm(int menu, long sequence, UUID alarm, long revision, com.wormzjl.icheme.runtime.control.AlarmSettings settings) {
        PacketDistributor.sendToServer(new AlarmEdit(menu, sequence, alarm, revision, settings));
    }
}
