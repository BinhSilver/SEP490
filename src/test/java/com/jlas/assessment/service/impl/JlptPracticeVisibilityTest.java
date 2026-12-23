package com.jlas.assessment.service.impl;

import com.jlas.assessment.controller.JlptController;
import com.jlas.assessment.service.JlptAccessService;
import com.jlas.auth.repository.UserRepository;
import com.jlas.auth.entity.User;
import com.jlas.auth.entity.PremiumPlan;
import com.jlas.auth.security.UserPrincipal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Runs the production inventory/sampling SQL against isolated data, never the application DB. */
class JlptPracticeVisibilityTest {
    JdbcTemplate jdbc;
    JlptServiceImpl service;
    JlptAccessService access;
    JlptController controller;
    UserRepository users;

    @BeforeEach void setup() {
        jdbc = new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:practice" + System.nanoTime()
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1", "sa", ""));
        jdbc.execute("CREATE TABLE jlpt_exam(id BIGINT PRIMARY KEY,exam_code VARCHAR(30),title VARCHAR(80),jlpt_level VARCHAR(2),exam_year INT,exam_month INT,status VARCHAR(20),review_status VARCHAR(20))");
        jdbc.execute("CREATE TABLE jlpt_part(id BIGINT PRIMARY KEY,exam_id BIGINT,part_code VARCHAR(30),order_index INT,duration_minutes INT)");
        jdbc.execute("CREATE TABLE jlpt_mondai(id BIGINT PRIMARY KEY,part_id BIGINT,format_code VARCHAR(40),order_index INT,instruction_html VARCHAR(100),audio_url VARCHAR(200),mondai_number INT)");
        jdbc.execute("CREATE TABLE jlpt_question_type(id BIGINT PRIMARY KEY,type_code VARCHAR(40))");
        jdbc.execute("CREATE TABLE jlpt_question(id BIGINT PRIMARY KEY,mondai_id BIGINT,question_number INT,question_text VARCHAR(100),question_furigana VARCHAR(100),question_html VARCHAR(100),correct_option INT,correct_order VARCHAR(100),score DECIMAL(5,2),image_url VARCHAR(200),question_type_id BIGINT,passage_id BIGINT)");
        jdbc.execute("CREATE TABLE jlpt_passage(id BIGINT PRIMARY KEY,source_passage_id BIGINT,passage_ja VARCHAR(100),passage_html VARCHAR(100),passage_vi VARCHAR(100))");
        jdbc.execute("CREATE TABLE jlpt_practice_type_config(level_code VARCHAR(2),type_code VARCHAR(40),is_enabled BOOLEAN,name_vi VARCHAR(100),name_ja VARCHAR(100),order_index INT)");
        jdbc.execute("CREATE TABLE jlpt_option(question_id BIGINT,option_number INT,option_text VARCHAR(100),option_furigana VARCHAR(100),option_html VARCHAR(100),order_index INT)");
        jdbc.execute("CREATE TABLE jlpt_audio_clip(id BIGINT,question_id BIGINT,clip_type VARCHAR(40),audio_url VARCHAR(200))");
        jdbc.execute("CREATE TABLE jlpt_transcript_segment(mondai_id BIGINT,audio_clip_id BIGINT,text_ja VARCHAR(100),text_ja_furigana VARCHAR(100),text_vi VARCHAR(100),order_index INT)");
        for (int id=1; id<=4; id++) exam(id,"N3",2020+id,"PUBLISHED","READ");
        exam(5,"N3",2030,"DRAFT","DRAFT_ONLY");
        exam(6,"N3",2031,"ARCHIVED","ARCHIVED_ONLY");
        exam(7,"N4",2024,"PUBLISHED","READ");
        service = new JlptServiceImpl(jdbc,mock(JlptLocalAudio.class));
        users=mock(UserRepository.class);
        access = new JlptAccessService(jdbc,users);
        controller = new JlptController(service,access,null,null,null);
    }

