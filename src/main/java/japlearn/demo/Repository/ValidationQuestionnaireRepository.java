package japlearn.demo.Repository;

import java.util.List;

import org.springframework.data.mongodb.repository.MongoRepository;

import japlearn.demo.Entity.ValidationQuestionnaire;

public interface ValidationQuestionnaireRepository extends MongoRepository<ValidationQuestionnaire, String> {
    List<ValidationQuestionnaire> findAllByOrderByUploadedAtDesc();
}
