package app;

import static app.recommendation.Recommendation.Kind.*;

import app.domain.*;
import app.service.*;
import java.util.*;

public final class LearningTests {
  static int passed;

  static void check(boolean ok, String name) {
    if (!ok) throw new AssertionError(name);
    System.out.println("PASS: " + name);
    passed++;
  }

  static void denied(Runnable action, String title) {
    try {
      action.run();
      throw new AssertionError(title);
    } catch (SecurityException expected) {
      check(true, title);
    }
  }

  public static void main(String[] args) {
    var learning = new LearningService();
    var users = TestAccounts.createUsers();
    Instructor t = (Instructor) users.get(0);
    Student s = (Student) users.get(1), peer = (Student) users.get(2);
    Course c = t.getAuthoredCourses().get(0);
    Quiz base = c.getQuizzes().get(0), enc = c.getQuizzes().get(2);
    var unknown = learning.progress(s, c).get(base.getConcept());
    check(
        unknown.mastery().isEmpty() && unknown.status().equals("Not assessed"),
        "unknown is distinct from zero");
    check(learning.recommend(s, c).quiz().orElseThrow() == base, "start with Class");
    check(learning.summary(t, c).get(0).average().isEmpty(), "no average without evidence");
    try {
      s.submitQuiz(enc, List.of(1));
      throw new AssertionError();
    } catch (IllegalArgumentException expected) {
    }
    check(s.getAttempts().isEmpty(), "incomplete submissions do not count");
    var map = s.getPersonalMap(c);
    map.removeLink(map.getLinks().get(1));
    var weak = List.of(1, 0, 0, 1, 0);
    s.submitQuiz(enc, weak);
    var next = learning.recommend(s, c);
    check(
        next.kind() == PREREQUISITE
            && next.title().equals("Class")
            && next.reason().contains("Encapsulation"),
        "2/5 with unknown Class uses the instructor map");
    s.submitQuiz(base, List.of(0, 1));
    check(
        learning.recommend(s, c).title().equals("Encapsulation"),
        "resume weak topic after mastering prerequisite");
    s.submitQuiz(enc, weak);
    next = learning.recommend(s, c);
    check(
        next.kind() == REVIEW
            && next.quiz().orElseThrow() == enc
            && next.reason().contains("4/10")
            && next.reason().contains("Class"),
        "reason includes pooled evidence and prerequisite");
    var summary = learning.summary(t, c).get(2);
    check(
        summary.assessed() == 1 && summary.enrolled() == 2 && summary.average().orElseThrow() == .4,
        "exclude unassessed learners from class average");
    peer.submitQuiz(base, List.of(1, 0));
    check(
        learning.progress(peer, c).get(base.getConcept()).mastery().orElseThrow() == 0,
        "observed zero counts");
    peer.submitQuiz(enc, weak);
    check(
        learning.recommend(peer, c).title().equals("Class"),
        "Class below 70% redirects weak Encapsulation");
    peer.submitQuiz(c.getQuizzes().get(4), List.of(0, 1));
    check(
        learning.recommend(peer, c).title().equals("Class"),
        "multi-level prerequisites ignore descriptive relationships");
    check(
        learning.summary(t, c).get(0).mastered() == 1
            && learning.summary(t, c).get(0).average().orElseThrow() == .5,
        "student data stays separate");
    Course extra = t.createCourse("Independent");
    denied(() -> learning.recommend(s, extra), "unenrolled access denied");
    denied(
        () -> learning.summary(new Instructor(9, "Other", "other@example.test"), c),
        "other instructor denied");
    s.enroll(extra);
    check(learning.recommend(s, extra).kind() == NONE, "empty course");
    Concept a = new Concept(1, "A"), b = new Concept(2, "B");
    t.addConcept(extra, b);
    t.addConcept(extra, a);
    check(learning.recommend(s, extra).quiz().isEmpty(), "no quizzes");
    var q = new Question("Which?", new String[] {"Yes", "No"}, 0);
    Quiz qb = t.createQuiz(extra, b, "B", List.of(q));
    Quiz qa = t.createQuiz(extra, a, "A", List.of(q));
    check(
        learning.recommend(s, extra).title().equals("A"),
        "tie uses concept id even when creation order differs");
    s.submitQuiz(qa, List.of(1));
    Quiz longer = t.createQuiz(extra, a, "Long", Collections.nCopies(6, q));
    check(
        learning.recommend(s, extra).quiz().orElseThrow() == longer,
        "vary practice when another quiz exists");
    for (int i = 0; i < 4; i++) s.submitQuiz(qa, List.of(0));
    s.submitQuiz(longer, List.of(0, 0, 0, 1, 1, 1));
    var r = learning.progress(s, extra).get(a);
    check(
        r.attempts() == 5 && r.correct() == 7 && r.total() == 10 && r.mastered(),
        "latest five pooled across lengths, exact 70% passes");
    check(
        learning.progress(s, c).get(base.getConcept()).attempts() == 1,
        "same concept id across courses stays separate");
    check(learning.recommend(s, extra).title().equals("B"), "eligible new topic precedes revision");
    s.submitQuiz(qb, List.of(0));
    check(learning.recommend(s, extra).kind() == REVISION, "optional revision after mastery");
    t.archiveQuiz(extra, longer);
    t.archiveQuiz(extra, qa);
    check(
        learning.progress(s, extra).get(a).equals(r)
            && learning.recommend(s, extra).quiz().orElseThrow() == qb,
        "archived evidence matters but archived quiz cannot launch");
    t.archiveQuiz(extra, qb);
    check(learning.recommend(s, extra).kind() == NONE, "all quizzes archived");
    System.out.println(passed + " learning checks passed.");
  }
}
