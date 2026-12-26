package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.waygo.platform.exception.ApiError;
import com.waygo.relation.mapper.RelationMapper;
import com.waygo.relation.service.BlockEffect;
import com.waygo.relation.service.RelationService;
import com.waygo.relation.service.impl.BlockServiceImpl;
import com.waygo.relation.service.impl.RelationServiceImpl;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

class BlockRelationServiceTest {
  private final RelationMapper mapper = mock(RelationMapper.class);
  private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
  private final RelationServiceImpl service = new RelationServiceImpl(mapper, events);

  @Test
  void disabledTargetCannotCreateSocialAuthorizationButBlockMaintenanceRemainsAvailable() {
    when(mapper.exists(12)).thenReturn(true);
    when(mapper.inactive(11, 12)).thenReturn(true);
    when(mapper.lockPair(11, 12))
        .thenReturn(List.of(java.util.Map.of("id", 1L, "low_dm_used", 0, "high_dm_used", 0)));
    assertThatThrownBy(() -> service.lockPair(11, 12)).isInstanceOf(ApiError.class);
    verify(mapper, never()).ensurePair(anyLong(), anyLong());
    assertThat(service.lockBlockPair(11, 12).pairId()).isEqualTo(1);
    verify(mapper).ensurePair(11, 12);
  }

  @Test
  void blockedProfileRelationshipDoesNotExposeExistingFollows() {
    when(mapper.exists(12)).thenReturn(true);
    when(mapper.blocked(11, 12)).thenReturn(true);
    assertThatThrownBy(() -> service.relationship(11, 12))
        .isInstanceOfSatisfying(
            ApiError.class, error -> assertThat(error.code()).isEqualTo("NOT_FOUND"));
    verify(mapper, never()).follows(anyLong(), anyLong());
    verifyNoInteractions(events);
  }

  @Test
  void invalidPairIsRejectedBeforeAnyMutation() {
    for (long target : new long[] {11, 0, -1}) {
      assertThatThrownBy(() -> service.lockPair(11, target))
          .isInstanceOfSatisfying(
              ApiError.class, error -> assertThat(error.code()).isEqualTo("VALIDATION_FAILED"));
    }
    verifyNoInteractions(mapper, events);
  }

  @Test
  void blockPreparesBeforePairLockAndInvalidatesWithinTheSameOperation() {
    var relations = mock(RelationService.class);
    var effect = mock(BlockEffect.class);
    var blocks = new BlockServiceImpl(mapper, relations, List.of(effect), events);
    when(mapper.exists(12)).thenReturn(true);
    blocks.setBlocked(11, 12, true);
    var order = inOrder(effect, relations, mapper, events);
    order.verify(effect).prepare(11, 12);
    order.verify(relations).lockBlockPair(11, 12);
    order.verify(mapper).block(11, 12);
    order.verify(mapper).unfollow(11, 12);
    order.verify(mapper).unfollow(12, 11);
    order.verify(effect).invalidate(11, 12);
    order.verify(mapper).recordBlock(11, 12, 1);
    order.verify(events).publishEvent(any(Object.class));
  }

  @Test
  void repeatingBlockPreservesOriginalTimestampAndDoesNotRepeatSideEffects() {
    var relations = mock(RelationService.class);
    var effect = mock(BlockEffect.class);
    var blocks = new BlockServiceImpl(mapper, relations, List.of(effect), events);
    when(mapper.exists(12)).thenReturn(true);
    when(mapper.ownBlock(11, 12)).thenReturn(true);
    blocks.setBlocked(11, 12, true);
    verify(mapper, never()).block(anyLong(), anyLong());
    verify(mapper, never()).recordBlock(anyLong(), anyLong(), anyInt());
    verify(effect, never()).invalidate(anyLong(), anyLong());
    verifyNoInteractions(events);
  }

  @Test
  void removingOwnBlockDoesNotRestoreOtherAuthorizations() {
    var relations = mock(RelationService.class);
    var effect = mock(BlockEffect.class);
    var blocks = new BlockServiceImpl(mapper, relations, List.of(effect), events);
    when(mapper.exists(12)).thenReturn(true);
    when(mapper.ownBlock(11, 12)).thenReturn(true);
    blocks.setBlocked(11, 12, false);
    verify(mapper).unblock(11, 12);
    verify(mapper).recordBlock(11, 12, 2);
    verify(mapper, never()).follow(anyLong(), anyLong());
    verify(effect, never()).invalidate(anyLong(), anyLong());
  }
}
