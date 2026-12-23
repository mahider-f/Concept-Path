package app.recommendation;

import static app.recommendation.Recommendation.Kind.*;

import app.domain.*;
import app.service.MasteryService;
import java.util.*;
import java.util.stream.Collectors;

public final class RuleBasedStrategy implements RecommendationStrategy {
  private final MasteryService service = new MasteryService();

  @Override
  public Recommendation recommend(Student learner, Course course) {
    var scores = service.progress(learner, course);
    if (scores.isEmpty()) return Recommendation.none("This course has no concepts yet.");
    Map<Concept, List<Concept>> parents = new LinkedHashMap<>();
    for (Concept c : scores.keySet()) parents.put(c, new ArrayList<>());
    for (ConceptLink edge : course.getLinks()) {
      if (!edge.prerequisite()) continue;
      if (!parents.containsKey(edge.source()) || !parents.containsKey(edge.target()))
        return Recommendation.none("Ask the instructor to check the course links.");
      parents.get(edge.target()).add(edge.source());
    }
    Map<Concept, Quiz> active = new LinkedHashMap<>();
    for (Quiz q : course.getQuizzes())
      if (!q.getQuestions().isEmpty()) active.putIfAbsent(q.getConcept(), q);
    if (active.isEmpty())
      return Recommendation.none(
          "No quiz available. The instructor can add a quiz to this course.");

    Comparator<Concept> rank =
        Comparator.comparingDouble((Concept c) -> scores.get(c).mastery().orElse(-1))
            .thenComparing(
                c -> scores.get(c).latest(), Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparingLong(Concept::getId);
    List<Concept> ready =
        active.keySet().stream()
            .filter(c -> parents.get(c).stream().allMatch(p -> scores.get(p).mastered()))
            .sorted(rank)
            .toList();

    QuizAttempt last = null;
    for (QuizAttempt a : learner.getAttempts())
      if (a.getQuiz().getCourse() == course
          && (last == null || !a.getSubmittedAt().isBefore(last.getSubmittedAt()))) last = a;
    if (last != null) {
      Concept focus = last.getQuiz().getConcept();

      if (active.get(focus) == last.getQuiz())
        for (Quiz q : course.getQuizzes()) {
          if (q.getConcept() == focus && q != last.getQuiz() && !q.getQuestions().isEmpty()) {
            active.put(focus, q);
            break;
          }
        }
      if (active.containsKey(focus) && !scores.get(focus).mastered()) {
        if (ready.contains(focus)) return practice(active.get(focus), scores, parents.get(focus));
        Recommendation prerequisite = unmet(focus, parents, scores, ready, active);
        if (prerequisite != null) return prerequisite;
      }

      if (scores.get(focus).mastered())
        for (Concept c : ready)
          if (scores.get(c).attempts() > 0
              && !scores.get(c).mastered()
              && parents.get(c).contains(focus))
            return practice(active.get(c), scores, parents.get(c));
    }

    for (Concept target : active.keySet().stream().sorted(rank).toList()) {
      if (scores.get(target).mastered() || ready.contains(target)) continue;
      Recommendation prerequisite = unmet(target, parents, scores, ready, active);
      if (prerequisite != null) return prerequisite;
    }
    for (Concept c : ready)
      if (!scores.get(c).mastered()) return practice(active.get(c), scores, parents.get(c));
    if (scores.values().stream().anyMatch(r -> !r.mastered())) {
      for (Concept c : scores.keySet())
        if (!scores.get(c).mastered() && !active.containsKey(c))
          return Recommendation.none(
              "No eligible practice quiz. "
                  + c
                  + " has no active quiz. Ask your instructor to add one.");
      return Recommendation.none(
          "No eligible concept. Ask the instructor to check the prerequisite links.");
    }
    if (ready.isEmpty()) return Recommendation.none("No eligible concept.");
    Concept c = ready.get(0);
    return new Recommendation(
        REVISION,
        Optional.of(active.get(c)),
        "All concepts meet the 70% target. For optional revision, "
            + c
            + " has "
            + scores.get(c).evidence()
            + ".");
  }

  private Recommendation practice(
      Quiz quiz, Map<Concept, MasteryRecord> scores, List<Concept> prerequisites) {
    MasteryRecord record = scores.get(quiz.getConcept());
    String why =
        prerequisites.isEmpty()
            ? "You can start here without a prerequisite."
            : "You reached the 70% target for "
                + prerequisites.stream()
                    .map(
                        p ->
                            p.getTitle()
                                + String.format(
                                    Locale.ROOT,
                                    " (%.1f%%)",
                                    scores.get(p).mastery().orElseThrow() * 100))
                    .collect(Collectors.joining(", "))
                + ".";
    String evidence =
        record.attempts() == 0
            ? "Try your first quiz on this topic."
            : "You scored " + record.evidence() + ", below the 70% target.";
    return new Recommendation(
        record.attempts() == 0 ? FIRST : REVIEW, Optional.of(quiz), evidence + " " + why);
  }

  private Recommendation unmet(
      Concept target,
      Map<Concept, List<Concept>> parents,
      Map<Concept, MasteryRecord> scores,
      List<Concept> ready,
      Map<Concept, Quiz> active) {

    Set<Concept> missing = new HashSet<>();
    Deque<Concept> queue = new ArrayDeque<>(parents.get(target));
    while (!queue.isEmpty()) {
      Concept c = queue.removeFirst();
      if (!scores.get(c).mastered() && missing.add(c)) queue.addAll(parents.get(c));
    }
    for (Concept c : ready)
      if (missing.contains(c)) {
        MasteryRecord r = scores.get(c);
        String evidence =
            r.attempts() == 0
                ? "You have not practiced " + c + " yet."
                : "Your result for " + c + " was " + r.evidence() + ", below the 70% target.";
        return new Recommendation(
            PREREQUISITE,
            Optional.of(active.get(c)),
            "Study " + c + " before " + target + ". " + evidence);
      }
    return null;
  }
}
