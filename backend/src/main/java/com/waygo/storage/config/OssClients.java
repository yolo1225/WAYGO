package com.waygo.storage.config;

import com.aliyun.oss.ClientBuilderConfiguration;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.common.auth.CredentialsProviderFactory;
import com.aliyun.oss.common.comm.Protocol;
import com.aliyun.oss.common.comm.SignVersion;

public final class OssClients {
  private OssClients() {}

  public static OSS create(StorageProperties.Oss properties) {
    properties.validate();
    var configuration = new ClientBuilderConfiguration();
    configuration.setSignatureVersion(SignVersion.V4);
    configuration.setConnectionTimeout(properties.connectionTimeoutMillis());
    configuration.setConnectionRequestTimeout(properties.connectionTimeoutMillis());
    configuration.setProtocol(Protocol.HTTPS);
    configuration.setSocketTimeout(properties.socketTimeoutMillis());
    configuration.setMaxErrorRetry(properties.maxRetries());
    try {
      if (missing("OSS_ACCESS_KEY_ID") || missing("OSS_ACCESS_KEY_SECRET")) {
        throw new IllegalArgumentException("OSS credentials are required");
      }
      return OSSClientBuilder.create()
          .endpoint(properties.endpoint())
          .region(properties.region())
          .credentialsProvider(
              CredentialsProviderFactory.newEnvironmentVariableCredentialsProvider())
          .clientConfiguration(configuration)
          .build();
    } catch (com.aliyuncs.exceptions.ClientException | RuntimeException exception) {
      throw new IllegalArgumentException(
          "Unable to initialize OSS; check storage configuration and credentials");
    }
  }

  private static boolean missing(String name) {
    String value = System.getenv(name);
    return value == null || value.isBlank();
  }
}
