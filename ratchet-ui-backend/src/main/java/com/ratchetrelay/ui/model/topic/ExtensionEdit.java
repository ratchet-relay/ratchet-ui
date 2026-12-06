package com.ratchetrelay.ui.model.topic;

import java.util.List;
import java.util.Objects;

/** A change to the extensions enabled on a topic: the extensions' version the user read. */
public final class ExtensionEdit {

    private final String name;
    private final long extensionVersion;
    private final List<String> enable;
    private final List<String> disable;

    /**
     * @param name the topic's name
     * @param extensionVersion the extensions' version the user read
     * @param enable the extensions to enable
     * @param disable the extensions to disable
     */
    public ExtensionEdit(
            String name, long extensionVersion, List<String> enable, List<String> disable) {
        this.name = Objects.requireNonNull(name, "name");
        this.extensionVersion = extensionVersion;
        this.enable = List.copyOf(enable);
        this.disable = List.copyOf(disable);
    }

    /**
     * @return the topic's name
     */
    public String name() {
        return name;
    }

    /**
     * @return the extensions' version the user read
     */
    public long extensionVersion() {
        return extensionVersion;
    }

    /**
     * @return the extensions to enable
     */
    public List<String> enable() {
        return enable;
    }

    /**
     * @return the extensions to disable
     */
    public List<String> disable() {
        return disable;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ExtensionEdit e
                && e.name.equals(name)
                && e.extensionVersion == extensionVersion
                && e.enable.equals(enable)
                && e.disable.equals(disable);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, extensionVersion, enable, disable);
    }

    @Override
    public String toString() {
        return "ExtensionEdit{"
                + name
                + " v"
                + extensionVersion
                + " +"
                + enable
                + " -"
                + disable
                + "}";
    }
}
