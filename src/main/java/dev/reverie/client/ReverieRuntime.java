package dev.reverie.client;

import dev.reverie.client.camera.CameraController;
import dev.reverie.client.director.DirectorService;
import dev.reverie.core.project.Marker;
import dev.reverie.core.project.MarkerType;
import dev.reverie.client.world.PlayerLookup;
import dev.reverie.client.world.WorldController;
import dev.reverie.core.camera.CameraPath;
import dev.reverie.core.camera.CameraSample;
import dev.reverie.core.camera.Keyframe;
import dev.reverie.core.camera.ShotContext;
import dev.reverie.core.camera.ShotPresets;
import dev.reverie.core.camera.ShotSettings;
import dev.reverie.core.camera.ShotStyle;
import dev.reverie.core.project.AutosaveService;
import dev.reverie.core.project.Project;
import dev.reverie.core.project.ProjectInfo;
import dev.reverie.core.project.ProjectSnapshot;
import dev.reverie.core.project.ProjectStore;
import dev.reverie.core.settings.ReverieSettings;
import dev.reverie.core.settings.SettingsStore;
import dev.reverie.core.snapshot.PlayerSnapshot;
import dev.reverie.core.task.MainThreadExecutor;
import dev.reverie.core.task.TaskPriority;
import dev.reverie.core.task.TaskScheduler;
import dev.reverie.core.util.Vec3d;
import dev.reverie.core.world.WorldOverride;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/**
 * Central coordinator on the game thread: settings, the open project, background I/O and the camera actions
 * used by keybinds and the GUI. All file work is submitted to the {@link TaskScheduler}; results come back
 * through the {@link MainThreadExecutor} and are applied here, so project objects are only ever touched on
 * the game thread.
 */
public final class ReverieRuntime {

    private static final System.Logger LOG = System.getLogger("reverie");
    private static final long TEMP_MAX_AGE_MS = 24L * 60L * 60L * 1000L;
    private static final long TOAST_MS = 3500L;

    private static ReverieRuntime instance;

    public static ReverieRuntime get() {
        return instance;
    }

    static void init() {
        instance = new ReverieRuntime();
        instance.start();
    }

    private final String sessionId = UUID.randomUUID().toString();
    private final Path defaultRoot = FabricLoader.getInstance().getGameDir().resolve("REVERIE");
    private final SettingsStore settingsStore;
    private final MainThreadExecutor main = new MainThreadExecutor();
    private final DirectorService director = new DirectorService(this);
    private ReverieSettings settings;
    private ProjectStore store;
    private TaskScheduler scheduler;
    private AutosaveService autosave;

    private Project active;
    private boolean unsaved;
    private final WorldOverride world = new WorldOverride();

    private List<ProjectInfo> projects = List.of();
    private boolean listLoading;
    private int listVersion;
    private String listError;

    private String toastText = "";
    private long toastUntil;
    private int tickCounter;
    private boolean settingsDirty;
    private long settingsDirtyAt;

    private ReverieRuntime() {
        try {
            Files.createDirectories(defaultRoot.resolve("Settings"));
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Cannot create " + defaultRoot, e);
        }
        settingsStore = new SettingsStore(defaultRoot.resolve("Settings"));
        settings = settingsStore.load();
    }

    private void start() {
        store = new ProjectStore(resolveRoot(settings));
        int cores = Runtime.getRuntime().availableProcessors();
        scheduler = new TaskScheduler(settings.resolvedWorkerThreads(cores), "REVERIE-worker");
        autosave = new AutosaveService(store, scheduler, () -> settings);
        final ProjectStore st = store;
        scheduler.submit("Prepare folders", TaskPriority.BACKGROUND, ctx -> {
            st.ensureLayout();
            st.cleanupTemporary(TEMP_MAX_AGE_MS);
            return null;
        });
        refreshProjectList();
    }

    private Path resolveRoot(ReverieSettings s) {
        if (s.projectsRoot.isEmpty()) {
            return defaultRoot;
        }
        try {
            return Path.of(s.projectsRoot).toAbsolutePath().normalize();
        } catch (InvalidPathException e) {
            return defaultRoot;
        }
    }

    // ------------------------------------------------------------------ accessors

    public ReverieSettings settings() {
        return settings;
    }

    public DirectorService director() {
        return director;
    }

    public MainThreadExecutor mainExecutor() {
        return main;
    }

    public ProjectStore store() {
        return store;
    }

    public TaskScheduler scheduler() {
        return scheduler;
    }

    public Project active() {
        return active;
    }

    public WorldOverride world() {
        return world;
    }

    public Path defaultRoot() {
        return defaultRoot;
    }

    public List<ProjectInfo> projectList() {
        return projects;
    }

    public boolean listLoading() {
        return listLoading;
    }

