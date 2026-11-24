package com.cloudlabcopilot.diagnosis.application;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import com.cloudlabcopilot.common.exception.BusinessException;
import com.cloudlabcopilot.common.id.PublicIdGenerator;
import com.cloudlabcopilot.common.response.ErrorCode;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AnswerView;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AskRequest;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.CauseView;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.CitationView;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.NextStepView;
import com.cloudlabcopilot.diagnosis.domain.parser.JavaErrorInfo;
import com.cloudlabcopilot.diagnosis.domain.parser.JavaErrorParser;
import com.cloudlabcopilot.diagnosis.domain.port.ChatProviderPort;
import com.cloudlabcopilot.knowledge.infrastructure.entity.KnowledgeCardCauseEntity;
import com.cloudlabcopilot.knowledge.infrastructure.entity.KnowledgeCardEntity;
import com.cloudlabcopilot.knowledge.infrastructure.mapper.KnowledgeCardCauseMapper;
import com.cloudlabcopilot.knowledge.infrastructure.mapper.KnowledgeCardMapper;
import com.cloudlabcopilot.safety.application.SafetyChecker;
import com.cloudlabcopilot.safety.domain.model.SafetyCheckResult;

@Service
public class DiagnosisService {

    private static final Logger log = LoggerFactory.getLogger(DiagnosisService.class);

    private final KnowledgeCardMapper cardMapper;
    private final KnowledgeCardCauseMapper causeMapper;
    private final SafetyChecker safetyChecker;
    private final JavaErrorParser javaErrorParser;
    private final Optional<ChatProviderPort> chatProvider;

    @Autowired
    public DiagnosisService(
            KnowledgeCardMapper cardMapper,
            KnowledgeCardCauseMapper causeMapper,
            SafetyChecker safetyChecker,
            JavaErrorParser javaErrorParser,
            Optional<ChatProviderPort> chatProvider) {
        this.cardMapper = cardMapper;
        this.causeMapper = causeMapper;
        this.safetyChecker = safetyChecker;
        this.javaErrorParser = javaErrorParser;
        this.chatProvider = chatProvider;
    }

    @Transactional(readOnly = true)
    public AnswerView ask(AskRequest req) {
        if (req.question() == null || req.question().isBlank()) {
            throw new BusinessException(ErrorCode.DIAGNOSIS_QUESTION_REQUIRED);
        }
        if (req.question().length() > 20000) {
            throw new BusinessException(ErrorCode.TEXT_TOO_LONG);
        }

        // 1. 安全护栏：输入敏感信息与凭据检查
        SafetyCheckResult inputCheck = safetyChecker.checkInput(req.question());
        if (inputCheck.dangerous() && "CREDENTIAL".equals(inputCheck.category())) {
            throw new BusinessException(ErrorCode.SENSITIVE_CONTENT_REJECTED);
        }

        String questionId = PublicIdGenerator.nextId();
        String fullInputText = req.question() + (req.pastedText() != null ? "\n" + req.pastedText() : "");

        // 2. Java 专属语义与堆栈感知解析
        JavaErrorInfo javaInfo = javaErrorParser.parse(fullInputText);

        // 3. 确定技术栈与关键词检索
        String techStack = resolveTechStack(req.techStack(), javaInfo);
        String primaryKeyword =
                !javaInfo.keywords().isEmpty() ? javaInfo.keywords().get(0) : "Java";
        String likeQuery = "%" + primaryKeyword + "%";

        List<KnowledgeCardEntity> cards = cardMapper.search(techStack, primaryKeyword, likeQuery);
        if (cards.isEmpty() && !"Java".equalsIgnoreCase(primaryKeyword)) {
            cards = cardMapper.search(null, primaryKeyword, likeQuery);
        }

        // 4. 尝试通过华为云 MaaS / 大模型进行深度推理
        if (chatProvider.isPresent() && chatProvider.get().isConfigured()) {
            try {
                AnswerView aiAnswer = tryAiDiagnosis(questionId, req, javaInfo, cards, techStack);
                if (aiAnswer != null) {
                    return aiAnswer;
                }
            } catch (Exception e) {
                log.warn("华为云 MaaS 推理未成功完成，平滑降级为本地规则与知识增强模式: {}", e.getMessage());
            }
        }

        // 5. 规则与知识库增强诊断（本地高可用引擎兜底）
        return buildRuleAndKnowledgeAnswer(questionId, req, javaInfo, cards, techStack);
    }

