package com.waygo.chat.service.impl;

import com.waygo.chat.mapper.ChatLifecycleMapper;
import com.waygo.chat.service.TripChatLifecycleService;
import org.springframework.stereotype.Service;

@Service
public class TripChatLifecycleServiceImpl implements TripChatLifecycleService {
  private final ChatLifecycleMapper mapper;

  public TripChatLifecycleServiceImpl(ChatLifecycleMapper mapper) {
    this.mapper = mapper;
  }

  public void revokeParticipation(long participationId) {
    mapper.revokeParticipation(participationId);
  }
}
