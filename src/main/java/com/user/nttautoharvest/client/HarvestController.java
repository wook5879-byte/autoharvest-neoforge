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

    private static final double STILL_THRESHOLD_SQ = 0.05 * 0.05;
    private static final float YAW_DEADZONE_DEG = 6.0f;
    private static final float MAX_YAW_STEP_DEG = 16.0f;
    private static final int TARGET_LOCK_TICKS = 30;
    private static final int ROAM_LOCK_TICKS = 50;

    private State state = State.IDLE;
    private BlockPos currentTarget;
    private BlockPos roamTarget;
    private Vec3 lastPos = null;
    private int stillTicks = 0;
    private int targetLockTicks = 0;
    private int roamTicks = 0;
    private int pulseCooldown = 0;
    private int spamCooldown = 0;
    private int attackDownTicks = 0;
    private int spamTicks = 0;
    private int retreatTicks = 0;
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
            targetLockTicks = 0;
            roamTicks = 0;
            if (mc.player != null) {
                lastPos = getMover(mc.player).position();
                mc.player.displayClientMessage(Component.literal("[NTT AutoHarvest] 활성화 (탑승 유지)"), true);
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
            lastPos = null;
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
            stillTicks = 0;
            targetLockTicks = 0;
            attackDownTicks = 0;
            retreatTicks = 0;
            state = State.IDLE;
            lastPos = getMover(player).position();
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

        if (pulseCooldown > 0) pulseCooldown--;
        if (spamCooldown > 0) spamCooldown--;
        if (targetLockTicks > 0) targetLockTicks--;

        updateStillTicks(player);

        if (retreatTicks > 0 || WaterAvoidance.isPlayerOrMountInWater(player) || WaterAvoidance.isWaterAheadOrUnderfoot(player)) {
            releaseHarvestKeys(mc);
            if (currentTarget != null) {
                skippedNodes.put(currentTarget.immutable(), cfg.skipCooldownTicks);
                currentTarget = null;
            }
            targetLockTicks = 0;
            spamTicks = 0;
            attackDownTicks = 0;
            retreatFromWater(mc, player, level, cfg);
            state = State.ROAMING;
            return;
        }

        if (currentTarget != null) {
            if (!NodeScanner.isTargetBlock(level.getBlockState(currentTarget)) || isSkipped(currentTarget)) {
                releaseHarvestKeys(mc);
                currentTarget = null;
                targetLockTicks = 0;
                spamTicks = 0;
                attackDownTicks = 0;
                state = State.ROAMING;
            }
        }

        if (state != State.SPAMMING_LEFT) {
            if (currentTarget == null || targetLockTicks <= 0) {
                BlockPos found = NodeScanner.findNearestNode(mc, this);
                if (found != null && !found.equals(currentTarget)) {
                    currentTarget = found;
                    targetLockTicks = TARGET_LOCK_TICKS;
                } else if (found == null) {
                    currentTarget = null;
                }
            }
            state = currentTarget != null ? State.APPROACHING : State.ROAMING;
        }

        switch (state) {
            case IDLE -> {
            }
            case ROAMING -> tickRoam(mc, player, level, cfg);
            case APPROACHING -> tickApproach(mc, player, cfg);
            case SPAMMING_LEFT -> tickSpamLeft(mc, player, cfg);
        }
    }

    private Entity getMover(Player player) {
        return player.getVehicle() != null ? player.getVehicle() : player;
    }

    private void updateStillTicks(Player player) {
        Vec3 cur = getMover(player).position();
        if (lastPos != null) {
            double dx = cur.x - lastPos.x;
            double dz = cur.z - lastPos.z;
            if (dx * dx + dz * dz <= STILL_THRESHOLD_SQ) {
                stillTicks++;
            } else {
                stillTicks = 0;
            }
        }
        lastPos = cur;
    }

    private void tickRoam(Minecraft mc, Player player, Level level, HarvestConfig cfg) {
        releaseHarvestKeys(mc);
        if (roamTarget == null || roamTicks <= 0 || getMover(player).blockPosition().distSqr(roamTarget) < 4.0) {
            roamTarget = pickSafeRoamTarget(player, level, cfg);
            roamTicks = Math.max(ROAM_LOCK_TICKS, 100);
        }
        roamTicks--;
        steerToward(mc, player, Vec3.atCenterOf(roamTarget));
    }

    private BlockPos pickSafeRoamTarget(Player player, Level level, HarvestConfig cfg) {
        BlockPos origin = getMover(player).blockPosition();
        for (int attempt = 0; attempt < 16; attempt++) {
            double angle = player.getRandom().nextDouble() * Math.PI * 2.0;
            double dist = 5.0 + player.getRandom().nextDouble() * Math.max(3.0, cfg.roamRadius - 5.0);
            int tx = Mth.floor(origin.getX() + Math.cos(angle) * dist);
            int tz = Mth.floor(origin.getZ() + Math.sin(angle) * dist);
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
        double dist = getMover(player).position().distanceTo(center);

        if (dist <= cfg.approachDistance) {
            mc.options.keyUp.setDown(false);
            pulseRightClick(mc, player);
            spamTicks = 0;
            spamCooldown = 0;
            attackDownTicks = 0;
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

        if (attackDownTicks > 0) {
            attackDownTicks--;
            mc.options.keyAttack.setDown(true);
        } else if (spamCooldown <= 0) {
            spamCooldown = Math.max(1, cfg.clickIntervalTicks);
            pulseLeftClick(mc, player);
        } else {
            mc.options.keyAttack.setDown(false);
        }

        if (spamTicks >= cfg.maxHarvestTicks) {
            releaseHarvestKeys(mc);
            if (currentTarget != null) {
                skippedNodes.put(currentTarget.immutable(), cfg.skipCooldownTicks);
                currentTarget = null;
            }
            targetLockTicks = 0;
            spamTicks = 0;
            attackDownTicks = 0;
            state = State.ROAMING;
        }
    }

    private void pulseRightClick(Minecraft mc, Player player) {
        if (pulseCooldown > 0 || mc.gameMode == null || mc.level == null || currentTarget == null) return;
        pulseCooldown = ConfigManager.get().rightClickPulseCooldownTicks;

        Vec3 center = Vec3.atCenterOf(currentTarget);
        BlockHitResult hit = new BlockHitResult(center, Direction.UP, currentTarget, false);

        KeyMapping.click(mc.options.keyUse.getKey());
        if (player instanceof LocalPlayer localPlayer) {
            mc.gameMode.useItemOn(localPlayer, InteractionHand.MAIN_HAND, hit);
        } else {
            mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        }
    }

    private void pulseLeftClick(Minecraft mc, Player player) {
        attackDownTicks = 2;
        mc.options.keyAttack.setDown(true);
        KeyMapping.click(mc.options.keyAttack.getKey());
        player.swing(InteractionHand.MAIN_HAND);

        if (mc.gameMode != null && currentTarget != null) {
            mc.gameMode.continueDestroyBlock(currentTarget, Direction.UP);
        }
    }

    private void retreatFromWater(Minecraft mc, Player player, Level level, HarvestConfig cfg) {
        if (retreatTicks <= 0) {
            retreatTicks = 24;
            roamTarget = pickSafeRoamTarget(player, level, cfg);
            roamTicks = Math.max(ROAM_LOCK_TICKS, 90);
        }
        retreatTicks--;

        Entity mover = getMover(player);
        float awayYaw = Mth.wrapDegrees(player.getYRot() + 180.0f);
        float nextYaw = rotLerp(player.getYRot(), awayYaw, 35.0f);
        player.setYRot(nextYaw);
        mover.setYRot(nextYaw);

        mc.options.keyDown.setDown(false);
        mc.options.keyUp.setDown(true);
        mc.options.keyJump.setDown(false);
    }

    private void steerToward(Minecraft mc, Player player, Vec3 target) {
        lookYawWithDeadzone(player, target);
        mc.options.keyDown.setDown(false);
        mc.options.keyUp.setDown(true);

        Entity mover = getMover(player);
        mc.options.keyJump.setDown(mover.horizontalCollision);
    }

    private void lookYawWithDeadzone(Player player, Vec3 target) {
        Entity mover = getMover(player);
        Vec3 pos = mover.position();
        double dx = target.x - pos.x;
        double dz = target.z - pos.z;
        if (dx * dx + dz * dz < 1.0e-4) return;

        float targetYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        float diff = Mth.wrapDegrees(targetYaw - player.getYRot());
        if (Math.abs(diff) <= YAW_DEADZONE_DEG) {
            return;
        }

        float nextYaw = rotLerp(player.getYRot(), targetYaw, MAX_YAW_STEP_DEG);
        player.setYRot(nextYaw);
        mover.setYRot(nextYaw);
    }

    private float rotLerp(float current, float target, float maxStep) {
        float diff = Mth.wrapDegrees(target - current);
        if (diff > maxStep) diff = maxStep;
        if (diff < -maxStep) diff = -maxStep;
        return current + diff;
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
        stillTicks = 0;
        targetLockTicks = 0;
        attackDownTicks = 0;
        retreatTicks = 0;
        currentTarget = null;
        roamTarget = null;
        state = State.IDLE;
    }
}
