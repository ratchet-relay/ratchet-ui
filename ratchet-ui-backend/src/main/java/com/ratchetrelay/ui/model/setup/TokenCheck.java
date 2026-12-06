package com.ratchetrelay.ui.model.setup;

/** The answer to a setup token. */
public enum TokenCheck {
    /** The token matches: a setup session may open. */
    ACCEPTED,
    /** The token does not match. */
    REFUSED,
    /** Too many wrong tokens from this client; try later. */
    LIMITED,
    /** Setup finished: no token is valid. */
    SETUP_DONE
}
