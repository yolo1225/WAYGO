package com.waygo.storage.service.impl;

import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import com.waygo.storage.dto.DownloadedFile;
import com.waygo.storage.dto.StoredFile;
import com.waygo.storage.exception.StorageException;
import com.waygo.storage.exception.StorageException.Kind;
import com.waygo.storage.service.FileStorageService;
import com.waygo.storage.service.StorageKeys;
import com.waygo.storage.service.StoredFileService;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service
public final class StoredFileServiceImpl implements StoredFileService {
  public static final int MAX_UPLOAD_BYTES = 20 * 1024 * 1024;
  private static final int PDF_HEADER_LENGTH = 5;
  private static final int JPEG_HEADER_LENGTH = 3;
  private static final byte[] JPEG_HEADER = {(byte) 255, (byte) 216, (byte) 255};
  private static final byte[] PDF_HEADER = {37, 80, 68, 70, 45};
  private static final byte[] PNG_HEADER = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
  private static final Map<String, String> EXTENSIONS =
      Map.of("image/png", "png", "image/jpeg", "jpg", "application/pdf", "pdf");
  private static final Logger LOG = LoggerFactory.getLogger(StoredFileServiceImpl.class);
  private final FileStorageService storage;

  public StoredFileServiceImpl(@Qualifier("sharedFileStorage") FileStorageService storage) {
    this.storage = storage;
  }

  @Override
  public StoredFile upload(String business, InputStream input, String contentType) {
    if (business == null || !business.matches("[a-z][a-z0-9_-]{0,63}")) {
      throw new IllegalArgumentException("Business namespace must be a server-controlled name");
    }
    String extension = contentType == null ? null : EXTENSIONS.get(contentType);
    if (extension == null) {
      throw new ApiError(
          ApiStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "请选择 JPEG、PNG 或 PDF 文件");
    }
    byte[] bytes;
    try {
      bytes = input.readNBytes(MAX_UPLOAD_BYTES + 1);
    } catch (IOException exception) {
      throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "文件无法读取");
    }
    if (bytes.length > MAX_UPLOAD_BYTES) {
      throw new ApiError(ApiStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "文件不能超过 20 MiB");
    }
    if (!matchesHeader(bytes, contentType)) {
      throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "文件内容与类型不符");
    }
    String key = business + "/" + UUID.randomUUID() + "." + extension;
    try {
      storage.write(key, bytes, contentType);
    } catch (StorageException exception) {
      if (exception.kind() == Kind.UNAVAILABLE) LOG.warn("FILE_UPLOAD_UNCERTAIN key={}", key);
      throw unavailable();
    }
    return new StoredFile(key, contentType, bytes.length);
  }

  @Override
  public DownloadedFile download(String key) {
    requireBusinessKey(key);
    try {
      byte[] bytes = storage.read(key, MAX_UPLOAD_BYTES);
      String contentType =
          key.endsWith(".pdf")
              ? "application/pdf"
              : key.endsWith(".png") ? "image/png" : "image/jpeg";
      return new DownloadedFile(contentType, bytes);
    } catch (StorageException exception) {
      if (exception.kind() == Kind.NOT_FOUND) {
        throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "文件不存在");
      }
      throw unavailable();
    }
  }

  @Override
  public void delete(String key) {
    requireBusinessKey(key);
    try {
      storage.delete(key);
    } catch (StorageException exception) {
      throw unavailable();
    }
  }

  private static void requireBusinessKey(String key) {
    StorageKeys.requireValid(key);
    if (!key.matches("[a-z][a-z0-9_-]{0,63}/[a-f0-9-]{36}\\.(?:png|jpg|pdf)")) {
      throw new IllegalArgumentException("Invalid shared file key");
    }
  }

  private static boolean matchesHeader(byte[] bytes, String type) {
    return switch (type) {
      case "image/png" ->
          bytes.length > PNG_HEADER.length
              && Arrays.equals(PNG_HEADER, Arrays.copyOf(bytes, PNG_HEADER.length));
      case "image/jpeg" ->
          bytes.length > JPEG_HEADER_LENGTH
              && Arrays.equals(JPEG_HEADER, Arrays.copyOf(bytes, JPEG_HEADER_LENGTH));
      case "application/pdf" ->
          bytes.length > PDF_HEADER_LENGTH
              && Arrays.equals(PDF_HEADER, Arrays.copyOf(bytes, PDF_HEADER_LENGTH));
      default -> false;
    };
  }

  private static ApiError unavailable() {
    return new ApiError(ApiStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE", "文件存储暂时不可用，请稍后重试");
  }
}
