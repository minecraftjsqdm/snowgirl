package com.thedims.snowgirl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.thedims.snowgirl.LogicGraph.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import java.util.List;
import java.util.Map;

/** Playback advances until waiting(), pauses at tick(), and resets on stop or discontinuous seek. */
public final class Dialogue {
    private static LogicGraph graph;
    private static Map<String,Value> context = Map.of();
    private static Effect line;
    private static List<Effect> options = List.of();
    private static Screen parent;
    private static DialogueScreen screen;

    private Dialogue() {}
    public static boolean waiting() { return !options.isEmpty(); }
    public static long tick() { return options.getFirst().tick(); }

    public static Result advance(LogicGraph logic, long first, int count, Map<String,Value> values) {
        if (logic != graph) reset();
        if (waiting()) return new Result(List.of(), List.of());
        graph = logic;
        context = Map.copyOf(values);
        Result result = logic.advance(first, count, context);
        if (result.success()) present(result, false);
        return result;
    }

    private static void present(Result result, boolean continuation) {
        for (Effect e : result.effects()) switch (e.op()) {
            case FORMAL, BUBBLE, SUBTITLE -> line = e;
            case PHYSICS_START, PHYSICS_STOP -> Playback.physics((String)e.value().raw(),e.tick(),e.op()==Op.PHYSICS_START);
            case EMIT -> {
                // Playback handles legacy timeline EMIT; continuations run outside its frame loop.
                if (e.value().type() == Type.STRING) line = continuation
                        ? new Effect(e.tick(), e.node(), Op.SUBTITLE, e.value(), null) : null;
            }
            default -> { }
        }
        options = result.effects().stream().filter(Effect::blocks).toList();
        if (waiting()) {
            Minecraft mc = Minecraft.getInstance();
            if (screen == null) parent = mc.screen;
            screen = new DialogueScreen(options);
            mc.setScreen(screen);
        }
    }

    static void choose(DialogueScreen source, int index) {
        if (source != screen || Minecraft.getInstance().screen != source || index < 0 || index >= options.size()) return;
        try {
            Effect selected = options.get(index);
            Result result = graph.follow(selected, context);
            if (!result.success()) throw new IllegalArgumentException(result.errors().getFirst().toString());
            if (selected.op() == Op.END_ANSWER || selected.op() == Op.WAIT) line = null;
            present(result, true);
            if (!waiting()) {
                closeScreen();
                Playback.resume();
            }
        } catch (RuntimeException ex) { Playback.error(ex); }
    }

    private static void closeScreen() {
        if (screen != null && Minecraft.getInstance().screen == screen) Minecraft.getInstance().setScreen(parent);
        screen = null;
        parent = null;
    }
    public static void reset() {
        options = List.of();
        graph = null;
        context = Map.of();
        line = null;
        closeScreen();
    }

    private static boolean visible(long time) {
        return line != null && time >= line.tick() && (time - line.tick() < 40 || waiting() && line.tick() == tick());
    }
    public static void render(GuiGraphics g, long time) {
        if (waiting() && Minecraft.getInstance().screen == null) Minecraft.getInstance().setScreen(screen);
        if (!visible(time) || line.op() == Op.BUBBLE) return;
        Font font = Minecraft.getInstance().font;
        int w = g.guiWidth(), h = g.guiHeight();
        boolean formal = line.op() == Op.FORMAL;
        int half = Math.min(w / 2 - 12, formal ? 212 : 280);
        var lines = font.split(Component.literal((String)line.value().raw()), 2 * half - 20);
        int bottom = waiting() ? h / 2 - 8 : h - h / 10 - 6;
        int count = Math.min(lines.size(), Math.max(1, (bottom - 20) / 11));
        int y = bottom - count * 11 - 6;
        if (formal) {
            g.fill(w/2-half, y-7, w/2+half, bottom, 0xe5131c2b);
            g.renderOutline(w/2-half, y-7, half*2, bottom-y+7, 0xff9ecdf5);
        }
        for (int i = 0; i < count; i++, y += 11) {
            if (formal) g.drawString(font, lines.get(i), w/2-half+10, y, 0xffffff);
            else g.drawCenteredString(font, lines.get(i), w/2, y, 0xffffff);
        }
    }

    /** Call at actor feet, before applying actor rotation and scale. */
    public static void bubble(PoseStack stack, MultiBufferSource buf, long time, int actor) {
        if (!visible(time) || line.op() != Op.BUBBLE || line.actor() != actor) return;
        Minecraft mc = Minecraft.getInstance();
        var lines = mc.font.split(Component.literal((String)line.value().raw()), 160);
        stack.pushPose();
        try {
            stack.translate(0, 2.25, 0);
            stack.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            stack.scale(.025f, -.025f, .025f);
            int y = -11 * lines.size();
            for (var row : lines) {
                mc.font.drawInBatch(row, -mc.font.width(row)/2f, y, 0xffffffff, false,
                        stack.last().pose(), buf, Font.DisplayMode.NORMAL, 0xd018263b, LightTexture.FULL_BRIGHT);
                y += 11;
            }
        } finally { stack.popPose(); }
    }
}
