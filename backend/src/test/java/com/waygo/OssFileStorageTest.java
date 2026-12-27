package com.waygo;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.aliyun.oss.ClientException;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSException;
import com.aliyun.oss.model.OSSObject;
import com.aliyun.oss.model.PutObjectRequest;
import com.waygo.storage.config.StorageProperties;
import com.waygo.storage.exception.StorageException;
import com.waygo.storage.exception.StorageException.Kind;
import com.waygo.storage.service.impl.OssFileStorageServiceImpl;
import java.io.ByteArrayInputStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class OssFileStorageTest {
  private final OSS client = mock(OSS.class);
  private final OssFileStorageServiceImpl storage =
      new OssFileStorageServiceImpl(client, "private-test", "acceptance/avatars/");

  @Test
  void writesPrivateObjectMetadataWithoutOverwriting() {
    storage.write("abc.png", new byte[] {1, 2});
    var request = ArgumentCaptor.forClass(PutObjectRequest.class);
    verify(client).putObject(request.capture());
    assertThat(request.getValue().getBucketName()).isEqualTo("private-test");
    assertThat(request.getValue().getKey()).isEqualTo("acceptance/avatars/abc.png");
    assertThat(request.getValue().getMetadata().getContentType()).isEqualTo("image/png");
    assertThat(request.getValue().getMetadata().getContentLength()).isEqualTo(2);
    assertThat(request.getValue().getMetadata().getCacheControl()).isEqualTo("no-store");
    assertThat(request.getValue().getMetadata().getRawMetadata())
        .containsEntry("x-oss-forbid-overwrite", "true");
  }

  @Test
  void closesResponseStreamAndDoesNotExposeSdkMessages() throws Exception {
    var input = spy(new ByteArrayInputStream(new byte[] {1, 2}));
    var object = new OSSObject();
    object.setObjectContent(input);
    when(client.getObject("private-test", "acceptance/avatars/abc.png")).thenReturn(object);
    assertThat(storage.read("abc.png")).containsExactly(1, 2);
    verify(input).close();
    when(client.getObject(anyString(), anyString()))
        .thenThrow(new ClientException("secret-sdk-detail"));
    assertThatThrownBy(() -> storage.read("abc.png"))
        .isInstanceOfSatisfying(
            StorageException.class,
            e -> {
              assertThat(e.kind()).isEqualTo(Kind.UNAVAILABLE);
              assertThat(e).hasMessageNotContaining("secret-sdk-detail").hasNoCause();
            });
  }

  @Test
  void onlyNoSuchKeyMeansNotFoundAndConflictNeverDeletes() {
    OSSException error = mock(OSSException.class);
    when(error.getErrorCode()).thenReturn("NoSuchKey");
    when(client.getObject(anyString(), anyString())).thenThrow(error);
    assertKind(Kind.NOT_FOUND);
    when(error.getErrorCode()).thenReturn("NoSuchBucket");
    assertKind(Kind.UNAVAILABLE);
    when(error.getErrorCode()).thenReturn("AccessDenied");
    assertKind(Kind.UNAVAILABLE);
    when(error.getErrorCode()).thenReturn("FileAlreadyExists");
    when(client.putObject(any(PutObjectRequest.class))).thenThrow(error);
    assertThatThrownBy(() -> storage.write("abc.png", new byte[] {1}))
        .isInstanceOfSatisfying(
            StorageException.class, e -> assertThat(e.kind()).isEqualTo(Kind.CONFLICT));
    verify(client, never()).deleteObject(anyString(), anyString());
  }

  @Test
  void validatesOssConfigAndProviderWithoutNeedingCredentialsForLocal() {
    var empty = new StorageProperties.Oss("", "", "", "avatars/", 5000, 10000, 2);
    assertThatCode(() -> new StorageProperties("local", empty)).doesNotThrowAnyException();
    assertThatThrownBy(() -> new StorageProperties("oss", empty))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new StorageProperties("typo", empty))
        .isInstanceOf(IllegalArgumentException.class);
    var valid =
        new StorageProperties.Oss(
            "https://oss-cn-hangzhou.aliyuncs.com",
            "cn-hangzhou",
            "private",
            "avatars/",
            5000,
            10000,
            2);
    assertThatCode(valid::validate).doesNotThrowAnyException();
    var badPrefix =
        new StorageProperties.Oss(
            valid.endpoint(), valid.region(), valid.bucket(), "../avatars/", 5000, 10000, 2);
    assertThatThrownBy(badPrefix::validate).isInstanceOf(IllegalArgumentException.class);
  }

  private void assertKind(Kind kind) {
    assertThatThrownBy(() -> storage.read("abc.png"))
        .isInstanceOfSatisfying(StorageException.class, e -> assertThat(e.kind()).isEqualTo(kind));
  }
}
