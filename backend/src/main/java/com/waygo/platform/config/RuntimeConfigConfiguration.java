package com.waygo.platform.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(RuntimeConfigProperties.class)
public class RuntimeConfigConfiguration {}
