package com.waygo.identity.entity;

public record AccountEntity(long id, String passwordHash, int status) {}
