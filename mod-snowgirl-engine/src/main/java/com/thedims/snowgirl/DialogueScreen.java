package com.thedims.snowgirl;

import com.thedims.snowgirl.LogicGraph.Effect;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.List;

final class DialogueScreen extends Screen {
    private final List<Effect> options;
    private int start, rows;

    DialogueScreen(List<Effect> options) {
        super(Component.literal("选择回答"));
        this.options = options;
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { Playback.stop(); }
    @Override public void renderBackground(GuiGraphics g, int x, int y, float partial) { }

    @Override protected void init() {
        rows = Math.clamp((height / 2 - 28) / 22, 1, 9);
        start = start / rows * rows;
        int w = Math.min(width - 24, 424), x = (width - w) / 2, y = height / 2;
        for (int i = 0; i < rows && start+i < options.size(); i++, y += 22) {
            int index = start + i;
            String text = (i+1) + ". " + options.get(index).value().raw();
            boolean clipped = font.width(text) > w-12;
            String label = clipped ? font.plainSubstrByWidth(text, w-24) + "…" : text;
            var button = Button.builder(Component.literal(label), b -> Dialogue.choose(this, index)).bounds(x,y,w,20);
            if (clipped) button.tooltip(Tooltip.create(Component.literal(text)));
            addRenderableWidget(button.build());
        }
        if (start > 0) page(x, y, "上一页", -rows);
        if (start + rows < options.size()) page(x+w-70, y, "下一页", rows);
    }
    private void page(int x, int y, String label, int delta) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> {
            start += delta;
            rebuildWidgets();
        }).bounds(x,y,70,20).build());
    }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        int row = key - 49;
        if (row >= 0 && row < rows && start + row < options.size()) {
            Dialogue.choose(this, start + row);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
