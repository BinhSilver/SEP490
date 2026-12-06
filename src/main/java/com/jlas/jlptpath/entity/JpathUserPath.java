package com.jlas.jlptpath.entity;

import com.jlas.jlptpath.enums.JpathEntrySource;
import com.jlas.jlptpath.enums.JpathPathStatus;
import com.jlas.jlptpath.enums.JpathStudyMode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * [JLAS-W0108] A learner path (jpath_user_path). activeFlag is derived from status (TRUE when ACTIVE, NULL otherwise)
 * so that the active-pair key prevents duplicate active level pairs; it has no public setter.
 */
@Entity
@Table(name = "jpath_user_path", uniqueConstraints = @UniqueConstraint(
        name = "uk_jpath_path_active_pair", columnNames = {"user_id", "open_level", "target_level", "active_flag"}))
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class JpathUserPath {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private JpathPathStatus status = JpathPathStatus.ACTIVE;

    @Column(name = "open_level", nullable = false, length = 2)
    private String openLevel;

    @Column(name = "target_level", nullable = false, length = 2)
    private String targetLevel;

    @Column(name = "exam_date")
    private LocalDate examDate;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "daily_minutes", nullable = false)
    private Integer dailyMinutes;

    /** CSV of day codes, e.g. "WED,SAT". */
    @Column(name = "skill_days", nullable = false, length = 16)
    private String skillDays;

    @Builder.Default
    @Column(name = "rest_days", nullable = false, length = 16)
    private String restDays = "";

    @Column(name = "third_skill_day", length = 3)
    private String thirdSkillDay;

    @Enumerated(EnumType.STRING)
    @Column(name = "study_mode", nullable = false, length = 8)
    private JpathStudyMode studyMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "suggested_mode", nullable = false, length = 8)
    private JpathStudyMode suggestedMode;

    @Column(name = "suggestion_reason", nullable = false, length = 20)
    private String suggestionReason;

    @Column(name = "kana_tab", nullable = false)
    private boolean kanaTab;

    @Column(name = "kana_completed_at")
    private LocalDateTime kanaCompletedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_source", nullable = false, length = 16)
    private JpathEntrySource entrySource;

    @Column(name = "assessment_attempt_id")
    private Long assessmentAttemptId;

    @Column(name = "smart_vocab_score", precision = 5, scale = 2)
    private BigDecimal smartVocabScore;

    @Column(name = "smart_kanji_score", precision = 5, scale = 2)
    private BigDecimal smartKanjiScore;

    @Column(name = "smart_grammar_score", precision = 5, scale = 2)
    private BigDecimal smartGrammarScore;

    @Column(name = "smart_ability_band", length = 40)
    private String smartAbilityBand;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "study_duration_months")
    private Integer studyDurationMonths;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "archived_at")
    private LocalDateTime archivedAt;

    /**
     * F237: the open level's finish day first projected with the chosen words per day (the milestone of a path
     * without exam date); {@code paceMilestoneLevel} = the level it was projected for. Null = not projected yet.
     */
    @Column(name = "pace_milestone")
    private LocalDate paceMilestone;

    @Column(name = "pace_milestone_level", length = 2)
    private String paceMilestoneLevel;

    /** F237: the learner turned the automatic raise after missed days off ("Hoàn tác"). */
    @Builder.Default
    @Column(name = "auto_pace_off", nullable = false)
    private boolean autoPaceOff = false;

    /** Q9 (owner 24/11): weak Reading/Listening in the Smart Test → a third skill day each week from the study stage. */
    @Builder.Default
    @Column(name = "extra_skill_day", nullable = false)
    private boolean extraSkillDay = false;

    @Setter(AccessLevel.NONE)
    @Column(name = "active_flag")
    private Boolean activeFlag;

    @PrePersist
    @PreUpdate
    void syncFlag() {
        activeFlag = status == JpathPathStatus.ACTIVE ? Boolean.TRUE : null;
    }
}
