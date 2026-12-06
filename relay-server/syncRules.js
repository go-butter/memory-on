// 보호자 동기화 요청 검증임. Firebase를 안 불러서 node --test로 바로 시험함. 정해 둔 칸만 받고(그 밖의 칸은 400) 이름에 "secret"이 든 칸은 어디에 있든 거절함.
// 거절할 때 칸의 값은 돌려주지도 로그에 찍지도 않고 error code만 줌. 어르신 이름 규칙은 앱의 ElderNameRules, 호칭 비교는 PersonRules.normalizeKey와 같아야 함.
// LIMITS(개수, 길이)는 제안값이고 측정한 값이 아님.
const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const REQUEST_ID_RE = /^[A-Za-z0-9]{20}$/;

export const LIMITS = { people: 50, memos: 300, schedules: 300, ack: 200, text: 10000, short: 200, name: 100 };

export class RuleError extends Error {
  constructor(code) {
    super(code);
    this.code = code;
  }
}

const isObject = (v) => v !== null && typeof v === "object" && !Array.isArray(v);

export function hasSecretKey(value) {
  if (Array.isArray(value)) return value.some(hasSecretKey);
  if (!isObject(value)) return false;
  return Object.keys(value).some((k) => /secret/i.test(k) || hasSecretKey(value[k]));
}

function realDate(y, m, d) {
  if (!Number.isInteger(y) || !Number.isInteger(m) || !Number.isInteger(d)) return false;
  if (y < 2000 || y > 2100 || m < 1 || m > 12 || d < 1) return false;
  return d <= new Date(Date.UTC(y, m, 0)).getUTCDate();
}

function text(value, max, { required = false } = {}) {
  if (value === undefined || value === null) {
    if (required) throw new RuleError("bad_record");
    return null;
  }
  if (typeof value !== "string" || value.length > max) throw new RuleError("bad_record");
  if (required && !value.trim()) throw new RuleError("bad_record");
  return value;
}

function uuid(value, { required = true } = {}) {
  if (value === undefined || value === null) {
    if (required) throw new RuleError("bad_record");
    return null;
  }
  if (typeof value !== "string" || !UUID_RE.test(value)) throw new RuleError("bad_record");
  return value.toLowerCase();
}

function int(value, min, max) {
  if (!Number.isInteger(value) || value < min || value > max) throw new RuleError("bad_record");
  return value;
}

function onlyKeys(obj, allowed) {
  if (!isObject(obj)) throw new RuleError("bad_record");
  for (const k of Object.keys(obj)) {
    if (!allowed.includes(k)) throw new RuleError("bad_field");
  }
}

const CONTROL_RE = /[\u0000-\u001f\u007f-\u009f]/;
export const ELDER_NAME_MAX = 20;
export function cleanElderName(value) {
  if (value === undefined || value === null) return null;
  if (typeof value !== "string") throw new RuleError("bad_record");
  const trimmed = value.trim();
  if (trimmed === "") return null;
  if ([...trimmed].length > ELDER_NAME_MAX || CONTROL_RE.test(trimmed)) throw new RuleError("bad_record");
  return trimmed;
}

export function cleanPerson(p) {
  onlyKeys(p, ["id", "name", "relation", "aiNote"]);
  return {
    id: uuid(p.id),
    name: text(p.name, LIMITS.name, { required: true }),
    relation: text(p.relation, LIMITS.name, { required: true }),
    aiNote: text(p.aiNote, LIMITS.text),
  };
}

export function cleanMemo(m) {
  onlyKeys(m, ["id", "personId", "year", "month", "day", "content", "createdAt"]);
  if (!realDate(m.year, m.month, m.day)) throw new RuleError("bad_record");
  return {
    id: uuid(m.id),
    personId: uuid(m.personId),
    year: m.year,
    month: m.month,
    day: m.day,
    content: text(m.content, LIMITS.text, { required: true }),
    createdAt: m.createdAt === undefined ? 0 : int(m.createdAt, 0, 4102444800000),
  };
}

export function cleanSchedule(s) {
  onlyKeys(s, ["id", "personId", "personName", "year", "month", "day", "hour", "minute",
    "title", "place", "aiMemo"]);
  if (!realDate(s.year, s.month, s.day)) throw new RuleError("bad_record");
  return {
    id: uuid(s.id),
    personId: uuid(s.personId, { required: false }),
    personName: text(s.personName, LIMITS.name),
    year: s.year,
    month: s.month,
    day: s.day,
    hour: int(s.hour, 0, 23),
    minute: int(s.minute, 0, 59),
    title: text(s.title, LIMITS.short, { required: true }),
    place: text(s.place, LIMITS.short),
    aiMemo: text(s.aiMemo, LIMITS.text),
  };
}

function list(value, max, clean) {
  if (value === undefined) return [];
  if (!Array.isArray(value) || value.length > max) throw new RuleError("too_many_records");
  const items = value.map(clean);
  if (new Set(items.map((i) => i.id)).size !== items.length) throw new RuleError("bad_record");
  return items;
}

export function validateSnapshot(body) {
  if (!isObject(body)) throw new RuleError("bad_record");
  if (hasSecretKey(body)) throw new RuleError("secret_field");
  onlyKeys(body, ["ack", "elderName", "people", "memos", "schedules"]);
  const ack = body.ack === undefined ? [] : body.ack;
  if (!Array.isArray(ack) || ack.length > LIMITS.ack
      || !ack.every((id) => typeof id === "string" && REQUEST_ID_RE.test(id))) {
    throw new RuleError("bad_record");
  }
  return {
    ack,
    elderName: cleanElderName(body.elderName),
    people: list(body.people, LIMITS.people, cleanPerson),
    memos: list(body.memos, LIMITS.memos, cleanMemo),
    schedules: list(body.schedules, LIMITS.schedules, cleanSchedule),
  };
}

export const normalizeKey = (s) => String(s).normalize("NFC").replace(/[\s\p{Zs}]/gu, "").toLowerCase();

export function validateChange(body) {
  if (!isObject(body)) throw new RuleError("bad_record");
  if (hasSecretKey(body)) throw new RuleError("secret_field");
  onlyKeys(body, ["kind", "op", "record"]);
  const { kind, op } = body;
  if (!["memo", "schedule", "person"].includes(kind) || !["add", "edit", "delete"].includes(op)) {
    throw new RuleError("bad_record");
  }
  if (kind === "person" && op === "add") throw new RuleError("bad_record");
  let record;
  if (op === "delete") {
    onlyKeys(body.record, ["id"]);
    record = { id: uuid(body.record.id) };
  } else if (kind === "person") {
    onlyKeys(body.record, ["id", "name", "relation"]);
    record = {
      id: uuid(body.record.id),
      name: text(body.record.name, LIMITS.name, { required: true }),
      relation: text(body.record.relation, LIMITS.name, { required: true }),
    };
    if (!normalizeKey(record.relation)) throw new RuleError("bad_record");
  } else if (kind === "memo" && op === "edit") {
    onlyKeys(body.record, ["id", "content"]);
    record = { id: uuid(body.record.id), content: text(body.record.content, LIMITS.text, { required: true }) };
  } else if (kind === "memo") {
    record = cleanMemo(body.record);
  } else {
    record = cleanSchedule(body.record);
  }
  return { kind, op, record };
}

export const isRequestId = (id) => typeof id === "string" && REQUEST_ID_RE.test(id);
export const isLinkId = isRequestId;
