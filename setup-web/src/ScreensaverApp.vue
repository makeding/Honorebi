<script setup lang="ts">
import ScreensaverGallery from "./components/ScreensaverGallery.vue";
import { useScreensaver } from "./useScreensaver";
import honoRebiMark from "../../app/src/main/res/drawable/honorebi_mark.png";
const vm = useScreensaver();
const { state, busy, uploadProgress, statusMessage, errorMessage, expired, confirmTarget, fileInput, confirmDialog, confirmCancelButton, controlsLocked, maxMiB, loadInventory, openFilePicker, handleFileSelection, closeConfirm, handleConfirmKey, executeConfirmDelete } = vm;
</script>

<template>
  <main class="page-shell">
    <header>
      <div class="brand">
        <img :src="honoRebiMark" alt="Komorebi" />
        <span>Komorebi</span>
      </div>
      <h1>スクリーンセーバー画像</h1>
    </header>

    <section class="panel" aria-live="polite">
      <div v-if="state === 'loading'" class="state-slot">
        <div class="spinner" aria-hidden="true"></div>
        <p>テレビの登録画像を読み込んでいます…</p>
      </div>

      <div v-else-if="state === 'failure'" class="state-slot failure" role="alert">
        <strong>ページを開けませんでした</strong>
        <span>{{ errorMessage }}</span>
        <button
          v-if="!expired"
          class="secondary"
          type="button"
          @click="loadInventory"
        >
          再試行
        </button>
      </div>

      <template v-else>
        <div class="section-heading">
          <h2>スマホから画像を追加</h2>
          <p>
            選んだ画像はテレビ本体に保存され、スクリーンセーバーに自動で反映されます（1枚 {{ maxMiB }} MiB 以下）。
          </p>
        </div>

        <input
          ref="fileInput"
          class="visually-hidden"
          type="file"
          accept="image/*"
          multiple
          :disabled="controlsLocked"
          @change="handleFileSelection"
        />

        <button
          class="save"
          type="button"
          :disabled="controlsLocked"
          @click="openFilePicker"
        >
          {{ uploadProgress || "画像を選択して追加" }}
        </button>

        <div class="screensaver-feedback" aria-live="polite">
          <p v-if="errorMessage" class="save-error" role="alert">
            {{ errorMessage }}
          </p>
          <p v-else-if="statusMessage" class="success" role="status">
            {{ statusMessage }}
          </p>
        </div>

        <ScreensaverGallery :vm="vm" />
      </template>
    </section>

    <div v-if="confirmTarget" class="modal-backdrop">
      <section
        ref="confirmDialog"
        class="confirm-dialog"
        role="dialog"
        aria-modal="true"
        @keydown="handleConfirmKey"
      >
        <h2 v-if="confirmTarget.kind === 'single'">
          画像 {{ confirmTarget.displayNumber }} を削除しますか？
        </h2>
        <h2 v-else>登録画像をすべて削除しますか？</h2>
        <p v-if="confirmTarget.kind === 'single'">
          この画像はテレビのスクリーンセーバーから削除されます。
        </p>
        <p v-else>
          登録されている {{ confirmTarget.count }} 枚の画像をすべてテレビから削除します。
        </p>
        <div>
          <button
            ref="confirmCancelButton"
            class="secondary"
            type="button"
            :disabled="busy"
            @click="closeConfirm"
          >
            キャンセル
          </button>
          <button
            class="secondary danger"
            type="button"
            :disabled="busy"
            @click="executeConfirmDelete"
          >
            {{ busy ? "削除中…" : "削除する" }}
          </button>
        </div>
      </section>
    </div>
  </main>
</template>
