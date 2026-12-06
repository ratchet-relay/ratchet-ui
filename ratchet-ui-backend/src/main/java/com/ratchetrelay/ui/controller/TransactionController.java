package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.service.MessageService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/clusters/{id}/transactions/{txid}/commit} and {@code /rollback}: decide a
 * prepared transaction by its id (24 lowercase hexadecimal characters). There is no list: the ids
 * come from the operator. Audited.
 */
@RestController
public class TransactionController {

    private final MessageService messages;

    TransactionController(MessageService messages) {
        this.messages = messages;
    }

    @PostMapping("/api/clusters/{id}/transactions/{txid}/commit")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void commit(@PathVariable long id, @PathVariable String txid, HttpServletRequest request) {
        messages.commit(userId(), request.getSession().getId(), id, txid);
    }

    @PostMapping("/api/clusters/{id}/transactions/{txid}/rollback")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void rollback(@PathVariable long id, @PathVariable String txid, HttpServletRequest request) {
        messages.rollback(userId(), request.getSession().getId(), id, txid);
    }

    private static long userId() {
        return SessionUser.current()
                .orElseThrow(() ->
                        new RefusedException(
                                RefusedException.Reason.STATE, "a signed-in user is needed"))
                .id();
    }
}
