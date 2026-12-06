package com.ratchetrelay.ui.node;

import com.ratchetrelay.ui.rights.ClusterCalls;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Nodes, health, data groups and cluster settings. */
@Configuration(proxyBeanMethods = false)
public class NodeConfiguration {

    /** Reads through the SDK (tests put a fake in its place). */
    @Bean
    NodeGateway nodeGateway() {
        return new SdkNodeGateway();
    }

    @Bean
    ClusterNodes clusterNodes(ClusterCalls calls, NodeGateway gateway) {
        return new DefaultClusterNodes(calls, gateway);
    }
}
