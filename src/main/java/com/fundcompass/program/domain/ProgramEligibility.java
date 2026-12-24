package com.fundcompass.program.domain;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Entity
@Table(
        name = "program_eligibility",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_program_eligibility_program",
                columnNames = "program_id"),
        indexes = @Index(name = "idx_program_eligibility_status", columnList = "status")
)
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
public class ProgramEligibility {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "program_id", nullable = false)
    private Long programId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ExtractionStatus status;

    @JdbcTypeCode(SqlTypes.JSON) // Hibernate 6 JSONB
    @Column(columnDefinition = "jsonb")
    private String extraction;

    @Column(name = "prompt_version", nullable = false, length = 20)
    private String promptVersion;

    @Column(name = "model_id", nullable = false, length = 50)
    private String modelId;

    @Column(name = "prompt_chars")
    private Integer promptChars;

    @Column(name = "elapsed_ms")
    private Integer elapsedMs;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    /** 누적 시도 횟수. 상한 미만인 FAILED 행은 다음 배치에서 다시 도전한다 */
    @Column(nullable = false)
    private Integer attempts;

    /** evidence 대조에 실패해 F4가 신뢰하면 안 되는 필드(쉼표 구분). 없으면 null */
    @Column(name = "unverified_fields", length = 200)
    private String unverifiedFields;

    /** evidence 대조에 실패한 otherRequirements 항목 위치(쉼표 구분). 없으면 null */
    @Column(name = "unverified_other_indexes", length = 100)
    private String unverifiedOtherIndexes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private ExtractionMethod method = ExtractionMethod.LLM_DOCUMENT;

    /** 추출에 넣은 글의 해시. 다르면 공고가 바뀐 것이다 */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "input_hash", length = 64)
    private String inputHash;

    /** 출처 값이 비정상인 필드(쉼표 구분) */
    @Column(name = "invalid_fields", length = 200)
    private String invalidFields;

    /** 원문에 나이 문구가 있는가. {@code null}이면 아직 훑지 않았다. 나이를 추출한 행에서는 쓰지 않는다 */
    @Column(name = "age_mentioned")
    private Boolean ageMentioned;

    @Column(name = "extracted_at")
    private LocalDateTime extractedAt;

    @CreatedDate
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;


    public static ProgramEligibility succeeded(Long programId, String extractionJson,
                                               String promptVersion, String modelId,
                                               int promptChars, long elapsedMs,
                                               List<String> unverifiedFields,
                                               List<Integer> unverifiedOtherIndexes) {
        return ProgramEligibility.builder()
                .programId(programId)
                .status(ExtractionStatus.EXTRACTED)
                .extraction(extractionJson)
                .promptVersion(promptVersion)
                .modelId(modelId)
                .promptChars(promptChars)
                .elapsedMs((int) elapsedMs)
                .attempts(1)
                .unverifiedFields(join(unverifiedFields))
                .unverifiedOtherIndexes(joinIndexes(unverifiedOtherIndexes))
                .extractedAt(LocalDateTime.now())
                .build();
    }

    public static ProgramEligibility failed(Long programId, String message,
                                            String promptVersion, String modelId,
                                            int promptChars) {
        return ProgramEligibility.builder()
                .programId(programId)
                .status(ExtractionStatus.FAILED)
                .promptVersion(promptVersion)
                .modelId(modelId)
                .promptChars(promptChars)
                .errorMessage(truncate(message))
                .attempts(1)
                .extractedAt(LocalDateTime.now())
                .build();
    }

    /**
     * 이미 있는 행을 성공으로 갱신한다. 이전 시도가 실패해 남긴 행을 덮어쓰는 경로다.
     * 공고당 1행(유니크 제약)이므로 새로 insert하면 제약 위반이 난다.
     */
    public ProgramEligibility markSucceeded(String extractionJson, String promptVersion,
                                            String modelId, int promptChars, long elapsedMs,
                                            List<String> unverifiedFields,
                                            List<Integer> unverifiedOtherIndexes) {
        this.status = ExtractionStatus.EXTRACTED;
        this.extraction = extractionJson;
        this.promptVersion = promptVersion;
        this.modelId = modelId;
        this.promptChars = promptChars;
        this.elapsedMs = (int) elapsedMs;
        this.errorMessage = null;              // 성공했으므로 이전 실패 사유는 지운다
        this.unverifiedFields = join(unverifiedFields);
        this.unverifiedOtherIndexes = joinIndexes(unverifiedOtherIndexes);
        this.extractedAt = LocalDateTime.now();
        this.attempts = this.attempts + 1;
        return this;
    }

    /** 출처 API 필드로 만든 조건. 모델을 거치지 않는다 */
    public static ProgramEligibility fromApiFields(Long programId, String extractionJson,
                                                   String version, List<String> invalidFields) {
        return ProgramEligibility.builder().programId(programId).attempts(0).build()
                .replaceWithApiFields(extractionJson, version, invalidFields);
    }

    public ProgramEligibility replaceWithApiFields(String extractionJson, String version,
                                                   List<String> invalidFields) {
        this.status = ExtractionStatus.EXTRACTED;
        this.method = ExtractionMethod.API_FIELD;
        this.extraction = extractionJson;
        this.promptVersion = version;
        this.modelId = "none";
        this.invalidFields = join(invalidFields);
        this.extractedAt = LocalDateTime.now();
        return this;
    }

    public ProgramEligibility withInputHash(String inputHash) {
        this.inputHash = inputHash;
        return this;
    }

    public List<String> invalidFieldList() {
        return invalidFields == null || invalidFields.isBlank()
                ? List.of() : List.of(invalidFields.split(","));
    }

    /** 이미 있는 행을 실패로 갱신하고 시도 횟수를 올린다 */
    public ProgramEligibility markFailed(String message, String promptVersion,
                                         String modelId, int promptChars) {
        this.status = ExtractionStatus.FAILED;
        this.promptVersion = promptVersion;
        this.modelId = modelId;
        this.promptChars = promptChars;
        this.errorMessage = truncate(message);
        this.extractedAt = LocalDateTime.now();
        this.attempts = this.attempts + 1;
        return this;
    }

    private static String truncate(String message) {
        return message == null ? null : message.substring(0, Math.min(message.length(), 500));
    }

    /**
     * 검증 기준이 바뀌었을 때 판정만 다시 반영한다.
     * 추출을 다시 한 것이 아니므로 {@code attempts}와 {@code extractedAt}은 건드리지 않는다.
     */
    public ProgramEligibility reverified(List<String> unverifiedFields) {
        this.unverifiedFields = join(unverifiedFields);
        return this;
    }

    /** 판정 필드와 기타 요건의 검증 결과를 함께 다시 반영한다 */
    public ProgramEligibility reverified(List<String> unverifiedFields,
                                         List<Integer> unverifiedOtherIndexes) {
        this.unverifiedFields = join(unverifiedFields);
        this.unverifiedOtherIndexes = joinIndexes(unverifiedOtherIndexes);
        return this;
    }

    public void markAgeMentioned(boolean mentioned) {
        this.ageMentioned = mentioned;
    }

    private static String joinIndexes(List<Integer> indexes) {
        return indexes == null || indexes.isEmpty() ? null
                : indexes.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    /** 노출하면 안 되는 otherRequirements 항목의 위치 */
    public Set<Integer> unverifiedOtherIndexSet() {
        if (unverifiedOtherIndexes == null || unverifiedOtherIndexes.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(unverifiedOtherIndexes.split(","))
                .map(String::trim)
                .map(Integer::valueOf)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static String join(List<String> fields) {
        return fields == null || fields.isEmpty() ? null : String.join(",", fields);
    }

    /** F4가 판정에서 제외해야 하는 필드 */
    public List<String> unverifiedFieldList() {
        return unverifiedFields == null || unverifiedFields.isBlank()
                ? List.of() : List.of(unverifiedFields.split(","));
    }
}