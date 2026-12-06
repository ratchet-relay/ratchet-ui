package com.ratchetrelay.ui.acl;

import com.ratchetrelay.ui.rights.AclGateway;
import com.ratchetrelay.ui.rights.ClusterCalls;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** ACL rules. */
@Configuration(proxyBeanMethods = false)
public class AclConfiguration {

    @Bean
    Acls acls(ClusterCalls calls, AclGateway gateway) {
        return new DefaultAcls(calls, gateway);
    }
}
