package app.domain;

import java.util.ArrayList;
import java.util.List;

public final class ConceptMap {
  private final List<Concept> concepts = new ArrayList<>();
  private final List<ConceptLink> links = new ArrayList<>();
  private final java.util.Map<Concept, double[]> positions = new java.util.IdentityHashMap<>();

  ConceptMap() {}

  public List<Concept> getConcepts() {
    return List.copyOf(concepts);
  }

  public List<ConceptLink> getLinks() {
    return List.copyOf(links);
  }

  public double[] getPosition(Concept concept) {
    if (!contains(concept)) throw new IllegalArgumentException("Concept not in map");
    double[] p = positions.get(concept);
    return p == null ? null : p.clone();
  }

  public void setPosition(Concept concept, double x, double y) {
    if (!contains(concept)
        || !Double.isFinite(x)
        || !Double.isFinite(y)
        || x < 0
        || y < 0
        || x > 10000
        || y > 10000) throw new IllegalArgumentException("Invalid map position");
    positions.put(concept, new double[] {x, y});
  }

  boolean contains(Concept concept) {
    return concepts.contains(concept);
  }

  public Concept findConcept(long id) {
    for (Concept c : concepts) if (c.getId() == id) return c;
    throw new IllegalArgumentException("Concept ID not found: " + id);
  }

  public Concept findConcept(String title) {
    for (Concept c : concepts) if (c.getTitle().equalsIgnoreCase(title)) return c;
    throw new IllegalArgumentException("Concept title not found: " + title);
  }

  void addConcept(Concept concept) {
    Checks.required(concept, "Concept");
    for (Concept c : concepts) {
      if (c.getId() == concept.getId()) throw new IllegalArgumentException("Duplicate concept ID");
      if (c.getTitle().equalsIgnoreCase(concept.getTitle()))
        throw new IllegalArgumentException("Duplicate concept title");
    }
    concepts.add(concept);
  }

  void updateConcept(Concept concept, String title, String description) {
    if (!contains(concept)) throw new IllegalArgumentException("Concept not in map");
    String validTitle = Checks.text(title, "Concept title");
    for (Concept c : concepts)
      if (c != concept && c.getTitle().equalsIgnoreCase(validTitle))
        throw new IllegalArgumentException("Duplicate concept title");
    concept.update(validTitle, description);
  }

  void removeConcept(Concept concept) {
    if (!contains(concept)) throw new IllegalArgumentException("Concept not in map");
    for (ConceptLink link : links)
      if (link.source() == concept || link.target() == concept)
        throw new IllegalArgumentException("Remove its relationships first");
    concepts.remove(concept);
    positions.remove(concept);
  }

  public void addLink(ConceptLink link) {
    validateLink(link, null);
    links.add(link);
  }

  public void replaceLink(ConceptLink oldLink, ConceptLink newLink) {
    int index = links.indexOf(oldLink);
    if (index < 0) throw new IllegalArgumentException("Relationship not found");
    validateLink(newLink, oldLink);
    links.set(index, newLink);
  }

  private void validateLink(ConceptLink link, ConceptLink ignored) {
    Checks.required(link, "Link");
    if (!contains(link.source()) || !contains(link.target()))
      throw new IllegalArgumentException("Both concepts must belong to this map");
    for (ConceptLink existing : links) {
      if (existing == ignored) continue;
      if (existing.source() == link.source()
          && existing.target() == link.target()
          && existing.prerequisite() == link.prerequisite()
          && (link.prerequisite() || existing.phrase().equalsIgnoreCase(link.phrase())))
        throw new IllegalArgumentException("Duplicate relationship");
    }
    if (link.prerequisite() && reaches(link.target(), link.source(), ignored))
      throw new IllegalArgumentException("Prerequisite cycle detected");
  }

  private boolean reaches(Concept start, Concept goal, ConceptLink ignored) {

    List<Concept> visited = new ArrayList<>();
    List<Concept> pending = new ArrayList<>();
    pending.add(start);
    while (!pending.isEmpty()) {
      Concept current = pending.remove(pending.size() - 1);
      if (current == goal) return true;
      if (!visited.contains(current)) {
        visited.add(current);
        for (ConceptLink link : links)
          if (link != ignored && link.prerequisite() && link.source() == current)
            pending.add(link.target());
      }
    }
    return false;
  }

  public boolean removeLink(ConceptLink link) {
    return links.remove(link);
  }

  ConceptMap copy() {
    ConceptMap copy = new ConceptMap();

    copy.concepts.addAll(concepts);
    copy.links.addAll(links);
    for (Concept c : positions.keySet()) copy.positions.put(c, positions.get(c).clone());
    return copy;
  }
}
