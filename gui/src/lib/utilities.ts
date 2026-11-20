import type { UtilityField, UtilitySpec } from "./utilitiesSchema";

/** A file picked with the system dialog. Browsers never reveal its path, so the contents are sent. */
export interface UtilityFile {
  name: string;
  content: string;
}

export type UtilityValue = string | boolean | UtilityFile;
export type UtilityValues = Record<string, UtilityValue>;

export interface UtilityForm {
  values: UtilityValues;
  urlsText: string;
}

/** One saved form per utility, so switching the dropdown never wipes what was typed. */
export type UtilityForms = Record<string, UtilityForm>;

export interface UtilityPayload {
  command: string;
  values: Record<string, string | boolean>;
  urls: string[];
  /** The view key for download utilities, the API key for everything else. */
  key: string;
  /** Picked files by flag; the server writes each to a temp file and passes its path. */
  files: Record<string, UtilityFile>;
}

/** Both keys live only in page memory for the session — never in storage. */
export interface KeyState {
  apiKey: string;
  viewKey: string;
}

const FORMS_STORAGE_KEY = "eyesutilities.forms";
const URL_SEPARATOR = /\s+/;
export const RESULT_URLS_LABEL = "Result URL(s)";
export const VIEW_KEY_LABEL = "View key";
export const API_KEY_LABEL = "Applitools API key";
/** Matches the server's limit (Uploads.MAX_FILE_CHARS). */
export const MAX_FILE_BYTES = 5 * 1024 * 1024;

export const EMPTY_FORM: UtilityForm = { values: {}, urlsText: "" };

export function parseResultUrls(text: string): string[] {
  return text.split(URL_SEPARATOR).map((u) => u.trim()).filter((u) => u.length > 0);
}

export function isFile(value: UtilityValue | undefined): value is UtilityFile {
  return typeof value === "object" && value !== null && typeof value.content === "string";
}

/** A file field counts only once a file is picked; a stale typed path from an older version doesn't. */
function isFieldSet(field: UtilityField, value: UtilityValue | undefined): boolean {
  if (field.type === "file") return isFile(value);
  if (isFile(value)) return false;
  return typeof value === "boolean" ? value : (value ?? "").trim().length > 0;
}

function isTextSet(value: UtilityValue | undefined): boolean {
  return typeof value === "string" && value.trim().length > 0;
}

function hasBatchLookup(values: UtilityValues): boolean {
  return isTextSet(values.dr) || isTextSet(values.q);
}

/** Labels of the required inputs that are still empty, in on-screen order. */
export function listMissingRequired(spec: UtilitySpec, form: UtilityForm, keys: KeyState): string[] {
  const missing: string[] = [];
  if (keyFor(spec, keys).length === 0) missing.push(spec.keyKind === "api" ? API_KEY_LABEL : VIEW_KEY_LABEL);
  if (spec.acceptsResultUrls && parseResultUrls(form.urlsText).length === 0 && !hasBatchLookup(form.values)) {
    missing.push(RESULT_URLS_LABEL);
  }
  for (const field of spec.required) {
    if (!isFieldSet(field, form.values[field.flag])) missing.push(field.label);
  }
  return missing;
}

export function countSetOptions(spec: UtilitySpec, values: UtilityValues): number {
  return spec.optional.filter((f) => isFieldSet(f, values[f.flag])).length;
}

function pickSetValues(fields: UtilityField[], values: UtilityValues): Record<string, string | boolean> {
  const picked: Record<string, string | boolean> = {};
  for (const field of fields) {
    if (field.type === "file") continue;
    const value = values[field.flag];
    if (!isFieldSet(field, value) || isFile(value)) continue;
    picked[field.flag] = typeof value === "string" ? value.trim() : value;
  }
  return picked;
}

function pickFiles(fields: UtilityField[], values: UtilityValues): Record<string, UtilityFile> {
  const picked: Record<string, UtilityFile> = {};
  for (const field of fields) {
    const value = values[field.flag];
    if (field.type === "file" && isFile(value)) picked[field.flag] = { name: value.name, content: value.content };
  }
  return picked;
}

function keyFor(spec: UtilitySpec, keys: KeyState): string {
  return (spec.keyKind === "api" ? keys.apiKey : keys.viewKey).trim();
}

export function toUtilityPayload(spec: UtilitySpec, form: UtilityForm, keys: KeyState): UtilityPayload {
  const fields = [...spec.required, ...spec.optional];
  return {
    command: spec.id,
    values: pickSetValues(fields, form.values),
    urls: spec.acceptsResultUrls ? parseResultUrls(form.urlsText) : [],
    key: keyFor(spec, keys),
    files: pickFiles(fields, form.values),
  };
}

export function loadForms(): UtilityForms {
  try {
    const raw = localStorage.getItem(FORMS_STORAGE_KEY);
    return raw ? (JSON.parse(raw) as UtilityForms) : {};
  } catch {
    return {};
  }
}

/**
 * Keys are never part of a form, so they never reach storage. Picked files are dropped too: their
 * contents can be large and would go stale, so a file is picked again after a reload.
 */
export function saveForms(forms: UtilityForms): void {
  const stored: UtilityForms = {};
  for (const [id, form] of Object.entries(forms)) {
    const values: UtilityValues = {};
    for (const [flag, value] of Object.entries(form.values)) {
      if (!isFile(value)) values[flag] = value;
    }
    stored[id] = { ...form, values };
  }
  try { localStorage.setItem(FORMS_STORAGE_KEY, JSON.stringify(stored)); } catch { /* private mode / disabled */ }
}
