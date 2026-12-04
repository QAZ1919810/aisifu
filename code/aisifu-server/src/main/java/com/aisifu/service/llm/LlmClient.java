package com.aisifu.service.llm;

import com.aisifu.common.BizException;
import com.aisifu.config.LlmProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 模型调用网关：OpenAI 兼容协议，换供应商只改 base-url 与 model。
 * 密钥优先级：用户密钥（后续）> 本地文件 > 环境变量 > Mock。
 */
@Slf4j
@Service
public class LlmClient {

    private static final ObjectMapper M = new ObjectMapper();

    @Autowired
    private LlmProperties props;

    public record Reply(String content, int tokensIn, int tokensOut, long latencyMs) {
    }

    /** 一组调用凭据：用户自带的 Key 走这个结构 */
    public record Credentials(String apiKey, String baseUrl, String model) {
    }

    /** 读取服务端密钥；不打印、不返回明文 */
    public String resolveKey() {
        try {
            if (props.getApiKeyFile() != null && !props.getApiKeyFile().isBlank()) {
                Path p = Path.of(props.getApiKeyFile());
                if (Files.exists(p)) {
                    String k = Files.readString(p, StandardCharsets.UTF_8).trim();
                    if (!k.isEmpty()) {
                        return k;
                    }
                }
            }
        } catch (Exception e) {
            log.warn("读取密钥文件失败：{}", e.getMessage());
        }
        String env = System.getenv("DEEPSEEK_API_KEY");
        if (env != null && !env.isBlank()) {
            return env.trim();
        }
        if (props.getApiKey() != null && !props.getApiKey().isBlank()) {
            return props.getApiKey().trim();
        }
        return null;
    }

    public boolean available() {
        return resolveKey() != null;
    }

    public String mask(String key) {
        if (key == null || key.length() < 10) {
            return "****";
        }
        return key.substring(0, 3) + "****" + key.substring(key.length() - 4);
    }

    public Reply chat(String system, String user) {
        String key = resolveKey();
        if (key == null) {
            throw new BizException(4001, "还没有配置模型密钥");
        }
        return chat(new Credentials(key, props.getBaseUrl(), props.getModel()), system, user);
    }

    /** 用指定凭据调用：用户自带的 Key 走这里 */
    public Reply chat(Credentials c, String system, String user) {
        String key = c.apiKey();
        if (key == null || key.isBlank()) {
            throw new BizException(4001, "还没有配置模型密钥");
        }
        long start = System.currentTimeMillis();
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", c.model());
            body.put("temperature", props.getTemperature());
            body.put("stream", false);
            body.put("messages", List.of(
                    Map.of("role", "system", "content", system),
                    Map.of("role", "user", "content", user)
            ));

            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(props.getConnectTimeoutSeconds()))
                    .build();

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(trimSlash(c.baseUrl()) + "/chat/completions"))
                    .timeout(Duration.ofSeconds(props.getReadTimeoutSeconds()))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + key)
                    .POST(HttpRequest.BodyPublishers.ofString(
                            M.writeValueAsString(body), StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> resp = client.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            long cost = System.currentTimeMillis() - start;

            if (resp.statusCode() == 401) {
                throw new BizException(4002, "密钥无效或已过期，请检查后重新填写");
            }
            if (resp.statusCode() == 402) {
                throw new BizException(4003, "模型账户余额不足");
            }
            if (resp.statusCode() == 429) {
                throw new BizException(4004, "调用过于频繁，请稍后再试");
            }
            if (resp.statusCode() >= 400) {
                log.warn("LLM 返回 {}：{}", resp.statusCode(), truncate(resp.body(), 300));
                throw new BizException(4005, "模型服务返回错误（" + resp.statusCode() + "）");
            }

            JsonNode json = M.readTree(resp.body());
            String content = json.path("choices").path(0).path("message").path("content").asText("");
            int in = json.path("usage").path("prompt_tokens").asInt(0);
            int out = json.path("usage").path("completion_tokens").asInt(0);
            return new Reply(content, in, out, cost);
        } catch (BizException e) {
            throw e;
        } catch (java.net.http.HttpTimeoutException e) {
            throw new BizException(4006, "模型响应超时，请稍后重试");
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new BizException(4007, "模型服务不可达，请检查网络或 base-url");
        }
    }

    /** 连通性测试：发一句最短的请求，确认密钥、地址、模型都对 */
    public Map<String, Object> ping() {
        Map<String, Object> out = new LinkedHashMap<>();
        String key = resolveKey();
        out.put("provider", props.getProvider());
        out.put("model", props.getModel());
        out.put("baseUrl", props.getBaseUrl());
        if (key == null) {
            out.put("status", "no-key");
            out.put("message", "没有读到密钥：请检查 .secrets/deepseek.key 或环境变量 DEEPSEEK_API_KEY");
            return out;
        }
        out.put("keyMask", mask(key));
        try {
            Reply r = chat("你是一个连通性测试助手。", "只回复两个字：可用");
            out.put("status", "connected");
            out.put("latencyMs", r.latencyMs());
            out.put("reply", truncate(r.content(), 50));
            out.put("tokensIn", r.tokensIn());
            out.put("tokensOut", r.tokensOut());
        } catch (BizException e) {
            out.put("status", e.getCode() == 4002 ? "auth-failed" : "error");
            out.put("message", e.getMessage());
        }
        return out;
    }

    private static String trimSlash(String s) {
        return s != null && s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
