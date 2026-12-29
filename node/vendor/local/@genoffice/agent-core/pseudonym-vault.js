"use strict";
var __defProp = Object.defineProperty;
var __getOwnPropDesc = Object.getOwnPropertyDescriptor;
var __getOwnPropNames = Object.getOwnPropertyNames;
var __hasOwnProp = Object.prototype.hasOwnProperty;
var __export = (target, all) => {
  for (var name in all)
    __defProp(target, name, { get: all[name], enumerable: true });
};
var __copyProps = (to, from, except, desc) => {
  if (from && typeof from === "object" || typeof from === "function") {
    for (let key of __getOwnPropNames(from))
      if (!__hasOwnProp.call(to, key) && key !== except)
        __defProp(to, key, { get: () => from[key], enumerable: !(desc = __getOwnPropDesc(from, key)) || desc.enumerable });
  }
  return to;
};
var __toCommonJS = (mod) => __copyProps(__defProp({}, "__esModule", { value: true }), mod);

// ../ieum4/packages/agent-core/src/pseudonym/pseudonym-vault.ts
var pseudonym_vault_exports = {};
__export(pseudonym_vault_exports, {
  PseudonymVault: () => PseudonymVault,
  UnknownPseudonymTagError: () => UnknownPseudonymTagError,
  adjustFollowingParticle: () => adjustFollowingParticle,
  codaOf: () => codaOf
});
module.exports = __toCommonJS(pseudonym_vault_exports);

