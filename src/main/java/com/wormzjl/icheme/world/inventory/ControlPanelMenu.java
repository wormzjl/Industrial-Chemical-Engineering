package com.wormzjl.icheme.world.inventory;

import com.wormzjl.icheme.registry.ModMenus;
import com.wormzjl.icheme.runtime.control.ColumnCommands;
import com.wormzjl.icheme.runtime.control.DcsDisplay;
import com.wormzjl.icheme.runtime.control.DcsView;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A requested view, bound to one physical panel and one menu session. */
public final class ControlPanelMenu extends AbstractContainerMenu {
    private final Player player;
    private final BlockPos pos;
    private final UUID panel;
    private final boolean dcs;
    private final long host;
    private final double reach;
    private CompoundTag snapshot = new CompoundTag();
    private DcsDisplay remoteDisplay;
    private long sequence;
    private final ControlMenuCommands commands = new ControlMenuCommands();
    private int controllerPage, devicePage;
    private long column;
    private @org.jetbrains.annotations.Nullable UUID box;
    private long lastColumnRequest;
    private int outstandingColumnRequests;
    private final List<ColumnCommands.Reply> columnReplies = new ArrayList<>();
    /** The last view sent to the client, results left out (brief 23): see {@link #unchanged}. State, never saved. */
    private @org.jetbrains.annotations.Nullable CompoundTag sent;

    /** The column host whose Operation page this DCS menu shows (W6.2), 0 for none. */
    public long column() {
        return column;
    }

    public void selectColumn(long host) {
        column = Math.max(0, host);
    }

    /**
     * The box whose program and values this menu's view carries: a control box's own; a DCS's the one its screen selected
     * ({@code control_select}), null before the first.
     */
    public @org.jetbrains.annotations.Nullable UUID box() {
        return dcs ? box : panel;
    }

    public void selectBox(@org.jetbrains.annotations.Nullable UUID box) {
        this.box = box;
    }

    public int controllerPage() {
        return controllerPage;
    }

    public int devicePage() {
        return devicePage;
    }

    /** A console's tab and its Tags page's kind, find text and page (brief 10): the menu's state on the server, as the pages are. */
    private com.wormzjl.icheme.runtime.control.DcsView.Tab dcsTab = com.wormzjl.icheme.runtime.control.DcsView.Tab.FLOWSHEET;
    private com.wormzjl.icheme.runtime.control.DcsView.TagKind tagKind = com.wormzjl.icheme.runtime.control.DcsView.TagKind.ALL;
    private String tagFind = "";
    private int tagPage;
    /** The Trends page's span and whether its reading picker is open (brief 11). */
    private com.wormzjl.icheme.runtime.control.DcsView.Span trendSpan = com.wormzjl.icheme.runtime.control.DcsView.Span.FIVE_MINUTES;
    private boolean picking;
    /** The Flowsheet page's picked reading (brief 13), null for none: the view answers its trend where the console records it. */
    private java.util.UUID pick;

    public java.util.UUID pick() {
        return pick;
    }

    /** The Flowsheet page's picked equipment (brief 13): a tile's key, and a column part's slot; empty for none. */
    private String pickTile = "", pickSlot = "", pickStream = "";

    public String pickTile() {
        return pickTile;
    }

    public String pickSlot() {
        return pickSlot;
    }

    public void pickEquipment(String tile, String slot) {
        pickTile = tile == null ? "" : tile;
        pickSlot = slot == null || pickTile.isEmpty() ? "" : slot;
    }

    /** The Flowsheet page's selected stream, by its stable drawing key, empty for none. */
    public String pickStream() {
        return pickStream;
    }

    public void pickStream(String stream) {
        pickStream = stream == null ? "" : stream;
    }

    public com.wormzjl.icheme.runtime.control.DcsView.Tab dcsTab() {
        return dcsTab;
    }

    public com.wormzjl.icheme.runtime.control.DcsView.TagKind tagKind() {
        return tagKind;
    }

    public String tagFind() {
        return tagFind;
    }

    public int tagPage() {
        return tagPage;
    }

