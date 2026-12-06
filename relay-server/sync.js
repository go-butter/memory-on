// 보호자 동기화 API임: 어르신 폰이 기준이고 서버(elders/{elderUid}/people|memos|schedules/{id})는 사본이며 보호자의 바꿈은 inbox에 쌓이는 "요청"임.
// 어르신 폰: GET /api/inbox로 받아 폰 DB에 적용하고 POST /api/snapshot으로 ack + 전체 목록을 올림. 보호자: GET /api/links/:linkId/copy로 읽고 POST /api/links/:linkId/changes로 요청함.
// 모든 자료는 uid로만 묶고 elderUid는 응답에 안 줌. 비밀 메모 칸은 받지 않음 (syncRules.js가 이름에 secret이 든 칸을 400으로 거절함).
// 로그에는 고정 글과 error code만 남김: 메모/일정 글, 이름, id, uid, 토큰을 안 찍음.
import express from "express";
import { FieldValue } from "firebase-admin/firestore";
import { ApiError, getDb, getProfile, requireRole, requireUser, wrap } from "./account.js";
import { RuleError, isLinkId, normalizeKey, validateChange, validateSnapshot } from "./syncRules.js";

const ALREADY_EXISTS = 6;
const BATCH_SIZE = 400;
const MAX_INBOX = 500;
const INBOX_PAGE = 200;

export const syncRouter = express.Router();

function checked(fn) {
  try {
    return fn();
  } catch (e) {
    if (e instanceof RuleError) throw new ApiError(400, e.code, "보낸 내용을 다시 확인해 주세요.");
    throw e;
  }
}

const elderRef = (uid) => getDb().doc(`elders/${uid}`);

async function requireLinkedElder(uid) {
  await requireRole(uid, "elder");
  const p = await getProfile(uid);
  if (p?.linkedOnce !== true) {
    throw new ApiError(409, "not_linked_yet", "아직 연결된 보호자가 없어요.");
  }
}

async function elderOfLink(req) {
  await requireRole(req.uid, "guardian");
  if (!isLinkId(req.params.linkId)) throw new ApiError(404, "no_link", "연결된 분이 아니에요.");
  const snap = await getDb().doc(`links/${req.params.linkId}`).get();
  const d = snap.exists ? snap.data() : null;
  if (!d || d.guardianUid !== req.uid) throw new ApiError(404, "no_link", "연결된 분이 아니에요.");
  return elderRef(d.elderUid);
}

async function personExists(ref, personId) {
  return (await ref.collection("people").doc(personId).get()).exists;
}

async function applyPerson(ref, doc, op, record) {
  if (op === "delete") {
    const memos = await ref.collection("memos").where("personId", "==", record.id).get();
    const batch = getDb().batch();
    memos.docs.forEach((m) => batch.delete(m.ref));
    batch.delete(doc);
    await batch.commit();
    return;
  }
  if (!(await doc.get()).exists) throw new ApiError(404, "no_record", "없어진 항목이에요.");
  const key = normalizeKey(record.relation);
  const others = await ref.collection("people").get();
  if (others.docs.some((d) => d.id !== record.id && normalizeKey(d.data().relation) === key)) {
    throw new ApiError(409, "honorific_taken", "이미 같은 호칭이 있어요.");
  }
  await doc.update({ name: record.name, relation: record.relation });
}

async function applyChange(ref, change, strict) {
  const { kind, op, record } = change;
  const collName = kind === "person" ? "people" : kind === "memo" ? "memos" : "schedules";
  const doc = ref.collection(collName).doc(record.id);
  try {
    if (kind === "person") {
      await applyPerson(ref, doc, op, record);
      return;
    }
    if (op === "delete") {
      await doc.delete();
      return;
    }
    if (op === "add") {
      if (record.personId && !(await personExists(ref, record.personId))) {
        throw new ApiError(404, "no_person", "등록되지 않은 분이에요.");
      }
      try {
        await doc.create(record);
      } catch (e) {
        if (e?.code === ALREADY_EXISTS) throw new ApiError(409, "exists", "이미 있는 항목이에요.");
        throw e;
      }
      return;
    }
    if (!(await doc.get()).exists) throw new ApiError(404, "no_record", "없어진 항목이에요.");
    if (kind === "memo") {
      await doc.update({ content: record.content });
    } else {
      if (record.personId && !(await personExists(ref, record.personId))) {
        throw new ApiError(404, "no_person", "등록되지 않은 분이에요.");
      }
      await doc.set(record);
    }
  } catch (e) {
    if (strict || !(e instanceof ApiError)) throw e;
  }
}

