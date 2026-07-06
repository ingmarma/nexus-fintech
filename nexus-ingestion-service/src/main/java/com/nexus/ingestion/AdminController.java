package com.nexus.ingestion;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * API y vista del panel de administracion de documentos.
 * Todos los endpoints bajo /admin quedan protegidos por autenticacion
 * (ver SecurityConfig).
 */
@Controller
public class AdminController {

    private final DocumentAdminService adminService;

    public AdminController(DocumentAdminService adminService) {
        this.adminService = adminService;
    }

    // --- Vista ---
    @GetMapping("/admin")
    public String adminPanel() {
        return "admin";  // templates/admin.html
    }

    // --- API REST (consumida por la UI del panel) ---

    @GetMapping("/admin/api/documents")
    @ResponseBody
    public List<DocumentAdminService.DocumentInfo> documents() {
        return adminService.listDocuments();
    }

    @GetMapping("/admin/api/stats")
    @ResponseBody
    public Map<String, Object> stats() {
        return adminService.stats();
    }

    @PostMapping("/admin/api/documents")
    @ResponseBody
    public ResponseEntity<?> upload(@RequestParam("file") MultipartFile file,
                                    @RequestParam(value = "docType", required = false) String docType,
                                    @RequestParam(value = "version", required = false) String version) {
        try {
            int chunks = adminService.uploadAndIngest(file, docType, version);
            return ResponseEntity.ok(Map.of(
                    "status", "ok",
                    "file", file.getOriginalFilename(),
                    "chunks", chunks));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("status", "error", "message", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.internalServerError()
                    .body(Map.of("status", "error", "message", "Fallo la ingesta: " + e.getMessage()));
        }
    }

    @DeleteMapping("/admin/api/documents/{source}")
    @ResponseBody
    public ResponseEntity<?> delete(@PathVariable String source) {
        int deleted = adminService.deleteDocument(source);
        return ResponseEntity.ok(Map.of("status", "ok", "deleted", deleted));
    }
}
