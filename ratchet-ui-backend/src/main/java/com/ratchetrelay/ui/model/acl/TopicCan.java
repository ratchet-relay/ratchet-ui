package com.ratchetrelay.ui.model.acl;

/**
 * What a user's own rules allow on one topic, worked out with the server's pattern match: {@code
 * admin} (alter, drop, extensions), {@code publish}, {@code consume} (sample). For the browser to
 * hide what is not allowed; the server still decides every call.
 */
public final class TopicCan {

    private final boolean admin;
    private final boolean publish;
    private final boolean consume;

    /**
     * @param admin admin on the topic
     * @param publish publish to it
     * @param consume consume it
     */
    public TopicCan(boolean admin, boolean publish, boolean consume) {
        this.admin = admin;
        this.publish = publish;
        this.consume = consume;
    }

    /**
     * @return admin on the topic
     */
    public boolean admin() {
        return admin;
    }

    /**
     * @return publish to it
     */
    public boolean publish() {
        return publish;
    }

    /**
     * @return consume it
     */
    public boolean consume() {
        return consume;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof TopicCan c
                && c.admin == admin
                && c.publish == publish
                && c.consume == consume;
    }

    @Override
    public int hashCode() {
        return (admin ? 4 : 0) + (publish ? 2 : 0) + (consume ? 1 : 0);
    }

    @Override
    public String toString() {
        return "TopicCan{admin " + admin + ", publish " + publish + ", consume " + consume + "}";
    }
}
