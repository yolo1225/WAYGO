package com.waygo.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("waygo.amap")
public record RuntimeConfigProperties(
    boolean enabled, boolean formUseAllowed, String webKey, String securityCode) {}
