package com.daesinnam.munja;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** 고른 문자들을 엑셀 시트들로 나눠 담습니다. msgs 는 최근 것부터. */
final class Report {
    static final String BLUE = "2F55C8", ORANGE = "D9622B";
    private static final int T = Xlsx.TEXT, W = Xlsx.WRAP, D = Xlsx.TIME, M = Xlsx.MONEY, DAY = Xlsx.DAY;

    private Report() { }

    /** 문자 전체 정리: 문자 목록 + 입출금 + 카드 + 합계 + 그래프 + 택배 + 상대별 */
    static List<Xlsx.Sheet> build(List<Msg> msgs) {
        Xlsx.Sheet all = new Xlsx.Sheet("문자 목록",
                new String[]{"번호", "날짜·시간", "이름", "전화번호", "받음/보냄", "분류", "제목", "내용", "첨부"},
                new int[]{7, 18, 16, 16, 11, 13, 20, 70, 7}, new int[]{T, D, T, T, T, T, W, W, T});
        Xlsx.Sheet card = new Xlsx.Sheet("카드 사용",
                new String[]{"날짜·시간", "월", "구분", "카드사", "사용처", "금액(원)", "외화", "할부", "문자 원문"},
                new int[]{18, 10, 8, 15, 26, 14, 14, 10, 70}, new int[]{D, T, T, T, T, M, T, T, W});
        Xlsx.Sheet parcel = new Xlsx.Sheet("택배",
                new String[]{"날짜·시간", "택배사", "상태", "운송장 번호", "보낸 번호", "문자 원문"},
                new int[]{18, 14, 12, 20, 16, 70}, new int[]{D, T, T, T, T, W});
        Xlsx.Sheet who = new Xlsx.Sheet("상대별",
                new String[]{"이름", "전화번호", "받은 문자", "보낸 문자", "마지막 문자"},
                new int[]{20, 18, 12, 12, 18}, new int[]{T, T, M, M, D});

        Map<String, Object[]> people = new LinkedHashMap<>();
        int n = 0;
        for (Msg m : msgs) {
            Xlsx.Date when = new Xlsx.Date(m.time);
            all.rows.add(new Object[]{++n, when, m.name, m.number, m.sent ? "보냄" : "받음", m.cat, m.subject, m.body, m.attachments > 0 ? m.attachments : null});
            if (m.pay != null && !m.pay.bank()) {
                Parser.Pay p = m.pay;
                card.rows.add(new Object[]{when, month(m.time), p.type, p.issuer, p.place, p.amount, p.foreign, p.plan, m.body});
            }
            if (m.parcel != null)
                parcel.rows.add(new Object[]{when, m.parcel.carrier, m.parcel.state, m.parcel.number, m.number, m.body});
            Object[] w = people.get(m.number);
            if (w == null) people.put(m.number, w = new Object[]{m.name, m.number, 0L, 0L, when});
            int k = m.sent ? 3 : 2;
            w[k] = (Long) w[k] + 1;
            if (((Xlsx.Date) w[4]).ms < m.time) w[4] = when;
        }

        List<Xlsx.Sheet> out = new ArrayList<>();
        out.add(all);
        bank(msgs, card.rows.isEmpty() ? null : card, out);
        if (!parcel.rows.isEmpty()) out.add(parcel);
        who.rows.addAll(people.values());
        Collections.sort(who.rows, (a, b) -> Long.compare((Long) b[2] + (Long) b[3], (Long) a[2] + (Long) a[3]));
        out.add(who);
        return out;
    }

    /** 입금 · 출금만 정리 */
    static List<Xlsx.Sheet> buildBank(List<Msg> msgs) {
        List<Xlsx.Sheet> out = new ArrayList<>();
        bank(msgs, null, out);
        return out;
    }

    private static String month(long t) { return new SimpleDateFormat("yyyy-MM", Locale.KOREA).format(new java.util.Date(t)); }

