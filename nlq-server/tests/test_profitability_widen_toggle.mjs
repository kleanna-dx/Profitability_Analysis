/*
 * ─────────────────────────────────────────────────────────────────────────
 * test_profitability_widen_toggle.mjs
 * ─────────────────────────────────────────────────────────────────────────
 * 대상: index.html 의 수익성분석 '[넓게 보기]' 토글 버튼 확장
 *       + 기존 제조원가 '[넓게 보기]' 회귀 보존
 *       + 제조원가 전용 '개당 단가' 강조 분리 (사이드이펙트 방지)
 *
 * 배경 (사용자 요구 verbatim 2026-11-30):
 *   "[수익성분석] 자연어 질의 결과 테이블에도 **제조원가에 이미 구현되어
 *    있는 [넓게 보기] 기능을 동일하게 추가해줘.**"
 *
 *   "제조원가 쪽의 기존 [넓게 보기] 구현을 먼저 확인해서 ... 가능한 한 그대로
 *    재사용해서 수익성분석 결과 테이블에도 적용해줘."
 *
 *   "별도의 새로운 디자인이나 로직을 만들지 말고 제조원가와 동일한 UX로 맞춰줘."
 *
 *   "공통 컴포넌트화하거나 리팩터링하면서 기존 동작을 변경하지 말 것"
 *
 *   "이번 수정은 화면 표시 기능만 추가하는 작업이다."
 *
 * 검증 항목:
 *   [A] 게이팅 확장 — manufacturing-cost + profitability 양쪽 트리거
 *   [B] 기존 제조원가 게이팅 회귀 — manufacturing-cost 여전히 true
 *   [C] unit-price 강조 분리 — 제조원가일 때만 true (수익성 분석은 false)
 *   [D] 함수 시그니처 호환성 — 11번째 인자 unitPriceHighlight 추가, 기존 호출부 무영향
 *   [E] appendAnalysisOnlyMessage 호출부는 기존대로 (10개 인자, false 하드코딩)
 *   [F] CSS 클래스 재사용 — 신규 클래스 없음 (mfg-widen-btn, mfg-widened, mfg-widen-active 그대로)
 *   [G] 토글 로직 변경 없음 — initAnalysisDetailTable 내 widenable 분기 로직 그대로
 *   [H] AreaTabs.snapshot 폴백 로직 유지 — data.area 폴백 유지
 *   [I] 호환 fallback — unitPriceHighlight 미지정 시 showWidenButton 과 동일 값 (기존 동작)
 *
 *   중요: 이 테스트는 index.html 정적 파싱만 수행 (LLM/DB/브라우저 실행 없음).
 *
 * 실행: node nlq-server/tests/test_profitability_widen_toggle.mjs
 */

import { readFileSync } from 'node:fs';

const INDEX_HTML_PATH = '/home/user/webapp/nlq-server/public/index.html';
const html = readFileSync(INDEX_HTML_PATH, 'utf8');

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
// [A] 게이팅 확장 — manufacturing-cost + profitability 양쪽 트리거
// ═══════════════════════════════════════════════════════════════════════
section('[A] 게이팅 확장 — manufacturing-cost + profitability 양쪽 트리거');

// 신규 게이팅 조건 존재 확인 (|| 로 수익성분석 추가)
assert(
  /_mfgShowWidenBtn\s*=\s*\(_areaForWiden\s*===\s*'manufacturing-cost'\s*\|\|\s*_areaForWiden\s*===\s*'profitability'\)/.test(html),
  'A-1: 게이팅 조건이 (manufacturing-cost || profitability) 로 확장됨'
);

// 사용자 요구 사항 주석 반영 확인
assert(
  /수익성분석도 동일 UX 로/.test(html) || /수익성분석도 동일 UX로/.test(html),
  'A-2: "수익성분석도 동일 UX" 주석 명시 (설계 의도 기록)'
);

assert(
  /기존 제조원가 동작은 그대로 유지/.test(html),
  'A-3: "기존 제조원가 동작은 그대로 유지" 주석 명시 (회귀 보존 의도)'
);

// ═══════════════════════════════════════════════════════════════════════
// [B] 기존 제조원가 게이팅 회귀 — manufacturing-cost 여전히 true
// ═══════════════════════════════════════════════════════════════════════
section('[B] 기존 제조원가 게이팅 회귀 보존');

