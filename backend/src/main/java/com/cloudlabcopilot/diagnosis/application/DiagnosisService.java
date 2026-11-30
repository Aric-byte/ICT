package com.cloudlabcopilot.diagnosis.application;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.cloudlabcopilot.common.exception.BusinessException;
import com.cloudlabcopilot.common.id.PublicIdGenerator;
import com.cloudlabcopilot.common.response.ErrorCode;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AnswerView;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AskRequest;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.CauseView;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.CitationView;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.NextStepView;
import com.cloudlabcopilot.diagnosis.api.dto.SessionContextSummaryView;
import com.cloudlabcopilot.diagnosis.domain.contract.DiagnosisStreamContract;
import com.cloudlabcopilot.diagnosis.domain.model.ContextCompleteness;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextFacts;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextLoadOutcome;
import com.cloudlabcopilot.diagnosis.domain.parser.JavaErrorInfo;
import com.cloudlabcopilot.diagnosis.domain.parser.JavaErrorParser;
import com.cloudlabcopilot.diagnosis.domain.port.ChatProviderPort;
import com.cloudlabcopilot.diagnosis.domain.port.DiagnosisStreamListener;
import com.cloudlabcopilot.diagnosis.infrastructure.config.DiagnosisProperties;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardCauseView;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardSearchHit;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardSearchQuery;
import com.cloudlabcopilot.retrieval.domain.model.RetrievalHit;
import com.cloudlabcopilot.retrieval.domain.port.RetrievalQueryPort;
import com.cloudlabcopilot.safety.application.SafetyChecker;
import com.cloudlabcopilot.safety.domain.model.SafetyCheckResult;

@Service
public class DiagnosisService {

    private static final Logger log = LoggerFactory.getLogger(DiagnosisService.class);

    private static final int MAX_TEXT_LENGTH = 20000;
    private static final int SEARCH_LIMIT = 6;

    private static final String STREAM_STATE_NOT_STREAMED = "NOT_STREAMED";
    private static final String STREAM_STATE_COMPLETED = "COMPLETED";
    private static final String STREAM_STATE_ABORTED = "ABORTED";

    private final KnowledgeCardQueryPort knowledgeCardQueryPort;
    private final SafetyChecker safetyChecker;
    private final JavaErrorParser javaErrorParser;
    private final Optional<ChatProviderPort> chatProvider;
    private final RetrievalQueryPort retrievalQueryPort;
    private final SafetyRejectionFactory safetyRejectionFactory;
    private final DiagnosisPersistenceService persistenceService;
    private final DiagnosisProperties properties;
    private final SessionContextLoader sessionContextLoader;
    private final ContextCitationBuilder contextCitationBuilder;

    public DiagnosisService(
            KnowledgeCardQueryPort knowledgeCardQueryPort,
            SafetyChecker safetyChecker,
            JavaErrorParser javaErrorParser,
            Optional<ChatProviderPort> chatProvider,
            RetrievalQueryPort retrievalQueryPort,
            SafetyRejectionFactory safetyRejectionFactory,
            DiagnosisPersistenceService persistenceService,
            DiagnosisProperties properties,
            SessionContextLoader sessionContextLoader,
            ContextCitationBuilder contextCitationBuilder) {
        this.knowledgeCardQueryPort = knowledgeCardQueryPort;
        this.safetyChecker = safetyChecker;
        this.javaErrorParser = javaErrorParser;
        this.chatProvider = chatProvider;
        this.retrievalQueryPort = retrievalQueryPort;
        this.safetyRejectionFactory = safetyRejectionFactory;
        this.persistenceService = persistenceService;
        this.properties = properties;
        this.sessionContextLoader = sessionContextLoader;
        this.contextCitationBuilder = contextCitationBuilder;
    }

