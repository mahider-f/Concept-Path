package app.persistence;

import app.domain.*;
import app.service.MaterialReader.Passage;
import java.sql.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class MaterialStore {
  private final Connection db;

  MaterialStore(Connection db) {
    this.db = db;
  }

  private static final Set<String> COMMON =
      Set.of(
          """
the any when and what where which how does can for this that with about why are have
from not your you give please one ask would could should show explain example examples
tell difference between using use used into has there more another topic course lecture
material notes question questions correct incorrect answer work like also than their
they some its was who these those
"""
              .strip()
              .split("\\s+"));
  private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]{3,60}");

  private static void authorize(User user, Course course, boolean edit) {
    if (user == course.getInstructor()
        && course.getInstructor().getAuthoredCourses().contains(course)) return;
    if (!edit && user instanceof Student student && student.getEnrolledCourses().contains(course))
      return;
    throw new SecurityException("You do not have access to these materials.");
  }

  private PreparedStatement query(Course course, String sql) throws SQLException {
    PreparedStatement p = db.prepareStatement(sql);
    p.setLong(1, course.getInstructor().getId());
    p.setString(2, course.getTitle());
    return p;
  }

  private static final String SCOPE = " owner_id=? AND course_title=? ";

  public List<String> names(User user, Course course) throws SQLException {
    authorize(user, course, false);
    try (var p =
            query(
                course,
                "SELECT DISTINCT filename FROM material_passages WHERE "
                    + SCOPE
                    + "ORDER BY filename COLLATE NOCASE");
        var rows = p.executeQuery()) {
      List<String> names = new ArrayList<>();
      while (rows.next()) names.add(rows.getString(1));
      return List.copyOf(names);
    }
  }

  public void add(User user, Course course, List<Passage> parts) throws SQLException {
    authorize(user, course, true);
    if (parts.isEmpty()) throw new IllegalArgumentException("This file is empty.");
    String name = parts.get(0).filename();
    if (names(user, course).stream().anyMatch(name::equalsIgnoreCase))
      throw new IllegalArgumentException(
          "This filename is already in use. Rename the file or remove the previous copy.");
    db.setAutoCommit(false);
    try {
      try (var p =
          query(
              course,
              "INSERT INTO material_passages(owner_id,course_title,filename,page_no,part_no,body)"
                  + " VALUES(?,?,?,?,?,?)")) {
        for (var part : parts) {
          if (!name.equals(part.filename()) || part.text().isBlank())
            throw new IllegalArgumentException("Invalid material.");
          p.setString(3, name);
          p.setInt(4, part.page());
          p.setInt(5, part.part());
          p.setString(6, part.text());
          p.addBatch();
        }
        p.executeBatch();
      }
      db.commit();
    } catch (SQLException | RuntimeException e) {
      db.rollback();
      throw e;
    } finally {
      db.setAutoCommit(true);
    }
  }

  public void remove(User user, Course course, String name) throws SQLException {
    authorize(user, course, true);
    try (var p = query(course, "DELETE FROM material_passages WHERE " + SCOPE + "AND filename=?")) {
      p.setString(3, name);
      p.executeUpdate();
    }
  }

  public List<Passage> read(User user, Course course, String name) throws SQLException {
    authorize(user, course, false);
    return select(course, "AND filename=? ORDER BY page_no,part_no", name);
  }

  public List<Passage> find(User user, Course course, String topic, String question)
      throws SQLException {
    authorize(user, course, false);
    var terms = terms(question);
    var focus = terms(topic);
    if (terms.isEmpty()) terms = focus;
    if (terms.isEmpty()) return List.of();
    String search = "(" + String.join(" OR ", terms) + ")";
    if (!focus.isEmpty() && !terms.equals(focus)) {
      var specific = matches(course, search + " AND (" + String.join(" OR ", focus) + ")");
      if (!specific.isEmpty()) return specific;
    }
    return matches(course, search);
  }

  private static Set<String> terms(String input) {
    return WORD.matcher(input.toLowerCase(Locale.ROOT))
        .results()
        .map(m -> m.group())
        .filter(s -> !COMMON.contains(s))
        .limit(16)
        .map(s -> "\"" + s + "\"")
        .collect(Collectors.toCollection(LinkedHashSet::new));
  }

  private List<Passage> matches(Course course, String terms) throws SQLException {
    return select(course, "AND material_passages MATCH ? ORDER BY rank LIMIT 2", terms);
  }

  private List<Passage> select(Course course, String filter, String value) throws SQLException {
    try (var p =
        query(
            course,
            "SELECT filename,page_no,part_no,body FROM material_passages WHERE "
                + SCOPE
                + filter)) {
      p.setString(3, value);
      List<Passage> result = new ArrayList<>();
      try (var rows = p.executeQuery()) {
        while (rows.next())
          result.add(
              new Passage(rows.getString(1), rows.getInt(2), rows.getInt(3), rows.getString(4)));
      }
      return List.copyOf(result);
    }
  }
}
