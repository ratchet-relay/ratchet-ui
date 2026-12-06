package com.ratchetrelay.ui.support;

import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.setting.SettingValue;
import java.util.function.Function;

/**
 * The audit event of a change or a reset of one UI setting: its name, the old and new values, and
 * where each came from.
 */
public final class SettingAudits {

    private SettingAudits() {}

    /**
     * @param <T> the kind of value
     * @param action the audit action, such as {@code settings.admin-proof}
     * @param target the audit target, such as {@code settings}
     * @param key the setting's name in the {@code setting} table
     * @param before the setting before
     * @param after the setting after
     * @param reset whether the stored value was deleted (else one was stored)
     * @param format how a value is written in the details
     * @return the event: details {@code setting}, {@code change} ({@code set} or {@code reset}),
     *     {@code old}, {@code new}, {@code old-source} and {@code new-source}; a value that is not
     *     there is left out
     */
    public static <T> AuditEvent event(
            String action,
            String target,
            String key,
            SettingValue<T> before,
            SettingValue<T> after,
            boolean reset,
            Function<T, String> format) {
        return AuditEvent.builder(action, AuditOutcome.OK)
                .target(target)
                .detail("setting", key)
                .detail("change", reset ? "reset" : "set")
                .detail("old", before.value().map(format).orElse(null))
                .detail("new", after.value().map(format).orElse(null))
                .detail("old-source", before.source().id())
                .detail("new-source", after.source().id())
                .build();
    }
}
