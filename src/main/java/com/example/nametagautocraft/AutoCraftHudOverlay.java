package com.example.nametagautocraft;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;

public class AutoCraftHudOverlay {

    public static void render(DrawContext context, AutoCraftConfig config, AutoCraftController controller) {
        if (!config.showHud) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.options.hudHidden) return;

        TextRenderer tr = client.textRenderer;
        List<String> lines = new ArrayList<>();
        String statusPrefix = controller.isRunning() ? "§a● ĐANG CHẠY" : "§7○ ĐANG TẮT";
        String modeLabel = config.runMode == AutoCraftConfig.RunMode.FULL_AFK_CYCLE ? "Treo toàn phần" : "Chỉ Craft";
        String speedLabel = config.turboMode ? "§6SIÊU TỐC" : "§bTreo ngủ";

        lines.add("§6[Auto-Craft Name Tag] " + statusPrefix + " §7| " + speedLabel);
        lines.add("§fChế độ: §b" + modeLabel + " §7| §fƯu tiên: §e" + config.getMetalPriorityDisplay());
        lines.add("§fTrạng thái: §a" + controller.getStatusText());

        String targetStr = config.targetCraftCount > 0 ? ("/" + config.targetCraftCount) : "";
        lines.add("§fĐã tạo: §e" + controller.getCraftedCount() + targetStr
                + " §7(" + controller.getCraftsPerMinute() + "/phút) §7| §fShulker đầy: §d" + controller.getShulkersSwappedCount());

        int maxWidth = 0;
        for (String line : lines) {
            maxWidth = Math.max(maxWidth, tr.getWidth(line));
        }

        int padding = 6;
        int lineHeight = 11;
        int boxWidth = maxWidth + padding * 2;
        int boxHeight = lines.size() * lineHeight + padding * 2 - 2;

        int screenW = client.getWindow().getScaledWidth();
        int screenH = client.getWindow().getScaledHeight();

        int x = 8;
        int y = 8;
        if (config.hudPosition == AutoCraftConfig.HudPosition.TOP_RIGHT) {
            x = screenW - boxWidth - 8;
            y = 8;
        } else if (config.hudPosition == AutoCraftConfig.HudPosition.BOTTOM_LEFT) {
            x = 8;
            y = screenH - boxHeight - 38;
        }

        context.fill(x, y, x + boxWidth, y + boxHeight, 0x9010141C);
        int barColor = config.turboMode ? 0xFFFFAA00 : (controller.isRunning() ? 0xFF55FF55 : 0xFF888888);
        context.fill(x, y, x + 2, y + boxHeight, barColor);

        for (int i = 0; i < lines.size(); i++) {
            context.drawTextWithShadow(tr, lines.get(i), x + padding + 2, y + padding + i * lineHeight, 0xFFFFFFFF);
        }
    }
}