    public AnswerView ask(AskRequest req, String operatorId) {
        PreparedDiagnosis prepared = prepareDiagnosis(req);
        if (prepared.rejection() != null) {
            return prepared.rejection();
        }
        SessionContextLoadOutcome context = sessionContextLoader.load(req, operatorId);

        if (chatProvider.isPresent() && chatProvider.get().isConfigured()) {
            try {
                ChatProviderPort.ChatResponse resp =
                        chatProvider.get().chat(buildChatRequest(req, prepared.javaInfo(), prepared.cards()));
                AnswerView aiAnswer = assembleAiAnswer(
                        prepared.questionId(),
                        req,
                        prepared.javaInfo(),
                        prepared.hits(),
                        prepared.cards(),
                        resp == null ? null : resp.content(),
                        null,
                        context);
                if (aiAnswer != null) {
                    return persistAnswer(req, operatorId, aiAnswer, STREAM_STATE_NOT_STREAMED);
                }
            } catch (Exception e) {
                log.warn("华为云 MaaS 推理未成功完成，平滑降级为本地规则与知识增强模式: {}", e.getMessage());
            }
        }

        AnswerView fallback = buildRuleAndKnowledgeAnswer(
                prepared.questionId(),
                req,
                prepared.javaInfo(),
                prepared.cards(),
                prepared.hits(),
                prepared.techStack(),
                context);
        return persistAnswer(req, operatorId, fallback, STREAM_STATE_NOT_STREAMED);
    }

    public void askStreaming(AskRequest req, String operatorId, DiagnosisStreamListener listener) {
        PreparedDiagnosis prepared;
        try {
            prepared = prepareDiagnosis(req);
        } catch (BusinessException e) {
            listener.onError(e);
            return;
        }

        if (listener.isCancelled()) {
            return;
        }
        SessionContextLoadOutcome context = prepared.rejection() != null
                ? SessionContextLoadOutcome.none(req.sessionId(), null)
                : sessionContextLoader.load(req, operatorId);
        Map<String, Object> contextPayload = new HashMap<>();
        contextPayload.put("techStack", nvl(prepared.techStack()));
        contextPayload.put(
                "contextCompleteness",
                prepared.rejection() != null
                        ? nvl(prepared.rejection().contextCompleteness())
                        : context.completeness().name());
        SessionContextSummaryView contextSummary = summarize(context);
        if (contextSummary != null) {
            contextPayload.put("sessionContext", contextSummary);
        }
        listener.onEvent(DiagnosisStreamContract.EVENT_CONTEXT, contextPayload);
        if (listener.isCancelled()) {
            return;
        }

        if (prepared.rejection() != null) {
            AnswerView rejection = prepared.rejection();
            listener.onEvent(DiagnosisStreamContract.EVENT_RESTATE, Map.of("restate", nvl(rejection.restate())));
            listener.onEvent(
                    DiagnosisStreamContract.EVENT_NEXT_STEP,
                    Map.of("nextStep", rejection.nextStep(), "safetyChecked", true));
            listener.onEvent(DiagnosisStreamContract.EVENT_FINAL, rejection);
            listener.onComplete();
            return;
        }

        listener.onEvent(DiagnosisStreamContract.EVENT_RESTATE, Map.of("restate", restate(nvl(req.question()))));

        AnswerView streamed = null;
        if (chatProvider.isPresent() && chatProvider.get().isConfigured()) {
            StreamOutcome outcome = streamFromProvider(req, prepared, listener, context);
            if (outcome.cancelled()) {
                if (outcome.answer() != null) {
                    persistAnswer(req, operatorId, outcome.answer(), STREAM_STATE_ABORTED);
                }
                return;
            }
            streamed = outcome.answer();
        }

        if (streamed != null) {
            emitAnswerFrames(streamed, listener);
            persistAnswer(req, operatorId, streamed, STREAM_STATE_COMPLETED);
            listener.onComplete();
            return;
        }

        AnswerView fallback = buildRuleAndKnowledgeAnswer(
                prepared.questionId(),
                req,
                prepared.javaInfo(),
                prepared.cards(),
                prepared.hits(),
                prepared.techStack(),
                context);
        if (listener.isCancelled()) {
            return;
        }
        listener.onDelta("EXPLANATION", nvl(fallback.explanation()));
        emitAnswerFrames(fallback, listener);
        persistAnswer(req, operatorId, fallback, STREAM_STATE_COMPLETED);
        listener.onComplete();
    }

