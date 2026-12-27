package com.waygo.storage.config;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("waygo.storage")
public record StorageProperties(String provider, Oss oss) {
  public StorageProperties {
    if (!"local".equals(provider) && !"oss".equals(provider)) {
      throw new IllegalArgumentException("WAYGO_STORAGE_PROVIDER must be local or oss");
    }
    if ("oss".equals(provider)) {
      if (oss == null) throw new IllegalArgumentException("OSS configuration is required");
      oss.validate();
    }
  }

  public record Oss(
      String endpoint,
      String region,
      String bucket,
      String prefix,
      int connectionTimeoutMillis,
      int socketTimeoutMillis,
      int maxRetries) {
    private static final int MAX_RETRIES = 3;

    public void validate() {
      if (endpoint == null
          || endpoint.isBlank()
          || region == null
          || region.isBlank()
          || bucket == null
          || bucket.isBlank()) {
        throw new IllegalArgumentException("OSS endpoint, region and bucket are required");
      }
      if (!region.matches("[a-z0-9-]+") || !bucket.matches("[a-z0-9][a-z0-9-]{1,61}[a-z0-9]")) {
        throw new IllegalArgumentException("Invalid OSS region or bucket");
      }
      URI uri;
      try {
        uri = URI.create(endpoint);
      } catch (IllegalArgumentException exception) {
        throw new IllegalArgumentException("Invalid OSS endpoint");
      }
      if (!"https".equals(uri.getScheme())
          || uri.getHost() == null
          || uri.getUserInfo() != null
          || uri.getQuery() != null
          || uri.getFragment() != null
          || !(uri.getPath().isEmpty() || "/".equals(uri.getPath()))) {
        throw new IllegalArgumentException("OSS endpoint must be an HTTPS service endpoint");
      }
      if (prefix == null || !prefix.matches("(?:[A-Za-z0-9_-]+/)+")) {
        throw new IllegalArgumentException("OSS prefix must contain safe segments and end in /");
      }
      if (connectionTimeoutMillis <= 0
          || socketTimeoutMillis <= 0
          || maxRetries < 0
          || maxRetries > MAX_RETRIES) {
        throw new IllegalArgumentException("Invalid OSS timeout or retry limits");
      }
    }
  }
}
