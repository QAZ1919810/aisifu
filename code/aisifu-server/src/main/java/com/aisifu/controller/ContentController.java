package com.aisifu.controller;

import com.aisifu.common.R;
import com.aisifu.entity.User;
import com.aisifu.security.UserContext;
import com.aisifu.service.AuthService;
import com.aisifu.service.ContentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 题库 / 题目 / 知识点的写操作 */
@RestController
@RequestMapping("/api")
public class ContentController {

    @Autowired
    private ContentService contentService;
    @Autowired
    private AuthService authService;

    /** 单空间后固定 DEFAULT，保留方法是为了建库时自动加载到刷题区 */
    private String mode() {
        User user = authService.requireUser(UserContext.require());
        return user.getCurrentMode() == null ? "DEFAULT" : user.getCurrentMode();
    }

    // ---------- 题库 ----------
    @PostMapping("/banks")
    public R<Map<String, Object>> createBank(@RequestBody Map<String, Object> body) {
        Long id = contentService.createBank(UserContext.require(),
                str(body.get("name")), str(body.get("subject")), str(body.get("description")), mode());
        return R.ok(Map.of("bankId", id));
    }

    @PutMapping("/banks/{id}")
    public R<Void> updateBank(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        contentService.updateBank(UserContext.require(), id,
                str(body.get("name")), str(body.get("subject")), str(body.get("description")));
        return R.ok();
    }

    @DeleteMapping("/banks/{id}")
    public R<Void> deleteBank(@PathVariable Long id) {
        contentService.deleteBank(UserContext.require(), id);
        return R.ok();
    }

    // ---------- 题目 ----------
    @PostMapping("/banks/{bankId}/questions")
    public R<Map<String, Object>> createQuestion(@PathVariable Long bankId, @RequestBody Map<String, Object> body) {
        Long id = contentService.createQuestion(UserContext.require(), bankId, body);
        return R.ok(Map.of("questionId", id));
    }

    @GetMapping("/questions/{id}")
    public R<Map<String, Object>> getQuestion(@PathVariable Long id) {
        return R.ok(contentService.getQuestion(UserContext.require(), id));
    }

    @PutMapping("/questions/{id}")
    public R<Void> updateQuestion(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        contentService.updateQuestion(UserContext.require(), id, body);
        return R.ok();
    }

    @DeleteMapping("/questions/{id}")
    public R<Void> deleteQuestion(@PathVariable Long id) {
        contentService.deleteQuestion(UserContext.require(), id);
        return R.ok();
    }

    // ---------- 知识点 ----------
    @PostMapping("/banks/{bankId}/kps")
    public R<Map<String, Object>> createKp(@PathVariable Long bankId, @RequestBody Map<String, Object> body) {
        Long parentId = body.get("parentId") == null ? 0L : Long.parseLong(String.valueOf(body.get("parentId")));
        Long id = contentService.createKp(UserContext.require(), bankId, str(body.get("name")), parentId);
        return R.ok(Map.of("kpId", id));
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