// ../ieum4/packages/agent-core/src/pseudonym/detectors-ko.ts
var PLACEHOLDER_VALUE_RE = /^[○◯〇□■Xx*_\-\s]+$|^\(예시|예시\)|홍길동|OOO|YYYY/;
function digitsOnly(raw) {
  return raw.replace(/[０-９]/g, (ch) => String.fromCharCode(ch.charCodeAt(0) - 65296 + 48)).replace(/[^0-9]/g, "");
}
function isValidKoreanRrn(raw) {
  const d = digitsOnly(raw);
  if (d.length !== 13) return { valid: false };
  const yy = Number(d.slice(0, 2));
  const mm = Number(d.slice(2, 4));
  const dd = Number(d.slice(4, 6));
  const genderDigit = Number(d[6]);
  if (mm < 1 || mm > 12 || dd < 1 || dd > 31) return { valid: false };
  if (genderDigit < 1 || genderDigit > 8) return { valid: false };
  const century = genderDigit === 1 || genderDigit === 2 || genderDigit === 5 || genderDigit === 6 ? 1900 : 2e3;
  const year = century + yy;
  const probe = new Date(Date.UTC(year, mm - 1, dd));
  if (probe.getUTCFullYear() !== year || probe.getUTCMonth() !== mm - 1 || probe.getUTCDate() !== dd) {
    return { valid: false };
  }
  const weights = [2, 3, 4, 5, 6, 7, 8, 9, 2, 3, 4, 5];
  let sum = 0;
  for (let i = 0; i < 12; i++) sum += Number(d[i]) * (weights[i] ?? 0);
  const check = Number(d[12]);
  const isForeigner = genderDigit >= 5 && genderDigit <= 8;
  const expected = isForeigner ? (13 - sum % 11) % 10 : (11 - sum % 11) % 10;
  const checksumOk = check === expected || year >= 2020 && (genderDigit === 3 || genderDigit === 4 || genderDigit === 7 || genderDigit === 8);
  if (!checksumOk) return { valid: false };
  const decade = Math.floor(year / 10) * 10;
  const sex = genderDigit % 2 === 1 ? "\uB0A8" : "\uC5EC";
  return { valid: true, hint: `${decade}\uB144\uB300\xB7${sex}` };
}
function isValidKoreanBizNo(raw) {
  const d = digitsOnly(raw);
  if (d.length !== 10) return false;
  const weights = [1, 3, 7, 1, 3, 7, 1, 3, 5];
  let sum = 0;
  for (let i = 0; i < 9; i++) sum += Number(d[i]) * (weights[i] ?? 0);
  sum += Math.floor(Number(d[8]) * 5 / 10);
  const expected = (10 - sum % 10) % 10;
  return Number(d[9]) === expected;
}
function isValidLuhn(raw) {
  const d = digitsOnly(raw);
  if (d.length < 13 || d.length > 19) return false;
  if (/^(\d)\1+$/.test(d)) return false;
  let sum = 0;
  let alt = false;
  for (let i = d.length - 1; i >= 0; i--) {
    let n = Number(d[i]);
    if (alt) {
      n *= 2;
      if (n > 9) n -= 9;
    }
    sum += n;
    alt = !alt;
  }
  return sum % 10 === 0;
}
var LOOKALIKE_CONTEXT_RE = /(?:ISBN|ISSN|EAN|바코드|법인등록번호|법인번호|제품번호|품목코드|문서번호)\s*[:：]?\s*$/i;
var RRN_RE = /(?<!\d)([0-9０-９]{6})\s*[-–—]\s*([1-8１-８][0-9０-９]{6})(?!\d)/g;
var CARD_RE = /(?<!\d)(?:\d{4}[-\s]\d{4}[-\s]\d{4}[-\s]\d{3,4})(?!\d)/g;
var BIZNO_RE = /(?<!\d)\d{3}-\d{2}-\d{5}(?!\d)/g;
var PHONE_RE = /(?<!\d)(?:01[016789]|02|0[3-6][1-5]|070)\s*[-.)]\s*\d{3,4}\s*[-.]\s*\d{4}(?!\d)/g;
var EMAIL_RE = /\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b/g;
var ACCOUNT_NUMBER = String.raw`(\d{2,6}-\d{2,6}-\d{2,9}(?:-\d{1,6})?)(?!-?\d)`;
var ACCOUNT_GAP = String.raw`[\s:：|/,·()[\]]*`;
var BANK_WORDS = "\uAD6D\uBBFC|\uC2E0\uD55C|\uC6B0\uB9AC|\uD558\uB098|\uAE30\uC5C5";
var BANK_NAME = String.raw`[가-힣]{0,10}(?:은행|뱅크|금고|농협|수협|신협|우체국)|(?<![가-힣])(?:${BANK_WORDS})`;
var LABELLED_ACCOUNT_RE = new RegExp(
  String.raw`계\s*좌(?:\s*번\s*호)?${ACCOUNT_GAP}(?:(?:[A-Za-z]{2,4}\s?)?(?:${BANK_NAME})${ACCOUNT_GAP})?${ACCOUNT_NUMBER}`,
  "g"
);
var BANK_NUMBER_RE = new RegExp(`(${BANK_NAME})${ACCOUNT_GAP}${ACCOUNT_NUMBER}`, "g");
var KNOWN_BANK_RE = new RegExp(
  `^(?:${BANK_WORDS})$|(?:\uB18D\uD611|\uC218\uD611|\uC2E0\uD611|\uAE08\uACE0|\uC6B0\uCCB4\uAD6D)$|(?:\uAD6D\uBBFC|\uC2E0\uD55C|\uC6B0\uB9AC|\uD558\uB098|\uAE30\uC5C5|\uB18D\uD611|\uC218\uD611|\uC0B0\uC5C5|\uC81C\uC77C|\uC528\uD2F0|\uC544\uC774\uC5E0|\uB300\uAD6C|\uBD80\uC0B0|\uACBD\uB0A8|\uAD11\uC8FC|\uC804\uBD81|\uC81C\uC8FC)\uC740\uD589$|(?:\uCE74\uCE74\uC624|\uD1A0\uC2A4|\uCF00\uC774)\uBC45\uD06C$`
);
var NUMBER_LABEL_RE = /(?:문서|접수|관리|계약|주문|승인|사건|고객|제품|등록|일련|법인)\s*번\s*호\s*[:：|]?\s*$/;
var DATE_RE = /^(?:19|20)?\d{2}-(?:0?[1-9]|1[0-2])-(?:0?[1-9]|[12]\d|3[01])$/;
var PHONE_LIKE_RE = /^0(?:2|[1-7]\d|80|50\d)-\d{3,4}-\d{4}$/;
function readBankNumber(before, bank, number) {
  if (NUMBER_LABEL_RE.test(before) || LOOKALIKE_CONTEXT_RE.test(before)) return null;
  if (PHONE_LIKE_RE.test(number)) return null;
  const digits = digitsOnly(number).length;
  const looksNumberedByYear = /^(?:19|20)\d{2}-/.test(number);
  const looksLikeBizNo = /^\d{3}-\d{2}-\d{5}$/.test(number);
  return KNOWN_BANK_RE.test(bank) && digits >= 10 && digits <= 16 && !looksNumberedByYear && !looksLikeBizNo ? "sure" : "doubtful";
}
var NAME_LABEL_RE = /(?:성\s*명|이\s*름|신\s*청\s*인|대\s*표\s*자|대\s*리\s*인|담\s*당\s*자|작\s*성\s*자|예\s*금\s*주)\s*(?:[:：|]|\t+)\s*([가-힣]{2,4})(?=[\s,|()[\].]|$)/g;
var ADDRESS_LABEL_RE = /(?:주\s*소|거\s*주\s*지|소\s*재\s*지|거\s*소)\s*(?:[:：|]|\t+)\s*([^\n|]{6,80}?)(?=\s*\||$|\n)/gm;
var STRICT_ID_LABEL_RE = /(?:학\s*번|사\s*번|군\s*번|수\s*험\s*번\s*호|환\s*자\s*번\s*호|사\s*건\s*번\s*호|민\s*원\s*번\s*호|자\s*격\s*번\s*호)\s*(?:[:：|]|\t+)\s*([A-Za-z0-9가-힣-]{4,24})/g;
function isLookalikeContext(text, start) {
  const before = text.slice(Math.max(0, start - 24), start);
  return LOOKALIKE_CONTEXT_RE.test(before);
}
function addNonOverlapping(spans, candidate) {
  const trimmed = candidate.value.trim();
  if (!trimmed || PLACEHOLDER_VALUE_RE.test(trimmed)) return;
  for (const existing of spans) {
    if (candidate.start < existing.end && candidate.end > existing.start) return;
  }
  spans.push(candidate);
}
function detectKoreanPii(text, options = {}) {
  if (!text) return [];
  const level = options.level ?? "standard";
  const spans = [];
  for (const m of text.matchAll(RRN_RE)) {
    const start = m.index ?? 0;
    if (isLookalikeContext(text, start)) continue;
    const check = isValidKoreanRrn(m[0]);
    if (!check.valid) continue;
    addNonOverlapping(spans, {
      kind: "rrn",
      start,
      end: start + m[0].length,
      value: m[0],
      ...check.hint ? { hint: check.hint } : {}
    });
  }
  for (const m of text.matchAll(CARD_RE)) {
    const start = m.index ?? 0;
    if (isLookalikeContext(text, start)) continue;
    if (!isValidLuhn(m[0])) continue;
    addNonOverlapping(spans, {
      kind: "card",
      start,
      end: start + m[0].length,
      value: m[0]
    });
  }
  for (const m of text.matchAll(BIZNO_RE)) {
    const start = m.index ?? 0;
    if (isLookalikeContext(text, start)) continue;
    if (!isValidKoreanBizNo(m[0])) continue;
    addNonOverlapping(spans, {
      kind: "bizno",
      start,
      end: start + m[0].length,
      value: m[0]
    });
  }
  for (const m of text.matchAll(EMAIL_RE)) {
    const start = m.index ?? 0;
    addNonOverlapping(spans, {
      kind: "email",
      start,
      end: start + m[0].length,
      value: m[0]
    });
  }
  for (const m of text.matchAll(PHONE_RE)) {
    const start = m.index ?? 0;
    if (isLookalikeContext(text, start)) continue;
    addNonOverlapping(spans, {
      kind: "phone",
      start,
      end: start + m[0].length,
      value: m[0]
    });
  }
  for (const m of text.matchAll(LABELLED_ACCOUNT_RE)) {
    const num = m[1];
    if (!num || DATE_RE.test(num)) continue;
    const end = (m.index ?? 0) + m[0].length;
    addNonOverlapping(spans, { kind: "account", start: end - num.length, end, value: num });
  }
  for (const m of text.matchAll(BANK_NUMBER_RE)) {
    const [whole, bank, num] = m;
    if (!bank || !num || DATE_RE.test(num)) continue;
    const from = m.index ?? 0;
    const reading = readBankNumber(text.slice(Math.max(0, from - 24), from), bank, num);
    if (!reading) continue;
    const end = from + whole.length;
    addNonOverlapping(spans, {
      kind: "account",
      start: end - num.length,
      end,
      value: num,
      ...reading === "doubtful" ? { doubtful: true } : {}
    });
  }
  for (const m of text.matchAll(NAME_LABEL_RE)) {
    const val = m[1];
    if (!val) continue;
    const start = (m.index ?? 0) + m[0].lastIndexOf(val);
    addNonOverlapping(spans, {
      kind: "name",
      start,
      end: start + val.length,
      value: val
    });
  }
  for (const m of text.matchAll(ADDRESS_LABEL_RE)) {
    const val = m[1]?.trim();
    if (!val || !/[시도군구읍면동로길]/.test(val)) continue;
    const start = (m.index ?? 0) + m[0].indexOf(val);
    addNonOverlapping(spans, {
      kind: "address",
      start,
      end: start + val.length,
      value: val
    });
  }
  if (level === "strict") {
    for (const m of text.matchAll(STRICT_ID_LABEL_RE)) {
      const val = m[1];
      if (!val) continue;
      const start = (m.index ?? 0) + m[0].lastIndexOf(val);
      addNonOverlapping(spans, {
        kind: "other_id",
        start,
        end: start + val.length,
        value: val
      });
    }
  }
  for (const term of options.customTerms ?? []) {
    const clean = term.trim();
    if (clean.length < 2) continue;
    let idx = text.indexOf(clean);
    while (idx !== -1) {
      addNonOverlapping(spans, {
        kind: "custom",
        start: idx,
        end: idx + clean.length,
        value: clean
      });
      idx = text.indexOf(clean, idx + clean.length);
    }
  }
  spans.sort((a, b) => a.start - b.start);
  return spans;
}

