package com.ratchetrelay.ui.acl;

import com.ratchetrelay.ui.rights.AclGateway;
import com.ratchetrelay.ui.rights.ClusterCalls;
import com.ratchetrelay.ui.rights.ClusterWrites;
import com.ratchetrelay.ui.rights.RightsService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** ACL rules. */
@Configuration(proxyBeanMethods = false)
public class AclConfiguration {

    @Bean
    Acls acls(ClusterCalls calls, ClusterWrites writes, AclGateway gateway, RightsService rights) {
        return new DefaultAcls(calls, writes, gateway, rights);
    }
}
