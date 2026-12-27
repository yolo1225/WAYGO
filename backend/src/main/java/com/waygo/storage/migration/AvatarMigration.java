package com.waygo.storage.migration;

import com.waygo.storage.config.OssClients;
import com.waygo.storage.config.StorageProperties;
import com.waygo.storage.dto.MigrationReport;
import com.waygo.storage.exception.MigrationException;
import com.waygo.storage.exception.StorageException;
import com.waygo.storage.service.AvatarMigrationService;
import com.waygo.storage.service.StorageKeys;
import com.waygo.storage.service.impl.AvatarMigrationServiceImpl;
import com.waygo.storage.service.impl.OssFileStorageServiceImpl;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * Launch with PropertiesLauncher, not SpringApplication: no HTTP, schedulers or schema migrations.
 */
public final class AvatarMigration {
  private static final int CONNECTION_TIMEOUT_MILLIS = 5000;
  private static final int SOCKET_TIMEOUT_MILLIS = 10000;
  private static final int MAX_RETRIES = 2;
  private static final int QUERY_TIMEOUT_SECONDS = 30;
  private static final int FAILURE_EXIT = 1;
  private static final int PENDING_EXIT = 2;

  private AvatarMigration() {}

  public static void main(String[] args) {
    int exit;
    try {
      exit = run(args);
    } catch (MigrationException exception) {
      System.err.println("Avatar migration FAILED: " + exception.getMessage());
      exit = FAILURE_EXIT;
    } catch (StorageException exception) {
      System.err.println(
          "Avatar migration FAILED: storage " + exception.kind() + "; keep uploads paused.");
      exit = FAILURE_EXIT;
    } catch (Exception exception) {
      // Do not print SQL/SDK exceptions, environment values or their nested causes.
      System.err.println(
          "Avatar migration FAILED. Keep uploads paused; do not switch storage. Check configuration, source inventory and OSS access.");
      exit = FAILURE_EXIT;
    }
    if (exit != 0) System.exit(exit);
  }

  private static int run(String[] args) throws IOException, SQLException {
    Options options = Options.parse(args);
    if (options.execute()
        && (!options.uploadsPaused()
            || !"false".equals(System.getenv("WAYGO_AVATAR_UPLOAD_ENABLED")))) {
      throw new MigrationException(
          "Execution requires --uploads-paused and WAYGO_AVATAR_UPLOAD_ENABLED=false");
    }
    var properties =
        new StorageProperties.Oss(
            required("WAYGO_OSS_ENDPOINT"),
            required("WAYGO_OSS_REGION"),
            required("WAYGO_OSS_BUCKET"),
            System.getenv().getOrDefault("WAYGO_OSS_PREFIX", "avatars/"),
            CONNECTION_TIMEOUT_MILLIS,
            SOCKET_TIMEOUT_MILLIS,
            MAX_RETRIES);
    properties.validate();
    Path reportPath = options.report().toAbsolutePath().normalize();
    Files.createDirectories(reportPath.getParent());
    // Never reuse a successful manifest from an earlier attempt.
    try (var writer = Files.newBufferedWriter(reportPath, StandardOpenOption.CREATE_NEW)) {
      writer.write(
          "# started="
              + Instant.now()
              + " direction="
              + options.direction()
              + " execute="
              + options.execute()
              + "\n");
      writer.write(
          "# bucket="
              + properties.bucket()
              + " prefix="
              + properties.prefix()
              + " region="
              + properties.region()
              + "\n");
      writer.write(
          "# Only a final RESULT=VERIFIED permits cutover; an incomplete report is a failure.\n");
      writer.flush();
      Map<String, String> before = references();
      var client = OssClients.create(properties);
      try {
        AvatarMigrationService service =
            new AvatarMigrationServiceImpl(
                new OssFileStorageServiceImpl(client, properties.bucket(), properties.prefix()));
        var keys = new HashSet<>(before.values());
        MigrationReport report =
            "upload".equals(options.direction())
                ? service.upload(options.sources(), keys, options.execute())
                : service.restore(options.destination(), keys, options.execute());
        if (!before.equals(references())) {
          throw new MigrationException("Database avatar references changed; rerun while paused");
        }
        writeReport(writer, report);
        writer.flush();
        System.out.println(
            report.verified()
                ? "Avatar migration RESULT=VERIFIED. Review the manifest before switching storage."
                : "Avatar migration RESULT=PENDING. Preflight completed; run with --execute while uploads are paused.");
        return report.verified() ? 0 : PENDING_EXIT;
      } finally {
        client.shutdown();
      }
    }
  }

  private static void writeReport(BufferedWriter writer, MigrationReport report)
      throws IOException {
    writer.write("key\tbytes\tsha256\treferenced\tstatus\n");
    long total = 0;
    for (var entry : report.entries()) {
      writer.write(
          entry.key()
              + "\t"
              + entry.size()
              + "\t"
              + entry.sha256()
              + "\t"
              + entry.referenced()
              + "\t"
              + entry.status()
              + "\n");
      total += entry.size();
    }
    writer.write(
        "# files="
            + report.entries().size()
            + " bytes="
            + total
            + " RESULT="
            + (report.verified() ? "VERIFIED" : "PENDING")
            + "\n");
  }

  private static Map<String, String> references() throws SQLException {
    try (var connection =
        DriverManager.getConnection(
            required("WAYGO_DB_URL"),
            required("WAYGO_DB_USERNAME"),
            required("WAYGO_DB_PASSWORD"))) {
      connection.setReadOnly(true);
      try (var statement =
          connection.prepareStatement(
              "SELECT user_id, avatar_key FROM user_profile WHERE avatar_key IS NOT NULL")) {
        statement.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
        try (var rows = statement.executeQuery()) {
          var references = new HashMap<String, String>();
          while (rows.next()) {
            references.put(
                rows.getString("user_id"), StorageKeys.requireAvatar(rows.getString("avatar_key")));
          }
          return references;
        }
      }
    }
  }

  private static String required(String name) {
    String value = System.getenv(name);
    if (value == null || value.isBlank()) throw new MigrationException("Missing " + name);
    return value;
  }

  private record Options(
      String direction,
      List<Path> sources,
      Path destination,
      Path report,
      boolean execute,
      boolean uploadsPaused) {
    private static Options parse(String[] args) {
      String direction = "upload";
      var sources = new ArrayList<Path>();
      Path destination = Path.of(".data/avatars");
      Path report = Path.of("target", "avatar-migration-" + Instant.now().toEpochMilli() + ".tsv");
      boolean execute = false;
      boolean paused = false;
      for (int index = 0; index < args.length; index++) {
        switch (args[index]) {
          case "--execute" -> execute = true;
          case "--uploads-paused" -> paused = true;
          case "--direction" -> direction = args[++index];
          case "--source" -> sources.add(Path.of(args[++index]));
          case "--destination" -> destination = Path.of(args[++index]);
          case "--report" -> report = Path.of(args[++index]);
          default -> throw new IllegalArgumentException("Unknown migration argument");
        }
      }
      if (!"upload".equals(direction) && !"restore".equals(direction)) {
        throw new IllegalArgumentException("Direction must be upload or restore");
      }
      if (sources.isEmpty())
        sources.add(
            Path.of(System.getenv().getOrDefault("WAYGO_AVATAR_DIRECTORY", ".data/avatars")));
      return new Options(direction, List.copyOf(sources), destination, report, execute, paused);
    }
  }
}
