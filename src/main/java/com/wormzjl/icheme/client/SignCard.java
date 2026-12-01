package com.wormzjl.icheme.client;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.client.fx.state.ProcessStates;
import com.wormzjl.icheme.client.gui.common.kit.Format;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentSigns;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import org.jetbrains.annotations.Nullable;

/**
 * The safety sign card (batch 2026-12-01-equipment-visual-refinements, S-A): a right-click with an empty hand on a sign plate
 * ({@link EquipmentSigns}, the same plan the mesh draws) shows the pictogram, its name and one line of advice for 6 s, and
 * one live line where this client already holds the unit's last published state (a heater's flue, a flare's flame, a
 * still's fire). Client-side only: it sends nothing and asks for no update (AGENTS.md, engine schedule); a HUD element at
 * the player's GUI scale.
 */
@EventBusSubscriber(modid = IChemE.MOD_ID, value = Dist.CLIENT)
public final class SignCard {
    /** How long the card shows, ticks (6 s). */
    static final int SHOWN = 120;
    /** The plates' search round the eye, blocks: the reach and one block. */
    private static final int SEARCH = 6;

    private record Card(EquipmentSigns.Sign sign, BlockPos origin, EquipmentShape.Kind kind, long until) {}

    private static @Nullable Card card;

    private SignCard() {}

    @SubscribeEvent
    public static void use(InputEvent.InteractionKeyMappingTriggered event) {
        var mc = Minecraft.getInstance();
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND || mc.player == null || mc.level == null || mc.screen != null) return;
        if (!mc.player.getMainHandItem().isEmpty()) return;
        var eye = mc.player.getEyePosition();
        var look = mc.player.getLookAngle();
        double reach = mc.player.blockInteractionRange();
        // A block the crosshair meets first keeps the click.
        double block = mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK ? mc.hitResult.getLocation().distanceTo(eye) : reach;
        EquipmentSigns.Plate best = null;
        EquipmentShellBlockEntity bestShell = null;
        double nearest = Math.min(reach, block + .05);
        var seen = new HashSet<BlockPos>();
        var at = BlockPos.containing(eye);
        for (var pos : BlockPos.betweenClosed(at.offset(-SEARCH, -SEARCH, -SEARCH), at.offset(SEARCH, SEARCH, SEARCH))) {
            if (!(mc.level.getBlockEntity(pos) instanceof EquipmentShellBlockEntity shell)) continue;
            var shape = shell.shape();
            var origin = shell.origin();
            if (shape == null || origin == null || EquipmentSigns.signs(shape).isEmpty() || !seen.add(origin.immutable())) continue;
            double[] from = {eye.x - origin.getX(), eye.y - origin.getY(), eye.z - origin.getZ()};
            var plate = ShapeRasterizer.signs(shape).hit(from, new double[] {look.x, look.y, look.z}, nearest);
            if (plate == null) continue;
            var c = plate.centre();
            double d = Math.sqrt(Math.pow(from[0] - c[0], 2) + Math.pow(from[1] - c[1], 2) + Math.pow(from[2] - c[2], 2));
            if (d < nearest) {
                nearest = d;
                best = plate;
                bestShell = shell;
            }
        }
        if (best == null) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        card = new Card(best.sign(), bestShell.origin().immutable(), bestShell.shape().kind(), mc.level.getGameTime() + SHOWN);
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        var shown = card;
        if (shown == null || mc.level == null || mc.player == null) return;
        if (mc.level.getGameTime() > shown.until()) {
            card = null;
            return;
        }
        if (mc.screen != null) return;
        var g = event.getGuiGraphics();
        var lines = new ArrayList<Component>();
        lines.add(Component.translatable(shown.sign().key()));
        lines.add(Component.translatable(shown.sign().key() + ".advice"));
        var live = live(shown);
        if (live != null) lines.add(live);
        int icon = 32, pad = 6, wrap = Math.max(80, Math.min(220, g.guiWidth() - icon - 4 * pad));
        var split = new ArrayList<net.minecraft.util.FormattedCharSequence>();
        var colours = new ArrayList<Integer>();
        for (int i = 0; i < lines.size(); i++)
            for (var part : mc.font.split(lines.get(i), wrap)) {
                split.add(part);
                colours.add(i == 0 ? 0xffffffff : i == 1 ? 0xffd8dee3 : 0xffe9d598);
            }
        int text = split.stream().mapToInt(mc.font::width).max().orElse(0);
        int w = icon + 3 * pad + text, h = Math.max(icon, split.size() * 10) + 2 * pad;
        int x = (g.guiWidth() - w) / 2, y = Math.max(4, g.guiHeight() / 2 - h - 24);
        g.fill(x, y, x + w, y + h, 0xe0202a31);
        g.fill(x, y, x + w, y + 1, 0xff5f7380);
        var sprite = ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "textures/block/sign_" + shown.sign().name().toLowerCase(Locale.ROOT) + ".png");
        g.blit(sprite, x + pad, y + (h - icon) / 2, 0, 0, icon, icon, icon, icon);
        int ty = y + (h - split.size() * 10) / 2 + 1;
        for (int i = 0; i < split.size(); i++) g.drawString(mc.font, split.get(i), x + icon + 2 * pad, ty + i * 10, colours.get(i), false);
    }

    /** The unit's live line from the state this client last received, or null where it holds none. */
    private static @Nullable Component live(Card shown) {
        for (var w : ProcessStates.heaters())
            if (shown.origin().equals(w.cell().origin()) && w.state() != null && w.state().stackTemperature() > 0) {
                var unit = ClientConfig.temperature();
                return Component.translatable("gui.icheme.sign.live.flue", Format.number(unit.display(w.state().stackTemperature())), unit.symbol());
            }
        for (var w : ProcessStates.flares())
            if (shown.origin().equals(w.cell().origin()) && w.state() != null)
                return Component.translatable(w.state().flame() > 0 ? "gui.icheme.sign.live.flame_lit" : "gui.icheme.sign.live.flame_out");
        for (var w : ProcessStates.stills())
            if (shown.origin().equals(w.cell().origin()) && w.state() != null)
                return Component.translatable(w.state().fire() > 0 ? "gui.icheme.sign.live.firing" : "gui.icheme.sign.live.cold");
        return null;
    }

    /** The language keys the card names, for the gates. */
    static List<String> keys() {
        var out = new ArrayList<String>();
        for (var s : EquipmentSigns.Sign.values()) {
            out.add(s.key());
            out.add(s.key() + ".advice");
        }
        out.addAll(List.of("gui.icheme.sign.live.flue", "gui.icheme.sign.live.flame_lit", "gui.icheme.sign.live.flame_out",
                "gui.icheme.sign.live.firing", "gui.icheme.sign.live.cold"));
        return out;
    }
}
