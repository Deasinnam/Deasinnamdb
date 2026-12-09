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

// ../../../../../../pblsketch/ieum-v0.13.9/packages/agent-core/src/hiding-values.ts
var hiding_values_exports = {};
__export(hiding_values_exports, {
  createValueNumbering: () => createValueNumbering,
  dependentPlaceholder: () => dependentPlaceholder,
  serialText: () => serialText
});
module.exports = __toCommonJS(hiding_values_exports);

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

// ../../../../../../pblsketch/ieum-v0.13.9/packages/agent-core/src/hiding-values.ts
var READ_DEFAULT_LABEL = "private";
function serialText(n) {
  return String(n).padStart(2, "0");
}
function labelOf(label) {
  return sanitizeLabel(label) || READ_DEFAULT_LABEL;
}
function valueKey(value) {
  if (value === null || value === void 0 || value === "") return "empty";
  if (value instanceof Date) return `d:${value.getTime()}`;
  return `${typeof value}:${String(value)}`;
}
function createValueNumbering() {
  const byLabel = /* @__PURE__ */ new Map();
  const numberOf = (label, value) => {
    const key = labelOf(label);
    let values = byLabel.get(key);
    if (!values) {
      values = /* @__PURE__ */ new Map();
      byLabel.set(key, values);
    }
    const vk = valueKey(value);
    let n = values.get(vk);
    if (n === void 0) {
      n = values.size + 1;
      values.set(vk, n);
    }
    return n;
  };
  return {
    numberOf,
    placeholder: (label, value) => `{{${labelOf(label)}-${serialText(numberOf(label, value))}}}`
  };
}
function compareCodePoints(a, b) {
  const x = [...a];
  const y = [...b];
  for (let i = 0; i < Math.min(x.length, y.length); i++) {
    const d = (x[i].codePointAt(0) ?? 0) - (y[i].codePointAt(0) ?? 0);
    if (d !== 0) return d;
  }
  return x.length - y.length;
}
function dependentPlaceholder(labels) {
  const unique = [...new Set([...labels].map(labelOf))].sort(compareCodePoints);
  return `{{${unique.length > 0 ? unique.join("+") : READ_DEFAULT_LABEL}}}`;
}
// Annotate the CommonJS export names for ESM import in node:
0 && (module.exports = {
  createValueNumbering,
  dependentPlaceholder,
  serialText
});
