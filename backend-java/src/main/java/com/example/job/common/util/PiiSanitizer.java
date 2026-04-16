package com.example.job.common.util;

/**
 * 审计与日志中避免完整简历落库：仅保留长度与首尾片段（合规最小实践）。
 */
public final class PiiSanitizer {

    private PiiSanitizer() {
    }

    public static String summarizeResume(String resume, int head, int tail) {
        if (resume == null) {
            return "";
        }
        int n = resume.length();
        if (n <= head + tail + 3) {
            return "[len=" + n + "]";
        }
        return "[len=" + n + "] " + resume.substring(0, head) + "..." + resume.substring(n - tail);
    }
}
