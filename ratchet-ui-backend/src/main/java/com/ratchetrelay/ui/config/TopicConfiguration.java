package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.repository.TopicRepository;
import com.ratchetrelay.ui.repository.impl.TopicRepositoryImpl;
import com.ratchetrelay.ui.service.TopicService;
import com.ratchetrelay.ui.service.impl.TopicServiceImpl;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Topics. */
@Configuration(proxyBeanMethods = false)
public class TopicConfiguration {

    /** Topic calls through the SDK (tests put a fake in its place). */
    @Bean
    TopicRepository topicGateway() {
        return new TopicRepositoryImpl();
    }

    @Bean
    TopicService topics(ClusterCalls calls, ClusterWrites writes, TopicRepository gateway) {
        return new TopicServiceImpl(calls, writes, gateway);
    }
}
