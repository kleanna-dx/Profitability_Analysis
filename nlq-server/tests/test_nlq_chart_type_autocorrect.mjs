/*
 * ─────────────────────────────────────────────────────────────────────────
 * test_nlq_chart_type_autocorrect.mjs
 * ─────────────────────────────────────────────────────────────────────────
 * 대상: server.mjs L13925 근처 chartType 자동 보정 로직
 *       (사용자 신고 회귀 버그 복구 — [차트] 탭이 사라진 문제)
 *
 * 배경 (사용자 신고 verbatim 2026-11-30):
 *   "[자연어 질의] 결과 화면에서 기존에 있던 [차트] 탭이 갑자기 사라진 문제"
 *   "원래는 [표][차트][SQL] 구조였으며 [차트] 에서 막대형 / 선형 / 원형 / 도넛형
 *    차트를 조회할 수 있었다"
 *   "기존 구현을 찾아 재사용/복구해줘"
 *
 *   사용자 승인 (방안 A):
 *     "기존 builderSuggestChart() 함수 호출 추가 — 서버 응답 보정"
 *
 * 복구 접근:
 *   - LLM 이 'table' 또는 미반환 시, 결과 데이터 shape 으로 chartType 자동 재판정
 *   - 이미 서버에 존재하는 builderSuggestChart(cols, rowCount) 함수 재사용 (L20013)
 *   - rowCount >= 2 && cols.length >= 2 → chart 가능 조건
 *   - 반환값 매핑: { chart_type: 'bar'|'pie'|'table_only' } → chartType
 *
 * 검증 항목:
 *   [A] chartType 자동 보정 블록 존재 + 사용자 신고 주석 명시
 *   [B] builderSuggestChart 호출 복구
 *   [C] LLM 명시 반환값 (bar/line/pie) 존중 — 덮어쓰기 없음
 *   [D] 'table' 또는 미반환 시에만 재판정
 *   [E] 반환값 매핑 (chart_type → chartType, table_only → table 유지)
 *   [F] 빈 결과 / 단일 컬럼 / 실패 안전장치 (try/catch)
 *   [G] builderSuggestChart 함수 시그니처 / 로직 미변경 (Builder VQB 영향 0)
 *   [H] 프론트 hasChart 조건 미변경 (index.html L4038 회귀 보존)
 *   [I] 분석질문 경로 chartType='analysis' / 'table' 하드코딩 블록 미변경 (별도 경로)
 *   [J] 학습 SQL 경로 chartType 판별 로직 (L12668~12684) 미변경
 *
 *   중요: 이 테스트는 server.mjs / index.html 정적 파싱만 수행 (LLM/DB 실행 없음).
 *
 * 실행: node nlq-server/tests/test_nlq_chart_type_autocorrect.mjs
 */

import { readFileSync } from 'node:fs';

const SERVER_MJS_PATH = '/home/user/webapp/nlq-server/server.mjs';
const INDEX_HTML_PATH = '/home/user/webapp/nlq-server/public/index.html';
const serverSrc = readFileSync(SERVER_MJS_PATH, 'utf8');
const indexHtml = readFileSync(INDEX_HTML_PATH, 'utf8');

let passed = 0;
let failed = 0;
const failures = [];

function assert(cond, msg) {
  if (cond) { passed++; console.log('  ✅ ' + msg); }
  else { failed++; failures.push(msg); console.log('  ❌ ' + msg); }
}
function section(title) {
  console.log('\n' + '='.repeat(72));
  console.log(title);
  console.log('='.repeat(72));
}

// ═══════════════════════════════════════════════════════════════════════
// [A] chartType 자동 보정 블록 존재 + 사용자 신고 주석 명시
// ═══════════════════════════════════════════════════════════════════════
section('[A] chartType 자동 보정 블록 존재 (사용자 신고 회귀 버그 복구)');

assert(
  /chartType 자동 보정 — 사용자 신고 회귀 버그 복구/.test(serverSrc),
  'A-1: "chartType 자동 보정 — 사용자 신고 회귀 버그 복구" 주석 명시'
);
assert(
  /\[차트\]\s*탭이\s*갑자기\s*사라진 문제/.test(serverSrc),
  'A-2: 사용자 신고 verbatim 주석 포함 ("[차트] 탭이 갑자기 사라진 문제")'
);
assert(
  /당월 매출이 가장 높은 품목/.test(serverSrc),
  'A-3: 사용자 예시 질의 주석 포함 ("당월 매출이 가장 높은 품목")'
);
assert(
  /\[2026-11-30\]/.test(serverSrc),
  'A-4: 수정 날짜 태그 [2026-11-30] 명시'
);
assert(
  /방안 A/.test(serverSrc) || /사용자 승인/.test(serverSrc),
  'A-5: 사용자 승인 "방안 A" 주석 명시'
);

