package app.persistence;

import java.sql.*;
import java.util.List;

public final class Migrations {
  private Migrations() {}

  public static final int LATEST = 4;

  private static final List<String> V3_MASTERY =
      List.of(
          """
          CREATE VIEW mastery_records AS
          WITH ranked AS (
              SELECT a.student_id, q.course_id, q.concept_id, a.correct, a.total, a.submitted_at,
                     row_number() OVER (
                       PARTITION BY a.student_id, q.course_id, q.concept_id
                       ORDER BY rtrim(a.submitted_at,'Z') DESC, a.id DESC
                     ) AS recency
              FROM attempts a JOIN quizzes q ON q.id = a.quiz_id
          )
          SELECT e.student_id, c.course_id, c.id AS concept_id, count(r.recency) AS attempt_count,
                 coalesce(sum(r.correct),0) AS correct, coalesce(sum(r.total),0) AS total,
                 1.0 * sum(r.correct) / nullif(sum(r.total),0) AS mastery,
                 max(CASE WHEN r.recency=1 THEN r.submitted_at END) AS updated_at
          FROM enrollments e JOIN concepts c ON c.course_id=e.course_id
          LEFT JOIN ranked r ON r.student_id=e.student_id AND r.course_id=c.course_id
                          AND r.concept_id=c.id AND r.recency<=5
          GROUP BY e.student_id, c.course_id, c.id
          """);

  private static final List<String> V2_INDEXES_AND_INTEGRITY =
      List.of(
          "CREATE INDEX IF NOT EXISTS idx_concept_links_course ON concept_links(course_id)",
          "CREATE INDEX IF NOT EXISTS idx_quizzes_course ON quizzes(course_id)",
          "CREATE INDEX IF NOT EXISTS idx_map_links_map ON map_links(map_id)",
          "CREATE INDEX IF NOT EXISTS idx_attempts_student ON attempts(student_id)",
          "CREATE INDEX IF NOT EXISTS idx_attempts_quiz ON attempts(quiz_id)",
          "CREATE UNIQUE INDEX IF NOT EXISTS ux_concept_links_prereq ON"
              + " concept_links(course_id,source_id,target_id) WHERE prerequisite=1",
          "CREATE UNIQUE INDEX IF NOT EXISTS ux_concept_links_desc ON"
              + " concept_links(course_id,source_id,target_id,lower(phrase)) WHERE prerequisite=0",
          "CREATE UNIQUE INDEX IF NOT EXISTS ux_map_links_prereq ON"
              + " map_links(map_id,source_id,target_id) WHERE prerequisite=1",
          "CREATE UNIQUE INDEX IF NOT EXISTS ux_map_links_desc ON"
              + " map_links(map_id,source_id,target_id,lower(phrase)) WHERE prerequisite=0");

  public static int currentVersion(Connection db) throws SQLException {
    try (Statement s = db.createStatement();
        ResultSet r = s.executeQuery("PRAGMA user_version")) {
      return r.next() ? r.getInt(1) : 0;
    }
  }

  public static void apply(Connection db, List<String> baseline) throws SQLException {
    int version = currentVersion(db);
    if (version > LATEST)
      throw new SQLException(
          "This database was created by a newer ConceptPath (schema v"
              + version
              + "; this build supports up to v"
              + LATEST
              + "). Update the application.");
    for (int next = version + 1; next <= LATEST; next++) {
      List<String> statements =
          switch (next) {
            case 1 -> baseline;
            case 2 -> V2_INDEXES_AND_INTEGRITY;
            case 3 -> V3_MASTERY;
            case 4 ->
                List.of(
                    """
CREATE VIRTUAL TABLE IF NOT EXISTS material_passages USING fts5(
 owner_id UNINDEXED, course_title UNINDEXED, filename UNINDEXED,
 page_no UNINDEXED, part_no UNINDEXED, body, tokenize='porter unicode61'
)
""");
            default -> throw new SQLException("Unknown schema migration");
          };
      db.setAutoCommit(false);
      try {
        for (String sql : statements)
          try (Statement s = db.createStatement()) {
            s.execute(sql);
          }
        try (Statement s = db.createStatement()) {
          s.execute("PRAGMA user_version=" + next);
        }
        db.commit();
      } catch (SQLException | RuntimeException e) {
        try {
          db.rollback();
        } catch (SQLException rollback) {
          e.addSuppressed(rollback);
        }
        throw e;
      } finally {
        db.setAutoCommit(true);
      }
    }
  }
}
