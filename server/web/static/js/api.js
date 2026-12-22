// The server's API, from the same origin as the page.

export class ApiError extends Error {
  constructor(status, body) {
    super(body?.message ?? `HTTP ${status}`);
    this.status = status;
    this.body = body;
  }
}

async function call(path, body, token) {
  const headers = { "Content-Type": "application/json" };
  if (token) headers.Authorization = `Bearer ${token}`;
  // A network failure throws a TypeError: the caller shows "unreachable".
  const r = await fetch(path, { method: "POST", headers, body: JSON.stringify(body), cache: "no-store" });
  let data = null;
  try {
    data = await r.json();
  } catch {
    data = null;
  }
  if (!r.ok) throw new ApiError(r.status, data);
  return data;
}

export function login(login, password, deviceName) {
  return call("api/v1/auth/login", { login, password, device_name: deviceName });
}

/** Pulls everything newer than since; the dashboard pushes nothing. */
export function sync(token, since) {
  return call("api/v1/sync", { since, children: [], events: [] }, token);
}
