package com.fundcompass.program.domain;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "program",
        uniqueConstraints = @UniqueConstraint(name =
        "uk_program_source", columnNames = {"source", "source_id"}),
        indexes = {
                @Index(name="idx_program_apply_end_date",
                columnList = "apply_end_date"),
                @Index(name="idx_program_source_updated_at",
                columnList = "source_updated_at")
        }
)
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
public class Program {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProgramSource source;

    /** 출처가 매긴 공고 ID. 출처가 다르면 같은 값이 나올 수 있다 */
    @Column(name = "source_id", nullable = false, length = 50)
    private String sourceId;

    @Column(nullable = false, length = 500)
    private String name;

    @Column(name = "detail_url", length=500)
    private String detailUrl;

    @Column(name="summary_html", columnDefinition = "TEXT")
    private String summaryHtml;

    @Column(name="target_name", length = 500)
    private String targetName;

    @Column(name = "apply_period_raw", length = 200)
    private String applyPeriodRaw;

    @Enumerated(EnumType.STRING)
    @Column(name = "deadline_type", nullable = false, length = 20)
    private DeadlineType deadlineType;

    // applyPeroidRaw 에서 파싱
    @Column(name = "apply_start_date")
    private LocalDate applyStartDate;
    @Column(name = "apply_end_date")
    private LocalDate applyEndDate;

    @Column(name = "supervising_institution",length = 200)
    private String supervisingInstitution;

    @Column(name = "executing_institution",length = 200)
    private String executingInstitution;

    @Column(name = "field_large",length = 100)
    private String fieldLarge;

    @Column(name = "field_middle", length = 100)
    private String fieldMiddle;

    @Column(length = 1000)
    private String hashtags;

    @Column(name = "apply_method", columnDefinition = "TEXT")
    private String applyMethod;

    @Column(length = 500)
    private String contact;

    @Column(name = "attachment_name",length = 500)
    private String attachmentName;

    @Column(name = "attachment_url", length = 500)
    private String attachmentUrl;

    @Column(name = "print_file_name",length = 500)
    private String printFileName;

    @Column(name = "print_file_url", length = 500)
    private String printFileUrl;

    // 기업마당 기준 생성일시
    @Column(name = "source_created_at")
    private LocalDateTime sourceCreatedAt;

    @Column(name = "source_updated_at")
    private LocalDateTime sourceUpdatedAt;

    /** 출처 원본의 해시. 수정일시를 주지 않는 출처의 변경을 알아채는 데 쓴다 */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "content_hash", length = 64)
    private String contentHash;

    /** 출처 목록에서 마지막으로 확인한 시각 */
    @Column(name = "last_seen_at")
    private LocalDateTime lastSeenAt;

    /** 출처 목록에서 사라진 시각. 판정과 상담에서 제외한다 */
    @Column(name = "withdrawn_at")
    private LocalDateTime withdrawnAt;

    @CreatedDate
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /** 목록에서 확인했다. 내렸던 공고가 다시 올라왔으면 되살린다 */
    public void markSeen(String contentHash, LocalDateTime at) {
        this.contentHash = contentHash;
        this.lastSeenAt = at;
        this.withdrawnAt = null;
    }

    public void markWithdrawn(LocalDateTime at) {
        this.withdrawnAt = at;
    }

    /** 확실히 지난 것만 마감으로 본다. 기한이 없는 공고는 상시일 수 있다 */
    public boolean isClosed(LocalDate asOf) {
        return withdrawnAt != null || (applyEndDate != null && applyEndDate.isBefore(asOf));
    }

    public boolean needsUpdateFrom(Program source){
        if(this.sourceUpdatedAt == null || source.sourceUpdatedAt == null){
            return true;
        }
        return source.sourceUpdatedAt.isAfter(this.sourceUpdatedAt);
    }

    public void updateFrom(Program source){
        this.name = source.name;
        this.detailUrl = source.detailUrl;
        this.summaryHtml = source.summaryHtml;
        this.targetName = source.targetName;
        this.applyPeriodRaw = source.applyPeriodRaw;
        this.applyStartDate = source.applyStartDate;
        this.applyEndDate = source.applyEndDate;
        this.supervisingInstitution = source.supervisingInstitution;
        this.executingInstitution = source.executingInstitution;
        this.fieldLarge = source.fieldLarge;
        this.fieldMiddle = source.fieldMiddle;
        this.hashtags = source.hashtags;
        this.applyMethod = source.applyMethod;
        this.deadlineType = source.deadlineType;
        this.contact = source.contact;
        this.attachmentName = source.attachmentName;
        this.attachmentUrl = source.attachmentUrl;
        this.printFileName = source.printFileName;
        this.printFileUrl = source.printFileUrl;
        this.sourceCreatedAt = source.sourceCreatedAt;
        this.sourceUpdatedAt = source.sourceUpdatedAt;
    }
}
