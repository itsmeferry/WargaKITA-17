import crypto from "crypto";
import express from "express";
import http from "http";
import fs from "fs";
import path from "path";
import { fileURLToPath } from "url";
import { WebSocketServer, WebSocket } from "ws";

export interface NeighborhoodNotification {
  id: string;
  type: "ronda" | "kerja_bakti" | "agenda" | "iuran" | "pengumuman";
  title: string;
  body: string;
  sender?: string;
  role?: string;
  meta?: Record<string, unknown>;
  createdAt: string;
}

interface RolePerms {
  canViewWarga: boolean;
  canAddWarga: boolean;
  canEditWarga: boolean;
  canDeleteWarga: boolean;
  canPay: boolean;
  canCash: boolean;
  canApprove: boolean;
  canEditOpening: boolean;
  canEditCalendar: boolean;
  canUnmaskNik: boolean;
  canBroadcastInfo: boolean;
  canEditBirthdayCard: boolean;
  canManageManualArrears: boolean;
  canExportReports: boolean;
}

interface VerifiedUser {
  id: string;
  email: string;
  display_name: string;
  role: string;
  perms: RolePerms;
}

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = Number(process.env.PORT || 3000);
const MAX_RECENT = 60;
const DATA_DIR = path.resolve(__dirname, "data");
const NOTIF_FILE = path.join(DATA_DIR, "notifications.json");
const SUPABASE_URL = (
  process.env.SUPABASE_URL ||
  process.env.VITE_SUPABASE_URL ||
  "https://mcezxhdabiuckeztrftm.supabase.co"
).replace(/\/+$/, "");
const SUPABASE_ANON_KEY =
  process.env.SUPABASE_ANON_KEY ||
  process.env.VITE_SUPABASE_ANON_KEY ||
  "sb_publishable_Sto3oP18p0Jqin_QGSr5Hg_qRUoNMlG";

const INFO_WARGA_TYPES = new Set([
  "ronda",
  "kerja_bakti",
  "agenda",
  "iuran",
  "pengumuman",
]);

const ROLE_DEFAULT_PERMS: Record<string, RolePerms> = {
  developer_admin: {
    canViewWarga: true,
    canAddWarga: true,
    canEditWarga: true,
    canDeleteWarga: true,
    canPay: true,
    canCash: true,
    canApprove: true,
    canEditOpening: true,
    canEditCalendar: true,
    canUnmaskNik: true,
    canBroadcastInfo: true,
    canEditBirthdayCard: true,
    canManageManualArrears: true,
    canExportReports: true,
  },
  pak_rt: {
    canViewWarga: true,
    canAddWarga: true,
    canEditWarga: true,
    canDeleteWarga: true,
    canPay: true,
    canCash: true,
    canApprove: true,
    canEditOpening: true,
    canEditCalendar: true,
    canUnmaskNik: true,
    canBroadcastInfo: true,
    canEditBirthdayCard: true,
    canManageManualArrears: true,
    canExportReports: true,
  },
  wakil_rt: {
    canViewWarga: true,
    canAddWarga: true,
    canEditWarga: false,
    canDeleteWarga: true,
    canPay: false,
    canCash: false,
    canApprove: true,
    canEditOpening: false,
    canEditCalendar: true,
    canUnmaskNik: false,
    canBroadcastInfo: true,
    canEditBirthdayCard: true,
    canManageManualArrears: true,
    canExportReports: true,
  },
  bendahara_rt: {
    canViewWarga: true,
    canAddWarga: false,
    canEditWarga: false,
    canDeleteWarga: false,
    canPay: true,
    canCash: true,
    canApprove: false,
    canEditOpening: false,
    canEditCalendar: false,
    canUnmaskNik: false,
    canBroadcastInfo: false,
    canEditBirthdayCard: false,
    canManageManualArrears: true,
    canExportReports: true,
  },
  sekretaris_rt: {
    canViewWarga: true,
    canAddWarga: true,
    canEditWarga: false,
    canDeleteWarga: false,
    canPay: false,
    canCash: false,
    canApprove: false,
    canEditOpening: false,
    canEditCalendar: false,
    canUnmaskNik: true,
    canBroadcastInfo: false,
    canEditBirthdayCard: false,
    canManageManualArrears: false,
    canExportReports: true,
  },
};

