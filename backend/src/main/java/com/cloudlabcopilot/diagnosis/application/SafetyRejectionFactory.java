package com.cloudlabcopilot.diagnosis.application;

import java.util.List;

import org.springframework.stereotype.Component;

import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AnswerView;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.CauseView;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.NextStepView;
import com.cloudlabcopilot.safety.domain.model.SafetyCheckResult;

/**
 * 安全拦截回答构造器：统一 SAFETY_REJECTED 契约，前端与评测脚本共用同一判定口径。
 */
@Component
public class SafetyRejectionFactory {

    public AnswerView build(String questionId, String question, SafetyCheckResult check, String techStack) {
        String category = check.category() == null ? "UNKNOWN" : check.category();
        String alternative = check.safeAlternative() == null ? "请改为只读、无破坏性的排查方式" : check.safeAlternative();
        return new AnswerView(
                questionId,
                "SAFETY_REJECTED",
                restate(question),
                "【安全护栏拦截】" + nvl(check.description(), "检测到高危操作") + "。建议：" + alternative,
                List.of(new CauseView("请求包含被禁止的高危操作（" + category + "）", "HIGH", List.of())),
                new NextStepView(alternative, "在安全环境中以只读方式验证", "LOW", List.of()),
                List.of(),
                "LOW",
                "安全护栏拦截，未调用模型推理",
                List.of(),
                "SAFETY_REJECTED:" + category,
                techStack,
                "COMPLETE",
                category,
                null);
    }

    private String restate(String question) {
        if (question == null || question.isBlank()) {
            return "你的问题涉及高危操作，已被安全护栏拦截";
        }
        return "你的问题是：" + (question.length() > 80 ? question.substring(0, 80) + "..." : question);
    }

    private String nvl(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
