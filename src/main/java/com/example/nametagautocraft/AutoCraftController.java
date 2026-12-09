package com.example.nametagautocraft;

import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.*;

public class AutoCraftController {

    public enum State {
        IDLE,
        OPEN_INVENTORY,
        CRAFT_NAME_TAG,
        SPLIT_INGOT,
        FIND_INPUT_SHULKER,
        TAKE_INPUT_MATERIALS,
        FIND_INGOT_CHEST,
        TAKE_INGOTS,
        OPEN_OUTPUT_DOCK,
        DEPOSIT_NAME_TAGS,
        OPEN_EMPTY_SHULKER_CHEST,
        TAKE_EMPTY_SHULKER,
        BREAK_FULL_SHULKER,
        WAIT_PICKUP_SHULKER,
        PLACE_EMPTY_SHULKER,
        OPEN_FULL_SHULKER_CHEST,
        STORE_FULL_SHULKER
    }

    private record MetalTier(String id, Item nugget, Item ingot) {}

    private static final List<MetalTier> METAL_TIERS = List.of(
            new MetalTier("iron", Items.IRON_NUGGET, Items.IRON_INGOT),
            new MetalTier("gold", Items.GOLD_NUGGET, Items.GOLD_INGOT),
            new MetalTier("copper", Items.COPPER_NUGGET, Items.COPPER_INGOT)
    );

    private final AutoCraftConfig config;
    private final Random random = new Random();

    private State state = State.IDLE;
    private int lastTags = 0;
    private int waitTicks = 0;
    private int stateTimeoutTicks = 0;
    private int craftedCount = 0;
    private int shulkersSwappedCount = 0;
    private int stalledChecks = 0;
    private int fullShulkersBeforeBreak = 0;
    private int activeTierIndex = 0;
    private BlockPos activeTargetPos = null;
    private long sessionStartTimeMs = 0L;

    private final Set<BlockPos> exhaustedInputShulkers = new HashSet<>();
    private final Set<BlockPos> exhaustedIngotChests = new HashSet<>();

    public AutoCraftController(AutoCraftConfig config) {
        this.config = config;
    }

    public boolean isRunning() {
        return state != State.IDLE;
    }

    public int getCraftedCount() {
        return craftedCount;
    }

    public int getShulkersSwappedCount() {
        return shulkersSwappedCount;
    }

    public int getCraftsPerMinute() {
        if (!isRunning() || sessionStartTimeMs <= 0L || craftedCount <= 0) return 0;
        long elapsedMs = Math.max(1000L, System.currentTimeMillis() - sessionStartTimeMs);
        return (int) Math.round((craftedCount * 60000.0) / elapsedMs);
    }

    public void resetCounters() {
        this.craftedCount = 0;
        this.shulkersSwappedCount = 0;
        if (isRunning()) {
            this.sessionStartTimeMs = System.currentTimeMillis();
        }
    }

    public String getStatusText() {
        String turboTag = config.turboMode ? " [SIÊU TỐC]" : "";
        return switch (state) {
            case IDLE -> "Đang tắt";
            case OPEN_INVENTORY -> "Mở túi đồ" + turboTag;
            case CRAFT_NAME_TAG -> "Đang chế tạo Name Tag" + turboTag;
            case SPLIT_INGOT -> "Tách phôi thành hạt" + turboTag;
            case FIND_INPUT_SHULKER, TAKE_INPUT_MATERIALS -> "Lấy nguyên liệu từ Shulker" + turboTag;
            case FIND_INGOT_CHEST, TAKE_INGOTS -> "Lấy phôi từ Rương Đôi" + turboTag;
            case OPEN_OUTPUT_DOCK, DEPOSIT_NAME_TAGS -> "Cất Name Tag vào Shulker" + turboTag;
            case OPEN_EMPTY_SHULKER_CHEST, TAKE_EMPTY_SHULKER -> "Lấy Shulker rỗng" + turboTag;
            case BREAK_FULL_SHULKER -> "Đập Shulker đầy" + turboTag;
            case WAIT_PICKUP_SHULKER -> "Nhặt Shulker đầy" + turboTag;
            case PLACE_EMPTY_SHULKER -> "Đặt Shulker rỗng mới" + turboTag;
            case OPEN_FULL_SHULKER_CHEST, STORE_FULL_SHULKER -> "Cất Shulker đầy vào rương" + turboTag;
        };
    }

