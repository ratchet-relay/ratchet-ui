package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.repository.AclRepository;
import com.ratchetrelay.ui.service.AclService;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.service.impl.AclServiceImpl;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** ACL rules. */
@Configuration(proxyBeanMethods = false)
public class AclConfiguration {

    @Bean
    AclService acls(
            ClusterCalls calls, ClusterWrites writes, AclRepository gateway, RightsService rights) {
        return new AclServiceImpl(calls, writes, gateway, rights);
    }
}
