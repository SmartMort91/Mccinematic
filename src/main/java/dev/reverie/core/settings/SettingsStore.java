package dev.reverie.core.settings;

import dev.reverie.core.util.FileUtil;
import dev.reverie.core.util.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Loads/saves {@link ReverieSettings}. A corrupt file is moved aside (never silently overwritten). */
public final class SettingsStore {

    private final Path file;

    public SettingsStore(Path settingsDir) {
        this.file = settingsDir.resolve("settings.json");
    }

    public Path file() {
        return file;
    }

    public ReverieSettings load() {
        if (!Files.isRegularFile(file)) {
            return new ReverieSettings();
        }
        try {
            return ReverieSettings.fromJson(Json.asMap(Json.parse(FileUtil.readString(file))));
        } catch (IOException | Json.JsonException e) {
            try {
                Files.move(file, file.resolveSibling("settings.corrupt-" + System.currentTimeMillis() + ".json"));
            } catch (IOException ignored) {
                // nothing more we can do; defaults are used
            }
            return new ReverieSettings();
        }
    }

    public synchronized void save(ReverieSettings settings) throws IOException {
        FileUtil.writeAtomic(file, Json.write(settings.clamped().toJson()));
    }
}
