package com.waygo.identity.entity;

import java.sql.Timestamp;

public record AccountEntity(long id, String passwordHash, int status, Timestamp emailVerifiedAt) {}
