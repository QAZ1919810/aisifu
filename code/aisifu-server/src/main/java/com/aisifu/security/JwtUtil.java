package com.aisifu.security;

import com.aisifu.common.BizException;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 极简 JWT 实现（HS256，标准三段式），只用 JDK，避免引入额外依赖。
 * token 结构：base64url(header).base64url(payload).base64url(hmac)
 */
public final class JwtUtil {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Base64.Encoder ENC = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DEC = Base64.getUrlDecoder();
    private static final String HEADER = ENC.encodeToString(
            "{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));

    private JwtUtil() {
    }

    public static String create(Long userId, String secret, long expireSeconds) {
        long now = System.currentTimeMillis() / 1000;
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("uid", userId);
        payload.put("iat", now);
        payload.put("exp", now + expireSeconds);
        try {
            String body = ENC.encodeToString(MAPPER.writeValueAsBytes(payload));
            String signing = HEADER + "." + body;
            return signing + "." + sign(signing, secret);
        } catch (Exception e) {
            throw new BizException(500, "签发令牌失败");
        }
    }

    public static Long parse(String token, String secret) {
        if (token == null || token.isBlank()) {
            throw new BizException(401, "未登录");
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            throw new BizException(401, "令牌格式错误");
        }
        String signing = parts[0] + "." + parts[1];
        String expect = sign(signing, secret);
        if (!constantTimeEquals(expect, parts[2])) {
            throw new BizException(401, "令牌签名无效");
        }
        try {
            Map<?, ?> payload = MAPPER.readValue(DEC.decode(parts[1]), Map.class);
            long exp = ((Number) payload.get("exp")).longValue();
            if (System.currentTimeMillis() / 1000 > exp) {
                throw new BizException(401, "登录已过期，请重新登录");
            }
            return ((Number) payload.get("uid")).longValue();
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException(401, "令牌解析失败");
        }
    }

    private static String sign(String data, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return ENC.encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new BizException(500, "令牌签名失败");
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null || a.length() != b.length()) {
            return false;
        }
        int r = 0;
        for (int i = 0; i < a.length(); i++) {
            r |= a.charAt(i) ^ b.charAt(i);
        }
        return r == 0;
    }
}
