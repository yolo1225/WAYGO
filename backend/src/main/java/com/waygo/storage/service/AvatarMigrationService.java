package com.waygo.storage.service;

import com.waygo.storage.dto.MigrationReport;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

public interface AvatarMigrationService {
  MigrationReport upload(List<Path> sources, Set<String> referenced, boolean execute);

  MigrationReport restore(Path destination, Set<String> referenced, boolean execute);
}
