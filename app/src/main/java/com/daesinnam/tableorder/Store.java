package com.daesinnam.tableorder;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

/**
 * 카운터(사장님 기기)가 가진 가게 정보 · 메뉴 · 주문 · 직원 호출. 모두 이 기기 안의 파일 하나(state.json)에 저장합니다.
 * 바뀔 때마다 rev가 하나씩 올라가고, 기다리던 화면(주문 목록)이 바로 깨어납니다.
 */
final class Store {
    private final File file;
    private JSONObject s;
    private long rev = 1;

    Store(File dir) {
        file = new File(dir, "state.json");
        try {
            s = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        } catch (Exception e) {
            s = sample();
            save();
        }
        ensure();
    }

    // ---------- 읽기 ----------

    synchronized long rev() { return rev; }

    /** 기다리기: rev가 바뀌거나 시간이 지나면 돌아옴 */
    synchronized long waitChange(long known, long ms) {
        long end = System.currentTimeMillis() + ms;
        while (rev == known) {
            long left = end - System.currentTimeMillis();
            if (left <= 0) break;
            try { wait(left); } catch (InterruptedException e) { break; }
        }
        return rev;
    }

    /** 테이블 주문기가 보는 것: 가게 이름 · 메뉴(숨긴 것 빼고) · 이 테이블의 오늘 주문 */
    synchronized JSONObject tableView(int table) throws JSONException {
        JSONObject o = new JSONObject();
        JSONObject st = s.getJSONObject("settings");
        o.put("rev", rev);
        o.put("shop", st.optString("shop"));
        o.put("tables", st.optInt("tables", 8));
        o.put("notice", st.optString("notice"));
        o.put("skin", skin(st.optString("skin")));
        o.put("categories", s.getJSONArray("categories"));
        JSONArray items = new JSONArray();
        JSONArray all = s.getJSONArray("items");
        for (int i = 0; i < all.length(); i++) {
            JSONObject it = all.getJSONObject(i);
            if (!it.optBoolean("hidden")) items.put(it);
        }
        o.put("items", items);
        JSONArray mine = new JSONArray();
        JSONArray orders = s.getJSONArray("orders");
        for (int i = 0; i < orders.length(); i++) {
            JSONObject od = orders.getJSONObject(i);
            if (od.optInt("table") == table && !od.optBoolean("paid") && !"canceled".equals(od.optString("status"))) mine.put(od);
        }
        o.put("orders", mine);
        // QR 결제: 사장님이 등록한 결제 수단(켜 둔 것만) + 이 테이블의 결제 확인 요청 상태
        JSONArray pays = new JSONArray(), all2 = st.optJSONArray("pay");
        for (int i = 0; all2 != null && i < all2.length(); i++) if (all2.getJSONObject(i).optBoolean("on", true)) pays.put(all2.getJSONObject(i));
        o.put("pay", pays);
        o.put("payCounter", st.optBoolean("payCounter", true));
        o.put("payReq", s.getJSONObject("payReq").optJSONObject(String.valueOf(table)));
        return o;
    }

    /** 카운터 화면이 보는 것: 전부 + 오늘 매출 */
    synchronized JSONObject adminView() throws JSONException {
        JSONObject o = new JSONObject(s.toString());
        o.remove("seq");
        o.remove("sales"); // 매출 기록은 따로(/api/admin/sales) — 주문판이 가볍게
        o.remove("purchases"); // 매입 · 관리자 비밀번호는 관리자 비밀번호를 아는 사람만(/api/admin/books)
        o.remove("owner");
        o.remove("payments"); // 결제 기록은 따로(/api/admin/payments)
        long cs = 0;
        int cn = 0;
        JSONArray pays = s.getJSONArray("payments");
        for (int i = 0; i < pays.length(); i++) { JSONObject cd = pays.getJSONObject(i).optJSONObject("credit"); if (cd != null && !cd.optBoolean("settled")) { cs += creditOf(pays.getJSONObject(i)); cn++; } }
        o.put("creditSum", cs).put("creditCount", cn);
        o.put("ownerSet", s.optJSONObject("owner") != null && !s.optJSONObject("owner").optString("hash").isEmpty());
        o.put("ownerCode", s.optJSONObject("owner") != null && !s.optJSONObject("owner").optString("rhash").isEmpty());
        o.put("rev", rev);
        long sum = 0;
        int cnt = 0;
        String today = today();
        JSONArray orders = s.getJSONArray("orders");
        for (int i = 0; i < orders.length(); i++) {
            JSONObject od = orders.getJSONObject(i);
            if (today.equals(od.optString("day")) && !"canceled".equals(od.optString("status"))) { sum += od.optLong("total") - od.optLong("discount"); cnt++; }
        }
        o.put("todaySales", sum);
        o.put("todayCount", cnt);
        return o;
    }

    // ---------- 손님(테이블) ----------

