package japlearn.demo.Controller;

import java.time.Instant;
import java.io.IOException;
import java.util.List;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.data.mongodb.gridfs.GridFsOperations;
import org.springframework.data.mongodb.gridfs.GridFsTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;

import com.mongodb.client.gridfs.model.GridFSFile;

import japlearn.demo.Entity.SituationalAttempt;
import japlearn.demo.Entity.SituationalQuestion;
import japlearn.demo.Entity.SituationalRun;
import japlearn.demo.Repository.SituationalAttemptRepository;
import japlearn.demo.Repository.SituationalQuestionRepository;
import japlearn.demo.Repository.SituationalRunRepository;
import japlearn.demo.Repository.ActivityTimingRepository;
import japlearn.demo.Entity.ActivityTiming;

@RestController
@RequestMapping("/api/situational")
public class SituationalQuestionController {
    private final SituationalQuestionRepository questions;
    private final SituationalAttemptRepository attempts;
    private final SituationalRunRepository runs;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ActivityTimingRepository timings;
    @org.springframework.beans.factory.annotation.Autowired
    private japlearn.demo.Service.StudentAuthorizationService studentAuth;
    private final GridFsTemplate gridFsTemplate;
    private final GridFsOperations gridFsOperations;

    public SituationalQuestionController(SituationalQuestionRepository questions,
            SituationalAttemptRepository attempts,
            SituationalRunRepository runs,
            GridFsTemplate gridFsTemplate,
            GridFsOperations gridFsOperations) {
        this.questions = questions;
        this.attempts = attempts;
        this.runs = runs;
        this.gridFsTemplate = gridFsTemplate;
        this.gridFsOperations = gridFsOperations;
    }

