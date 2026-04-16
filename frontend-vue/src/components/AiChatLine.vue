<script setup lang="ts">
import { computed } from "vue";
import { markdownToSafeHtml, repairMisdecodedUtf8AsLatin1 } from "../lib/markdown";

const props = withDefaults(
  defineProps<{
    role: "user" | "bot" | "err";
    text: string;
    pending?: boolean;
    /** 流式阶段用纯文本累积，结束后再交 Markdown 渲染 */
    streaming?: boolean;
    loadingText?: string;
  }>(),
  { pending: false, streaming: false, loadingText: "" },
);

const html = computed(() =>
  props.role === "bot" && !props.pending && !props.streaming
    ? markdownToSafeHtml(props.text)
    : "",
);

const streamPlain = computed(() => repairMisdecodedUtf8AsLatin1(props.text));
</script>

<template>
  <div v-if="role === 'user'" class="line user">{{ text }}</div>
  <div v-else-if="role === 'err'" class="line err">{{ text }}</div>
  <div v-else-if="pending" class="line bot pending">
    <span class="dots" aria-hidden="true"><i /><i /><i /></span>
    <span class="pending-txt">{{ loadingText || "…" }}</span>
  </div>
  <div v-else-if="streaming" class="line bot stream-plain">{{ streamPlain }}</div>
  <div v-else class="line bot md-body" v-html="html" />
</template>

<style scoped>
.line {
  margin: 0.5rem 0;
}
.user {
  color: var(--primary);
}
.err {
  color: var(--err);
}
.pending {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  color: var(--text-muted);
  font-size: 0.85rem;
}
.dots {
  display: inline-flex;
  gap: 3px;
}
.dots i {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--text-muted);
  animation: bounce 1.2s ease-in-out infinite;
}
.dots i:nth-child(2) {
  animation-delay: 0.15s;
}
.dots i:nth-child(3) {
  animation-delay: 0.3s;
}
@keyframes bounce {
  0%,
  80%,
  100% {
    opacity: 0.35;
    transform: translateY(0);
  }
  40% {
    opacity: 1;
    transform: translateY(-3px);
  }
}
.stream-plain {
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.45;
  font-size: 0.9rem;
}
.md-body {
  line-height: 1.5;
  word-break: break-word;
}
.md-body :deep(p) {
  margin: 0.2rem 0;
}
.md-body :deep(p:first-child) {
  margin-top: 0;
}
.md-body :deep(ul),
.md-body :deep(ol) {
  margin: 0.2rem 0;
  padding-left: 1.25rem;
}
.md-body :deep(h1),
.md-body :deep(h2),
.md-body :deep(h3) {
  margin: 0.35rem 0 0.15rem;
  font-size: 1em;
  font-weight: 600;
}
.md-body :deep(pre) {
  margin: 0.25rem 0;
  padding: 0.5rem;
  border-radius: 6px;
  background: var(--pre-bg);
  color: var(--pre-fg);
  overflow: auto;
  font-size: 0.8rem;
}
.md-body :deep(code) {
  font-size: 0.85em;
  padding: 0.1em 0.3em;
  border-radius: 4px;
  background: var(--pre-bg);
}
.md-body :deep(pre code) {
  padding: 0;
  background: none;
}
</style>