function computeRolePerms(
  role: string,
  customPermissions: unknown
): RolePerms | null {
  const base = ROLE_DEFAULT_PERMS[role];
  if (!base) return null;
  if (role === "developer_admin") {
    return { ...base };
  }
  const merged = { ...base };
  if (
    customPermissions &&
    typeof customPermissions === "object" &&
    !Array.isArray(customPermissions)
  ) {
    for (const key of Object.keys(base) as Array<keyof RolePerms>) {
      const val = (customPermissions as Record<string, unknown>)[key];
      if (typeof val === "boolean") {
        merged[key] = val;
      }
    }
  }
  return merged;
}

const TOKEN_CACHE_TTL_MS = 45_000;
const TOKEN_CACHE_MAX = 500;
const tokenCache = new Map<string, { user: VerifiedUser; expiresAt: number }>();

async function verifySupabaseUser(token: string): Promise<VerifiedUser | null> {
  const cleanToken = String(token || "").trim();
  if (!cleanToken || cleanToken.length > 4096) return null;

  const hash = crypto.createHash("sha256").update(cleanToken).digest("hex");
  const now = Date.now();
  const cached = tokenCache.get(hash);
  if (cached && cached.expiresAt > now) {
    return cached.user;
  }
  if (cached) {
    tokenCache.delete(hash);
  }

  try {
    const headers = {
      apikey: SUPABASE_ANON_KEY,
      Authorization: `Bearer ${cleanToken}`,
      Accept: "application/json",
    };

    const userRes = await fetch(`${SUPABASE_URL}/auth/v1/user`, { headers });
    if (!userRes.ok) return null;
    const authUser = (await userRes.json()) as { id?: string; email?: string };
    const userId = String(authUser?.id || "").trim();
    if (!userId) return null;

    const profRes = await fetch(
      `${SUPABASE_URL}/rest/v1/profiles?id=eq.${encodeURIComponent(
        userId
      )}&select=id,role,is_active,display_name,custom_permissions`,
      { headers }
    );
    if (!profRes.ok) return null;
    const rows = (await profRes.json()) as Array<{
      id?: string;
      role?: string;
      is_active?: boolean;
      display_name?: string;
      custom_permissions?: unknown;
    }>;
    const profile = Array.isArray(rows) ? rows[0] : null;
    if (!profile || profile.is_active !== true) return null;

    const role = String(profile.role || "");
    const perms = computeRolePerms(role, profile.custom_permissions);
    if (!perms) return null;

    const verified: VerifiedUser = {
      id: userId,
      email: String(authUser?.email || ""),
      display_name: String(profile.display_name || "Pengurus RT 17").trim(),
      role,
      perms,
    };

    if (tokenCache.size >= TOKEN_CACHE_MAX) {
      const oldestKey = tokenCache.keys().next().value;
      if (oldestKey) tokenCache.delete(oldestKey);
    }
    tokenCache.set(hash, {
      user: verified,
      expiresAt: now + TOKEN_CACHE_TTL_MS,
    });
    return verified;
  } catch {
    return null;
  }
}

function extractBearerToken(req: express.Request): string {
  const header = String(req.headers.authorization || "");
  if (!/^Bearer\s+/i.test(header)) return "";
  return header.replace(/^Bearer\s+/i, "").trim();
}

function loadPersistedNotifications(): NeighborhoodNotification[] {
  try {
    if (!fs.existsSync(NOTIF_FILE)) return [];
    const raw = fs.readFileSync(NOTIF_FILE, "utf-8");
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter((n) => n && INFO_WARGA_TYPES.has(String(n.type || "")))
      .slice(0, MAX_RECENT);
  } catch {
    return [];
  }
}

function savePersistedNotifications(list: NeighborhoodNotification[]) {
  try {
    if (!fs.existsSync(DATA_DIR)) fs.mkdirSync(DATA_DIR, { recursive: true });
    fs.writeFileSync(
      NOTIF_FILE,
      JSON.stringify(list.slice(0, MAX_RECENT), null, 2),
      "utf-8"
    );
  } catch {
    // Ignore read-only filesystem edge cases
  }
}

const recentNotifications: NeighborhoodNotification[] =
  loadPersistedNotifications();

