package com.user.nttautoharvest.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.user.nttautoharvest.config.ConfigManager;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

public final class KeyBindings {
    public static final KeyMapping TOGGLE_HARVEST = new KeyMapping(
            "key.nttautoharvest.toggle",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_G,
            "key.categories.nttautoharvest"
    );

    public static final KeyMapping OPEN_GUI = new KeyMapping(
            "key.nttautoharvest.open_gui",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_O,
            "key.categories.nttautoharvest"
    );

    public static final KeyMapping ADD_LOOKING_AT = new KeyMapping(
            "key.nttautoharvest.add_looking_at",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_H,
            "key.categories.nttautoharvest"
    );

    private KeyBindings() {
    }

    public static void register(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE_HARVEST);
        event.register(OPEN_GUI);
        event.register(ADD_LOOKING_AT);
    }

    public static void handleKeyInputs(Minecraft mc) {
        if (mc.player == null) {
            return;
        }
        while (TOGGLE_HARVEST.consumeClick()) {
            HarvestController ctrl = HarvestController.getInstance();
            ctrl.toggleEnabled(mc);
        }
        while (OPEN_GUI.consumeClick()) {
            if (mc.screen == null) {
                mc.setScreen(new HarvestConfigScreen(null));
            }
        }
        while (ADD_LOOKING_AT.consumeClick()) {
            HarvestConfigScreen.addLookingAtBlock(mc);
            mc.player.displayClientMessage(Component.literal("[NTT AutoHarvest] 시선 대상 추가 시도 완료"), true);
        }
    }
}