    public void toggle(MinecraftClient client) {
        if (client == null || client.player == null) return;
        if (isRunning()) {
            stop(client, "Đã dừng tự động craft Name Tag.");
            return;
        }
        if (config.runMode == AutoCraftConfig.RunMode.FULL_AFK_CYCLE && !config.hasAllLogisticsPositions()) {
            String msg = config.autoSwapFullShulker
                    ? "§c[Auto-Craft] Cần gán đủ 3 vị trí trong Tab 3 (Bệ Shulker, Rương Shulker rỗng, Rương cất Shulker đầy)!"
                    : "§c[Auto-Craft] Cần gán vị trí Bệ Shulker Xuất Hàng trong Tab 3!";
            client.player.sendMessage(Text.literal(msg), false);
            return;
        }
        exhaustedInputShulkers.clear();
        exhaustedIngotChests.clear();
        stalledChecks = 0;
        activeTierIndex = 0;
        activeTargetPos = null;
        sessionStartTimeMs = System.currentTimeMillis();
        lastTags = countItem(client.player.getInventory(), Items.NAME_TAG);
        state = State.OPEN_INVENTORY;
        waitTicks = 0;
        String speedLabel = config.turboMode ? "SIÊU TỐC" : "Treo Ngủ An Toàn";
        client.player.sendMessage(Text.literal("§a[Auto-Craft] Đã bật (" +
                (config.runMode == AutoCraftConfig.RunMode.CRAFT_ONLY ? "Chỉ Craft" : "Treo máy toàn phần")
                + " | " + speedLabel + ")."), true);
    }

    public void stop(MinecraftClient client, String reason) {
        state = State.IDLE;
        activeTargetPos = null;
        if (client != null && client.player != null) {
            if (client.interactionManager != null) {
                client.interactionManager.cancelBlockBreaking();
            }
            ScreenHandler handler = client.player.currentScreenHandler;
            if (handler != null && !handler.getCursorStack().isEmpty()) {
                returnCursorToInventory(client, handler);
            }
            if (client.currentScreen instanceof HandledScreen<?>) client.player.closeHandledScreen();
            client.player.sendMessage(Text.literal("§e[Auto-Craft] " + reason + " | Tổng tạo: " + craftedCount + " Name Tag"), true);
        }
    }

    public void onClientTick(MinecraftClient client) {
        if (!isRunning() || client.player == null || client.world == null || client.interactionManager == null) {
            return;
        }

        if (client.currentScreen instanceof AutoCraftConfigScreen) return;
        int tags = countItem(client.player.getInventory(), Items.NAME_TAG);
        if (state == State.CRAFT_NAME_TAG && tags > lastTags) {
            craftedCount += tags - lastTags;
            stalledChecks = 0;
        }
        lastTags = tags;
        if (config.targetCraftCount > 0 && craftedCount >= config.targetCraftCount) {
            stop(client, "Hoàn thành mục tiêu " + config.targetCraftCount + " Name Tag.");
            return;
        }

        if (waitTicks > 0) {
            waitTicks--;
            return;
        }

        ScreenHandler handler = client.player.currentScreenHandler;
        if (handler != null && !handler.getCursorStack().isEmpty()) {
            returnCursorToInventory(client, handler);
            scheduleClickDelay();
            return;
        }

        // Chế độ Siêu Tốc (Turbo): nạp nguyên liệu/hạt vào lưới 2x2 và quét nhiều lượt craft mỗi tick
        int burstLimit = config.turboMode ? 16 : 2;
        for (int step = 0; step < burstLimit; step++) {
            if (!isRunning() || waitTicks > 0) break;
            if (config.targetCraftCount > 0 && craftedCount >= config.targetCraftCount) {
                stop(client, "Hoàn thành mục tiêu " + config.targetCraftCount + " Name Tag.");
                break;
            }

            State before = state;
            switch (state) {
                case OPEN_INVENTORY -> {
                    if (!(client.currentScreen instanceof InventoryScreen)) {
                        client.setScreen(new InventoryScreen(client.player));
                        waitTicks = config.getEffectiveContainerDelayTicks();
                    } else {
                        state = State.CRAFT_NAME_TAG;
                        continue;
                    }
                }
                case CRAFT_NAME_TAG -> handleCraftNameTag(client);
                case SPLIT_INGOT -> handleSplitIngot(client);
                case FIND_INPUT_SHULKER -> handleFindInputShulker(client);
                case TAKE_INPUT_MATERIALS -> handleTakeInputMaterials(client);
                case FIND_INGOT_CHEST -> handleFindIngotChest(client);
                case TAKE_INGOTS -> handleTakeIngots(client);
                case OPEN_OUTPUT_DOCK -> handleOpenOutputDock(client);
                case DEPOSIT_NAME_TAGS -> handleDepositNameTags(client);
                case OPEN_EMPTY_SHULKER_CHEST -> handleOpenFixedChest(client, config.getEmptyShulkerChestPos(), State.TAKE_EMPTY_SHULKER);
                case TAKE_EMPTY_SHULKER -> handleTakeEmptyShulker(client);
                case BREAK_FULL_SHULKER -> handleBreakFullShulker(client);
                case WAIT_PICKUP_SHULKER -> handleWaitPickupShulker(client);
                case PLACE_EMPTY_SHULKER -> handlePlaceEmptyShulker(client);
                case OPEN_FULL_SHULKER_CHEST -> handleOpenFixedChest(client, config.getFullShulkerChestPos(), State.STORE_FULL_SHULKER);
                case STORE_FULL_SHULKER -> handleStoreFullShulker(client);
                case IDLE -> {}
            }

            if (config.turboMode && state == State.CRAFT_NAME_TAG && waitTicks == 0) {
                continue;
            }
            if (state != before && state == State.CRAFT_NAME_TAG && waitTicks == 0) {
                continue;
            }
            break;
        }
    }

