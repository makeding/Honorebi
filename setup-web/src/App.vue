<script setup lang="ts">
import { useConnectionSetup } from "./useConnectionSetup";
import { computed, nextTick, ref } from "vue";
import type { SourceId } from "./connection";
import SourceCards from "./components/SourceCards.vue";
import JellyfinCard from "./components/JellyfinCard.vue";
import ConnectionPreferences from "./components/ConnectionPreferences.vue";
import SmbSettings from "./components/SmbSettings.vue";
import honoRebiMark from "../../app/src/main/res/drawable/honorebi_mark.png";
const vm = useConnectionSetup();
type Page = "overview" | SourceId | "JELLYFIN" | "access" | "main" | "live" | "smb";
const page = ref<Page>(vm.openId.value ?? "overview");
const pageTitle = computed(() => {
  const source = vm.snapshot.value.sources.find((item) => item.id === page.value);
  if (source) return source.label;
  return ({ overview: "接続設定", JELLYFIN: "Jellyfin", access: "Cloudflare Access", main: "メインシステム", live: "ライブ視聴の優先", smb: "SMB サーバー" } as Partial<Record<Page, string>>)[page.value] ?? "接続設定";
});
const pageHeading = ref<HTMLElement | null>(null);
function navigate(next: Page) {
  page.value = next;
  void nextTick(() => pageHeading.value?.focus());
}
const { state, saving, saved, restoredDraft, error, expired, removeTarget, controlsLocked,
  canSave, discardDraft, load, save, removeCancelButton, cancelRemove, handleConfirmKey,
  confirmRemove, snapshot, isConfigured, jellyfinSummary } = vm;
</script>

<template>
  <main class="page-shell">
    <header>
      <div class="brand">
        <img :src="honoRebiMark" alt="HonoRebi" /><span>HonoRebi</span>
      </div>
      <h1 ref="pageHeading" tabindex="-1">{{ pageTitle }}</h1>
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
        <div v-if="page === 'overview'" class="source-list">
          <button v-for="source in snapshot.sources" :key="source.id" class="source-summary source-card" type="button" :disabled="controlsLocked" @click="navigate(source.id)">
            <span><strong>{{ source.label }}</strong><small>{{ isConfigured(source) ? `${source.host}:${source.port}` : '未設定' }}</small></span><span class="chevron">›</span>
          </button>
          <button class="source-summary source-card" type="button" :disabled="controlsLocked" @click="navigate('JELLYFIN')">
            <span><strong>Jellyfin</strong><small>{{ jellyfinSummary(snapshot.jellyfin) }}</small></span><span class="chevron">›</span>
          </button>
          <button v-for="item in ([['access', 'Cloudflare Access'], ['main', 'メインシステム'], ['live', 'ライブ視聴の優先'], ['smb', 'SMB サーバー']] as const)" :key="item[0]" class="source-summary source-card" type="button" :disabled="controlsLocked" @click="navigate(item[0])">
            <span><strong>{{ item[1] }}</strong></span><span class="chevron">›</span>
          </button>
        </div>
        <template v-else>
          <button class="secondary page-back" type="button" @click="navigate('overview')">設定一覧に戻る</button>
          <SourceCards v-if="page === 'KONOMITV' || page === 'EDCB' || page === 'MIRAKURUN_ONLY'" :vm="vm" :source-id="page" />
          <JellyfinCard v-else-if="page === 'JELLYFIN'" :vm="vm" />
          <SmbSettings v-else-if="page === 'smb'" :vm="vm" />
          <ConnectionPreferences v-else :vm="vm" :page="page" />
        </template>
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
        <div class="feedback-slot" aria-live="polite">
          <p v-if="error" class="save-error" role="alert">{{ error }}</p>
          <p v-else-if="saved" class="success" role="status">
            テレビの接続設定を更新しました。
          </p>
        </div>
        <button class="save" type="button" :disabled="!canSave" @click="save">
          {{ saving ? "保存しています…" : "テレビに保存" }}
        </button></template
      >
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