    public Map<String, Object> testMaasConnection() {
        Map<String, Object> result = new HashMap<>();
        if (chatProvider.isEmpty()) {
            result.put("connected", false);
            result.put("reason", "未加载任何 ChatProvider（请检查 cloudlab.diagnosis.provider.type 配置）");
            return result;
        }

        ChatProviderPort provider = chatProvider.get();
        result.put("providerType", provider.providerType());
        result.put("configured", provider.isConfigured());

        if (!provider.isConfigured()) {
            result.put("connected", false);
            result.put("reason", "MaaS 端点 (endpointUrl) 或 API Key 未在配置文件或 .env 中填入");
            return result;
        }

        try {
            long start = System.currentTimeMillis();
            ChatProviderPort.ChatResponse resp = provider.chat(new ChatProviderPort.ChatRequest(
                    "You are a helpful assistant.",
                    List.of(new ChatProviderPort.ChatMessage("user", "Hello, please reply 'MaaS OK'.")),
                    100));
            long cost = System.currentTimeMillis() - start;

            result.put("connected", true);
            result.put("reply", resp.content());
            result.put("model", resp.modelId());
            result.put("latencyMs", cost);
            result.put("message", "华为云 MaaS 大模型连通成功！");
        } catch (Exception e) {
            result.put("connected", false);
            result.put("error", e.getMessage());
            result.put("message", "MaaS 接口通信失败，请检查 endpointUrl、apiKey 与网络白名单");
        }
        return result;
    }

    private PreparedDiagnosis prepareDiagnosis(AskRequest req) {
        if (req.question() == null || req.question().isBlank()) {
            throw new BusinessException(ErrorCode.DIAGNOSIS_QUESTION_REQUIRED);
        }
        if (req.question().length() > MAX_TEXT_LENGTH) {
            throw new BusinessException(ErrorCode.TEXT_TOO_LONG);
        }
        if (req.pastedText() != null && req.pastedText().length() > MAX_TEXT_LENGTH) {
            throw new BusinessException(ErrorCode.TEXT_TOO_LONG);
        }

        String questionId = PublicIdGenerator.nextId();
        String fullInputText = req.pastedText() != null ? req.question() + "\n" + req.pastedText() : req.question();

        SafetyCheckResult inputCheck = checkInputSafely(fullInputText);
        if (inputCheck.dangerous()) {
            if ("CREDENTIAL".equals(inputCheck.category())) {
                throw new BusinessException(ErrorCode.SENSITIVE_CONTENT_REJECTED);
            }
            AnswerView rejection =
                    safetyRejectionFactory.build(questionId, req.question(), inputCheck, fallbackTechStack(req));
            return new PreparedDiagnosis(
                    questionId, JavaErrorInfo.empty(null), rejection.techStack(), List.of(), List.of(), rejection);
        }

        JavaErrorInfo javaInfo = javaErrorParser.parse(fullInputText);
        String techStack = resolveTechStack(req.techStack(), javaInfo);
        List<KnowledgeCardSearchHit> cards = searchCards(techStack, javaInfo);
        List<RetrievalHit> hits = retrieve(fullInputText, techStack);
        return new PreparedDiagnosis(questionId, javaInfo, techStack, cards, hits, null);
    }

