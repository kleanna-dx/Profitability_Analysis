package com.company.module.rollingplanningsimulation.controller;

import com.company.core.common.response.ApiResponse;
import com.company.module.rollingplanningsimulation.service.PlantPowerService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 공장 통합 전력비 (「전력비 이동계획」 엑셀 방식) — PS·HL 호기를 합쳐 한전 요금 계산 후 사용비율로 호기별 배분. 저장하지 않음
 */
@RestController
@RequestMapping("/rolling-planning-simulation-api/plant-power")
@RequiredArgsConstructor
public class PlantPowerController {
    private final PlantPowerService service;

    /** body: {ym, division(보고 있는 사업부), machine(ALL/호기), products:[{product, plan, sim}]} */
    @PostMapping("/calculate")
    public ResponseEntity<ApiResponse<Map<String, Object>>> calculate(@RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(ApiResponse.success(service.calculate(body)));
    }
}