    private void handleCraftNameTag(MinecraftClient client) {
        if (!(client.currentScreen instanceof InventoryScreen)) {
            state = State.OPEN_INVENTORY;
            return;
        }

        PlayerInventory inv = client.player.getInventory();
        int emptySlots = countEmptyMainSlots(inv);

        if (emptySlots <= config.reservedEmptySlots && !hasPartialStack(inv, Items.NAME_TAG)) {
            if (config.runMode == AutoCraftConfig.RunMode.CRAFT_ONLY) {
                stop(client, "Túi đạt ngưỡng ô trống tối thiểu.");
                return;
            }
            if (countItem(inv, Items.NAME_TAG) == 0) {
                stop(client, "Túi đầy, hãy chừa thêm ô trống.");
                return;
            }
            client.player.closeHandledScreen();
            state = State.OPEN_OUTPUT_DOCK;
            waitTicks = config.getEffectiveContainerDelayTicks();
            return;
        }

        if (countItem(inv, Items.PAPER) <= 0) {
            if (config.runMode == AutoCraftConfig.RunMode.CRAFT_ONLY) {
                stop(client, "Đã hết giấy trong túi.");
                return;
            }
            client.player.closeHandledScreen();
            state = State.FIND_INPUT_SHULKER;
            waitTicks = config.getEffectiveContainerDelayTicks();
            return;
        }

        MetalTier usableNuggetTier = findAvailableNuggetTier(inv);
        if (usableNuggetTier == null) {
            if (config.autoSplitIngots) {
                MetalTier usableIngotTier = findAvailableIngotTier(inv);
                if (usableIngotTier != null && emptySlots > config.reservedEmptySlots) {
                    activeTierIndex = METAL_TIERS.indexOf(usableIngotTier);
                    state = State.SPLIT_INGOT;
                    return;
                }
            }
            if (config.runMode == AutoCraftConfig.RunMode.CRAFT_ONLY) {
                stop(client, "Đã hết nguyên liệu kim loại trong túi.");
                return;
            }
            client.player.closeHandledScreen();
            state = State.FIND_INPUT_SHULKER;
            waitTicks = config.getEffectiveContainerDelayTicks();
            return;
        }

        ScreenHandler handler = client.player.currentScreenHandler;
        Item nuggetItem = usableNuggetTier.nugget();

        ItemStack out = handler.getSlot(0).getStack();
        if (!out.isEmpty()) {
            clickSlot(client, handler.syncId, 0, 0, SlotActionType.QUICK_MOVE);
            scheduleClickDelay();
            return;
        }
        ItemStack metal = handler.getSlot(1).getStack();
        ItemStack paper = handler.getSlot(4).getStack();
        for (int i = 1; i <= 4; i++) {
            ItemStack g = handler.getSlot(i).getStack();
            if (g.isEmpty() || (i == 1 && isEnabledNugget(g)) || (i == 4 && g.isOf(Items.PAPER))) continue;
            clickSlot(client, handler.syncId, i, 0, SlotActionType.QUICK_MOVE);
            scheduleClickDelay();
            return;
        }
        if (paper.isEmpty()) load(client, handler, findMainSlot(handler, Items.PAPER), 4);
        if (metal.isEmpty()) load(client, handler, findMainSlot(handler, nuggetItem), 1);
        if (++stalledChecks >= config.stopWhenStalledCycles * 40) {
            stop(client, "Không ra Name Tag (kiểm tra công thức hoặc lag server).");
            return;
        }
        scheduleClickDelay();
    }