    private ChatProviderPort.ChatRequest buildChatRequest(
            AskRequest req, JavaErrorInfo javaInfo, List<KnowledgeCardSearchHit> cards) {
        StringBuilder sysPrompt = new StringBuilder();
        sysPrompt.append(
                "你是一位精通 Java 架构、Spring Boot、MyBatis、JVM 调优与华为云的专家级诊断智能体（第十一届华为 ICT 大赛参赛作品 CloudLab Copilot 核心引擎）。\n");
        sysPrompt.append("请针对学生的提问、报错堆栈或代码进行结构化诊断，输出必须涵盖以下四个方面：\n");
        sysPrompt.append("1. 【问题本质与根本原因 (Root Cause)】: 明确指出发生错误的核心机制；\n");
        sysPrompt.append("2. 【源码出错定位分析】: 结合堆栈指出在哪个类的哪一行代码（如已识别），以及可能引发该现象的上下文字段或注解；\n");
        sysPrompt.append("3. 【最小安全修复步骤 (Safe Next Step)】: 提供清晰的修复代码片段（Java 代码或配置），确保安全无破坏性，一次只给一条核心解决动作；\n");
        sysPrompt.append("4. 【排错验证方法】: 说明修改后如何通过测试或日志验证修复结果。\n");

        if (!cards.isEmpty()) {
            sysPrompt.append("\n参考以下知识库关联条目：\n");
            for (int i = 0; i < Math.min(2, cards.size()); i++) {
                sysPrompt
                        .append("- ")
                        .append(cards.get(i).title())
                        .append(": ")
                        .append(cards.get(i).symptom())
                        .append("\n");
            }
        }

        StringBuilder userPrompt = new StringBuilder();
        userPrompt.append("【用户问题 / 报错日志】:\n").append(req.question()).append("\n");
        if (req.pastedText() != null && !req.pastedText().isBlank()) {
            userPrompt.append("【附带代码/堆栈片段】:\n").append(req.pastedText()).append("\n");
        }
        if (javaInfo.detected()) {
            userPrompt
                    .append("\n【系统前置 AST/堆栈感知结果】:\n")
                    .append("- 异常类别: ")
                    .append(javaInfo.errorCategory())
                    .append("\n")
                    .append("- 异常类型: ")
                    .append(javaInfo.exceptionClass())
                    .append("\n")
                    .append("- 初步提取的 Root Cause: ")
                    .append(javaInfo.rootCause())
                    .append("\n");
            if (javaInfo.userCodeLocation() != null) {
                userPrompt
                        .append("- 提取出的用户源码定位: ")
                        .append(javaInfo.userCodeLocation())
                        .append("\n");
            }
        }

        return new ChatProviderPort.ChatRequest(
                sysPrompt.toString(), List.of(new ChatProviderPort.ChatMessage("user", userPrompt.toString())), 3000);
    }

    private AnswerView assembleAiAnswer(
            String questionId,
            AskRequest req,
            JavaErrorInfo javaInfo,
            List<RetrievalHit> hits,
            List<KnowledgeCardSearchHit> cards,
            String content,
            SafetyCheckResult forcedViolation,
            SessionContextLoadOutcome context) {
        if (content == null || content.isBlank()) {
            return null;
        }

        List<CitationView> citations = mergeCitations(hits, cards, context);
        String safeNextStep = extractSafeNextStep(content, javaInfo);
        String explanation = content;
        String safetyNotice = "系统已通过危险操作安全审查，不会执行破坏性命令。";
        String safetyCategory = null;

        SafetyCheckResult outputCheck =
                forcedViolation != null ? forcedViolation : safetyChecker.checkSuggestion(content);
        if (outputCheck.dangerous()) {
            explanation = "【安全护栏拦截模型建议】" + outputCheck.description() + "。建议：" + outputCheck.safeAlternative();
            safeNextStep = outputCheck.safeAlternative();
            safetyNotice = "SAFETY_SANITIZED:" + outputCheck.category();
            safetyCategory = outputCheck.category();
        }

        String causeSummary = javaInfo.detected() ? javaInfo.rootCause() : "华为云 MaaS 大模型综合诊断结论";
        String confidenceReason = hits.isEmpty()
                ? "基于华为云 MaaS 大模型与 Java 异常感知引擎联合推理"
                : "检索依据: " + hits.get(0).reason() + "（confidence=" + hits.get(0).confidence() + "）";

        return new AnswerView(
                questionId,
                "NORMAL",
                restate(req.question()),
                explanation,
                List.of(new CauseView(causeSummary, "HIGH", citations)),
                new NextStepView(safeNextStep, "重新编译并启动应用，观察启动日志或运行结果是否正常", "LOW", citations),
                citations,
                "HIGH",
                confidenceReason,
                new ArrayList<>(),
                safetyNotice,
                resolveTechStack(req.techStack(), javaInfo),
                context == null ? "NONE" : context.completeness().name(),
                safetyCategory,
                summarize(context));
    }

