package com.wormzjl.icheme.world.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.PhysicalRegistry;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.world.inventory.PipelineToolMenu;
import com.wormzjl.icheme.world.level.block.EquipmentShellBlock;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.PipeRackBlock;
import com.wormzjl.icheme.world.level.block.Positions;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Lays and dismantles lines via the client route commands. Resize and Paint use ordinary item interactions.
 * The selected mode changes only in the tool settings.
 */
public final class PipeLayingToolItem extends Item {
    public PipeLayingToolItem(Properties properties) {
        super(properties.stacksTo(1).component(ModItems.PIPE_LAYING_SETTINGS.get(), Settings.DEFAULT));
    }

    public static PipelineToolMode mode(ItemStack stack) {
        return stack.getOrDefault(ModItems.PIPE_LAYING_MODE.get(), PipelineToolMode.PIPE);
    }

    public static boolean data(ItemStack stack) { return mode(stack) == PipelineToolMode.DATA; }
    public static boolean power(ItemStack stack) { return mode(stack) == PipelineToolMode.POWER; }
    public static boolean conduit(ItemStack stack) { return data(stack) || power(stack); }

    public static boolean snapToPipeRack(ItemStack stack) {
        return stack.getOrDefault(ModItems.PIPE_LAYING_SNAP_TO_RACK.get(), true);
    }

