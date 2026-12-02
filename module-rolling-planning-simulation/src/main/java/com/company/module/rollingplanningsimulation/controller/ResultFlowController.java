package com.company.module.rollingplanningsimulation.controller;

import com.company.core.common.response.ApiResponse;
import com.company.module.rollingplanningsimulation.service.ResultFlowService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** STEP 5 결과 확인 — 돈의 흐름 · 전월(계획) 대비 증감. 저장하지 않음 */
@RestController
@RequestMapping("/rolling-planning-simulation-api/result-flow")
@RequiredArgsConstructor
public class ResultFlowController {
    private final ResultFlowService service;

    @GetMapping
    public ResponseEntity<ApiResponse<Map<String, Object>>> flow(@RequestParam String ym, @RequestParam String division) {
        return ResponseEntity.ok(ApiResponse.success(service.flow(ym, division)));
    }
}
