
package com.vitalik.aicompanion.client;

import com.vitalik.aicompanion.AICompanionMod;
import com.vitalik.aicompanion.registry.ModEntities;
import com.vitalik.aicompanion.entity.CompanionEntity;
import com.vitalik.aicompanion.menu.ResidentMenu;
import com.vitalik.aicompanion.registry.ModMenus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraft.client.gui.screens.MenuScreens;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(
        modid = AICompanionMod.MODID,
        bus = Mod.EventBusSubscriber.Bus.MOD,
        value = Dist.CLIENT
)
public class ClientEvents {

    @SubscribeEvent
    public static void registerScreens(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MenuScreens.register(ModMenus.RESIDENT.get(), ResidentScreen::new));
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(
                ModEntities.COMPANION.get(),
                CompanionRenderer::new
        );
    }

    private static class CompanionRenderer
            extends MobRenderer<CompanionEntity, HumanoidModel<CompanionEntity>> {

        public CompanionRenderer(EntityRendererProvider.Context context) {
            super(
                    context,
                    new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)),
                    0.5F
            );
        }

        @Override
        protected void scale(CompanionEntity entity, PoseStack poseStack, float partialTick) {
            // Slightly taller residents are easier to distinguish from ordinary villagers.
            poseStack.scale(1.08F, 1.08F, 1.08F);
        }

        @Override
        public ResourceLocation getTextureLocation(CompanionEntity entity) {
            return new ResourceLocation(AICompanionMod.MODID,
                    "textures/entity/resident_" + entity.getSkinVariant() + ".png");
        }
    }
}
