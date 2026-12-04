package com.aisifu.controller;

import com.aisifu.common.R;
import com.aisifu.entity.User;
import com.aisifu.security.UserContext;
import com.aisifu.service.AuthService;
import com.aisifu.service.BankService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/banks")
public class BankController {

    @Autowired
    private BankService bankService;
    @Autowired
    private AuthService authService;

    private String mode() {
        User user = authService.requireUser(UserContext.require());
        return user.getCurrentMode() == null ? "DEFAULT" : user.getCurrentMode();
    }

    @GetMapping
    public R<Map<String, Object>> list() {
        return R.ok(bankService.listBanks(UserContext.require(), mode()));
    }

    @PostMapping("/{id}/download")
    public R<Map<String, Object>> download(@PathVariable Long id) {
        Long newId = bankService.downloadTemplate(UserContext.require(), id);
        return R.ok(Map.of("bankId", newId));
    }

    @GetMapping("/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        return R.ok(bankService.detail(UserContext.require(), id, mode()));
    }

    @GetMapping("/{id}/questions")
    public R<Map<String, Object>> questions(@PathVariable Long id,
                                            @RequestParam(required = false) Long kpId,
                                            @RequestParam(defaultValue = "1") long page,
                                            @RequestParam(defaultValue = "20") long size) {
        return R.ok(bankService.pageQuestions(UserContext.require(), id, kpId, page, size));
    }

    @PostMapping("/{id}/load")
    public R<Void> load(@PathVariable Long id) {
        bankService.loadBank(UserContext.require(), mode(), id);
        return R.ok();
    }

    @DeleteMapping("/{id}/load")
    public R<Void> unload(@PathVariable Long id) {
        bankService.unloadBank(UserContext.require(), mode(), id);
        return R.ok();
    }

    @GetMapping("/loaded")
    public R<Object> loaded() {
        return R.ok(bankService.loadedBanks(UserContext.require(), mode()));
    }
}