    public static com.wormzjl.icheme.science.equipment.CableMedium medium(ItemStack stack) {
        return power(stack) ? com.wormzjl.icheme.science.equipment.CableMedium.POWER
                : com.wormzjl.icheme.science.equipment.CableMedium.DATA;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!mode(stack).editing() || !player.isShiftKeyDown()) return InteractionResultHolder.pass(stack);
        return new InteractionResultHolder<>(configure(player, hand), stack);
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        var mode = mode(stack);
        var player = context.getPlayer();
        if (!mode.editing() || player == null) return InteractionResult.PASS;
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var block = level.getBlockState(pos).getBlock();
        boolean line = player.isShiftKeyDown();
        boolean pipe = block instanceof FluidDeviceBlock deviceBlock && deviceBlock.kind() == TopologyCompiler.Kind.PIPE;
        boolean repainting = mode == PipelineToolMode.PAINT;
        boolean equipment = repainting && block instanceof EquipmentShellBlock;
        if (!pipe && !equipment && !(repainting && block instanceof PipeRackBlock))
            return line ? configure(player, context.getHand()) : InteractionResult.PASS;
        var settings = stack.get(ModItems.PIPE_LAYING_SETTINGS.get());
        if (settings == null || !player.mayBuild() || player.isSpectator() || !level.mayInteract(player, pos))
            return InteractionResult.FAIL;
        if (repainting) {
            if (player instanceof ServerPlayer serverPlayer) paint(serverPlayer, stack, context, equipment, line);
            return InteractionResult.sidedSuccess(level.isClientSide());
        }
        if (player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof FluidDeviceBlockEntity entity) {
            FluidWorldAuthority.find(serverPlayer.server).ifPresent(world -> {
                var position = Positions.of(level, pos);
                world.at(position).filter(record -> record.device().id() == entity.fluidIdentity()
                        && record.device().kind() == TopologyCompiler.Kind.PIPE).ifPresent(record -> {
                    var device = record.device();
                    if (line) {
                        // A pipe beside a nozzle takes at most what the nozzle takes (NozzleBore), the rest the bore asked; a rack lane meets no nozzle.
                        int pipes = world.resizeLine(device.id(), settings.diameter(), d -> d.position().lane() > 0 ? PipeSizes.MAX_LINE_BORE
                                : EquipmentShellBlockEntity.largestBoreBeside(level, new BlockPos(d.position().x(), d.position().y(), d.position().z()), d.joints()),
                                (event, count, stepped) -> reportResize(serverPlayer, world, event, count, stepped, settings.diameter()));
                        if (pipes < 0) player.displayClientMessage(pipes == PhysicalRegistry.LANE_TOO_NARROW ? Component.translatable("item.icheme.pipeline_tool.lane_too_narrow", Double.toString(settings.diameter()))
                                : Component.translatable("item.icheme.pipeline_tool.line_too_long", FluidWorldAuthority.LINE_LIMIT), true);
                        return;
                    }
                    var geometry = device.geometry();
                    if (geometry.diameter() == settings.diameter()) return;
                    if (settings.diameter() > EquipmentShellBlockEntity.largestBoreBeside(level, pos, entity.joints()) + 1e-9) {
                        player.displayClientMessage(Component.translatable("item.icheme.pipeline_tool.nozzle_too_small", Double.toString(settings.diameter())), true);
                        return;
                    }
                    var resized = new PipeResistance.Geometry(geometry.length(), settings.diameter(), geometry.roughness(), geometry.minorLoss(), geometry.channels());
                    var event = world.edit(device.id(), record.revision(), device.withGeometry(resized), record.spec());
                    if (event != null) reportResize(serverPlayer, world, event, 1, 0, settings.diameter());
                });
            });
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    private static void paint(ServerPlayer player, ItemStack stack, UseOnContext context, boolean equipment, boolean wholeLine) {
        int primary = paint(stack);
        int secondary = secondary(stack);
        var pos = context.getClickedPos();
        if (equipment) {
            boolean painted = EquipmentStructure.repaint(player, pos, primary, secondary);
            player.displayClientMessage(Component.translatable(painted
                    ? "item.icheme.pipeline_tool.equipment_painted" : "item.icheme.pipeline_tool.equipment_paint_refused"), true);
            return;
        }
        FluidWorldAuthority.find(player.server).ifPresent(world -> {
            int count = world.repaintPipe(player, pos, context.getClickedFace(), context.getClickLocation(), stack, wholeLine, primary, secondary);
            if (count > 0) {
                player.displayClientMessage(Component.translatable("item.icheme.pipeline_tool.line_painted", count), true);
            } else if (count == FluidWorldAuthority.PAINT_REFUSED) {
                player.displayClientMessage(Component.translatable("item.icheme.pipeline_tool.paint_refused"), true);
            } else if (count < 0) {
                player.displayClientMessage(Component.translatable("item.icheme.pipeline_tool.paint_line_too_long", FluidWorldAuthority.LINE_LIMIT), true);
            }
        });
    }

    private static void reportResize(ServerPlayer player, FluidWorldAuthority world,
            com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.Event event, int count, int stepped, double bore) {
        player.displayClientMessage(Component.translatable("item.icheme.pipeline_tool.line_resize_queued", count, Double.toString(bore)), true);
        world.afterDeviceEvent(event, () -> world.publishOperatorReply(() -> {
            if (player.hasDisconnected()) return;
            player.sendSystemMessage(stepped > 0 ? Component.translatable("item.icheme.pipeline_tool.line_resized_stepped", count, Double.toString(bore), stepped)
                    : Component.translatable("item.icheme.pipeline_tool.line_resized", count, Double.toString(bore)));
        }));
    }

    private static InteractionResult configure(Player player, InteractionHand hand) {
        if (player.isSpectator() || player.getItemInHand(hand).get(ModItems.PIPE_LAYING_SETTINGS.get()) == null)
            return InteractionResult.FAIL;
        if (player instanceof ServerPlayer serverPlayer) PipelineToolMenu.open(serverPlayer, hand);
        return InteractionResult.sidedSuccess(player.level().isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        var mode = mode(stack);
        var name = switch (mode) {
            case PIPE -> "gui.icheme.pipeline_tool.mode.pipe";
            case DATA -> "gui.icheme.pipeline_tool.mode.data";
            case POWER -> "gui.icheme.pipeline_tool.mode.power";
            case RESIZE -> "gui.icheme.pipeline_tool.mode.resize";
            case PAINT -> "gui.icheme.pipeline_tool.paint";
        };
        tooltip.add(Component.translatable(name).withStyle(ChatFormatting.AQUA));
        if (mode.usesBore()) {
            var settings = stack.getOrDefault(ModItems.PIPE_LAYING_SETTINGS.get(), Settings.DEFAULT);
            String bore = mode == PipelineToolMode.RESIZE ? "item.icheme.pipeline_tool.target" : "item.icheme.pipe_laying_tool.size";
            tooltip.add(Component.translatable(bore, Double.toString(settings.diameter()))
                    .withStyle(ChatFormatting.AQUA));
        }
        if (mode.usesPaint()) {
            String primary = mode == PipelineToolMode.PAINT ? "item.icheme.pipeline_tool.paint_primary" : "item.icheme.pipe_laying_tool.paint";
            String secondary = mode == PipelineToolMode.PAINT ? "item.icheme.pipeline_tool.paint_secondary" : "item.icheme.pipe_laying_tool.secondary";
            tooltip.add(Component.translatable(primary, paintName(paint(stack))).withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable(secondary, paintName(secondary(stack))).withStyle(ChatFormatting.AQUA));
        }
        if (mode.editing()) {
            var actions = mode == PipelineToolMode.PAINT ? List.of("paint_apply", "paint_apply_line") : List.of("apply", "apply_line");
            for (var action : actions) tooltip.add(Component.translatable("item.icheme.pipeline_tool." + action).withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("item.icheme.pipeline_tool.edit_configure").withStyle(ChatFormatting.GRAY));
        } else {
            String prefix = "item.icheme.pipe_laying_tool.";
            var actions = mode == PipelineToolMode.PIPE ? List.of("lay", "cancel", "dismantle", "configure", "apart")
                    : List.of("lay", "remove", "configure", "items");
            if (mode == PipelineToolMode.DATA) prefix += "data.";
            if (mode == PipelineToolMode.POWER) prefix += "power.";
            for (var action : actions) tooltip.add(Component.translatable(prefix + action).withStyle(ChatFormatting.GRAY));
        }
    }

    /** The stored primary paint: 0xRRGGBB, or {@link Paint#BARE}. */
    public static int paint(ItemStack stack) {
        return stack.getOrDefault(ModItems.PIPE_LAYING_PAINT.get(), Paint.BARE);
    }

    /** The stored secondary paint: 0xRRGGBB, or {@link Paint#BARE}; unset, the primary. */
    public static int secondary(ItemStack stack) {
        return stack.getOrDefault(ModItems.PIPE_LAYING_SECONDARY.get(), paint(stack));
    }

    /** A line's paint as the tool names it: its palette number, #RRGGBB, or bare steel. */
    public static Component paintName(int rgb) {
        if (rgb == Paint.BARE) return Component.translatable("gui.icheme.pipeline_tool.paint.bare");
        var swatch = Paint.swatch(rgb);
        return swatch != null ? Component.translatable("gui.icheme.equipment_constructor.paint.swatch", swatch.ral(), Component.translatable("gui.icheme.paint." + swatch.key()))
                : Component.literal(Paint.hex(rgb));
    }

    /** The tool's internal diameter in metres; the same bounds govern storage, wire and editor input. */
    public record Settings(double diameter) {
        public static final double MIN_DIAMETER = .001;
        public static final double MAX_DIAMETER = PipeSizes.MAX_LINE_BORE;
        public static final Settings DEFAULT = new Settings(.05);
        public static final Codec<Settings> CODEC = Codec.DOUBLE.comapFlatMap(
                value -> valid(value) ? DataResult.success(new Settings(value))
                        : DataResult.error(() -> "Pipeline diameter must be finite and between 0.001 and " + MAX_DIAMETER + " m"),
                Settings::diameter);
        public static final StreamCodec<ByteBuf, Settings> STREAM_CODEC = ByteBufCodecs.DOUBLE.map(
                Settings::new, Settings::diameter);

        public Settings {
            if (!valid(diameter)) throw new IllegalArgumentException("Pipeline diameter must be finite and between 0.001 and " + MAX_DIAMETER + " m");
        }

        public static boolean valid(double diameter) {
            return Double.isFinite(diameter) && diameter >= MIN_DIAMETER && diameter <= MAX_DIAMETER;
        }
    }
}
