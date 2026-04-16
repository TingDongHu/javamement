import axios from "axios";

/** 默认 `/api` 经 Vite 代理到后端；仅本地开发可设 `VITE_API_BASE_URL` 直连 API（须与 CORS 配置一致）。 */
const apiBase =
  String(import.meta.env.VITE_API_BASE_URL ?? "").trim() || "/api";

const api = axios.create({
  baseURL: apiBase,
  timeout: 120_000,
  headers: { "Content-Type": "application/json" },
});

export function setBearer(t: string | null) {
  if (t) {
    api.defaults.headers.common["Authorization"] = `Bearer ${t}`;
  } else {
    delete api.defaults.headers.common["Authorization"];
  }
}

export function setApiKey(key: string | null) {
  if (key) {
    api.defaults.headers.common["X-API-Key"] = key;
  } else {
    delete api.defaults.headers.common["X-API-Key"];
  }
}

export async function fetchHealth() {
  const { data } = await api.get("/health");
  return data;
}

export async function login(email: string, password: string) {
  const { data } = await api.post("/v1/auth/login", { email, password });
  return data;
}

export async function register(
  email: string,
  password: string,
  role: "CANDIDATE" | "EMPLOYER",
  displayName?: string,
) {
  const { data } = await api.post("/v1/auth/register", {
    email,
    password,
    role,
    displayName,
  });
  return data;
}

export async function getMe() {
  const { data } = await api.get("/v1/me");
  return data;
}

export interface JobDto {
  id: number;
  title: string;
  description: string | null;
  status: string;
  companyName: string | null;
  companyId: number | null;
  salaryMin: number | null;
  salaryMax: number | null;
  location: string | null;
  jobType: string | null;
  industry: string | null;
  industryCategory: string | null;
  industryMacro: string | null;
  clickCount: number | null;
  publishedAt: string | null;
  createdAt: string | null;
}

export interface JobFacetsDto {
  locations: string[];
  industryCategories: string[];
  industryMacros: string[];
  jobTypes: string[];
}

/** 未显式 VITE_AI_STREAM=false 时优先使用流式 */
export const preferAiStream = import.meta.env.VITE_AI_STREAM !== "false";

export interface ApplicationDto {
  id: number;
  jobId: number;
  jobTitle: string;
  candidateId: number;
  candidateEmail: string;
  status: string;
  createdAt: string;
}

export interface RecommendJobScore {
  job_id: number;
  title: string;
  score: number;
}

/** 推荐/相似职位卡片（与 Job 列表展示字段对齐） */
export interface RecommendJobCard {
  job_id: number;
  title: string;
  score: number;
  companyName: string | null;
  location: string | null;
  salaryMin: number | null;
  salaryMax: number | null;
  jobType: string | null;
  industryMacro: string | null;
}

export interface SpringPage<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
}

export async function fetchJobs(params: {
  page?: number;
  size?: number;
  keyword?: string;
  location?: string;
  salaryMin?: number;
  salaryMax?: number;
  industry?: string;
  industryCategory?: string;
  industryMacro?: string;
  jobType?: string;
}) {
  const { data } = await api.get("/v1/jobs", { params });
  return data as SpringPage<JobDto>;
}

export async function fetchJobFacets() {
  const { data } = await api.get("/v1/jobs/facets");
  return data as JobFacetsDto;
}

export async function fetchHotJobs(size = 8) {
  const { data } = await api.get("/v1/jobs/hot", { params: { size } });
  return data as JobDto[];
}

export async function fetchJob(id: number) {
  const { data } = await api.get(`/v1/jobs/${id}`);
  return data as JobDto;
}

export async function fetchJobSimilar(jobId: number, top = 8) {
  const { data } = await api.get(`/v1/jobs/${jobId}/similar`, { params: { top } });
  return data as RecommendJobCard[];
}

export async function fetchMyRecommendations(top = 10) {
  const { data } = await api.get(`/v1/me/recommendations`, { params: { top } });
  return data as RecommendJobCard[];
}

