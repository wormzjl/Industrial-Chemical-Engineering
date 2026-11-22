package com.wormzjl.icheme.client.model;

import com.wormzjl.icheme.science.equipment.Paint;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.Material;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;

/** The dedicated pipe sprites used only when meshing lines in the world. */
record PipeMillSprites(@Nullable TextureAtlasSprite bare, @Nullable TextureAtlasSprite painted) {
    static PipeMillSprites load(IGeometryBakingContext context, Function<Material, TextureAtlasSprite> sprites) {
        return new PipeMillSprites(get(context, sprites, "pipe_mill_steel"), get(context, sprites, "pipe_satin_paint"));
    }

    boolean available() {
        return bare != null || painted != null;
    }

    @Nullable TextureAtlasSprite forPaint(int mask) {
        return (mask >> Paint.BODY & 1) == 0 ? bare : painted;
    }

    private static @Nullable TextureAtlasSprite get(IGeometryBakingContext context,
                                                     Function<Material, TextureAtlasSprite> sprites, String name) {
        return context.hasMaterial(name) ? sprites.apply(context.getMaterial(name)) : null;
    }
}
