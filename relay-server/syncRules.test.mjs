// node --test (의존성 없음). 요청 검증과 비밀 칸 거절을 시험함
import test from "node:test";
import assert from "node:assert/strict";
import { hasSecretKey, normalizeKey, validateChange, validateSnapshot } from "./syncRules.js";

const ID = "123e4567-e89b-42d3-a456-426614174000";
const PID = "223e4567-e89b-42d3-a456-426614174001";
const memo = { id: ID, personId: PID, year: 2026, month: 11, day: 29, content: "병원", createdAt: 1 };
const schedule = { id: ID, personId: null, personName: "동네 친구", year: 2026, month: 12, day: 4,
  hour: 10, minute: 30, title: "점심", place: null, aiMemo: null };
const person = { id: PID, name: "이지은", relation: "딸" };

const code = (fn) => { try { fn(); return null; } catch (e) { return e.code; } };

test("올바른 목록은 통과함", () => {
  const out = validateSnapshot({ people: [person], memos: [memo], schedules: [schedule] });
  assert.equal(out.memos.length, 1);
  assert.equal(out.people[0].aiNote, null);
});

test("이름에 secret이 든 칸은 어디에 있든 secret_field", () => {
  assert.equal(code(() => validateSnapshot({ memos: [{ ...memo, secretMemo: "x" }] })), "secret_field");
  assert.equal(code(() => validateSnapshot({ schedules: [{ ...schedule, secret_memo: "x" }] })), "secret_field");
  assert.equal(code(() => validateSnapshot({ people: [{ ...person, nested: { SecretNote: "x" } }] })), "secret_field");
  assert.equal(code(() => validateChange({ kind: "memo", op: "add", record: { ...memo, secretMemo: "x" } })), "secret_field");
  assert.ok(hasSecretKey([{ a: { b_secret_c: 1 } }]));
  assert.ok(!hasSecretKey({ content: "비밀 메모라는 글자는 값이라 괜찮음" }));
});

test("정해지지 않은 칸은 bad_field", () => {
  assert.equal(code(() => validateSnapshot({ memos: [{ ...memo, extra: 1 }] })), "bad_field");
  assert.equal(code(() => validateSnapshot({ thumbnail: "x" })), "bad_field");
  assert.equal(code(() => validateChange({ kind: "memo", op: "delete", record: { id: ID, content: "x" } })), "bad_field");
});

test("날짜, id, 길이, 개수 검증", () => {
  assert.equal(code(() => validateSnapshot({ memos: [{ ...memo, month: 2, day: 30 }] })), "bad_record");
  assert.equal(code(() => validateSnapshot({ memos: [{ ...memo, id: "nope" }] })), "bad_record");
  assert.equal(code(() => validateSnapshot({ memos: [{ ...memo, content: "   " }] })), "bad_record");
  assert.equal(code(() => validateSnapshot({ memos: [{ ...memo, content: "가".repeat(10001) }] })), "bad_record");
  assert.equal(code(() => validateSnapshot({ memos: [memo, memo] })), "bad_record");
  assert.equal(code(() => validateSnapshot({ memos: new Array(301).fill(0) })), "too_many_records");
  assert.equal(code(() => validateSnapshot({ ack: ["short"] })), "bad_record");
});

test("보호자 바꿈 요청 모양", () => {
  const add = validateChange({ kind: "memo", op: "add", record: memo });
  assert.equal(add.record.content, "병원");
  const edit = validateChange({ kind: "memo", op: "edit", record: { id: ID, content: "새 글" } });
  assert.deepEqual(Object.keys(edit.record).sort(), ["content", "id"]);
  assert.deepEqual(validateChange({ kind: "schedule", op: "delete", record: { id: ID } }).record, { id: ID });
  assert.equal(code(() => validateChange({ kind: "person", op: "add", record: person })), "bad_record");
  assert.equal(code(() => validateChange({ kind: "memo", op: "edit", record: { id: ID } })), "bad_record");
});

test("보호자의 사람 고치기/지우기만 받고 추가는 거절", () => {
  const edit = validateChange({ kind: "person", op: "edit", record: person });
  assert.deepEqual(edit.record, person);
  assert.deepEqual(validateChange({ kind: "person", op: "delete", record: { id: PID } }).record, { id: PID });
  assert.equal(code(() => validateChange({ kind: "person", op: "add", record: person })), "bad_record");
  assert.equal(code(() => validateChange({ kind: "person", op: "edit", record: { id: PID, name: "이지은" } })), "bad_record");
  assert.equal(code(() => validateChange({ kind: "person", op: "edit", record: { ...person, relation: "  " } })), "bad_record");
  assert.equal(code(() => validateChange({ kind: "person", op: "edit", record: { ...person, aiNote: "x" } })), "bad_field");
  assert.equal(code(() => validateChange({ kind: "person", op: "edit", record: { ...person, secretNote: "x" } })), "secret_field");
  assert.equal(code(() => validateChange({ kind: "person", op: "delete", record: { id: PID, name: "x" } })), "bad_field");
});

test("normalizeKey는 앱의 호칭 비교와 같게 공백과 대소문자를 무시", () => {
  assert.equal(normalizeKey("둘째 손자"), normalizeKey("둘째손자"));
  assert.equal(normalizeKey("A b　c"), "abc");
  assert.notEqual(normalizeKey("딸"), normalizeKey("아들"));
});

test("어르신 이름: 앞뒤 공백을 빼고 1~20자만 받음, 없거나 비어 있으면 null", () => {
  assert.equal(validateSnapshot({ elderName: "  김갑순 " }).elderName, "김갑순");
  assert.equal(validateSnapshot({ elderName: "가".repeat(20) }).elderName.length, 20);
  assert.equal(validateSnapshot({}).elderName, null);
  assert.equal(validateSnapshot({ elderName: null }).elderName, null);
  assert.equal(validateSnapshot({ elderName: "   " }).elderName, null); // 서버의 이름을 안 건드림
});

test("어르신 이름: 길거나 제어 문자가 있거나 글이 아니면 bad_record", () => {
  assert.equal(code(() => validateSnapshot({ elderName: "가".repeat(21) })), "bad_record");
  assert.equal(code(() => validateSnapshot({ elderName: "김\n갑순" })), "bad_record");
  assert.equal(code(() => validateSnapshot({ elderName: "김\u0000갑순" })), "bad_record");
  assert.equal(code(() => validateSnapshot({ elderName: 123 })), "bad_record");
  assert.equal(code(() => validateSnapshot({ elderName: { a: 1 } })), "bad_record");
});

test("어르신 이름은 snapshot의 정해진 칸이고 보호자 요청(changes)에는 없음", () => {
  assert.equal(code(() => validateSnapshot({ elderName: "김갑순", elderNickname: "x" })), "bad_field");
  assert.equal(code(() => validateChange({ kind: "memo", op: "delete", record: { id: ID, elderName: "x" } })), "bad_field");
});
