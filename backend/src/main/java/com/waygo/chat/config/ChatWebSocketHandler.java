package com.waygo.chat.config;

import com.waygo.chat.service.ConversationService;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.ObjectMapper;

final class ChatWebSocketHandler extends TextWebSocketHandler {
  private static final int POLICY_VIOLATION = 1008;
  private static final Set<WebSocketSession> SESSIONS = ConcurrentHashMap.newKeySet();
  private final ConversationService conversations;
  private final ObjectMapper json = new ObjectMapper();

  ChatWebSocketHandler(ConversationService conversations) {
    this.conversations = conversations;
  }

  static void relationshipChanged(long actor, long target) {
    for (WebSocketSession peer : SESSIONS) {
      Object id = peer.getAttributes().get("userId");
      if (peer.isOpen()
          && id instanceof Number n
          && (n.longValue() == actor || n.longValue() == target)) {
        try {
          synchronized (peer) {
            peer.sendMessage(new TextMessage("{\"type\":\"conversation.changed\"}"));
          }
        } catch (java.io.IOException failure) {
          SESSIONS.remove(peer);
        }
      }
    }
  }

  static void notificationsChanged(List<Long> recipients) {
    Set<Long> recipientSet = Set.copyOf(recipients);
    for (WebSocketSession peer : SESSIONS) {
      Object id = peer.getAttributes().get("userId");
      if (peer.isOpen() && id instanceof Number n && recipientSet.contains(n.longValue())) {
        try {
          synchronized (peer) {
            peer.sendMessage(new TextMessage("{\"type\":\"notifications.changed\"}"));
          }
        } catch (java.io.IOException failure) {
          SESSIONS.remove(peer);
        }
      }
    }
  }

  @Override
  protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
    var body = json.readTree(message.getPayload());
    long userId = ((Number) session.getAttributes().get("userId")).longValue();
    String type = body.path("type").asText();
    if (type.equals("session.init")) {
      if (!body.path("csrfToken").asText().equals(session.getAttributes().get("csrfToken"))) {
        session.close(
            new org.springframework.web.socket.CloseStatus(POLICY_VIOLATION, "CSRF invalid"));
        return;
      }
      send(session, Map.of("type", "session.ready"));
      SESSIONS.add(session);
      session.getAttributes().put("initialized", true);
      return;
    }
    if (!Boolean.TRUE.equals(session.getAttributes().get("initialized"))) {
      session.close(
          new org.springframework.web.socket.CloseStatus(
              POLICY_VIOLATION, "Session not initialized"));
      return;
    }
    if (!type.equals("message.send")) {
      send(session, Map.of("type", "error", "code", "VALIDATION_FAILED"));
      return;
    }
    try {
      var result =
          conversations.send(
              userId,
              body.path("conversationId").asLong(),
              body.path("clientMessageId").asText(),
              body.path("text").asText());
      long conversationId = Long.parseLong(result.conversationId());
      send(
          session,
          Map.of(
              "type", "message.ack",
              "requestId", body.path("requestId").asText(),
              "conversationId", result.conversationId(),
              "clientMessageId", body.path("clientMessageId").asText(),
              "messageId", result.messageId(),
              "seq", result.seq()));
      for (WebSocketSession peer : SESSIONS) {
        if (peer.isOpen()
            && peer != session
            && conversations.canReceive(
                ((Number) peer.getAttributes().get("userId")).longValue(),
                conversationId,
                Long.parseLong(result.seq())))
          send(
              peer,
              Map.of(
                  "type",
                  "conversation.changed",
                  "conversationId",
                  result.conversationId(),
                  "seq",
                  result.seq()));
      }
    } catch (RuntimeException error) {
      send(
          session,
          Map.of(
              "type",
              "error",
              "requestId",
              body.path("requestId").asText(),
              "code",
              error instanceof com.waygo.platform.exception.ApiError api
                  ? api.code()
                  : "MESSAGE_REJECTED",
              "message",
              error instanceof com.waygo.platform.exception.ApiError
                  ? error.getMessage()
                  : "消息发送失败，请重试。"));
    }
  }

  @Override
  public void afterConnectionClosed(
      WebSocketSession session, org.springframework.web.socket.CloseStatus status) {
    SESSIONS.remove(session);
  }

  private void send(WebSocketSession session, Object body) throws Exception {
    synchronized (session) {
      session.sendMessage(new TextMessage(json.writeValueAsString(body)));
    }
  }
}