    public com.wormzjl.icheme.runtime.control.DcsView.Span trendSpan() {
        return trendSpan;
    }

    public boolean picking() {
        return picking;
    }

    public void dcs(com.wormzjl.icheme.runtime.control.DcsView.Tab tab, com.wormzjl.icheme.runtime.control.DcsView.TagKind kind, String find, int page,
                    com.wormzjl.icheme.runtime.control.DcsView.Span span, boolean picking, java.util.UUID pick) {
        dcs(tab, kind, find, page, span, picking);
        this.pick = pick;
    }

    public void dcs(com.wormzjl.icheme.runtime.control.DcsView.Tab tab, com.wormzjl.icheme.runtime.control.DcsView.TagKind kind, String find, int page,
                    com.wormzjl.icheme.runtime.control.DcsView.Span span, boolean picking) {
        dcsTab = java.util.Objects.requireNonNull(tab);
        trendSpan = java.util.Objects.requireNonNull(span);
        this.picking = picking;
        tagKind = java.util.Objects.requireNonNull(kind);
        tagFind = com.wormzjl.icheme.runtime.control.DcsView.find(find);
        tagPage = Math.max(0, page);
    }

    public void browse(int controllers, int devices) {
        controllerPage = Math.max(0, controllers);
        devicePage = Math.max(0, devices);
    }

    public ControlMenuCommands commands() {
        return commands;
    }

    public boolean canEdit() {
        if (wallSettings() || player.containerMenu != this || !stillValid(player) || !player.mayBuild() || !player.level().mayInteract(player, pos))
            return false;
        if (!(player instanceof ServerPlayer server) || !(player.level().getBlockEntity(pos) instanceof DisplayPanelBlockEntity wall))
            return true;
        return FluidWorldAuthority.find(server.server)
                .map(world -> world.controls().wallSource(wall.wall()))
                .filter(source -> source.id().equals(panel) && player.level().hasChunkAt(source.position())
                        && player.level().getBlockEntity(source.position()) instanceof ControlPanelBlockEntity terminal
                        && terminal.identity().equals(panel) && terminal.dcs())
                .map(source -> player.level().mayInteract(player, source.position())).orElse(false);
    }

    public boolean localDcs() {
        return dcs && remoteDisplay == null;
    }

    public boolean wallSettings() {
        return dcs && remoteDisplay != null && remoteDisplay.tab() == DcsView.Tab.WALL;
    }

    public boolean canEditWall() {
        return wallSettings() && player.containerMenu == this && stillValid(player) && player.mayBuild()
                && player.level().mayInteract(player, pos);
    }

    public DcsDisplay remoteDisplay() {
        return remoteDisplay;
    }

    /** Accepts a new request number within this session's outstanding command limit. */
    public boolean beginColumn(long request) {
        if (request <= lastColumnRequest || outstandingColumnRequests >= ColumnCommands.MAX_PENDING) return false;
        lastColumnRequest = request;
        outstandingColumnRequests++;
        return true;
    }

    /** Records an accepted request's result for the next publication. */
    public void answerColumn(long request, long host, String text) {
        columnReplies.add(new ColumnCommands.Reply(request, host, text));
    }

    /** The client consumes all results, including when multiple snapshots arrive before one screen tick. */
    public List<ColumnCommands.Reply> takeColumnReplies() {
        var replies = List.copyOf(columnReplies);
        columnReplies.clear();
        return replies;
    }

    public ControlPanelMenu(int id, Inventory inv, RegistryFriendlyByteBuf b) {
        this(id, inv, b.readBlockPos(), b.readUUID(), b.readBoolean());
        if (b.isReadable()) restoreDisplay(DcsDisplay.read(b));
    }

    private ControlPanelMenu(int id, Inventory inv, BlockPos pos, UUID panel, boolean dcs) {
        this(id, inv, pos, panel, dcs, 0);
    }

    /** {@code host}: the device whose own controller this menu shows (brief 7; the server's menu only), 0 for a box or a console. */
    private ControlPanelMenu(int id, Inventory inv, BlockPos pos, UUID panel, boolean dcs, long host) {
        this(id, inv, pos, panel, dcs, host, 0);
    }

