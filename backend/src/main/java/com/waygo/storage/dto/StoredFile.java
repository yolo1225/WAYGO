package com.waygo.storage.dto;

/** Persist this key in the owning business record, never an expiring or public URL. */
public record StoredFile(String key, String contentType, long size) {}
