import { CONFIG } from "./config.js";
import { getFreshIdToken } from "./firebase-init.js";

export class ApiRequestError extends Error {
  constructor(message, status, errorCode, payload) {
    super(message);
    this.status = status;
    this.errorCode = errorCode;
    this.payload = payload;
  }
}

async function request(method, path, body = null, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (!(body instanceof FormData) && body !== null) {
    headers["Content-Type"] = "application/json";
  }

  const token = await getFreshIdToken();
  if (token) {
    headers["Authorization"] = `Bearer ${token}`;
  }

  const response = await fetch(`${CONFIG.BACKEND_API_URL}${path}`, {
    method,
    headers,
    body: body instanceof FormData ? body : (body !== null ? JSON.stringify(body) : undefined)
  });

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
  return json.data;
}

export const api = {
  get: (path, opts) => request("GET", path, null, opts),
  post: (path, body, opts) => request("POST", path, body, opts),
  put: (path, body, opts) => request("PUT", path, body, opts),
  patch: (path, body, opts) => request("PATCH", path, body, opts),
  del: (path, opts) => request("DELETE", path, null, opts),
  downloadBlob: (path) => request("GET", path, null, { responseType: "blob" })
};

export async function triggerAuthenticatedDownload(path, filename) {
  const blob = await api.downloadBlob(path);
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}