    void exam(int id,String level,int year,String status,String type) {
        jdbc.update("INSERT INTO jlpt_exam VALUES(?,?,?,?,?,12,?,NULL)",id,level+"_"+year+"_12",status,level,year,status);
        jdbc.update("INSERT INTO jlpt_part VALUES(?,?,'vocabulary',1,30)",id,id);
        jdbc.update("INSERT INTO jlpt_mondai VALUES(?,?,?,1,'説明',NULL,1)",id,id,type);
        jdbc.update("INSERT INTO jlpt_question(id,mondai_id,question_number,question_text,correct_option,score) VALUES(?,?,1,'問題',1,1)",id,id);
        jdbc.update("INSERT INTO jlpt_option VALUES(?,1,'答え',NULL,NULL,1)",id);
    }

    @Test void freeInventoryAndSamplingUseExactlyTheUnlockedPublicLibrary() {
        var library=access.applyAccess(service.listExams("N3"),null);
        assertEquals(4,library.size());
        var allowed=library.stream().filter(e->!e.locked()).map(e->e.code()).sorted().toList();
        var types=controller.practiceTypes(null,"N3").getData();
        assertEquals(1,types.size()); assertEquals(3,types.getFirst().questionCount());
        var questions=controller.practiceQuestions(null,"N3","vocabulary","READ",50).getData();
        assertEquals(allowed,questions.stream().map(q->q.examCode()).sorted().toList());
        assertTrue(service.practiceQuestions("N3","vocabulary","DRAFT_ONLY",50,false).isEmpty());
        assertTrue(service.practiceQuestions("N3","vocabulary","ARCHIVED_ONLY",50,false).isEmpty());
    }

    @Test void staffAndProPoolCanUseAllPublishedExamsButNeverDraftOrArchived() {
        var admin=new UserPrincipal(1L,"admin","",List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        assertEquals(4,controller.practiceQuestions(admin,"N3","vocabulary","READ",50).getData().size());
        assertEquals(4,service.listPracticeTypes("N3",true).getFirst().questionCount());
        assertTrue(service.practiceQuestions("N3","vocabulary","DRAFT_ONLY",50,true).isEmpty());
        assertTrue(service.practiceQuestions("N3","vocabulary","ARCHIVED_ONLY",50,true).isEmpty());
        assertThrows(ResponseStatusException.class,()->access.requireExamAccess("N3_2030_12",admin));
        assertThrows(ResponseStatusException.class,()->service.getExam("N3_2030_12"));
    }

    @Test void unpublishingImmediatelyRemovesQuestionsAndRecalculatesFreeSlots() {
        jdbc.update("UPDATE jlpt_exam SET status='DRAFT' WHERE id=4");
        var questions=controller.practiceQuestions(null,"N3","vocabulary","READ",50).getData();
        assertEquals(List.of(1L,2L,3L),questions.stream().map(q->q.id()).sorted().toList());
        access.requireExamAccess("N3_2021_12",null);
        assertThrows(ResponseStatusException.class,()->access.requireExamAccess("N3_2024_12",null));
        jdbc.update("INSERT INTO jlpt_practice_type_config VALUES('N3','READ',FALSE,NULL,NULL,1)");
        assertTrue(controller.practiceTypes(null,"N3").getData().isEmpty());
        assertThrows(ResponseStatusException.class,()->controller.practiceQuestions(null,"N3","vocabulary","READ",10));
    }

    @Test void proEntitlementAndExpiryAffectPracticeAndExamAccessTogether() {
        var principal=new UserPrincipal(2L,"learner","",List.of());
        var user=mock(User.class);var plan=mock(PremiumPlan.class);
        when(users.findById(2L)).thenReturn(java.util.Optional.of(user));
        when(user.getPremiumPlan()).thenReturn(plan);when(plan.getName()).thenReturn("PRO");
        when(user.getPremiumExpiredAt()).thenReturn(java.time.LocalDateTime.now().plusDays(1));
        assertEquals(4,controller.practiceQuestions(principal,"N3","vocabulary","READ",50).getData().size());
        access.requireExamAccess("N3_2021_12",principal);
        when(user.getPremiumExpiredAt()).thenReturn(java.time.LocalDateTime.now().minusDays(1));
        assertEquals(3,controller.practiceQuestions(principal,"N3","vocabulary","READ",50).getData().size());
        assertThrows(ResponseStatusException.class,()->access.requireExamAccess("N3_2021_12",principal));
    }
}
