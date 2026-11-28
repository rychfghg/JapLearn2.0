package japlearn.demo.Entity;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One uploaded Google Forms export of the JapLearn 2.0 Final Validation Questionnaire (student and teacher sections).
 * Stored as a new, never-edited record. Name and email columns are dropped: emails are used only at upload time
 * to match respondents to accounts and to flag repeat submissions.
 */
@Document(collection = "validation_questionnaires")
public class ValidationQuestionnaire {
    @Id private String id;
    private String fileName;
    private String sha256;
    private Instant uploadedAt = Instant.now();
    private String uploadedBy;
    /** Kept column headers (identifying columns removed), in CSV order. */
    private List<String> headers = new ArrayList<>();
    private int totalRows;
    private int matchedRows;
    private int unmatchedRows;
    private int duplicateRows;
    private int noIdentifierRows;
    private List<Row> rows = new ArrayList<>();

    public static class Row {
        private int rowNumber;
        private String role;
        /** MATCHED, UNMATCHED, DUPLICATE or NO_IDENTIFIER. */
        private String status;
        private boolean counted;
        private String studentId;
        private List<String> answers = new ArrayList<>();

        public int getRowNumber() { return rowNumber; }
        public void setRowNumber(int rowNumber) { this.rowNumber = rowNumber; }
        public String getRole() { return role; }
        public void setRole(String role) { this.role = role; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public boolean isCounted() { return counted; }
        public void setCounted(boolean counted) { this.counted = counted; }
        public String getStudentId() { return studentId; }
        public void setStudentId(String studentId) { this.studentId = studentId; }
        public List<String> getAnswers() { return answers; }
        public void setAnswers(List<String> answers) { this.answers = answers; }
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }
    public String getSha256() { return sha256; }
    public void setSha256(String sha256) { this.sha256 = sha256; }
    public Instant getUploadedAt() { return uploadedAt; }
    public void setUploadedAt(Instant uploadedAt) { this.uploadedAt = uploadedAt; }
    public String getUploadedBy() { return uploadedBy; }
    public void setUploadedBy(String uploadedBy) { this.uploadedBy = uploadedBy; }
    public List<String> getHeaders() { return headers; }
    public void setHeaders(List<String> headers) { this.headers = headers; }
    public int getTotalRows() { return totalRows; }
    public void setTotalRows(int totalRows) { this.totalRows = totalRows; }
    public int getMatchedRows() { return matchedRows; }
    public void setMatchedRows(int matchedRows) { this.matchedRows = matchedRows; }
    public int getUnmatchedRows() { return unmatchedRows; }
    public void setUnmatchedRows(int unmatchedRows) { this.unmatchedRows = unmatchedRows; }
    public int getDuplicateRows() { return duplicateRows; }
    public void setDuplicateRows(int duplicateRows) { this.duplicateRows = duplicateRows; }
    public int getNoIdentifierRows() { return noIdentifierRows; }
    public void setNoIdentifierRows(int noIdentifierRows) { this.noIdentifierRows = noIdentifierRows; }
    public List<Row> getRows() { return rows; }
    public void setRows(List<Row> rows) { this.rows = rows; }
}
