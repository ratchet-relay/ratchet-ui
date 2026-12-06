package com.ratchetrelay.ui.message;

import com.ratchetrelay.ui.rights.ClusterCalls;
import com.ratchetrelay.ui.rights.ClusterWrites;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Publishing and prepared transactions. */
@Configuration(proxyBeanMethods = false)
public class MessageConfiguration {

    /** Messaging calls through the SDK (tests put a fake in its place). */
    @Bean
    MessageGateway messageGateway() {
        return new SdkMessageGateway();
    }

    @Bean
    Messages messages(ClusterCalls calls, ClusterWrites writes, MessageGateway gateway) {
        return new DefaultMessages(calls, writes, gateway);
    }
}
