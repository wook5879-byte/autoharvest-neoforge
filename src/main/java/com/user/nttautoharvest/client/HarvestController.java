package com.user.nttautoharvest.client;

import com.user.nttautoharvest.config.ConfigManager;
import com.user.nttautoharvest.config.HarvestConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

public final class HarvestController {
    private static final HarvestController INSTANCE = new HarvestController();

    private enum State {
        IDLE,
        ROAMING,
        APPROACHING,
        OPENING_GUI,
        HOLDING
    }

    private State state = State.IDLE;
    private BlockPos currentTarget;
    private BlockPos roamTarget;
    private int roamTicks = 0;
    private int pulseCooldown = 0;
    private int holdTicks = 0;
    private boolean gaugeHoldActive = false;
    private boolean wasConnected = false;

    private final Map<BlockPos, Integer> skippedNodes = new HashMap<>();

    private HarvestController() {
    }

    public static HarvestController getInstance() {
        return INSTANCE;
    }

    public boolean isEnabled() {
        return ConfigManager.get().enabled;
    }

    public boolean isHarvestingSessionActive() {
        return state == State.OPENING_GUI || state == State.HOLDING;
    }

    public int getCurrentHoldTicks() {
        return holdTicks;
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
            state = State.ROAMING;
            if (mc.player != null) {
                mc.player.displayClientMessage(Component.literal("[NTT AutoHarvest] 활성화"), true);
            }
        }
    }

    public void reportGaugeHoldState(Minecraft mc, boolean down) {
        this.gaugeHoldActive = down;
        if (down && state == State.OPENING_GUI) {
            state = State.HOLDING;
        }
    }

    public void onGaugeScreenClosed(Minecraft mc) {
        releaseHarvestKeys(mc);
        gaugeHoldActive = false;
        holdTicks = 0;
        if (state == State.OPENING_GUI || state == State.HOLDING) {
            currentTarget = null;
            state = ConfigManager.get().enabled ? State.ROAMING : State.IDLE;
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
            releaseAllMovementAndActionKeys(mc);
            state = State.IDLE;
            return;
        }

        if (mc.screen != null && !(mc.screen instanceof HarvestGaugeScreen)) {
            releaseAllMovementAndActionKeys(mc);
            return;
        }

        if (pulseCooldown > 0) {
            pulseCooldown--;
        }

        if (WaterAvoidance.isPlayerOrMountInWater(player) || WaterAvoidance.isWaterAheadOrUnderfoot(player)) {
            releaseHarvestKeys(mc);
            if (currentTarget != null) {
                skippedNodes.put(currentTarget.immutable(), cfg.skipCooldownTicks);
                currentTarget = null;
            }
            retreatFromWater(mc, player);
            state = State.ROAMING;
            return;
        }

        if (currentTarget != null) {
            if (!NodeScanner.isTargetBlock(level.getBlockState(currentTarget)) || isSkipped(currentTarget)) {
                releaseHarvestKeys(mc);
                currentTarget = null;
                holdTicks = 0;
                state = State.ROAMING;
                if (mc.screen instanceof HarvestGaugeScreen) {
                    mc.setScreen(null);
                }
            }
        }

        if (currentTarget == null) {
            currentTarget = NodeScanner.findNearestNode(mc, this);
            if (currentTarget != null) {
                state = State.APPROACHING;
            } else {
                state = State.ROAMING;
            }
        }

        switch (state) {
            case IDLE -> releaseAllMovementAndActionKeys(mc);
            case ROAMING -> tickRoam(mc, player, cfg);
            case APPROACHING -> tickApproach(mc, player, cfg);
            case OPENING_GUI, HOLDING -> tickHarvestSession(mc, player, cfg);
        }
    }

    private void tickRoam(Minecraft mc, Player player, HarvestConfig cfg) {
        releaseHarvestKeys(mc);
        if (roamTarget == null || roamTicks <= 0 || player.blockPosition().distSqr(roamTarget) < 4.0) {
            double angle = player.getRandom().nextDouble() * Math.PI * 2.0;
            double dist = 4.0 + player.getRandom().nextDouble() * Math.max(2.0, cfg.roamRadius - 4.0);
            int tx = Mth.floor(player.getX() + Math.cos(angle) * dist);
            int tz = Mth.floor(player.getZ() + Math.sin(angle) * dist);
            roamTarget = new BlockPos(tx, player.blockPosition().getY(), tz);
            roamTicks = 100;
        }
        roamTicks--;
        steerToward(mc, player, Vec3.atCenterOf(roamTarget));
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
            holdTicks = 0;
            state = State.OPENING_GUI;
            if (!(mc.screen instanceof HarvestGaugeScreen)) {
                mc.setScreen(new HarvestGaugeScreen());
            }
        } else {
            steerToward(mc, player, center);
        }
    }

    private void tickHarvestSession(Minecraft mc, Player player, HarvestConfig cfg) {
        mc.options.keyUp.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keyDown.setDown(false);

        if (currentTarget != null) {
            lookAt(player, Vec3.atCenterOf(currentTarget));
        }

        if (!(mc.screen instanceof HarvestGaugeScreen)) {
            mc.setScreen(new HarvestGaugeScreen());
        }

        if (gaugeHoldActive) {
            holdTicks++;
            applyHoldKey(mc, cfg, true);
            if (holdTicks >= cfg.maxHoldTicks) {
                releaseHarvestKeys(mc);
                if (currentTarget != null) {
                    skippedNodes.put(currentTarget.immutable(), cfg.skipCooldownTicks);
                    currentTarget = null;
                }
                holdTicks = 0;
                gaugeHoldActive = false;
                state = State.ROAMING;
                mc.setScreen(null);
            }
        } else {
            applyHoldKey(mc, cfg, false);
        }
    }

    private void pulseRightClick(Minecraft mc, Player player) {
        if (pulseCooldown > 0 || mc.gameMode == null) return;
        pulseCooldown = ConfigManager.get().rightClickPulseCooldownTicks;
        mc.options.keyUse.setDown(true);
        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        mc.options.keyUse.setDown(false);
    }

    private void applyHoldKey(Minecraft mc, HarvestConfig cfg, boolean down) {
        if (cfg.holdKeyMode == HarvestConfig.HoldKeyMode.ATTACK) {
            mc.options.keyAttack.setDown(down);
            mc.options.keyJump.setDown(false);
        } else {
            mc.options.keyJump.setDown(down);
            mc.options.keyAttack.setDown(false);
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
        Vec3 eye = player.getEyePosition(1.0f);
        double dx = target.x - eye.x;
        double dy = target.y - eye.y;
        double dz = target.z - eye.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);

        float targetYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        float targetPitch = (float) (-(Mth.atan2(dy, horiz) * (180.0 / Math.PI)));

        player.setYRot(rotLerp(player.getYRot(), targetYaw, 24.0f));
        player.setXRot(rotLerp(player.getXRot(), targetPitch, 24.0f));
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
        Iterator> it = skippedNodes.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Integer> entry = it.next();
            int next = entry.getValue() - 1;
            if (next <= 0) {
                it.remove();
            } else {
                entry.setValue(next);
            }
        }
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
        gaugeHoldActive = false;
        holdTicks = 0;
        currentTarget = null;
        roamTarget = null;
        state = State.IDLE;
    }
}
