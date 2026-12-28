package ec.rehabelite.patients.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A consent request emailed to a patient (MEJ-16): the hashes of its one-time code and of its link, when each one
 * expires and how many wrong codes were typed. It is spent ({@code usedAt}) when the patient accepts with either, and
 * closed ({@code closedAt}) when a newer request replaces it, the patient's email changes or the patient is blocked.
 * MEJ-22 (D152): accepting with the code at the desk spends only the code ({@code codeUsedAt}) while the patient can
 * still get its portal access, so the link keeps working to create its password. A patient has at most one open
 * request (uq_consent_requests_open). Never deleted.
 */
@Entity
@Table(name = "consent_requests")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConsentRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "code_hash", nullable = false, length = 64)
    @JdbcTypeCode(SqlTypes.CHAR)
    private String codeHash;

    @Column(name = "code_salt", nullable = false, length = 32)
    @JdbcTypeCode(SqlTypes.CHAR)
    private String codeSalt;

    @Column(name = "link_token_hash", nullable = false, length = 64)
    @JdbcTypeCode(SqlTypes.CHAR)
    private String linkTokenHash;

    @Column(name = "code_expires_at", nullable = false)
    private Instant codeExpiresAt;

    @Column(name = "link_expires_at", nullable = false)
    private Instant linkExpiresAt;

    /** Wrong codes typed so far; smallint column. */
    @Column(name = "failed_attempts", nullable = false)
    private short failedAttempts;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    /** MEJ-22: the code was accepted at the reception desk; the link may still be open. */
    @Column(name = "code_used_at")
    private Instant codeUsedAt;

    @Column(name = "sent_by")
    private Long sentBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public static ConsentRequest issue(Long patientId, String code, String token, Instant now, Instant codeExpiresAt,
            Instant linkExpiresAt, Long sentBy) {
        ConsentRequest request = new ConsentRequest();
        request.patientId = patientId;
        request.codeSalt = ConsentSecrets.newSalt();
        request.codeHash = ConsentSecrets.codeHash(request.codeSalt, code);
        request.linkTokenHash = ConsentSecrets.tokenHash(token);
        request.codeExpiresAt = codeExpiresAt;
        request.linkExpiresAt = linkExpiresAt;
        request.sentBy = sentBy;
        request.createdAt = now;
        return request;
    }

    public boolean isOpen() {
        return usedAt == null && closedAt == null;
    }

    /** Open, not used, not expired and with attempts left: a code may still be typed. */
    public boolean acceptsCode(Instant now, int maxAttempts) {
        return isOpen() && codeUsedAt == null && now.isBefore(codeExpiresAt) && failedAttempts < maxAttempts;
    }

    public boolean isCodeUsed() {
        return codeUsedAt != null;
    }

    /** Open and not expired: the link still works. */
    public boolean acceptsLink(Instant now) {
        return isOpen() && now.isBefore(linkExpiresAt);
    }

    public boolean matchesCode(String code) {
        return ConsentSecrets.sameHash(codeHash, ConsentSecrets.codeHash(codeSalt, code));
    }

    public void recordFailedAttempt() {
        failedAttempts++;
    }

    public void markUsed(Instant now) {
        usedAt = now;
    }

    /** MEJ-22: only the code is spent; the link keeps working until it expires. */
    public void markCodeUsed(Instant now) {
        codeUsedAt = now;
    }

    public void close(Instant now) {
        closedAt = now;
    }

}
