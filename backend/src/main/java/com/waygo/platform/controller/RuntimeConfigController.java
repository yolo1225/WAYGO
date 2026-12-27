package com.waygo.platform.controller;

import com.waygo.platform.dto.RuntimeConfigResponse;
import com.waygo.platform.service.RuntimeConfigService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RuntimeConfigController {
  private final RuntimeConfigService service;

  public RuntimeConfigController(RuntimeConfigService service) {
    this.service = service;
  }

  @GetMapping("/api/v1/client-config")
  public RuntimeConfigResponse read() {
    return service.read();
  }
}
