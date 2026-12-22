"""가상 휴대폰에서 앱이 저장한 엑셀 두 개(전체 · 입출금만)의 내용 확인"""
import sys, openpyxl

wb = openpyxl.load_workbook(sys.argv[1], data_only=True)
only = openpyxl.load_workbook(sys.argv[2], data_only=True)
old = bool(sys.argv[3:])   # 안드로이드 8 가상 휴대폰은 시험용 MMS 내용이 다 들어가지 않음
rows = lambda s: list(s.iter_rows(min_row=2, values_only=True))
print(wb.sheetnames, only.sheetnames)
for r in rows(wb['문자 목록']): print(r)
assert only.sheetnames == ['입출금 내역', '일별 합계', '월별 합계', '그래프'], only.sheetnames
assert wb.sheetnames == ['문자 목록', '입출금 내역', '일별 합계', '카드 사용', '월별 합계', '그래프', '택배', '상대별'], wb.sheetnames
assert len(rows(wb['문자 목록'])) == 10

for b in (wb, only):
    book = rows(b['입출금 내역'])
    for r in book: print(r)
    acct = '123***45678901'
    assert [r[2:] for r in book[:-1]] == [
        (None, 3300000, 10300000, '(주)예시상사', '기업', acct),
        (2855700, None, 7444300, '김하나급여', '기업', acct),
        (693200, None, 6751100, '국민연금2608', '기업', acct)], book
    assert book[-1][2:4] == (3548900, 3300000), book[-1]
    day = rows(b['일별 합계'])
    assert day[-1][1:6] == (2, 3548900, 1, 3300000, -248900), day
    assert day[-2][6] == 6751100, day
card = rows(wb['카드 사용'])
assert sorted((r[2], r[5], r[4]) for r in card) == [('승인', 12500, '스타벅스강남점'), ('취소', 2500, '스타벅스강남점')], card
assert rows(wb['월별 합계'])[-1][1:] == (3548900, 3300000, -248900, 12500, 2500, 10000), rows(wb['월별 합계'])
assert wb['택배']['D2'].value == '512345678901'
if not old:
    mms = [r for r in rows(wb['문자 목록']) if r[3] == '0212345678'][0]
    assert mms[6] == 'Notice' and mms[7].startswith('긴 문자 본문') and mms[8] == 1, mms
print('엑셀 내용 확인 통과')