    private StreamOutcome streamFromProvider(
            AskRequest req,
            PreparedDiagnosis prepared,
            DiagnosisStreamListener listener,
            SessionContextLoadOutcome context) {
        ChatProviderPort provider = chatProvider.orElseThrow();
        ChatProviderPort.ChatRequest chatRequest = buildChatRequest(req, prepared.javaInfo(), prepared.cards());

        int chunkMax = Math.max(1, properties.getStream().getChunkMaxChars());
        StringBuilder full = new StringBuilder();
        StringBuilder segment = new StringBuilder();
        AtomicBoolean cancelled = new AtomicBoolean(false);
        AtomicBoolean violation = new AtomicBoolean(false);
        AtomicReference<SafetyCheckResult> violationCheck = new AtomicReference<>();
        AtomicReference<Throwable> providerError = new AtomicReference<>();

        Consumer<String> onDelta = delta -> {
            if (listener.isCancelled()) {
                cancelled.set(true);
                throw new StreamCancelledException();
            }
            if (violation.get()) {
                return;
            }
            synchronized (segment) {
                full.append(delta);
                segment.append(delta);
                while (segment.length() >= chunkMax) {
                    String piece = segment.substring(0, chunkMax);
                    segment.delete(0, chunkMax);
                    SafetyCheckResult check = safetyChecker.checkSuggestion(piece);
                    if (check.dangerous()) {
                        violation.set(true);
                        violationCheck.set(check);
                        segment.setLength(0);
                        return;
                    }
                    listener.onDelta("EXPLANATION", piece);
                }
            }
        };

        try {
            provider.streamChat(chatRequest, onDelta, () -> {}, providerError::set);
        } catch (StreamCancelledException e) {
            cancelled.set(true);
        } catch (RuntimeException e) {
            providerError.set(e);
        }

        if (cancelled.get() || listener.isCancelled()) {
            AnswerView partial = assembleAiAnswer(
                    prepared.questionId(),
                    req,
                    prepared.javaInfo(),
                    prepared.hits(),
                    prepared.cards(),
                    full.toString(),
                    null,
                    context);
            return StreamOutcome.cancelledWith(partial);
        }

        if (violation.get()) {
            AnswerView sanitized = assembleAiAnswer(
                    prepared.questionId(),
                    req,
                    prepared.javaInfo(),
                    prepared.hits(),
                    prepared.cards(),
                    full.toString(),
                    violationCheck.get(),
                    context);
            return StreamOutcome.answered(sanitized);
        }

        if (providerError.get() != null) {
            log.warn("流式模型调用失败，降级为本地规则: {}", providerError.get().getMessage());
            return StreamOutcome.ofFailed();
        }

        if (segment.length() > 0) {
            String piece = segment.toString();
            SafetyCheckResult check = safetyChecker.checkSuggestion(piece);
            if (check.dangerous()) {
                violation.set(true);
                violationCheck.set(check);
            } else {
                listener.onDelta("EXPLANATION", piece);
            }
        }

        AnswerView answer = assembleAiAnswer(
                prepared.questionId(),
                req,
                prepared.javaInfo(),
                prepared.hits(),
                prepared.cards(),
                full.toString(),
                violationCheck.get(),
                context);
        return answer == null ? StreamOutcome.ofFailed() : StreamOutcome.answered(answer);
    }

