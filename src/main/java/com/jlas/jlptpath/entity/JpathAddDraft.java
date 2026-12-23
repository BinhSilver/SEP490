package com.jlas.jlptpath.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** Survey answers awaiting confirmation of an additional JLPT path. */
@Entity
@Table(name = "jpath_add_draft")
@Getter @Setter
public class JpathAddDraft {
    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "survey_json", nullable = false, columnDefinition = "TEXT")
    private String surveyJson;

    @Column(name = "preference_json", nullable = false, columnDefinition = "TEXT")
    private String preferenceJson;

    @Column(name = "review_choice", length = 10)
    private String reviewChoice;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
