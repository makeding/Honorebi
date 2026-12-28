<script setup lang="ts">
import { computed, onMounted, ref } from "vue";
import type { useConnectionSetup } from "../useConnectionSetup";

interface SetupProfile {
  id: string;
  name: string;
  isOwner: boolean;
  hasPin: boolean;
  presetColorId: string;
  presetIconId: string;
  avatarSource: string;
  honomiUserName: string | null;
  honomiUseSharedServer: boolean;
  honomiCustomIp: string;
  honomiCustomPort: string;
  jellyfinUserName: string | null;
  jellyfinUseSharedServer: boolean;
  jellyfinCustomUrl: string;
}

interface SetupProfilesSnapshot {
  profiles: SetupProfile[];
  activeProfileId: string;
  isGuestActive: boolean;
  startupBehavior: "ASK_WHEN_MULTIPLE" | "AUTO_ENTER_LAST";
  allowAddProfileOnPicker: boolean;
  allowGuestMode: boolean;
  maxProfiles: number;
}

const PRESET_COLORS = [
  { id: "indigo", label: "インディゴ" },
  { id: "rose", label: "ローズ" },
  { id: "amber", label: "アンバー" },
  { id: "emerald", label: "エメラルド" },
  { id: "sky", label: "スカイ" },
  { id: "violet", label: "バイオレット" },
  { id: "slate", label: "スレート" },
];

const PRESET_ICONS = [
  { id: "initial", label: "頭文字" },
  { id: "tv", label: "テレビ" },
  { id: "film", label: "映画" },
  { id: "music", label: "音楽" },
  { id: "star", label: "スター" },
  { id: "cat", label: "ペット" },
  { id: "leaf", label: "リーフ" },
  { id: "coffee", label: "カフェ" },
];

const props = defineProps<{ vm: ReturnType<typeof useConnectionSetup> }>();
const { request, controlsLocked, load: reloadConnections } = props.vm;

const loading = ref(true);
const busy = ref(false);
const message = ref("");
const errorMessage = ref("");
const data = ref<SetupProfilesSnapshot | null>(null);

const showCreateForm = ref(false);
const newName = ref("");
const newColor = ref("indigo");
const newIcon = ref("initial");
const newPin = ref("");

const editingId = ref<string | null>(null);
const editName = ref("");
const editColor = ref("indigo");
const editIcon = ref("initial");
const editPinAction = ref<"keep" | "set" | "clear">("keep");
const editPin = ref("");
const editHonomiShared = ref(true);
const editHonomiIp = ref("");
const editHonomiPort = ref("7000");
const editJellyfinShared = ref(true);
const editJellyfinUrl = ref("");

const deleteConfirmTarget = ref<SetupProfile | null>(null);

const isDisabled = computed(() => controlsLocked.value || busy.value);
const canCreateMore = computed(() => {
  if (!data.value) return false;
  return data.value.profiles.length < data.value.maxProfiles;
});

async function fetchProfiles() {
  loading.value = true;
  errorMessage.value = "";
  try {
    data.value = (await request("/api/profiles", "GET")) as SetupProfilesSnapshot;
  } catch (err) {
    errorMessage.value = err instanceof Error ? err.message : "プロフィール一覧を読み込めませんでした。";
  } finally {
    loading.value = false;
  }
}

async function createProfile() {
  if (!newName.value.trim()) {
    errorMessage.value = "プロフィール名を入力してください。";
    return;
  }
  busy.value = true;
  errorMessage.value = "";
  message.value = "";
  try {
    data.value = (await request("/api/profiles", "POST", {
      name: newName.value.trim(),
      presetColorId: newColor.value,
      presetIconId: newIcon.value,
      rawPin: newPin.value.trim() || null,
    })) as SetupProfilesSnapshot;
    newName.value = "";
    newPin.value = "";
    showCreateForm.value = false;
    message.value = "プロフィールを追加しました。";
  } catch (err) {
    errorMessage.value = err instanceof Error ? err.message : "プロフィールを作成できませんでした。";
  } finally {
    busy.value = false;
  }
}

function startEdit(profile: SetupProfile) {
  editingId.value = profile.id;
  editName.value = profile.name;
  editColor.value = profile.presetColorId || "indigo";
  editIcon.value = profile.presetIconId || "initial";
  editPinAction.value = "keep";
  editPin.value = "";
  editHonomiShared.value = profile.honomiUseSharedServer;
  editHonomiIp.value = profile.honomiCustomIp || "";
  editHonomiPort.value = profile.honomiCustomPort || "7000";
  editJellyfinShared.value = profile.jellyfinUseSharedServer;
  editJellyfinUrl.value = profile.jellyfinCustomUrl || "";
  errorMessage.value = "";
  message.value = "";
}