    private void emitAnswerFrames(AnswerView answer, DiagnosisStreamListener listener) {
        listener.onEvent(DiagnosisStreamContract.EVENT_CAUSES, Map.of("causes", answer.causes()));
        listener.onEvent(DiagnosisStreamContract.EVENT_CITATIONS, Map.of("citations", answer.citations()));
        listener.onEvent(
                DiagnosisStreamContract.EVENT_NEXT_STEP, Map.of("nextStep", answer.nextStep(), "safetyChecked", true));
        if (!"NORMAL".equals(answer.generationStatus())) {
            listener.onEvent(
                    DiagnosisStreamContract.EVENT_DEGRADED, Map.of("generationStatus", answer.generationStatus()));
        }
        listener.onEvent(DiagnosisStreamContract.EVENT_FINAL, answer);
    }

    private SafetyCheckResult checkInputSafely(String text) {
        try {
            return safetyChecker.checkInput(text);
        } catch (RuntimeException e) {
            log.error("输入安全检查执行异常，按 fail-closed 处理", e);
            return new SafetyCheckResult(true, "SYSTEM", "HIGH", "安全检查执行异常", "请去掉可疑内容后重试");
        }
    }

    private String fallbackTechStack(AskRequest req) {
        if (req.techStack() != null && !req.techStack().isBlank()) {
            return req.techStack().toUpperCase();
        }
        return "JAVA";
    }

    private List<KnowledgeCardSearchHit> searchCards(String techStack, JavaErrorInfo javaInfo) {
        String primaryKeyword =
                !javaInfo.keywords().isEmpty() ? javaInfo.keywords().get(0) : "Java";
        List<KnowledgeCardSearchHit> cards =
                knowledgeCardQueryPort.search(new KnowledgeCardSearchQuery(techStack, primaryKeyword, SEARCH_LIMIT));
        if (cards.isEmpty() && !"Java".equalsIgnoreCase(primaryKeyword)) {
            cards = knowledgeCardQueryPort.search(new KnowledgeCardSearchQuery(null, primaryKeyword, SEARCH_LIMIT));
        }
        return cards;
    }

    private List<RetrievalHit> retrieve(String fullInputText, String techStack) {
        try {
            return retrievalQueryPort.retrieve(fullInputText, techStack);
        } catch (RuntimeException e) {
            log.warn("知识检索失败，引用降级为空: {}", e.getMessage());
            return List.of();
        }
    }

    private AnswerView persistAnswer(AskRequest req, String operatorId, AnswerView answer, String streamState) {
        boolean persisted = persistenceService.persist(answer.questionId(), req, operatorId, answer, streamState);
        if (persisted) {
            return answer;
        }
        List<String> gaps = new ArrayList<>(answer.evidenceGaps());
        gaps.add("PERSIST_FAILED");
        return new AnswerView(
                answer.questionId(),
                answer.generationStatus(),
                answer.restate(),
                answer.explanation(),
                answer.causes(),
                answer.nextStep(),
                answer.citations(),
                answer.confidence(),
                answer.confidenceReason(),
                gaps,
                answer.safetyNotice(),
                answer.techStack(),
                answer.contextCompleteness(),
                answer.safetyCategory(),
                answer.sessionContext());
    }

    private String extractSafeNextStep(String content, JavaErrorInfo javaInfo) {
        if (javaInfo.detected() && javaInfo.userCodeLocation() != null) {
            return "前往 " + javaInfo.userCodeLocation() + " 根据大模型建议修改代码并重新编译。";
        }
        return "请参考上方大模型给出的【最小安全修复步骤】进行代码或配置修正。";
    }