    /** {@code reach}: a built-in controller's reach from where its page was opened (the one reach rule, brief 14, 6.1; server only), 0 for none. */
    private ControlPanelMenu(int id, Inventory inv, BlockPos pos, UUID panel, boolean dcs, long host, double reach) {
        super(ModMenus.CONTROL_PANEL.get(), id);
        this.player = inv.player;
        this.pos = pos.immutable();
        this.panel = panel;
        this.dcs = dcs;
        this.host = host;
        this.reach = reach;
    }

    /** A built-in controller's reach from where its page was opened (server only; 0 for a box, a console, and on the client). */
    public double reach() {
        return reach;
    }

    public static void open(ServerPlayer player, BlockPos pos) {
        if (!(player.level().getBlockEntity(pos) instanceof ControlPanelBlockEntity box)) return;
        var world = FluidWorldAuthority.find(player.server).orElse(null);
        if (world == null || world.controls().facts().panel(box.identity()) == null) return;
        player.openMenu(
                new SimpleMenuProvider(
                        (id, inv, p) ->
                                new ControlPanelMenu(id, inv, pos, box.identity(), box.dcs()),
                        Component.translatable(
                                box.dcs() ? "block.icheme.dcs" : "block.icheme.local_controller")),
                b -> {
                    b.writeBlockPos(pos);
                    b.writeUUID(box.identity());
                    b.writeBoolean(box.dcs());
                });
        if (player.containerMenu instanceof ControlPanelMenu menu) world.controls().watch(menu);
    }

    public UUID panel() {
        return panel;
    }

    /** The device whose own controller this menu shows (the server's menu), 0 for a box or a console. */
    public long host() {
        return host;
    }

    /** The cell the menu stands for: a box's or a console's block, a built-in controller's host. */
    public BlockPos pos() {
        return pos;
    }

    /** Opens built-in controller {@code panel}'s menu (brief 7): its host's cell, never a console. */
    public static void openHosted(ServerPlayer player, com.wormzjl.icheme.runtime.control.ControlFacts.Panel panel, String titleKey) {
        var world = FluidWorldAuthority.find(player.server).orElse(null);
        if (world == null || !panel.hosted()) return;
        var pos = panel.position();
        // The one reach rule (brief 14, 6.1): its host's own test, or 8 blocks from where the player stands (opened from afar).
        double reach = FluidDeviceMenu.reach(0, player, pos);
        player.openMenu(
                new SimpleMenuProvider((id, inv, p) -> new ControlPanelMenu(id, inv, pos, panel.id(), false, panel.host(), reach),
                        Component.translatable(titleKey)),
                b -> {
                    b.writeBlockPos(pos);
                    b.writeUUID(panel.id());
                    b.writeBoolean(false);
                });
        if (player.containerMenu instanceof ControlPanelMenu menu) world.controls().watch(menu);
    }

    /** Opens the linked DCS or the wall's own settings, with reach measured from the wall. */
    public static void openWall(ServerPlayer player, BlockPos origin, String kind, String key) {
        if (player.isSpectator() || !player.level().hasChunkAt(origin)
                || !(player.level().getBlockEntity(origin) instanceof DisplayPanelBlockEntity panel) || !panel.origin()) return;
        double distance = Math.sqrt(player.distanceToSqr(origin.getCenter()));
        if (distance > player.blockInteractionRange() + wallDiagonal(panel) + 1) return;
        var world = FluidWorldAuthority.find(player.server).orElse(null);
        if (world == null) return;
        var wall = world.controls().facts().panel(panel.wall());
        if (wall == null || !wall.isWall() || !wall.position().equals(origin)
                || !wall.dimension().equals(player.level().dimension().location().toString())
                || world.controls().facts().heldPanel(wall.id())) return;
        var source = world.controls().wallSource(wall.id());
        boolean settings = source == null || "settings".equals(kind);
        UUID owner = settings ? wall.id() : source.id();
        var display = settings ? DcsDisplay.WALL_SETTINGS : world.controls().display(owner);
        double reach = FluidDeviceMenu.reach(0, distance);
        player.openMenu(
                new SimpleMenuProvider((i, inv, p) -> {
                    var menu = new ControlPanelMenu(i, inv, origin, owner, true, 0, reach);
                    menu.restoreDisplay(display);
                    return menu;
                }, Component.translatable(settings ? "gui.icheme.control.wall.screen" : "block.icheme.dcs")),
                b -> {
                    b.writeBlockPos(origin);
                    b.writeUUID(owner);
                    b.writeBoolean(true);
                    display.write(b);
                });
        if (player.containerMenu instanceof ControlPanelMenu menu && menu.panel.equals(owner)) world.controls().watch(menu);
    }

