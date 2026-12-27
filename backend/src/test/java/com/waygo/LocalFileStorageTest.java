package com.waygo;

import static org.assertj.core.api.Assertions.*;

import com.waygo.storage.exception.StorageException;
import com.waygo.storage.exception.StorageException.Kind;
import com.waygo.storage.service.impl.LocalFileStorageServiceImpl;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalFileStorageTest {
  @TempDir Path directory;

  @Test
  void roundTripCannotOverwriteAndDeleteIsIdempotent() {
    var storage = new LocalFileStorageServiceImpl(directory.resolve("avatars"));
    storage.write("one.png", new byte[] {1, 2});
    assertThat(storage.read("one.png")).containsExactly(1, 2);
    assertThatThrownBy(() -> storage.write("one.png", new byte[] {3}))
        .isInstanceOfSatisfying(
            StorageException.class, e -> assertThat(e.kind()).isEqualTo(Kind.CONFLICT));
    assertThat(storage.read("one.png")).containsExactly(1, 2);
    storage.delete("one.png");
    storage.delete("one.png");
    assertThatThrownBy(() -> storage.read("one.png"))
        .isInstanceOfSatisfying(
            StorageException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
  }

  @Test
  void rejectsPathsAndDistinguishesIoFailureFromMissingObject() throws Exception {
    var storage = new LocalFileStorageServiceImpl(directory);
    for (String key : new String[] {"../outside.png", "/outside.png", "a/../b.png", "a\\b.png"}) {
      assertThatThrownBy(() -> storage.write(key, new byte[] {1}))
          .isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(() -> storage.read(key)).isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(() -> storage.delete(key)).isInstanceOf(IllegalArgumentException.class);
    }
    Files.createDirectory(directory.resolve("bad.png"));
    assertThatThrownBy(() -> storage.read("bad.png"))
        .isInstanceOfSatisfying(
            StorageException.class, e -> assertThat(e.kind()).isEqualTo(Kind.UNAVAILABLE));
  }
}