    public int listVersion() {
        return listVersion;
    }

    public String listError() {
        return listError;
    }

    /** Shows a short message in the HUD and in the studio window. */
    public void toast(String message) {
        toastText = message;
        toastUntil = System.currentTimeMillis() + TOAST_MS;
        LOG.log(System.Logger.Level.INFO, message);
    }

    /** The current message, or null once it has expired. */
    public String toastText() {
        return System.currentTimeMillis() < toastUntil ? toastText : null;
    }

    // ------------------------------------------------------------------ tick / lifecycle

    public void tick() {
        main.drain(4L);
        long now = System.currentTimeMillis();
        if (++tickCounter % 20 == 0) {
            autosave.tick(now, () -> active == null ? null : active.snapshot());
        }
        if (settingsDirty && now - settingsDirtyAt > 1000L) {
            persistSettingsAsync();
        }
    }

    /** Clean shutdown: leave camera/world overrides, save the open project, release its lock, stop workers. */
    public void shutdown(Minecraft mc) {
        try {
            CameraController.exit(mc);
            WorldController.release(mc);
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Cleanup before shutdown failed", e);
        }
        if (active != null) {
            try {
                if (unsaved) {
                    store.save(active.snapshot(), settings.backupsKeep);
                }
            } catch (IOException | RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR, "Could not save project on shutdown (an autosave may exist)", e);
            }
            store.releaseLock(active.folder(), sessionId);
            active = null;
        }
        try {
            settingsStore.save(settings);
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Could not save settings", e);
        }
        scheduler.shutdown(2000L);
    }

    // ------------------------------------------------------------------ settings

    /** Call after changing any field of {@link #settings()}. Applies thread count and saves shortly after. */
    public void settingsChanged() {
        settings.clamped();
        scheduler.setThreadCount(settings.resolvedWorkerThreads(Runtime.getRuntime().availableProcessors()));
        settingsDirty = true;
        settingsDirtyAt = System.currentTimeMillis();
    }

    private void persistSettingsAsync() {
        settingsDirty = false;
        final ReverieSettings copy = ReverieSettings.fromJson(settings.toJson()); // snapshot for the worker
        scheduler.submit("Save settings", TaskPriority.BACKGROUND, ctx -> {
            settingsStore.save(copy);
            return null;
        });
    }

    public void resetSettings() {
        String root = settings.projectsRoot; // the location is changed only through its own control
        settings = new ReverieSettings();
        settings.projectsRoot = root;
        settingsChanged();
    }

    /**
     * Moves where projects are stored. Existing projects stay where they were (never moved or deleted).
     *
     * @return an error message, or null on success
     */
    public String changeProjectsRoot(String text) {
        String t = text == null ? "" : text.trim();
        Path p;
        if (t.isEmpty()) {
            p = defaultRoot;
        } else {
            try {
                p = Path.of(t).toAbsolutePath().normalize();
            } catch (InvalidPathException e) {
                return "That is not a valid folder path";
            }
        }
        try {
            Files.createDirectories(p);
            if (!Files.isWritable(p)) {
                return "That folder is not writable";
            }
        } catch (IOException e) {
            return "Cannot create folder: " + rootMessage(e);
        }
        closeActive(true);
        settings.projectsRoot = t.isEmpty() ? "" : p.toString();
        store = new ProjectStore(p);
        autosave = new AutosaveService(store, scheduler, () -> settings);
        settingsChanged();
        refreshProjectList();
        toast("Projects folder: " + p);
        return null;
    }

    // ------------------------------------------------------------------ world look

    public void updateWorld(Consumer<WorldOverride> edit) {
        edit.accept(world);
        WorldController.apply(world);
        if (active != null) {
            active.setWorld(world);
            markDirty();
        }
    }

    // ------------------------------------------------------------------ projects

    /** Call after mutating the open project so it gets autosaved. */
    public void markDirty() {
        if (active != null) {
            active.touch();
            unsaved = true;
            autosave.markDirty();
        }
    }

    public void refreshProjectList() {
        listLoading = true;
        final ProjectStore st = store;
        scheduler.submit("List projects", TaskPriority.INTERACTIVE, ctx -> st.list(sessionId))
                .whenDone(main, (list, err) -> {
                    listLoading = false;
                    if (st != store) {
                        return; // the projects folder changed while listing
                    }
                    if (err != null) {
                        listError = "Could not read projects: " + rootMessage(err);
                    } else {
                        listError = null;
                        projects = list;
                    }
                    listVersion++;
                });
    }

    public void createProject(String name) {
        final ProjectStore st = store;
        scheduler.submit("Create project", TaskPriority.INTERACTIVE, ctx -> {
            Project p = st.create(name);
            st.acquireLock(p.folder(), sessionId);
            return p;
        }).whenDone(main, (p, err) -> {
            if (err != null) {
                toast("Could not create project: " + rootMessage(err));
            } else {
                switchTo(p);
            }
        });
    }

    public void openProject(String folder) {
        if (active != null && folder.equals(active.folder())) {
            toast("\"" + active.name() + "\" is already open");
            return;
        }
        final ProjectStore st = store;
        scheduler.submit("Open project", TaskPriority.INTERACTIVE, ctx -> {
            if (st.isOpenElsewhere(folder, sessionId)) {
                throw new IOException("It is open in another Minecraft instance");
            }
            Project p = st.load(folder);
            st.acquireLock(folder, sessionId);
            return p;
        }).whenDone(main, (p, err) -> {
            if (err != null) {
                toast("Could not open project: " + rootMessage(err));
            } else {
                switchTo(p);
            }
        });
    }

    private void switchTo(Project p) {
        closeActive(true);
        active = p;
        unsaved = false;
        autosave.markClean();
        world.setTimeEnabled(p.world().timeEnabled());
        world.setTimeTicks(p.world().timeTicks());
        world.setWeather(p.world().weather());
        WorldController.apply(world);
        refreshProjectList();
        toast("Opened \"" + p.name() + "\"");
    }

    /** Saves (if there are unsaved changes and {@code save}) and closes the open project. */
    public void closeActive(boolean save) {
        final Project p = active;
        if (p == null) {
            return;
        }
        active = null;
        autosave.markClean();
        final ProjectSnapshot snap = save && unsaved ? p.snapshot() : null;
        unsaved = false;
        final ProjectStore st = store;
        final int keep = settings.backupsKeep;
        final String folder = p.folder();
        scheduler.submit("Close project", TaskPriority.NORMAL, ctx -> {
            if (snap != null) {
                st.save(snap, keep);
            }
            st.releaseLock(folder, sessionId);
            return null;
        }).whenDone(main, (r, err) -> {
            if (err != null) {
                toast("Project may not have saved: " + rootMessage(err));
            }
        });
    }

    public void saveActive() {
        if (active == null) {
            toast("No project is open");
            return;
        }
        final ProjectSnapshot snap = active.snapshot();
        final ProjectStore st = store;
        final int keep = settings.backupsKeep;
        unsaved = false;
        autosave.markClean();
        scheduler.submit("Save project", TaskPriority.INTERACTIVE, ctx -> {
            st.save(snap, keep);
            return null;
        }).whenDone(main, (r, err) -> {
            if (err != null) {
                unsaved = true;
                toast("Save failed: " + rootMessage(err));
            } else {
                toast("Saved \"" + snap.name() + "\"");
                refreshProjectList();
            }
        });
    }

    public void renameProject(String folder, String newName) {
        final boolean isActive = active != null && folder.equals(active.folder());
        final ProjectSnapshot snap = isActive ? active.snapshot() : null;
        final ProjectStore st = store;
        final String clean = ProjectStore.cleanDisplayName(newName);
        scheduler.submit("Rename project", TaskPriority.INTERACTIVE, ctx -> {
            if (snap != null) {
                st.save(snap, 0); // persist in-memory edits first so nothing is lost by the rename
            }
            return st.rename(folder, newName);
        }).whenDone(main, (newFolder, err) -> {
            if (err != null) {
                toast("Rename failed: " + rootMessage(err));
                return;
            }
            if (isActive && active != null && folder.equals(active.folder())) {
                active.setFolder(newFolder);
                active.setName(clean);
                unsaved = false;
            }
            refreshProjectList();
            toast("Renamed to \"" + clean + "\"");
        });
    }

    public void duplicateProject(String folder) {
        final ProjectSnapshot snap = active != null && folder.equals(active.folder()) ? active.snapshot() : null;
        final ProjectStore st = store;
        scheduler.submit("Duplicate project", TaskPriority.INTERACTIVE, ctx -> {
            if (snap != null) {
                st.save(snap, 0);
            }
            return st.duplicate(folder);
        }).whenDone(main, (copy, err) -> {
            if (err != null) {
                toast("Duplicate failed: " + rootMessage(err));
            } else {
                toast("Created copy \"" + copy + "\"");
                refreshProjectList();
            }
        });
    }

    /** Permanently deletes a project. The GUI must have asked the user to confirm first. */
    public void deleteProject(String folder) {
        if (active != null && folder.equals(active.folder())) {
            active = null;
            unsaved = false;
            autosave.markClean();
        }
        final ProjectStore st = store;
        scheduler.submit("Delete project", TaskPriority.INTERACTIVE, ctx -> {
            st.delete(folder, true);
            return null;
        }).whenDone(main, (r, err) -> {
            if (err != null) {
                toast("Delete failed: " + rootMessage(err));
            } else {
                toast("Deleted project");
            }
            refreshProjectList();
        });
    }

    public void recoverProject(String folder) {
        final ProjectStore st = store;
        scheduler.submit("Recover project", TaskPriority.INTERACTIVE, ctx -> {
            Project p = st.recover(folder);
            st.acquireLock(folder, sessionId);
            return p;
        }).whenDone(main, (p, err) -> {
            if (err != null) {
                toast("Recovery failed: " + rootMessage(err));
                refreshProjectList();
            } else {
                switchTo(p);
                toast("Recovered \"" + p.name() + "\" from its autosave");
            }
        });
    }

    public void discardRecovery(String folder) {
        final ProjectStore st = store;
        scheduler.submit("Dismiss recovery", TaskPriority.INTERACTIVE, ctx -> {
            st.discardRecovery(folder);
            return null;
        }).whenDone(main, (r, err) -> refreshProjectList());
    }

    // ------------------------------------------------------------------ camera actions (keybinds + GUI)

    public void addKeyframe(Minecraft mc) {
        if (active == null) {
            toast("Open or create a project first");
            return;
        }
        CameraSample pose = CameraController.currentPose(mc);
        if (pose == null) {
            toast("Join a world first");
            return;
        }
        CameraPath path = active.activePath();
        if (path == null) {
            path = active.addPath(new CameraPath(active.uniquePathName("Path")));
        }
        double t = path.size() == 0 ? 0.0 : path.duration() + settings.keyframeInterval;
        path.addKeyframe(new Keyframe(t, pose.pos(), pose.yaw(), pose.pitch(), pose.fov()));
        markDirty();
        toast("Keyframe " + path.size() + " added to " + path.name());
    }

    public void togglePathPlayback(Minecraft mc) {
        if (CameraController.mode() == CameraController.Mode.PLAYBACK) {
            CameraController.stopPlayback(mc);
            return;
        }
        CameraPath path = active == null ? null : active.activePath();
        if (path == null) {
            toast("No camera path selected");
        } else if (!CameraController.startPlayback(mc, path)) {
            toast("A path needs at least 2 keyframes (and you must be in a world)");
        }
    }

    /**
     * Generates a shot-preset camera path in the open project from the current view and the chosen subject.
     *
     * @param subjectUuid UUID of a loaded player to frame, or null to frame the point straight ahead
     * @return the new path, or null (with a message) if it could not be generated
     */
    public CameraPath generateShot(Minecraft mc, ShotStyle style, String subjectUuid) {
        if (active == null) {
            toast("Open or create a project first");
            return null;
        }
        CameraSample view = CameraController.currentPose(mc);
        if (view == null) {
            toast("Join a world first");
            return null;
        }
        ShotSettings s = active.shotSettings(style);
        Vec3d origin;
        double lookHeight;
        String uuid = null;
        String name = null;
        if (subjectUuid != null) {
            PlayerSnapshot ps = PlayerLookup.find(mc, subjectUuid);
            if (ps == null) {
                toast("That player is not loaded near you");
                return null;
            }
            origin = ps.pos();
            lookHeight = s.lookHeight;
            uuid = ps.uuid();
            name = ps.name();
        } else {
            origin = view.pos().add(Vec3d.fromRotation(view.yaw(), 0.0).scale(s.distance));
            lookHeight = 0.0;
        }
        ShotContext ctx = new ShotContext(origin, lookHeight, view.pos(), view.yaw(), view.pitch(), uuid, name);
        CameraPath path = ShotPresets.generate(style, s, ctx, active.uniquePathName(style.label()));
        active.addPath(path);
        markDirty();
        toast("Generated \"" + path.name() + "\"");
        return path;
    }

    // ------------------------------------------------------------------ location markers

    /** Saves the current camera position and view direction as a cinematic location marker. */
    public Marker addMarker(Minecraft mc, MarkerType type) {
        if (active == null) {
            toast("Open or create a project first");
            return null;
        }
        CameraSample pose = CameraController.currentPose(mc);
        if (pose == null) {
            toast("Join a world first");
            return null;
        }
        Marker m = active.addMarker(new Marker(active.uniqueMarkerName(type.label()), type, pose.pos(),
                pose.yaw(), pose.pitch()));
        markDirty();
        toast("Saved marker \"" + m.name() + "\"");
        return m;
    }

    // ------------------------------------------------------------------ util

    public static String rootMessage(Throwable t) {
        Throwable c = t;
        while ((c instanceof CompletionException || c instanceof ExecutionException) && c.getCause() != null) {
            c = c.getCause();
        }
        String m = c.getMessage();
        return m == null || m.isBlank() ? c.getClass().getSimpleName() : m;
    }
}