    /** 주문 넣기. 값은 카운터 메뉴에서 다시 계산합니다(테이블이 보낸 가격은 믿지 않음). */
    synchronized JSONObject placeOrder(JSONObject req) throws JSONException {
        int table = req.optInt("table", 0);
        int maxT = s.getJSONObject("settings").optInt("tables", 8);
        if (table < 1 || table > Math.max(maxT, 1) + 50) throw new IllegalArgumentException("테이블 번호가 올바르지 않습니다");
        JSONArray want = req.optJSONArray("items");
        if (want == null || want.length() == 0) throw new IllegalArgumentException("담은 메뉴가 없습니다");
        JSONArray lines = new JSONArray();
        long total = 0;
        for (int i = 0; i < want.length() && i < 60; i++) {
            JSONObject w = want.getJSONObject(i);
            JSONObject it = item(w.optString("id"));
            int qty = Math.max(1, Math.min(99, w.optInt("qty", 1)));
            if (it == null || it.optBoolean("hidden")) throw new IllegalArgumentException("메뉴가 바뀌었습니다. 다시 담아 주세요");
            if (it.optBoolean("soldout")) throw new IllegalArgumentException(it.optString("name") + "은(는) 지금 품절입니다");
            long price = it.optLong("price");
            lines.put(new JSONObject().put("id", it.optString("id")).put("name", it.optString("name")).put("price", price).put("qty", qty));
            total += price * qty;
        }
        rollDay();
        String okey = clip(req.optString("key"), 40);
        if (!okey.isEmpty()) { // 같은 주문을 두 번 눌렀거나 다시 보낸 경우: 처음 주문을 그대로 돌려줌
            JSONArray os = s.getJSONArray("orders");
            for (int i = os.length() - 1; i >= 0 && i >= os.length() - 200; i--) {
                JSONObject o = os.getJSONObject(i);
                if (okey.equals(o.optString("key")) && o.optInt("table") == table) return o;
            }
        }
        JSONObject seq = s.getJSONObject("seq");
        int no = seq.optInt("no", 0) + 1;
        seq.put("no", no);
        JSONObject od = new JSONObject()
                .put("id", UUID.randomUUID().toString().substring(0, 8))
                .put("no", no)
                .put("table", table)
                .put("items", lines)
                .put("total", total)
                .put("note", clip(req.optString("note"), 120))
                .put("key", okey)
                .put("status", "new")
                .put("paid", false)
                .put("time", System.currentTimeMillis())
                .put("day", today());
        s.getJSONArray("orders").put(od);
        changed();
        return od;
    }

    synchronized JSONObject call(JSONObject req) throws JSONException {
        int table = req.optInt("table", 0);
        if (table < 1) throw new IllegalArgumentException("테이블 번호가 올바르지 않습니다");
        JSONObject c = new JSONObject()
                .put("id", UUID.randomUUID().toString().substring(0, 8))
                .put("table", table)
                .put("what", clip(req.optString("what", "직원 호출"), 40))
                .put("time", System.currentTimeMillis());
        s.getJSONArray("calls").put(c);
        changed();
        return c;
    }

    // ---------- 사장님(카운터) ----------

    synchronized void setStatus(String id, String status) throws JSONException {
        if (!"new".equals(status) && !"cooking".equals(status) && !"done".equals(status) && !"canceled".equals(status)) throw new IllegalArgumentException("상태가 올바르지 않습니다");
        JSONObject od = order(id);
        if (od == null) throw new IllegalArgumentException("주문을 찾지 못했습니다");
        od.put("status", status);
        changed();
    }

    /** 결제 끝: 그 테이블의 주문을 모두 결제 완료로(목록에서 내려감, 매출에는 남음) */
    synchronized void clearTable(int table) throws JSONException { clearTable(table, null); }

    static final String[] PAY_METHODS = {"card", "cash", "transfer", "easy", "credit", "voucher", "etc"};

    static String payName(String m) {
        switch (m) {
            case "card": return "카드";
            case "cash": return "현금";
            case "transfer": return "계좌이체";
            case "easy": return "간편결제";
            case "credit": return "외상";
            case "voucher": return "상품권";
            default: return "기타";
        }
    }

    /**
     * 계산하기: 그 테이블의 주문을 결제 완료로 바꾸고, pay(결제 방식 기록)가 있으면 결제 기록을 남김.
     * 결제 방식은 「기록」만 해요(카드 승인 · 현금영수증 발급은 카드 단말기 · 홈택스에서).
     * pay = {discount, parts:[{m, amount}], inst, cashReceipt:{kind, no}, credit:{name, phone}, received, memo, car}
     */
    synchronized JSONObject clearTable(int table, JSONObject pay) throws JSONException {
        JSONArray orders = s.getJSONArray("orders");
        java.util.ArrayList<JSONObject> mine = new java.util.ArrayList<>();
        long total = 0;
        for (int i = 0; i < orders.length(); i++) {
            JSONObject od = orders.getJSONObject(i);
            if (od.optInt("table") == table && !od.optBoolean("paid") && !"canceled".equals(od.optString("status"))) { mine.add(od); total += od.optLong("total") - od.optLong("discount"); }
        }
        JSONObject rec = null;
        if (pay != null && !mine.isEmpty()) {
            long disc = Math.max(0, Math.min(total, pay.optLong("discount")));
            long due = total - disc;
            JSONArray in = pay.optJSONArray("parts"), parts = new JSONArray();
            long sum = 0;
            for (int i = 0; in != null && i < in.length() && i < 8; i++) {
                JSONObject p = in.getJSONObject(i);
                String m = p.optString("m");
                if (!java.util.Arrays.asList(PAY_METHODS).contains(m)) m = "etc";
                long a = p.optLong("amount");
                if (a <= 0) continue;
                parts.put(new JSONObject().put("m", m).put("name", payName(m)).put("amount", a));
                sum += a;
            }
            if (parts.length() == 0 && due > 0) { parts.put(new JSONObject().put("m", "etc").put("name", "기타").put("amount", due)); sum = due; }
            if (sum != due) throw new IllegalArgumentException("결제 금액 합계(" + String.format(Locale.KOREA, "%,d", sum) + "원)가 받을 금액(" + String.format(Locale.KOREA, "%,d", due) + "원)과 달라요");
            // 메뉴 줄(같은 메뉴 · 같은 값은 한 줄로)
            JSONObject byKey = new JSONObject();
            JSONArray lines = new JSONArray();
            for (JSONObject od : mine) {
                JSONArray ls = od.optJSONArray("items");
                for (int j = 0; ls != null && j < ls.length(); j++) {
                    JSONObject l = ls.getJSONObject(j);
                    String k = l.optString("name") + "|" + l.optLong("price");
                    JSONObject e = byKey.optJSONObject(k);
                    if (e == null) { e = new JSONObject().put("name", l.optString("name")).put("price", l.optLong("price")).put("qty", 0); byKey.put(k, e); lines.put(e); }
                    e.put("qty", e.optInt("qty") + l.optInt("qty"));
                }
            }
            JSONArray nos = new JSONArray();
            for (JSONObject od : mine) nos.put(od.optInt("no"));
            rec = new JSONObject().put("id", UUID.randomUUID().toString().substring(0, 10)).put("time", System.currentTimeMillis()).put("day", today())
                    .put("table", table).put("orders", nos).put("items", lines).put("total", total).put("discount", disc).put("paid", due).put("parts", parts);
            if (pay.optInt("inst") > 1) rec.put("inst", Math.min(36, pay.optInt("inst")));
            JSONObject cr = pay.optJSONObject("cashReceipt");
            if (cr != null && cr.optString("kind").matches("income|expense")) rec.put("cashReceipt", new JSONObject().put("kind", cr.optString("kind")).put("no", clip(cr.optString("no").replaceAll("[^0-9-]", ""), 20)));
            JSONObject cd = pay.optJSONObject("credit");
            boolean hasCredit = false;
            for (int i = 0; i < parts.length(); i++) if ("credit".equals(parts.getJSONObject(i).optString("m"))) hasCredit = true;
            if (hasCredit) {
                String who = cd == null ? "" : clip(cd.optString("name").trim(), 20);
                if (who.isEmpty()) throw new IllegalArgumentException("외상은 누구인지 이름을 적어 주세요");
                rec.put("credit", new JSONObject().put("name", who).put("phone", cd == null ? "" : clip(cd.optString("phone"), 20)).put("settled", false));
            }
            if (pay.optLong("received") > 0) rec.put("received", pay.optLong("received")).put("change", Math.max(0, pay.optLong("received") - cashOf(parts)));
            if (!pay.optString("memo").trim().isEmpty()) rec.put("memo", clip(pay.optString("memo").trim(), 60));
            if (!pay.optString("car").trim().isEmpty()) rec.put("car", clip(pay.optString("car").trim(), 16));
            if (disc > 0) { JSONObject last = mine.get(mine.size() - 1); last.put("discount", last.optLong("discount") + disc); }
            s.getJSONArray("payments").put(rec);
            prunePayments();
        }
        for (JSONObject od : mine) od.put("paid", true);
        for (int i = 0; i < orders.length(); i++) { JSONObject od = orders.getJSONObject(i); if (od.optInt("table") == table) od.put("paid", true); }
        s.getJSONObject("payReq").remove(String.valueOf(table)); // 결제 확인 요청도 끝
        changed();
        return rec;
    }

