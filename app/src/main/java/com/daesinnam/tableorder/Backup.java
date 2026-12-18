package com.daesinnam.tableorder;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 0.8.5: 메인 카운터 백업 · 다른 기기로 옮기기.
 * zip 안: about.json(앱 · 버전 · 만든 때) · state.json(메뉴 · 가격 · 설정 · 마일리지 · 결제 기록 · 장부 · 관리자 비밀번호 해시)
 *        · img/(메뉴 사진) · snd/(내 알림벨)
 * 서브 기기 연결 · AI 연동 열쇠 · 기기 고유 열쇠는 넣지 않음(새 메인에서 다시 연결).
 */
final class Backup {
    private Backup() { }

    private static final String NAME_OK = "[A-Za-z0-9_.-]{1,80}";
    private static final long MAX_FILE = 8L * 1024 * 1024, MAX_STATE = 64L * 1024 * 1024;

    static int write(Context c, OutputStream raw) throws Exception {
        Store store = OrderService.store(c);
        File dir = c.getApplicationContext().getFilesDir();
        int files = 0;
        try (ZipOutputStream z = new ZipOutputStream(raw)) {
            String ver = "";
            try { ver = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception ignored) { }
            put(z, "about.json", new JSONObject().put("app", "deolnureum-table").put("version", ver).put("time", System.currentTimeMillis()).toString().getBytes(StandardCharsets.UTF_8));
            put(z, "state.json", store.snapshot().getBytes(StandardCharsets.UTF_8));
            for (String sub : new String[]{"img", "snd"}) {
                File[] list = new File(dir, sub).listFiles();
                if (list == null) continue;
                for (File f : list) {
                    if (!f.isFile() || !f.getName().matches(NAME_OK) || f.length() > MAX_FILE) continue;
                    z.putNextEntry(new ZipEntry(sub + "/" + f.getName()));
                    try (InputStream in = new FileInputStream(f)) { copy(in, z, MAX_FILE); }
                    z.closeEntry();
                    files++;
                }
            }
        }
        return files;
    }

    static void read(Context c, InputStream raw) throws Exception {
        java.io.BufferedInputStream in = new java.io.BufferedInputStream(raw);
        in.mark(4);
        int first = in.read();
        in.reset();
        String state = null;
        Map<String, byte[]> files = new HashMap<>();
        if (first == '{') { // state.json만 따로 가져온 경우
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            copy(in, b, MAX_STATE);
            state = b.toString("UTF-8");
        } else {
            try (ZipInputStream z = new ZipInputStream(in)) {
                ZipEntry e;
                while ((e = z.getNextEntry()) != null) {
                    String n = e.getName();
                    if (e.isDirectory()) continue;
                    if (n.equals("state.json")) {
                        ByteArrayOutputStream b = new ByteArrayOutputStream();
                        copy(z, b, MAX_STATE);
                        state = b.toString("UTF-8");
                    } else if ((n.startsWith("img/") || n.startsWith("snd/")) && n.substring(4).matches(NAME_OK)) {
                        ByteArrayOutputStream b = new ByteArrayOutputStream();
                        copy(z, b, MAX_FILE);
                        files.put(n, b.toByteArray());
                    }
                }
            }
        }
        if (state == null) throw new IllegalArgumentException("덜누름 테이블 백업 파일이 아니에요(state.json이 없어요)");
        OrderService.store(c).restore(state); // 맞지 않으면 여기서 멈추고 지금 상태는 그대로
        File dir = c.getApplicationContext().getFilesDir();
        for (Map.Entry<String, byte[]> f : files.entrySet()) {
            File out = new File(dir, f.getKey());
            File parent = out.getParentFile();
            if (parent != null && !parent.isDirectory()) parent.mkdirs();
            try (FileOutputStream o = new FileOutputStream(out)) { o.write(f.getValue()); }
        }
    }

    private static void put(ZipOutputStream z, String name, byte[] data) throws Exception {
        z.putNextEntry(new ZipEntry(name));
        z.write(data);
        z.closeEntry();
    }

    private static void copy(InputStream in, OutputStream out, long max) throws Exception {
        byte[] buf = new byte[16384];
        long total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > max) throw new IllegalArgumentException("백업 안의 파일이 너무 커요");
            out.write(buf, 0, n);
        }
    }
}
