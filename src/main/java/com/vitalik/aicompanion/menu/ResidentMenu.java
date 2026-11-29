package com.vitalik.aicompanion.menu;

import com.vitalik.aicompanion.entity.CompanionEntity;
import com.vitalik.aicompanion.registry.ModMenus;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;

public class ResidentMenu extends AbstractContainerMenu {
    private final CompanionEntity resident;

    public ResidentMenu(int id, Inventory inventory, FriendlyByteBuf data) {
        this(id, inventory, resolve(data.readVarInt()));
    }

    public ResidentMenu(int id, Inventory inventory, CompanionEntity resident) {
        super(ModMenus.RESIDENT.get(), id);
        this.resident = resident;
    }

    private static CompanionEntity resolve(int entityId) {
        if (Minecraft.getInstance().level == null) return null;
        var entity = Minecraft.getInstance().level.getEntity(entityId);
        return entity instanceof CompanionEntity resident ? resident : null;
    }

    @Override
    public boolean stillValid(Player player) {
        return resident != null && resident.isAlive() && player.distanceToSqr(resident) < 100.0D;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (resident == null || !resident.isAlive() || id < 0 || id > 7) return false;
        resident.applyPlayerOrder(player, id);
        return true;
    }

    public CompanionEntity getResident() { return resident; }
}
