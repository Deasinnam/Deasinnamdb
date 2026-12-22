package com.daesinnam.munja;

import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** 휴대폰 없이 하는 시험: 문자 나누기 · 금액 꺼내기 · 엑셀 만들기. 문자 예시는 모두 지어낸 것입니다. */
public class ParserTest {
    static int bad = 0;
    static final List<Msg> all = new ArrayList<>();

    static Msg msg(String num, String body) {
        Msg m = new Msg();
        m.time = 1764900000000L + all.size() * 40000000L; m.number = num; m.body = body;
        Parser.classify(m); all.add(m); return m;
    }

    static void eq(String what, Object want, Object got, String body) {
        if (String.valueOf(want).equals(String.valueOf(got))) return;
        bad++;
        System.out.println("틀림 " + what + ": 기대 <" + want + "> 실제 <" + got + "> ← " + body.replace("\n", " / "));
    }

    static void cat(String want, String body) { eq("분류", want, msg("15880000", body).cat, body); }

    static void pay(String type, String issuer, Object amount, Object balance, String place, String body) {
        Msg m = msg("15881234", body);
        eq("분류", Parser.PAY, m.cat, body);
        if (m.pay == null) return;
        eq("구분", type, m.pay.type, body); eq("카드사", issuer, m.pay.issuer, body);
        eq("금액", amount, m.pay.amount, body); eq("잔액", balance, m.pay.balance, body); if (!place.equals("ANY")) eq("사용처", place, m.pay.place, body);
    }

    static void bank(String type, String issuer, long amount, long balance, String place, String account, String body) {
        pay(type, issuer, amount, balance, place, body);
        Msg m = all.get(all.size() - 1);
        if (m.pay != null) eq("계좌", account, m.pay.account, body);
    }

    static String ibk(String kind, String amount, String memo) {
        return "[Web발신]\n2026/09/23 13:08\n" + kind + " " + amount + "원\n잔액 98,000,000원\n" + memo + "\n123***45678901\n기업";
    }

    static void parcel(String carrier, String no, String state, String body) {
        Msg m = msg("15889999", body);
        eq("분류", Parser.PARCEL, m.cat, body);
        if (m.parcel == null) return;
        eq("택배사", carrier, m.parcel.carrier, body); eq("운송장", no, m.parcel.number, body); eq("상태", state, m.parcel.state, body);
    }

