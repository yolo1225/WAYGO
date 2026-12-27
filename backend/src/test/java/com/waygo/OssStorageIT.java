package com.waygo;

import static org.assertj.core.api.Assertions.*;

import com.waygo.storage.config.OssClients;
import com.waygo.storage.config.StorageProperties;
import com.waygo.storage.exception.StorageException;
import com.waygo.storage.exception.StorageException.Kind;
import com.waygo.storage.service.impl.OssFileStorageServiceImpl;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** Explicitly enabled deployment acceptance, always under a fresh acceptance prefix. */
@EnabledIfEnvironmentVariable(named = "WAYGO_OSS_ACCEPTANCE", matches = "true")
class OssStorageIT {
  @Test
  void privateBucketRoundTripConflictMissingAndCleanup() throws Exception {
    String bucket = required("WAYGO_OSS_TEST_BUCKET");
    String prefix = required("WAYGO_OSS_TEST_PREFIX");
    assertThat(prefix).startsWith("acceptance/").endsWith("/");
    assertThat(bucket).isNotEqualTo(System.getenv("WAYGO_OSS_BUCKET"));
    var properties =
        new StorageProperties.Oss(
            required("WAYGO_OSS_ENDPOINT"),
            required("WAYGO_OSS_REGION"),
            bucket,
            prefix + UUID.randomUUID() + "/",
            5000,
            10000,
            2);
    var client = OssClients.create(properties);
    var storage = new OssFileStorageServiceImpl(client, bucket, properties.prefix());
    String key = "roundtrip.png";
    try {
      var output = new ByteArrayOutputStream();
      ImageIO.write(
          new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB),
          "PNG",
          output);
      byte[] bytes = output.toByteArray();
      storage.write(key, bytes);
      assertThat(storage.read(key)).isEqualTo(bytes);
      // Anonymous requests must not read an otherwise valid object.
      URI endpoint = URI.create(properties.endpoint());
      URI object =
          URI.create(
              endpoint.getScheme()
                  + "://"
                  + bucket
                  + "."
                  + endpoint.getHost()
                  + "/"
                  + properties.prefix()
                  + key);
      var response =
          HttpClient.newBuilder()
              .connectTimeout(java.time.Duration.ofSeconds(10))
              .build()
              .send(
                  HttpRequest.newBuilder(object)
                      .timeout(java.time.Duration.ofSeconds(30))
                      .GET()
                      .build(),
                  HttpResponse.BodyHandlers.discarding());
      assertThat(response.statusCode()).isEqualTo(403);
      assertThatThrownBy(() -> storage.write(key, new byte[] {9}))
          .isInstanceOfSatisfying(
              StorageException.class, e -> assertThat(e.kind()).isEqualTo(Kind.CONFLICT));
      assertThat(storage.read(key)).isEqualTo(bytes);
      storage.delete(key);
      assertThatThrownBy(() -> storage.read(key))
          .isInstanceOfSatisfying(
              StorageException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
    } finally {
      try {
        storage.delete(key);
      } finally {
        client.shutdown();
      }
    }
  }

  private static String required(String name) {
    String value = System.getenv(name);
    assertThat(value).as(name).isNotBlank();
    return value;
  }
}
