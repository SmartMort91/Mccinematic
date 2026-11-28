package dev.reverie.core.task;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;

/**
 * Hand-off queue from worker threads back to the game thread. Workers {@link #execute} callbacks; the
 * mod drains the queue once per client tick, so all game-state mutation stays on the game thread.
 */
public final class MainThreadExecutor implements Executor {

    private final ConcurrentLinkedQueue<Runnable> queue = new ConcurrentLinkedQueue<>();

    @Override
    public void execute(Runnable command) {
        queue.add(command);
    }

    /**
     * Runs queued callbacks on the calling thread until empty or the time budget is spent.
     *
     * @return number of callbacks run
     */
    public int drain(long budgetMillis) {
        long deadline = System.nanoTime() + budgetMillis * 1_000_000L;
        int ran = 0;
        Runnable r;
        while ((r = queue.poll()) != null) {
            try {
                r.run();
            } catch (RuntimeException e) {
                System.getLogger("reverie").log(System.Logger.Level.ERROR, "Main-thread callback failed", e);
            }
            ran++;
            if (System.nanoTime() >= deadline) {
                break;
            }
        }
        return ran;
    }

    public int pending() {
        return queue.size();
    }
}
