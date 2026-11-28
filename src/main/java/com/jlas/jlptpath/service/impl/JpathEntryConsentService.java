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
        int weak = s.weakFoundationSkills().size();
        if (reinforcement != null && (weak < 1 || weak > 2))
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Không có đề xuất củng cố tự chọn cho bài này.");
        if (extra != null && !s.weakReadingOrListening())
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Không có đề xuất thêm ngày kỹ năng cho bài này.");
        var c = read(user, attempt);
        if (reinforcement != null) c.setReinforcement(reinforcement);
        if (extra != null) c.setExtraSkillDay(extra);
        return repository.saveAndFlush(c);
    }
    public void requireAnswered(JpathSmartTestSnapshot s, JpathEntryConsent c) {
        int weak = s.weakFoundationSkills().size();
        if (weak > 0 && weak < 3 && c.getReinforcement() == null
                || s.weakReadingOrListening() && c.getExtraSkillDay() == null)
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Hãy đồng ý hoặc từ chối từng đề xuất trước khi tạo lộ trình.");
    }
}
