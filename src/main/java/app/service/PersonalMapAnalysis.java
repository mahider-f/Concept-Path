package app.service;

import app.domain.Concept;
import app.domain.ConceptLink;
import java.util.*;

/** Compares prerequisite directions without treating extra student relationships as errors. */
public final class PersonalMapAnalysis {
  public enum Kind {
    MISSING_PREREQUISITE,
    REVERSED_PREREQUISITE,
    ADDITIONAL_PREREQUISITE
  }

  public record Finding(Kind kind, Concept source, Concept target) {}

  public record Result(List<Finding> findings) {
    public Result {
      findings = List.copyOf(findings);
    }

    public boolean aligned() {
      return findings.isEmpty();
    }
  }

  private record Direction(Concept source, Concept target) {}

  public Result compare(List<ConceptLink> instructorLinks, List<ConceptLink> personalLinks) {
    Set<Direction> authored = directions(instructorLinks);
    Set<Direction> personal = directions(personalLinks);
    Set<Direction> consumedReverse = new HashSet<>();
    List<Finding> findings = new ArrayList<>();

    for (Direction expected : authored) {
      if (personal.contains(expected)) continue;
      Direction reverse = new Direction(expected.target(), expected.source());
      if (personal.contains(reverse)) {
        consumedReverse.add(reverse);
        findings.add(
            new Finding(Kind.REVERSED_PREREQUISITE, expected.source(), expected.target()));
      } else {
        findings.add(
            new Finding(Kind.MISSING_PREREQUISITE, expected.source(), expected.target()));
      }
    }
    for (Direction extra : personal)
      if (!authored.contains(extra) && !consumedReverse.contains(extra))
        findings.add(
            new Finding(Kind.ADDITIONAL_PREREQUISITE, extra.source(), extra.target()));
    return new Result(findings);
  }

  private Set<Direction> directions(List<ConceptLink> links) {
    Set<Direction> result = new LinkedHashSet<>();
    for (ConceptLink link : links)
      if (link.prerequisite()) result.add(new Direction(link.source(), link.target()));
    return result;
  }
}
