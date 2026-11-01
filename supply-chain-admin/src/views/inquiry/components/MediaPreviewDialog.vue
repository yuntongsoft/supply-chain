<template>
  <!-- 商品图片/视频预览：图片走马灯 + 索引指示，视频单条播放 -->
  <el-dialog
    :model-value="modelValue"
    :title="mediaType === 'image' ? '图片预览' : '视频预览'"
    width="900px"
    :close-on-click-modal="false"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <div class="media-preview-container">
      <template v-if="mediaList.length > 0">
        <template v-if="mediaType === 'image'">
          <el-carousel
            ref="carouselRef"
            height="550px"
            :initial-index="currentMediaIndex"
            trigger="click"
            indicator-position="none"
            @change="onCarouselChange"
          >
            <el-carousel-item v-for="(url, index) in mediaList" :key="index">
              <div class="carousel-image-wrapper">
                <img :src="url" class="preview-image" alt="图片预览" />
              </div>
            </el-carousel-item>
          </el-carousel>

          <div v-if="mediaList.length > 1" class="image-indicator">
            <span class="index-info">{{ currentMediaIndex + 1 }} / {{ mediaList.length }}</span>
            <div class="indicator-dots">
              <span
                v-for="(_, index) in mediaList"
                :key="index"
                :class="['dot', { active: index === currentMediaIndex }]"
                @click="currentMediaIndex = index"
              ></span>
            </div>
          </div>

          <div v-if="mediaList.length > 1" class="carousel-controls">
            <el-button type="primary" icon="ArrowLeft" circle @click="prevImage" />
            <el-button type="primary" icon="ArrowRight" circle @click="nextImage" />
          </div>
        </template>

        <template v-else>
          <video :src="mediaList[currentMediaIndex]" controls class="preview-video" />
          <div v-if="mediaList.length > 1" class="image-indicator">
            <span class="index-info">{{ currentMediaIndex + 1 }} / {{ mediaList.length }}</span>
          </div>
        </template>
      </template>
      <p v-else class="no-media">暂无媒体文件</p>
    </div>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'

const props = defineProps<{
  modelValue: boolean
  mediaType: 'image' | 'video'
  /** 已解析好的媒体 URL 列表（父组件通过 fileApi 换取） */
  mediaList: string[]
}>()

defineEmits<{ 'update:modelValue': [value: boolean] }>()

const currentMediaIndex = ref(0)
const carouselRef = ref()

// 每次打开都从第一张开始
watch(
  () => props.modelValue,
  (val) => {
    if (val) currentMediaIndex.value = 0
  }
)

const onCarouselChange = (index: number) => {
  currentMediaIndex.value = index
}

const prevImage = () => {
  currentMediaIndex.value =
    currentMediaIndex.value > 0 ? currentMediaIndex.value - 1 : props.mediaList.length - 1
}

const nextImage = () => {
  currentMediaIndex.value =
    currentMediaIndex.value < props.mediaList.length - 1 ? currentMediaIndex.value + 1 : 0
}
</script>

<style scoped lang="scss">
.media-preview-container {
  display: flex;
  flex-direction: column;
  align-items: center;
  position: relative;
  width: 100%;
}

.no-media {
  color: #8a94a6;
  text-align: center;
  padding: 40px;
}

.carousel-image-wrapper {
  display: flex;
  justify-content: center;
  align-items: center;
  width: 100%;
  height: 550px;
  background-color: #f4f5f7;
}

.preview-image {
  max-width: 100%;
  max-height: 550px;
  width: auto;
  height: auto;
  object-fit: contain;
}

.preview-video {
  max-width: 100%;
  max-height: 550px;
  object-fit: contain;
}

.image-indicator {
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 16px;
  margin-top: 16px;
  padding: 8px 0;
}

.index-info {
  font-size: 13px;
  color: #5c6679;
  font-weight: 500;
}

.indicator-dots {
  display: flex;
  gap: 8px;
}

.dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background-color: #d9d9d9;
  cursor: pointer;
  transition: all 0.3s ease;

  &:hover {
    background-color: #006be6;
  }

  &.active {
    background-color: #006be6;
    transform: scale(1.2);
  }
}

.carousel-controls {
  display: flex;
  justify-content: center;
  gap: 16px;
  margin-top: 16px;
}

.carousel-controls .el-button {
  width: 40px;
  height: 40px;
}

:deep(.el-carousel__item) {
  background: transparent;
}

:deep(.el-carousel) {
  width: 100%;
}

:deep(.el-carousel__container) {
  width: 100% !important;
}

:deep(.el-carousel__indicator-button) {
  display: none;
}
</style>
