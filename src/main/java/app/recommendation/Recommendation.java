package app.recommendation;

import app.domain.*;
import java.util.Optional;

public record Recommendation(Kind kind, Optional<Quiz> quiz, String reason) {
  public enum Kind {
    PREREQUISITE("Review a prerequisite"),
    FIRST("First practice"),
    REVIEW("Review"),
    REVISION("Optional revision"),
    NONE("No suggestion");
    public final String label;

    Kind(String label) {
      this.label = label;
    }
  }

  public static Recommendation none(String reason) {
    return new Recommendation(Kind.NONE, Optional.empty(), reason);
  }

  public String title() {
    return quiz.map(q -> q.getConcept().getTitle()).orElse(kind.label);
  }
}
