package com.waygo.storage.config;

import com.aliyun.oss.OSS;
import com.waygo.storage.service.FileStorageService;
import com.waygo.storage.service.impl.LocalFileStorageServiceImpl;
import com.waygo.storage.service.impl.OssFileStorageServiceImpl;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration
@EnableConfigurationProperties(StorageProperties.class)
public class StorageConfiguration {
  @Bean
  @Primary
  @ConditionalOnProperty(
      name = "waygo.storage.provider",
      havingValue = "local",
      matchIfMissing = true)
  public FileStorageService localStorage(
      @Value("${waygo.avatar-directory:.data/avatars}") String directory) {
    return new LocalFileStorageServiceImpl(Path.of(directory));
  }

  @Bean(destroyMethod = "shutdown")
  @ConditionalOnProperty(name = "waygo.storage.provider", havingValue = "oss")
  public OSS ossClient(StorageProperties properties) {
    return OssClients.create(properties.oss());
  }

  @Bean
  @ConditionalOnProperty(name = "waygo.storage.provider", havingValue = "oss")
  @Primary
  public FileStorageService ossStorage(OSS client, StorageProperties properties) {
    return new OssFileStorageServiceImpl(
        client, properties.oss().bucket(), properties.oss().prefix());
  }

  @Bean("sharedFileStorage")
  @ConditionalOnProperty(
      name = "waygo.storage.provider",
      havingValue = "local",
      matchIfMissing = true)
  public FileStorageService sharedLocalStorage(
      @Value("${waygo.storage.directory:.data/files}") String directory) {
    return new LocalFileStorageServiceImpl(Path.of(directory));
  }

  @Bean("sharedFileStorage")
  @ConditionalOnProperty(name = "waygo.storage.provider", havingValue = "oss")
  public FileStorageService sharedOssStorage(
      OSS client,
      StorageProperties properties,
      @Value("${waygo.storage.files-prefix:files/}") String prefix) {
    if (!prefix.matches("(?:[A-Za-z0-9_-]+/)+")) {
      throw new IllegalArgumentException("Invalid shared files prefix");
    }
    String avatars = properties.oss().prefix();
    if (prefix.startsWith(avatars) || avatars.startsWith(prefix)) {
      throw new IllegalArgumentException("Shared file and avatar prefixes must not overlap");
    }
    return new OssFileStorageServiceImpl(client, properties.oss().bucket(), prefix);
  }
}
