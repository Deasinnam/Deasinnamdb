package com.daesinnam.munja;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 문자 내용을 보고 종류를 나누고, 카드·입출금 문자에서 금액·사용처를, 택배 문자에서 운송장 번호를 꺼냅니다.
 * 안드로이드 기능을 쓰지 않아 PC에서도 시험할 수 있습니다(tools/test).
 * 문자 모양은 회사마다 다르므로 짐작이 틀릴 수 있습니다. 그래서 엑셀에는 늘 원문을 함께 넣습니다.
 */
final class Parser {
    static final String PAY = "카드·입출금", PARCEL = "택배", OTP = "인증번호", AD = "광고", GENERAL = "일반";

    static final String APPROVE = "승인", CANCEL = "취소", IN = "입금", OUT = "출금", NOTICE = "안내";

    static final class Pay {
        String type = "", issuer = "", place = "", plan = "", foreign = "", account = "";
        Long amount, balance;
        /** 통장에서 실제로 나가거나 들어온 것 (카드 승인 · 안내는 아님) */
        boolean bank() { return amount != null && (IN.equals(type) || OUT.equals(type)); }
    }

    static final class Parcel { String carrier = "", number = "", state = ""; }

    private static Pattern p(String s) { return Pattern.compile(s); }

    private static final Pattern WEB = p("\\[\\s*(?:Web|WEB|web|국제|국외)\\s*발신\\s*\\]");
    private static final Pattern OTP_WORD = Pattern.compile(
            "인증\\s*(?:번호|코드)|확인\\s*코드|보안\\s*코드|일회용\\s*(?:비밀)?번호|\\bOTP\\b|(?:verification|security|login|confirmation) code|passcode", Pattern.CASE_INSENSITIVE);
    private static final Pattern OTP_NUM = p("(?<![\\d-])(?:\\d{4,8}|\\d{3}[- ]\\d{3})(?![\\d-])");
    private static final Pattern AD_WORD = p("\\(\\s*광고\\s*\\)|\\[\\s*광고\\s*\\]|무료\\s*(?:수신)?\\s*거부|수신\\s*거부\\s*(?::|080|\\d)");

    private static final String BANKS =
            "KB국민|국민|신한|삼성|현대|롯데|우리|하나|NH농협|농협|IBK기업|기업|씨티|카카오|토스|케이|SC제일|제일|수협|신협|새마을금고|우체국|부산|대구|iM|IM|광주|전북|경남|제주|산업|KB|NH|IBK|BC|비씨|SC|KEB|K";
    private static final Pattern ISSUER_FULL = p("(?:" + BANKS + ")\\s?(?:체크카드|신용카드|카드|은행|뱅크|체크|페이)|새마을금고|신협|수협|농협|우체국(?=.{0,12}(?:입금|출금))");
    private static final Pattern ISSUER_TAG = p("(?<![가-힣A-Za-z])(" + BANKS + ")(?=\\s*(?:\\]|\\)|\\(?[\\d*]{3,4}|승인|입금|출금|\\d{1,2}/\\d{1,2}))");

    private static final Pattern DATE = p("(?<!\\d)(?:\\d{2,4}[./-])?\\d{1,2}[./-]\\d{1,2}(?![\\d,.-])|(?<!\\d)\\d{1,2}월\\s*\\d{1,2}일");
    private static final Pattern CLOCK = p("(?<!\\d)\\d{1,2}:\\d{2}(?::\\d{2})?(?!\\d)");
    private static final Pattern BAL = p("(?:거래\\s*후\\s*)?잔액\\s*[:：]?\\s*(-?[\\d,]+)\\s*원?");
    private static final Pattern SIDE = p("(?:총\\s*)?(?:누적|잔여\\s*한도|잔여|이용\\s*한도|한도|이용\\s*가능|가능액|포인트|적립|수수료|할인)[가-힣()/\\d월]{0,10}?\\s*[:：]?\\s*-?\\d[\\d,]*\\s*(?:원|P|p|점)?");
    private static final Pattern WON = p("(?<![\\d,])(-?\\d{1,3}(?:,\\d{3})+|-?\\d+)\\s*원");
    private static final Pattern FOREIGN = p("(?:USD|US\\$|JPY|EUR|CNY|GBP|HKD|THB|VND|TWD|SGD|AUD|CAD|\\$|€|¥)\\s*\\d[\\d,]*(?:\\.\\d+)?|\\d[\\d,]*(?:\\.\\d+)?\\s*(?:USD|JPY|EUR|CNY|GBP|HKD|THB|VND|TWD|SGD|AUD|CAD|달러|엔(?![가-힣]))");
    private static final Pattern COMMA = p("(?<![\\d,*-])(\\d{1,3}(?:,\\d{3})+)(?![\\d,*-])");
    private static final Pattern LINE_NUM = Pattern.compile("^\\s*(\\d{1,9})\\s*$", Pattern.MULTILINE);
    private static final Pattern PLAN = p("일시불|(?:할부\\s*)?\\d{1,2}\\s*개월(?:\\s*할부)?|할부\\s*\\d{1,2}");

