package com.jlas.jlptpath.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.*;

/**
 * [JLAS-W0108] Owner 28/11 warm-up library: one weak base skill (VOCAB/KANJI/GRAMMAR) of a path studying one level
 * above its Smart Test result. {@code status} PENDING/PASSED/WAIVED; {@code extraLeft} = attempts left after the
 * learner chose "ôn củng cố thêm" (null = not chosen); {@code usedCodes} = JSON item codes already asked this round.
 */
@Entity @Table(name = "jpath_warmup") @IdClass(JpathWarmup.Key.class)
@Getter @Setter @NoArgsConstructor
public class JpathWarmup {
    public static final String PENDING = "PENDING", PASSED = "PASSED", WAIVED = "WAIVED";

    @Id @Column(name = "path_id") private Long pathId;
    @Id @Column(name = "skill", length = 8) private String skill;
    @Column(name = "level", length = 2, nullable = false) private String level;
    @Column(name = "status", length = 8, nullable = false) private String status = PENDING;
    @Column(name = "attempts", nullable = false) private int attempts;
    @Column(name = "extra_left") private Integer extraLeft;
    @Column(name = "declined_lower", nullable = false) private boolean declinedLower;
    @Column(name = "best_pct") private Integer bestPct;
    @Column(name = "last_day") private LocalDate lastDay;
    @Column(name = "used_codes", columnDefinition = "TEXT") private String usedCodes;
    @Column(name = "started_on", nullable = false) private LocalDate startedOn;
    @Column(name = "passed_at") private LocalDateTime passedAt;

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode
    public static class Key implements Serializable {
        private Long pathId;
        private String skill;
    }
}
