<script setup lang="ts">
import type { useConnectionSetup } from "../useConnectionSetup";
const props = defineProps<{ vm: ReturnType<typeof useConnectionSetup>; page: 'access' | 'main' | 'live' }>();
const { snapshot, controlsLocked, validAccess, mainPrompt, mainSystem, configuredSources, canChooseMain } = props.vm;
</script>

<template>
  <section v-if="page === 'access'" class="detail-section">
    <p class="detail-description">
      Cloudflare トンネル経由で接続する場合は、テレビ側の Access 認証トークンを入力します。
    </p>
    <div class="field-grid">
      <label class="field-label field-wide">
        Client ID
        <input
          v-model="snapshot.cloudflareAccess.clientId"
          :disabled="controlsLocked"
          autocomplete="off"
        />
      </label>
      <label class="field-label field-wide">
        Client Secret
        <input
          v-model="snapshot.cloudflareAccess.clientSecret"
          :disabled="controlsLocked"
          type="password"
          :placeholder="
            snapshot.cloudflareAccess.secretConfigured
              ? '設定済み（変更する場合のみ入力）'
              : ''
          "
          autocomplete="new-password"
        />
      </label>
      <p v-if="!validAccess(snapshot.cloudflareAccess)" class="field-error field-wide" role="alert">
        Client ID と Client Secret を両方入力するか、両方消去してください。
      </p>
    </div>
    <div class="account-actions">
      <button
        class="secondary"
        type="button"
        :disabled="controlsLocked"
        @click="snapshot.cloudflareAccess.clientId = ''; snapshot.cloudflareAccess.clientSecret = ''"
      >
        トークンを消去
      </button>
    </div>
  </section>

  <section v-else-if="page === 'main'" class="detail-section">
    <p class="detail-description">{{ mainPrompt }}</p>
    <div class="radio-list">
      <label
        v-for="source in configuredSources"
        :key="source.id"
        class="radio-option"
      >
        <input
          v-model="mainSystem"
          type="radio"
          name="main-system"
          :value="source.id"
          :disabled="!canChooseMain || controlsLocked"
        />
        <span>{{ source.label }}</span>
      </label>
      <label class="radio-option">
        <input
          v-model="mainSystem"
          type="radio"
          name="main-system"
          value="TIF"
          :disabled="controlsLocked"
        />
        <span>TV Input Framework</span>
      </label>
    </div>
  </section>

  <section v-else class="detail-section">
    <p class="detail-description">ライブ視聴を開始する際に優先するシステムです。</p>
    <label class="field-label">
      優先するシステム
      <select v-model="snapshot.preferredSource" :disabled="controlsLocked">
        <option
          v-for="source in snapshot.sources"
          :key="source.id"
          :value="source.id === 'MIRAKURUN_ONLY' ? 'MIRAKURUN' : source.id"
        >
          {{
            source.id === "KONOMITV"
              ? "メインシステムに従う（トランスコード）"
              : source.label
          }}
        </option>
      </select>
    </label>
  </section>
</template>
