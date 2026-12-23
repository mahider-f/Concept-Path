package app.domain;

public abstract class Assessment implements Gradable {
  private final String title;

  protected Assessment(String title) {
    this.title = Checks.text(title, "Assessment title");
  }

  public String getTitle() {
    return title;
  }
}
