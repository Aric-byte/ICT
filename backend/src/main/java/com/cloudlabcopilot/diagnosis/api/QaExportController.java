package com.cloudlabcopilot.diagnosis.api;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.cloudlabcopilot.common.security.CurrentOperator;
import com.cloudlabcopilot.common.security.OperatorGuard;
import com.cloudlabcopilot.common.security.OperatorPrincipal;
import com.cloudlabcopilot.diagnosis.application.ExportResult;
import com.cloudlabcopilot.diagnosis.application.RetentionExportService;

@RestController
@RequestMapping("/api/v1/diagnosis")
public class QaExportController {

    private final RetentionExportService exportService;

    public QaExportController(RetentionExportService exportService) {
        this.exportService = exportService;
    }

    @GetMapping("/history/export")
    public ResponseEntity<String> export(
            @RequestParam(defaultValue = "1000") int limit, @CurrentOperator OperatorPrincipal op) {
        OperatorGuard.requireAnyOf(op, OperatorPrincipal.Role.AUTHOR, OperatorPrincipal.Role.TEACHER);
        ExportResult result = exportService.export(op.operatorId(), limit);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8));
        headers.add("X-Export-Truncated", String.valueOf(result.truncated()));
        headers.add("X-Export-Count", String.valueOf(result.total()));
        return ResponseEntity.ok().headers(headers).body(result.content());
    }
}
