package com.vitalik.aicompanion.registry;

import com.vitalik.aicompanion.AICompanionMod;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModItems {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, AICompanionMod.MODID);
    public static final RegistryObject<Item> RESIDENT_SPAWN_EGG = ITEMS.register("resident_spawn_egg",
        () -> new SpawnEggItem(ModEntities.COMPANION.get(), 0xB98B62, 0x354B60, new Item.Properties()));
    private ModItems() {}
}
