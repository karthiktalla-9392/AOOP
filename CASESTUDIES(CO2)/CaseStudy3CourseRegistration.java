import java.util.*;

/**
 * Case Study 3: University Course Registration System
 * Interfaces, Abstract Classes, Sealed Classes and Interface Segregation Principle.
 * Aligned with Case_Study_3.pdf.
 *
 * Compile: javac CaseStudy3CourseRegistration.java
 * Run:     java CaseStudy3CourseRegistration
 */
public class CaseStudy3CourseRegistration {
    record Student(String id, Set<String> completedCourses, Map<String, Double> scores) {
        Student {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("Student ID required");
            completedCourses = Set.copyOf(completedCourses);
            scores = Map.copyOf(scores);
        }
    }

    interface Registerable {
        void register(Student student);
    }

    interface Assessable {
        double calculateGrade(Student student);
    }

    interface PrerequisiteCheckable {
        boolean prerequisitesMet(Student student);
    }

    abstract static class AbstractCourse {
        private final String code;
        private final String title;
        private final int credits;

        AbstractCourse(String code, String title, int credits) {
            if (code == null || code.isBlank() || title == null || title.isBlank() || credits <= 0)
                throw new IllegalArgumentException("Course code, title and positive credits are required");
            this.code = code;
            this.title = title;
            this.credits = credits;
        }

        String code() { return code; }
        String title() { return title; }
        int credits() { return credits; }

        protected double scoreOf(Student student) {
            Double score = student.scores().get(code);
            if (score == null) throw new IllegalArgumentException("No assessment score for " + code);
            if (score < 0 || score > 100) throw new IllegalArgumentException("Score must be between 0 and 100");
            return score;
        }

        @Override public String toString() {
            return code + " - " + title + " (" + credits + " credits)";
        }
    }

    /** Only the four documented course categories may directly extend Course. */
    sealed abstract static class Course extends AbstractCourse
            permits RegularCourse, LabCourse, ElectiveCourse, ResearchCourse {
        Course(String code, String title, int credits) { super(code, title, credits); }
    }

    static final class RegularCourse extends Course implements Registerable, Assessable {
        RegularCourse(String code, String title, int credits) { super(code, title, credits); }
        public void register(Student student) {
            Objects.requireNonNull(student);
            System.out.println(student.id() + " registered in regular course " + code());
        }
        public double calculateGrade(Student student) { return scoreOf(student); }
    }

    static final class LabCourse extends Course implements Registerable, Assessable {
        LabCourse(String code, String title, int credits) { super(code, title, credits); }
        public void register(Student student) {
            Objects.requireNonNull(student);
            System.out.println(student.id() + " registered in lab course " + code());
        }
        public double calculateGrade(Student student) { return scoreOf(student); }
    }

    static final class ElectiveCourse extends Course
            implements Registerable, Assessable, PrerequisiteCheckable {
        private final String prerequisite;
        ElectiveCourse(String code, String title, int credits, String prerequisite) {
            super(code, title, credits);
            if (prerequisite == null || prerequisite.isBlank())
                throw new IllegalArgumentException("Elective prerequisite required");
            this.prerequisite = prerequisite;
        }
        public boolean prerequisitesMet(Student student) {
            return student.completedCourses().contains(prerequisite);
        }
        public void register(Student student) {
            if (!prerequisitesMet(student))
                throw new IllegalStateException("Prerequisite not completed: " + prerequisite);
            System.out.println(student.id() + " registered in elective course " + code());
        }
        public double calculateGrade(Student student) { return scoreOf(student); }
    }

    static final class ResearchCourse extends Course
            implements Registerable, PrerequisiteCheckable {
        ResearchCourse(String code, String title, int credits) { super(code, title, credits); }
        public boolean prerequisitesMet(Student student) {
            return student.completedCourses().contains("RES-INTRO");
        }
        public void register(Student student) {
            if (!prerequisitesMet(student))
                throw new IllegalStateException("Research introduction prerequisite is required");
            System.out.println(student.id() + " registered in research course " + code());
        }
    }

    static void registerStudent(Registerable course, Student student) {
        course.register(student);
    }

    public static void main(String[] args) {
        Student student = new Student("STU-101",
                Set.of("JAVA-101", "RES-INTRO"),
                Map.of("CS101", 88.0, "CS102L", 92.0, "CS201", 84.0));

        Course regular = new RegularCourse("CS101", "Programming Fundamentals", 3);
        Course lab = new LabCourse("CS102L", "Programming Lab", 1);
        Course elective = new ElectiveCourse("CS201", "Advanced Programming", 3, "JAVA-101");
        Course research = new ResearchCourse("CS301", "Research Project", 4);

        registerStudent((Registerable) regular, student);
        registerStudent((Registerable) lab, student);
        registerStudent((Registerable) elective, student);
        registerStudent((Registerable) research, student);

        System.out.println("Regular course grade: " + ((Assessable) regular).calculateGrade(student));
        System.out.println("Lab course grade: " + ((Assessable) lab).calculateGrade(student));
        System.out.println("Elective course grade: " + ((Assessable) elective).calculateGrade(student));
        System.out.println("Research course requires assessment interface? "
                + (research instanceof Assessable));

        // Role interfaces demonstrate ISP: ResearchCourse does not implement Assessable
        // because the documented research role does not require that capability.
    }
}
