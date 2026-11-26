package com.cloudlabcopilot.lab.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.cloudlabcopilot.common.response.ApiResponse;
import com.cloudlabcopilot.common.security.CurrentOperator;
import com.cloudlabcopilot.common.security.OperatorGuard;
import com.cloudlabcopilot.common.security.OperatorPrincipal;
import com.cloudlabcopilot.lab.api.dto.LabDtos.PagedLabView;
import com.cloudlabcopilot.lab.application.LabQueryService;

@RestController
@RequestMapping("/api/v1/admin/labs")
public class LabAdminController {

    private final LabQueryService queryService;

    public LabAdminController(LabQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping
    public ApiResponse<PagedLabView> listForTeaching(
            @CurrentOperator OperatorPrincipal op,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        OperatorGuard.requireAnyOf(op, OperatorPrincipal.Role.AUTHOR, OperatorPrincipal.Role.TEACHER);
        return ApiResponse.success(queryService.listForTeaching(status, page, size));
    }
}
