package app.domain;

public final class ConceptLink {
  private final Concept source;
  private final Concept target;
  private final String phrase;
  private final boolean prerequisite;

  public ConceptLink(Concept source, Concept target, String phrase, boolean prerequisite) {
    this.source = Checks.required(source, "Source concept");
    this.target = Checks.required(target, "Target concept");
    this.phrase = Checks.text(phrase, "Link phrase");
    if (prerequisite && source == target)
      throw new IllegalArgumentException("A concept cannot be its own prerequisite");
    this.prerequisite = prerequisite;
  }

  public Concept source() {
    return source;
  }

  public Concept target() {
    return target;
  }

  public String phrase() {
    return phrase;
  }

  public boolean prerequisite() {
    return prerequisite;
  }

  @Override
  public String toString() {
    return source + " " + phrase + " " + target + (prerequisite ? " (prerequisite)" : "");
  }
}
