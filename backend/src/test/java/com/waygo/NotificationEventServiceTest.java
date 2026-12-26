package com.waygo;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.waygo.events.dto.NotificationChanged;
import com.waygo.events.mapper.LifecycleEventMapper;
import com.waygo.events.service.impl.NotificationEventServiceImpl;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;

class NotificationEventServiceTest {
  private final LifecycleEventMapper mapper = org.mockito.Mockito.mock(LifecycleEventMapper.class);
  private final ApplicationEventPublisher eventPublisher =
      org.mockito.Mockito.mock(ApplicationEventPublisher.class);
  private final NotificationEventServiceImpl service =
      new NotificationEventServiceImpl(mapper, eventPublisher);

  @Test
  void reportNoticeContainsOnlyRecipientCaseAndEventReferences() {
    when(mapper.lastInsertedId()).thenReturn(71L);
    service.notifyReport(12L, 91L);
    InOrder order = inOrder(mapper, eventPublisher);
    order.verify(mapper).createLifecycleEvent("REPORT_UPDATED", 91L);
    order.verify(mapper).lastInsertedId();
    order.verify(mapper).createReportNotification(12L, 91L, 71L);
    order.verify(eventPublisher).publishEvent(new NotificationChanged(List.of(12L)));
    order.verifyNoMoreInteractions();
  }

  @Test
  void createsLifecycleEventBeforePersistingNotificationsForEachRecipient() {
    when(mapper.lastInsertedId()).thenReturn(71L);

    long eventId = service.createEvent("TRIP_UPDATED", 31L);
    service.notifyMembers(
        List.of(Map.of("userId", 11L), Map.of("userId", 12L)), 31L, eventId, "TRIP_UPDATED");

    InOrder order = inOrder(mapper);
    order.verify(mapper).createLifecycleEvent("TRIP_UPDATED", 31L);
    order.verify(mapper).lastInsertedId();
    order.verify(mapper).createLifecycleNotification(11L, 31L, 71L, "TRIP_UPDATED");
    order.verify(mapper).createLifecycleNotification(12L, 31L, 71L, "TRIP_UPDATED");
    order.verifyNoMoreInteractions();
    verify(eventPublisher).publishEvent(new NotificationChanged(List.of(11L)));
    verify(eventPublisher).publishEvent(new NotificationChanged(List.of(12L)));
  }

  @Test
  void notifyingOneUserDoesNotFanOutToOtherUsers() {
    service.notifyUser(12L, 31L, 71L, "APPLICATION_ACCEPTED");

    verify(mapper).createLifecycleNotification(12L, 31L, 71L, "APPLICATION_ACCEPTED");
    verify(eventPublisher).publishEvent(new NotificationChanged(List.of(12L)));
  }
}
