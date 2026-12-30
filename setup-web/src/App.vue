<script setup lang="ts">
import { useConnectionSetup } from "./useConnectionSetup";
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from "vue";
import { sourceIds, type SourceId } from "./connection";
import SourceCards from "./components/SourceCards.vue";
import JellyfinCard from "./components/JellyfinCard.vue";
import ConnectionPreferences from "./components/ConnectionPreferences.vue";
import SmbSettings from "./components/SmbSettings.vue";
import ProfilesSettings from "./components/ProfilesSettings.vue";
import honoRebiMark from "../../app/src/main/res/drawable/honorebi_mark.png";
const vm = useConnectionSetup();
type Page = "overview" | SourceId | "JELLYFIN" | "access" | "main" | "live" | "smb" | "security" | "profiles";
const validPages: ReadonlyArray<Page> = ["overview", ...sourceIds, "JELLYFIN", "access", "main", "live", "smb", "security", "profiles"];
function parsePageFromLocation(): Page | null {
  const param = new URLSearchParams(window.location.search).get("page");
  if (param && (validPages as ReadonlyArray<string>).includes(param)) {
    return param as Page;
  }
  return null;
}
function urlForPage(next: Page): string {
  const url = new URL(window.location.href);
  if (next === "overview") {
    url.searchParams.delete("page");
  } else {
    url.searchParams.set("page", next);
  }
  return `${url.pathname}${url.search}${url.hash}`;
}
const page = ref<Page>(parsePageFromLocation() ?? vm.openId.value ?? "overview");
const pageTitle = computed(() => {
  const source = vm.snapshot.value.sources.find((item) => item.id === page.value);
  if (source) return source.label;
  return ({ overview: "接続設定", JELLYFIN: "Jellyfin", access: "ヘッダープロファイル", main: "メインシステム", live: "ライブ視聴の優先", smb: "SMB サーバー", security: "セキュリティ", profiles: "プロフィール管理" } as Partial<Record<Page, string>>)[page.value] ?? "接続設定";
});
const pageHeading = ref<HTMLElement | null>(null);
let pushedDepth = 0;
function applyPage(next: Page) {
  page.value = next;
  void nextTick(() => pageHeading.value?.focus());
}
function navigate(next: Page) {
  if (next === page.value) {
    void nextTick(() => pageHeading.value?.focus());
    return;
  }
  if (next === "overview" && pushedDepth > 0) {
    window.history.back();
    return;
  }
  window.history.pushState({ page: next }, "", urlForPage(next));
  pushedDepth += 1;
  applyPage(next);
}
function handlePopState(event: PopStateEvent) {
  const statePage = event.state?.page;
  const resolved =
    typeof statePage === "string" && (validPages as ReadonlyArray<string>).includes(statePage)
      ? (statePage as Page)
      : (parsePageFromLocation() ?? "overview");
  if (pushedDepth > 0) pushedDepth -= 1;
  applyPage(resolved);
}
onMounted(() => {
  window.history.replaceState({ page: page.value }, "", urlForPage(page.value));
  window.addEventListener("popstate", handlePopState);
});
onBeforeUnmount(() => {
  window.removeEventListener("popstate", handlePopState);
});
const { state, saving, saved, restoredDraft, error, expired, removeTarget, controlsLocked,
  canSave, discardDraft, load, save, removeCancelButton, cancelRemove, handleConfirmKey,
  confirmRemove, snapshot, isConfigured, jellyfinSummary } = vm;

const accessSummary = computed(() => {
  const count = snapshot.value.headerProfiles.profiles.length;
  return count ? `${count} 件登録` : "未登録";
});

const mainSystemSummary = computed(() => {
  if (snapshot.value.mainSystem === "TIF") return "TV Input Framework";
  return snapshot.value.sources.find((s) => s.id === snapshot.value.mainSystem)?.label ?? "未設定";
});

const livePrioritySummary = computed(() => {
  const targetId = snapshot.value.preferredSource === "MIRAKURUN" ? "MIRAKURUN_ONLY" : snapshot.value.preferredSource;
  if (targetId === "KONOMITV") return "メインシステムに従う";
  return snapshot.value.sources.find((s) => s.id === targetId)?.label ?? snapshot.value.preferredSource;
});

const smbSummary = computed(() => {
  const count = snapshot.value.smbServers.length;
  return count > 0 ? `${count} 件登録` : "未登録";
});

const preferenceItems = computed(() => [
  { id: "access" as const, label: "ヘッダープロファイル", summary: accessSummary.value },
  { id: "main" as const, label: "メインシステム", summary: mainSystemSummary.value },
  { id: "live" as const, label: "ライブ視聴の優先", summary: livePrioritySummary.value },
  { id: "smb" as const, label: "SMB サーバー", summary: smbSummary.value },
  { id: "security" as const, label: "セキュリティ", summary: snapshot.value.trustLocalSelfSignedCerts ? "自己署名証明書: ON" : "自己署名証明書: OFF" },
]);
</script>