    private static final Pattern NOT_YET = p("거절|승인\\s*불가|한도\\s*초과|잔액\\s*부족|(?:결제|출금|입금|이체|납부|승인|인출)\\s*(?:예정|실패|요청|대기)|예정\\s*금액"
            + "|청구\\s*(?:금액|서|예정)|명세서|결제\\s*(?:금액|대금)\\s*안내|미납|연체"
            + "|입금\\s*(?:부탁|바랍|계좌|하실|하셔|해\\s*주|기한|확인\\s*중)|입금\\s*후|납부\\s*(?:안내|바랍|기한)");

    private static final Pattern NAME = p("(?<![가-힣])[가-힣]{1,2}[*＊○●]{1,3}[가-힣]{0,2}\\s*(?:님|고객님)?(?![가-힣*])");
    private static final Pattern ACCT = p("(?<![\\w가-힣])[\\d*xX-]{4,}(?![\\w가-힣])");
    private static final Pattern PAYWORD = p("(?<![가-힣])(?:체크|신용|카드|해외|국내|승인|취소|거절|출금|입금|이체|결제|사용|인출|송금|전자금융|스마트폰|스마트|자동|타행|당행|모바일|인터넷|폰|뱅킹|오픈|급여|금액|본인|거래|정상|안내|내역|고객)+"
            + "(?:되었습니다|되었어요|했습니다|했어요|완료|됨|님|이|을|를)?(?![가-힣])");

    private static final Pattern PARCEL_WORD = p("택배|운송장|송장\\s*번호|배송|배달\\s*(?:완료|출발|예정|중)|등기");
    private static final Pattern CARRIER = p("CJ\\s*대한통운|대한통운|한진택배|한진|롯데택배|롯데글로벌로지스|로젠택배|로젠|우체국|경동택배|대신택배|일양로지스|쿠팡|컬리|CU\\s*편의점택배|GS\\s*(?:25\\s*)?(?:편의점|반값)?택배|DHL|FedEx|UPS|EMS");
    private static final Pattern TRACK = p("(?:운송장|송장|등기)\\s*(?:번호)?\\s*[\\]):：]*\\s*(\\d[\\d -]{8,17}\\d)");
    private static final Pattern TRACK_BARE = p("(?<![\\d-])([1-9]\\d{9,13}|[1-9]\\d{3}-\\d{4}-\\d{4})(?![\\d-])");

    // 은행 문자는 대개 한 줄에 하나씩 적음: 날짜 / 출금 금액 / 잔액 / 내역 / 계좌 / 은행
    private static final Pattern BANK_LINE = Pattern.compile("^\\s*[가-힣]{0,6}(입금|출금)\\s*([\\d,]+)\\s*원?\\s*$", Pattern.MULTILINE);
    private static final Pattern OWN_LINE = Pattern.compile("^\\s*\\[?((?:" + BANKS + ")(?:은행|뱅크)?)\\]?\\s*$", Pattern.MULTILINE);
    private static final Pattern ACCOUNT = p("(?<![\\w가-힣,.:*-])[\\d*xX][\\d*xX-]{5,22}(?![\\w가-힣,:*-])");

    private Parser() { }

    /** 문자에 찍힌 계좌번호. 은행이 가린 자리(*)는 그대로 둠 */
    static String account(String t) {
        Matcher m = ACCOUNT.matcher(t);
        while (m.find()) {
            String x = m.group();
            String d = x.replaceAll("\\D", "");
            boolean hidden = x.indexOf('*') >= 0 || x.toLowerCase(java.util.Locale.ROOT).indexOf('x') >= 0;
            if (d.length() < (hidden ? 2 : 9) || DATE.matcher(x).matches()) continue;
            if (!hidden && x.matches("01\\d-?\\d{3,4}-?\\d{4}|0\\d{1,2}-\\d{3,4}-\\d{4}")) continue;   // 전화번호
            return x;
        }
        return "";
    }

