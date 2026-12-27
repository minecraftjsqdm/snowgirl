package com.thedims.snowgirl;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.TypeAdapter;
import com.google.gson.annotations.JsonAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import java.io.StringReader;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** 调用方提供可信的作者包标识；演出包声明的需求不等于授权。 */
public final class PerformancePermissions {
    private static final Gson JSON = new Gson();
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_.:-]{0,127}");
    private static final int MAX_PACKAGES = 4096;

    public enum Capability {
        visual, camera, playerControl, worldChange, items, commands, externalApi;

        public boolean clientOnly() {
            return this == visual || this == camera;
        }
    }

    private static boolean validId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    /** 一份文档只表示一个授权来源。来源由宿主决定，不能由 JSON 指定。 */
    @JsonAdapter(value = DocumentAdapter.class, nullSafe = false)
    public record Document(Map<String, Set<Capability>> packages) {
        public Document {
            if (packages.size() > MAX_PACKAGES) throw new IllegalArgumentException("Too many packages");
            var copy = new TreeMap<String, Set<Capability>>();
            packages.forEach((id, grants) -> {
                if (!validId(id)) throw new IllegalArgumentException("Invalid package id");
                if (!grants.isEmpty()) copy.put(id, Collections.unmodifiableSet(EnumSet.copyOf(grants)));
            });
            packages = Collections.unmodifiableMap(copy);
        }

        public boolean has(String id, Capability cap) {
            return validId(id) && cap != null && packages.getOrDefault(id, Set.of()).contains(cap);
        }

        private Document change(String id, Capability cap, boolean grant) {
            if (!validId(id) || cap == null) throw new IllegalArgumentException("Invalid grant");
            if (has(id, cap) == grant) return this;
            var updated = new TreeMap<>(packages);
            var caps = EnumSet.noneOf(Capability.class);
            caps.addAll(packages.getOrDefault(id, Set.of()));
            if (grant) caps.add(cap); else caps.remove(cap);
            if (caps.isEmpty()) updated.remove(id); else updated.put(id, caps);
            return new Document(updated);
        }

        public String toJson() { return JSON.toJson(this); }

        public static Document fromJson(String json) {
            if (json == null || json.length() > 1_000_000) throw new IllegalArgumentException("Invalid document size");
            try (var in = new JsonReader(new StringReader(json))) {
                Document result = new DocumentAdapter().read(in);
                if (in.peek() != JsonToken.END_DOCUMENT) throw new IllegalArgumentException("Trailing data");
                return result;
            } catch (IOException | JsonParseException | IllegalStateException e) {
                throw new IllegalArgumentException("Invalid permission document", e);
            }
        }
    }

    /** 按固定结构流式读取，避免重复键被后值覆盖。 */
    public static final class DocumentAdapter extends TypeAdapter<Document> {
        @Override public void write(JsonWriter out, Document doc) throws IOException {
            out.beginObject().name("version").value(1).name("packages").beginObject();
            for (var entry : doc.packages.entrySet()) {
                out.name(entry.getKey()).beginArray();
                for (Capability cap : entry.getValue()) out.value(cap.name());
                out.endArray();
            }
            out.endObject().endObject();
        }

        @Override public Document read(JsonReader in) throws IOException {
            boolean lenient = in.isLenient();
            in.setLenient(false);
            try {
                boolean version = false, packages = false;
                var grants = new TreeMap<String, Set<Capability>>();
                in.beginObject();
                while (in.hasNext()) {
                    switch (in.nextName()) {
                        case "version" -> {
                            if (version || in.peek() != JsonToken.NUMBER || !"1".equals(in.nextString()))
                                throw new JsonParseException("Invalid or duplicate version");
                            version = true;
                        }
                        case "packages" -> {
                            if (packages) throw new JsonParseException("Duplicate packages");
                            packages = true;
                            in.beginObject();
                            while (in.hasNext()) {
                                String id = in.nextName();
                                if (!validId(id) || grants.containsKey(id) || grants.size() >= MAX_PACKAGES)
                                    throw new JsonParseException("Invalid or duplicate package");
                                var caps = EnumSet.noneOf(Capability.class);
                                in.beginArray();
                                while (in.hasNext()) {
                                    if (in.peek() != JsonToken.STRING || !caps.add(Capability.valueOf(in.nextString())))
                                        throw new JsonParseException("Invalid or duplicate permission");
                                }
                                in.endArray();
                                grants.put(id, caps);
                            }
                            in.endObject();
                        }
                        default -> throw new JsonParseException("Unknown document field");
                    }
                }
                in.endObject();
                if (!version || !packages) throw new JsonParseException("Incomplete document");
                return new Document(grants);
            } finally {
                in.setLenient(lenient);
            }
        }
    }

    private static final Document NONE = new Document(Map.of());
    private final Document local;
    private final Document server;
    private final boolean exited;

    private PerformancePermissions(Document local, Document server, boolean exited) {
        this.local = Objects.requireNonNull(local);
        this.server = Objects.requireNonNullElse(server, NONE);
        this.exited = exited;
    }

    public static PerformancePermissions empty() { return new PerformancePermissions(NONE, NONE, false); }
    public static PerformancePermissions fromJson(String json) {
        return new PerformancePermissions(Document.fromJson(json), NONE, false);
    }
    public Document document() { return local; }
    public boolean isExited() { return exited; }

    /** 仅由可信宿主注入当前服务器的授权；断开连接时传 null 清除。 */
    public PerformancePermissions withServerGrants(Document trusted) {
        return new PerformancePermissions(local, trusted, exited);
    }

    public boolean allowsClient(String id, Capability cap) {
        return !exited && cap != null && cap.clientOnly() && local.has(id, cap);
    }

    public boolean allowsAction(String id, Capability cap) {
        return !exited && cap != null && !cap.clientOnly() && local.has(id, cap) && server.has(id, cap);
    }

    public boolean allows(String id, Capability cap) {
        return allowsClient(id, cap) || allowsAction(id, cap);
    }

    public boolean allowsName(String id, String name) {
        if (name == null) return false;
        try { return allows(id, Capability.valueOf(name)); }
        catch (IllegalArgumentException unknown) { return false; }
    }

    public PerformancePermissions grantPackage(String id, Capability cap) {
        return new PerformancePermissions(local.change(id, cap, true), server, exited);
    }

    public PerformancePermissions revokePackage(String id, Capability cap) {
        return new PerformancePermissions(local.change(id, cap, false), server, exited);
    }

    public PerformancePermissions revokeServer(String id, Capability cap) {
        return withServerGrants(server.change(id, cap, false));
    }

    public PerformancePermissions revoke(String id, Capability cap) {
        return revokePackage(id, cap).revokeServer(id, cap);
    }

    /** 与撤销一样，宿主必须替换旧快照。退出后的快照始终拒绝，持久授权不变。 */
    public PerformancePermissions emergencyExit() {
        return exited ? this : new PerformancePermissions(local, NONE, true);
    }

    /** 仅供服务端主线程使用。授权和完成条件均须读取当前服务端事实。 */
    public record Rule<P>(Set<Capability> actions, long minimumTicks, long timeoutTicks,
                          java.util.function.Predicate<P> authorized,
                          java.util.function.Predicate<P> completed,
                          java.util.function.Consumer<P> onVerified) {
        public Rule {
            actions = Set.copyOf(actions);
            if (actions.isEmpty() || actions.stream().anyMatch(Capability::clientOnly)
                    || minimumTicks < 1 || timeoutTicks <= minimumTicks)
                throw new IllegalArgumentException("Invalid server rule");
            Objects.requireNonNull(authorized);
            Objects.requireNonNull(completed);
            Objects.requireNonNull(onVerified);
        }
    }

    static final class Registry<P> {
        private final Map<String, Rule<P>> rules = new TreeMap<>();

        void register(String id, Rule<P> rule) {
            if (!validId(id)) throw new IllegalArgumentException("Invalid scene id");
            // 每次注册产生新身份，撤销后重新注册同一规则也不能恢复旧票据。
            rules.put(id, new Rule<>(rule.actions, rule.minimumTicks, rule.timeoutTicks,
                    rule.authorized, rule.completed, rule.onVerified));
        }

        void revoke(String id) { rules.remove(id); }
        boolean registered(String id) { return rules.containsKey(id); }

        Ticket begin(String id, P player, long start) {
            Rule<P> rule = rules.get(id);
            if (rule == null || !rule.authorized.test(player) || rules.get(id) != rule) return null;
            return new Ticket(id, player, start, rule);
        }

        final class Ticket {
            final String id;
            final P player;
            final long start;
            final Rule<P> rule;
            private boolean consumed, accepted;

            void accept(P sender, String scene, long tick) {
                if (!consumed && sender == player && id.equals(scene) && tick == start) accepted = true;
            }

            private Ticket(String id, P player, long start, Rule<P> rule) {
                this.id = id;
                this.player = player;
                this.start = start;
                this.rule = rule;
            }

            boolean finish(P sender, String scene, long tick, String op, long now) {
                if (consumed || sender != player || !id.equals(scene) || tick != start) return false;
                consumed = true;
                long elapsed = now - start;
                if (!accepted || !"done".equals(op) || now < start || elapsed < rule.minimumTicks || elapsed > rule.timeoutTicks
                        || rules.get(id) != rule || !rule.authorized.test(player)
                        || !rule.completed.test(player) || rules.get(id) != rule) return false;
                rule.onVerified.accept(player);
                return true;
            }
        }
    }

    public static void main(String[] args) {
        String id = "author.demo";
        var all = EnumSet.allOf(Capability.class);
        var trusted = new Document(Map.of(id, all));
        all.clear();
        var local = empty();
        for (Capability cap : Capability.values()) local = local.grantPackage(id, cap);
        var both = local.withServerGrants(trusted);
        var stopped = both.emergencyExit().withServerGrants(trusted);
        for (Capability cap : Capability.values()) {
            boolean client = cap == Capability.visual || cap == Capability.camera;
            check(local.allows(id, cap) == client, "local policy");
            check(!empty().withServerGrants(trusted).allows(id, cap), "missing local grant");
            check(both.allowsAction(id, cap) != client && both.allowsClient(id, cap) == client, "routing");
            check(both.allowsName(id, cap.name()) && !both.allows("other", cap), "package isolation");
            check(!both.revokePackage(id, cap).allows(id, cap), "local revoke");
            check(both.revokeServer(id, cap).allows(id, cap) == client, "server revoke");
            check(!both.revoke(id, cap).allows(id, cap) && !stopped.allows(id, cap), "exit or revoke");
        }
        check(!both.allowsName(id, "COMMANDS") && !both.allows(id, null), "unknown capability");
        String json = both.document().toJson();
        check(!fromJson(json).allows(id, Capability.commands), "server authority must not persist");
        check(JSON.fromJson(json, Document.class).equals(trusted), "Gson round trip");
        check(Document.fromJson("{\"packages\":{\"z\":[\"items\",\"camera\"],\"a\":[\"visual\"]},\"version\":1}")
                .toJson().equals("{\"version\":1,\"packages\":{\"a\":[\"visual\"],\"z\":[\"camera\",\"items\"]}}"), "canonical order");
        for (String invalid : new String[]{"null", json + "{}", json.replace("visual", "unknown"),
                json.replace("visual", "camera"), json.replace("version", "serverGrants"),
                json.replace("\"packages\"", "\"serverGrants\":{},\"packages\""),
                json.replace("\"version\"", "\"version\":1,\"version\""), json.replace(id, "bad id")}) {
            try { fromJson(invalid); throw new AssertionError("Invalid document accepted"); }
            catch (IllegalArgumentException expected) { /* closed */ }
        }
        checkServerRules(id);
        System.out.println("PerformancePermissions regression checks passed");
    }

    private static void checkServerRules(String id) {
        var registry = new Registry<Object>();
        var player = new Object();
        boolean[] facts = {false, false};
        int[] calls = {0};
        var rule = new Rule<Object>(Set.of(Capability.items), 20, 100,
                p -> facts[0], p -> facts[1], p -> calls[0]++);
        check(registry.begin(id, player, 10) == null, "unregistered");
        registry.register(id, rule);
        check(registry.begin(id, player, 10) == null, "initial denial");
        facts[0] = true;
        java.util.function.Supplier<Registry<Object>.Ticket> start = () -> {
            var ticket = registry.begin(id, player, 10);
            ticket.accept(player, id, 10);
            return ticket;
        };
        check(!start.get().finish(player, id, 10, "done", 30), "no server progress");
        facts[1] = true;
        check(!registry.begin(id, player, 10).finish(player, id, 10, "done", 30), "missing consent");
        var denied = start.get();
        facts[0] = false;
        check(!denied.finish(player, id, 10, "done", 30), "qualification changed");
        facts[0] = true;
        var stale = start.get();
        registry.revoke(id);
        registry.register(id, rule);
        check(!stale.finish(player, id, 10, "done", 30), "revoked then registered");
        for (String op : new String[]{"skip", "error"}) {
            var cancelled = start.get();
            check(!cancelled.finish(player, id, 10, op, 30)
                    && !cancelled.finish(player, id, 10, "done", 31), "cancelled");
        }
        check(!start.get().finish(player, id, 10, "done", 29), "early");
        check(!start.get().finish(player, id, 10, "done", 111), "expired");
        var valid = start.get();
        check(!valid.finish(new Object(), id, 10, "done", 30)
                && !valid.finish(player, "other", 10, "done", 30)
                && !valid.finish(player, id, 11, "done", 30) && calls[0] == 0, "session binding");
        check(valid.finish(player, id, 10, "done", 30)
                && !valid.finish(player, id, 10, "done", 31) && calls[0] == 1, "exactly once");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
