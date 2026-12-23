package app.domain;

import java.util.ArrayList;
import java.util.List;

public final class Course {
  private final Instructor instructor;
  private final String title;
  private final ConceptMap authoredMap = new ConceptMap();
  private final List<Quiz> quizzes = new ArrayList<>();
  private final List<Quiz> archivedQuizzes = new ArrayList<>();
  private final List<Student> students = new ArrayList<>();

  Course(Instructor instructor, String title) {
    this.instructor = Checks.required(instructor, "Instructor");
    this.title = Checks.text(title, "Course title");
  }

  public Instructor getInstructor() {
    return instructor;
  }

  public String getTitle() {
    return title;
  }

  public List<Concept> getConcepts() {
    return authoredMap.getConcepts();
  }

  public double[] getPosition(Concept concept) {
    return authoredMap.getPosition(concept);
  }

  void setPosition(Concept concept, double x, double y) {
    authoredMap.setPosition(concept, x, y);
  }

  public List<ConceptLink> getLinks() {
    return authoredMap.getLinks();
  }

  public List<Quiz> getQuizzes() {
    return List.copyOf(quizzes);
  }

  public List<Quiz> getArchivedQuizzes() {
    return List.copyOf(archivedQuizzes);
  }

  public List<Student> getStudents() {
    return List.copyOf(students);
  }

  public Concept findConcept(long id) {
    return authoredMap.findConcept(id);
  }

  public Concept findConcept(String title) {
    return authoredMap.findConcept(title);
  }

  void addConcept(Concept concept) {
    Checks.required(concept, "Concept").requireCourse(this);
    authoredMap.addConcept(concept);
    concept.attachTo(this);
  }

  void updateConcept(Concept concept, String title, String description) {
    authoredMap.updateConcept(concept, title, description);
  }

  void removeConcept(Concept concept) {
    for (Quiz q : quizzes)
      if (q.getConcept() == concept)
        throw new IllegalArgumentException("Archive its quizzes first");
    for (Quiz q : archivedQuizzes)
      if (q.getConcept() == concept)
        throw new IllegalArgumentException("Concept has archived assessment history");
    for (Student s : students)
      if (s.hasPersonalConcept(this, concept))
        throw new IllegalArgumentException("Concept is present in a personal map");
    authoredMap.removeConcept(concept);
  }

  void addLink(ConceptLink link) {
    authoredMap.addLink(link);
  }

  void replaceLink(ConceptLink oldLink, ConceptLink newLink) {
    authoredMap.replaceLink(oldLink, newLink);
  }

  void removeLink(ConceptLink link) {
    if (!authoredMap.removeLink(link)) throw new IllegalArgumentException("Relationship not found");
  }

  Quiz createQuiz(Concept concept, String title, List<Question> questions) {
    if (!authoredMap.contains(concept))
      throw new IllegalArgumentException("Concept is not in course");
    Quiz quiz = new MultipleChoiceQuiz(this, concept, title, questions);
    quizzes.add(quiz);
    return quiz;
  }

  void requireActiveQuiz(Quiz quiz) {
    if (!quizzes.contains(quiz))
      throw new IllegalArgumentException("Quiz is not active in this course");
  }

  void archiveQuiz(Quiz quiz) {
    requireActiveQuiz(quiz);
    quizzes.remove(quiz);
    archivedQuizzes.add(quiz);
  }

  void registerStudent(Student student) {
    if (!students.contains(student)) students.add(student);
  }

  ConceptMap copyMap() {
    return authoredMap.copy();
  }

  @Override
  public String toString() {
    return title;
  }
}
