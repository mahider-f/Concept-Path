package app.persistence;

import java.io.IOException;
import java.nio.file.*;
import java.sql.*;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;

final class Backups {
  private Backups() {}

  private static final DateTimeFormatter STAMP =
      DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS").withZone(ZoneOffset.UTC);

  static Path directory(Path dbFile) {
    return dbFile.toAbsolutePath().resolveSibling("backups");
  }

  static Path snapshot(Connection db, Path dbFile, String label, int keep)
      throws SQLException, IOException {
    Path dir = directory(dbFile);
    Files.createDirectories(dir);
    String base = dbFile.getFileName().toString().replaceAll("\\.db$", "");
    Path target =
        dir.resolve(
            base
                + "-"
                + STAMP.format(java.time.Instant.now())
                + "-"
                + label.replaceAll("[^A-Za-z0-9_.-]", "_")
                + ".db");
    try (Statement s = db.createStatement()) {
      s.execute("VACUUM INTO '" + target.toString().replace("'", "''") + "'");
    }
    prune(dir, base, keep);
    return target;
  }

  private static void prune(Path dir, String base, int keep) throws IOException {

    java.util.regex.Pattern ours =
        java.util.regex.Pattern.compile(
            java.util.regex.Pattern.quote(base) + "-\\d{8}-\\d{6}-\\d{3}-.*\\.db");
    List<Path> files;
    try (var stream = Files.list(dir)) {
      files =
          new ArrayList<>(
              stream.filter(p -> ours.matcher(p.getFileName().toString()).matches()).toList());
    }
    files.sort(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed());
    for (int i = keep; i < files.size(); i++) Files.deleteIfExists(files.get(i));
  }
}