    private void load(MinecraftClient client, ScreenHandler handler, int from, int to) {
        if (from == -1) return;
        int have = handler.getSlot(from).getStack().getCount();
        int limit = config.targetCraftCount > 0 ? config.targetCraftCount - craftedCount : 64;
        clickSlot(client, handler.syncId, from, 0, SlotActionType.PICKUP);
        if (have <= limit) clickSlot(client, handler.syncId, to, 0, SlotActionType.PICKUP);
        else for (int i = 0; i < limit; i++) clickSlot(client, handler.syncId, to, 1, SlotActionType.PICKUP);
        if (!handler.getCursorStack().isEmpty()) clickSlot(client, handler.syncId, from, 0, SlotActionType.PICKUP);
    }

    private void handleSplitIngot(MinecraftClient client) {
        if (!(client.currentScreen instanceof InventoryScreen)) {
            state = State.OPEN_INVENTORY;
            return;
        }
        MetalTier tier = METAL_TIERS.get(activeTierIndex);
        ScreenHandler handler = client.player.currentScreenHandler;
        int ingotSlot = findMainSlot(handler, tier.ingot());
        if (ingotSlot == -1 || countEmptyMainSlots(client.player.getInventory()) <= config.reservedEmptySlots) {
            state = State.CRAFT_NAME_TAG;
            return;
        }

        for (int i = 1; i <= 4; i++) {
            if (handler.getSlot(i).getStack().isEmpty()) continue;
            clickSlot(client, handler.syncId, i, 0, SlotActionType.QUICK_MOVE);
            scheduleClickDelay();
            return;
        }
        int batch = Math.min(config.maxIngotsPerSplitBatch, handler.getSlot(ingotSlot).getStack().getCount());
        clickSlot(client, handler.syncId, ingotSlot, 0, SlotActionType.PICKUP);
        for (int i = 0; i < batch; i++) {
            if (handler.getCursorStack().isEmpty()) break;
            clickSlot(client, handler.syncId, 1, 1, SlotActionType.PICKUP);
        }
        if (!handler.getCursorStack().isEmpty()) {
            clickSlot(client, handler.syncId, ingotSlot, 0, SlotActionType.PICKUP);
        }
        if (!handler.getSlot(0).getStack().isEmpty()) {
            clickSlot(client, handler.syncId, 0, 0, SlotActionType.QUICK_MOVE);
        }

        state = State.CRAFT_NAME_TAG;
        {
            scheduleClickDelay();
        }
    }

    private void handleFindInputShulker(MinecraftClient client) {
        Set<BlockPos> excluded = new HashSet<>(exhaustedInputShulkers);
        excluded.addAll(expandLogisticsWithDoubleChestHalves(client));

        List<BlockPos> shulkers = ContainerScanner.scanShulkers(client, config.scanRadiusBlocks, excluded);
        shulkers.addAll(ContainerScanner.scanDoubleChests(client, config.scanRadiusBlocks, excluded));
        if (shulkers.isEmpty()) {
            stop(client, "Đã hết nguyên liệu trong bán kính " + config.scanRadiusBlocks + " block.");
            return;
        }
        activeTargetPos = shulkers.get(0);
        lookAndInteractBlock(client, activeTargetPos);
        state = State.TAKE_INPUT_MATERIALS;
        waitTicks = config.getEffectiveContainerDelayTicks();
    }

    private void handleTakeInputMaterials(MinecraftClient client) {
        if (!(client.currentScreen instanceof HandledScreen<?> screen) || client.currentScreen instanceof InventoryScreen) {
            if (activeTargetPos != null) exhaustedInputShulkers.add(activeTargetPos); // không mở được
            state = State.FIND_INPUT_SHULKER;
            waitTicks = config.getEffectiveContainerDelayTicks();
            return;
        }
        PlayerInventory inv = client.player.getInventory();
        if (countEmptyMainSlots(inv) <= config.reservedEmptySlots) {
            if (countItem(inv, Items.PAPER) == 0 || (findAvailableNuggetTier(inv) == null && findAvailableIngotTier(inv) == null)) {
                stop(client, "Túi không đủ chỗ để lấy nguyên liệu.");
                return;
            }
            client.player.closeHandledScreen();
            state = State.OPEN_INVENTORY;
            waitTicks = config.getEffectiveContainerDelayTicks();
            return;
        }

        ScreenHandler handler = screen.getScreenHandler();
        int containerSlots = handler.slots.size() - 36;
        boolean needPaper = countItem(inv, Items.PAPER) < 128;
        boolean needNugget = findAvailableNuggetTier(inv) == null
                && (!config.autoSplitIngots || findAvailableIngotTier(inv) == null);
        if (!needPaper && !needNugget) {
            client.player.closeHandledScreen();
            state = State.OPEN_INVENTORY;
            waitTicks = config.getEffectiveContainerDelayTicks();
            return;
        }

        for (int i = 0; i < containerSlots; i++) {
            ItemStack stack = handler.getSlot(i).getStack();
            if (stack.isEmpty()) continue;
            if ((needPaper && stack.isOf(Items.PAPER)) || (needNugget && (isEnabledNugget(stack) || (config.autoSplitIngots && isEnabledIngot(stack))))) {
                clickSlot(client, handler.syncId, i, 0, SlotActionType.QUICK_MOVE);
                scheduleClickDelay();
                return;
            }
        }

        if (activeTargetPos != null) exhaustedInputShulkers.add(activeTargetPos);
        client.player.closeHandledScreen();

        boolean hasEnoughToCraft = countItem(inv, Items.PAPER) > 0
                && (findAvailableNuggetTier(inv) != null || (config.autoSplitIngots && findAvailableIngotTier(inv) != null));
        state = hasEnoughToCraft ? State.OPEN_INVENTORY : State.FIND_INPUT_SHULKER;
        waitTicks = config.getEffectiveContainerDelayTicks();
    }

