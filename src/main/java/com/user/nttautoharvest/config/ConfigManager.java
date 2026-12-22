package com.user.nttautoharvest.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.user.nttautoharvest.NttAutoHarvestMod;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

public final class ConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FMLPaths.CONFIGDIR.get().resolve("ntt_auto_harvest.json");

    private static HarvestConfig config = new HarvestConfig();

    private ConfigManager() {
    }

    public static HarvestConfig get() {
        return config;
    }

    public static void load() {
        try {
            if (Files.exists(CONFIG_PATH)) {
                String json = Files.readString(CONFIG_PATH, StandardCharsets.UTF_8);
                HarvestConfig loaded = GSON.fromJson(json, HarvestConfig.class);
                if (loaded != null) {
                    config = loaded;
                    sanitize();
                    return;
                }
            }
            sanitize();
            save();
        } catch (Exception e) {
            NttAutoHarvestMod.LOGGER.error("Failed to load ntt_auto_harvest.json, using defaults.", e);
            config = new HarvestConfig();
            sanitize();
        }
    }

    public static void save() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            String json = GSON.toJson(config);
            Files.writeString(CONFIG_PATH, json, StandardCharsets.UTF_8);
        } catch (IOException e) {
            NttAutoHarvestMod.LOGGER.error("Failed to save ntt_auto_harvest.json", e);
        }
    }

    private static void sanitize() {
        if (config.prefixes == null) config.prefixes = new ArrayList<>();
        if (config.exactBlocks == null) config.exactBlocks = new ArrayList<>();
        if (config.disabledBlocks == null) config.disabledBlocks = new ArrayList<>();
        config.scanRadius = Math.max(4, Math.min(48, config.scanRadius));
        config.roamRadius = Math.max(4, Math.min(32, config.roamRadius));
        config.approachDistance = Math.max(1.2, Math.min(5.0, config.approachDistance));
        config.rightClickPulseCooldownTicks = Math.max(3, Math.min(40, config.rightClickPulseCooldownTicks));
        config.clickIntervalTicks = Math.max(1, Math.min(20, config.clickIntervalTicks));
        config.maxHarvestTicks = Math.max(20, Math.min(1200, config.maxHarvestTicks));
        config.skipCooldownTicks = Math.max(10, Math.min(1200, config.skipCooldownTicks));
        config.waterLookAheadBlocks = Math.max(1, Math.min(6, config.waterLookAheadBlocks));
        config.waterLookDownBlocks = Math.max(1, Math.min(5, config.waterLookDownBlocks));
    }
}
