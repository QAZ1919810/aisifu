package com.aisifu.service.llm;

import com.aisifu.common.BizException;
import com.aisifu.config.LlmProperties;
import com.aisifu.entity.AiUserKey;
import com.aisifu.mapper.AiUserKeyMapper;
import com.aisifu.security.CryptoUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class AiKeyService {

    @Autowired
    private AiUserKeyMapper keyMapper;
    @Autowired
    private LlmClient llmClient;
    @Autowired
    private LlmProperties props;

    @Value("${app.crypto.secret}")
    private String cryptoSecret;

    /** 保存（每个用户一条，重复保存即覆盖） */
    @Transactional
    public Map<String, Object> save(Long userId, String provider, String baseUrl, String model, String apiKey) {
        if (apiKey == null || apiKey.trim().length() < 10) {
            throw new BizException("请填写完整的密钥");
        }
        String p = blank(provider) ? props.getProvider() : provider.trim();
        String b = blank(baseUrl) ? defaultBaseUrl(p) : baseUrl.trim();
        String m = blank(model) ? defaultModel(p) : model.trim();

        AiUserKey existing = current(userId);
        AiUserKey data = existing == null ? new AiUserKey() : existing;
        data.setUserId(userId);
        data.setProvider(p);
        data.setBaseUrl(b);
        data.setModel(m);
        data.setKeyCipher(CryptoUtil.encrypt(apiKey.trim(), cryptoSecret));
        data.setKeyMask(llmClient.mask(apiKey.trim()));
        data.setStatus(1);
        if (existing == null) {
            keyMapper.insert(data);
        } else {
            keyMapper.updateById(data);
        }
        return view(data);
    }

    public AiUserKey current(Long userId) {
        List<AiUserKey> list = keyMapper.selectList(Wrappers.<AiUserKey>lambdaQuery()
                .eq(AiUserKey::getUserId, userId)
                .orderByDesc(AiUserKey::getId)
                .last("LIMIT 1"));
        return list.isEmpty() ? null : list.get(0);
    }

    /** 解密后返回明文密钥，仅用于服务端调用，绝不返回前端 */
    public String plainKey(AiUserKey k) {
        if (k == null || k.getStatus() == null || k.getStatus() == 0) {
            return null;
        }
        return CryptoUtil.decrypt(k.getKeyCipher(), cryptoSecret);
    }

    /** 取当前用户可用的凭据；没有用户密钥时回退到服务端密钥（本地开发方便） */
    public LlmClient.Credentials credentialsFor(Long userId) {
        AiUserKey k = current(userId);
        String plain = plainKey(k);
        if (plain != null) {
            return new LlmClient.Credentials(plain, k.getBaseUrl(), k.getModel());
        }
        String serverKey = llmClient.resolveKey();
        if (serverKey == null) {
            throw new BizException(4001, "请先在 AI 中心配置你的模型密钥");
        }
        return new LlmClient.Credentials(serverKey, props.getBaseUrl(), props.getModel());
    }

    /** 用已保存的密钥做连通性测试，并记录结果 */
    public Map<String, Object> testSaved(Long userId) {
        AiUserKey k = current(userId);
        if (k == null) {
            throw new BizException(4008, "还没有保存密钥");
        }
        String plain = plainKey(k);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("provider", k.getProvider());
        out.put("model", k.getModel());
        out.put("baseUrl", k.getBaseUrl());
        out.put("keyMask", k.getKeyMask());
        boolean ok = false;
        try {
            LlmClient.Reply r = llmClient.chat(
                    new LlmClient.Credentials(plain, k.getBaseUrl(), k.getModel()),
                    "你是连通性测试助手。", "只回复两个字：可用");
            out.put("status", "connected");
            out.put("latencyMs", r.latencyMs());
            out.put("reply", r.content());
            out.put("tokensIn", r.tokensIn());
            out.put("tokensOut", r.tokensOut());
            ok = true;
        } catch (BizException e) {
            out.put("status", e.getCode() == 4002 ? "auth-failed" : "error");
            out.put("message", e.getMessage());
        } catch (Exception e) {
            out.put("status", "error");
            out.put("message", "连接失败：" + e.getMessage());
        }
        AiUserKey patch = new AiUserKey();
        patch.setId(k.getId());
        patch.setLastTestAt(LocalDateTime.now());
        patch.setLastTestOk(ok ? 1 : 0);
        keyMapper.updateById(patch);
        return out;
    }

    /** 保存前先试一次，避免存进去一个坏 Key */
    public Map<String, Object> testRaw(String provider, String baseUrl, String model, String apiKey) {
        if (apiKey == null || apiKey.trim().length() < 10) {
            throw new BizException("请填写完整的密钥");
        }
        String p = blank(provider) ? props.getProvider() : provider.trim();
        String b = blank(baseUrl) ? defaultBaseUrl(p) : baseUrl.trim();
        String m = blank(model) ? defaultModel(p) : model.trim();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("provider", p);
        out.put("model", m);
        out.put("baseUrl", b);
        out.put("keyMask", llmClient.mask(apiKey.trim()));
        try {
            LlmClient.Reply r = llmClient.chat(new LlmClient.Credentials(apiKey.trim(), b, m),
                    "你是连通性测试助手。", "只回复两个字：可用");
            out.put("status", "connected");
            out.put("latencyMs", r.latencyMs());
            out.put("reply", r.content());
        } catch (BizException e) {
            out.put("status", e.getCode() == 4002 ? "auth-failed" : "error");
            out.put("message", e.getMessage());
        }
        return out;
    }

    @Transactional
    public void remove(Long userId) {
        keyMapper.delete(Wrappers.<AiUserKey>lambdaQuery().eq(AiUserKey::getUserId, userId));
    }

    public Map<String, Object> view(AiUserKey k) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (k == null) {
            m.put("configured", false);
            return m;
        }
        m.put("configured", true);
        m.put("id", k.getId());
        m.put("provider", k.getProvider());
        m.put("baseUrl", k.getBaseUrl());
        m.put("model", k.getModel());
        m.put("keyMask", k.getKeyMask());
        m.put("lastTestAt", k.getLastTestAt());
        m.put("lastTestOk", k.getLastTestOk());
        return m;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    public static String defaultBaseUrl(String provider) {
        return switch (provider) {
            case "qwen" -> "https://dashscope.aliyuncs.com/compatible-mode/v1";
            case "zhipu" -> "https://open.bigmodel.cn/api/paas/v4";
            case "openai" -> "https://api.openai.com/v1";
            case "ollama" -> "http://127.0.0.1:11434/v1";
            default -> "https://api.deepseek.com";
        };
    }

    public static String defaultModel(String provider) {
        return switch (provider) {
            case "qwen" -> "qwen-plus";
            case "zhipu" -> "glm-4";
            case "openai" -> "gpt-4o-mini";
            case "ollama" -> "qwen2.5:7b";
            default -> "deepseek-chat";
        };
    }
}
