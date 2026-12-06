package com.ratchetrelay.ui.crypto;

import java.util.Objects;

/**
 * The parameters of Argon2id for a passphrase: memory in KiB, iterations, parallelism. Stored with
 * each passphrase as {@code m=65536,t=3,p=1}, so they can be raised later without breaking stored
 * ones.
 */
public final class KdfParameters {

    /** The name stored with a passphrase. */
    public static final String ARGON2ID = "argon2id";

    private final int memoryKib;
    private final int iterations;
    private final int parallelism;

    private KdfParameters(Builder b) {
        this.memoryKib = b.memoryKib;
        this.iterations = b.iterations;
        this.parallelism = b.parallelism;
    }

    /**
     * Starts a builder with the defaults: 64 MiB, 3 iterations, parallelism 1.
     *
     * @return a builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Reads the stored form.
     *
     * @param text {@code m=<KiB>,t=<iterations>,p=<parallelism>}
     * @return the parameters
     * @throws IllegalArgumentException when it is not that form, or a value is out of range
     */
    public static KdfParameters parse(String text) {
        Builder b = builder();
        boolean m = false;
        boolean t = false;
        boolean p = false;

        for (String part : Objects.requireNonNull(text, "text").split(",", -1)) {
            int eq = part.indexOf('=');

            if (eq != 1) {
                throw new IllegalArgumentException("not KDF parameters: " + text);
            }

            int value;

            try {
                value = Integer.parseInt(part.substring(2));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("not KDF parameters: " + text);
            }

            switch (part.charAt(0)) {
                case 'm' -> {
                    b.memoryKib(value);
                    m = true;
                }
                case 't' -> {
                    b.iterations(value);
                    t = true;
                }
                case 'p' -> {
                    b.parallelism(value);
                    p = true;
                }
                default -> throw new IllegalArgumentException("not KDF parameters: " + text);
            }
        }

        if (!m || !t || !p) {
            throw new IllegalArgumentException("not KDF parameters: " + text);
        }

        return b.build();
    }

    /**
     * @return the memory in KiB
     */
    public int memoryKib() {
        return memoryKib;
    }

    /**
     * @return the iterations
     */
    public int iterations() {
        return iterations;
    }

    /**
     * @return the parallelism
     */
    public int parallelism() {
        return parallelism;
    }

    /**
     * @return the stored form, {@code m=65536,t=3,p=1}
     */
    public String format() {
        return "m=" + memoryKib + ",t=" + iterations + ",p=" + parallelism;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof KdfParameters k
                && k.memoryKib == memoryKib
                && k.iterations == iterations
                && k.parallelism == parallelism;
    }

    @Override
    public int hashCode() {
        return Objects.hash(memoryKib, iterations, parallelism);
    }

    @Override
    public String toString() {
        return format();
    }

    /** Builds {@link KdfParameters}. */
    public static final class Builder {

        private int memoryKib = 64 * 1024;
        private int iterations = 3;
        private int parallelism = 1;

        private Builder() {}

        /**
         * @param value memory in KiB, 1024 (1 MiB) to 1048576 (1 GiB)
         * @return this builder
         */
        public Builder memoryKib(int value) {
            if (value < 1024 || value > 1024 * 1024) {
                throw new IllegalArgumentException(
                        "Argon2id memory is 1024 to 1048576 KiB: " + value);
            }

            this.memoryKib = value;
            return this;
        }

        /**
         * @param value iterations, 1 to 10
         * @return this builder
         */
        public Builder iterations(int value) {
            if (value < 1 || value > 10) {
                throw new IllegalArgumentException("Argon2id iterations are 1 to 10: " + value);
            }

            this.iterations = value;
            return this;
        }

        /**
         * @param value parallelism, 1 to 8
         * @return this builder
         */
        public Builder parallelism(int value) {
            if (value < 1 || value > 8) {
                throw new IllegalArgumentException("Argon2id parallelism is 1 to 8: " + value);
            }

            this.parallelism = value;
            return this;
        }

        /**
         * @return the parameters
         */
        public KdfParameters build() {
            return new KdfParameters(this);
        }
    }
}
