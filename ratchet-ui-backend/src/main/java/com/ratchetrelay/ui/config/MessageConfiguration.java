package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.repository.MessageRepository;
import com.ratchetrelay.ui.repository.impl.MessageRepositoryImpl;
import com.ratchetrelay.ui.service.MessageService;
import com.ratchetrelay.ui.service.impl.MessageServiceImpl;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Publishing and prepared transactions. */
@Configuration(proxyBeanMethods = false)
public class MessageConfiguration {

    /** Messaging calls through the SDK (tests put a fake in its place). */
    @Bean
    MessageRepository messageGateway() {
        return new MessageRepositoryImpl();
    }

    @Bean
    MessageService messages(ClusterCalls calls, ClusterWrites writes, MessageRepository gateway) {
        return new MessageServiceImpl(calls, writes, gateway);
    }
}
