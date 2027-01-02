<script setup lang="ts">
import type { HeaderProfile, HeaderProfiles } from "../connection";
import { validHeaderProfiles } from "../connection";

const props = defineProps<{ settings: HeaderProfiles; disabled: boolean }>();
const backends = [
  ["KONOMITV", "KonomiTV"],
  ["MIRAKURUN_ONLY", "Mirakurun"],
  ["EDCB", "EDCB"],
  ["EPGSTATION", "EPGStation"],
  ["JELLYFIN", "Jellyfin"],
] as const;

function addProfile() {
  props.settings.profiles.push({
    id: `${Date.now()}-${Math.random().toString(36).slice(2)}`,
    name: "",
    headers: [],
  });
}

function addCloudflare(profile: HeaderProfile) {
  for (const name of ["CF-Access-Client-Id", "CF-Access-Client-Secret"]) {
    if (!profile.headers.some((header) => header.name.toLowerCase() === name.toLowerCase())) {
      profile.headers.push({ name, value: "", valueConfigured: false });
    }
  }
}

function removeProfile(id: string) {
  props.settings.profiles = props.settings.profiles.filter((profile) => profile.id !== id);
  for (const backend of Object.keys(props.settings.assignments)) {
    if (props.settings.assignments[backend] === id) delete props.settings.assignments[backend];
  }
}

function headerCountLabel(profile: HeaderProfile): string {
  const count = profile.headers.length;
  return count > 0 ? `${count} 件のヘッダー` : "ヘッダー未追加";
}
</script>

<template>
  <section class="detail-section">
    <div class="block-title">
      <p>
        Cloudflare Access などのリバースプロキシ認証用 HTTP リクエストヘッダーをプロファイルとして管理し、必要な接続先だけに割り当てられます。
      </p>
      <button
        class="secondary"
        type="button"
        :disabled="disabled"
        @click="addProfile"
      >
        追加
      </button>
    </div>

    <div v-if="settings.profiles.length > 0" class="smb-list">
      <div
        v-for="profile in settings.profiles"
        :key="profile.id"
        class="smb-card"
      >
        <div class="smb-card-header">
          <div class="smb-card-title">
            <strong>{{ profile.name.trim() || "新しいプロファイル" }}</strong>
            <small>{{ headerCountLabel(profile) }}</small>
          </div>
          <button
            class="secondary danger smb-remove-btn"
            type="button"
            :disabled="disabled"
            @click="removeProfile(profile.id)"
          >
            削除
          </button>
        </div>

        <label class="field-label">
          プロファイル名
          <input
            v-model="profile.name"
            :disabled="disabled"
            placeholder="例: Cloudflare Access"
          />
        </label>

        <div v-if="profile.headers.length > 0" class="header-entry-list">
          <div
            v-for="(header, index) in profile.headers"
            :key="index"
            class="header-entry-row"
          >
            <label class="field-label">
              ヘッダー名
              <input
                v-model="header.name"
                :disabled="disabled"
                autocomplete="off"
                placeholder="例: CF-Access-Client-Id"
              />
            </label>
            <label class="field-label">
              値
              <input
                v-model="header.value"
                :disabled="disabled"
                type="password"
                autocomplete="new-password"
                :placeholder="header.valueConfigured ? '設定済み（変更時のみ入力）' : 'ヘッダー値'"
              />
            </label>
            <button
              class="secondary danger smb-remove-btn header-entry-remove"
              type="button"
              :disabled="disabled"
              @click="profile.headers.splice(index, 1)"
            >
              削除
            </button>
          </div>
        </div>
        <p v-else class="detail-note">まだヘッダーが追加されていません。</p>

        <div class="account-actions">
          <button
            class="secondary"
            type="button"
            :disabled="disabled"
            @click="profile.headers.push({ name: '', value: '', valueConfigured: false })"
          >
            ヘッダーを追加
          </button>
          <button
            class="secondary"
            type="button"
            :disabled="disabled"
            @click="addCloudflare(profile)"
          >
            Cloudflare Access を追加
          </button>
        </div>
      </div>
    </div>

    <p v-else class="empty-note">ヘッダープロファイルは未登録です。</p>

    <p v-if="!validHeaderProfiles(settings)" class="field-error" role="alert">
      プロファイル名とヘッダー名・値を確認してください。同じヘッダー名は重複できません。
    </p>

    <section class="account-box">
      <div class="account-header">
        <h3>接続先に適用</h3>
      </div>
      <div class="field-grid">
        <label v-for="[id, label] in backends" :key="id" class="field-label">
          {{ label }}
          <select
            :value="settings.assignments[id] ?? ''"
            :disabled="disabled"
            @change="
              ($event.target as HTMLSelectElement).value
                ? (settings.assignments[id] = ($event.target as HTMLSelectElement).value)
                : delete settings.assignments[id]
            "
          >
            <option value="">適用しない</option>
            <option
              v-for="profile in settings.profiles"
              :key="profile.id"
              :value="profile.id"
            >
              {{ profile.name.trim() || "名称未入力" }}
            </option>
          </select>
        </label>
      </div>
    </section>
  </section>
</template>
