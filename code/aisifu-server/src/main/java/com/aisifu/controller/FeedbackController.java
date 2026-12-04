package com.aisifu.controller;

import com.aisifu.common.R;
import com.aisifu.entity.User;
import com.aisifu.security.UserContext;
import com.aisifu.service.AuthService;
import com.aisifu.service.FeedbackService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 用户侧：对题目报错、查看自己的反馈处理进度 */
@RestController
@RequestMapping("/api/feedback")
public class FeedbackController {

    @Autowired
    private FeedbackService feedbackService;
    @Autowired
    private AuthService authService;

    private String mode() {
        User user = authService.requireUser(UserContext.require());
        return user.getCurrentMode() == null ? "DEFAULT" : user.getCurrentMode();
    }

    @PostMapping("/questions")
    public R<Map<String, Object>> report(@RequestBody Map<String, Object> body) {
        return R.ok(feedbackService.report(UserContext.require(), mode(), body));
    }

    @GetMapping("/mine")
    public R<List<Map<String, Object>>> mine() {
        return R.ok(feedbackService.mine(UserContext.require()));
    }
}