export async function applyJob(jobId: number, coverLetter?: string) {
  const { data } = await api.post(`/v1/jobs/${jobId}/applications`, {
    coverLetter: coverLetter || null,
  });
  return data;
}

export async function fetchMyApplications() {
  const { data } = await api.get("/v1/me/applications");
  return data as ApplicationDto[];
}

export interface CompanyDto {
  id: number;
  name: string;
  description: string | null;
  verificationStatus: string | null;
}

export async function createCompany(payload: { name: string; description?: string }) {
  const { data } = await api.post("/v1/companies", payload);
  return data as CompanyDto;
}

export async function myCompany() {
  const { data } = await api.get("/v1/companies/me");
  return data as CompanyDto;
}

export async function updateCompany(payload: { name: string; description?: string }) {
  const { data } = await api.put("/v1/companies/me", payload);
  return data as CompanyDto;
}

export async function createJob(payload: {
  title: string;
  description?: string;
  salaryMin?: number;
  salaryMax?: number;
  location?: string;
  jobType?: string;
  industry?: string;
  industryCategory?: string;
}) {
  const { data } = await api.post("/v1/jobs", payload);
  return data as JobDto;
}

export async function publishJob(id: number) {
  const { data } = await api.post(`/v1/jobs/${id}/publish`);
  return data as JobDto;
}

export async function closeJob(id: number) {
  const { data } = await api.post(`/v1/jobs/${id}/close`);
  return data as JobDto;
}

export async function fetchEmployerJobs(page = 0, size = 50) {
  const { data } = await api.get("/v1/employer/jobs", { params: { page, size } });
  return data as SpringPage<JobDto>;
}

export async function fetchEmployerJob(jobId: number) {
  const { data } = await api.get(`/v1/employer/jobs/${jobId}`);
  return data as JobDto;
}

/** 企业端：某已发布职位匹配的候选人（无简历正文，仅匹配度与联系方式相关字段） */
export interface RecommendCandidateCard {
  userId: number;
  email: string;
  displayName: string | null;
  score: number;
  expectedCity: string | null;
  yearsExperience: string | null;
}

export async function fetchRecommendedCandidates(jobId: number, top = 10) {
  const { data } = await api.get(`/v1/employer/jobs/${jobId}/recommended-candidates`, {
    params: { top },
  });
  return data as RecommendCandidateCard[];
}

export interface EmployerCandidatePreview {
  userId: number;
  displayName: string | null;
  email: string;
  expectedCity: string | null;
  expectedIndustry: string | null;
  yearsExperience: string | null;
  expectedSalaryMin: number | null;
  expectedSalaryMax: number | null;
  resumeTitle: string | null;
  resumeSummary: string | null;
  resumeFullText: string | null;
}

export async function fetchEmployerCandidatePreview(userId: number) {
  const { data } = await api.get(`/v1/employer/candidates/${userId}/preview`);
  return data as EmployerCandidatePreview;
}

export async function fetchEmployerApplications(jobId: number) {
  const { data } = await api.get(`/v1/employer/jobs/${jobId}/applications`);
  return data as ApplicationDto[];
}

export interface ResumeDto {
  id: number | null;
  title?: string | null;
  summaryText?: string | null;
  fullText?: string | null;
  fileStorageKey?: string | null;
  mimeType?: string | null;
  hasUploadedFile?: boolean | null;
}

export async function fetchMyResume() {
  const { data } = await api.get("/v1/me/resume");
  return data as ResumeDto;
}

export async function saveResume(payload: {
  title?: string;
  summaryText?: string;
  fullText?: string;
}) {
  const { data } = await api.put("/v1/me/resume", payload);
  return data as ResumeDto;
}

export async function uploadResumeFile(file: File) {
  const form = new FormData();
  form.append("file", file);
  const { data } = await api.post("/v1/me/resume/upload", form);
  return data as ResumeDto;
}

export interface CandidateProfileDto {
  expectedCity: string | null;
  expectedIndustry: string | null;
  yearsExperience: string | null;
  expectedSalaryMin: number | null;
  expectedSalaryMax: number | null;
}

