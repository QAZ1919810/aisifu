package com.aisifu.controller;

import com.aisifu.common.BizException;
import com.aisifu.common.R;
import com.aisifu.entity.BundleExport;
import com.aisifu.security.UserContext;
import com.aisifu.service.BundleService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

@RestController
@RequestMapping("/api/bundles")
public class BundleController {

    @Autowired
    private BundleService bundleService;

    /** 导出一套题库为学习包 */
    @PostMapping("/export")
    public R<Map<String, Object>> export(@RequestBody Map<String, Object> body) {
        Long bankId = Long.valueOf(String.valueOf(body.get("bankId")));
        return R.ok(bundleService.exportBank(UserContext.require(), bankId));
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable Long id) {
        BundleExport rec = bundleService.requireExport(UserContext.require(), id);
        Path path = Paths.get(rec.getFilePath());
        Resource resource = new FileSystemResource(path);
        if (!resource.exists()) {
            throw new BizException(404, "学习包文件已过期，请重新导出");
        }
        String encoded;
        try {
            encoded = URLEncoder.encode(rec.getFileName(), "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            encoded = "bundle.zip";
        }
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"bundle.zip\"; filename*=UTF-8''" + encoded)
                .body(resource);
    }

    /** 上传并校验（只读 manifest，不解压内容） */
    @PostMapping("/inspect")
    public R<Map<String, Object>> inspect(@RequestParam("file") MultipartFile file) {
        return R.ok(bundleService.inspect(UserContext.require(), file));
    }

    /** 确认导入 */
    @PostMapping("/import")
    public R<Map<String, Object>> doImport(@RequestBody Map<String, Object> body) {
        Long importId = Long.valueOf(String.valueOf(body.get("importId")));
        boolean allowDuplicate = Boolean.parseBoolean(String.valueOf(body.get("allowDuplicate")));
        return R.ok(bundleService.doImport(UserContext.require(), importId, allowDuplicate));
    }
}
