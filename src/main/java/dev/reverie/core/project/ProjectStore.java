package dev.reverie.core.project;

import dev.reverie.core.util.FileUtil;
import dev.reverie.core.util.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Disk layout and persistence for REVERIE projects. All methods block on I/O: call them from a worker task,
 * never the render thread. Writes are atomic (temp file + move) so a crash cannot leave a half-written
 * {@code project.json}.
 *
 * <pre>
 * &lt;root&gt;/Projects/&lt;Name&gt;/{project.json, project_metadata.json, audio/, clips/, camera_paths/, thumbnails/,
 *                               previews/, assets/, fonts/, renders/, exports/, autosaves/, backups/}
 * &lt;root&gt;/RenderQueue/   &lt;root&gt;/Temporary/   &lt;root&gt;/Settings/
 * </pre>
 */
public final class ProjectStore {

    public static final String[] PROJECT_SUBDIRS = {
            "audio", "clips", "camera_paths", "thumbnails", "previews", "assets", "fonts",
            "renders", "exports", "autosaves", "backups"
    };

    private static final String PROJECT_FILE = "project.json";
    private static final String METADATA_FILE = "project_metadata.json";
    private static final String LOCK_FILE = ".reverie.lock";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS");
    private static final int MAX_NAME_LENGTH = 64;
    private static final Set<String> RESERVED = Set.of("CON", "PRN", "AUX", "NUL",
            "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9");

    private final Path root;
    private final Path projects;
    private final Object writeLock = new Object();

    public ProjectStore(Path root) {
        this.root = root.toAbsolutePath().normalize();
        this.projects = this.root.resolve("Projects");
    }

    public Path root() {
        return root;
    }

    public Path projectsDir() {
        return projects;
    }

    public Path renderQueueDir() {
        return root.resolve("RenderQueue");
    }

    public Path temporaryDir() {
        return root.resolve("Temporary");
    }

    public Path settingsDir() {
        return root.resolve("Settings");
    }

    public void ensureLayout() throws IOException {
        Files.createDirectories(projects);
        Files.createDirectories(renderQueueDir());
        Files.createDirectories(temporaryDir());
        Files.createDirectories(settingsDir());
    }

    // ------------------------------------------------------------------ naming

    /** Display names keep their spelling; this just trims, collapses whitespace and limits the length. */
    public static String cleanDisplayName(String raw) {
        String s = raw == null ? "" : raw.replaceAll("\\p{Cntrl}", " ").trim().replaceAll("\\s+", " ");
        return s.length() > MAX_NAME_LENGTH ? s.substring(0, MAX_NAME_LENGTH).trim() : s;
    }

