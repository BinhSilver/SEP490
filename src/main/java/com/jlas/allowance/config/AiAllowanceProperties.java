package com.jlas.allowance.config;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("ai-allowance")
public record AiAllowanceProperties(
        boolean enabled,
        @DefaultValue("1600") @Positive int proPoints,
        @DefaultValue("40") @Positive int freePoints,
        @DefaultValue("30") @Positive int periodDays,
        @DefaultValue("40") @PositiveOrZero int earnedCpPerPeriod,
        @DefaultValue("5") @Positive int aiCallTurn,
        @DefaultValue("4") @Positive int pronunciation10s,
        @DefaultValue("3") @Positive int videoMinute,
        @DefaultValue("7") @Positive int videoMinuteStt,
        @DefaultValue("4") @Positive int videoQuestion,
        @DefaultValue("4") @Positive int aiExplain,
        @DefaultValue("2") @Positive int tutorQuestion,
        @DefaultValue("2") @Positive int jlptExplain,
        @DefaultValue("2") @Positive int flashcardLookup,
        @DefaultValue("1") @Positive int flashcardHanViet5) {

    public double proMultiple() {
        return (double) proPoints / freePoints;
    }
}
