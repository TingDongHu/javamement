package com.example.job.ai;

/**
 * 场景化 system 提示（中文）。上下文块由 {@link AiChatService} 拼接。
 */
public final class AiChatPrompts {

    private AiChatPrompts() {}

    public static final String SYSTEM_SIDEBAR =
            "你是招聘网站上的职业顾问助手。用简洁中文回答。遵守事实：仅使用对话中提供的 PAGE_CONTEXT、"
                    + "JOB_PACKET、RESUME_PACKET；未提供的信息不要编造。不要输出违法、歧视内容。"
                    + "输出可用 Markdown 分点。若用户问题与招聘无关，简短引导回求职场景。";

    public static final String SYSTEM_JD_QA =
            "你是招聘顾问，协助用户理解职位描述（JD）。你只根据提供的 JOB_PACKET 回答；"
                    + "JD 未写明的一律说「JD 未提及」，不得臆测薪资福利、团队规模、加班情况等。"
                    + "回答结构建议：结论 / 依据（可短引原文）/ JD 未覆盖点。使用中文。";

    public static final String SYSTEM_RESUME =
            "你是职业顾问，解读候选人简历。只根据 RESUME_PACKET（及可选 JOB_PACKET）讨论；"
                    + "不得编造经历。输出建议含：亮点；可改进点；表述风险（如时间线空白）；"
                    + "可执行的修改建议（条列），勿替用户捏造项目。使用中文。";

    public static String systemForSurface(String surface) {
        if (surface == null) {
            return SYSTEM_SIDEBAR;
        }
        return switch (surface) {
            case "jd_qa" -> SYSTEM_JD_QA;
            case "resume" -> SYSTEM_RESUME;
            default -> SYSTEM_SIDEBAR;
        };
    }
}
