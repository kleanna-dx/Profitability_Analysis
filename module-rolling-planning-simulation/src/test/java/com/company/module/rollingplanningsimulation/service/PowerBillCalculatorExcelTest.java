package com.company.module.rollingplanningsimulation.service;

import com.company.module.rollingplanningsimulation.service.PowerBillCalculator.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 「★전력비 이동계획.xlsx」 05.이동계획 시트 2026년 1월 행(30행) 입력값 → 엑셀이 계산한 결과와 같은지 확인.
 * 입력·기대값은 엑셀 셀 값을 그대로 옮긴 테스트 전용 값 (운영 데이터 아님).
 */
class PowerBillCalculatorExcelTest {
    static BigDecimal d(String v) { return new BigDecimal(v); }

    static Machine mc(String div, String code, String name, String run, String runKw, String idleKw, String unit, String qty) {
        return new Machine(div, code, name, d(run), d(runKw), d(idleKw), unit, d(qty));
    }

    static Basis janBasis(BigDecimal spcManual, boolean essReduction) {
        return new Basis(5, 5,
                d("8190"), d("127.9"), d("173.1"), d("229.3"), d("9"), d("5"), d("0"),
                d("41016"), d("1"), d("0.92"),
                d("30559.198725938702"), d("31513.72644890483"), d("27088.925181930557"),
                d("35759.78125"), d("31711.774012500002"), essReduction,
                d("15000"),
                spcManual, d("136150982.73"), d("116622000"), d("0"));
    }

    static List<Machine> janMachines() {
        return List.of(
            mc("PS", "PM2", "제지2", "0.0", "0.0", "0.0", "TON", "0.0"),
            mc("PS", "PM3", "제지3", "700.6666666666666", "20800.0", "3200.0", "TON", "25918.231614180884"),
            mc("HL", "TM3", "화장지3", "134.0", "2790.362847222222", "584.2003980376534", "TON", "308.0"),
            mc("HL", "TM4", "화장지4", "626.0", "2838.5", "839.3844109084497", "TON", "1440.0"),
            mc("HL", "TM5", "화장지5", "720.0", "4285.35119047619", "904.6689517376518", "TON", "2484.0"),
            mc("HL", "RP2", "가공2", "0.0", "173.57373796243462", "0.0", "EA", "0.0"),
            mc("HL", "RP3", "가공3", "663.0", "138.76490973825898", "0.0", "EA", "5736000.0"),
            mc("HL", "RP4", "가공4", "296.0", "135.3", "0.0", "EA", "4418000.0"),
            mc("HL", "RP5", "가공5", "472.0", "64.12273799776447", "0.0", "EA", "7033000.0"),
            mc("HL", "RP6", "가공6", "671.0", "308.0", "0.0", "EA", "15098000.0"),
            mc("HL", "SN5", "생리대5", "352.0", "432.26820449999997", "36.393671493968", "EA", "14170000.0"),
            mc("HL", "SN6", "생리대6", "528.0", "653.2052868000001", "54.59050724095201", "EA", "25050000.0"));
    }

    /** 상대 오차 1e-9 (엑셀 double 연산과 BigDecimal 차이) */
    static void near(String expected, BigDecimal actual, String label) {
        BigDecimal e = d(expected);
        BigDecimal diff = e.subtract(actual).abs();
        BigDecimal tol = e.abs().multiply(d("1e-9")).max(d("1e-6"));
        assertTrue(diff.compareTo(tol) <= 0, label + ": 엑셀 " + expected + " / 계산 " + actual.toPlainString());
    }

    static void exact(String expected, BigDecimal actual, String label) {
        assertEquals(0, d(expected).compareTo(actual), label + ": 엑셀 " + expected + " / 계산 " + actual.toPlainString());
    }

    @Test void jan2026_matchesExcel_plantTotals() {
        Result r = PowerBillCalculator.calculate(new Input(2026, 1, janBasis(null, true), janMachines()));
        assertTrue(r.complete(), r.missing().toString());
        // 달력·부하 시간
        assertEquals(21, r.calendar().weekdays());
        exact("380", r.loads().lightHours(), "경부하 시간 GF");
        exact("238", r.loads().midHours(), "중부하 시간 GG");
        exact("126", r.loads().peakHours(), "최대부하 시간 GH");
        // 사용량
        near("21333010.005831327", r.totals().totalKwh(), "총 전력사용량 AI");
        near("836778.88125", r.ess().chargeLightKwh(), "ESS 충전 HR");
        near("20496231.124581326", r.totals().mainKwh(), "모고객 C");
        near("9989.7", r.ess().peakReductionKw(), "최대수요전력 감축량 II");
        // 모고객 요금 (ROUNDDOWN 결과 → 정확히 같아야 함)
        exact("335888280", r.mainBill().base(), "기본요금 GL");
        exact("1181311283", r.mainBill().mid(), "중부하요금 GM");
        exact("712126160", r.mainBill().peak(), "최대부하요금 GN");
        exact("1351408574", r.mainBill().light(), "경부하요금 GO");
        exact("184466080", r.mainBill().climate(), "기후환경 GP");
        exact("102481155", r.mainBill().fuelAdj(), "연료비조정 GQ");
        exact("0", r.mainBill().powerFactor(), "지상역률 GR");
        exact("-81815643", r.mainBill().reduction(), "감액 GT");
        exact("102218370", r.mainBill().fund(), "전력기금 GX");
        exact("3888084259", r.mainBill().total(), "모고객 합계 GY");
        exact("121944871", r.essBill().total(), "ESS 합계 HH");
        exact("139938083", r.ess().savingKrw(), "ESS 절감 HK");
        near("134340559.68", r.totals().spc(), "SPC 지급금 HJ");
        // 공장 합계·단가
        exact("4010029130", r.totals().kepco(), "한전 L");
        near("4144369689.68", r.totals().withSpc(), "한전+SPC M");
        near("3891596706.95", r.totals().accounting(), "회계비용 N");
        near("187.97296438261023", r.totals().kepcoUnitPrice(), "단가 O");
        near("194.27027355948113", r.totals().spcUnitPrice(), "단가 P");
        near("182.4213604121613", r.totals().accountingUnitPrice(), "단가 Q");
        near("2736320.4061824195", r.laminating().accountingCost(), "라미네이팅 회계 LE");
    }

