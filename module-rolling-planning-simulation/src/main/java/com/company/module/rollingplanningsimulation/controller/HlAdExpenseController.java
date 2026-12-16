package com.company.module.rollingplanningsimulation.controller;

import com.company.core.common.response.ApiResponse;
import com.company.module.rollingplanningsimulation.service.HlAdExpenseService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * HL 장려금·마케팅비 (광고판촉비 파일 그대로 업로드)
 * <ul>
 *   <li>GET  /hl-ad-expense?ym=        — 그 달 저장 내용 · 합계 · 팀별 · 마지막 업로드 이력</li>
 *   <li>POST /hl-ad-expense/upload     — 고른 년월만 교체. 확인 알림이 있으면 confirm=true 일 때만 저장</li>
 * </ul>
 * 마감은 /hl-sales/close (closeType EXPENSE) 그대로 사용
 */
@RestController
@RequestMapping("/rolling-planning-simulation-api/hl-ad-expense")
@RequiredArgsConstructor
public class HlAdExpenseController {

    private final HlAdExpenseService service;

    @GetMapping
    public ResponseEntity<ApiResponse<Map<String, Object>>> view(@RequestParam String ym) {
        return ResponseEntity.ok(ApiResponse.success(service.view(ym)));
    }

    @PostMapping("/upload")
    public ResponseEntity<ApiResponse<Map<String, Object>>> upload(@RequestBody Map<String, Object> b) {
        return ResponseEntity.ok(ApiResponse.success(service.upload(b)));
    }
}
