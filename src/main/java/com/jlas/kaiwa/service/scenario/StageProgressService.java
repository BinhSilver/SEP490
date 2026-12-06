package com.jlas.kaiwa.service.scenario;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.common.exception.*;
import com.jlas.common.security.ContentReviewAccess;
import com.jlas.kaiwa.model.*;
import com.jlas.kaiwa.repository.ConversationSessionRepository;
import com.jlas.kaiwa.util.StageFlowSupport;
import com.jlas.kaiwa.util.SceneImageSupport;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly=true)
public class StageProgressService {
    private final ScenarioContentService content;
    private final ConversationSessionRepository sessions;
    private final ObjectMapper json;
    public StageProgressService(ScenarioContentService content,ConversationSessionRepository sessions,ObjectMapper json) {
        this.content=content;this.sessions=sessions;this.json=json;
    }
    public record StageView(ScenarioStage definition,String status,String statusLabel,
                            List<String> prerequisiteTitles,Long resumeSession,int attempts,BigDecimal bestScore,
                            List<StoryStep> story) {
        public boolean locked(){return "locked".equals(status);}
        public boolean passed(){return "passed".equals(status);}
    }
    public record StoryStep(String code,String title,String summary,String icon,boolean ending,String speakerName,String imageUrl) {}
    public record ProgressView(Scenario scenario,List<StageView> stages,int passed,int percent,
                               String recommendedCode,List<ConversationSession> recent,boolean reviewer) {}
    public record StageStart(ScenarioStage stage, ConversationSession resumeSession) { }
    public List<ScenarioStage> definitions(Scenario scenario) {
        return content.flow(scenario).map(ScenarioCompactDefinition::stages).orElse(List.of());
    }
    public ProgressView view(Scenario scenario,Long userId) {
        var stages=definitions(scenario);
        var flow=content.flow(scenario).orElse(null);
        var storyStates=new HashMap<String,ScenarioCompactDefinition.State>();
        if(flow!=null)flow.states().forEach(s->storyStates.put(s.code(),s));
        var history=userId==null?List.<ConversationSession>of():sessions.findByUserIdAndScenario_IdOrderByStartedAtDescIdDesc(userId,scenario.getId());
        Set<String> passed = passedStages(history);
        boolean reviewer=ContentReviewAccess.allowed(userId);
        var byCode=new HashMap<String,ScenarioStage>();stages.forEach(s->byCode.put(s.code(),s));
        var views=new ArrayList<StageView>();int count=0;
        for(var stage:stages) {
            boolean done=passed.contains(stage.code()),open=unlocked(stage, passed, reviewer);
            var attempts=history.stream().filter(s->stage.code().equals(s.getStageCode())&&s.isContentReview()==reviewer).toList();
            var active=attempts.stream().filter(s->s.getStatus()==SessionStatus.IN_PROGRESS).findFirst().orElse(null);
            String status=done?"passed":!open?"locked":active!=null?"active":"available";
            String label=switch(status){case "passed"->"Đã hoàn thành";case "locked"->"Đang khóa";case "active"->"Đang luyện";default->"Có thể luyện";};
            if(done)count++;
            views.add(new StageView(stage,status,label,stage.prerequisites().stream().map(c->byCode.get(c).title()).toList(),
                    active==null?null:active.getId(),attempts.size(),attempts.stream().map(ConversationSession::getOverallScore).filter(Objects::nonNull).max(BigDecimal::compareTo).orElse(null),
                    java.util.stream.IntStream.range(0,stage.stateCodes().size()).mapToObj(i->{
                        String code=stage.stateCodes().get(i);var state=storyStates.get(code);
                        String actor=stage.speakerCodes()==null?null:stage.speakerCodes().get(i);
                        String name=stage.speakers()==null?null:stage.speakers().stream().filter(s->s.code().equals(actor)).map(ScenarioSpeaker::name).findFirst().orElse(null);
                        return new StoryStep(code,state.name(),state.summary(),state.icon(),flow.terminalStateCodes().contains(code),name,
                                SceneImageSupport.forStep(stage,i,flow,scenario.getThumbnail()));
                    }).toList()));
        }
        String recommended = stages.isEmpty() ? null : recommendedStage(stages, passed, reviewer).code();
        return new ProgressView(scenario,views,count,stages.isEmpty()?0:(int)Math.round(100.0*count/stages.size()),
                recommended,history.stream().limit(8).toList(),reviewer);
    }
    public StageStart prepareStart(Scenario scenario, Long userId, String requested) {
        if (userId == null) throw new ApiException(ErrorCode.UNAUTHORIZED);
        List<ScenarioStage> definitions = definitions(scenario);
        if (definitions.isEmpty()) return new StageStart(null, null);
        var history = sessions.findByUserIdAndScenario_IdOrderByStartedAtDescIdDesc(userId, scenario.getId());
        var passed = passedStages(history);
        boolean reviewer = ContentReviewAccess.allowed(userId);
        ScenarioStage stage = requested == null || requested.isBlank()
                ? recommendedStage(definitions, passed, reviewer)
                : definitions.stream().filter(s -> s.code().equals(requested)).findFirst()
                        .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Không tìm thấy màn luyện này."));
        if (!passed.contains(stage.code()) && !unlocked(stage, passed, reviewer)) {
            var titles = stage.prerequisites().stream()
                    .map(code -> definitions.stream().filter(s -> s.code().equals(code)).findFirst()
                            .map(ScenarioStage::title).orElse(code)).toList();
            throw new ApiException(ErrorCode.AICALL_STAGE_LOCKED, "Hãy hoàn thành: " + String.join(", ", titles));
        }
        ConversationSession resumable = history.stream()
                .filter(s -> stage.code().equals(s.getStageCode()) && s.getStatus() == SessionStatus.IN_PROGRESS
                        && s.isContentReview() == reviewer).findFirst().orElse(null);
        return new StageStart(stage, resumable);
    }

    private static Set<String> passedStages(List<ConversationSession> history) {
        Set<String> passed = new HashSet<>();
        history.stream().filter(s -> s.isStagePassed() && !s.isContentReview())
                .map(ConversationSession::getStageCode).forEach(passed::add);
        return passed;
    }

    private static ScenarioStage recommendedStage(List<ScenarioStage> stages, Set<String> passed, boolean reviewer) {
        return stages.stream().filter(s -> !passed.contains(s.code()) && unlocked(s, passed, reviewer))
                .findFirst().orElse(stages.getFirst());
    }

    private static boolean unlocked(ScenarioStage stage, Set<String> passed, boolean reviewer) {
        return reviewer || passed.containsAll(stage.prerequisites());
    }
    public String snapshot(ScenarioStage stage) {
        try{return json.writeValueAsString(stage);}catch(Exception e){throw new IllegalStateException(e);}
    }
    public List<ConversationSession> history(Long userId,Long scenarioId) {
        if(userId==null)throw new ApiException(ErrorCode.UNAUTHORIZED);
        return sessions.findUserHistory(userId,scenarioId,PageRequest.of(0,100));
    }
    public String stageTitle(ConversationSession session) {
        return session.getStageCode()==null?session.getScenario().getVariantTitle():StageFlowSupport.stage(session).title();
    }
}
