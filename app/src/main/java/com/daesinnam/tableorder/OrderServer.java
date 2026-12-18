package com.daesinnam.tableorder;

import android.content.res.AssetManager;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 카운터 기기 안의 작은 웹 서버(매장 와이파이 안에서만).
 * - 테이블 주문기: /table.html 화면을 받아 가고, /api/state · /api/order · /api/call 로 주문
 * - 사장님 화면: /admin.html, /api/admin/... (비밀 열쇠 필요)
 * 인터넷으로 나가는 통신은 없습니다.
 */
final class OrderServer {
    static final String TAG = "TableOrder";
    static final int PORT = 8787;

    interface Listener { void onOrder(JSONObject order); void onCall(JSONObject call); }

    /** 웨이팅 문자: 메인 카운터 폰(유심)에서 보냄. 결과 = sent · noperm · nosim · fail · off */
    interface Sms { String send(String phone, String text); }
    static volatile Sms sms = null;

    private String smsSend(String phone, String text) {
        Sms s = sms;
        if (phone == null || phone.isEmpty()) return "";
        if (s == null) return "off";
        try { return s.send(phone, text); } catch (Exception e) { return "fail"; }
    }

    /** 문자를 보내고 결과를 남김(따로 실행 — 손님 화면 응답을 늦추지 않게) */
    private void smsAsync(String id, String kind, String phone, String text) {
        new Thread(() -> {
            String r = smsSend(phone, text);
            try { if (!r.isEmpty()) store.waitSmsMark(id, kind, r); } catch (Exception ignored) { }
        }, "sms").start();
    }

    /** 부른 뒤 · 들어온 뒤: 「곧 차례」 문자(앞에 n팀 이하 남은 손님) */
    private void smsPre() throws org.json.JSONException {
        JSONObject st = store.adminView().getJSONObject("settings");
        if (!st.optBoolean("waitSms")) return;
        JSONArray t = store.waitPreTargets(st.optInt("waitPreN", 0));
        for (int i = 0; i < t.length(); i++) {
            JSONObject e = t.getJSONObject(i);
            smsAsync(e.getString("id"), "pre", e.getString("phone"), store.waitText("pre", e.optInt("no"), e.optInt("ahead"), 0));
        }
    }

    /** 웨이팅 등록 뒤: 알림 · 접수 문자 */
    private JSONObject waitJoined(JSONObject r, JSONObject req, String by) throws org.json.JSONException {
        if (listener != null) listener.onCall(new JSONObject().put("table", 0).put("what", "웨이팅 " + r.optInt("no") + "번 · " + r.optInt("people") + "명"));
        JSONObject st = store.adminView().getJSONObject("settings");
        String phone = Store.mobile(req.optString("phone"));
        if (st.optBoolean("waitSms") && st.optBoolean("waitSmsJoin") && !phone.isEmpty())
            smsAsync(r.getString("id"), "join", phone, store.waitText("join", r.optInt("no"), r.optInt("ahead"), r.optInt("people")));
        return r;
    }

    private final AssetManager assets;
    private final Store store;
    private final File imgDir;
    private final String key;
    private final Listener listener;
    private final ExecutorService pool = Executors.newFixedThreadPool(48);
    volatile AiImage ai; // AI와 연동하기(없으면 꺼짐)
    volatile Devices devices; // 서브 기기(주방 · 보조 계산대)
    // 관리자 비밀번호로 연 기기(매출 · 매입 · 이윤): 열쇠 → 끝나는 시각. 12시간 뒤 다시 비밀번호
    private final java.util.concurrent.ConcurrentHashMap<String, Long> ownerTokens = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile int ownerFails = 0;
    private volatile long ownerLockUntil = 0;
    static final long OWNER_TTL = 12L * 3600 * 1000;

    // 「비밀번호를 잊었어요」 → 이 기기 화면 잠금(지문 · PIN)을 확인하면 화면에 주는 한 번 쓰는 허가(5분)
    private static String resetGrant = "";
    private static long resetGrantUntil = 0;