// ═══════════════════════════════════════════════════════════════════════
// [B] builderSuggestChart 호출 복구
// ═══════════════════════════════════════════════════════════════════════
section('[B] builderSuggestChart 호출 복구 (기존 서버 함수 재사용)');

assert(
  /builderSuggestChart\s*\(\s*_autoCols\s*,\s*rows\.length\s*\)/.test(serverSrc),
  'B-1: builderSuggestChart(_autoCols, rows.length) 호출 존재'
);
assert(
  /Object\.keys\s*\(\s*rows\[0\]\s*\|\|\s*\{\}\s*\)/.test(serverSrc),
  'B-2: cols 는 Object.keys(rows[0] || {}) 로 안전 추출'
);
assert(
  /finalChartType\s*=\s*chartType\s*\|\|\s*'table'/.test(serverSrc),
  'B-3: finalChartType 초기값은 chartType || "table" (기존 fallback 동작 유지)'
);

// ═══════════════════════════════════════════════════════════════════════
// [C] LLM 명시 반환값 (bar/line/pie) 존중 — 덮어쓰기 없음
// ═══════════════════════════════════════════════════════════════════════
section('[C] LLM 명시 반환값 존중 (덮어쓰기 금지)');

// 보정은 "finalChartType === 'table'" 일 때만 트리거 → bar/line/pie 는 건너뜀
assert(
  /if\s*\(\s*finalChartType\s*===\s*['"]table['"]\s*&&/.test(serverSrc),
  'C-1: finalChartType === "table" 일 때만 자동 보정 진입 (bar/line/pie 는 건너뜀)'
);
// 추가 가드: rows 가 배열이고 데이터 있는 경우만
assert(
  /Array\.isArray\s*\(\s*rows\s*\)\s*&&\s*rows\.length\s*>\s*0/.test(serverSrc),
  'C-2: Array.isArray(rows) && rows.length > 0 가드 (빈 결과 보정 안 함)'
);

// ═══════════════════════════════════════════════════════════════════════
// [D] 'table' 또는 미반환 시에만 재판정
// ═══════════════════════════════════════════════════════════════════════
section('[D] 미반환/table 시에만 재판정 (LLM 결정 우선)');

// chartType || 'table' 로 falsy 는 'table' 로 정규화 → 그 다음 보정 트리거
assert(
  /let\s+finalChartType\s*=\s*chartType\s*\|\|\s*['"]table['"]/.test(serverSrc),
  'D-1: chartType 미반환(undefined/null) 도 \'table\' 로 정규화된 후 보정 진입'
);

// ═══════════════════════════════════════════════════════════════════════
// [E] 반환값 매핑 (chart_type → chartType, table_only → table 유지)
// ═══════════════════════════════════════════════════════════════════════
section('[E] 반환값 매핑 (chart_type → chartType)');

// builderSuggestChart 반환은 { chart_type: 'bar'|'pie'|'table_only' }
// 'bar' 또는 'pie' 만 덮어쓰고, 'table_only' 는 무시 (→ 'table' 유지)
assert(
  /_autoSuggest\.chart_type\s*===\s*['"]bar['"]\s*\|\|\s*_autoSuggest\.chart_type\s*===\s*['"]pie['"]/.test(serverSrc),
  'E-1: bar/pie 반환일 때만 덮어씀 (table_only → table 유지, 기존 동작)'
);
assert(
  /finalChartType\s*=\s*_autoSuggest\.chart_type/.test(serverSrc),
  'E-2: finalChartType = _autoSuggest.chart_type (snake_case → camelCase 매핑)'
);

// 응답 최종 사용: chartType: finalChartType
assert(
  /chartType:\s*finalChartType/.test(serverSrc),
  'E-3: result.chartType = finalChartType (최종 응답 적용)'
);

// 과거 `chartType: chartType || 'table'` 는 제거 (중복 방지)
const oldFallbackMatches = (serverSrc.match(/chartType:\s*chartType\s*\|\|\s*['"]table['"]/g) || []).length;
assert(
  oldFallbackMatches === 0,
  `E-4: 기존 'chartType: chartType || "table"' fallback 은 제거됨 (발견: ${oldFallbackMatches}건)`
);

// ═══════════════════════════════════════════════════════════════════════
// [F] 빈 결과 / 실패 안전장치 (try/catch)
// ═══════════════════════════════════════════════════════════════════════
section('[F] 안전장치 (try/catch + 기본값 유지)');

// 자동 보정 블록 안에 try/catch 존재
const autocorrectBlock = serverSrc.match(/let\s+finalChartType\s*=[\s\S]{0,2500}?chartType:\s*finalChartType/);
assert(
  autocorrectBlock && /try\s*\{[\s\S]*?catch\s*\(_e\)/.test(autocorrectBlock[0]),
  'F-1: 자동 보정 로직 전체가 try/catch 로 보호됨'
);
assert(
  autocorrectBlock && /보정 실패해도 원래 로직 그대로/.test(autocorrectBlock[0]),
  'F-2: "보정 실패해도 원래 로직 그대로 유지" 주석 명시 (안전장치 의도)'
);
assert(
  autocorrectBlock && /console\.warn/.test(autocorrectBlock[0]),
  'F-3: 보정 실패 시 console.warn 로그 (운영 디버깅용)'
);

// 성공 시 로그
assert(
  autocorrectBlock && /console\.log\(`\[NLQ\] chartType 자동 보정/.test(autocorrectBlock[0]),
  'F-4: 보정 성공 시 console.log 로그 (운영 가시성)'
);

// ═══════════════════════════════════════════════════════════════════════
// [G] builderSuggestChart 함수 시그니처 / 로직 미변경 (Builder VQB 영향 0)
// ═══════════════════════════════════════════════════════════════════════
section('[G] builderSuggestChart 함수 자체는 미변경 (Builder VQB 영향 0)');

// 함수 정의 그대로 유지
assert(
  /function\s+builderSuggestChart\s*\(\s*cols\s*,\s*rowCount\s*\)\s*\{/.test(serverSrc),
  'G-1: builderSuggestChart(cols, rowCount) 함수 시그니처 그대로'
);
assert(
  /if\s*\(\s*rowCount\s*===\s*0\s*\|\|\s*cols\.length\s*<\s*2\s*\)\s*return\s*\{\s*chart_type:\s*['"]table_only['"]/.test(serverSrc),
  'G-2: builderSuggestChart 내부 로직 라인 1 유지 (rowCount===0 || cols<2 → table_only)'
);
assert(
  /if\s*\(\s*rowCount\s*<=\s*6\s*&&\s*dataCols\.length\s*===\s*1\s*\)\s*return\s*\{\s*chart_type:\s*['"]pie['"]/.test(serverSrc),
  'G-3: builderSuggestChart 내부 로직 라인 2 유지 (rowCount<=6 && dataCols===1 → pie)'
);
assert(
  /if\s*\(\s*rowCount\s*<=\s*30\s*\)\s*return\s*\{\s*chart_type:\s*['"]bar['"]/.test(serverSrc),
  'G-4: builderSuggestChart 내부 로직 라인 3 유지 (rowCount<=30 → bar)'
);

// Builder VQB 기존 호출부 2곳 유지 + NLQ 자동 보정 신규 1곳 = 총 3곳
//   주의: 주석(//) 안의 "builderSuggestChart(...)" 텍스트 + 함수 정의 라인도
//   단순 grep 에는 매치되므로, "주석(//) 이 아닌 라인 중 '('이 뒤따르면서 'function' 접두가 없는" 호출만 셈.
const callLines = serverSrc.split('\n').filter((line) => {
  const trimmed = line.trim();
  if (trimmed.startsWith('//')) return false;                      // 주석 라인 제외
  if (/function\s+builderSuggestChart\s*\(/.test(trimmed)) return false;  // 함수 정의 제외
  return /builderSuggestChart\s*\(/.test(trimmed);
});
assert(
  callLines.length === 3,
  `G-5: builderSuggestChart 실제 호출부 총 3곳 (Builder VQB 2곳 + NLQ 자동 보정 1곳). 현재: ${callLines.length}곳`
);

// ═══════════════════════════════════════════════════════════════════════
// [H] 프론트 hasChart 조건 미변경 (index.html L4038 회귀 보존)
// ═══════════════════════════════════════════════════════════════════════
section('[H] 프론트 hasChart 조건 미변경 (기존 차트 렌더 로직 그대로 재사용)');

// L4038 기존 조건 유지
assert(
  /const\s+hasChart\s*=\s*data\.chartType\s*&&\s*data\.chartType\s*!==\s*['"]table['"]/.test(indexHtml),
  'H-1: const hasChart = data.chartType && data.chartType !== "table" 조건 유지'
);

// L4051 차트 탭 DOM 유지
assert(
  /data-panel="\$\{id\}_chart"[\s\S]{0,200}?!hasChart\s*\?\s*['"]style="display:none"['"]\s*:\s*['"]['"]/.test(indexHtml),
  'H-2: 차트 탭 DOM 의 !hasChart display:none 조건 유지'
);

// L4199 차트 패널 DOM 유지
assert(
  /id="\$\{id\}_chart"\s*class="res-panel"\s*style="\$\{!hasChart\s*\?\s*['"]display:none['"]\s*:\s*['"]['"]/.test(indexHtml),
  'H-3: 차트 패널 DOM 의 !hasChart display:none 조건 유지'
);

// L4275 Chart.js 렌더 조건 유지
assert(
  /if\s*\(\s*hasChart\s*&&\s*data\.data\s*&&\s*data\.data\.length\s*>\s*0\s*\)/.test(indexHtml),
  'H-4: Chart.js 렌더 조건 (hasChart && data.data.length > 0) 유지'
);

// L4283 초기 차트 유형 선택 로직 유지
assert(
  /const\s+initialType\s*=\s*\(data\.chartType\s*&&\s*data\.chartType\s*!==\s*['"]table['"]\)\s*\?\s*data\.chartType\s*:\s*['"]bar['"]/.test(indexHtml),
  'H-5: 초기 차트 유형 선택 로직 (data.chartType !== "table" ? data.chartType : "bar") 유지'
);

// L4285 지원 차트 유형 배열 유지 (막대형/선형/원형/도넛형)
assert(
  /const\s+supported\s*=\s*\[['"]bar['"]\s*,\s*['"]line['"]\s*,\s*['"]pie['"]\s*,\s*['"]doughnut['"]\s*\]/.test(indexHtml),
  'H-6: 지원 차트 유형 배열 ["bar","line","pie","doughnut"] 그대로 (막대/선/원/도넛)'
);

// renderMsgChart 호출 유지
assert(
  /renderMsgChart\s*\(\s*chartId\s*,\s*data\s*\)/.test(indexHtml),
  'H-7: renderMsgChart(chartId, data) 호출 그대로 유지'
);

// ═══════════════════════════════════════════════════════════════════════
// [I] 분석질문 경로 (chartType='analysis' / 'table' 하드코딩) 미변경
// ═══════════════════════════════════════════════════════════════════════
section('[I] 분석질문 경로 (별도 로직) 미변경');

// L12311/L12423: chartType: 'analysis' 하드코딩 유지
const analysisHardcodeMatches = (serverSrc.match(/chartType:\s*['"]analysis['"]/g) || []).length;
assert(
  analysisHardcodeMatches >= 2,
  `I-1: chartType: 'analysis' 하드코딩 블록 유지 (발견: ${analysisHardcodeMatches}건)`
);

// L12592: chartType: 'table' + 주석 "표 탭이 기본 활성" 유지 (RESULT_BASED 분석 경로)
assert(
  /chartType:\s*['"]table['"]\s*,\s*chartConfig:\s*\{\}\s*,?\s*(?:\/\/\s*←\s*표 탭이 기본 활성|\/\*.*표 탭이 기본 활성)/.test(serverSrc)
  || /chartType:\s*['"]table['"]\s*,\s*chartConfig:\s*\{\}[\s\S]{0,80}?표 탭이 기본 활성/.test(serverSrc),
  'I-2: RESULT_BASED 분석 경로 chartType: "table" 하드코딩 유지 (별도 로직)'
);

// ═══════════════════════════════════════════════════════════════════════
// [J] 학습 SQL 경로 chartType 판별 로직 미변경 (L12668~12684)
// ═══════════════════════════════════════════════════════════════════════
section('[J] 학습 SQL 경로 (별도 LLM 판별) 미변경');

// 학습 SQL 경로의 전용 chart 판별 LLM 호출 유지
assert(
  /주어진 SQL의 결과에 가장 적합한 차트 유형을 판단/.test(serverSrc),
  'J-1: 학습 SQL 경로 chart 판별 전용 LLM 프롬프트 유지'
);
assert(
  /chartParsed\.chartType\s*\|\|\s*['"]table['"]/.test(serverSrc),
  'J-2: 학습 SQL 경로 chartType fallback 로직 유지 (chartParsed.chartType || "table")'
);

// ═══════════════════════════════════════════════════════════════════════
// 요약
// ═══════════════════════════════════════════════════════════════════════
console.log('\n' + '='.repeat(72));
console.log(`PASS: ${passed}   FAIL: ${failed}`);
console.log('='.repeat(72));
if (failed > 0) {
  console.log('\n[실패 목록]');
  for (const f of failures) console.log('  - ' + f);
  process.exit(1);
}
process.exit(0);
