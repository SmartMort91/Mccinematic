package dev.reverie.core.project;

import dev.reverie.core.settings.ReverieSettings;
import dev.reverie.core.task.TaskPriority;
import dev.reverie.core.task.TaskScheduler;

import java.util.function.Supplier;

/**
 * Periodic autosave driver. {@link #tick} runs on the game thread (cheap time check); when an autosave is due
 * it takes a {@link ProjectSnapshot} there and writes it on a background worker.
 */
public final class AutosaveService {

    private static final System.Logger LOG = System.getLogger("reverie.autosave");

    private final ProjectStore store;
    private final TaskScheduler scheduler;
    private final Supplier<ReverieSettings> settings;
    private volatile boolean dirty;
    private long lastAutosaveMillis;

    public AutosaveService(ProjectStore store, TaskScheduler scheduler, Supplier<ReverieSettings> settings) {
        this.store = store;
        this.scheduler = scheduler;
        this.settings = settings;
        this.lastAutosaveMillis = System.currentTimeMillis();
    }

    public void markDirty() {
        dirty = true;
    }

    public void markClean() {
        dirty = false;
    }

    public boolean isDirty() {
        return dirty;
    }

    /**
     * @param nowMillis current time (injectable for tests)
     * @param snapshot  supplies a snapshot of the open project, or null if none is open; called only when due
     * @return true if an autosave was submitted
     */
    public boolean tick(long nowMillis, Supplier<ProjectSnapshot> snapshot) {
        ReverieSettings s = settings.get();
        if (!s.autosaveEnabled || !dirty) {
            return false;
        }
        if (nowMillis - lastAutosaveMillis < s.autosaveIntervalSeconds * 1000L) {
            return false;
        }
        ProjectSnapshot snap = snapshot.get();
        if (snap == null) {
            return false;
        }
        lastAutosaveMillis = nowMillis;
        dirty = false;
        final int keep = s.autosaveKeep;
        scheduler.submit("Autosave " + snap.name(), TaskPriority.BACKGROUND, ctx -> {
            try {
                store.writeAutosave(snap, keep);
            } catch (Exception e) {
                dirty = true; // try again next interval
                LOG.log(System.Logger.Level.WARNING, "Autosave failed for " + snap.name(), e);
                throw e;
            }
            return null;
        });
        return true;
    }

    /** Forces the next tick to autosave immediately if dirty (e.g. after closing a project). */
    public void resetTimer() {
        lastAutosaveMillis = 0L;
    }
}
