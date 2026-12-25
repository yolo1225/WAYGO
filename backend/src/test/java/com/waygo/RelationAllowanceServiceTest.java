package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.waygo.platform.exception.ApiError;
import com.waygo.relation.dto.PairState;
import com.waygo.relation.mapper.RelationMapper;
import com.waygo.relation.service.impl.RelationServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

class RelationAllowanceServiceTest {
  private final RelationMapper mapper = mock(RelationMapper.class);
  private final RelationServiceImpl service =
      new RelationServiceImpl(mapper, mock(ApplicationEventPublisher.class));

  @Test
  void eachSenderConsumesTheirOwnCounter() {
    service.consume(new PairState(7, 11, 12, 4, false, false), 11);
    service.consume(new PairState(7, 11, 12, 0, false, false), 12);
    verify(mapper).consume(7, true);
    verify(mapper).consume(7, false);
    verifyNoMoreInteractions(mapper);
  }

  @Test
  void mutualMessagesLeaveStoredQuotaUnchangedAndUnfollowingRestoresLimit() {
    service.consume(new PairState(7, 11, 12, 5, true, false), 11);
    verifyNoInteractions(mapper);
    assertThatThrownBy(() -> service.consume(new PairState(7, 11, 12, 5, false, false), 11))
        .isInstanceOfSatisfying(
            ApiError.class, error -> assertThat(error.code()).isEqualTo("DM_LIMIT_REACHED"));
    verifyNoInteractions(mapper);
  }

  @Test
  void blockTakesPrecedenceOverMutualFollowing() {
    assertThatThrownBy(() -> service.consume(new PairState(7, 11, 12, 0, true, true), 11))
        .isInstanceOfSatisfying(
            ApiError.class, error -> assertThat(error.code()).isEqualTo("NOT_FOUND"));
    verifyNoInteractions(mapper);
  }
}
