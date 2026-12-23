package com.jlas.kaiwa.service.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.kaiwa.model.SessionStatus;
import com.jlas.kaiwa.dto.AiModelReply;
import com.jlas.kaiwa.dto.ChatTurnResponse;
import com.jlas.kaiwa.dto.FeedbackCardDto;
import com.jlas.kaiwa.dto.FreeChatSettings;
import com.jlas.kaiwa.model.*;
import com.jlas.kaiwa.repository.*;
import com.jlas.kaiwa.service.FreeChatProfileService;
import com.jlas.kaiwa.service.learning.AnnotationService;
import com.jlas.kaiwa.service.learning.SuggestedReplyService;
import com.jlas.kaiwa.service.scenario.ScenarioEngineService;
import com.jlas.kaiwa.service.scenario.ScenarioContentService;
import com.jlas.kaiwa.service.scenario.SceneTransitionService;
import com.jlas.kaiwa.service.scenario.StageProgressService;
import com.jlas.kaiwa.service.scenario.ConversationSpeakerService;
import com.jlas.kaiwa.util.SceneImageSupport;
import com.jlas.kaiwa.util.StageFlowSupport;
import com.jlas.common.security.ContentReviewAccess;
import com.jlas.kaiwa.service.dialogue.DialogueEngineResult;
import com.jlas.kaiwa.service.dialogue.DialogueEngineService;
import com.jlas.kaiwa.service.dialogue.DialogueEngineState;
import com.jlas.kaiwa.service.understanding.ConversationUnderstanding;
import com.jlas.kaiwa.service.understanding.ConversationUnderstandingService;
import com.jlas.kaiwa.runtime.*;
import com.jlas.kaiwa.memory.ConversationMemoryBridge;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AIConversationService {

    private static final Pattern JSON_BLOCK = Pattern.compile("\\{.*\\}", Pattern.DOTALL);
    private static final Pattern INLINE_CORRECTION = Pattern.compile(
            "「([^」]{1,80})」[^。！？!?]*(?:大丈夫|自然|正しい|言い方)"
                    + "(?:です|だ|になります|ですよ|ですね)?[。！？!?]?");
    private static final Pattern JAPANESE_SENTENCE = Pattern.compile("[^。！？!?]+[。！？!?]?");
    private static final Pattern RESTAURANT_PARTY_SIZE = Pattern.compile(
            "(?:(?:こんにちは|こんばんは|すみません)[、。!\\s]*)?"
                    + "(?:私(?:たち)?は\\s*)?"
                    + "(?:ひとり|ふたり|(?:[1-9][0-9]*|[一二三四五六七八九十百]+)\\s*(?:人|名))"
                    + "(?:\\s*(?:です|でお願いします|でお願いいたします))?[。.!\\s]*");

    private final ConversationSessionRepository sessionRepository;
    private final ConversationMessageRepository messageRepository;
    private final TurnFeedbackRepository feedbackRepository;
    private final SessionScoreRepository scoreRepository;
    private final ScenarioRepository scenarioRepository;
    private final ScoringRuleRepository scoringRuleRepository;
    private final PromptBuilderService promptBuilder;
    private final OpenRouterClient openRouterClient;
    private final ScenarioEngineService scenarioEngine;
    private final AnnotationService annotationService;
    private final SuggestedReplyService suggestedReplyService;
    private final ExampleDialogueRepository exampleDialogueRepository;
    private final ScenarioContentService scenarioContent;
    private final SceneTransitionService sceneTransitionService;
    private final FreeChatPromptComposer freeChatPromptComposer;
    private final ConversationUnderstandingService conversationUnderstanding;
    private final DialogueEngineService dialogueEngine;
    private final ObjectMapper objectMapper;
    private final ConversationRuntimeStore runtimeStore;
    private final StageProgressService stages;
    private final ConversationSpeakerService speakers;
    private final ConversationMemoryBridge conversationMemory;
    private final FreeChatProfileService freeChatProfile;
    private final PlatformTransactionManager transactionManager;

    public AIConversationService(
            ConversationSessionRepository sessionRepository,
            ConversationMessageRepository messageRepository,
            TurnFeedbackRepository feedbackRepository,
            SessionScoreRepository scoreRepository,
            ScenarioRepository scenarioRepository,
            ScoringRuleRepository scoringRuleRepository,
            PromptBuilderService promptBuilder,
            OpenRouterClient openRouterClient,
            ScenarioEngineService scenarioEngine,
            AnnotationService annotationService,
            SuggestedReplyService suggestedReplyService,
            ExampleDialogueRepository exampleDialogueRepository,
            ScenarioContentService scenarioContent,
            SceneTransitionService sceneTransitionService,
            FreeChatPromptComposer freeChatPromptComposer,
            ConversationUnderstandingService conversationUnderstanding,
            DialogueEngineService dialogueEngine,
            ObjectMapper objectMapper,
            ConversationRuntimeStore runtimeStore, StageProgressService stages, ConversationSpeakerService speakers,
            ConversationMemoryBridge conversationMemory, FreeChatProfileService freeChatProfile,
            @Autowired(required = false) PlatformTransactionManager transactionManager) {
        this.sessionRepository = sessionRepository;
        this.messageRepository = messageRepository;
        this.feedbackRepository = feedbackRepository;
        this.scoreRepository = scoreRepository;
        this.scenarioRepository = scenarioRepository;
        this.annotationService = annotationService;
        this.suggestedReplyService = suggestedReplyService;
        this.exampleDialogueRepository = exampleDialogueRepository;
        this.scenarioContent = scenarioContent;
        this.sceneTransitionService = sceneTransitionService;
        this.freeChatPromptComposer = freeChatPromptComposer;
        this.conversationUnderstanding = conversationUnderstanding;
        this.dialogueEngine = dialogueEngine;
        this.scoringRuleRepository = scoringRuleRepository;
        this.promptBuilder = promptBuilder;
        this.openRouterClient = openRouterClient;
        this.scenarioEngine = scenarioEngine;
        this.objectMapper = objectMapper;
        this.runtimeStore = runtimeStore;
        this.stages = stages;
        this.speakers = speakers;
        this.conversationMemory = conversationMemory;
        this.freeChatProfile = freeChatProfile;
        this.transactionManager = transactionManager;
    }

    /**
     * Start session quickly: do NOT wait for OpenRouter (was blocking 10–60s).
     * Opening line comes from example dialogue / state prompt / fallback.
     */
    @Transactional
    public ConversationSession start(Long scenarioId, Long userId) {
        return start(scenarioId,userId,null);
    }

    @Transactional
    public ConversationSession start(Long scenarioId, Long userId, String stageCode) {
        Scenario scenario = scenarioRepository.findActiveDetail(scenarioId)
                .orElseThrow(() -> new IllegalArgumentException("Scenario not found"));
        // Legacy alternate URLs resolve to the corresponding stage on the root.
        if(scenario.getParentScenario()!=null) {
            String legacy=scenario.getSlug().substring(scenario.getSlug().indexOf("--")+2);
            scenario=scenarioRepository.findActiveDetail(scenario.getParentScenario().getId()).orElseThrow();
            if(stageCode==null)stageCode=legacy;
        }
        var selection = stages.prepareStart(scenario, userId, stageCode);
        if (selection.resumeSession() != null) return selection.resumeSession();
        var stage = selection.stage();
        ConversationSession session = scenarioEngine.startSession(scenario, userId,stage);
        session.setContentReview(stage!=null&&ContentReviewAccess.allowed(userId));

        saveOpeningMessage(session, scenario);
        return session;
    }

    /**
     * Conversation messages use the runtime transcript store. After an app
     * restart an in-progress SQL session can therefore exist without its
     * opening line. Restore that line when the conversation page is reopened.
     */
    @Transactional
    public synchronized void ensureOpeningMessage(ConversationSession session) {
        if (session == null || session.getId() == null || session.getScenario() == null) return;
        if (!messageRepository.findBySessionIdOrderByCreatedAtAsc(session.getId()).isEmpty()) return;
        if (session.getCurrentState() == null) scenarioEngine.parseCompleted(session);
        saveOpeningMessage(session, session.getScenario());
    }

    private void saveOpeningMessage(ConversationSession session, Scenario scenario) {
        ConversationMessage msg = new ConversationMessage();
        msg.setSession(session);
        msg.setRole("assistant");
        msg.setContent(openingLine(scenario, session));
        msg.setState(session.getCurrentState());
        msg.setMetaJson(speakers.metadata(null, speakers.current(session)));
        messageRepository.save(msg);
        rememberRuntimeMessage(session, "assistant", msg.getContent());
    }

    /**
     * Free-chat (AI Tán Gẫu): same session/engine pipeline, free-chat scenario + prompt.
     */
    @Transactional
    public ConversationSession startFreeChat(Long userId, Scenario freeChatScenario) {
        Scenario scenario = scenarioRepository.findActiveDetail(freeChatScenario.getId()).orElse(freeChatScenario);
        ConversationSession session = scenarioEngine.startSession(scenario, userId);
        // Backend dialogue engine starts at GREETING
        session.setEngineStateJson(dialogueEngine.serializeState(dialogueEngine.newState(null)));
        sessionRepository.save(session);

        ConversationMessage msg = new ConversationMessage();
        msg.setSession(session);
        msg.setRole("assistant");
        msg.setContent("こんにちは！元気ですか？今日は何をしていましたか？");
        msg.setState(session.getCurrentState());
        messageRepository.save(msg);
        rememberRuntimeMessage(session, "assistant", msg.getContent());
        conversationMemory.checkpoint(session);
        return session;
    }

    private String openingLine(Scenario scenario, ConversationSession session) {
        if (FreeChatSupport.isFreeChat(scenario)) {
            return "こんにちは！元気ですか？今日は何をしていましたか？";
        }
        String castOpening = speakers.current(session) == null ? null : speakers.opening(session);
        if (castOpening != null) return castOpening;
        // Prefer first AI example line from DB (instant, no OpenRouter)
        return dialogueLines(scenario).stream()
                .filter(d -> "ai".equalsIgnoreCase(d.getSpeaker()))
                .map(ExampleDialogue::getContentJa)
                .filter(c -> c != null && !c.isBlank())
                .findFirst()
                .orElseGet(() -> scenario.getJlptLevel() != null && scenario.getJlptLevel().startsWith("N5")
                        ? "こんにちは！はじめまして。"
                        : "こんにちは。どうぞよろしくお願いいたします。");
    }

    public ChatTurnResponse chat(Long sessionId, String userMessage) {
        return chat(sessionId, userMessage, null);
    }

    public ChatTurnResponse chat(Long sessionId, String userMessage, FreeChatSettings freeChatSettings) {
        // Bước 1 (transaction ngắn): đọc session/scenario/lịch sử, gom prompt snapshot, lưu tin nhắn người học.
        PreparedTurn prepared = inTx(() -> prepareTurnInTx(sessionId, userMessage, freeChatSettings));
        if (prepared.alreadyEnded()) {
            return endedResponse(sessionId);
        }

        // Bước 2 (ngoài transaction): gọi OpenRouter / dịch lý do lỗi để không giữ kết nối DB.
        AiOutcome outcome = invokeAiOutsideTx(prepared, userMessage);

        // Bước 3 (transaction ngắn): kiểm tra lại trạng thái session, lưu câu trả lời AI và cập nhật tiến độ.
        ChatTurnResponse response = inTx(() -> persistTurnInTx(sessionId, userMessage, prepared, outcome));

        // Gợi ý câu trả lời (có thể gọi OpenRouter nếu chưa cache) cũng chạy sau khi transaction bước 3 đã commit.
        if (!prepared.freeChat() && outcome.aiError() == null && !response.isConversationEnded()
                && (response.getError() == null || response.getError().isBlank())) {
            try {
                response.setSuggestedReplies(suggestedReplyService.suggestionsForSession(sessionId));
            } catch (Exception ignored) {
            }
        }
        return response;
    }

    private <T> T inTx(java.util.function.Supplier<T> work) {
        if (transactionManager == null) return work.get();
        return new TransactionTemplate(transactionManager).execute(status -> work.get());
    }

    private static ChatTurnResponse endedResponse(Long sessionId) {
        ChatTurnResponse response = new ChatTurnResponse();
        response.setSessionId(sessionId);
        response.setError("Session already ended");
        response.setConversationEnded(true);
        return response;
    }

    private record PreparedTurn(
            boolean alreadyEnded,
            Long scenarioId,
            boolean freeChat,
            Long userMsgId,
            boolean graph,
            AiModelReply shortcutReply,
            String systemPrompt,
            List<Map<String, String>> history,
            boolean clarify,
            ConversationUnderstanding understanding,
            DialogueEngineResult engine) {
        static PreparedTurn ended() {
            return new PreparedTurn(true, null, false, null, false, null, null, List.of(), false, null, null);
        }
    }

    private record AiOutcome(
            AiModelReply modelReply,
            String freeChatReplyText,
            String aiError,
            FeedbackCardDto vocabHelpCard,
            String translatedReason) {
    }

    private PreparedTurn prepareTurnInTx(Long sessionId, String userMessage, FreeChatSettings freeChatSettings) {
        ConversationSession session = sessionRepository.findDetail(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("Session not found"));
        if (session.getStatus() != SessionStatus.IN_PROGRESS) {
            return PreparedTurn.ended();
        }

        Scenario scenario = session.getScenario();
        Long scenarioId = scenario.getId();
        boolean freeChat = FreeChatSupport.isFreeChat(scenario);
        if (freeChat) conversationMemory.restore(session);

        // Restore the runtime node before recording this turn. A loaded session's
        // currentState is transient and otherwise overwrites the store with null.
        if (!freeChat) scenarioEngine.parseCompleted(session);

        ConversationMessage userMsg = new ConversationMessage();
        userMsg.setSession(session);
        userMsg.setRole("user");
        userMsg.setContent(userMessage);
        userMsg.setState(session.getCurrentState());
        messageRepository.save(userMsg);
        rememberRuntimeMessage(session, "user", userMessage);

        if (freeChat) {
            FreeChatSettings settings = freeChatProfile.resolve(session.getUserId(), freeChatSettings);
            List<ConversationMessage> allMessages =
                    messageRepository.findBySessionIdOrderByCreatedAtAsc(session.getId());
            ConversationUnderstanding understanding = conversationUnderstanding.analyze(userMessage, allMessages);
            DialogueEngineState engineState = dialogueEngine.parseState(session.getEngineStateJson(), settings);
            DialogueEngineResult engine = dialogueEngine.process(
                    engineState, userMessage, allMessages, settings, understanding);

            List<Map<String, String>> history = FreeChatHistory.select(allMessages, userMessage);
            if (!history.isEmpty() && "user".equals(history.get(history.size() - 1).get("role"))) {
                history = history.subList(0, history.size() - 1);
            }

            boolean clarify = understanding.isForceClarify()
                    && understanding.getClarificationReply() != null
                    && !understanding.getClarificationReply().isBlank();
            String system = null;
            if (!clarify) {
                boolean shortAcknowledgment = understanding.getIntent() == ConversationUnderstanding.Intent.SHORT_ACK;
                var memory = conversationMemory.context(session, userMessage, shortAcknowledgment);
                String dialogueBlock = engine.getPromptBlock();
                if (engine.isForceClarify()) {
                    dialogueBlock = "The dialogue engine is unsure of the referent. Use recent turns to resolve it. "
                            + "Clarify only if needed for an ordinary conversation reply.\n" + dialogueBlock;
                }
                system = freeChatPromptComposer.compose(scenario, settings, understanding, dialogueBlock, memory.text());
            }
            sessionRepository.save(session);
            return new PreparedTurn(false, scenarioId, true, userMsg.getId(), false, null, system,
                    List.copyOf(history), clarify, understanding, engine);
        }

        ScenarioSpeaker turnSpeaker = speakers.current(session);
        List<String> completed = scenarioEngine.parseCompleted(session);
        boolean graph = scenarioContent.isGraph(scenario);
        AiModelReply shortcutReply = graph ? restaurantArrivalReply(session, userMessage) : null;
        String system = null;
        List<Map<String, String>> history = List.of();
        if (shortcutReply == null) {
            system = promptBuilder.buildSystemPrompt(scenario, session, completed);
            history = turnSpeaker != null
                    ? buildCastHistory(sessionId, 64)
                    : graph ? buildHistory(sessionId, 64) : buildHistory(sessionId);
            if (!history.isEmpty() && "user".equals(history.getLast().get("role"))) {
                history = history.subList(0, history.size() - 1);
            }
            history = List.copyOf(history);
        }
        sessionRepository.save(session);
        return new PreparedTurn(false, scenarioId, false, userMsg.getId(), graph, shortcutReply, system,
                history, false, null, null);
    }

    private AiOutcome invokeAiOutsideTx(PreparedTurn prepared, String userMessage) {
        if (prepared.freeChat()) {
            String replyText;
            AiModelReply modelReply = null;
            String aiError = null;
            FeedbackCardDto vocabHelpCard = null;
            String translatedReason = null;

            if (prepared.clarify()) {
                replyText = prepared.understanding().getClarificationReply();
                modelReply = new AiModelReply();
                modelReply.setReply(replyText);
                modelReply.setHasError(false);
            } else {
                try {
                    modelReply = callModel(prepared.systemPrompt(), prepared.history(), userMessage);
                    discardUnchangedCorrection(modelReply, userMessage);
                    replyText = modelReply.getReply();
                    if (replyText == null || replyText.isBlank() || isGenericClarifyLoop(replyText)) {
                        replyText = freeChatFallback(userMessage);
                    }
                    if (modelReply.isHasError() && !prepared.understanding().isVocabHelp()) {
                        replyText = stripCorrectionLectureFromReply(replyText, modelReply, userMessage);
                    }
                } catch (Exception e) {
                    replyText = freeChatFallback(userMessage);
                    aiError = "AI lỗi: " + e.getMessage();
                }

                if (prepared.understanding().isVocabHelp() && prepared.understanding().getVocabTarget() != null) {
                    vocabHelpCard = buildVocabHelpCard(prepared.understanding(), modelReply, prepared.scenarioId());
                } else if (modelReply != null && modelReply.isHasError()
                        && modelReply.getCorrected() != null && !modelReply.getCorrected().isBlank()) {
                    translatedReason = ensureVietnameseReason(modelReply.getGrammarReason(), prepared.scenarioId());
                }
            }
            return new AiOutcome(modelReply, replyText, aiError, vocabHelpCard, translatedReason);
        }

        AiModelReply modelReply = prepared.shortcutReply();
        String aiError = null;
        String translatedReason = null;
        if (modelReply == null) {
            try {
                modelReply = prepared.graph()
                        ? parseReply(openRouterClient.completeGraph(prepared.systemPrompt(), prepared.history(), userMessage))
                        : callModel(prepared.systemPrompt(), prepared.history(), userMessage);
            } catch (Exception e) {
                aiError = "AI lỗi: " + e.getMessage();
            }
        }
        if (aiError == null && modelReply != null) {
            // Some models correct the learner inside reply but forget hasError/corrected.
            repairMissedScenarioFeedback(modelReply, userMessage);
            if (modelReply.isHasError() && modelReply.getCorrected() != null && !modelReply.getCorrected().isBlank()) {
                translatedReason = ensureVietnameseReason(modelReply.getGrammarReason(), prepared.scenarioId());
            }
        }
        return new AiOutcome(modelReply, null, aiError, null, translatedReason);
    }

    private ChatTurnResponse persistTurnInTx(
            Long sessionId, String userMessage, PreparedTurn prepared, AiOutcome outcome) {
        ConversationSession session = sessionRepository.findDetail(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("Session not found"));
        if (session.getStatus() != SessionStatus.IN_PROGRESS) {
            return endedResponse(sessionId);
        }

        ConversationMessage userMsg = prepared.userMsgId() == null ? null
                : messageRepository.findById(prepared.userMsgId()).orElse(null);

        ChatTurnResponse response = new ChatTurnResponse();
        response.setSessionId(sessionId);

        if (prepared.freeChat()) {
            conversationMemory.restore(session);
            return persistFreeChatMode(session, userMsg, userMessage, response, prepared, outcome);
        }

        Scenario scenario = session.getScenario();
        Long scenarioId = scenario.getId();
        if (outcome.aiError() != null) {
            List<String> completed = scenarioEngine.parseCompleted(session);
            ScenarioSpeaker turnSpeaker = speakers.current(session);
            String fallback = offlineFallbackReply(scenario, session, userMessage);
            response.setError(outcome.aiError());
            response.setAssistantReply(fallback);
            ConversationMessage errMsg = new ConversationMessage();
            errMsg.setSession(session);
            errMsg.setRole("assistant");
            errMsg.setContent(fallback);
            errMsg.setState(session.getCurrentState());
            errMsg.setMetaJson(speakers.metadata(null, turnSpeaker));
            messageRepository.save(errMsg);
            sessionRepository.save(session);
            response.setAssistantMessageId(errMsg.getId());
            response.setAssistantSpeaker(turnSpeaker);
            response.setCurrentSpeaker(turnSpeaker);
            response.setSceneImageUrl(SceneImageSupport.current(session, scenarioContent));
            rememberRuntimeMessage(session, "assistant", errMsg.getContent());
            response.setCurrentState(session.getCurrentState() != null ? session.getCurrentState().getName() : "");
            response.setProgressPercent(scenarioEngine.progressPercent(scenarioId, completed));
            response.setCompletedObjectives(scenarioEngine.objectiveTitles(scenarioId, completed, true));
            response.setRemainingObjectives(scenarioEngine.objectiveTitles(scenarioId, completed, false));
            try {
                response.setSuggestedReplies(suggestedReplyService.suggestionsFromDbOnly(session));
            } catch (Exception ignored) {
            }
            return response;
        }

        AiModelReply modelReply = outcome.modelReply();
        List<String> completed = scenarioEngine.parseCompleted(session);
        ScenarioSpeaker turnSpeaker = speakers.current(session);
        boolean graph = prepared.graph();
        if (modelReply.getReply() == null || modelReply.getReply().isBlank()
                || isGenericClarifyLoop(modelReply.getReply())) {
            // Model rỗng / chỉ kêu "nói lại" — dùng example dialogue trong DB
            modelReply.setReply(offlineFallbackReply(scenario, session, userMessage));
        }

        completed = scenarioEngine.evaluateObjectives(session, userMessage, modelReply.getObjectivesMet(),
                modelReply.isReadyToAdvanceState() ? modelReply.getNextStateCode() : null);
        boolean allDone = scenarioEngine.allRequiredObjectivesDone(scenarioId, completed);
        ConversationState previousState = session.getCurrentState();
        ConversationState currentState = graph
                ? scenarioEngine.advanceGraph(session, modelReply.isReadyToAdvanceState(),
                    modelReply.getNextStateCode(), modelReply.getObjectivesMet())
                : scenarioEngine.maybeAdvanceState(session, modelReply.isReadyToAdvanceState(), allDone);
        if (graph) {
            completed = scenarioEngine.parseCompleted(session);
            allDone = scenarioEngine.allRequiredObjectivesDone(scenarioId, completed);
        }
        String sceneTransition = sceneTransitionService.describe(scenario, previousState, currentState);

        String replyText = modelReply.getReply() != null ? modelReply.getReply() : "…";
        replyText = formatScenarioReply(replyText, modelReply);
        Optional<ScenarioEnding> ending = scenarioEngine.findEnding(scenarioId, allDone);
        boolean shouldEnd = allDone && (graph || modelReply.isReadyToEnd()
                || (session.getCurrentState() != null
                && session.getCurrentState().getName() != null
                && session.getCurrentState().getName().toLowerCase(Locale.ROOT).contains("end")));

        if (shouldEnd && ending.isPresent() && ending.get().getAiMessage() != null
                && !ending.get().getAiMessage().isBlank()) {
            if (modelReply.isReadyToEnd() && !graph) {
                replyText = ending.get().getAiMessage();
            }
        }

        ConversationMessage assistantMsg = new ConversationMessage();
        assistantMsg.setSession(session);
        assistantMsg.setRole("assistant");
        assistantMsg.setContent(replyText);
        assistantMsg.setState(previousState);
        assistantMsg.setMetaJson(speakers.metadata(modelReply, turnSpeaker));
        messageRepository.save(assistantMsg);
        response.setAssistantMessageId(assistantMsg.getId());
        rememberRuntimeMessage(session, "assistant", assistantMsg.getContent());
        response.setAssistantSpeaker(turnSpeaker);
        var nextSpeaker = shouldEnd ? turnSpeaker : speakers.current(session);
        response.setCurrentSpeaker(nextSpeaker);
        response.setSceneImageUrl(SceneImageSupport.current(session, scenarioContent));
        if (!shouldEnd && turnSpeaker != null && nextSpeaker != null
                && !Objects.equals(turnSpeaker.code(), nextSpeaker.code())) {
            String opening = speakers.opening(session);
            if (opening != null) {
                var nextMessage = new ConversationMessage();
                nextMessage.setSession(session); nextMessage.setRole("assistant");
                nextMessage.setState(currentState); nextMessage.setContent(opening);
                nextMessage.setMetaJson(speakers.metadata(null, nextSpeaker));
                messageRepository.save(nextMessage);
                rememberRuntimeMessage(session, "assistant", opening);
                response.setSpeakerOpening(new ChatTurnResponse.AssistantOpening(nextMessage.getId(), opening, nextSpeaker));
            }
            sceneTransition = (sceneTransition == null ? "" : sceneTransition + " · ") + "Bạn đang nói với: " + nextSpeaker.name();
        }

        FeedbackCardDto feedbackCard = null;
        if (modelReply.isHasError() && modelReply.getCorrected() != null
                && !modelReply.getCorrected().isBlank()) {
            String reasonVi = outcome.translatedReason() != null
                    ? outcome.translatedReason()
                    : modelReply.getGrammarReason();
            TurnFeedback fb = new TurnFeedback();
            fb.setSession(session);
            fb.setMessage(userMsg);
            fb.setOriginalText(modelReply.getOriginalWrong() != null ? modelReply.getOriginalWrong() : userMessage);
            fb.setCorrectedText(modelReply.getCorrected());
            fb.setReason(reasonVi);
            fb.setMistakeType(modelReply.getMistakeType());
            feedbackRepository.save(fb);
            feedbackCard = new FeedbackCardDto(fb.getOriginalText(), fb.getCorrectedText(), fb.getReason(), fb.getMistakeType());
        }

        if (shouldEnd || (allDone && modelReply.isReadyToEnd())) {
            scenarioEngine.completeSession(session);
            createScore(session, completed);
            response.setConversationEnded(true);
            response.setMissionComplete(true);
        } else {
            sessionRepository.save(session);
        }

        response.setAssistantReply(assistantMsg.getContent());
        response.setCurrentState(session.getCurrentState() != null ? session.getCurrentState().getName() : "");
        response.setProgressPercent(scenarioEngine.progressPercent(scenarioId, completed));
        response.setCompletedObjectives(scenarioEngine.objectiveTitles(scenarioId, completed, true));
        response.setRemainingObjectives(scenarioEngine.objectiveTitles(scenarioId, completed, false));
        response.setAllObjectives(scenarioEngine.allObjectiveTitles(scenarioId));
        response.setFeedback(feedbackCard);
        response.setMissionComplete(allDone);
        response.setSceneTransition(sceneTransition);
        try {
            response.setAssistantTokens(annotationService.annotateFurigana(scenarioId, assistantMsg.getContent()));
        } catch (Exception ignored) {
        }
        return response;
    }

    private AiModelReply restaurantArrivalReply(ConversationSession session, String learnerText) {
        Scenario scenario = session.getScenario();
        if (!"restaurant-order-and-pay".equals(scenario.getSlug())
                || !"GREETING".equals(session.getCurrentStateCode())
                || !RESTAURANT_PARTY_SIZE.matcher(Normalizer.normalize(learnerText, Normalizer.Form.NFKC).strip()).matches()) {
            return null;
        }
        ScenarioStage stage = StageFlowSupport.stage(session);
        int cursor = session.getStageCursor();
        if (stage == null || cursor < 0 || cursor + 1 >= stage.stateCodes().size()
                || !"GREETING".equals(stage.stateCodes().get(cursor))) return null;
        String target = stage.stateCodes().get(cursor + 1);
        if (!"SEATING".equals(target) && !"WAIT".equals(target)) return null;

        var flow = scenarioContent.flow(scenario).orElseThrow();
        if (flow.edges().stream().noneMatch(edge -> "GREETING".equals(edge.source())
                && target.equals(edge.target()) && List.of("TABLE").equals(edge.requiredGoalCodes()))) return null;
        String opening = flow.states().stream().filter(state -> target.equals(state.code()))
                .map(ScenarioCompactDefinition.State::openingLine)
                .filter(line -> line != null && !line.isBlank()).findFirst().orElse(null);
        if (opening == null) return null;

        // The learner answered the host's headcount question. The selected route already determines table availability.
        AiModelReply reply = new AiModelReply();
        reply.setReply(opening);
        reply.setObjectivesMet(List.of("TABLE"));
        reply.setNextStateCode(target);
        reply.setReadyToAdvanceState(true);
        return reply;
    }

    /**
     * Safety net for obvious beginner errors and inline corrections emitted by a
     * model that forgot to populate the structured feedback fields.
     */
    static void repairMissedScenarioFeedback(AiModelReply reply, String learnerText) {
        if (reply == null || learnerText == null || learnerText.isBlank()) return;
        if (reply.isHasError() && reply.getCorrected() != null && !reply.getCorrected().isBlank()) return;

        String normalized = learnerText.replaceAll("[\\s　。.!！?？]", "");
        if (normalized.matches("(?:いちひと|一ひと|いち人)(?:です|でございます)?")) {
            setCorrection(reply, learnerText, "一人です。",
                    "Khi đếm người, “một người” có cách đọc đặc biệt là ひとり, không đọc là いちひと.",
                    "vocabulary");
            return;
        }
        if (normalized.matches("(?:にひと|二ひと|に人)(?:です|でございます)?")) {
            setCorrection(reply, learnerText, "二人です。",
                    "Khi đếm người, “hai người” có cách đọc đặc biệt là ふたり, không đọc là にひと.",
                    "vocabulary");
            return;
        }

        Matcher inline = INLINE_CORRECTION.matcher(reply.getReply() == null ? "" : reply.getReply());
        if (inline.find()) {
            String corrected = inline.group(1).trim();
            if (!corrected.isBlank() && !sameJapaneseText(corrected, learnerText)) {
                setCorrection(reply, learnerText, ensureJapanesePeriod(corrected),
                        "Cách nói ban đầu chưa tự nhiên hoặc chưa đúng. Hãy dùng mẫu đã sửa ở trên.",
                        "grammar");
            }
        }
    }

    private static void setCorrection(
            AiModelReply reply, String original, String corrected, String reason, String mistakeType) {
        reply.setHasError(true);
        reply.setOriginalWrong(original);
        reply.setCorrected(corrected);
        reply.setGrammarReason(reason);
        reply.setMistakeType(mistakeType);
    }

    /** Keep teaching out of the role-play bubble and put a follow-up question on its own line. */
    static String formatScenarioReply(String text, AiModelReply modelReply) {
        if (text == null || text.isBlank()) return text;

        String cleaned = text.trim();
        if (modelReply != null && modelReply.isHasError()) {
            cleaned = INLINE_CORRECTION.matcher(cleaned).replaceAll("").trim();
        }

        List<String> sentences = new ArrayList<>();
        Matcher matcher = JAPANESE_SENTENCE.matcher(cleaned);
        while (matcher.find()) {
            String sentence = matcher.group().trim();
            if (!sentence.isBlank() && !isMetaTeachingPrompt(sentence)) sentences.add(sentence);
        }
        if (sentences.isEmpty()) return "承知しました。";

        cleaned = String.join("", sentences).trim();
        if (sentences.size() < 2) return cleaned;

        String last = sentences.get(sentences.size() - 1);
        if (!isJapaneseQuestion(last)) return cleaned;
        String lead = String.join("", sentences.subList(0, sentences.size() - 1)).trim();
        return lead.isBlank() ? last : lead + "\n" + last;
    }

    private static boolean isMetaTeachingPrompt(String sentence) {
        String value = sentence == null ? "" : sentence.replaceAll("[\\s　]", "");
        return value.contains("何と言いますか")
                || value.contains("何と答えますか")
                || value.contains("どう言いますか")
                || value.contains("言ってみてください")
                || value.contains("答えてみてください");
    }

    private static boolean isJapaneseQuestion(String sentence) {
        String value = sentence == null ? "" : sentence.trim();
        return value.endsWith("？") || value.endsWith("?")
                || value.matches(".*(?:か|でしょうか|ませんか)[。]$");
    }

    static void discardUnchangedCorrection(AiModelReply reply, String learnerText) {
        // A correction identical to the learner's sentence cannot establish a grammar error.
        if (reply != null && reply.isHasError() && reply.getCorrected() != null
                && sameJapaneseText(reply.getCorrected(), learnerText)) {
            reply.setHasError(false);
            reply.setCorrected(null);
            reply.setOriginalWrong(null);
            reply.setGrammarReason(null);
            reply.setMistakeType(null);
        }
    }

    private static boolean sameJapaneseText(String left, String right) {
        return normalizeJapaneseText(left).equals(normalizeJapaneseText(right));
    }

    private static String normalizeJapaneseText(String value) {
        return value == null ? "" : value.replaceAll("[\\s　。.!！?？]", "");
    }

    private static String ensureJapanesePeriod(String value) {
        return value.matches(".*[。！？!?]$") ? value : value + "。";
    }

    /**
     * Free chat turn step 3 (transaction ngắn): cập nhật DialogueEngine state, lưu câu trả lời AI & feedback.
     */
    private ChatTurnResponse persistFreeChatMode(
            ConversationSession session,
            ConversationMessage userMsg,
            String userMessage,
            ChatTurnResponse response,
            PreparedTurn prepared,
            AiOutcome outcome) {
        ConversationUnderstanding understanding = prepared.understanding();
        DialogueEngineResult engine = prepared.engine();
        String replyText = outcome.freeChatReplyText();
        AiModelReply modelReply = outcome.modelReply();
        FeedbackCardDto feedbackCard = outcome.vocabHelpCard();
        if (outcome.aiError() != null) {
            response.setError(outcome.aiError());
        }

        // Post-LLM: update question diversity + entity mentions from assistant text
        dialogueEngine.afterAssistantReply(engine.getState(), replyText);
        session.setEngineStateJson(dialogueEngine.serializeState(engine.getState()));

        ConversationMessage assistantMsg = new ConversationMessage();
        assistantMsg.setSession(session);
        assistantMsg.setRole("assistant");
        assistantMsg.setContent(replyText);
        assistantMsg.setState(session.getCurrentState());
        try {
            Map<String, Object> meta = new LinkedHashMap<>();
            if (modelReply != null) {
                meta.put("model", modelReply);
            }
            meta.put("understanding", Map.of(
                    "intent", understanding.getIntent().name(),
                    "confidence", understanding.getConfidence(),
                    "vocabTarget", understanding.getVocabTarget() != null ? understanding.getVocabTarget() : "",
                    "vocabFromRecentAi", understanding.isVocabFromRecentAi(),
                    "forceClarify", understanding.isForceClarify()));
            Map<String, Object> eng = new LinkedHashMap<>();
            eng.put("phase", engine.getState().getCurrentPhase() != null
                    ? engine.getState().getCurrentPhase().name() : "");
            eng.put("topicDepth", engine.getState().getTopicDepth());
            eng.put("activeEntity", engine.getState().activeEntityName());
            eng.put("shortReplyCount", engine.getState().getShortReplyCount());
            eng.put("recommendedQuestionType", engine.getRecommendedQuestionType());
            eng.put("confidence", engine.getConfidence());
            eng.put("forceClarify", engine.isForceClarify());
            meta.put("dialogueEngine", eng);
            assistantMsg.setMetaJson(objectMapper.writeValueAsString(meta));
        } catch (Exception ignored) {
        }
        messageRepository.save(assistantMsg);
        response.setAssistantMessageId(assistantMsg.getId());
        rememberRuntimeMessage(session, "assistant", assistantMsg.getContent());
        sessionRepository.save(session);

        conversationMemory.checkpoint(session);

        if (feedbackCard == null
                && modelReply != null
                && modelReply.isHasError()
                && modelReply.getCorrected() != null
                && !modelReply.getCorrected().isBlank()) {
            String reasonVi = outcome.translatedReason() != null
                    ? outcome.translatedReason()
                    : modelReply.getGrammarReason();
            TurnFeedback fb = new TurnFeedback();
            fb.setSession(session);
            fb.setMessage(userMsg);
            fb.setOriginalText(modelReply.getOriginalWrong() != null && !modelReply.getOriginalWrong().isBlank()
                    ? modelReply.getOriginalWrong()
                    : userMessage);
            fb.setCorrectedText(modelReply.getCorrected());
            fb.setReason(reasonVi);
            fb.setMistakeType(modelReply.getMistakeType());
            feedbackRepository.save(fb);
            feedbackCard = new FeedbackCardDto(
                    fb.getOriginalText(), fb.getCorrectedText(), fb.getReason(), fb.getMistakeType());
        } else if (feedbackCard != null
                && "vocab_help".equals(feedbackCard.getMistakeType())) {
            // Persist vocab help as turn feedback for history
            TurnFeedback fb = new TurnFeedback();
            fb.setSession(session);
            fb.setMessage(userMsg);
            fb.setOriginalText(feedbackCard.getOriginalText());
            fb.setCorrectedText(feedbackCard.getCorrectedText());
            fb.setReason(feedbackCard.getReasonVi());
            fb.setMistakeType("vocab_help");
            feedbackRepository.save(fb);
        }

        response.setAssistantReply(assistantMsg.getContent());
        response.setCurrentState(freeChatStateLabel(understanding, engine));
        response.setProgressPercent(0);
        response.setCompletedObjectives(List.of());
        response.setRemainingObjectives(List.of());
        response.setAllObjectives(List.of());
        response.setFeedback(feedbackCard);
        response.setMissionComplete(false);
        response.setConversationEnded(false);
        response.setSuggestedReplies(List.of());
        return response;
    }

    /**
     * Build / repair vocab-help card: word + Vietnamese gloss from model or AnnotationService.
     */
    private FeedbackCardDto buildVocabHelpCard(
            ConversationUnderstanding understanding, AiModelReply modelReply, Long scenarioId) {
        String word = understanding.getVocabTarget();
        String vi = null;
        String reason = null;
        if (modelReply != null) {
            if (modelReply.getCorrected() != null && !modelReply.getCorrected().isBlank()) {
                vi = modelReply.getCorrected();
            }
            if (modelReply.getGrammarReason() != null && !modelReply.getGrammarReason().isBlank()) {
                reason = ensureVietnameseReason(modelReply.getGrammarReason(), scenarioId);
            }
        }
        if (vi == null || vi.isBlank() || looksPrimarilyJapanese(vi)) {
            try {
                String translated = annotationService.translate(scenarioId, word);
                if (translated != null && !translated.isBlank()) {
                    vi = translated.trim();
                }
            } catch (Exception ignored) {
            }
        }
        if (vi == null || vi.isBlank()) {
            vi = "(xem ngữ cảnh hội thoại)";
        }
        if (reason == null || reason.isBlank()) {
            if (understanding.isVocabFromRecentAi()) {
                reason = "Từ AI vừa dùng trong hội thoại. Ví dụ trong câu trước của AI — "
                        + "hãy trả lời tiếp về chủ đề đang nói.";
            } else {
                reason = "Giải nghĩa từ bạn hỏi. Dùng lại trong câu tiếp theo nếu được.";
            }
        }
        // Reuse feedback card UI: original=word, corrected=VI meaning
        return new FeedbackCardDto(word, vi, reason, "vocab_help");
    }

    private static String freeChatStateLabel(
            ConversationUnderstanding understanding, DialogueEngineResult engine) {
        if (understanding != null && understanding.isVocabHelp()) {
            return "Hỏi từ";
        }
        if (understanding != null && understanding.isAmbiguous()) {
            return "Xác nhận";
        }
        if (engine != null && engine.getState() != null && engine.getState().getCurrentPhase() != null) {
            return switch (engine.getState().getCurrentPhase()) {
                case GREETING -> "Chào hỏi";
                case ICE_BREAKING -> "Làm quen";
                case TOPIC_DISCOVERY -> "Tìm chủ đề";
                case TOPIC_EXPLORATION -> "Khai thác chủ đề";
                case DEEP_DISCUSSION -> "Thảo luận sâu";
                case TOPIC_TRANSITION -> "Chuyển chủ đề";
                case WRAP_UP -> "Kết thúc nhẹ";
                case ENDING -> "Tạm biệt";
            };
        }
        return "Tán gẫu";
    }

    private static String freeChatFallback(String userMessage) {
        if (userMessage != null && !userMessage.isBlank()) {
            return "そうなんですね！もっと教えてください。";
        }
        return "こんにちは！今日はどんな一日でしたか？";
    }

    /**
     * Free-chat UI expects grammarReason in Vietnamese.
     * If the model returns mostly Japanese, translate once as a safety net.
     */
    private String ensureVietnameseReason(String reason, Long scenarioId) {
        if (reason == null || reason.isBlank()) {
            return reason;
        }
        if (!looksPrimarilyJapanese(reason)) {
            return reason.trim();
        }
        try {
            String vi = annotationService.translate(scenarioId, reason.trim());
            if (vi != null && !vi.isBlank()) {
                return vi.trim();
            }
        } catch (Exception ignored) {
        }
        return reason.trim();
    }

    /**
     * If the model teaches inside the chat bubble (quotes wrong form, "不思議な表現", etc.),
     * replace with a short natural reply so correction stays only in feedback card.
     */
    private static String stripCorrectionLectureFromReply(
            String reply, AiModelReply modelReply, String userMessage) {
        if (reply == null || reply.isBlank()) {
            return freeChatFallback(userMessage);
        }
        String r = reply;
        boolean quotesLearner = quotesJapaneseText(r, userMessage) || quotesJapaneseText(r, modelReply.getOriginalWrong());
        boolean quotesCorrection = quotesJapaneseText(r, modelReply.getCorrected());
        boolean lecture = (quotesLearner || quotesCorrection)
                && (r.contains("不思議な表現")
                        || r.contains("正しい言い方")
                        || r.contains("間違い")
                        || r.contains("ではありませんよね")
                        || r.contains("食べるものではありません")
                        || r.contains("飲むのは珍しい")
                        || (quotesLearner && (r.contains("ですか") || r.contains("ですね"))));
        if (!lecture) {
            return r;
        }
        // Prefer continuing as if corrected form was said
        if (modelReply.getCorrected() != null
                && !modelReply.getCorrected().isBlank()) {
            return modelReply.getCorrected().replace("。", "ね。") + "もう少し教えてください。";
        }
        return freeChatFallback(userMessage);
    }

    private static boolean quotesJapaneseText(String reply, String text) {
        return text != null && !text.isBlank() && reply.contains("「" + text.trim() + "」");
    }

    /** True when a large share of letters are kana/kanji (Japanese explanation). */
    private static boolean looksPrimarilyJapanese(String s) {
        int jp = 0;
        int letters = 0;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isWhitespace(cp) || cp == '「' || cp == '」' || cp == '『' || cp == '』'
                    || cp == '"' || cp == '\'' || cp == '、' || cp == '。' || cp == '!' || cp == '?'
                    || cp == '！' || cp == '？' || cp == ',' || cp == '.' || cp == ':' || cp == '：'
                    || cp == '(' || cp == ')' || cp == '（' || cp == '）' || cp == '-' || cp == '—') {
                continue;
            }
            letters++;
            Character.UnicodeBlock block = Character.UnicodeBlock.of(cp);
            if (block == Character.UnicodeBlock.HIRAGANA
                    || block == Character.UnicodeBlock.KATAKANA
                    || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
                    || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A
                    || block == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS) {
                jp++;
            }
        }
        return letters > 0 && (jp * 1.0 / letters) >= 0.35;
    }

    /**
     * Người học chủ động kết thúc phiên (JLAS-W0205). Kịch bản thì chấm điểm từ transcript/feedback đã lưu;
     * trò chuyện tự do chỉ đóng phiên. Gọi lại khi phiên đã đóng thì không làm gì.
     */
    @Transactional
    public ConversationSession endSession(Long sessionId) {
        ConversationSession session = sessionRepository.findDetail(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("Session not found"));
        if (session.getStatus() != SessionStatus.IN_PROGRESS) {
            conversationMemory.finish(session);
            return session;
        }
        boolean freeChat = FreeChatSupport.isFreeChat(session);
        List<String> completed = freeChat ? List.of() : scenarioEngine.parseCompleted(session);
        scenarioEngine.completeSession(session);
        if (freeChat) conversationMemory.finish(session);
        if (!freeChat) {
            createScore(session, completed);
            sessionRepository.save(session);
        }
        return session;
    }

    private void createScore(ConversationSession session, List<String> completed) {
        if (scoreRepository.findBySessionId(session.getId()).isPresent()) return;
        List<TurnFeedback> fbs = feedbackRepository.findBySessionIdOrderByCreatedAtAsc(session.getId());
        // vocab_help chỉ là tra nghĩa từ (trò chuyện tự do), không phải lỗi.
        List<TurnFeedback> errors = fbs.stream().filter(f -> !"vocab_help".equals(f.getMistakeType())).toList();
        int mistakes = errors.size();
        int vocabMistakes = (int) errors.stream().filter(AIConversationService::isVocabMistake).count();
        int grammarMistakes = mistakes - vocabMistakes;
        boolean missionOk = scenarioEngine.allRequiredObjectivesDone(session.getScenario().getId(), completed);
        int progress = scenarioEngine.progressPercent(session.getScenario().getId(), completed);
        // Nhiệm vụ: 40 điểm nền + 60 điểm theo tỉ lệ mục tiêu đã hoàn thành.
        BigDecimal missionScore = bd(Math.min(100, 40 + (int) Math.round(progress * 0.6)));

        Map<String, BigDecimal> details = new LinkedHashMap<>();
        // Ưu tiên tiêu chí gắn với kịch bản; không có thì dùng mọi tiêu chí SCORING đang bật (JLAS-W0199).
        List<ScoringRule> rules = session.getScenario().getScoringRules().stream().filter(ScoringRule::isEnabled).toList();
        if (rules.isEmpty()) {
            rules = scoringRuleRepository.findAll().stream().filter(ScoringRule::isEnabled).toList();
        }
        if (rules.isEmpty()) {
            details.put("Ngữ pháp", scoreFromMistakes(grammarMistakes, 12));
            details.put("Từ vựng", scoreFromMistakes(vocabMistakes, 10));
            details.put("Độ tự nhiên", scoreFromMistakes(mistakes, 6));
            details.put("Hoàn thành nhiệm vụ", missionScore);
        } else {
            for (ScoringRule r : rules) {
                // Nhận diện tiêu chí theo mã trước (tên có thể là tiếng Việt), rồi mới tới tên.
                String n = ((r.getCode() == null ? "" : r.getCode()) + " " + r.getName()).toLowerCase(Locale.ROOT);
                BigDecimal val;
                if (n.contains("mission")) val = missionScore;
                else if (n.contains("grammar") || n.contains("particle")) val = scoreFromMistakes(grammarMistakes, 12);
                else if (n.contains("vocab")) val = scoreFromMistakes(vocabMistakes, 10);
                else if (n.contains("natural")) val = scoreFromMistakes(mistakes, 6);
                else if (n.contains("polite") || n.contains("keigo")) val = bd(85);
                else val = scoreFromMistakes(mistakes, 8);
                details.put(r.getName(), val);
            }
        }

        int totalWeight = rules.isEmpty() ? details.size() * 20 : rules.stream().mapToInt(ScoringRule::getWeight).sum();
        if (totalWeight <= 0) totalWeight = 100;
        BigDecimal overall = BigDecimal.ZERO;
        if (rules.isEmpty()) {
            overall = details.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                    .divide(bd(details.size()), 2, RoundingMode.HALF_UP);
        } else {
            for (ScoringRule r : rules) {
                BigDecimal v = details.getOrDefault(r.getName(), bd(70));
                overall = overall.add(v.multiply(bd(r.getWeight())));
            }
            overall = overall.divide(bd(totalWeight), 2, RoundingMode.HALF_UP);
        }

        SessionScore score = new SessionScore();
        score.setSession(session);
        score.setScenario(session.getScenario());
        score.setOverallScore(overall);
        score.setMistakesCount(mistakes);
        StringBuilder suggestion = new StringBuilder(missionOk
                ? "Bạn đã hoàn thành nhiệm vụ của kịch bản."
                : "Hãy hoàn thành đủ các mục tiêu bắt buộc trước khi kết thúc.");
        if (grammarMistakes > 0) suggestion.append(" Ôn lại ").append(grammarMistakes).append(" lỗi ngữ pháp/trợ từ bên dưới.");
        if (vocabMistakes > 0) suggestion.append(" Ghi nhớ ").append(vocabMistakes).append(" từ dùng chưa đúng.");
        if (mistakes == 0) suggestion.append(" Không có lỗi nào, thử kịch bản khó hơn nhé!");
        score.setSuggestions(suggestion.toString());
        try {
            score.setDetailsJson(objectMapper.writeValueAsString(details));
        } catch (Exception e) {
            score.setDetailsJson("{}");
        }
        scoreRepository.save(score);
    }

    /** Lỗi từ vựng theo mistakeType AI trả về (vocab/word/từ vựng); còn lại tính là ngữ pháp/trợ từ. */
    private static boolean isVocabMistake(TurnFeedback feedback) {
        String type = feedback.getMistakeType() == null ? "" : feedback.getMistakeType().toLowerCase(Locale.ROOT);
        return type.contains("vocab") || type.contains("word") || type.contains("từ vựng") || type.contains("lexical");
    }

    private List<Map<String, String>> buildHistory(Long sessionId) {
        return buildHistory(sessionId, 16);
    }

    private List<Map<String, String>> buildCastHistory(Long sessionId, int limit) {
        var messages = messageRepository.findBySessionIdOrderByCreatedAtAsc(sessionId);
        var history = new ArrayList<Map<String, String>>();
        for (var message : messages.subList(Math.max(0, messages.size() - limit), messages.size())) {
            var speaker = speakers.forMessage(message);
            String text = speaker == null ? message.getContent()
                    : "[Speaker " + speaker.code() + ": " + speaker.name() + "] " + message.getContent();
            history.add(Map.of("role", message.getRole(), "content", text));
        }
        return history;
    }

    private List<Map<String, String>> buildHistory(Long sessionId, int maxMessages) {
        Optional<ConversationRuntimeState> runtime = runtimeStore.get(sessionId);
        if (runtime.isPresent() && runtime.get().messages() != null && !runtime.get().messages().isEmpty()) {
            List<ConversationRuntimeMessage> messages = runtime.get().messages();
            int from = Math.max(0, messages.size() - Math.max(4, maxMessages));
            List<Map<String, String>> history = new ArrayList<>();
            for (int i = from; i < messages.size(); i++) {
                ConversationRuntimeMessage message = messages.get(i);
                if (("user".equals(message.role()) || "assistant".equals(message.role()))
                        && message.content() != null) {
                    history.add(Map.of("role", message.role(), "content", message.content()));
                }
            }
            if (!history.isEmpty()) return history;
        }
        List<ConversationMessage> messages = messageRepository.findBySessionIdOrderByCreatedAtAsc(sessionId);
        List<Map<String, String>> history = new ArrayList<>();
        int from = Math.max(0, messages.size() - Math.max(4, maxMessages));
        for (int i = from; i < messages.size(); i++) {
            ConversationMessage m = messages.get(i);
            if ("user".equals(m.getRole()) || "assistant".equals(m.getRole())) {
                history.add(Map.of("role", m.getRole(), "content", m.getContent()));
            }
        }
        return history;
    }

    private AiModelReply callModel(String system, List<Map<String, String>> history, String userMessage) {
        AiModelReply parsed;
        try {
            parsed = parseReply(openRouterClient.completeStructured(system, history, userMessage));
        } catch (InvalidModelReply malformed) {
            // One fresh generation, before storing/charging a reply. Never display raw JSON.
            // PROMPT - AI Call: gửi lại khi AI trả JSON sai
            parsed = parseReply(openRouterClient.completeStructured(system + "\nReturn a complete valid JSON object.", history, userMessage));
        }
        // Small models sometimes dump English chain-of-thought instead of JSON Japanese
        if (parsed.getReply() != null && looksLikeEnglishLeak(parsed.getReply())) {
            parsed.setReply(null);
        }
        return parsed;
    }

    /** True when reply is mostly Latin reasoning, not a Japanese chat bubble. */
    private static boolean looksLikeEnglishLeak(String reply) {
        if (reply == null || reply.isBlank()) return false;
        String t = reply.trim();
        if (t.length() < 40) return false;
        int latin = 0;
        int jp = 0;
        for (int i = 0; i < t.length(); ) {
            int cp = t.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isLetter(cp) && cp < 0x0080) latin++;
            Character.UnicodeBlock b = Character.UnicodeBlock.of(cp);
            if (b == Character.UnicodeBlock.HIRAGANA
                    || b == Character.UnicodeBlock.KATAKANA
                    || b == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS) {
                jp++;
            }
        }
        return latin > 80 && latin > jp * 3;
    }

    /**
     * Model (hoặc fallback cũ) hay trả mỗi câu "すみません、もう一度…" khi không hiểu —
     * với N5 learner thì không giúp gì, chỉ lặp vô hạn.
     */
    private static boolean isGenericClarifyLoop(String reply) {
        if (reply == null) return true;
        String t = reply.replaceAll("[\\s　。.!！?？…]+", "").trim();
        if (t.isEmpty()) return true;
        return t.equals("すみませんもう一度お願いします")
                || t.equals("もう一度お願いします")
                || t.equals("すみませんもう一度")
                || t.equals("もう一度言ってください")
                || t.equals("すみませんもう一度言ってください")
                || t.equals("よく聞こえませんでした");
    }

    /** Khi AI down / reply rỗng / loop clarify: lấy câu AI tiếp theo từ example_dialogue. */
    private String offlineFallbackReply(Scenario scenario, ConversationSession session, String userMessage) {
        List<ExampleDialogue> lines = dialogueLines(scenario);
        long assistantTurns = messageRepository.findBySessionIdOrderByCreatedAtAsc(session.getId()).stream()
                .filter(m -> "assistant".equals(m.getRole()))
                .count();
        List<ExampleDialogue> aiLines = lines.stream()
                .filter(d -> "ai".equalsIgnoreCase(d.getSpeaker()))
                .toList();
        if (!aiLines.isEmpty()) {
            // next AI line after current number of assistant turns
            int idx = (int) Math.min(assistantTurns, aiLines.size() - 1);
            // if first opening already used, prefer next line
            if (assistantTurns > 0 && aiLines.size() > 1) {
                idx = (int) Math.min(assistantTurns, aiLines.size() - 1);
            }
            String line = aiLines.get(idx).getContentJa();
            if (line != null && !line.isBlank() && !isGenericClarifyLoop(line)) {
                return line;
            }
        }
        // Contextual N5-friendly continuations by state name
        String stateName = session.getCurrentState() != null ? session.getCurrentState().getName() : "";
        if (stateName != null) {
            if (stateName.contains("Chào") || stateName.toLowerCase(Locale.ROOT).contains("greet")) {
                return "はじめまして。お名前は何ですか。";
            }
            if (stateName.contains("Trao đổi") || stateName.contains("thông tin")) {
                return "そうですか。どちらのご出身ですか。";
            }
            if (stateName.contains("Kết") || stateName.toLowerCase(Locale.ROOT).contains("end")) {
                return "今日はありがとうございました。またお話ししましょう。";
            }
        }
        if (userMessage != null && !userMessage.isBlank()) {
            return "そうですか。もっと教えてください。";
        }
        return "はい、わかりました。続けて話しましょう。";
    }

    private static class InvalidModelReply extends IllegalStateException {
        InvalidModelReply() { super("AI trả về nội dung không hợp lệ."); }
    }

    private AiModelReply parseReply(String raw) {
        AiModelReply fallback = new AiModelReply();
        fallback.setReply(raw);
        try {
            String cleaned = raw == null ? "" : raw.trim();
            // strip markdown fences
            cleaned = cleaned.replaceAll("(?s)```json\\s*", "").replaceAll("(?s)```\\s*", "").trim();
            String json = cleaned;
            Matcher m = JSON_BLOCK.matcher(cleaned);
            if (m.find()) {
                json = m.group();
            }
            AiModelReply parsed = objectMapper.readValue(json, AiModelReply.class);
            if (parsed.getReply() == null || parsed.getReply().isBlank()) {
                // model returned JSON without reply, or plain Japanese
                if (!cleaned.startsWith("{")) {
                    parsed.setReply(cleaned);
                } else {
                    throw new InvalidModelReply();
                }
            }
            if (parsed.getObjectivesMet() == null) {
                parsed.setObjectivesMet(new ArrayList<>());
            }
            return parsed;
        } catch (Exception e) {
            if (raw == null || raw.isBlank() || raw.contains("{") || raw.contains("```")
                    || !raw.matches("(?s).*[\\p{IsHiragana}\\p{IsKatakana}\\p{IsHan}].*")) {
                throw new InvalidModelReply();
            }
            // A genuine plain Japanese reply may be accepted; structured fragments may not.
            fallback.setReply(raw);
            fallback.setObjectivesMet(new ArrayList<>());
            return fallback;
        }
    }

    /**
     * Dual-writes active transcript to the TTL store. SQL remains the source
     * of truth until the Redis/runtime read path is enabled in a later phase.
     */
    private void rememberRuntimeMessage(ConversationSession session, String role, String content) {
        if (session == null || session.getId() == null) return;
        ConversationRuntimeState previous = runtimeStore.get(session.getId()).orElse(null);
        List<ConversationRuntimeMessage> messages = previous == null
                ? new ArrayList<>() : new ArrayList<>(previous.messages() == null ? List.of() : previous.messages());
        if(messages.isEmpty()) {
            // Rehydrate the durable transcript, including the message just saved.
            for(var message:messageRepository.findBySessionIdOrderByCreatedAtAsc(session.getId()))
                messages.add(new ConversationRuntimeMessage(message.getRole(),message.getContent(),
                        message.getCreatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()));
        } else messages.add(new ConversationRuntimeMessage(role, content, java.time.Instant.now()));
        Set<String> completed = previous == null || previous.completedGoalCodes() == null
                ? new LinkedHashSet<>() : new LinkedHashSet<>(previous.completedGoalCodes());
        String stateCode = session.getCurrentState() == null ? null : session.getCurrentState().getCode();
        session.setLastActivityAt(java.time.LocalDateTime.now());
        runtimeStore.put(new ConversationRuntimeState(
                session.getId(),
                session.getScenario() == null ? null : session.getScenario().getId(),
                stateCode,
                Set.copyOf(completed),
                List.copyOf(messages),
                java.time.Instant.now()));
    }

    private List<ExampleDialogue> dialogueLines(Scenario scenario) {
        List<ExampleDialogue> compact = scenarioContent.dialogues(scenario);
        return compact.isEmpty()
                ? exampleDialogueRepository.findByScenarioIdOrderByDisplayOrderAsc(scenario.getId())
                : compact;
    }

    private static BigDecimal scoreFromMistakes(int mistakes, int penalty) {
        return bd(Math.max(40, 100 - mistakes * penalty));
    }

    private static BigDecimal bd(double v) {
        return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP);
    }
}
