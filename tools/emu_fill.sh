# 에뮬레이터 안에서 도는 스크립트: 지어낸 문자를 문자함에 넣음
NOW=$(date +%s)
# content 명령은 값 안의 : 을 \: 로 적어야 함
sms() { B=$(printf %s "$4" | sed 's/:/\\:/g'); content insert --uri content://sms --bind address:s:"$1" --bind date:l:$(( NOW - $2 ))000 --bind type:i:$3 --bind read:i:1 --bind body:s:"$B"; }
sms 15881234 600 1 "[Web발신]
신한카드(1234)승인 홍*동 12,500원(일시불)12/20 13:05 스타벅스강남점 누적345,000원"
sms 15881234 500 1 "[Web발신]
신한카드(1234)취소 홍*동 2,500원 12/20 13:15 스타벅스강남점 누적342,500원"
sms 15889999 400 1 "[Web발신]
[한진택배] 배송완료 512345678901 문 앞에 놓았습니다."
sms 15770000 300 1 "[Web발신] 인증번호 482913 를 입력해 주세요."
sms 01012345678 200 1 "=1+1 내일 2시에 만나자"
sms 01012345678 100 2 "응 알겠어"
content insert --uri content://mms --bind date:l:$(( NOW - 50 )) --bind msg_box:i:1 --bind m_type:i:132 --bind read:i:1 --bind sub:s:Notice
ID=$(content query --uri content://mms --projection _id | sed -n 's/.*_id=\([0-9]*\).*/\1/p' | head -1)
echo "MMS id: $ID"
content insert --uri content://mms/$ID/part --bind seq:i:0 --bind ct:s:text/plain --bind text:s:"긴 문자 본문입니다. 관리비 안내와 여러 줄 내용"
content insert --uri content://mms/$ID/part --bind seq:i:1 --bind ct:s:image/jpeg
content insert --uri content://mms/$ID/addr --bind address:s:0212345678 --bind type:i:137 --bind charset:i:106
content query --uri content://sms --projection _id:address:type
