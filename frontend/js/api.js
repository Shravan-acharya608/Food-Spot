import { CONFIG } from "./config.js";
import { getFreshIdToken } from "./firebase-init.js";

const CACHE_PREFIX = "foodspot_cache_";
const inFlightGets = new Map();

export function readSessionCache(key, maxAgeMs = 120_000) {
  try {
    const raw = sessionStorage.getItem(CACHE_PREFIX + key);
    if (!raw) return null;
    const parsed = JSON.parse(raw);
    if (!parsed || (Date.now() - parsed.ts) > maxAgeMs) {
      sessionStorage.removeItem(CACHE_PREFIX + key);
      return null;
    }
    return parsed.data;
  } catch {
    return null;
  }
}

export function writeSessionCache(key, data) {
  try {
    sessionStorage.setItem(CACHE_PREFIX + key, JSON.stringify({ ts: Date.now(), data }));
  } catch {}
}

export function clearFoodSpotCaches(predicate = null) {
  try {
    for (let i = sessionStorage.length - 1; i >= 0; i--) {
      const k = sessionStorage.key(i);
      if (k && k.startsWith(CACHE_PREFIX)) {
        const shortKey = k.slice(CACHE_PREFIX.length);
        if (!predicate || predicate(shortKey)) {
          sessionStorage.removeItem(k);
        }
      }
    }
  } catch {}
}

// Fire-and-forget backend pre-warm so sleeping free-tier host starts booting right away
(function warmBackendOnce() {
  try {
    const host = window.location.hostname;
    if (host === "localhost" || host === "127.0.0.1") return;
    const last = Number(sessionStorage.getItem("foodspot_warm_ts") || 0);
    if (Date.now() - last < 180_000) return;
    sessionStorage.setItem("foodspot_warm_ts", String(Date.now()));
    fetch(`${CONFIG.BACKEND_API_URL}/public/health`, { mode: "cors", keepalive: true }).catch(() => {});
  } catch {}
})();

export class ApiRequestError extends Error {
  constructor(message, status, errorCode, payload) {
    super(message);
    this.status = status;
    this.errorCode = errorCode;
    this.payload = payload;
  }
}

async function request(method, path, body = null, options = {}) {
  const canDedupe = method === "GET" && options.responseType !== "blob" && !options.noDedupe;
  if (canDedupe && inFlightGets.has(path)) {
    return inFlightGets.get(path);
  }

  const exec = (async () => {
    const headers = { ...(options.headers || {}) };
    if (!(body instanceof FormData) && body !== null) {
      headers["Content-Type"] = "application/json";
    }

    const token = await getFreshIdToken();
    if (token) {
      headers["Authorization"] = `Bearer ${token}`;
    }

    const controller = new AbortController();
    const timeoutMs = options.timeoutMs ?? 55000;
    const timer = setTimeout(() => controller.abort(), timeoutMs);

    let response;
    try {
      response = await fetch(`${CONFIG.BACKEND_API_URL}${path}`, {
        method,
        headers,
        signal: controller.signal,
        body: body instanceof FormData ? body : (body !== null ? JSON.stringify(body) : undefined)
      });
    } catch (err) {
      if (err?.name === "AbortError") {
        throw new ApiRequestError(
          "Server timed out (Render backend may be waking up). Please wait a few seconds and try again.",
          504,
          "REQUEST_TIMEOUT",
          null
        );
      }
      throw new ApiRequestError(
        err?.message || "Unable to reach FoodSpot backend server.",
        0,
        "NETWORK_ERROR",
        null
      );
    } finally {
      clearTimeout(timer);
    }

    if (options.responseType === "blob") {
      if (!response.ok) {
        let errMsg = `Request failed (${response.status})`;
        try {
          const errJson = await response.json();
          errMsg = errJson.message || errMsg;
        } catch {}
        throw new ApiRequestError(errMsg, response.status, "DOWNLOAD_ERROR", null);
      }
      return response.blob();
    }

    const json = await response.json().catch(() => ({
      success: false,
      message: `Unexpected server response (${response.status})`,
      errorCode: "INVALID_RESPONSE"
    }));

    if (!response.ok || json.success === false) {
      throw new ApiRequestError(
        json.message || `Request failed (${response.status})`,
        response.status,
        json.errorCode || "API_ERROR",
        json
      );
    }

    if (method !== "GET") {
      clearFoodSpotCaches();
    }
    return json.data;
  })();

  if (canDedupe) {
    inFlightGets.set(path, exec);
    try {
      return await exec;
    } finally {
      inFlightGets.delete(path);
    }
  }
  return exec;
}

export const api = {
  get: (path, opts) => {
    if (path === "/public/config" && !opts?.force) {
      const cached = readSessionCache("public_config", 300_000);
      if (cached) return Promise.resolve(cached);
      return request("GET", path, null, opts).then((data) => {
        writeSessionCache("public_config", data);
        return data;
      });
    }
    return request("GET", path, null, opts);
  },
  post: (path, body, opts) => request("POST", path, body, opts),
  put: (path, body, opts) => request("PUT", path, body, opts),
  patch: (path, body, opts) => request("PATCH", path, body, opts),
  del: (path, opts) => request("DELETE", path, null, opts),
  downloadBlob: (path, opts = {}) => request("GET", path, null, { ...opts, responseType: "blob" })
};

export async function triggerAuthenticatedDownload(path, filename, opts = {}) {
  const blob = await api.downloadBlob(path, opts);
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}