    /**
     * 华为云 MaaS 连通性测试接口
     */
    public Map<String, Object> testMaasConnection() {
        Map<String, Object> result = new HashMap<>();
        if (chatProvider.isEmpty()) {
            result.put("connected", false);
            result.put("reason", "未加载任何 ChatProvider（请检查 spring.cloudlab.diagnosis.provider.type 配置）");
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

    private AnswerView tryAiDiagnosis(
            String questionId,
            AskRequest req,
            JavaErrorInfo javaInfo,
            List<KnowledgeCardEntity> cards,
            String techStack) {

        ChatProviderPort provider = chatProvider.orElseThrow();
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
                        .append(cards.get(i).getTitle())
                        .append(": ")
                        .append(cards.get(i).getSymptom())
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

        ChatProviderPort.ChatResponse resp = provider.chat(new ChatProviderPort.ChatRequest(
                sysPrompt.toString(), List.of(new ChatProviderPort.ChatMessage("user", userPrompt.toString())), 3000));

        if (resp != null && resp.content() != null && !resp.content().isBlank()) {
            List<CitationView> citations = buildCitations(cards);
            String safeNextStep = extractSafeNextStep(resp.content(), javaInfo);

            SafetyCheckResult nextStepCheck = safetyChecker.checkSuggestion(resp.content());
            if (nextStepCheck.dangerous()) {
                safeNextStep = nextStepCheck.safeAlternative();
            }

            String causeSummary = javaInfo.detected() ? javaInfo.rootCause() : "华为云 MaaS 大模型综合诊断结论";

            return new AnswerView(
                    questionId,
                    "NORMAL",
                    restate(req.question()),
                    resp.content(),
                    List.of(new CauseView(causeSummary, "HIGH", citations)),
                    new NextStepView(safeNextStep, "重新编译并启动应用，观察启动日志或运行结果是否正常", "LOW", citations),
                    citations,
                    "HIGH",
                    "基于华为云 MaaS 大模型与 Java 异常感知引擎联合推理",
                    new ArrayList<>(),
                    nextStepCheck.dangerous() ? "安全护栏提醒: " + nextStepCheck.description() : "系统已通过危险操作安全审查，不会执行破坏性命令。",
                    techStack,
                    javaInfo.detected() ? "COMPLETE" : "PARTIAL");
        }
        return null;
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
            List<KnowledgeCardEntity> cards,
            String techStack) {

        List<CitationView> citations = buildCitations(cards);
        List<CauseView> causes = new ArrayList<>();

        String explanation;
        String safeNextStep;
        String confidence;
        String confidenceReason;

        if (javaInfo.detected()) {
            explanation = "【Java 异常定位与诊断（本地智能感知引擎）】\n"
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
            KnowledgeCardEntity card = cards.get(0);
            List<KnowledgeCardCauseEntity> dbCauses =
                    causeMapper.selectList(new LambdaQueryWrapper<KnowledgeCardCauseEntity>()
                            .eq(KnowledgeCardCauseEntity::getCardId, card.getId())
                            .orderByAsc(KnowledgeCardCauseEntity::getSortNo));

            explanation = card.getSymptom();
            if (!dbCauses.isEmpty()) {
                dbCauses.forEach(c -> causes.add(new CauseView(c.getCauseText(), c.getConfidence(), citations)));
            } else {
                causes.add(new CauseView("可能与配置或参数有关", "MEDIUM", citations));
            }
            safeNextStep = card.getSafeNextStep();
            confidence = "MEDIUM";
            confidenceReason = "匹配到预置技术知识卡片";
        } else {
            explanation = "未能在知识库中找到高度吻合的记录。建议提供完整代码或详细异常堆栈。";
            causes.add(new CauseView("线索不充分，需补充上下文", "LOW", citations));
            safeNextStep = "请提供具体的报错日志（含完整 StackTrace）或当前调用的 Java 类代码。";
            confidence = "LOW";
            confidenceReason = "未包含标准堆栈且知识库未命中";
        }

        SafetyCheckResult nextStepCheck = safetyChecker.checkSuggestion(safeNextStep);
        if (nextStepCheck.dangerous()) {
            safeNextStep = nextStepCheck.safeAlternative();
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
                javaInfo.detected() ? List.of("当前运行在本地离线专家感知模式") : List.of("缺少完整异常堆栈"),
                nextStepCheck.dangerous() ? "安全护栏拦截: " + nextStepCheck.description() : "系统不会自动执行任何命令，请在安全环境中验证。",
                techStack,
                javaInfo.detected() ? "COMPLETE" : "PARTIAL");
    }

    private List<CitationView> buildCitations(List<KnowledgeCardEntity> cards) {
        if (cards == null || cards.isEmpty()) {
            return new ArrayList<>();
        }
        return cards.stream()
                .limit(3)
                .map(card -> new CitationView(
                        "KNOWLEDGE_CARD",
                        String.valueOf(card.getId()),
                        card.getTitle(),
                        truncate(card.getSymptom(), 150)))
                .toList();
    }

    private String resolveTechStack(String requestedTech, JavaErrorInfo javaInfo) {
        if (requestedTech != null && !requestedTech.isBlank()) {
            return requestedTech.toUpperCase();
        }
        if (javaInfo.detected()) {
            if ("SPRING_FRAMEWORK".equals(javaInfo.errorCategory())) return "SPRING";
            if ("MYBATIS_DATABASE".equals(javaInfo.errorCategory())) return "MYBATIS";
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
}
