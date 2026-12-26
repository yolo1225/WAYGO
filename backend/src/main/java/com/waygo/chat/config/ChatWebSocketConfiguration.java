package com.waygo.chat.config;

import com.waygo.chat.service.ConversationService;
import com.waygo.identity.service.AuthService;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.HandshakeInterceptor;

@Configuration
@EnableWebSocket
public class ChatWebSocketConfiguration implements WebSocketConfigurer {
  @org.springframework.transaction.event.TransactionalEventListener
  public void accountStatusChanged(com.waygo.identity.dto.AccountStatusChanged event) {
    if (event.disabled()) ChatWebSocketHandler.accountDisabled(event.userId());
  }

  @org.springframework.transaction.event.TransactionalEventListener
  public void relationshipChanged(com.waygo.relation.dto.RelationshipChanged event) {
    ChatWebSocketHandler.relationshipChanged(event.actorId(), event.targetId());
  }

  @org.springframework.transaction.event.TransactionalEventListener
  public void membershipChanged(com.waygo.chat.dto.ChatMembershipChanged event) {
    for (Long user : event.users()) ChatWebSocketHandler.relationshipChanged(user, user);
  }

  @org.springframework.transaction.event.TransactionalEventListener
  public void notificationsChanged(com.waygo.events.dto.NotificationChanged event) {
    ChatWebSocketHandler.notificationsChanged(event.recipients());
  }

  private final ConversationService conversations;
  private final AuthService auth;
  private final String publicOrigin;

  public ChatWebSocketConfiguration(
      ConversationService conversations,
      AuthService auth,
      @Value("${waygo.public-url}") String publicOrigin) {
    this.conversations = conversations;
    this.auth = auth;
    this.publicOrigin = publicOrigin;
  }

  @Override
  public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
    registry
        .addHandler(new ChatWebSocketHandler(conversations, auth), "/ws/v1")
        .addInterceptors(new SessionHandshakeInterceptor(auth))
        .setAllowedOrigins(publicOrigin);
  }

  private static final class SessionHandshakeInterceptor implements HandshakeInterceptor {
    private final AuthService auth;

    private SessionHandshakeInterceptor(AuthService auth) {
      this.auth = auth;
    }

    @Override
    public boolean beforeHandshake(
        org.springframework.http.server.ServerHttpRequest request,
        org.springframework.http.server.ServerHttpResponse response,
        WebSocketHandler handler,
        Map<String, Object> attributes) {
      if (!(request instanceof org.springframework.http.server.ServletServerHttpRequest servlet))
        return false;
      Long userId = auth.findSessionUser(servlet.getServletRequest());
      if (userId == null) {
        response.setStatusCode(org.springframework.http.HttpStatus.UNAUTHORIZED);
        return false;
      }
      var cookies = servlet.getServletRequest().getCookies();
      if (cookies == null) return false;
      for (var cookie : cookies) {
        if (AuthService.SESSION_COOKIE.equals(cookie.getName()))
          attributes.put("sessionToken", cookie.getValue());
      }
      attributes.put("userId", userId);
      attributes.put("csrfToken", auth.csrf(servlet.getServletRequest()).token());
      return true;
    }

    @Override
    public void afterHandshake(
        org.springframework.http.server.ServerHttpRequest request,
        org.springframework.http.server.ServerHttpResponse response,
        WebSocketHandler handler,
        Exception exception) {}
  }
}
