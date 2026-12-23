package app.domain;

import java.util.ArrayList;
import java.util.List;

public final class Instructor extends User {
  private final List<Course> authoredCourses = new ArrayList<>();

  public Instructor(long id, String name, String email) {
    super(id, name, email);
  }

  @Override
  public Role getRole() {
    return Role.INSTRUCTOR;
  }

  @Override
  public String describeResponsibilities() {
    return "Creates learning materials and quizzes";
  }

  public List<Course> getAuthoredCourses() {
    return List.copyOf(authoredCourses);
  }

  public Course createCourse(String title) {
    Course course = new Course(this, title);
    for (Course existing : authoredCourses)
      if (existing.getTitle().equalsIgnoreCase(course.getTitle()))
        throw new IllegalArgumentException("Duplicate course title");
    authoredCourses.add(course);
    return course;
  }

  private void requireOwnership(Course course) {
    if (course == null || course.getInstructor() != this)
      throw new SecurityException("Only the course author may edit it");
  }

  public void addConcept(Course course, Concept concept) {
    requireOwnership(course);
    course.addConcept(concept);
  }

  public void updateConcept(Course course, Concept concept, String title, String description) {
    requireOwnership(course);
    course.updateConcept(concept, title, description);
  }

  public void removeConcept(Course course, Concept concept) {
    requireOwnership(course);
    course.removeConcept(concept);
  }

  public void setConceptPosition(Course course, Concept concept, double x, double y) {
    requireOwnership(course);
    course.setPosition(concept, x, y);
  }

  public void addLink(Course course, ConceptLink link) {
    requireOwnership(course);
    course.addLink(link);
  }

  public void replaceLink(Course course, ConceptLink oldLink, ConceptLink newLink) {
    requireOwnership(course);
    course.replaceLink(oldLink, newLink);
  }

  public void removeLink(Course course, ConceptLink link) {
    requireOwnership(course);
    course.removeLink(link);
  }

  public Quiz createQuiz(Course course, Concept concept, String title, List<Question> questions) {
    requireOwnership(course);
    return course.createQuiz(concept, title, questions);
  }

  public void addQuestion(Course course, Quiz quiz, Question question) {
    requireOwnership(course);
    course.requireActiveQuiz(quiz);
    quiz.addQuestion(question);
  }

  public void replaceQuestion(Course course, Quiz quiz, int index, Question question) {
    requireOwnership(course);
    course.requireActiveQuiz(quiz);
    quiz.replaceQuestion(index, question);
  }

  public void removeQuestion(Course course, Quiz quiz, int index) {
    requireOwnership(course);
    course.requireActiveQuiz(quiz);
    quiz.removeQuestion(index);
  }

  public void archiveQuiz(Course course, Quiz quiz) {
    requireOwnership(course);
    course.archiveQuiz(quiz);
  }
}