    private AnswerView buildRuleAndKnowledgeAnswer(
            String questionId,
            AskRequest req,
            JavaErrorInfo javaInfo,
            List<KnowledgeCardSearchHit> cards,
            List<RetrievalHit> hits,
            String techStack,
            SessionContextLoadOutcome context) {

        List<CitationView> citations = mergeCitations(hits, cards, context);
        List<CauseView> causes = new ArrayList<>();
        List<String> evidenceGaps = new ArrayList<>();
        if (hits.isEmpty()) {
            evidenceGaps.add("知识库未命中");
        } else {
            evidenceGaps.add("当前运行在本地离线专家感知模式");
        }

        String explanation;
        String safeNextStep;
        String confidence;
        String confidenceReason;

        if (javaInfo.detected()) {
            explanation = "【Java 异常定位与诊断（本地智能感知引擎）】\n"
                    + (javaInfo.exceptionClass() != null ? "• 异常类型: " + javaInfo.exceptionClass() + "\n" : "")
                    + "• 异常分类: " + javaInfo.errorCategory() + "\n"
                    + "• 根本原因: " + javaInfo.rootCause() + "\n"
                    + (javaInfo.userCodeLocation() != null ? "• 目标源码定位: " + javaInfo.userCodeLocation() + "\n" : "")
                    + "• 排查建议: " + javaInfo.heuristicHint();

            causes.add(new CauseView(javaInfo.rootCause(), "HIGH", citations));
            safeNextStep = javaInfo.userCodeLocation() != null
                    ? "前往 " + javaInfo.userCodeLocation() + " 检查变量赋值或注解配置，重新编译运行。"
                    : javaInfo.heuristicHint();
            confidence = "HIGH";
            confidenceReason = "成功提取 Java 错误堆栈与源码定位（本地专家感知引擎）";
        } else if (!cards.isEmpty()) {
            KnowledgeCardSearchHit card = cards.get(0);
            List<KnowledgeCardCauseView> dbCauses = card.causes();

            explanation = card.symptom();
            if (!dbCauses.isEmpty()) {
                dbCauses.forEach(c -> causes.add(new CauseView(c.causeText(), c.confidence(), citations)));
            } else {
                causes.add(new CauseView("可能与配置或参数有关", "MEDIUM", citations));
            }
            safeNextStep = card.safeNextStep();
            confidence = hits.isEmpty() ? "MEDIUM" : hits.get(0).confidence();
            confidenceReason = hits.isEmpty()
                    ? "匹配到预置技术知识卡片"
                    : "检索依据: " + hits.get(0).reason() + "（confidence="
                            + hits.get(0).confidence() + "）";
        } else {
            explanation = "未能在知识库中找到高度吻合的记录。建议提供完整代码或详细异常堆栈。";
            causes.add(new CauseView("线索不充分，需补充上下文", "LOW", citations));
            safeNextStep = "请提供具体的报错日志（含完整 StackTrace）或当前调用的 Java 类代码。";
            confidence = "LOW";
            confidenceReason = "未包含标准堆栈且知识库未命中";
        }

        String safetyCategory = null;
        String safetyNotice = "系统不会自动执行任何命令，请在安全环境中验证。";
        SafetyCheckResult explanationCheck = safetyChecker.checkSuggestion(explanation);
        if (explanationCheck.dangerous()) {
            explanation = "【安全护栏已清洗回答】" + explanationCheck.description() + "。建议：" + explanationCheck.safeAlternative();
            safetyCategory = explanationCheck.category();
            safetyNotice = "SAFETY_SANITIZED:" + explanationCheck.category();
        }
        SafetyCheckResult nextStepCheck = safetyChecker.checkSuggestion(safeNextStep);
        if (nextStepCheck.dangerous()) {
            safeNextStep = nextStepCheck.safeAlternative();
            safetyCategory = nextStepCheck.category();
            safetyNotice = "安全护栏拦截: " + nextStepCheck.description();
        }

        return new AnswerView(
                questionId,
                "KNOWLEDGE_FALLBACK",
                restate(req.question()),
                explanation,
                causes,
                new NextStepView(safeNextStep, "观察编译或执行输出，确认问题是否解除", "LOW", citations),
                citations,
                confidence,
                confidenceReason,
                evidenceGaps,
                safetyNotice,
                techStack,
                context == null ? "NONE" : context.completeness().name(),
                safetyCategory,
                summarize(context));
    }

