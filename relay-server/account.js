// 로그인 확인과 어르신/보호자 연결(6자리 코드) API임. 앱이 Firebase Auth ID 토큰을 Authorization 헤더로 보내면 서버가 확인하고, Firestore는 이 서버(Admin SDK)만 읽고 씀.
// 모든 자료는 uid로만 묶음. 이메일은 저장하지도 로그에 찍지도 키로 쓰지도 않고, 어르신 역할을 만들 때만 토큰의 email이 "<아이디>@nuguyeyo.invalid" 모양인지 그 요청 안에서 한 번 확인함.
// 연결 코드는 24시간, 한 번만 쓸 수 있고 시도 횟수 제한은 제안값임. 로그에는 고정 글과 error code만 남김: 토큰, uid, 이메일, 코드, IP를 안 찍음.
import express from "express";
import { existsSync } from "node:fs";
import { randomInt } from "node:crypto";
import { initializeApp, applicationDefault } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore, FieldValue, Timestamp } from "firebase-admin/firestore";

const CODE_TTL_MS = Math.max(5, Number(process.env.LINK_CODE_TTL_SEC) || 24 * 60 * 60) * 1000;
const MAX_ATTEMPTS = 5;
const ATTEMPT_WINDOW_MS = 10 * 60 * 1000;
const MAX_ATTEMPTS_PER_IP = 20;
const MAX_WRONG_PER_HOUR = 200;
const HOUR_MS = 60 * 60 * 1000;
const ALREADY_EXISTS = 6;
const ROLES = ["elder", "guardian"];
const ELDER_EMAIL_RE = /^[a-z0-9]{4,20}@nuguyeyo\.invalid$/;

const keyPath = (process.env.GOOGLE_APPLICATION_CREDENTIALS || "").trim();
const configured = keyPath !== "" && existsSync(keyPath);
let adminAuth = null;
let db = null;
if (configured) {
  initializeApp({ credential: applicationDefault() });
  adminAuth = getAuth();
  db = getFirestore();
} else {
  console.error("account: GOOGLE_APPLICATION_CREDENTIALS 파일이 없음. 로그인/연결 API는 503으로 답함");
}

export class ApiError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

export async function requireUser(req, res, next) {
  const m = /^Bearer (.+)$/.exec(req.get("authorization") || "");
  if (!m) return res.status(401).json({ error: "no_token", message: "로그인이 필요해요." });
  try {
    const decoded = await adminAuth.verifyIdToken(m[1]);
    req.uid = decoded.uid;
    req.tokenEmail = typeof decoded.email === "string" ? decoded.email : "";
    next();
  } catch {
    res.status(401).json({ error: "bad_token", message: "다시 로그인해 주세요." });
  }
}

export const getDb = () => db;
export const isConfigured = () => configured;

export async function getProfile(uid) {
  const snap = await db.doc(`users/${uid}`).get();
  return snap.exists ? snap.data() : null;
}

export async function requireRole(uid, role) {
  const p = await getProfile(uid);
  if (!p) throw new ApiError(403, "no_profile", "먼저 어르신인지 보호자인지 정해 주세요.");
  if (p.role !== role) {
    throw new ApiError(403, "wrong_role",
      role === "elder" ? "어르신 계정만 할 수 있어요." : "보호자 계정만 할 수 있어요.");
  }
  return p;
}

async function useAttempt(uid) {
  const ref = db.doc(`rateLimits/${uid}`);
  await db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    const d = snap.exists ? snap.data() : null;
    const now = Date.now();
    if (!d || now - d.windowStart > ATTEMPT_WINDOW_MS) {
      tx.set(ref, { windowStart: now, count: 1 });
      return;
    }
    if (d.count >= MAX_ATTEMPTS) {
      throw new ApiError(429, "too_many", "시도가 너무 많아요. 10분 뒤에 다시 해 주세요.");
    }
    tx.update(ref, { count: d.count + 1 });
  });
}

const ipTries = new Map();
function useIpAttempt(ip) {
  const now = Date.now();
  if (ipTries.size > 5000) {
    for (const [k, v] of ipTries) if (now - v.windowStart > ATTEMPT_WINDOW_MS) ipTries.delete(k);
  }
  const d = ipTries.get(ip);
  if (!d || now - d.windowStart > ATTEMPT_WINDOW_MS) {
    ipTries.set(ip, { windowStart: now, count: 1 });
    return;
  }
  if (d.count >= MAX_ATTEMPTS_PER_IP) {
    throw new ApiError(429, "too_many", "시도가 너무 많아요. 10분 뒤에 다시 해 주세요.");
  }
  d.count += 1;
}

let wrongWindowStart = Date.now();
let wrongCount = 0;
function breakerOpen() {
  if (Date.now() - wrongWindowStart > HOUR_MS) {
    wrongWindowStart = Date.now();
    wrongCount = 0;
  }
  return wrongCount >= MAX_WRONG_PER_HOUR;
}
function countWrong() {
  breakerOpen();
  wrongCount += 1;
}

export const wrap = (fn) => async (req, res) => {
  try {
    res.json(await fn(req));
  } catch (e) {
    if (e instanceof ApiError) return res.status(e.status).json({ error: e.code, message: e.message });
    console.error("account error:", e?.code ?? "unknown");
    res.status(500).json({ error: "server_error", message: "잠시 후 다시 시도해 주세요." });
  }
};

const json = express.json({ limit: "2kb" });

export const accountRouter = express.Router();

accountRouter.use(["/me", "/profile", "/link", "/links", "/inbox", "/snapshot"], (req, res, next) => {
  if (configured) return next();
  res.status(503).json({ error: "not_configured", message: "서버 설정이 아직 안 됐어요." });
});

