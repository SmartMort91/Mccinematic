package dev.reverie.core.task;

/** Lower ordinal runs first when several tasks are queued. */
public enum TaskPriority {
    INTERACTIVE,
    NORMAL,
    BACKGROUND
}
