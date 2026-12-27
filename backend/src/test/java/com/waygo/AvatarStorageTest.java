package com.waygo;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.waygo.identity.controller.AuthController;
import com.waygo.identity.mapper.AuthMapper;
import com.waygo.identity.service.AuthService;
import com.waygo.identity.service.impl.AuthServiceImpl;
import com.waygo.platform.exception.ApiError;
import com.waygo.storage.exception.StorageException;
import com.waygo.storage.exception.StorageException.Kind;
import com.waygo.storage.service.FileStorageService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;

class AvatarStorageTest {
  private final AuthMapper mapper = mock(AuthMapper.class);
  private final FileStorageService storage = mock(FileStorageService.class);
  private final HttpServletRequest request = mock(HttpServletRequest.class);
  private final AuthServiceImpl service = service(true);

  @BeforeEach
  void session() {
    when(request.getCookies())
        .thenReturn(new Cookie[] {new Cookie("WAYGO_SESSION", "test-session")});
    when(mapper.findActiveSessionUsers(any())).thenReturn(List.of(11L));
    when(mapper.updateAvatarKey(anyString(), eq(11L))).thenReturn(1);
  }

  @Test
  void normalizesBeforeStorageAndPersistsOnlyAfterWrite() throws Exception {
    var response = service.uploadAvatar(request, "ignored.jpg", jpeg(), "image/jpeg");
    assertThat(response.avatarUrl()).isEqualTo("/api/v1/users/11/avatar");
    var key = ArgumentCaptor.forClass(String.class);
    var bytes = ArgumentCaptor.forClass(byte[].class);
    var order = inOrder(storage, mapper);
    order.verify(storage).write(key.capture(), bytes.capture());
    order.verify(mapper).updateAvatarKey(key.getValue(), 11L);
    assertThat(key.getValue()).matches("[A-Za-z0-9_-]+\\.png");
    assertThat(ImageIO.read(new ByteArrayInputStream(bytes.getValue())).getWidth()).isEqualTo(2);
    assertThat(bytes.getValue()).startsWith(new byte[] {(byte) 137, 80, 78, 71});
    verify(storage, never()).delete(anyString());
  }

  @Test
  void failedStorageLeavesDatabaseUntouchedAndDoesNotLeakSdkDetail() throws Exception {
    doThrow(new StorageException(Kind.UNAVAILABLE)).when(storage).write(anyString(), any());
    assertApi(
        () -> service.uploadAvatar(request, "a.jpg", jpeg(), "image/jpeg"),
        503,
        "STORAGE_UNAVAILABLE");
    verify(mapper, never()).updateAvatarKey(anyString(), anyLong());
    verify(storage, never()).delete(anyString());
  }

  @Test
  void failedDatabaseCompensatesNewObjectAndCleanupFailureRemainsSafe() throws Exception {
    when(mapper.updateAvatarKey(anyString(), anyLong()))
        .thenThrow(new IllegalStateException("database detail"));
    when(mapper.findAvatarKeys(11L)).thenReturn(List.of("old.png"));
    assertApi(
        () -> service.uploadAvatar(request, "a.jpg", jpeg(), "image/jpeg"),
        503,
        "AVATAR_SAVE_UNAVAILABLE");
    var key = ArgumentCaptor.forClass(String.class);
    verify(storage).write(key.capture(), any());
    verify(storage).delete(key.getValue());
    reset(storage);
    doThrow(new StorageException(Kind.UNAVAILABLE)).when(storage).delete(anyString());
    assertApi(
        () -> service.uploadAvatar(request, "a.jpg", jpeg(), "image/jpeg"),
        503,
        "AVATAR_SAVE_UNAVAILABLE");
  }

  @Test
  void ambiguousCommitNeverDeletesAReferencedObject() throws Exception {
    var stored = new java.util.concurrent.atomic.AtomicReference<String>();
    doAnswer(
            call -> {
              stored.set(call.getArgument(0));
              return null;
            })
        .when(storage)
        .write(anyString(), any());
    when(mapper.updateAvatarKey(anyString(), anyLong()))
        .thenThrow(new IllegalStateException("lost acknowledgement"));
    when(mapper.findAvatarKeys(11L)).thenAnswer(call -> List.of(stored.get()));
    assertApi(
        () -> service.uploadAvatar(request, "a.jpg", jpeg(), "image/jpeg"),
        503,
        "AVATAR_SAVE_UNAVAILABLE");
    verify(storage, never()).delete(anyString());
  }

  @Test
  void pausedUploadsRetainReadsAndInvalidImageNeverTouchesStorage() {
    assertApi(
        () -> service(false).uploadAvatar(request, "a.png", new byte[] {1}, "image/png"),
        503,
        "AVATAR_UPLOAD_PAUSED");
    assertApi(
        () -> service.uploadAvatar(request, "a.png", new byte[] {1}, "image/png"),
        400,
        "VALIDATION_FAILED");
    verifyNoInteractions(storage);
    when(mapper.findAvatarKeys(11L)).thenReturn(List.of("old.png"));
    when(storage.read("old.png")).thenReturn(new byte[] {1});
    assertThat(service(false).avatar(request, "11")).containsExactly(1);
  }

  @Test
  void blockedPeerNeverReadsStorageAndErrorsKeepTheirMeaning() {
    when(mapper.isEligible(11L)).thenReturn(true);
    when(mapper.hasBlockBetween(11L, 12L)).thenReturn(true);
    assertApi(() -> service.avatar(request, "12"), 404, "NOT_FOUND");
    verifyNoInteractions(storage);
    when(mapper.hasBlockBetween(11L, 12L)).thenReturn(false);
    when(mapper.findAvatarKeys(12L)).thenReturn(List.of("peer.png"));
    when(storage.read("peer.png")).thenThrow(new StorageException(Kind.NOT_FOUND));
    assertApi(() -> service.avatar(request, "12"), 404, "NOT_FOUND");
    when(storage.read("peer.png")).thenThrow(new StorageException(Kind.UNAVAILABLE));
    assertApi(() -> service.avatar(request, "12"), 503, "STORAGE_UNAVAILABLE");
  }

  @Test
  void httpResponseRemainsPngWithNoStore() {
    AuthService auth = mock(AuthService.class);
    when(auth.avatar(request, "12")).thenReturn(new byte[] {1});
    var response = new AuthController(auth).avatar("12", request);
    assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(response.getHeaders().getContentType().toString()).isEqualTo("image/png");
    assertThat(response.getBody()).containsExactly(1);
  }

  private AuthServiceImpl service(boolean enabled) {
    return new AuthServiceImpl(
        mapper, mock(JavaMailSender.class), "", "http://localhost", false, 5, storage, enabled);
  }

  private static byte[] jpeg() throws Exception {
    var output = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "JPEG", output);
    return output.toByteArray();
  }

  private static void assertApi(
      org.assertj.core.api.ThrowableAssert.ThrowingCallable call, int status, String code) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(
            ApiError.class,
            e -> {
              assertThat(e.status()).isEqualTo(status);
              assertThat(e.code()).isEqualTo(code);
              assertThat(e).hasNoCause().hasMessageNotContaining("database detail");
            });
  }
}
