package com.example.nametagautocraft;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public class NameTagAutoCraftMod implements ClientModInitializer {
    public static KeyBinding toggleKey;
    public static KeyBinding settingsKey;

    private static AutoCraftConfig config;
    private static AutoCraftController controller;

    @Override
    public void onInitializeClient() {
        config = AutoCraftConfig.load();
        controller = new AutoCraftController(config);

        KeyBinding.Category category = KeyBinding.Category.create(net.minecraft.util.Identifier.of("nametag_autocraft", "main"));
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.nametag_autocraft.toggle",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_R,
                category
        ));

        settingsKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.nametag_autocraft.open_settings",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_O,
                category
        ));

        HudRenderCallback.EVENT.register((drawContext, renderTickCounter) ->
                AutoCraftHudOverlay.render(drawContext, config, controller));

        net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof net.minecraft.client.gui.screen.ingame.HandledScreen<?>)
                net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents.afterKeyPress(screen).register((sc, key) -> {
                    if (controller.isRunning() && toggleKey.matchesKey(key)) controller.stop(client, "Đã dừng.");
                });
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleKey.wasPressed()) {
                controller.toggle(client);
            }
            while (settingsKey.wasPressed()) {
                if (client.currentScreen == null || client.currentScreen instanceof InventoryScreen) {
                    client.setScreen(new AutoCraftConfigScreen(client.currentScreen, config, controller));
                }
            }
            controller.onClientTick(client);
        });
    }
}
