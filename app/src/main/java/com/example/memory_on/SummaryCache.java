package com.example.memory_on;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

// 사람마다 메모 요약 한 개를 기기 안 내장 메모리 파일(summary_<personId>.txt)에 둠. openFileOutput/openFileInput으로 읽고 씀.
// 첫 줄은 요약의 근거가 된 메모들의 fingerprint, 나머지는 요약 글임. 평문임: AI 메모에서 나온 글이고 이름 대신 호칭이 들어 있으며 비밀 메모는 근거에 없음.
// files 디렉터리는 backup 규칙에서 제외돼 있음. 요약 글을 로그에 찍지 않음. worker thread에서 부를 것.
public class SummaryCache {

    private final Context context;

    public SummaryCache(Context context) {
        this.context = context.getApplicationContext();
    }

    public static String fingerprint(int count, long latestMillis, List<RelayPayload.Memo> memos) {
        return fingerprint(RelaySummarizer.PROMPT_VERSION, count, latestMillis, memos);
    }

    static String fingerprint(int promptVersion, int count, long latestMillis, List<RelayPayload.Memo> memos) {
        StringBuilder sb = new StringBuilder();
        for (RelayPayload.Memo m : memos) {
            sb.append(m.date).append('\u0001').append(m.label).append('\u0001').append(m.text).append('\u0002');
        }
        return "v" + promptVersion + "|" + count + "|" + latestMillis + "|" + Integer.toHexString(sb.toString().hashCode());
    }

    public String read(String personId, String fingerprint) {
        String name = fileName(personId);
        if (name == null) {
            return null;
        }
        try {
            FileInputStream in = context.openFileInput(name);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[2048];
            int n;
            while ((n = in.read(buffer)) != -1) {
                bytes.write(buffer, 0, n);
            }
            in.close();
            String all = bytes.toString("UTF-8");
            int nl = all.indexOf('\n');
            if (nl < 0 || !all.substring(0, nl).equals(fingerprint)) {
                return null;
            }
            String summary = all.substring(nl + 1).trim();
            return summary.isEmpty() ? null : summary;
        } catch (IOException e) {
            return null;
        }
    }

    public void write(String personId, String fingerprint, String summary) {
        String name = fileName(personId);
        if (name == null) {
            return;
        }
        try {
            FileOutputStream out = context.openFileOutput(name, Context.MODE_PRIVATE);
            out.write((fingerprint + "\n" + summary).getBytes(StandardCharsets.UTF_8));
            out.close();
        } catch (IOException e) {
            // 못 써도 다음에 다시 요청하면 됨
        }
    }

    public void delete(String personId) {
        String name = fileName(personId);
        if (name != null) {
            context.deleteFile(name);
        }
    }

    private String fileName(String personId) {
        if (personId == null || personId.isEmpty() || personId.contains("/") || personId.contains("\\")
                || personId.contains("..")) {
            return null;
        }
        return "summary_" + personId + ".txt";
    }
}
