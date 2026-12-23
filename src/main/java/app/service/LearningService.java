package app.service;

import app.domain.*;
import app.recommendation.*;
import java.util.*;

public final class LearningService {
  private final RecommendationStrategy strategy;
  private final MasteryService mastery = new MasteryService();

  public LearningService() {
    this(new RuleBasedStrategy());
  }

  public LearningService(RecommendationStrategy strategy) {
    this.strategy = Objects.requireNonNull(strategy);
  }

  public Recommendation recommend(Student s, Course c) {
    if (!s.getEnrolledCourses().contains(c))
      throw new SecurityException("Enroll in this course first");
    return strategy.recommend(s, c);
  }

  public Map<Concept, MasteryRecord> progress(Student s, Course c) {
    return mastery.progress(s, c);
  }

  public List<MasteryService.Summary> summary(Instructor t, Course c) {
    return mastery.summary(t, c);
  }
}
