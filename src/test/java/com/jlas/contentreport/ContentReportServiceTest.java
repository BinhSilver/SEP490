package com.jlas.contentreport;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.moderation.service.UserActionPolicyPort;
import com.jlas.notification.service.UserNotificationPort;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import static com.jlas.contentreport.ContentReportDtos.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ContentReportServiceTest {
    ContentReportRepository reports=mock(ContentReportRepository.class);
    ContentReportTargets targets=mock(ContentReportTargets.class);
    UserRepository users=mock(UserRepository.class);
    UserActionPolicyPort actions=mock(UserActionPolicyPort.class);
    UserNotificationPort notifications=mock(UserNotificationPort.class);
    ContentReportService service=new ContentReportService(reports,targets,users,actions,notifications);
    Request request=new Request(Target.JLPT_QUESTION,Page.JLPT_EXAM,"12",null,null,null,Reason.CONTENT," cần xem lại ");
    TargetSnapshot target=new TargetSnapshot(Target.JLPT_QUESTION,"12","N3 · Câu 1","/jlpt/exam?code=N3",new ObjectMapper().createObjectNode());
    @BeforeEach void setup(){when(users.findForCreditUpdate(7L)).thenReturn(Optional.of(mock(User.class)));when(targets.resolve(7L,request)).thenReturn(target);}
    @Test void recordsValidatedSnapshotAndOnlyReturnsReportId(){
        when(reports.insert(7L,request,target,"cần xem lại")).thenReturn(91L);
        assertEquals(91L,service.create(7L,request).reportId());
        verify(users).findForCreditUpdate(7L);verify(actions).assertCanAct(7L);
        verify(reports).insert(7L,request,target,"cần xem lại");
    }
    @Test void rejectsGuestsBeforeAnyDatabaseWrite(){assertEquals(ErrorCode.UNAUTHORIZED,assertThrows(ApiException.class,()->service.create(null,request)).getErrorCode());verifyNoInteractions(reports,targets,users,actions);}
    @Test void requiresDescriptionForOtherReason(){
        var other=new Request(Target.JLPT_QUESTION,Page.JLPT_EXAM,"12",null,null,null,Reason.OTHER,"   ");
        assertEquals(ErrorCode.VALIDATION_FAILED,assertThrows(ApiException.class,()->service.create(7L,other)).getErrorCode());
        verifyNoInteractions(reports,targets);
    }
    @Test void rejectsOverlongNotesWithoutTruncating(){
        var longNote=new Request(Target.JLPT_QUESTION,Page.JLPT_EXAM,"12",null,null,null,Reason.CONTENT,"a".repeat(1001));
        assertThrows(ApiException.class,()->service.create(7L,longNote));verifyNoInteractions(reports,targets);
    }
    @Test void rejectsOpenDuplicate(){
        when(reports.hasOpen(7L,Target.JLPT_QUESTION,"12")).thenReturn(true);
        assertEquals(ErrorCode.CONFLICT,assertThrows(ApiException.class,()->service.create(7L,request)).getErrorCode());
        verify(reports,never()).insert(any(),any(),any(),any());
    }
    @Test void enforcesTwentyReportsPerDay(){
        when(reports.countToday(7L)).thenReturn(20L);
        assertEquals(ErrorCode.TOO_MANY_REQUESTS,assertThrows(ApiException.class,()->service.create(7L,request)).getErrorCode());
        verify(reports,never()).insert(any(),any(),any(),any());
    }
    @Test void turnsDatabaseDuplicateRaceIntoConflict(){
        when(reports.insert(7L,request,target,"cần xem lại")).thenThrow(new DuplicateKeyException("uk_learning_report_open"));
        assertEquals(ErrorCode.CONFLICT,assertThrows(ApiException.class,()->service.create(7L,request)).getErrorCode());
    }
    @Test void cannotReopenOrSilentlyResolveAnAlreadyClosedReport(){
        assertThrows(ApiException.class,()->service.resolve(1L,7L,new Resolution(Status.OPEN,null)));
        when(reports.find(1L)).thenReturn(Optional.of(mock(Row.class)));
        when(reports.resolve(eq(1L),eq(7L),any())).thenReturn(0);
        assertEquals(ErrorCode.CONFLICT,assertThrows(ApiException.class,()->service.resolve(1L,7L,new Resolution(Status.RESOLVED,"xong"))).getErrorCode());
        verifyNoInteractions(notifications);
    }
    @Test void resolutionNotifiesOnlyReporterWithValidatedSourceAndStableEventKey(){
        for(Page page:Page.values()){
            reset(reports,notifications);
            Row row=new Row(91L,7L,Target.JLPT_QUESTION,"12",page,"N3 · Câu 1",Reason.CONTENT,null,null,
                    "/jlpt/exam?code=N3",Status.RESOLVED,"Đã kiểm tra bản dịch",9L,null,null);
            when(reports.find(91L)).thenReturn(Optional.of(row));
            when(reports.resolve(eq(91L),eq(9L),any())).thenReturn(1);
            assertSame(row,service.resolve(91L,9L,new Resolution(Status.RESOLVED,"Đã kiểm tra bản dịch")));
            verify(notifications).notifyUser(7L,"LEARNING_REPORT","Báo cáo nội dung đã được xử lý",
                    "N3 · Câu 1. Đã kiểm tra bản dịch","/jlpt/exam?code=N3","LEARNING_REPORT_91");
            verifyNoMoreInteractions(notifications);
        }
    }
    @Test void rejectedReportIncludesReviewNoteAndDoesNotClaimContentWasFixed(){
        Row row=new Row(91L,7L,Target.VERB_QUESTION,"v",Page.VERB_PRACTICE,"書く → Thể て",Reason.ANSWER,null,null,
                "/practice/verbs",Status.REJECTED,"Đáp án hiện tại đúng với động từ nhóm 1.",9L,null,null);
        when(reports.find(91L)).thenReturn(Optional.of(row));
        when(reports.resolve(eq(91L),eq(9L),any())).thenReturn(1);
        service.resolve(91L,9L,new Resolution(Status.REJECTED,row.reviewNote()));
        verify(notifications).notifyUser(7L,"LEARNING_REPORT","Có phản hồi về báo cáo nội dung",
                "書く → Thể て. Đáp án hiện tại đúng với động từ nhóm 1.","/practice/verbs","LEARNING_REPORT_91");
    }
}
