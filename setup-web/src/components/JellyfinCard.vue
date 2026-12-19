<script setup lang="ts">
import type { useConnectionSetup } from "../useConnectionSetup";
const props = defineProps<{ vm: ReturnType<typeof useConnectionSetup> }>();
const { snapshot, controlsLocked, discoveryPending, discoveryType, discoveryError, discoveryResults, searchServers, chooseServer, jellyfinAuthPending, onJellyfinUrlInput, validJellyfin, jellyfinLoggedIn, logoutJellyfin, isValidJellyfinUrl, jellyfinQuickCode, cancelJellyfinQuick, startJellyfinQuick, jellyfinLoginUsername, jellyfinLoginPassword, jellyfinAuthError, loginJellyfin } = props.vm;
</script>

<template>
          <article class="source-card expanded">
            <div class="source-fields">
              <button type="button" :disabled="controlsLocked || discoveryPending" @click="searchServers('JELLYFIN')">{{ discoveryPending && discoveryType === 'JELLYFIN' ? '検索中…' : 'サーバーを検索' }}</button>
              <template v-if="discoveryType === 'JELLYFIN'">
                <p v-if="discoveryError" class="field-error">{{ discoveryError }}</p>
                <p v-else-if="discoveryResults?.length === 0">見つかりませんでした。手動で入力できます。</p>
                <button v-for="server in discoveryResults" :key="server.address" type="button" @click="chooseServer(server)">{{ server.name }} ({{ server.address }})</button>
              </template>
              <label>
                サーバー URL
                <input
                  v-model="snapshot.jellyfin.url"
                  :disabled="controlsLocked || jellyfinAuthPending"
                  inputmode="url"
                  placeholder="例: http://192.168.1.10:8096"
                  @input="onJellyfinUrlInput"
                />
              </label>
              <p class="field-error field-feedback">
                {{
                  !validJellyfin(snapshot.jellyfin)
                    ? "サーバー URL を正しく入力してください（例: http://192.168.1.10:8096）。"
                    : ""
                }}
              </p>
              <section class="account-box">
                <h3>Jellyfin アカウント</h3>
                <template v-if="jellyfinLoggedIn">
                  <p>
                    ログイン中: {{ snapshot.jellyfin.username || "接続済み" }}
                  </p>
                  <button
                    class="secondary danger"
                    type="button"
                    :disabled="controlsLocked || jellyfinAuthPending"
                    @click="logoutJellyfin"
                  >
                    {{ jellyfinAuthPending ? "ログアウト中…" : "ログアウト" }}
                  </button>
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
                  <button class="secondary" type="button" :disabled="controlsLocked || (jellyfinAuthPending && !jellyfinQuickCode)" @click="jellyfinQuickCode ? cancelJellyfinQuick() : startJellyfinQuick()">
                    {{ jellyfinQuickCode ? 'Quick Connect をキャンセル' : 'Quick Connect でログイン' }}
                  </button>
                  <p v-if="jellyfinQuickCode">ログイン済みの Jellyfin で Quick Connect を開き、コード <strong>{{ jellyfinQuickCode }}</strong> を入力してください。</p>
                  <label>
                    ユーザー名
                    <input
                      v-model="jellyfinLoginUsername"
                      :disabled="controlsLocked || jellyfinAuthPending"
                      autocomplete="username"
                      placeholder="ユーザー名"
                      @input="jellyfinAuthError = ''"
                    />
                  </label>
                  <label>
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
                </template>
                <p class="field-error account-feedback" role="alert">
                  {{ jellyfinAuthError }}
                </p>
              </section>
            </div>
          </article>
</template>
