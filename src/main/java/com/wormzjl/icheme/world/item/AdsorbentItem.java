package com.wormzjl.icheme.world.item;

import com.mojang.serialization.Codec;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.science.adsorption.AdsorbentCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * An adsorbent (batch 2026-12-25-pressure-swing-adsorption, W1; plan section 8): one item is {@link #KILOGRAMS} kg, up to 64
 * to a stack. It carries the id of its record ({@code icheme:adsorbent_id}) and nothing else, since an adsorbent does not
 * wear: stacks of one id stack. A stack with no id is blank and charges no set.
 */
public final class AdsorbentItem extends Item {
    /** The adsorbent one item holds, kg. */
    public static final double KILOGRAMS = 100;
    /** The saved and the sent form of the id. */
    public static final Codec<String> ID_CODEC = Codec.STRING;
    public static final StreamCodec<ByteBuf, String> ID_STREAM_CODEC = ByteBufCodecs.STRING_UTF8;

    public AdsorbentItem(Properties properties) {
        super(properties.stacksTo(64));
    }

    /** {@code count} items of the adsorbent {@code id}. */
    public static ItemStack stack(String id, int count) {
        var stack = new ItemStack(ModItems.ADSORBENT.get(), count);
        stack.set(ModItems.ADSORBENT_ID.get(), id);
        return stack;
    }

    /** The id of the adsorbent {@code stack} is; empty for a blank one and for any other item. */
    public static String id(ItemStack stack) {
        return stack.is(ModItems.ADSORBENT.get()) ? stack.getOrDefault(ModItems.ADSORBENT_ID.get(), "") : "";
    }

    /** The shown name of the adsorbent {@code id}: its language line, else the id. */
    public static MutableComponent name(String id) {
        return Component.translatableWithFallback("gui.icheme.adsorbent." + id, id);
    }

    /** The shown names of the processes of {@code catalog} that run on the adsorbent {@code id}, in the order of their ids; empty for none. */
    public static List<MutableComponent> processes(String id, AdsorbentCatalog catalog) {
        return catalog.processes().values().stream().filter(p -> p.adsorbent().equals(id))
                .map(p -> Component.translatableWithFallback("gui.icheme.adsorption_process." + p.id(), p.id())).toList();
    }

    /** The tooltip of an item of the adsorbent {@code id}: a line for each process it serves, or that it is blank. */
    static List<Component> lines(String id, AdsorbentCatalog catalog) {
        if (id.isEmpty()) return List.of(Component.translatable("tooltip.icheme.adsorbent.blank"));
        return processes(id, catalog).stream().map(p -> (Component) Component.translatable("tooltip.icheme.adsorbent.process", p)).toList();
    }

    @Override
    public Component getName(ItemStack stack) {
        String id = id(stack);
        return id.isEmpty() ? super.getName(stack) : name(id);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.addAll(lines(id(stack), MaterialRuntime.active().adsorbents()));
    }
}
