package com.waygo.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.waygo.platform.config.RuntimeConfigProperties;
import com.waygo.platform.service.impl.RuntimeConfigServiceImpl;
import org.junit.jupiter.api.Test;

class RuntimeConfigServiceTest {
  @Test
  void disabledOrUnapprovedConfigurationRedactsBrowserCredentials() {
    for (var properties :
        new RuntimeConfigProperties[] {
          new RuntimeConfigProperties(false, true, "browser-key", "browser-code"),
          new RuntimeConfigProperties(true, false, "browser-key", "browser-code"),
          new RuntimeConfigProperties(true, true, " ", "browser-code"),
          new RuntimeConfigProperties(true, true, "browser-key", null)
        }) {
      var settings = new RuntimeConfigServiceImpl(properties).read().amap();
      assertThat(settings.enabled()).isFalse();
      assertThat(settings.webKey()).isEmpty();
      assertThat(settings.securityCode()).isEmpty();
    }
  }

  @Test
  void enabledConfigurationReturnsOnlyExplicitBrowserSettings() {
    var settings =
        new RuntimeConfigServiceImpl(new RuntimeConfigProperties(true, true, " key ", " code "))
            .read()
            .amap();
    assertThat(settings.enabled()).isTrue();
    assertThat(settings.webKey()).isEqualTo("key");
    assertThat(settings.securityCode()).isEqualTo("code");
  }
}
