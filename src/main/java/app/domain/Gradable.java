package app.domain;

import java.util.List;

public interface Gradable {
  Score grade(List<Integer> answers);
}
