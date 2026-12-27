package com.waygo.storage.service;

/**
 * Internal storage adapter. Business code should use StoredFileService for shared file operations.
 */
public interface FileStorageService {
  default void write(String key, byte[] bytes) {
    write(StorageKeys.requireAvatar(key), bytes, "image/png");
  }

  void write(String key, byte[] bytes, String contentType);

  default byte[] read(String key) {
    return read(StorageKeys.requireAvatar(key), StorageKeys.MAX_STORED_BYTES);
  }

  byte[] read(String key, int maximumBytes);

  void delete(String key);
}
