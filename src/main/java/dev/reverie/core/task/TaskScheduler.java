package dev.reverie.core.task;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Prioritised background worker pool with cooperative cancellation, global pause/resume and clean shutdown.
 *
 * <p>Rules for task bodies: never touch live Minecraft objects (take immutable snapshots on the game thread
 * first), call {@link TaskContext#checkpoint()} in long loops, and hand results back through
 * {@link TaskHandle#whenDone} with a {@link MainThreadExecutor}.
 */
public final class TaskScheduler implements AutoCloseable {

    private static final System.Logger LOG = System.getLogger("reverie.tasks");

    private final ThreadPoolExecutor pool;
    private final PriorityBlockingQueue<Runnable> queue = new PriorityBlockingQueue<>();
    private final AtomicLong sequence = new AtomicLong();
    private final Set<TaskHandle<?>> active = ConcurrentHashMap.newKeySet();
    private final Object pauseLock = new Object();
    private volatile boolean paused;
    private volatile boolean shutdown;

    public TaskScheduler(int threads, String threadNamePrefix) {
        int n = Math.max(1, threads);
        AtomicLong threadCounter = new AtomicLong();
        pool = new ThreadPoolExecutor(n, n, 30L, TimeUnit.SECONDS, queue, runnable -> {
            Thread t = new Thread(runnable, threadNamePrefix + "-" + threadCounter.incrementAndGet());
            t.setDaemon(true);
            // Slightly below normal so background work yields to the render/game threads.
            t.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
            return t;
        });
        pool.allowCoreThreadTimeOut(true);
    }

    public int threadCount() {
        return pool.getCorePoolSize();
    }

    /** Resizes the pool. Takes effect for tasks started afterwards. */
    public void setThreadCount(int threads) {
        int n = Math.max(1, threads);
        if (n >= pool.getMaximumPoolSize()) {
            pool.setMaximumPoolSize(n);
            pool.setCorePoolSize(n);
        } else {
            pool.setCorePoolSize(n);
            pool.setMaximumPoolSize(n);
        }
    }

    public <T> TaskHandle<T> submit(String name, TaskPriority priority, TaskBody<T> body) {
        TaskHandle<T> handle = new TaskHandle<>(sequence.incrementAndGet(), name, priority);
        if (shutdown) {
            handle.cancel();
            return handle;
        }
        active.add(handle);
        handle.future().whenComplete((r, e) -> active.remove(handle));
        try {
            pool.execute(new Job<>(handle, body));
        } catch (RejectedExecutionException e) {
            handle.cancel();
        }
        return handle;
    }

    public void pause() {
        paused = true;
    }

    public void resume() {
        synchronized (pauseLock) {
            paused = false;
            pauseLock.notifyAll();
        }
    }

    public boolean isPaused() {
        return paused;
    }

    /** Snapshot of queued + running tasks. */
    public List<TaskHandle<?>> activeTasks() {
        return new ArrayList<>(active);
    }

    public int queuedCount() {
        return queue.size();
    }

    /** Cancels everything, then waits up to {@code timeoutMillis} for running tasks to stop. */
    public void shutdown(long timeoutMillis) {
        shutdown = true;
        for (TaskHandle<?> h : new ArrayList<>(active)) {
            h.cancel();
        }
        resume();
        pool.shutdown();
        try {
            if (!pool.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS)) {
                pool.shutdownNow();
            }
        } catch (InterruptedException e) {
            pool.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        shutdown(2000L);
    }

    private void waitWhilePaused(TaskHandle<?> handle) throws InterruptedException {
        if (!paused) {
            return;
        }
        synchronized (pauseLock) {
            while (paused && !handle.isCancelRequested()) {
                pauseLock.wait(50L);
            }
        }
    }

    private final class Job<T> implements Runnable, Comparable<Job<?>> {
        private final TaskHandle<T> handle;
        private final TaskBody<T> body;
        private final long order;

        Job(TaskHandle<T> handle, TaskBody<T> body) {
            this.handle = handle;
            this.body = body;
            this.order = handle.id();
        }

        @Override
        public int compareTo(Job<?> o) {
            int c = Integer.compare(handle.priority().ordinal(), o.handle.priority().ordinal());
            return c != 0 ? c : Long.compare(order, o.order);
        }

        @Override
        public void run() {
            try {
                waitWhilePaused(handle);
                if (!handle.tryStart()) {
                    return; // cancelled while queued
                }
                TaskContext ctx = new TaskContext() {
                    @Override
                    public boolean isCancelled() {
                        return handle.isCancelRequested();
                    }

                    @Override
                    public void checkpoint() throws InterruptedException {
                        if (handle.isCancelRequested()) {
                            throw new CancellationException();
                        }
                        waitWhilePaused(handle);
                        if (handle.isCancelRequested()) {
                            throw new CancellationException();
                        }
                    }

                    @Override
                    public void progress(double fraction, String message) {
                        handle.setProgress(fraction, message);
                    }
                };
                T result = body.run(ctx);
                if (handle.isCancelRequested()) {
                    handle.markCancelled();
                } else {
                    handle.complete(result);
                }
            } catch (CancellationException e) {
                handle.markCancelled();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                handle.markCancelled();
            } catch (Throwable t) {
                LOG.log(System.Logger.Level.WARNING, "Task '" + handle.name() + "' failed", t);
                handle.fail(t);
            }
        }
    }
}
