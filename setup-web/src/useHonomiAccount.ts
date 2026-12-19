import { type Ref, type ComputedRef } from "vue";
import type { ConnectionSnapshot } from "./connection";

export function useHonomiAccount(
  snapshot: Ref<ConnectionSnapshot>,
  controlsLocked: ComputedRef<boolean>,
  accountState: Ref<"idle" | "pairing" | "waiting" | "success" | "expired" | "error">,
  accountError: Ref<string>, verificationUrl: Ref<string>, userCode: Ref<string>,
  accountPending: Ref<boolean>, pairingValidation: ComputedRef<string>,
  request: (path: string, method: "GET" | "POST", body?: unknown) => Promise<any>,
  prepareAccountConnection: () => Promise<void>, saveDraftIfDirty: () => void,
) {
let polling: number | undefined;
function stopPolling() {
  if (polling !== undefined) window.clearInterval(polling);
  polling = undefined;
}
async function cancelPairing() {
  if (accountPending.value) return;
  accountPending.value = true;
  try {
    await request("/api/connections/account/pair/cancel", "POST", {});
    stopPolling();
    accountState.value = "idle";
    verificationUrl.value = "";
    userCode.value = "";
  } catch (cause) {
    accountError.value =
      cause instanceof Error
        ? cause.message
        : "連携を中止できませんでした。再試行してください。";
  } finally {
    accountPending.value = false;
  }
}
async function startPairing() {
  if (controlsLocked.value || accountPending.value || accountState.value === 'waiting') return;
  if (pairingValidation.value) { accountError.value = pairingValidation.value; return; }
  accountError.value = "";
  accountState.value = "pairing";
  try {
    await prepareAccountConnection();
    const result = (await request("/api/connections/account/pair", "POST")) as {
      verificationUrl: string;
      userCode: string;
    };
    if (typeof result.verificationUrl !== 'string' || !result.verificationUrl.trim())
      throw new Error('認証ページを開けませんでした。もう一度連携してください。 (INVALID_VERIFICATION_URL)');
    verificationUrl.value = result.verificationUrl;
    userCode.value = result.userCode;
    accountState.value = "waiting";
    saveDraftIfDirty();
    window.location.assign(result.verificationUrl);
  } catch (cause) {
    accountError.value =
      cause instanceof Error
        ? cause.message
        : "アカウント連携を開始できませんでした。";
    accountState.value = "error";
  }
}
let checkingPairing = false;
async function checkPairing() {
  if (accountState.value !== "waiting" || checkingPairing) return;
  checkingPairing = true;
  try {
    const result = (await request("/api/connections/account/pair", "GET")) as {
      userName?: string | null;
      status: "waiting" | "success" | "expired";
    };
    if (result.status === "success") {
      snapshot.value.account.userName = result.userName ?? null;
      accountState.value = "success";
      stopPolling();
    } else if (result.status === "expired") {
      accountState.value = "expired";
      stopPolling();
    }
  } catch (cause) {
    accountError.value =
      cause instanceof Error
        ? cause.message
        : "アカウント連携の確認に失敗しました。";
    accountState.value = "error";
    stopPolling();
  } finally { checkingPairing = false; }
}
async function logout() {
  if (
    controlsLocked.value ||
    accountPending.value ||
    !window.confirm("HonomiTV からログアウトしますか？")
  )
    return;
  accountPending.value = true;
  accountError.value = "";
  try {
    await request("/api/connections/account/logout", "POST", {});
    snapshot.value.account.userName = null;
    accountState.value = "idle";
  } catch (cause) {
    accountError.value =
      cause instanceof Error ? cause.message : "ログアウトできませんでした。";
  } finally {
    accountPending.value = false;
  }
}

function resumePolling() {
  stopPolling();
  polling = window.setInterval(checkPairing, 2000);
}
return { stopPolling, resumePolling, cancelPairing, startPairing, logout };
}
