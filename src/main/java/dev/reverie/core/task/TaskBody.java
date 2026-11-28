package dev.reverie.core.task;

/** Work executed on a scheduler worker thread. Must only touch immutable snapshots, never live game objects. */
@FunctionalInterface
public interface TaskBody<T> {
    T run(TaskContext ctx) throws Exception;
}