    public static void main(String[] a) throws Exception {
        pay("승인", "신한카드", 12500, null, "스타벅스강남점", "[Web발신]\n신한카드(1234)승인 홍*동 12,500원(일시불)12/20 13:05 스타벅스강남점 누적345,000원");
        pay("승인", "KB국민카드", 8900, null, "GS25 역삼점", "[Web발신]\nKB국민카드1234승인\n홍*동님\n8,900원 일시불\n12/20 13:05\nGS25 역삼점\n누적1,234,500원");
        pay("승인", "삼성", 45000, null, "이마트 성수점", "[Web발신]\n삼성1234승인 홍*동\n45,000원 일시불\n12/20 18:22 이마트 성수점\n누적512,300원");
        pay("승인", "현대카드", 1200000, null, "(주)하이마트", "[Web발신]\n[현대카드] ZERO 승인\n홍*동\n1,200,000원 3개월\n12/20 13:05\n(주)하이마트\n누적2,000,000원");
        pay("취소", "롯데카드", 33000, null, "쿠팡", "[Web발신]\n롯데카드 승인취소 홍*동 33,000원 일시불 12/21 09:10 쿠팡 누적10,000원");
        pay("출금", "KB", 5000, 100000, "스타벅스", "[Web발신]\n[KB]12/20 13:05\n123456**789\n스타벅스\n체크카드출금\n5,000\n잔액100,000");
        pay("입금", "KB", 500, 100500, "김철수", "[Web발신]\n[KB]12/20 13:05\n123456**789\n김철수\n전자금융입금\n500\n잔액100,500");
        pay("입금", "농협", 50000, 1100000, "홍길동", "[Web발신]\n농협 입금50,000원\n12/20 13:05 352-****-1234-56 홍길동 잔액1,100,000원");
        pay("출금", "우리은행", 70000, 230000, "관리비", "[Web발신]\n우리은행 12/20 13:05\n*123456\n출금 70,000원\n관리비\n잔액 230,000원");
        pay("입금", "IBK기업은행", 3200000, 4100000, "(주)덜누름", "[Web발신]\n[IBK기업은행] 2026/12/10 09:00\n입금 3,200,000원\n잔액 4,100,000원\n(주)덜누름\n010-****-12-345");
        pay("승인", "하나카드", null, null, "AMAZON.COM", "[Web발신]\n하나카드(5*6*)해외승인 홍*동님 USD 25.99 12/20 13:05 AMAZON.COM");
        pay("안내", "신한카드", 532100, null, "ANY", "[Web발신]\n[신한카드] 홍길동님 12/25 결제예정금액 532,100원입니다.");
        pay("안내", "농협", 35000, null, "ANY", "[Web발신]\n주문하신 상품 35,000원 농협 301-1234-5678-01 덜누름상점으로 입금 부탁드립니다. 12/22까지");
        cat(Parser.GENERAL, "야 어제 밥값 5만원 입금했어 확인해봐");
        cat(Parser.GENERAL, "내일 14:30에 강남역에서 봐. 12,000원만 가져와");
        cat(Parser.GENERAL, "[Web발신]\n덜누름치과입니다. 12/24 15:00 예약되어 있습니다.");
        cat(Parser.GENERAL, "[Web발신]\n주문하신 상품의 입금이 확인되었습니다. 35,000원");
        cat(Parser.OTP, "[Web발신]\n[카카오] 인증번호 482913 를 입력해 주세요.");
        cat(Parser.OTP, "[Web발신]\n[KB국민카드] 본인확인 인증번호는 [123456]입니다. 타인에게 알려주지 마세요 결제금액 30,000원");
        cat(Parser.OTP, "Your verification code is 123-456");
        cat(Parser.AD, "[Web발신]\n(광고)[신한카드] 12월 이벤트! 50,000원 결제 시 5,000원 캐시백\n무료수신거부 080-123-4567");
        parcel("CJ대한통운", "6012-3456-7890", "배송 예정", "[Web발신]\n[CJ대한통운] 고객님의 상품이 배송 예정입니다. 운송장번호: 6012-3456-7890 (14~16시)");
        parcel("한진택배", "512345678901", "배송 완료", "[Web발신]\n[한진택배] 배송완료\n512345678901\n문 앞에 놓았습니다.");
        parcel("우체국", "6890123456789", "배송 완료", "[Web발신]\n우체국 택배(등기번호 6890123456789)가 배달완료 되었습니다.");
        pay("승인", "우리카드", 6500, null, "씨유편의점", "[Web발신]\n우리카드(1234)승인\n홍*동님\n6,500원 일시불\n12/20 07:31\n씨유편의점");
        pay("승인", "NH농협카드", 15400, null, "네이버페이", "[Web발신]\nNH농협카드5*2*승인\n홍*동\n15,400원 일시불\n12/20 07:31\n네이버페이\n총누적401,220원");
        pay("출금", "신한", 300000, 1250300, "박영희", "[Web발신]\n신한12/20 13:05\n110-***-123456\n출금   300,000\n잔액  1,250,300\n박영희");
        pay("입금", "신한", 1000, 1251300, "이자", "[Web발신]\n신한12/20 13:05\n110-***-123456\n입금   1,000\n잔액  1,251,300\n이자");
        pay("승인", "BC", 9900, null, "배달의민족", "[Web발신]\n[BC]승인 홍*동 9,900원 일시불 12/20 19:44 배달의민족 누적 1,002,000원");
        pay("출금", "하나은행", 55000, 45000, "SKT통신요금", "[Web발신]\n하나은행 12/20,13:05 ***12345 출금55,000원 SKT통신요금 잔액45,000원");
        pay("안내", "삼성카드", 80000, null, "ANY", "[Web발신]\n삼성카드 승인거절 홍*동 80,000원 12/20 13:05 한도초과");
        pay("취소", "신한카드", 12500, null, "스타벅스", "[Web발신]\n신한카드(1234)취소 홍*동 -12,500원 12/20 13:05 스타벅스 누적332,500원");
        pay("승인", "신한체크", 4100, 88000, "메가커피", "[Web발신]\n신한체크승인 홍*동(1234) 12/20 13:05 4,100원 메가커피 잔액88,000원");
        cat(Parser.GENERAL, "우리 12/24 7:30에 만나서 결제는 내가 할게 30,000원쯤");
        cat(Parser.GENERAL, "[Web발신]\n[국민건강보험] 홍길동님 건강검진 대상자입니다. 12/31까지 받으세요.");
        cat(Parser.GENERAL, "[Web발신]\n현대백화점 주차 사전정산 3,000원 결제 가능합니다.");
        cat(Parser.GENERAL, "[Web발신]\n우리 아파트 관리비 납부 안내 12/25까지 120,000원 이체 바랍니다.");
        parcel("쿠팡", "", "배송 완료", "[Web발신]\n[쿠팡] 고객님의 주문하신 상품이 문 앞에 배송되었습니다.");
        parcel("로젠택배", "12345678901", "배송 예정", "[Web발신]\n로젠택배 배달예정 12345678901 기사 010-1234-5678");
        // 한 줄에 하나씩 적는 은행 문자: 내역에 헷갈리는 말이 있어도 내역 줄 그대로
        for (String memo : new String[]{"김하나급여", "(주)덜누름상사", "국민연금2608", "국민건강2608", "2026년결산", "신한카드", "카드취소환불", "12345", "예금이자입금", "관리비 12월", "쿠팡(주)", "택배비", "정기적금 1회", "삼성카드결제대금"}) {
            bank("출금", "기업", 2855700, 98000000, memo, "123***45678901", ibk("출금", "2,855,700", memo));
            bank("입금", "기업", 8837, 98000000, memo, "123***45678901", ibk("입금", "8,837", memo));
        }
        bank("출금", "KB", 5000, 100000, "스타벅스", "123456**789", "[Web발신]\n[KB]12/20 13:05\n123456**789\n스타벅스\n체크카드출금\n5,000\n잔액100,000");
        bank("출금", "신한", 300000, 1250300, "박영희", "110-***-123456", "[Web발신]\n신한12/20 13:05\n110-***-123456\n출금   300,000\n잔액  1,250,300\n박영희");
        bank("입금", "농협", 50000, 1100000, "홍길동", "352-****-1234-56", "[Web발신]\n농협 입금50,000원\n12/20 13:05 352-****-1234-56 홍길동 잔액1,100,000원");
        bank("출금", "하나은행", 55000, 45000, "SKT통신요금", "***12345", "[Web발신]\n하나은행 12/20,13:05 ***12345 출금55,000원 SKT통신요금 잔액45,000원");
        bank("출금", "우리은행", 70000, 230000, "관리비", "*123456", "[Web발신]\n우리은행 12/20 13:05\n*123456\n출금 70,000원\n관리비\n잔액 230,000원");
        msg("01012345678", "=1+1 수식처럼 보이는 문자 <태그> & \"따옴표\" 😀 \u0007끝");
        List<Msg> sent = new ArrayList<>(all);
        Msg s = new Msg(); s.time = 1766300000000L; s.number = "01012345678"; s.name = "홍길동"; s.sent = true; s.mms = true; s.subject = "제목"; s.attachments = 2; s.body = "신한카드 승인 1,000원 12/20";
        Parser.classify(s); eq("보낸 문자", Parser.GENERAL, s.cat, s.body); sent.add(s);
        // 받는 쪽이 닫거나 비워 주지 않아도 끝까지 써지는지
        java.io.ByteArrayOutputStream mem = new java.io.ByteArrayOutputStream();
        Xlsx.write(mem, Report.build(sent));
        java.util.zip.ZipInputStream zi = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(mem.toByteArray()));
        int parts = 0; while (zi.getNextEntry() != null) parts++;
        eq("엑셀 조각이 충분한지", true, parts > 15, "xlsx");
        try (FileOutputStream o = new FileOutputStream(a[0])) { Xlsx.write(o, Report.build(sent)); }
        // 최근 것부터 넣어야 하므로 뒤집어서, 여러 달에 걸친 한 계좌의 입출금만
        List<Msg> one = new ArrayList<>();
        long bal = 50000000;
        for (int i = 0; i < 60; i++) {
            boolean in = i % 4 == 0; long amt = (in ? 3000000 : 450000) + i * 12345L; bal += in ? amt : -amt;
            Msg m = new Msg(); m.time = 1782000000000L + i * 130000000L; m.number = "15660000";
            m.body = "[Web발신]\n2026/09/23 13:08\n" + (in ? "입금 " : "출금 ") + String.format("%,d", amt) + "원\n잔액 " + String.format("%,d", bal) + "원\n" + (in ? "(주)예시상사" : i % 3 == 0 ? "관리비" : "거래처" + i) + "\n123***45678901\n기업";
            Parser.classify(m); one.add(0, m);
        }
        if (a.length > 1) try (FileOutputStream o = new FileOutputStream(a[1])) { Xlsx.write(o, Report.buildBank(one)); }
        System.out.println(all.size() + "건 시험, 틀린 칸 " + bad);
        if (bad > 0) System.exit(1);
    }
}
