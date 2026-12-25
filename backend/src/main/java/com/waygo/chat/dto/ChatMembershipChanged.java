package com.waygo.chat.dto;

import java.util.List;

public record ChatMembershipChanged(List<Long> users) {
  public ChatMembershipChanged {
    users = List.copyOf(users);
  }
}