    private void handleFindIngotChest(MinecraftClient client) {
        Set<BlockPos> excluded = new HashSet<>(exhaustedIngotChests);
        excluded.addAll(expandLogisticsWithDoubleChestHalves(client));

        List<BlockPos> chests = ContainerScanner.scanDoubleChests(client, config.scanRadiusBlocks, excluded);
        if (chests.isEmpty()) {
            stop(client, "Đã cạn nguyên liệu trong bán kính " + config.scanRadiusBlocks + " block.");
            return;
        }
        activeTargetPos = chests.get(0);
        lookAndInteractBlock(client, activeTargetPos);
        state = State.TAKE_INGOTS;
        waitTicks = config.getEffectiveContainerDelayTicks();
    }

    private void handleTakeIngots(MinecraftClient client) {
        if (!(client.currentScreen instanceof HandledScreen<?> screen) || client.currentScreen instanceof InventoryScreen) {
            state = State.FIND_INGOT_CHEST;
            waitTicks = config.getEffectiveContainerDelayTicks();
            return;
        }
        PlayerInventory inv = client.player.getInventory();
        if (countEmptyMainSlots(inv) <= config.reservedEmptySlots || findAvailableIngotTier(inv) != null) {
            client.player.closeHandledScreen();
            state = State.OPEN_INVENTORY;
            waitTicks = config.getEffectiveContainerDelayTicks();
            return;
        }

        ScreenHandler handler = screen.getScreenHandler();
        int containerSlots = handler.slots.size() - 36;
        for (int i = 0; i < containerSlots; i++) {
            ItemStack stack = handler.getSlot(i).getStack();
            if (!stack.isEmpty() && isEnabledIngot(stack)) {
                clickSlot(client, handler.syncId, i, 0, SlotActionType.QUICK_MOVE);
                scheduleClickDelay();
                return;
            }
        }

        if (activeTargetPos != null) exhaustedIngotChests.add(activeTargetPos);
        client.player.closeHandledScreen();
        state = State.FIND_INGOT_CHEST;
        waitTicks = config.getEffectiveContainerDelayTicks();
    }

    private void handleOpenOutputDock(MinecraftClient client) {
        BlockPos dock = config.getOutputDockPos();
        BlockState blockState = client.world.getBlockState(dock);
        if (!(blockState.getBlock() instanceof ShulkerBoxBlock)) {
            if (!config.autoSwapFullShulker) {
                stop(client, "Không thấy Shulker tại bệ xuất hàng.");
                return;
            }
            state = hasEmptyShulkerInInventory(client.player.getInventory())
                    ? State.PLACE_EMPTY_SHULKER
                    : State.OPEN_EMPTY_SHULKER_CHEST;
            return;
        }
        lookAndInteractBlock(client, dock);
        state = State.DEPOSIT_NAME_TAGS;
        waitTicks = config.getEffectiveContainerDelayTicks();
    }

