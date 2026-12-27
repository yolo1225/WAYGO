package com.waygo.storage.service;

import java.io.IOException;
import java.io.InputStream;

public final class StorageKeys {
  // A normalized 4096 x 4096 PNG can be much larger than the uploaded JPEG.
  private static final int MAX_KEY_LENGTH = 255;
  public static final int MAX_STORED_BYTES = 80 * 1024 * 1024;

  private StorageKeys() {}

  public static String requireValid(String key) {
    if (key == null
        || key.length() > MAX_KEY_LENGTH
        || !key.matches("(?:[A-Za-z0-9_-]+/)*[A-Za-z0-9_-]+\\.(?:png|jpg|jpeg|pdf)")) {
      throw new IllegalArgumentException("Invalid storage key");
    }
    return key;
  }

  public static String requireAvatar(String key) {
    if (key == null || !key.matches("[A-Za-z0-9_-]{1,251}\\.png")) {
      throw new IllegalArgumentException("Invalid avatar key");
    }
    return key;
  }

  public static byte[] readBounded(InputStream input) throws IOException {
    return readBounded(input, MAX_STORED_BYTES);
  }

  public static byte[] readBounded(InputStream input, int maximumBytes) throws IOException {
    if (maximumBytes <= 0 || maximumBytes > MAX_STORED_BYTES) {
      throw new IllegalArgumentException("Invalid file read limit");
    }
    byte[] bytes = input.readNBytes(maximumBytes + 1);
    if (bytes.length > maximumBytes) throw new IOException("File exceeds storage limit");
    return bytes;
  }
}
