package com.example.nametagautocraft;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.math.BlockPos;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class AutoCraftConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance()
            .getConfigDir()
            .resolve("nametag-autocraft.json");

    public enum RunMode {
        CRAFT_ONLY,
        FULL_AFK_CYCLE
    }

    public enum HudPosition {
        TOP_LEFT,
        TOP_RIGHT,
        BOTTOM_LEFT
    }

    // Chế độ Siêu Tốc (Turbo): bật khi đang canh/thức, tắt khi treo đi ngủ để chạy bền & an toàn
    public boolean turboMode = false;

    // Tab 1: Chung & Nhịp thao tác
    public RunMode runMode = RunMode.FULL_AFK_CYCLE;
    public int targetCraftCount = 0;       // 0 = vô hạn
    public int clickDelayTicks = 1;        // Độ trễ thao tác slot (chế độ thường / treo ngủ)
    public int containerDelayTicks = 3;    // Độ trễ mở rương / shulker (chế độ thường / treo ngủ)
    public int jitterTicks = 0;          // Độ lệch ngẫu nhiên
    public int reservedEmptySlots = 3;     // Số ô trống tối thiểu giữ lại
    public int stopWhenStalledCycles = 3;  // Tự dừng nếu kẹt quá N chu kỳ

    // Tab 2: Nguyên liệu & Tách phôi
    public boolean useIron = true;
    public boolean useGold = true;
    public boolean useCopper = true;
    public List<String> metalPriority = List.of("iron", "gold", "copper");
    public boolean autoSplitIngots = true;
    public int maxIngotsPerSplitBatch = 7;

    // Tab 3: Kho & Bệ Shulker
    public int scanRadiusBlocks = 5;
    public boolean autoSwapFullShulker = true;

    public boolean hasOutputDock = false;
    public int outputDockX = 0;
    public int outputDockY = 0;
    public int outputDockZ = 0;

    public boolean hasEmptyShulkerChest = false;
    public int emptyShulkerChestX = 0;
    public int emptyShulkerChestY = 0;
    public int emptyShulkerChestZ = 0;

    public boolean hasFullShulkerChest = false;
    public int fullShulkerChestX = 0;
    public int fullShulkerChestY = 0;
    public int fullShulkerChestZ = 0;

    // Tab 4: HUD & Phím tắt
    public boolean showHud = true;
    public HudPosition hudPosition = HudPosition.TOP_LEFT;

    public static AutoCraftConfig load() {
        if (!Files.exists(CONFIG_PATH)) {
            AutoCraftConfig cfg = new AutoCraftConfig();
            cfg.save();
            return cfg;
        }
        try {
            AutoCraftConfig loaded = GSON.fromJson(Files.readString(CONFIG_PATH), AutoCraftConfig.class);
            if (loaded == null) return new AutoCraftConfig();
            loaded.clamp();
            return loaded;
        } catch (IOException e) {
            return new AutoCraftConfig();
        }
    }

    public void save() {
        clamp();
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            Files.writeString(CONFIG_PATH, GSON.toJson(this));
        } catch (IOException ignored) {
        }
    }

    public void resetDefaults() {
        AutoCraftConfig def = new AutoCraftConfig();
        this.turboMode = def.turboMode;
        this.runMode = def.runMode;
        this.targetCraftCount = def.targetCraftCount;
        this.clickDelayTicks = def.clickDelayTicks;
        this.containerDelayTicks = def.containerDelayTicks;
        this.jitterTicks = def.jitterTicks;
        this.reservedEmptySlots = def.reservedEmptySlots;
        this.stopWhenStalledCycles = def.stopWhenStalledCycles;
        this.useIron = def.useIron;
        this.useGold = def.useGold;
        this.useCopper = def.useCopper;
        this.metalPriority = def.metalPriority;
        this.autoSplitIngots = def.autoSplitIngots;
        this.maxIngotsPerSplitBatch = def.maxIngotsPerSplitBatch;
        this.scanRadiusBlocks = def.scanRadiusBlocks;
        this.autoSwapFullShulker = def.autoSwapFullShulker;
        this.showHud = def.showHud;
        this.hudPosition = def.hudPosition;
    }

    public void clamp() {
        if (runMode == null) runMode = RunMode.FULL_AFK_CYCLE;
        if (hudPosition == null) hudPosition = HudPosition.TOP_LEFT;
        if (metalPriority == null || metalPriority.isEmpty()) {
            metalPriority = List.of("iron", "gold", "copper");
        }
        if (!useIron && !useGold && !useCopper) {
            useIron = true;
        }
        targetCraftCount = Math.max(0, targetCraftCount);
        scanRadiusBlocks = Math.max(1, Math.min(5, scanRadiusBlocks));
        clickDelayTicks = Math.max(0, Math.min(10, clickDelayTicks));
        containerDelayTicks = Math.max(1, Math.min(20, containerDelayTicks));
        jitterTicks = Math.max(0, Math.min(3, jitterTicks));
        reservedEmptySlots = Math.max(2, Math.min(8, reservedEmptySlots));
        maxIngotsPerSplitBatch = Math.max(1, Math.min(9, maxIngotsPerSplitBatch));
        stopWhenStalledCycles = Math.max(1, Math.min(10, stopWhenStalledCycles));
    }

    public int getEffectiveClickDelayTicks() {
        return turboMode ? 0 : clickDelayTicks;
    }

    public int getEffectiveContainerDelayTicks() {
        return turboMode ? 1 : containerDelayTicks;
    }

    public int getEffectiveJitterTicks() {
        return turboMode ? 0 : jitterTicks;
    }

    public boolean isMetalEnabled(String id) {
        return switch (id.toLowerCase()) {
            case "iron" -> useIron;
            case "gold" -> useGold;
            case "copper" -> useCopper;
            default -> false;
        };
    }

    public void setOutputDockPos(BlockPos pos) {
        this.hasOutputDock = true;
        this.outputDockX = pos.getX();
        this.outputDockY = pos.getY();
        this.outputDockZ = pos.getZ();
    }

    public BlockPos getOutputDockPos() {
        return new BlockPos(outputDockX, outputDockY, outputDockZ);
    }

    public void setEmptyShulkerChestPos(BlockPos pos) {
        this.hasEmptyShulkerChest = true;
        this.emptyShulkerChestX = pos.getX();
        this.emptyShulkerChestY = pos.getY();
        this.emptyShulkerChestZ = pos.getZ();
    }

    public BlockPos getEmptyShulkerChestPos() {
        return new BlockPos(emptyShulkerChestX, emptyShulkerChestY, emptyShulkerChestZ);
    }

    public void setFullShulkerChestPos(BlockPos pos) {
        this.hasFullShulkerChest = true;
        this.fullShulkerChestX = pos.getX();
        this.fullShulkerChestY = pos.getY();
        this.fullShulkerChestZ = pos.getZ();
    }

    public BlockPos getFullShulkerChestPos() {
        return new BlockPos(fullShulkerChestX, fullShulkerChestY, fullShulkerChestZ);
    }

    public void clearFixedPositions() {
        this.hasOutputDock = false;
        this.hasEmptyShulkerChest = false;
        this.hasFullShulkerChest = false;
    }

    public boolean hasAllLogisticsPositions() {
        if (!autoSwapFullShulker) {
            return hasOutputDock;
        }
        return hasOutputDock && hasEmptyShulkerChest && hasFullShulkerChest;
    }

    public Set<BlockPos> getAllFixedLogisticsPositions() {
        Set<BlockPos> set = new HashSet<>();
        if (hasOutputDock) set.add(getOutputDockPos());
        if (hasEmptyShulkerChest) set.add(getEmptyShulkerChestPos());
        if (hasFullShulkerChest) set.add(getFullShulkerChestPos());
        return set;
    }

    public String getMetalPriorityDisplay() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < metalPriority.size(); i++) {
            String id = metalPriority.get(i).toLowerCase();
            String name = switch (id) {
                case "iron" -> useIron ? "Sắt" : "§mSắt§r";
                case "gold" -> useGold ? "Vàng" : "§mVàng§r";
                case "copper" -> useCopper ? "Đồng" : "§mĐồng§r";
                default -> id;
            };
            if (i > 0) sb.append(" → ");
            sb.append(name);
        }
        return sb.toString();
    }

    public void cycleMetalPriority() {
        String first = metalPriority.get(0).toLowerCase();
        if (first.equals("iron")) {
            metalPriority = List.of("gold", "copper", "iron");
        } else if (first.equals("gold")) {
            metalPriority = List.of("copper", "iron", "gold");
        } else {
            metalPriority = List.of("iron", "gold", "copper");
        }
    }
}
