package japlearn.demo.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;

import japlearn.demo.Entity.User;
import japlearn.demo.Entity.ValidationQuestionnaire;
import japlearn.demo.Repository.UserRepository;
import japlearn.demo.Repository.ValidationQuestionnaireRepository;

class ValidationQuestionnaireRoleTest {

    @Test
    void instructorAnswerIsReadAsTeacherAndMatchedByPortalEmail() {
        ValidationQuestionnaireRepository repo = mock(ValidationQuestionnaireRepository.class);
        when(repo.save(any())).thenAnswer(i -> i.getArgument(0));
        UserRepository users = mock(UserRepository.class);
        when(users.findByRoleIgnoreCase("student")).thenReturn(List.of(new User("s1", "Ana", "Cruz", "ana@gmail.com", "x", "student")));
        when(users.findByRoleIgnoreCase("teacher")).thenReturn(List.of(new User("t1", "Jo", "Tan", "teacher@gmail.com", "x", "teacher")));
        String csv = "Timestamp,What is your role?,Email address used in your JapLearn 2.0 account,Usability [US1. Easy.],Email address used in the JapLearn 2.0 Teacher Portal,Usability [US1. Portal easy.]\n"
                + "11/13/2026 20:49,Student,ana@gmail.com,Agree,,\n"
                + "11/30/2026 16:19,Nihongo / Japanese Instructor,,,teacher@gmail.com,Agree\n";

        ValidationQuestionnaire q = new ValidationQuestionnaireService(repo, users)
                .upload(new ValidationQuestionnaireService.UploadRequest("responses.csv", csv), "admin");

        assertThat(q.getRows()).extracting(ValidationQuestionnaire.Row::getRole).containsExactly("STUDENT", "TEACHER");
        assertThat(q.getRows()).extracting(ValidationQuestionnaire.Row::getStatus).containsExactly("MATCHED", "MATCHED");
        assertThat(q.getMatchedRows()).isEqualTo(2);
    }

    @Test
    void roleWording() {
        assertThat(ValidationQuestionnaireService.isTeacherRole("Nihongo / Japanese Instructor")).isTrue();
        assertThat(ValidationQuestionnaireService.isTeacherRole("Teacher")).isTrue();
        assertThat(ValidationQuestionnaireService.isTeacherRole("Student")).isFalse();
    }
}