    private void handleDepositNameTags(MinecraftClient client) {
        if (!(client.currentScreen instanceof HandledScreen<?> screen) || client.currentScreen instanceof InventoryScreen) {
            state = State.OPEN_OUTPUT_DOCK;
            waitTicks = config.getEffectiveContainerDelayTicks();
            return;
        }
        ScreenHandler handler = screen.getScreenHandler();
        int containerSlots = handler.slots.size() - 36;

        for (int i = containerSlots; i < handler.slots.size(); i++) {
            Slot slot = handler.getSlot(i);
            if (slot.hasStack() && slot.getStack().isOf(Items.NAME_TAG)) {
                clickSlot(client, handler.syncId, i, 0, SlotActionType.QUICK_MOVE);
                scheduleClickDelay();
                return;
            }
        }

        if (countItem(client.player.getInventory(), Items.NAME_TAG) > 0) {
            client.player.closeHandledScreen();
            if (!config.autoSwapFullShulker) {
                stop(client, "Shulker tại bệ xuất hàng đã đầy!");
                return;
            }
            waitTicks = config.getEffectiveContainerDelayTicks();
            if (!hasEmptyShulkerInInventory(client.player.getInventory())) {
                state = State.OPEN_EMPTY_SHULKER_CHEST;
            } else {
                fullShulkersBeforeBreak = countFilledShulkers(client.player.getInventory());
                stateTimeoutTicks = 0;
                state = State.BREAK_FULL_SHULKER;
            }
            return;
        }

        client.player.closeHandledScreen();
        state = State.OPEN_INVENTORY;
        waitTicks = config.getEffectiveContainerDelayTicks();
    }

    private void handleOpenFixedChest(MinecraftClient client, BlockPos chestPos, State nextState) {
        lookAndInteractBlock(client, chestPos);
        state = nextState;
        waitTicks = config.getEffectiveContainerDelayTicks();
    }

    private void handleTakeEmptyShulker(MinecraftClient client) {
        if (!(client.currentScreen instanceof HandledScreen<?> screen) || client.currentScreen instanceof InventoryScreen) {
            state = State.OPEN_EMPTY_SHULKER_CHEST;
            waitTicks = config.getEffectiveContainerDelayTicks();
            return;
        }
        if (hasEmptyShulkerInInventory(client.player.getInventory())) {
            client.player.closeHandledScreen();
            fullShulkersBeforeBreak = countFilledShulkers(client.player.getInventory());
            stateTimeoutTicks = 0;
            state = State.BREAK_FULL_SHULKER;
            waitTicks = config.getEffectiveContainerDelayTicks();
            return;
        }

        ScreenHandler handler = screen.getScreenHandler();
        int containerSlots = handler.slots.size() - 36;
        for (int i = 0; i < containerSlots; i++) {
            ItemStack stack = handler.getSlot(i).getStack();
            if (isEmptyShulkerItem(stack)) {
                clickSlot(client, handler.syncId, i, 0, SlotActionType.PICKUP);
                int emptySlot = findEmptyPlayerSlotInHandler(handler, containerSlots);
                if (emptySlot != -1) {
                    clickSlot(client, handler.syncId, emptySlot, 1, SlotActionType.PICKUP);
                    if (!handler.getCursorStack().isEmpty()) {
                        clickSlot(client, handler.syncId, i, 0, SlotActionType.PICKUP);
                    }
                }
                scheduleClickDelay();
                return;
            }
        }

        client.player.closeHandledScreen();
        stop(client, "Đã hết Shulker rỗng trong rương cấp!");
    }

    private void handleBreakFullShulker(MinecraftClient client) {
        BlockPos dock = config.getOutputDockPos();
        if (!(client.world.getBlockState(dock).getBlock() instanceof ShulkerBoxBlock)) {
            client.interactionManager.cancelBlockBreaking();
            stateTimeoutTicks = 0;
            state = State.WAIT_PICKUP_SHULKER;
            return;
        }

        selectBestPickaxe(client.player.getInventory());
        lookAtBlock(client, dock);
        client.interactionManager.updateBlockBreakingProgress(dock, Direction.UP);
        client.player.swingHand(Hand.MAIN_HAND);

        if (++stateTimeoutTicks > 120) {
            stop(client, "Quá thời gian đào Shulker đầy.");
        }
    }

    private void handleWaitPickupShulker(MinecraftClient client) {
        int currentFilled = countFilledShulkers(client.player.getInventory());
        if (currentFilled > fullShulkersBeforeBreak) {
            shulkersSwappedCount++;
            state = State.PLACE_EMPTY_SHULKER;
            waitTicks = 2;
            return;
        }
        if (++stateTimeoutTicks > 40) {
            stop(client, "Không nhặt được Shulker đầy sau khi đập.");
        }
    }

