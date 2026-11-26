package com.cloudlabcopilot.common.validation;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

import com.cloudlabcopilot.common.exception.BusinessException;
import com.cloudlabcopilot.common.response.ErrorCode;

/**
 * 枚举安全解析器。
 *
 * <p>将外部字符串入参转换为枚举，非法值统一返回 {@link ErrorCode#INVALID_ENUM_VALUE}，避免 500。
 */
public final class EnumValueParser {

    private EnumValueParser() {}

    /**
     * 解析枚举取值，空值与非法值均转换为业务异常。
     *
     * @param enumType 目标枚举类型
     * @param raw 原始字符串
     * @param field 字段名，用于错误提示
     * @return 解析后的枚举
     */
    public static <E extends Enum<E>> E parse(Class<E> enumType, String raw, String field) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessException(ErrorCode.FIELD_REQUIRED, field + " 不能为空");
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        try {
            return Enum.valueOf(enumType, normalized);
        } catch (IllegalArgumentException e) {
            String candidates =
                    Arrays.stream(enumType.getEnumConstants()).map(Enum::name).collect(Collectors.joining(", "));
            throw new BusinessException(ErrorCode.INVALID_ENUM_VALUE, field + " 取值不合法，候选值：" + candidates);
        }
    }
}
