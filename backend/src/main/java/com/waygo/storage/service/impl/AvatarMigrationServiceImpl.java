package com.waygo.storage.service.impl;

import com.waygo.storage.dto.MigrationReport;
import com.waygo.storage.dto.MigrationReport.Entry;
import com.waygo.storage.exception.MigrationException;
import com.waygo.storage.exception.StorageException;
import com.waygo.storage.exception.StorageException.Kind;
import com.waygo.storage.service.AvatarMigrationService;
import com.waygo.storage.service.FileStorageService;
import com.waygo.storage.service.StorageKeys;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Standalone, explicitly invoked maintenance service; never registered as a startup task. */
public final class AvatarMigrationServiceImpl implements AvatarMigrationService {
  private final FileStorageService remote;

  public AvatarMigrationServiceImpl(FileStorageService remote) {
    this.remote = remote;
  }

  @Override
  public MigrationReport upload(List<Path> sources, Set<String> referenced, boolean execute) {
    Map<String, Source> inventory = inventory(sources);
    for (String key : referenced) {
      StorageKeys.requireAvatar(key);
      if (!inventory.containsKey(key)) throw failure("Missing referenced local file", key);
    }
    var entries = new ArrayList<Entry>();
    // Complete the entire preflight before writing any object.
    for (var item : inventory.entrySet()) {
      String key = item.getKey();
      Source source = item.getValue();
      byte[] existing = readOptional(remote, key);
      if (existing != null) verify(key, source, existing);
      entries.add(
          new Entry(
              key,
              source.size(),
              source.sha256(),
              referenced.contains(key),
              existing == null ? "PENDING" : "VERIFIED"));
    }
    if (!inventory.equals(inventory(sources))) {
      throw new MigrationException("Local inventory changed; keep uploads paused and rerun");
    }
    if (!execute) return report(entries);
    for (Entry entry : entries) {
      if (!"PENDING".equals(entry.status())) continue;
      Source source = inventory.get(entry.key());
      byte[] bytes = readSource(source, entry.key());
      verify(entry.key(), source, bytes);
      try {
        remote.write(entry.key(), bytes);
      } catch (StorageException exception) {
        if (exception.kind() != Kind.CONFLICT) throw exception;
        // A concurrent or retried write may already have completed. Never overwrite it.
        verify(entry.key(), source, remote.read(entry.key()));
      }
    }
    if (!inventory.equals(inventory(sources))) {
      throw new MigrationException("Local inventory changed; keep uploads paused and rerun");
    }
    var verified = new ArrayList<Entry>();
    for (Entry entry : entries) {
      verify(entry.key(), inventory.get(entry.key()), remote.read(entry.key()));
      verified.add(
          new Entry(entry.key(), entry.size(), entry.sha256(), entry.referenced(), "VERIFIED"));
    }
    return report(verified);
  }

  @Override
  public MigrationReport restore(Path destination, Set<String> referenced, boolean execute) {
    FileStorageService local = new LocalFileStorageServiceImpl(destination);
    var sources = new LinkedHashMap<String, Source>();
    var entries = new ArrayList<Entry>();
    // Fetch every currently referenced object before creating any local file.
    for (String key : referenced.stream().sorted().toList()) {
      StorageKeys.requireAvatar(key);
      byte[] bytes = remote.read(key);
      Source source = new Source(destination, bytes.length, digest(bytes));
      sources.put(key, source);
      byte[] existing = readOptional(local, key);
      if (existing != null) verify(key, source, existing);
      entries.add(
          new Entry(
              key,
              source.size(),
              source.sha256(),
              true,
              existing == null ? "PENDING" : "VERIFIED"));
    }
    if (!execute) return report(entries);
    var verified = new ArrayList<Entry>();
    for (Entry entry : entries) {
      Source source = sources.get(entry.key());
      byte[] bytes = remote.read(entry.key());
      verify(entry.key(), source, bytes);
      if ("PENDING".equals(entry.status())) {
        try {
          local.write(entry.key(), bytes);
        } catch (StorageException exception) {
          if (exception.kind() != Kind.CONFLICT) throw exception;
        }
      }
      verify(entry.key(), source, local.read(entry.key()));
      verified.add(new Entry(entry.key(), entry.size(), entry.sha256(), true, "VERIFIED"));
    }
    return report(verified);
  }

  private static MigrationReport report(List<Entry> entries) {
    return new MigrationReport(
        entries.stream().allMatch(entry -> "VERIFIED".equals(entry.status())),
        List.copyOf(entries));
  }

  private static Map<String, Source> inventory(List<Path> directories) {
    if (directories.isEmpty())
      throw new IllegalArgumentException("At least one source is required");
    var result = new TreeMap<String, Source>();
    for (Path directory : directories) {
      try (var files = Files.list(directory)) {
        for (Path file : files.sorted().toList()) {
          String key = StorageKeys.requireAvatar(file.getFileName().toString());
          if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw failure("Source must be a regular file", key);
          }
          Source source = new Source(directory.toAbsolutePath().normalize(), 0, "");
          byte[] bytes = readSource(source, key);
          Source actual = new Source(source.directory(), bytes.length, digest(bytes));
          Source previous = result.putIfAbsent(key, actual);
          if (previous != null) verify(key, previous, bytes);
        }
      } catch (IOException exception) {
        throw new MigrationException("Unable to enumerate a source directory");
      }
    }
    return result;
  }

  private static byte[] readSource(Source source, String key) {
    return new LocalFileStorageServiceImpl(source.directory()).read(key);
  }

  private static byte[] readOptional(FileStorageService storage, String key) {
    try {
      return storage.read(key);
    } catch (StorageException exception) {
      if (exception.kind() == Kind.NOT_FOUND) return null;
      throw exception;
    }
  }

  private static void verify(String key, Source expected, byte[] bytes) {
    if (expected.size() != bytes.length || !expected.sha256().equals(digest(bytes))) {
      throw failure("Content conflict", key);
    }
  }

  private static MigrationException failure(String message, String key) {
    return new MigrationException(message + ": " + key);
  }

  private static String digest(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 is unavailable");
    }
  }

  private record Source(Path directory, long size, String sha256) {}
}
