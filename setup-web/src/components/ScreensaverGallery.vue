<script setup lang="ts">
import type { useScreensaver } from "../useScreensaver";
const props = defineProps<{ vm: ReturnType<typeof useScreensaver> }>();
const { inventory, controlsLocked, imageCount, openConfirm, thumbnailUrls, failedThumbnails, formatBytes } = props.vm;
</script>

<template>
        <section class="settings-block screensaver-gallery-block">
          <div class="block-title">
            <div>
              <h2>登録済みの画像（{{ imageCount }} 枚）</h2>
              <p>テレビのスクリーンセーバーに表示される画像一覧です。</p>
            </div>
            <button
              class="secondary danger"
              type="button"
              :disabled="controlsLocked || imageCount === 0"
              @click="openConfirm({ kind: 'all', count: imageCount }, $event)"
            >
              すべて削除
            </button>
          </div>

          <p v-if="imageCount === 0" class="empty-note">
            まだ画像が登録されていません。上の「画像を選択して追加」から写真を選んでください。
          </p>

          <div v-else class="screensaver-grid">
            <article
              v-for="(item, idx) in inventory.images"
              :key="item.id"
              class="screensaver-card"
            >
              <div class="screensaver-thumb-slot">
                <img
                  v-if="thumbnailUrls[item.id]"
                  :src="thumbnailUrls[item.id]"
                  :alt="`登録画像 ${idx + 1}`"
                  class="screensaver-thumb"
                />
                <div
                  v-else-if="failedThumbnails[item.id]"
                  class="screensaver-thumb-placeholder"
                >
                  プレビューを読み込めません
                </div>
                <div v-else class="screensaver-thumb-placeholder">
                  <div class="spinner" aria-hidden="true"></div>
                </div>
              </div>
              <div class="screensaver-card-footer">
                <div class="screensaver-meta">
                  <strong>画像 {{ idx + 1 }}</strong>
                  <small v-if="item.byteSize !== null">{{ formatBytes(item.byteSize) }}</small>
                </div>
                <button
                  class="secondary danger screensaver-delete-btn"
                  type="button"
                  :disabled="controlsLocked"
                  @click="
                    openConfirm(
                      { kind: 'single', item, displayNumber: idx + 1 },
                      $event,
                    )
                  "
                >
                  削除
                </button>
              </div>
            </article>
          </div>
        </section>
</template>