async function saveEdit(profileId: string) {
  busy.value = true;
  errorMessage.value = "";
  message.value = "";
  try {
    data.value = (await request(`/api/profiles/${encodeURIComponent(profileId)}/update`, "POST", {
      name: editName.value.trim(),
      presetColorId: editColor.value,
      presetIconId: editIcon.value,
      pinAction: editPinAction.value,
      rawPin: editPinAction.value === "set" ? editPin.value.trim() : null,
      honomiUseSharedServer: editHonomiShared.value,
      honomiCustomIp: editHonomiIp.value.trim(),
      honomiCustomPort: editHonomiPort.value.trim() || "7000",
      jellyfinUseSharedServer: editJellyfinShared.value,
      jellyfinCustomUrl: editJellyfinUrl.value.trim(),
    })) as SetupProfilesSnapshot;
    editingId.value = null;
    message.value = "プロフィールを更新しました。";
  } catch (err) {
    errorMessage.value = err instanceof Error ? err.message : "プロフィールを更新できませんでした。";
  } finally {
    busy.value = false;
  }
}

async function activateProfile(profile: SetupProfile) {
  busy.value = true;
  errorMessage.value = "";
  message.value = "";
  try {
    data.value = (await request(`/api/profiles/${encodeURIComponent(profile.id)}/activate`, "POST")) as SetupProfilesSnapshot;
    message.value = `「${profile.name}」に切り替えました。`;
    void reloadConnections();
  } catch (err) {
    errorMessage.value = err instanceof Error ? err.message : "プロフィールを切り替えられませんでした。";
  } finally {
    busy.value = false;
  }
}

async function activateGuest() {
  busy.value = true;
  errorMessage.value = "";
  message.value = "";
  try {
    data.value = (await request("/api/profiles/guest", "POST")) as SetupProfilesSnapshot;
    message.value = "ゲストモードに切り替えました。";
  } catch (err) {
    errorMessage.value = err instanceof Error ? err.message : "ゲストモードへ切り替えられませんでした。";
  } finally {
    busy.value = false;
  }
}

async function confirmDeleteProfile() {
  const target = deleteConfirmTarget.value;
  if (!target) return;
  busy.value = true;
  errorMessage.value = "";
  message.value = "";
  try {
    data.value = (await request(`/api/profiles/${encodeURIComponent(target.id)}/delete`, "POST")) as SetupProfilesSnapshot;
    if (editingId.value === target.id) editingId.value = null;
    deleteConfirmTarget.value = null;
    message.value = `「${target.name}」を削除しました。`;
  } catch (err) {
    errorMessage.value = err instanceof Error ? err.message : "プロフィールを削除できませんでした。";
  } finally {
    busy.value = false;
  }
}

async function setStartupBehavior(behavior: "ASK_WHEN_MULTIPLE" | "AUTO_ENTER_LAST") {
  busy.value = true;
  errorMessage.value = "";
  message.value = "";
  try {
    data.value = (await request("/api/profiles/startup-behavior", "POST", {
      startupBehavior: behavior,
    })) as SetupProfilesSnapshot;
    message.value = "起動時のプロフィール選択設定を更新しました。";
  } catch (err) {
    errorMessage.value = err instanceof Error ? err.message : "設定を更新できませんでした。";
  } finally {
    busy.value = false;
  }
}

async function updatePickerOptions(patch: { allowAddProfileOnPicker?: boolean; allowGuestMode?: boolean }) {
  busy.value = true;
  errorMessage.value = "";
  message.value = "";
  try {
    data.value = (await request("/api/profiles/picker-options", "POST", patch)) as SetupProfilesSnapshot;
    message.value = "選択画面の表示設定を更新しました。";
  } catch (err) {
    errorMessage.value = err instanceof Error ? err.message : "設定を更新できませんでした。";
  } finally {
    busy.value = false;
  }
}

onMounted(fetchProfiles);
</script>

