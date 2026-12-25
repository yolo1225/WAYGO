package com.waygo.chat.service;

import com.waygo.chat.dto.*;
import java.util.List;

public interface ConversationService {
  ConversationIdResponse direct(long user, long target, Long trip);

  ConversationIdResponse consult(long user, long trip);

  List<ConversationResponse> list(long user);

  ChatPage<ConversationResponse> listPage(long user, int limit, String cursor);

  ChatPage<MessageResponse> messages(long user, long id, Long before, Long after, int limit);

  ChatPage<MessageResponse> messages(
      long user, long id, Long before, Long after, int limit, String cursor);

  boolean canRead(long user, long id);

  boolean canReceive(long user, long id, long seq);

  ReadResponse read(long user, long id, long seq);

  List<MemberResponse> members(long user, long id);

  ChatPage<MemberResponse> membersPage(long user, long id, int limit, String cursor);

  MessageResponse send(long user, long id, String clientId, String text);
}
