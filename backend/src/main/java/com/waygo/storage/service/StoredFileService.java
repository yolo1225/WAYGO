package com.waygo.storage.service;

import com.waygo.storage.dto.DownloadedFile;
import com.waygo.storage.dto.StoredFile;
import java.io.InputStream;

/**
 * Shared private file operations. Callers must authorize access through the owning business record.
 */
public interface StoredFileService {
  /** Consumes but does not close the caller-owned stream. */
  StoredFile upload(String business, InputStream input, String contentType);

  DownloadedFile download(String key);

  void delete(String key);
}
