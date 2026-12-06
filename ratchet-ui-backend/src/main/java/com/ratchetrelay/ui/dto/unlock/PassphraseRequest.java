package com.ratchetrelay.ui.dto.unlock;

/** {@code PUT /api/session/passphrase} input. */
public record PassphraseRequest(String passphrase) {

    @Override
    public String toString() {
        return "PassphraseRequest{passphrase=(hidden)}";
    }
}