    @Test void jan2026_matchesExcel_machines() {
        Result r = PowerBillCalculator.calculate(new Input(2026, 1, janBasis(null, true), janMachines()));
        Map<String, String[]> e = new LinkedHashMap<>();
        // 코드 → {회계비용, 전력비 원단위, 한전, SPC 포함}
        e.put("PM2", new String[]{"0.0", "0.0", "0.0", "0.0"});
        e.put("PM3", new String[]{"2683880345.7759366", "103.55183122553315", "2765558504.2446327", "2858207875.419651"});
        e.put("TM3", new String[]{"133217004.5405796", "432.5227420148688", "137271179.17050135", "141869920.58605278"});
        e.put("TM4", new String[]{"342213051.98303807", "237.64795276599867", "352627574.349476", "364441001.17530787"});
        e.put("TM5", new String[]{"566813250.2691569", "228.18568851415336", "584062999.3313701", "603629777.4456617"});
        e.put("RP2", new String[]{"0.0", "0.0", "0.0", "0.0"});
        e.put("RP3", new String[]{"16782972.234705597", "2.925901714558158", "17293726.10192604", "17873085.69462939"});
        e.put("RP4", new String[]{"7305756.578874566", "1.6536343546569865", "7528091.655966282", "7780291.331728948"});
        e.put("RP5", new String[]{"5521152.550683058", "0.7850351984477546", "5689177.020803076", "5879770.954242477"});
        e.put("RP6", new String[]{"37700657.71366055", "2.4970630357438437", "38847996.603025295", "40149448.89599084"});
        e.put("SN5", new String[]{"30359425.143804535", "2.1425141244745616", "31283349.32016243", "32331377.2820779"});
        e.put("SN6", new String[]{"65066769.75337785", "2.5974758384581977", "67046937.73639799", "69293086.79126479"});
        for (MachineResult m : r.machines()) {
            String[] x = e.get(m.code());
            near(x[0], m.accountingCost(), m.name() + " 회계비용");
            near(x[2], m.kepcoCost(), m.name() + " 한전");
            near(x[3], m.spcCost(), m.name() + " SPC 포함");
            if (m.costPerUnit() != null) near(x[1], m.costPerUnit(), m.name() + " 전력비 원단위");
            else assertEquals(0, d(x[1]).signum(), m.name() + " 원단위 없음");
        }
        assertEquals("천원/ton", r.machines().get(1).costUnitLabel());
        assertEquals("원/EA", r.machines().get(6).costUnitLabel());
        // 호기 비율 + 라미네이팅 = 100%
        BigDecimal sum = r.machines().stream().map(MachineResult::ratio).reduce(BigDecimal.ZERO, BigDecimal::add).add(r.laminating().ratio());
        near("1", sum, "비율 합계");
    }

    @Test void spcManual_overridesCalculated() {
        Result r = PowerBillCalculator.calculate(new Input(2026, 1, janBasis(d("100000000"), true), janMachines()));
        exact("100000000", r.totals().spc(), "SPC 직접 입력");
        assertTrue(r.totals().spcManual());
        near("134340559.68", r.ess().spcCalcKrw(), "계산 SPC 참고값");
    }

    @Test void noPeakReduction_zeroReductionAndLowerSaving() {
        Result r = PowerBillCalculator.calculate(new Input(2026, 1, janBasis(null, false), janMachines()));
        exact("0", r.ess().peakReductionKw(), "감축량");
        exact("0", r.mainBill().reduction(), "감액");
    }

    @Test void missingBasis_isZero_andListed_noFakeValue() {
        Basis empty = new Basis(null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, false, null, null, null, null, null);
        Result r = PowerBillCalculator.calculate(new Input(2026, 1, empty, List.of(new Machine("PS", "PM3", "제지3", null, null, null, "TON", null))));
        assertFalse(r.complete());
        assertTrue(r.missing().contains("경부하 단가"));
        assertTrue(r.missing().contains("제지3 가동시간"));
        assertTrue(r.missing().contains("DR정산금"));
        exact("0", r.totals().totalKwh(), "총 사용량");
    }

    @Test void powerFactorBrackets() {
        assertEquals(0, d("0.006").compareTo(PowerBillCalculator.pfRate(d("0.96"))));
        assertEquals(0, d("0.002").compareTo(PowerBillCalculator.pfRate(d("0.93"))));
        assertEquals(0, BigDecimal.ZERO.compareTo(PowerBillCalculator.pfRate(d("0.92"))));
        assertEquals(0, d("-0.002").compareTo(PowerBillCalculator.pfRate(d("0.915"))));
        assertEquals(0, BigDecimal.ZERO.compareTo(PowerBillCalculator.pfRate(d("0.80"))));
    }

    @Test void runHoursOverMonth_clamped_warn() {
        Result r = PowerBillCalculator.calculate(new Input(2026, 1, janBasis(null, true),
                List.of(new Machine("PS", "PM3", "제지3", d("800"), d("100"), d("10"), "TON", d("1")))));
        exact("744", r.machines().get(0).runHours(), "가동시간 상한");
        assertTrue(r.warnings().stream().anyMatch(w -> w.contains("월 전체시간")));
    }
}
