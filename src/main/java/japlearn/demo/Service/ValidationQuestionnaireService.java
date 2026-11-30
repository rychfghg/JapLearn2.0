package japlearn.demo.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import japlearn.demo.Entity.User;
import japlearn.demo.Entity.ValidationQuestionnaire;
import japlearn.demo.Repository.UserRepository;
import japlearn.demo.Repository.ValidationQuestionnaireRepository;

/**
 * Stores the Final Validation Questionnaire (Google Forms CSV) so the SMART Goals page can score it.
 * Scoring (means, SUS, satisfaction, comments) is done by the portal from the stored answers; this service only
 * validates the file, removes name and email columns, matches respondents to accounts by email, and flags repeats.
 */
@Service
public class ValidationQuestionnaireService {

    private static final int MAX_CHARS = 1_500_000;
    private static final int MAX_ROWS = 5_000;
    private static final int MAX_COLUMNS = 300;
    private static final Pattern IDENTIFYING = Pattern.compile("(?i)e-?mail|full\\s*name");
    private static final Pattern EMAIL = Pattern.compile("(?i)e-?mail");

    private final ValidationQuestionnaireRepository repo;
    private final UserRepository users;

    public ValidationQuestionnaireService(ValidationQuestionnaireRepository repo, UserRepository users) {
        this.repo = repo;
        this.users = users;
    }

    public record UploadRequest(String fileName, String csv) {}

