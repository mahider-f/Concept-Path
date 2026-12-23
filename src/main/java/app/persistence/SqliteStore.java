package app.persistence;

import app.StarterCourse;
import app.domain.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;

public final class SqliteStore implements AutoCloseable {
  private static final System.Logger LOG = System.getLogger("conceptpath.store");
  private static final int BACKUPS_TO_KEEP = 7;

  private static final String INS_COURSE =
      "INSERT INTO courses(id,instructor_id,title) VALUES(?,?,?)";
  private static final String INS_CONCEPT =
      "INSERT INTO concepts(course_id,id,title,description,x,y) VALUES(?,?,?,?,?,?)";
  private static final String INS_LINK =
      "INSERT INTO concept_links(id,course_id,source_id,target_id,phrase,prerequisite)"
          + " VALUES(?,?,?,?,?,?)";
  private static final String INS_QUIZ =
      "INSERT INTO quizzes(id,course_id,concept_id,title,archived) VALUES(?,?,?,?,?)";
  private static final String INS_QUESTION =
      "INSERT INTO questions(id,quiz_id,position,prompt,correct_option) VALUES(?,?,?,?,?)";
  private static final String INS_OPTION =
      "INSERT INTO question_options(question_id,position,text) VALUES(?,?,?)";
  private static final String INS_ENROLLMENT =
      "INSERT INTO enrollments(student_id,course_id) VALUES(?,?)";
  private static final String INS_MAP = "INSERT INTO maps(id,student_id,course_id) VALUES(?,?,?)";
  private static final String INS_MAP_NODE =
      "INSERT INTO map_nodes(map_id,course_id,concept_id,x,y) VALUES(?,?,?,?,?)";
  private static final String INS_MAP_LINK =
      "INSERT INTO map_links(id,map_id,source_id,target_id,phrase,prerequisite)"
          + " VALUES(?,?,?,?,?,?)";
  private static final String INS_ATTEMPT =
      "INSERT INTO attempts(id,student_id,quiz_id,concept_title,correct,total,submitted_at)"
          + " VALUES(?,?,?,?,?,?,?)";
  private static final String INS_ANSWER =
      "INSERT INTO"
          + " attempt_answers(attempt_id,position,selected_index,prompt,selected_answer,correct_answer,is_correct)"
          + " VALUES(?,?,?,?,?,?,?)";
  private static final String[] FLUSH_ORDER = {
    INS_COURSE,
    INS_CONCEPT,
    INS_LINK,
    INS_QUIZ,
    INS_QUESTION,
    INS_OPTION,
    INS_ENROLLMENT,
    INS_MAP,
    INS_MAP_NODE,
    INS_MAP_LINK,
    INS_ATTEMPT,
    INS_ANSWER
  };

  private final Connection db;
  private final Path path;
  private final InstanceLock lock;
  private final LoginThrottle throttle = new LoginThrottle();
  private final Map<String, PreparedStatement> batches = new HashMap<>();

  public SqliteStore(Path path) throws SQLException, IOException {
    this.path = path.toAbsolutePath();
    Files.createDirectories(this.path.getParent());
    boolean existed = Files.exists(this.path) && Files.size(this.path) > 0;
    lock = InstanceLock.acquire(this.path);
    try {
      db = DriverManager.getConnection("jdbc:sqlite:" + this.path);
    } catch (SQLException e) {
      releaseLock(e);
      throw e;
    }
    try {
      try (Statement s = db.createStatement()) {
        s.execute("PRAGMA foreign_keys=ON");
        s.execute("PRAGMA busy_timeout=5000");
      }
      if (existed) {
        verifyIntegrity();
        int from = Migrations.currentVersion(db);
        Backups.snapshot(
            db,
            this.path,
            from < Migrations.LATEST ? "pre-migration-v" + from : "startup",
            BACKUPS_TO_KEEP);
      }
      Migrations.apply(db, baselineSchema());

    } catch (SQLException | IOException | RuntimeException e) {
      try {
        db.close();
      } catch (SQLException closing) {
        e.addSuppressed(closing);
      }
      releaseLock(e);
      throw e;
    }
  }