    /** Turns a display name into a safe single-segment folder name. Never empty, never path-like. */
    public static String sanitize(String raw) {
        String s = raw == null ? "" : raw.trim();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '-' || c == '.' || c == '_') {
                sb.append(c);
            } else if (Character.isWhitespace(c)) {
                sb.append('_');
            }
        }
        String out = sb.toString().replaceAll("_+", "_").replaceAll("^[._]+|[._]+$", "");
        if (out.length() > 48) {
            out = out.substring(0, 48).replaceAll("[._]+$", "");
        }
        if (out.isEmpty()) {
            out = "Cinematic";
        }
        if (RESERVED.contains(out.toUpperCase(Locale.ROOT))) {
            out = "_" + out;
        }
        return out;
    }

    /** First free automatic name: Cinematic_001, Cinematic_002, ... */
    public String autoName() {
        for (int i = 1; i < 100000; i++) {
            String candidate = String.format("Cinematic_%03d", i);
            if (!Files.exists(projects.resolve(candidate))) {
                return candidate;
            }
        }
        return "Cinematic_" + UUID.randomUUID();
    }

    private String uniqueFolder(String base) {
        if (!Files.exists(projects.resolve(base))) {
            return base;
        }
        for (int i = 2; i < 100000; i++) {
            String candidate = base + "_" + i;
            if (!Files.exists(projects.resolve(candidate))) {
                return candidate;
            }
        }
        return base + "_" + UUID.randomUUID();
    }

    /** Resolves a folder name to its directory, rejecting anything that could escape the Projects directory. */
    public Path projectDir(String folder) throws IOException {
        if (folder == null || folder.isBlank() || folder.contains("/") || folder.contains("\\")
                || folder.contains("..") || folder.startsWith(".") || !folder.equals(folder.trim())) {
            throw new IOException("Invalid project folder name: " + folder);
        }
        Path dir = projects.resolve(folder).normalize();
        if (!projects.equals(dir.getParent())) {
            throw new IOException("Invalid project folder name: " + folder);
        }
        return dir;
    }

    public boolean exists(String folder) {
        try {
            return Files.isDirectory(projectDir(folder));
        } catch (IOException e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ create / load / save

    /** Creates a new project. A blank requested name produces an automatic one. */
    public Project create(String requestedName) throws IOException {
        ensureLayout();
        String display = cleanDisplayName(requestedName);
        if (display.isEmpty()) {
            display = autoName();
        }
        String folder = uniqueFolder(sanitize(display));
        Path dir = projectDir(folder);
        Files.createDirectories(dir);
        for (String sub : PROJECT_SUBDIRS) {
            Files.createDirectories(dir.resolve(sub));
        }
        Project p = new Project(display);
        p.setFolder(folder);
        writeFiles(dir, p.snapshot());
        return p;
    }

    public Project load(String folder) throws IOException {
        Path dir = projectDir(folder);
        Path file = dir.resolve(PROJECT_FILE);
        if (!Files.isRegularFile(file)) {
            throw new IOException("No project.json in " + folder);
        }
        try {
            Project p = Project.fromJson(Json.asMap(Json.parse(FileUtil.readString(file))));
            p.setFolder(folder);
            return p;
        } catch (Json.JsonException e) {
            throw new IOException("Project file is damaged (" + e.getMessage() + ")", e);
        }
    }

    /**
     * Saves a snapshot taken on the game thread. Before overwriting, the previous {@code project.json} is
     * copied into {@code backups/} (keeping the newest {@code keepBackups}).
     */
    public void save(ProjectSnapshot snap, int keepBackups) throws IOException {
        Path dir = projectDir(snap.folder());
        synchronized (writeLock) {
            Path file = dir.resolve(PROJECT_FILE);
            if (keepBackups > 0 && Files.isRegularFile(file)) {
                Path backups = dir.resolve("backups");
                Files.createDirectories(backups);
                Files.copy(file, backups.resolve("project_" + stamp() + ".json"));
                prune(backups, "project_", keepBackups);
            }
            writeFiles(dir, snap);
        }
    }

    /** Writes a timestamped autosave (never touches project.json) and prunes old ones. */
    public Path writeAutosave(ProjectSnapshot snap, int keep) throws IOException {
        Path dir = projectDir(snap.folder());
        synchronized (writeLock) {
            Path autosaves = dir.resolve("autosaves");
            Files.createDirectories(autosaves);
            Path file = autosaves.resolve("autosave_" + stamp() + ".json");
            FileUtil.writeAtomic(file, snap.projectJson());
            prune(autosaves, "autosave_", keep);
            return file;
        }
    }

    private void writeFiles(Path dir, ProjectSnapshot snap) throws IOException {
        FileUtil.writeAtomic(dir.resolve(PROJECT_FILE), snap.projectJson());
        FileUtil.writeAtomic(dir.resolve(METADATA_FILE), snap.metadataJson());
    }

    private static String stamp() {
        return LocalDateTime.now().format(STAMP);
    }

    private static void prune(Path dir, String prefix, int keep) {
        Path[] files = Arrays.stream(FileUtil.list(dir))
                .filter(p -> p.getFileName().toString().startsWith(prefix))
                .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                .toArray(Path[]::new);
        for (int i = Math.max(0, keep); i < files.length; i++) {
            try {
                Files.deleteIfExists(files[i]);
            } catch (IOException ignored) {
                // pruning is best effort
            }
        }
    }

    // ------------------------------------------------------------------ list / rename / duplicate / delete

    public List<ProjectInfo> list(String currentSessionId) throws IOException {
        ensureLayout();
        List<ProjectInfo> out = new ArrayList<>();
        for (Path dir : FileUtil.list(projects)) {
            String folder = dir.getFileName().toString();
            if (!Files.isDirectory(dir) || folder.startsWith(".")) {
                continue;
            }
            Map<String, Object> meta = readMap(dir.resolve(METADATA_FILE));
            if (meta == null) {
                meta = readMap(dir.resolve(PROJECT_FILE));
            }
            if (meta == null && !Files.exists(dir.resolve(PROJECT_FILE))) {
                continue; // not a project folder
            }
            long modified = Json.lng(meta, "modifiedAt", 0L);
            out.add(new ProjectInfo(folder, Json.str(meta, "id", ""), Json.str(meta, "name", folder),
                    Json.lng(meta, "createdAt", 0L), modified,
                    Json.integer(meta, "pathCount", Json.list(meta, "cameraPaths").size()),
                    Json.integer(meta, "playerCount", Json.list(meta, "players").size()),
                    FileUtil.directorySize(dir), recoveryFor(dir, currentSessionId) != null));
        }
        out.sort(Comparator.comparingLong(ProjectInfo::modifiedAt).reversed());
        return out;
    }

    private static Map<String, Object> readMap(Path file) {
        try {
            if (!Files.isRegularFile(file)) {
                return null;
            }
            return Json.asMap(Json.parse(FileUtil.readString(file)));
        } catch (IOException | Json.JsonException e) {
            return null;
        }
    }

    /**
     * Renames a project on disk (display name and, if needed, folder). Edits the stored JSON in place so
     * unknown fields are preserved.
     *
     * @return the (possibly new) folder name
     */
    public String rename(String folder, String newName) throws IOException {
        String display = cleanDisplayName(newName);
        if (display.isEmpty()) {
            throw new IOException("Project name cannot be empty");
        }
        Path dir = projectDir(folder);
        synchronized (writeLock) {
            Map<String, Object> project = readMap(dir.resolve(PROJECT_FILE));
            if (project == null) {
                throw new IOException("Project file missing or damaged");
            }
            long now = System.currentTimeMillis();
            project.put("name", display);
            project.put("modifiedAt", now);
            Map<String, Object> meta = readMap(dir.resolve(METADATA_FILE));
            if (meta == null) {
                meta = new LinkedHashMap<>();
            }
            meta.put("name", display);
            meta.put("modifiedAt", now);
            FileUtil.writeAtomic(dir.resolve(PROJECT_FILE), Json.write(project));
            FileUtil.writeAtomic(dir.resolve(METADATA_FILE), Json.write(meta));

            String wanted = sanitize(display);
            if (wanted.equals(folder)) {
                return folder;
            }
            String newFolder = uniqueFolder(wanted);
            Files.move(dir, projectDir(newFolder));
            return newFolder;
        }
    }

    /** Copies a project (without its lock/autosaves) under a new id and "Name Copy" name. */
    public String duplicate(String folder) throws IOException {
        Path src = projectDir(folder);
        Map<String, Object> project = readMap(src.resolve(PROJECT_FILE));
        if (project == null) {
            throw new IOException("Project file missing or damaged");
        }
        String display = cleanDisplayName(Json.str(project, "name", folder) + " Copy");
        String newFolder = uniqueFolder(sanitize(display));
        Path dst = projectDir(newFolder);
        synchronized (writeLock) {
            FileUtil.copyRecursive(src, dst);
            Files.deleteIfExists(dst.resolve(LOCK_FILE));
            for (Path p : FileUtil.list(dst.resolve("autosaves"))) {
                Files.deleteIfExists(p);
            }
            long now = System.currentTimeMillis();
            String id = UUID.randomUUID().toString();
            project.put("id", id);
            project.put("name", display);
            project.put("createdAt", now);
            project.put("modifiedAt", now);
            Map<String, Object> meta = readMap(dst.resolve(METADATA_FILE));
            if (meta == null) {
                meta = new LinkedHashMap<>();
            }
            meta.put("id", id);
            meta.put("name", display);
            meta.put("createdAt", now);
            meta.put("modifiedAt", now);
            FileUtil.writeAtomic(dst.resolve(PROJECT_FILE), Json.write(project));
            FileUtil.writeAtomic(dst.resolve(METADATA_FILE), Json.write(meta));
        }
        return newFolder;
    }

    /**
     * Permanently deletes a project folder. The caller must have obtained explicit user confirmation;
     * {@code confirmed=false} is rejected as a safeguard.
     */
    public void delete(String folder, boolean confirmed) throws IOException {
        if (!confirmed) {
            throw new IllegalStateException("Deleting a project requires explicit confirmation");
        }
        Path dir = projectDir(folder);
        synchronized (writeLock) {
            FileUtil.deleteRecursive(dir, projects);
        }
    }

    public long storageUsageBytes() {
        return FileUtil.directorySize(projects);
    }

    // ------------------------------------------------------------------ session lock + recovery

    /** Marks a project as open by this session. A crash leaves the lock behind, which is how recovery is detected. */
    public void acquireLock(String folder, String sessionId) throws IOException {
        Path dir = projectDir(folder);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("sessionId", sessionId);
        m.put("pid", ProcessHandle.current().pid());
        m.put("startedAt", System.currentTimeMillis());
        FileUtil.writeAtomic(dir.resolve(LOCK_FILE), Json.write(m));
    }

    public void releaseLock(String folder, String sessionId) {
        try {
            Path lock = projectDir(folder).resolve(LOCK_FILE);
            Map<String, Object> m = readMap(lock);
            if (m != null && sessionId.equals(Json.str(m, "sessionId", null))) {
                Files.deleteIfExists(lock);
            }
        } catch (IOException ignored) {
            // best effort
        }
    }

    /** True if another live REVERIE process holds this project open. */
    public boolean isOpenElsewhere(String folder, String currentSessionId) {
        try {
            return heldByLiveOther(projectDir(folder).resolve(LOCK_FILE), currentSessionId);
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean heldByLiveOther(Path lock, String currentSessionId) {
        Map<String, Object> m = readMap(lock);
        if (m == null) {
            return false;
        }
        if (currentSessionId.equals(Json.str(m, "sessionId", null))) {
            return false;
        }
        long pid = Json.lng(m, "pid", -1L);
        return pid > 0 && pid != ProcessHandle.current().pid() && ProcessHandle.of(pid).isPresent();
    }

    private RecoveryInfo recoveryFor(Path dir, String currentSessionId) {
        Path lock = dir.resolve(LOCK_FILE);
        Map<String, Object> lockData = readMap(lock);
        if (lockData == null || currentSessionId.equals(Json.str(lockData, "sessionId", null))
                || heldByLiveOther(lock, currentSessionId)) {
            return null;
        }
        Path latest = latestAutosave(dir);
        if (latest == null) {
            return null;
        }
        try {
            long autosaveTime = Files.getLastModifiedTime(latest).toMillis();
            Path project = dir.resolve(PROJECT_FILE);
            long projectTime = Files.isRegularFile(project) ? Files.getLastModifiedTime(project).toMillis() : 0L;
            if (autosaveTime <= projectTime) {
                return null;
            }
            Map<String, Object> meta = readMap(dir.resolve(METADATA_FILE));
            return new RecoveryInfo(dir.getFileName().toString(),
                    Json.str(meta, "name", dir.getFileName().toString()), latest, autosaveTime, projectTime);
        } catch (IOException e) {
            return null;
        }
    }

    public RecoveryInfo recoveryInfo(String folder, String currentSessionId) throws IOException {
        return recoveryFor(projectDir(folder), currentSessionId);
    }

    /** Newest autosave file in a project directory, or null. */
    private static Path latestAutosave(Path projectDir) {
        return Arrays.stream(FileUtil.list(projectDir.resolve("autosaves")))
                .filter(p -> p.getFileName().toString().startsWith("autosave_"))
                .max(Comparator.comparing((Path p) -> p.getFileName().toString()))
                .orElse(null);
    }

    /**
     * Restores the newest readable autosave into {@code project.json}. The pre-recovery file is kept in
     * {@code backups/}. The stale lock is removed.
     */
    public Project recover(String folder) throws IOException {
        Path dir = projectDir(folder);
        Path[] autosaves = Arrays.stream(FileUtil.list(dir.resolve("autosaves")))
                .filter(p -> p.getFileName().toString().startsWith("autosave_"))
                .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                .toArray(Path[]::new);
        for (Path candidate : autosaves) {
            Project p;
            try {
                p = Project.fromJson(Json.asMap(Json.parse(FileUtil.readString(candidate))));
            } catch (IOException | Json.JsonException e) {
                continue; // truncated/corrupt autosave: try an older one
            }
            p.setFolder(folder);
            synchronized (writeLock) {
                Path current = dir.resolve(PROJECT_FILE);
                if (Files.isRegularFile(current)) {
                    Path backups = dir.resolve("backups");
                    Files.createDirectories(backups);
                    Files.copy(current, backups.resolve("pre-recovery_" + stamp() + ".json"));
                }
                writeFiles(dir, p.snapshot());
                Files.deleteIfExists(dir.resolve(LOCK_FILE));
            }
            return p;
        }
        throw new IOException("No readable autosave found for " + folder);
    }

    /** Dismisses a recovery offer: removes the stale lock but keeps project.json and the autosaves. */
    public void discardRecovery(String folder) throws IOException {
        Files.deleteIfExists(projectDir(folder).resolve(LOCK_FILE));
    }

    // ------------------------------------------------------------------ housekeeping

    /** Deletes files in {@code Temporary/} older than {@code maxAgeMillis}. Only touches REVERIE's own folder. */
    public int cleanupTemporary(long maxAgeMillis) throws IOException {
        Path tmp = temporaryDir();
        if (!Files.isDirectory(tmp)) {
            return 0;
        }
        long cutoff = System.currentTimeMillis() - maxAgeMillis;
        int deleted = 0;
        for (Path p : FileUtil.list(tmp)) {
            try {
                if (Files.getLastModifiedTime(p).toMillis() < cutoff) {
                    FileUtil.deleteRecursive(p, tmp);
                    deleted++;
                }
            } catch (IOException ignored) {
                // skip entries we cannot remove
            }
        }
        return deleted;
    }
}
