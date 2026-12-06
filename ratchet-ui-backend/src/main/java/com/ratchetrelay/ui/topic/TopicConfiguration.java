package com.ratchetrelay.ui.topic;

import com.ratchetrelay.ui.rights.ClusterCalls;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Topics. */
@Configuration(proxyBeanMethods = false)
public class TopicConfiguration {

    /** Reads through the SDK (tests put a fake in its place). */
    @Bean
    TopicGateway topicGateway() {
        return new SdkTopicGateway();
    }

    @Bean
    Topics topics(ClusterCalls calls, TopicGateway gateway) {
        return new DefaultTopics(calls, gateway);
    }
}
