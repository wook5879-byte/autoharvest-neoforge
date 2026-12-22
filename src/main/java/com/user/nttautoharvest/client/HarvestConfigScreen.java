package com.user.nttautoharvest.client;

import com.user.nttautoharvest.config.ConfigManager;
import com.user.nttautoharvest.config.HarvestConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

public class HarvestConfigScreen extends Screen {
    private final Screen parent;
    private EditBox searchBox;
    private EditBox addBlockBox;
    private int scrollOffset = 0;
    private List<String> filteredIds = new ArrayList<>();
    private String lastMessage = "";

    public HarvestConfigScreen(Screen parent) {
        super(Component.literal("NTT AutoHarvest 설정"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int panelX = this.width / 2 - 190;
        int panelY = 24;
        int listW = 245;
        int listH = this.height - 84;

        searchBox = new EditBox(this.font, panelX + 6, panelY + 6, listW - 12, 18, Component.literal("Search"));
        searchBox.setHint(Component.literal("Search block ID..."));
        searchBox.setResponder(s -> {
            scrollOffset = 0;
            refreshList();
        });
        addRenderableWidget(searchBox);

        int toolsX = panelX + listW + 10;
        int toolsW = 125;
        int btnY = panelY + 6;
        int step = 24;

        addBlockBox = new EditBox(this.font, toolsX, btnY, toolsW, 18, Component.literal("Block ID"));
        addBlockBox.setHint(Component.literal("mod:block_id"));
        addRenderableWidget(addBlockBox);
        btnY += step;

        addRenderableWidget(Button.builder(Component.literal("Add Block"), b -> {
            String raw = addBlockBox.getValue().trim();
            if (!raw.isEmpty()) {
                addExactBlock(raw);
                addBlockBox.setValue("");
            }
        }).bounds(toolsX, btnY, toolsW, 20).build());
        btnY += step;

        addRenderableWidget(Button.builder(Component.literal("Add Block in hand"), b -> addHeldBlock()).bounds(toolsX, btnY, toolsW, 20).build());
        btnY += step;

        addRenderableWidget(Button.builder(Component.literal("Add Looking at"), b -> addLookingAtBlock(Minecraft.getInstance())).bounds(toolsX, btnY, toolsW, 20).build());
        btnY += step;

        HarvestConfig cfg = ConfigManager.get();
        addRenderableWidget(Button.builder(Component.literal("Distance: " + cfg.scanRadius), b -> {
            cfg.scanRadius = cfg.scanRadius >= 32 ? 8 : cfg.scanRadius + 4;
            b.setMessage(Component.literal("Distance: " + cfg.scanRadius));
            ConfigManager.save();
        }).bounds(toolsX, btnY, toolsW, 20).build());
        btnY += step;

        addRenderableWidget(Button.builder(Component.literal("Spam: " + cfg.clickIntervalTicks + "t"), b -> {
            cfg.clickIntervalTicks = cfg.clickIntervalTicks >= 6 ? 1 : cfg.clickIntervalTicks + 1;
            b.setMessage(Component.literal("Spam: " + cfg.clickIntervalTicks + "t"));
            ConfigManager.save();
        }).bounds(toolsX, btnY, toolsW, 20).build());
        btnY += step;

        addRenderableWidget(Button.builder(Component.literal(cfg.enabled ? "Auto: ON" : "Auto: OFF"), b -> {
            HarvestController.getInstance().setEnabled(Minecraft.getInstance(), !cfg.enabled);
            b.setMessage(Component.literal(cfg.enabled ? "Auto: ON" : "Auto: OFF"));
        }).bounds(toolsX, btnY, toolsW, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(toolsX, panelY + listH - 20, toolsW, 20).build());

        refreshList();
    }

    private void refreshList() {
        String query = searchBox == null ? "" : searchBox.getValue().trim().toLowerCase();
        List<String> all = NodeScanner.getKnownTargetIds(Minecraft.getInstance());
        filteredIds = new ArrayList<>();
        for (String id : all) {
            if (query.isEmpty() || id.toLowerCase().contains(query)) {
                filteredIds.add(id);
            }
        }
    }

    private void addExactBlock(String id) {
        HarvestConfig cfg = ConfigManager.get();
        if (!cfg.exactBlocks.contains(id)) {
            cfg.exactBlocks.add(id);
        }
        cfg.disabledBlocks.remove(id);
        ConfigManager.save();
        lastMessage = "추가됨: " + id;
        refreshList();
    }

    private void addHeldBlock() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        ItemStack stack = mc.player.getMainHandItem();
        if (stack.getItem() instanceof BlockItem blockItem) {
            ResourceLocation key = BuiltInRegistries.BLOCK.getKey(blockItem.getBlock());
            if (key != null) {
                addExactBlock(key.toString());
                return;
            }
        }
        lastMessage = "손에 블록 아이템이 없습니다.";
    }

    public static void addLookingAtBlock(Minecraft mc) {
        ResourceLocation id = NodeScanner.raycastTargetBlockId(mc, 12.0);
        if (id != null) {
            HarvestConfig cfg = ConfigManager.get();
            String s = id.toString();
            if (!cfg.exactBlocks.contains(s)) {
                cfg.exactBlocks.add(s);
            }
            cfg.disabledBlocks.remove(s);
            ConfigManager.save();
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        int panelX = this.width / 2 - 190;
        int panelY = 24;
        int listW = 245;
        int listTop = panelY + 30;
        int rowH = 22;
        int visibleRows = Math.max(1, (this.height - 84 - 36) / rowH);

        if (mouseX >= panelX + 6 && mouseX <= panelX + listW - 6 && mouseY >= listTop && mouseY <= listTop + visibleRows * rowH) {
            int idx = scrollOffset + (int) ((mouseY - listTop) / rowH);
            if (idx >= 0 && idx < filteredIds.size()) {
                String id = filteredIds.get(idx);
                HarvestConfig cfg = ConfigManager.get();
                if (cfg.disabledBlocks.contains(id)) {
                    cfg.disabledBlocks.remove(id);
                } else {
                    cfg.disabledBlocks.add(id);
                }
                ConfigManager.save();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int maxScroll = Math.max(0, filteredIds.size() - 8);
        scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset - (int) scrollY));
        return true;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // 바닐라/모드팩의 배경 블러(super.render)를 피하기 위해 직접 그립니다.
        graphics.fill(0, 0, this.width, this.height, 0x7A0B0E14);

        int panelX = this.width / 2 - 190;
        int panelY = 24;
        int listW = 245;
        int listH = this.height - 84;
        int toolsX = panelX + listW + 10;
        int toolsW = 125;

        graphics.fill(panelX, panelY, panelX + listW, panelY + listH, 0xE6161920);
        graphics.renderOutline(panelX, panelY, listW, listH, 0xFF8E9BAE);

        graphics.fill(toolsX - 4, panelY, toolsX + toolsW + 4, panelY + listH, 0xE6161920);
        graphics.renderOutline(toolsX - 4, panelY, toolsW + 8, listH, 0xFF8E9BAE);

        int listTop = panelY + 30;
        int rowH = 22;
        int visibleRows = Math.max(1, (listH - 36) / rowH);
        HarvestConfig cfg = ConfigManager.get();

        for (int i = 0; i < visibleRows && (i + scrollOffset) < filteredIds.size(); i++) {
            String id = filteredIds.get(i + scrollOffset);
            int y = listTop + i * rowH;
            boolean enabled = !cfg.disabledBlocks.contains(id);

            graphics.fill(panelX + 6, y, panelX + listW - 6, y + rowH - 2, 0x882A303C);
            graphics.drawString(this.font, id, panelX + 10, y + 3, 0xFFFFFF, false);
            graphics.drawString(this.font, enabled ? "Enabled" : "Disabled", panelX + 10, y + 12, enabled ? 0x55FF55 : 0xFF5555, false);

            int dotX = panelX + listW - 18;
            int dotY = y + 6;
            graphics.fill(dotX, dotY, dotX + 8, dotY + 8, enabled ? 0xFF3399FF : 0xFFFFFFFF);
        }

        for (Renderable renderable : this.renderables) {
            renderable.render(graphics, mouseX, mouseY, partialTick);
        }

        if (!lastMessage.isEmpty()) {
            graphics.drawString(this.font, lastMessage, panelX, panelY + listH + 6, 0xAEE6FF, false);
        }
    }

    @Override
    public void onClose() {
        ConfigManager.save();
        Minecraft.getInstance().setScreen(parent);
    }
}
