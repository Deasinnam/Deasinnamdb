package com.daesinnam.munja;

import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 휴대폰 문자함에서 문자(SMS)와 긴 문자·사진 문자(MMS)를 읽습니다. 읽기만 하고 아무것도 바꾸지 않습니다. */
final class SmsReader {
    interface Progress { void at(int done, int total); boolean cancelled(); }

    private final ContentResolver cr;
    private final Context ctx;

    SmsReader(Context c) { ctx = c; cr = c.getContentResolver(); }

    /** from 이상 to 미만에 주고받은 문자. 최근 것부터. */
    List<Msg> read(long from, long to, Progress pr) {
        List<Msg> out = new ArrayList<>();
        try (Cursor c = cr.query(Uri.parse("content://sms"), new String[]{"address", "date", "type", "body"},
                "type IN (1,2) AND date>=? AND date<?", new String[]{"" + from, "" + to}, "date DESC")) {
            while (c != null && c.moveToNext() && !pr.cancelled()) {
                Msg m = new Msg();
                m.number = str(c, 0); m.time = c.getLong(1); m.sent = c.getInt(2) == 2; m.body = str(c, 3);
                out.add(m);
            }
        }
        readMms(from, to, out, pr);
        if (pr.cancelled()) return out;
        Map<String, String> names = contacts();
        for (Msg m : out) {
            String n = names.get(key(m.number));
            if (n != null) m.name = n;
            Parser.classify(m);
        }
        Collections.sort(out, (a, b) -> Long.compare(b.time, a.time));
        return out;
    }

    private void readMms(long from, long to, List<Msg> out, Progress pr) {
        Map<Long, Msg> byId = new LinkedHashMap<>();
        // MMS 날짜는 초 단위. m_type 128 = 보낸 것, 132 = 받은 것 (130은 아직 내려받지 않은 알림)
        try (Cursor c = cr.query(Uri.parse("content://mms"), new String[]{"_id", "date", "msg_box", "sub"},
                "msg_box IN (1,2) AND m_type IN (128,132) AND date>=? AND date<?",
                new String[]{"" + ceilSec(from), "" + ceilSec(to)}, "date DESC")) {
            while (c != null && c.moveToNext()) {
                Msg m = new Msg();
                m.mms = true; m.time = c.getLong(1) * 1000; m.sent = c.getInt(2) == 2; m.subject = subject(str(c, 3));
                byId.put(c.getLong(0), m);
            }
        }
        int done = 0;
        for (Map.Entry<Long, Msg> e : byId.entrySet()) {
            if (pr.cancelled()) return;
            if (done++ % 50 == 0) pr.at(done, byId.size());
            Msg m = e.getValue();
            try {
                parts(e.getKey(), m);
                m.number = address(e.getKey(), m.sent);
            } catch (RuntimeException x) {
                Log.w(MainActivity.TAG, "MMS 한 건을 다 읽지 못함", x);
                if (m.body.isEmpty()) m.body = "(내용을 읽지 못한 문자)";
            }
            String s = m.subject.trim();
            // 본문 첫머리를 제목으로도 넣는 문자가 많아, 겹치면 제목을 비움
            if (!s.isEmpty() && m.body.replaceAll("\\s", "").startsWith(s.replaceAll("\\s|[.…]+$", ""))) m.subject = "";
            out.add(m);
        }
    }

    private static long ceilSec(long ms) { return ms / 1000 + (ms % 1000 > 0 ? 1 : 0); }

    private void parts(long id, Msg m) {
        StringBuilder b = new StringBuilder();
        try (Cursor c = cr.query(Uri.parse("content://mms/" + id + "/part"), new String[]{"_id", "ct", "text", "_data"}, null, null, "seq, _id")) {
            while (c != null && c.moveToNext()) {
                String ct = str(c, 1);
                if ("text/plain".equals(ct)) {
                    String t = c.isNull(3) ? str(c, 2) : file(c.getLong(0));
                    if (!t.isEmpty()) { if (b.length() > 0) b.append('\n'); b.append(t); }
                } else if (!"application/smil".equals(ct)) m.attachments++;
            }
        }
        m.body = b.length() == 0 && m.attachments > 0 ? "(사진 · 파일만 있는 문자)" : b.toString();
    }

    private String file(long part) {
        try (InputStream in = cr.openInputStream(Uri.parse("content://mms/part/" + part))) {
            if (in == null) return "";
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0 && o.size() < 1 << 20; ) o.write(buf, 0, n);
            return new String(o.toByteArray(), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) { return ""; }
    }

    /** 137 = 보낸 사람, 151 = 받는 사람 */
    private String address(long id, boolean sent) {
        StringBuilder b = new StringBuilder();
        try (Cursor c = cr.query(Uri.parse("content://mms/" + id + "/addr"), new String[]{"address"}, "type=" + (sent ? 151 : 137), null, null)) {
            while (c != null && c.moveToNext()) {
                String a = str(c, 0);
                if (a.isEmpty() || a.equals("insert-address-token")) continue;
                if (b.length() > 0) b.append(", ");
                b.append(a);
            }
        }
        return b.toString();
    }

    /** 제목은 글자 바이트를 한 글자씩 담아 두므로 UTF-8로 되돌림. 이미 정상인 글자는 그대로. */
    static String subject(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) > 255) return s;
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(s.getBytes(StandardCharsets.ISO_8859_1))).toString();
        } catch (CharacterCodingException e) { return s; }
    }

    private Map<String, String> contacts() {
        Map<String, String> r = new HashMap<>();
        if (ctx.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return r;
        try (Cursor c = cr.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                String k = key(str(c, 0));
                if (!k.isEmpty()) r.put(k, str(c, 1));
            }
        } catch (RuntimeException e) { Log.w(MainActivity.TAG, "연락처를 읽지 못함", e); }
        return r;
    }

    /** +82 10-1234-5678 과 010-1234-5678 을 같은 번호로 */
    static String key(String n) {
        String d = n.replaceAll("[^0-9+]", "");
        if (d.startsWith("+82")) d = "0" + d.substring(3).replaceFirst("^0", "");
        return d.replace("+", "");
    }

    private static String str(Cursor c, int i) { String s = c.getString(i); return s == null ? "" : s; }
}