    static synchronized String newResetGrant() {
        resetGrant = java.util.UUID.randomUUID().toString().replace("-", "");
        resetGrantUntil = System.currentTimeMillis() + 5 * 60_000;
        return resetGrant;
    }

    private static synchronized boolean useResetGrant(String g) {
        boolean ok = g != null && !g.isEmpty() && !resetGrant.isEmpty() && System.currentTimeMillis() < resetGrantUntil
                && java.security.MessageDigest.isEqual(g.getBytes(StandardCharsets.UTF_8), resetGrant.getBytes(StandardCharsets.UTF_8));
        if (ok) { resetGrant = ""; resetGrantUntil = 0; }
        return ok;
    }

    /** 복구 코드 확인(비밀번호와 같이 5번 틀리면 1분 잠금) */
    private String ownerRecover(String code, String pw) throws org.json.JSONException {
        long now = System.currentTimeMillis();
        if (now < ownerLockUntil) throw new IllegalStateException("여러 번 틀렸어요. " + ((ownerLockUntil - now) / 1000 + 1) + "초 뒤에 다시 해 주세요");
        if (!store.ownerCodeCheck(code)) {
            if (++ownerFails >= 5) { ownerFails = 0; ownerLockUntil = now + 60_000; }
            throw new IllegalArgumentException("복구 코드가 맞지 않아요");
        }
        ownerFails = 0;
        return store.ownerRecover(code, pw);
    }

    /** 관리자 비밀번호 확인(5번 틀리면 1분 잠금). 맞으면 열쇠, 아니면 예외 */
    private volatile long waitLockUntil = 0;
    private volatile int waitFails = 0;

    String ownerLogin(String pw) {
        long now = System.currentTimeMillis();
        if (now < ownerLockUntil) throw new IllegalStateException("비밀번호를 여러 번 틀렸어요. " + ((ownerLockUntil - now) / 1000 + 1) + "초 뒤에 다시 해 주세요");
        if (!store.ownerSet()) throw new IllegalArgumentException("아직 관리자 비밀번호가 없어요. 메인 카운터 설정에서 먼저 정해 주세요");
        if (!store.ownerCheck(pw)) {
            if (++ownerFails >= 5) { ownerFails = 0; ownerLockUntil = now + 60_000; }
            throw new IllegalArgumentException("관리자 비밀번호가 맞지 않아요");
        }
        ownerFails = 0;
        String t = java.util.UUID.randomUUID().toString().replace("-", "");
        for (java.util.Map.Entry<String, Long> e : ownerTokens.entrySet()) if (e.getValue() < now) ownerTokens.remove(e.getKey());
        ownerTokens.put(t, now + OWNER_TTL);
        return t;
    }

    private boolean ownerOk(String t) {
        if (t == null || t.isEmpty()) return false;
        Long until = ownerTokens.get(t);
        return until != null && until > System.currentTimeMillis();
    }
    private ServerSocket server;
    private volatile boolean running;

    OrderServer(AssetManager assets, Store store, File imgDir, String key, Listener listener) {
        this.assets = assets;
        this.store = store;
        this.imgDir = imgDir;
        this.key = key;
        this.listener = listener;
    }

    synchronized void start() throws IOException {
        if (running) return;
        server = new ServerSocket();
        server.setReuseAddress(true);
        server.bind(new java.net.InetSocketAddress((InetAddress) null, PORT), 64);
        running = true;
        Thread t = new Thread(() -> {
            while (running) {
                try {
                    Socket s = server.accept();
                    pool.execute(() -> handle(s));
                } catch (IOException e) {
                    if (running) Log.w(TAG, "accept: " + e);
                }
            }
        }, "order-server");
        t.setDaemon(true);
        t.start();
        Log.i(TAG, "서버 시작 port=" + PORT);
    }

