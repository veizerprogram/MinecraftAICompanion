package com.vitalik.aicompanion.menu;

import com.vitalik.aicompanion.entity.CompanionEntity;
import com.vitalik.aicompanion.registry.ModMenus;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

public class ResidentMenu extends AbstractContainerMenu {
    private final CompanionEntity resident;

    public ResidentMenu(int id, Inventory inventory, FriendlyByteBuf data) {
        super(ModMenus.RESIDENT.get(), id);
        data.readVarInt();
        this.resident = null;
    }

    public ResidentMenu(int id, Inventory inventory, CompanionEntity resident) {
        super(ModMenus.RESIDENT.get(), id);
        this.resident = resident;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

    @Override
    public boolean stillValid(Player player) {
        return resident != null && resident.isAlive() && player.distanceToSqr(resident) < 100.0D;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id < 0 || id > 21) return false;
        if (resident != null && resident.isAlive()) resident.applyPlayerOrder(player, id);
        return true;
    }

    public CompanionEntity getResident() { return resident; }
}
