package app.service;

import app.domain.*;
import java.util.*;

/** Builds a prerequisite-ordered route to a selected course concept. */
public final class LearningPathService {
  public enum State {
    COMPLETED,
    IN_PROGRESS,
    PENDING
  }

  public record Step(int number, Concept concept, State state, MasteryRecord mastery, Optional<Quiz> quiz) {}

  private final MasteryService mastery = new MasteryService();

  public List<Step> plan(Student learner, Course course, Concept goal) {
    if (goal == null || !course.getConcepts().contains(goal))
      throw new IllegalArgumentException("Choose a concept in this course.");
    Map<Concept, MasteryRecord> records = mastery.progress(learner, course);
    Map<Concept, List<Concept>> prerequisites = new IdentityHashMap<>();
    for (Concept concept : course.getConcepts()) prerequisites.put(concept, new ArrayList<>());
    for (ConceptLink link : course.getLinks())
      if (link.prerequisite()) prerequisites.get(link.target()).add(link.source());

    List<Concept> ordered = new ArrayList<>();
    Set<Concept> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    appendPrerequisites(goal, prerequisites, visited, ordered);

    Map<Concept, Quiz> quizzes = new IdentityHashMap<>();
    for (Quiz quiz : course.getQuizzes())
      if (!quiz.getQuestions().isEmpty()) quizzes.putIfAbsent(quiz.getConcept(), quiz);
    List<Step> result = new ArrayList<>();
    for (int i = 0; i < ordered.size(); i++) {
      Concept concept = ordered.get(i);
      MasteryRecord record = records.get(concept);
      State state =
          record.mastered()
              ? State.COMPLETED
              : record.attempts() > 0 ? State.IN_PROGRESS : State.PENDING;
      result.add(new Step(i + 1, concept, state, record, Optional.ofNullable(quizzes.get(concept))));
    }
    return List.copyOf(result);
  }

  private void appendPrerequisites(
      Concept concept,
      Map<Concept, List<Concept>> prerequisites,
      Set<Concept> visited,
      List<Concept> ordered) {
    if (!visited.add(concept)) return;
    for (Concept prerequisite : prerequisites.getOrDefault(concept, List.of()))
      appendPrerequisites(prerequisite, prerequisites, visited, ordered);
    ordered.add(concept);
  }
}
