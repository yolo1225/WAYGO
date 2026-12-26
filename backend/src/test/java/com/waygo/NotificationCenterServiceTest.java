package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.waygo.chat.service.TripChatLifecycleService;
import com.waygo.contact.service.TripContactLifecycleService;
import com.waygo.identity.service.AuthService;
import com.waygo.platform.exception.ApiError;
import com.waygo.trip.mapper.TripMapper;
import com.waygo.trip.service.impl.TripServiceImpl;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import tools.jackson.databind.ObjectMapper;

class NotificationCenterServiceTest {
  private final TripMapper mapper = mock(TripMapper.class);
  private final TripServiceImpl service =
      new TripServiceImpl(
          mapper,
          mock(AuthService.class),
          new ObjectMapper(),
          mock(com.waygo.events.service.NotificationEventService.class),
          mock(TripContactLifecycleService.class),
          mock(TripChatLifecycleService.class),
          java.time.Clock.systemUTC());

  @Test
  void notificationCursorBindsAccountAndUnreadFilterAndCountRemainsGlobal() {
    when(mapper.listNotifications(5L, true, null, 2))
        .thenReturn(List.of(notice("12"), notice("10")));
    when(mapper.unreadNotificationCount(5L)).thenReturn(3);
    MockHttpServletRequest firstRequest = new MockHttpServletRequest();
    firstRequest.addParameter("unreadOnly", "true");
    firstRequest.addParameter("limit", "1");

    Map<String, Object> first = service.notifications(5L, firstRequest);

    assertThat(first.get("unreadCount")).isEqualTo(3);
    assertThat(first.get("nextCursor")).isInstanceOf(String.class);
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> firstItems = (List<Map<String, Object>>) first.get("items");
    assertThat(firstItems).extracting(item -> item.get("notificationId")).containsExactly("12");

    MockHttpServletRequest nextRequest = new MockHttpServletRequest();
    nextRequest.addParameter("unreadOnly", "true");
    nextRequest.addParameter("limit", "1");
    nextRequest.addParameter("cursor", (String) first.get("nextCursor"));
    when(mapper.listNotifications(5L, true, 12L, 2)).thenReturn(List.of(notice("10")));
    service.notifications(5L, nextRequest);
    verify(mapper).listNotifications(5L, true, 12L, 2);
  }

  @Test
  void notificationCursorCannotBeReusedForAnotherAccountOrFilter() {
    when(mapper.listNotifications(5L, true, null, 2))
        .thenReturn(List.of(notice("12"), notice("10")));
    when(mapper.unreadNotificationCount(5L)).thenReturn(3);
    MockHttpServletRequest firstRequest = new MockHttpServletRequest();
    firstRequest.addParameter("unreadOnly", "true");
    firstRequest.addParameter("limit", "1");
    String cursor = (String) service.notifications(5L, firstRequest).get("nextCursor");

    MockHttpServletRequest changedFilter = new MockHttpServletRequest();
    changedFilter.addParameter("unreadOnly", "false");
    changedFilter.addParameter("cursor", cursor);
    assertThatThrownBy(() -> service.notifications(5L, changedFilter))
        .isInstanceOf(ApiError.class)
        .hasMessage("分页游标无效");

    MockHttpServletRequest otherAccount = new MockHttpServletRequest();
    otherAccount.addParameter("unreadOnly", "true");
    otherAccount.addParameter("cursor", cursor);
    assertThatThrownBy(() -> service.notifications(6L, otherAccount))
        .isInstanceOf(ApiError.class)
        .hasMessage("分页游标无效");
  }

  private Map<String, Object> notice(String id) {
    return Map.of(
        "notificationId",
        id,
        "kind",
        "TRIP_UPDATED",
        "tripId",
        "101",
        "createdAt",
        Timestamp.from(Instant.parse("2026-12-25T12:00:00Z")));
  }
}
