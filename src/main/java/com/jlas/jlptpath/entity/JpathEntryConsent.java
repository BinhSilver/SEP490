package com.jlas.jlptpath.entity;

import jakarta.persistence.*;
import lombok.*;

/** [JLAS-W0108] Explicit choices belong to one owned assessment, never to browser storage. */
@Entity @Table(name = "jpath_entry_consent")
@Getter @Setter @NoArgsConstructor
public class JpathEntryConsent {
    @Id @Column(name = "attempt_id") private Long attemptId;
    @Column(name = "user_id", nullable = false) private Long userId;
    @Column(name = "reinforcement") private Boolean reinforcement;
    @Column(name = "extra_skill_day") private Boolean extraSkillDay;
}
