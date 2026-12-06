package com.jlas.dictionary.service;

import com.jlas.notification.service.UserNotificationPort;
import com.jlas.notification.service.UserNotificationService;
import com.jlas.notification.repository.UserNotificationRepository;
import com.jlas.notification.entity.UserNotification;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import static org.mockito.Mockito.*;

class NotebookReviewReminderJobTest {
    EmbeddedDatabase db;
    JdbcTemplate jdbc;
    UserNotificationPort notifications=mock(UserNotificationPort.class);
    NotebookReviewReminderJob job;
    LocalDate day=LocalDate.of(2026,12,5);
    LocalDateTime now=day.atTime(8,0);
    @BeforeEach void setup(){
        db=new EmbeddedDatabaseBuilder().generateUniqueName(true).setType(EmbeddedDatabaseType.H2).build();
        jdbc=new JdbcTemplate(db);job=new NotebookReviewReminderJob(jdbc,notifications);
        jdbc.execute("CREATE TABLE user_notebook(id BIGINT PRIMARY KEY,user_id BIGINT,notebook_type VARCHAR(20))");
        jdbc.execute("CREATE TABLE user_notebook_review(notebook_id BIGINT,first_seen_at TIMESTAMP,due_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE user_notebook_kanji(notebook_id BIGINT,first_seen_at TIMESTAMP,due_at TIMESTAMP)");
    }
    @AfterEach void close(){db.shutdown();}
    void book(long id,long user,String type){jdbc.update("INSERT INTO user_notebook VALUES(?,?,?)",id,user,type);}
    void card(String table,long book,LocalDateTime seen,LocalDateTime due){jdbc.update("INSERT INTO "+table+" VALUES(?,?,?)",book,seen,due);}
    @Test void combinesDueVocabularyAndKanjiAcrossBooksIntoOneDigestPerOwner(){
        book(1,7,"PERSONAL");book(2,7,"CUSTOM");book(3,8,"WEAKNESS");
        card("user_notebook_review",1,now.minusDays(2),now.minusHours(1));
        card("user_notebook_review",2,now.minusDays(2),now);
        card("user_notebook_kanji",2,now.minusDays(2),now.minusDays(1));
        card("user_notebook_kanji",3,now.minusDays(2),now.minusDays(1));
        job.notifyDue(now,day);
        verify(notifications).notifyUser(7L,"NOTEBOOK_REVIEW","Sổ tay có mục đến hạn ôn",
                "Bạn có 2 từ vựng và 1 Kanji đến hạn ôn. Mở sổ tay để ôn lại nhé.","/learning/notebook?book=1","NOTEBOOK_REVIEW_2026-12-05");
        verify(notifications).notifyUser(8L,"NOTEBOOK_REVIEW","Sổ tay có mục đến hạn ôn",
                "Bạn có 1 Kanji đến hạn ôn. Mở sổ tay để ôn lại nhé.","/learning/notebook?book=3","NOTEBOOK_REVIEW_2026-12-05");
        verifyNoMoreInteractions(notifications);
    }
    @Test void excludesFreshCardsFutureReviewsAndUnsupportedNotebookTypes(){
        book(1,7,"PERSONAL");book(2,7,"OTHER");
        card("user_notebook_kanji",1,null,now.minusDays(1));
        card("user_notebook_review",1,now.minusDays(1),now.plusSeconds(1));
        card("user_notebook_review",2,now.minusDays(1),now.minusDays(1));
        job.notifyDue(now,day);verifyNoInteractions(notifications);
    }
    @Test void repeatedRunsUseTheSameDailyDeduplicationKey(){
        book(1,7,"PERSONAL");card("user_notebook_review",1,now.minusDays(2),now.minusDays(1));
        var repository=mock(UserNotificationRepository.class);
        var users=mock(UserRepository.class);
        when(users.getReferenceById(7L)).thenReturn(mock(User.class));
        var saved=new HashMap<String,UserNotification>();
        when(repository.findByUserIdAndEventKey(eq(7L),anyString())).thenAnswer(call->Optional.ofNullable(saved.get(call.getArgument(1,String.class))));
        when(repository.save(any(UserNotification.class))).thenAnswer(call->{
            UserNotification notification=call.getArgument(0);saved.put(notification.getEventKey(),notification);return notification;
        });
        var reminders=new NotebookReviewReminderJob(jdbc,new UserNotificationService(repository,users));
        reminders.notifyDue(now,day);reminders.notifyDue(now.plusHours(1),day);
        verify(repository,times(1)).save(any(UserNotification.class));
        reminders.notifyDue(now.plusDays(1),day.plusDays(1));
        verify(repository,times(2)).save(any(UserNotification.class));
    }
}
