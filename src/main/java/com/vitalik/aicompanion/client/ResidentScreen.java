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
        int y = topPos + 30;
        addButton(x, y, 0, "Йди за мною");
        addButton(x + 118, y, 1, "Чекай тут");
        addButton(x, y + 28, 2, "Добувати дерево");
        addButton(x + 118, y + 28, 3, "Працювати на фермі");
        addButton(x, y + 56, 4, "Будувати хатину");
        addButton(x + 118, y + 56, 5, "Самостійно");
        addButton(x, y + 84, 6, "Усі жителі");
        addButton(x + 118, y + 84, 7, "Стан жителя");
    }

    private void addButton(int x, int y, int id, String label) {
        addRenderableWidget(Button.builder(Component.literal(label), button -> {
            if (minecraft != null && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
            }
        }).bounds(x, y, 110, 20).build());
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xEE20252B);
        graphics.fill(leftPos + 2, topPos + 2, leftPos + imageWidth - 2, topPos + imageHeight - 2, 0xFF3B414A);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, 8, 10, 0xFFFFFF, false);
        if (menu.getResident() != null) {
            graphics.drawString(font, menu.getResident().getResidentName() + " • " + menu.getResident().getProfession(),
                8, 22, 0xE7D7A8, false);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