    private static void bank(List<Msg> msgs, Xlsx.Sheet card, List<Xlsx.Sheet> out) {
        Xlsx.Sheet book = new Xlsx.Sheet("입출금 내역",
                new String[]{"날짜", "시간", "출금(원)", "입금(원)", "잔액(원)", "내역", "은행", "계좌번호"},
                new int[]{13, 9, 16, 16, 17, 30, 12, 24}, new int[]{DAY, Xlsx.CLOCK, M, M, M, Xlsx.MEMO, T, T});
        SimpleDateFormat ymd = new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA);
        Map<String, long[]> days = new LinkedHashMap<>();        // 출금 건수, 출금, 입금 건수, 입금, 마지막 잔액(-1 = 모름), 시각
        TreeMap<String, long[]> months = new TreeMap<>();        // 출금, 입금, 승인, 취소
        Set<String> accounts = new HashSet<>();
        long outSum = 0, inSum = 0;
        for (int i = msgs.size() - 1; i >= 0; i--) {             // 통장처럼 오래된 것부터
            Msg m = msgs.get(i);
            if (m.pay == null || m.pay.amount == null) continue;
            Parser.Pay p = m.pay;
            long[] mo = months.get(month(m.time));
            if (mo == null) mo = new long[4];
            if (p.bank()) {
                boolean in = Parser.IN.equals(p.type);
                book.rows.add(new Object[]{new Xlsx.Part(m.time, true), new Xlsx.Part(m.time, false), in ? null : p.amount, in ? p.amount : null, p.balance, p.place, p.issuer, p.account});
                String k = ymd.format(new java.util.Date(m.time));
                long[] d = days.get(k);
                if (d == null) days.put(k, d = new long[]{0, 0, 0, 0, -1, m.time});
                d[in ? 2 : 0]++; d[in ? 3 : 1] += p.amount;
                if (p.balance != null) d[4] = p.balance;
                mo[in ? 1 : 0] += p.amount;
                if (in) inSum += p.amount; else outSum += p.amount;
                accounts.add(p.issuer + p.account);
            } else if (card == null) continue;
            else if (Parser.APPROVE.equals(p.type)) mo[2] += p.amount;
            else if (Parser.CANCEL.equals(p.type)) mo[3] += p.amount;
            else continue;
            months.put(month(m.time), mo);
        }
        boolean any = !book.rows.isEmpty();
        Xlsx.Sheet daily = null;
        if (any) {
            int last = book.rows.size() + 1;
            book.total = new Object[]{"합계", "", new Xlsx.Formula("SUM(C2:C" + last + ")", outSum), new Xlsx.Formula("SUM(D2:D" + last + ")", inSum), null, null, null, null};
            out.add(book);
            daily = daily(days, last, accounts.size() == 1, outSum, inSum);
            out.add(daily);
        }
        if (card != null) out.add(card);
        if (months.isEmpty()) return;
        Xlsx.Sheet monthly = monthly(months, any ? book.rows.size() + 1 : 0, card == null ? 0 : card.rows.size() + 1);
        out.add(monthly);
        if (!any) return;
        Xlsx.Sheet g = new Xlsx.Sheet("그래프", new String[0], new int[0], new int[0]);
        g.charts.add(chart("일별 출금 · 입금", daily, new int[]{2, 4}, false));
        g.charts.add(chart("월별 출금 · 입금", monthly, new int[]{1, 2}, false));
        if (accounts.size() == 1 && daily.rows.size() > 1 && daily.head.length > 6) g.charts.add(chart("하루 끝 잔액", daily, new int[]{6}, true));
        out.add(g);
    }

    private static Xlsx.Chart chart(String title, Xlsx.Sheet from, int[] cols, boolean line) {
        Xlsx.Chart c = new Xlsx.Chart();
        c.title = title; c.from = from; c.cols = cols; c.line = line;
        c.names = new String[cols.length];
        for (int i = 0; i < cols.length; i++) c.names[i] = from.head[cols[i]];
        c.colors = line ? new String[]{BLUE} : new String[]{ORANGE, BLUE};
        return c;
    }

    /** 일별 합계. 수식이라 입출금 내역의 금액을 고치면 따라 바뀝니다. 잔액은 계좌가 하나일 때만 뜻이 있어 그때만 넣음 */
    private static Xlsx.Sheet daily(Map<String, long[]> days, int last, boolean one, long outSum, long inSum) {
        String[] head = {"날짜", "출금 건수", "출금", "입금 건수", "입금", "차액(입금-출금)", "하루 끝 잔액"};
        int[] width = {13, 11, 16, 11, 16, 17, 17}, style = {DAY, M, M, M, M, M, M};
        int n = one ? 7 : 6;
        Xlsx.Sheet s = new Xlsx.Sheet("일별 합계", java.util.Arrays.copyOf(head, n), java.util.Arrays.copyOf(width, n), java.util.Arrays.copyOf(style, n));
        String q = "'입출금 내역'!", date = q + "$A$2:$A$" + last, o = q + "$C$2:$C$" + last, i = q + "$D$2:$D$" + last;
        int r = 1;
        long c1 = 0, c2 = 0;
        for (long[] d : days.values()) {
            r++;
            c1 += d[0]; c2 += d[2];
            Object[] row = {new Xlsx.Part(d[5], true), new Xlsx.Formula("COUNTIFS(" + date + ",A" + r + "," + o + ",\">0\")", d[0]), new Xlsx.Formula("SUMIFS(" + o + "," + date + ",A" + r + ")", d[1]),
                    new Xlsx.Formula("COUNTIFS(" + date + ",A" + r + "," + i + ",\">0\")", d[2]), new Xlsx.Formula("SUMIFS(" + i + "," + date + ",A" + r + ")", d[3]),
                    new Xlsx.Formula("E" + r + "-C" + r, d[3] - d[1]), d[4] < 0 ? null : d[4]};
            s.rows.add(java.util.Arrays.copyOf(row, n));
        }
        s.total = java.util.Arrays.copyOf(new Object[]{"합계", sum('B', r, c1), sum('C', r, outSum), sum('D', r, c2), sum('E', r, inSum), sum('F', r, inSum - outSum), null}, n);
        return s;
    }

    private static Xlsx.Formula sum(char c, int r, long v) { return new Xlsx.Formula("SUM(" + c + "2:" + c + r + ")", v); }

    private static Xlsx.Sheet monthly(TreeMap<String, long[]> months, int book, int card) {
        List<String> head = new ArrayList<>(Collections.singletonList("월"));
        if (book > 0) Collections.addAll(head, "출금", "입금", "차액(입금-출금)");
        if (card > 0) Collections.addAll(head, "카드 승인", "카드 취소", "카드 순사용");
        int n = head.size();
        int[] width = new int[n], style = new int[n];
        for (int i = 0; i < n; i++) { width[i] = i == 0 ? 12 : 17; style[i] = i == 0 ? T : M; }
        Xlsx.Sheet s = new Xlsx.Sheet("월별 합계", head.toArray(new String[0]), width, style);
        long[] sum = new long[n];
        int r = 1;
        for (Map.Entry<String, long[]> e : months.entrySet()) {
            r++;
            long[] a = e.getValue();
            Object[] row = new Object[n];
            row[0] = e.getKey();
            int c = 1;
            if (book > 0) {
                row[c++] = bankMonth('C', r, book, a[0]); row[c++] = bankMonth('D', r, book, a[1]);
                row[c++] = new Xlsx.Formula("C" + r + "-B" + r, a[1] - a[0]);
            }
            if (card > 0) {
                String x = Xlsx.col(c), y = Xlsx.col(c + 1);
                row[c++] = cardMonth(r, card, Parser.APPROVE, a[2]); row[c++] = cardMonth(r, card, Parser.CANCEL, a[3]);
                row[c++] = new Xlsx.Formula(x + r + "-" + y + r, a[2] - a[3]);
            }
            for (int i = 1; i < n; i++) sum[i] += ((Xlsx.Formula) row[i]).value;
            s.rows.add(row);
        }
        s.total = new Object[n];
        s.total[0] = "합계";
        for (int i = 1; i < n; i++) s.total[i] = sum((char) ('A' + i), r, sum[i]);
        return s;
    }

    private static Xlsx.Formula bankMonth(char c, int r, int last, long v) {
        String q = "'입출금 내역'!", d = q + "$A$2:$A$" + last, first = "DATE(LEFT($A" + r + ",4),RIGHT($A" + r + ",2),1)";
        return new Xlsx.Formula("SUMIFS(" + q + "$" + c + "$2:$" + c + "$" + last + "," + d + ",\">=\"&" + first + "," + d + ",\"<\"&EDATE(" + first + ",1))", v);
    }

    private static Xlsx.Formula cardMonth(int r, int last, String type, long v) {
        String q = "'카드 사용'!";
        return new Xlsx.Formula("SUMIFS(" + q + "$F$2:$F$" + last + "," + q + "$B$2:$B$" + last + ",$A" + r + "," + q + "$C$2:$C$" + last + ",\"" + type + "\")", v);
    }
}
