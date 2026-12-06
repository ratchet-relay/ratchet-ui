package com.ratchetrelay.ui.dto.message;

/**
 * The message published.
 *
 * @param messageId its id
 * @param result PUBLISHED (an id committed before is dropped at the commit without a word)
 */
public record PublishResponse(String messageId, String result) {}
