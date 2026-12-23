package app.domain;

public final class Concept {
  private final long id;
  private String title;
  private String description;
  private Course owner;

  public Concept(long id, String title) {
    this(id, title, "No description available");
  }

  public Concept(long id, String title, String description) {
    this.id = Checks.id(id);
    update(title, description);
  }

  void requireCourse(Course course) {
    if (owner != null && owner != course)
      throw new IllegalArgumentException("Concept already belongs to another course");
  }

  void attachTo(Course course) {
    owner = course;
  }

  void update(String title, String description) {
    String validTitle = Checks.text(title, "Concept title");
    String validDescription = Checks.text(description, "Description");
    this.title = validTitle;
    this.description = validDescription;
  }

  public long getId() {
    return id;
  }

  public String getTitle() {
    return title;
  }

  public String getDescription() {
    return description;
  }

  @Override
  public String toString() {
    return title;
  }
}
