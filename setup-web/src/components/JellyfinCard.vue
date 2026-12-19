<script setup lang="ts">
import type { useConnectionSetup } from "../useConnectionSetup";
const props = defineProps<{ vm: ReturnType<typeof useConnectionSetup> }>();
const { snapshot, controlsLocked, discoveryPending, discoveryType, discoveryError, discoveryResults, searchServers, chooseServer, jellyfinAuthPending, onJellyfinUrlInput, validJellyfin, jellyfinLoggedIn, logoutJellyfin, isValidJellyfinUrl, jellyfinQuickCode, cancelJellyfinQuick, startJellyfinQuick, jellyfinLoginUsername, jellyfinLoginPassword, jellyfinAuthError, loginJellyfin } = props.vm;
</script>

<template>
  <section class="detail-section">
    <div class="discovery-box">
      <div class="discovery-header">
        <div class="discovery-header-text">
          <strong>ネットワーク上のサーバー</strong>
          <small>同じ LAN 内の Jellyfin を自動検索できます。</small>
        </div>
        <button
          class="secondary"
          type="button"
          :disabled="controlsLocked || discoveryPending"
          @click="searchServers('JELLYFIN')"
        >
          <span v-if="discoveryPending && discoveryType === 'JELLYFIN'" class="spinner spinner-sm" aria-hidden="true" />
          {{ discoveryPending && discoveryType === 'JELLYFIN' ? '検索中…' : 'サーバーを検索' }}
        </button>
      </div>
      <template v-if="discoveryType === 'JELLYFIN'">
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
            :disabled="controlsLocked || jellyfinAuthPending"
            @click="chooseServer(server)"
          >
            <span class="discovery-item-text">
              <strong>{{ server.name }}</strong>
              <small>{{ server.address }}</small>
            </span>
            <span class="discovery-item-action">選択</span>
          </button>
        </div>
      </template>
    </div>

    <div class="field-grid">
      <label class="field-label field-wide">
        サーバー URL
        <input
          v-model="snapshot.jellyfin.url"
          :disabled="controlsLocked || jellyfinAuthPending"
          inputmode="url"
          placeholder="例: http://192.168.1.10:8096"
          @input="onJellyfinUrlInput"
        />
      </label>
      <p v-if="!validJellyfin(snapshot.jellyfin)" class="field-error field-wide" role="alert">
        サーバー URL を正しく入力してください（例: http://192.168.1.10:8096）。
      </p>
    </div>

    <section class="account-box">
      <div class="account-header">
        <h3>Jellyfin アカウント</h3>
        <span class="status-badge" :class="{ connected: jellyfinLoggedIn }">
          {{ jellyfinLoggedIn ? "ログイン中" : "未ログイン" }}
        </span>
      </div>
      <template v-if="jellyfinLoggedIn">
        <p>ログイン中: {{ snapshot.jellyfin.username || "接続済み" }}</p>
        <div class="account-actions">
          <button
            class="secondary danger"
            type="button"
            :disabled="controlsLocked || jellyfinAuthPending"
            @click="logoutJellyfin"
          >
            {{ jellyfinAuthPending ? "ログアウト中…" : "ログアウト" }}
          </button>
        </div>
      </template>
      <template
        v-else-if="
          snapshot.jellyfin.url.trim() === '' ||
          !isValidJellyfinUrl(snapshot.jellyfin.url)
        "
      >
        <p>先に上のサーバー URL を入力してください。</p>
      </template>
      <template v-else>
        <div class="account-actions">
          <button
            class="secondary"
            type="button"
            :disabled="controlsLocked || (jellyfinAuthPending && !jellyfinQuickCode)"
            @click="jellyfinQuickCode ? cancelJellyfinQuick() : startJellyfinQuick()"
          >
            {{ jellyfinQuickCode ? 'Quick Connect をキャンセル' : 'Quick Connect でログイン' }}
          </button>
        </div>
        <p v-if="jellyfinQuickCode">
          ログイン済みの Jellyfin で Quick Connect を開き、コード <strong class="quick-code">{{ jellyfinQuickCode }}</strong> を入力してください。
        </p>
        <div class="account-divider">またはユーザー名でログイン</div>
        <div class="field-grid">
          <label class="field-label field-wide">
            ユーザー名
            <input
              v-model="jellyfinLoginUsername"
              :disabled="controlsLocked || jellyfinAuthPending"
              autocomplete="username"
              placeholder="ユーザー名"
              @input="jellyfinAuthError = ''"
            />
          </label>
          <label class="field-label field-wide">
            パスワード（未設定の場合は空欄可）
            <input
              v-model="jellyfinLoginPassword"
              :disabled="controlsLocked || jellyfinAuthPending"
              type="password"
              autocomplete="current-password"
              placeholder="パスワード"
              @input="jellyfinAuthError = ''"
            />
          </label>
        </div>
        <div class="account-actions">
          <button
            class="secondary"
            type="button"
            :disabled="
              controlsLocked ||
              jellyfinAuthPending ||
              jellyfinLoginUsername.trim() === ''
            "
            @click="loginJellyfin"
          >
            {{ jellyfinAuthPending ? "ログイン中…" : "ログイン" }}
          </button>
        </div>
      </template>
      <p v-if="jellyfinAuthError" class="field-error" role="alert">
        {{ jellyfinAuthError }}
      </p>
    </section>
  </section>
</template>