export async function fetchCandidateProfile() {
  const { data } = await api.get("/v1/me/candidate-profile");
  return data as CandidateProfileDto;
}

export async function saveCandidateProfile(payload: {
  expectedCity?: string | null;
  expectedIndustry?: string | null;
  yearsExperience?: string | null;
  expectedSalaryMin?: number | null;
  expectedSalaryMax?: number | null;
}) {
  const { data } = await api.put("/v1/me/candidate-profile", payload);
  return data as CandidateProfileDto;
}

export interface ConversationSummaryDto {
  conversationId: number;
  applicationId: number;
  jobId: number;
  jobTitle: string;
  peerEmail: string;
  lastMessageAt: string;
}

export interface JobMessageDto {
  id: number;
  senderUserId: number;
  body: string;
  createdAt: string;
  readAt: string | null;
}

export async function fetchConversations() {
  const { data } = await api.get("/v1/me/conversations");
  return data as ConversationSummaryDto[];
}

export async function fetchApplicationMessages(applicationId: number, afterId?: number) {
  const { data } = await api.get(`/v1/me/applications/${applicationId}/messages`, {
    params: afterId ? { afterId } : {},
  });
  return data as JobMessageDto[];
}

export async function sendApplicationMessage(applicationId: number, body: string) {
  const { data } = await api.post(`/v1/me/applications/${applicationId}/messages`, { body });
  return data as JobMessageDto;
}

export async function postPublicAssistant(message: string, sessionId?: string) {
  const { data } = await api.post("/v1/ai/public-assistant", { message, sessionId });
  return data as { content: string };
}

export interface ChatTurnPayload {
  conversationId?: string;
  surface: "sidebar" | "jd_qa" | "resume";
  pageContext?: Record<string, unknown>;
  jobId?: number;
  includeResume?: boolean;
  message: string;
  deviceSessionId?: string;
}

export async function postChatTurn(payload: ChatTurnPayload) {
  const { data } = await api.post("/v1/ai/chat/turn", payload);
  return data as { content: string; conversationId: string };
}

const streamApiBase = () => {
  const b = api.defaults.baseURL;
  if (typeof b === "string" && b.length > 0) return b.replace(/\/$/, "");
  const fromEnv = String(import.meta.env.VITE_API_BASE_URL ?? "").trim();
  return fromEnv || "/api";
};

/** SSE：event meta / delta，结束后由调用方对全文做 Markdown 渲染 */
export async function postChatTurnStream(
  payload: ChatTurnPayload,
  onMeta: (conversationId: string) => void,
  onDelta: (chunk: string) => void,
): Promise<void> {
  const url = `${streamApiBase()}/v1/ai/chat/turn/stream`;
  const headers: Record<string, string> = {
    "Content-Type": "application/json",
    Accept: "text/event-stream",
  };
  const authz = api.defaults.headers.common.Authorization;
  if (authz) headers.Authorization = String(authz);
  const key = api.defaults.headers.common["X-API-Key"];
  if (key) headers["X-API-Key"] = String(key);
  const res = await fetch(url, { method: "POST", headers, body: JSON.stringify(payload) });
  if (!res.ok) {
    const t = await res.text();
    throw new Error(t || `HTTP ${res.status}`);
  }
  const reader = res.body?.getReader();
  if (!reader) throw new Error("empty stream body");
  const dec = new TextDecoder("utf-8");
  let buffer = "";
  for (;;) {
    const { done, value } = await reader.read();
    if (done) {
      buffer += dec.decode(new Uint8Array(), { stream: false });
      break;
    }
    buffer += dec.decode(value, { stream: true });
    let sep: number;
    while ((sep = buffer.indexOf("\n\n")) >= 0) {
      const block = buffer.slice(0, sep).trim();
      buffer = buffer.slice(sep + 2);
      if (!block) continue;
      let eventName = "message";
      let dataPayload: string | null = null;
      for (const line of block.split("\n")) {
        const L = line.trim();
        if (L.startsWith("event:")) eventName = L.slice(6).trim();
        else if (L.startsWith("data:")) dataPayload = L.slice(5).trim();
      }
      if (dataPayload == null) continue;
      if (eventName === "meta") {
        const o = JSON.parse(dataPayload) as { conversationId?: string };
        if (o.conversationId) onMeta(o.conversationId);
      } else if (eventName === "delta") {
        const o = JSON.parse(dataPayload) as { t?: string };
        if (o.t) onDelta(o.t);
      }
    }
  }
}

