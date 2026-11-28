package dev.reverie.core.task;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;

/** Caller-side view of a scheduled task: state, progress, result and cancellation. Thread-safe. */
public final class TaskHandle<T> {

    private final long id;
    private final String name;
    private final TaskPriority priority;
    private final CompletableFuture<T> future = new CompletableFuture<>();

    private volatile TaskState state = TaskState.QUEUED;
    private volatile boolean cancelRequested;
    private volatile double progress;
    private volatile String message = "";
    private volatile Throwable error;

    TaskHandle(long id, String name, TaskPriority priority) {
        this.id = id;
        this.name = name;
        this.priority = priority;
    }

    public long id() {
        return id;
    }

    public String name() {
        return name;
    }

    public TaskPriority priority() {
        return priority;
    }

    public TaskState state() {
        return state;
    }

    public double progress() {
        return progress;
    }

    public String message() {
        return message;
    }

    /** Non-null only when {@link #state()} is FAILED. */
    public Throwable error() {
        return error;
    }

    public CompletableFuture<T> future() {
        return future;
    }

    public boolean isCancelRequested() {
        return cancelRequested;
    }

    /**
     * Requests cancellation. A queued task is cancelled immediately; a running task stops at its next
     * {@link TaskContext#checkpoint()}.
     */
    public synchronized void cancel() {
        if (state.isTerminal()) {
            return;
        }
        cancelRequested = true;
        if (state == TaskState.QUEUED) {
            state = TaskState.CANCELLED;
            future.completeExceptionally(new CancellationException("Cancelled: " + name));
        }
    }

    /**
     * Registers a callback, run on {@code executor} (typically the {@link MainThreadExecutor}) when the task
     * finishes in any state. Exactly one of {@code result}/{@code error} is meaningful.
     */
    public void whenDone(Executor executor, BiConsumer<T, Throwable> callback) {
        future.whenCompleteAsync(callback, executor);
    }

    // ---- scheduler-side transitions

    synchronized boolean tryStart() {
        if (state != TaskState.QUEUED) {
            return false;
        }
        state = TaskState.RUNNING;
        return true;
    }

    void setProgress(double fraction, String msg) {
        this.progress = Math.max(0.0, Math.min(1.0, fraction));
        if (msg != null) {
            this.message = msg;
        }
    }

    synchronized void complete(T result) {
        if (state.isTerminal()) {
            return;
        }
        progress = 1.0;
        state = TaskState.COMPLETED;
        future.complete(result);
    }

    synchronized void fail(Throwable t) {
        if (state.isTerminal()) {
            return;
        }
        error = t;
        state = TaskState.FAILED;
        future.completeExceptionally(t);
    }

    synchronized void markCancelled() {
        if (state.isTerminal()) {
            return;
        }
        state = TaskState.CANCELLED;
        future.completeExceptionally(new CancellationException("Cancelled: " + name));
    }
}