    /** 한 줄에 하나씩 적힌 은행 문자에서 내역 줄. 날짜 · 금액 · 잔액 · 계좌 · 은행 줄을 뺀 첫 줄. 못 찾으면 null */
    private static String memo(String t, String account, boolean amountLine) {
        String[] lines = t.split("\n");
        if (lines.length < 4) return null;
        for (String line : lines) {
            String x = line.trim();
            if (x.isEmpty() || x.contains("잔액") || x.equals(account) || BANK_LINE.matcher(x).matches() || OWN_LINE.matcher(x).matches()) continue;
            if (!amountLine && x.matches("-?[\\d,]+\\s*원?")) continue;
            String y = CLOCK.matcher(DATE.matcher(x).replaceAll("")).replaceAll("");
            if (!y.equals(x)) y = y.replaceAll("^\\s*\\[[^\\]]*\\]|(?:" + BANKS + ")(?:은행|뱅크)?(?![가-힣])", "").replace(account.isEmpty() ? "\0" : account, "").trim();
            if (y.isEmpty() || PAYWORD.matcher(y).matches() || y.matches(NAME.pattern() + "|\\[[^\\]]*\\]|.*(?:입금|출금)\\s*[\\d,]+\\s*원?.*")) continue;
            return y.length() > 40 ? y.substring(0, 40) : y;
        }
        return null;
    }

    static void classify(Msg m) {
        String t = (m.subject + "\n" + m.body).replace('\u00a0', ' ').replace("\r", "");
        m.pay = null; m.parcel = null;
        if (m.sent) { m.cat = GENERAL; return; }   // 내가 쓴 문자는 나누지 않음
        String clean = WEB.matcher(t).replaceAll(" ").trim();
        if (OTP_WORD.matcher(clean).find() && OTP_NUM.matcher(clean).find()) { m.cat = OTP; return; }
        if (AD_WORD.matcher(clean).find()) { m.cat = AD; return; }
        Pay pay = pay(t, clean);
        if (pay != null) { m.cat = PAY; m.pay = pay; return; }
        if (PARCEL_WORD.matcher(clean.replaceAll("무료\\s*배송", "")).find()) { m.cat = PARCEL; m.parcel = parcel(clean); return; }
        m.cat = GENERAL;
    }

    private static Long num(String s) {
        try { return Long.parseLong(s.replace(",", "")); } catch (NumberFormatException e) { return null; }
    }

    private static int at(String s, String re) {
        Matcher m = p(re).matcher(s);
        return m.find() ? m.start() : Integer.MAX_VALUE;
    }

    static Pay pay(String raw, String t) {
        int in = at(t, "입금|환급"), out = at(t, "출금|이체|인출|송금"), ok = at(t, "승인|결제|사용"), no = at(t, "취소");
        if (Math.min(Math.min(in, out), Math.min(ok, no)) == Integer.MAX_VALUE) return null;

        Pay r = new Pay();
        // 은행 이름만 적힌 줄이 있으면 그것이 보낸 은행 (내역에 "○○카드"가 있어도 헷갈리지 않게 맨 먼저)
        Matcher m = OWN_LINE.matcher(t);
        while (m.find()) r.issuer = m.group(1);
        m = ISSUER_FULL.matcher(t);
        if (!r.issuer.isEmpty()) { /* 이미 찾음 */ }
        else if (m.find()) r.issuer = m.group().replaceAll("\\s", "");
        
        m = BAL.matcher(t);
        boolean bal = m.find();
        if (bal) r.balance = num(m.group(1));
        boolean running = bal || t.contains("누적");
        boolean stamp = DATE.matcher(t).find() || CLOCK.matcher(t).find();
        m = PLAN.matcher(t);
        boolean plan = m.find();
        if (plan) r.plan = m.group().replaceAll("\\s", "");

        // "우리" · "하나"처럼 평소에도 쓰는 짧은 이름은 단체 발송이거나 잔액 등이 있을 때만 은행으로 봄
        if (r.issuer.isEmpty() && (running || plan || WEB.matcher(raw).find())) {
            m = ISSUER_TAG.matcher(t);
            if (m.find()) r.issuer = m.group(1);
        }

        // 카드사·은행이 보낸 것이라는 근거가 있을 때만 (친구가 "5만원 입금했어"라고 보낸 것은 일반 문자)
        boolean bank = !r.issuer.isEmpty();
        if (!(running || plan || bank)) return null;
        if (!(running || plan || stamp || (WEB.matcher(raw).find() && bank))) return null;

        r.account = account(t);
        m = BANK_LINE.matcher(t);
        if (bal && m.find()) {
            r.type = m.group(1); r.amount = num(m.group(2));
            String x = memo(t, r.account, true);
            r.place = x != null ? x : place(BANK_LINE.matcher(BAL.matcher(t).replaceAll("\n")).replaceAll("\n"));
            return r.amount == null ? null : r;
        }

        // 누적 · 잔액처럼 이번 금액이 아닌 숫자를 먼저 지움
        String s = SIDE.matcher(BAL.matcher(t).replaceAll("\n")).replaceAll("\n");
        m = WON.matcher(s);
        if (m.find()) { r.amount = num(m.group(1)); s = cut(s, m); }
        else {
            m = FOREIGN.matcher(s);
            if (m.find()) { r.foreign = m.group().trim(); s = cut(s, m); }
            else {
                m = COMMA.matcher(s);
                boolean f = m.find();
                if (!f) { m = LINE_NUM.matcher(s); f = m.find(); }
                if (!f) return null;
                r.amount = num(m.group(1)); s = cut(s, m);
            }
        }
        if (r.amount != null && r.amount < 0) { r.amount = -r.amount; if (ok != Integer.MAX_VALUE) no = 0; }

        if (NOT_YET.matcher(t).find()) r.type = NOTICE;
        else if (no != Integer.MAX_VALUE) r.type = CANCEL;
        else if (in != Integer.MAX_VALUE && in < out && (ok == Integer.MAX_VALUE || in < ok)) {
            if (!(stamp || bal)) return null;    // 쇼핑몰의 "입금 확인" 안내 등
            r.type = IN;
        } else if (out != Integer.MAX_VALUE && (ok == Integer.MAX_VALUE || out < ok)) r.type = OUT;
        else r.type = APPROVE;

        String x = bal && r.bank() ? memo(t, r.account, false) : null;
        r.place = x != null ? x : place(s);
        return r;
    }

