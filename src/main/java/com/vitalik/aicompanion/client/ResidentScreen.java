package com.vitalik.aicompanion.client;

import com.vitalik.aicompanion.menu.ResidentMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public class ResidentScreen extends AbstractContainerScreen<ResidentMenu> {
    private boolean buildMenu = false;
    private int managementPage = 0;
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
        if (managementPage == 1) {
            addButton(x, y, 12, "Місто тут");
            addButton(x + 80, y, 13, "Зняти місто");
            addButton(x + 80, y + 56, -2, "Назад");
        } else if (managementPage == 2) {
            addButton(x, y, 14, "Деревина");
            addButton(x + 80, y, 15, "Камінь");
            addButton(x + 160, y, 16, "Вугілля");
            addButton(x, y + 28, 17, "Залізо");
            addButton(x + 80, y + 28, 18, "Мідь");
            addButton(x + 160, y + 28, 19, "Золото");
            addButton(x, y + 56, 20, "Редстоун");
            addButton(x + 80, y + 56, 21, "Алмази");
            addButton(x + 160, y + 56, -2, "Назад");
        } else if (buildMenu) {
            addButton(x, y, 9, "Хатина");
            addButton(x + 80, y, 10, "Ферма");
            addButton(x + 160, y, 11, "Склад");
            addButton(x + 80, y + 56, -2, "Назад");
        } else {
            addButton(x, y, 0, "Йди за мною");
            addButton(x + 80, y, 1, "Чекай");
            addButton(x + 160, y, 2, "Деревина");
            addButton(x, y + 28, 3, "Камінь");
            addButton(x + 80, y + 28, 4, "Ферма");
            addButton(x + 160, y + 28, -1, "Будувати");
            addButton(x, y + 56, 6, "Самостійно");
            addButton(x + 80, y + 56, 7, "Жителі");
            addButton(x + 160, y + 56, 8, "Стан");
            addButton(x, y + 84, -3, "Місто");
            addButton(x + 80, y + 84, -4, "Ресурси");
        }
    }

    private void addButton(int x, int y, int id, String label) {
        addRenderableWidget(Button.builder(Component.literal(label), button -> {
            if (id == -1) { buildMenu = true; managementPage = 0; rebuildWidgets(); return; }
            if (id == -2) { buildMenu = false; managementPage = 0; rebuildWidgets(); return; }
            if (id == -3) { managementPage = 1; buildMenu = false; rebuildWidgets(); return; }
            if (id == -4) { managementPage = 2; buildMenu = false; rebuildWidgets(); return; }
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
        if (managementPage == 1) {
            graphics.drawString(font, "МІСТО: центр у твоїй позиції", 8, 22, 0xE7D7A8, false);
            graphics.drawString(font, "Робоча зона: 24 блоки", 8, 112, 0xFFFFFF, false);
        } else if (managementPage == 2) {
            graphics.drawString(font, "ОБЕРИ РЕСУРС ДЛЯ ВИДОБУТКУ", 8, 22, 0xE7D7A8, false);
            graphics.drawString(font, "Руда потребує кирку", 8, 112, 0xFFFFFF, false);
        } else if (buildMenu) {
            graphics.drawString(font, "ВИБІР СПОРУДИ", 8, 22, 0xE7D7A8, false);
            graphics.drawString(font, "Хатина: 20 блоків", 8, 112, 0xFFFFFF, false);
            graphics.drawString(font, "Ферма: насіння + грядки", 8, 124, 0xFFFFFF, false);
            graphics.drawString(font, "Склад: 20 блоків", 8, 136, 0xFFFFFF, false);
        } else {
            graphics.drawString(font, "Обери завдання для жителя", 8, 22, 0xE7D7A8, false);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
