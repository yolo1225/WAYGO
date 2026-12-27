package com.waygo.storage.service.impl;

import com.waygo.storage.exception.StorageException;
import com.waygo.storage.exception.StorageException.Kind;
import com.waygo.storage.service.FileStorageService;
import com.waygo.storage.service.StorageKeys;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

public final class LocalFileStorageServiceImpl implements FileStorageService {
  private final Path directory;

  public LocalFileStorageServiceImpl(Path directory) {
    this.directory = directory.toAbsolutePath().normalize();
  }

  @Override
  public void write(String key, byte[] bytes, String contentType) {
    Path file = safePath(key);
    boolean created = false;
    try {
      Files.createDirectories(file.getParent());
      safePath(key);
      try (var output = Files.newOutputStream(file, StandardOpenOption.CREATE_NEW)) {
        created = true;
        output.write(bytes);
      }
    } catch (FileAlreadyExistsException exception) {
      throw new StorageException(Kind.CONFLICT);
    } catch (IOException exception) {
      if (created) {
        try {
          Files.deleteIfExists(file);
        } catch (IOException ignored) {
          // The caller records the opaque key for reconciliation.
        }
      }
      throw new StorageException(Kind.UNAVAILABLE);
    }
  }

  @Override
  public byte[] read(String key, int maximumBytes) {
    Path file = safePath(key);
    try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
      return StorageKeys.readBounded(input, maximumBytes);
    } catch (NoSuchFileException exception) {
      throw new StorageException(Kind.NOT_FOUND);
    } catch (IOException exception) {
      throw new StorageException(Kind.UNAVAILABLE);
    }
  }

  private Path safePath(String key) {
    Path file = directory.resolve(StorageKeys.requireValid(key)).normalize();
    if (!file.startsWith(directory)) throw new IllegalArgumentException("Invalid storage path");
    // Reject symbolic links in the root and every existing parent as well as the final file.
    for (Path current = file; current != null; current = current.getParent()) {
      if (Files.isSymbolicLink(current)) throw new StorageException(Kind.UNAVAILABLE);
    }
    return file;
  }

  @Override
  public void delete(String key) {
    try {
      Files.deleteIfExists(safePath(key));
    } catch (IOException exception) {
      throw new StorageException(Kind.UNAVAILABLE);
    }
  }
}
