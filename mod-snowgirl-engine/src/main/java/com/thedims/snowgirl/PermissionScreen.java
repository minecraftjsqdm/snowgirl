package com.thedims.snowgirl;

import com.thedims.snowgirl.PerformancePermissions.Capability;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class PermissionScreen extends Screen {
    // 仅在网络分发同步调用 Playback.receive -> ask 期间可见。
    private static Engine.Signal incoming;
    private final Engine.Signal request;
    private final Screen parent;

    static void receiveAuthorized(Engine.Signal signal) {
        incoming = signal;
        try {
            Playback.receive(new Engine.Signal("play", signal.id(), signal.tick(), signal.cast()));
        } finally {
            incoming = null;
        }
    }

    private static PerformancePermissions consent(PerformancePermissions base, Engine.Signal signal) {
        var grants = java.util.EnumSet.noneOf(Capability.class);
        for (String name : signal.op().substring("authorized:".length()).split(",", -1)) {
            var cap = Capability.valueOf(name);
            if (cap.clientOnly() || !grants.add(cap)) throw new IllegalArgumentException("Invalid grant");
            base = base.grantPackage(signal.id(), cap);
        }
        return base.withServerGrants(new PerformancePermissions.Document(java.util.Map.of(signal.id(), grants)));
    }
    private final Scene show;
    private final Runnable accept, deny;
    private PerformancePermissions policy;
    private String id;
    private boolean resolved;
    private PlaybackDependencies report;
    private PlaybackDependencies.Choice choice;
    private int issue;

    private PermissionScreen(String id, Scene show, Runnable accept, Runnable deny, PerformancePermissions policy) {
        super(Component.literal(show == null ? "雪羽 · 演出授权管理" : "雪羽 · 演出授权请求"));
        this.request = show == null ? null : incoming;
        this.parent = Minecraft.getInstance().screen;
        this.id = id;
        this.show = show;
        this.accept = accept;
        this.deny = deny;
        this.policy = policy;
    }

    private static Path file() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config/snowgirl-permissions.json");
    }

    private static PerformancePermissions load() throws IOException {
        Path path = file();
        if (Files.notExists(path)) return PerformancePermissions.empty();
        if (Files.size(path) > 1_000_000) throw new IOException("Permission document too large");
        return PerformancePermissions.fromJson(Files.readString(path));
    }

    private static void save(PerformancePermissions next) throws IOException {
        Path path = file();
        Files.createDirectories(path.getParent());
        Path temp = Files.createTempFile(path.getParent(), "snowgirl-permissions-", ".tmp");
        try {
            Files.writeString(temp, next.document().toJson());
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static void message(String text) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.literal("雪羽：" + text), false);
    }

    // Playback 始终创建镜头，包内声明只能追加需求，不能省略基础权限。
    private static boolean allowed(PerformancePermissions policy, String id, Scene show) {
        return policy.allowsClient(id, Capability.visual) && policy.allowsClient(id, Capability.camera)
                && show != null && show.requiredCapabilities != null
                && show.requiredCapabilities.stream().allMatch(name -> policy.allowsName(id, name));
    }

    private static PerformancePermissions grant(PerformancePermissions policy, String id) {
        return policy.grantPackage(id, Capability.visual).grantPackage(id, Capability.camera);
    }

    public static void ask(String id, Scene show, Runnable accept, Runnable deny) {
        var mc = Minecraft.getInstance();
        if (mc.screen instanceof PermissionScreen || mc.player == null) {
            deny.run();
            return;
        }
        PerformancePermissions policy;
        try {
            policy = load();
            // 用独立快照验证包标识及需求，绝不将客户端文件作为服务器授权。
            var candidate = grant(PerformancePermissions.empty(), id);
            if (incoming != null && id.equals(incoming.id())) candidate = consent(candidate, incoming);
            if (!allowed(candidate, id, show)) {
                message("演出需要未获服务器授权或未知的能力，已拒绝");
                policy = policy.emergencyExit();
            }
        } catch (IOException | IllegalArgumentException | SecurityException ex) {
            message("包标识或权限文件无效，已拒绝");
            deny.run();
            return;
        }
        if (policy.isExited()) { deny.run(); return; }
        var screen = new PermissionScreen(id, show, accept, deny, policy);
        screen.report = PlaybackDependencies.scan(show);
        if (screen.report.issues.isEmpty()) {
            screen.choice = PlaybackDependencies.Choice.CONTINUE;
            if (screen.request == null && allowed(policy, id, show)) { start(accept); return; }
        }
        mc.setScreen(screen);
    }

    private void choose(PlaybackDependencies.Choice value) {
        if (resolved || choice != null) return;
        choice = value;
        if (request == null && allowed(policy, id, show)) allow(false);
        else rebuildWidgets();
    }

    private static void start(Runnable accept) {
        try {
            accept.run();
        } catch (RuntimeException ex) {
            Playback.error(ex);
            message("演出启动异常，已退出并恢复视角");
        }
    }

    public static void manage() {
        var mc = Minecraft.getInstance();
        if (mc.screen instanceof PermissionScreen) return;
        PerformancePermissions policy;
        try {
            policy = load();
        } catch (IOException | IllegalArgumentException | SecurityException ex) {
            message("读取授权失败，请检查 snowgirl-permissions.json");
            policy = PerformancePermissions.empty().emergencyExit();
        }
        mc.setScreen(new PermissionScreen(null, null, null, null, policy));
    }

    private List<String> packages() {
        return List.copyOf(policy.document().packages().keySet());
    }

    private void select(int delta) {
        var ids = packages();
        if (!ids.isEmpty()) id = ids.get(Math.floorMod(ids.indexOf(id) + delta, ids.size()));
    }

    private void revoke() {
        if (resolved || id == null) return;
        try {
            var next = load();
            for (var cap : Capability.values()) next = next.revokePackage(id, cap);
            save(next);
            policy = next;
        } catch (IOException | IllegalArgumentException | SecurityException ex) {
            message("撤销失败，请检查权限文件");
            return;
        }
        if (Playback.request != null && id.equals(Playback.request.id())) Playback.stop();
        id = null;
        rebuildWidgets();
        message("已撤销该演出包的持久授权");
    }

    private void allow(boolean remember) {
        if (resolved) return;
        var candidate = grant(PerformancePermissions.empty(), id);
        if (request != null) candidate = consent(candidate, request);
        boolean approved = minecraft.player != null && allowed(candidate, id, show);
        if (approved && remember) {
            try {
                save(grant(load(), id));
            } catch (IOException | IllegalArgumentException | SecurityException ex) {
                message("保存授权失败，已拒绝本次演出");
                approved = false;
            }
        }
        finish(approved, true);
    }

    private void finish(boolean approved, boolean restoreScreen) {
        if (resolved) return;
        resolved = true; // setScreen 会同步触发 removed；外部替换屏幕时不抢回焦点。
        if (!approved) policy = policy.emergencyExit();
        if (restoreScreen && minecraft.screen == this) minecraft.setScreen(parent);
        if (show == null) return;
        if (!approved) { deny.run(); return; }
        start(() -> {
            StudioAssets.select(show, report, choice);
            accept.run();
            if (request != null && Playback.request != null && request.id().equals(Playback.request.id())
                    && request.tick() == Playback.request.tick()) {
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                        new Engine.Signal("consent", request.id(), request.tick()));
            }
        });
    }

    @Override public void onClose() { finish(false, true); }
    @Override public void removed() { finish(false, false); }
    @Override public boolean isPauseScreen() { return false; }

    private void button(String text, int x, int y, int w, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(text), b -> action.run()).bounds(x, y, w, 20).build());
    }

    @Override protected void init() {
        int x = width / 2, y = height / 2;
        button("演出画质：" + StudioAssets.qualityName(), x - 110, y + 74, 220, () -> {
            StudioAssets.cycleQuality();
            rebuildWidgets();
        });
        if (show != null && choice == null) {
            int count = report.issues.size();
            button("上一项", x - 110, y - 24, 65, () -> issue = Math.floorMod(issue - 1, count));
            button("下一项", x + 45, y - 24, 65, () -> issue = (issue + 1) % count);
            button("继续（重试）", x - 110, y + 25, 108, () -> choose(PlaybackDependencies.Choice.CONTINUE));
            button("替换为占位块", x + 2, y + 25, 108, () -> choose(PlaybackDependencies.Choice.REPLACE));
            button("忽略缺失画面", x - 110, y + 49, 108, () -> choose(PlaybackDependencies.Choice.IGNORE));
            button("取消播放", x + 2, y + 49, 108, this::onClose);
            return;
        }
        if (show != null) {
            button("拒绝", x - 100, y + 50, 200, this::onClose);
            button("允许一次", x - 100, y + 2, 200, () -> allow(false));
            if (request == null) button("持久授权此包（跨服务器）", x - 100, y + 26, 200, () -> allow(true));
            return;
        }
        if (id == null) select(1);
        if (id != null) {
            button("上一包", x - 110, y + 2, 60, () -> select(-1));
            button("撤销此包", x - 46, y + 2, 92, this::revoke);
            button("下一包", x + 50, y + 2, 60, () -> select(1));
        }
        button("紧急退出演出并恢复视角", x - 110, y + 26, 220, () -> {
            Playback.stop();
            onClose();
        });
        button("返回", x - 110, y + 50, 220, this::onClose);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = width / 2, y = height / 2;
        if (show != null && choice == null) {
            g.drawCenteredString(font, "缺失依赖 · " + font.plainSubstrByWidth(id, width - 100), x, y - 89, 0xFFCC88);
            g.drawCenteredString(font, report.live ? "实时绑定或定位可能失效，真实逻辑照常执行" : "仅处理表现资源，剧情与真实逻辑不变", x, y - 75, 0xFFDD99);
            int line = y - 60;
            for (var part : font.split(Component.literal(report.issues.get(issue)), width - 24)) {
                if (line + font.lineHeight > y - 24) break;
                g.drawCenteredString(font, part, x, line, 0xFFFFFF);
                line += font.lineHeight;
            }
            g.drawCenteredString(font, (issue + 1) + " / " + report.issues.size(), x, y - 18, 0xFFFFFF);
            g.drawCenteredString(font, "重试仍缺失时显示红色标记，忽略则隐藏", x, y + 1, 0x99DDFF);
            g.drawCenteredString(font, "替换使用石块；缺失声音静音", x, y + 13, 0x99DDFF);
            return;
        }
        g.drawCenteredString(font, title, x, y - 76, 0xFFFFFF);
        if (id == null) {
            g.drawCenteredString(font, policy.isExited() ? "读取授权失败" : "暂无持久授权", x, y - 36, 0xFFCC88);
            return;
        }
        int line = y - 60;
        for (var part : font.split(Component.literal(id), width - 24)) {
            g.drawCenteredString(font, part, x, line, 0x99DDFF);
            line += font.lineHeight;
        }
        String detail = show != null ? "显示演出画面（visual）并接管镜头（camera）"
                : "画面：" + (policy.allowsClient(id, Capability.visual) ? "已授权" : "未授权")
                + "  镜头：" + (policy.allowsClient(id, Capability.camera) ? "已授权" : "未授权");
        if (request != null) {
            String actions = request.op().substring("authorized:".length());
            g.drawCenteredString(font, "本次服务器动作：" + actions, x, y - 26, 0xFFCC88);
        }
        g.drawCenteredString(font, detail, x, y - 14, 0xFFDD99);
    }
}
