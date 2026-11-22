package com.wormzjl.icheme.client.model;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.equipment.LineGeometry;
import com.wormzjl.icheme.science.equipment.Mesh;
import com.wormzjl.icheme.science.equipment.RenderDetail;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.geometry.IUnbakedGeometry;

import java.util.function.Function;

/** The two static steel post meshes are baked once with the equipment steelwork sprite. */
public record ExchangerPipeSupportModel(boolean base) implements IUnbakedGeometry<ExchangerPipeSupportModel> {
    public static final ResourceLocation LOADER_ID = ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "exchanger_pipe_support");
    public static final IGeometryLoader<ExchangerPipeSupportModel> LOADER =
            (json, context) -> new ExchangerPipeSupportModel(GsonHelper.getAsBoolean(json, "base", false));

    @Override
    public BakedModel bake(IGeometryBakingContext context, ModelBaker baker,
                           Function<Material, TextureAtlasSprite> sprites, ModelState state, ItemOverrides overrides) {
        var sprite = sprites.apply(context.getMaterial("steelwork"));
        var materials = new TextureAtlasSprite[Mesh.Material.values().length];
        materials[Mesh.Material.STEELWORK.ordinal()] = sprite;
        var builder = new SimpleBakedModel.Builder(false, true, true, context.getTransforms(), overrides).particle(sprite);
        for (var quad : EquipmentShellModel.bake(LineGeometry.exchangerStationPost(base, RenderDetail.NORMAL), materials, false))
            builder.addUnculledFace(quad);
        return builder.build();
    }
}
