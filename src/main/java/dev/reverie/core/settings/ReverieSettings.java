package dev.reverie.core.settings;

import dev.reverie.core.util.Json;
import dev.reverie.core.util.MathUtil;

import java.util.LinkedHashMap;
import java.util.Map;

/** User settings persisted to {@code REVERIE/Settings/settings.json}. Every field here is actually used. */
public final class ReverieSettings {

    public boolean autosaveEnabled = true;
    public int autosaveIntervalSeconds = 60;
    public int autosaveKeep = 10;
    public int backupsKeep = 5;
    /** 0 = automatic. */
    public int workerThreads = 0;
    /** Empty = default location ({@code <game dir>/REVERIE}). */
    public String projectsRoot = "";
    public double freecamSpeed = 1.0;
    /** 0 = raw/instant, 1 = very floaty. */
    public double freecamSmoothing = 0.5;
    public boolean hudHints = true;
    /** Seconds added between keyframes recorded by hand. */
    public double keyframeInterval = 3.0;
    /** How far around the camera the world analysis looks, in blocks. */
    public int analysisRadius = 96;
    /** Terrain columns read per game tick while scanning (the per-tick performance budget). */
    public int scanColumnsPerTick = 500;

    public ReverieSettings clamped() {
        autosaveIntervalSeconds = MathUtil.clamp(autosaveIntervalSeconds, 10, 3600);
        autosaveKeep = MathUtil.clamp(autosaveKeep, 1, 100);
        backupsKeep = MathUtil.clamp(backupsKeep, 0, 50);
        workerThreads = MathUtil.clamp(workerThreads, 0, 32);
        freecamSpeed = MathUtil.clamp(freecamSpeed, 0.1, 8.0);
        freecamSmoothing = MathUtil.clamp(freecamSmoothing, 0.0, 1.0);
        keyframeInterval = MathUtil.clamp(keyframeInterval, 0.5, 30.0);
        analysisRadius = MathUtil.clamp(analysisRadius, 32, 192);
        scanColumnsPerTick = MathUtil.clamp(scanColumnsPerTick, 100, 4000);
        if (projectsRoot == null) {
            projectsRoot = "";
        }
        projectsRoot = projectsRoot.trim();
        return this;
    }

    /** Resolved worker count: configured value, or an automatic choice that leaves cores for the game. */
    public int resolvedWorkerThreads(int availableProcessors) {
        if (workerThreads > 0) {
            return Math.min(workerThreads, Math.max(1, availableProcessors));
        }
        return MathUtil.clamp(availableProcessors / 4, 1, 8);
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("schemaVersion", 1);
        m.put("autosaveEnabled", autosaveEnabled);
        m.put("autosaveIntervalSeconds", autosaveIntervalSeconds);
        m.put("autosaveKeep", autosaveKeep);
        m.put("backupsKeep", backupsKeep);
        m.put("workerThreads", workerThreads);
        m.put("projectsRoot", projectsRoot);
        m.put("freecamSpeed", freecamSpeed);
        m.put("freecamSmoothing", freecamSmoothing);
        m.put("hudHints", hudHints);
        m.put("keyframeInterval", keyframeInterval);
        m.put("analysisRadius", analysisRadius);
        m.put("scanColumnsPerTick", scanColumnsPerTick);
        return m;
    }

    public static ReverieSettings fromJson(Map<String, Object> m) {
        ReverieSettings s = new ReverieSettings();
        if (m == null) {
            return s;
        }
        s.autosaveEnabled = Json.bool(m, "autosaveEnabled", s.autosaveEnabled);
        s.autosaveIntervalSeconds = Json.integer(m, "autosaveIntervalSeconds", s.autosaveIntervalSeconds);
        s.autosaveKeep = Json.integer(m, "autosaveKeep", s.autosaveKeep);
        s.backupsKeep = Json.integer(m, "backupsKeep", s.backupsKeep);
        s.workerThreads = Json.integer(m, "workerThreads", s.workerThreads);
        s.projectsRoot = Json.str(m, "projectsRoot", s.projectsRoot);
        s.freecamSpeed = Json.num(m, "freecamSpeed", s.freecamSpeed);
        s.freecamSmoothing = Json.num(m, "freecamSmoothing", s.freecamSmoothing);
        s.hudHints = Json.bool(m, "hudHints", s.hudHints);
        s.keyframeInterval = Json.num(m, "keyframeInterval", s.keyframeInterval);
        s.analysisRadius = Json.integer(m, "analysisRadius", s.analysisRadius);
        s.scanColumnsPerTick = Json.integer(m, "scanColumnsPerTick", s.scanColumnsPerTick);
        return s.clamped();
    }
}