    /** A wall's diagonal, blocks: how far its farthest panel stands from its origin. */
    private static double wallDiagonal(com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity panel) {
        return Math.hypot(panel.cols(), panel.rows());
    }

    private void restoreDisplay(DcsDisplay display) {
        remoteDisplay = display;
        UUID instrument = null;
        if (display.pickKind().equals("instrument")) {
            try {
                instrument = UUID.fromString(display.pickKey());
            } catch (IllegalArgumentException ignored) {
                // A client-supplied selection might no longer be valid.
            }
        }
        dcs(display.tab(), display.kind(), display.find(), display.page(), display.span(), display.picking(), instrument);
        if (display.pickKind().equals("tile")) pickEquipment(display.pickKey(), display.pickSlot());
    }

    /**
     * A wall's menu stays while its origin panel stands formed on the same record and the player stands within the reach it
     * had where it opened (server); on the client, near the wall.
     */
    private boolean wallStillValid(Player p) {
        if (p.isSpectator() || !p.level().hasChunkAt(pos)
                || !(p.level().getBlockEntity(pos) instanceof com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity panel)
                || !panel.origin() || remoteDisplay == null) return false;
        if (wallSettings() && !this.panel.equals(panel.wall())) return false;
        if (!(p instanceof ServerPlayer server)) return p.canInteractWithBlock(pos, 4 + wallDiagonal(panel));
        if (p.distanceToSqr(pos.getCenter()) > reach * reach) return false;
        var world = FluidWorldAuthority.find(server.server).orElse(null);
        if (world == null) return false;
        var controls = world.controls();
        if (!wallSettings()) {
            var source = controls.wallSource(panel.wall());
            return source != null && source.id().equals(this.panel);
        }
        var wall = controls.facts().panel(this.panel);
        return wall != null && wall.isWall() && wall.position().equals(pos)
                && wall.dimension().equals(p.level().dimension().location().toString()) && !controls.facts().heldPanel(wall.id());
    }

    public boolean dcs() {
        return dcs;
    }

    public Player player() {
        return player;
    }

    public CompoundTag snapshot() {
        return snapshot.copy();
    }

    public long sequence() {
        return sequence;
    }

    public void publish(CompoundTag tag) {
        send(tag, true);
    }

    public void replay(CompoundTag tag) {
        send(tag, false);
    }

    private void send(CompoundTag tag, boolean includeResults) {
        if (player instanceof ServerPlayer server) {
            deliver(unchanged(tag, includeResults), tag, view -> outgoing(view, includeResults),
                    copy -> com.wormzjl.icheme.network.ControlNetwork.send(server, containerId, panel, copy),
                    view -> shown(server, view));
            if (includeResults) {
                outstandingColumnRequests -= columnReplies.size();
                columnReplies.clear();
            }
        }
    }

    /**
     * A view {@code view} goes out as {@code outgoing} makes it unless it is {@code unchanged} (brief 23); the guide reads
     * every cadence's view either way, as it did before the skip: a skipped view is the one the client already holds.
     */
    static void deliver(boolean unchanged, CompoundTag view, java.util.function.UnaryOperator<CompoundTag> outgoing,
            java.util.function.Consumer<CompoundTag> send, java.util.function.Consumer<CompoundTag> shown) {
        if (unchanged) {
            shown.accept(view);
            return;
        }
        var copy = outgoing.apply(view);
        send.accept(copy);
        shown.accept(copy);
    }

