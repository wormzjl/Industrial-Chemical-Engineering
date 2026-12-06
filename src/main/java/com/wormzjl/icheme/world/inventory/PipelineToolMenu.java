package com.wormzjl.icheme.world.inventory;

import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.registry.ModMenus;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.world.item.PipeLayingToolItem;
import com.wormzjl.icheme.world.item.PipelineToolMode;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/** A slot-free settings session bound to the exact held Piping Multitool. */
public final class PipelineToolMenu extends AbstractContainerMenu {
    private final InteractionHand hand;
    private final int selectedSlot;
    private final ItemStack tool;
    private final PipeLayingToolItem.Settings initialSettings;
    private final int initialPaint, initialSecondary;
    private final PipelineToolMode initialMode;
    private final boolean initialSnapToPipeRack;

    public PipelineToolMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(id, inventory, buffer.readEnum(InteractionHand.class), buffer.readVarInt(),
                PipeLayingToolItem.Settings.STREAM_CODEC.decode(buffer), buffer.readInt(), buffer.readInt(),
                buffer.readEnum(PipelineToolMode.class), buffer.readBoolean());
    }

    private PipelineToolMenu(int id, Inventory inventory, InteractionHand hand, int selectedSlot,
                             PipeLayingToolItem.Settings settings, int paint, int secondary, PipelineToolMode mode,
                             boolean snapToPipeRack) {
        super(ModMenus.PIPELINE_TOOL.get(), id);
        this.hand = hand;
        this.selectedSlot = selectedSlot;
        tool = inventory.player.getItemInHand(hand);
        initialSettings = settings;
        initialPaint = Paint.line(paint) ? paint : Paint.BARE;
        initialSecondary = Paint.line(secondary) ? secondary : initialPaint;
        initialMode = mode;
        initialSnapToPipeRack = snapToPipeRack;
    }

    public static void open(ServerPlayer player, InteractionHand hand) {
        int slot = player.getInventory().selected;
        var stack = player.getItemInHand(hand);
        var settings = stack.getOrDefault(ModItems.PIPE_LAYING_SETTINGS.get(), PipeLayingToolItem.Settings.DEFAULT);
        int paint = PipeLayingToolItem.paint(stack);
        int secondary = PipeLayingToolItem.secondary(stack);
        var mode = PipeLayingToolItem.mode(stack);
        boolean snapToPipeRack = PipeLayingToolItem.snapToPipeRack(stack);
        player.openMenu(new SimpleMenuProvider((id, inventory, owner) ->
                new PipelineToolMenu(id, inventory, hand, slot, settings, paint, secondary, mode, snapToPipeRack),
                stack.getHoverName()), buffer -> {
            buffer.writeEnum(hand);
            buffer.writeVarInt(slot);
            PipeLayingToolItem.Settings.STREAM_CODEC.encode(buffer, settings);
            buffer.writeInt(paint);
            buffer.writeInt(secondary);
            buffer.writeEnum(mode);
            buffer.writeBoolean(snapToPipeRack);
        });
    }

    public PipeLayingToolItem.Settings initialSettings() { return initialSettings; }
    public int initialPaint() { return initialPaint; }
    public int initialSecondary() { return initialSecondary; }
    public PipelineToolMode initialMode() { return initialMode; }
    public boolean initialSnapToPipeRack() { return initialSnapToPipeRack; }

    /** The packet handler has validated the held tool, diameter and both colors. */
    public void save(PipeLayingToolItem.Settings settings, int paint, int secondary, PipelineToolMode mode,
                     boolean snapToPipeRack) {
        tool.set(ModItems.PIPE_LAYING_SETTINGS.get(), settings);
        if (paint == Paint.BARE) tool.remove(ModItems.PIPE_LAYING_PAINT.get());
        else tool.set(ModItems.PIPE_LAYING_PAINT.get(), paint);
        if (secondary == paint) tool.remove(ModItems.PIPE_LAYING_SECONDARY.get());
        else tool.set(ModItems.PIPE_LAYING_SECONDARY.get(), secondary);
        if (mode == PipelineToolMode.PIPE) tool.remove(ModItems.PIPE_LAYING_MODE.get());
        else tool.set(ModItems.PIPE_LAYING_MODE.get(), mode);
        if (snapToPipeRack) tool.remove(ModItems.PIPE_LAYING_SNAP_TO_RACK.get());
        else tool.set(ModItems.PIPE_LAYING_SNAP_TO_RACK.get(), false);
    }

    @Override
    public boolean stillValid(Player player) {
        return !player.isSpectator() && tool.is(ModItems.PIPE_LAYING_TOOL.get()) && player.getItemInHand(hand) == tool
                && (hand == InteractionHand.OFF_HAND || player.getInventory().selected == selectedSlot);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}
