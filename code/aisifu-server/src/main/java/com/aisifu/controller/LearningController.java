package com.aisifu.controller;

import com.aisifu.common.R;
import com.aisifu.entity.User;
import com.aisifu.security.UserContext;
import com.aisifu.service.AuthService;
import com.aisifu.service.LearningStatusService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/learning")
public class LearningController {

    @Autowired
    private LearningStatusService learningStatusService;
    @Autowired
    private AuthService authService;

    private String mode() {
        User user = authService.requireUser(UserContext.require());
        return user.getCurrentMode() == null ? "DEFAULT" : user.getCurrentMode();
    }

    @GetMapping("/status")
    public R<Map<String, Object>> status(@RequestParam(defaultValue = "TODAY") String range,
                                         @RequestParam(required = false) Long bankId) {
        return R.ok(learningStatusService.status(UserContext.require(), mode(), range, bankId));
    }
}
