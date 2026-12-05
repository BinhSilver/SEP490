package com.jlas.allowance.service;

import com.jlas.admin.enums.SystemConfigKey;
import com.jlas.allowance.config.AiAllowanceProperties;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
import java.util.function.ToIntFunction;

public enum AllowanceFeature {
    AI_CALL_TURN("Một lượt AI Call", CreditReason.AI_CALL_TURN, AiAllowanceProperties::aiCallTurn),
    PRONUNCIATION_10S("Mỗi 10 giây chấm phát âm", CreditReason.PRONUNCIATION_CHECK, AiAllowanceProperties::pronunciation10s),
    VIDEO_MINUTE("Một phút video có phụ đề", CreditReason.SHADOWING_VIDEO_CREATE, AiAllowanceProperties::videoMinute),
    VIDEO_MINUTE_STT("Một phút video cần chép lời", CreditReason.SHADOWING_VIDEO_CREATE, AiAllowanceProperties::videoMinuteStt),
    VIDEO_QUESTION("Một câu hỏi theo video", CreditReason.SHADOWING_VIDEO_QUESTION, AiAllowanceProperties::videoQuestion),
    AI_EXPLAIN("Một lượt giải thích lộ trình", CreditReason.AI_ALLOWANCE, AiAllowanceProperties::aiExplain),
    TUTOR_QUESTION("Một câu Gia sư AI", CreditReason.AI_ALLOWANCE, AiAllowanceProperties::tutorQuestion),
    JLPT_EXPLAIN("Một câu đề JLPT", CreditReason.AI_ALLOWANCE, AiAllowanceProperties::jlptExplain),
    FLASHCARD_LOOKUP("Một lần tra AI", CreditReason.AI_ALLOWANCE, AiAllowanceProperties::flashcardLookup),
    FLASHCARD_HAN_VIET_5("Năm thẻ Hán Việt", CreditReason.AI_ALLOWANCE, AiAllowanceProperties::flashcardHanViet5);

    private final String label;
    private final CreditReason creditReason;
    private final ToIntFunction<AiAllowanceProperties> pointDefault;

    AllowanceFeature(String label, CreditReason creditReason, ToIntFunction<AiAllowanceProperties> pointDefault) {
        this.label = label;
        this.creditReason = creditReason;
        this.pointDefault = pointDefault;
    }

    public String label() { return label; }
    CreditReason creditReason() { return creditReason; }
    int defaultPoints(AiAllowanceProperties settings) { return pointDefault.applyAsInt(settings); }
    SystemConfigKey configKey() { return SystemConfigKey.valueOf("ALLOWANCE_" + name()); }
}
