package com.aisifu.controller;

import com.aisifu.common.R;
import com.aisifu.entity.User;
import com.aisifu.security.UserContext;
import com.aisifu.service.AppealService;
import com.aisifu.service.AuthService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 用户侧：对主观题评分提出申诉、查看处理结果 */
@RestController
@RequestMapping("/api/appeals")
public class AppealController {

    @Autowired
    private AppealService appealService;
    @Autowired
    private AuthService authService;

    private String mode() {
        User user = authService.requireUser(UserContext.require());
        return user.getCurrentMode() == null ? "DEFAULT" : user.getCurrentMode();
    }

    @PostMapping
    public R<Map<String, Object>> appeal(@RequestBody Map<String, Object> body) {
        return R.ok(appealService.appeal(UserContext.require(), mode(), body));
    }

    @GetMapping("/mine")
    public R<List<Map<String, Object>>> mine() {
        return R.ok(appealService.mine(UserContext.require()));
    }
}
