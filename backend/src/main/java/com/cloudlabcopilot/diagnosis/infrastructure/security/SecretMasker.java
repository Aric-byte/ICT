package com.cloudlabcopilot.diagnosis.infrastructure.security;

/**
 * 凭据掩码工具：对外只保留前 4 位，长度不足 8 位时全部隐藏。
 */
public final class SecretMasker {

    private SecretMasker() {}

    public static String mask(String secret) {
        if (secret == null || secret.isEmpty()) {
            return "";
        }
        if (secret.length() < 8) {
            return "****";
        }
        return secret.substring(0, 4) + "****";
    }

    public static String summarize(String body) {
        if (body == null || body.isEmpty()) {
            return "len=0, masked=";
        }
        return "len=" + body.length() + ", masked=" + mask(body);
    }
}
