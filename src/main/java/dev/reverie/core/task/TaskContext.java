package dev.reverie.core.task;

import java.util.concurrent.CancellationException;

/** Handed to a running task: cooperative cancellation, pause points and progress reporting. */
public interface TaskContext {

    boolean isCancelled();

    /**
     * Call regularly in long loops. Blocks while the scheduler is paused and throws
     * {@link CancellationException} once the task has been cancelled.
     */
    void checkpoint() throws InterruptedException;

    void progress(double fraction, String message);
}