// ../ieum4/packages/agent-core/src/pseudonym/korean-particles.ts
var HANGUL_BASE = 44032;
var HANGUL_END = 55203;
var JONGSEONG_RIEUL = 8;
var DIGIT_HAS_CODA = {
  "0": { coda: true, rieul: false },
  // 영
  "1": { coda: true, rieul: true },
  // 일
  "2": { coda: false, rieul: false },
  // 이
  "3": { coda: true, rieul: false },
  // 삼
  "4": { coda: false, rieul: false },
  // 사
  "5": { coda: false, rieul: false },
  // 오
  "6": { coda: true, rieul: false },
  // 육
  "7": { coda: true, rieul: true },
  // 칠
  "8": { coda: true, rieul: true },
  // 팔
  "9": { coda: false, rieul: false }
  // 구
};
function codaOf(word) {
  const trimmed = word.replace(/[\s"'”’)\]}.,!?]+$/g, "");
  if (!trimmed) return null;
  const last = trimmed[trimmed.length - 1];
  if (!last) return null;
  const code = last.charCodeAt(0);
  if (code >= HANGUL_BASE && code <= HANGUL_END) {
    const jong = (code - HANGUL_BASE) % 28;
    return { hasCoda: jong !== 0, isRieul: jong === JONGSEONG_RIEUL };
  }
  const digitInfo = DIGIT_HAS_CODA[last];
  if (digitInfo) {
    return { hasCoda: digitInfo.coda, isRieul: digitInfo.rieul };
  }
  if (/[A-Za-z]/.test(last)) {
    const up = last.toUpperCase();
    if (up === "L" || up === "R") return { hasCoda: true, isRieul: true };
    if (up === "M" || up === "N") return { hasCoda: true, isRieul: false };
    return { hasCoda: false, isRieul: false };
  }
  return null;
}
var PARTICLE_PAIRS = [
  { withCoda: "\uC73C\uB85C", withoutCoda: "\uB85C", rieulAsVowel: true },
  { withCoda: "\uC73C\uB85C\uC11C", withoutCoda: "\uB85C\uC11C", rieulAsVowel: true },
  { withCoda: "\uC73C\uB85C\uC368", withoutCoda: "\uB85C\uC368", rieulAsVowel: true },
  { withCoda: "\uC73C\uB85C\uBD80\uD130", withoutCoda: "\uB85C\uBD80\uD130", rieulAsVowel: true },
  { withCoda: "\uC774\uB098", withoutCoda: "\uB098" },
  { withCoda: "\uC774\uB791", withoutCoda: "\uB791" },
  { withCoda: "\uC774\uBA70", withoutCoda: "\uBA70" },
  { withCoda: "\uC774\uB4E0", withoutCoda: "\uB4E0" },
  { withCoda: "\uC740", withoutCoda: "\uB294" },
  { withCoda: "\uC774", withoutCoda: "\uAC00" },
  { withCoda: "\uC744", withoutCoda: "\uB97C" },
  { withCoda: "\uACFC", withoutCoda: "\uC640" },
  { withCoda: "\uC544", withoutCoda: "\uC57C" }
];
var PARTICLE_RE = /^(으로부터|으로서|으로써|으로|로부터|로서|로써|로|이나|이랑|이며|이든|은|는|이|가|을|를|과|와|아|야|나|랑|며|든)(?=[\s.,;:!?)\]}"'”’]|$)/;
function adjustFollowingParticle(word, suffix) {
  const m = suffix.match(PARTICLE_RE);
  if (!m) return suffix;
  const found = m[1];
  if (!found) return suffix;
  const coda = codaOf(word);
  if (!coda) return suffix;
  const pair = PARTICLE_PAIRS.find((p) => p.withCoda === found || p.withoutCoda === found);
  if (!pair) return suffix;
  const useVowelForm = !coda.hasCoda || pair.rieulAsVowel === true && coda.isRieul;
  const wanted = useVowelForm ? pair.withoutCoda : pair.withCoda;
  if (wanted === found) return suffix;
  return wanted + suffix.slice(found.length);
}

// ../ieum4/packages/agent-core/src/pseudonym/vault.ts
var KIND_PREFIX = {
  rrn: "\uC8FC\uBBFC\uBC88\uD638",
  phone: "\uC804\uD654\uBC88\uD638",
  email: "\uC774\uBA54\uC77C",
  card: "\uCE74\uB4DC\uBC88\uD638",
  account: "\uACC4\uC88C\uBC88\uD638",
  bizno: "\uC0AC\uC5C5\uC790\uBC88\uD638",
  name: "\uC131\uBA85",
  address: "\uC8FC\uC18C",
  other_id: "\uC2DD\uBCC4\uBC88\uD638",
  custom: "\uBCF4\uD638\uD56D\uBAA9"
};
var PSEUDONYM_MARKER_RE = /\{\{((?:주민번호|전화번호|이메일|카드번호|계좌번호|사업자번호|성명|주소|식별번호|보호항목)\d+(?:\|[^{}]+)?)\}\}/g;
function canonicalKey(kind, value) {
  const v = kind === "rrn" || kind === "phone" || kind === "card" || kind === "bizno" || kind === "account" ? value.replace(/[^0-9]/g, "") : value.trim();
  return `${kind}:${v}`;
}
var UnknownPseudonymTagError = class extends Error {
  tags;
  constructor(tags) {
    super(`Unknown pseudonym tag(s): ${tags.join(", ")}`);
    this.name = "UnknownPseudonymTagError";
    this.tags = tags;
  }
};
var PseudonymVault = class {
  level;
  customTerms = /* @__PURE__ */ new Set();
  byKey = /* @__PURE__ */ new Map();
  byMarker = /* @__PURE__ */ new Map();
  byBaseId = /* @__PURE__ */ new Map();
  counters = /* @__PURE__ */ new Map();
  constructor(level = "standard") {
    this.level = level;
  }
  getLevel() {
    return this.level;
  }
  setLevel(level) {
    this.level = level;
  }
  addCustomTerm(term) {
    const clean = term.trim();
    if (clean.length >= 2) this.customTerms.add(clean);
  }
  clear() {
    this.byKey.clear();
    this.byMarker.clear();
    this.byBaseId.clear();
    this.counters.clear();
  }
  size() {
    return this.byKey.size;
  }
  /** Safe list of active pseudonym markers (never contains real values). */
  listMarkers() {
    return [...this.byKey.values()].map((e) => ({
      marker: e.marker,
      kind: e.kind,
      ...e.hint ? { hint: e.hint } : {}
    }));
  }
  /** Look up an entry by full marker (`{{성명1}}`) or base id (`성명1`). */
  resolve(tagOrMarker) {
    const trimmed = tagOrMarker.trim();
    const direct = this.byMarker.get(trimmed);
    if (direct) return direct;
    const inner = trimmed.startsWith("{{") && trimmed.endsWith("}}") ? trimmed.slice(2, -2) : trimmed;
    const base = inner.split("|")[0] ?? "";
    return this.byBaseId.get(base);
  }
  /** Register a value (or reuse existing mapping) and return its marker. */
  register(kind, value, hint) {
    const key = canonicalKey(kind, value);
    const existing = this.byKey.get(key);
    if (existing) return existing;
    const seq = (this.counters.get(kind) ?? 0) + 1;
    this.counters.set(kind, seq);
    const baseId = `${KIND_PREFIX[kind]}${seq}`;
    const tag = hint ? `${baseId}|${hint}` : baseId;
    const marker = `{{${tag}}}`;
    const entry = { tag, marker, kind, value, ...hint ? { hint } : {} };
    this.byKey.set(key, entry);
    this.byMarker.set(marker, entry);
    this.byBaseId.set(baseId, entry);
    return entry;
  }
  /**
   * Mask PII in `text` before sending to a model.
   * Also replaces any already-known values even when they reappear without a label.
   */
  maskText(text) {
    if (!text) return text;
    const spans = detectKoreanPii(text, {
      level: this.level,
      customTerms: [...this.customTerms]
    });
    let out = "";
    let cursor = 0;
    for (const span of spans) {
      out += text.slice(cursor, span.start);
      const entry = this.register(span.kind, span.value, span.hint);
      out += entry.marker;
      cursor = span.end;
    }
    out += text.slice(cursor);
    if (this.byKey.size > 0) {
      const known = [...this.byKey.values()].sort((a, b) => b.value.length - a.value.length);
      for (const entry of known) {
        if (entry.value.length < 2) continue;
        if (!out.includes(entry.value)) continue;
        const parts = out.split(/(\{\{[^{}]+\}\})/g);
        for (let i = 0; i < parts.length; i += 2) {
          const seg = parts[i];
          if (seg && seg.includes(entry.value)) {
            parts[i] = seg.split(entry.value).join(entry.marker);
          }
        }
        out = parts.join("");
      }
    }
    return out;
  }
  /**
   * Restore real values from pseudonym markers before writing to the document.
   * Throws `UnknownPseudonymTagError` (fail-closed) if any pseudonym-shaped marker is unknown.
   */
  unmaskText(text, options = {}) {
    if (!text || !text.includes("{{")) return text;
    const adjust = options.adjustParticles !== false;
    const matches = [...text.matchAll(PSEUDONYM_MARKER_RE)];
    if (matches.length === 0) return text;
    const unknown = [];
    for (const m of matches) {
      if (!this.resolve(m[0])) unknown.push(m[0]);
    }
    if (unknown.length > 0) {
      throw new UnknownPseudonymTagError([...new Set(unknown)]);
    }
    let result = "";
    let cursor = 0;
    for (const m of matches) {
      const start = m.index ?? 0;
      const end = start + m[0].length;
      const entry = this.resolve(m[0]);
      result += text.slice(cursor, start);
      result += entry.value;
      if (adjust) {
        const tail = text.slice(end);
        const adjusted = adjustFollowingParticle(entry.value, tail);
        if (adjusted !== tail) {
          const pm = tail.match(
            /^(으로부터|으로서|으로써|으로|로부터|로서|로써|로|이나|이랑|이며|이든|은|는|이|가|을|를|과|와|아|야|나|랑|며|든)/
          );
          const origParticle = pm?.[1];
          if (origParticle) {
            const newParticle = adjustFollowingParticle(entry.value, origParticle);
            result += newParticle;
            cursor = end + origParticle.length;
            continue;
          }
        }
      }
      cursor = end;
    }
    result += text.slice(cursor);
    return result;
  }
  /** Check whether text still contains any active pseudonym marker. */
  hasMarkers(text) {
    PSEUDONYM_MARKER_RE.lastIndex = 0;
    return PSEUDONYM_MARKER_RE.test(text);
  }
};
// Annotate the CommonJS export names for ESM import in node:
0 && (module.exports = {
  PseudonymVault,
  UnknownPseudonymTagError,
  adjustFollowingParticle,
  codaOf
});
