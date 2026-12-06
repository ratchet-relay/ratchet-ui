package com.ratchetrelay.ui.crypto;

import java.util.concurrent.Semaphore;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

/**
 * Argon2id through Bouncy Castle. At most two derivations run at a time (each holds its memory, 64
 * MiB by default), so many passphrase unlocks at once cannot exhaust the heap; the others wait.
 */
public final class Argon2idKdf implements PassphraseKdf {

    private static final int AT_ONCE = 2;

    private final KdfParameters defaults;
    private final Semaphore running = new Semaphore(AT_ONCE, true);

    /**
     * @param defaults the parameters new passphrases get
     */
    public Argon2idKdf(KdfParameters defaults) {
        this.defaults = defaults;
    }

    @Override
    public KdfParameters defaults() {
        return defaults;
    }

    @Override
    public byte[] derive(char[] passphrase, byte[] salt, KdfParameters parameters) {
        Argon2Parameters p =
                new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                        .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                        .withMemoryAsKB(parameters.memoryKib())
                        .withIterations(parameters.iterations())
                        .withParallelism(parameters.parallelism())
                        .withSalt(salt)
                        .build();
        Argon2BytesGenerator generator = new Argon2BytesGenerator();
        generator.init(p);
        byte[] out = new byte[KeyWrap.KEY_BYTES];
        running.acquireUninterruptibly();

        try {
            generator.generateBytes(passphrase, out);
        } finally {
            running.release();
        }

        return out;
    }
}