<template>
  <main class="page-shell">
    <header>
      <div class="brand">
        <img :src="honoRebiMark" alt="HonoRebi" /><span>HonoRebi</span>
      </div>
      <div class="page-header-row">
        <button
          v-if="state !== 'loading' && state !== 'failure' && page !== 'overview'"
          class="btn-ghost"
          type="button"
          @click="navigate('overview')"
        >
          <span aria-hidden="true">‹</span>設定一覧に戻る
        </button>
        <h1 ref="pageHeading" tabindex="-1">{{ pageTitle }}</h1>
      </div>
    </header>
    <section class="panel" aria-live="polite" :inert="!!removeTarget">
      <div v-if="state === 'loading'" class="state-slot">
        <span class="spinner" /> 接続設定を読み込んでいます…
      </div>
      <div v-else-if="state === 'failure'" class="state-slot failure">
        <strong>{{
          expired
            ? "設定ページを開き直してください"
            : "設定を読み込めませんでした"
        }}</strong
        ><span>{{ error }}</span
        ><button v-if="!expired" class="secondary" type="button" @click="load">
          再試行
        </button>
      </div>
      <template v-else>
        <div v-if="page === 'overview'" class="overview-groups">
          <div class="overview-group">
            <h2 class="overview-group-label">接続先</h2>
            <div class="source-list">
              <button v-for="source in snapshot.sources" :key="source.id" class="source-summary" type="button" :disabled="controlsLocked" @click="navigate(source.id)">
                <span class="source-summary-body"><strong>{{ source.label }}</strong><small>{{ isConfigured(source) ? `${source.host}:${source.port}` : '未設定' }}</small></span>
                <span class="chevron" aria-hidden="true">›</span>
              </button>
              <button class="source-summary" type="button" :disabled="controlsLocked" @click="navigate('JELLYFIN')">
                <span class="source-summary-body"><strong>Jellyfin</strong><small>{{ jellyfinSummary(snapshot.jellyfin) }}</small></span>
                <span class="chevron" aria-hidden="true">›</span>
              </button>
            </div>
          </div>
          <div class="overview-group">
            <h2 class="overview-group-label">共通設定</h2>
            <div class="source-list">
              <button v-for="item in preferenceItems" :key="item.id" class="source-summary" type="button" :disabled="controlsLocked" @click="navigate(item.id)">
                <span class="source-summary-body"><strong>{{ item.label }}</strong><small>{{ item.summary }}</small></span>
                <span class="chevron" aria-hidden="true">›</span>
              </button>
            </div>
          </div>
          <div class="overview-group">
            <h2 class="overview-group-label">プロフィール</h2>
            <div class="source-list">
              <button class="source-summary" type="button" :disabled="controlsLocked" @click="navigate('profiles')">
                <span class="source-summary-body"><strong>プロフィール管理</strong><small>追加・編集・切替・起動時動作</small></span>
                <span class="chevron" aria-hidden="true">›</span>
              </button>
            </div>
          </div>
        </div>
        <template v-else>
          <SourceCards v-if="page === 'KONOMITV' || page === 'EDCB' || page === 'EPGSTATION' || page === 'MIRAKURUN_ONLY'" :vm="vm" :source-id="page" />
          <JellyfinCard v-else-if="page === 'JELLYFIN'" :vm="vm" />
          <SmbSettings v-else-if="page === 'smb'" :vm="vm" />
          <ProfilesSettings v-else-if="page === 'profiles'" :vm="vm" />
          <ConnectionPreferences v-else :vm="vm" :page="page" />
        </template>
        <div v-if="page !== 'profiles'" class="form-footer">
          <div v-if="restoredDraft" class="draft-notice">
            未保存の設定を復元しました。<button
              class="secondary"
              type="button"
              :disabled="controlsLocked"
              @click="discardDraft"
            >
              破棄
            </button>
          </div>
          <div v-if="error || saved" class="feedback-slot" aria-live="polite">
            <p v-if="error" class="save-error" role="alert">{{ error }}</p>
            <p v-else-if="saved" class="success" role="status">
              テレビの接続設定を更新しました。
            </p>
          </div>
          <button class="save" type="button" :disabled="!canSave" @click="save">
            {{ saving ? "保存しています…" : "テレビに保存" }}
          </button>
        </div>
      </template>
    </section>
    <div v-if="removeTarget" class="modal-backdrop">
      <section class="confirm-dialog" role="dialog" aria-modal="true" @keydown="handleConfirmKey">
        <h2>SMB サーバーを削除しますか？</h2>
        <p>
          {{
            removeTarget.name || removeTarget.ip
          }}
          は、保存時にテレビから削除されます。
        </p>
        <div>
          <button class="secondary" type="button" ref="removeCancelButton" @click="cancelRemove">
            キャンセル</button
          ><button
            class="secondary danger"
            type="button"
            @click="confirmRemove"
          >
            削除する
          </button>
        </div>
      </section>
    </div>
  </main>
</template>
