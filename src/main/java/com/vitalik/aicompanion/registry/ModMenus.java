package com.vitalik.aicompanion.registry;

import com.vitalik.aicompanion.AICompanionMod;
import com.vitalik.aicompanion.menu.ResidentMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, AICompanionMod.MODID);
    public static final RegistryObject<MenuType<ResidentMenu>> RESIDENT = MENUS.register("resident", () -> IForgeMenuType.create(ResidentMenu::new));
    private ModMenus() {}
}
