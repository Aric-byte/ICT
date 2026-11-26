package com.cloudlabcopilot.common.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.cloudlabcopilot.common.exception.BusinessException;
import com.cloudlabcopilot.common.response.ErrorCode;
import com.cloudlabcopilot.lab.domain.model.Difficulty;
import com.cloudlabcopilot.lab.domain.model.PreconditionLevel;
import com.cloudlabcopilot.lab.domain.model.PreconditionType;
import com.cloudlabcopilot.lab.domain.model.TechStack;

@DisplayName("枚举安全解析器")
class EnumValueParserTest {

    @Test
    @DisplayName("四类实验枚举合法值均可解析")
    void parsesAllValidValues() {
        assertThat(EnumValueParser.parse(TechStack.class, "OPEN_GAUSS", "techStack"))
                .isEqualTo(TechStack.OPEN_GAUSS);
        assertThat(EnumValueParser.parse(Difficulty.class, "BEGINNER", "difficulty"))
                .isEqualTo(Difficulty.BEGINNER);
        assertThat(EnumValueParser.parse(PreconditionType.class, "ENV", "type")).isEqualTo(PreconditionType.ENV);
        assertThat(EnumValueParser.parse(PreconditionLevel.class, "REQUIRED", "level"))
                .isEqualTo(PreconditionLevel.REQUIRED);
    }

    @Test
    @DisplayName("非法 techStack 返回 INVALID_ENUM_VALUE 且消息含候选值")
    void rejectsInvalidTechStack() {
        assertThatThrownBy(() -> EnumValueParser.parse(TechStack.class, "JAVA", "techStack"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("techStack")
                .hasMessageContaining("OPEN_GAUSS")
                .satisfies(ex ->
                        assertThat(((BusinessException) ex).getErrorCode()).isEqualTo(ErrorCode.INVALID_ENUM_VALUE));
    }

    @Test
    @DisplayName("非法 difficulty 返回 INVALID_ENUM_VALUE")
    void rejectsInvalidDifficulty() {
        assertThatThrownBy(() -> EnumValueParser.parse(Difficulty.class, "EXPERT", "difficulty"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("difficulty")
                .hasMessageContaining("BEGINNER");
    }

    @Test
    @DisplayName("非法 preconditionType 返回 INVALID_ENUM_VALUE")
    void rejectsInvalidPreconditionType() {
        assertThatThrownBy(() -> EnumValueParser.parse(PreconditionType.class, "TIME", "type"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("KNOWLEDGE");
    }

    @Test
    @DisplayName("非法 preconditionLevel 返回 INVALID_ENUM_VALUE")
    void rejectsInvalidPreconditionLevel() {
        assertThatThrownBy(() -> EnumValueParser.parse(PreconditionLevel.class, "MUST", "level"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("RECOMMENDED");
    }

    @Test
    @DisplayName("空值与空白值返回 FIELD_REQUIRED")
    void rejectsBlankValue() {
        assertThatThrownBy(() -> EnumValueParser.parse(Difficulty.class, "  ", "difficulty"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex ->
                        assertThat(((BusinessException) ex).getErrorCode()).isEqualTo(ErrorCode.FIELD_REQUIRED));
    }

    @Test
    @DisplayName("小写与首尾空白可容错解析")
    void parsesCaseInsensitivelyWithTrim() {
        assertThat(EnumValueParser.parse(Difficulty.class, " intermediate ", "difficulty"))
                .isEqualTo(Difficulty.INTERMEDIATE);
    }

    @Test
    @DisplayName("null 值返回 FIELD_REQUIRED")
    void rejectsNullValue() {
        assertThatThrownBy(() -> EnumValueParser.parse(TechStack.class, null, "techStack"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex ->
                        assertThat(((BusinessException) ex).getErrorCode()).isEqualTo(ErrorCode.FIELD_REQUIRED));
    }
}
