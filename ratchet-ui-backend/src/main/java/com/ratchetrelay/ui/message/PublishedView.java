package com.ratchetrelay.ui.message;

import java.util.Objects;

/** What became of one published message: its id and the server's answer. Never the value. */
public final class PublishedView {

    private final String messageId;
    private final String result;

    /**
     * @param messageId the message's id (a UUID)
     * @param result {@code PUBLISHED}, or {@code DUPLICATE} when the transaction already held the
     *     id
     */
    public PublishedView(String messageId, String result) {
        this.messageId = Objects.requireNonNull(messageId, "messageId");
        this.result = Objects.requireNonNull(result, "result");
    }

    /**
     * @return the message's id (a UUID)
     */
    public String messageId() {
        return messageId;
    }

    /**
     * @return {@code PUBLISHED}, or {@code DUPLICATE} when the transaction already held the id
     */
    public String result() {
        return result;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof PublishedView p
                && p.messageId.equals(messageId)
                && p.result.equals(result);
    }

    @Override
    public int hashCode() {
        return Objects.hash(messageId, result);
    }

    @Override
    public String toString() {
        return "PublishedView{" + messageId + " " + result + "}";
    }
}
