package com.wormzjl.icheme.mcpcompat;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

import java.io.IOException;
import java.nio.file.Files;

/** The single cached environment used for the pipe rack comparison. */
@EventBusSubscriber(modid = "icheme_mcp_compat", value = Dist.CLIENT)
public final class RackProbeExperiment {
    private static Vec3 center;
    private static DynamicTexture texture;
    private static float radius;
    private static float amount;

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("rackprobe")
                .then(Commands.literal("anchor").executes(context -> {
                    center = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
                    context.getSource().sendSystemMessage(Component.literal("Rack probe camera anchor: " + center));
                    return 1;
                }))
                .then(Commands.literal("fov").then(Commands.argument("degrees", IntegerArgumentType.integer(30, 110))
                        .executes(context -> {
                            Minecraft.getInstance().options.fov().set(IntegerArgumentType.getInteger(context, "degrees"));
                            return 1;
                        })))
                .then(Commands.literal("off").executes(context -> {
                    amount = 0;
                    context.getSource().sendSystemMessage(Component.literal("Rack probe off"));
                    return 1;
                }))
                .then(Commands.literal("on").then(Commands.argument("radius", FloatArgumentType.floatArg(1, 24))
                        .then(Commands.argument("amount", FloatArgumentType.floatArg(0.1f, 1))
                                .executes(context -> {
                                    if (center == null) {
                                        context.getSource().sendFailure(Component.literal("Set the capture anchor first"));
                                        return 0;
                                    }
                                    try {
                                        if (texture == null) load();
                                    } catch (IOException error) {
                                        context.getSource().sendFailure(Component.literal(error.getMessage()));
                                        return 0;
                                    }
                                    radius = FloatArgumentType.getFloat(context, "radius");
                                    amount = FloatArgumentType.getFloat(context, "amount");
                                    context.getSource().sendSystemMessage(Component.literal("Rack probe on, radius " + radius + ", mix " + amount));
                                    return 1;
                                })))));
    }

    private static void load() throws IOException {
        var path = Minecraft.getInstance().gameDirectory.toPath()
                .resolve("../../tmp/pipe-rack-probe/local-probe.png").normalize();
        try (var stream = Files.newInputStream(path)) {
            var pixels = NativeImage.read(stream);
            if (pixels.getWidth() != 384 || pixels.getHeight() != 128) {
                pixels.close();
                throw new IOException("Expected three 128-pixel probe tiles");
            }
            texture = new DynamicTexture(pixels);
            texture.setFilter(true, false);
        }
    }

    public static void bind(ShaderInstance shader, Vec3 camera) {
        var strength = shader.getUniform("ProbeAmount");
        if (strength == null) return;
        strength.set(amount);
        if (amount == 0 || texture == null) return;
        Vec3 offset = center.subtract(camera);
        shader.safeGetUniform("ProbeCenter").set((float) offset.x, (float) offset.y, (float) offset.z, 1 / (radius * radius));
        shader.setSampler("RackProbe", texture);
    }

    private RackProbeExperiment() {}
}
