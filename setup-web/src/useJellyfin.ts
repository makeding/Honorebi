import { computed, ref, type Ref, type ComputedRef } from "vue";
import { isValidJellyfinUrl, jellyfinLoginBody, normalizeJellyfinUrl, normalizeSnapshot, type ConnectionSnapshot, type JellyfinSettings } from "./connection";

export function useJellyfin(
  snapshot: Ref<ConnectionSnapshot>,
  controlsLocked: ComputedRef<boolean>,
  baselineUrl: () => string,
  request: (path: string, method: "GET" | "POST", body?: unknown) => Promise<any>,
  applyJellyfin: (updated: JellyfinSettings) => void,
) {
const jellyfinLoginUsername = ref("");
const jellyfinLoginPassword = ref("");
const jellyfinAuthPending = ref(false);
const jellyfinAuthError = ref("");
const jellyfinQuickCode = ref("");
let jellyfinQuickGeneration = 0;
function cancelJellyfinQuick() {
  jellyfinQuickGeneration++;
  jellyfinQuickCode.value = "";
  jellyfinAuthPending.value = false;
}
async function startJellyfinQuick() {
  const generation = ++jellyfinQuickGeneration;
  jellyfinAuthPending.value = true;
  jellyfinAuthError.value = "";
  try {
    const result = await request("/api/connections/jellyfin/quick-connect", "POST", {
      url: snapshot.value.jellyfin.url,
      cloudflareAccess: snapshot.value.cloudflareAccess,
    });
    if (generation !== jellyfinQuickGeneration) return;
    jellyfinQuickCode.value = result.code;
    const deadline = Date.now() + 600000;
    while (generation === jellyfinQuickGeneration && Date.now() < deadline) {
      await new Promise((resolve) => setTimeout(resolve, 5000));
      if (generation !== jellyfinQuickGeneration) return;
      const state = await request("/api/connections/jellyfin/quick-connect", "GET");
      if (generation !== jellyfinQuickGeneration) return;
      if (state.connected) {
        const current = normalizeSnapshot(await request("/api/connections", "GET"));
        applyJellyfin(current.jellyfin);
        return;
      }
    }
    if (generation === jellyfinQuickGeneration) jellyfinAuthError.value = "認証がタイムアウトしました。もう一度お試しください。";
  } catch (cause) {
    if (generation === jellyfinQuickGeneration) jellyfinAuthError.value = cause instanceof Error ? cause.message : String(cause);
  } finally {
    if (generation === jellyfinQuickGeneration) cancelJellyfinQuick();
  }
}
const jellyfinLoggedIn = computed(() => {
  const currentUrl = normalizeJellyfinUrl(snapshot.value.jellyfin.url);
  const connectedUrl = normalizeJellyfinUrl(baselineUrl());
  return (
    snapshot.value.jellyfin.tokenConfigured &&
    currentUrl !== "" &&
    currentUrl === connectedUrl
  );
});
function jellyfinHost(rawUrl: string): string {
  const trimmed = rawUrl.trim().replace(/\/+$/, "");
  if (!trimmed) return "";
  const withScheme = /^https?:\/\//i.test(trimmed)
    ? trimmed
    : /^(\d{1,3}\.){3}\d{1,3}(:\d+)?(\/.*)?$/.test(trimmed) ||
        /^localhost/i.test(trimmed) ||
        trimmed.includes(":8096")
      ? `http://${trimmed}`
      : `https://${trimmed}`;
  try {
    return new URL(withScheme).host;
  } catch {
    return trimmed;
  }
}
function jellyfinSummary(j: JellyfinSettings): string {
  const url = j.url.trim();
  if (!url) return "未設定";
  const host = jellyfinHost(url);
  if (jellyfinLoggedIn.value) {
    const user = j.username.trim();
    return user && host ? `${user} @ ${host}` : "接続済み";
  }
  return host ? `未ログイン (${host})` : "未ログイン";
}
function onJellyfinUrlInput() {
  jellyfinAuthError.value = "";
}
async function loginJellyfin() {
  if (
    controlsLocked.value ||
    jellyfinAuthPending.value ||
    !isValidJellyfinUrl(snapshot.value.jellyfin.url) ||
    jellyfinLoginUsername.value.trim() === ""
  ) {
    return;
  }
  jellyfinAuthPending.value = true;
  jellyfinAuthError.value = "";
  try {
    const result = await request(
      "/api/connections/jellyfin/login",
      "POST",
      jellyfinLoginBody(
        snapshot.value.jellyfin.url,
        jellyfinLoginUsername.value,
        jellyfinLoginPassword.value,
        snapshot.value.cloudflareAccess,
      ),
    );
    const updated = normalizeSnapshot({ jellyfin: result }).jellyfin;
    applyJellyfin(updated);
    jellyfinLoginPassword.value = "";
  } catch (cause) {
    jellyfinAuthError.value =
      cause instanceof Error
        ? cause.message
        : "Jellyfin にログインできませんでした。";
  } finally {
    jellyfinAuthPending.value = false;
  }
}
async function logoutJellyfin() {
  if (controlsLocked.value || jellyfinAuthPending.value) return;
  jellyfinAuthPending.value = true;
  jellyfinAuthError.value = "";
  try {
    const result = await request("/api/connections/jellyfin/logout", "POST", {});
    const updated = normalizeSnapshot({ jellyfin: result }).jellyfin;
    applyJellyfin(updated);
  } catch (cause) {
    jellyfinAuthError.value =
      cause instanceof Error
        ? cause.message
        : "Jellyfin からログアウトできませんでした。";
  } finally {
    jellyfinAuthPending.value = false;
  }
}

return { jellyfinLoginUsername, jellyfinLoginPassword, jellyfinAuthPending, jellyfinAuthError, jellyfinQuickCode, cancelJellyfinQuick, startJellyfinQuick, jellyfinLoggedIn, jellyfinSummary, onJellyfinUrlInput, loginJellyfin, logoutJellyfin };
}
