package com.waygo.platform.dto;

public record RuntimeConfigResponse(AmapSettings amap) {
  public record AmapSettings(boolean enabled, String webKey, String securityCode) {}
}
