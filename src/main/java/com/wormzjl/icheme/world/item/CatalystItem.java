package com.wormzjl.icheme.world.item;

import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystJson;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * A catalyst (batch 2026-12-12-catalyst-item-shop, C1.2; CATALYST_REACTOR_PLAN.md 3.5): one item is {@link #KILOGRAMS} kg,
 * up to 64 to a stack. It carries its design ({@code icheme:catalyst_design}) and its wear ({@code icheme:catalyst_state}) by
 * value; two stacks of equal design and equal wear, bit for bit, stack. A stack with no design is blank and loads into no reactor.
 */
public final class CatalystItem extends Item {
    /** The catalyst one item holds, kg (the owner). */
    public static final double KILOGRAMS = 100;
    /** The design record of the kinetics' reference catalyst (Ma 1994's nickel-molybdenum), which the creative tab holds fresh. */
    public static final String REFERENCE = "nickel_molybdenum_1994";

    public CatalystItem(Properties properties) {
        super(properties.stacksTo(64));
    }

    /** {@code count} items of {@code design} at {@code state}, the state as an item carries it ({@link CatalystStateCodec#normal}). */
    public static ItemStack stack(CatalystDesign design, CatalystState state, int count) {
        var stack = new ItemStack(ModItems.CATALYST.get(), count);
        stack.set(ModItems.CATALYST_DESIGN.get(), design);
        stack.set(ModItems.CATALYST_STATE.get(), CatalystStateCodec.normal(state));
        return stack;
    }

    /** {@code count} fresh items of {@code design}: sulfided if it is delivered presulfided, else an oxide. */
    public static ItemStack fresh(CatalystDesign design, int count) {
        return stack(design, CatalystState.fresh(design.delivery() == CatalystDesign.Delivery.PRESULFIDED ? 1 : 0), count);
    }

    /** Whether {@code stack} is a catalyst that carries both its design and its state: one a reactor or the shop's burn takes. */
    public static boolean whole(ItemStack stack) {
        return stack.is(ModItems.CATALYST.get()) && stack.has(ModItems.CATALYST_DESIGN.get()) && stack.has(ModItems.CATALYST_STATE.get());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var design = stack.get(ModItems.CATALYST_DESIGN.get());
        if (design == null) {
            lines.add(Component.translatable("tooltip.icheme.catalyst.blank"));
            return;
        }
        lines.add(Component.literal(design.name()));
        lines.add(Component.translatable("tooltip.icheme.catalyst.form", Component.translatable("gui.icheme.catalyst.form." + CatalystJson.name(design.form())),
                number(design.sizeMetres() * 1e3, 2)));
        var catalog = MaterialRuntime.active().catalysts();
        try {
            var pellet = Pellet.of(design, catalog);
            // m²/kg to m²/g, m to nm.
            lines.add(Component.translatable("tooltip.icheme.catalyst.texture", number(pellet.surface() / 1e3, 0), number(pellet.poreDiameter() * 1e9, 1)));
        } catch (RuntimeException unknown) {
            // A design whose support or phases this world's records lack still shows what it carries.
            lines.add(Component.translatable("tooltip.icheme.catalyst.texture", "—", number(design.poreDiameterMetres() * 1e9, 1)));
        }
        var metals = new StringBuilder();
        for (var loading : design.loadings()) {
            var phase = catalog.phases().get(loading.phase());
            if (!metals.isEmpty()) metals.append(", ");
            metals.append(phase == null ? loading.phase() : phase.formula()).append(' ').append(number(loading.massShare() * 100, 1)).append(" %");
        }
        lines.add(Component.translatable("tooltip.icheme.catalyst.metals", metals.toString()));
        var state = stack.get(ModItems.CATALYST_STATE.get());
        if (state == null) return;
        // kg per kg to g per 100 g.
        lines.add(Component.translatable("tooltip.icheme.catalyst.coke", number(state.coke() * 100, 1)));
        if (state.hardened() >= .005) lines.add(Component.translatable("tooltip.icheme.catalyst.hardened", number(state.hardened() * 100, 0)));
        lines.add(Component.translatable("tooltip.icheme.catalyst.metals_held", number(state.metal() * 100, 1)));
        lines.add(Component.translatable(state.sulfided() >= .5 ? "tooltip.icheme.catalyst.sulfided" : "tooltip.icheme.catalyst.oxide", number(state.sulfided() * 100, 0)));
        lines.add(Component.translatable("tooltip.icheme.catalyst.hours", number(state.processHours(), 0)));
    }

    private static String number(double value, int decimals) {
        return String.format(Locale.ROOT, "%." + decimals + "f", value);
    }
}
