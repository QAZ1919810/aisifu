package com.aisifu.controller;

import com.aisifu.common.R;
import com.aisifu.service.AuthService;
import com.aisifu.entity.User;
import com.aisifu.security.UserContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    @Autowired
    private AuthService authService;

    @PostMapping("/register")
    public R<Map<String, Object>> register(@RequestBody Map<String, Object> body) {
        return R.ok(authService.register(
                str(body.get("username")),
                str(body.get("password")),
                str(body.get("nickname")),
                str(body.get("inviteCode"))));
    }

    @PostMapping("/login")
    public R<Map<String, Object>> login(@RequestBody Map<String, Object> body) {
        return R.ok(authService.login(str(body.get("username")), str(body.get("password"))));
    }

    @GetMapping("/me")
    public R<Map<String, Object>> me() {
        User user = authService.requireUser(UserContext.require());
        return R.ok(authService.profile(user));
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
