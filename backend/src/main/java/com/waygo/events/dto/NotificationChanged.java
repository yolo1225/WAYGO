package com.waygo.events.dto;

import java.util.List;

public record NotificationChanged(List<Long> recipients) {
  public NotificationChanged {
    recipients = List.copyOf(recipients);
  }
}
