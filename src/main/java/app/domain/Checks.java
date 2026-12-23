package app.domain;

import java.util.Objects;

final class Checks {
  private Checks() {}

  static String text(String value, String field) {
    if (value == null || value.isBlank())
      throw new IllegalArgumentException(field + " cannot be blank");
    return value.trim();
  }

  static long id(long id) {
    if (id <= 0) throw new IllegalArgumentException("ID must be positive");
    return id;
  }

  static <T> T required(T value, String name) {
    return Objects.requireNonNull(value, name);
  }
}