accountRouter.get("/me", requireUser, wrap(async (req) => {
  const p = await getProfile(req.uid);
  if (!p) throw new ApiError(404, "no_profile", "먼저 어르신인지 보호자인지 정해 주세요.");
  return { role: p.role };
}));

accountRouter.post("/profile", json, requireUser, wrap(async (req) => {
  const role = req.body?.role;
  if (!ROLES.includes(role)) throw new ApiError(400, "bad_role", "어르신 또는 보호자를 골라 주세요.");
  if (role === "elder" && !ELDER_EMAIL_RE.test(req.tokenEmail)) {
    throw new ApiError(400, "bad_username", "이 아이디로는 가입할 수 없어요.");
  }
  const ref = db.doc(`users/${req.uid}`);
  await db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    if (snap.exists) {
      if (snap.data().role !== role) throw new ApiError(409, "role_conflict", "이미 다른 역할로 정해진 계정이에요.");
      return;
    }
    tx.create(ref, { role, createdAt: FieldValue.serverTimestamp() });
  });
  return { role };
}));

accountRouter.post("/link/code", json, requireUser, wrap(async (req) => {
  await requireRole(req.uid, "elder");
  const old = await db.collection("linkCodes").where("elderUid", "==", req.uid).get();
  if (req.body?.reuse === true) {
    const live = old.docs.find((d) => d.data().expiresAt.toMillis() > Date.now());
    if (live) return { code: live.id, expiresAtMs: live.data().expiresAt.toMillis() };
  }
  const batch = db.batch();
  old.docs.forEach((d) => batch.delete(d.ref));
  await batch.commit();

  for (let i = 0; i < 5; i++) {
    const code = String(randomInt(0, 1000000)).padStart(6, "0");
    const expiresAtMs = Date.now() + CODE_TTL_MS;
    try {
      await db.doc(`linkCodes/${code}`).create({
        elderUid: req.uid,
        expiresAt: Timestamp.fromMillis(expiresAtMs),
        createdAt: FieldValue.serverTimestamp(),
      });
      return { code, expiresAtMs };
    } catch (e) {
      if (e?.code !== ALREADY_EXISTS) throw e;
    }
  }
  throw new ApiError(503, "busy", "잠시 후 다시 시도해 주세요.");
}));

accountRouter.post("/link/redeem", json, requireUser, wrap(async (req) => {
  await requireRole(req.uid, "guardian");
  const code = String(req.body?.code ?? "").trim();
  if (!/^\d{6}$/.test(code)) throw new ApiError(400, "bad_code_format", "6자리 숫자를 적어 주세요.");
  if (breakerOpen()) throw new ApiError(429, "too_many", "시도가 너무 많아요. 잠시 뒤에 다시 해 주세요.");
  useIpAttempt(req.ip);
  await useAttempt(req.uid);

  let linkId;
  try {
    linkId = await db.runTransaction(async (tx) => {
      const ref = db.doc(`linkCodes/${code}`);
      const snap = await tx.get(ref);
      const d = snap.exists ? snap.data() : null;
      if (!d || d.expiresAt.toMillis() < Date.now()) {
        throw new ApiError(404, "bad_code", "번호가 맞지 않거나 시간이 지났어요.");
      }
      const same = await tx.get(db.collection("links")
        .where("elderUid", "==", d.elderUid).where("guardianUid", "==", req.uid));
      let id;
      if (same.empty) {
        const linkRef = db.collection("links").doc();
        tx.set(linkRef, {
          elderUid: d.elderUid,
          guardianUid: req.uid,
          createdAt: FieldValue.serverTimestamp(),
        });
        id = linkRef.id;
      } else {
        id = same.docs[0].id;
      }
      tx.set(db.doc(`users/${d.elderUid}`), { linkedOnce: true }, { merge: true });
      tx.delete(ref);
      return id;
    });
  } catch (e) {
    if (e instanceof ApiError && e.code === "bad_code") countWrong();
    throw e;
  }

  await db.doc(`rateLimits/${req.uid}`).delete();
  return { linkId };
}));

accountRouter.get("/links", requireUser, wrap(async (req) => {
  const p = await getProfile(req.uid);
  if (!p) throw new ApiError(403, "no_profile", "먼저 어르신인지 보호자인지 정해 주세요.");
  const mine = p.role === "elder" ? "elderUid" : "guardianUid";
  const snap = await db.collection("links").where(mine, "==", req.uid).get();
  const links = snap.docs
    .map((d) => ({ linkId: d.id, createdAtMs: d.data().createdAt?.toMillis() ?? 0, elderUid: d.data().elderUid }))
    .sort((a, b) => a.createdAtMs - b.createdAtMs);
  let names = new Map();
  if (p.role === "guardian" && links.length > 0) {
    const docs = await db.getAll(...links.map((l) => db.doc(`elders/${l.elderUid}`)));
    names = new Map(docs.map((d) => [d.id, d.exists ? d.data().elderName ?? null : null]));
  }
  return {
    links: links.map((l) => {
      const out = { linkId: l.linkId, createdAtMs: l.createdAtMs };
      if (p.role === "guardian") out.elderName = names.get(l.elderUid) ?? null;
      return out;
    }),
  };
}));

accountRouter.delete("/links/:linkId", requireUser, wrap(async (req) => {
  if (!/^[A-Za-z0-9]{20}$/.test(req.params.linkId)) throw new ApiError(404, "no_link", "연결된 분이 아니에요.");
  const ref = db.doc(`links/${req.params.linkId}`);
  const snap = await ref.get();
  const d = snap.exists ? snap.data() : null;
  if (!d || (d.elderUid !== req.uid && d.guardianUid !== req.uid)) {
    throw new ApiError(404, "no_link", "연결된 분이 아니에요.");
  }
  await ref.delete();
  return { ok: true };
}));