// 'manufacturing-cost' 트리거 조건 여전히 존재
assert(
  /_areaForWiden\s*===\s*'manufacturing-cost'/.test(html),
  'B-1: manufacturing-cost 트리거 조건 여전히 존재'
);

// AreaTabs.snapshot 사용 로직 유지
assert(
  /window\.AreaTabs\s*&&\s*typeof\s*window\.AreaTabs\.snapshot\s*===\s*'function'/.test(html),
  'B-2: AreaTabs.snapshot() 조회 로직 유지'
);

// try/catch 폴백 유지
assert(
  /catch\s*\(_\)\s*\{\s*[\s\S]{0,200}?_mfgShowWidenBtn\s*=\s*false/.test(html),
  'B-3: try/catch 폴백 로직 유지 (실패 시 widen 미노출)'
);

// ═══════════════════════════════════════════════════════════════════════
// [C] unit-price 강조 분리 — 제조원가일 때만 true
// ═══════════════════════════════════════════════════════════════════════
section('[C] unit-price 강조 분리 (사이드이펙트 방지)');

// _mfgShowUnitPriceHighlight 변수 신규 추가 확인
assert(
  /let\s+_mfgShowUnitPriceHighlight\s*=\s*false/.test(html),
  'C-1: _mfgShowUnitPriceHighlight 변수 신규 선언 (별도 분리)'
);

// unit-price 강조는 제조원가일 때만 true
assert(
  /_mfgShowUnitPriceHighlight\s*=\s*\(_areaForWiden\s*===\s*'manufacturing-cost'\)/.test(html),
  'C-2: unit-price 강조는 manufacturing-cost 일 때만 true (수익성 분석은 false)'
);

// 사이드이펙트 설명 주석 존재
assert(
  /사이드이펙트/.test(html) || /side.?effect/i.test(html),
  'C-3: 사이드이펙트 설명 주석 존재 (왜 분리했는지 명시)'
);

// catch 블록에서 unitPrice 도 false 폴백
assert(
  /catch\s*\(_\)\s*\{[\s\S]{0,200}?_mfgShowUnitPriceHighlight\s*=\s*false/.test(html),
  'C-4: catch 블록에서 _mfgShowUnitPriceHighlight 도 false 폴백'
);

// ═══════════════════════════════════════════════════════════════════════
// [D] 함수 시그니처 호환성 — 11번째 인자 unitPriceHighlight 추가
// ═══════════════════════════════════════════════════════════════════════
section('[D] 함수 시그니처 호환성 — 11번째 인자 추가');

// buildAnalysisDetailTable 시그니처에 unitPriceHighlight 추가
assert(
  /function\s+buildAnalysisDetailTable\s*\(\s*tableId\s*,\s*rows\s*,\s*columnOrder\s*,\s*columnLabels\s*,\s*rowCount\s*,\s*sql\s*,\s*fromHistory\s*,\s*periodInfo\s*,\s*showWidenButton\s*,\s*appliedCostBasis\s*,\s*unitPriceHighlight\s*\)/.test(html),
  'D-1: buildAnalysisDetailTable 시그니처에 11번째 인자 unitPriceHighlight 추가'
);

// aggregate 호출부 (L4116 → L4129) — 11번째 인자 _mfgShowUnitPriceHighlight 전달
assert(
  /buildAnalysisDetailTable\s*\(\s*detailTableId\s*,[\s\S]{0,400}?_mfgShowWidenBtn\s*,[\s\S]{0,80}?_mfgShowUnitPriceHighlight\s*\)/.test(html),
  'D-2: aggregate 호출부(appendBotMessage)가 11번째 인자 _mfgShowUnitPriceHighlight 전달'
);

// ═══════════════════════════════════════════════════════════════════════
// [E] appendAnalysisOnlyMessage 호출부는 기존대로 (10개 인자, false 하드코딩)
// ═══════════════════════════════════════════════════════════════════════
section('[E] appendAnalysisOnlyMessage 호출부는 기존대로 (영향 없음)');

// analysis 호출부는 9번째 인자가 false 하드코딩 (기존 유지)
// — 분석질문 전용 상세표는 넓게보기 미노출 유지 (사용자 요구는 "결과 테이블")
assert(
  /buildAnalysisDetailTable\s*\(\s*tableId\s*,\s*rows\s*,\s*columnOrder\s*,\s*columnLabels\s*,\s*rowCount\s*,\s*sql\s*,\s*fromHistory\s*,\s*periodInfo\s*,\s*false\s*,/.test(html),
  'E-1: appendAnalysisOnlyMessage 호출부는 9번째 인자(false) 하드코딩 유지'
);

// analysis 호출부에 11번째 인자 _mfgShowUnitPriceHighlight 유사 변수 전달 없음 (기존 그대로)
// → 즉, 호출부는 10개 인자까지만 전달 → unitPriceHighlight=undefined → fallback 발동
// 이 섹션의 검증은 "analysis 호출부에서 _mfgShowUnitPriceHighlight 같은 신규 변수를 쓰지 않음" 을 확인
const analysisOnlyBlock = html.match(/function\s+appendAnalysisOnlyMessage[\s\S]{0,4000}?^\}/m);
assert(
  analysisOnlyBlock && !/_mfgShowUnitPriceHighlight/.test(analysisOnlyBlock[0]),
  'E-2: appendAnalysisOnlyMessage 함수 내부에 _mfgShowUnitPriceHighlight 변수 없음 (기존 호출부 무영향)'
);
assert(
  analysisOnlyBlock && !/_mfgShowWidenBtn/.test(analysisOnlyBlock[0]),
  'E-3: appendAnalysisOnlyMessage 함수 내부에 _mfgShowWidenBtn 변수 없음 (기존 호출부 무영향)'
);

// ═══════════════════════════════════════════════════════════════════════
// [F] CSS 클래스 재사용 — 신규 클래스 없음
// ═══════════════════════════════════════════════════════════════════════
section('[F] CSS 클래스 재사용 — 신규 클래스 생성 없음');

// 기존 CSS 클래스 그대로 유지 (디자인 변경 없음)
const existingClasses = [
  '.mfg-widen-btn',
  '.mfg-widen-btn:hover',
  '.mfg-widen-btn.is-active',
  '.msg-bot.mfg-widened',
  '.msg-bot-inner.mfg-widened',
  '.analysis-detail-wrap.mfg-widened',
  '.chat-area.mfg-widen-active',
];
for (const cls of existingClasses) {
  assert(html.includes(cls), `F-reuse: 기존 CSS 클래스 "${cls}" 재사용 (신규 클래스 생성 없음)`);
}

// 수익성 전용 신규 클래스가 만들어지지 않았는지 확인 (공통화 금지)
const forbiddenNewClasses = [
  'pf-widen-btn', 'profitability-widen-btn', 'pf-widened',
  'profit-widen-btn', 'widen-btn-profitability',
  'widen-btn-common', 'common-widen-btn', 'universal-widen-btn',
];
for (const cls of forbiddenNewClasses) {
  assert(!html.includes(cls), `F-no-new: 신규/공통화 클래스 "${cls}" 생성 안 됨 (기존 그대로 재사용)`);
}

// 아이콘도 동일 재사용 (fa-arrows-alt-h)
assert(
  /class=["']fas fa-arrows-alt-h["']/.test(html),
  'F-icon: 기존 아이콘 fa-arrows-alt-h 그대로 재사용'
);

// 버튼 라벨 재사용 (data-widen-label + "넓게 보기")
assert(
  /data-widen-label[^>]*>넓게 보기</.test(html),
  'F-label: 기존 "넓게 보기" 라벨 그대로 재사용'
);

// 토글 라벨 "기본 크기" 재사용
assert(
  /label\.textContent\s*=\s*'기본 크기'/.test(html),
  'F-toggle-label: 토글 시 "기본 크기" 라벨 전환 로직 유지'
);

// ═══════════════════════════════════════════════════════════════════════
// [G] 토글 로직 변경 없음 — initAnalysisDetailTable widenable 분기 그대로
// ═══════════════════════════════════════════════════════════════════════
section('[G] 토글 로직 변경 없음 — widenable 분기 그대로');

// initAnalysisDetailTable 시그니처에 widenable (6번째 인자) 유지
assert(
  /function\s+initAnalysisDetailTable\s*\(\s*tableId\s*,\s*rows\s*,\s*columnOrder\s*,\s*columnLabels\s*,\s*fromHistory\s*,\s*widenable\s*,/.test(html),
  'G-1: initAnalysisDetailTable 시그니처 유지 (6번째 인자 widenable)'
);

// widenable 분기 내 applyWidened / applyDefault 함수 유지
assert(
  /const\s+applyWidened\s*=\s*\(\)\s*=>/.test(html),
  'G-2: applyWidened 토글 함수 유지'
);
assert(
  /const\s+applyDefault\s*=\s*\(\)\s*=>/.test(html),
  'G-3: applyDefault 토글 함수 유지'
);

// addClass / removeClass 로 is-active, mfg-widened 토글 유지
assert(
  /btn\.classList\.add\(['"]is-active['"]\)/.test(html),
  'G-4: btn.classList.add("is-active") 토글 유지'
);
assert(
  /btn\.classList\.remove\(['"]is-active['"]\)/.test(html),
  'G-5: btn.classList.remove("is-active") 토글 유지'
);
assert(
  /wrap\.classList\.add\(['"]mfg-widened['"]\)/.test(html),
  'G-6: wrap.classList.add("mfg-widened") 토글 유지'
);
assert(
  /wrap\.classList\.remove\(['"]mfg-widened['"]\)/.test(html),
  'G-7: wrap.classList.remove("mfg-widened") 토글 유지'
);

// chatArea overflow-x hidden 전환 유지
assert(
  /chatArea\.classList\.add\(['"]mfg-widen-active['"]\)/.test(html),
  'G-8: chatArea mfg-widen-active 토글 유지 (가로 스크롤 방지)'
);

// 세로 크기 변경 금지 — height / max-height 조작 없음 (토글 로직 안에)
// (주의: 다른 CSS 블록에 .max-h-, max-height: 등이 있을 수 있으므로 토글 함수 범위만 체크)
const toggleBlock = html.match(/const\s+applyWidened\s*=[\s\S]{0,2000}?const\s+applyDefault\s*=[\s\S]{0,2000}?btn\.addEventListener\('click'/);
assert(
  toggleBlock && !/\.style\.height\s*=/.test(toggleBlock[0]) && !/\.style\.maxHeight\s*=/.test(toggleBlock[0]),
  'G-9: 토글 함수 내부에 height/maxHeight 조작 없음 (세로 크기 변경 금지 유지)'
);

// 창 크기 변경 반응 로직 유지
assert(
  /window\.addEventListener\(['"]resize['"]\s*,\s*\(\)\s*=>\s*\{[\s\S]{0,300}?btn\.classList\.contains\(['"]is-active['"]\)/.test(html),
  'G-10: window resize 리스너 유지 (확장 상태에서 폭 재계산)'
);

// computeMaxWidth 함수 유지
assert(
  /const\s+computeMaxWidth\s*=\s*\(\)\s*=>/.test(html),
  'G-11: computeMaxWidth 함수 유지 (SAFETY_MARGIN 등)'
);

// SAFETY_MARGIN 상수 유지
assert(
  /SAFETY_MARGIN\s*=\s*32/.test(html),
  'G-12: SAFETY_MARGIN=32 안전 여백 상수 유지'
);

// ═══════════════════════════════════════════════════════════════════════
// [H] AreaTabs.snapshot 폴백 로직 유지 — data.area 폴백 유지
// ═══════════════════════════════════════════════════════════════════════
section('[H] AreaTabs.snapshot 폴백 로직 유지');

// data.area 폴백 유지 (AreaTabs 미로드 시)
assert(
  /if\s*\(\s*!_areaForWiden\s*&&\s*data\s*&&\s*typeof\s+data\.area\s*===\s*'string'\s*\)\s*\{[\s\S]{0,80}?_areaForWiden\s*=\s*data\.area/.test(html),
  'H-1: data.area 폴백 유지 (AreaTabs 미로드 시 data.area 사용)'
);

// ═══════════════════════════════════════════════════════════════════════
// [I] 호환 fallback — unitPriceHighlight 미지정 시 showWidenButton 과 동일 값
// ═══════════════════════════════════════════════════════════════════════
section('[I] 호환 fallback — 기존 호출부 무영향');

// typeof unitPriceHighlight === 'boolean' 체크 → fallback 패턴
assert(
  /\(typeof\s+unitPriceHighlight\s*===\s*['"]boolean['"]\)[\s\S]{0,80}?unitPriceHighlight[\s\S]{0,80}?!!showWidenButton/.test(html),
  'I-1: unitPriceHighlight 미지정 시 showWidenButton 값으로 fallback (기존 호출부 호환)'
);

// fallback 주석 설명 존재
assert(
  /기존 호출부[^\n]{0,80}호환/.test(html) || /기존 호출부 \(10번째 인자까지만 전달\) 호환/.test(html),
  'I-2: fallback 설계 의도 주석 존재 ("기존 호출부 호환")'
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
