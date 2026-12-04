package com.aisifu.controller;

import com.aisifu.common.R;
import com.aisifu.entity.User;
import com.aisifu.security.UserContext;
import com.aisifu.service.AuthService;
import com.aisifu.service.llm.ReportService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/ai/reports")
public class ReportController {

    @Autowired
    private ReportService reportService;
    @Autowired
    private AuthService authService;

    private String mode() {
        User u = authService.requireUser(UserContext.require());
        return u.getCurrentMode() == null ? "DEFAULT" : u.getCurrentMode();
    }

    @PostMapping("/generate")
    public R<Map<String, Object>> generate(@RequestBody(required = false) Map<String, Object> body) {
        Long bankId = null;
        if (body != null && body.get("bankId") != null && !String.valueOf(body.get("bankId")).isBlank()) {
            bankId = Long.parseLong(String.valueOf(body.get("bankId")));
        }
        return R.ok(reportService.generate(UserContext.require(), mode(), bankId));
    }

    @GetMapping("/latest")
    public R<Map<String, Object>> latest() {
        return R.ok(reportService.latest(UserContext.require(), mode()));
    }

    @GetMapping
    public R<Map<String, Object>> list(@RequestParam(defaultValue = "1") int page,
                                       @RequestParam(defaultValue = "10") int size) {
        return R.ok(reportService.list(UserContext.require(), mode(), page, size));
    }

    @GetMapping("/{id}")
    public R<Map<String, Object>> get(@PathVariable Long id) {
        return R.ok(reportService.get(UserContext.require(), id));
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        reportService.delete(UserContext.require(), id);
        return R.ok();
    }
}
