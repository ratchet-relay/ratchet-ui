package com.ratchetrelay.ui.topic;

import com.ratchetrelay.ui.rights.ClusterCalls;
import com.ratchetrelay.ui.rights.ClusterWrites;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Topics. */
@Configuration(proxyBeanMethods = false)
public class TopicConfiguration {

    /** Topic calls through the SDK (tests put a fake in its place). */
    @Bean
    TopicGateway topicGateway() {
        return new SdkTopicGateway();
    }

    @Bean
    Topics topics(ClusterCalls calls, ClusterWrites writes, TopicGateway gateway) {
        return new DefaultTopics(calls, writes, gateway);
    }
}
