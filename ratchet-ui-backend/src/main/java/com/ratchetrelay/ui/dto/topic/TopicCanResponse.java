package com.ratchetrelay.ui.dto.topic;

/**
 * What the user's rules allow on a topic.
 *
 * @param admin alter, drop, extensions
 * @param publish publish to it
 * @param consume consume it, sample it
 */
public record TopicCanResponse(boolean admin, boolean publish, boolean consume) {}
