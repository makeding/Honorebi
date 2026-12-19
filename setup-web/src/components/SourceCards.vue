<script setup lang="ts">
import type { useConnectionSetup } from "../useConnectionSetup";
import type { SourceId } from "../connection";
const props = defineProps<{ vm: ReturnType<typeof useConnectionSetup>; sourceId: SourceId }>();
const { snapshot, controlsLocked, discoveryPending, discoveryType, discoveryError, discoveryResults, searchServers, chooseServer, connectionPlaceholder, validSource, accountPending, accountState, accountError, pairingValidation, verificationUrl, userCode, startPairing, cancelPairing, logout } = props.vm;
</script>

<template>
  <section
    v-for="source in snapshot.sources.filter((item) => item.id === sourceId)"
    :key="source.id"
    class="detail-section"
  >
    <div v-if="source.id === 'KONOMITV'" class="discovery-box">
      <div class="discovery-header">
        <div class="discovery-header-text">
          <strong>ネットワーク上のサーバー</strong>
          <small>同じ LAN 内の HonomiTV を自動検索できます。</small>
        </div>
        <button
          class="secondary"
          type="button"
          :disabled="controlsLocked || discoveryPending"
          @click="searchServers('HONOMITV')"
        >
          <span v-if="discoveryPending && discoveryType === 'HONOMITV'" class="spinner spinner-sm" aria-hidden="true" />
          {{ discoveryPending && discoveryType === 'HONOMITV' ? '検索中…' : 'サーバーを検索' }}
        </button>
      </div>
      <template v-if="discoveryType === 'HONOMITV'">
        <p v-if="discoveryError" class="field-error" role="alert">{{ discoveryError }}</p>
        <p v-else-if="discoveryResults?.length === 0" class="detail-note">
          見つかりませんでした。下の入力欄から手動で入力できます。
        </p>
        <div v-else-if="discoveryResults?.length" class="discovery-list">
          <button
            v-for="server in discoveryResults"
            :key="server.address"
            class="discovery-item"
            type="button"
            :disabled="controlsLocked"
            @click="chooseServer(server)"
          >
            <span class="discovery-item-text">
              <strong>{{ server.name }}</strong>
              <small>{{ server.address }}:{{ server.port }}</small>
            </span>
            <span class="discovery-item-action">選択</span>
          </button>
        </div>
      </template>
    </div>

    <div class="field-grid">
      <label class="field-label field-wide">
        サーバーのアドレス
        <input
          v-model="source.host"
          :disabled="controlsLocked"
          inputmode="url"
          :placeholder="source.id === 'KONOMITV' ? connectionPlaceholder : source.id === 'EDCB' ? '192.168.1.10' : 'http://192.168.1.10'"
        />
      </label>
      <label class="field-label">
        ポート番号
        <input
          v-model="source.port"
          :disabled="controlsLocked"
          inputmode="numeric"
        />
      </label>
      <label v-if="source.id === 'EDCB'" class="field-label">
        EDCB HTTP ポート
        <input
          v-model="source.httpPort"
          :disabled="controlsLocked"
          inputmode="numeric"
        />
      </label>
      <label v-if="source.id === 'EDCB'" class="field-label field-wide">
        録画番組の再生方法
        <select
          v-model="snapshot.edcbRecordPlayMethod"
          :disabled="controlsLocked"
        >
          <option value="DIRECT">直接再生</option>
          <option value="API">API 経由</option>
        </select>
      </label>
      <p v-if="!validSource(source)" class="field-error field-wide" role="alert">
        アドレスとポート番号を確認してください。
      </p>
    </div>

    <section v-if="source.id === 'KONOMITV'" class="account-box">
      <div class="account-header">
        <h3>HonomiTV アカウント</h3>
        <span class="status-badge" :class="{ connected: !!snapshot.account.userName }">
          {{ snapshot.account.userName ? "ログイン中" : "未連携" }}
        </span>
      </div>
      <p v-if="snapshot.account.userName">
        ログイン中: {{ snapshot.account.userName }}
      </p>
      <template v-else>
        <p>HonomiTV を連携すると、アカウントの視聴情報を利用できます。</p>
        <a
          v-if="verificationUrl"
          :href="verificationUrl"
          target="_blank"
          rel="noopener"
        >
          認証ページを開く
        </a>
        <code v-if="userCode">{{ userCode }}</code>
        <div class="account-actions">
          <button
            class="secondary"
            type="button"
            :disabled="
              controlsLocked ||
              accountPending ||
              !!pairingValidation ||
              accountState === 'pairing' ||
              accountState === 'waiting'
            "
            @click="startPairing"
          >
            {{
              accountState === 'pairing'
                ? '認証ページを開いています…'
                : accountState === "waiting"
                ? "連携を確認中…"
                : accountState === "expired" || accountState === "error"
                  ? "もう一度連携"
                  : "アカウントを連携"
            }}
          </button>
          <button
            v-if="accountState === 'waiting'"
            class="secondary"
            type="button"
            :disabled="controlsLocked || accountPending"
            @click="cancelPairing"
          >
            連携を中止
          </button>
        </div>
      </template>
      <div v-if="snapshot.account.userName" class="account-actions">
        <button
          class="secondary danger"
          type="button"
          :disabled="controlsLocked || accountPending"
          @click="logout"
        >
          ログアウト
        </button>
      </div>
      <p
        v-if="accountError || pairingValidation || accountState === 'expired'"
        class="field-error"
        role="alert"
      >
        {{ accountError || pairingValidation || '連携の有効期限が切れました。もう一度連携してください。' }}
      </p>
    </section>
  </section>
</template>
