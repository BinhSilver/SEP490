package com.jlas.jlptpath.service.impl;

import com.jlas.common.exception.*;
import com.jlas.jlptpath.dto.JpathSmartTestSnapshot;
import com.jlas.jlptpath.entity.JpathEntryConsent;
import com.jlas.jlptpath.repository.JpathEntryConsentRepository;
import com.jlas.jlptpath.enums.JpathEntrySource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class JpathEntryConsentService {
    private final JpathEntryConsentRepository repository;
    private final JpathSmartTestReader tests;
    public JpathEntryConsentService(JpathEntryConsentRepository repository, JpathSmartTestReader tests) {
        this.repository = repository; this.tests = tests;
    }
    @Transactional(readOnly = true)
    public JpathEntryConsent read(Long user, Long attempt) {
        tests.read(user, attempt);
        return repository.findById(attempt).filter(c -> user.equals(c.getUserId())).orElseGet(() -> {
            var c = new JpathEntryConsent(); c.setAttemptId(attempt); c.setUserId(user); return c;
        });
    }
    @Transactional
    public JpathEntryConsent save(Long user, Long attempt, Boolean reinforcement, Boolean extra) {
        var s = tests.read(user, attempt);
        if (!JpathPathRules.usableResult(JpathEntrySource.SMART_TEST, s))
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Hãy hoàn thành đánh giá đủ năm kỹ năng.");
        if (reinforcement != null && !veryWeak(s))
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Không có lựa chọn giữ cấp mục tiêu cho bài này.");
        if (extra != null && !s.weakReadingOrListening())
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Không có đề xuất thêm ngày kỹ năng cho bài này.");
        var c = read(user, attempt);
        if (reinforcement != null) c.setReinforcement(reinforcement);
        if (extra != null) c.setExtraSkillDay(extra);
        return repository.saveAndFlush(c);
    }
    /** Owner 28/11: all three base skills weak, or the Nhập môn band — the result suggests the lower level first. */
    static boolean veryWeak(JpathSmartTestSnapshot s) {
        return s.weakFoundationSkills().containsAll(com.jlas.jlptpath.util.JpathEntryDecision.BASE_SKILLS)
                || com.jlas.jlptpath.util.JpathEntryDecision.band(s.abilityBand())
                        == com.jlas.jlptpath.util.JpathEntryDecision.AbilityBand.INTRODUCTORY;
    }

    /** "Vẫn học cấp mục tiêu" must be answered when offered; the extra skill day whenever Đọc/Nghe is weak. */
    public void requireAnswered(JpathSmartTestSnapshot s, JpathEntryConsent c,
            com.jlas.jlptpath.util.JpathEntryDecision decision) {
        if (decision != null && decision.keepTargetOffered() && c.getReinforcement() == null
                || s.weakReadingOrListening() && c.getExtraSkillDay() == null)
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Hãy chọn từng đề xuất trước khi tạo lộ trình.");
    }
}
