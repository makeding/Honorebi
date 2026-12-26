<script setup lang="ts">
import type { useConnectionSetup } from "../useConnectionSetup";
const props = defineProps<{ vm: ReturnType<typeof useConnectionSetup> }>();
const { snapshot, controlsLocked, addSmb, addSmbButton, requestRemove, clearSmbTest, canTestSmbServer, smbTestState, testSmb, clearSmbPassword, validSmbServer } = props.vm;
</script>

<template>
  <section class="detail-section">
    <div class="block-title">
      <p>
        録画ファイルを参照する NAS や共有フォルダを追加できます。アドレスは「IP」または「IP/共有フォルダ」の形式で入力します。
      </p>
      <button
        ref="addSmbButton"
        class="secondary"
        type="button"
        :disabled="controlsLocked"
        @click="addSmb"
      >
        追加
      </button>
    </div>

    <div v-if="snapshot.smbServers.length > 0" class="smb-list">
      <div
        v-for="server in snapshot.smbServers"
        :key="server.id"
        class="smb-card"
      >
        <div class="smb-card-header">
          <div class="smb-card-title">
            <strong>{{ server.name.trim() || "新しい SMB サーバー" }}</strong>
            <small>{{
              server.ip.trim()
                ? `${server.ip.trim()}:${server.port || "445"}`
                : "アドレス未入力"
            }}</small>
          </div>
          <button
            class="secondary danger smb-remove-btn"
            type="button"
            :disabled="controlsLocked"
            @click="requestRemove(server, $event)"
          >
            削除
          </button>
        </div>

        <div class="field-grid">
          <label class="field-label">
            名前
            <input
              v-model="server.name"
              :disabled="controlsLocked"
              placeholder="例: 自宅 NAS"
            />
          </label>
          <label class="field-label">
            ポート
            <input
              v-model="server.port"
              :disabled="controlsLocked"
              inputmode="numeric"
              placeholder="445"
              @input="clearSmbTest(server.id)"
            />
          </label>
          <label class="field-label field-wide">
            アドレス（IP / 共有フォルダ）
            <input
              v-model="server.ip"
              :disabled="controlsLocked"
              inputmode="url"
              placeholder="例: 192.168.1.50/Recorded"
              @input="clearSmbTest(server.id)"
            />
          </label>
          <label class="field-label">
            ユーザー名
            <input
              v-model="server.user"
              :disabled="controlsLocked"
              autocomplete="username"
              placeholder="ゲスト接続の場合は空欄"
              @input="clearSmbTest(server.id)"
            />
          </label>
          <label class="field-label">
            パスワード
            <input
              v-model="server.password"
              :disabled="controlsLocked"
              type="password"
              :placeholder="
                server.passwordConfigured
                  ? '設定済み（変更する場合のみ入力）'
                  : 'ゲスト接続の場合は空欄'
              "
              autocomplete="new-password"
              @input="clearSmbTest(server.id)"
            />
          </label>
        </div>

        <label class="smb-share-toggle">
          <input
            type="checkbox"
            :checked="server.isShared !== false"
            :disabled="controlsLocked"
            @change="
              server.isShared = ($event.target as HTMLInputElement).checked
            "
          />
          <span>他のプロフィールと共有する</span>
        </label>

        <div class="smb-actions">
          <button
            class="secondary"
            type="button"
            :disabled="
              controlsLocked ||
              !canTestSmbServer(server) ||
              smbTestState(server.id).status === 'testing'
            "
            @click="testSmb(server)"
          >
            {{
              smbTestState(server.id).status === "testing"
                ? "接続テスト中…"
                : "接続テスト"
            }}
          </button>
          <button
            v-if="server.passwordConfigured && server.password === null"
            class="secondary"
            type="button"
            :disabled="controlsLocked"
            @click="clearSmbPassword(server)"
          >
            パスワードを消去
          </button>
        </div>

        <div
          v-if="!validSmbServer(server) || smbTestState(server.id).status !== 'idle'"
          class="smb-feedback"
          aria-live="polite"
        >
          <p v-if="!validSmbServer(server)" class="field-error">
            名前、アドレス（空白不可）、ポート番号を確認してください。
          </p>
          <p
            v-else-if="smbTestState(server.id).status === 'testing'"
            class="smb-test-pending"
            role="status"
          >
            <span class="spinner spinner-sm" />
            {{ smbTestState(server.id).message }}
          </p>
          <p
            v-else-if="smbTestState(server.id).status === 'success'"
            class="success"
            role="status"
          >
            {{ smbTestState(server.id).message }}
          </p>
          <p
            v-else-if="smbTestState(server.id).status === 'failure'"
            class="save-error"
            role="alert"
          >
            {{ smbTestState(server.id).message }}
          </p>
        </div>
      </div>
    </div>

    <p v-else class="empty-note">SMB サーバーは未登録です。</p>
  </section>
</template>

<style scoped>
.smb-share-toggle {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 0.9rem;
  color: var(--text-secondary);
  cursor: pointer;
  user-select: none;
  width: fit-content;
}

.smb-share-toggle:has(input:disabled) {
  opacity: 0.55;
  cursor: not-allowed;
}
</style>
