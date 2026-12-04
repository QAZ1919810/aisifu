package com.aisifu.controller;

import com.aisifu.common.R;
import com.aisifu.entity.AiUserKey;
import com.aisifu.security.UserContext;
import com.aisifu.service.UserSettingService;
import com.aisifu.service.llm.AiKeyService;
import com.aisifu.service.llm.EssayGradingService;
import com.aisifu.service.llm.AiQuestionService;
import com.aisifu.service.llm.LlmClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/ai")
public class AiController {

    @Autowired
    private LlmClient llmClient;
    @Autowired
    private AiKeyService aiKeyService;
    @Autowired
    private EssayGradingService essayGradingService;
    @Autowired
    private AiQuestionService aiQuestionService;
    @Autowired
    private com.aisifu.service.AuthService authService;
    @Autowired
    private UserSettingService userSettingService;

    /** 服务端密钥自检（不含用户密钥） */
    /** 主观题 AI 辅助评分 */
    @PostMapping("/grade")
    public R<Map<String, Object>> grade(@RequestBody Map<String, Object> body) {
        Long sessionId = Long.valueOf(String.valueOf(body.get("sessionId")));
        Long questionId = Long.valueOf(String.valueOf(body.get("questionId")));
        return R.ok(essayGradingService.grade(UserContext.require(), sessionId, questionId));
    }

    /** 最近一次评分结果（成绩单回显用） */
    @GetMapping("/grade/latest")
    public R<Map<String, Object>> latestGrade(@RequestParam Long sessionId, @RequestParam Long questionId) {
        return R.ok(essayGradingService.latest(UserContext.require(), questionId, sessionId));
    }

    /** 针对性出题：默认出多选专项 */
    @PostMapping("/questions/generate")
    public R<Map<String, Object>> generateQuestions(@RequestBody(required = false) Map<String, Object> body) {
        Long userId = UserContext.require();
        com.aisifu.entity.User u = authService.requireUser(userId);
        String mode = u.getCurrentMode() == null ? "DEFAULT" : u.getCurrentMode();
        return R.ok(aiQuestionService.generate(userId, mode, body == null ? Map.of() : body));
    }

    @GetMapping("/ping")
    public R<Map<String, Object>> ping() {
        return R.ok(llmClient.ping());
    }

    /** 当前用户的密钥状态，只返回掩码 */
    @GetMapping("/keys/current")
    public R<Map<String, Object>> current() {
        AiUserKey k = aiKeyService.current(UserContext.require());
        return R.ok(aiKeyService.view(k));
    }

    @PostMapping("/keys")
    public R<Map<String, Object>> save(@RequestBody Map<String, Object> body) {
        return R.ok(aiKeyService.save(UserContext.require(),
                str(body.get("provider")), str(body.get("baseUrl")),
                str(body.get("model")), str(body.get("apiKey"))));
    }

    /** 保存前试连，避免存进坏 Key */
    @PostMapping("/keys/test-raw")
    public R<Map<String, Object>> testRaw(@RequestBody Map<String, Object> body) {
        return R.ok(aiKeyService.testRaw(str(body.get("provider")), str(body.get("baseUrl")),
                str(body.get("model")), str(body.get("apiKey"))));
    }

    /** 用已保存的密钥试连 */
    @PostMapping("/keys/test")
    public R<Map<String, Object>> test() {
        return R.ok(aiKeyService.testSaved(UserContext.require()));
    }

    @DeleteMapping("/keys")
    public R<Void> remove() {
        aiKeyService.remove(UserContext.require());
        return R.ok();
    }

    /** 是否允许 AI 只读分析经典模式的学习记录 */
    @GetMapping("/consent")
    public R<Map<String, Object>> consent() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("allow", userSettingService.aiReadClassic(UserContext.require()));
        return R.ok(m);
    }

    @PutMapping("/consent")
    public R<Map<String, Object>> setConsent(@RequestBody Map<String, Object> body) {
        boolean allow = Boolean.parseBoolean(String.valueOf(body.get("allow")));
        userSettingService.setAiReadClassic(UserContext.require(), allow);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("allow", allow);
        return R.ok(m);
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
