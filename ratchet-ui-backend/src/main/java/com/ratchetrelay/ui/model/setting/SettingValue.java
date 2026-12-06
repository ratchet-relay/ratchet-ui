package com.ratchetrelay.ui.model.setting;

import java.util.Objects;
import java.util.Optional;

/**
 * A UI setting in force: its value, where it comes from, and what a reset falls back to. A stored
 * value wins, else the property, else the built-in default.
 *
 * @param <T> the kind of value
 */
public final class SettingValue<T> {

    private final T value;
    private final SettingSource source;
    private final T fallback;

    private SettingValue(T value, SettingSource source, T fallback) {
        this.value = value;
        this.source = source;
        this.fallback = fallback;
    }

    /**
     * Applies the rule: stored, else property, else built-in.
     *
     * @param <T> the kind of value
     * @param stored the value in the {@code setting} table, null when none
     * @param property the value the property gives, null when none
     * @param builtIn the built-in default, null when there is none
     * @return the setting in force
     */
    public static <T> SettingValue<T> of(T stored, T property, T builtIn) {
        T fallback = property != null ? property : builtIn;

        if (stored != null) {
            return new SettingValue<>(stored, SettingSource.ADMIN, fallback);
        }

        return new SettingValue<>(
                fallback,
                property != null ? SettingSource.PROPERTY : SettingSource.BUILT_IN,
                fallback);
    }

    /**
     * @return the value in force, empty when nothing sets it and there is no built-in default
     */
    public Optional<T> value() {
        return Optional.ofNullable(value);
    }

    /**
     * @return where the value comes from
     */
    public SettingSource source() {
        return source;
    }

    /**
     * @return whether an admin's value is stored (so a reset changes something)
     */
    public boolean isStored() {
        return source == SettingSource.ADMIN;
    }

    /**
     * @return what the setting falls back to on a reset: the property, else the built-in default;
     *     empty when neither gives one
     */
    public Optional<T> fallback() {
        return Optional.ofNullable(fallback);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof SettingValue<?> s
                && Objects.equals(s.value, value)
                && s.source == source
                && Objects.equals(s.fallback, fallback);
    }

    @Override
    public int hashCode() {
        return Objects.hash(value, source, fallback);
    }

    @Override
    public String toString() {
        return "SettingValue{" + value + " from " + source.id() + ", default " + fallback + "}";
    }
}
