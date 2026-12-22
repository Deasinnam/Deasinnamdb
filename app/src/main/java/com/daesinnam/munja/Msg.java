package com.daesinnam.munja;

/** 문자 한 건. */
final class Msg {
    long time;            // 받은(보낸) 시각, 밀리초
    String number = "";   // 상대 전화번호
    String name = "";     // 연락처 이름 (없으면 빈칸)
    boolean sent;         // 내가 보낸 문자
    boolean mms;
    String subject = "";
    String body = "";
    int attachments;      // 사진 등 첨부 수

    String cat = Parser.GENERAL;
    Parser.Pay pay;       // cat == PAY 일 때만
    Parser.Parcel parcel; // cat == PARCEL 일 때만

    String who() { return name.isEmpty() ? number : name; }
}
