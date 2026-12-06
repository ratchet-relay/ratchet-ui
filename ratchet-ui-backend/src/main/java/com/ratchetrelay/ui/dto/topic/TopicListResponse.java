package com.ratchetrelay.ui.dto.topic;

import java.util.List;

/**
 * The topic list.
 *
 * @param topics the topics the user may see
 */
public record TopicListResponse(List<TopicResponse> topics) {}