    private CompoundTag outgoing(CompoundTag tag, boolean includeResults) {
        var copy = tag.copy();
        if (includeResults) commands.write(copy);
        if (includeResults && !columnReplies.isEmpty()) {
            var replies = new ListTag();
            for (var result : columnReplies) {
                var entry = new CompoundTag();
                entry.putLong("sequence", result.sequence());
                entry.putLong("host", result.host());
                entry.putString("reply", result.text());
                replies.add(entry);
            }
            copy.put("columnReplies", replies);
        }
        return copy;
    }

    /** The guide's control steps (brief 19): a read of the view; a fault of the guide never stops the view. */
    private static void shown(ServerPlayer server, CompoundTag view) {
        try {
            com.wormzjl.icheme.runtime.tutorial.TutorialTriggers.controlShown(server, view);
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * Whether a cadence's view {@code tag} equals the last one sent and nothing waits to be answered (brief 23): the client
     * keeps the last view, so the same view is not sent again. A replay ({@code cadence} false) always goes out, and an answer
     * goes out at the cadence it would have. The views are built fresh each cadence and never changed after.
     */
    private boolean unchanged(CompoundTag tag, boolean cadence) {
        boolean same = cadence && commands.idle() && columnReplies.isEmpty() && tag.equals(sent);
        sent = tag;
        return same;
    }

    public void receive(CompoundTag tag) {
        snapshot = tag.copy();
        commands.receive(tag);
        var replies = tag.getList("columnReplies", Tag.TAG_COMPOUND);
        for (int i = 0; i < replies.size(); i++) {
            var entry = replies.getCompound(i);
            columnReplies.add(new ColumnCommands.Reply(entry.getLong("sequence"), entry.getLong("host"), entry.getString("reply")));
        }
        sequence++;
    }

    /** Whether shaft unit {@code unit} stands at cell {@code pos} of dimension {@code dimension} (brief 8); false for none. */
    public static boolean unitStands(com.wormzjl.icheme.runtime.fluid.ShaftUnit unit, String dimension, BlockPos pos) {
        if (unit == null) return false;
        var at = unit.position();
        return at.dimension().equals(dimension) && at.x() == pos.getX() && at.y() == pos.getY() && at.z() == pos.getZ();
    }

    @Override
    public boolean stillValid(Player p) {
        // Every branch needs its cell loaded: never load or generate a chunk for a menu's check.
        if (!p.level().hasChunkAt(pos)) return false;
        if (p.level().getBlockEntity(pos) instanceof com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity) return wallStillValid(p);
        // A built-in controller's menu stays while its host stands in its cell (brief 7): a device's block entity, or on the
        // server a shaft unit at that cell (brief 8), within a machine page's reach.
        if (host != 0) {
            if (p.isSpectator() || !p.level().hasChunkAt(pos)) return false;
            // Within the reach it had where it opened (server only), or its host's own test.
            boolean far = reach > 0 && p.distanceToSqr(pos.getCenter()) <= reach * reach;
            if (p.level().getBlockEntity(pos) instanceof com.wormzjl.icheme.runtime.fluid.FluidView.Receiver device && device.fluidIdentity() == host)
                return far || p.canInteractWithBlock(pos, 4);
            if (!far && !p.canInteractWithBlock(pos, MachineMenu.REACH)) return false;
            if (!(p instanceof ServerPlayer server)) return true;
            var dimension = p.level().dimension().location().toString();
            return FluidWorldAuthority.find(server.server).map(w -> unitStands(w.shafts().unit(host), dimension, pos)).orElse(false);
        }
        return !p.isSpectator()
                && p.level().hasChunkAt(pos)
                && p.level().getBlockEntity(pos) instanceof ControlPanelBlockEntity box
                && box.identity().equals(panel)
                && box.dcs() == dcs
                && p.canInteractWithBlock(pos, 4);
    }

    @Override
    public void removed(Player p) {
        super.removed(p);
        if (p instanceof ServerPlayer server)
            FluidWorldAuthority.find(server.server).ifPresent(w -> w.controls().unwatch(this));
    }

    @Override
    public ItemStack quickMoveStack(Player p, int index) {
        return ItemStack.EMPTY;
    }
}