    synchronized void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (IOException ignored) { }
        pool.shutdownNow();
    }

    // ---------- 요청 하나 ----------

    private void handle(Socket sock) {
        try (Socket s = sock) {
            s.setSoTimeout(30_000);
            InputStream in = new BufferedInputStream(s.getInputStream());
            String line = readLine(in);
            if (line == null) return;
            String[] p = line.split(" ");
            if (p.length < 2) return;
            String method = p[0], target = p[1];
            Map<String, String> h = new HashMap<>();
            for (String l; (l = readLine(in)) != null && !l.isEmpty(); ) {
                int c = l.indexOf(':');
                if (c > 0) h.put(l.substring(0, c).trim().toLowerCase(Locale.ROOT), l.substring(c + 1).trim());
            }
            int len = 0;
            try { len = Integer.parseInt(h.getOrDefault("content-length", "0")); } catch (NumberFormatException ignored) { }
            if (len > 8 * 1024 * 1024) { send(s.getOutputStream(), 413, "text/plain", bytes("too big")); return; }
            byte[] body = new byte[Math.max(0, len)];
            int off = 0;
            while (off < len) { int n = in.read(body, off, len - off); if (n < 0) break; off += n; }
            String path = target, query = "";
            int q = target.indexOf('?');
            if (q >= 0) { path = target.substring(0, q); query = target.substring(q + 1); }
            Map<String, String> qs = parseQuery(query);
            route(s.getOutputStream(), method, path, qs, h, body);
        } catch (SocketTimeoutException ignored) {
        } catch (Exception e) {
            Log.w(TAG, "handle: " + e);
        }
    }

    private void route(OutputStream out, String method, String path, Map<String, String> qs, Map<String, String> h, byte[] body) throws Exception {
        if ("OPTIONS".equals(method)) { send(out, 204, "text/plain", new byte[0]); return; }
        try {
            // ----- 손님(테이블) -----
            if (path.equals("/api/ping")) { json(out, new JSONObject().put("ok", true).put("app", "deolnureum-tableorder").put("shop", store.tableView(0).optString("shop"))); return; }
            if (path.equals("/api/state")) {
                int t = parseInt(qs.get("table"));
                long known = parseLong(qs.get("rev"));
                if (known > 0) store.waitChange(known, 20_000); // 바뀔 때까지 잠깐 기다렸다 돌려줌(품절 · 주문 상태가 바로 보이게)
                json(out, store.tableView(t));
                return;
            }
            if (path.equals("/api/order") && "POST".equals(method)) {
                JSONObject od = store.placeOrder(new JSONObject(str(body)));
                if (listener != null) listener.onOrder(od);
                json(out, new JSONObject().put("ok", true).put("order", od));
                return;
            }
            if (path.equals("/api/pay") && "POST".equals(method)) { // 손님: QR로 보냈어요 / 카운터에서 결제할게요
                JSONObject pr = store.payRequest(new JSONObject(str(body)));
                if (listener != null) listener.onCall(new JSONObject().put("table", new JSONObject(str(body)).optInt("table")).put("what", "결제 확인 요청 · " + pr.optString("method")));
                json(out, new JSONObject().put("ok", true).put("payReq", pr));
                return;
            }
            if (path.equals("/api/call") && "POST".equals(method)) {
                JSONObject c = store.call(new JSONObject(str(body)));
                if (listener != null) listener.onCall(c);
                json(out, new JSONObject().put("ok", true));
                return;
            }
            if (path.equals("/api/wait")) { // 웨이팅 태블릿 · 손님: 대기 팀 수 · 지금 부르는 번호(전화번호 없음)
                long known = parseLong(qs.get("rev"));
                if (known > 0) store.waitChange(known, 20_000);
                json(out, store.waitBoard());
                return;
            }
            if (path.startsWith("/img/")) { image(out, path.substring(5)); return; }
            if (path.startsWith("/sndc/")) { customSound(out, path.substring(6)); return; } // 사장님이 올린 알림벨
            if (path.equals("/api/owner/login") && "POST".equals(method)) { // 관리자 비밀번호 확인 → 열쇠(매출 · 매입 · 이윤)
                String t = ownerLogin(new JSONObject(str(body)).optString("pw"));
                json(out, new JSONObject().put("ok", true).put("owner", t).put("hours", OWNER_TTL / 3600000));
                return;
            }
            if (path.equals("/api/pair") && "POST".equals(method)) { // 서브 기기 연결(6자리 코드)
                if (devices == null) throw new IllegalArgumentException("이 카운터는 서브 기기를 받지 않아요");
                JSONObject b = new JSONObject(str(body));
                JSONObject d = devices.pair(b.optString("code"), b.optString("name"), b.optString("role"));
                json(out, new JSONObject().put("ok", true).put("token", d.getString("token")).put("role", d.getString("role")).put("name", d.getString("name"))
                        .put("shop", store.tableView(0).optString("shop")));
                return;
            }

            // ----- 사장님(카운터) -----
            if (path.startsWith("/api/admin")) {
                String given = h.get("x-key");
                JSONObject dev = null; // null = 메인 카운터(모든 권한)
                if (!key.equals(given)) {
                    dev = devices == null ? null : devices.auth(given);
                    if (dev == null) { send(out, 403, "application/json", bytes("{\"ok\":false,\"error\":\"열쇠가 맞지 않거나 연결이 끊긴 기기예요\"}")); return; }
                }
                String a = path.substring("/api/admin".length());
                String role = dev == null ? "main" : dev.optString("role");
                // 서브 기기(주방 · 보조 계산대)는 주문을 실시간으로 보기만: 상태 · 결제 · 호출 확인 · 초기화 · 메뉴 · 설정 모두 메인 전용
                // 장부(매출 · 매입 · 이윤)는 메인 · 서브 모두 관리자 비밀번호로 연 기기만
                boolean books = a.equals("/sales") || a.equals("/books") || a.startsWith("/purchase");
                if (books && !ownerOk(h.get("x-owner"))) {
                    send(out, 401, "application/json", bytes(new JSONObject().put("ok", false).put("owner", true).put("set", store.ownerSet())
                            .put("error", store.ownerSet() ? "관리자 비밀번호를 넣어 주세요" : "메인 카운터 설정에서 관리자 비밀번호를 먼저 정해 주세요").toString()));
                    return;
                }
                boolean waitApi = a.startsWith("/wait") && !a.equals("/wait/tel"); // 웨이팅 태블릿: 접수 · 부르기 · 입장(번호 보기는 메인만)
                boolean allowed = dev == null || books || ((a.equals("") || a.equals("/")) && "GET".equals(method))
                        || (waitApi && "wait".equals(role))
                        || ("point".equals(role) && (a.equals("/point/pending") || a.equals("/point/claim") || a.equals("/point/cancel") || a.equals("/wait/unlock")))
                        || ("wait".equals(role) && a.equals("/wait/unlock"))
                        || (a.equals("/owner/recover") && "POST".equals(method)); // 사장님 휴대폰(서브)에서도 복구 코드로 다시 정하기
                if (!allowed) { send(out, 403, "application/json", bytes("{\"ok\":false,\"error\":\"이 기기는 주문 보기 전용이에요. 처리 · 수정은 메인 카운터에서 해 주세요\"}")); return; }
                if (a.equals("/image") && "POST".equals(method)) { // 메뉴 사진(화면에서 줄인 JPEG)
                    if (body.length < 100 || body.length > 3 * 1024 * 1024 || (body[0] & 0xff) != 0xFF || (body[1] & 0xff) != 0xD8) throw new IllegalArgumentException("사진을 읽지 못했습니다");
                    String name = java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 16) + ".jpg";
                    try (java.io.FileOutputStream fo = new java.io.FileOutputStream(new File(imgDir, name))) { fo.write(body); }
                    json(out, new JSONObject().put("ok", true).put("img", "/img/" + name));
                    return;
                }
                if (a.equals("/sound") && "POST".equals(method)) { // 내 알림벨 올리기(mp3 · wav · ogg · m4a, 3MB까지)
                    String ext = h.getOrDefault("x-ext", "").toLowerCase(Locale.ROOT);
                    if (!ext.matches("mp3|wav|ogg|m4a|aac")) throw new IllegalArgumentException("mp3 · wav · ogg · m4a 소리 파일만 쓸 수 있어요");
                    if (body.length < 500 || body.length > 3 * 1024 * 1024) throw new IllegalArgumentException("소리 파일이 너무 작거나 커요(3MB까지)");
                    File dir = soundDir();
                    File[] old = dir.listFiles();
                    if (old != null && old.length > 8) for (File f : old) if (!f.getName().equals(store.adminView().getJSONObject("settings").optString("bellCustom").replace("/sndc/", ""))) f.delete();
                    String name = "bell" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 10) + "." + ext;
                    try (java.io.FileOutputStream fo = new java.io.FileOutputStream(new File(dir, name))) { fo.write(body); }
                    json(out, new JSONObject().put("ok", true).put("file", "/sndc/" + name));
                    return;
                }
                if (a.equals("") || a.equals("/")) {
                    long known = parseLong(qs.get("rev"));
                    if (known > 0) store.waitChange(known, 20_000);
                    JSONObject v = store.adminView();
                    v.put("me", new JSONObject().put("role", role).put("name", dev == null ? "메인 카운터" : dev.optString("name")));
                    if (dev != null) v.getJSONObject("settings").remove("adminPin");
                    json(out, v);
                    return;
                }
                JSONObject b = body.length > 0 ? new JSONObject(str(body)) : new JSONObject();
                if (a.equals("/sales")) { json(out, store.sales(qs.get("month"), qs.get("day"))); return; } // 일일 · 월간 매출(관리자 비밀번호)
                if (a.equals("/books")) { json(out, store.books(qs.get("month"))); return; } // 매출 · 매입 · 이윤(관리자 비밀번호)
                if (a.equals("/purchase") && "POST".equals(method)) { json(out, new JSONObject().put("ok", true).put("purchase", store.purchase(b))); return; }
                if (a.equals("/purchase/delete") && "POST".equals(method)) { store.deletePurchase(b.optString("id")); json(out, new JSONObject().put("ok", true)); return; }
                if (a.equals("/owner") && "POST".equals(method)) { // 관리자 비밀번호 정하기 · 바꾸기(메인 전용). 바꾸면 다른 기기는 다시 넣어야 함
                    String code = store.ownerSetPw(b.optString("old"), b.optString("pw"));
                    ownerTokens.clear();
                    json(out, new JSONObject().put("ok", true).put("owner", ownerLogin(b.optString("pw"))).put("code", code));
                    return;
                }
                if (a.equals("/owner/code") && "POST".equals(method)) { // 복구 코드 새로 만들기(메인 전용, 지금 비밀번호 필요)
                    long now = System.currentTimeMillis();
                    if (now < ownerLockUntil) throw new IllegalStateException("여러 번 틀렸어요. " + ((ownerLockUntil - now) / 1000 + 1) + "초 뒤에 다시 해 주세요");
                    if (store.ownerSet() && !store.ownerCheck(b.optString("pw")) && ++ownerFails >= 5) { ownerFails = 0; ownerLockUntil = now + 60_000; }
                    json(out, new JSONObject().put("ok", true).put("code", store.ownerNewCode(b.optString("pw"))));
                    return;
                }
                if (a.equals("/owner/recover") && "POST".equals(method)) { // 비밀번호를 잊었을 때: 복구 코드 → 새 비밀번호(새 복구 코드)
                    String code = ownerRecover(b.optString("code"), b.optString("pw"));
                    ownerTokens.clear();
                    json(out, new JSONObject().put("ok", true).put("owner", ownerLogin(b.optString("pw"))).put("code", code));
                    return;
                }
                if (a.equals("/owner/reset") && "POST".equals(method)) { // 비밀번호를 잊었을 때: 메인 카운터 기기의 화면 잠금 확인 → 새 비밀번호(새 복구 코드)
                    if (!useResetGrant(b.optString("grant"))) throw new IllegalArgumentException("화면 잠금 확인이 끝났거나 시간이 지났어요. 다시 해 주세요");
                    String code = store.ownerForceSet(b.optString("pw"));
                    ownerTokens.clear();
                    json(out, new JSONObject().put("ok", true).put("owner", ownerLogin(b.optString("pw"))).put("code", code));
                    return;
                }
                if (a.startsWith("/devices")) { // 메인 전용: 서브 기기 연결 코드 · 목록 · 끊기
                    if (devices == null) throw new IllegalArgumentException("서브 기기를 쓸 수 없어요");
                    switch (a) {
                        case "/devices": json(out, new JSONObject().put("ok", true).put("devices", devices.list()).put("codeActive", devices.codeActive())); return;
                        case "/devices/code": json(out, devices.newCode(b.optString("role")).put("ok", true)); return;
                        case "/devices/role": devices.setRole(b.optString("id"), b.optString("role")); json(out, new JSONObject().put("ok", true)); return;
                        case "/devices/remove": devices.remove(b.optString("id")); json(out, new JSONObject().put("ok", true)); return;
                        default: send(out, 404, "text/plain", bytes("없음")); return;
                    }
                }
                if (a.startsWith("/ai")) { // AI와 연동하기: 연결 정보 · 연결 확인 · 메뉴 사진 만들기
                    if (ai == null) throw new IllegalArgumentException("이 기기에서는 AI 연동을 쓸 수 없어요");
                    switch (a) {
                        case "/ai": if ("POST".equals(method)) ai.save(b); json(out, ai.info().put("ok", true)); return;
                        case "/ai/test": ai.test(b.optString("provider")); json(out, new JSONObject().put("ok", true)); return;
                        case "/ai/write": json(out, new JSONObject().put("ok", true).put("text", ai.write(b))); return;
                        case "/ai/image": json(out, new JSONObject().put("ok", true).put("img", ai.generate(b.optString("prompt")))); return;
                        default: send(out, 404, "text/plain", bytes("없음")); return;
                    }
                }
                if (a.startsWith("/wait")) { // 웨이팅: 접수(카운터 · 웨이팅 태블릿) · 부르기 · 입장 · 취소
                    switch (a) {
                        case "/wait/add": { // 웨이팅 태블릿의 손님 접수는 by=kiosk(동의 · 번호 규칙), 카운터 직접 등록은 counter
                            String by = "wait".equals(role) && !b.optBoolean("staff") ? "kiosk" : "counter";
                            JSONObject r = waitJoined(store.addWaiting(b, by), b, by);
                            json(out, new JSONObject().put("ok", true).put("waiting", r).put("shop", store.waitBoard().optString("shop")));
                            return;
                        }
                        case "/wait/set": {
                            String stt = b.optString("status");
                            JSONObject e = store.setWaiting(b.optString("id"), stt);
                            String sent = "";
                            if ("called".equals(stt)) {
                                JSONObject st = store.adminView().getJSONObject("settings");
                                String ph = store.waitingPhone(e.optString("id"));
                                if (st.optBoolean("waitSms") && !ph.isEmpty()) { sent = smsSend(ph, store.waitText("call", e.optInt("no"), 0, e.optInt("people"))); store.waitSmsMark(e.optString("id"), "call", sent); }
                            }
                            if ("called".equals(stt) || "seated".equals(stt) || "canceled".equals(stt)) smsPre();
                            json(out, new JSONObject().put("ok", true).put("rev", store.rev()).put("sms", sent));
                            return;
                        }
                        case "/wait/tel": json(out, new JSONObject().put("ok", true).put("phone", store.waitingPhone(b.optString("id")))); return; // 메인만: 직접 전화 · 문자
                        case "/wait/unlock": { // 웨이팅 태블릿 직원 화면 비밀번호(카운터 설정 › 웨이팅). 0.8.5: 관리자 비밀번호도 통함, 5번 틀리면 1분 잠금
                            long now = System.currentTimeMillis();
                            if (now < waitLockUntil) throw new IllegalStateException("비밀번호를 여러 번 틀렸어요. " + ((waitLockUntil - now) / 1000 + 1) + "초 뒤에 다시 해 주세요");
                            String pin = store.adminView().getJSONObject("settings").optString("waitPin", "0000");
                            String in = b.optString("pin");
                            boolean ok = !in.isEmpty() && (pin.equals(in) || (store.ownerSet() && store.ownerCheck(in)));
                            if (!ok) {
                                if (++waitFails >= 5) { waitFails = 0; waitLockUntil = now + 60_000; }
                                throw new IllegalArgumentException("비밀번호가 맞지 않아요");
                            }
                            waitFails = 0;
                            json(out, new JSONObject().put("ok", true).put("defaultPin", "0000".equals(pin)));
                            return;
                        }
                        default: send(out, 404, "text/plain", bytes("없음")); return;
                    }
                }
                if (a.startsWith("/point/")) { // 0.8.5: 마일리지 적립 전용 화면(서브 기기 point) ↔ 메인 카운터
                    switch (a) {
                        case "/point/request": json(out, store.pointRequest(b.optString("pay")).put("ok", true)); return; // 메인만(서브는 위에서 막힘)
                        case "/point/pending": {
                            long known = parseLong(qs.get("rev"));
                            if (known > 0) store.waitChange(known, 20_000);
                            json(out, store.pointPending());
                            return;
                        }
                        case "/point/claim": json(out, store.pointClaim(b.optString("id"), b.optString("phone"), b.optBoolean("agree"))); return;
                        case "/point/cancel": store.pointCancel(b.optString("id")); json(out, new JSONObject().put("ok", true)); return;
                        default: send(out, 404, "text/plain", bytes("없음")); return;
                    }
                }
                if (a.startsWith("/member")) { // 마일리지(메인 전용 · 전화번호가 있어서)
                    switch (a) {
                        case "/member": json(out, store.memberLookup(qs.containsKey("phone") ? qs.get("phone") : b.optString("phone"))); return;
                        case "/members": json(out, store.members(qs.get("q"))); return;
                        case "/member/log": json(out, store.memberLog(qs.containsKey("id") ? qs.get("id") : b.optString("id"))); return;
                        case "/member/adjust": json(out, new JSONObject().put("ok", true).put("member", store.memberAdjust(b.optString("id"), b.optLong("delta"), b.optString("why")))); return;
                        case "/member/delete": store.memberDelete(b.optString("id")); json(out, new JSONObject().put("ok", true)); return;
                        default: send(out, 404, "text/plain", bytes("없음")); return;
                    }
                }
                if (a.equals("/clear") && b.has("pay")) { // 계산하기: 결제 방식 기록과 함께 비우기
                    JSONObject rec = store.clearTable(b.getInt("table"), b.getJSONObject("pay"));
                    json(out, new JSONObject().put("ok", true).put("rev", store.rev()).put("payment", rec == null ? JSONObject.NULL : rec));
                    return;
                }
                if (a.equals("/payments")) { json(out, store.payments(qs.get("day"))); return; } // 결제 기록 · 외상 목록(메인 전용)
                if (a.equals("/credit/settle") && "POST".equals(method)) { json(out, new JSONObject().put("ok", true).put("payment", store.settleCredit(b.optString("id"), b.optString("m")))); return; }
                switch (a) {
                    case "/status": store.setStatus(b.getString("id"), b.getString("status")); break;
                    case "/clear": store.clearTable(b.getInt("table")); break;
                    case "/call-done": store.doneCall(b.getString("id")); break;
                    case "/soldout": store.soldout(b.getString("id"), b.getBoolean("on")); break;
                    case "/menu": store.setMenu(b); break;
                    case "/settings": store.setSettings(b); break;
                    case "/reset": store.resetToday(); break;
                    default: send(out, 404, "text/plain", bytes("없음")); return;
                }
                json(out, new JSONObject().put("ok", true).put("rev", store.rev()));
                return;
            }

            // ----- 화면 파일 -----
            if (path.equals("/")) path = "/table.html";
            asset(out, path);
        } catch (IllegalArgumentException e) {
            send(out, 400, "application/json", bytes(new JSONObject().put("ok", false).put("error", e.getMessage()).toString()));
        } catch (IllegalStateException e) {
            send(out, 400, "application/json", bytes(new JSONObject().put("ok", false).put("error", e.getMessage()).toString()));
        } catch (org.json.JSONException e) {
            send(out, 400, "application/json", bytes(new JSONObject().put("ok", false).put("error", "요청 내용이 올바르지 않습니다").toString()));
        } catch (RuntimeException e) {
            send(out, 500, "application/json", bytes(new JSONObject().put("ok", false).put("error", "처리하지 못했어요: " + e.getClass().getSimpleName()).toString()));
        }
    }

    private void asset(OutputStream out, String path) throws IOException {
        if (path.contains("..")) { send(out, 404, "text/plain", bytes("없음")); return; }
        String name = path.startsWith("/") ? path.substring(1) : path;
        try (InputStream in = assets.open("web/" + name)) {
            send(out, 200, mime(name), readAll(in));
        } catch (IOException e) {
            send(out, 404, "text/plain; charset=utf-8", bytes("없음"));
        }
    }

    File soundDir() { File d = new File(imgDir.getParentFile(), "snd"); if (!d.isDirectory()) d.mkdirs(); return d; }

    private void customSound(OutputStream out, String name) throws IOException {
        if (!name.matches("[A-Za-z0-9_-]{1,40}\\.(mp3|wav|ogg|m4a|aac)")) { send(out, 404, "text/plain", bytes("없음")); return; }
        File f = new File(soundDir(), name);
        if (!f.isFile()) { send(out, 404, "text/plain", bytes("없음")); return; }
        try (InputStream in = new FileInputStream(f)) { send(out, 200, mime(name), readAll(in), "public, max-age=604800"); }
    }

    private void image(OutputStream out, String name) throws IOException {
        if (!name.matches("[A-Za-z0-9_-]{1,40}\\.jpg")) { send(out, 404, "text/plain", bytes("없음")); return; }
        File f = new File(imgDir, name);
        if (!f.isFile()) { send(out, 404, "text/plain", bytes("없음")); return; }
        try (InputStream in = new FileInputStream(f)) { send(out, 200, "image/jpeg", readAll(in), "public, max-age=604800"); }
    }

    // ---------- 작은 도구 ----------

    private static void json(OutputStream out, JSONObject o) throws IOException {
        send(out, 200, "application/json; charset=utf-8", bytes(o.toString()));
    }

    private static void send(OutputStream out, int code, String type, byte[] body) throws IOException {
        send(out, code, type, body, "no-store");
    }

    private static void send(OutputStream out, int code, String type, byte[] body, String cache) throws IOException {
        String head = "HTTP/1.1 " + code + " " + (code == 200 ? "OK" : code == 204 ? "No Content" : "Error") + "\r\n"
                + "Content-Type: " + type + "\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Cache-Control: " + cache + "\r\n"
                + "Access-Control-Allow-Origin: *\r\n"
                + "Access-Control-Allow-Headers: Content-Type, X-Key, X-Owner\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.UTF_8));
        out.write(body);
        out.flush();
    }

    private static String mime(String n) {
        if (n.endsWith(".html")) return "text/html; charset=utf-8";
        if (n.endsWith(".js")) return "text/javascript; charset=utf-8";
        if (n.endsWith(".css")) return "text/css; charset=utf-8";
        if (n.endsWith(".svg")) return "image/svg+xml";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".mp3")) return "audio/mpeg";
        if (n.endsWith(".wav")) return "audio/wav";
        if (n.endsWith(".ogg")) return "audio/ogg";
        if (n.endsWith(".m4a") || n.endsWith(".aac")) return "audio/mp4";
        return "application/octet-stream";
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 16384) break;
        }
        if (c < 0 && b.size() == 0) return null;
        return b.toString("UTF-8");
    }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
        return b.toByteArray();
    }

    private static Map<String, String> parseQuery(String q) {
        Map<String, String> m = new HashMap<>();
        for (String kv : q.split("&")) {
            int e = kv.indexOf('=');
            if (e <= 0) continue;
            try { m.put(URLDecoder.decode(kv.substring(0, e), "UTF-8"), URLDecoder.decode(kv.substring(e + 1), "UTF-8")); } catch (Exception ignored) { }
        }
        return m;
    }

    private static int parseInt(String v) { try { return Integer.parseInt(v); } catch (Exception e) { return 0; } }
    private static long parseLong(String v) { try { return Long.parseLong(v); } catch (Exception e) { return 0; } }
    private static String str(byte[] b) { return new String(b, StandardCharsets.UTF_8); }
    private static byte[] bytes(String s) { return s.getBytes(StandardCharsets.UTF_8); }
}