  private void releaseLock(Exception cause) {
    try {
      lock.close();
    } catch (IOException io) {
      cause.addSuppressed(io);
    }
  }

  public Path backupDirectory() {
    return Backups.directory(path);
  }

  private static List<String> baselineSchema() throws IOException {
    try (InputStream input = SqliteStore.class.getResourceAsStream("/schema.sql")) {
      if (input == null) throw new IOException("Missing schema.sql");
      List<String> statements = new ArrayList<>();
      for (String sql : new String(input.readAllBytes(), StandardCharsets.UTF_8).split(";"))
        if (!sql.isBlank()) statements.add(sql);
      return statements;
    }
  }

  private void verifyIntegrity() throws SQLException {
    List<Object[]> check = rows("PRAGMA quick_check");
    if (check.size() != 1 || !"ok".equals(check.get(0)[0]))
      throw new SQLException(
          "The database failed its integrity check ("
              + (check.isEmpty() ? "no result" : check.get(0)[0])
              + "). Restore a copy from "
              + backupDirectory());
    if (!rows("PRAGMA foreign_key_check").isEmpty())
      throw new SQLException(
          "The database contains broken references. Restore a copy from " + backupDirectory());
  }

  public MaterialStore materials() {
    return new MaterialStore(db);
  }

  public User initialize(
      List<User> users, String name, String email, char[] password, boolean starter)
      throws SQLException {
    if (!users.isEmpty()) throw new IllegalArgumentException("An account already exists.");
    return createAccount(users, name, email, Role.INSTRUCTOR, password, true, starter);
  }

  public User authenticate(List<User> users, String email, char[] password) throws SQLException {
    String key = email.trim();
    throttle.check(key);
    List<Object[]> result = rows("SELECT id,password_hash FROM users WHERE email=?", key);
    if (result.isEmpty()) {
      PasswordHash.burn(password);
      throttle.failure(key);
      return null;
    }
    String stored = str(result.get(0)[1]);
    if (!PasswordHash.verify(password, stored)) {
      throttle.failure(key);
      return null;
    }
    throttle.success(key);
    long id = num(result.get(0)[0]);
    if (PasswordHash.needsRehash(stored)) {
      String upgraded = PasswordHash.create(password);
      try {
        transaction(() -> exec("UPDATE users SET password_hash=? WHERE id=?", upgraded, id));
      } catch (SQLException e) {
        LOG.log(System.Logger.Level.WARNING, "Could not upgrade password hash", e);
      }
    }
    for (User u : users) if (u.getId() == id) return u;
    throw new SQLException("Account missing from domain state");
  }

  public User register(List<User> users, String name, String email, Role role, char[] password)
      throws SQLException {
    return createAccount(users, name, email, role, password, false, false);
  }

