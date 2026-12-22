package com.daesinnam.munja;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** 고른 문자들을 엑셀 시트들로 나눠 담습니다. */
final class Report {
    private Report() { }

    static List<Xlsx.Sheet> build(List<Msg> msgs) {
        final int T = Xlsx.TEXT, W = Xlsx.WRAP, D = Xlsx.TIME, M = Xlsx.MONEY;
        SimpleDateFormat ym = new SimpleDateFormat("yyyy-MM", Locale.KOREA);

        Xlsx.Sheet all = new Xlsx.Sheet("문자 목록",
                new String[]{"번호", "날짜·시간", "이름", "전화번호", "받음/보냄", "분류", "제목", "내용", "첨부"},
                new int[]{7, 18, 16, 16, 11, 13, 20, 70, 7}, new int[]{T, D, T, T, T, T, W, W, T});
        Xlsx.Sheet pay = new Xlsx.Sheet("카드·입출금",
                new String[]{"날짜·시간", "월", "구분", "카드사·은행", "사용처·상대", "금액(원)", "외화", "할부", "잔액(원)", "문자 원문"},
                new int[]{18, 10, 8, 15, 26, 14, 14, 10, 15, 70}, new int[]{D, T, T, T, T, M, T, T, M, W});
        Xlsx.Sheet parcel = new Xlsx.Sheet("택배",
                new String[]{"날짜·시간", "택배사", "상태", "운송장 번호", "보낸 번호", "문자 원문"},
                new int[]{18, 14, 12, 20, 16, 70}, new int[]{D, T, T, T, T, W});
        Xlsx.Sheet who = new Xlsx.Sheet("상대별",
                new String[]{"이름", "전화번호", "받은 문자", "보낸 문자", "마지막 문자"},
                new int[]{20, 18, 12, 12, 18}, new int[]{T, T, M, M, D});

        TreeMap<String, long[]> months = new TreeMap<>();
        Map<String, Object[]> people = new LinkedHashMap<>();
        int n = 0;
        for (Msg m : msgs) {
            Xlsx.Date when = new Xlsx.Date(m.time);
            all.rows.add(new Object[]{++n, when, m.name, m.number, m.sent ? "보냄" : "받음", m.cat, m.subject, m.body, m.attachments > 0 ? m.attachments : null});
            if (m.pay != null) {
                String month = ym.format(new java.util.Date(m.time));
                Parser.Pay p = m.pay;
                pay.rows.add(new Object[]{when, month, p.type, p.issuer, p.place, p.amount, p.foreign, p.plan, p.balance, m.body});
                long[] a = months.get(month);
                if (a == null) months.put(month, a = new long[4]);
                int k = TYPES.indexOf(p.type);
                if (k >= 0 && p.amount != null) a[k] += p.amount;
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
        if (!pay.rows.isEmpty()) { out.add(pay); out.add(months(months, pay.rows.size() + 1)); }
        if (!parcel.rows.isEmpty()) out.add(parcel);
        who.rows.addAll(people.values());
        Collections.sort(who.rows, (a, b) -> Long.compare((Long) b[2] + (Long) b[3], (Long) a[2] + (Long) a[3]));
        out.add(who);
        return out;
    }

    private static final List<String> TYPES = java.util.Arrays.asList(Parser.APPROVE, Parser.CANCEL, Parser.IN, Parser.OUT);

    /** 월별 합계는 수식이라, 카드·입출금 시트의 금액이나 구분을 고치면 따라 바뀝니다. */
    private static Xlsx.Sheet months(TreeMap<String, long[]> months, int last) {
        int M = Xlsx.MONEY;
        Xlsx.Sheet s = new Xlsx.Sheet("월별 합계",
                new String[]{"월", "카드 승인", "카드 취소", "카드 순사용", "입금", "출금"},
                new int[]{12, 16, 16, 16, 16, 16}, new int[]{Xlsx.TEXT, M, M, M, M, M});
        long[] sum = new long[4];
        int r = 1;
        for (Map.Entry<String, long[]> e : months.entrySet()) {
            r++;
            long[] a = e.getValue();
            for (int i = 0; i < 4; i++) sum[i] += a[i];
            s.rows.add(new Object[]{e.getKey(), f(r, last, 0, a), f(r, last, 1, a), new Xlsx.Formula("B" + r + "-C" + r, a[0] - a[1]), f(r, last, 2, a), f(r, last, 3, a)});
        }
        long[] t = {sum[0], sum[1], sum[0] - sum[1], sum[2], sum[3]};
        s.total = new Object[6];
        s.total[0] = "합계";
        for (int c = 1; c < 6; c++) s.total[c] = new Xlsx.Formula("SUM(" + Xlsx.col(c) + "2:" + Xlsx.col(c) + r + ")", t[c - 1]);
        return s;
    }

    private static Xlsx.Formula f(int r, int last, int k, long[] a) {
        String q = "'카드·입출금'!";
        return new Xlsx.Formula("SUMIFS(" + q + "$F$2:$F$" + last + "," + q + "$B$2:$B$" + last + ",$A" + r + "," + q + "$C$2:$C$" + last + ",\"" + TYPES.get(k) + "\")", a[k]);
    }
}
