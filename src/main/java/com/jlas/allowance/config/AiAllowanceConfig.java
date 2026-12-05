package com.jlas.allowance.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AiAllowanceProperties.class)
class AiAllowanceConfig {
}