    @PostMapping(value = "/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, String>> uploadMedia(@RequestPart("file") MultipartFile file)
            throws IOException {
        if (file.getSize() > 15_000_000) return ResponseEntity.status(413).build();
        // Real type from the file's bytes (not the claimed type): only images and audio are stored.
        byte[] bytes = file.getBytes();
        java.util.Set<String> allowed = new java.util.HashSet<>(japlearn.demo.Service.FileSafety.IMAGES);
        allowed.addAll(japlearn.demo.Service.FileSafety.AUDIO);
        String contentType = japlearn.demo.Service.FileSafety.requireType(bytes, allowed, "media");
        Object id = gridFsTemplate.store(new java.io.ByteArrayInputStream(bytes),
                japlearn.demo.Service.FileSafety.safeName(file.getOriginalFilename(), "media"), contentType);
        return ResponseEntity.ok(Map.of(
                "url", "/api/situational/media/" + id,
                "contentType", contentType));
    }

    @GetMapping("/media/{id}")
    public ResponseEntity<byte[]> getMedia(@PathVariable String id) throws IOException {
        GridFSFile file = gridFsTemplate.findOne(Query.query(Criteria.where("_id").is(id)));
        if (file == null) return ResponseEntity.notFound().build();
        var resource = gridFsOperations.getResource(file);
        String contentType = resource.getContentType() == null
                ? MediaType.APPLICATION_OCTET_STREAM_VALUE
                : resource.getContentType();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType))
                .cacheControl(CacheControl.noCache())
                .body(resource.getInputStream().readAllBytes());
    }

    @GetMapping("/questions")
    public List<SituationalQuestion> getQuestions(
            @RequestParam(defaultValue = "RECOGNITION") String gameType,
            @RequestParam(defaultValue = "true") boolean activeOnly) {
        return activeOnly
                ? questions.findByGameTypeIgnoreCaseAndActiveTrueOrderByOrderAsc(gameType)
                : questions.findByGameTypeIgnoreCaseOrderByOrderAsc(gameType);
    }

    @PostMapping("/questions")
    public SituationalQuestion create(@RequestBody SituationalQuestion question) {
        question.setId(null);
        return questions.save(question);
    }

    @PutMapping("/questions/{id}")
    public ResponseEntity<SituationalQuestion> update(@PathVariable String id,
            @RequestBody SituationalQuestion question) {
        if (!questions.existsById(id)) return ResponseEntity.notFound().build();
        question.setId(id);
        return ResponseEntity.ok(questions.save(question));
    }

    @DeleteMapping("/questions/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        if (!questions.existsById(id)) return ResponseEntity.notFound().build();
        questions.deleteById(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/attempts")
    public synchronized ResponseEntity<SituationalAttempt> saveAttempt(@RequestBody SituationalAttempt attempt) {
        if (attempt.getEmail() == null || attempt.getEmail().isBlank()
                || attempt.getGameType() == null || attempt.getGameType().isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        String keepId = null;
        if (attempt.getClientAttemptId() != null && !attempt.getClientAttemptId().isBlank()) {
            var existing = attempts.findByEmailIgnoreCaseAndClientAttemptId(attempt.getEmail(), attempt.getClientAttemptId());
            // A finished run is immutable; an unfinished one (Politeness leave/resume) is updated in place.
            if (existing.isPresent() && existing.get().isCompleted()) return ResponseEntity.ok(existing.get());
            if (existing.isPresent()) keepId = existing.get().getId();
        }
        attempt.setId(keepId);
        attempt.setCompletedAt(Instant.now());
        attempt.setWrongAnswers(Math.max(0, attempt.getTotalQuestions() - attempt.getCorrectAnswers()));
        attempt.setAccuracy(attempt.getTotalQuestions() == 0 ? 0
                : Math.round((attempt.getCorrectAnswers() * 10000.0) / attempt.getTotalQuestions()) / 100.0);
        normalizeRecognitionScore(attempt);
        if ("EXPRESSION_MATCH".equalsIgnoreCase(attempt.getGameType())) {
            try { japlearn.demo.Service.ExpressionMatchEvidence.normalize(attempt); }
            catch (IllegalArgumentException invalid) { return ResponseEntity.badRequest().build(); }
        }
        return ResponseEntity.ok(attempts.save(attempt));
    }

    @GetMapping("/attempts")
    public List<SituationalAttempt> getAttempts(
            @RequestParam(required = false) String email,
            @RequestParam(required = false) String gameType) {
        // Never list every learner's attempts (that exposed all student emails).
        if (email == null || email.isBlank()) return List.of();
        List<SituationalAttempt> result = attempts.findByEmailIgnoreCaseOrderByCompletedAtDesc(email);
        return (gameType == null || gameType.isBlank() ? result : result.stream()
                .filter(item -> gameType.equalsIgnoreCase(item.getGameType())).toList()).stream()
                .map(this::normalizeRecognitionScore)
                .toList();
    }

    @GetMapping("/best")
    public ResponseEntity<SituationalAttempt> getBest(@RequestParam String email,
            @RequestParam(defaultValue = "RECOGNITION") String gameType) {
        return attempts.findByEmailIgnoreCaseOrderByCompletedAtDesc(email).stream()
                .filter(item -> gameType.equalsIgnoreCase(item.getGameType()))
                .map(this::normalizeRecognitionScore)
                .max(Comparator.comparingInt(SituationalAttempt::getScore))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    private SituationalAttempt normalizeRecognitionScore(SituationalAttempt attempt) {
        if ("RECOGNITION".equalsIgnoreCase(attempt.getGameType())) {
            attempt.setScore(attempt.getCorrectAnswers() * 10);
            attempt.setMaxScore(attempt.getTotalQuestions() * 10);
        } else if (attempt.getMaxScore() <= 0 && attempt.getTotalQuestions() > 0) {
            attempt.setMaxScore(attempt.getTotalQuestions() * 10);
        }
        return attempt;
    }

    @GetMapping("/runs/current")
    public ResponseEntity<SituationalRun> getCurrentRun(
            @RequestParam String email,
            @RequestParam(defaultValue = "RECOGNITION") String gameType) {
        return runs.findByEmailIgnoreCaseAndGameTypeIgnoreCase(email, gameType)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/runs/current")
    public ResponseEntity<SituationalRun> saveCurrentRun(@RequestBody SituationalRun run) {
        if (run.getEmail() == null || run.getEmail().isBlank()
                || run.getGameType() == null || run.getGameType().isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        var existingRun = runs.findByEmailIgnoreCaseAndGameTypeIgnoreCase(run.getEmail(), run.getGameType());
        existingRun.ifPresent(existing -> run.setId(existing.getId()));
        // Start time for completion times only: kept while the run moves forward, reset when it starts over.
        Instant now = Instant.now();
        run.setStartedAt(existingRun
                .filter(existing -> existing.getStartedAt() != null && run.getQuestionIndex() >= existing.getQuestionIndex())
                .map(SituationalRun::getStartedAt).orElse(now));
        run.setUpdatedAt(now);
        return ResponseEntity.ok(runs.save(run));
    }

    @DeleteMapping("/runs/current")
    public ResponseEntity<Void> clearCurrentRun(
            @RequestParam String email,
            @RequestParam(defaultValue = "RECOGNITION") String gameType,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Student-Token", required = false) String token) {
        studentAuth.requireOwnStudent(email, token);
        recordTiming(email, gameType);
        runs.deleteByEmailIgnoreCaseAndGameTypeIgnoreCase(email, gameType);
        return ResponseEntity.noContent().build();
    }

    /** Saves the run's start and end time before it is cleared. Never blocks or changes the clear itself. */
    private void recordTiming(String email, String gameType) {
        if (timings == null || email == null || gameType == null) return;
        try {
            String g = gameType.trim().toUpperCase(java.util.Locale.ROOT);
            String activity = g.equals("RECOGNITION") ? "RECOGNITION" : g.startsWith("EXPRESSION_MATCH") ? "EXPRESSION_MATCH" : null;
            if (activity == null) return;
            runs.findByEmailIgnoreCaseAndGameTypeIgnoreCase(email, gameType)
                    .filter(run -> run.getStartedAt() != null)
                    .ifPresent(run -> timings.save(new ActivityTiming(email.trim().toLowerCase(java.util.Locale.ROOT), activity, run.getStartedAt(), Instant.now())));
        } catch (RuntimeException ignored) {
            // Timing is optional evaluation data; the learner's run is cleared either way.
        }
    }

    @GetMapping("/expression-match/progress")
    public Map<String, Object> expressionMatchProgress(@RequestParam String email) {
        List<SituationalAttempt> records = attempts.findByEmailIgnoreCaseOrderByCompletedAtDesc(email).stream()
                .filter(item -> "EXPRESSION_MATCH".equalsIgnoreCase(item.getGameType())).toList();
        List<String> completedSets = records.stream().filter(SituationalAttempt::isCompleted)
                .map(item -> item.getLevel() + "-" + item.getSetNumber()).distinct().toList();
        int highestCompletedLevel = 0;
        int[] requiredSets = {0, 1, 1, 1};
        for (int level = 1; level <= 3; level++) {
            final int currentLevel = level;
            long cleared = completedSets.stream().filter(key -> key.startsWith(currentLevel + "-")).count();
            if (cleared < requiredSets[level]) break;
            highestCompletedLevel = level;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("unlockedLevel", Math.min(3, Math.max(1, highestCompletedLevel + 1)));
        result.put("highestCompletedLevel", highestCompletedLevel);
        result.put("completedSets", completedSets);
        result.put("bestScore", records.stream().mapToInt(SituationalAttempt::getScore).max().orElse(0));
        result.put("bestAccuracy", round(records.stream().mapToDouble(SituationalAttempt::getAccuracy).max().orElse(0)));
        result.put("averageAccuracy", round(records.stream().mapToDouble(SituationalAttempt::getAccuracy).average().orElse(0)));
        result.put("attempts", records.size());
        result.put("expressionBreakdown", japlearn.demo.Service.ExpressionMatchEvidence.breakdown(records));
        return result;
    }

    private int round(double value) {
        return (int) Math.round(value);
    }
}
