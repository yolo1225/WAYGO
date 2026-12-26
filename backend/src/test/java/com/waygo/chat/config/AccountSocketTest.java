package com.waygo.chat.config;

import static org.mockito.Mockito.*;

import com.waygo.chat.service.ConversationService;
import com.waygo.identity.service.AuthService;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

class AccountSocketTest {
  @Test
  void disableClosesEstablishedSocketEvenBeforeInitialization() throws Exception {
    var session = mock(WebSocketSession.class);
    when(session.getAttributes())
        .thenReturn(new HashMap<>(Map.of("userId", 11L, "sessionToken", "token")));
    when(session.isOpen()).thenReturn(true);
    var auth = mock(AuthService.class);
    when(auth.sessionActive("token", 11)).thenReturn(true);
    var conversations = mock(ConversationService.class);
    var handler = new ChatWebSocketHandler(conversations, auth);
    handler.afterConnectionEstablished(session);
    ChatWebSocketHandler.accountDisabled(11);
    verify(session).close(any(CloseStatus.class));
    verifyNoInteractions(conversations);
  }

  @Test
  void everyFrameChecksOriginalSessionAndRejectsSendAfterRevocation() throws Exception {
    var session = mock(WebSocketSession.class);
    when(session.getAttributes())
        .thenReturn(
            new HashMap<>(Map.of("userId", 12L, "sessionToken", "old-token", "initialized", true)));
    var auth = mock(AuthService.class);
    when(auth.sessionActive("old-token", 12)).thenReturn(false);
    var conversations = mock(ConversationService.class);
    var handler = new ChatWebSocketHandler(conversations, auth);
    handler.handleTextMessage(
        session, new TextMessage("{\"type\":\"message.send\",\"conversationId\":1}"));
    verify(auth).sessionActive("old-token", 12);
    verify(session).close(any(CloseStatus.class));
    verifyNoInteractions(conversations);
  }
}
