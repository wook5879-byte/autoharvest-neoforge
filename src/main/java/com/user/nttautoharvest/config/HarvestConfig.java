package com.user.nttautoharvest.config;

import java.util.ArrayList;
import java.util.List;

public class HarvestConfig {
    public boolean enabled = false;
    public int scanRadius = 16;
    public int roamRadius = 12;
    public double approachDistance = 2.4;

    public List<String> prefixes = new ArrayList<>(List.of("kubejs:herbnode_"));
    public List<String> exactBlocks = new ArrayList<>();
    public List<String> disabledBlocks = new ArrayList<>();

    public HoldKeyMode holdKeyMode = HoldKeyMode.JUMP;
    public int rightClickPulseCooldownTicks = 6;
    public int maxHoldTicks = 200;
    public int skipCooldownTicks = 100;

    public boolean avoidWater = true;
    public int waterLookAheadBlocks = 3;
    public int waterLookDownBlocks = 2;

    public enum HoldKeyMode {
        JUMP,
        ATTACK
    }
}
