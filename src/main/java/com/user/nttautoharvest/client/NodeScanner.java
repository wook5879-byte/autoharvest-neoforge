package com.user.nttautoharvest.client;

import com.user.nttautoharvest.config.ConfigManager;
import com.user.nttautoharvest.config.HarvestConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class NodeScanner {
    private NodeScanner() {
    }

    public static boolean isTargetBlock(BlockState state) {
        if (state == null || state.isAir()) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (id == null) {
            return false;
        }
        String idStr = id.toString();
        HarvestConfig cfg = ConfigManager.get();

        if (cfg.disabledBlocks.contains(idStr)) {
            return false;
        }
        if (cfg.exactBlocks.contains(idStr)) {
            return true;
        }
        for (String prefix : cfg.prefixes) {
            if (prefix != null && !prefix.isBlank() && idStr.startsWith(prefix.trim())) {
                return true;
            }
        }
        return false;
    }

    public static List<String> getKnownTargetIds(Minecraft mc) {
        Set<String> set = new LinkedHashSet<>();
        HarvestConfig cfg = ConfigManager.get();
        set.addAll(cfg.exactBlocks);

        if (mc.level != null && mc.player != null) {
            BlockPos origin = mc.player.blockPosition();
            int r = Math.min(cfg.scanRadius, 24);
            for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -r, -r), origin.offset(r, r, r))) {
                BlockState state = mc.level.getBlockState(pos);
                if (isTargetBlock(state)) {
                    ResourceLocation key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
                    if (key != null) {
                        set.add(key.toString());
                    }
                }
            }
        }
        return new ArrayList<>(set);
    }

    public static BlockPos findNearestNode(Minecraft mc, HarvestController controller) {
        Level level = mc.level;
        if (level == null || mc.player == null) {
            return null;
        }
        HarvestConfig cfg = ConfigManager.get();
        BlockPos origin = mc.player.blockPosition();
        Vec3 playerPos = mc.player.position();
        int r = cfg.scanRadius;

        BlockPos best = null;
        double bestDistSq = Double.MAX_VALUE;

        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -r, -r), origin.offset(r, r, r))) {
            if (controller.isSkipped(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!isTargetBlock(state)) {
                continue;
            }
            if (cfg.avoidWater && WaterAvoidance.isWaterAt(level, pos)) {
                continue;
            }
            double distSq = playerPos.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                best = pos.immutable();
            }
        }
        return best;
    }

    public static ResourceLocation raycastTargetBlockId(Minecraft mc, double maxDistance) {
        if (mc.level == null || mc.player == null) {
            return null;
        }
        Vec3 eye = mc.player.getEyePosition(1.0f);
        Vec3 look = mc.player.getViewVector(1.0f);
        double step = 0.25;
        int steps = (int) (maxDistance / step);

        for (int i = 1; i <= steps; i++) {
            Vec3 point = eye.add(look.scale(i * step));
            BlockPos pos = BlockPos.containing(point);
            BlockState state = mc.level.getBlockState(pos);
            if (!state.isAir()) {
                return BuiltInRegistries.BLOCK.getKey(state.getBlock());
            }
        }
        return null;
    }

    public static List<BlockPos> sortByDistance(Vec3 origin, List<BlockPos> list) {
        list.sort(Comparator.comparingDouble(p -> origin.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)));
        return list;
    }
}
