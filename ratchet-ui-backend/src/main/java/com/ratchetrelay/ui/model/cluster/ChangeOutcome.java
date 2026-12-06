package com.ratchetrelay.ui.model.cluster;

import java.util.Objects;
import java.util.Optional;

/**
 * How a replicated cluster change ended within the backend's wait: done, with what it gave, or
 * pending (the cluster accepted it, the wait ran out, and it may still finish).
 *
 * @param <T> what a done change gives
 */
public final class ChangeOutcome<T> {

    private static final ChangeOutcome<Object> PENDING = new ChangeOutcome<>(null, false);

    private final T value;
    private final boolean done;

    private ChangeOutcome(T value, boolean done) {
        this.value = value;
        this.done = done;
    }

    /**
     * @param value what the change gave
     * @param <T> its type
     * @return a done change
     */
    public static <T> ChangeOutcome<T> done(T value) {
        return new ChangeOutcome<>(Objects.requireNonNull(value, "value"), true);
    }

    /**
     * @param <T> what a done change would give
     * @return a change whose wait ran out
     */
    @SuppressWarnings("unchecked")
    public static <T> ChangeOutcome<T> pending() {
        return (ChangeOutcome<T>) PENDING;
    }

    /**
     * @return whether the change finished within the wait
     */
    public boolean isDone() {
        return done;
    }

    /**
     * @return what the change gave; empty while pending
     */
    public Optional<T> value() {
        return Optional.ofNullable(value);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ChangeOutcome<?> c && c.done == done && Objects.equals(c.value, value);
    }

    @Override
    public int hashCode() {
        return Objects.hash(value, done);
    }

    @Override
    public String toString() {
        return done ? "ChangeOutcome{done " + value + "}" : "ChangeOutcome{pending}";
    }
}
