package com.jlas.dictionary.service;

import com.jlas.notification.service.UserNotificationPort;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** One daily digest for previously studied vocabulary and Kanji that are actually due. */
@Component
@RequiredArgsConstructor
public class NotebookReviewReminderJob {
    private final JdbcTemplate jdbc;
    private final UserNotificationPort notifications;

    @Scheduled(cron = "${notification.notebook-review-cron:0 0 8 * * *}", zone = "Asia/Ho_Chi_Minh")
    public void remind() {
        // Due times follow NotebookStudyService's local storage convention; the digest day is Vietnam time.
        notifyDue(LocalDateTime.now(), LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")));
    }

    void notifyDue(LocalDateTime now, LocalDate day) {
        var due = jdbc.query("""
                SELECT user_id,MIN(notebook_id) AS notebook_id,
                       SUM(vocab_count) AS vocab_count,SUM(kanji_count) AS kanji_count
                FROM (
                    SELECT n.user_id,n.id AS notebook_id,COUNT(*) AS vocab_count,0 AS kanji_count
                    FROM user_notebook n JOIN user_notebook_review r ON r.notebook_id=n.id
                    WHERE n.notebook_type IN ('PERSONAL','CUSTOM','WEAKNESS')
                      AND r.first_seen_at IS NOT NULL AND r.due_at<=?
                    GROUP BY n.user_id,n.id
                    UNION ALL
                    SELECT n.user_id,n.id AS notebook_id,0 AS vocab_count,COUNT(*) AS kanji_count
                    FROM user_notebook n JOIN user_notebook_kanji k ON k.notebook_id=n.id
                    WHERE n.notebook_type IN ('PERSONAL','CUSTOM','WEAKNESS')
                      AND k.first_seen_at IS NOT NULL AND k.due_at<=?
                    GROUP BY n.user_id,n.id
                ) due_items GROUP BY user_id
                """, (rs, index) -> new Due(rs.getLong("user_id"), rs.getLong("notebook_id"),
                rs.getLong("vocab_count"), rs.getLong("kanji_count")), now, now);
        for (Due item : due) {
            String count = item.vocabulary() > 0 && item.kanji() > 0
                    ? item.vocabulary() + " từ vựng và " + item.kanji() + " Kanji"
                    : item.vocabulary() > 0 ? item.vocabulary() + " từ vựng" : item.kanji() + " Kanji";
            notifications.notifyUser(item.userId(), "NOTEBOOK_REVIEW", "Sổ tay có mục đến hạn ôn",
                    "Bạn có " + count + " đến hạn ôn. Mở sổ tay để ôn lại nhé.",
                    "/learning/notebook?book=" + item.notebookId(), "NOTEBOOK_REVIEW_" + day);
        }
    }

    private record Due(long userId, long notebookId, long vocabulary, long kanji) {}
}
