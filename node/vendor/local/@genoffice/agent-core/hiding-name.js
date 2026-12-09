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

// ../../../../../../pblsketch/ieum-v0.13.9/packages/agent-core/src/hiding-name.ts
var hiding_name_exports = {};
__export(hiding_name_exports, {
  HIDING_NAME_PATTERN: () => HIDING_NAME_PATTERN,
  buildHidingName: () => buildHidingName,
  hidingNameLabel: () => hidingNameLabel,
  isHidingName: () => isHidingName,
  nextHidingName: () => nextHidingName,
  parseHidingName: () => parseHidingName
});
module.exports = __toCommonJS(hiding_name_exports);

// ../../../../../../pblsketch/ieum-v0.13.9/packages/agent-core/src/hiding-langs.ts
var HIDING_LANGS = [
  "zh",
  "en",
  "ja",
  "ko",
  "fr",
  "de",
  "es",
  "th",
  "id",
  "ru",
  "ar",
  "pt",
  "it",
  "pl",
  "cs",
  "nl",
  "ms",
  "he",
  "hi",
  "zh-TW",
  "vi",
  "tr"
];
function hidingLangOf(lang) {
  return HIDING_LANGS.includes(lang) ? lang : "en";
}
var SENSITIVE_INFO_WORD = {
  zh: "\u654F\u611F\u4FE1\u606F",
  en: "Sensitive info",
  ja: "\u6A5F\u5BC6\u60C5\u5831",
  ko: "\uBBFC\uAC10\uC815\uBCF4",
  fr: "Informations sensibles",
  de: "Sensible Daten",
  es: "Informaci\xF3n sensible",
  th: "\u0E02\u0E49\u0E2D\u0E21\u0E39\u0E25\u0E2D\u0E48\u0E2D\u0E19\u0E44\u0E2B\u0E27",
  id: "Informasi sensitif",
  ru: "\u041A\u043E\u043D\u0444\u0438\u0434\u0435\u043D\u0446\u0438\u0430\u043B\u044C\u043D\u044B\u0435 \u0434\u0430\u043D\u043D\u044B\u0435",
  ar: "\u0645\u0639\u0644\u0648\u0645\u0627\u062A \u062D\u0633\u0627\u0633\u0629",
  pt: "Informa\xE7\xF5es sens\xEDveis",
  it: "Informazioni sensibili",
  pl: "Dane wra\u017Cliwe",
  cs: "Citliv\xE9 \xFAdaje",
  nl: "Gevoelige gegevens",
  ms: "Maklumat sensitif",
  he: "\u05DE\u05D9\u05D3\u05E2 \u05E8\u05D2\u05D9\u05E9",
  hi: "\u0938\u0902\u0935\u0947\u0926\u0928\u0936\u0940\u0932 \u091C\u093E\u0928\u0915\u093E\u0930\u0940",
  "zh-TW": "\u654F\u611F\u8CC7\u8A0A",
  vi: "Th\xF4ng tin nh\u1EA1y c\u1EA3m",
  tr: "Hassas bilgi"
};

// ../../../../../../pblsketch/ieum-v0.13.9/packages/agent-core/src/redact-core.ts
var MAX_LABEL_LENGTH = 40;
var LABEL_STRIP = /[{}<>="']/g;
var LABEL_STRIP_COMMENT = /[{}<>="'*/]/g;
function sanitizeLabel(raw, options = {}) {
  return cutLabel(
    raw.replace(options.forComment ? LABEL_STRIP_COMMENT : LABEL_STRIP, "").replace(/\s+/g, " ").trim(),
    MAX_LABEL_LENGTH
  ).trim();
}
function cutLabel(text, max) {
  if (text.length <= max) return text;
  let end = max;
  const last = text.charCodeAt(end - 1);
  if (last >= 55296 && last <= 56319) end -= 1;
  return text.slice(0, end);
}

// ../../../../../../pblsketch/ieum-v0.13.9/packages/agent-core/src/hiding-name.ts
var HIDING_NAME_PATTERN = /^IeumHide(\d*)_(.+)$/i;
var HEAD = "IeumHide";
var NOT_NAME_CHAR = /[^\p{L}\p{M}\p{Nd}_.]/gu;
var READ_DEFAULT_LABEL = "private";
function hidingNameLabel(label, lang) {
  const cleaned = sanitizeLabel(label) || SENSITIVE_INFO_WORD[hidingLangOf(lang)];
  return cleaned.replace(NOT_NAME_CHAR, "_");
}
function buildHidingName(label, lang, n = 1) {
  const number = Number.isInteger(n) && n >= 2 ? String(n) : "";
  return `${HEAD}${number}_${hidingNameLabel(label, lang)}`;
}
function parseHidingName(name) {
  const m = HIDING_NAME_PATTERN.exec(name);
  if (!m) return null;
  return {
    n: m[1] ? Number.parseInt(m[1], 10) : 1,
    label: sanitizeLabel(m[2] ?? "") || READ_DEFAULT_LABEL
  };
}
function isHidingName(name) {
  return HIDING_NAME_PATTERN.test(name);
}
function nextHidingName(label, lang, existingNames) {
  const wanted = hidingNameLabel(label, lang).toLowerCase();
  const taken = /* @__PURE__ */ new Set();
  const used = /* @__PURE__ */ new Set();
  for (const name of existingNames) {
    taken.add(name.toLowerCase());
    const m = HIDING_NAME_PATTERN.exec(name);
    if (m && (m[2] ?? "").toLowerCase() === wanted) used.add(m[1] ? Number.parseInt(m[1], 10) : 1);
  }
  for (let n = 1; ; n++) {
    if (used.has(n)) continue;
    const name = buildHidingName(label, lang, n);
    if (!taken.has(name.toLowerCase())) return name;
  }
}
// Annotate the CommonJS export names for ESM import in node:
0 && (module.exports = {
  HIDING_NAME_PATTERN,
  buildHidingName,
  hidingNameLabel,
  isHidingName,
  nextHidingName,
  parseHidingName
});
