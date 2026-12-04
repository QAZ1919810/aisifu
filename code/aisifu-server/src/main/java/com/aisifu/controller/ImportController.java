package com.aisifu.controller;

import com.aisifu.common.R;
import com.aisifu.security.UserContext;
import com.aisifu.service.ImportService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/imports")
public class ImportController {

    @Autowired
    private ImportService importService;

    /** 上传并解析（不落库） */
    @PostMapping
    public R<Map<String, Object>> upload(@RequestParam("bankId") Long bankId,
                                         @RequestParam("file") MultipartFile file) {
        return R.ok(importService.parse(UserContext.require(), bankId, file));
    }

    @GetMapping
    public R<List<Map<String, Object>>> history() {
        return R.ok(importService.history(UserContext.require()));
    }

    @GetMapping("/{id}")
    public R<Map<String, Object>> preview(@PathVariable Long id) {
        return R.ok(importService.preview(UserContext.require(), id));
    }

    /** 校对台保存修改后的解析结果 */
    @PutMapping("/{id}/rows")
    public R<Map<String, Object>> saveRows(@PathVariable Long id,
                                           @RequestBody Map<String, Object> body) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) body.get("rows");
        return R.ok(importService.saveRows(UserContext.require(), id, rows == null ? List.of() : rows));
    }

    /** 确认入库 */
    @PostMapping("/{id}/commit")
    public R<Map<String, Object>> commit(@PathVariable Long id,
                                         @RequestBody(required = false) Map<String, Object> body) {
        boolean includeDup = body != null && Boolean.parseBoolean(String.valueOf(body.get("includeDup")));
        List<Integer> indexes = new java.util.ArrayList<>();
        Object raw = body == null ? null : body.get("indexes");
        if (raw instanceof List<?> l) {
            for (Object o : l) {
                try {
                    indexes.add(Integer.parseInt(String.valueOf(o)));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return R.ok(importService.commit(UserContext.require(), id, includeDup, indexes));
    }
}
