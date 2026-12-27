package com.waygo;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.aliyun.oss.OSS;
import com.aliyun.oss.model.PutObjectRequest;
import com.waygo.platform.exception.ApiError;
import com.waygo.storage.exception.StorageException;
import com.waygo.storage.exception.StorageException.Kind;
import com.waygo.storage.service.FileStorageService;
import com.waygo.storage.service.impl.LocalFileStorageServiceImpl;
import com.waygo.storage.service.impl.OssFileStorageServiceImpl;
import com.waygo.storage.service.impl.StoredFileServiceImpl;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

class StoredFileServiceTest {
  @TempDir Path directory;
  private static final byte[] PDF = "%PDF-1.7\n%%EOF".getBytes(StandardCharsets.US_ASCII);

  @Test
  void commonServiceRoundTripsPdfAndDeletesIdempotentlyWithoutChangingAvatarNamespace() {
    var local = new LocalFileStorageServiceImpl(directory);
    var service = new StoredFileServiceImpl(local);
    var file = service.upload("reports", new ByteArrayInputStream(PDF), "application/pdf");
    assertThat(file.key()).matches("reports/[a-f0-9-]{36}\\.pdf");
    assertThat(file.size()).isEqualTo(PDF.length);
    assertThat(file.contentType()).isEqualTo("application/pdf");
    assertThat(service.download(file.key()).bytes()).isEqualTo(PDF);
    assertThat(service.download(file.key()).contentType()).isEqualTo("application/pdf");
    local.write("old.png", new byte[] {1});
    assertThat(local.read("old.png")).containsExactly(1);
    assertThatThrownBy(() -> service.delete("old.png"))
        .isInstanceOf(IllegalArgumentException.class);
    service.delete(file.key());
    service.delete(file.key());
    assertStatus(() -> service.download(file.key()), 404);
  }

  @Test
  void rejectsEmptyForgedUnsupportedOversizedFilesAndUnsafeNamespacesBeforeStorage() {
    FileStorageService storage = mock(FileStorageService.class);
    var service = new StoredFileServiceImpl(storage);
    assertStatus(
        () -> service.upload("reports", new ByteArrayInputStream(new byte[0]), "application/pdf"),
        400);
    assertStatus(() -> service.upload("reports", new ByteArrayInputStream(PDF), "image/png"), 400);
    assertStatus(() -> service.upload("reports", new ByteArrayInputStream(PDF), "text/html"), 415);
    assertStatus(
        () ->
            service.upload(
                "reports",
                new ByteArrayInputStream(new byte[StoredFileServiceImpl.MAX_UPLOAD_BYTES + 1]),
                "application/pdf"),
        413);
    assertThatThrownBy(
            () -> service.upload("../reports", new ByteArrayInputStream(PDF), "application/pdf"))
        .isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(storage);
  }

  @Test
  void ossUsesActualMimeAndConfiguredNamespaceAndNeverOverwrites() {
    OSS client = mock(OSS.class);
    var service =
        new StoredFileServiceImpl(new OssFileStorageServiceImpl(client, "bucket-test", "files/"));
    var file = service.upload("reports", new ByteArrayInputStream(PDF), "application/pdf");
    var request = ArgumentCaptor.forClass(PutObjectRequest.class);
    verify(client).putObject(request.capture());
    assertThat(request.getValue().getKey()).isEqualTo("files/" + file.key());
    assertThat(request.getValue().getMetadata().getContentType()).isEqualTo("application/pdf");
    assertThat(request.getValue().getMetadata().getRawMetadata())
        .containsEntry("x-oss-forbid-overwrite", "true");
  }

  @Test
  void failuresStay503AndDownloadsUseTwentyMiBLimit() {
    FileStorageService storage = mock(FileStorageService.class);
    var service = new StoredFileServiceImpl(storage);
    String key = "reports/00000000-0000-0000-0000-000000000001.pdf";
    when(storage.read(key, StoredFileServiceImpl.MAX_UPLOAD_BYTES))
        .thenThrow(new StorageException(Kind.UNAVAILABLE));
    assertStatus(() -> service.download(key), 503);
    doThrow(new StorageException(Kind.UNAVAILABLE))
        .when(storage)
        .write(anyString(), any(), anyString());
    assertStatus(
        () -> service.upload("reports", new ByteArrayInputStream(PDF), "application/pdf"), 503);
  }

  @Test
  void exactTwentyMiBLimitIsAcceptedAndCallerOwnsStream() {
    FileStorageService storage = mock(FileStorageService.class);
    var service = new StoredFileServiceImpl(storage);
    byte[] bytes = new byte[StoredFileServiceImpl.MAX_UPLOAD_BYTES];
    System.arraycopy(PDF, 0, bytes, 0, PDF.length);
    var input = spy(new ByteArrayInputStream(bytes));
    var file = service.upload("reports", input, "application/pdf");
    assertThat(file.size()).isEqualTo(StoredFileServiceImpl.MAX_UPLOAD_BYTES);
    verify(storage).write(eq(file.key()), eq(bytes), eq("application/pdf"));
    try {
      verify(input, never()).close();
    } catch (java.io.IOException exception) {
      throw new AssertionError(exception);
    }
  }

  @Test
  void jpegAndPngUseTheirOwnExtensionsAndTypes() throws Exception {
    var service = new StoredFileServiceImpl(new LocalFileStorageServiceImpl(directory));
    for (String type : new String[] {"image/png", "image/jpeg"}) {
      var output = new java.io.ByteArrayOutputStream();
      javax.imageio.ImageIO.write(
          new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_RGB),
          type.equals("image/png") ? "PNG" : "JPEG",
          output);
      byte[] bytes = output.toByteArray();
      var file = service.upload("photos", new ByteArrayInputStream(bytes), type);
      assertThat(file.key()).endsWith(type.equals("image/png") ? ".png" : ".jpg");
      assertThat(service.download(file.key()).contentType()).isEqualTo(type);
      assertThat(service.download(file.key()).bytes()).isEqualTo(bytes);
    }
  }

  @Test
  void genericLocalAdapterRejectsTraversalAndReadsAreBounded() throws Exception {
    var local = new LocalFileStorageServiceImpl(directory);
    local.write("reports/file.pdf", PDF, "application/pdf");
    assertThat(local.read("reports/file.pdf", PDF.length)).isEqualTo(PDF);
    assertThatThrownBy(() -> local.read("reports/file.pdf", 1))
        .isInstanceOf(StorageException.class);
    assertThatThrownBy(() -> local.write("../outside.pdf", PDF, "application/pdf"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(Files.exists(directory.resolve("reports/file.pdf"))).isTrue();
  }

  private static void assertStatus(
      org.assertj.core.api.ThrowableAssert.ThrowingCallable call, int status) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(
            ApiError.class, error -> assertThat(error.status()).isEqualTo(status));
  }
}
