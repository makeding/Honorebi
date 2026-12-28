import { computed, onBeforeUnmount, onMounted, ref, watch } from "vue";
import {
  blankSnapshot,
  canSave as canSaveConnection,
  canTestSmbServer,
  connectionPlaceholder,
  isConfigured,
  isValidJellyfinUrl,
  normalizeSnapshot,
  preferredSourceIds,
  resolveMainSystem,
  saveBody,
  setupTokenFromHash,
  sourceIds,
  validHeaderProfiles,
  validJellyfin,
  validSmbServer,
  validSource,
  type ConnectionSnapshot,
  type JellyfinSettings,
  type SourceId,
} from "./connection";
import { draftKey, editableSettings, createDraft, applyDraft } from "./draft";
import { useServerDiscovery } from "./useServerDiscovery";
import { useHonomiAccount } from "./useHonomiAccount";
import { useSmbSettings } from "./useSmbSettings";
import { useJellyfin } from "./useJellyfin";
import { pairingConnectionChanged, pairingInputError, preparePairingConnection } from './pairing';


export function useConnectionSetup() {
const token = setupTokenFromHash(window.location.hash);
const sourceParam = new URLSearchParams(window.location.search).get("source");
const initialSource = sourceIds.includes(sourceParam as SourceId)
  ? (sourceParam as SourceId)
  : sourceParam === "JELLYFIN"
    ? "JELLYFIN"
    : sourceParam === "HEADERS"
    ? "access"
    : null;
const snapshot = ref<ConnectionSnapshot>(blankSnapshot());
const state = ref<"loading" | "ready" | "failure">("loading"),
  saving = ref(false),
  saved = ref(false),
  dirty = ref(false),
  restoredDraft = ref(false),
  error = ref(""),
  expired = ref(false);
const openId = ref<SourceId | "JELLYFIN" | "access" | null>(initialSource);
const accountState = ref<
    "idle" | "pairing" | "waiting" | "success" | "expired" | "error"
  >("idle"),
  accountError = ref(""),
  verificationUrl = ref(""),
  userCode = ref("");
let baselineSnapshot = blankSnapshot();
let baseline = JSON.stringify(editableSettings(baselineSnapshot));
let applyingSnapshot = false;
const reopenSetupMessage =
  "テレビで「スマホで設定」を開き直し、表示されたQRコードからこのページを開いてください。";
const configuredSources = computed(() =>
  snapshot.value.sources.filter(isConfigured),
);
const canChooseMain = computed(() => configuredSources.value.length >= 1);
const controlsLocked = computed(() => saving.value || expired.value || accountState.value === 'pairing');
const mainSystem = computed({
  get: () =>
    resolveMainSystem(snapshot.value.sources, snapshot.value.mainSystem),
  set: (value: SourceId | "TIF" | null) => {
    snapshot.value.mainSystem = value;
  },
});
const accountPending = ref(false);
const pairingValidation = computed(() => pairingInputError(snapshot.value));
const invalidSmb = computed(
  () =>
    snapshot.value.smbServers.find((server) => !validSmbServer(server)) ?? null,
);
const canSave = computed(
  () =>
    canSaveConnection(
      snapshot.value.sources,
      mainSystem.value,
      snapshot.value.jellyfin,
    ) &&
    !invalidSmb.value &&
    validHeaderProfiles(snapshot.value.headerProfiles) &&
    !controlsLocked.value,
);
const mainPrompt = computed(() =>
  mainSystem.value === "TIF"
    ? "TV Input Framework を利用します"
    : configuredSources.value.length === 0
    ? "未設定"
    : configuredSources.value.length === 1
      ? `${configuredSources.value[0].label} を自動で利用します`
      : "テレビ視聴に使う接続先を選択してください",
);
function saveDraft() {
  try {
    sessionStorage.setItem(
      draftKey,
      JSON.stringify(createDraft(baselineSnapshot, snapshot.value)),
    );
  } catch {
    /* Storage may be unavailable. Editing still works. */
  }
}
function clearDraft() {
  try {
    sessionStorage.removeItem(draftKey);
  } catch {
    /* Storage may be unavailable. */
  }
}
function restoreDraft() {
  try {
    const raw = sessionStorage.getItem(draftKey);
    if (!raw) return;
    if (raw.length > 65536) {
      clearDraft();
      return;
    }
    applyingSnapshot = true;
    snapshot.value = applyDraft(snapshot.value, JSON.parse(raw));
    snapshot.value.mainSystem = resolveMainSystem(
      snapshot.value.sources,
      snapshot.value.mainSystem,
    );
    dirty.value = JSON.stringify(editableSettings(snapshot.value)) !== baseline;
    restoredDraft.value = dirty.value;
    if (dirty.value) saveDraft();
    else clearDraft();
  } catch {
    clearDraft();
  } finally {
    applyingSnapshot = false;
  }
}
function discardDraft() {
  clearDraft();
  restoredDraft.value = false;
  load();
}
function edited() {
  if (state.value !== "ready" || applyingSnapshot) return;
  dirty.value = JSON.stringify(editableSettings(snapshot.value)) !== baseline;
  if (dirty.value) {
    saved.value = false;
    error.value = "";
    saveDraft();
  } else {
    clearDraft();
    restoredDraft.value = false;
  }
}
watch(() => JSON.stringify(editableSettings(snapshot.value)), edited, {
  flush: "sync",
});
watch(
  () =>
    snapshot.value.sources.map((s) => `${s.id}:${s.host}:${s.port}`).join("|"),
  () => {
    snapshot.value.mainSystem = resolveMainSystem(
      snapshot.value.sources,
      snapshot.value.mainSystem,
    );
  },
);
function apiError(response: Response, payload: unknown): string {
  const body = payload as { message?: string; code?: string } | null;
  if (body?.code === "SETUP_EXPIRED") {
    expired.value = true;
    stopPolling();
    return `${reopenSetupMessage} (SETUP_EXPIRED)`;
  }
  return body?.message
    ? `${body.message}${body.code ? ` (${body.code})` : ""}`
    : `設定を保存できませんでした (HTTP ${response.status})`;
}
async function request(path: string, method: 'GET' | 'POST', body?: unknown) {
  const controller = new AbortController()
  const timeout = window.setTimeout(() => controller.abort(), 20000)
  try {
    const response = await fetch(path, {
      method, signal: controller.signal,
      headers: { 'X-Setup-Token': token, ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}) },
      ...(body !== undefined ? { body: JSON.stringify(body) } : {}),
    })
    const payload = await response.json().catch(() => null)
    if (!response.ok) throw new Error(apiError(response, payload))
    return payload
  } catch (cause) {
    if (controller.signal.aborted) throw new Error('テレビとの接続がタイムアウトしました。接続を確認して再試行してください。 (REQUEST_TIMEOUT)')
    if (cause instanceof TypeError) throw new Error('テレビに接続できませんでした。接続を確認して再試行してください。 (NETWORK_ERROR)')
    throw cause
  } finally { window.clearTimeout(timeout) }
}
async function load() {
  state.value = "loading";
  error.value = "";
  saved.value = false;
  expired.value = false;
  if (!token) {
    expired.value = true;
    error.value = reopenSetupMessage;
    state.value = "failure";
    return;
  }
  try {
    applyingSnapshot = true;
    snapshot.value = normalizeSnapshot(
      await request("/api/connections", "GET"),
    );
    snapshot.value.mainSystem = resolveMainSystem(
      snapshot.value.sources,
      snapshot.value.mainSystem,
    );
    baselineSnapshot = normalizeSnapshot(snapshot.value);
    baseline = JSON.stringify(editableSettings(baselineSnapshot));
    dirty.value = false;
    applyingSnapshot = false;
    restoreDraft();
    state.value = "ready";
    try {
      const account = (await request("/api/connections/account", "GET")) as {
        userName?: string | null;
        status?: "idle" | "waiting" | "success" | "expired";
      };
      snapshot.value.account.userName = account.userName ?? null;
      accountState.value =
        account.status ?? (account.userName ? "success" : "idle");
      if (accountState.value === "waiting") {
        resumePolling();
      }
    } catch (cause) {
      accountError.value =
        cause instanceof Error
          ? cause.message
          : "アカウント状態を確認できませんでした。";
    }
  } catch (cause) {
    applyingSnapshot = false;
    error.value =
      cause instanceof Error ? cause.message : "設定を読み込めませんでした。";
    state.value = "failure";
  }
}
async function save() {
  if (!canSave.value) return;
  saving.value = true;
  error.value = "";
  try {
    applyingSnapshot = true;
    snapshot.value = normalizeSnapshot(
      await request("/api/connections", "POST", saveBody(snapshot.value)),
    );
    snapshot.value.mainSystem = resolveMainSystem(
      snapshot.value.sources,
      snapshot.value.mainSystem,
    );
    baselineSnapshot = normalizeSnapshot(snapshot.value);
    baseline = JSON.stringify(editableSettings(baselineSnapshot));
    dirty.value = false;
    saved.value = true;
    restoredDraft.value = false;
    clearDraft();
  } catch (cause) {
    error.value =
      cause instanceof Error ? cause.message : "設定を保存できませんでした。";
  } finally {
    applyingSnapshot = false;
    saving.value = false;
  }
}
const { removeTarget, smbTestState, clearSmbTest, clearSmbPassword, testSmb, addSmb, addSmbButton, removeCancelButton, requestRemove, cancelRemove, handleConfirmKey, confirmRemove } = useSmbSettings(snapshot, controlsLocked, request);
function applyJellyfin(updated: JellyfinSettings) {
  applyingSnapshot = true;
  snapshot.value.jellyfin = updated;
  baselineSnapshot.jellyfin = { ...updated };
  baseline = JSON.stringify(editableSettings(baselineSnapshot));
  applyingSnapshot = false;
  dirty.value = JSON.stringify(editableSettings(snapshot.value)) !== baseline;
  if (!dirty.value) { clearDraft(); restoredDraft.value = false; }
}
const { jellyfinLoginUsername, jellyfinLoginPassword, jellyfinAuthPending, jellyfinAuthError, jellyfinQuickCode, cancelJellyfinQuick, startJellyfinQuick, jellyfinLoggedIn, jellyfinSummary, onJellyfinUrlInput, loginJellyfin, logoutJellyfin } = useJellyfin(snapshot, controlsLocked, () => baselineSnapshot.jellyfin.url, request, applyJellyfin);
const { discoveryType, discoveryPending, discoveryResults, discoveryError, searchServers, chooseServer } = useServerDiscovery(snapshot, request, onJellyfinUrlInput);
async function prepareAccountConnection() {
    if (pairingConnectionChanged(snapshot.value, baselineSnapshot)) {
      const prepared = await preparePairingConnection(snapshot.value, baselineSnapshot,
        async () => normalizeSnapshot(await request('/api/connections', 'GET')),
        async settings => normalizeSnapshot(await request('/api/connections', 'POST', saveBody(settings))));
      applyingSnapshot = true;
      baselineSnapshot = prepared.saved;
      baseline = JSON.stringify(editableSettings(baselineSnapshot));
      snapshot.value = prepared.local;
      applyingSnapshot = false;
      edited();
    }
}
const { stopPolling, resumePolling, cancelPairing, startPairing, logout } = useHonomiAccount(snapshot, controlsLocked, accountState, accountError, verificationUrl, userCode, accountPending, pairingValidation, request, prepareAccountConnection, () => { if (dirty.value) saveDraft(); });
onMounted(load);
onBeforeUnmount(() => { stopPolling(); cancelJellyfinQuick(); });

return { snapshot, state, saving, saved, restoredDraft, error, expired, openId, removeTarget,
discoveryType, discoveryPending, discoveryResults, discoveryError, accountState, accountError,
verificationUrl, userCode, configuredSources, canChooseMain, controlsLocked, mainSystem, accountPending,
pairingValidation, canSave, mainPrompt, discardDraft, load, save, request, searchServers, chooseServer,
jellyfinLoginUsername, jellyfinLoginPassword, jellyfinAuthPending, jellyfinAuthError, jellyfinQuickCode,
cancelJellyfinQuick, startJellyfinQuick, jellyfinLoggedIn, jellyfinSummary, onJellyfinUrlInput, loginJellyfin, logoutJellyfin,
smbTestState, clearSmbTest, clearSmbPassword, testSmb, addSmb, addSmbButton, removeCancelButton,
requestRemove, cancelRemove, handleConfirmKey, confirmRemove, startPairing, cancelPairing, logout,
isConfigured, validSource, connectionPlaceholder, validJellyfin, isValidJellyfinUrl, canTestSmbServer,
validSmbServer };
}
