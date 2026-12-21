package com.waygo.identity.entity;

import java.sql.Timestamp;

public record MailTaskEntity(
    long id,
    long tokenId,
    String email,
    byte[] nonce,
    byte[] ciphertext,
    int attempts,
    int kind,
    Timestamp expiresAt,
    Timestamp usedAt) {}
