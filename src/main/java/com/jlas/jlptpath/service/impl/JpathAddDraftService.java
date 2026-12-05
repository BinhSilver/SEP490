package com.jlas.jlptpath.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.assessment.dto.SmartTestStartRequest;
import com.jlas.assessment.entity.UserLearningSurvey;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.jlptpath.dto.JpathAddDraftRequest;
import com.jlas.jlptpath.dto.JpathEntryPreferenceRequest;
import com.jlas.jlptpath.entity.JpathAddDraft;
import com.jlas.jlptpath.entity.JpathEntryPreference;
import com.jlas.jlptpath.enums.JpathKanaChoice;
import com.jlas.jlptpath.repository.JpathAddDraftRepository;
import com.jlas.jlptpath.service.JpathCatalogService;
import com.jlas.jlptpath.util.JpathDays;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Keeps an additional path's survey separate from the learner's committed survey. */
@Service
@RequiredArgsConstructor
public class JpathAddDraftService {
    private final JpathAddDraftRepository drafts;
    private final JpathCatalogService catalog;
    private final ObjectMapper json;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.jlas.cpath.CpathService commPaths;

    public record Answers(UserLearningSurvey survey, JpathEntryPreference preference, String review) { }
    private record StoredSurvey(String goal, String targetLevel, String selfReportedLevel,
            Integer studyDurationMonths, Integer dailyStudyMinutes, String examDate, List<String> focusSkills) {
        StoredSurvey(SmartTestStartRequest value) {
            this(value.goal(), value.targetLevel(), value.selfReportedLevel(), value.studyDurationMonths(),
                    value.dailyStudyMinutes(), value.examDate() == null ? null : value.examDate().toString(),
                    value.focusSkills());
        }
        SmartTestStartRequest toRequest() {
            return new SmartTestStartRequest(goal, targetLevel, selfReportedLevel, studyDurationMonths,
                    dailyStudyMinutes, examDate == null ? null : LocalDate.parse(examDate), focusSkills);
        }
    }

    @Transactional
    public SmartTestStartRequest save(Long userId, JpathAddDraftRequest request) {
        if (commPaths != null) {
            int active = commPaths.activeCount(userId);
            if (active == 0) throw new ApiException(ErrorCode.VALIDATION_FAILED,
                    "Hãy tạo lộ trình đầu tiên trước.");
            if (active >= com.jlas.cpath.CpathService.MAX_ACTIVE) {
                throw new ApiException(ErrorCode.MY_PATHS_FULL);
            }
        }
        SmartTestStartRequest survey = request.survey();
        JpathEntryPreferenceRequest pref = request.preference();
        if (survey == null || pref == null || !"JLPT".equals(survey.goal())
                || survey.targetLevel() == null || survey.selfReportedLevel() == null) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Khảo sát JLPT chưa đầy đủ.");
        }
        String self = survey.selfReportedLevel().toUpperCase(Locale.ROOT);
        String target = survey.targetLevel().toUpperCase(Locale.ROOT);
        String assessed = JpathPathRules.releasedLevel(catalog,
                "FROM_ZERO".equals(self) || "UNKNOWN".equals(self) ? "N5" : self);
        JpathPathRules.requireTargetOption(catalog, assessed, null, target);
        if (survey.dailyStudyMinutes() == null || survey.dailyStudyMinutes() < 15
                || survey.dailyStudyMinutes() > 180) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Thời gian học mỗi ngày không hợp lệ.");
        }
        var skill = JpathDays.parseCodes(pref.skillDays());
        var rest = JpathDays.parseCodes(pref.restDays());
        JpathDays.validate(skill, rest);
        if (pref.studiedBefore() == null || (pref.studiedBefore()
                && !"REMEMBER".equals(pref.kanaChoice()) && !"REVIEW".equals(pref.kanaChoice()))) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Hãy chọn phần bảng chữ cái.");
        }
        if (pref.studiedBefore() == "FROM_ZERO".equals(self)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Mức hiện tại và kinh nghiệm học không khớp.");
        }
        String review = request.review();
        if (review != null && !"WEAK".equals(review) && !"SOLID".equals(review)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Lựa chọn ôn tập không hợp lệ.");
        }
        if (target.equals(assessed) && !"FROM_ZERO".equals(self)
                && !"UNKNOWN".equals(self) && !"WEAK".equals(review)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Hãy chọn ôn lại nếu muốn tạo lộ trình cấp này.");
        }
        try {
            JpathAddDraft draft = drafts.findById(userId).orElseGet(JpathAddDraft::new);
            draft.setUserId(userId);
            draft.setSurveyJson(json.writeValueAsString(new StoredSurvey(survey)));
            draft.setPreferenceJson(json.writeValueAsString(pref));
            draft.setReviewChoice(review);
            draft.setUpdatedAt(LocalDateTime.now());
            drafts.saveAndFlush(draft);
        } catch (JsonProcessingException e) {
            throw new ApiException(ErrorCode.INTERNAL_ERROR);
        }
        return survey;
    }

    @Transactional(readOnly = true)
    public Answers require(Long userId) {
        JpathAddDraft draft = drafts.findById(userId).orElseThrow(() ->
                new ApiException(ErrorCode.VALIDATION_FAILED, "Hãy hoàn tất khảo sát thêm lộ trình trước."));
        try {
            SmartTestStartRequest body = json.readValue(draft.getSurveyJson(), StoredSurvey.class).toRequest();
            JpathEntryPreferenceRequest days = json.readValue(draft.getPreferenceJson(), JpathEntryPreferenceRequest.class);
            UserLearningSurvey survey = UserLearningSurvey.builder().userId(userId).goal(body.goal())
                    .targetLevel(body.targetLevel()).selfReportedLevel(body.selfReportedLevel())
                    .studyDurationMonths(body.studyDurationMonths()).dailyStudyMinutes(body.dailyStudyMinutes())
                    .examDate(body.examDate()).build();
            JpathEntryPreference preference = JpathEntryPreference.builder().userId(userId)
                    .studiedBefore(days.studiedBefore()).kanaChoice(days.studiedBefore()
                            ? JpathKanaChoice.valueOf(days.kanaChoice()) : JpathKanaChoice.NONE)
                    .skillDays(JpathDays.format(JpathDays.parseCodes(days.skillDays())))
                    .restDays(JpathDays.format(JpathDays.parseCodes(days.restDays()))).build();
            return new Answers(survey, preference, draft.getReviewChoice());
        } catch (JsonProcessingException | IllegalArgumentException | java.time.DateTimeException e) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Bản nháp khảo sát không hợp lệ. Hãy làm lại.");
        }
    }

    @Transactional
    public void clear(Long userId) { drafts.deleteById(userId); }
}
