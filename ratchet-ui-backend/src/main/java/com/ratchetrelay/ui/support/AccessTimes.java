package com.ratchetrelay.ui.support;

import com.ratchetrelay.ui.model.setting.AccessSetting;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;

/** The values of the {@link AccessSetting}s in force. */
public final class AccessTimes {

    private final Map<AccessSetting, Long> values;

    private AccessTimes(Builder b) {
        this.values = new EnumMap<>(b.values);
    }

    /**
     * @return a builder holding the defaults
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * @return the defaults
     */
    public static AccessTimes defaults() {
        return builder().build();
    }

    /**
     * @return a builder holding these values
     */
    public Builder toBuilder() {
        Builder b = new Builder();
        b.values.putAll(values);
        return b;
    }

    /**
     * @param setting a setting
     * @return its value, in its unit
     */
    public long value(AccessSetting setting) {
        return values.get(setting);
    }

    /**
     * @return how long a cluster client may stay unused
     */
    public Duration idleClose() {
        return duration(AccessSetting.IDLE_CLOSE);
    }

    /**
     * @return how long rights are cached
     */
    public Duration rightsCache() {
        return duration(AccessSetting.RIGHTS_CACHE);
    }

    /**
     * @return how long a proof of admin on {@code *} counts
     */
    public Duration adminProof() {
        return duration(AccessSetting.ADMIN_PROOF);
    }

    /**
     * @return how long a session certificate lasts, before its cuts
     */
    public Duration sessionCertificate() {
        return duration(AccessSetting.SESSION_CERT_MINUTES);
    }

    /**
     * @return how long before its intermediate ends a cluster shows the issuer banner
     */
    public Duration issuerBanner() {
        return duration(AccessSetting.ISSUER_BANNER_DAYS);
    }

    private Duration duration(AccessSetting setting) {
        return setting.duration(value(setting));
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof AccessTimes t && t.values.equals(values);
    }

    @Override
    public int hashCode() {
        return values.hashCode();
    }

    @Override
    public String toString() {
        return "AccessTimes" + values;
    }

    /** Builds {@link AccessTimes}; starts from the defaults. */
    public static final class Builder {

        private final Map<AccessSetting, Long> values = new EnumMap<>(AccessSetting.class);

        private Builder() {
            for (AccessSetting s : AccessSetting.values()) {
                values.put(s, s.defaultValue());
            }
        }

        /**
         * @param setting a setting
         * @param value its value, in its unit, within its bounds
         * @return this builder
         * @throws IllegalArgumentException when out of bounds
         */
        public Builder set(AccessSetting setting, long value) {
            if (!setting.allows(value)) {
                throw new IllegalArgumentException(
                        setting.field() + " is " + setting.range() + ", not " + value);
            }

            values.put(setting, value);
            return this;
        }

        /**
         * @return the values
         */
        public AccessTimes build() {
            return new AccessTimes(this);
        }
    }
}
