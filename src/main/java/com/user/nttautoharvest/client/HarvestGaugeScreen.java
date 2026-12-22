package com.user.nttautoharvest.client;

import com.user.nttautoharvest.config.ConfigManager;
import com.user.nttautoharvest.config.HarvestConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class HarvestGaugeScreen extends Screen {
    private boolean holdingHarvestKey = false;

    public HarvestGaugeScreen() {
        super(Component.literal("NTT AutoHarvest - 채집 진행"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        Minecraft mc = Minecraft.getInstance();
        HarvestController ctrl = HarvestController.getInstance();

        if (!ctrl.isEnabled() || !ctrl.isHarvestingSessionActive() || mc.player == null) {
            onClose();
            return;
        }

        HarvestConfig cfg = ConfigManager.get();
        boolean keyDown = isHoldInputDown(mc, cfg);
        holdingHarvestKey = keyDown;
        ctrl.reportGaugeHoldState(mc, keyDown);
    }

    private boolean isHoldInputDown(Minecraft mc, HarvestConfig cfg) {
        long window = mc.getWindow().getWindow();
        if (cfg.holdKeyMode == HarvestConfig.HoldKeyMode.ATTACK) {
            return mc.options.keyAttack.isDown()
                    || org.lwjgl.glfw.GLFW.glfwGetMouseButton(window, org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
        }
        return mc.options.keyJump.isDown()
                || org.lwjgl.glfw.GLFW.glfwGetKey(window, org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        HarvestConfig cfg = ConfigManager.get();
        if (cfg.holdKeyMode == HarvestConfig.HoldKeyMode.ATTACK && button == 0) {
            holdingHarvestKey = true;
            HarvestController.getInstance().reportGaugeHoldState(Minecraft.getInstance(), true);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        HarvestConfig cfg = ConfigManager.get();
        if (cfg.holdKeyMode == HarvestConfig.HoldKeyMode.ATTACK && button == 0) {
            holdingHarvestKey = false;
            HarvestController.getInstance().reportGaugeHoldState(Minecraft.getInstance(), false);
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        HarvestController ctrl = HarvestController.getInstance();
        HarvestConfig cfg = ConfigManager.get();

        int w = this.width;
        int h = this.height;
        int boxW = 240;
        int boxH = 68;
        int x = (w - boxW) / 2;
        int y = h - boxH - 36;

        graphics.fill(x, y, x + boxW, y + boxH, 0xCC111418);
        graphics.renderOutline(x, y, boxW, boxH, 0xFF4BA3E3);

        graphics.drawCenteredString(this.font, Component.literal("채집 게이지 대기/진행 중"), w / 2, y + 8, 0xFFFFFF);

        String holdLabel = cfg.holdKeyMode == HarvestConfig.HoldKeyMode.ATTACK ? "좌클릭(공격)" : "스페이스(점프)";
        String status = holdingHarvestKey ? "홀드 중 (" + holdLabel + ")" : holdLabel + " 를 눌러 게이지 진행";
        graphics.drawCenteredString(this.font, Component.literal(status), w / 2, y + 22, holdingHarvestKey ? 0x66FF99 : 0xDDDDDD);

        int barX = x + 14;
        int barY = y + 38;
        int barW = boxW - 28;
        int barH = 12;
        graphics.fill(barX, barY, barX + barW, barY + barH, 0xFF2B303A);

        float ratio = Math.min(1.0f, (float) ctrl.getCurrentHoldTicks() / Math.max(1, cfg.maxHoldTicks));
        int fillW = Math.round(barW * ratio);
        graphics.fill(barX, barY, barX + fillW, barY + barH, 0xFF3CC878);
        graphics.renderOutline(barX, barY, barW, barH, 0xFF8892A0);

        graphics.drawCenteredString(this.font, Component.literal("ESC: 중단 / O: 설정"), w / 2, y + 54, 0xA0A8B8);
    }

    @Override
    public void onClose() {
        holdingHarvestKey = false;
        HarvestController.getInstance().onGaugeScreenClosed(Minecraft.getInstance());
        super.onClose();
    }
}
