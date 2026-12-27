package com.waygo.platform.service.impl;

import com.waygo.platform.config.RuntimeConfigProperties;
import com.waygo.platform.dto.RuntimeConfigResponse;
import com.waygo.platform.dto.RuntimeConfigResponse.AmapSettings;
import com.waygo.platform.service.RuntimeConfigService;
import org.springframework.stereotype.Service;

@Service
public class RuntimeConfigServiceImpl implements RuntimeConfigService {
  private final RuntimeConfigProperties properties;

  public RuntimeConfigServiceImpl(RuntimeConfigProperties properties) {
    this.properties = properties;
  }

  @Override
  public RuntimeConfigResponse read() {
    String webKey = clean(properties.webKey());
    String securityCode = clean(properties.securityCode());
    boolean enabled =
        properties.enabled()
            && properties.formUseAllowed()
            && !webKey.isEmpty()
            && !securityCode.isEmpty();
    return new RuntimeConfigResponse(
        new AmapSettings(enabled, enabled ? webKey : "", enabled ? securityCode : ""));
  }

  private static String clean(String value) {
    return value == null ? "" : value.strip();
  }
}
