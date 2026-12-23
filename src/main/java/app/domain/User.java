package app.domain;

public abstract class User {
  private final long id;
  private final String name;
  private final String email;

  protected User(long id, String name, String email) {
    this.id = Checks.id(id);
    this.name = Checks.text(name, "Name");
    this.email = Checks.text(email, "Email");
  }

  public long getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public String getEmail() {
    return email;
  }

  public abstract Role getRole();

  public abstract String describeResponsibilities();
}
