package com.user.nttautoharvest;

import com.mojang.logging.LogUtils;
import com.user.nttautoharvest.client.HarvestConfigScreen;
import com.user.nttautoharvest.client.HarvestController;
import com.user.nttautoharvest.client.KeyBindings;
import com.user.nttautoharvest.config.ConfigManager;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(value = NttAutoHarvestMod.MOD_ID, dist = Dist.CLIENT)
public class NttAutoHarvestMod {
    public static final String MOD_ID = "nttautoharvest";
    public static final Logger LOGGER = LogUtils.getLogger();

    public NttAutoHarvestMod(IEventBus modEventBus, ModContainer modContainer) {
        ConfigManager.load();

        modEventBus.addListener(this::onClientSetup);
        modEventBus.addListener(this::onRegisterKeyMappings);

        modContainer.registerExtensionPoint(
                IConfigScreenFactory.class,
                (container, parent) -> new HarvestConfigScreen(parent)
        );

        NeoForge.EVENT_BUS.addListener(this::onClientTickPost);
    }

    private void onClientSetup(final FMLClientSetupEvent event) {
        LOGGER.info("NTT AutoHarvest client initialized.");
    }

    private void onRegisterKeyMappings(final RegisterKeyMappingsEvent event) {
        KeyBindings.register(event);
    }

    private void onClientTickPost(final ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        KeyBindings.handleKeyInputs(mc);
        HarvestController.getInstance().tick(mc);
    }
}
