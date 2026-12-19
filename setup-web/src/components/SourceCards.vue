<script setup lang="ts">
import type { useConnectionSetup } from "../useConnectionSetup";
import type { SourceId } from "../connection";
const props = defineProps<{ vm: ReturnType<typeof useConnectionSetup>; sourceId: SourceId }>();
const { snapshot, controlsLocked, discoveryPending, discoveryType, discoveryError, discoveryResults, searchServers, chooseServer, connectionPlaceholder, validSource, accountPending, accountState, accountError, pairingValidation, verificationUrl, userCode, startPairing, cancelPairing, logout } = props.vm;
</script>

<template>
          <article
            v-for="source in snapshot.sources.filter((item) => item.id === sourceId)"
            :key="source.id"
            class="source-card expanded"
          >
            <div class="source-fields">
              <template v-if="source.id === 'KONOMITV'">
                <button type="button" :disabled="controlsLocked || discoveryPending" @click="searchServers('HONOMITV')">{{ discoveryPending && discoveryType === 'HONOMITV' ? '検索中…' : 'サーバーを検索' }}</button>
                <template v-if="discoveryType === 'HONOMITV'">
                  <p v-if="discoveryError" class="field-error">{{ discoveryError }}</p>
                  <p v-else-if="discoveryResults?.length === 0">見つかりませんでした。手動で入力できます。</p>
                  <button v-for="server in discoveryResults" :key="server.address" type="button" @click="chooseServer(server)">{{ server.name }} ({{ server.address }}:{{ server.port }})</button>
                </template>
              </template>
              <label
                >サーバーのアドレス<input
                  v-model="source.host"
                  :disabled="controlsLocked"
                  inputmode="url"
                  :placeholder="source.id === 'KONOMITV' ? connectionPlaceholder : source.id === 'EDCB' ? '192.168.1.10' : 'http://192.168.1.10'" /></label
              ><label
                >ポート番号<input
                  v-model="source.port"
                  :disabled="controlsLocked"
                  inputmode="numeric" /></label
              ><label v-if="source.id === 'EDCB'"
                >EDCB HTTP ポート<input
                  v-model="source.httpPort"
                  :disabled="controlsLocked"
                  inputmode="numeric" /></label
              ><label v-if="source.id === 'EDCB'"
                >録画番組の再生方法<select
                  v-model="snapshot.edcbRecordPlayMethod"
                  :disabled="controlsLocked"
                >
                  <option value="DIRECT">直接再生</option>
                  <option value="API">API 経由</option>
                </select></label
              >
              <p class="field-error field-feedback">{{ !validSource(source) ? "アドレスとポート番号を確認してください。" : "" }}</p>
              <section v-if="source.id === 'KONOMITV'" class="account-box">
                <h3>HonomiTV アカウント</h3>
                <p v-if="snapshot.account.userName">
                  ログイン中: {{ snapshot.account.userName }}
                </p>
                <template v-else
                  ><p>
                    HonomiTV を連携すると、アカウントの視聴情報を利用できます。
                  </p>
                  <a
                    v-if="verificationUrl"
                    :href="verificationUrl"
                    target="_blank"
                    rel="noopener"
                    >認証ページを開く</a
                  ><code v-if="userCode">{{ userCode }}</code
                  ><button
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
                    }}</button
                  ><button
                    v-if="accountState === 'waiting'"
                    class="secondary"
                    type="button"
                    :disabled="controlsLocked || accountPending"
                    @click="cancelPairing"
                  >
                    連携を中止
                  </button></template
                ><button
                  v-if="snapshot.account.userName"
                  class="secondary danger"
                  type="button"
                  :disabled="controlsLocked || accountPending"
                  @click="logout"
                >
                  ログアウト
                </button>
                <p class="field-error account-feedback" role="alert">
                  {{ accountError || pairingValidation || (accountState === 'expired' ? '連携の有効期限が切れました。もう一度連携してください。' : '') }}
                </p>
              </section>
            </div>
          </article>
</template>
