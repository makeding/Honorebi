import { nextTick, ref, type Ref, type ComputedRef } from "vue";
import { canTestSmbServer, smbTestBody, type SmbServer, type SmbTestResult, type ConnectionSnapshot } from "./connection";

export function useSmbSettings(snapshot: Ref<ConnectionSnapshot>, controlsLocked: ComputedRef<boolean>, request: (path: string, method: "GET" | "POST", body?: unknown) => Promise<any>) {
const removeTarget = ref<SmbServer | null>(null);
function newSmbId() {
  const bytes = new Uint8Array(16);
  crypto.getRandomValues(bytes);
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, "0")).join(
    "",
  );
}
type SmbTestState = {
  status: "idle" | "testing" | "success" | "failure";
  message: string;
};
const smbTests = ref<Record<string, SmbTestState>>({});
function smbTestState(id: string): SmbTestState {
  return smbTests.value[id] ?? { status: "idle", message: "" };
}
function clearSmbTest(id: string) {
  if (smbTests.value[id]) delete smbTests.value[id];
}
function clearSmbPassword(server: SmbServer) {
  server.password = "";
  clearSmbTest(server.id);
}
async function testSmb(server: SmbServer) {
  if (controlsLocked.value || !canTestSmbServer(server)) return;
  if (smbTestState(server.id).status === "testing") return;
  smbTests.value[server.id] = {
    status: "testing",
    message: "SMB サーバーへの接続を確認しています…",
  };
  try {
    const result = (await request(
      "/api/connections/smb/test",
      "POST",
      smbTestBody(server),
    )) as SmbTestResult;
    if (result.ok) {
      smbTests.value[server.id] = {
        status: "success",
        message: result.message || "接続に成功しました。",
      };
    } else {
      const suffix = result.code ? ` (${result.code})` : "";
      smbTests.value[server.id] = {
        status: "failure",
        message: `${result.message || "接続に失敗しました。"}${suffix}`,
      };
    }
  } catch (cause) {
    smbTests.value[server.id] = {
      status: "failure",
      message:
        cause instanceof Error
          ? cause.message
          : "接続テストを実行できませんでした。",
    };
  }
}
function addSmb() {
  snapshot.value.smbServers.push({
    id: newSmbId(),
    name: "",
    ip: "",
    port: "445",
    user: "",
    password: null,
    passwordConfigured: false,
    isShared: true,
    ownerProfileId: null,
  });
}
const addSmbButton = ref<HTMLButtonElement | null>(null)
const removeCancelButton = ref<HTMLButtonElement | null>(null)
let removeOrigin: HTMLElement | null = null
async function requestRemove(server: SmbServer, event: MouseEvent) {
  removeOrigin = event.currentTarget as HTMLElement
  removeTarget.value = server
  await nextTick()
  removeCancelButton.value?.focus()
}
async function cancelRemove() {
  removeTarget.value = null
  await nextTick()
  removeOrigin?.focus()
}
function handleConfirmKey(event: KeyboardEvent) {
  if (event.key === 'Escape') { event.preventDefault(); cancelRemove(); return }
  if (event.key === 'Tab') {
    const buttons = Array.from((event.currentTarget as HTMLElement).querySelectorAll<HTMLButtonElement>('button'))
    const active = buttons.indexOf(document.activeElement as HTMLButtonElement)
    const target = event.shiftKey ? (active - 1 + buttons.length) % buttons.length : (active + 1) % buttons.length
    event.preventDefault(); buttons[target]?.focus()
  }
}
async function confirmRemove() {
  if (removeTarget.value) {
    clearSmbTest(removeTarget.value.id);
    snapshot.value.smbServers = snapshot.value.smbServers.filter(
      (s) => s.id !== removeTarget.value?.id,
    );
  }
  removeTarget.value = null;
  await nextTick(); addSmbButton.value?.focus();
}

return { removeTarget, smbTestState, clearSmbTest, clearSmbPassword, testSmb, addSmb, addSmbButton, removeCancelButton, requestRemove, cancelRemove, handleConfirmKey, confirmRemove };
}
