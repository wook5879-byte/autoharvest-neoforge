package com.user.nttautoharvest.client;

import com.user.nttautoharvest.config.ConfigManager;
import com.user.nttautoharvest.config.HarvestConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

public final class WaterAvoidance {
    private WaterAvoidance() {
    }

    public static boolean isWaterAt(Level level, BlockPos pos) {
        FluidState fluid = level.getFluidState(pos);
        return !fluid.isEmpty() && fluid.is(FluidTags.WATER);
    }

    public static boolean isPlayerOrMountInWater(Player player) {
        Level level = player.level();
        Entity vehicle = player.getVehicle();

        if (player.isInWater() || player.isInWaterOrBubble() || isWaterAt(level, player.blockPosition())) {
            return true;
        }
        if (vehicle != null) {
            if (vehicle.isInWater() || vehicle.isInWaterOrBubble() || isWaterAt(level, vehicle.blockPosition())) {
                return true;
            }
        }
        return false;
    }

    public static boolean isWaterAheadOrUnderfoot(Player player) {
        HarvestConfig cfg = ConfigManager.get();
        if (!cfg.avoidWater) {
            return false;
        }
        Level level = player.level();
        if (isPlayerOrMountInWater(player)) {
            return true;
        }

        Entity mover = player.getVehicle() != null ? player.getVehicle() : player;
        Vec3 pos = mover.position();
        Vec3 forward = player.getLookAngle();
        Vec3 horiz = new Vec3(forward.x, 0, forward.z);
        if (horiz.lengthSqr() < 1.0e-4) {
            horiz = new Vec3(0, 0, 1);
        } else {
            horiz = horiz.normalize();
        }

        BlockPos feet = mover.blockPosition();
        for (int d = 1; d <= cfg.waterLookDownBlocks; d++) {
            if (isWaterAt(level, feet.below(d))) {
                return true;
            }
        }

        for (int step = 1; step <= cfg.waterLookAheadBlocks; step++) {
            Vec3 check = pos.add(horiz.scale(step));
            BlockPos bPos = BlockPos.containing(check);
            if (isWaterAt(level, bPos) || isWaterAt(level, bPos.above())) {
                return true;
            }
            for (int d = 1; d <= cfg.waterLookDownBlocks; d++) {
                if (isWaterAt(level, bPos.below(d))) {
                    return true;
                }
            }
        }
        return false;
    }
}
