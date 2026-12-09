package com.example.nametagautocraft;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.glfw.GLFW;

public class AutoCraftConfigScreen extends Screen {

    private enum Tab {
        GENERAL,
        METALS,
        LOGISTICS,
        KEYBINDS
    }

    private final Screen parent;
    private final AutoCraftConfig config;
    private final AutoCraftController controller;

    private Tab currentTab = Tab.GENERAL;
    private TextFieldWidget targetCountField;
    private KeyBinding listeningKeybind = null;

    public AutoCraftConfigScreen(Screen parent, AutoCraftConfig config, AutoCraftController controller) {
        super(Text.translatable("screen.nametag_autocraft.title"));
        this.parent = parent;
        this.config = config;
        this.controller = controller;
    }

    @Override
    protected void init() {
        this.clearChildren();
        int centerX = this.width / 2;
        int panelW = 340;
        int leftX = centerX - panelW / 2;

        // Thanh điều khiển nhanh trên cùng: Bật/Tắt + Nút Siêu Tốc (Turbo) + Đặt lại bộ đếm
        this.addDrawableChild(ButtonWidget.builder(
                controller.isRunning()
                        ? Text.translatable("button.nametag_autocraft.stop")
                        : Text.translatable("button.nametag_autocraft.start"),
                btn -> {
                    controller.toggle(this.client);
                    this.clearAndInit();
                }
        ).dimensions(leftX, 25, 108, 20).build());

        this.addDrawableChild(ButtonWidget.builder(
                getTurboButtonText(),
                btn -> {
                    config.turboMode = !config.turboMode;
                    config.save();
                    this.clearAndInit();
                }
        ).dimensions(leftX + 112, 25, 134, 20).build());

        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("button.nametag_autocraft.reset_counter"),
                btn -> controller.resetCounters()
        ).dimensions(leftX + 250, 25, 90, 20).build());

        // 4 Tab phân nhóm Hub Setting
        int tabW = 82;
        int tabGap = 4;
        int tabY = 50;
        addTabButton(leftX, tabY, tabW, "tab.nametag_autocraft.general", Tab.GENERAL);
        addTabButton(leftX + (tabW + tabGap), tabY, tabW, "tab.nametag_autocraft.metals", Tab.METALS);
        addTabButton(leftX + (tabW + tabGap) * 2, tabY, tabW, "tab.nametag_autocraft.logistics", Tab.LOGISTICS);
        addTabButton(leftX + (tabW + tabGap) * 3, tabY, tabW, "tab.nametag_autocraft.keybinds", Tab.KEYBINDS);

        int bodyY = 78;
        int rowH = 19;
        int rowStep = 22;

        switch (currentTab) {
            case GENERAL -> buildGeneralTab(leftX, bodyY, panelW, rowH, rowStep);
            case METALS -> buildMetalsTab(leftX, bodyY, panelW, rowH, rowStep);
            case LOGISTICS -> buildLogisticsTab(leftX, bodyY, panelW, rowH, rowStep);
            case KEYBINDS -> buildKeybindsTab(leftX, bodyY, panelW, rowH, rowStep);
        }

        // Hàng nút dưới cùng: Khôi phục mặc định & Lưu
        int bottomY = this.height - 28;
        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("button.nametag_autocraft.reset_default"),
                btn -> {
                    config.resetDefaults();
                    this.clearAndInit();
                }
        ).dimensions(leftX, bottomY, 166, 20).build());

        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("button.nametag_autocraft.save"),
                btn -> {
                    saveTargetFieldIfPresent();
                    config.save();
                    if (this.client != null) {
                        this.client.setScreen(parent);
                    }
                }
        ).dimensions(leftX + 174, bottomY, 166, 20).build());
    }

    private void addTabButton(int x, int y, int w, String translationKey, Tab tab) {
        ButtonWidget btn = ButtonWidget.builder(
                Text.translatable(translationKey),
                b -> {
                    saveTargetFieldIfPresent();
                    this.listeningKeybind = null;
                    this.currentTab = tab;
                    this.clearAndInit();
                }
        ).dimensions(x, y, w, 19).build();
        btn.active = (this.currentTab != tab);
        this.addDrawableChild(btn);
    }

    private void buildGeneralTab(int leftX, int y, int w, int h, int step) {
        this.addDrawableChild(ButtonWidget.builder(
                getTurboButtonText(),
                btn -> {
                    config.turboMode = !config.turboMode;
                    config.save();
                    this.clearAndInit();
                }
        ).dimensions(leftX, y, w, h).build());

        this.addDrawableChild(ButtonWidget.builder(
                getRunModeText(),
                btn -> {
                    config.runMode = (config.runMode == AutoCraftConfig.RunMode.FULL_AFK_CYCLE)
                            ? AutoCraftConfig.RunMode.CRAFT_ONLY
                            : AutoCraftConfig.RunMode.FULL_AFK_CYCLE;
                    btn.setMessage(getRunModeText());
                }
        ).dimensions(leftX, y + step, w, h).build());

        targetCountField = new TextFieldWidget(this.textRenderer, leftX + 185, y + step * 2, w - 185, h,
                Text.translatable("option.nametag_autocraft.target_count"));
        targetCountField.setText(String.valueOf(config.targetCraftCount));
        targetCountField.setTextPredicate(s -> s.isEmpty() || s.matches("\\d{1,6}"));
        this.addDrawableChild(targetCountField);

        this.addDrawableChild(new IntSlider(leftX, y + step * 3, w, h,
                0, 10, config.clickDelayTicks, "option.nametag_autocraft.click_delay",
                v -> config.clickDelayTicks = v));

        this.addDrawableChild(new IntSlider(leftX, y + step * 4, w, h,
                1, 20, config.containerDelayTicks, "option.nametag_autocraft.container_delay",
                v -> config.containerDelayTicks = v));

        this.addDrawableChild(new IntSlider(leftX, y + step * 5, w, h,
                0, 3, config.jitterTicks, "option.nametag_autocraft.jitter",
                v -> config.jitterTicks = v));

        this.addDrawableChild(new IntSlider(leftX, y + step * 6, w, h,
                2, 8, config.reservedEmptySlots, "option.nametag_autocraft.reserved_slots",
                v -> config.reservedEmptySlots = v));
    }

    private void buildMetalsTab(int leftX, int y, int w, int h, int step) {
        int thirdW = (w - 8) / 3;
        this.addDrawableChild(ButtonWidget.builder(
                boolLabel("option.nametag_autocraft.use_iron", config.useIron),
                btn -> {
                    config.useIron = !config.useIron;
                    config.clamp();
                    this.clearAndInit();
                }
        ).dimensions(leftX, y, thirdW, h).build());

        this.addDrawableChild(ButtonWidget.builder(
                boolLabel("option.nametag_autocraft.use_gold", config.useGold),
                btn -> {
                    config.useGold = !config.useGold;
                    config.clamp();
                    this.clearAndInit();
                }
        ).dimensions(leftX + thirdW + 4, y, thirdW, h).build());

        this.addDrawableChild(ButtonWidget.builder(
                boolLabel("option.nametag_autocraft.use_copper", config.useCopper),
                btn -> {
                    config.useCopper = !config.useCopper;
                    config.clamp();
                    this.clearAndInit();
                }
        ).dimensions(leftX + (thirdW + 4) * 2, y, thirdW, h).build());

        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("option.nametag_autocraft.metal_priority", config.getMetalPriorityDisplay()),
                btn -> {
                    config.cycleMetalPriority();
                    btn.setMessage(Text.translatable("option.nametag_autocraft.metal_priority", config.getMetalPriorityDisplay()));
                }
        ).dimensions(leftX, y + step, w, h).build());

        this.addDrawableChild(ButtonWidget.builder(
                boolLabel("option.nametag_autocraft.auto_split", config.autoSplitIngots),
                btn -> {
                    config.autoSplitIngots = !config.autoSplitIngots;
                    btn.setMessage(boolLabel("option.nametag_autocraft.auto_split", config.autoSplitIngots));
                }
        ).dimensions(leftX, y + step * 2, w, h).build());

        this.addDrawableChild(new IntSlider(leftX, y + step * 3, w, h,
                1, 9, config.maxIngotsPerSplitBatch, "option.nametag_autocraft.split_batch",
                v -> config.maxIngotsPerSplitBatch = v));
    }

    private void buildLogisticsTab(int leftX, int y, int w, int h, int step) {
        this.addDrawableChild(new IntSlider(leftX, y, w, h,
                1, 5, config.scanRadiusBlocks, "option.nametag_autocraft.scan_radius",
                v -> config.scanRadiusBlocks = v));

        this.addDrawableChild(ButtonWidget.builder(
                boolLabel("option.nametag_autocraft.auto_swap_shulker", config.autoSwapFullShulker),
                btn -> {
                    config.autoSwapFullShulker = !config.autoSwapFullShulker;
                    btn.setMessage(boolLabel("option.nametag_autocraft.auto_swap_shulker", config.autoSwapFullShulker));
                }
        ).dimensions(leftX, y + step, w, h).build());

        this.addDrawableChild(ButtonWidget.builder(
                formatPosButton("button.nametag_autocraft.set_dock", config.hasOutputDock, config.getOutputDockPos()),
                btn -> {
                    BlockPos looked = getLookedBlockPos();
                    if (looked != null) {
                        config.setOutputDockPos(looked);
                        btn.setMessage(formatPosButton("button.nametag_autocraft.set_dock", true, looked));
                    }
                }
        ).dimensions(leftX, y + step * 2, w, h).build());

        this.addDrawableChild(ButtonWidget.builder(
                formatPosButton("button.nametag_autocraft.set_empty_chest", config.hasEmptyShulkerChest, config.getEmptyShulkerChestPos()),
                btn -> {
                    BlockPos looked = getLookedBlockPos();
                    if (looked != null) {
                        config.setEmptyShulkerChestPos(looked);
                        btn.setMessage(formatPosButton("button.nametag_autocraft.set_empty_chest", true, looked));
                    }
                }
        ).dimensions(leftX, y + step * 3, w, h).build());

        this.addDrawableChild(ButtonWidget.builder(
                formatPosButton("button.nametag_autocraft.set_full_chest", config.hasFullShulkerChest, config.getFullShulkerChestPos()),
                btn -> {
                    BlockPos looked = getLookedBlockPos();
                    if (looked != null) {
                        config.setFullShulkerChestPos(looked);
                        btn.setMessage(formatPosButton("button.nametag_autocraft.set_full_chest", true, looked));
                    }
                }
        ).dimensions(leftX, y + step * 4, w, h).build());

        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("button.nametag_autocraft.clear_positions"),
                btn -> {
                    config.clearFixedPositions();
                    this.clearAndInit();
                }
        ).dimensions(leftX, y + step * 5, w, h).build());
    }

    private void buildKeybindsTab(int leftX, int y, int w, int h, int step) {
        this.addDrawableChild(ButtonWidget.builder(
                boolLabel("option.nametag_autocraft.show_hud", config.showHud),
                btn -> {
                    config.showHud = !config.showHud;
                    btn.setMessage(boolLabel("option.nametag_autocraft.show_hud", config.showHud));
                }
        ).dimensions(leftX, y, w, h).build());

        this.addDrawableChild(ButtonWidget.builder(
                getHudPosText(),
                btn -> {
                    config.hudPosition = switch (config.hudPosition) {
                        case TOP_LEFT -> AutoCraftConfig.HudPosition.TOP_RIGHT;
                        case TOP_RIGHT -> AutoCraftConfig.HudPosition.BOTTOM_LEFT;
                        case BOTTOM_LEFT -> AutoCraftConfig.HudPosition.TOP_LEFT;
                    };
                    btn.setMessage(getHudPosText());
                }
        ).dimensions(leftX, y + step, w, h).build());

        this.addDrawableChild(ButtonWidget.builder(
                getKeybindButtonText("option.nametag_autocraft.key_toggle", NameTagAutoCraftMod.toggleKey),
                btn -> {
                    this.listeningKeybind = NameTagAutoCraftMod.toggleKey;
                    this.clearAndInit();
                }
        ).dimensions(leftX, y + step * 2 + 6, w, h).build());

        this.addDrawableChild(ButtonWidget.builder(
                getKeybindButtonText("option.nametag_autocraft.key_settings", NameTagAutoCraftMod.settingsKey),
                btn -> {
                    this.listeningKeybind = NameTagAutoCraftMod.settingsKey;
                    this.clearAndInit();
                }
        ).dimensions(leftX, y + step * 3 + 6, w, h).build());
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        if (this.listeningKeybind != null) {
            if (input.key() == GLFW.GLFW_KEY_ESCAPE) {
                this.listeningKeybind = null;
            } else {
                this.listeningKeybind.setBoundKey(InputUtil.fromKeyCode(input));
                KeyBinding.updateKeysByCode();
                if (this.client != null && this.client.options != null) {
                    this.client.options.write();
                }
                this.listeningKeybind = null;
            }
            this.clearAndInit();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean doubled) {
        if (this.listeningKeybind != null) {
            this.listeningKeybind.setBoundKey(InputUtil.Type.MOUSE.createFromCode(click.button()));
            KeyBinding.updateKeysByCode();
            if (this.client != null && this.client.options != null) {
                this.client.options.write();
            }
            this.listeningKeybind = null;
            this.clearAndInit();
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    private void saveTargetFieldIfPresent() {
        if (targetCountField != null) {
            try {
                String raw = targetCountField.getText().trim();
                config.targetCraftCount = raw.isEmpty() ? 0 : Integer.parseInt(raw);
            } catch (NumberFormatException ignored) {
                config.targetCraftCount = 0;
            }
        }
    }

    private Text getTurboButtonText() {
        Text state = Text.translatable(config.turboMode
                ? "state.nametag_autocraft.turbo_on"
                : "state.nametag_autocraft.turbo_off");
        return Text.translatable("option.nametag_autocraft.turbo_mode", state);
    }

    private Text getRunModeText() {
        Text modeName = config.runMode == AutoCraftConfig.RunMode.FULL_AFK_CYCLE
                ? Text.translatable("mode.nametag_autocraft.full_afk")
                : Text.translatable("mode.nametag_autocraft.craft_only");
        return Text.translatable("option.nametag_autocraft.run_mode", modeName);
    }

    private Text getHudPosText() {
        String key = switch (config.hudPosition) {
            case TOP_LEFT -> "hud_pos.nametag_autocraft.top_left";
            case TOP_RIGHT -> "hud_pos.nametag_autocraft.top_right";
            case BOTTOM_LEFT -> "hud_pos.nametag_autocraft.bottom_left";
        };
        return Text.translatable("option.nametag_autocraft.hud_position", Text.translatable(key));
    }

    private Text getKeybindButtonText(String labelKey, KeyBinding binding) {
        if (this.listeningKeybind == binding) {
            return Text.translatable("button.nametag_autocraft.press_key");
        }
        String label = Text.translatable(labelKey).getString();
        String boundName = binding.getBoundKeyLocalizedText().getString();
        return Text.literal(label + ": §e[" + boundName + "]");
    }

    private Text boolLabel(String key, boolean value) {
        Text state = Text.translatable(value ? "state.nametag_autocraft.on" : "state.nametag_autocraft.off");
        return Text.translatable(key, state);
    }

    private Text formatPosButton(String key, boolean hasPos, BlockPos pos) {
        String base = Text.translatable(key).getString();
        if (!hasPos) return Text.literal(base + ": §c[Chưa gán]");
        return Text.literal(base + ": §a[" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "]");
    }

    private BlockPos getLookedBlockPos() {
        if (this.client == null) return null;
        HitResult hit = this.client.crosshairTarget;
        if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
            return blockHit.getBlockPos().toImmutable();
        }
        return null;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        int centerX = this.width / 2;
        int panelW = 356;
        int leftX = centerX - panelW / 2;
        context.fill(leftX, 6, leftX + panelW, this.height - 4, 0xB80E121A);
        context.fill(leftX, 6, leftX + panelW, 8, config.turboMode ? 0xFFFFAA00 : 0xFF55FF55);

        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, centerX, 11, 0xFFFFFFFF);

        if (currentTab == Tab.GENERAL) {
            context.drawTextWithShadow(this.textRenderer,
                    Text.translatable("option.nametag_autocraft.target_count"),
                    centerX - 170, 78 + 22 * 2 + 5, 0xFFE0E0E0);
        } else if (currentTab == Tab.LOGISTICS) {
            BlockPos looked = getLookedBlockPos();
            String lookStr = (looked != null)
                    ? ("Khối đang nhìn: §a[" + looked.getX() + ", " + looked.getY() + ", " + looked.getZ() + "]")
                    : "Khối đang nhìn: §7(Hãy chỉ tâm chuột vào rương/bệ rồi mở Hub)";
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(lookStr), centerX, 78 + 22 * 6 + 4, 0xFFFFFFFF);
        }

        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Trạng thái: §a" + controller.getStatusText()
                        + " §7| Đã chế: §e" + controller.getCraftedCount()
                        + " §7| Shulker đầy: §d" + controller.getShulkersSwappedCount()),
                centerX, this.height - 40, 0xFFFFFFFF);
    }

    @FunctionalInterface
    private interface IntConsumer {
        void accept(int value);
    }

    private static class IntSlider extends SliderWidget {
        private final int min;
        private final int max;
        private final String translationKey;
        private final IntConsumer setter;

        public IntSlider(int x, int y, int width, int height, int min, int max, int initial,
                         String translationKey, IntConsumer setter) {
            super(x, y, width, height, Text.empty(), (initial - min) / (double) Math.max(1, max - min));
            this.min = min;
            this.max = max;
            this.translationKey = translationKey;
            this.setter = setter;
            updateMessage();
        }

        private int currentInt() {
            return min + (int) Math.round(this.value * (max - min));
        }

        @Override
        protected void updateMessage() {
            this.setMessage(Text.translatable(translationKey, currentInt()));
        }

        @Override
        protected void applyValue() {
            setter.accept(currentInt());
            updateMessage();
        }
    }
}
