package com.waygo;

import static org.assertj.core.api.Assertions.*;

import com.waygo.operations.domain.PlaceRules;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class PlaceRulesTest {
  @Test
  void namesCollapseUnicodeWhitespaceAndUseRootCaseWithoutMergingAliases() {
    Locale previous = Locale.getDefault();
    try {
      Locale.setDefault(Locale.forLanguageTag("tr-TR"));
      assertThat(PlaceRules.name("\u3000I\t  Station\u00a0")).isEqualTo("I Station");
      assertThat(PlaceRules.search("I Station")).isEqualTo("i station");
      assertThat(PlaceRules.name("😀".repeat(120))).hasSize(240);
      assertThatThrownBy(() -> PlaceRules.name("😀".repeat(121))).hasMessageContaining("地点");
      assertThatThrownBy(() -> PlaceRules.name("\u3000\u00a0")).hasMessageContaining("地点");
    } finally {
      Locale.setDefault(previous);
    }
  }
}