async function replaceCollection(coll, items) {
  const keep = new Set(items.map((i) => i.id));
  const ops = [];
  for (const ref of await coll.listDocuments()) {
    if (!keep.has(ref.id)) ops.push((b) => b.delete(ref));
  }
  for (const item of items) ops.push((b) => b.set(coll.doc(item.id), item));
  for (let i = 0; i < ops.length; i += BATCH_SIZE) {
    const batch = getDb().batch();
    ops.slice(i, i + BATCH_SIZE).forEach((op) => op(batch));
    await batch.commit();
  }
}

const dataOf = (snap) => snap.docs.map((d) => d.data());

syncRouter.get("/inbox", requireUser, wrap(async (req) => {
  await requireLinkedElder(req.uid);
  const snap = await elderRef(req.uid).collection("inbox").orderBy("createdAt").limit(INBOX_PAGE).get();
  return {
    requests: snap.docs.map((d) => {
      const { kind, op, record } = d.data();
      return { id: d.id, kind, op, record };
    }),
  };
}));

syncRouter.post("/snapshot", express.json({ limit: "1mb" }), requireUser, wrap(async (req) => {
  await requireLinkedElder(req.uid);
  const snapshot = checked(() => validateSnapshot(req.body));
  const ref = elderRef(req.uid);

  const batch = getDb().batch();
  snapshot.ack.forEach((id) => batch.delete(ref.collection("inbox").doc(id)));
  await batch.commit();

  await replaceCollection(ref.collection("people"), snapshot.people);
  await replaceCollection(ref.collection("memos"), snapshot.memos);
  await replaceCollection(ref.collection("schedules"), snapshot.schedules);
  const copyDoc = { snapshotAt: FieldValue.serverTimestamp() };
  if (snapshot.elderName !== null) copyDoc.elderName = snapshot.elderName;
  await ref.set(copyDoc, { merge: true });

  const pending = await ref.collection("inbox").orderBy("createdAt").limit(MAX_INBOX).get();
  for (const doc of pending.docs) {
    await applyChange(ref, doc.data(), false);
  }
  return { ok: true };
}));

syncRouter.get("/links/:linkId/copy", requireUser, wrap(async (req) => {
  const ref = await elderOfLink(req);
  const [people, memos, schedules, meta] = await Promise.all([
    ref.collection("people").get(),
    ref.collection("memos").get(),
    ref.collection("schedules").get(),
    ref.get(),
  ]);
  return {
    snapshotAtMs: meta.exists ? (meta.data().snapshotAt?.toMillis() ?? 0) : 0,
    people: dataOf(people),
    memos: dataOf(memos),
    schedules: dataOf(schedules),
  };
}));

syncRouter.post("/links/:linkId/changes", express.json({ limit: "64kb" }), requireUser, wrap(async (req) => {
  const ref = await elderOfLink(req);
  const change = checked(() => validateChange(req.body));
  if (change.kind === "memo" && change.op === "add") {
    change.record.createdAt = Date.now();
  }
  const inbox = ref.collection("inbox");
  if ((await inbox.count().get()).data().count >= MAX_INBOX) {
    throw new ApiError(503, "inbox_full", "어르신 폰이 아직 받지 않은 변경이 너무 많아요.");
  }
  await applyChange(ref, change, true);
  await inbox.add({ ...change, createdAt: FieldValue.serverTimestamp() });
  return { ok: true };
}));