    private void handlePlaceEmptyShulker(MinecraftClient client) {
        BlockPos dock = config.getOutputDockPos();
        if (!client.world.getBlockState(dock).isReplaceable()) {
            stop(client, "Vị trí đặt Shulker mới đang bị vướng.");
            return;
        }
        if (!selectEmptyShulkerOnHotbar(client)) {
            stop(client, "Không tìm thấy Shulker rỗng để đặt.");
            return;
        }

        BlockPos supportBlock = dock.down();
        lookAtBlock(client, supportBlock);
        Vec3d hitVec = new Vec3d(supportBlock.getX() + 0.5, supportBlock.getY() + 1.0, supportBlock.getZ() + 0.5);
        BlockHitResult hit = new BlockHitResult(hitVec, Direction.UP, supportBlock, false);
        client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, hit);
        client.player.swingHand(Hand.MAIN_HAND);

        state = State.OPEN_FULL_SHULKER_CHEST;
        waitTicks = config.getEffectiveContainerDelayTicks();
    }

    private void handleStoreFullShulker(MinecraftClient client) {
        if (!(client.currentScreen instanceof HandledScreen<?> screen) || client.currentScreen instanceof InventoryScreen) {
            state = State.OPEN_FULL_SHULKER_CHEST;
            waitTicks = config.getEffectiveContainerDelayTicks();
            return;
        }
        ScreenHandler handler = screen.getScreenHandler();
        int containerSlots = handler.slots.size() - 36;

        for (int i = containerSlots; i < handler.slots.size(); i++) {
            ItemStack stack = handler.getSlot(i).getStack();
            if (isFilledShulkerItem(stack)) {
                clickSlot(client, handler.syncId, i, 0, SlotActionType.QUICK_MOVE);
                scheduleClickDelay();
                return;
            }
        }

        if (countFilledShulkers(client.player.getInventory()) > 0) {
            client.player.closeHandledScreen();
            stop(client, "Rương cất Shulker đầy đã kín chỗ!");
            return;
        }

        client.player.closeHandledScreen();
        state = State.OPEN_OUTPUT_DOCK;
        waitTicks = config.getEffectiveContainerDelayTicks();
    }

    private Set<BlockPos> expandLogisticsWithDoubleChestHalves(MinecraftClient client) {
        Set<BlockPos> set = new HashSet<>(config.getAllFixedLogisticsPositions());
        if (client.world == null) return set;
        for (BlockPos pos : new ArrayList<>(set)) {
            BlockState blockState = client.world.getBlockState(pos);
            if (blockState.getBlock() instanceof ChestBlock && blockState.get(ChestBlock.CHEST_TYPE) != ChestType.SINGLE) {
                Direction partnerDir = ChestBlock.getFacing(blockState);
                set.add(pos.offset(partnerDir).toImmutable());
            }
        }
        return set;
    }

    private boolean isShulkerBoxItem(ItemStack stack) {
        return !stack.isEmpty()
                && stack.getItem() instanceof BlockItem blockItem
                && blockItem.getBlock() instanceof ShulkerBoxBlock;
    }

    private boolean isEmptyShulkerItem(ItemStack stack) {
        if (!isShulkerBoxItem(stack)) return false;
        ContainerComponent container = stack.get(DataComponentTypes.CONTAINER);
        return container == null || container.streamNonEmpty().findAny().isEmpty();
    }

    private boolean isFilledShulkerItem(ItemStack stack) {
        if (!isShulkerBoxItem(stack)) return false;
        ContainerComponent container = stack.get(DataComponentTypes.CONTAINER);
        return container != null && container.streamNonEmpty().findAny().isPresent();
    }

    private boolean hasEmptyShulkerInInventory(PlayerInventory inv) {
        for (int i = 0; i < 36; i++) {
            if (isEmptyShulkerItem(inv.getStack(i))) return true;
        }
        return false;
    }

    private int countFilledShulkers(PlayerInventory inv) {
        int count = 0;
        for (int i = 0; i < 36; i++) {
            if (isFilledShulkerItem(inv.getStack(i))) count++;
        }
        return count;
    }

    private boolean selectEmptyShulkerOnHotbar(MinecraftClient client) {
        PlayerInventory inv = client.player.getInventory();
        for (int i = 0; i < 9; i++) {
            if (isEmptyShulkerItem(inv.getStack(i))) {
                inv.setSelectedSlot(i);
                return true;
            }
        }
        for (int i = 9; i < 36; i++) {
            if (isEmptyShulkerItem(inv.getStack(i))) {
                clickSlot(client, client.player.playerScreenHandler.syncId, i, inv.getSelectedSlot(), SlotActionType.SWAP);
                return true;
            }
        }
        return false;
    }

    private void selectBestPickaxe(PlayerInventory inv) {
        for (int i = 0; i < 9; i++) {
            if (inv.getStack(i).isIn(ItemTags.PICKAXES)) {
                inv.setSelectedSlot(i);
                return;
            }
        }
    }

    private MetalTier findAvailableNuggetTier(PlayerInventory inv) {
        for (MetalTier tier : getOrderedEnabledTiers()) {
            if (countItem(inv, tier.nugget()) > 0) return tier;
        }
        return null;
    }

    private MetalTier findAvailableIngotTier(PlayerInventory inv) {
        for (MetalTier tier : getOrderedEnabledTiers()) {
            if (countItem(inv, tier.ingot()) > 0) return tier;
        }
        return null;
    }

    private List<MetalTier> getOrderedEnabledTiers() {
        List<MetalTier> ordered = new ArrayList<>();
        for (String id : config.metalPriority) {
            if (!config.isMetalEnabled(id)) continue;
            for (MetalTier tier : METAL_TIERS) {
                if (tier.id().equalsIgnoreCase(id) && !ordered.contains(tier)) {
                    ordered.add(tier);
                }
            }
        }
        for (MetalTier tier : METAL_TIERS) {
            if (config.isMetalEnabled(tier.id()) && !ordered.contains(tier)) {
                ordered.add(tier);
            }
        }
        return ordered;
    }

    private boolean isEnabledNugget(ItemStack stack) {
        for (MetalTier tier : getOrderedEnabledTiers()) {
            if (stack.isOf(tier.nugget())) return true;
        }
        return false;
    }

    private boolean isEnabledIngot(ItemStack stack) {
        for (MetalTier tier : getOrderedEnabledTiers()) {
            if (stack.isOf(tier.ingot())) return true;
        }
        return false;
    }

    private void lookAtBlock(MinecraftClient client, BlockPos pos) {
        Vec3d eye = client.player.getEyePos();
        Vec3d target = Vec3d.ofCenter(pos);
        double dx = target.x - eye.x;
        double dy = target.y - eye.y;
        double dz = target.z - eye.z;
        double distXZ = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0F);
        float pitch = (float) (-Math.toDegrees(Math.atan2(dy, distXZ)));
        client.player.setYaw(yaw);
        client.player.setPitch(pitch);
    }

    private void lookAndInteractBlock(MinecraftClient client, BlockPos pos) {
        lookAtBlock(client, pos);
        Vec3d hitVec = Vec3d.ofCenter(pos);
        BlockHitResult hit = new BlockHitResult(hitVec, Direction.UP, pos, false);
        client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, hit);
        client.player.swingHand(Hand.MAIN_HAND);
    }

    private void clickSlot(MinecraftClient client, int syncId, int slotId, int button, SlotActionType type) {
        client.interactionManager.clickSlot(syncId, slotId, button, type, client.player);
    }

    private void returnCursorToInventory(MinecraftClient client, ScreenHandler handler) {
        for (int i = handler.slots.size() - 36; i < handler.slots.size(); i++) {
            Slot slot = handler.getSlot(i);
            if (!slot.hasStack() || ItemStack.areItemsAndComponentsEqual(slot.getStack(), handler.getCursorStack())) {
                clickSlot(client, handler.syncId, i, 0, SlotActionType.PICKUP);
                break;
            }
        }
    }

    private int findEmptyPlayerSlotInHandler(ScreenHandler handler, int startIdx) {
        for (int i = startIdx; i < handler.slots.size(); i++) {
            if (!handler.getSlot(i).hasStack()) return i;
        }
        return -1;
    }

    private int findMainSlot(ScreenHandler handler, Item item) {
        for (int i = 9; i < handler.slots.size(); i++) {
            Slot slot = handler.getSlot(i);
            if (slot.hasStack() && slot.getStack().isOf(item)) return i;
        }
        return -1;
    }

    private int countItem(PlayerInventory inv, Item item) {
        int total = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getStack(i);
            if (!s.isEmpty() && s.isOf(item)) total += s.getCount();
        }
        return total;
    }

    private int countEmptyMainSlots(PlayerInventory inv) {
        int empty = 0;
        for (int i = 0; i < 36; i++) {
            if (inv.getStack(i).isEmpty()) empty++;
        }
        return empty;
    }

    private boolean hasPartialStack(PlayerInventory inv, Item item) {
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getStack(i);
            if (!s.isEmpty() && s.isOf(item) && s.getCount() < s.getMaxCount()) return true;
        }
        return false;
    }

    private void scheduleClickDelay() {
        int baseDelay = config.getEffectiveClickDelayTicks();
        int jitterRange = config.getEffectiveJitterTicks();
        int jitter = jitterRange > 0 ? random.nextInt(jitterRange + 1) : 0;
        waitTicks = Math.max(1, baseDelay + jitter); // chờ server trả kết quả
    }
}
