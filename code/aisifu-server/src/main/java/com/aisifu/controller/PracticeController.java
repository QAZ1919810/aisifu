package com.aisifu.controller;

import com.aisifu.common.R;
import com.aisifu.entity.User;
import com.aisifu.security.UserContext;
import com.aisifu.service.AuthService;
import com.aisifu.service.PracticeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class PracticeController {

    @Autowired
    private PracticeService practiceService;
    @Autowired
    private AuthService authService;

    private String mode() {
        User user = authService.requireUser(UserContext.require());
        return user.getCurrentMode() == null ? "DEFAULT" : user.getCurrentMode();
    }

    @PostMapping("/sessions")
    public R<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        return R.ok(practiceService.createSession(UserContext.require(), mode(), body));
    }

    /** 我的练习记录：?status=ONGOING|GRADED&page=1&size=10 */
    @GetMapping("/sessions")
    public R<Map<String, Object>> history(@RequestParam(required = false) String status,
                                          @RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "10") int size) {
        return R.ok(practiceService.history(UserContext.require(), mode(), status, page, size));
    }

    @GetMapping("/sessions/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        return R.ok(practiceService.detail(UserContext.require(), id));
    }

    @PostMapping("/sessions/{id}/answers")
    public R<Map<String, Object>> answer(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return R.ok(practiceService.saveAnswer(UserContext.require(), id, body));
    }

    /** 标记/取消"待回看" */
    @PutMapping("/sessions/{id}/questions/{qid}/mark")
    public R<Void> mark(@PathVariable Long id, @PathVariable Long qid, @RequestBody Map<String, Object> body) {
        boolean marked = Boolean.parseBoolean(String.valueOf(body.get("marked")));
        practiceService.markQuestion(UserContext.require(), id, qid, marked);
        return R.ok();
    }

    @PostMapping("/sessions/{id}/submit")
    public R<Map<String, Object>> submit(@PathVariable Long id) {
        return R.ok(practiceService.submit(UserContext.require(), id));
    }

    @PostMapping("/sessions/{id}/self-eval")
    public R<Map<String, Object>> selfEval(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long questionId = Long.valueOf(String.valueOf(body.get("questionId")));
        java.math.BigDecimal score = body.get("score") == null ? null
                : new java.math.BigDecimal(String.valueOf(body.get("score")));
        String comment = body.get("comment") == null ? null : String.valueOf(body.get("comment"));
        return R.ok(practiceService.selfEval(UserContext.require(), id, questionId, score, comment));
    }

    @GetMapping("/sessions/{id}/result")
    public R<Map<String, Object>> result(@PathVariable Long id) {
        return R.ok(practiceService.result(UserContext.require(), id));
    }

    @GetMapping("/wrongbook")
    public R<Object> wrongBook() {
        return R.ok(practiceService.wrongBook(UserContext.require(), mode()));
    }

    @GetMapping("/wrongbook/summary")
    public R<Map<String, Object>> wrongSummary() {
        return R.ok(practiceService.reviewSummary(UserContext.require(), mode()));
    }

    @PutMapping("/wrongbook/{id}/mastered")
    public R<Void> markMastered(@PathVariable Long id) {
        practiceService.markMastered(UserContext.require(), id);
        return R.ok();
    }

    @DeleteMapping("/wrongbook/{id}")
    public R<Void> removeWrong(@PathVariable Long id) {
        practiceService.removeWrong(UserContext.require(), id);
        return R.ok();
    }

    @GetMapping("/stats")
    public R<Map<String, Object>> stats() {
        return R.ok(practiceService.stats(UserContext.require(), mode()));
    }

    @GetMapping("/health")
    public R<String> health() {
        return R.ok("aisifu-server up");
    }
}
