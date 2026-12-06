package com.ratchetrelay.ui.model.setting;

/** Where the value of a UI setting in force comes from. */
public enum SettingSource {
    /** Nothing sets it: the built-in default, or no value at all. */
    BUILT_IN("built-in"),
    /** A property or environment variable gives it: the default an admin may override. */
    PROPERTY("property"),
    /** An admin (or the installer in the wizard) stored it in the {@code setting} table. */
    ADMIN("admin");

    private final String id;

    SettingSource(String id) {
        this.id = id;
    }

    /**
     * @return the name in REST bodies and audit details: {@code built-in}, {@code property} or
     *     {@code admin}
     */
    public String id() {
        return id;
    }
}