<template>
  <section class="detail-section">
    <div v-if="loading" class="state-slot">
      <span class="spinner" /> プロフィールを読み込んでいます…
    </div>
    <template v-else-if="data">
      <div class="block-title">
        <p>
          テレビで利用するプロフィールを作成・編集・切り替えできます（最大 {{ data.maxProfiles }} 件）。
        </p>
        <div class="inline-actions">
          <button
            v-if="data.allowGuestMode || data.isGuestActive"
            class="secondary"
            type="button"
            :disabled="isDisabled || data.isGuestActive"
            @click="activateGuest"
          >
            {{ data.isGuestActive ? "ゲスト利用中" : "ゲストモード" }}
          </button>
          <button
            class="secondary"
            type="button"
            :disabled="isDisabled || !canCreateMore"
            @click="showCreateForm = !showCreateForm"
          >
            {{ showCreateForm ? "閉じる" : "追加" }}
          </button>
        </div>
      </div>

      <div v-if="errorMessage || message" class="feedback-slot" aria-live="polite">
        <p v-if="errorMessage" class="save-error" role="alert">{{ errorMessage }}</p>
        <p v-else-if="message" class="success" role="status">{{ message }}</p>
      </div>

      <div v-if="showCreateForm" class="smb-card">
        <div class="smb-card-header">
          <strong>新しいプロフィール</strong>
        </div>
        <div class="field-grid">
          <label class="field-label field-wide">
            名前
            <input v-model="newName" :disabled="isDisabled" placeholder="例: 家族用" />
          </label>
          <label class="field-label">
            カラー
            <select v-model="newColor" :disabled="isDisabled">
              <option v-for="c in PRESET_COLORS" :key="c.id" :value="c.id">{{ c.label }}</option>
            </select>
          </label>
          <label class="field-label">
            アイコン
            <select v-model="newIcon" :disabled="isDisabled">
              <option v-for="ic in PRESET_ICONS" :key="ic.id" :value="ic.id">{{ ic.label }}</option>
            </select>
          </label>
          <label class="field-label field-wide">
            4桁 PIN（任意）
            <input
              v-model="newPin"
              :disabled="isDisabled"
              inputmode="numeric"
              maxlength="4"
              type="password"
              placeholder="設定しない場合は空欄"
            />
          </label>
        </div>
        <div class="smb-actions">
          <button class="secondary" type="button" :disabled="isDisabled" @click="showCreateForm = false">
            キャンセル
          </button>
          <button class="save" type="button" :disabled="isDisabled || !newName.trim()" @click="createProfile">
            作成する
          </button>
        </div>
      </div>

      <div class="smb-list">
        <div v-for="profile in data.profiles" :key="profile.id" class="smb-card">
          <div class="smb-card-header">
            <div class="smb-card-title">
              <strong>
                {{ profile.name }}
                <span v-if="profile.isOwner" class="profile-pill">オーナー</span>
                <span v-if="!data.isGuestActive && data.activeProfileId === profile.id" class="profile-pill profile-pill-active">利用中</span>
                <span v-if="profile.hasPin" class="profile-pill">PIN</span>
              </strong>
              <small>
                HonomiTV: {{ profile.honomiUserName || "未連携" }} ({{ profile.honomiUseSharedServer ? "共有" : "専用" }})
                · Jellyfin: {{ profile.jellyfinUserName || "未連携" }} ({{ profile.jellyfinUseSharedServer ? "共有" : "専用" }})
              </small>
            </div>
            <div class="inline-actions">
              <button
                v-if="data.isGuestActive || data.activeProfileId !== profile.id"
                class="secondary"
                type="button"
                :disabled="isDisabled"
                @click="activateProfile(profile)"
              >
                切替
              </button>
              <button
                class="secondary"
                type="button"
                :disabled="isDisabled"
                @click="editingId === profile.id ? (editingId = null) : startEdit(profile)"
              >
                {{ editingId === profile.id ? "閉じる" : "編集" }}
              </button>
              <button
                v-if="!profile.isOwner"
                class="secondary danger"
                type="button"
                :disabled="isDisabled"
                @click="deleteConfirmTarget = profile"
              >
                削除
              </button>
            </div>
          </div>

          <div v-if="editingId === profile.id" class="profile-edit-panel">
            <div class="field-grid">
              <label class="field-label field-wide">
                名前
                <input v-model="editName" :disabled="isDisabled" />
              </label>
              <label class="field-label">
                カラー
                <select v-model="editColor" :disabled="isDisabled">
                  <option v-for="c in PRESET_COLORS" :key="c.id" :value="c.id">{{ c.label }}</option>
                </select>
              </label>
              <label class="field-label">
                アイコン
                <select v-model="editIcon" :disabled="isDisabled">
                  <option v-for="ic in PRESET_ICONS" :key="ic.id" :value="ic.id">{{ ic.label }}</option>
                </select>
              </label>
              <label class="field-label">
                PIN 操作
                <select v-model="editPinAction" :disabled="isDisabled">
                  <option value="keep">変更しない</option>
                  <option value="set">4桁 PIN を設定 / 変更</option>
                  <option v-if="profile.hasPin" value="clear">PIN を解除</option>
                </select>
              </label>
              <label v-if="editPinAction === 'set'" class="field-label">
                新しい 4桁 PIN
                <input v-model="editPin" :disabled="isDisabled" inputmode="numeric" maxlength="4" type="password" />
              </label>
            </div>

            <label class="smb-share-toggle">
              <input v-model="editHonomiShared" type="checkbox" :disabled="isDisabled" />
              <span>HonomiTV は共有サーバーを使用</span>
            </label>
            <div v-if="!editHonomiShared" class="field-grid">
              <label class="field-label">
                専用 HonomiTV ホスト
                <input v-model="editHonomiIp" :disabled="isDisabled" placeholder="192.168.1.10" />
              </label>
              <label class="field-label">
                ポート
                <input v-model="editHonomiPort" :disabled="isDisabled" inputmode="numeric" placeholder="7000" />
              </label>
            </div>

            <label class="smb-share-toggle">
              <input v-model="editJellyfinShared" type="checkbox" :disabled="isDisabled" />
              <span>Jellyfin は共有サーバーを使用</span>
            </label>
            <div v-if="!editJellyfinShared" class="field-grid">
              <label class="field-label field-wide">
                専用 Jellyfin URL
                <input v-model="editJellyfinUrl" :disabled="isDisabled" placeholder="http://192.168.1.20:8096" />
              </label>
            </div>

            <div class="smb-actions">
              <button class="secondary" type="button" :disabled="isDisabled" @click="editingId = null">
                キャンセル
              </button>
              <button class="save" type="button" :disabled="isDisabled || !editName.trim()" @click="saveEdit(profile.id)">
                保存
              </button>
            </div>
          </div>
        </div>
      </div>

      <div class="smb-card">
        <div class="smb-card-header">
          <strong>起動時のプロフィール選択</strong>
        </div>
        <div class="radio-list">
          <label class="radio-option">
            <input
              type="radio"
              name="startup-behavior"
              :checked="data.startupBehavior === 'ASK_WHEN_MULTIPLE'"
              :disabled="isDisabled"
              @change="setStartupBehavior('ASK_WHEN_MULTIPLE')"
            />
            <span>複数ある場合は毎回確認</span>
          </label>
          <label class="radio-option">
            <input
              type="radio"
              name="startup-behavior"
              :checked="data.startupBehavior === 'AUTO_ENTER_LAST'"
              :disabled="isDisabled"
              @change="setStartupBehavior('AUTO_ENTER_LAST')"
            />
            <span>前回のプロフィールへ自動ログイン</span>
          </label>
        </div>
        <label class="smb-share-toggle">
          <input
            type="checkbox"
            :checked="data.allowAddProfileOnPicker"
            :disabled="isDisabled"
            @change="updatePickerOptions({ allowAddProfileOnPicker: ($event.target as HTMLInputElement).checked })"
          />
          <span>選択画面でプロフィール追加を表示</span>
        </label>
        <label class="smb-share-toggle">
          <input
            type="checkbox"
            :checked="data.allowGuestMode"
            :disabled="isDisabled"
            @change="updatePickerOptions({ allowGuestMode: ($event.target as HTMLInputElement).checked })"
          />
          <span>ゲストモードを許可</span>
        </label>
      </div>

      <div v-if="deleteConfirmTarget" class="modal-backdrop">
        <section class="confirm-dialog" role="dialog" aria-modal="true">
          <h2>プロフィールを削除しますか？</h2>
          <p>「{{ deleteConfirmTarget.name }}」を削除すると、このプロフィール専用の SMB 設定や視聴履歴も消去されます。</p>
          <div>
            <button class="secondary" type="button" :disabled="isDisabled" @click="deleteConfirmTarget = null">
              キャンセル
            </button>
            <button class="secondary danger" type="button" :disabled="isDisabled" @click="confirmDeleteProfile">
              削除する
            </button>
          </div>
        </section>
      </div>
    </template>
    <div v-else class="state-slot failure">
      <strong>プロフィールを読み込めませんでした</strong>
      <span>{{ errorMessage }}</span>
      <button class="secondary" type="button" @click="fetchProfiles">再試行</button>
    </div>
  </section>
</template>
