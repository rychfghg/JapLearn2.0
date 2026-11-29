package japlearn.demo.Repository;

import org.springframework.data.mongodb.repository.MongoRepository;

import japlearn.demo.Entity.ActivityTiming;

public interface ActivityTimingRepository extends MongoRepository<ActivityTiming, String> {
}
