package com.waygo;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.waygo.storage.exception.StorageException;
import com.waygo.storage.exception.StorageException.Kind;
import com.waygo.storage.service.FileStorageService;
import com.waygo.storage.service.impl.AvatarMigrationServiceImpl;
import com.waygo.storage.service.impl.LocalFileStorageServiceImpl;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AvatarMigrationTest {
  @TempDir Path directory;

  @Test
  void preflightWritesNothingThenExecutionVerifiesAndCanRepeat() throws Exception {
    Path source = Files.createDirectory(directory.resolve("source"));
    Files.write(source.resolve("used.png"), new byte[] {1, 2});
    Files.write(source.resolve("old.png"), new byte[] {3});
    var remote = new LocalFileStorageServiceImpl(directory.resolve("remote"));
    var service = new AvatarMigrationServiceImpl(remote);
    var preflight = service.upload(List.of(source), Set.of("used.png"), false);
    assertThat(preflight.verified()).isFalse();
    assertThat(preflight.entries()).hasSize(2);
    assertThat(Files.exists(directory.resolve("remote"))).isFalse();
    var result = service.upload(List.of(source), Set.of("used.png"), true);
    assertThat(result.verified()).isTrue();
    assertThat(result.entries()).allMatch(e -> "VERIFIED".equals(e.status()));
    var used =
        result.entries().stream().filter(e -> e.key().equals("used.png")).findFirst().orElseThrow();
    assertThat(used.size()).isEqualTo(2);
    assertThat(used.sha256())
        .isEqualTo(
            HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(new byte[] {1, 2})));
    assertThat(used.referenced()).isTrue();
    assertThat(service.upload(List.of(source), Set.of("used.png"), true)).isEqualTo(result);
  }

  @Test
  void missingReferencesAndLateConflictsPreventAllWrites() throws Exception {
    Path source = Files.createDirectory(directory.resolve("source"));
    Files.write(source.resolve("a.png"), new byte[] {1});
    Files.write(source.resolve("z.png"), new byte[] {2});
    var remote = new LocalFileStorageServiceImpl(directory.resolve("remote"));
    remote.write("z.png", new byte[] {9});
    var service = new AvatarMigrationServiceImpl(remote);
    assertThatThrownBy(() -> service.upload(List.of(source), Set.of("missing.png"), true))
        .hasMessageContaining("Missing referenced local file");
    assertThatThrownBy(() -> service.upload(List.of(source), Set.of("a.png"), true))
        .hasMessageContaining("Content conflict");
    assertThat(Files.exists(directory.resolve("remote/a.png"))).isFalse();
    assertThat(remote.read("z.png")).containsExactly(9);
  }

  @Test
  void mergesIdenticalSourcesButRejectsDifferentContentUnderSameName() throws Exception {
    Path first = Files.createDirectory(directory.resolve("first"));
    Path second = Files.createDirectory(directory.resolve("second"));
    Files.write(first.resolve("same.png"), new byte[] {1});
    Files.write(second.resolve("same.png"), new byte[] {1});
    var remote = new LocalFileStorageServiceImpl(directory.resolve("remote"));
    var service = new AvatarMigrationServiceImpl(remote);
    assertThat(service.upload(List.of(first, second), Set.of(), false).entries()).hasSize(1);
    Files.write(second.resolve("same.png"), new byte[] {2});
    assertThatThrownBy(() -> service.upload(List.of(first, second), Set.of(), true))
        .hasMessageContaining("Content conflict");
    assertThat(Files.exists(directory.resolve("remote"))).isFalse();
  }

  @Test
  void restoreIncludesNewUploadsAndNeverOverwritesConflicts() throws Exception {
    var remote = new LocalFileStorageServiceImpl(directory.resolve("remote"));
    remote.write("new.png", new byte[] {1, 2});
    remote.write("history.png", new byte[] {3});
    var service = new AvatarMigrationServiceImpl(remote);
    Path destination = directory.resolve("restored");
    assertThat(service.restore(destination, Set.of("new.png"), false).verified()).isFalse();
    assertThat(Files.exists(destination)).isFalse();
    assertThat(service.restore(destination, Set.of("new.png"), true).verified()).isTrue();
    assertThat(Files.readAllBytes(destination.resolve("new.png"))).containsExactly(1, 2);
    assertThat(Files.exists(destination.resolve("history.png"))).isFalse();
    assertThat(service.restore(destination, Set.of("new.png"), true).verified()).isTrue();
    Files.write(destination.resolve("new.png"), new byte[] {9});
    assertThatThrownBy(() -> service.restore(destination, Set.of("new.png"), true))
        .hasMessageContaining("Content conflict");
    assertThat(Files.readAllBytes(destination.resolve("new.png"))).containsExactly(9);
  }

  @Test
  void outageIsNotTreatedAsMissingAndNeverTriggersWrites() throws Exception {
    Path source = Files.createDirectory(directory.resolve("source"));
    Files.write(source.resolve("a.png"), new byte[] {1});
    FileStorageService remote = mock(FileStorageService.class);
    when(remote.read(anyString())).thenThrow(new StorageException(Kind.UNAVAILABLE));
    var service = new AvatarMigrationServiceImpl(remote);
    assertThatThrownBy(() -> service.upload(List.of(source), Set.of("a.png"), true))
        .isInstanceOf(StorageException.class);
    verify(remote, never()).write(anyString(), any());
  }
}