    private static String cut(String s, Matcher m) { return s.substring(0, m.start()) + "\n" + s.substring(m.end()); }

    /** 날짜 · 이름 · 카드 번호 같은 정해진 조각을 모두 지우고 남은 말 = 사용처 (날짜 뒤에 있는 것을 먼저) */
    private static String place(String s) {
        s = s.replaceAll("^\\s*\\[[^\\]\\n]{1,20}\\]", "\n");
        s = DATE.matcher(s).replaceAll("\n\u0002\n");
        s = CLOCK.matcher(s).replaceAll("\n\u0002\n");
        s = PLAN.matcher(s).replaceAll("\n");
        s = NAME.matcher(s).replaceAll("\n");
        s = p("(?:" + BANKS + ")\\s?(?:체크카드|신용카드|카드|은행|뱅크|체크)?\\s*[\\(\\[]?[\\d*]{3,4}[\\)\\]]?(?=\\s|승인|취소|거절|체크|출금|입금|사용|$)").matcher(s).replaceAll("\n");
        s = ACCT.matcher(s).replaceAll("\n");
        s = p("(?<![가-힣A-Za-z])(?:" + BANKS + ")\\s?(?:체크카드|신용카드|카드|은행|뱅크)(?![가-힣])").matcher(s).replaceAll("\n");
        s = p("(?<![가-힣A-Za-z])(?:" + BANKS + ")(?:카드|은행)?(?=(?:승인|취소|출금|입금|사용|결제))").matcher(s).replaceAll("\n");
        s = PAYWORD.matcher(s).replaceAll("\n");
        List<String> before = new ArrayList<>(), after = new ArrayList<>();
        boolean seen = false;
        for (String x : s.split("\n")) {
            if (x.contains("\u0002")) { seen = true; continue; }
            x = x.replaceAll("^[\\s:,./|·\\-)\\]]+|[\\s:,./|·\\-(\\[]+$", "").trim();
            if (x.replaceAll("[^가-힣A-Za-z]", "").length() < 2) continue;
            if (x.matches("(?:" + BANKS + ")|고객님?|합계|전월|당월")) continue;
            (seen ? after : before).add(x);
        }
        String r = !after.isEmpty() ? after.get(0) : before.isEmpty() ? "" : before.get(before.size() - 1);
        return r.length() > 40 ? r.substring(0, 40) : r;
    }

    static Parcel parcel(String t) {
        Parcel r = new Parcel();
        Matcher m = CARRIER.matcher(t);
        if (m.find()) r.carrier = m.group().replaceAll("\\s", "");
        m = TRACK.matcher(t);
        if (m.find()) r.number = m.group(1).trim();
        else { m = TRACK_BARE.matcher(t); if (m.find()) r.number = m.group(1); }
        if (p("(?:배송|배달|전달)\\s*(?:이|을|를)?\\s*(?:완료|하였|했|되었)|문\\s*앞에?\\s*(?:놓|두|보관)").matcher(t).find()) r.state = "배송 완료";
        else if (p("배송\\s*예정|배달\\s*예정|방문\\s*예정|도착\\s*예정|오늘\\s*배송|배송\\s*출발|배달\\s*출발").matcher(t).find()) r.state = "배송 예정";
        else if (p("발송|출고|배송\\s*(?:중|시작)|집화").matcher(t).find()) r.state = "보냄";
        else if (p("접수|주문").matcher(t).find()) r.state = "접수";
        return r;
    }
}
