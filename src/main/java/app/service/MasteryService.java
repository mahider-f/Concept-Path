package app.service;

import app.domain.*;
import java.util.*;

public final class MasteryService {
  public Map<Concept, MasteryRecord> progress(Student learner, Course course) {
    if (!learner.getEnrolledCourses().contains(course))
      throw new SecurityException("Enroll in this course first");
    Map<Concept, List<QuizAttempt>> history = new LinkedHashMap<>();
    for (Concept c : course.getConcepts()) history.put(c, new ArrayList<>());
    for (QuizAttempt a : learner.getAttempts()) {
      if (a.getStudent() == learner && a.getQuiz().getCourse() == course)
        history.get(a.getQuiz().getConcept()).add(a);
    }
    Map<Concept, MasteryRecord> results = new LinkedHashMap<>();
    for (var entry : history.entrySet()) {
      List<QuizAttempt> all = entry.getValue();

      all.sort(Comparator.comparing(QuizAttempt::getSubmittedAt));
      int count = Math.min(5, all.size());
      long correct = 0, total = 0;
      for (int i = all.size() - count; i < all.size(); i++) {
        Score score = all.get(i).getScore();
        correct += score.correct();
        total += score.total();
      }
      Concept concept = entry.getKey();
      results.put(
          concept,
          new MasteryRecord(
              concept,
              correct,
              total,
              count,
              count == 0 ? null : all.get(all.size() - 1).getSubmittedAt()));
    }
    return Collections.unmodifiableMap(results);
  }

  public record Summary(
      Concept concept, int assessed, int mastered, int enrolled, OptionalDouble average) {}

  public List<Summary> summary(Instructor teacher, Course course) {
    if (course.getInstructor() != teacher)
      throw new SecurityException("Only the course author can view this report");
    List<Map<Concept, MasteryRecord>> rows = new ArrayList<>();
    for (Student learner : course.getStudents()) rows.add(progress(learner, course));
    List<Summary> result = new ArrayList<>();
    for (Concept concept : course.getConcepts()) {
      int assessed = 0, mastered = 0;
      double sum = 0;
      for (var row : rows) {
        MasteryRecord record = row.get(concept);
        if (record.attempts() == 0) continue;
        assessed++;
        sum += record.mastery().getAsDouble();
        if (record.mastered()) mastered++;
      }
      result.add(
          new Summary(
              concept,
              assessed,
              mastered,
              rows.size(),
              assessed == 0 ? OptionalDouble.empty() : OptionalDouble.of(sum / assessed)));
    }
    return List.copyOf(result);
  }
}