    private static long cashOf(JSONArray parts) {
        long c = 0;
        for (int i = 0; i < parts.length(); i++) if ("cash".equals(parts.optJSONObject(i).optString("m"))) c += parts.optJSONObject(i).optLong("amount");
        return c;
    }

    /** 결제 기록은 400일, 다 받지 않은 외상은 계속 남김 */
    private void prunePayments() throws JSONException {
        String cut = new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(new Date(System.currentTimeMillis() - 400L * 24 * 3600 * 1000));
        JSONArray a = s.getJSONArray("payments"), keep = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject p = a.getJSONObject(i);
            JSONObject cd = p.optJSONObject("credit");
            if (p.optString("day").compareTo(cut) >= 0 || (cd != null && !cd.optBoolean("settled"))) keep.put(p);
        }
        s.put("payments", keep);
    }

    /** 결제 기록(그날) + 아직 받지 않은 외상 */
    synchronized JSONObject payments(String day) throws JSONException {
        if (day == null || !day.matches("\\d{4}-\\d{2}-\\d{2}")) day = today();
        JSONArray a = s.getJSONArray("payments"), list = new JSONArray(), credits = new JSONArray();
        JSONObject methods = new JSONObject();
        long creditSum = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject p = a.getJSONObject(i);
            if (day.equals(p.optString("day"))) {
                list.put(p);
                JSONArray ps = p.optJSONArray("parts");
                for (int j = 0; ps != null && j < ps.length(); j++) { String n = ps.getJSONObject(j).optString("name"); methods.put(n, methods.optLong(n) + ps.getJSONObject(j).optLong("amount")); }
            }
            JSONObject cd = p.optJSONObject("credit");
            if (cd != null && !cd.optBoolean("settled")) { credits.put(p); creditSum += creditOf(p); }
        }
        return new JSONObject().put("ok", true).put("day", day).put("today", today()).put("list", list).put("methods", methods).put("credits", credits).put("creditSum", creditSum);
    }

    static long creditOf(JSONObject p) {
        long c = 0;
        JSONArray ps = p.optJSONArray("parts");
        for (int j = 0; ps != null && j < ps.length(); j++) if ("credit".equals(ps.optJSONObject(j).optString("m"))) c += ps.optJSONObject(j).optLong("amount");
        return c;
    }

    /** 외상 받음: 받은 방식과 시간을 남김(매출은 판 날에 이미 들어가 있음) */
    synchronized JSONObject settleCredit(String id, String method) throws JSONException {
        JSONArray a = s.getJSONArray("payments");
        for (int i = 0; i < a.length(); i++) {
            JSONObject p = a.getJSONObject(i);
            if (!id.equals(p.optString("id")) || p.optJSONObject("credit") == null) continue;
            JSONObject cd = p.getJSONObject("credit");
            if (cd.optBoolean("settled")) throw new IllegalArgumentException("이미 받은 외상이에요");
            String m = java.util.Arrays.asList(PAY_METHODS).contains(method) && !"credit".equals(method) ? method : "etc";
            cd.put("settled", true).put("settledAt", System.currentTimeMillis()).put("settledBy", payName(m));
            changed();
            return p;
        }
        throw new IllegalArgumentException("외상 기록을 찾지 못했어요");
    }

    /** 손님이 「보냈어요」 · 「카운터에서 결제할게요」를 누름 → 카운터에 확인 요청(금액은 카운터가 다시 계산) */
    synchronized JSONObject payRequest(JSONObject req) throws JSONException {
        int table = req.optInt("table", 0);
        if (table < 1) throw new IllegalArgumentException("테이블 번호가 올바르지 않습니다");
        long amount = 0;
        JSONArray orders = s.getJSONArray("orders");
        for (int i = 0; i < orders.length(); i++) {
            JSONObject od = orders.getJSONObject(i);
            if (od.optInt("table") == table && !od.optBoolean("paid") && !"canceled".equals(od.optString("status"))) amount += od.optLong("total");
        }
        if (amount <= 0) throw new IllegalArgumentException("결제할 주문이 없어요");
        String method = clip(req.optString("method", "카운터"), 20);
        JSONObject pr = new JSONObject().put("method", method).put("amount", amount).put("time", System.currentTimeMillis()).put("counter", req.optBoolean("counter"));
        s.getJSONObject("payReq").put(String.valueOf(table), pr);
        String won = String.format(Locale.KOREA, "%,d원", amount);
        s.getJSONArray("calls").put(new JSONObject().put("id", UUID.randomUUID().toString().substring(0, 8)).put("table", table)
                .put("what", req.optBoolean("counter") ? "💳 카운터에서 결제할게요 · " + won : "💳 " + method + "로 " + won + " 보냈어요 · 입금 확인").put("time", System.currentTimeMillis()).put("pay", true));
        changed();
        return pr;
    }

    synchronized void doneCall(String id) throws JSONException {
        JSONArray calls = s.getJSONArray("calls");
        JSONArray keep = new JSONArray();
        for (int i = 0; i < calls.length(); i++) if (!id.equals(calls.getJSONObject(i).optString("id"))) keep.put(calls.get(i));
        s.put("calls", keep);
        changed();
    }

    synchronized void soldout(String id, boolean on) throws JSONException {
        JSONObject it = item(id);
        if (it == null) throw new IllegalArgumentException("메뉴를 찾지 못했습니다");
        it.put("soldout", on);
        changed();
    }

    /** 메뉴 전체 바꾸기(분류 + 메뉴) */
    synchronized void setMenu(JSONObject m) throws JSONException {
        JSONArray cats = m.getJSONArray("categories"), items = m.getJSONArray("items");
        JSONArray c2 = new JSONArray(), i2 = new JSONArray();
        for (int i = 0; i < cats.length() && i < 40; i++) {
            JSONObject c = cats.getJSONObject(i);
            c2.put(new JSONObject().put("id", nz(c.optString("id"))).put("name", clip(c.optString("name"), 20)));
        }
        for (int i = 0; i < items.length() && i < 300; i++) {
            JSONObject it = items.getJSONObject(i);
            i2.put(new JSONObject()
                    .put("id", nz(it.optString("id")))
                    .put("cat", it.optString("cat"))
                    .put("name", clip(it.optString("name"), 40))
                    .put("desc", clip(it.optString("desc"), 80))
                    .put("price", Math.max(0, Math.min(10_000_000, it.optLong("price"))))
                    .put("img", it.optString("img").startsWith("/img/") ? it.optString("img") : "")
                    .put("soldout", it.optBoolean("soldout"))
                    .put("hidden", it.optBoolean("hidden"))
                    .put("best", it.optBoolean("best")));
        }
        s.put("categories", c2);
        s.put("items", i2);
        changed();
    }

    synchronized void setSettings(JSONObject in) throws JSONException {
        JSONObject st = s.getJSONObject("settings");
        if (in.has("shop")) st.put("shop", clip(in.optString("shop"), 30));
        if (in.has("tables")) st.put("tables", Math.max(1, Math.min(99, in.optInt("tables", 8))));
        if (in.has("notice")) st.put("notice", clip(in.optString("notice"), 80));
        if (in.has("sound")) st.put("sound", in.optBoolean("sound", true));
        if (in.has("skin")) st.put("skin", skin(in.optString("skin")));
        if (in.has("bell")) st.put("bell", bell(in.optString("bell")));
        if (in.has("bellRepeat")) st.put("bellRepeat", Math.max(1, Math.min(3, in.optInt("bellRepeat", 2))));
        if (in.has("bellCustom")) { String c = in.optString("bellCustom"); st.put("bellCustom", c.matches("/sndc/[A-Za-z0-9_-]{1,40}\\.(mp3|wav|ogg|m4a|aac)") ? c : ""); }
        if (in.has("bellRemind")) st.put("bellRemind", in.optBoolean("bellRemind", true));
        if (in.has("payCounter")) st.put("payCounter", in.optBoolean("payCounter", true));
        if (in.has("pay")) { // QR 결제 수단: 송금 QR 링크 · QR 사진 · 계좌
            JSONArray src = in.optJSONArray("pay"), out = new JSONArray();
            for (int i = 0; src != null && i < src.length() && i < 8; i++) {
                JSONObject m = src.getJSONObject(i);
                String link = m.optString("link").trim();
                if (!link.isEmpty() && !link.matches("(?i)https?://\\S{3,300}")) throw new IllegalArgumentException("결제 링크는 https:// 로 시작하는 주소여야 해요");
                String img = m.optString("img");
                out.put(new JSONObject().put("id", m.optString("id").isEmpty() ? UUID.randomUUID().toString().substring(0, 8) : clip(m.optString("id"), 12))
                        .put("type", m.optString("type").matches("kakao|naver|bank|zero|other") ? m.optString("type") : "other") // 토스아이디 송금은 서비스 종료
                        .put("name", clip(m.optString("name"), 16)).put("link", link).put("img", img.startsWith("/img/") ? img : "")
                        .put("bank", clip(m.optString("bank"), 16)).put("account", clip(m.optString("account"), 30)).put("holder", clip(m.optString("holder"), 16))
                        .put("on", m.optBoolean("on", true)));
            }
            st.put("pay", out);
        }
        if (in.has("parkHours")) st.put("parkHours", Math.max(0, Math.min(24, in.optDouble("parkHours", 1))));
        if (in.has("parkNote")) st.put("parkNote", clip(in.optString("parkNote"), 60));
        if (in.has("bizNo")) st.put("bizNo", clip(in.optString("bizNo").replaceAll("[^0-9-]", ""), 14));
        if (in.has("shopTel")) st.put("shopTel", clip(in.optString("shopTel").replaceAll("[^0-9-]", ""), 16));
        if (in.has("shopAddr")) st.put("shopAddr", clip(in.optString("shopAddr"), 50));
        if (in.has("bellCustomName")) st.put("bellCustomName", clip(in.optString("bellCustomName"), 40));
        changed();
    }

    synchronized void resetToday() throws JSONException {
        archive(today()); // 어제까지 기록은 남기고
        s.getJSONObject("sales").remove(today()); // 오늘 것만 지움
        s.put("orders", new JSONArray());
        s.put("calls", new JSONArray());
        s.put("payReq", new JSONObject());
        JSONArray pk = new JSONArray(), pa = s.getJSONArray("payments");
        for (int i = 0; i < pa.length(); i++) if (!today().equals(pa.getJSONObject(i).optString("day"))) pk.put(pa.get(i));
        s.put("payments", pk);
        s.getJSONObject("seq").put("no", 0);
        changed();
    }

    // ---------- 안쪽 ----------

    private JSONObject item(String id) throws JSONException {
        JSONArray a = s.getJSONArray("items");
        for (int i = 0; i < a.length(); i++) if (id.equals(a.getJSONObject(i).optString("id"))) return a.getJSONObject(i);
        return null;
    }

    private JSONObject order(String id) throws JSONException {
        JSONArray a = s.getJSONArray("orders");
        for (int i = 0; i < a.length(); i++) if (id.equals(a.getJSONObject(i).optString("id"))) return a.getJSONObject(i);
        return null;
    }

    /** 날이 바뀌면 주문 번호를 1부터, 이틀 지난 주문은 지움 */
    private void rollDay() throws JSONException {
        String t = today();
        JSONObject seq = s.getJSONObject("seq");
        if (!t.equals(seq.optString("day"))) {
            seq.put("day", t);
            seq.put("no", 0);
            JSONArray keep = new JSONArray(), orders = s.getJSONArray("orders");
            archive(t); // 지난 날의 매출을 하루 요약으로 남김(주문은 지워져도 매출 기록은 유지)
            long cut = System.currentTimeMillis() - 2L * 24 * 3600 * 1000;
            for (int i = 0; i < orders.length(); i++) {
                JSONObject od = orders.getJSONObject(i);
                if (od.optLong("time") >= cut && !(od.optBoolean("paid") && !t.equals(od.optString("day")))) keep.put(od);
            }
            s.put("orders", keep);
        }
    }

    // ---------- 매출 ----------

    /** 주문 목록에서 날짜별 요약(취소 제외): 건수 · 합계 · 메뉴별 수량/금액 · 시간대별 금액 */
    private static JSONObject summarize(JSONArray orders, String day) throws JSONException {
        long total = 0, disc = 0;
        int count = 0;
        long[] hours = new long[24];
        JSONObject items = new JSONObject();
        java.util.Calendar cal = java.util.Calendar.getInstance();
        for (int i = 0; i < orders.length(); i++) {
            JSONObject od = orders.getJSONObject(i);
            if (!day.equals(od.optString("day")) || "canceled".equals(od.optString("status"))) continue;
            count++;
            long net = od.optLong("total") - od.optLong("discount"); // 계산할 때 할인한 만큼 뺌
            total += net;
            disc += od.optLong("discount");
            cal.setTimeInMillis(od.optLong("time"));
            hours[cal.get(java.util.Calendar.HOUR_OF_DAY)] += net;
            JSONArray ls = od.optJSONArray("items");
            for (int j = 0; ls != null && j < ls.length(); j++) {
                JSONObject l = ls.getJSONObject(j);
                String n = l.optString("name");
                JSONObject it = items.optJSONObject(n);
                if (it == null) { it = new JSONObject().put("qty", 0).put("amount", 0); items.put(n, it); }
                it.put("qty", it.optInt("qty") + l.optInt("qty"));
                it.put("amount", it.optLong("amount") + l.optLong("price") * l.optInt("qty"));
            }
        }
        JSONArray h = new JSONArray();
        for (long v : hours) h.put(v);
        return new JSONObject().put("count", count).put("total", total).put("discount", disc).put("items", items).put("hours", h);
    }

    /** 오늘(except)이 아닌 날들의 매출을 sales에 저장. 400일 넘은 기록은 정리 */
    private void archive(String except) throws JSONException {
        JSONObject sales = s.getJSONObject("sales");
        JSONArray orders = s.getJSONArray("orders");
        java.util.HashSet<String> days = new java.util.HashSet<>();
        for (int i = 0; i < orders.length(); i++) days.add(orders.getJSONObject(i).optString("day"));
        for (String d : days) if (!d.isEmpty() && !d.equals(except)) sales.put(d, summarize(orders, d));
        String cut = new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(new Date(System.currentTimeMillis() - 400L * 24 * 3600 * 1000));
        java.util.ArrayList<String> old = new java.util.ArrayList<>();
        for (java.util.Iterator<String> k = sales.keys(); k.hasNext(); ) { String d = k.next(); if (d.compareTo(cut) < 0) old.add(d); }
        for (String d : old) sales.remove(d);
    }

    /** 매출 보기: month = "2026-11". 날짜별 합계 + 그 달 메뉴 순위 + 고른 날(day)의 자세한 내용 */
    synchronized JSONObject sales(String month, String day) throws JSONException {
        String t = today();
        if (month == null || !month.matches("\\d{4}-\\d{2}")) month = t.substring(0, 7);
        if (day == null || !day.matches("\\d{4}-\\d{2}-\\d{2}")) day = t;
        JSONObject sales = s.getJSONObject("sales"), orders = null;
        JSONArray os = s.getJSONArray("orders");
        java.util.HashSet<String> live = new java.util.HashSet<>(); // 아직 주문이 남아 있는 날은 주문에서 바로 계산(가장 정확)
        for (int i = 0; i < os.length(); i++) live.add(os.getJSONObject(i).optString("day"));
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(Integer.parseInt(month.substring(0, 4)), Integer.parseInt(month.substring(5, 7)) - 1, 1);
        int last = c.getActualMaximum(java.util.Calendar.DAY_OF_MONTH);
        JSONArray days = new JSONArray();
        long mTotal = 0;
        int mCount = 0, open = 0;
        JSONObject mItems = new JSONObject();
        for (int d = 1; d <= last; d++) {
            String key = month + "-" + (d < 10 ? "0" : "") + d;
            JSONObject sm = live.contains(key) ? summarize(os, key) : sales.optJSONObject(key);
            long tot = sm == null ? 0 : sm.optLong("total");
            int cnt = sm == null ? 0 : sm.optInt("count");
            days.put(new JSONObject().put("day", key).put("total", tot).put("count", cnt));
            mTotal += tot;
            mCount += cnt;
            if (cnt > 0) open++;
            JSONObject its = sm == null ? null : sm.optJSONObject("items");
            if (its != null) for (java.util.Iterator<String> k = its.keys(); k.hasNext(); ) {
                String n = k.next();
                JSONObject a = its.getJSONObject(n), m = mItems.optJSONObject(n);
                if (m == null) { m = new JSONObject().put("qty", 0).put("amount", 0); mItems.put(n, m); }
                m.put("qty", m.optInt("qty") + a.optInt("qty")).put("amount", m.optLong("amount") + a.optLong("amount"));
            }
        }
        JSONObject dsum = live.contains(day) ? summarize(os, day) : sales.optJSONObject(day);
        if (dsum == null) dsum = summarize(new JSONArray(), day);
        // 지난달 합계(비교용)
        c.add(java.util.Calendar.MONTH, -1);
        String pm = new SimpleDateFormat("yyyy-MM", Locale.KOREA).format(c.getTime());
        long prev = 0;
        for (java.util.Iterator<String> k = sales.keys(); k.hasNext(); ) { String d = k.next(); if (d.startsWith(pm) && !live.contains(d)) prev += sales.getJSONObject(d).optLong("total"); }
        for (String d : live) if (d.startsWith(pm)) prev += summarize(os, d).optLong("total");
        return new JSONObject().put("ok", true).put("today", t).put("month", month).put("days", days)
                .put("monthTotal", mTotal).put("monthCount", mCount).put("openDays", open).put("monthItems", mItems).put("prevMonthTotal", prev)
                .put("day", day).put("daySummary", dsum).put("dayMethods", payments(day).getJSONObject("methods"));
    }

    private void changed() {
        rev++;
        save();
        notifyAll();
    }

    private void save() {
        try {
            File tmp = new File(file.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(s.toString().getBytes(StandardCharsets.UTF_8)); }
            if (!tmp.renameTo(file)) Files.write(file.toPath(), s.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }

    private void ensure() {
        try {
            if (!s.has("settings")) s.put("settings", new JSONObject());
            for (String k : new String[]{"categories", "items", "orders", "calls"}) if (!s.has(k)) s.put(k, new JSONArray());
            if (!s.has("sales")) s.put("sales", new JSONObject());
            if (!s.has("payReq")) s.put("payReq", new JSONObject());
            if (!s.has("purchases")) s.put("purchases", new JSONArray());
            if (!s.has("payments")) s.put("payments", new JSONArray());
            if (!s.has("seq")) s.put("seq", new JSONObject().put("no", 0).put("day", today()));
            JSONObject st = s.getJSONObject("settings");
            if (!st.has("shop")) st.put("shop", "우리 가게");
            if (!st.has("tables")) st.put("tables", 8);
            if (!st.has("skin")) st.put("skin", "premium");
            if (!st.has("bell")) st.put("bell", "dingdong");
            if (!st.has("bellRepeat")) st.put("bellRepeat", 2); // 처음 설치 · 이전 버전 모두 기본 스킨부터(메뉴 · 주문은 그대로)
        } catch (JSONException ignored) {
        }
    }

    /** 스킨: premium(기본) · cafe(카페) · korean(한식). 모르는 값은 기본으로 */
    /** 알림벨: dingdong(기본) · bell · chime · beep · custom(사장님이 올린 소리) */
    static String bell(String v) { return v != null && v.matches("bell|chime|beep|custom") ? v : "dingdong"; }

    static String skin(String v) { return "cafe".equals(v) || "korean".equals(v) ? v : "premium"; }

    static String today() { return new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(new Date()); }

    private static String clip(String v, int n) { v = v == null ? "" : v.trim(); return v.length() > n ? v.substring(0, n) : v; }

    private static String nz(String id) { return id == null || id.isEmpty() ? UUID.randomUUID().toString().substring(0, 8) : clip(id, 24); }

    /** 처음 켜면 바로 써 볼 수 있는 예시 메뉴(카페) — 메뉴 관리에서 지우고 바꾸면 됩니다 */
    private static JSONObject sample() {
        try {
            JSONObject o = new JSONObject();
            o.put("settings", new JSONObject().put("shop", "덜누름 카페").put("tables", 8).put("sound", true).put("skin", "premium").put("notice", "주문 후 자리에서 기다려 주세요"));
            o.put("categories", new JSONArray()
                    .put(new JSONObject().put("id", "coffee").put("name", "커피"))
                    .put(new JSONObject().put("id", "drink").put("name", "음료"))
                    .put(new JSONObject().put("id", "dessert").put("name", "디저트")));
            String[][] m = {
                    {"americano", "coffee", "아메리카노", "4500", "고소한 원두로 진하게", "1"},
                    {"latte", "coffee", "카페라떼", "5000", "부드러운 우유 거품", "0"},
                    {"vanilla", "coffee", "바닐라라떼", "5500", "달콤한 바닐라", "0"},
                    {"coldbrew", "coffee", "콜드브루", "5000", "12시간 천천히 내린", "0"},
                    {"ade", "drink", "자몽에이드", "6000", "상큼한 자몽과 탄산", "1"},
                    {"tea", "drink", "유자차", "5000", "따뜻하게", "0"},
                    {"choco", "drink", "초코라떼", "5500", "진한 초콜릿", "0"},
                    {"cake", "dessert", "치즈케이크", "6500", "꾸덕한 뉴욕 치즈", "1"},
                    {"croffle", "dessert", "크로플", "5000", "버터 크루아상 와플", "0"},
                    {"cookie", "dessert", "쿠키", "3000", "초코칩", "0"},
            };
            JSONArray items = new JSONArray();
            for (String[] r : m) items.put(new JSONObject().put("id", r[0]).put("cat", r[1]).put("name", r[2]).put("price", Long.parseLong(r[3])).put("desc", r[4]).put("img", "").put("soldout", false).put("hidden", false).put("best", "1".equals(r[5])));
            o.put("items", items);
            o.put("orders", new JSONArray());
            o.put("calls", new JSONArray());
            o.put("sales", new JSONObject());
            o.put("payReq", new JSONObject());
            o.put("purchases", new JSONArray());
            o.put("seq", new JSONObject().put("no", 0).put("day", today()));
            return o;
        } catch (JSONException e) {
            return new JSONObject();
        }
    }
    // ---------- 관리자 비밀번호(매출 · 매입 · 이윤 보기) ----------

    static String hash(String salt, String pw) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest((salt + ":" + pw).getBytes(StandardCharsets.UTF_8));
            for (int i = 0; i < 2000; i++) d = md.digest(d);
            StringBuilder b = new StringBuilder();
            for (byte x : d) b.append(String.format(Locale.ROOT, "%02x", x));
            return b.toString();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    synchronized boolean ownerSet() {
        JSONObject o = s.optJSONObject("owner");
        return o != null && !o.optString("hash").isEmpty();
    }

    synchronized boolean ownerCheck(String pw) {
        JSONObject o = s.optJSONObject("owner");
        if (o == null || pw == null || pw.isEmpty()) return false;
        return java.security.MessageDigest.isEqual(hash(o.optString("salt"), pw).getBytes(StandardCharsets.UTF_8), o.optString("hash").getBytes(StandardCharsets.UTF_8));
    }

    /** 관리자 비밀번호 정하기 · 바꾸기. 이미 있으면 지금 비밀번호(old)가 맞아야 함.
     *  복구 코드가 아직 없으면 새로 만들어 돌려줌(한 번만 보여 줌), 있으면 그대로 두고 "" */
    synchronized String ownerSetPw(String old, String pw) throws JSONException {
        if (ownerSet() && !ownerCheck(old)) throw new IllegalArgumentException("지금 쓰는 관리자 비밀번호가 맞지 않아요");
        checkPw(pw);
        JSONObject prev = s.optJSONObject("owner");
        JSONObject o = newOwner(pw);
        String code = "";
        if (prev != null && !prev.optString("rhash").isEmpty()) o.put("rsalt", prev.optString("rsalt")).put("rhash", prev.optString("rhash")).put("rat", prev.optLong("rat"));
        else code = putCode(o);
        s.put("owner", o);
        changed();
        return code;
    }

    /** 복구 코드가 있는지(설정 화면 안내용) */
    synchronized boolean ownerHasCode() {
        JSONObject o = s.optJSONObject("owner");
        return o != null && !o.optString("rhash").isEmpty();
    }

    /** 복구 코드 새로 만들기(지금 비밀번호 필요). 예전 코드는 더 이상 안 통함 */
    synchronized String ownerNewCode(String pw) throws JSONException {
        if (!ownerSet()) throw new IllegalArgumentException("관리자 비밀번호를 먼저 정해 주세요");
        if (!ownerCheck(pw)) throw new IllegalArgumentException("관리자 비밀번호가 맞지 않아요");
        String code = putCode(s.getJSONObject("owner"));
        changed();
        return code;
    }

    /** 복구 코드가 맞는지 */
    synchronized boolean ownerCodeCheck(String code) {
        JSONObject o = s.optJSONObject("owner");
        String c = normCode(code);
        if (o == null || o.optString("rhash").isEmpty() || c.length() != 8) return false;
        return java.security.MessageDigest.isEqual(hash(o.optString("rsalt"), c).getBytes(StandardCharsets.UTF_8), o.optString("rhash").getBytes(StandardCharsets.UTF_8));
    }

    /** 비밀번호를 잊었을 때: 복구 코드가 맞으면 새 비밀번호로. 쓴 복구 코드는 버리고 새 코드를 돌려줌 */
    synchronized String ownerRecover(String code, String pw) throws JSONException {
        if (!ownerCodeCheck(code)) throw new IllegalArgumentException("복구 코드가 맞지 않아요");
        return ownerForceSet(pw);
    }

    /** 지금 비밀번호 없이 새로 정하기(복구 코드 · 이 기기 화면 잠금 확인을 거친 뒤에만 부름). 새 복구 코드를 돌려줌 */
    synchronized String ownerForceSet(String pw) throws JSONException {
        checkPw(pw);
        JSONObject o = newOwner(pw);
        String code = putCode(o);
        s.put("owner", o);
        changed();
        return code;
    }

    private static void checkPw(String pw) {
        if (pw == null || !pw.matches("[0-9]{4,8}|.{6,32}")) throw new IllegalArgumentException("관리자 비밀번호는 숫자 4~8자리, 또는 글자 섞어 6자 이상으로 정해 주세요");
    }

    private static JSONObject newOwner(String pw) throws JSONException {
        String salt = java.util.UUID.randomUUID().toString().replace("-", "");
        return new JSONObject().put("salt", salt).put("hash", hash(salt, pw)).put("at", System.currentTimeMillis());
    }

    // 헷갈리는 글자(0 · O · 1 · I · L)는 빼고 8자리: 「ABCD-2345」
    private static final String CODE_CHARS = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";

    private static String putCode(JSONObject o) throws JSONException {
        java.security.SecureRandom r = new java.security.SecureRandom();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 8; i++) b.append(CODE_CHARS.charAt(r.nextInt(CODE_CHARS.length())));
        String rsalt = java.util.UUID.randomUUID().toString().replace("-", "");
        o.put("rsalt", rsalt).put("rhash", hash(rsalt, b.toString())).put("rat", System.currentTimeMillis());
        return b.substring(0, 4) + "-" + b.substring(4);
    }

    static String normCode(String code) {
        return code == null ? "" : code.toUpperCase(Locale.ROOT).replaceAll("[^0-9A-Z]", "");
    }

    // ---------- 매입(재료 · 물품 구입) ----------

    /** 매입 한 건 넣기 · 고치기(id가 있으면 고침) */
    synchronized JSONObject purchase(JSONObject b) throws JSONException {
        String day = b.optString("day");
        if (!day.matches("\\d{4}-\\d{2}-\\d{2}")) throw new IllegalArgumentException("날짜를 골라 주세요");
        long amount = b.optLong("amount", -1);
        if (amount <= 0 || amount > 1_000_000_000L) throw new IllegalArgumentException("금액을 넣어 주세요");
        String item = b.optString("item").trim();
        if (item.isEmpty()) throw new IllegalArgumentException("무엇을 샀는지 적어 주세요");
        JSONObject p = new JSONObject()
                .put("day", day).put("item", cut(item, 40)).put("vendor", cut(b.optString("vendor").trim(), 30))
                .put("cat", cut(b.optString("cat", "재료").trim().isEmpty() ? "재료" : b.optString("cat").trim(), 12))
                .put("amount", amount).put("memo", cut(b.optString("memo").trim(), 80)).put("at", System.currentTimeMillis());
        JSONArray a = s.getJSONArray("purchases");
        String id = b.optString("id");
        if (!id.isEmpty()) {
            for (int i = 0; i < a.length(); i++) if (id.equals(a.getJSONObject(i).optString("id"))) { p.put("id", id); a.put(i, p); changed(); return p; }
            throw new IllegalArgumentException("고칠 매입 기록을 찾지 못했어요");
        }
        p.put("id", "p" + Long.toString(System.currentTimeMillis(), 36) + Integer.toString((int) (Math.random() * 1296), 36));
        a.put(p);
        // 3년 넘은 매입 기록은 정리
        String cutDay = new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(new Date(System.currentTimeMillis() - 3L * 366 * 24 * 3600 * 1000));
        JSONArray keep = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optString("day").compareTo(cutDay) >= 0) keep.put(a.getJSONObject(i));
        s.put("purchases", keep);
        changed();
        return p;
    }

    synchronized void deletePurchase(String id) throws JSONException {
        JSONArray a = s.getJSONArray("purchases"), keep = new JSONArray();
        boolean hit = false;
        for (int i = 0; i < a.length(); i++) { if (a.getJSONObject(i).optString("id").equals(id)) hit = true; else keep.put(a.getJSONObject(i)); }
        if (!hit) throw new IllegalArgumentException("지울 매입 기록을 찾지 못했어요");
        s.put("purchases", keep);
        changed();
    }

    private static String cut(String v, int n) { return v.length() > n ? v.substring(0, n) : v; }

    /** 장부: 그 달의 날짜별 매출 · 매입 · 이윤, 매입 목록, 분류별 매입, 지난달 비교 */
    synchronized JSONObject books(String month) throws JSONException {
        JSONObject sl = sales(month, null);
        month = sl.getString("month");
        JSONArray all = s.getJSONArray("purchases"), list = new JSONArray();
        java.util.HashMap<String, Long> byDay = new java.util.HashMap<>();
        JSONObject cats = new JSONObject();
        long pTotal = 0, prevP = 0;
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(Integer.parseInt(month.substring(0, 4)), Integer.parseInt(month.substring(5, 7)) - 2, 1);
        String pm = new SimpleDateFormat("yyyy-MM", Locale.KOREA).format(c.getTime());
        for (int i = 0; i < all.length(); i++) {
            JSONObject p = all.getJSONObject(i);
            String d = p.optString("day");
            long a = p.optLong("amount");
            if (d.startsWith(pm)) prevP += a;
            if (!d.startsWith(month)) continue;
            list.put(new JSONObject(p.toString()));
            pTotal += a;
            byDay.put(d, (byDay.containsKey(d) ? byDay.get(d) : 0) + a);
            String cat = p.optString("cat", "재료");
            cats.put(cat, cats.optLong(cat) + a);
        }
        JSONArray days = new JSONArray(), sd = sl.getJSONArray("days");
        for (int i = 0; i < sd.length(); i++) {
            JSONObject d = sd.getJSONObject(i);
            long sale = d.optLong("total"), buy = byDay.containsKey(d.getString("day")) ? byDay.get(d.getString("day")) : 0;
            days.put(new JSONObject().put("day", d.getString("day")).put("sales", sale).put("count", d.optInt("count")).put("purchases", buy).put("profit", sale - buy));
        }
        long sTotal = sl.optLong("monthTotal"), prevS = sl.optLong("prevMonthTotal");
        return new JSONObject().put("ok", true).put("today", sl.getString("today")).put("month", month).put("days", days)
                .put("sales", sTotal).put("purchases", pTotal).put("profit", sTotal - pTotal)
                .put("prevSales", prevS).put("prevPurchases", prevP).put("prevProfit", prevS - prevP)
                .put("list", list).put("cats", cats).put("count", sl.optInt("monthCount"));
    }

}
