package com.wormzjl.icheme.world.inventory;

import com.wormzjl.icheme.registry.ModMenus;
import com.wormzjl.icheme.runtime.control.ColumnCommands;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity;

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
    private CompoundTag snapshot = new CompoundTag();
    private long sequence;
    private final ControlMenuCommands commands = new ControlMenuCommands();
    private int controllerPage, devicePage;
    private long column;
    private @org.jetbrains.annotations.Nullable UUID box;
    private long lastColumnRequest;
    private int outstandingColumnRequests;
    private final List<ColumnCommands.Reply> columnReplies = new ArrayList<>();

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

    public void browse(int controllers, int devices) {
        controllerPage = Math.max(0, controllers);
        devicePage = Math.max(0, devices);
    }

    public ControlMenuCommands commands() {
        return commands;
    }

    public boolean canEdit() {
        return player.containerMenu == this && stillValid(player) && player.mayBuild()
                && player.level().mayInteract(player, pos);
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
    }

    private ControlPanelMenu(int id, Inventory inv, BlockPos pos, UUID panel, boolean dcs) {
        super(ModMenus.CONTROL_PANEL.get(), id);
        this.player = inv.player;
        this.pos = pos.immutable();
        this.panel = panel;
        this.dcs = dcs;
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
            com.wormzjl.icheme.network.ControlNetwork.send(server, containerId, panel, copy);
            if (includeResults) {
                outstandingColumnRequests -= columnReplies.size();
                columnReplies.clear();
            }
        }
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

    @Override
    public boolean stillValid(Player p) {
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
