package com.aisifu.controller;

import com.aisifu.common.R;
import com.aisifu.security.UserContext;
import com.aisifu.service.AdminService;
import com.aisifu.service.AppealService;
import com.aisifu.service.FeedbackService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 管理后台接口。权限在 Service 层校验，不依赖路由配置。 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    @Autowired
    private AdminService adminService;
    @Autowired
    private FeedbackService feedbackService;
    @Autowired
    private AppealService appealService;

    @GetMapping("/overview")
    public R<Map<String, Object>> overview() {
        return R.ok(adminService.overview(UserContext.require()));
    }

    @GetMapping("/users")
    public R<Map<String, Object>> users(@RequestParam(required = false) String keyword,
                                        @RequestParam(defaultValue = "1") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        return R.ok(adminService.users(UserContext.require(), keyword, page, size));
    }

    @PutMapping("/users/{id}/status")
    public R<Void> setStatus(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        boolean enabled = Boolean.parseBoolean(String.valueOf(body.get("enabled")));
        adminService.setUserStatus(UserContext.require(), id, enabled);
        return R.ok();
    }

    @GetMapping("/templates")
    public R<List<Map<String, Object>>> templates() {
        return R.ok(adminService.templates(UserContext.require()));
    }

    @PostMapping("/templates")
    public R<Map<String, Object>> createTemplate(@RequestBody Map<String, Object> body) {
        Long id = adminService.createTemplate(UserContext.require(),
                str(body.get("name")), str(body.get("subject")), str(body.get("description")));
        return R.ok(Map.of("bankId", id));
    }

    @PutMapping("/templates/{id}")
    public R<Void> updateTemplate(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        adminService.updateTemplate(UserContext.require(), id,
                str(body.get("name")), str(body.get("subject")),
                str(body.get("description")), str(body.get("status")));
        return R.ok();
    }

    @DeleteMapping("/templates/{id}")
    public R<Void> deleteTemplate(@PathVariable Long id) {
        adminService.deleteTemplate(UserContext.require(), id);
        return R.ok();
    }

    @GetMapping("/sessions")
    public R<Map<String, Object>> sessions(@RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        return R.ok(adminService.sessions(UserContext.require(), page, size));
    }

    // ---------- 题目报错 ----------
    @GetMapping("/reports")
    public R<Map<String, Object>> reports(@RequestParam(required = false) String status,
                                          @RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        return R.ok(feedbackService.adminList(UserContext.require(), status, page, size));
    }

    @PutMapping("/reports/{id}")
    public R<Void> handleReport(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        feedbackService.handle(UserContext.require(), id, body);
        return R.ok();
    }

    // ---------- 评分申诉 ----------
    @GetMapping("/appeals")
    public R<Map<String, Object>> appeals(@RequestParam(required = false) String status,
                                          @RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        return R.ok(appealService.adminList(UserContext.require(), status, page, size));
    }

    @PutMapping("/appeals/{id}")
    public R<Void> handleAppeal(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        appealService.handle(UserContext.require(), id, body);
        return R.ok();
    }

    private String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
