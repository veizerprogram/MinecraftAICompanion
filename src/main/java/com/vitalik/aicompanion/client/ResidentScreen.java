package com.vitalik.aicompanion.client;

import com.vitalik.aicompanion.menu.ResidentMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public class ResidentScreen extends AbstractContainerScreen<ResidentMenu> {
    public ResidentScreen(ResidentMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 250;
        imageHeight = 190;
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos + 8;
        int y = topPos + 34;
        addButton(x, y, 0, "Йди за мною");
        addButton(x + 80, y, 1, "Чекай");
        addButton(x + 160, y, 2, "Деревина");
        addButton(x, y + 28, 3, "Камінь");
        addButton(x + 80, y + 28, 4, "Ферма");
        addButton(x + 160, y + 28, 5, "Хатина");
        addButton(x, y + 56, 6, "Самостійно");
        addButton(x + 80, y + 56, 7, "Жителі");
        addButton(x + 160, y + 56, 8, "Стан");
    }

    private void addButton(int x, int y, int id, String label) {
        addRenderableWidget(Button.builder(Component.literal(label), button -> {
            if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }).bounds(x, y, 76, 20).build());
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xEE20252B);
        graphics.fill(leftPos + 2, topPos + 2, leftPos + imageWidth - 2, topPos + imageHeight - 2, 0xFF3B414A);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, 8, 10, 0xFFFFFF, false);
        graphics.drawString(font, "Обери завдання для жителя", 8, 22, 0xE7D7A8, false);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
