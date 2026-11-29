package japlearn.demo.Entity;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Start and end time of one finished run, written just before the app clears its in-progress record
 * (Ahiru Rescue, Expression Match, Dialogue Relay). Used only by the SMART Goals completion-time table.
 */
@Document(collection = "activity_timings")
public class ActivityTiming {
    @Id private String id;
    private String email;
    /** RECOGNITION, EXPRESSION_MATCH or DIALOGUE_RELAY. */
    private String activity;
    private Instant startedAt;
    private Instant finishedAt;

    public ActivityTiming() {}

    public ActivityTiming(String email, String activity, Instant startedAt, Instant finishedAt) {
        this.email = email;
        this.activity = activity;
        this.startedAt = startedAt;
        this.finishedAt = finishedAt;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getActivity() { return activity; }
    public void setActivity(String activity) { this.activity = activity; }
    public Instant getStartedAt() { return startedAt; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }
    public Instant getFinishedAt() { return finishedAt; }
    public void setFinishedAt(Instant finishedAt) { this.finishedAt = finishedAt; }
}
