package com.user.nttautoharvest.client;

import com.user.nttautoharvest.config.ConfigManager;
import com.user.nttautoharvest.config.HarvestConfig;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

public final class HarvestController {
    private static final HarvestController INSTANCE = new HarvestController();

    private enum State {
        IDLE,
        ROAMING,
        APPROACHING,
        SPAMMING_LEFT
    }

    private State state = State.IDLE;
    private BlockPos currentTarget;
    private BlockPos roamTarget;
    private int roamTicks = 0;
    private int pulseCooldown = 0;
    private int spamCooldown = 0;
    private int spamTicks = 0;
    private boolean wasConnected = false;
    private boolean wasEnabled = false;
    private boolean wasBlockedByScreen = false;

    private final Map<BlockPos, Integer> skippedNodes = new HashMap<>();

    private HarvestController() {
    }

    public static HarvestController getInstance() {
        return INSTANCE;
    }

    public void toggleEnabled(Minecraft mc) {
        setEnabled(mc, !ConfigManager.get().enabled);
    }

    public void setEnabled(Minecraft mc, boolean enabled) {
        HarvestConfig cfg = ConfigManager.get();
        cfg.enabled = enabled;
        ConfigManager.save();

        if (!enabled) {
            emergencyRelease(mc);
            if (mc.player != null) {
                mc.player.displayClientMessage(Component.literal("[NTT AutoHarvest] 비활성화"), true);
            }
        } else {
            wasEnabled = true;
            state = State.ROAMING;
            if (mc.player != null) {
                mc.player.displayClientMessage(Component.literal("[NTT AutoHarvest] 활성화"), true);
            }
        }
    }

    public void tick(Minecraft mc) {
        Level level = mc.level;
        Player player = mc.player;

        boolean connected = level != null && player != null && player.isAlive();
        if (!connected) {
            if (wasConnected) {
                emergencyRelease(mc);
            }
            wasConnected = false;
            return;
        }
        wasConnected = true;

        tickSkippedMap();

        HarvestConfig cfg = ConfigManager.get();
        if (!cfg.enabled) {
            if (wasEnabled) {
                releaseAllMovementAndActionKeys(mc);
                wasEnabled = false;
            }
            currentTarget = null;
            roamTarget = null;
            spamTicks = 0;
            state = State.IDLE;
            return;
        }
        wasEnabled = true;

        if (mc.screen != null) {
            if (!wasBlockedByScreen) {
                releaseAllMovementAndActionKeys(mc);
                wasBlockedByScreen = true;
            }
            return;
        }
        wasBlockedByScreen = false;

        if (pulseCooldown > 0) {
            pulseCooldown--;
        }
        if (spamCooldown > 0) {
            spamCooldown--;
        }

        if (WaterAvoidance.isPlayerOrMountInWater(player) || WaterAvoidance.isWaterAheadOrUnderfoot(player)) {
            releaseHarvestKeys(mc);
            if (currentTarget != null) {
                skippedNodes.put(currentTarget.immutable(), cfg.skipCooldownTicks);
                currentTarget = null;
            }
            spamTicks = 0;
            retreatFromWater(mc, player);
            state = State.ROAMING;
            return;
        }

        if (currentTarget != null) {
            if (!NodeScanner.isTargetBlock(level.getBlockState(currentTarget)) || isSkipped(currentTarget)) {
                releaseHarvestKeys(mc);
                currentTarget = null;
                spamTicks = 0;
                state = State.ROAMING;
            }
        }

        if (currentTarget == null) {
            currentTarget = NodeScanner.findNearestNode(mc, this);
            state = currentTarget != null ? State.APPROACHING : State.ROAMING;
        }

        switch (state) {
            case IDLE -> {
                // 비활성화 구간은 위에서 처리
            }
            case ROAMING -> tickRoam(mc, player, level, cfg);
            case APPROACHING -> tickApproach(mc, player, cfg);
            case SPAMMING_LEFT -> tickSpamLeft(mc, player, cfg);
        }
    }

    private void tickRoam(Minecraft mc, Player player, Level level, HarvestConfig cfg) {
        releaseHarvestKeys(mc);
        if (roamTarget == null || roamTicks <= 0 || player.blockPosition().distSqr(roamTarget) < 4.0) {
            roamTarget = pickSafeRoamTarget(player, level, cfg);
            roamTicks = 100;
        }
        roamTicks--;
        steerToward(mc, player, Vec3.atCenterOf(roamTarget));
    }

