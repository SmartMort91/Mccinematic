package dev.reverie.client.gui;

/**
 * Sidebar sections. Sections that are not built yet are still listed (so the studio's final shape is visible)
 * but open an honest "arrives in Phase N" page with no fake controls.
 */
enum Section {
    GENERATE("Generate", 0),
    PROJECTS("Projects", 0),
    MUSIC("Music", 3),
    CAMERA("Camera", 0),
    PLAYERS("Players", 0),
    WORLD("World", 0),
    VISUALS("Visuals", 6),
    TYPOGRAPHY("Typography", 3),
    LOCATIONS("Locations", 0),
    TIMELINE("Timeline", 4),
    EXPORT("Export", 5),
    SETTINGS("Settings", 0);

    final String label;
    /** 0 = available now; otherwise the phase that delivers it. */
    final int phase;

    Section(String label, int phase) {
        this.label = label;
        this.phase = phase;
    }

    boolean available() {
        return phase == 0;
    }

    /** What the section will do, shown on its placeholder page. */
    String[] planned() {
        return switch (this) {
            case GENERATE -> new String[]{
                    "One-click GENERATE EDIT: analyse the song, the world and your players, then build a complete",
                    "cinematic sequence with matched shots, transitions and typography.",
                    "Needs the world analysis and cinematic director (Phase 2) and music analysis (Phase 3)."};
            case MUSIC -> new String[]{
                    "Import a local audio file, detect BPM, beats and song sections, show the waveform and",
                    "beat markers, and sync cuts, camera movement and transitions to the music."};
            case VISUALS -> new String[]{
                    "Pick installed shader packs and resource packs, colour grading presets, exposure, contrast,",
                    "vignette and film grain - with graceful handling of unsupported shader features."};
            case TYPOGRAPHY -> new String[]{
                    "Cinematic titles and captions: font choice, animation, timing and smart phrase suggestions",
                    "from a mood or theme, tasteful and restrained by default."};
            case LOCATIONS -> new String[]{
                    "Save cinematic location markers (best viewpoint, landmark, opening/ending shot...) that the",
                    "automatic director prioritises when planning shots."};
            case TIMELINE -> new String[]{
                    "Full-edit preview with scrubbing, clip locking and per-shot regeneration, then the built-in",
                    "timeline editor (Phase 4 preview, Phase 5 editor)."};
            case EXPORT -> new String[]{
                    "Offline rendering and FFmpeg export to MP4 with resolution, FPS, bitrate and a persistent",
                    "render queue."};
            default -> new String[0];
        };
    }
}