    public ValidationQuestionnaire upload(UploadRequest request, String uploadedBy) {
        if (request == null || request.csv() == null || request.csv().isBlank()) throw bad("The CSV file is empty.");
        String fileName = request.fileName() == null ? "" : request.fileName().trim();
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".csv")) throw bad("Please upload the .csv file exported from Google Forms.");
        if (request.csv().length() > MAX_CHARS) throw bad("The CSV file is too large (limit about 1.5 MB).");
        if (request.csv().indexOf('\0') >= 0) throw bad("This does not look like a text CSV file.");

        List<List<String>> table = SmartSurveyService.parse(request.csv());
        if (table.size() < 2) throw bad("The CSV needs a header row and at least one response.");
        if (table.size() - 1 > MAX_ROWS) throw bad("The CSV has more than " + MAX_ROWS + " responses.");
        List<String> header = table.get(0);
        if (header.size() > MAX_COLUMNS) throw bad("The CSV has too many columns.");

        int roleCol = -1;
        List<Integer> emailCols = new ArrayList<>();
        List<Integer> keep = new ArrayList<>();
        for (int c = 0; c < header.size(); c++) {
            String h = header.get(c);
            if (roleCol < 0 && h.toLowerCase(Locale.ROOT).contains("your role")) roleCol = c;
            if (EMAIL.matcher(h).find()) emailCols.add(c);
            if (!IDENTIFYING.matcher(h).find()) keep.add(c);
        }
        if (roleCol < 0) throw bad("This CSV has no \"What is your role?\" column. Upload the Final Validation Questionnaire export.");

        Map<String, String> studentByEmail = new HashMap<>();
        for (User u : users.findByRoleIgnoreCase("student"))
            if (u.getId() != null && u.getEmail() != null) studentByEmail.put(u.getEmail().trim().toLowerCase(Locale.ROOT), u.getId());
        Set<String> teacherEmails = new HashSet<>();
        for (User u : users.findByRoleIgnoreCase("teacher"))
            if (u.getEmail() != null) teacherEmails.add(u.getEmail().trim().toLowerCase(Locale.ROOT));

        ValidationQuestionnaire q = new ValidationQuestionnaire();
        q.setFileName(SmartSurveyService.clean(fileName, 120));
        q.setSha256(SmartSurveyService.sha256(request.csv()));
        q.setUploadedBy(uploadedBy);
        for (Integer c : keep) q.getHeaders().add(SmartSurveyService.clean(header.get(c), 400));

        Set<String> seen = new HashSet<>();
        int total = 0, matched = 0, unmatched = 0, duplicate = 0, noId = 0;
        for (int r = 1; r < table.size(); r++) {
            List<String> line = table.get(r);
            if (line.stream().allMatch(String::isBlank)) continue;
            total++;
            ValidationQuestionnaire.Row row = new ValidationQuestionnaire.Row();
            row.setRowNumber(r + 1);
            String role = SmartSurveyService.cell(line, roleCol).trim();
            row.setRole(isTeacherRole(role) ? "TEACHER" : "STUDENT");
            for (Integer c : keep) row.getAnswers().add(SmartSurveyService.clean(SmartSurveyService.cell(line, c), 3000));

            String raw = null;
            for (Integer c : emailCols) { String v = SmartSurveyService.cell(line, c); if (!v.isBlank()) { raw = v; break; } }
            String status;
            if (raw == null) { status = "NO_IDENTIFIER"; noId++; }
            else {
                String email;
                try { email = EmailInput.normalize(raw); } catch (RuntimeException e) { email = null; }
                String key = email != null ? email : "raw:" + raw.trim().toLowerCase(Locale.ROOT);
                if (!seen.add(row.getRole() + "|" + key)) { status = "DUPLICATE"; duplicate++; }
                else if (email != null && row.getRole().equals("STUDENT") && studentByEmail.containsKey(email)) {
                    status = "MATCHED"; matched++; row.setStudentId(studentByEmail.get(email));
                } else if (email != null && row.getRole().equals("TEACHER") && teacherEmails.contains(email)) { status = "MATCHED"; matched++; }
                else { status = "UNMATCHED"; unmatched++; }
            }
            row.setStatus(status);
            // Repeat submissions from the same email are flagged; only the first one counts.
            row.setCounted(!status.equals("DUPLICATE"));
            q.getRows().add(row);
        }
        if (total == 0) throw bad("The CSV has no responses.");
        q.setTotalRows(total);
        q.setMatchedRows(matched);
        q.setUnmatchedRows(unmatched);
        q.setDuplicateRows(duplicate);
        q.setNoIdentifierRows(noId);
        return repo.save(q);
    }

    /** Uploads without their rows, newest first. */
    public List<Map<String, Object>> list() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (ValidationQuestionnaire q : repo.findAllByOrderByUploadedAtDesc()) out.add(summary(q, false));
        return out;
    }

    public Map<String, Object> get(String id) {
        return summary(find(id), true);
    }

    public Map<String, Object> summary(ValidationQuestionnaire q, boolean withRows) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", q.getId());
        m.put("fileName", q.getFileName());
        m.put("sha256", q.getSha256());
        m.put("uploadedAt", q.getUploadedAt());
        m.put("uploadedBy", q.getUploadedBy());
        m.put("totalRows", q.getTotalRows());
        m.put("matchedRows", q.getMatchedRows());
        m.put("unmatchedRows", q.getUnmatchedRows());
        m.put("duplicateRows", q.getDuplicateRows());
        m.put("noIdentifierRows", q.getNoIdentifierRows());
        m.put("students", q.getRows().stream().filter(r -> r.isCounted() && "STUDENT".equals(r.getRole())).count());
        m.put("teachers", q.getRows().stream().filter(r -> r.isCounted() && "TEACHER".equals(r.getRole())).count());
        if (withRows) {
            m.put("headers", q.getHeaders());
            List<Map<String, Object>> rows = new ArrayList<>();
            for (ValidationQuestionnaire.Row r : q.getRows()) {
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("rowNumber", r.getRowNumber());
                x.put("role", r.getRole());
                x.put("status", r.getStatus());
                x.put("counted", r.isCounted());
                x.put("matchedStudent", r.getStudentId() != null);
                x.put("answers", r.getAnswers());
                rows.add(x);
            }
            m.put("rows", rows);
        }
        return m;
    }

    /** Student accounts matched by email (counted rows only); used to limit the SMART cohort to respondents. */
    public Set<String> matchedStudentIds(String id) {
        Set<String> ids = new HashSet<>();
        for (ValidationQuestionnaire.Row r : find(id).getRows()) if (r.isCounted() && r.getStudentId() != null) ids.add(r.getStudentId());
        return ids;
    }

    private ValidationQuestionnaire find(String id) {
        return repo.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Questionnaire upload not found."));
    }

    /** "Teacher", "Nihongo / Japanese Instructor", "Professor", etc. Anything else is a student. */
    static boolean isTeacherRole(String role) {
        String r = role == null ? "" : role.toLowerCase(Locale.ROOT);
        return r.contains("teach") || r.contains("instructor") || r.contains("professor") || r.contains("faculty");
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
