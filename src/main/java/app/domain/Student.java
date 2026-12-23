package app.domain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class Student extends User {
  private final List<Course> enrolledCourses = new ArrayList<>();
  private final Map<Course, ConceptMap> personalMaps = new HashMap<>();
  private final List<QuizAttempt> attempts = new ArrayList<>();

  public Student(long id, String name, String email) {
    super(id, name, email);
  }

  @Override
  public Role getRole() {
    return Role.STUDENT;
  }

  @Override
  public String describeResponsibilities() {
    return "Studies concepts and completes quizzes";
  }

  public List<Course> getEnrolledCourses() {
    return List.copyOf(enrolledCourses);
  }

  public List<QuizAttempt> getAttempts() {
    return List.copyOf(attempts);
  }

  public void enroll(Course course) {
    Checks.required(course, "Course");
    if (!enrolledCourses.contains(course)) {
      enrolledCourses.add(course);
      course.registerStudent(this);
    }
  }

  private void requireEnrollment(Course course) {
    if (!enrolledCourses.contains(course))
      throw new SecurityException("Enroll in the course first");
  }

  public ConceptMap getPersonalMap(Course course) {
    requireEnrollment(course);
    if (!personalMaps.containsKey(course)) personalMaps.put(course, course.copyMap());
    return personalMaps.get(course);
  }

  public boolean hasPersonalMap(Course course) {
    return personalMaps.containsKey(course);
  }

  boolean hasPersonalConcept(Course course, Concept concept) {
    return hasPersonalMap(course) && personalMaps.get(course).contains(concept);
  }

  public void restorePersonalMap(Course course, List<Concept> concepts, List<ConceptLink> links) {
    requireEnrollment(course);
    ConceptMap map = new ConceptMap();
    for (Concept concept : concepts) {
      if (!course.getConcepts().contains(concept))
        throw new IllegalArgumentException("Concept not in course");
      map.addConcept(concept);
    }
    for (ConceptLink link : links) map.addLink(link);
    personalMaps.put(course, map);
  }

  public void restoreAttempt(QuizAttempt attempt) {
    Checks.required(attempt, "Attempt");
    if (attempt.getStudent() != this || !enrolledCourses.contains(attempt.getQuiz().getCourse()))
      throw new SecurityException("Attempt does not belong to student");
    attempts.add(attempt);
  }

  public void resetPersonalMap(Course course) {
    requireEnrollment(course);
    personalMaps.put(course, course.copyMap());
  }

  public QuizAttempt submitQuiz(Quiz quiz, List<Integer> answers) {
    if (quiz == null
        || !enrolledCourses.contains(quiz.getCourse())
        || !quiz.getCourse().getQuizzes().contains(quiz))
      throw new SecurityException("Quiz is not active in an enrolled course");
    QuizAttempt attempt = new QuizAttempt(this, quiz, answers);
    attempts.add(attempt);
    return attempt;
  }
}
