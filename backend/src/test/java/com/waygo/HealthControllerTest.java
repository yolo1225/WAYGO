package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;

import com.waygo.platform.health.controller.HealthController;
import org.junit.jupiter.api.Test;

class HealthControllerTest {

  private final HealthController controller = new HealthController();

  @Test
  void healthEndpointReturnsUp() {
    assertThat(controller.health()).containsEntry("status", "UP");
  }
}