    private BlockPos pickSafeRoamTarget(Player player, Level level, HarvestConfig cfg) {
        BlockPos origin = player.blockPosition();
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = player.getRandom().nextDouble() * Math.PI * 2.0;
            double dist = 4.0 + player.getRandom().nextDouble() * Math.max(2.0, cfg.roamRadius - 4.0);
            int tx = Mth.floor(player.getX() + Math.cos(angle) * dist);
            int tz = Mth.floor(player.getZ() + Math.sin(angle) * dist);
            BlockPos candidate = new BlockPos(tx, origin.getY(), tz);

            if (cfg.avoidWater && isWaterColumn(level, candidate, cfg.waterLookDownBlocks)) {
                continue;
            }
            return candidate;
        }
        return origin;
    }

    private boolean isWaterColumn(Level level, BlockPos pos, int downBlocks) {
        if (WaterAvoidance.isWaterAt(level, pos) || WaterAvoidance.isWaterAt(level, pos.above())) {
            return true;
        }
        for (int d = 1; d <= downBlocks; d++) {
            if (WaterAvoidance.isWaterAt(level, pos.below(d))) {
                return true;
            }
        }
        return false;
    }

    private void tickApproach(Minecraft mc, Player player, HarvestConfig cfg) {
        releaseHarvestKeys(mc);
        if (currentTarget == null) {
            state = State.ROAMING;
            return;
        }
        Vec3 center = Vec3.atCenterOf(currentTarget);
        double dist = player.position().distanceTo(center);
        lookAt(player, center);

        if (dist <= cfg.approachDistance) {
            mc.options.keyUp.setDown(false);
            pulseRightClick(mc, player);
            spamTicks = 0;
            spamCooldown = 0;
            state = State.SPAMMING_LEFT;
        } else {
            steerToward(mc, player, center);
        }
    }

    private void tickSpamLeft(Minecraft mc, Player player, HarvestConfig cfg) {
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.options.keyUse.setDown(false);

        spamTicks++;
        if (spamCooldown <= 0) {
            spamCooldown = cfg.clickIntervalTicks;
            pulseLeftClick(mc);
        } else {
            mc.options.keyAttack.setDown(false);
        }

        if (spamTicks >= cfg.maxHarvestTicks) {
            releaseHarvestKeys(mc);
            if (currentTarget != null) {
                skippedNodes.put(currentTarget.immutable(), cfg.skipCooldownTicks);
                currentTarget = null;
            }
            spamTicks = 0;
            state = State.ROAMING;
        }
    }

    private void pulseRightClick(Minecraft mc, Player player) {
        if (pulseCooldown > 0 || mc.gameMode == null || mc.level == null || currentTarget == null) return;
        pulseCooldown = ConfigManager.get().rightClickPulseCooldownTicks;

        Vec3 center = Vec3.atCenterOf(currentTarget);
        BlockHitResult hit = new BlockHitResult(center, Direction.UP, currentTarget, false);

        mc.options.keyUse.setDown(true);
        if (player instanceof LocalPlayer localPlayer) {
            mc.gameMode.useItemOn(localPlayer, InteractionHand.MAIN_HAND, hit);
        } else {
            mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        }
        mc.options.keyUse.setDown(false);
    }

    private void pulseLeftClick(Minecraft mc) {
        if (mc.player == null) return;

        KeyMapping.click(mc.options.keyAttack.getKey());
        mc.options.keyAttack.setDown(true);
        mc.player.swing(InteractionHand.MAIN_HAND);

        if (mc.gameMode != null && currentTarget != null) {
            mc.gameMode.continueDestroyBlock(currentTarget, Direction.UP);
        }
    }

    private void retreatFromWater(Minecraft mc, Player player) {
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(true);
        mc.options.keyJump.setDown(true);
        Entity vehicle = player.getVehicle();
        if (vehicle != null) {
            vehicle.setDeltaMovement(vehicle.getDeltaMovement().add(0, 0.04, 0));
        }
        roamTarget = null;
        roamTicks = 0;
    }

    private void steerToward(Minecraft mc, Player player, Vec3 target) {
        lookAt(player, target);
        mc.options.keyDown.setDown(false);
        mc.options.keyUp.setDown(true);

        boolean blockedHoriz = player.horizontalCollision;
        mc.options.keyJump.setDown(blockedHoriz);
    }

    private void lookAt(Player player, Vec3 target) {
        // 자동 시점 회전 비활성화(화면 흔들림 및 탑승물 시점 충돌 방지)
    }

    public boolean isSkipped(BlockPos pos) {
        return skippedNodes.containsKey(pos);
    }

    private void tickSkippedMap() {
        skippedNodes.replaceAll((pos, ticks) -> ticks - 1);
        skippedNodes.entrySet().removeIf(entry -> entry.getValue() <= 0);
    }

    private void releaseHarvestKeys(Minecraft mc) {
        mc.options.keyUse.setDown(false);
        mc.options.keyAttack.setDown(false);
        mc.options.keyJump.setDown(false);
    }

    private void releaseAllMovementAndActionKeys(Minecraft mc) {
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.options.keyAttack.setDown(false);
        mc.options.keyUse.setDown(false);
    }

    public void emergencyRelease(Minecraft mc) {
        releaseAllMovementAndActionKeys(mc);
        wasEnabled = false;
        wasBlockedByScreen = false;
        spamTicks = 0;
        currentTarget = null;
        roamTarget = null;
        state = State.IDLE;
    }
}
