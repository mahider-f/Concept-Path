package app.recommendation;

import app.domain.*;

@FunctionalInterface
public interface RecommendationStrategy {
  Recommendation recommend(Student learner, Course course);
}
