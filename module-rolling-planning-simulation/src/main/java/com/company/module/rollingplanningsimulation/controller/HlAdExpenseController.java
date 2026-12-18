package com.company.module.rollingplanningsimulation.controller;

import com.company.core.common.response.ApiResponse;
import com.company.module.rollingplanningsimulation.entity.HlAdExpense;
import com.company.module.rollingplanningsimulation.service.HlAdExpenseService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * HL 장려금·마케팅비 (업로드 양식 + 화면 편집)
 * <ul>
 *   <li>GET    /hl-ad-expense?ym=       — 그 달 저장 내용 · 합계 · 팀별 · 마지막 업로드 이력</li>
 *   <li>GET    /hl-ad-expense/masters   — 드롭다운 (팀·채널·구분)</li>
 *   <li>POST   /hl-ad-expense/upload    — 양식 업로드, 그 년월 통째 교체 (오류 있으면 저장 안 함)</li>
 *   <li>POST   /hl-ad-expense           — 한 줄 추가 (금액 백만원)</li>
 *   <li>PUT    /hl-ad-expense/{id}      — 한 줄 수정</li>
 *   <li>DELETE /hl-ad-expense/{id}      — 한 줄 삭제</li>
 * </ul>
 * 마감은 /hl-sales/close (closeType EXPENSE) 그대로 사용 — 마감 중에는 업로드·편집 모두 막힘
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

    @GetMapping("/masters")
    public ResponseEntity<ApiResponse<Map<String, Object>>> masters() {
        return ResponseEntity.ok(ApiResponse.success(service.masters()));
    }

    @PostMapping("/upload")
    public ResponseEntity<ApiResponse<Map<String, Object>>> upload(@RequestBody Map<String, Object> b) {
        return ResponseEntity.ok(ApiResponse.success(service.upload(b)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<HlAdExpense>> add(@RequestBody Map<String, Object> b) {
        return ResponseEntity.ok(ApiResponse.success(service.save(null, b)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<HlAdExpense>> update(@PathVariable Long id, @RequestBody Map<String, Object> b) {
        return ResponseEntity.ok(ApiResponse.success(service.save(id, b)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.ok(ApiResponse.success(null));
    }
}