function addAndTrimNotification(
  item: NeighborhoodNotification
): NeighborhoodNotification {
  const exists = recentNotifications.some((n) => n.id === item.id);
  if (!exists) {
    recentNotifications.unshift(item);
    if (recentNotifications.length > MAX_RECENT) {
      recentNotifications.length = MAX_RECENT;
    }
    savePersistedNotifications(recentNotifications);
  }
  return item;
}

function normalizeNotification(
  raw: Partial<NeighborhoodNotification>,
  verifiedUser?: VerifiedUser
): NeighborhoodNotification | null {
  const rawType = String(raw.type || "pengumuman");
  if (!INFO_WARGA_TYPES.has(rawType)) {
    return null;
  }
  const type = rawType as NeighborhoodNotification["type"];
  const id =
    typeof raw.id === "string" && raw.id.trim()
      ? raw.id.trim().slice(0, 80)
      : `wk-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
  const safeSender = verifiedUser
    ? verifiedUser.display_name.slice(0, 80)
    : raw.sender
    ? String(raw.sender).trim().slice(0, 80)
    : "Pengurus RT 17";
  const safeRole = verifiedUser
    ? verifiedUser.role.slice(0, 40)
    : raw.role
    ? String(raw.role).trim().slice(0, 40)
    : undefined;
  return {
    id,
    type,
    title: String(raw.title || "Info Warga RT 17").trim().slice(0, 140),
    body: String(raw.body || "").trim().slice(0, 600),
    sender: safeSender,
    role: safeRole,
    meta: raw.meta && typeof raw.meta === "object" ? raw.meta : undefined,
    createdAt: raw.createdAt || new Date().toISOString(),
  };
}

async function startServer() {
  const app = express();
  app.disable("x-powered-by");
  app.use((_req, res, next) => {
    res.setHeader("X-Content-Type-Options", "nosniff");
    res.setHeader("X-Frame-Options", "SAMEORIGIN");
    res.setHeader("Referrer-Policy", "no-referrer");
    res.setHeader("Cross-Origin-Opener-Policy", "same-origin-allow-popups");
    next();
  });
  app.use(express.json({ limit: "1mb" }));

  const server = http.createServer(app);
  const wss = new WebSocketServer({ server, path: "/ws", maxPayload: 64 * 1024 });
  const authSockets = new Map<WebSocket, VerifiedUser>();

  function broadcastJson(payload: unknown) {
    const encoded = JSON.stringify(payload);
    authSockets.forEach((_user, client) => {
      if (client.readyState === WebSocket.OPEN) {
        client.send(encoded);
      }
    });
  }

  function broadcastPresence() {
    let active = 0;
    authSockets.forEach((_user, client) => {
      if (client.readyState === WebSocket.OPEN) active += 1;
    });
    broadcastJson({ event: "presence:update", activeClients: active });
  }

  function sendInitAndPresence(ws: WebSocket, user: VerifiedUser) {
    if (ws.readyState !== WebSocket.OPEN) return;
    authSockets.set(ws, user);
    ws.send(
      JSON.stringify({
        event: "init",
        notifications: recentNotifications,
        activeClients: authSockets.size,
      })
    );
    broadcastPresence();
  }

  wss.on("connection", (ws, req) => {
    // Reject tokens passed via query strings to prevent URL/proxy credential leakage.
    try {
      const u = new URL(req.url || "/ws", "http://localhost");
      if (u.searchParams.has("token")) {
        ws.close(4001, "Use post-connect auth frame");
        return;
      }
    } catch {
      ws.close(4001, "Invalid request");
      return;
    }

    let msgWindowStart = Date.now();
    let msgCount = 0;
    const authTimer = setTimeout(() => {
      if (!authSockets.has(ws) && ws.readyState === WebSocket.OPEN) {
        ws.close(4001, "Authentication timeout");
      }
    }, 10000);

    ws.on("message", async (raw) => {
      try {
        const now = Date.now();
        if (now - msgWindowStart > 10000) {
          msgWindowStart = now;
          msgCount = 0;
        }
        msgCount += 1;
        if (msgCount > 40) {
          ws.close(4008, "Rate limit exceeded");
          return;
        }

        const msg = JSON.parse(String(raw || "{}"));
        if (msg.event === "auth" && typeof msg.token === "string") {
          const user = await verifySupabaseUser(msg.token);
          if (ws.readyState !== WebSocket.OPEN) return;
          if (!user) {
            clearTimeout(authTimer);
            ws.close(4001, "Unauthorized");
            return;
          }
          clearTimeout(authTimer);
          sendInitAndPresence(ws, user);
          return;
        }

        const verifiedUser = authSockets.get(ws);
        if (!verifiedUser) {
          return;
        }

        if (msg.event === "ping") {
          ws.send(JSON.stringify({ event: "pong", ts: Date.now() }));
          return;
        }

        if (msg.event === "notification:broadcast" && msg.payload) {
          const normalized = normalizeNotification(msg.payload, verifiedUser);
          if (!normalized) return;
          const allowed =
            normalized.type === "iuran"
              ? verifiedUser.perms.canPay
              : verifiedUser.perms.canBroadcastInfo;
          if (!allowed) return;
          const item = addAndTrimNotification(normalized);
          broadcastJson({ event: "notification:new", notification: item });
        } else if (msg.event === "cash:approval_update" && msg.payload) {
          const st = String(msg.payload.status || "");
          const allowed =
            st === "pending"
              ? verifiedUser.perms.canCash
              : verifiedUser.perms.canApprove;
          if (!allowed) return;
          broadcastJson({
            event: "cash:approval_update",
            payload: {
              status: st.slice(0, 32),
              txId: msg.payload.txId ? String(msg.payload.txId).slice(0, 64) : undefined,
              title: String(msg.payload.title || "Pembaruan Kas RT").slice(0, 140),
              body: String(msg.payload.body || "").slice(0, 600),
            },
            ts: Date.now(),
          });
        } else if (msg.event === "data:sync") {
          broadcastJson({
            event: "data:sync",
            reason: String(msg.reason || "update").slice(0, 80),
            ts: Date.now(),
          });
        }
      } catch {
        // Ignore malformed frames
      }
    });

    ws.on("close", () => {
      clearTimeout(authTimer);
      if (authSockets.delete(ws)) {
        broadcastPresence();
      }
    });
  });

  app.get("/api/health", (_req, res) => {
    res.json({ ok: true, activeClients: authSockets.size });
  });

  app.get("/api/notifications/recent", async (req, res) => {
    const token = extractBearerToken(req);
    const user = await verifySupabaseUser(token);
    if (!user) {
      res.status(401).json({ error: "Autentikasi diperlukan." });
      return;
    }
    res.json({
      notifications: recentNotifications,
      activeClients: authSockets.size,
    });
  });

  app.post("/api/notifications/broadcast", async (req, res) => {
    const token = extractBearerToken(req);
    const user = await verifySupabaseUser(token);
    if (!user) {
      res.status(401).json({ error: "Autentikasi diperlukan." });
      return;
    }

    const body = req.body || {};
    if (!body.title && !body.body) {
      res.status(400).json({ error: "Judul atau isi notifikasi wajib diisi." });
      return;
    }

    const normalized = normalizeNotification(body, user);
    if (!normalized) {
      res.status(200).json({ ok: true, ignored: true });
      return;
    }

    const allowed =
      normalized.type === "iuran"
        ? user.perms.canPay
        : user.perms.canBroadcastInfo;
    if (!allowed) {
      res.status(403).json({ error: "Anda tidak memiliki izin mengirim siaran ini." });
      return;
    }

    const item = addAndTrimNotification(normalized);
    broadcastJson({ event: "notification:new", notification: item });
    res.status(201).json({ ok: true, notification: item });
  });

  if (process.env.NODE_ENV !== "production") {
    const { createServer: createViteServer } = await import("vite");
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: "spa",
    });
    app.use(vite.middlewares);
  } else {
    const distDir = path.resolve(__dirname, "dist");
    app.use(express.static(distDir));
    app.get("*", (_req, res) => {
      res.sendFile(path.join(distDir, "index.html"));
    });
  }

  server.listen(PORT, "0.0.0.0", () => {
    console.log(`WargaKITA 17 server & WebSocket running on http://0.0.0.0:${PORT}`);
  });
}

startServer().catch((err) => {
  console.error("Failed to start WargaKITA server:", err);
  process.exit(1);
});
