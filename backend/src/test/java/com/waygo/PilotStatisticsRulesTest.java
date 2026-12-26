package com.waygo;

import static org.assertj.core.api.Assertions.*;

import com.waygo.operations.domain.PilotStatisticsRules;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class PilotStatisticsRulesTest {
  @Test
  void datesAreInclusiveShanghaiDaysAndRejectMissingInvalidOrReversedDates() {
    var range = PilotStatisticsRules.range("2027-01-01", "2027-01-01");
    assertThat(range.from()).isEqualTo(Instant.parse("2026-12-31T16:00:00Z"));
    assertThat(range.until()).isEqualTo(Instant.parse("2027-01-01T16:00:00Z"));
    assertThatThrownBy(() -> PilotStatisticsRules.range(null, "2027-01-01"))
        .isInstanceOf(RuntimeException.class);
    assertThatThrownBy(() -> PilotStatisticsRules.range("2027-02-30", "2027-03-01"))
        .isInstanceOf(RuntimeException.class);
    assertThatThrownBy(() -> PilotStatisticsRules.range("2027-01-02", "2027-01-01"))
        .isInstanceOf(RuntimeException.class);
  }

  @Test
  void medianRetainsFractionsAndEmptySamplesAndZeroDenominatorsAreNull() {
    assertThat(PilotStatisticsRules.median(List.of())).isNull();
    assertThat(PilotStatisticsRules.median(List.of(4.0, 1.0, 2.0, 3.0))).isEqualTo(2.5);
    assertThat(PilotStatisticsRules.median(List.of(9.0, 1.0, 3.0))).isEqualTo(3.0);
    assertThat(PilotStatisticsRules.ratio(0, 0)).isNull();
    assertThat(PilotStatisticsRules.ratio(0, 2)).isZero();
    assertThat(PilotStatisticsRules.ratio(1, 2)).isEqualTo(0.5);
  }
}