  private User createAccount(
      List<User> users,
      String name,
      String email,
      Role role,
      char[] password,
      boolean initial,
      boolean starter)
      throws SQLException {
    String cleanEmail = email == null ? "" : email.trim();
    if (!cleanEmail.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+"))
      throw new IllegalArgumentException("Enter a valid email address");
    PasswordPolicy.check(password, cleanEmail);
    String hash = PasswordHash.create(password);
    User[] created = new User[1];
    transaction(
        () -> {
          if (initial && !rows("SELECT 1 FROM users LIMIT 1").isEmpty())
            throw new IllegalArgumentException("An account already exists.");
          if (!rows("SELECT 1 FROM users WHERE email=?", cleanEmail).isEmpty())
            throw new IllegalArgumentException("An account with this email already exists");
          long id = num(rows("SELECT COALESCE(MAX(id),0)+1 FROM users").get(0)[0]);
          created[0] =
              role == Role.INSTRUCTOR
                  ? new Instructor(id, name, cleanEmail)
                  : new Student(id, name, cleanEmail);
          exec(
              "INSERT INTO users(id,name,email,role,password_hash) VALUES(?,?,?,?,?)",
              id,
              created[0].getName(),
              created[0].getEmail(),
              role.name(),
              hash);
          if (initial && starter) {
            StarterCourse.create((Instructor) created[0]);
            writeContent(List.of(created[0]));
          }
        });
    users.add(created[0]);
    return created[0];
  }

  public boolean changePassword(User user, char[] current, char[] replacement) throws SQLException {
    List<Object[]> r = rows("SELECT password_hash FROM users WHERE id=?", user.getId());
    if (r.isEmpty() || !PasswordHash.verify(current, str(r.get(0)[0]))) return false;
    PasswordPolicy.check(replacement, user.getEmail());
    String hash = PasswordHash.create(replacement);
    transaction(() -> exec("UPDATE users SET password_hash=? WHERE id=?", hash, user.getId()));
    return true;
  }

  public void save(List<User> users) throws SQLException {
    transaction(() -> writeContent(users));
  }

  private void writeContent(List<User> users) throws SQLException {

    for (String table :
        new String[] {
          "attempt_answers",
          "attempts",
          "question_options",
          "questions",
          "quizzes",
          "map_links",
          "map_nodes",
          "maps",
          "enrollments",
          "concept_links",
          "concepts",
          "courses"
        })
      try (Statement s = db.createStatement()) {
        s.executeUpdate("DELETE FROM " + table);
      }
    try {
      queueContent(users);
      flush();
    } finally {
      discardBatches();
    }
  }

  private void queueContent(List<User> users) throws SQLException {
    IdentityHashMap<Course, Long> courses = new IdentityHashMap<>();
    IdentityHashMap<Quiz, Long> quizzes = new IdentityHashMap<>();
    long cid = 0, qid = 0, questionId = 0, lid = 0, mid = 0, aid = 0;
    for (User u : users)
      if (u instanceof Instructor teacher)
        for (Course c : teacher.getAuthoredCourses()) {
          long courseId = ++cid;
          courses.put(c, courseId);
          queue(INS_COURSE, courseId, u.getId(), c.getTitle());
          for (Concept concept : c.getConcepts()) {
            double[] p = c.getPosition(concept);
            queue(
                INS_CONCEPT,
                courseId,
                concept.getId(),
                concept.getTitle(),
                concept.getDescription(),
                p == null ? null : p[0],
                p == null ? null : p[1]);
          }
          for (ConceptLink l : c.getLinks())
            queue(
                INS_LINK,
                ++lid,
                courseId,
                l.source().getId(),
                l.target().getId(),
                l.phrase(),
                l.prerequisite() ? 1 : 0);
          List<Quiz> all = new ArrayList<>(c.getQuizzes());
          all.addAll(c.getArchivedQuizzes());
          for (Quiz q : all) {
            long quizId = ++qid;
            quizzes.put(q, quizId);
            queue(
                INS_QUIZ,
                quizId,
                courseId,
                q.getConcept().getId(),
                q.getTitle(),
                c.getArchivedQuizzes().contains(q) ? 1 : 0);
            int pos = 0;
            for (Question question : q.getQuestions()) {
              long id = ++questionId;
              queue(
                  INS_QUESTION,
                  id,
                  quizId,
                  pos++,
                  question.getPrompt(),
                  question.getCorrectOption());
              int opt = 0;
              for (String option : question.getOptions()) queue(INS_OPTION, id, opt++, option);
            }
          }
        }
    for (User u : users)
      if (u instanceof Student student) {
        for (Course c : student.getEnrolledCourses()) {
          long courseId = courses.get(c);
          queue(INS_ENROLLMENT, u.getId(), courseId);
          if (student.hasPersonalMap(c)) {
            long mapId = ++mid;
            ConceptMap m = student.getPersonalMap(c);
            queue(INS_MAP, mapId, u.getId(), courseId);
            for (Concept node : m.getConcepts()) {
              double[] p = m.getPosition(node);
              queue(
                  INS_MAP_NODE,
                  mapId,
                  courseId,
                  node.getId(),
                  p == null ? null : p[0],
                  p == null ? null : p[1]);
            }
            for (ConceptLink l : m.getLinks())
              queue(
                  INS_MAP_LINK,
                  ++lid,
                  mapId,
                  l.source().getId(),
                  l.target().getId(),
                  l.phrase(),
                  l.prerequisite() ? 1 : 0);
          }
        }
        for (QuizAttempt a : student.getAttempts()) {
          long attemptId = ++aid;
          queue(
              INS_ATTEMPT,
              attemptId,
              u.getId(),
              quizzes.get(a.getQuiz()),
              a.getConceptTitle(),
              a.getScore().correct(),
              a.getScore().total(),
              a.getSubmittedAt().toString());
          for (int i = 0; i < a.getFeedback().size(); i++) {
            QuizAttempt.AnswerFeedback f = a.getFeedback().get(i);
            queue(
                INS_ANSWER,
                attemptId,
                i,
                a.getAnswers().get(i),
                f.getPrompt(),
                f.getSelectedAnswer(),
                f.getCorrectAnswer(),
                f.isCorrect() ? 1 : 0);
          }
        }
      }
  }

  public List<User> load() throws SQLException {
    Map<Long, User> users = new LinkedHashMap<>();
    Map<Long, Course> courses = new LinkedHashMap<>();
    Map<Long, Quiz> quizzes = new LinkedHashMap<>();
    for (Object[] r : rows("SELECT id,name,email,role FROM users ORDER BY id")) {
      long id = num(r[0]);
      users.put(
          id,
          "INSTRUCTOR".equals(r[3])
              ? new Instructor(id, str(r[1]), str(r[2]))
              : new Student(id, str(r[1]), str(r[2])));
    }
    for (Object[] r : rows("SELECT id,instructor_id,title FROM courses ORDER BY id")) {
      long id = num(r[0]);
      Instructor t = (Instructor) users.get(num(r[1]));
      Course c = t.createCourse(str(r[2]));
      courses.put(id, c);
      for (Object[] x :
          rows(
              "SELECT id,title,description,x,y FROM concepts WHERE course_id=? ORDER BY rowid",
              id)) {
        Concept concept = new Concept(num(x[0]), str(x[1]), str(x[2]));
        t.addConcept(c, concept);
        if (x[3] != null && x[4] != null)
          t.setConceptPosition(
              c, concept, ((Number) x[3]).doubleValue(), ((Number) x[4]).doubleValue());
      }
      for (Object[] x :
          rows(
              "SELECT source_id,target_id,phrase,prerequisite FROM concept_links WHERE course_id=?"
                  + " ORDER BY id",
              id)) t.addLink(c, link(c, x));
      for (Object[] x :
          rows(
              "SELECT id,concept_id,title,archived FROM quizzes WHERE course_id=? ORDER BY id",
              id)) {
        long qid = num(x[0]);
        List<Question> questions = new ArrayList<>();
        for (Object[] y :
            rows(
                "SELECT id,prompt,correct_option FROM questions WHERE quiz_id=? ORDER BY position",
                qid)) {
          List<String> options = new ArrayList<>();
          for (Object[] z :
              rows(
                  "SELECT text FROM question_options WHERE question_id=? ORDER BY position",
                  num(y[0]))) options.add(str(z[0]));
          questions.add(new Question(str(y[1]), options, (int) num(y[2])));
        }
        Quiz q = t.createQuiz(c, c.findConcept(num(x[1])), str(x[2]), questions);
        quizzes.put(qid, q);
        if (num(x[3]) != 0) t.archiveQuiz(c, q);
      }
    }
    for (Object[] r : rows("SELECT student_id,course_id FROM enrollments"))
      ((Student) users.get(num(r[0]))).enroll(courses.get(num(r[1])));
    for (Object[] r : rows("SELECT id,student_id,course_id FROM maps ORDER BY id")) {
      long id = num(r[0]);
      Course c = courses.get(num(r[2]));
      List<Concept> nodes = new ArrayList<>();
      List<ConceptLink> links = new ArrayList<>();
      for (Object[] x : rows("SELECT concept_id FROM map_nodes WHERE map_id=? ORDER BY rowid", id))
        nodes.add(c.findConcept(num(x[0])));
      for (Object[] x :
          rows(
              "SELECT source_id,target_id,phrase,prerequisite FROM map_links WHERE map_id=? ORDER"
                  + " BY id",
              id)) links.add(link(c, x));
      Student student = (Student) users.get(num(r[1]));
      student.restorePersonalMap(c, nodes, links);
      for (Object[] x : rows("SELECT concept_id,x,y FROM map_nodes WHERE map_id=?", id))
        if (x[1] != null && x[2] != null)
          student
              .getPersonalMap(c)
              .setPosition(
                  c.findConcept(num(x[0])),
                  ((Number) x[1]).doubleValue(),
                  ((Number) x[2]).doubleValue());
    }
    for (Object[] r :
        rows(
            "SELECT id,student_id,quiz_id,concept_title,correct,total,submitted_at FROM attempts"
                + " ORDER BY id")) {
      Student s = (Student) users.get(num(r[1]));
      List<Integer> answers = new ArrayList<>();
      List<QuizAttempt.AnswerFeedback> feedback = new ArrayList<>();
      for (Object[] x :
          rows(
              "SELECT selected_index,prompt,selected_answer,correct_answer,is_correct FROM"
                  + " attempt_answers WHERE attempt_id=? ORDER BY position",
              num(r[0]))) {
        answers.add((int) num(x[0]));
        feedback.add(
            new QuizAttempt.AnswerFeedback(str(x[1]), str(x[2]), str(x[3]), num(x[4]) != 0));
      }
      s.restoreAttempt(
          QuizAttempt.restore(
              s,
              quizzes.get(num(r[2])),
              str(r[3]),
              answers,
              feedback,
              new Score((int) num(r[4]), (int) num(r[5])),
              Instant.parse(str(r[6]))));
    }
    return new ArrayList<>(users.values());
  }

  private static ConceptLink link(Course c, Object[] r) {
    return new ConceptLink(
        c.findConcept(num(r[0])), c.findConcept(num(r[1])), str(r[2]), num(r[3]) != 0);
  }

  private static long num(Object v) {
    return ((Number) v).longValue();
  }

  private static String str(Object v) {
    return (String) v;
  }

  private void exec(String sql, Object... args) throws SQLException {
    try (PreparedStatement p = db.prepareStatement(sql)) {
      bind(p, args);
      p.executeUpdate();
    }
  }

  private void queue(String sql, Object... args) throws SQLException {
    PreparedStatement p = batches.get(sql);
    if (p == null) {
      p = db.prepareStatement(sql);
      batches.put(sql, p);
    }
    bind(p, args);
    p.addBatch();
  }

  private void flush() throws SQLException {
    for (String sql : FLUSH_ORDER) {
      PreparedStatement p = batches.get(sql);
      if (p != null) p.executeBatch();
    }
  }

  private void discardBatches() {
    for (PreparedStatement p : batches.values())
      try {
        p.close();
      } catch (SQLException ignored) {
      }
    batches.clear();
  }

  private List<Object[]> rows(String sql, Object... args) throws SQLException {
    List<Object[]> result = new ArrayList<>();
    try (PreparedStatement p = db.prepareStatement(sql)) {
      bind(p, args);
      try (ResultSet r = p.executeQuery()) {
        int n = r.getMetaData().getColumnCount();
        while (r.next()) {
          Object[] row = new Object[n];
          for (int i = 0; i < n; i++) row[i] = r.getObject(i + 1);
          result.add(row);
        }
      }
    }
    return result;
  }

  private static void bind(PreparedStatement p, Object[] args) throws SQLException {
    for (int i = 0; i < args.length; i++) p.setObject(i + 1, args[i]);
  }

  @FunctionalInterface
  private interface Work {
    void run() throws SQLException;
  }

  private void transaction(Work work) throws SQLException {
    db.setAutoCommit(false);
    try {
      work.run();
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

  @Override
  public void close() throws SQLException {
    try {
      db.close();
    } finally {
      try {
        lock.close();
      } catch (IOException e) {
        throw new SQLException("Could not release the database lock", e);
      }
    }
  }
}