/** 职位页快捷 AI：仅 SSE event `delta`，data 为 JSON `{"t":"..."}` */
export async function postJobQuickAiStream(
  jobId: number,
  kind: "jd_summary" | "interview" | "resume_tips",
  onDelta: (chunk: string) => void,
): Promise<void> {
  const url = `${streamApiBase()}/v1/ai/job/quick/stream`;
  const headers: Record<string, string> = {
    "Content-Type": "application/json",
    Accept: "text/event-stream",
  };
  const authz = api.defaults.headers.common.Authorization;
  if (authz) headers.Authorization = String(authz);
  const key = api.defaults.headers.common["X-API-Key"];
  if (key) headers["X-API-Key"] = String(key);
  const res = await fetch(url, {
    method: "POST",
    headers,
    body: JSON.stringify({ jobId, kind }),
  });
  if (!res.ok) {
    const t = await res.text();
    throw new Error(t || `HTTP ${res.status}`);
  }
  const reader = res.body?.getReader();
  if (!reader) throw new Error("empty stream body");
  const dec = new TextDecoder("utf-8");
  let buffer = "";
  for (;;) {
    const { done, value } = await reader.read();
    if (done) {
      buffer += dec.decode(new Uint8Array(), { stream: false });
      break;
    }
    buffer += dec.decode(value, { stream: true });
    let sep: number;
    while ((sep = buffer.indexOf("\n\n")) >= 0) {
      const block = buffer.slice(0, sep).trim();
      buffer = buffer.slice(sep + 2);
      if (!block) continue;
      let eventName = "message";
      let dataPayload: string | null = null;
      for (const line of block.split("\n")) {
        const L = line.trim();
        if (L.startsWith("event:")) eventName = L.slice(6).trim();
        else if (L.startsWith("data:")) dataPayload = L.slice(5).trim();
      }
      if (dataPayload == null) continue;
      if (eventName === "delta") {
        const o = JSON.parse(dataPayload) as { t?: string };
        if (o.t) onDelta(o.t);
      }
    }
  }
}

export async function adminTriggerRecommendationRebuild() {
  const { data } = await api.post("/v1/admin/recommendations/rebuild-full");
  return data as { runId: number; status: string };
}

export interface RecommendationRebuildRunDto {
  id: number;
  startedAt?: string;
  finishedAt?: string | null;
  status: string;
  message?: string | null;
  jobSimilarRows?: number | null;
  candidateRecRows?: number | null;
}

export async function adminLatestRecommendationRebuildStatus() {
  const { data } = await api.get("/v1/admin/recommendations/rebuild-status");
  return data as RecommendationRebuildRunDto;
}

/** 调用 Java → Python 嵌入相似度，返回带 score 的列表 */
export async function postRecommend(resume: string, topK: number, tenantId?: string) {
  const { data } = await api.post("/v1/recommend", {
    resume,
    topK,
    tenantId: tenantId || undefined,
  });
  return data as {
    jobs: RecommendJobScore[];
    resume_length?: number;
    tenant_id?: string;
  };
}

export async function aiJdSummary(jobId: number) {
  const { data } = await api.post("/v1/ai/jd-summary", { jobId });
  return data as { content: string };
}

export async function aiResumeTips(jobId: number, resumeText?: string) {
  const { data } = await api.post("/v1/ai/resume-tips", { jobId, resumeText });
  return data as { content: string };
}

export async function aiInterview(jobId: number) {
  const { data } = await api.post("/v1/ai/interview", { jobId });
  return data as { content: string };
}
