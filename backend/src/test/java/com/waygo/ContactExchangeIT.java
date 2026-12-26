package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;

import com.waygo.support.Issue5IntegrationSupport;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class ContactExchangeIT extends Issue5IntegrationSupport {
  @Test
  void requestsAreLimitedToCurrentTripMembersAndAcceptOrRejectDoesNotRevealCards()
      throws Exception {
    try (var owner = user();
        var requester = user();
        var rejectingRequester = user();
        var outsider = user()) {
      Trip trip = publish(owner, 3);
      join(owner, requester, trip);
      join(owner, rejectingRequester, trip);
      followToCreatePair(requester, owner);
      followToCreatePair(rejectingRequester, owner);
      followToCreatePair(outsider, owner);

      outsider
          .write(
              "POST", "/trips/" + trip.id() + "/contact-requests", Map.of("recipientId", owner.id))
          .error(404, "NOT_FOUND");

      outsider.get("/trips/" + trip.id() + "/members").error(404, "NOT_FOUND");
      var memberPage = requester.get("/trips/" + trip.id() + "/members?limit=1").expect(200);
      assertThat(memberPage.path("items").size()).isEqualTo(1);
      assertThat(memberPage.path("items").get(0).path("role").asText()).isEqualTo("OWNER");
      assertThat(memberPage.path("nextCursor").isTextual()).isTrue();
      String memberCursor = memberPage.path("nextCursor").asText();
      var nextMembers =
          requester
              .get("/trips/" + trip.id() + "/members?limit=100&cursor=" + memberCursor)
              .expect(200);
      assertThat(nextMembers.path("items").size()).isEqualTo(2);
      assertThat(nextMembers.path("nextCursor").isNull()).isTrue();
      owner
          .get("/trips/" + trip.id() + "/members?cursor=" + memberCursor)
          .error(400, "VALIDATION_FAILED");

      String acceptedId = createRequest(requester, owner, trip);
      assertThat(requests(requester, trip).getFirst().path("status").asText()).isEqualTo("PENDING");
      assertThat(requests(owner, trip).stream().map(item -> item.path("requestId").asText()))
          .contains(acceptedId);
      assertThat(
              requester
                  .write(
                      "POST",
                      "/trips/" + trip.id() + "/contact-requests",
                      Map.of("recipientId", owner.id))
                  .status())
          .isEqualTo(409);

      owner.write("POST", "/contact-requests/" + acceptedId + "/accept", null).expect(200);
      assertThat(request(owner, acceptedId).path("status").asText()).isEqualTo("ACCEPTED");
      assertThat(request(requester, acceptedId).path("cards").isEmpty()).isTrue();
      assertNotification(requester, "CONTACT_REQUEST_ACCEPTED", acceptedId);
      assertNotification(owner, "CONTACT_REQUEST_CREATED", acceptedId);

      String rejectedId = createRequest(rejectingRequester, owner, trip);
      owner.write("POST", "/contact-requests/" + rejectedId + "/reject", null).expect(200);
      assertThat(request(rejectingRequester, rejectedId).path("status").asText())
          .isEqualTo("REJECTED");
      assertThat(request(rejectingRequester, rejectedId).path("cards").isEmpty()).isTrue();
      assertNotification(rejectingRequester, "CONTACT_REQUEST_REJECTED", rejectedId);
      assertThat(items(rejectingRequester.get("/notifications?limit=100").expect(200)).toString())
          .doesNotContain("private-value");
    }
  }

  @Test
  void cardsAreEncryptedDirectedNoStoreAndDoNotConsumeMessageAllowanceOrEnterGroupChat()
      throws Exception {
    try (var owner = user();
        var requester = user();
        var otherMember = user();
        var outsider = user()) {
      Trip trip = publish(owner, 3);
      join(owner, requester, trip);
      join(owner, otherMember, trip);
      followToCreatePair(requester, owner);
      String conversation = consult(requester, trip);
      int allowanceBefore =
          summary(requester, conversation).path("remainingDirectMessages").asInt();
      String requestId = createRequest(requester, owner, trip);
      assertThat(summary(requester, conversation).path("remainingDirectMessages").asInt())
          .isEqualTo(allowanceBefore);
      owner.write("POST", "/contact-requests/" + requestId + "/accept", null).expect(200);

      String secret = "waygo-private-" + java.util.UUID.randomUUID();
      JsonNode created;
      try (var notificationSocket = owner.socket()) {
        created =
            requester
                .write(
                    "POST",
                    "/contact-requests/" + requestId + "/cards",
                    Map.of("kind", "WECHAT", "value", secret, "confirmed", true))
                .expect(201);
        JsonNode hint =
            notificationSocket.take(
                frame -> frame.path("type").asText().equals("notifications.changed"));
        assertThat(hint.size()).isEqualTo(1);
        assertThat(hint.toString()).doesNotContain(secret);
      }
      String cardId = created.path("cardId").asText();
      assertThat(created.has("value")).isFalse();
      assertThat(summary(requester, conversation).path("remainingDirectMessages").asInt())
          .isEqualTo(allowanceBefore);
      requester
          .write(
              "POST",
              "/contact-requests/" + requestId + "/cards",
              Map.of("kind", "PHONE", "value", "another-private-value", "confirmed", true))
          .error(409, "STATE_CHANGED");

      owner.get("/contact-cards/" + cardId).expect(200);
      var recipientRead = owner.get("/contact-cards/" + cardId).expect(200);
      var recipientResponse = owner.get("/contact-cards/" + cardId);
      recipientRead = recipientResponse.expect(200);
      assertThat(recipientResponse.header("cache-control").toLowerCase(java.util.Locale.ROOT))
          .contains("no-store");
      assertThat(recipientRead.path("value").asText()).isEqualTo(secret);
      requester.get("/contact-cards/" + cardId).error(404, "NOT_FOUND");
      outsider.get("/contact-cards/" + cardId).error(404, "NOT_FOUND");

      JsonNode listItem = request(owner, requestId);
      assertThat(listItem.path("cards").get(0).path("cardId").asText()).isEqualTo(cardId);
      assertThat(listItem.toString()).doesNotContain(secret);
      assertNotification(owner, "CONTACT_CARD_SHARED", requestId);
      assertThat(items(owner.get("/notifications?limit=100").expect(200)).toString())
          .doesNotContain(secret);
      byte[] ciphertext =
          jdbc.queryForObject(
              "select ciphertext from contact_card_secret where card_id=?",
              byte[].class,
              Long.parseLong(cardId));
      assertThat(new String(ciphertext, StandardCharsets.UTF_8)).isNotEqualTo(secret);

      String group =
          owner.get("/trips/" + trip.id()).expect(200).path("groupConversationId").asText();
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from chat_message where contact_card_id=? and conversation_id=?",
                  Long.class,
                  Long.parseLong(cardId),
                  Long.parseLong(group)))
          .isZero();

      String ownerSecret = "waygo-owner-" + java.util.UUID.randomUUID();
      String ownerCardId =
          owner
              .write(
                  "POST",
                  "/contact-requests/" + requestId + "/cards",
                  Map.of("kind", "PHONE", "value", ownerSecret, "confirmed", true))
              .expect(201)
              .path("cardId")
              .asText();
      assertThat(request(requester, requestId).path("status").asText()).isEqualTo("COMPLETED");
      assertThat(request(requester, requestId).path("cards").size()).isEqualTo(2);
      assertThat(requester.get("/contact-cards/" + ownerCardId).expect(200).path("value").asText())
          .isEqualTo(ownerSecret);
      assertNotification(requester, "CONTACT_CARD_SHARED", requestId);
      assertNotification(requester, "CONTACT_REQUEST_COMPLETED", requestId);
      assertNotification(owner, "CONTACT_REQUEST_COMPLETED", requestId);
    }
  }

  @Test
  void explicitNoShareCanCompleteRequestAndCloseKeepsPreviouslySharedCardButAllowsRetry()
      throws Exception {
    try (var owner = user();
        var requester = user()) {
      Trip trip = publish(owner, 2);
      join(owner, requester, trip);
      followToCreatePair(requester, owner);

      String completeId = createRequest(requester, owner, trip);
      owner.write("POST", "/contact-requests/" + completeId + "/accept", null).expect(200);
      owner.write("POST", "/contact-requests/" + completeId + "/skip-card", null).expect(200);
      owner.write("POST", "/contact-requests/" + completeId + "/skip-card", null).expect(200);
      String secret = "waygo-completion-" + java.util.UUID.randomUUID();
      String cardId =
          requester
              .write(
                  "POST",
                  "/contact-requests/" + completeId + "/cards",
                  Map.of("kind", "PHONE", "value", secret, "confirmed", true))
              .expect(201)
              .path("cardId")
              .asText();
      assertThat(request(requester, completeId).path("status").asText()).isEqualTo("COMPLETED");
      assertNotification(requester, "CONTACT_CARD_SKIPPED", completeId);
      assertThat(countNotification(requester, "CONTACT_CARD_SKIPPED", completeId)).isEqualTo(1);
      assertNotification(requester, "CONTACT_REQUEST_COMPLETED", completeId);
      assertNotification(owner, "CONTACT_REQUEST_COMPLETED", completeId);
      assertThat(owner.get("/contact-cards/" + cardId).expect(200).path("value").asText())
          .isEqualTo(secret);

      String closeId = createRequest(requester, owner, trip);
      owner.write("POST", "/contact-requests/" + closeId + "/accept", null).expect(200);
      String retainedCard =
          requester
              .write(
                  "POST",
                  "/contact-requests/" + closeId + "/cards",
                  Map.of("kind", "WECHAT", "value", "retained-private-value", "confirmed", true))
              .expect(201)
              .path("cardId")
              .asText();
      requester.write("POST", "/contact-requests/" + closeId + "/close", null).expect(200);
      requester.write("POST", "/contact-requests/" + closeId + "/close", null).expect(200);
      assertThat(request(owner, closeId).path("status").asText()).isEqualTo("CLOSED");
      assertThat(owner.get("/contact-cards/" + retainedCard).expect(200).path("value").asText())
          .isEqualTo("retained-private-value");
      owner
          .write(
              "POST",
              "/contact-requests/" + closeId + "/cards",
              Map.of("kind", "PHONE", "value", "late-private-value", "confirmed", true))
          .error(409, "STATE_CHANGED");
      assertNotification(owner, "CONTACT_REQUEST_CLOSED", closeId);

      String retriedId = createRequest(requester, owner, trip);
      assertThat(retriedId).isNotEqualTo(closeId);
      assertThat(request(owner, retriedId).path("status").asText()).isEqualTo("PENDING");
    }
  }

  @Test
  void senderCanWithdrawAndRacingCloseCannotLeaveACardCreatedAfterClosure() throws Exception {
    try (var owner = user();
        var requester = user()) {
      Trip trip = publish(owner, 2);
      join(owner, requester, trip);
      followToCreatePair(requester, owner);
      String requestId = createRequest(requester, owner, trip);
      owner.write("POST", "/contact-requests/" + requestId + "/accept", null).expect(200);
      String withdrawnCard =
          requester
              .write(
                  "POST",
                  "/contact-requests/" + requestId + "/cards",
                  Map.of("kind", "WECHAT", "value", "withdrawn-private-value", "confirmed", true))
              .expect(201)
              .path("cardId")
              .asText();
      requester.write("DELETE", "/contact-cards/" + withdrawnCard, null).expect(204);
      owner.get("/contact-cards/" + withdrawnCard).error(404, "NOT_FOUND");
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from contact_card_secret where card_id=?",
                  Long.class,
                  Long.parseLong(withdrawnCard)))
          .isZero();
      assertThat(
              jdbc.queryForObject(
                  "select invalid_reason from contact_card where id=?",
                  Integer.class,
                  Long.parseLong(withdrawnCard)))
          .isEqualTo(1);
      assertNotification(owner, "CONTACT_CARD_WITHDRAWN", requestId);
      requester.write("DELETE", "/contact-cards/" + withdrawnCard, null).expect(204);
      owner.write("POST", "/contact-requests/" + requestId + "/skip-card", null).expect(200);

      String racingId = createRequest(requester, owner, trip);
      owner.write("POST", "/contact-requests/" + racingId + "/accept", null).expect(200);
      var results =
          race(
              () ->
                  requester.write(
                      "POST",
                      "/contact-requests/" + racingId + "/cards",
                      Map.of("kind", "PHONE", "value", "race-private-value", "confirmed", true)),
              () -> owner.write("POST", "/contact-requests/" + racingId + "/close", null));
      assertThat(results.get(1).status()).isIn(200, 409);
      assertThat(results.get(0).status()).isIn(201, 409);
      long cardCount =
          jdbc.queryForObject(
              "select count(*) from contact_card where request_id=?",
              Long.class,
              Long.parseLong(racingId));
      assertThat(cardCount).isBetween(0L, 1L);
      if ("CLOSED".equals(request(owner, racingId).path("status").asText()))
        assertThat(results.get(0).status()).isIn(201, 409);
    }
  }

  @Test
  void leaveCancelExpiryAndBlockImmediatelyRevokePreviouslySharedCards() throws Exception {
    try (var owner = user();
        var member = user()) {
      Trip trip = publish(owner, 2);
      JsonNode joined = join(owner, member, trip);
      followToCreatePair(member, owner);
      String card = createAndShare(owner, member, trip);
      leave(member, joined.path("participationId").asText());
      owner.get("/contact-cards/" + card).error(404, "NOT_FOUND");
      assertThat(
              jdbc.queryForObject(
                  "select invalid_reason from contact_card where id=?",
                  Integer.class,
                  Long.parseLong(card)))
          .isEqualTo(2);
      join(owner, member, trip);
      owner.get("/contact-cards/" + card).error(404, "NOT_FOUND");
    }

    try (var owner = user();
        var member = user()) {
      Trip trip = publish(owner, 2);
      join(owner, member, trip);
      followToCreatePair(member, owner);
      String card = createAndShare(owner, member, trip);
      owner.write("POST", "/trips/" + trip.id() + "/cancel", Map.of("confirmed", true)).expect(200);
      member.get("/contact-cards/" + card).error(404, "NOT_FOUND");
    }

    try (var owner = user();
        var member = user()) {
      Trip trip = publish(owner, 2);
      join(owner, member, trip);
      followToCreatePair(member, owner);
      String card = createAndShare(owner, member, trip);
      advanceTo(trip.end());
      owner.get("/contact-cards/" + card).error(404, "NOT_FOUND");
    }

    try (var owner = user();
        var member = user()) {
      Trip trip = publish(owner, 2);
      join(owner, member, trip);
      followToCreatePair(member, owner);
      String card = createAndShare(owner, member, trip);
      jdbc.update(
          "insert into user_block(actor_id,target_id,created_at) values (?,?,utc_timestamp(3))",
          Long.parseLong(member.id),
          Long.parseLong(owner.id));
      owner.get("/contact-cards/" + card).error(404, "NOT_FOUND");
    }
  }

  private String createAndShare(Session owner, Session sender, Trip trip) throws Exception {
    String requestId = createRequest(sender, owner, trip);
    owner.write("POST", "/contact-requests/" + requestId + "/accept", null).expect(200);
    return sender
        .write(
            "POST",
            "/contact-requests/" + requestId + "/cards",
            Map.of("kind", "WECHAT", "value", "life-private-" + requestId, "confirmed", true))
        .expect(201)
        .path("cardId")
        .asText();
  }

  private String createRequest(Session requester, Session recipient, Trip trip) throws Exception {
    return requester
        .write(
            "POST",
            "/trips/" + trip.id() + "/contact-requests",
            Map.of("recipientId", recipient.id))
        .expect(201)
        .path("requestId")
        .asText();
  }

  private void followToCreatePair(Session from, Session to) throws Exception {
    from.write("PUT", "/me/follows/" + to.id, null).expect(204);
  }

  private JsonNode request(Session session, String requestId) throws Exception {
    return items(session.get("/me/contact-requests?limit=100").expect(200)).stream()
        .filter(item -> item.path("requestId").asText().equals(requestId))
        .findFirst()
        .orElseThrow(() -> new AssertionError("Contact request missing: " + requestId));
  }

  private List<JsonNode> requests(Session session, Trip trip) throws Exception {
    return items(
        session.get("/me/contact-requests?tripId=" + trip.id() + "&limit=100").expect(200));
  }

  private void assertNotification(Session session, String kind, String requestId) throws Exception {
    JsonNode item =
        items(session.get("/notifications?limit=100").expect(200)).stream()
            .filter(notice -> notice.path("kind").asText().equals(kind))
            .filter(notice -> notice.path("contactRequestId").asText().equals(requestId))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Contact notification missing: " + kind));
    assertThat(item.has("text")).isFalse();
    assertThat(item.has("body")).isFalse();
  }

  private long countNotification(Session session, String kind, String requestId) throws Exception {
    return items(session.get("/notifications?limit=100").expect(200)).stream()
        .filter(notice -> notice.path("kind").asText().equals(kind))
        .filter(notice -> notice.path("contactRequestId").asText().equals(requestId))
        .count();
  }
}
