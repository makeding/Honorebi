<script setup lang="ts">
import type { useConnectionSetup } from "../useConnectionSetup";
import HeaderProfiles from "./HeaderProfiles.vue";
const props = defineProps<{ vm: ReturnType<typeof useConnectionSetup>; page: 'access' | 'main' | 'live' }>();
const { snapshot, controlsLocked, mainPrompt, mainSystem, configuredSources, canChooseMain } = props.vm;
</script>

<template>
  <HeaderProfiles v-if="page === 'access'" :settings="snapshot.headerProfiles" :disabled="controlsLocked" />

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
