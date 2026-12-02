package com.company.module.rollingplanningsimulation.controller;

import com.company.module.rollingplanningsimulation.entity.PwLineKw;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 호기별 전력 kW — 호기 마스터 사업부와 다른 사업부로 저장하지 못하게 막는지 */
class PwLineKwDivisionCheckTest {

    static final Map<String, String> UNITS = Map.of("pm2", "PS", "pm3", "PS", "rt3", "HL");

    static PwLineKw row(String div, String mc) {
        return PwLineKwController.build(Map.of("year", 2026, "month", 11, "division", div, "machineCode", mc, "runKw", "6123.7", "idleKw", "1200", "prodUnit", "TON"));
    }

    @Test void sameDivision_ok() {
        assertEquals("PS", PwLineKwController.checkDivision(row("PS", "PM2"), UNITS).getDivision());
        assertEquals("HL", PwLineKwController.checkDivision(row("HL", "RT3"), UNITS).getDivision());
    }

    @Test void wrongDivision_rejected_withGuide() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> PwLineKwController.checkDivision(row("HL", "PM2"), UNITS));
        assertTrue(e.getMessage().contains("PS 사업부"), e.getMessage());
        assertTrue(e.getMessage().contains("PM2"), e.getMessage());
    }

    @Test void caseInsensitiveCode() {
        assertThrows(IllegalArgumentException.class, () -> PwLineKwController.checkDivision(row("HL", "pm3"), UNITS));
    }

    @Test void notInUnitMaster_allowed() {
        assertEquals("HL", PwLineKwController.checkDivision(row("HL", "XX9"), UNITS).getDivision());
    }
}
