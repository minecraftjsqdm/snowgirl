package com.thedims.snowgirl;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.GeckoLibCache;
import static com.thedims.snowgirl.Playback.mc;

/** Client-only snapshot. Never remove tracks: camera targets and parent transforms still use them. */
final class PlaybackDependencies {
    enum Choice { CONTINUE, REPLACE, IGNORE }
    final Set<Scene.Track> visuals = new HashSet<>();
    final Set<Scene.Cue> sounds = new HashSet<>();
    final List<String> issues = new ArrayList<>();
    boolean live;

    static PlaybackDependencies scan(Scene scene) {
        var report = new PlaybackDependencies();
        var missing = new LinkedHashSet<String>();
        if (!scene.anchorEntity.isEmpty()) {
            boolean found = false;
            if (mc().level != null) for (var entity : mc().level.entitiesForRendering()) {
                if (BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().equals(scene.anchorEntity)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                report.live = true;
                missing.add("锚点未加载，将以玩家定位：" + scene.anchorEntity);
            }
        }
        for (var track : scene.tracks) {
            if ("camera".equals(track.kind) || "bone".equals(track.kind)) continue;
            boolean live = !"virtual".equals(track.bindingKind);
            if (!live && track.visibilityPaused) continue;
            String issue = Scene.unknownVisual(track) ? "未知类型 " + track.name + " (" + track.kind + "/" + track.objectKind + ")" : check(track);
            if (issue == null) continue;
            if (live) report.live = true;
            else report.visuals.add(track);
            missing.add((live ? "实时绑定：" : "画面：") + issue);
        }
        for (var cue : scene.cues) {
            if (!"sound".equals(cue.type())) continue;
            var id = parse(cue.value());
            if (id == null || !BuiltInRegistries.SOUND_EVENT.containsKey(id) || mc().getSoundManager().getSoundEvent(id) == null) {
                report.sounds.add(cue);
                missing.add("声音：" + cue.value());
            }
        }
        report.issues.addAll(missing);
        return report;
    }

    private static ResourceLocation parse(String raw) {
        return raw == null || raw.isBlank() ? null : ResourceLocation.tryParse(raw);
    }

    private static String check(Scene.Track track) {
        String kind = track.kind, raw = track.id;
        if ("player".equals(kind)) {
            if (parse(raw) == null) return "玩家 ID " + raw;
            if (track.appearance != null && !track.appearance.isBlank() && track.appearanceKind != null && !track.appearanceKind.isBlank()) {
                kind = track.appearanceKind;
                raw = track.appearance;
            }
            if ("player".equals(kind)) {
                if (raw.endsWith("/ysm")) raw = raw.substring(0, raw.length() - 4);
                if (!raw.endsWith(".png")) return null;
                kind = "texture";
            }
        }
        var id = parse(raw);
        if (id == null) return kind + " " + raw;
        boolean available = switch (kind) {
            case "entity" -> BuiltInRegistries.ENTITY_TYPE.containsKey(id);
            case "item" -> BuiltInRegistries.ITEM.containsKey(id);
            case "block" -> BuiltInRegistries.BLOCK.containsKey(id);
            case "glb", "texture" -> mc().getResourceManager().getResource(id).isPresent();
            case "geo" -> GeckoLibCache.getBakedModels().containsKey(id);
            default -> false;
        };
        if (!available) return kind + " " + raw;
        if ("geo".equals(kind)) {
            var texture = parse(track.texture);
            if (texture == null || mc().getResourceManager().getResource(texture).isEmpty()) return "贴图 " + track.texture;
        }
        return null;
    }
}