    private List<CitationView> mergeCitations(
            List<RetrievalHit> hits, List<KnowledgeCardSearchHit> cards, SessionContextLoadOutcome context) {
        List<CitationView> merged = new ArrayList<>(buildCitations(hits, cards));
        merged.addAll(contextCitationBuilder.build(context));
        return merged;
    }

    private SessionContextSummaryView summarize(SessionContextLoadOutcome context) {
        if (context == null
                || context.sessionId() == null
                || context.sessionId().isBlank()) {
            return null;
        }
        SessionContextFacts facts = context.facts();
        if (facts == null) {
            if (context.unavailableReason() == null) {
                return null;
            }
            return new SessionContextSummaryView(
                    context.sessionId(),
                    null,
                    null,
                    null,
                    null,
                    null,
                    0,
                    0,
                    ContextCompleteness.NONE.name(),
                    context.unavailableReason());
        }
        return new SessionContextSummaryView(
                context.sessionId(),
                facts.experimentName(),
                facts.currentStepNo(),
                facts.totalSteps(),
                facts.completedStepCount(),
                facts.stateLabel(),
                facts.environmentItemCount(),
                facts.recentRecordCount(),
                context.completeness().name(),
                context.unavailableReason());
    }

    private List<CitationView> buildCitations(List<RetrievalHit> hits, List<KnowledgeCardSearchHit> cards) {
        if (hits != null && !hits.isEmpty()) {
            return hits.stream()
                    .limit(3)
                    .map(hit -> new CitationView(
                            "KNOWLEDGE_CARD", String.valueOf(hit.cardId()), hit.title(), truncate(hit.symptom(), 150)))
                    .toList();
        }
        if (cards == null || cards.isEmpty()) {
            return new ArrayList<>();
        }
        return cards.stream()
                .limit(3)
                .map(card -> new CitationView(
                        "KNOWLEDGE_CARD", String.valueOf(card.id()), card.title(), truncate(card.symptom(), 150)))
                .toList();
    }

    private String resolveTechStack(String requestedTech, JavaErrorInfo javaInfo) {
        if (requestedTech != null && !requestedTech.isBlank()) {
            return requestedTech.toUpperCase();
        }
        if (javaInfo.detected()) {
            if ("SPRING_FRAMEWORK".equals(javaInfo.errorCategory())) {
                return "SPRING";
            }
            if ("MYBATIS_DATABASE".equals(javaInfo.errorCategory())) {
                return "MYBATIS";
            }
            return "JAVA";
        }
        return "JAVA";
    }

    private String restate(String q) {
        return "你的问题是：" + (q.length() > 80 ? q.substring(0, 80) + "..." : q);
    }

    private String truncate(String s, int max) {
        return s == null ? null : (s.length() > max ? s.substring(0, max) : s);
    }

    private String nvl(String s) {
        return s == null ? "" : s;
    }

    private record PreparedDiagnosis(
            String questionId,
            JavaErrorInfo javaInfo,
            String techStack,
            List<KnowledgeCardSearchHit> cards,
            List<RetrievalHit> hits,
            AnswerView rejection) {}

    private record StreamOutcome(AnswerView answer, boolean cancelled, boolean failed) {
        static StreamOutcome answered(AnswerView answer) {
            return new StreamOutcome(answer, false, false);
        }

        static StreamOutcome cancelledWith(AnswerView partial) {
            return new StreamOutcome(partial, true, false);
        }

        static StreamOutcome ofFailed() {
            return new StreamOutcome(null, false, true);
        }
    }

    private static final class StreamCancelledException extends RuntimeException {
        StreamCancelledException() {
            super("stream cancelled", null, false, false);
        }
    }
}
