package com.waygo.storage.service.impl;

import com.aliyun.oss.ClientException;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSException;
import com.aliyun.oss.model.ObjectMetadata;
import com.aliyun.oss.model.PutObjectRequest;
import com.waygo.storage.exception.StorageException;
import com.waygo.storage.exception.StorageException.Kind;
import com.waygo.storage.service.FileStorageService;
import com.waygo.storage.service.StorageKeys;
import java.io.ByteArrayInputStream;
import java.io.IOException;

public final class OssFileStorageServiceImpl implements FileStorageService {
  private final OSS client;
  private final String bucket;
  private final String prefix;

  public OssFileStorageServiceImpl(OSS client, String bucket, String prefix) {
    this.client = client;
    this.bucket = bucket;
    this.prefix = prefix;
  }

  @Override
  public void write(String key, byte[] bytes, String contentType) {
    String objectKey = prefix + StorageKeys.requireValid(key);
    var metadata = new ObjectMetadata();
    metadata.setContentType(contentType);
    metadata.setContentLength(bytes.length);
    metadata.setCacheControl("no-store");
    metadata.setHeader("x-oss-forbid-overwrite", "true");
    try (var input = new ByteArrayInputStream(bytes)) {
      client.putObject(new PutObjectRequest(bucket, objectKey, input, metadata));
    } catch (OSSException exception) {
      if ("FileAlreadyExists".equals(exception.getErrorCode())) {
        throw new StorageException(Kind.CONFLICT);
      }
      throw new StorageException(Kind.UNAVAILABLE);
    } catch (ClientException | IOException exception) {
      throw new StorageException(Kind.UNAVAILABLE);
    }
  }

  @Override
  public byte[] read(String key, int maximumBytes) {
    String objectKey = prefix + StorageKeys.requireValid(key);
    try (var object = client.getObject(bucket, objectKey)) {
      return StorageKeys.readBounded(object.getObjectContent(), maximumBytes);
    } catch (OSSException exception) {
      if ("NoSuchKey".equals(exception.getErrorCode())) {
        throw new StorageException(Kind.NOT_FOUND);
      }
      throw new StorageException(Kind.UNAVAILABLE);
    } catch (ClientException | IOException exception) {
      throw new StorageException(Kind.UNAVAILABLE);
    }
  }

  @Override
  public void delete(String key) {
    String objectKey = prefix + StorageKeys.requireValid(key);
    try {
      client.deleteObject(bucket, objectKey);
    } catch (OSSException | ClientException exception) {
      throw new StorageException(Kind.UNAVAILABLE);
    }
  }
}
